#!/usr/bin/env python3
"""
Send a scripted series of can_command actions to the TBox Monitor External HTTP
API, to verify that they reach the head unit CAN bus where the ESP32 climate
panel logs all frames to SD.

Stdlib only. Shares the token file with tbox_external_api_pair.py
(~/.tbox_external_api_token.json, JSON with accessToken).

Workflow:
  1. Enable CAN log on the ESP32 climate panel (btn_can_log).
  2. Run this script: it checks /v1/health, validates write schemes from
     /v1/catalog, then sends the preset series (or a custom list via
     --send) through POST /v1/actions/invoke (<=20 actions per request,
     longer series are split automatically).
  3. Turn the CAN log off, pull /sdcard/canlog/can_*.txt from the HU, decode
     with tools/can_log_to_xlsx.py and match timestamps with the script output.

Presets:
  full (default) — every HVAC write the API exposes that maps to climate TX
    (IHU_5 0x52F and related): AC, temps L/R, fan 0..7, AUTO, blow modes,
    recirc, SYNC, rear defrost, AC MAX, ECO/Comfort/Strong, Front OFF, blower
    delay. Use this for a complete climate canlog fingerprint.
  power_on_fan_face — short series matching the original bench script
    (AC on → temp 22.0 → fan 3 → face → recirc off).
  all_can — every catalog can_command with a non-null `write` schema (binary /
    options / number / optional pulse). Values come from write.options[].value
    (raw / portable keys) — not from display min/max (°C, km/h), which would
    fail AutomationCanCatalog.isAllowed. Pulse (trunk) is off unless
    --include-pulse.
  dry_run — same actions as full, print only, send nothing.
  none — only --send extras.

Expected sparse IHU_5 (0x52F) fingerprints for the main fields (3×~100 ms):
  AC on/off          F7 20 … / F7 10 …
  temp left 22.0     F7 … 58 …
  fan N              {N:X}7 …   (ModeAdjust idle=7)
  AUTO on/off        F7 … 10 … / F7 … 08 … in b4
  mode face..defrost F0 / F1 / F2 / F3 / F4 …
  recirc on/off      F7 01 … / F7 02 … in b1
  SYNC on/off        F7 … 02 / F7 … 01 in b6
  rear on/off        F7 80 … / F7 40 … in b1

Examples:
  python3 tools/tbox_climate_can_test.py --check-only
  python3 tools/tbox_climate_can_test.py --preset dry_run
  python3 tools/tbox_climate_can_test.py --preset full
  python3 tools/tbox_climate_can_test.py --preset all_can --dry-run
  python3 tools/tbox_climate_can_test.py --preset all_can --include-pulse
  python3 tools/tbox_climate_can_test.py --preset power_on_fan_face
  python3 tools/tbox_climate_can_test.py --send 36=2 --send vehicle:188=on
"""

from __future__ import annotations

import argparse
import io
import json
import math
import sys
import time
from pathlib import Path
from typing import Any, Optional

if sys.stdout.encoding and sys.stdout.encoding.lower() not in ("utf-8", "utf8"):
    sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding="utf-8", errors="replace")
    sys.stderr = io.TextIOWrapper(sys.stderr.buffer, encoding="utf-8", errors="replace")

sys.path.insert(0, str(Path(__file__).resolve().parent))
from tbox_external_api_pair import (  # noqa: E402
    ApiError,
    base_url,
    load_token,
    request_json,
    DEFAULT_HOST,
    DEFAULT_PORT,
    DEFAULT_TOKEN_FILE,
)

MAX_ACTIONS_PER_REQUEST = 20

# MbCanCatalog HVAC propertyIds on the vehicle bus (see docs/MBCAN_VHAL_PARAMETERS_RU.md).
HVAC_BUS = "vehicle"
HVAC_LABELS: dict[int, str] = {
    36: "HVAC_POWER",  # AC compressor
    37: "HVAC_TEMPERATURE_LEFT",
    38: "HVAC_FAN_SPEED",
    39: "HVAC_AIR_RECIRCULATION",
    40: "HVAC_FAN_DIRECTION",
    41: "HVAC_DEFROSTER",  # rear glass + mirrors
    52: "HVAC_BLOWER_DELAY",  # AC clean when locked
    90: "HVAC_FRONT_OFF",
    94: "HVAC_SYNC_SWITCH",
    110: "HVAC_AUTO",
    111: "HVAC_TEMPERATURE_RIGHT",
    140: "HVAC_CUSTOM",  # ECO / Comfort / Strong
    228: "HVAC_AC_MAX",
}

# Write values for A9 mbCAN / External API (docs/MBCAN_VHAL_PARAMETERS_RU.md).
VALUE_HINTS: dict[int, str] = {
    36: "1=off, 2=on (AC)",
    37: "°C×10, 160..300 step 5 (16.0..30.0)",
    38: "0..7",
    39: "1=recirc on (внутри), 2=off (снаружи)",
    40: "1=face, 2=foot, 3=face_foot, 4=defrost, 5=defrost_foot",
    41: "1=off, 2=on (заднее стекло+зеркала)",
    52: "1=off, 2=on (очистка AC при запирании)",
    90: "1=climate off (UI On), 2=climate on (UI Off)",
    94: "1=off, 2=on (SYNC)",
    110: "1=off, 2=on (AUTO)",
    111: "°C×10, 160..300 step 5",
    140: "1=ECO, 2=Comfort, 3=Strong",
    228: "1=off, 2=on (AC MAX)",
}

WRITE_KIND_BINARY = "binary"
WRITE_KIND_OPTIONS = "options"
WRITE_KIND_NUMBER = "number"
WRITE_KIND_PULSE = "pulse"


def _cmd(
    property_id: int,
    value: Any,
    *,
    bus: str = HVAC_BUS,
    operation: str = "set",
) -> dict[str, Any]:
    return {
        "type": "can_command",
        "bus": bus,
        "propertyId": property_id,
        "operation": operation,
        "value": value,
    }


# Short series: same as the first bench script / can_000008.
PRESET_POWER_ON_FAN_FACE: list[dict[str, Any]] = [
    _cmd(36, 2),   # AC on  → F7 20
    _cmd(37, 220), # temp L 22.0 → …58
    _cmd(38, 3),   # fan 3 → 37
    _cmd(40, 1),   # face → F0
    _cmd(39, 2),   # recirc off → F7 02
]

# Full series for a complete canlog: every catalog HVAC write + all discrete values.
PRESET_FULL: list[dict[str, Any]] = [
    _cmd(36, 2),
    _cmd(36, 1),
    _cmd(36, 2),
    _cmd(37, 160),
    _cmd(37, 220),
    _cmd(37, 225),
    _cmd(37, 300),
    _cmd(111, 220),
    _cmd(111, 230),
    _cmd(111, 220),
    *[_cmd(38, level) for level in range(0, 8)],
    _cmd(110, 2),
    _cmd(110, 1),
    *[_cmd(40, mode) for mode in (1, 2, 3, 4, 5)],
    _cmd(40, 1),
    _cmd(39, 1),
    _cmd(39, 2),
    _cmd(94, 2),
    _cmd(94, 1),
    _cmd(41, 2),
    _cmd(41, 1),
    _cmd(228, 2),
    _cmd(228, 1),
    *[_cmd(140, mode) for mode in (1, 2, 3)],
    _cmd(90, 1),
    _cmd(90, 2),
    _cmd(52, 2),
    _cmd(52, 1),
]

PRESETS: dict[str, list[dict[str, Any]]] = {
    "power_on_fan_face": PRESET_POWER_ON_FAN_FACE,
    "full": PRESET_FULL,
}

DEFAULT_PRESET = "full"
DEFAULT_HTTP_TIMEOUT_S = 10.0


def _pretty(data: Any) -> str:
    return json.dumps(data, ensure_ascii=False, indent=2)


def describe_action(action: dict[str, Any], labels: Optional[dict[tuple[str, int], str]] = None) -> str:
    kind = action.get("type")
    if kind == "delay":
        return f"delay {action.get('durationMillis')} ms"
    if kind == "can_command":
        pid = action.get("propertyId")
        bus = str(action.get("bus") or HVAC_BUS)
        label = None
        if isinstance(pid, int) and labels is not None:
            label = labels.get((bus, pid))
        if label is None and isinstance(pid, int):
            label = HVAC_LABELS.get(pid)
        if label is None:
            label = "?"
        hint = VALUE_HINTS.get(pid, "") if isinstance(pid, int) else ""
        suffix = f"  [{hint}]" if hint else ""
        return (
            f"can_command {bus}/{label} (propertyId={pid}) "
            f"{action.get('operation')}={action.get('value')!r}{suffix}"
        )
    return _pretty(action)


def parse_send(spec: str) -> dict[str, Any]:
    """Parse --send as [bus:]propertyId=value (bus defaults to vehicle)."""
    if "=" not in spec:
        raise ApiError(f"--send expects [bus:]propertyId=value, got {spec!r}")
    left, right = (part.strip() for part in spec.split("=", 1))
    bus = HVAC_BUS
    pid_text = left
    if ":" in left:
        bus_part, pid_text = (part.strip() for part in left.split(":", 1))
        if not bus_part:
            raise ApiError(f"Empty bus in --send {spec!r}")
        bus = bus_part
    try:
        pid = int(pid_text, 0)
    except ValueError as exc:
        raise ApiError(f"Bad propertyId in --send {spec!r}: {pid_text!r}") from exc
    value: Any
    try:
        value = int(right, 0)
    except ValueError:
        value = right
    return _cmd(pid, value, bus=bus)


def iter_can_commands(catalog: dict[str, Any]) -> list[dict[str, Any]]:
    actions = catalog.get("actionTypes")
    if not isinstance(actions, list):
        raise ApiError("catalog has no actionTypes list")
    out: list[dict[str, Any]] = []
    for item in actions:
        if isinstance(item, dict) and item.get("type") == "can_command":
            out.append(item)
    return out


def catalog_labels(catalog: dict[str, Any]) -> dict[tuple[str, int], str]:
    labels: dict[tuple[str, int], str] = {}
    for item in iter_can_commands(catalog):
        pid = item.get("propertyId")
        bus = item.get("bus")
        label = item.get("label")
        if isinstance(pid, int) and isinstance(bus, str) and isinstance(label, str) and label:
            labels[(bus, pid)] = label
    return labels


def _pick_operation(item: dict[str, Any], write_kind: str) -> str:
    operations = item.get("operations")
    ops = [str(op) for op in operations] if isinstance(operations, list) else []
    if write_kind == WRITE_KIND_PULSE:
        for candidate in ("trunk_pulse", "pulse"):
            if candidate in ops:
                return candidate
        return "trunk_pulse"
    if "set" in ops:
        return "set"
    if ops:
        return ops[0]
    return "set"


def _option_values(write: dict[str, Any]) -> list[Any]:
    options = write.get("options")
    if not isinstance(options, list):
        return []
    values: list[Any] = []
    for option in options:
        if isinstance(option, dict) and "value" in option:
            values.append(option["value"])
    return values


def _number_sample_values(write: dict[str, Any]) -> list[Any]:
    """Fallback when write.options is empty. Prefer _invoke_values — min/max may be
    display units (°C, km/h) while invoke needs raw option values."""
    try:
        minimum = float(write["min"])
        maximum = float(write["max"])
    except (KeyError, TypeError, ValueError) as exc:
        raise ApiError(f"number write schema missing min/max: {write!r}") from exc
    step_raw = write.get("step")
    try:
        step = float(step_raw) if step_raw is not None else 1.0
    except (TypeError, ValueError):
        step = 1.0
    if step <= 0:
        step = 1.0

    def snap(value: float) -> Any:
        steps = round((value - minimum) / step)
        snapped = minimum + steps * step
        if snapped < minimum:
            snapped = minimum
        if snapped > maximum:
            snapped = maximum
        if abs(step - round(step)) < 1e-9 and abs(snapped - round(snapped)) < 1e-9:
            return int(round(snapped))
        return round(snapped, 6)

    mid = (minimum + maximum) / 2.0
    samples = [snap(minimum), snap(mid), snap(maximum)]
    unique: list[Any] = []
    for value in samples:
        if value not in unique:
            unique.append(value)
    span_steps = int(math.floor((maximum - minimum) / step + 1e-9)) + 1
    if 2 < span_steps <= 16:
        ladder: list[Any] = []
        cursor = minimum
        for _ in range(span_steps):
            ladder.append(snap(cursor))
            cursor += step
        return ladder
    return unique


def _invoke_values(write: dict[str, Any], kind: str) -> list[Any]:
    """Values safe for POST /v1/actions/invoke (must pass AutomationCanCatalog.isAllowed).

    For `number`, catalog min/max/step are often display-scale (HVAC °C, overspeed km/h)
    while options[].value holds the wire/raw (or portable key) the validator accepts.
    Always prefer options when present.
    """
    if kind in (
        WRITE_KIND_BINARY,
        WRITE_KIND_OPTIONS,
        WRITE_KIND_PULSE,
        WRITE_KIND_NUMBER,
    ):
        from_options = _option_values(write)
        if from_options:
            # Keep full discrete ladders; subsample only very wide number lists.
            if kind == WRITE_KIND_NUMBER and len(from_options) > 32:
                mid = len(from_options) // 2
                picked = [from_options[0], from_options[mid], from_options[-1]]
                unique: list[Any] = []
                for value in picked:
                    if value not in unique:
                        unique.append(value)
                return unique
            return from_options
    if kind == WRITE_KIND_NUMBER:
        return _number_sample_values(write)
    return []


def build_all_can_commands(
    catalog: dict[str, Any],
    *,
    include_pulse: bool = False,
) -> list[dict[str, Any]]:
    """Every catalog can_command with write!=null → one invoke per discrete value."""
    commands: list[dict[str, Any]] = []
    skipped_null = 0
    skipped_pulse = 0
    for item in iter_can_commands(catalog):
        write = item.get("write")
        if write is None:
            skipped_null += 1
            continue
        if not isinstance(write, dict):
            continue
        kind = str(write.get("kind") or "")
        pid = item.get("propertyId")
        bus = item.get("bus")
        if not isinstance(pid, int) or not isinstance(bus, str):
            continue
        if kind == WRITE_KIND_PULSE and not include_pulse:
            skipped_pulse += 1
            continue
        operation = _pick_operation(item, kind)
        values = _invoke_values(write, kind)
        if not values:
            continue
        for value in values:
            commands.append(_cmd(pid, value, bus=bus, operation=operation))
    print(
        f"all_can: {len(commands)} commands "
        f"(skipped write=null: {skipped_null}, pulse skipped: {skipped_pulse}"
        f"{'' if include_pulse else '; pass --include-pulse to enable'})",
        flush=True,
    )
    return commands


def resolve_preset_commands(
    preset: str,
    *,
    catalog: Optional[dict[str, Any]] = None,
    include_pulse: bool = False,
) -> list[dict[str, Any]]:
    if preset == "none":
        return []
    if preset == "dry_run":
        return list(PRESETS[DEFAULT_PRESET])
    if preset == "all_can":
        if catalog is None:
            raise ApiError("preset all_can needs a live /v1/catalog")
        return build_all_can_commands(catalog, include_pulse=include_pulse)
    if preset not in PRESETS:
        known = ", ".join([*PRESETS, "all_can", "dry_run", "none"])
        raise ApiError(f"Unknown --preset {preset!r} (use {known})")
    return list(PRESETS[preset])


def build_actions(
    commands: list[dict[str, Any]],
    sends: list[dict[str, Any]],
    gap_ms: int,
) -> list[dict[str, Any]]:
    series = list(commands)
    series.extend(sends)
    actions: list[dict[str, Any]] = []
    for index, command in enumerate(series):
        if index > 0 and gap_ms > 0:
            actions.append({"type": "delay", "durationMillis": gap_ms})
        actions.append(command)
    return actions


def check_health(root: str, timeout_s: float) -> dict[str, Any]:
    status, data = request_json("GET", f"{root}/v1/health", timeout_s=timeout_s)
    if status != 200 or not isinstance(data, dict) or data.get("ok") is not True:
        raise ApiError(f"Unexpected health response HTTP {status}: {_pretty(data)}", status=status, body=data)
    return data


def fetch_catalog(root: str, token: str, timeout_s: float) -> dict[str, Any]:
    status, catalog = request_json("GET", f"{root}/v1/catalog", token=token, timeout_s=timeout_s)
    if status != 200 or not isinstance(catalog, dict):
        raise ApiError(f"catalog failed HTTP {status}: {_pretty(catalog)}", status=status, body=catalog)
    return catalog


def summarize_catalog(catalog: dict[str, Any]) -> int:
    version = catalog.get("catalogVersion")
    print(f"catalogVersion={version}", flush=True)
    can_items = iter_can_commands(catalog)
    if not can_items:
        raise ApiError("catalog has no can_command actionTypes")

    writable = 0
    write_null = 0
    pulse = 0
    present_hvac: set[int] = set()
    for item in can_items:
        pid = item.get("propertyId")
        write = item.get("write")
        bus = item.get("bus")
        label = item.get("label") or HVAC_LABELS.get(pid if isinstance(pid, int) else -1, "?")
        if write is None:
            write_null += 1
            write_note = "no"
        elif isinstance(write, dict):
            writable += 1
            kind = write.get("kind")
            write_note = f"yes/{kind}"
            if kind == WRITE_KIND_PULSE:
                pulse += 1
        else:
            write_note = "yes/?"
        if isinstance(pid, int) and pid in HVAC_LABELS and bus == HVAC_BUS:
            present_hvac.add(pid)
            print(
                f"  HVAC {HVAC_LABELS[pid]}: operations={item.get('operations')} "
                f"write={write_note} safety={item.get('safety')}",
                flush=True,
            )
        elif write is not None:
            print(
                f"  {bus}/{label} (propertyId={pid}): operations={item.get('operations')} "
                f"write={write_note} safety={item.get('safety')}",
                flush=True,
            )

    missing = [pid for pid in sorted(HVAC_LABELS) if pid not in present_hvac]
    if not present_hvac:
        raise ApiError("No HVAC can_command entries in catalog — update the APK on the HU")
    if missing:
        print(
            "  warning: catalog missing HVAC ids "
            f"{', '.join(f'{p}={HVAC_LABELS[p]}' for p in missing)} "
            "(full preset may fail those steps)",
            flush=True,
        )
    print(
        f"  summary: can_command={len(can_items)} writable={writable} "
        f"write_null={write_null} pulse={pulse}",
        flush=True,
    )
    return version if isinstance(version, int) else -1


def split_batches(actions: list[dict[str, Any]]) -> list[list[dict[str, Any]]]:
    return [actions[i : i + MAX_ACTIONS_PER_REQUEST] for i in range(0, len(actions), MAX_ACTIONS_PER_REQUEST)]


def invoke_actions(
    root: str,
    token: str,
    timeout_s: float,
    actions: list[dict[str, Any]],
    labels: Optional[dict[tuple[str, int], str]] = None,
) -> bool:
    all_ok = True
    batches = split_batches(actions)
    for batch_index, batch in enumerate(batches):
        started = time.strftime("%H:%M:%S")
        print(f"[{started}] invoke batch {batch_index + 1}/{len(batches)} ({len(batch)} actions)", flush=True)
        status, payload = request_json(
            "POST",
            f"{root}/v1/actions/invoke",
            token=token,
            body={"actions": batch},
            timeout_s=max(timeout_s, 30.0),
        )
        if status != 200 or not isinstance(payload, dict):
            raise ApiError(f"invoke failed HTTP {status}: {_pretty(payload)}", status=status, body=payload)
        results = payload.get("results")
        if not isinstance(results, list) or len(results) != len(batch):
            raise ApiError(
                f"invoke returned {len(results) if isinstance(results, list) else '?'} "
                f"results for {len(batch)} actions"
            )
        for index, (action, result) in enumerate(zip(batch, results)):
            if not isinstance(result, dict):
                print(f"  #{index + 1}: malformed result {_pretty(result)}")
                all_ok = False
                continue
            ok = result.get("success")
            message = result.get("message")
            print(
                f"  #{index + 1}: success={ok} message={message!r}  <- {describe_action(action, labels)}",
                flush=True,
            )
            if ok is not True:
                all_ok = False
    return all_ok


def parse_args(argv: Optional[list[str]] = None) -> argparse.Namespace:
    preset_help = (
        f"Preset series: {DEFAULT_PRESET!r} (default, complete HVAC), "
        "'power_on_fan_face' (short), 'all_can' (every catalog write), "
        f"'dry_run' (print {DEFAULT_PRESET!r}, send nothing), 'none'"
    )
    parser = argparse.ArgumentParser(
        description="Send can_command series via TBox Monitor External API (HVAC + full catalog).",
    )
    parser.add_argument("--host", default=DEFAULT_HOST, help=f"HU IP (default {DEFAULT_HOST})")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, help=f"API port (default {DEFAULT_PORT})")
    parser.add_argument(
        "--token-file",
        type=Path,
        default=DEFAULT_TOKEN_FILE,
        help=f"JSON file with accessToken (default {DEFAULT_TOKEN_FILE})",
    )
    parser.add_argument(
        "--token",
        default="",
        help="Use this accessToken instead of the token file (not saved)",
    )
    parser.add_argument(
        "--timeout",
        type=float,
        default=DEFAULT_HTTP_TIMEOUT_S,
        help=f"HTTP timeout seconds (default {DEFAULT_HTTP_TIMEOUT_S})",
    )
    parser.add_argument("--preset", default=DEFAULT_PRESET, help=preset_help)
    parser.add_argument(
        "--send",
        action="append",
        default=[],
        metavar="[BUS:]PROPERTYID=VALUE",
        help="Extra can_command, e.g. --send 36=2 or --send vehicle:188=on; appended after the preset",
    )
    parser.add_argument(
        "--gap-ms",
        type=int,
        default=1500,
        help="Delay between commands in the series (default 1500)",
    )
    parser.add_argument(
        "--include-pulse",
        action="store_true",
        help="For --preset all_can: also send pulse writes (trunk open/close)",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Print the action series and exit without invoking (works with any preset)",
    )
    parser.add_argument(
        "--catalog-only",
        action="store_true",
        help="Only run health + catalog checks, send nothing",
    )
    parser.add_argument(
        "--check-only",
        action="store_true",
        help="Alias kept for habit: same as --catalog-only",
    )
    parser.add_argument(
        "--list-presets",
        action="store_true",
        help="Print preset names and command counts, then exit",
    )
    return parser.parse_args(argv)


def main(argv: Optional[list[str]] = None) -> int:
    args = parse_args(argv)

    if args.list_presets:
        for name, commands in PRESETS.items():
            print(f"{name}: {len(commands)} commands")
        print("all_can: built from live /v1/catalog (write!=null; pulse gated)")
        print(f"dry_run: same as {DEFAULT_PRESET!r}, send nothing")
        print("none: only --send extras")
        return 0

    root = base_url(args.host, args.port)
    print(f"target {root}", flush=True)

    try:
        health = check_health(root, args.timeout)
        print("health:")
        print(_pretty(health))

        token = args.token.strip() or None
        if token is None:
            payload = load_token(args.token_file)
            if payload is None:
                raise ApiError(
                    f"No accessToken in {args.token_file}; create it on ГУ (Настройки → API → «Создать токен») "
                    "or pass --token"
                )
            token = str(payload["accessToken"])
            print(f"using token from {args.token_file}", flush=True)

        catalog = fetch_catalog(root, token, args.timeout)
        summarize_catalog(catalog)
        labels = catalog_labels(catalog)

        if args.catalog_only or args.check_only:
            print("\ncatalog-only mode: nothing sent", flush=True)
            print("OK", flush=True)
            return 0

        sends = [parse_send(spec) for spec in args.send]
        commands = resolve_preset_commands(
            args.preset,
            catalog=catalog,
            include_pulse=args.include_pulse,
        )
        actions = build_actions(commands, sends, args.gap_ms)
        if not actions:
            raise ApiError("Nothing to send: use --preset or --send")

        print("\nactions to send:", flush=True)
        for index, action in enumerate(actions):
            print(f"  {index + 1:2d}. {describe_action(action, labels)}", flush=True)
        if args.preset == "dry_run" or args.dry_run:
            print("\ndry run: nothing sent", flush=True)
            return 0

        print("\nВключите CAN-лог на панели (btn_can_log), если ещё не включён.", flush=True)
        time.sleep(2.0)
        ok = invoke_actions(root, token, args.timeout, actions, labels=labels)
        print("\nТеперь выключите CAN-лог, заберите canlog/can_*.txt с ГУ и разберите:", flush=True)
        print("  python3 tools/can_log_to_xlsx.py <can_XXXXXX.txt> -o climate_test.xlsx", flush=True)
        print("\nOK — series sent" if ok else "\nDONE with errors (see results above)", flush=True)
        return 0 if ok else 1
    except ApiError as exc:
        print(f"\nERROR: {exc}", file=sys.stderr)
        if exc.body is not None:
            print(_pretty(exc.body), file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
