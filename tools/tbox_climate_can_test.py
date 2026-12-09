#!/usr/bin/env python3
"""
Send a scripted series of climate can_command actions to the TBox Monitor
External HTTP API, to verify that they reach the head unit CAN bus where the
ESP32 climate panel logs all frames to SD.

Stdlib only. Shares the token file with tbox_external_api_pair.py
(~/.tbox_external_api_token.json, JSON with accessToken).

Workflow:
  1. Enable CAN log on the ESP32 climate panel (btn_can_log).
  2. Run this script: it checks /v1/health, validates the climate write schemes
     from /v1/catalog, then sends the preset series (or a custom list via
     --send propertyId=value) through POST /v1/actions/invoke (<=20 actions per
     request, longer series are split automatically).
  3. Turn the CAN log off, pull /sdcard/canlog/can_*.txt from the HU, decode
     with tools/can_log_to_xlsx.py and match timestamps with the script output.

Presets:
  full (default) — every HVAC write the API exposes that maps to climate TX
    (IHU_5 0x52F and related): AC, temps L/R, fan 0..7, AUTO, blow modes,
    recirc, SYNC, rear defrost, AC MAX, ECO/Comfort/Strong, Front OFF, blower
    delay. Use this for a complete canlog fingerprint.
  power_on_fan_face — short series matching the original bench script
    (AC on → temp 22.0 → fan 3 → face → recirc off).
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
  python3 tools/tbox_climate_can_test.py --check-only --host 192.168.1.128
  python3 tools/tbox_climate_can_test.py --preset dry_run
  python3 tools/tbox_climate_can_test.py --preset full
  python3 tools/tbox_climate_can_test.py --preset power_on_fan_face
  python3 tools/tbox_climate_can_test.py --send 36=2 --send 37=220
  python3 tools/tbox_climate_can_test.py --send 38=off
"""

from __future__ import annotations

import argparse
import io
import json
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


def _cmd(property_id: int, value: Any) -> dict[str, Any]:
    return {
        "type": "can_command",
        "bus": HVAC_BUS,
        "propertyId": property_id,
        "operation": "set",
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
# Order: power/AC → temps → fan ladder → AUTO → blow modes → recirc/SYNC/rear →
# AC MAX / custom / front-off / blower-delay. Pair on→off where the control is binary.
PRESET_FULL: list[dict[str, Any]] = [
    # AC (HVAC_POWER)
    _cmd(36, 2),
    _cmd(36, 1),
    _cmd(36, 2),
    # Left / right setpoints (endpoints + mid)
    _cmd(37, 160),
    _cmd(37, 220),
    _cmd(37, 225),
    _cmd(37, 300),
    _cmd(111, 220),
    _cmd(111, 230),
    _cmd(111, 220),
    # Fan 0..7
    *[_cmd(38, level) for level in range(0, 8)],
    # AUTO
    _cmd(110, 2),
    _cmd(110, 1),
    # Blow direction (wire F0..F4 via mbCAN 1..5)
    *[_cmd(40, mode) for mode in (1, 2, 3, 4, 5)],
    _cmd(40, 1),
    # Recirc
    _cmd(39, 1),
    _cmd(39, 2),
    # SYNC
    _cmd(94, 2),
    _cmd(94, 1),
    # Rear defrost
    _cmd(41, 2),
    _cmd(41, 1),
    # AC MAX
    _cmd(228, 2),
    _cmd(228, 1),
    # ECO / Comfort / Strong
    *[_cmd(140, mode) for mode in (1, 2, 3)],
    # Front OFF zone (climate off → on)
    _cmd(90, 1),
    _cmd(90, 2),
    # Blower delay / AC clean when locked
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


def describe_action(action: dict[str, Any]) -> str:
    kind = action.get("type")
    if kind == "delay":
        return f"delay {action.get('durationMillis')} ms"
    if kind == "can_command":
        pid = action.get("propertyId")
        label = HVAC_LABELS.get(pid, "?")
        hint = VALUE_HINTS.get(pid, "")
        return (
            f"can_command {label} (propertyId={pid}) "
            f"{action.get('operation')}={action.get('value')!r}  [{hint}]"
        )
    return _pretty(action)


def parse_send(spec: str) -> tuple[int, Any]:
    if "=" not in spec:
        raise ApiError(f"--send expects propertyId=value, got {spec!r}")
    left, right = (part.strip() for part in spec.split("=", 1))
    try:
        pid = int(left, 0)
    except ValueError as exc:
        raise ApiError(f"Bad propertyId in --send {spec!r}: {left!r}") from exc
    if pid not in HVAC_LABELS:
        raise ApiError(
            f"propertyId {pid} is not a known HVAC id "
            f"(known: {', '.join(f'{k}={v}' for k, v in sorted(HVAC_LABELS.items()))})"
        )
    value: Any
    try:
        value = int(right, 0)
    except ValueError:
        value = right  # semantic string like "on" / "face" (AutomationCodec.decodeCanCommand)
    return pid, value


def resolve_preset_commands(preset: str) -> list[dict[str, Any]]:
    if preset == "none":
        return []
    if preset == "dry_run":
        return list(PRESETS[DEFAULT_PRESET])
    if preset not in PRESETS:
        known = ", ".join([*PRESETS, "dry_run", "none"])
        raise ApiError(f"Unknown --preset {preset!r} (use {known})")
    return list(PRESETS[preset])


def build_actions(preset: str, sends: list[tuple[int, Any]], gap_ms: int) -> list[dict[str, Any]]:
    commands: list[dict[str, Any]] = []
    commands.extend(resolve_preset_commands(preset))
    for pid, value in sends:
        commands.append(_cmd(pid, value))
    actions: list[dict[str, Any]] = []
    for index, command in enumerate(commands):
        if index > 0 and gap_ms > 0:
            actions.append({"type": "delay", "durationMillis": gap_ms})
        actions.append(command)
    return actions


def check_health(root: str, timeout_s: float) -> dict[str, Any]:
    status, data = request_json("GET", f"{root}/v1/health", timeout_s=timeout_s)
    if status != 200 or not isinstance(data, dict) or data.get("ok") is not True:
        raise ApiError(f"Unexpected health response HTTP {status}: {_pretty(data)}", status=status, body=data)
    return data


def check_catalog(root: str, token: str, timeout_s: float) -> int:
    status, catalog = request_json("GET", f"{root}/v1/catalog", token=token, timeout_s=timeout_s)
    if status != 200 or not isinstance(catalog, dict):
        raise ApiError(f"catalog failed HTTP {status}: {_pretty(catalog)}", status=status, body=catalog)
    version = catalog.get("catalogVersion")
    print(f"catalogVersion={version}", flush=True)
    actions = catalog.get("actionTypes")
    if not isinstance(actions, list):
        raise ApiError("catalog has no actionTypes list")
    found = 0
    missing: list[int] = []
    present: set[int] = set()
    for item in actions:
        if not isinstance(item, dict) or item.get("type") != "can_command":
            continue
        pid = item.get("propertyId")
        if pid not in HVAC_LABELS:
            continue
        present.add(pid)
        found += 1
        operations = item.get("operations")
        write = item.get("write")
        print(
            f"  {HVAC_LABELS[pid]}: operations={operations} "
            f"write={'yes' if write else 'no'} safety={item.get('safety')}",
            flush=True,
        )
    for pid in sorted(HVAC_LABELS):
        if pid not in present:
            missing.append(pid)
    if found == 0:
        raise ApiError("No HVAC can_command entries in catalog — update the APK on the HU")
    if missing:
        print(
            "  warning: catalog missing HVAC ids "
            f"{', '.join(f'{p}={HVAC_LABELS[p]}' for p in missing)} "
            "(preset may fail those steps)",
            flush=True,
        )
    return version if isinstance(version, int) else -1


def split_batches(actions: list[dict[str, Any]]) -> list[list[dict[str, Any]]]:
    return [actions[i : i + MAX_ACTIONS_PER_REQUEST] for i in range(0, len(actions), MAX_ACTIONS_PER_REQUEST)]


def invoke_actions(root: str, token: str, timeout_s: float, actions: list[dict[str, Any]]) -> bool:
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
            print(f"  #{index + 1}: success={ok} message={message!r}  <- {describe_action(action)}", flush=True)
            if ok is not True:
                all_ok = False
    return all_ok


def parse_args(argv: Optional[list[str]] = None) -> argparse.Namespace:
    preset_help = (
        f"Preset series: {DEFAULT_PRESET!r} (default, complete HVAC), "
        f"'power_on_fan_face' (short), 'dry_run' (print {DEFAULT_PRESET!r}, send nothing), 'none'"
    )
    parser = argparse.ArgumentParser(
        description="Send a climate can_command series via TBox Monitor External API (see module docstring).",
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
        metavar="PROPERTYID=VALUE",
        help="Extra can_command, e.g. --send 36=2 or --send 38=on; repeatable, appended after the preset",
    )
    parser.add_argument(
        "--gap-ms",
        type=int,
        default=1500,
        help="Delay between commands in the series (default 1500)",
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

        check_catalog(root, token, args.timeout)

        if args.catalog_only or args.check_only:
            print("\ncatalog-only mode: nothing sent", flush=True)
            print("OK", flush=True)
            return 0

        sends = [parse_send(spec) for spec in args.send]
        actions = build_actions(args.preset, sends, args.gap_ms)
        if not actions:
            raise ApiError("Nothing to send: use --preset or --send")

        print("\nactions to send:", flush=True)
        for index, action in enumerate(actions):
            print(f"  {index + 1:2d}. {describe_action(action)}", flush=True)
        if args.preset == "dry_run":
            print("\ndry run: nothing sent", flush=True)
            return 0

        print("\nВключите CAN-лог на панели (btn_can_log), если ещё не включён.", flush=True)
        time.sleep(2.0)
        ok = invoke_actions(root, token, args.timeout, actions)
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
