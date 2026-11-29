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
    )


def save_manager_settings(settings: ManagerSettings, path: Path | None = None) -> Path:
    settings_path = Path(path) if path is not None else default_settings_path()
    settings_path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "yandexRoot": settings.yandex_root,
        "mailRoot": settings.mail_root,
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


def destination_apps_dir(root: Path, source_apps: Path) -> Path:
    """
    Map an AppStore root to the apps dir that corresponds to source_apps.

    ``.../release/apps`` is written to ``<root>/release/apps``. A root that
    already is an ``apps`` directory (or a bare folder used as one) is the
    destination itself.
    """
    root = root.expanduser().resolve()
    source_apps = source_apps.expanduser().resolve()
    channel = channel_of_apps_dir(source_apps)
    if channel is not None and root.name != "apps" and root != source_apps:
        return root / channel / "apps"
    return root


def _files_by_rel(root: Path) -> dict[str, Path]:
    if not root.is_dir():
        return {}
    out: dict[str, Path] = {}
    for path in root.rglob("*"):
        if path.is_file():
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


def _same_file(left: Path, right: Path) -> bool:
    try:
        if left.stat().st_size != right.stat().st_size:
            return False
    except OSError:
        return False
    return sha256_file(left) == sha256_file(right)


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


def mirror_apps_tree(source: Path, dest: Path) -> ApplyReport:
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

    src_files = _files_by_rel(source)
    src_dirs = _dirs_by_rel(source)
    dest_files = _files_by_rel(dest)
    if not src_files and dest_files:
        raise RuntimeError(
            f"Папка каталога пуста ({source}). Вторая папка не очищена: {dest}",
        )

    dest.mkdir(parents=True, exist_ok=True)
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
    for rel, path in list(_files_by_rel(dest).items()):
        if rel not in src_files:
            path.unlink()
            removed.append(rel)

    for path in sorted(
        (p for p in dest.rglob("*") if p.is_dir()),
        key=lambda item: len(item.parts),
        reverse=True,
    ):
        rel = path.relative_to(dest).as_posix()
        if rel not in src_dirs and path.exists():
            shutil.rmtree(path)

    return ApplyReport(dest=dest, copied=copied, removed=sorted(removed))


def apply_catalog_to_roots(source_apps: Path, roots: list[Path]) -> list[ApplyReport]:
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
        reports.append(mirror_apps_tree(source_apps, dest))
    return reports


def _has_catalog_payload(apps: Path) -> bool:
    if not apps.is_dir():
        return False
    if (apps / "catalog.meta.json").is_file() or (apps / "catalog.json").is_file():
        return True
    for child in apps.iterdir():
        if child.is_dir() and (child / "version.json").is_file():
            return True
    return False


def iter_channel_apps(root: Path) -> list[Path]:
    root = root.expanduser().resolve()
    found: list[Path] = []
    for channel in CHANNELS:
        apps = root / channel / "apps"
        if apps.is_dir():
            found.append(apps)
    return found


def apply_appstore_root(source_root: Path, dest_roots: list[Path]) -> list[ApplyReport]:
    """
    Mirror every channel that already has a catalog onto ``dest_roots``.

    An empty ``dev`` next to a filled ``release`` is left untouched, so
    connecting the second folder does not wipe a channel the manager has
    not published.
    """
    source_root = source_root.expanduser().resolve()
    if not source_root.is_dir():
        raise NotADirectoryError(f"Папка AppStore не найдена: {source_root}")
    reports: list[ApplyReport] = []
    channels = iter_channel_apps(source_root)
    if channels:
        for apps in channels:
            if _has_catalog_payload(apps):
                reports.extend(apply_catalog_to_roots(apps, dest_roots))
        return reports
    if _has_catalog_payload(source_root):
        reports.extend(apply_catalog_to_roots(source_root, dest_roots))
    return reports
