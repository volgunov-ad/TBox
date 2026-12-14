#!/usr/bin/env python3
"""Generate KiCad 8 project for ESP32-P4 companion carrier (stdlib only)."""
from __future__ import annotations

import json
from pathlib import Path
from textwrap import dedent

ROOT = Path(__file__).resolve().parent
LIB = ROOT / "libs"
PRETTY = LIB / "companion_carrier.pretty"


def write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text.lstrip("\n") if text.startswith("\n") else text, encoding="utf-8")
    print("wrote", path.relative_to(ROOT), path.stat().st_size)


def footprint_pth_1x(name: str, pins: list[str], pitch: float = 2.54) -> str:
    n = len(pins)
    lines = [
        f'(footprint "{name}"',
        "\t(version 20240108)",
        '\t(generator "companion_carrier")',
        '\t(generator_version "1.0")',
        '\t(layer "F.Cu")',
        '\t(descr "Carrier PTH header")',
        "\t(attr through_hole)",
    ]
    # silk outline
    w = (n - 1) * pitch + 2.54
    x0 = -(n - 1) * pitch / 2
    lines += [
        f'\t(fp_line (start {x0 - 1.27:.3f} -1.6) (end {x0 + (n - 1) * pitch + 1.27:.3f} -1.6) (stroke (width 0.12) (type solid)) (layer "F.SilkS"))',
        f'\t(fp_line (start {x0 - 1.27:.3f} 1.6) (end {x0 + (n - 1) * pitch + 1.27:.3f} 1.6) (stroke (width 0.12) (type solid)) (layer "F.SilkS"))',
        f'\t(fp_text reference "REF**" (at 0 -2.8 unlocked) (layer "F.SilkS") (effects (font (size 1 1) (thickness 0.15))))',
        f'\t(fp_text value "{name}" (at 0 2.8 unlocked) (layer "F.Fab") (effects (font (size 1 1) (thickness 0.15))))',
    ]
    for i, label in enumerate(pins):
        x = x0 + i * pitch
        num = i + 1
        lines.append(
            f'\t(pad "{num}" thru_hole circle (at {x:.3f} 0) (size 1.7 1.7) (drill 1.0)'
            f' (layers "*.Cu" "*.Mask") (remove_unused_layers no))'
        )
        lines.append(
            f'\t(fp_text user "{label}" (at {x:.3f} -2.1 unlocked) (layer "F.SilkS")'
            f' (effects (font (size 0.7 0.7) (thickness 0.1))))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_pth_2x20() -> str:
    """Female socket for Waveshare ESP32-P4-WIFI6-DB-M 2×20 headers.
    Row pitch 17.78 mm, pin pitch 2.54 mm (from Waveshare size drawing).
    Pin1 = VBUS (top/J1), Pin21 = GPIO52 side (bottom/J2) per Waveshare pinout JPEG.
    """
    pitch = 2.54
    row_y = 17.78 / 2
    # 20 pins per row; pin1 at left of top row when USB is to the left of DB
    x0 = -(19) * pitch / 2
    top = [
        "VBUS", "VSYS", "GND", "EN", "3V3", "IO20", "IO21", "GND", "IO22", "IO23",
        "RUN", "IO26", "GND", "IO27", "IO32", "IO33", "IO46", "GND", "IO47", "IO48",
    ]
    bot = [
        "IO52", "IO51", "GND", "IO31", "IO30", "IO29", "IO28", "GND", "IO50", "IO49",
        "IO5", "IO4", "GND", "IO3", "IO2", "SCL8", "SDA7", "GND", "DM24", "DP25",
    ]
    lines = [
        '(footprint "ESP32_P4_WIFI6_DB_M_Socket"',
        "\t(version 20240108)",
        '\t(generator "companion_carrier")',
        '\t(layer "F.Cu")',
        '\t(descr "2x20 2.54mm socket for Waveshare ESP32-P4-WIFI6-DB-M")',
        "\t(attr through_hole)",
        '\t(fp_text reference "U1" (at 0 -12 unlocked) (layer "F.SilkS") (effects (font (size 1.2 1.2) (thickness 0.15))))',
        '\t(fp_text value "P4-DB-M" (at 0 12 unlocked) (layer "F.Fab") (effects (font (size 1 1) (thickness 0.15))))',
        # board outline approx 70 x 25 (antenna overhang ignored on carrier cutout)
        '\t(fp_rect (start -36 -12.5) (end 36 12.5) (stroke (width 0.15) (type solid)) (fill none) (layer "Dwgs.User"))',
        '\t(fp_text user "USB→" (at -33 0 unlocked) (layer "F.SilkS") (effects (font (size 1 1) (thickness 0.12))))',
    ]
    for i, lab in enumerate(top):
        x = x0 + i * pitch
        n = i + 1
        lines.append(
            f'\t(pad "{n}" thru_hole {"rect" if n == 1 else "circle"} (at {x:.3f} {-row_y:.3f}) '
            f'(size {"1.8 1.8" if n == 1 else "1.7 1.7"}) (drill 1.0) (layers "*.Cu" "*.Mask"))'
        )
        lines.append(
            f'\t(fp_text user "{lab}" (at {x:.3f} {-row_y - 2.2:.3f} 90 unlocked) (layer "F.SilkS")'
            f' (effects (font (size 0.55 0.55) (thickness 0.08))))'
        )
    for i, lab in enumerate(bot):
        x = x0 + i * pitch
        n = 21 + i
        lines.append(
            f'\t(pad "{n}" thru_hole circle (at {x:.3f} {row_y:.3f}) (size 1.7 1.7) (drill 1.0)'
            f' (layers "*.Cu" "*.Mask"))'
        )
        lines.append(
            f'\t(fp_text user "{lab}" (at {x:.3f} {row_y + 2.2:.3f} 90 unlocked) (layer "F.SilkS")'
            f' (effects (font (size 0.55 0.55) (thickness 0.08))))'
        )
    # mounting holes ~54.16 x 18.25
    for x, y in [(-27.08, -9.125), (27.08, -9.125), (-27.08, 9.125), (27.08, 9.125)]:
        lines.append(
            f'\t(pad "" np_thru_hole circle (at {x:.3f} {y:.3f}) (size 2.5 2.5) (drill 2.2)'
            f' (layers "*.Cu" "*.Mask"))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_nsd15() -> str:
    # Mean Well NSD15 SIP: 50.8 x 25.4 x 10.2 mm; 6 pins @ 2.54
    # Pin order (SPEC): 1 +Vin, 2 -Vin, 3 CTRL, 4 +Vout, 5 -Vout, 6 TRIM
    pins = ["+Vin", "-Vin", "CTRL", "+Vout", "-Vout", "TRIM"]
    pitch = 2.54
    x0 = 0
    lines = [
        '(footprint "NSD15_12S5"',
        "\t(version 20240108)",
        '\t(generator "companion_carrier")',
        '\t(layer "F.Cu")',
        '\t(descr "Mean Well NSD15 SIP 50.8x25.4")',
        "\t(attr through_hole)",
        '\t(fp_rect (start -2 -3) (end 52.8 28.4) (stroke (width 0.15) (type solid)) (fill none) (layer "F.SilkS"))',
        '\t(fp_text reference "U2" (at 25 -4.5) (layer "F.SilkS") (effects (font (size 1 1) (thickness 0.15))))',
        '\t(fp_text value "NSD15-12S5" (at 25 30) (layer "F.Fab") (effects (font (size 1 1) (thickness 0.15))))',
    ]
    for i, lab in enumerate(pins):
        x = x0 + i * pitch
        n = i + 1
        shape = "rect" if n == 1 else "circle"
        lines.append(
            f'\t(pad "{n}" thru_hole {shape} (at {x:.3f} 0) (size 1.9 1.9) (drill 1.1)'
            f' (layers "*.Cu" "*.Mask"))'
        )
        lines.append(
            f'\t(fp_text user "{lab}" (at {x:.3f} -2.2 90) (layer "F.SilkS")'
            f' (effects (font (size 0.7 0.7) (thickness 0.1))))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_sim7600() -> str:
    # Waveshare SIM7600G-H: 38.8 x 42.0 mm; castellated / dual headers
    # We expose a practical carrier connector: VIN, GND, USB_D+, USB_D-, PWK, RST, FLT, VIO
    pins = ["VIN", "GND", "USB_DP", "USB_DN", "PWK", "RST", "FLT", "VIO"]
    return footprint_pth_1x("SIM7600G_H_Conn", pins)


def footprint_um980() -> str:
    # AE breakout harness JST 6P: 5V, RX3, TX3, RTK, EVT, GND
    # Also provide mounting outline ~40x40
    pins = ["5V", "RX3", "TX3", "RTK", "EVT", "GND"]
    body = footprint_pth_1x("UM980_JST6", pins)
    # add outline note via second footprint file
    return body.replace(
        '(footprint "UM980_JST6"',
        '(footprint "UM980_JST6"',
    )


def footprint_um980_mount() -> str:
    return dedent(
        """\
        (footprint "UM980_Breakout_Mount"
        \t(version 20240108)
        \t(generator "companion_carrier")
        \t(layer "F.Cu")
        \t(descr "Outline+holes for AE Unicore UM980 breakout ~40x40")
        \t(attr through_hole)
        \t(fp_rect (start -20 -20) (end 20 20) (stroke (width 0.15) (type solid)) (fill none) (layer "Dwgs.User"))
        \t(fp_text reference "U4" (at 0 -22) (layer "F.SilkS") (effects (font (size 1 1) (thickness 0.15))))
        \t(fp_text value "UM980" (at 0 22) (layer "F.Fab") (effects (font (size 1 1) (thickness 0.15))))
        \t(pad "" np_thru_hole circle (at -17 -17) (size 2.5 2.5) (drill 2.2) (layers "*.Cu" "*.Mask"))
        \t(pad "" np_thru_hole circle (at 17 -17) (size 2.5 2.5) (drill 2.2) (layers "*.Cu" "*.Mask"))
        \t(pad "" np_thru_hole circle (at -17 17) (size 2.5 2.5) (drill 2.2) (layers "*.Cu" "*.Mask"))
        \t(pad "" np_thru_hole circle (at 17 17) (size 2.5 2.5) (drill 2.2) (layers "*.Cu" "*.Mask"))
        )
        """
    )


def footprint_tja() -> str:
    # Common Voltiq-style TJA1050 module: VCC GND CTX CRX CANH CANL
    return footprint_pth_1x("TJA1050_Module", ["VCC", "GND", "CTX", "CRX", "CANH", "CANL"])


def footprint_opto() -> str:
    # 4N25 / PC817 DIP-4 footprint simplified
    return dedent(
        """\
        (footprint "Opto_DIP4"
        \t(version 20240108)
        \t(generator "companion_carrier")
        \t(layer "F.Cu")
        \t(attr through_hole)
        \t(fp_text reference "U*" (at 0 -3.5) (layer "F.SilkS") (effects (font (size 1 1) (thickness 0.15))))
        \t(fp_text value "OPTO" (at 0 3.5) (layer "F.Fab") (effects (font (size 1 1) (thickness 0.15))))
        \t(fp_rect (start -3.81 -3.3) (end 3.81 3.3) (stroke (width 0.12) (type solid)) (fill none) (layer "F.SilkS"))
        \t(pad "1" thru_hole rect (at -1.27 -2.54) (size 1.6 1.6) (drill 0.8) (layers "*.Cu" "*.Mask"))
        \t(pad "2" thru_hole circle (at 1.27 -2.54) (size 1.6 1.6) (drill 0.8) (layers "*.Cu" "*.Mask"))
        \t(pad "3" thru_hole circle (at 1.27 2.54) (size 1.6 1.6) (drill 0.8) (layers "*.Cu" "*.Mask"))
        \t(pad "4" thru_hole circle (at -1.27 2.54) (size 1.6 1.6) (drill 0.8) (layers "*.Cu" "*.Mask"))
        )
        """
    )


def footprint_nmos_sot23() -> str:
    return dedent(
        """\
        (footprint "NMOS_SOT23"
        \t(version 20240108)
        \t(generator "companion_carrier")
        \t(layer "F.Cu")
        \t(attr smd)
        \t(fp_text reference "Q*" (at 0 -2.5) (layer "F.SilkS") (effects (font (size 0.8 0.8) (thickness 0.12))))
        \t(fp_text value "NMOS" (at 0 2.5) (layer "F.Fab") (effects (font (size 0.8 0.8) (thickness 0.12))))
        \t(pad "1" smd roundrect (at -1.1 1.0) (size 0.9 0.7) (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))
        \t(pad "2" smd roundrect (at 1.1 1.0) (size 0.9 0.7) (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))
        \t(pad "3" smd roundrect (at 0 -1.1) (size 0.9 0.7) (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))
        )
        """
    )


def footprint_pfet_dpack() -> str:
    # simple 3-pin power footprint for modem hard-cut
    return footprint_pth_1x("PFET_TO252", ["G", "D", "S"])


def footprint_r0603() -> str:
    return dedent(
        """\
        (footprint "R_0603"
        \t(version 20240108)
        \t(generator "companion_carrier")
        \t(layer "F.Cu")
        \t(attr smd)
        \t(fp_text reference "R*" (at 0 -1.6) (layer "F.SilkS") (effects (font (size 0.7 0.7) (thickness 0.1))))
        \t(fp_text value "R" (at 0 1.6) (layer "F.Fab") (effects (font (size 0.7 0.7) (thickness 0.1))))
        \t(pad "1" smd roundrect (at -0.8 0) (size 0.8 0.9) (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))
        \t(pad "2" smd roundrect (at 0.8 0) (size 0.8 0.9) (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))
        )
        """
    )


def footprint_c0603() -> str:
    return footprint_r0603().replace("R_0603", "C_0603").replace('"R"', '"C"').replace("R*", "C*")


def write_footprints() -> None:
    mapping = {
        "ESP32_P4_WIFI6_DB_M_Socket.kicad_mod": footprint_pth_2x20(),
        "NSD15_12S5.kicad_mod": footprint_nsd15(),
        "SIM7600G_H_Conn.kicad_mod": footprint_sim7600(),
        "UM980_JST6.kicad_mod": footprint_um980(),
        "UM980_Breakout_Mount.kicad_mod": footprint_um980_mount(),
        "TJA1050_Module.kicad_mod": footprint_tja(),
        "Opto_DIP4.kicad_mod": footprint_opto(),
        "NMOS_SOT23.kicad_mod": footprint_nmos_sot23(),
        "PFET_TO252.kicad_mod": footprint_pfet_dpack(),
        "R_0603.kicad_mod": footprint_r0603(),
        "C_0603.kicad_mod": footprint_c0603(),
        "Harness_2x8.kicad_mod": footprint_pth_1x(
            "Harness_2x8",
            [
                "+12V", "GND", "IGN", "DI0", "DI1", "RLY0", "RLY1", "NC",
            ],
        ),
        "CAN_Bus_Hdr.kicad_mod": footprint_pth_1x("CAN_Bus_Hdr", ["CANH", "CANL", "GND"]),
        "Compass_I2C.kicad_mod": footprint_pth_1x("Compass_I2C", ["3V3", "GND", "SDA", "SCL"]),
        "USB_Host_4P.kicad_mod": footprint_pth_1x("USB_Host_4P", ["VBUS", "DN", "DP", "GND"]),
        "Term_120.kicad_mod": footprint_pth_1x("Term_120", ["A", "B"]),
    }
    for name, body in mapping.items():
        write(PRETTY / name, body)


def write_symbol_lib() -> None:
    # Minimal symbols matching footprints (pin numbers only)
    def sym(name: str, pins: list[tuple[int, str, str]], footprint: str) -> str:
        # pins: (num, name, type) type in in/out/passive/power_in/power_out/bidirectional
        h = max(4, len(pins) * 2.54 / 2 + 2)
        body = [
            f'\t(symbol "{name}"',
            f'\t\t(pin_names (offset 1.016))',
            f'\t\t(exclude_from_sim no)',
            f'\t\t(in_bom yes)',
            f'\t\t(on_board yes)',
            f'\t\t(property "Reference" "U" (at 0 {h + 1.5:.2f} 0) (effects (font (size 1.27 1.27))))',
            f'\t\t(property "Value" "{name}" (at 0 {-h - 1.5:.2f} 0) (effects (font (size 1.27 1.27))))',
            f'\t\t(property "Footprint" "{footprint}" (at 0 0 0) (effects (font (size 1.27 1.27)) hide))',
            f'\t\t(symbol "{name}_0_1"',
            f'\t\t\t(rectangle (start -7.62 {-h:.2f}) (end 7.62 {h:.2f}) (stroke (width 0.254) (type default)) (fill (type background)))',
            f'\t\t)',
            f'\t\t(symbol "{name}_1_1"',
        ]
        for i, (num, pname, ptype) in enumerate(pins):
            y = h - 2.54 - i * 2.54
            body.append(
                f'\t\t\t(pin {ptype} line (at -10.16 {y:.2f} 0) (length 2.54) (name "{pname}" (effects (font (size 1.27 1.27)))) (number "{num}" (effects (font (size 1.27 1.27)))))'
            )
        body += ["\t\t)", "\t)"]
        return "\n".join(body)

    symbols = [
        sym(
            "ESP32_P4_DB_M",
            [
                (1, "VBUS", "power_in"),
                (2, "VSYS", "power_in"),
                (5, "3V3", "power_out"),
                (6, "IO20", "bidirectional"),
                (7, "IO21", "bidirectional"),
                (9, "IO22", "bidirectional"),
                (10, "IO23", "bidirectional"),
                (12, "IO26", "bidirectional"),
                (14, "IO27", "bidirectional"),
                (15, "IO32", "bidirectional"),
                (16, "IO33", "bidirectional"),
                (17, "IO46", "bidirectional"),
                (24, "IO31", "bidirectional"),
                (25, "IO30", "bidirectional"),
                (26, "IO29", "bidirectional"),
                (27, "IO28", "bidirectional"),
                (30, "IO49", "bidirectional"),
                (31, "IO5", "bidirectional"),
                (32, "IO4", "bidirectional"),
                (34, "IO3", "bidirectional"),
                (35, "IO2", "bidirectional"),
                (36, "SCL8", "bidirectional"),
                (37, "SDA7", "bidirectional"),
                (39, "DM24", "bidirectional"),
                (40, "DP25", "bidirectional"),
                (3, "GND", "power_in"),
            ],
            "companion_carrier:ESP32_P4_WIFI6_DB_M_Socket",
        ),
        sym(
            "NSD15_12S5",
            [
                (1, "+Vin", "power_in"),
                (2, "-Vin", "power_in"),
                (3, "CTRL", "input"),
                (4, "+Vout", "power_out"),
                (5, "-Vout", "power_in"),
                (6, "TRIM", "passive"),
            ],
            "companion_carrier:NSD15_12S5",
        ),
        sym(
            "TJA1050",
            [
                (1, "VCC", "power_in"),
                (2, "GND", "power_in"),
                (3, "CTX", "input"),
                (4, "CRX", "output"),
                (5, "CANH", "bidirectional"),
                (6, "CANL", "bidirectional"),
            ],
            "companion_carrier:TJA1050_Module",
        ),
        sym(
            "UM980_JST6",
            [
                (1, "5V", "power_in"),
                (2, "RX3", "input"),
                (3, "TX3", "output"),
                (4, "RTK", "output"),
                (5, "EVT", "input"),
                (6, "GND", "power_in"),
            ],
            "companion_carrier:UM980_JST6",
        ),
        sym(
            "SIM7600_Conn",
            [
                (1, "VIN", "power_in"),
                (2, "GND", "power_in"),
                (3, "USB_DP", "bidirectional"),
                (4, "USB_DN", "bidirectional"),
                (5, "PWK", "input"),
                (6, "RST", "input"),
                (7, "FLT", "output"),
                (8, "VIO", "power_in"),
            ],
            "companion_carrier:SIM7600G_H_Conn",
        ),
        sym(
            "Compass_Hdr",
            [
                (1, "3V3", "power_out"),
                (2, "GND", "power_in"),
                (3, "SDA", "bidirectional"),
                (4, "SCL", "bidirectional"),
            ],
            "companion_carrier:Compass_I2C",
        ),
        sym(
            "Harness",
            [
                (1, "+12V", "power_in"),
                (2, "GND", "power_in"),
                (3, "IGN", "passive"),
                (4, "DI0", "passive"),
                (5, "DI1", "passive"),
                (6, "RLY0", "passive"),
                (7, "RLY1", "passive"),
                (8, "NC", "unconnected"),
            ],
            "companion_carrier:Harness_2x8",
        ),
        sym(
            "CAN_Hdr",
            [
                (1, "CANH", "bidirectional"),
                (2, "CANL", "bidirectional"),
                (3, "GND", "power_in"),
            ],
            "companion_carrier:CAN_Bus_Hdr",
        ),
        sym(
            "OPTO",
            [
                (1, "A", "passive"),
                (2, "K", "passive"),
                (3, "E", "passive"),
                (4, "C", "passive"),
            ],
            "companion_carrier:Opto_DIP4",
        ),
        sym(
            "PFET",
            [(1, "G", "input"), (2, "D", "passive"), (3, "S", "passive")],
            "companion_carrier:PFET_TO252",
        ),
        sym(
            "NMOS",
            [(1, "G", "input"), (2, "D", "passive"), (3, "S", "passive")],
            "companion_carrier:NMOS_SOT23",
        ),
        sym(
            "R",
            [(1, "~", "passive"), (2, "~", "passive")],
            "companion_carrier:R_0603",
        ),
        sym(
            "C",
            [(1, "~", "passive"), (2, "~", "passive")],
            "companion_carrier:C_0603",
        ),
        sym(
            "USB_Host",
            [
                (1, "VBUS", "power_out"),
                (2, "DN", "bidirectional"),
                (3, "DP", "bidirectional"),
                (4, "GND", "power_in"),
            ],
            "companion_carrier:USB_Host_4P",
        ),
    ]

    lib = [
        "(kicad_symbol_lib",
        "\t(version 20231120)",
        '\t(generator "companion_carrier")',
        '\t(generator_version "1.0")',
    ]
    lib.extend(symbols)
    lib.append(")")
    write(LIB / "companion_carrier.kicad_sym", "\n".join(lib) + "\n")


def sch_symbol(
    ref: str,
    lib_id: str,
    at: tuple[float, float],
    value: str,
    fields: dict[str, str] | None = None,
) -> str:
    x, y = at
    extra = ""
    if fields:
        for k, v in fields.items():
            extra += f'\n\t\t(property "{k}" "{v}" (at {x} {y} 0) (effects (font (size 1.27 1.27)) hide))'
    return dedent(
        f"""\
        \t(symbol (lib_id "{lib_id}") (at {x} {y} 0) (unit 1)
        \t\t(in_bom yes) (on_board yes) (dnp no)
        \t\t(uuid "{ref.lower()}-uuid")
        \t\t(property "Reference" "{ref}" (at {x} {y + 8} 0) (effects (font (size 1.27 1.27))))
        \t\t(property "Value" "{value}" (at {x} {y - 8} 0) (effects (font (size 1.27 1.27))))
        \t\t(property "Footprint" "" (at {x} {y} 0) (effects (font (size 1.27 1.27)) hide)){extra}
        \t)"""
    )


def write_schematic() -> None:
    # Single-sheet connectivity map. Full graphical wiring is light; nets documented in README.
    # KiCad will still open symbols; label-based netlist via hierarchical labels.
    labels = [
        # power
        ("+12V", 20, 20),
        ("GND", 20, 30),
        ("+5V", 40, 20),
        ("+3V3", 60, 20),
        ("MODEM_VIN", 80, 20),
        # P4 IO per plan §3.3
        ("TWAI0_TX", 20, 50),
        ("TWAI0_RX", 20, 55),
        ("TWAI1_TX", 20, 65),
        ("TWAI1_RX", 20, 70),
        ("TWAI2_TX", 20, 80),
        ("TWAI2_RX", 20, 85),
        ("UM980_TX", 50, 50),  # ESP TX -> UM980 RX3
        ("UM980_RX", 50, 55),  # ESP RX <- UM980 TX3
        ("I2C_SDA", 50, 65),
        ("I2C_SCL", 50, 70),
        ("ADC_12V", 50, 80),
        ("IGN_MCU", 80, 50),
        ("DI0_MCU", 80, 55),
        ("DI1_MCU", 80, 60),
        ("RLY0", 80, 70),
        ("RLY1", 80, 75),
        ("MODEM_PWR_EN", 80, 85),
        ("MODEM_PWK", 80, 90),
        ("USB_HOST_DP", 110, 50),
        ("USB_HOST_DN", 110, 55),
        ("CAN0_H", 110, 70),
        ("CAN0_L", 110, 75),
        ("CAN1_H", 110, 80),
        ("CAN1_L", 110, 85),
        ("CAN2_H", 110, 90),
        ("CAN2_L", 110, 95),
    ]
    parts = [
        sch_symbol("U1", "companion_carrier:ESP32_P4_DB_M", (30, 120), "ESP32-P4-WIFI6-DB-M"),
        sch_symbol("U2", "companion_carrier:NSD15_12S5", (90, 120), "NSD15-12S5"),
        sch_symbol("U3", "companion_carrier:SIM7600_Conn", (150, 120), "SIM7600G-H"),
        sch_symbol("U4", "companion_carrier:UM980_JST6", (30, 180), "UM980 AE breakout"),
        sch_symbol("J_MAG", "companion_carrier:Compass_Hdr", (90, 180), "Compass I2C"),
        sch_symbol("J_HARN", "companion_carrier:Harness", (150, 180), "Harness 2.54"),
        sch_symbol("U5", "companion_carrier:TJA1050", (30, 240), "TJA1050 CAN0"),
        sch_symbol("U6", "companion_carrier:TJA1050", (90, 240), "TJA1050 CAN1"),
        sch_symbol("U7", "companion_carrier:TJA1050", (150, 240), "TJA1050 CAN2"),
        sch_symbol("J_CAN0", "companion_carrier:CAN_Hdr", (30, 290), "CAN0"),
        sch_symbol("J_CAN1", "companion_carrier:CAN_Hdr", (90, 290), "CAN1"),
        sch_symbol("J_CAN2", "companion_carrier:CAN_Hdr", (150, 290), "CAN2"),
        sch_symbol("U8", "companion_carrier:OPTO", (210, 120), "IGN opto"),
        sch_symbol("U9", "companion_carrier:OPTO", (210, 160), "DI0 opto"),
        sch_symbol("U10", "companion_carrier:OPTO", (210, 200), "DI1 opto"),
        sch_symbol("Q1", "companion_carrier:PFET", (210, 240), "Modem VIN cut"),
        sch_symbol("Q2", "companion_carrier:NMOS", (210, 280), "Relay0 drv"),
        sch_symbol("Q3", "companion_carrier:NMOS", (250, 280), "Relay1 drv"),
        sch_symbol("R_DIV_HI", "companion_carrier:R", (250, 120), "100k"),
        sch_symbol("R_DIV_LO", "companion_carrier:R", (250, 140), "22k"),
        sch_symbol("J_USBH", "companion_carrier:USB_Host", (250, 180), "USB→modem"),
    ]
    text_notes = dedent(
        """\
        \t(text "ESP32-P4 companion carrier — nets per docs/ESP32_P4_COMPANION_PLAN_RU.md §3.3\\n"
        \t\t"Power: +12V → fuse → NSD15-12S5 → +5V (P4 VSYS/UM980); modem VIN via Q1 hard-cut\\n"
        \t\t"UM980 AE 1005009578760958 JST6: 5V,RX3,TX3,RTK,EVT,GND; ESP IO22→RX3, IO23←TX3\\n"
        \t\t"Compass: external I2C header 3V3/GND/SDA/SCL on GPIO7/8 (not UM980 SDA/SCL)\\n"
        \t\t"3×TJA1050: TWAI0 IO2/3, TWAI1 IO4/5, TWAI2 IO20/21; 120R per bus\\n"
        \t\t"Opto DI: IGN IO28, DI0 IO31, DI1 IO32; relays IO29/30; ADC IO49; modem EN IO33 PWK IO46\\n"
        \t\t"USB host P4 DP/DM (IO25/24 or MX1.25 4PIN) → SIM7600 USB"
        \t\t(exclude_from_sim no) (at 140 40 0)
        \t\t(effects (font (size 1.5 1.5) (thickness 0.2)) (justify left bottom))
        \t)"""
    )
    label_objs = []
    for name, x, y in labels:
        label_objs.append(
            f'\t(label "{name}" (at {x} {y} 0) (fields_autoplaced)'
            f'\n\t\t(effects (font (size 1.27 1.27)) (justify left bottom))\n\t)'
        )

    sch = [
        "(kicad_sch",
        "\t(version 20231120)",
        '\t(generator "eeschema")',
        '\t(generator_version "8.0")',
        '\t(uuid "carrier-root-sch")',
        '\t(paper "A2")',
        '\t(title_block',
        '\t\t(title "ESP32-P4 Companion Carrier")',
        '\t\t(date "2026-03-22")',
        '\t\t(rev "0.1")',
        '\t\t(company "TBox / vad.dashing")',
        '\t\t(comment 1 "MVP carrier: P4-DB-M + 3xTJA + UM980 + compass hdr + SIM7600 + NSD15")',
        "\t)",
        "\t(lib_symbols)",  # empty embedded; project uses external lib
        "\t)",
        text_notes,
        *label_objs,
        *parts,
        '\t(sheet_instances',
        '\t\t(path "/" (page "1"))',
        "\t)",
        ")",
    ]
    write(ROOT / "esp32-p4-companion-carrier.kicad_sch", "\n".join(sch) + "\n")


def pcb_fp(
    ref: str,
    name: str,
    at: tuple[float, float],
    value: str,
    rot: float = 0,
) -> str:
    x, y = at
    return dedent(
        f"""\
        \t(footprint "{name}"
        \t\t(layer "F.Cu")
        \t\t(uuid "{ref.lower()}-fp")
        \t\t(at {x} {y} {rot})
        \t\t(property "Reference" "{ref}" (at 0 -3 unlocked) (layer "F.SilkS") (effects (font (size 1 1) (thickness 0.15))))
        \t\t(property "Value" "{value}" (at 0 3 unlocked) (layer "F.Fab") (effects (font (size 1 1) (thickness 0.15))))
        \t\t(path "/{ref.lower()}-uuid")
        \t)"""
    )


def write_pcb() -> None:
    # Board outline ~160 x 100 mm MVP layout regions
    outline = [
        (0, 0),
        (160, 0),
        (160, 100),
        (0, 100),
        (0, 0),
    ]
    edges = []
    for (x1, y1), (x2, y2) in zip(outline, outline[1:]):
        edges.append(
            f'\t(gr_line (start {x1} {y1}) (end {x2} {y2}) (stroke (width 0.15) (type solid)) (layer "Edge.Cuts"))'
        )

    fps = [
        pcb_fp("U1", "companion_carrier:ESP32_P4_WIFI6_DB_M_Socket", (45, 25), "P4-DB-M"),
        pcb_fp("U2", "companion_carrier:NSD15_12S5", (120, 15), "NSD15-12S5"),
        pcb_fp("U3", "companion_carrier:SIM7600G_H_Conn", (125, 45), "SIM7600"),
        pcb_fp("U4", "companion_carrier:UM980_JST6", (30, 55), "UM980 JST6"),
        pcb_fp("U4M", "companion_carrier:UM980_Breakout_Mount", (30, 78), "UM980 mount"),
        pcb_fp("J_MAG", "companion_carrier:Compass_I2C", (70, 55), "Compass"),
        pcb_fp("U5", "companion_carrier:TJA1050_Module", (20, 40), "CAN0"),
        pcb_fp("U6", "companion_carrier:TJA1050_Module", (55, 40), "CAN1"),
        pcb_fp("U7", "companion_carrier:TJA1050_Module", (90, 40), "CAN2"),
        pcb_fp("J_CAN0", "companion_carrier:CAN_Bus_Hdr", (15, 95), "CAN0"),
        pcb_fp("J_CAN1", "companion_carrier:CAN_Bus_Hdr", (40, 95), "CAN1"),
        pcb_fp("J_CAN2", "companion_carrier:CAN_Bus_Hdr", (65, 95), "CAN2"),
        pcb_fp("J_HARN", "companion_carrier:Harness_2x8", (100, 95), "Harness"),
        pcb_fp("J_USBH", "companion_carrier:USB_Host_4P", (140, 70), "USB host"),
        pcb_fp("Q1", "companion_carrier:PFET_TO252", (140, 30), "VIN cut"),
    ]

    pcb = [
        "(kicad_pcb",
        "\t(version 20240108)",
        '\t(generator "pcbnew")',
        '\t(generator_version "8.0")',
        '\t(general (thickness 1.6) (legacy_teardrops no))',
        '\t(paper "A4")',
        '\t(layers',
        '\t\t(0 "F.Cu" signal)',
        '\t\t(31 "B.Cu" signal)',
        '\t\t(32 "B.Adhes" user "B.Adhesive")',
        '\t\t(33 "F.Adhes" user "F.Adhesive")',
        '\t\t(34 "B.Paste" user)',
        '\t\t(35 "F.Paste" user)',
        '\t\t(36 "B.SilkS" user "B.Silkscreen")',
        '\t\t(37 "F.SilkS" user "F.Silkscreen")',
        '\t\t(38 "B.Mask" user)',
        '\t\t(39 "F.Mask" user)',
        '\t\t(40 "Dwgs.User" user "User.Drawings")',
        '\t\t(41 "Cmts.User" user "User.Comments")',
        '\t\t(44 "Edge.Cuts" user)',
        '\t\t(46 "B.CrtYd" user "B.Courtyard")',
        '\t\t(47 "F.CrtYd" user "F.Courtyard")',
        '\t\t(48 "B.Fab" user)',
        '\t\t(49 "F.Fab" user)',
        "\t)",
        "\t(setup",
        '\t\t(pad_to_mask_clearance 0)',
        '\t\t(allow_soldermask_bridges_in_footprints no)',
        '\t\t(pcbplotparams',
        '\t\t\t(layerselection 0x00010fc_ffffffff)',
        '\t\t\t(plot_on_all_layers_selection 0x0000000_00000000)',
        '\t\t\t(disableapertmacros no)',
        '\t\t\t(usegerberextensions no)',
        '\t\t\t(usegerberattributes yes)',
        '\t\t\t(usegerberadvancedattributes yes)',
        '\t\t\t(creategerberjobfile yes)',
        '\t\t\t(dashed_line_dash_ratio 12.000000)',
        '\t\t\t(dashed_line_gap_ratio 3.000000)',
        '\t\t\t(svgprecision 4)',
        '\t\t\t(plotframeref no)',
        '\t\t\t(viasonmask no)',
        '\t\t\t(mode 1)',
        '\t\t\t(useauxorigin no)',
        '\t\t\t(hpglpennumber 1)',
        '\t\t\t(hpglpenspeed 20)',
        '\t\t\t(hpglpendiameter 15.000000)',
        '\t\t\t(pdf_front_fp_property_popups yes)',
        '\t\t\t(pdf_back_fp_property_popups yes)',
        '\t\t\t(dxfpolygonmode yes)',
        '\t\t\t(dxfimperialunits yes)',
        '\t\t\t(dxfusepcbnewfont yes)',
        '\t\t\t(psnegative no)',
        '\t\t\t(psa4output no)',
        '\t\t\t(plotreference yes)',
        '\t\t\t(plotvalue yes)',
        '\t\t\t(plotfptext yes)',
        '\t\t\t(plotinvisibletext no)',
        '\t\t\t(sketchpadsonfab no)',
        '\t\t\t(subtractmaskfromsilk no)',
        '\t\t\t(outputformat 1)',
        '\t\t\t(mirror no)',
        '\t\t\t(drillshape 1)',
        '\t\t\t(scaleselection 1)',
        '\t\t\t(outputdirectory "")',
        "\t\t)",
        "\t)",
        '\t(net 0 "")',
        *edges,
        '\t(gr_text "ESP32-P4 companion carrier r0.1" (at 80 5) (layer "F.SilkS") (effects (font (size 1.5 1.5) (thickness 0.2))))',
        *fps,
        ")",
    ]
    write(ROOT / "esp32-p4-companion-carrier.kicad_pcb", "\n".join(pcb) + "\n")


def write_project() -> None:
    pro = {
        "board": {
            "design_settings": {"defaults": {}, "diff_pair_dimensions": [], "drc_exclusions": [], "rules": {}, "track_widths": [], "via_dimensions": []},
            "layer_presets": [],
            "viewports": [],
        },
        "boards": [],
        "cvpcb": {"equivalence_files": []},
        "erc": {"erc_exclusions": [], "meta": {"version": 0}, "pin_map": [[0]*10 for _ in range(10)], "rule_severities": {}},
        "libraries": {
            "pinned_footprint_libs": ["companion_carrier"],
            "pinned_symbol_libs": ["companion_carrier"],
        },
        "meta": {"filename": "esp32-p4-companion-carrier.kicad_pro", "version": 1},
        "net_settings": {"classes": [{"name": "Default", "wire_width": 0.25}], "meta": {"version": 3}},
        "pcbnew": {"last_paths": {"gencad": "", "idf": "", "netlist": "", "specctra_dsn": "", "step": "", "vrml": ""}, "page_layout_descr_file": ""},
        "schematic": {
            "annotate_start_num": 0,
            "drawing": {"default_line_thickness": 6.0, "default_text_size": 50.0},
            "legacy_lib_dir": "",
            "legacy_lib_list": [],
            "meta": {"version": 1},
            "net_format_name": "",
            "page_layout_descr_file": "",
            "plot_directory": "",
            "spice_current_sheet_as_root": False,
            "spice_external_command": "",
            "spice_save_all_currents": False,
            "spice_save_all_voltages": False,
            "subpart_first_id": "A",
            "subpart_id_separator": 0,
        },
        "sheets": [["carrier-root-sch", "Root"]],
        "text_variables": {},
    }
    write(ROOT / "esp32-p4-companion-carrier.kicad_pro", json.dumps(pro, indent=2) + "\n")

    # fp-lib-table / sym-lib-table
    write(
        ROOT / "fp-lib-table",
        '(fp_lib_table\n  (version 7)\n  (lib (name "companion_carrier")(type "KiCad")'
        '(uri "${KIPRJMOD}/libs/companion_carrier.pretty")(options "")(descr "Carrier footprints"))\n)\n',
    )
    write(
        ROOT / "sym-lib-table",
        '(sym_lib_table\n  (version 7)\n  (lib (name "companion_carrier")(type "KiCad")'
        '(uri "${KIPRJMOD}/libs/companion_carrier.kicad_sym")(options "")(descr "Carrier symbols"))\n)\n',
    )


def write_docs() -> None:
    readme = dedent(
        """\
        # ESP32-P4 Companion Carrier (MVP)

        Несущая плата под **Waveshare ESP32-P4-WIFI6-DB-M** для автомобильного компаньона TBox:
        3×CAN (TJA1050), UM980 RTK, выносной компас I2C, Waveshare SIM7600G-H, DC-DC Mean Well **NSD15-12S5**,
        оптронные DI (IGN + 2), драйверы 2 реле, делитель АКБ → ADC.

        План софта/пинов: [`docs/ESP32_P4_COMPANION_PLAN_RU.md`](../../docs/ESP32_P4_COMPANION_PLAN_RU.md).  
        Протокол S3-компаньона: [`docs/ESP32_COMPANION_RU.md`](../../docs/ESP32_COMPANION_RU.md).

        ## Открыть в KiCad

        KiCad **8+**: открыть `esp32-p4-companion-carrier.kicad_pro`.  
        Символы/посадочные — `libs/` (таблицы `sym-lib-table` / `fp-lib-table` уже в проекте).

        Схема — **черновик r0.1**: символы и глобальные метки сеток расставлены; полная графика проводников
        и ERC — следующий проход в GUI. PCB — контур **160×100 мм** и предварительная рассадка модулей.

        Перегенерация артефактов:

        ```bash
        python3 hardware/esp32-p4-companion-carrier/gen_kicad.py
        ```

        ## Карта GPIO (план §3.3 → разъём DB-M)

        | Функция | GPIO | Примечание |
        |---------|------|------------|
        | TWAI0 TX/RX | 2 / 3 | → TJA1050 #0 CTX/CRX |
        | TWAI1 TX/RX | 4 / 5 | → TJA1050 #1 |
        | TWAI2 TX/RX | 20 / 21 | → TJA1050 #2 |
        | UM980 UART | 22 / 23 | ESP TX=22 → UM980 **RX3**; ESP RX=23 ← **TX3** |
        | Mag I2C | 7 / 8 | SDA/SCL; общая шина DB (экран/аудио на DB-M без панели — ок) |
        | ADC бортсети | 49 | делитель с **+12V** на входе NSD15 |
        | Ignition | 28 | оптрон |
        | DI0 / DI1 | 31 / 32 | оптроны |
        | Relay0 / 1 | 29 / 30 | NMOS → вывод жгута (внешние реле) |
        | MODEM_PWR_EN | 33 | hard-cut VIN модема (P-FET) |
        | MODEM_PWK | 46 | PWK Waveshare (уровень согласован модулем) |
        | USB host DP/DM | 25 / 24 | или MX1.25 4PIN на DB → USB SIM7600 |

        Занято платой DB: C5 SDIO **14–19**, RESET **54**; UART0 **37/38** (CH343).

        ## UM980 (AliExpress)

        Листинг: [Unicore UM980 RTK module](https://aliexpress.ru/item/1005009578760958.html)  
        SKU в ссылке: `12000049520356660`.

        Breakout ~квадрат, USB-C + SMA + IPEX, backup supercap, кабель **6P**:

        | Пин жгута | Сигнал | На carrier |
        |-----------|--------|------------|
        | 1 | **5V** | +5V после NSD15 |
        | 2 | **RX3** | ← GPIO22 (ESP TX) |
        | 3 | **TX3** | → GPIO23 (ESP RX) |
        | 4 | RTK | опционально LED/GPIO позже |
        | 5 | EVT | NC / reserved |
        | 6 | GND | GND |

        На самом модуле также выведены **SDA/SCL** — это **I2C GNSS**, не компас.  
        Компас — отдельный разъём `J_MAG` на шине P4 GPIO7/8 (кабель 20–50 см, как на S3).

        Питание модуля: **5 V** на разъём (на борту LDO → 3.3 V чипа). Не подавать 5 V на пин `3.3V` модуля.

        ## SIM7600G-H

        Waveshare модуль **38.8×42.0 мм**, VIN **5–26 V**, USB + PWK/RST/FLT.  
        На carrier: VIN через Q1 (GPIO33), USB D+/D− с P4 host, PWK ← GPIO46.

        ## Питание

        ```
        АКБ +12V ──fuse──┬── NSD15-12S5 ── +5V ── P4 VSYS / UM980 5V
                         ├── делитель → GPIO49
                         └── Q1 (PWR_EN) ── MODEM VIN
        P4 3V3 ── компас / оптроны (логика) / подтяжки
        ```

        NSD15 SIP (по SPEC Mean Well): пины **1 +Vin, 2 −Vin, 3 CTRL, 4 +Vout, 5 −Vout, 6 TRIM**; корпус **50.8×25.4×10.2 мм**.

        ## Жгут 2.54 мм (`J_HARN`)

        | Пин | Сигнал |
        |-----|--------|
        | 1 | +12V |
        | 2 | GND |
        | 3 | IGN (+12V sense) |
        | 4 | DI0 |
        | 5 | DI1 |
        | 6 | RLY0 (open-drain к катушке/внешнему реле) |
        | 7 | RLY1 |
        | 8 | NC |

        Отдельно три 3-пин разъёма CAN0/1/2: **CANH / CANL / GND** (+ терминирование 120 Ω на плате, джампер по желанию).

        ## Компас

        Разъём `J_MAG` **3V3 / GND / SDA / SCL**. Чипы как в S3-прошивке: RM3100 / IST8310 / MMC5983 / QMC/HMC… (автодетект).  
        Отдельный товарный линк не фиксировали — любой I2C mag 3.3 V.

        ## Статус

        - r0.1: библиотеки, черновая схема/PCB, этот README, BOM.
        - Далее: дорисовать проводники в Eeschema, ERC/DRC, уточнить сверловку UM980/SIM7600 по штангенциркулю после прихода плат, Gerber.
        """
    )
    bom = dedent(
        """\
        # BOM — ESP32-P4 Companion Carrier r0.1

        | # | Поз. | Кол. | Что | Источник / примечание |
        |---|------|------|-----|------------------------|
        | 1 | U1 | 1 | ESP32-P4-WIFI6-DB-M (без MIPI) | Waveshare |
        | 2 | U2 | 1 | Mean Well NSD15-12S5 | 12→5 V, 3 A |
        | 3 | U3 | 1 | Waveshare SIM7600G-H 4G Module | + LTE MAIN SMA/IPEX |
        | 4 | U4 | 1 | Unicore UM980 breakout | AE [1005009578760958](https://aliexpress.ru/item/1005009578760958.html) sku `12000049520356660` |
        | 5 | — | 1 | GNSS антенна SMA (активная по возможности) | к UM980 |
        | 6 | J_MAG | 1 | Магнитометр I2C 3.3 V на кабеле | RM3100 / IST8310 / … |
        | 7 | U5–U7 | 3 | TJA1050 CAN module | Voltiq или аналог 6-pin |
        | 8 | Rterm | 3 | 120 Ω | терминирование CAN |
        | 9 | U8–U10 | 3 | PC817 / 4N25 | IGN, DI0, DI1 |
        | 10 | Q1 | 1 | P-FET +12 V hard-cut | modem VIN, ≥3 A pulse |
        | 11 | Q2–Q3 | 2 | NMOS SOT-23 | драйвер реле |
        | 12 | R_DIV | 2 | 100k + 22k (подбор) | делитель 12 V → ADC ≤3.3 V |
        | 13 | F1 | 1 | Предохранитель ~3–5 A | вход +12 V |
        | 14 | J_HARN | 1 | Header 2.54 1×8 | жгут авто |
        | 15 | J_CANx | 3 | Header 2.54 1×3 | CANH/CANL/GND |
        | 16 | — | 1 | Carrier PCB | этот проект |

        Не входит в PCB, но нужно для стенда: Nano-SIM, LTE-антенна, USB-кабель прошивки DB-M, внешние реле/нагрузки на RLY0/1.
        """
    )
    write(ROOT / "README.md", readme)
    write(ROOT / "BOM.md", bom)


def main() -> None:
    write_footprints()
    write_symbol_lib()
    write_project()
    write_schematic()
    write_pcb()
    write_docs()
    print("OK")


if __name__ == "__main__":
    main()
