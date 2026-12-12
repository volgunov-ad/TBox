#!/usr/bin/env python3
"""Unit tests for tools/check_fw_versions.py / fw_releases.py."""

from __future__ import annotations

import unittest

from fw_releases import (
    FIRMWARES,
    changelog_error,
    parse_semver,
    parse_version,
    version_bump_error,
)
from check_fw_versions import check


class FirmwareCatalogTest(unittest.TestCase):
    def test_three_firmwares(self) -> None:
        self.assertEqual(
            {fw.key for fw in FIRMWARES},
            {"esp32-companion", "esp32-climate-display", "esp32-relay"},
        )

    def test_repo_ok(self) -> None:
        self.assertEqual(check(), [])


class ChangelogHeaderTest(unittest.TestCase):
    def test_header_must_match(self) -> None:
        fw = FIRMWARES[0]
        self.assertIsNone(changelog_error(fw, "0.1.0", "# x\n\n0.1.0\n1. A.\n"))
        self.assertIn(
            "starts with",
            changelog_error(fw, "0.1.0", "# x\n\n0.2.0\n1. A.\n") or "",
        )


class SemverBumpTest(unittest.TestCase):
    def test_parse(self) -> None:
        self.assertEqual(parse_semver("0.14.2"), (0, 14, 2))

    def test_must_increase(self) -> None:
        fw = FIRMWARES[0]
        self.assertIsNone(version_bump_error(fw, "0.2.0", "0.2.1", "base"))
        self.assertIsNone(version_bump_error(fw, "0.2.0", "0.2.0", "base"))
        self.assertIn("must increase", version_bump_error(fw, "0.2.1", "0.2.0", "base") or "")


class DefineParseTest(unittest.TestCase):
    def test_define(self) -> None:
        fw = FIRMWARES[0]
        text = '#define ESP_COMPANION_FW_VERSION "0.14.2"\n'
        self.assertEqual(parse_version(fw, text), "0.14.2")


if __name__ == "__main__":
    unittest.main()
