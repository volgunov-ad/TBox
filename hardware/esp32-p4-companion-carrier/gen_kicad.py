#!/usr/bin/env python3
"""Generate a KiCad 10–compatible project for the ESP32-P4 companion carrier.

Format versions match KiCad 10.0 writers:
  sch 20260306, pcb/fp 20260206, sym 20251024
"""
from __future__ import annotations

import json
import uuid
from pathlib import Path
from textwrap import dedent

ROOT = Path(__file__).resolve().parent
LIB = ROOT / "libs"
PRETTY = LIB / "companion_carrier.pretty"

SCH_VER = 20260306
PCB_VER = 20260206
SYM_VER = 20251024
FP_VER = 20260206
GEN = "10.0"
PROJ = "esp32-p4-companion-carrier"


def uid() -> str:
    return str(uuid.uuid4())


def write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    if not text.endswith("\n"):
        text += "\n"
    path.write_text(text, encoding="utf-8")
    print("wrote", path.relative_to(ROOT), path.stat().st_size)


def balance_ok(text: str, path: Path) -> None:
    depth = 0
    for i, ch in enumerate(text):
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth < 0:
                raise SystemExit(f"extra ) in {path} at {i}")
    if depth != 0:
        raise SystemExit(f"unbalanced paren depth={depth} in {path}")


# ---------- footprints ----------

def fp_header(name: str, descr: str, attr: str = "through_hole") -> list[str]:
    return [
        f'(footprint "{name}"',
        f"\t(version {FP_VER})",
        '\t(generator "companion_carrier")',
        f'\t(generator_version "{GEN}")',
        '\t(layer "F.Cu")',
        f'\t(descr "{descr}")',
        f"\t(attr {attr})",
    ]


def fp_props(name: str, ref: str = "REF**") -> list[str]:
    return [
        f'\t(property "Reference" "{ref}" (at 0 -2.8 unlocked) (layer "F.SilkS")'
        f' (effects (font (size 1 1) (thickness 0.15))))',
        f'\t(property "Value" "{name}" (at 0 2.8 unlocked) (layer "F.Fab")'
        f' (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Datasheet" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Description" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(embedded_fonts no)',
    ]


def footprint_1x(name: str, pins: list[str], pitch: float = 2.54) -> str:
    n = len(pins)
    x0 = -(n - 1) * pitch / 2
    lines = fp_header(name, "Carrier PTH header") + fp_props(name)
    lines += [
        f'\t(fp_line (start {x0 - 1.27:.3f} -1.6) (end {x0 + (n - 1) * pitch + 1.27:.3f} -1.6)'
        f' (stroke (width 0.12) (type solid)) (layer "F.SilkS"))',
        f'\t(fp_line (start {x0 - 1.27:.3f} 1.6) (end {x0 + (n - 1) * pitch + 1.27:.3f} 1.6)'
        f' (stroke (width 0.12) (type solid)) (layer "F.SilkS"))',
    ]
    for i, label in enumerate(pins):
        x = x0 + i * pitch
        num = i + 1
        shape = "rect" if num == 1 else "circle"
        lines.append(
            f'\t(pad "{num}" thru_hole {shape} (at {x:.3f} 0) (size 1.7 1.7) (drill 1.0)'
            f' (layers "*.Cu" "*.Mask") (remove_unused_layers no))'
        )
        lines.append(
            f'\t(fp_text user "{label}" (at {x:.3f} -2.1 unlocked) (layer "F.SilkS")'
            f' (effects (font (size 0.7 0.7) (thickness 0.1))))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_p4_socket() -> str:
    pitch = 2.54
    row_y = 17.78 / 2
    x0 = -19 * pitch / 2
    top = [
        "VBUS", "VSYS", "GND", "EN", "3V3", "IO20", "IO21", "GND", "IO22", "IO23",
        "RUN", "IO26", "GND", "IO27", "IO32", "IO33", "IO46", "GND", "IO47", "IO48",
    ]
    bot = [
        "IO52", "IO51", "GND", "IO31", "IO30", "IO29", "IO28", "GND", "IO50", "IO49",
        "IO5", "IO4", "GND", "IO3", "IO2", "SCL8", "SDA7", "GND", "DM24", "DP25",
    ]
    lines = fp_header("ESP32_P4_WIFI6_DB_M_Socket", "2x20 socket Waveshare ESP32-P4-WIFI6-DB-M")
    lines += [
        '\t(property "Reference" "U1" (at 0 -12 unlocked) (layer "F.SilkS")'
        ' (effects (font (size 1.2 1.2) (thickness 0.15))))',
        '\t(property "Value" "P4-DB-M" (at 0 12 unlocked) (layer "F.Fab")'
        ' (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Datasheet" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Description" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(embedded_fonts no)',
        '\t(fp_rect (start -36 -12.5) (end 36 12.5) (stroke (width 0.15) (type solid))'
        ' (fill none) (layer "Dwgs.User"))',
        '\t(fp_text user "USB->" (at -33 0 unlocked) (layer "F.SilkS")'
        ' (effects (font (size 1 1) (thickness 0.12))))',
    ]
    for i, lab in enumerate(top):
        x = x0 + i * pitch
        n = i + 1
        shape = "rect" if n == 1 else "circle"
        lines.append(
            f'\t(pad "{n}" thru_hole {shape} (at {x:.3f} {-row_y:.3f}) (size 1.7 1.7) (drill 1.0)'
            f' (layers "*.Cu" "*.Mask") (remove_unused_layers no))'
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
            f' (layers "*.Cu" "*.Mask") (remove_unused_layers no))'
        )
        lines.append(
            f'\t(fp_text user "{lab}" (at {x:.3f} {row_y + 2.2:.3f} 90 unlocked) (layer "F.SilkS")'
            f' (effects (font (size 0.55 0.55) (thickness 0.08))))'
        )
    for x, y in [(-27.08, -9.125), (27.08, -9.125), (-27.08, 9.125), (27.08, 9.125)]:
        lines.append(
            f'\t(pad "" np_thru_hole circle (at {x:.3f} {y:.3f}) (size 2.5 2.5) (drill 2.2)'
            f' (layers "*.Cu" "*.Mask"))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_nsd15() -> str:
    pins = ["+Vin", "-Vin", "CTRL", "+Vout", "-Vout", "TRIM"]
    lines = fp_header("NSD15_12S5", "Mean Well NSD15 SIP 50.8x25.4") + fp_props("NSD15-12S5", "U2")
    lines.append(
        '\t(fp_rect (start -2 -3) (end 52.8 28.4) (stroke (width 0.15) (type solid))'
        ' (fill none) (layer "F.SilkS"))'
    )
    for i, lab in enumerate(pins):
        x = i * 2.54
        n = i + 1
        shape = "rect" if n == 1 else "circle"
        lines.append(
            f'\t(pad "{n}" thru_hole {shape} (at {x:.3f} 0) (size 1.9 1.9) (drill 1.1)'
            f' (layers "*.Cu" "*.Mask") (remove_unused_layers no))'
        )
        lines.append(
            f'\t(fp_text user "{lab}" (at {x:.3f} -2.2 90 unlocked) (layer "F.SilkS")'
            f' (effects (font (size 0.7 0.7) (thickness 0.1))))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_um980_mount() -> str:
    lines = fp_header("UM980_Breakout_Mount", "AE Unicore UM980 breakout ~40x40 outline")
    lines += [
        '\t(property "Reference" "U4M" (at 0 -22 unlocked) (layer "F.SilkS")'
        ' (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Value" "UM980" (at 0 22 unlocked) (layer "F.Fab")'
        ' (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Datasheet" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Description" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(embedded_fonts no)',
        '\t(fp_rect (start -20 -20) (end 20 20) (stroke (width 0.15) (type solid))'
        ' (fill none) (layer "Dwgs.User"))',
    ]
    for x, y in [(-17, -17), (17, -17), (-17, 17), (17, 17)]:
        lines.append(
            f'\t(pad "" np_thru_hole circle (at {x} {y}) (size 2.5 2.5) (drill 2.2)'
            f' (layers "*.Cu" "*.Mask"))'
        )
    lines.append(")")
    return "\n".join(lines) + "\n"


def footprint_opto() -> str:
    lines = fp_header("Opto_DIP4", "PC817/4N25 DIP-4") + fp_props("OPTO", "U*")
    lines += [
        '\t(fp_rect (start -3.81 -3.3) (end 3.81 3.3) (stroke (width 0.12) (type solid))'
        ' (fill none) (layer "F.SilkS"))',
        '\t(pad "1" thru_hole rect (at -1.27 -2.54) (size 1.6 1.6) (drill 0.8)'
        ' (layers "*.Cu" "*.Mask") (remove_unused_layers no))',
        '\t(pad "2" thru_hole circle (at 1.27 -2.54) (size 1.6 1.6) (drill 0.8)'
        ' (layers "*.Cu" "*.Mask") (remove_unused_layers no))',
        '\t(pad "3" thru_hole circle (at 1.27 2.54) (size 1.6 1.6) (drill 0.8)'
        ' (layers "*.Cu" "*.Mask") (remove_unused_layers no))',
        '\t(pad "4" thru_hole circle (at -1.27 2.54) (size 1.6 1.6) (drill 0.8)'
        ' (layers "*.Cu" "*.Mask") (remove_unused_layers no))',
        ")",
    ]
    return "\n".join(lines) + "\n"


def footprint_nmos() -> str:
    lines = fp_header("NMOS_SOT23", "NMOS SOT-23", attr="smd") + [
        '\t(property "Reference" "Q*" (at 0 -2.5 unlocked) (layer "F.SilkS")'
        ' (effects (font (size 0.8 0.8) (thickness 0.12))))',
        '\t(property "Value" "NMOS" (at 0 2.5 unlocked) (layer "F.Fab")'
        ' (effects (font (size 0.8 0.8) (thickness 0.12))))',
        '\t(property "Datasheet" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Description" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(embedded_fonts no)',
        '\t(pad "1" smd roundrect (at -1.1 1.0) (size 0.9 0.7)'
        ' (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))',
        '\t(pad "2" smd roundrect (at 1.1 1.0) (size 0.9 0.7)'
        ' (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))',
        '\t(pad "3" smd roundrect (at 0 -1.1) (size 0.9 0.7)'
        ' (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))',
        ")",
    ]
    return "\n".join(lines) + "\n"


def footprint_r0603(name: str = "R_0603", value: str = "R", ref: str = "R*") -> str:
    lines = fp_header(name, "0603", attr="smd") + [
        f'\t(property "Reference" "{ref}" (at 0 -1.6 unlocked) (layer "F.SilkS")'
        f' (effects (font (size 0.7 0.7) (thickness 0.1))))',
        f'\t(property "Value" "{value}" (at 0 1.6 unlocked) (layer "F.Fab")'
        f' (effects (font (size 0.7 0.7) (thickness 0.1))))',
        '\t(property "Datasheet" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(property "Description" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t(embedded_fonts no)',
        '\t(pad "1" smd roundrect (at -0.8 0) (size 0.8 0.9)'
        ' (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))',
        '\t(pad "2" smd roundrect (at 0.8 0) (size 0.8 0.9)'
        ' (layers "F.Cu" "F.Paste" "F.Mask") (roundrect_rratio 0.25))',
        ")",
    ]
    return "\n".join(lines) + "\n"


def write_footprints() -> dict[str, str]:
    mapping = {
        "ESP32_P4_WIFI6_DB_M_Socket.kicad_mod": footprint_p4_socket(),
        "NSD15_12S5.kicad_mod": footprint_nsd15(),
        "SIM7600G_H_Conn.kicad_mod": footprint_1x(
            "SIM7600G_H_Conn", ["VIN", "GND", "USB_DP", "USB_DN", "PWK", "RST", "FLT", "VIO"]
        ),
        "UM980_JST6.kicad_mod": footprint_1x(
            "UM980_JST6", ["5V", "RX3", "TX3", "RTK", "EVT", "GND"]
        ),
        "UM980_Breakout_Mount.kicad_mod": footprint_um980_mount(),
        "TJA1050_Module.kicad_mod": footprint_1x(
            "TJA1050_Module", ["VCC", "GND", "CTX", "CRX", "CANH", "CANL"]
        ),
        "Opto_DIP4.kicad_mod": footprint_opto(),
        "NMOS_SOT23.kicad_mod": footprint_nmos(),
        "PFET_TO252.kicad_mod": footprint_1x("PFET_TO252", ["G", "D", "S"]),
        "R_0603.kicad_mod": footprint_r0603(),
        "C_0603.kicad_mod": footprint_r0603("C_0603", "C", "C*"),
        "Harness_2x8.kicad_mod": footprint_1x(
            "Harness_2x8", ["+12V", "GND", "IGN", "DI0", "DI1", "RLY0", "RLY1", "NC"]
        ),
        "CAN_Bus_Hdr.kicad_mod": footprint_1x("CAN_Bus_Hdr", ["CANH", "CANL", "GND"]),
        "Compass_I2C.kicad_mod": footprint_1x("Compass_I2C", ["3V3", "GND", "SDA", "SCL"]),
        "USB_Host_4P.kicad_mod": footprint_1x("USB_Host_4P", ["VBUS", "DN", "DP", "GND"]),
        "Term_120.kicad_mod": footprint_1x("Term_120", ["A", "B"]),
    }
    for name, body in mapping.items():
        balance_ok(body, Path(name))
        write(PRETTY / name, body)
    return mapping


# ---------- symbols ----------

def make_symbol(name: str, pins: list[tuple[int, str, str]], footprint: str) -> str:
    h = max(5.08, len(pins) * 2.54 / 2 + 2.54)
    body = [
        f'\t(symbol "{name}"',
        "\t\t(pin_names (offset 1.016))",
        "\t\t(exclude_from_sim no)",
        "\t\t(in_bom yes)",
        "\t\t(on_board yes)",
        f'\t\t(property "Reference" "U" (at 0 {h + 1.27:.2f} 0)'
        f' (effects (font (size 1.27 1.27))))',
        f'\t\t(property "Value" "{name}" (at 0 {-h - 1.27:.2f} 0)'
        f' (effects (font (size 1.27 1.27))))',
        f'\t\t(property "Footprint" "{footprint}" (at 0 0 0)'
        f' (effects (font (size 1.27 1.27)) (hide yes)))',
        '\t\t(property "Datasheet" "" (at 0 0 0)'
        ' (effects (font (size 1.27 1.27)) (hide yes)))',
        '\t\t(property "Description" "" (at 0 0 0)'
        ' (effects (font (size 1.27 1.27)) (hide yes)))',
        f'\t\t(symbol "{name}_0_1"',
        f'\t\t\t(rectangle (start -7.62 {-h:.2f}) (end 7.62 {h:.2f})'
        f' (stroke (width 0.254) (type default)) (fill (type background)))',
        "\t\t)",
        f'\t\t(symbol "{name}_1_1"',
    ]
    for i, (num, pname, ptype) in enumerate(pins):
        y = h - 2.54 - i * 2.54
        body.append(
            f'\t\t\t(pin {ptype} line (at -10.16 {y:.2f} 0) (length 2.54)'
            f' (name "{pname}" (effects (font (size 1.27 1.27))))'
            f' (number "{num}" (effects (font (size 1.27 1.27)))))'
        )
    body += ["\t\t)", "\t)"]
    return "\n".join(body)


SYMBOL_DEFS: list[tuple[str, list[tuple[int, str, str]], str]] = [
    (
        "ESP32_P4_DB_M",
        [
            (1, "VBUS", "power_in"),
            (2, "VSYS", "power_in"),
            (3, "GND", "power_in"),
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
            (32, "IO4", "bidirectional"),
            (34, "IO3", "bidirectional"),
            (35, "IO2", "bidirectional"),
            (36, "SCL8", "bidirectional"),
            (37, "SDA7", "bidirectional"),
            (39, "DM24", "bidirectional"),
            (40, "DP25", "bidirectional"),
        ],
        "companion_carrier:ESP32_P4_WIFI6_DB_M_Socket",
    ),
    (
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
    (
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
    (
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
    (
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
    (
        "Compass_Hdr",
        [
            (1, "3V3", "power_out"),
            (2, "GND", "power_in"),
            (3, "SDA", "bidirectional"),
            (4, "SCL", "bidirectional"),
        ],
        "companion_carrier:Compass_I2C",
    ),
    (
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
    (
        "CAN_Hdr",
        [
            (1, "CANH", "bidirectional"),
            (2, "CANL", "bidirectional"),
            (3, "GND", "power_in"),
        ],
        "companion_carrier:CAN_Bus_Hdr",
    ),
    (
        "OPTO",
        [(1, "A", "passive"), (2, "K", "passive"), (3, "E", "passive"), (4, "C", "passive")],
        "companion_carrier:Opto_DIP4",
    ),
    (
        "PFET",
        [(1, "G", "input"), (2, "D", "passive"), (3, "S", "passive")],
        "companion_carrier:PFET_TO252",
    ),
    (
        "NMOS",
        [(1, "G", "input"), (2, "D", "passive"), (3, "S", "passive")],
        "companion_carrier:NMOS_SOT23",
    ),
    (
        "R",
        [(1, "~", "passive"), (2, "~", "passive")],
        "companion_carrier:R_0603",
    ),
    (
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


def write_symbol_lib() -> str:
    parts = [
        "(kicad_symbol_lib",
        f"\t(version {SYM_VER})",
        '\t(generator "companion_carrier")',
        f'\t(generator_version "{GEN}")',
    ]
    for name, pins, fp in SYMBOL_DEFS:
        parts.append(make_symbol(name, pins, fp))
    parts.append(")")
    text = "\n".join(parts) + "\n"
    balance_ok(text, Path("companion_carrier.kicad_sym"))
    write(LIB / "companion_carrier.kicad_sym", text)
    return text


def embed_lib_symbols() -> str:
    """Symbols embedded in schematic use lib_id-qualified parent names.

    Nested unit bodies (`NAME_0_1` / `NAME_1_1`) must keep the short name —
    KiCad 10 rejects `lib:NAME_0_1` and fails to open the schematic.
    """
    chunks = ["\t(lib_symbols"]
    for name, pins, fp in SYMBOL_DEFS:
        body = make_symbol(name, pins, fp)
        # Qualify only the parent symbol id (first line).
        body = body.replace(f'(symbol "{name}"', f'(symbol "companion_carrier:{name}"', 1)
        indented = "\n".join("\t" + ln if ln else ln for ln in body.splitlines())
        chunks.append(indented)
    chunks.append("\t)")
    return "\n".join(chunks)


# ---------- schematic ----------

def sch_symbol_inst(
    ref: str,
    lib_name: str,
    at: tuple[float, float],
    value: str,
    sheet_uuid: str,
    pin_nums: list[int],
) -> str:
    x, y = at
    lib_id = f"companion_carrier:{lib_name}"
    su = uid()
    pin_lines = "\n".join(f'\t\t(pin "{n}" (uuid "{uid()}"))' for n in pin_nums)
    return dedent(
        f"""\
        \t(symbol (lib_id "{lib_id}") (at {x} {y} 0) (unit 1) (exclude_from_sim no) (in_bom yes) (on_board yes) (dnp no) (fields_autoplaced yes)
        \t\t(uuid "{su}")
        \t\t(property "Reference" "{ref}" (at {x} {y + 10.16} 0) (effects (font (size 1.27 1.27))))
        \t\t(property "Value" "{value}" (at {x} {y - 10.16} 0) (effects (font (size 1.27 1.27))))
        \t\t(property "Footprint" "" (at {x} {y} 0) (effects (font (size 1.27 1.27)) (hide yes)))
        \t\t(property "Datasheet" "" (at {x} {y} 0) (effects (font (size 1.27 1.27)) (hide yes)))
        \t\t(property "Description" "" (at {x} {y} 0) (effects (font (size 1.27 1.27)) (hide yes)))
        {pin_lines}
        \t\t(instances
        \t\t\t(project "{PROJ}"
        \t\t\t\t(path "/{sheet_uuid}"
        \t\t\t\t\t(reference "{ref}")
        \t\t\t\t\t(unit 1)
        \t\t\t\t)
        \t\t\t)
        \t\t)
        \t)"""
    )


def write_schematic(sheet_uuid: str) -> None:
    pin_map = {name: [p[0] for p in pins] for name, pins, _ in SYMBOL_DEFS}
    parts = [
        sch_symbol_inst("U1", "ESP32_P4_DB_M", (40, 80), "ESP32-P4-WIFI6-DB-M", sheet_uuid, pin_map["ESP32_P4_DB_M"]),
        sch_symbol_inst("U2", "NSD15_12S5", (110, 80), "NSD15-12S5", sheet_uuid, pin_map["NSD15_12S5"]),
        sch_symbol_inst("U3", "SIM7600_Conn", (180, 80), "SIM7600G-H", sheet_uuid, pin_map["SIM7600_Conn"]),
        sch_symbol_inst("U4", "UM980_JST6", (40, 160), "UM980 AE", sheet_uuid, pin_map["UM980_JST6"]),
        sch_symbol_inst("J_MAG", "Compass_Hdr", (110, 160), "Compass I2C", sheet_uuid, pin_map["Compass_Hdr"]),
        sch_symbol_inst("J_HARN", "Harness", (180, 160), "Harness", sheet_uuid, pin_map["Harness"]),
        sch_symbol_inst("U5", "TJA1050", (40, 230), "CAN0", sheet_uuid, pin_map["TJA1050"]),
        sch_symbol_inst("U6", "TJA1050", (110, 230), "CAN1", sheet_uuid, pin_map["TJA1050"]),
        sch_symbol_inst("U7", "TJA1050", (180, 230), "CAN2", sheet_uuid, pin_map["TJA1050"]),
        sch_symbol_inst("J_CAN0", "CAN_Hdr", (40, 290), "CAN0", sheet_uuid, pin_map["CAN_Hdr"]),
        sch_symbol_inst("J_CAN1", "CAN_Hdr", (110, 290), "CAN1", sheet_uuid, pin_map["CAN_Hdr"]),
        sch_symbol_inst("J_CAN2", "CAN_Hdr", (180, 290), "CAN2", sheet_uuid, pin_map["CAN_Hdr"]),
        sch_symbol_inst("U8", "OPTO", (250, 80), "IGN", sheet_uuid, pin_map["OPTO"]),
        sch_symbol_inst("U9", "OPTO", (250, 140), "DI0", sheet_uuid, pin_map["OPTO"]),
        sch_symbol_inst("U10", "OPTO", (250, 200), "DI1", sheet_uuid, pin_map["OPTO"]),
        sch_symbol_inst("Q1", "PFET", (250, 260), "Modem VIN cut", sheet_uuid, pin_map["PFET"]),
        sch_symbol_inst("Q2", "NMOS", (310, 260), "RLY0", sheet_uuid, pin_map["NMOS"]),
        sch_symbol_inst("Q3", "NMOS", (360, 260), "RLY1", sheet_uuid, pin_map["NMOS"]),
        sch_symbol_inst("R1", "R", (310, 80), "100k", sheet_uuid, pin_map["R"]),
        sch_symbol_inst("R2", "R", (310, 120), "22k", sheet_uuid, pin_map["R"]),
        sch_symbol_inst("J_USBH", "USB_Host", (310, 180), "USB host", sheet_uuid, pin_map["USB_Host"]),
    ]

    labels = [
        ("+12V", 20, 20),
        ("GND", 20, 30),
        ("+5V", 50, 20),
        ("+3V3", 80, 20),
        ("TWAI0_TX", 20, 45),
        ("TWAI0_RX", 20, 55),
        ("UM980_TX", 50, 45),
        ("UM980_RX", 50, 55),
        ("I2C_SDA", 80, 45),
        ("I2C_SCL", 80, 55),
        ("MODEM_PWR_EN", 110, 45),
        ("MODEM_PWK", 110, 55),
    ]
    label_objs = []
    for name, x, y in labels:
        label_objs.append(
            f'\t(label "{name}" (at {x} {y} 0) (fields_autoplaced yes)\n'
            f'\t\t(effects (font (size 1.27 1.27)) (justify left bottom))\n'
            f'\t\t(uuid "{uid()}")\n'
            f"\t)"
        )

    note = (
        '\t(text "ESP32-P4 companion carrier r0.2 (KiCad 10)\\n'
        "Power: +12V -> NSD15-12S5 -> +5V (P4/UM980); modem VIN via Q1 hard-cut\\n"
        "UM980 AE 1005009578760958 JST6: 5V,RX3,TX3,RTK,EVT,GND; IO22->RX3, IO23<-TX3\\n"
        "Compass header 3V3/GND/SDA/SCL on GPIO7/8 (not UM980 SDA/SCL)\\n"
        'Nets draft: wire in Eeschema next; see README.md"'
        f'\n\t\t(exclude_from_sim no) (at 140 20 0) (effects (font (size 1.27 1.27))'
        f' (justify left top))\n\t\t(uuid "{uid()}")\n\t)'
    )

    sch = "\n".join(
        [
            "(kicad_sch",
            f"\t(version {SCH_VER})",
            '\t(generator "eeschema")',
            f'\t(generator_version "{GEN}")',
            f'\t(uuid "{sheet_uuid}")',
            '\t(paper "A2")',
            "\t(title_block",
            '\t\t(title "ESP32-P4 Companion Carrier")',
            '\t\t(date "2026-03-22")',
            '\t\t(rev "0.2")',
            '\t\t(company "TBox / vad.dashing")',
            '\t\t(comment 1 "MVP carrier: P4-DB-M + 3xTJA + UM980 + compass + SIM7600 + NSD15")',
            "\t)",
            embed_lib_symbols(),
            note,
            *label_objs,
            *parts,
            "\t(sheet_instances",
            '\t\t(path "/" (page "1"))',
            "\t)",
            "\t(embedded_fonts no)",
            ")",
        ]
    )
    balance_ok(sch, Path("esp32-p4-companion-carrier.kicad_sch"))
    write(ROOT / "esp32-p4-companion-carrier.kicad_sch", sch)


# ---------- pcb ----------

def inline_footprint(mod_text: str, ref: str, value: str, at: tuple[float, float], path_uuid: str) -> str:
    """Take a .kicad_mod body and turn it into a board footprint instance."""
    x, y = at
    lines = mod_text.strip().splitlines()
    assert lines[0].startswith("(footprint ")
    assert lines[-1] == ")"
    inner = lines[1:-1]
    name = lines[0].split('"', 2)[1]
    out = [
        f'\t(footprint "{name}"',
        f"\t\t(version {FP_VER})",
        '\t\t(generator "companion_carrier")',
        f'\t\t(generator_version "{GEN}")',
        '\t\t(layer "F.Cu")',
        f'\t\t(uuid "{uid()}")',
        f"\t\t(at {x} {y})",
        f'\t\t(property "Reference" "{ref}" (at 0 -3 unlocked) (layer "F.SilkS")'
        f' (effects (font (size 1 1) (thickness 0.15))))',
        f'\t\t(property "Value" "{value}" (at 0 3 unlocked) (layer "F.Fab")'
        f' (effects (font (size 1 1) (thickness 0.15))))',
        '\t\t(property "Datasheet" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        '\t\t(property "Description" "" (at 0 0 unlocked) (layer "F.Fab")'
        ' (hide yes) (effects (font (size 1 1) (thickness 0.15))))',
        f'\t\t(path "/{path_uuid}")',
        "\t\t(sheetname \"/\")",
        '\t\t(sheetfile "esp32-p4-companion-carrier.kicad_sch")',
        "\t\t(attr through_hole)",
        "\t\t(embedded_fonts no)",
    ]
    # copy pads / graphics from mod, skipping version/generator/layer/attr/property/embedded
    skip_prefixes = (
        "(version ",
        "(generator",
        "(layer ",
        "(descr ",
        "(attr ",
        "(property ",
        "(embedded_fonts",
        "(fp_text reference",
        "(fp_text value",
    )
    for ln in inner:
        s = ln.strip()
        if not s or s.startswith(skip_prefixes):
            continue
        out.append("\t\t" + s)
    out.append("\t)")
    return "\n".join(out)


def write_pcb(fp_map: dict[str, str], sheet_uuid: str) -> None:
    placements = [
        ("U1", "ESP32_P4_WIFI6_DB_M_Socket.kicad_mod", "P4-DB-M", (45, 25)),
        ("U2", "NSD15_12S5.kicad_mod", "NSD15-12S5", (120, 15)),
        ("U3", "SIM7600G_H_Conn.kicad_mod", "SIM7600", (125, 45)),
        ("U4", "UM980_JST6.kicad_mod", "UM980", (30, 55)),
        ("U4M", "UM980_Breakout_Mount.kicad_mod", "UM980 mount", (30, 78)),
        ("J_MAG", "Compass_I2C.kicad_mod", "Compass", (70, 55)),
        ("U5", "TJA1050_Module.kicad_mod", "CAN0", (20, 40)),
        ("U6", "TJA1050_Module.kicad_mod", "CAN1", (55, 40)),
        ("U7", "TJA1050_Module.kicad_mod", "CAN2", (90, 40)),
        ("J_CAN0", "CAN_Bus_Hdr.kicad_mod", "CAN0", (15, 95)),
        ("J_CAN1", "CAN_Bus_Hdr.kicad_mod", "CAN1", (40, 95)),
        ("J_CAN2", "CAN_Bus_Hdr.kicad_mod", "CAN2", (65, 95)),
        ("J_HARN", "Harness_2x8.kicad_mod", "Harness", (100, 95)),
        ("J_USBH", "USB_Host_4P.kicad_mod", "USB host", (140, 70)),
        ("Q1", "PFET_TO252.kicad_mod", "VIN cut", (140, 30)),
    ]
    fps = [
        inline_footprint(fp_map[fn], ref, val, at, sheet_uuid) for ref, fn, val, at in placements
    ]
    outline = [(0, 0), (160, 0), (160, 100), (0, 100), (0, 0)]
    edges = []
    for (x1, y1), (x2, y2) in zip(outline, outline[1:]):
        edges.append(
            f'\t(gr_line (start {x1} {y1}) (end {x2} {y2})'
            f' (stroke (width 0.15) (type solid)) (layer "Edge.Cuts") (uuid "{uid()}"))'
        )

    pcb = "\n".join(
        [
            "(kicad_pcb",
            f"\t(version {PCB_VER})",
            '\t(generator "pcbnew")',
            f'\t(generator_version "{GEN}")',
            "\t(general",
            "\t\t(thickness 1.6)",
            "\t\t(legacy_teardrops no)",
            "\t)",
            '\t(paper "A4")',
            "\t(layers",
            '\t\t(0 "F.Cu" signal)',
            '\t\t(2 "B.Cu" signal)',
            '\t\t(9 "F.Adhes" user "F.Adhesive")',
            '\t\t(11 "B.Adhes" user "B.Adhesive")',
            '\t\t(13 "F.Paste" user)',
            '\t\t(15 "B.Paste" user)',
            '\t\t(5 "F.SilkS" user "F.Silkscreen")',
            '\t\t(7 "B.SilkS" user "B.Silkscreen")',
            '\t\t(1 "F.Mask" user)',
            '\t\t(3 "B.Mask" user)',
            '\t\t(17 "Dwgs.User" user "User.Drawings")',
            '\t\t(19 "Cmts.User" user "User.Comments")',
            '\t\t(21 "Eco1.User" user "User.Eco1")',
            '\t\t(23 "Eco2.User" user "User.Eco2")',
            '\t\t(25 "Edge.Cuts" user)',
            '\t\t(27 "Margin" user)',
            '\t\t(31 "F.CrtYd" user "F.Courtyard")',
            '\t\t(29 "B.CrtYd" user "B.Courtyard")',
            '\t\t(35 "F.Fab" user)',
            '\t\t(33 "B.Fab" user)',
            "\t)",
            "\t(setup",
            "\t\t(pad_to_mask_clearance 0)",
            "\t\t(allow_soldermask_bridges_in_footprints no)",
            "\t\t(tenting (front yes) (back yes))",
            "\t\t(covering (front no) (back no))",
            "\t\t(plugging (front no) (back no))",
            "\t\t(capping no)",
            "\t\t(filling no)",
            "\t\t(pcbplotparams",
            "\t\t\t(layerselection 0x00000000_00000000_55555555_5755f5ff)",
            "\t\t\t(plot_on_all_layers_selection 0x00000000_00000000_00000000_00000000)",
            "\t\t\t(disableapertmacros no)",
            "\t\t\t(usegerberextensions no)",
            "\t\t\t(usegerberattributes yes)",
            "\t\t\t(usegerberadvancedattributes yes)",
            "\t\t\t(creategerberjobfile yes)",
            "\t\t\t(dashed_line_dash_ratio 12)",
            "\t\t\t(dashed_line_gap_ratio 3)",
            "\t\t\t(svgprecision 4)",
            "\t\t\t(plotframeref no)",
            "\t\t\t(mode 1)",
            "\t\t\t(useauxorigin no)",
            "\t\t\t(pdf_front_fp_property_popups yes)",
            "\t\t\t(pdf_back_fp_property_popups yes)",
            "\t\t\t(pdf_metadata yes)",
            "\t\t\t(pdf_single_document no)",
            "\t\t\t(dxfpolygonmode yes)",
            "\t\t\t(dxfimperialunits yes)",
            "\t\t\t(dxfusepcbnewfont yes)",
            "\t\t\t(psnegative no)",
            "\t\t\t(psa4output no)",
            "\t\t\t(plot_black_and_white yes)",
            "\t\t\t(sketchpadsonfab no)",
            "\t\t\t(plotpadnumbers no)",
            "\t\t\t(hidednponfab no)",
            "\t\t\t(sketchdnponfab yes)",
            "\t\t\t(crossoutdnponfab yes)",
            "\t\t\t(subtractmaskfromsilk no)",
            "\t\t\t(outputformat 1)",
            "\t\t\t(mirror no)",
            "\t\t\t(drillshape 1)",
            "\t\t\t(scaleselection 1)",
            '\t\t\t(outputdirectory "")',
            "\t\t)",
            "\t)",
            '\t(net 0 "")',
            *edges,
            # KiCad 10 pcb parser rejects `(at x y unlocked)` on gr_text.
            f'\t(gr_text "ESP32-P4 companion carrier r0.2"'
            f'\n\t\t(at 80 5)'
            f'\n\t\t(layer "F.SilkS")'
            f'\n\t\t(uuid "{uid()}")'
            f'\n\t\t(effects (font (size 1.5 1.5) (thickness 0.2)))'
            f'\n\t)',
            *fps,
            "\t(embedded_fonts no)",
            ")",
        ]
    )
    balance_ok(pcb, Path("esp32-p4-companion-carrier.kicad_pcb"))
    write(ROOT / "esp32-p4-companion-carrier.kicad_pcb", pcb)


# ---------- project ----------

def write_project(sheet_uuid: str) -> None:
    pro = {
        "board": {
            "3dviewports": [],
            "design_settings": {
                "defaults": {},
                "diff_pair_dimensions": [],
                "drc_exclusions": [],
                "meta": {"version": 2},
                "rule_severities": {},
                "rules": {},
                "track_widths": [],
                "via_dimensions": [],
                "zones_allow_external_fillets": False,
            },
            "layer_presets": [],
            "viewports": [],
        },
        "boards": [],
        "cvpcb": {"equivalence_files": []},
        "erc": {
            "erc_exclusions": [],
            "meta": {"version": 0},
            "pin_map": [[0] * 12 for _ in range(12)],
            "rule_severities": {},
        },
        "libraries": {
            "pinned_footprint_libs": ["companion_carrier"],
            "pinned_symbol_libs": ["companion_carrier"],
        },
        "meta": {"filename": f"{PROJ}.kicad_pro", "version": 3},
        "net_settings": {
            "classes": [
                {
                    "bus_width": 12,
                    "clearance": 0.2,
                    "diff_pair_gap": 0.25,
                    "diff_pair_via_gap": 0.25,
                    "diff_pair_width": 0.2,
                    "line_style": 0,
                    "microvia_diameter": 0.3,
                    "microvia_drill": 0.1,
                    "name": "Default",
                    "pcb_color": "rgba(0, 0, 0, 0.000)",
                    "priority": 2147483647,
                    "schematic_color": "rgba(0, 0, 0, 0.000)",
                    "track_width": 0.2,
                    "via_diameter": 0.6,
                    "via_drill": 0.3,
                    "wire_width": 6,
                }
            ],
            "meta": {"version": 5},
            "net_colors": None,
            "netclass_assignments": None,
            "netclass_patterns": [],
        },
        "pcbnew": {
            "last_paths": {
                "gencad": "",
                "idf": "",
                "netlist": "",
                "plot": "",
                "pos_files": "",
                "specctra_dsn": "",
                "step": "",
                "svg": "",
                "vrml": "",
            },
            "page_layout_descr_file": "",
        },
        "schematic": {
            "annotate_start_num": 0,
            "drawing": {
                "default_line_thickness": 6.0,
                "default_text_size": 50.0,
            },
            "legacy_lib_dir": "",
            "legacy_lib_list": [],
            "meta": {"version": 1},
            "net_format_name": "",
            "page_layout_descr_file": "",
            "plot_directory": "",
            "spice_current_sheet_as_root": False,
            "spice_external_command": 'spice "%I"',
            "spice_save_all_currents": False,
            "spice_save_all_voltages": False,
            "subpart_first_id": 65,
            "subpart_id_separator": 0,
            "top_level_sheets": [
                {
                    "filename": f"{PROJ}.kicad_sch",
                    "name": PROJ,
                    "uuid": sheet_uuid,
                }
            ],
            "variants": [],
        },
        "sheets": [[sheet_uuid, PROJ]],
        "text_variables": {},
    }
    write(ROOT / f"{PROJ}.kicad_pro", json.dumps(pro, indent=2) + "\n")
    write(
        ROOT / "fp-lib-table",
        "(fp_lib_table\n"
        "  (version 7)\n"
        '  (lib (name "companion_carrier")(type "KiCad")'
        '(uri "${KIPRJMOD}/libs/companion_carrier.pretty")(options "")'
        '(descr "Carrier footprints"))\n'
        ")\n",
    )
    write(
        ROOT / "sym-lib-table",
        "(sym_lib_table\n"
        "  (version 7)\n"
        '  (lib (name "companion_carrier")(type "KiCad")'
        '(uri "${KIPRJMOD}/libs/companion_carrier.kicad_sym")(options "")'
        '(descr "Carrier symbols"))\n'
        ")\n",
    )


def write_docs() -> None:
    readme = dedent(
        """\
        # ESP32-P4 Companion Carrier (MVP)

        Несущая плата под **Waveshare ESP32-P4-WIFI6-DB-M** для автомобильного компаньона TBox:
        3×CAN (TJA1050), UM980 RTK, выносной компас I2C, Waveshare SIM7600G-H, DC-DC Mean Well **NSD15-12S5**,
        оптронные DI (IGN + 2), драйверы 2 реле, делитель АКБ → ADC.

        План: [`docs/ESP32_P4_COMPANION_PLAN_RU.md`](../../docs/ESP32_P4_COMPANION_PLAN_RU.md).

        ## KiCad 10

        Открывать **`esp32-p4-companion-carrier.kicad_pro`** в **KiCad 10**.

        Форматы файлов (как пишет KiCad 10.0):

        | Файл | version |
        |------|---------|
        | `.kicad_sch` | `20260306` |
        | `.kicad_pcb` / `.kicad_mod` | `20260206` |
        | `.kicad_sym` | `20251024` |

        r0.1 не открывался: лишняя `)` после `(lib_symbols)`, UUID не в формате UUID,
        урезанный `.kicad_pro` без `top_level_sheets`, заголовки KiCad 8.

        r0.2 всё ещё не открывался в KiCad 10.0.5: у вложенных unit-символов был
        префикс `lib:NAME_0_1` (нужно короткое `NAME_0_1`), а у `gr_text` —
        `(at x y unlocked)` (pcbnew ждёт только `(at x y)`).

        Перегенерация:

        ```bash
        python3 hardware/esp32-p4-companion-carrier/gen_kicad.py
        ```

        ## Карта GPIO (план §3.3)

        | Функция | GPIO |
        |---------|------|
        | TWAI0 TX/RX | 2 / 3 |
        | TWAI1 TX/RX | 4 / 5 |
        | TWAI2 TX/RX | 20 / 21 |
        | UM980 UART | 22→RX3 / 23←TX3 |
        | Mag I2C | 7 / 8 |
        | ADC бортсети | 49 |
        | Ignition / DI0 / DI1 | 28 / 31 / 32 |
        | Relay0 / 1 | 29 / 30 |
        | MODEM_PWR_EN / PWK | 33 / 46 |
        | USB host DP/DM | 25 / 24 |

        ## UM980

        AE [1005009578760958](https://aliexpress.ru/item/1005009578760958.html) sku `12000049520356660`.  
        Жгут 6P: `5V / RX3 / TX3 / RTK / EVT / GND`. SDA/SCL на модуле — I2C GNSS, не компас.

        ## Статус

        - r0.3: проверено `kicad-cli` 10.0.5 (`sch/pcb upgrade` успешно).
        - Далее: проводники в Eeschema, ERC/DRC, сверловка по железу, Gerber.
        """
    )
    bom = dedent(
        """\
        # BOM — ESP32-P4 Companion Carrier r0.2

        | # | Поз. | Кол. | Что | Источник / примечание |
        |---|------|------|-----|------------------------|
        | 1 | U1 | 1 | ESP32-P4-WIFI6-DB-M (без MIPI) | Waveshare |
        | 2 | U2 | 1 | Mean Well NSD15-12S5 | 12→5 V |
        | 3 | U3 | 1 | Waveshare SIM7600G-H 4G Module | + LTE MAIN |
        | 4 | U4 | 1 | Unicore UM980 breakout | AE 1005009578760958 |
        | 5 | — | 1 | GNSS антенна SMA | к UM980 |
        | 6 | J_MAG | 1 | Магнитометр I2C 3.3 V | RM3100 / IST8310 / … |
        | 7 | U5–U7 | 3 | TJA1050 CAN module | 6-pin |
        | 8 | Rterm | 3 | 120 Ω | CAN |
        | 9 | U8–U10 | 3 | PC817 / 4N25 | IGN, DI0, DI1 |
        | 10 | Q1 | 1 | P-FET ≥3 A pulse | modem VIN cut |
        | 11 | Q2–Q3 | 2 | NMOS SOT-23 | реле |
        | 12 | R1/R2 | 2 | 100k + 22k | делитель 12 V → ADC |
        | 13 | F1 | 1 | Предохранитель ~3–5 A | +12 V |
        | 14 | J_HARN | 1 | Header 2.54 1×8 | жгут |
        | 15 | J_CANx | 3 | Header 2.54 1×3 | CAN |
        | 16 | — | 1 | Carrier PCB | этот проект |
        """
    )
    write(ROOT / "README.md", readme)
    write(ROOT / "BOM.md", bom)


def validate_with_kicad_cli() -> None:
    """Optional load-test via local KiCad 10 kicad-cli."""
    import shutil
    import subprocess

    cli = shutil.which("kicad-cli")
    if not cli:
        for candidate in (
            Path(r"C:\Program Files\KiCad\10.0\bin\kicad-cli.exe"),
            Path("/usr/bin/kicad-cli"),
        ):
            if candidate.exists():
                cli = str(candidate)
                break
    if not cli:
        print("kicad-cli not found; skip load validation")
        return
    checks = [
        ["sch", "upgrade", str(ROOT / f"{PROJ}.kicad_sch")],
        ["pcb", "upgrade", str(ROOT / f"{PROJ}.kicad_pcb")],
        ["sym", "upgrade", str(LIB / "companion_carrier.kicad_sym")],
        ["fp", "upgrade", str(PRETTY)],
    ]
    for args in checks:
        p = subprocess.run([cli, *args], capture_output=True, text=True, encoding="utf-8", errors="replace")
        if p.returncode != 0:
            raise SystemExit(
                f"kicad-cli {' '.join(args)} failed ({p.returncode}): "
                f"{(p.stderr or p.stdout).strip()}"
            )
        print("kicad-cli ok:", " ".join(args[:2]))


def main() -> None:
    sheet_uuid = uid()
    fps = write_footprints()
    write_symbol_lib()
    write_project(sheet_uuid)
    write_schematic(sheet_uuid)
    write_pcb(fps, sheet_uuid)
    write_docs()
    for p in [
        ROOT / f"{PROJ}.kicad_sch",
        ROOT / f"{PROJ}.kicad_pcb",
        LIB / "companion_carrier.kicad_sym",
    ]:
        balance_ok(p.read_text(encoding="utf-8"), p)
    validate_with_kicad_cli()
    print("OK sheet", sheet_uuid)


if __name__ == "__main__":
    main()
