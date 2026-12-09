#!/usr/bin/env python3
"""Unit checks for tools/tbox_climate_can_test.py (no HU / network)."""

from __future__ import annotations

import unittest

import tbox_climate_can_test as sut


SAMPLE_CATALOG = {
    "catalogVersion": 99,
    "actionTypes": [
        {
            "type": "can_command",
            "bus": "vehicle",
            "propertyId": 36,
            "label": "HVAC_POWER",
            "operations": ["set"],
            "write": {
                "kind": "binary",
                "options": [{"state": "off", "value": "off"}, {"state": "on", "value": "on"}],
            },
            "safety": "confirm",
        },
        {
            "type": "can_command",
            "bus": "vehicle",
            "propertyId": 38,
            "label": "HVAC_FAN_SPEED",
            "operations": ["set"],
            "write": {"kind": "number", "min": 0, "max": 7, "step": 1, "unit": "", "options": []},
            "safety": "confirm",
        },
        {
            "type": "can_command",
            "bus": "vehicle",
            "propertyId": 188,
            "label": "SEAT_HEAT_L",
            "operations": ["set"],
            "write": {
                "kind": "options",
                "options": [
                    {"state": "off", "value": "off"},
                    {"state": "lo", "value": "lo"},
                    {"state": "hi", "value": "hi"},
                ],
            },
            "safety": "confirm",
        },
        {
            "type": "can_command",
            "bus": "vehicle",
            "propertyId": 999,
            "label": "SENSOR_ONLY",
            "operations": ["set"],
            "write": None,
            "safety": "safe",
        },
        {
            "type": "can_command",
            "bus": "vehicle",
            "propertyId": 55,
            "label": "TRUNK",
            "operations": ["trunk_pulse"],
            "write": {
                "kind": "pulse",
                "options": [
                    {"state": "open", "value": "open"},
                    {"state": "close", "value": "close"},
                ],
            },
            "safety": "confirm",
        },
        {
            "type": "can_command",
            "bus": "audio",
            "propertyId": 1,
            "label": "VOLUME",
            "operations": ["set"],
            "write": {"kind": "number", "min": 0, "max": 31, "step": 1, "unit": "", "options": []},
            "safety": "safe",
        },
        {"type": "delay", "safety": "safe"},
    ],
}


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
        commands = sut.resolve_preset_commands("power_on_fan_face")
        actions = sut.build_actions(commands, [], gap_ms=1500)
        kinds = [a["type"] for a in actions]
        self.assertEqual(kinds.count("can_command"), 5)
        self.assertEqual(kinds.count("delay"), 4)

    def test_dry_run_uses_full(self) -> None:
        dry = sut.resolve_preset_commands("dry_run")
        self.assertEqual(len(dry), len(sut.PRESET_FULL))

    def test_sync_hint_matches_docs(self) -> None:
        self.assertIn("2=on", sut.VALUE_HINTS[94])
        self.assertIn("1=off", sut.VALUE_HINTS[94])

    def test_all_can_skips_null_and_pulse_by_default(self) -> None:
        commands = sut.build_all_can_commands(SAMPLE_CATALOG, include_pulse=False)
        keys = {(c["bus"], c["propertyId"], c["value"]) for c in commands}
        self.assertIn(("vehicle", 36, "off"), keys)
        self.assertIn(("vehicle", 36, "on"), keys)
        self.assertEqual(
            [c["value"] for c in commands if c["propertyId"] == 38],
            list(range(0, 8)),
        )
        self.assertIn(("vehicle", 188, "lo"), keys)
        self.assertTrue(any(c["bus"] == "audio" and c["propertyId"] == 1 for c in commands))
        self.assertFalse(any(c["propertyId"] == 999 for c in commands))
        self.assertFalse(any(c["propertyId"] == 55 for c in commands))

    def test_all_can_include_pulse(self) -> None:
        commands = sut.build_all_can_commands(SAMPLE_CATALOG, include_pulse=True)
        pulse = [c for c in commands if c["propertyId"] == 55]
        self.assertEqual(len(pulse), 2)
        self.assertEqual(pulse[0]["operation"], "trunk_pulse")
        self.assertEqual({c["value"] for c in pulse}, {"open", "close"})

    def test_parse_send_with_bus(self) -> None:
        cmd = sut.parse_send("audio:1=10")
        self.assertEqual(cmd["bus"], "audio")
        self.assertEqual(cmd["propertyId"], 1)
        self.assertEqual(cmd["value"], 10)

    def test_number_samples_wide_range(self) -> None:
        # Wide range → min / mid / max only (not every degree).
        values = sut._number_sample_values(
            {"kind": "number", "min": 160, "max": 300, "step": 5},
        )
        self.assertEqual(values, [160, 230, 300])


if __name__ == "__main__":
    unittest.main()
