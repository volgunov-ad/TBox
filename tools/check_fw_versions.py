#!/usr/bin/env python3
"""Fail when ESP32 firmware versions and changelogs drift apart.

    python tools/check_fw_versions.py
    python tools/check_fw_versions.py --base origin/preRelease

Always: the top Changelog.dm block matches the #define version string.
With --base: a new version string must be a higher semver than the base ref.
"""

from __future__ import annotations

import argparse
import subprocess
import sys
from pathlib import Path

from fw_releases import (
    FIRMWARES,
    ROOT,
    changelog_error,
    parse_version,
    read_version,
    version_bump_error,
)


def git_show(root: Path, ref: str, path: str) -> str | None:
    result = subprocess.run(
        ["git", "show", f"{ref}:{path}"],
        cwd=root,
        capture_output=True,
        text=True,
        encoding="utf-8",
    )
    if result.returncode != 0:
        return None
    return result.stdout


def check(root: Path = ROOT, base_ref: str | None = None) -> list[str]:
    errors: list[str] = []
    for fw in FIRMWARES:
        try:
            version_name = read_version(root, fw)
        except ValueError as error:
            errors.append(str(error))
            continue
        changelog_path = root / fw.changelog
        if not changelog_path.is_file():
            errors.append(f"{fw.key}: missing {fw.changelog}")
            continue
        message = changelog_error(
            fw,
            version_name,
            changelog_path.read_text(encoding="utf-8"),
        )
        if message:
            errors.append(message)
        if base_ref is None:
            continue
        base_text = git_show(root, base_ref, fw.version_file)
        if base_text is None:
            continue
        try:
            base_version = parse_version(fw, base_text)
        except ValueError:
            continue
        message = version_bump_error(fw, base_version, version_name, base_ref)
        if message:
            errors.append(message)
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", help="git ref to compare versions against, e.g. origin/preRelease")
    args = parser.parse_args()
    if args.base and git_show(ROOT, args.base, "firmware/esp32-companion/main/protocol.h") is None:
        print(f"git ref {args.base!r} not found (fetch it first)", file=sys.stderr)
        return 2
    errors = check(base_ref=args.base)
    if errors:
        for error in errors:
            print(error, file=sys.stderr)
        return 1
    against = f", version not behind {args.base}" if args.base else ""
    print(f"OK: {len(FIRMWARES)} firmwares, changelog header matches version{against}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
