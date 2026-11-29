"""
Icon preview helpers for the AppStore manager (stdlib only, no tkinter).

Tk 8.6 decodes PNG and GIF by itself. WebP and JPEG need Pillow, which stays
optional: without it the manager shows those icons as a file name plus a hint.
"""

from __future__ import annotations

from pathlib import Path

PILLOW_INSTALL_HINT = "py -3 -m pip install pillow"
TK_NATIVE_SUFFIXES = (".png", ".gif")


def needs_pillow(path: Path) -> bool:
    return path.suffix.lower() not in TK_NATIVE_SUFFIXES


def subsample_factor(width: int, height: int, max_px: int) -> int:
    """Smallest integer step for Tk `PhotoImage.subsample` that fits `max_px`."""
    side = max(width, height)
    if side <= 0 or max_px <= 0:
        return 1
    return max(1, -(-side // max_px))


def preview_note(path: Path, pillow_available: bool) -> str | None:
    """Text shown next to the icon name when the picture cannot be drawn."""
    if needs_pillow(path) and not pillow_available:
        return f"для {path.suffix.lstrip('.').upper()} нужен Pillow: {PILLOW_INSTALL_HINT}"
    return None
