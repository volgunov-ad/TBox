#!/usr/bin/env python3
"""
Prepared ADB-grant list for a Dashing Store catalog card.

The card field is ``grantPermissions``: a list of ``{"kind": "pm"|"appops", "name": "..."}``.
Publishers fill it from the APK manifest (only permissions an ADB shell can grant)
and may edit the list. Store grants only this list, never every uses-permission.
"""

from __future__ import annotations

import re
from typing import Any

KIND_PM = "pm"
KIND_APPOPS = "appops"

_PERMISSION_NAME_RE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$")
_APPOPS_NAME_RE = re.compile(r"^[A-Z][A-Z0-9_]*$")

# Manifest permission → AppOps name. pm grant does not flip these special accesses.
APPOPS_BY_PERMISSION: dict[str, str] = {
    "android.permission.SYSTEM_ALERT_WINDOW": "SYSTEM_ALERT_WINDOW",
    "android.permission.WRITE_SETTINGS": "WRITE_SETTINGS",
    "android.permission.PACKAGE_USAGE_STATS": "GET_USAGE_STATS",
    "android.permission.REQUEST_INSTALL_PACKAGES": "REQUEST_INSTALL_PACKAGES",
    "android.permission.MANAGE_EXTERNAL_STORAGE": "MANAGE_EXTERNAL_STORAGE",
}

# Runtime / development permissions that `pm grant` can change when declared.
PM_GRANTABLE: frozenset[str] = frozenset(
    {
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.READ_PHONE_STATE",
        "android.permission.CALL_PHONE",
        "android.permission.ANSWER_PHONE_CALLS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.ADD_VOICEMAIL",
        "android.permission.USE_SIP",
        "android.permission.PROCESS_OUTGOING_CALLS",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.GET_ACCOUNTS",
        "android.permission.READ_CALENDAR",
        "android.permission.WRITE_CALENDAR",
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.RECEIVE_MMS",
        "android.permission.RECEIVE_WAP_PUSH",
        "android.permission.BODY_SENSORS",
        "android.permission.ACTIVITY_RECOGNITION",
        "android.permission.BLUETOOTH_CONNECT",
        "android.permission.BLUETOOTH_SCAN",
        "android.permission.BLUETOOTH_ADVERTISE",
        "android.permission.NEARBY_WIFI_DEVICES",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.WRITE_SECURE_SETTINGS",
        "android.permission.READ_LOGS",
        # signature|privileged|development: pm grant works (DCL_WINDOW_HELPER_RU.md).
        "android.permission.MANAGE_ACTIVITY_STACKS",
        "android.permission.ACTIVITY_EMBEDDING",
    },
)

# Known types an ADB shell cannot grant (signature / privileged / installer).
NOT_ADB_GRANTABLE: frozenset[str] = frozenset(
    {
        "android.permission.BLUETOOTH_PRIVILEGED",
        "android.permission.INSTALL_PACKAGES",
        "android.permission.DELETE_PACKAGES",
        # GET_APP_OPS_STATS stays denied: dcl_install grants it from a root script,
        # and this environment cannot show that `adb shell pm grant` without root works.
        "android.permission.GET_APP_OPS_STATS",
        "android.permission.DUMP",
        "android.permission.STATUS_BAR",
        "android.permission.WRITE_MEDIA_STORAGE",
        "android.permission.INTERACT_ACROSS_USERS",
        "android.permission.INTERACT_ACROSS_USERS_FULL",
        "android.permission.REAL_GET_TASKS",
        "android.permission.SET_DEBUG_APP",
        "android.permission.CHANGE_CONFIGURATION",
        "android.permission.FORCE_STOP_PACKAGES",
        "android.permission.UPDATE_APP_OPS_STATS",
        "android.permission.UPDATE_DEVICE_STATS",
        "android.permission.BATTERY_STATS",
        "android.permission.PACKAGE_VERIFICATION_AGENT",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.BIND_VPN_SERVICE",
    },
)


def classify_permission_name(raw: str) -> dict[str, str] | None:
    """Map one manifest permission to a grant entry, or None if ADB cannot grant it."""
    name = (raw or "").strip()
    if not name:
        return None
    if name in APPOPS_BY_PERMISSION:
        return {"kind": KIND_APPOPS, "name": APPOPS_BY_PERMISSION[name]}
    if name in NOT_ADB_GRANTABLE:
        return None
    if name in PM_GRANTABLE and _PERMISSION_NAME_RE.match(name):
        return {"kind": KIND_PM, "name": name}
    return None


def classify_manifest_permissions(names: list[str] | tuple[str, ...]) -> list[dict[str, str]]:
    seen: set[tuple[str, str]] = set()
    out: list[dict[str, str]] = []
    for raw in names:
        item = classify_permission_name(str(raw))
        if item is None:
            continue
        key = (item["kind"], item["name"])
        if key in seen:
            continue
        seen.add(key)
        out.append(item)
    return out


def normalize_grant_entry(raw: Any) -> dict[str, str] | None:
    """Accept catalog objects, plain permission names, or ``pm:`` / ``appops:`` lines."""
    if isinstance(raw, str):
        text = raw.strip()
        if not text:
            return None
        lower = text.lower()
        if lower.startswith("pm:"):
            return _pm_entry(text[3:].strip())
        if lower.startswith("appops:"):
            return _appops_entry(text[7:].strip())
        classified = classify_permission_name(text)
        if classified is not None:
            return classified
        if text in APPOPS_BY_PERMISSION.values() or _APPOPS_NAME_RE.match(text):
            return _appops_entry(text)
        return _pm_entry(text)
    if isinstance(raw, dict):
        kind = str(raw.get("kind") or raw.get("op") or "").strip().lower()
        name = str(raw.get("name") or raw.get("permission") or "").strip()
        if kind == KIND_APPOPS:
            mapped = APPOPS_BY_PERMISSION.get(name, name)
            return _appops_entry(mapped)
        if kind in ("", KIND_PM, "grant"):
            classified = classify_permission_name(name)
            if classified is not None:
                return classified
            return _pm_entry(name)
    return None


def parse_grant_permissions(raw: Any) -> list[dict[str, str]]:
    if raw is None:
        return []
    if isinstance(raw, str):
        items = [line.strip() for line in raw.splitlines() if line.strip()]
    elif isinstance(raw, list):
        items = raw
    else:
        return []
    seen: set[tuple[str, str]] = set()
    out: list[dict[str, str]] = []
    for item in items:
        parsed = normalize_grant_entry(item)
        if parsed is None:
            continue
        key = (parsed["kind"], parsed["name"])
        if key in seen:
            continue
        seen.add(key)
        out.append(parsed)
    return out


def format_grant_permissions_text(entries: list[dict[str, str]]) -> str:
    lines = []
    for item in parse_grant_permissions(entries):
        lines.append(f"{item['kind']} {item['name']}")
    return "\n".join(lines)


def parse_grant_permissions_text(text: str) -> list[dict[str, str]]:
    items: list[Any] = []
    for line in (text or "").splitlines():
        value = line.strip()
        if not value or value.startswith("#"):
            continue
        parts = value.split(None, 1)
        if len(parts) == 2 and parts[0].lower() in (KIND_PM, KIND_APPOPS):
            items.append({"kind": parts[0].lower(), "name": parts[1].strip()})
        else:
            items.append(value)
    return parse_grant_permissions(items)


def _pm_entry(name: str) -> dict[str, str] | None:
    value = (name or "").strip()
    if not value or value in NOT_ADB_GRANTABLE:
        return None
    if value in APPOPS_BY_PERMISSION:
        return {"kind": KIND_APPOPS, "name": APPOPS_BY_PERMISSION[value]}
    if not _PERMISSION_NAME_RE.match(value):
        return None
    return {"kind": KIND_PM, "name": value}


def _appops_entry(name: str) -> dict[str, str] | None:
    value = (name or "").strip()
    if not value:
        return None
    mapped = APPOPS_BY_PERMISSION.get(value, value)
    if not _APPOPS_NAME_RE.match(mapped):
        return None
    return {"kind": KIND_APPOPS, "name": mapped}
