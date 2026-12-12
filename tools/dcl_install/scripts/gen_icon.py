#!/usr/bin/env python3
"""Regenerate DCLInstall launcher mipmaps: yellow italic DCL on black + gear.

Requires Pillow. From repo root or this folder:

    python3 tools/dcl_install/scripts/gen_icon.py
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent.parent
MASTER = HERE / "ic_launcher-playstore.png"
FONT = "/usr/share/fonts/truetype/noto/NotoSans-BoldItalic.ttf"
YELLOW = (250, 198, 27, 255)
SHADOW = (140, 78, 12, 255)
BLACK = (0, 0, 0, 255)

DENSITIES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}


def rounded_mask(size: tuple[int, int], radius: int) -> Image.Image:
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, size[0] - 1, size[1] - 1), radius=radius, fill=255
    )
    return mask


def draw_gear(draw: ImageDraw.ImageDraw, cx: int, cy: int, outer_r: int, color=YELLOW) -> None:
    hole_r = outer_r * 0.28
    tooth_len = outer_r * 0.28
    tooth_w = outer_r * 0.32
    draw.ellipse(
        (cx - outer_r * 0.85, cy - outer_r * 0.85, cx + outer_r * 0.85, cy + outer_r * 0.85),
        fill=color,
    )
    for i in range(8):
        angle = (2 * math.pi * i) / 8
        ca, sa = math.cos(angle), math.sin(angle)
        px, py = -sa, ca
        r0 = outer_r * 0.55
        r1 = outer_r + tooth_len * 0.15
        draw.polygon(
            [
                (cx + ca * r0 + px * tooth_w, cy + sa * r0 + py * tooth_w),
                (cx + ca * r1 + px * tooth_w * 0.7, cy + sa * r1 + py * tooth_w * 0.7),
                (cx + ca * r1 - px * tooth_w * 0.7, cy + sa * r1 - py * tooth_w * 0.7),
                (cx + ca * r0 - px * tooth_w, cy + sa * r0 - py * tooth_w),
            ],
            fill=color,
        )
    draw.ellipse((cx - hole_r, cy - hole_r, cx + hole_r, cy + hole_r), fill=BLACK)


def make_icon(size: int = 1024) -> Image.Image:
    radius = int(size * 0.22)
    mask = rounded_mask((size, size), radius)
    squircle = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    squircle.paste(Image.new("RGBA", (size, size), BLACK), mask=mask)

    font_size = int(size * 0.42)
    font = ImageFont.truetype(FONT, font_size)
    probe = ImageDraw.Draw(Image.new("RGBA", (size, size)))
    bbox = probe.textbbox((0, 0), "DCL", font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    while (tw > size * 0.82 or th > size * 0.55) and font_size > 10:
        font_size -= 4
        font = ImageFont.truetype(FONT, font_size)
        bbox = probe.textbbox((0, 0), "DCL", font=font)
        tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    x = (size - tw) // 2 - bbox[0]
    y = (size - th) // 2 - bbox[1] - int(size * 0.02)

    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    depth = max(2, size // 48)
    for i in range(depth, 0, -1):
        shade = (
            int(SHADOW[0] + (YELLOW[0] - SHADOW[0]) * (1 - i / depth) * 0.25),
            int(SHADOW[1] + (YELLOW[1] - SHADOW[1]) * (1 - i / depth) * 0.25),
            int(SHADOW[2] + (YELLOW[2] - SHADOW[2]) * (1 - i / depth) * 0.25),
            255,
        )
        draw.text((x + i, y + i), "DCL", font=font, fill=shade)
    draw.text((x, y), "DCL", font=font, fill=YELLOW)
    layer = layer.filter(ImageFilter.SMOOTH_MORE)
    out = Image.alpha_composite(squircle, layer)

    gear_layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gear_draw = ImageDraw.Draw(gear_layer)
    gr = int(size * 0.11)
    gx = int(size * 0.78)
    gy = int(size * 0.78)
    pad = int(gr * 1.35)
    gear_draw.ellipse((gx - pad, gy - pad, gx + pad, gy + pad), fill=(20, 16, 8, 230))
    draw_gear(gear_draw, gx, gy, gr)
    out = Image.alpha_composite(out, gear_layer)

    final = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    final.paste(out, mask=mask)
    return final


def main() -> None:
    icon = make_icon(1024)
    icon.save(MASTER, "PNG", optimize=True)
    for folder, px in DENSITIES.items():
        dest = HERE / "res" / folder / "ic_launcher.png"
        dest.parent.mkdir(parents=True, exist_ok=True)
        icon.resize((px, px), Image.Resampling.LANCZOS).save(dest, "PNG", optimize=True)
        print(dest)
    print(MASTER)


if __name__ == "__main__":
    main()
