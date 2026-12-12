"""Generate LVGL 9 Montserrat fonts that include Russian letters.

Coverage (bpp 4, uncompressed):
  U+0020-U+007F  basic Latin
  U+00B0         degree sign
  U+0401, U+0451 Yo
  U+0410-U+044F  Russian alphabet

Sizes match the climate UI: 16, 20, 24, 32, 48.
"""

import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TTF = Path(__file__).resolve().parent / "Montserrat-Medium.ttf"
OUT_DIR = ROOT / "main" / "ui" / "fonts"
NPX = Path(r"C:\Program Files\nodejs\npx.CMD")
RANGES = "0x20-0x7F,0xB0,0x401,0x410-0x44F,0x451"
SIZES = (16, 20, 24, 32, 48)

# Same TTF and px as the LVGL 9.6 built-in Montserrat metrics.
CAP_X = {
    16: (11, 8),
    20: (14, 11),
    24: (17, 13),
    32: (22, 17),
    48: (34, 25),
}

INSERT = """\
#if LV_VERSION_CHECK(9, 6, 0) || LVGL_VERSION_MAJOR >= 10
    .cap_height = {cap},           /*Cap height of the font*/
    .x_height = {x},               /*x-height of the font*/
#endif
"""

STATIC = """\
#if LV_VERSION_CHECK(9, 3, 0)
    .static_bitmap = 1,    /*Bitmaps are stored as const so they are always static if not compressed */
#endif
"""


def patch(text: str, size: int) -> str:
    text = text.replace(
        '#ifdef LV_LVGL_H_INCLUDE_SIMPLE\n#include "lvgl.h"\n#else\n#include "lvgl/lvgl.h"\n#endif',
        '#include "lvgl.h"',
    )
    cap, xh = CAP_X[size]
    anchor = "    .base_line ="
    idx = text.find(anchor)
    if idx < 0:
        raise SystemExit(f"size {size}: base_line field missing")
    line_end = text.find("\n", idx)
    text = text[: line_end + 1] + INSERT.format(cap=cap, x=xh) + text[line_end + 1 :]
    dsc = "    .dsc = &font_dsc"
    at = text.find(dsc)
    if at < 0:
        raise SystemExit(f"size {size}: dsc field missing")
    text = text[:at] + STATIC + text[at:]
    return text


def main() -> int:
    if not TTF.is_file():
        raise SystemExit(f"missing {TTF}")
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for size in SIZES:
        name = f"lv_font_montserrat_{size}_cyr"
        out = OUT_DIR / f"{name}.c"
        cmd = [
            str(NPX),
            "--yes",
            "lv_font_conv",
            "--bpp",
            "4",
            "--size",
            str(size),
            "--no-compress",
            "--no-prefilter",
            "--force-fast-kern-format",
            "--font",
            str(TTF),
            "-r",
            RANGES,
            "--format",
            "lvgl",
            "--lv-font-name",
            name,
            "-o",
            str(out),
        ]
        print(" ".join(cmd), flush=True)
        subprocess.check_call(cmd)
        text = out.read_text(encoding="utf-8")
        out.write_text(patch(text, size), encoding="utf-8", newline="\n")
        print(f"{out.name}: {out.stat().st_size} bytes", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
