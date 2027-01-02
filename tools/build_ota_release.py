#!/usr/bin/env python3
"""
Сборка APK для OTA-обновлений TBox Monitor и подготовка version.json.

Скрипт:
  1. Спрашивает канал: Разработка (debug/release) или Релиз
  2. Спрашивает языки: 1 — ru+en, 2 — ru, 3 — en
  3. Собирает выбранные APK через Gradle
  4. По умолчанию dual-write: legacy OTA share root + AppStore tbox-monitor
     (пока флот на старых клиентах; cutover — --no-legacy)
  5. Создаёт version.json с sha256 и размером файлов
     (запись языка, который не собирали, сохраняется из прежнего version.json)
  6. Для release-сборок сохраняет mapping.txt в release-mapping/<dev|release>
     (в git не попадает и не публикуется; нужен для разбора падений)

Имена APK в папке назначения:
  tbox_monitor-v.0.16.0-ru.apk, tbox_monitor-v.0.16.0-en.apk

Папки по умолчанию (Windows), dual-write:
  Legacy:  …\\TBM\\dev  и  …\\TBM\\release
           (share v-6n17wSRbVQsw / yuvH_9cdzyOoBg — старые клиенты)
  AppStore: …\\AppStore\\dev|release\\apps\\tbox-monitor
           (KDaHLxbFtPAjYA + Mail.ru зеркало; клиент ≥ dual-publish cutover)

Публичные shares AppStore (новый клиент OTA и Store):
  Яндекс  https://disk.yandex.ru/d/KDaHLxbFtPAjYA
  Mail.ru https://cloud.mail.ru/public/o49B/3BR5ZvGXA  (зеркало; пишите туда
          через tools/appstore_manager)

Карты дорог остаются на legacy OTA release share (не этот скрипт).

Changelog для version.json берётся из Changelog.dm (секция текущей versionName),
если не передан --changelog. Markdown (**жирный**, `код`, *курсив*) снимается.

Gradle запускается с повышенным heap для обоих демонов:
  -Dorg.gradle.jvmargs="-Xmx8192m -Dfile.encoding=UTF-8"
  -Pkotlin.daemon.jvmargs="-Xmx4096m"
(переопределяет gradle.properties: R8/lintVital живут в демоне Gradle и
падают с Java heap space на меньшем heap; Kotlin compile отдельно OOM'ится
в kotlin daemon — оба аргумента нужны. Kotlin heap задаётся Gradle-свойством
-P: -Dkotlin.daemon.jvmargs остаётся системным свойством и демон его не читает.
Перед сборкой вызывается ./gradlew --stop, чтобы не переиспользовать stale
daemon со старым -Xmx.
Можно изменить через --gradle-jvm-args / --kotlin-daemon-jvm-args
или отключить пустой строкой.)

Запуск из корня репозитория:
  python tools/build_ota_release.py

Или с аргументами:
  python tools/build_ota_release.py --channel dev
  python tools/build_ota_release.py --channel dev-release
  python tools/build_ota_release.py --channel release
  python tools/build_ota_release.py --channel release --flavors ru
  python tools/build_ota_release.py --channel release --flavors en
  python tools/build_ota_release.py --channel release --changelog "Исправления"
  python tools/build_ota_release.py --channel release --no-legacy
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

# Legacy TBM sync roots (share root = /version.json + APK). Keep until fleet cutover.
DEFAULT_LEGACY_OUTPUT_BASE = Path(r"C:\Users\volgu\AndroidStudioProjects\TBM")
# AppStore sync root (…/release|dev/apps/tbox-monitor/).
DEFAULT_STORE_OUTPUT_BASE = Path(r"C:\Users\volgu\YandexDisk\AppStore")
# Back-compat alias for --output-base (AppStore).
DEFAULT_OUTPUT_BASE = DEFAULT_STORE_OUTPUT_BASE
DEFAULT_GRADLE_JVM_ARGS = "-Xmx8192m -Dfile.encoding=UTF-8"
DEFAULT_KOTLIN_DAEMON_JVM_ARGS = "-Xmx4096m"
GRADLE_FILE = Path("app/build.gradle.kts")
DEFAULT_MAPPING_DIR = Path("release-mapping")
CHANGELOG_FILE = Path("Changelog.dm")
OTA_APP_ID = "tbox-monitor"
FLAVORS = ("ru", "en")
FLAVOR_SETS: dict[str, tuple[str, ...]] = {
    "1": ("ru", "en"),
    "ru+en": ("ru", "en"),
    "both": ("ru", "en"),
    "2": ("ru",),
    "ru": ("ru",),
    "3": ("en",),
    "en": ("en",),
}
VERSION_HEADER_RE = re.compile(r"^\d+\.\d+(?:\.\d+)*$")
MARKDOWN_BOLD_RE = re.compile(r"\*\*(.+?)\*\*")
MARKDOWN_ITALIC_RE = re.compile(r"(?<!\*)\*(?!\*)(.+?)(?<!\*)\*(?!\*)")
MARKDOWN_CODE_RE = re.compile(r"`([^`]+)`")


@dataclass(frozen=True)
class ChannelConfig:
    key: str
    label: str
    build_type: str
    output_dir_name: str


CHANNELS: dict[str, ChannelConfig] = {
    "dev": ChannelConfig(
        key="dev",
        label="Разработка (debug APK -> dev)",
        build_type="debug",
        output_dir_name="dev",
    ),
    "dev_release": ChannelConfig(
        key="dev_release",
        label="Разработка (release APK -> dev)",
        build_type="release",
        output_dir_name="dev",
    ),
    "release": ChannelConfig(
        key="release",
        label="Релиз (release APK -> release)",
        build_type="release",
        output_dir_name="release",
    ),
}


@dataclass(frozen=True)
class AppVersion:
    version_code: int
    version_name: str


@dataclass(frozen=True)
class BuiltApk:
    flavor: str
    source_path: Path
    file_name: str
    sha256: str
    size_bytes: int


def project_root() -> Path:
    return Path(__file__).resolve().parent.parent


def gradle_wrapper(project_dir: Path) -> Path:
    wrapper = project_dir / ("gradlew.bat" if os.name == "nt" else "gradlew")
    if not wrapper.is_file():
        raise FileNotFoundError(f"Gradle wrapper not found: {wrapper}")
    return wrapper


def ota_apk_file_name(version_name: str, flavor: str) -> str:
    return f"tbox_monitor-v.{version_name}-{flavor}.apk"


def channel_output_dir(output_base: Path, channel: ChannelConfig) -> Path:
    """AppStore layout: <base>/<release|dev>/apps/tbox-monitor/."""
    return output_base / channel.output_dir_name / "apps" / OTA_APP_ID


def legacy_channel_output_dir(output_base: Path, channel: ChannelConfig) -> Path:
    """Legacy OTA share sync root: <base>/<release|dev>/ (version.json + APK)."""
    return output_base / channel.output_dir_name


@dataclass(frozen=True)
class PublishTarget:
    label: str
    directory: Path


def resolve_publish_targets(
    channel: ChannelConfig,
    *,
    store_output_base: Path,
    legacy_output_base: Path,
    write_store: bool = True,
    write_legacy: bool = True,
) -> list[PublishTarget]:
    """Default: dual-write AppStore + legacy until fleet cutover."""
    if not write_store and not write_legacy:
        raise ValueError("Need at least one publish target (store and/or legacy)")
    targets: list[PublishTarget] = []
    if write_store:
        targets.append(
            PublishTarget(
                label="AppStore",
                directory=channel_output_dir(store_output_base, channel),
            )
        )
    if write_legacy:
        targets.append(
            PublishTarget(
                label="legacy OTA",
                directory=legacy_channel_output_dir(legacy_output_base, channel),
            )
        )
    return targets


def publish_release_bundle(
    destination_dir: Path,
    apks: list[BuiltApk],
    version: AppVersion,
    changelog: str,
    flavors: tuple[str, ...],
    min_supported_version_code: int,
) -> tuple[Path, list[str]]:
    """Copy APKs and write merged version.json into one destination folder."""
    for apk in apks:
        copied = copy_apk(apk.source_path, destination_dir, apk.file_name)
        print(f"Copied {apk.source_path.name} -> {copied}")
    manifest = merge_version_manifest(
        destination_dir,
        build_version_json(
            version=version,
            apks=apks,
            changelog=changelog,
            min_supported_version_code=min_supported_version_code,
        ),
        flavors,
    )
    version_json_path = write_version_json(destination_dir, manifest)
    kept = [
        release["flavor"]
        for release in manifest["releases"]
        if release["flavor"] not in flavors
    ]
    return version_json_path, kept


def read_app_version(gradle_path: Path) -> AppVersion:
    text = gradle_path.read_text(encoding="utf-8")
    code_match = re.search(r"versionCode\s*=\s*(\d+)", text)
    name_match = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    if not code_match or not name_match:
        raise ValueError(f"Could not parse versionCode/versionName from {gradle_path}")
    return AppVersion(
        version_code=int(code_match.group(1)),
        version_name=name_match.group(1),
    )


def choose_channel_interactive() -> ChannelConfig:
    print("Выберите канал обновлений:")
    print("  1 — Разработка (debug APK -> dev)")
    print("  2 — Разработка (release APK -> dev)")
    print("  3 — Релиз (release APK -> release)")
    while True:
        choice = input("Введите 1, 2 или 3: ").strip()
        if choice == "1":
            return CHANNELS["dev"]
        if choice == "2":
            return CHANNELS["dev_release"]
        if choice == "3":
            return CHANNELS["release"]
        print("Неверный ввод, попробуйте снова.")


def resolve_channel(args: argparse.Namespace) -> ChannelConfig:
    if args.channel:
        key = args.channel.lower().replace("-", "_")
        if key in ("development", "debug"):
            key = "dev"
        if key not in CHANNELS:
            raise ValueError(f"Unknown channel: {args.channel}")
        return CHANNELS[key]
    return choose_channel_interactive()


def choose_flavors_interactive() -> tuple[str, ...]:
    print("Выберите языки:")
    print("  1 — ru+en")
    print("  2 — ru")
    print("  3 — en")
    while True:
        choice = input("Введите 1, 2 или 3: ").strip()
        if choice in FLAVOR_SETS:
            return FLAVOR_SETS[choice]
        print("Неверный ввод, попробуйте снова.")


def resolve_flavors(args: argparse.Namespace) -> tuple[str, ...]:
    if args.flavors:
        key = args.flavors.lower().replace(" ", "")
        if key not in FLAVOR_SETS:
            raise ValueError(f"Unknown flavors: {args.flavors}")
        return FLAVOR_SETS[key]
    return choose_flavors_interactive()


def gradle_tasks_for(build_type: str, flavors: tuple[str, ...]) -> tuple[str, ...]:
    build_suffix = build_type[:1].upper() + build_type[1:]
    return tuple(
        f"assemble{flavor[:1].upper()}{flavor[1:]}{build_suffix}"
        for flavor in flavors
    )


def stop_gradle_daemons(project_dir: Path) -> None:
    """Drop stale Gradle/Kotlin daemons so new -Xmx values take effect."""
    wrapper = gradle_wrapper(project_dir)
    command = [str(wrapper), "--stop"]
    print(f"Running: {' '.join(command)}")
    subprocess.run(command, cwd=project_dir, check=False)


def run_gradle(
    project_dir: Path,
    tasks: tuple[str, ...],
    jvm_args: str,
    kotlin_daemon_jvm_args: str = DEFAULT_KOTLIN_DAEMON_JVM_ARGS,
) -> None:
    wrapper = gradle_wrapper(project_dir)
    if jvm_args or kotlin_daemon_jvm_args:
        # Custom heaps only apply to newly started daemons.
        stop_gradle_daemons(project_dir)
    command = [str(wrapper)]
    if jvm_args:
        command.append(f"-Dorg.gradle.jvmargs={jvm_args}")
    if kotlin_daemon_jvm_args:
        command.append(f"-Pkotlin.daemon.jvmargs={kotlin_daemon_jvm_args}")
    command.extend(tasks)
    print(f"Running: {' '.join(command)}")
    subprocess.run(command, cwd=project_dir, check=True)


def expected_apk_path(project_dir: Path, flavor: str, build_type: str, version_name: str) -> Path:
    file_name = f"tbox-monitor-{version_name}-{flavor}-{build_type}.apk"
    return project_dir / "app/build/outputs/apk" / flavor / build_type / file_name


def archive_mapping(
    project_dir: Path,
    mapping_dir: Path,
    flavor: str,
    build_type: str,
    version_name: str,
) -> Path | None:
    """Keep R8 mapping.txt per published version; it is never copied to the upload folder."""
    source = project_dir / "app/build/outputs/mapping" / f"{flavor}{build_type.capitalize()}" / "mapping.txt"
    if not source.is_file():
        return None
    mapping_dir.mkdir(parents=True, exist_ok=True)
    destination = mapping_dir / f"tbox-monitor-{version_name}-{flavor}-mapping.txt"
    shutil.copy2(source, destination)
    return destination


def find_apk(project_dir: Path, flavor: str, build_type: str, version_name: str) -> Path:
    expected = expected_apk_path(project_dir, flavor, build_type, version_name)
    if expected.is_file():
        return expected

    search_dir = project_dir / "app/build/outputs/apk" / flavor / build_type
    candidates = sorted(search_dir.glob("*.apk")) if search_dir.is_dir() else []
    if len(candidates) == 1:
        return candidates[0]
    if not candidates:
        raise FileNotFoundError(f"APK not found for flavor={flavor}, buildType={build_type}")
    raise FileNotFoundError(
        f"Multiple APK files found in {search_dir}; expected {expected.name}"
    )


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as apk_file:
        for chunk in iter(lambda: apk_file.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build_apk_metadata(
    project_dir: Path,
    flavor: str,
    build_type: str,
    version_name: str,
) -> BuiltApk:
    source = find_apk(project_dir, flavor, build_type, version_name)
    file_name = ota_apk_file_name(version_name, flavor)
    return BuiltApk(
        flavor=flavor,
        source_path=source,
        file_name=file_name,
        sha256=sha256_file(source),
        size_bytes=source.stat().st_size,
    )


def copy_apk(source: Path, destination_dir: Path, destination_name: str) -> Path:
    destination_dir.mkdir(parents=True, exist_ok=True)
    destination = destination_dir / destination_name
    shutil.copy2(source, destination)
    return destination


def strip_changelog_formatting(text: str) -> str:
    """Remove Markdown markers used in Changelog.dm for plain text in version.json."""
    cleaned = MARKDOWN_BOLD_RE.sub(r"\1", text)
    cleaned = MARKDOWN_CODE_RE.sub(r"\1", cleaned)
    cleaned = MARKDOWN_ITALIC_RE.sub(r"\1", cleaned)
    return cleaned


def read_changelog_section(changelog_path: Path, version_name: str) -> str:
    """Extract the numbered entries for version_name from Changelog.dm."""
    if not changelog_path.is_file():
        raise FileNotFoundError(f"Changelog file not found: {changelog_path}")

    lines = changelog_path.read_text(encoding="utf-8").splitlines()
    start_index: int | None = None
    for index, line in enumerate(lines):
        if line.strip() == version_name:
            start_index = index + 1
            break
    if start_index is None:
        raise ValueError(
            f"Version '{version_name}' not found in {changelog_path}"
        )

    section_lines: list[str] = []
    for line in lines[start_index:]:
        stripped = line.strip()
        if VERSION_HEADER_RE.fullmatch(stripped):
            break
        if stripped or section_lines:
            section_lines.append(line.rstrip())

    while section_lines and not section_lines[-1].strip():
        section_lines.pop()

    changelog = "\n".join(section_lines).strip()
    if not changelog:
        raise ValueError(
            f"Changelog section for '{version_name}' in {changelog_path} is empty"
        )
    return changelog


def resolve_changelog(
    args: argparse.Namespace,
    project_dir: Path,
    version_name: str,
) -> str:
    if args.changelog is not None:
        return strip_changelog_formatting(args.changelog)

    changelog_path = (
        args.changelog_file
        if args.changelog_file is not None
        else project_dir / CHANGELOG_FILE
    )
    if not changelog_path.is_absolute():
        changelog_path = project_dir / changelog_path

    return strip_changelog_formatting(
        read_changelog_section(changelog_path, version_name)
    )


def build_version_json(
    version: AppVersion,
    apks: list[BuiltApk],
    changelog: str,
    min_supported_version_code: int,
) -> dict:
    published_at = datetime.now(timezone.utc).replace(microsecond=0).isoformat()
    releases = []
    for apk in apks:
        releases.append(
            {
                "versionCode": version.version_code,
                "versionName": version.version_name,
                "flavor": apk.flavor,
                "apkFileName": apk.file_name,
                "sha256": apk.sha256,
                "apkSizeBytes": apk.size_bytes,
                "minSupportedVersionCode": min_supported_version_code,
                "changelog": changelog,
                "publishedAt": published_at,
            }
        )
    return {
        "schemaVersion": 1,
        "releases": releases,
    }


def merge_version_manifest(
    destination_dir: Path,
    manifest: dict,
    built_flavors: tuple[str, ...],
) -> dict:
    """Keep release entries for flavors that were not built this run."""
    path = destination_dir / "version.json"
    if not path.is_file():
        return manifest
    try:
        existing = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as error:
        raise ValueError(f"Invalid version.json: {path}") from error
    existing_releases = existing.get("releases")
    if not isinstance(existing_releases, list):
        return manifest

    built = set(built_flavors)
    by_flavor: dict[str, dict] = {}
    extras: list[dict] = []
    for item in existing_releases:
        if not isinstance(item, dict):
            continue
        flavor = item.get("flavor")
        if not isinstance(flavor, str) or flavor in built:
            continue
        if flavor in FLAVORS:
            by_flavor[flavor] = item
        else:
            extras.append(item)
    for release in manifest["releases"]:
        by_flavor[release["flavor"]] = release

    ordered = [by_flavor[flavor] for flavor in FLAVORS if flavor in by_flavor]
    ordered.extend(extras)
    return {
        "schemaVersion": manifest["schemaVersion"],
        "releases": ordered,
    }


def write_version_json(destination_dir: Path, manifest: dict) -> Path:
    destination_dir.mkdir(parents=True, exist_ok=True)
    destination = destination_dir / "version.json"
    destination.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return destination


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Build OTA APKs and generate version.json")
    parser.add_argument(
        "--channel",
        choices=["dev", "development", "debug", "dev-release", "dev_release", "release"],
        help=(
            "Канал: dev (debug -> dev), dev-release (release -> dev), "
            "release (release -> release). Без аргумента — интерактивный выбор."
        ),
    )
    parser.add_argument(
        "--flavors",
        choices=["ru+en", "both", "ru", "en"],
        help="Языки APK: ru+en, ru или en. Без аргумента — интерактивный выбор.",
    )
    parser.add_argument(
        "--output-base",
        type=Path,
        default=DEFAULT_STORE_OUTPUT_BASE,
        help=(
            "Корень AppStore (внутри — release|dev/apps/tbox-monitor). "
            f"По умолчанию: {DEFAULT_STORE_OUTPUT_BASE}"
        ),
    )
    parser.add_argument(
        "--legacy-output-base",
        type=Path,
        default=DEFAULT_LEGACY_OUTPUT_BASE,
        help=(
            "Корень legacy OTA sync (внутри — release|dev с version.json в корне). "
            f"По умолчанию: {DEFAULT_LEGACY_OUTPUT_BASE}"
        ),
    )
    parser.add_argument(
        "--no-legacy",
        action="store_true",
        help="Не писать в legacy OTA share (только AppStore; после cutover флота)",
    )
    parser.add_argument(
        "--no-store",
        action="store_true",
        help="Не писать в AppStore (только legacy OTA root)",
    )
    parser.add_argument(
        "--mapping-dir",
        type=Path,
        default=project_root() / DEFAULT_MAPPING_DIR,
        help=(
            "Куда сохранять mapping.txt release-сборок (не публикуется). "
            f"По умолчанию: {DEFAULT_MAPPING_DIR}/<dev|release> в репозитории"
        ),
    )
    parser.add_argument(
        "--changelog",
        default=None,
        help="Текст изменений для version.json (иначе — секция версии из Changelog.dm)",
    )
    parser.add_argument(
        "--changelog-file",
        type=Path,
        default=None,
        help=f"Файл changelog (по умолчанию: {CHANGELOG_FILE})",
    )
    parser.add_argument(
        "--min-supported-version-code",
        type=int,
        default=0,
        help="minSupportedVersionCode в version.json",
    )
    parser.add_argument(
        "--gradle-jvm-args",
        default=DEFAULT_GRADLE_JVM_ARGS,
        help=(
            "Аргументы JVM демона Gradle (-Dorg.gradle.jvmargs); пустая строка — "
            "использовать gradle.properties. По умолчанию: "
            f'"{DEFAULT_GRADLE_JVM_ARGS}" (защита от OOM на R8/lintVital)'
        ),
    )
    parser.add_argument(
        "--kotlin-daemon-jvm-args",
        default=DEFAULT_KOTLIN_DAEMON_JVM_ARGS,
        help=(
            "Аргументы JVM Kotlin daemon (-Pkotlin.daemon.jvmargs); пустая строка — "
            "использовать gradle.properties. По умолчанию: "
            f'"{DEFAULT_KOTLIN_DAEMON_JVM_ARGS}" (защита от OOM на compile*Kotlin)'
        ),
    )
    parser.add_argument(
        "--skip-build",
        action="store_true",
        help="Не запускать Gradle, использовать уже собранные APK",
    )
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    root = project_root()
    gradle_file = root / GRADLE_FILE
    if not gradle_file.is_file():
        print(f"Error: {gradle_file} not found. Run the script from the TBox repository.", file=sys.stderr)
        return 1

    try:
        channel = resolve_channel(args)
        flavors = resolve_flavors(args)
        version = read_app_version(gradle_file)
        targets = resolve_publish_targets(
            channel,
            store_output_base=args.output_base,
            legacy_output_base=args.legacy_output_base,
            write_store=not args.no_store,
            write_legacy=not args.no_legacy,
        )
        changelog = resolve_changelog(args, root, version.version_name)

        print()
        print(f"Канал: {channel.label}")
        print(f"Языки: {'+'.join(flavors)}")
        print(f"Версия: {version.version_name} ({version.version_code})")
        print("Папки назначения (dual-write до cutover флота):")
        for target in targets:
            print(f"  [{target.label}] {target.directory}")
        changelog_preview = changelog if len(changelog) <= 200 else changelog[:200] + "…"
        print(f"Changelog: {changelog_preview}")
        print()

        if not args.skip_build:
            run_gradle(
                root,
                gradle_tasks_for(channel.build_type, flavors),
                args.gradle_jvm_args,
                args.kotlin_daemon_jvm_args,
            )
        else:
            print("Пропуск сборки (--skip-build)")

        apks: list[BuiltApk] = []
        for flavor in flavors:
            metadata = build_apk_metadata(root, flavor, channel.build_type, version.version_name)
            apks.append(metadata)
            if channel.build_type == "release":
                mapping = archive_mapping(
                    root,
                    args.mapping_dir / channel.output_dir_name,
                    flavor,
                    channel.build_type,
                    version.version_name,
                )
                if mapping is None:
                    print(f"Warning: mapping.txt for {flavor} not found, crash logs of this build cannot be retraced")
                else:
                    print(f"Mapping -> {mapping}")

        print()
        print("Готово.")
        for target in targets:
            print()
            print(f"=== {target.label}: {target.directory}")
            version_json_path, kept = publish_release_bundle(
                destination_dir=target.directory,
                apks=apks,
                version=version,
                changelog=changelog,
                flavors=flavors,
                min_supported_version_code=args.min_supported_version_code,
            )
            if kept:
                print(f"В version.json оставлены прежние записи: {', '.join(kept)}")
            print(f"version.json -> {version_json_path}")
        for apk in apks:
            size_mb = apk.size_bytes / (1024 * 1024)
            print(f"  {apk.file_name}: {size_mb:.1f} MB, sha256={apk.sha256}")
        return 0
    except subprocess.CalledProcessError as error:
        print(f"Gradle build failed with exit code {error.returncode}", file=sys.stderr)
        return error.returncode or 1
    except (FileNotFoundError, ValueError, OSError) as error:
        print(f"Error: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
