#!/usr/bin/env python3
"""Unit checks for tools/tbox_climate_can_test.py (no HU / network)."""

from __future__ import annotations

import unittest

import tbox_climate_can_test as sut


class ClimateCanTestPresetTest(unittest.TestCase):
    def test_full_covers_all_hvac_ids(self) -> None:
        ids = {cmd["propertyId"] for cmd in sut.PRESET_FULL}
        self.assertEqual(ids, set(sut.HVAC_LABELS))

    def test_full_includes_fan_ladder_and_blow_modes(self) -> None:
        fans = [c["value"] for c in sut.PRESET_FULL if c["propertyId"] == 38]
        modes = [c["value"] for c in sut.PRESET_FULL if c["propertyId"] == 40]
        self.assertEqual(fans, list(range(0, 8)))
        self.assertEqual(modes.count(1), 2)  # cycle ends back on face
        self.assertEqual(sorted(set(modes)), [1, 2, 3, 4, 5])

    def test_short_preset_unchanged(self) -> None:
        self.assertEqual(
            [(c["propertyId"], c["value"]) for c in sut.PRESET_POWER_ON_FAN_FACE],
            [(36, 2), (37, 220), (38, 3), (40, 1), (39, 2)],
        )

    def test_build_actions_inserts_gaps(self) -> None:
        actions = sut.build_actions("power_on_fan_face", [], gap_ms=1500)
        kinds = [a["type"] for a in actions]
        self.assertEqual(kinds.count("can_command"), 5)
        self.assertEqual(kinds.count("delay"), 4)

    def test_dry_run_uses_full(self) -> None:
        dry = sut.resolve_preset_commands("dry_run")
        self.assertEqual(len(dry), len(sut.PRESET_FULL))

    def test_sync_hint_matches_docs(self) -> None:
        self.assertIn("2=on", sut.VALUE_HINTS[94])
        self.assertIn("1=off", sut.VALUE_HINTS[94])


if __name__ == "__main__":
    unittest.main()
