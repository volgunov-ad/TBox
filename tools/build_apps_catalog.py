#!/usr/bin/env python3
"""
Собрать apps/catalog.json из папок apps/<id>/version.json + overlay метаданных.

Ожидаемая раскладка AppStore share (см. docs/APP_STORE_PLAN_RU.md):

  AppStore/release/apps/   — карточки (meta, icon, files) + dual-write catalog.json
  AppStore/dev/apps/       — version.json / changelog / APK; catalog.json копируется
      mqtt/version.json
      …
      catalog.meta.json   # только release — источник витрины

Public key: https://disk.yandex.ru/d/KDaHLxbFtPAjYA
Зеркало:   https://cloud.mail.ru/public/o49B/3BR5ZvGXA

GUI для наполнения: tools/appstore_manager/ (Запуск.cmd).

Пример:

  python tools/build_apps_catalog.py --apps-dir /path/to/AppStore/release/apps
  python tools/build_apps_catalog.py --apps-dir /path/to/AppStore/release/apps --write
  python tools/build_apps_catalog.py --root /path/to/AppStore --migrate
  python tools/build_apps_catalog.py --root /path/to/AppStore --migrate --write
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

_MANAGER = Path(__file__).resolve().parent / "appstore_manager"
if str(_MANAGER) not in sys.path:
    sys.path.insert(0, str(_MANAGER))

from appstore_catalog import (  # noqa: E402
    build_catalog,
    migrate_legacy_catalog,
    migrate_store_channels,
    resolve_appstore_root,
    write_catalog,
    write_dual_catalogs,
)


def main() -> int:
    parser = argparse.ArgumentParser(description="Build apps/catalog.json")
    parser.add_argument(
        "--apps-dir",
        type=Path,
        help="Path to release/apps (or bare apps). Prefer --root for dual-write.",
    )
    parser.add_argument(
        "--root",
        type=Path,
        help="AppStore root (has release/ and dev/). Dual-writes catalog.json.",
    )
    parser.add_argument(
        "--write",
        action="store_true",
        help="Write catalog.json / apply migration to disk (default: print only)",
    )
    parser.add_argument(
        "--migrate",
        action="store_true",
        help=(
            "Run channel/legacy migration (incl. fill blank titleEn/summaryEn "
            "from title/summary). Without --write this is a dry-run "
            "(report only, no file changes). With --write applies migration."
        ),
    )
    args = parser.parse_args()
    if args.root is None and args.apps_dir is None:
        print("error: pass --root or --apps-dir", file=sys.stderr)
        return 1

    root: Path | None = None
    apps_dir: Path | None = None
    if args.root is not None:
        root = args.root.expanduser().resolve()
        if not root.is_dir():
            print(f"error: not a directory: {root}", file=sys.stderr)
            return 1
        apps_dir = root / "release" / "apps"
    else:
        apps_dir = args.apps_dir.expanduser().resolve()
        if not apps_dir.is_dir():
            print(f"error: not a directory: {apps_dir}", file=sys.stderr)
            return 1
        root = resolve_appstore_root(apps_dir)

    if args.migrate:
        # --migrate alone = dry-run; --migrate --write = apply.
        dry_run = not args.write
        if root is not None:
            report = migrate_store_channels(root, dry_run=dry_run)
        else:
            report = migrate_legacy_catalog(apps_dir, dry_run=dry_run)
        for line in report.summary_lines():
            print(line, file=sys.stderr)
        if dry_run:
            print(
                "hint: re-run with --migrate --write to apply these changes",
                file=sys.stderr,
            )
        elif root is not None:
            out = root / "release" / "apps" / "catalog.json"
            if out.is_file():
                catalog = json.loads(out.read_text(encoding="utf-8"))
                print(
                    f"wrote {out} (+dev dual-write, {len(catalog['apps'])} apps)",
                    file=sys.stderr,
                )
            return 0
        else:
            out = apps_dir / "catalog.json"
            if out.is_file():
                catalog = json.loads(out.read_text(encoding="utf-8"))
                print(f"wrote {out} ({len(catalog['apps'])} apps)", file=sys.stderr)
            return 0

    if args.write:
        if root is not None:
            out, _dev = write_dual_catalogs(root)
            catalog = json.loads(out.read_text(encoding="utf-8"))
            print(
                f"wrote {out} (+dev dual-write, {len(catalog['apps'])} apps)",
                file=sys.stderr,
            )
        else:
            out = write_catalog(apps_dir)
            catalog = json.loads(out.read_text(encoding="utf-8"))
            print(f"wrote {out} ({len(catalog['apps'])} apps)", file=sys.stderr)
    else:
        catalog_apps = apps_dir if apps_dir is not None else root / "release" / "apps"
        if not catalog_apps.is_dir():
            print(f"error: not a directory: {catalog_apps}", file=sys.stderr)
            return 1
        catalog = build_catalog(catalog_apps)
        sys.stdout.write(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
