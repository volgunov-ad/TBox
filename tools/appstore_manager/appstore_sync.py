#!/usr/bin/env python3
"""
Две локальные папки AppStore (Яндекс.Диск и Mail.ru).

Менеджер — источник истины: после записи он приводит папку назначения
к дереву источника. Это не обмен изменениями между папками. Файлы,
которых в источнике уже нет, из назначения удаляются.
"""

from __future__ import annotations

import json
import os
import shutil
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from appstore_catalog import sha256_file

CHANNELS = ("release", "dev")


@dataclass
class ManagerSettings:
    yandex_root: str = ""
    mail_root: str = ""
    mail_hold: list[str] = field(default_factory=list)


@dataclass
class ApplyReport:
    dest: Path
    copied: list[str] = field(default_factory=list)
    removed: list[str] = field(default_factory=list)

    @property
    def changed(self) -> bool:
        return bool(self.copied or self.removed)


def default_settings_path() -> Path:
    """Windows: %APPDATA%\\TBox\\appstore_manager.json. Otherwise XDG config."""
    appdata = os.environ.get("APPDATA")
    if appdata:
        return Path(appdata) / "TBox" / "appstore_manager.json"
    xdg = os.environ.get("XDG_CONFIG_HOME")
    base = Path(xdg) if xdg else Path.home() / ".config"
    return base / "tbox" / "appstore_manager.json"


def _as_path_str(value: Any) -> str:
    if not isinstance(value, str):
        return ""
    return value.strip()


def _as_hold(value: Any) -> list[str]:
    if not isinstance(value, list):
        return []
    held: list[str] = []
    for item in value:
        if isinstance(item, str) and item in CHANNELS and item not in held:
            held.append(item)
    return held


def load_manager_settings(path: Path | None = None) -> ManagerSettings:
    settings_path = Path(path) if path is not None else default_settings_path()
    if not settings_path.is_file():
        return ManagerSettings()
    try:
        raw = json.loads(settings_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return ManagerSettings()
    if not isinstance(raw, dict):
        return ManagerSettings()
    return ManagerSettings(
        yandex_root=_as_path_str(raw.get("yandexRoot")),
        mail_root=_as_path_str(raw.get("mailRoot")),
        mail_hold=_as_hold(raw.get("mailHold")),
    )


def save_manager_settings(settings: ManagerSettings, path: Path | None = None) -> Path:
    settings_path = Path(path) if path is not None else default_settings_path()
    settings_path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "yandexRoot": settings.yandex_root,
        "mailRoot": settings.mail_root,
        "mailHold": _as_hold(settings.mail_hold),
    }
    settings_path.write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    return settings_path


def channel_of_apps_dir(apps_dir: Path) -> str | None:
    apps_dir = apps_dir.expanduser().resolve()
    if apps_dir.name == "apps" and apps_dir.parent.name in CHANNELS:
        return apps_dir.parent.name
    return None


# FAT stores mtime in whole seconds, with a 2-second step. copy2 keeps mtime
# exactly on NTFS and ext4, so a hash is skipped only for an identical timestamp.
# The slack applies when either side is a whole-second timestamp.
_MTIME_SLACK_NS = 2_000_000_000
_PARTIAL_SUFFIX = ".tboxpart"


def destination_apps_dir(root: Path, source_apps: Path) -> Path:
    """Map an AppStore root to ``<root>/<release|dev>/apps`` for ``source_apps``."""
    root = root.expanduser().resolve()
    source_apps = source_apps.expanduser().resolve()
    channel = channel_of_apps_dir(source_apps)
    if channel is None:
        raise RuntimeError(
            "Каталог можно копировать только из release\\apps или dev\\apps "
            f"({source_apps})",
        )
    return root / channel / "apps"


def resolve_channel_apps_dir(primary: Path, channel: str, *, create: bool = True) -> Path:
    """
    Return ``<primary>/<channel>/apps``.

    An empty primary gets ``release/apps`` and ``dev/apps`` when ``create`` is
    set. A non-empty folder without ``release`` or ``dev`` is refused so it is
    never treated as the apps tree itself.
    """
    primary = primary.expanduser().resolve()
    if channel not in CHANNELS:
        raise ValueError(f"Неизвестный канал: {channel}")
    if not primary.is_dir():
        raise NotADirectoryError(f"Папка не найдена: {primary}")
    has_channel = (primary / "release").exists() or (primary / "dev").exists()
    if has_channel:
        apps = primary / channel / "apps"
        if create:
            apps.mkdir(parents=True, exist_ok=True)
        elif not apps.is_dir():
            raise FileNotFoundError(f"Нет папки канала: {apps}")
        return apps
    if create and not any(primary.iterdir()):
        (primary / "release" / "apps").mkdir(parents=True, exist_ok=True)
        (primary / "dev" / "apps").mkdir(parents=True, exist_ok=True)
        return primary / channel / "apps"
    raise RuntimeError("В папке нет release\\ или dev\\ — выберите корень AppStore")


def _is_partial(path: Path) -> bool:
    return path.name.endswith(_PARTIAL_SUFFIX)


def _files_by_rel(root: Path, *, include_partials: bool = False) -> dict[str, Path]:
    if not root.is_dir():
        return {}
    out: dict[str, Path] = {}
    for path in root.rglob("*"):
        if not path.is_file():
            continue
        if not include_partials and _is_partial(path):
            continue
        out[path.relative_to(root).as_posix()] = path
    return out


def _dirs_by_rel(root: Path) -> set[str]:
    if not root.is_dir():
        return set()
    return {
        path.relative_to(root).as_posix()
        for path in root.rglob("*")
        if path.is_dir()
    }


def _is_nested(left: Path, right: Path) -> bool:
    try:
        left.relative_to(right)
        return True
    except ValueError:
        pass
    try:
        right.relative_to(left)
        return True
    except ValueError:
        return False


def _coarse_mtime(mtime_ns: int) -> bool:
    return mtime_ns % 1_000_000_000 == 0


def _same_file(left: Path, right: Path) -> bool:
    try:
        left_stat = left.stat()
        right_stat = right.stat()
    except OSError:
        return False
    if left_stat.st_size != right_stat.st_size:
        return False
    delta = abs(left_stat.st_mtime_ns - right_stat.st_mtime_ns)
    if delta == 0:
        return True
    if delta <= _MTIME_SLACK_NS and (
        _coarse_mtime(left_stat.st_mtime_ns) or _coarse_mtime(right_stat.st_mtime_ns)
    ):
        return True
    return sha256_file(left) == sha256_file(right)


def classify_dest_files(src_rels: set[str], dest_rels: set[str]) -> tuple[list[str], list[str]]:
    """
    Split destination paths into case-only renames and files missing from source.

    On Windows ``os.path.normcase`` folds case, so ``Foo.apk`` is a rename of
    ``foo.apk`` and must not be deleted after the new name is written.
    """
    src_norm = {os.path.normcase(rel): rel for rel in src_rels}
    renames: list[str] = []
    obsolete: list[str] = []
    for rel in dest_rels:
        canonical = src_norm.get(os.path.normcase(rel))
        if canonical is None:
            obsolete.append(rel)
        elif canonical != rel:
            renames.append(rel)
    return sorted(renames), sorted(obsolete)


def _copy_file(src: Path, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_name(dest.name + ".tboxpart")
    try:
        shutil.copy2(src, tmp)
        os.replace(tmp, dest)
    except Exception:
        if tmp.exists():
            tmp.unlink()
        raise


def channel_is_published(apps: Path) -> bool:
    """True when ``catalog.json`` or any ``<id>/version.json`` is present.

    ``catalog.meta.json`` alone is the manager seed, not a published catalog.
    """
    if not apps.is_dir():
        return False
    if (apps / "catalog.json").is_file():
        return True
    try:
        children = list(apps.iterdir())
    except OSError:
        return False
    for child in children:
        if child.is_dir() and (child / "version.json").is_file():
            return True
    return False


def mirror_apps_tree(
    source: Path,
    dest: Path,
    *,
    allow_unpublished_source: bool = False,
) -> ApplyReport:
    """
    Make ``dest`` an exact copy of the apps tree ``source``.

    Copies new and changed files, then deletes files and directories that
    are not in the source. An empty source does not wipe a non-empty dest.
    """
    source = source.expanduser().resolve()
    dest = dest.expanduser().resolve()
    if not source.is_dir():
        raise NotADirectoryError(f"Папка каталога не найдена: {source}")
    if source == dest:
        return ApplyReport(dest=dest)
    if _is_nested(source, dest):
        raise RuntimeError(
            "Папки каталога не должны быть вложены друг в друга: "
            f"{source} и {dest}",
        )
    if (
        not allow_unpublished_source
        and not channel_is_published(source)
        and channel_is_published(dest)
    ):
        raise RuntimeError(
            "На Яндекс.Диске каталог канала не опубликован — Mail.ru не тронута"
        )

    src_files = _files_by_rel(source)
    src_dirs = _dirs_by_rel(source)
    dest_files = _files_by_rel(dest)
    if not src_files and _files_by_rel(dest, include_partials=True):
        raise RuntimeError(
            f"Папка каталога пуста ({source}). Вторая папка не очищена: {dest}",
        )

    dest.mkdir(parents=True, exist_ok=True)
    renames, _obsolete = classify_dest_files(set(src_files), set(dest_files))
    for rel in renames:
        dest_files[rel].unlink()

    for rel in sorted(src_dirs, key=lambda item: item.count("/")):
        path = dest / rel
        if path.exists() and not path.is_dir():
            path.unlink()
        path.mkdir(parents=True, exist_ok=True)

    copied: list[str] = []
    for rel in sorted(src_files):
        target = dest / rel
        src = src_files[rel]
        if target.is_file() and _same_file(src, target):
            continue
        if target.exists() and not target.is_file():
            shutil.rmtree(target)
        _copy_file(src, target)
        copied.append(rel)

    removed: list[str] = []
    current = _files_by_rel(dest, include_partials=True)
    obsolete = classify_dest_files(set(src_files), set(current))[1]
    for rel in obsolete:
        path = current[rel]
        if path.exists():
            path.unlink()
            removed.append(rel)

    src_dir_norm = {os.path.normcase(rel) for rel in src_dirs}
    for path in sorted(
        (p for p in dest.rglob("*") if p.is_dir()),
        key=lambda item: len(item.parts),
        reverse=True,
    ):
        rel = path.relative_to(dest).as_posix()
        if os.path.normcase(rel) not in src_dir_norm and path.exists():
            shutil.rmtree(path)

    return ApplyReport(dest=dest, copied=copied, removed=sorted(removed))


def apply_catalog_to_roots(
    source_apps: Path,
    roots: list[Path],
    *,
    allow_unpublished_source: bool = False,
) -> list[ApplyReport]:
    """
    Write the manager's apps tree to every other root.

    The source tree is skipped. Each destination keeps the same channel
    (``release`` or ``dev``) and loses files the source no longer has.
    """
    source_apps = source_apps.expanduser().resolve()
    if not source_apps.is_dir():
        raise NotADirectoryError(f"Папка каталога не найдена: {source_apps}")
    reports: list[ApplyReport] = []
    seen: set[Path] = set()
    for root in roots:
        dest = destination_apps_dir(Path(root), source_apps).resolve()
        if dest == source_apps or dest in seen:
            continue
        seen.add(dest)
        reports.append(
            mirror_apps_tree(
                source_apps,
                dest,
                allow_unpublished_source=allow_unpublished_source,
            )
        )
    return reports


def _has_catalog_payload(apps: Path) -> bool:
    return channel_is_published(apps)


def iter_channel_apps(root: Path) -> list[Path]:
    root = root.expanduser().resolve()
    found: list[Path] = []
    for channel in CHANNELS:
        apps = root / channel / "apps"
        if apps.is_dir():
            found.append(apps)
    return found


def apply_appstore_root(
    source_root: Path,
    dest_roots: list[Path],
    *,
    skip_channels: list[str] | tuple[str, ...] | set[str] | None = None,
) -> list[ApplyReport]:
    """
    Mirror every channel that already has a catalog onto ``dest_roots``.

    An empty ``dev`` next to a filled ``release`` is left untouched, so
    connecting the second folder does not wipe a channel the manager has
    not published. ``skip_channels`` is the user's hold: those channels stay
    as they are on the destination.
    """
    source_root = source_root.expanduser().resolve()
    if not source_root.is_dir():
        raise NotADirectoryError(f"Папка AppStore не найдена: {source_root}")
    skipped = {item for item in (skip_channels or ()) if item in CHANNELS}
    reports: list[ApplyReport] = []
    for apps in iter_channel_apps(source_root):
        channel = channel_of_apps_dir(apps)
        if channel in skipped:
            continue
        if _has_catalog_payload(apps):
            reports.extend(apply_catalog_to_roots(apps, dest_roots))
    return reports
