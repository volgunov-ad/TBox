#!/usr/bin/env python3
"""ESP32 firmware catalog: version #define path and Changelog.dm."""

from __future__ import annotations

import re
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

VERSION_HEADER_RE = re.compile(r"^\d+\.\d+(?:\.\d+)*$")


@dataclass(frozen=True)
class FirmwareRelease:
    key: str
    title: str
    version_file: str
    version_define: str
    changelog: str


FIRMWARES: tuple[FirmwareRelease, ...] = (
    FirmwareRelease(
        "esp32-companion",
        "ESP32 Companion",
        "firmware/esp32-companion/main/protocol.h",
        "ESP_COMPANION_FW_VERSION",
        "firmware/esp32-companion/Changelog.dm",
    ),
    FirmwareRelease(
        "esp32-climate-display",
        "ESP32 Climate Display",
        "firmware/esp32-climate-display/main/companion_link.h",
        "CLIMATE_FW_VERSION",
        "firmware/esp32-climate-display/Changelog.dm",
    ),
    FirmwareRelease(
        "esp32-relay",
        "ESP32 Relay",
        "firmware/esp32-relay/main/relay_version.h",
        "RELAY_FW_VERSION",
        "firmware/esp32-relay/Changelog.dm",
    ),
)


def _define_re(name: str) -> re.Pattern[str]:
    return re.compile(rf'^\s*#\s*define\s+{re.escape(name)}\s+"([^"]+)"\s*$', re.M)


def parse_version(fw: FirmwareRelease, text: str) -> str:
    match = _define_re(fw.version_define).search(text)
    if not match:
        raise ValueError(f"{fw.key}: {fw.version_define} not found in {fw.version_file}")
    version = match.group(1).strip()
    if not VERSION_HEADER_RE.fullmatch(version):
        raise ValueError(f"{fw.key}: version {version!r} is not semver-like")
    return version


def read_version(root: Path, fw: FirmwareRelease) -> str:
    path = root / fw.version_file
    if not path.is_file():
        raise ValueError(f"{fw.key}: missing {fw.version_file}")
    return parse_version(fw, path.read_text(encoding="utf-8"))


def version_headers(changelog_text: str) -> list[str]:
    return [
        line.strip()
        for line in changelog_text.splitlines()
        if VERSION_HEADER_RE.fullmatch(line.strip())
    ]


def changelog_error(fw: FirmwareRelease, version_name: str, changelog_text: str) -> str | None:
    if not version_name.strip():
        return f"{fw.key}: version is empty"
    headers = version_headers(changelog_text)
    if not headers:
        return f"{fw.key}: no version header in {fw.changelog}"
    if headers[0] != version_name:
        return (
            f"{fw.key}: {fw.changelog} starts with {headers[0]!r}, "
            f"version file has {version_name!r}"
        )
    if headers.count(version_name) != 1:
        return f"{fw.key}: version {version_name} appears {headers.count(version_name)} times in {fw.changelog}"
    return None


def parse_semver(version: str) -> tuple[int, ...]:
    return tuple(int(part) for part in version.split("."))


def version_bump_error(fw: FirmwareRelease, base: str, current: str, base_ref: str) -> str | None:
    if current == base:
        return None
    try:
        if parse_semver(current) <= parse_semver(base):
            return (
                f"{fw.key}: version {base!r} -> {current!r} must increase "
                f"({base_ref})"
            )
    except ValueError:
        return f"{fw.key}: cannot compare versions {base!r} and {current!r}"
    return None
