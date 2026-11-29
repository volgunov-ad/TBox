#!/usr/bin/env python3
"""Unit tests for tools/appstore_manager/icon_preview.py (stdlib)."""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools" / "appstore_manager"))

from icon_preview import (  # noqa: E402
    PILLOW_INSTALL_HINT,
    needs_pillow,
    preview_note,
    subsample_factor,
)


class IconPreviewTest(unittest.TestCase):
    def test_tk_draws_png_and_gif_without_pillow(self) -> None:
        self.assertFalse(needs_pillow(Path("icon.png")))
        self.assertFalse(needs_pillow(Path("ICON.PNG")))
        self.assertFalse(needs_pillow(Path("icon.gif")))
        self.assertTrue(needs_pillow(Path("icon.webp")))
        self.assertTrue(needs_pillow(Path("icon.jpg")))
        self.assertTrue(needs_pillow(Path("icon.jpeg")))

    def test_subsample_factor_fits_the_box(self) -> None:
        self.assertEqual(subsample_factor(192, 192, 96), 2)
        self.assertEqual(subsample_factor(192, 192, 20), 10)
        self.assertEqual(subsample_factor(512, 256, 96), 6)
        self.assertEqual(subsample_factor(48, 48, 96), 1)
        self.assertEqual(subsample_factor(0, 0, 96), 1)
        self.assertEqual(subsample_factor(192, 192, 0), 1)
        for side in (17, 96, 97, 191, 192, 432):
            factor = subsample_factor(side, side, 24)
            self.assertLessEqual(-(-side // factor), 24)

    def test_preview_note_only_when_pillow_is_missing(self) -> None:
        note = preview_note(Path("icon.webp"), pillow_available=False)
        self.assertIsNotNone(note)
        self.assertIn("WEBP", note)
        self.assertIn(PILLOW_INSTALL_HINT, note)
        self.assertIsNone(preview_note(Path("icon.webp"), pillow_available=True))
        self.assertIsNone(preview_note(Path("icon.png"), pillow_available=False))


if __name__ == "__main__":
    unittest.main()
