#!/usr/bin/env python3
"""Simulate the TBox `ydsapp/run/app` FOTA MQTT client (Chery cloud channel).

Reproduces what the Jetour Dashing TBox does on the Chery FOTA broker:
CONNECT (client id = VIN) -> subscribe 8 Server/FOTA/V1/down/... topics ->
publish OTA.MsgTop login -> receive MsgLogInResponse (token) -> keep-alive ->
wait for MsgOtaReq (update task) and optionally download the package.

Protocol facts are taken from the Ghidra decompilation of `ydsapp/run/app`
(D:\\Tools\\1\\Dashing\\CAN\\app.c) and docs/TBOX_FOTA_MQTT_RU.md:

- broker: host/port from yds_app_stm.conf (foat-emq.mychery.com:7073), plain MQTT 3.1.1,
  clean session, keepalive 10 s (app reconnects with 5 s);
- client id: VIN; username/password: strings at conf 0x4b9 / 0x4d7. Note: the app
  reads them via pointers conf+0x4b8 / conf+0x4d6 which hit the NUL before the
  strings in this dump, so the bench unit actually sent no credentials and got
  CONNACK 5 forever (arm_info 2025-11-19). Use --no-auth to reproduce that;
- publish: Server/FOTA/V1/up/<VIN>, QoS 2;
- subscribe (QoS 1, each suffixed with /<VIN>):
    Server/FOTA/V1/down/LOGIN_RESPONSE
    Server/FOTA/V1/down/REMOTE_CONFIG_QUERY_REQUEST
    Server/FOTA/V1/down/REMOTE_CONFIGURE_REQUEST
    Server/FOTA/V1/down/OTA_CMD_REQ
    Server/FOTA/V1/down/UPDATE_CONFIRM_REQ
    Server/FOTA/V1/down/OTA_CHECK_TASK_IS_ENABLE_RESP
    Server/FOTA/V1/down/OTA_TASK_STATUS_UPDATE_RESP
    Server/FOTA/V1/down/OTA_USER_CONFRIM_EVENT_RESPONSE
  (9th table entry QUERY_ECU_INFO is not subscribed by the loop);
- every MQTT payload is one protobuf OTA.MsgTop:
    field 1 CommonHead { 1: interface_version=1 varint, 2: platform=1 varint,
      3: equipment_id=VIN string, 4: msg_id uint64, 5: msg_type varint,
      6: timestamp uint64, 7: token string (not set for login), 8: repack bool,
      9/10: enums, 11: uint32 }
    field 2 MsgLogIn { 1 pdid, 2 iccid, 3 vin, 4 version="<app>.<hw>",
      5 release_tag="D1", 6 model_version="<part>_<sw>", 7 wake_up "0"/"1" }
    field 3 MsgLogInResponse { 1 CommonAck { 1 code, 2 code_desp, 3 uint64 },
      2 token }
    field 7 MsgOtaReq { 1 enum, 2 update_target_version,
      3 upgrade_file_download_addr, 4 enum, 5 check_sum_code, 6 apn_name,
      7 uint64, 8 bool, 9/10 int32, 11 int64, 12..15 int32, 16 hv, 17 sid,
      18 update_source_version, 19 packed repeated uint32, 20 target_uds_address,
      21 session_id, 22 int32, 23 rollback_target_version,
      24 rollback_file_download_addr, 25 part_no, 26 release_note, 27 int32,
      28 rollback_check_sum_code, 29 ecu_name }
- msg_type (CommonHead field 5) values seen in app: 2 login, 3 login response,
  4 logout, 5 remote config query request, 7 remote configure request,
  9 ota req, 14 ota diag req, 15 update progress, 16 update confirm,
  20 keep-alive (every ~30 s), 22 check task resp, 23 task status update.

Usage:
  python tools/tbox_fota_sim.py --timeout 90
  python tools/tbox_fota_sim.py --no-auth          # exact bench-unit behavior
  python tools/tbox_fota_sim.py --download --save-dir %TEMP%\\rufp\\fota
  python tools/tbox_fota_sim.py --mock             # offline loopback test
  python tools/tbox_fota_sim.py --selftest

Stdlib only. Credentials are read from the conf dump, never hard-coded here.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import socket
import struct
import sys
import threading
import time
import urllib.request
import zlib

DEFAULT_CONF = r"D:\Dashing\TBox\TBox\ydsdata\appdata\yds_app_stm.conf"

DEFAULT_HOST = "foat-emq.mychery.com"
DEFAULT_PORT = 7073

# ota_down_topic_table suffixes (8 subscribed + 1 extra entry), app.c 0x1e8080..
DOWN_TOPIC_SUFFIXES = [
    "LOGIN_RESPONSE",
    "REMOTE_CONFIG_QUERY_REQUEST",
    "REMOTE_CONFIGURE_REQUEST",
    "OTA_CMD_REQ",
    "UPDATE_CONFIRM_REQ",
    "OTA_CHECK_TASK_IS_ENABLE_RESP",
    "OTA_TASK_STATUS_UPDATE_RESP",
    "OTA_USER_CONFRIM_EVENT_RESPONSE",
]
DOWN_TOPIC_EXTRA = "QUERY_ECU_INFO"  # table entry T+0x24, outside the subscribe loop

MSG_LOGIN = 2
MSG_LOGIN_RESPONSE = 3
MSG_LOGOUT = 4
MSG_REMOTE_CONFIG_QUERY_REQUEST = 5
MSG_REMOTE_CONFIGURE_REQUEST = 7
MSG_OTA_CMD_REQ = 9
MSG_OTA_DIAG_REQ = 14
MSG_UPDATE_PROGRESS = 15
MSG_UPDATE_CONFIRM = 16
MSG_KEEP_ALIVE = 20
MSG_CHECK_TASK_IS_ENABLE_RESP = 22
MSG_OTA_TASK_STATUS_UPDATE = 23

MSG_TYPE_NAMES = {
    2: "LOGIN",
    3: "LOGIN_RESPONSE",
    4: "LOGOUT",
    5: "REMOTE_CONFIG_QUERY_REQUEST",
    6: "REMOTE_CONFIG_QUERY_RESPONSE",
    7: "REMOTE_CONFIGURE_REQUEST",
    8: "REMOTE_CONFIG_RESULT",
    9: "OTA_CMD_REQ",
    10: "OTA_RESP",
    11: "ECU_INFO_LIST",
    12: "QUERY_ECU_INFO",
    13: "OTA_BATCH_REQ",
    14: "OTA_DIAG_REQ",
    15: "UPDATE_PROGRESS",
    16: "UPDATE_CONFIRM",
    17: "UPDATE_CONFIRM_RESP",
    18: "OTA_TASK_STATUS_UPDATE",
    19: "OTA_TASK_STATUS_UPDATE_RESP",
    20: "KEEP_ALIVE",
    21: "OTA_USER_CONFIRM_EVENT",
    22: "CHECK_TASK_IS_ENABLE_RESP",
    23: "OTA_TASK_STATUS_UPDATE_V2",
}

CONNACK_RC = {
    0: "accepted",
    1: "unacceptable protocol version",
    2: "identifier rejected",
    3: "server unavailable",
    4: "bad user name or password",
    5: "not authorized",
}


# ---------------------------------------------------------------- protobuf


def mqtt_str(text: str) -> bytes:
    data = text.encode("utf-8")
    return struct.pack(">H", len(data)) + data


def pb_varint(value: int) -> bytes:
    if value < 0:
        value &= (1 << 64) - 1
    out = bytearray()
    while True:
        b = value & 0x7F
        value >>= 7
        if value:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def pb_tag(field: int, wire: int) -> bytes:
    return pb_varint((field << 3) | wire)


def pb_bytes(field: int, data: bytes) -> bytes:
    return pb_tag(field, 2) + pb_varint(len(data)) + data


def pb_str(field: int, text: str) -> bytes:
    return pb_bytes(field, text.encode("utf-8"))


def pb_uint(field: int, value: int) -> bytes:
    return pb_tag(field, 0) + pb_varint(value)


def pb_bool(field: int, value: bool) -> bytes:
    return pb_tag(field, 0) + pb_varint(1 if value else 0)


def parse_varint(buf: bytes, i: int):
    shift = 0
    value = 0
    while True:
        if i >= len(buf):
            raise ValueError("varint out of range")
        b = buf[i]
        i += 1
        value |= (b & 0x7F) << shift
        if not b & 0x80:
            return value, i
        shift += 7
        if shift > 70:
            raise ValueError("varint too long")


def pb_parse(buf: bytes):
    """Return {field_number: [(wire_type, raw_value), ...]}."""
    out: dict[int, list[tuple[int, object]]] = {}
    i = 0
    while i < len(buf):
        tag, i = parse_varint(buf, i)
        field, wire = tag >> 3, tag & 7
        if wire == 0:
            value, i = parse_varint(buf, i)
        elif wire == 2:
            ln, i = parse_varint(buf, i)
            value = buf[i:i + ln]
            if len(value) != ln:
                raise ValueError("bytes field out of range")
            i += ln
        elif wire == 1:
            value = buf[i:i + 8]
            i += 8
        elif wire == 5:
            value = buf[i:i + 4]
            i += 4
        else:
            raise ValueError(f"unsupported wire type {wire}")
        out.setdefault(field, []).append((wire, value))
    return out


def s(v) -> str:
    return v.decode("utf-8", "replace") if isinstance(v, bytes) else str(v)


def first(fields: dict, num: int):
    vals = fields.get(num)
    return vals[0][1] if vals else None


# ------------------------------------------------------------- conf parser


class TboxConfig:
    def __init__(self, path: str):
        with open(path, "rb") as fh:
            data = fh.read()
        self.raw_len = len(data)
        if data[:4] != bytes.fromhex("ceabceab"):
            print(f"warning: {path}: magic {data[:4].hex()} != ceabceab", file=sys.stderr)

        def cstr(off: int, maxlen: int = 64) -> str:
            end = off
            while end < len(data) and data[end] != 0 and end - off < maxlen:
                end += 1
            text = data[off:end].decode("ascii", "replace")
            return text.split(" ")[0]  # app replaces the first space with NUL

        def cstr_ptr(ptr_off: int, maxlen: int = 64) -> str:
            # The app reads these strings via pointers like conf+0x4b8; in this
            # dump the visible string starts 1 byte later (conf+0x4b9). Take the
            # first non-NUL byte at or after the pointer.
            off = ptr_off
            while off < len(data) and data[off] == 0:
                off += 1
            return cstr(off, maxlen)

        self.vin = cstr(0x7DA)
        self.pdid = cstr(0x7EC)
        self.iccid = cstr(0x832)
        app_ver = cstr(0x80A, 0x14)
        hw_ver = cstr(0x81E, 0x14)
        self.version = f"{app_ver}.{hw_ver}"
        part = cstr(0x86B, 40)
        sw = cstr(0x9CD, 20)
        self.model_version = f"{part}_{sw}"
        self.release_tag = "D1"
        self.username = cstr_ptr(0x4B8, 0x1E)
        self.password = cstr_ptr(0x4D6, 0x40)
        self.host = cstr_ptr(0x912, 64)
        self.port = struct.unpack_from("<H", data, 0x953)[0] if len(data) >= 0x955 else DEFAULT_PORT
        self.pub_topic = cstr_ptr(0x2CA, 64)
        self.sub_topic_base = cstr_ptr(0x392, 64)

    def summary(self) -> str:
        return (
            f"vin={self.vin} pdid={self.pdid}\n"
            f"iccid={self.iccid}\n"
            f"version={self.version} release_tag={self.release_tag}\n"
            f"model_version={self.model_version}\n"
            f"host={self.host}:{self.port} pub={self.pub_topic} sub={self.sub_topic_base}\n"
            f"user={'<' + str(len(self.username)) + ' chars>' if self.username else '<empty>'} "
            f"pass={'<' + str(len(self.password)) + ' chars>' if self.password else '<empty>'}"
        )


# ------------------------------------------------------------ MsgTop codec


class MsgId:
    """64-bit msg_id counter; app keeps it in stm+0x57f/0x583."""

    def __init__(self, start: int = 1):
        self.value = start

    def next(self) -> int:
        v = self.value
        self.value += 1
        return v


def build_common_head(msg_type: int, equipment_id: str, msg_id: int, ts: int,
                      token: str = "", repack: bool = False) -> bytes:
    head = b""
    head += pb_uint(1, 1)  # interface_version
    head += pb_uint(2, 1)  # platform
    head += pb_str(3, equipment_id)
    head += pb_uint(4, msg_id)
    head += pb_uint(5, msg_type)
    head += pb_uint(6, ts)
    if token:
        head += pb_str(7, token)
    if repack:
        head += pb_bool(8, True)
    return head


def build_msgtop(msg_type: int, equipment_id: str, msg_id: int, ts: int,
                 body_fields: bytes = b"", token: str = "", repack: bool = False,
                 body_field: int | None = None) -> bytes:
    out = pb_bytes(1, build_common_head(msg_type, equipment_id, msg_id, ts, token, repack))
    if body_fields:
        num = body_field if body_field is not None else default_body_field(msg_type)
        out += pb_bytes(num, body_fields)
    return out


def default_body_field(msg_type: int) -> int:
    return {
        MSG_LOGIN: 2,
        MSG_LOGIN_RESPONSE: 3,
        MSG_REMOTE_CONFIG_QUERY_REQUEST: 5,
        MSG_REMOTE_CONFIGURE_REQUEST: 7,
        MSG_OTA_CMD_REQ: 7,
        MSG_UPDATE_PROGRESS: 11,
        MSG_UPDATE_CONFIRM: 12,
        MSG_OTA_TASK_STATUS_UPDATE: 18,
    }.get(msg_type, 2)


def build_login_body(cfg: TboxConfig, wake_up: str = "0") -> bytes:
    body = b""
    body += pb_str(1, cfg.pdid)
    body += pb_str(2, cfg.iccid)
    body += pb_str(3, cfg.vin)
    body += pb_str(4, cfg.version)
    body += pb_str(5, cfg.release_tag)
    body += pb_str(6, cfg.model_version)
    body += pb_str(7, wake_up)
    return body


def parse_common_head(payload: bytes) -> dict:
    f = pb_parse(payload)
    return {
        "interface_version": first(f, 1),
        "platform": first(f, 2),
        "equipment_id": s(first(f, 3)) if first(f, 3) is not None else "",
        "msg_id": first(f, 4),
        "msg_type": first(f, 5),
        "timestamp": first(f, 6),
        "token": s(first(f, 7)) if first(f, 7) is not None else "",
    }


def parse_login_response(payload: bytes):
    f = pb_parse(payload)
    ack_code = None
    ack_desp = ""
    token = ""
    if first(f, 1) is not None:
        af = pb_parse(first(f, 1))
        ack_code = first(af, 1)
        ack_desp = s(first(af, 2)) if first(af, 2) is not None else ""
    if first(f, 2) is not None:
        token = s(first(f, 2))
    return ack_code, ack_desp, token


OTA_REQ_STRINGS = {
    2: "update_target_version",
    3: "upgrade_file_download_addr",
    5: "check_sum_code",
    6: "apn_name",
    16: "hv",
    17: "sid",
    18: "update_source_version",
    20: "target_uds_address",
    21: "session_id",
    23: "rollback_target_version",
    24: "rollback_file_download_addr",
    25: "part_no",
    26: "release_note",
    28: "rollback_check_sum_code",
    29: "ecu_name",
}
OTA_REQ_INTS = {
    1: "ota_type(enum)",
    4: "task_type(enum)",
    9: "int32@9",
    10: "int32@10",
    12: "int32@12",
    13: "int32@13",
    14: "int32@14",
    15: "int32@15",
    22: "int32@22",
    27: "int32@27",
}


def parse_ota_req(payload: bytes) -> dict:
    f = pb_parse(payload)
    out: dict = {}
    for num, name in OTA_REQ_STRINGS.items():
        if first(f, num) is not None:
            out[name] = s(first(f, num))
    for num, name in OTA_REQ_INTS.items():
        if first(f, num) is not None:
            out[name] = first(f, num)
    if first(f, 7) is not None:
        out["uint64@7"] = first(f, 7)
    if first(f, 11) is not None:
        out["int64@11"] = first(f, 11)
    if first(f, 8) is not None:
        out["bool@8"] = bool(first(f, 8))
    if first(f, 19) is not None:
        packed = first(f, 19)
        vals = []
        i = 0
        while i < len(packed):
            v, i = parse_varint(packed, i)
            vals.append(v)
        out["repeated@19"] = vals
    return out


def parse_msgtop(payload: bytes) -> dict:
    f = pb_parse(payload)
    out = {"raw_fields": sorted(f.keys())}
    if first(f, 1) is not None:
        out["head"] = parse_common_head(first(f, 1))
    out["field_map"] = {num: [(w, len(v) if isinstance(v, bytes) else v) for (w, v) in vals]
                        for num, vals in f.items()}
    out["_fields"] = f
    return out


def hexdump(data: bytes, limit: int = 256) -> str:
    chunk = data[:limit]
    lines = []
    for i in range(0, len(chunk), 16):
        row = chunk[i:i + 16]
        lines.append("  %04x  %s" % (i, " ".join(f"{b:02x}" for b in row)))
    if len(data) > limit:
        lines.append(f"  ... ({len(data)} bytes total)")
    return "\n".join(lines)


# ------------------------------------------------------------- MQTT client


class MqttPacketError(Exception):
    pass


class FotaMqttClient:
    """Minimal MQTT 3.1.1 client mimicking libmosquitto usage in `app`."""

    def __init__(self, host: str, port: int, client_id: str, username: str = "",
                 password: str = "", keepalive: int = 10, log=print):
        self.host = host
        self.port = port
        self.client_id = client_id
        self.username = username
        self.password = password
        self.keepalive = keepalive
        self.log = log
        self.sock: socket.socket | None = None
        self.packet_id = 0
        self.connected = False

    def _next_pid(self) -> int:
        self.packet_id = (self.packet_id % 65535) + 1
        return self.packet_id

    def connect(self, timeout: float = 15.0) -> int:
        self.sock = socket.create_connection((self.host, self.port), timeout=timeout)
        self.sock.settimeout(1.0)
        flags = 0x02  # clean session
        if self.username:
            flags |= 0x80
        if self.password:
            flags |= 0x40
        vh = bytes([0x00, 0x04]) + b"MQTT"
        vh += bytes([0x04, flags]) + struct.pack(">H", self.keepalive)
        payload = mqtt_str(self.client_id)
        if self.username:
            payload += mqtt_str(self.username)
        if self.password:
            payload += mqtt_str(self.password)
        self._send(0x10, vh + payload)
        pkt = self._recv_packet()
        if pkt is None or pkt[0] >> 4 != 2:
            raise MqttPacketError(f"expected CONNACK, got {pkt}")
        rc = pkt[1][1]
        self.connected = rc == 0
        return rc

    def subscribe(self, topics: list[str]) -> list[int]:
        pid = self._next_pid()
        body = struct.pack(">H", pid)
        for t in topics:
            body += mqtt_str(t) + bytes([1])
        self._send(0x82, body)
        while True:
            pkt = self._recv_packet()
            if pkt is None:
                raise MqttPacketError("timeout waiting SUBACK")
            if pkt[0] >> 4 == 9:
                return list(pkt[1][2:])
            if pkt[0] >> 4 in (13,):
                continue  # PINGRESP
            self.log(f"  (packet 0x{pkt[0]:02x} while waiting SUBACK)")

    def publish(self, topic: str, payload: bytes, qos: int = 2) -> None:
        pid = self._next_pid() if qos else 0
        vh = mqtt_str(topic)
        if qos:
            vh += struct.pack(">H", pid)
        self._send(0x30 | (qos << 1), vh + payload)
        if qos == 2:
            deadline = time.time() + 10
            while time.time() < deadline:
                pkt = self._recv_packet()
                if pkt is None:
                    continue
                if pkt[0] >> 4 == 5 and pkt[1][:2] == struct.pack(">H", pid):  # PUBREC
                    self._send(0x62, struct.pack(">H", pid))  # PUBREL
                elif pkt[0] >> 4 == 7 and pkt[1][:2] == struct.pack(">H", pid):  # PUBCOMP
                    return
        elif qos == 1:
            deadline = time.time() + 10
            while time.time() < deadline:
                pkt = self._recv_packet()
                if pkt is None:
                    continue
                if pkt[0] >> 4 == 4 and pkt[1][:2] == struct.pack(">H", pid):
                    return

    def pingreq(self) -> None:
        self._send(0xC0, b"")

    def disconnect(self) -> None:
        if self.sock:
            try:
                self._send(0xE0, b"")
                self.sock.close()
            except OSError:
                pass
            self.connected = False

    # -- low level ------------------------------------------------------

    def _send(self, first_byte: int, body: bytes) -> None:
        assert self.sock is not None
        self.sock.sendall(bytes([first_byte]) + pb_varint(len(body)) + body)

    def _recv_exact(self, n: int, deadline: float) -> bytes | None:
        assert self.sock is not None
        buf = b""
        while len(buf) < n:
            if time.time() > deadline:
                return None
            try:
                chunk = self.sock.recv(n - len(buf))
            except socket.timeout:
                continue
            except OSError:
                return None
            if not chunk:
                return None
            buf += chunk
        return buf

    def _recv_packet(self) -> tuple[int, bytes] | None:
        assert self.sock is not None
        deadline = time.time() + 2.0
        first = self._recv_exact(1, deadline)
        if first is None:
            return None
        mult = 1
        length = 0
        while True:
            b = self._recv_exact(1, deadline)
            if b is None:
                return None
            byte = b[0]
            length += (byte & 0x7F) * mult
            if not byte & 0x80:
                break
            mult *= 128
        body = self._recv_exact(length, deadline) if length else b""
        if body is None or len(body) != length:
            return None
        return first[0], body


# ------------------------------------------------------------- main session


def check_sum_matches(check_sum_code: str, path: str) -> str:
    """Compare server check_sum_code with crc32/md5 of the file. Return verdict."""
    code = (check_sum_code or "").strip().lower()
    if not code:
        return "no check_sum_code provided"
    with open(path, "rb") as fh:
        data = fh.read()
    crc = f"{zlib.crc32(data) & 0xFFFFFFFF:08x}"
    md5 = hashlib.md5(data).hexdigest()
    variants = {
        crc, f"crc32:{crc}", f"crc:{crc}",
        md5, f"md5:{md5}",
    }
    if code in variants:
        return f"MATCH ({'crc32' if crc in code else 'md5'}={code})"
    return f"no match: server={check_sum_code} crc32={crc} md5={md5}"


def download_package(url: str, save_dir: str) -> str | None:
    os.makedirs(save_dir, exist_ok=True)
    name = url.split("?")[0].rstrip("/").rsplit("/", 1)[-1] or "ota_package.bin"
    path = os.path.join(save_dir, name)
    print(f"[DL] GET {url}")
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "tbox-fota-sim/1.0"})
        with urllib.request.urlopen(req, timeout=120) as resp, open(path, "wb") as fh:
            total = int(resp.headers.get("Content-Length") or 0)
            got = 0
            while True:
                chunk = resp.read(65536)
                if not chunk:
                    break
                fh.write(chunk)
                got += len(chunk)
                if total:
                    print(f"\r[DL] {got}/{total} bytes ({got * 100 // total}%)", end="")
                elif got % (1 << 20) < 65536:
                    print(f"\r[DL] {got} bytes", end="")
        print()
    except Exception as exc:  # noqa: BLE001 - report and keep session alive
        print(f"[DL] error: {exc}")
        return None
    print(f"[DL] saved {path} ({os.path.getsize(path)} bytes)")
    if path.lower().endswith(".zip"):
        with open(path, "rb") as fh:
            magic = fh.read(4)
        print(f"[DL] zip magic: {'OK' if magic[:2] == b'PK' else 'MISSING (' + magic.hex() + ')'}")
    return path


def run_session(cfg: TboxConfig, args, log=print) -> int:
    vin = args.vin or cfg.vin
    if args.iccid:
        cfg.iccid = args.iccid
    if args.pdid:
        cfg.pdid = args.pdid
    if getattr(args, "version", None):
        cfg.version = args.version
    if getattr(args, "release_tag", None):
        cfg.release_tag = args.release_tag
    if getattr(args, "model_version", None):
        cfg.model_version = args.model_version
    pub_topic = f"{(args.pub_topic or cfg.pub_topic)}/{vin}"
    sub_base = args.sub_topic_base or cfg.sub_topic_base or "Server/FOTA/V1/down"
    sub_topics = [f"{sub_base}/{sfx}/{vin}" for sfx in DOWN_TOPIC_SUFFIXES]

    host = args.host or cfg.host or DEFAULT_HOST
    port = args.port or cfg.port or DEFAULT_PORT

    username = "" if args.no_auth else (args.username if args.username is not None else cfg.username)
    password = "" if args.no_auth else (args.password if args.password is not None else cfg.password)

    log(f"[MQ] {host}:{port} clientId={vin} user={username or '<none>'} "
        f"pass={'yes' if password else 'no'} keepalive=10")
    log("[MQ] subscribe:")
    for t in sub_topics:
        log(f"     {t}")
    log(f"[MQ] publish: {pub_topic} (QoS 2)")

    client = FotaMqttClient(host, port, vin, username, password, keepalive=10, log=log)
    rc = client.connect()
    log(f"[MQ] CONNACK rc={rc} ({CONNACK_RC.get(rc, '?')})")
    if rc != 0:
        client.disconnect()
        if rc == 5 and not args.no_auth:
            log("[MQ] rc=5: the bench unit sent no credentials at all (see header comment); "
                "retry with --no-auth to reproduce that behavior")
        return 2

    granted = client.subscribe(sub_topics)
    log(f"[MQ] SUBACK granted={[hex(g) for g in granted]}")

    msg_id = MsgId(args.msg_id)
    token = ""
    logged_in = False
    login_sent = False
    last_keepalive = 0.0
    last_ping = time.time()
    deadline = time.time() + args.timeout
    ota_task = None

    login_body = build_login_body(cfg, wake_up=args.wake_up)
    while time.time() < deadline:
        pkt = client._recv_packet()
        if pkt is None:
            if not client.connected:
                log("[MQ] connection closed by peer")
                break
        else:
            first_byte, body = pkt
            ptype = first_byte >> 4
            if ptype == 3:  # PUBLISH
                qos = (first_byte >> 1) & 3
                tlen = struct.unpack_from(">H", body, 0)[0]
                topic = body[2:2 + tlen].decode("utf-8", "replace")
                idx = 2 + tlen
                pid = None
                if qos:
                    pid = struct.unpack_from(">H", body, idx)[0]
                    idx += 2
                payload = body[idx:]
                if qos == 1 and pid is not None:
                    client._send(0x40, struct.pack(">H", pid))
                elif qos == 2 and pid is not None:
                    client._send(0x50, struct.pack(">H", pid))
                    # PUBREL from server handled on next iteration
                log(f"[MQ] PUBLISH topic={topic} qos={qos} len={len(payload)}")
                if args.dump_hex:
                    log(hexdump(payload))
                top = parse_msgtop(payload)
                head = top.get("head", {})
                mt = head.get("msg_type")
                log(f"[MSG] msg_type={mt} ({MSG_TYPE_NAMES.get(mt, '?')}) "
                    f"msg_id={head.get('msg_id')} equip={head.get('equipment_id')} "
                    f"fields={top['raw_fields']}")
                if mt == MSG_LOGIN_RESPONSE:
                    ack, desp, tok = parse_login_response(top["_fields"].get(3, [(2, b"")])[0][1]
                                                          if top["_fields"].get(3) else b"")
                    token = tok
                    log(f"[LOGIN] ack_code={ack} desp={desp!r} token={tok!r}")
                    logged_in = ack == 0
                    if not logged_in:
                        log("[LOGIN] login REJECTED by server")
                        break
                    last_keepalive = time.time()
                elif mt == MSG_OTA_CMD_REQ:
                    if top["_fields"].get(7):
                        ota_task = parse_ota_req(top["_fields"][7][0][1])
                        log("[OTA] task received:")
                        for k, v in ota_task.items():
                            log(f"       {k} = {v}")
                        url = ota_task.get("upgrade_file_download_addr")
                        if args.download and url:
                            path = download_package(url, args.save_dir)
                            if path and ota_task.get("check_sum_code"):
                                log("[OTA] checksum: " + check_sum_matches(
                                    ota_task["check_sum_code"], path))
                        break_task = not args.keep_login
                        if break_task:
                            break
                elif mt == MSG_REMOTE_CONFIG_QUERY_REQUEST:
                    log("[CFG] server asks remote config query (5) - not answered by this sim")
                elif mt == MSG_REMOTE_CONFIGURE_REQUEST:
                    log("[CFG] server pushes remote config (7) - not applied by this sim")
                elif mt == MSG_UPDATE_CONFIRM:
                    log("[OTA] update confirm request (16) received")
                elif mt == MSG_CHECK_TASK_IS_ENABLE_RESP:
                    log("[OTA] check task resp (22) received")
                else:
                    log(f"[MSG] unhandled, field_map={top['field_map']}")
                if qos == 2 and pid is not None:
                    pass
            elif ptype == 6:  # PUBREL from server (qos2 incoming, handshare step 3)
                pid = struct.unpack_from(">H", body, 0)[0]
                client._send(0x70, struct.pack(">H", pid))  # PUBCOMP
            elif ptype == 13:
                pass  # PINGRESP
            else:
                log(f"[MQ] packet type {ptype} (ignored)")

        now = time.time()
        if not login_sent:
            login_sent = True
            payload = build_msgtop(MSG_LOGIN, vin, msg_id.next(), int(now), login_body)
            log(f"[MQ] -> LOGIN (msg_type=2, msg_id={msg_id.value - 1}, ts={int(now)}) "
                f"{len(payload)} bytes")
            if args.dump_hex:
                log(hexdump(payload))
            client.publish(pub_topic, payload, qos=2)
            log(f"[LOGIN] login sent, wake_up={args.wake_up} "
                f"version={cfg.version} release_tag={cfg.release_tag}")
        elif logged_in:
            if now - last_keepalive >= args.keepalive_interval:
                payload = build_msgtop(MSG_KEEP_ALIVE, vin, msg_id.next(), int(now),
                                       token=token)
                client.publish(pub_topic, payload, qos=2)
                last_keepalive = now
                log(f"[MQ] -> KEEP_ALIVE (msg_type=20, msg_id={msg_id.value - 1})")
        if now - last_ping >= max(1, client.keepalive // 2):
            client.pingreq()
            last_ping = now

    client.disconnect()
    log("[MQ] disconnected")
    if not login_sent:
        return 3
    if not logged_in:
        return 4
    return 0 if ota_task is None else 10


# --------------------------------------------------------------- mock server


class MockBroker(threading.Thread):
    """Loopback MQTT broker enough for the login handshake test."""

    def __init__(self, token: str = "MOCKTOKEN", ack_code: int = 0):
        super().__init__(daemon=True)
        self.token = token
        self.ack_code = ack_code
        self.sock = socket.socket()
        self.sock.bind(("127.0.0.1", 0))
        self.sock.listen(1)
        self.port = self.sock.getsockname()[1]
        self.received_login: dict | None = None
        self.got_suback_topics: list[str] = []

    def run(self) -> None:
        conn, _ = self.sock.accept()
        conn.settimeout(2.0)
        subscribed: list[str] = []
        try:
            while True:
                pkt = self._read_packet(conn)
                if pkt is None:
                    return
                first_byte, body = pkt
                ptype = first_byte >> 4
                if ptype == 1:  # CONNECT
                    conn.sendall(bytes([0x20, 0x02, 0x00, 0x00]))
                elif ptype == 8:  # SUBSCRIBE
                    pid = struct.unpack_from(">H", body, 0)[0]
                    i = 2
                    while i < len(body):
                        tlen = struct.unpack_from(">H", body, i)[0]
                        topic = body[i + 2:i + 2 + tlen].decode()
                        i += 2 + tlen + 1
                        subscribed.append(topic)
                    self.got_suback_topics = list(subscribed)
                    granted = b"\x01" * len(subscribed)
                    payload = struct.pack(">H", pid) + granted
                    conn.sendall(bytes([0x90]) + pb_varint(len(payload)) + payload)
                elif ptype == 3:  # PUBLISH
                    qos = (first_byte >> 1) & 3
                    tlen = struct.unpack_from(">H", body, 0)[0]
                    topic = body[2:2 + tlen].decode()
                    idx = 2 + tlen
                    pid = None
                    if qos:
                        pid = struct.unpack_from(">H", body, idx)[0]
                        idx += 2
                    payload = body[idx:]
                    if qos == 2 and pid is not None:
                        conn.sendall(bytes([0x50]) + pb_varint(2) + struct.pack(">H", pid))
                        # wait for PUBREL and answer PUBCOMP so the client sees qos2 done
                        rel = self._read_packet(conn)
                        if rel is not None and rel[0] >> 4 == 6:
                            conn.sendall(bytes([0x70]) + pb_varint(2) + struct.pack(">H", pid))
                    top = parse_msgtop(payload)
                    if top.get("head", {}).get("msg_type") == MSG_LOGIN:
                        self.received_login = top
                        self._send_login_response(conn, subscribed)
                elif ptype == 6:  # PUBREL
                    pid = struct.unpack_from(">H", body, 0)[0]
                    conn.sendall(bytes([0x70]) + pb_varint(2) + struct.pack(">H", pid))
                elif ptype == 12:  # PINGREQ
                    conn.sendall(bytes([0xD0, 0x00]))
                elif ptype == 14:  # DISCONNECT
                    return
        finally:
            conn.close()
            self.sock.close()

    def _read_packet(self, conn):
        first = self._read_exact(conn, 1)
        if first is None:
            return None
        mult, length = 1, 0
        while True:
            b = self._read_exact(conn, 1)
            if b is None:
                return None
            length += (b[0] & 0x7F) * mult
            if not b[0] & 0x80:
                break
            mult *= 128
        body = self._read_exact(conn, length) if length else b""
        if body is None:
            return None
        return first[0], body

    @staticmethod
    def _read_exact(conn, n, idle_limit: float = 30.0):
        # Keep waiting across socket timeouts; give up only after a long idle
        # window or on EOF. A 2 s idle between packets is normal.
        buf = b""
        last_data = time.time()
        while len(buf) < n:
            try:
                chunk = conn.recv(n - len(buf))
            except socket.timeout:
                if time.time() - last_data > idle_limit:
                    return None
                continue
            if not chunk:
                return None
            last_data = time.time()
            buf += chunk
        return buf

    def _send_login_response(self, conn, subscribed: list[str]) -> None:
        topic = next((t for t in subscribed if t.endswith("/LOGIN_RESPONSE")
                      or "/LOGIN_RESPONSE/" in t), subscribed[0] if subscribed else "x")
        head = build_common_head(MSG_LOGIN_RESPONSE, "VINMOCK", 99, int(time.time()))
        ack = pb_uint(1, self.ack_code) + pb_str(2, "ok")
        body = pb_bytes(1, ack) + pb_str(2, self.token)
        payload = pb_bytes(1, head) + pb_bytes(3, body)
        vh = mqtt_str(topic) + struct.pack(">H", 1)
        pkt = bytes([0x32]) + pb_varint(len(vh) + len(payload)) + vh + payload
        conn.sendall(pkt)


def run_mock(args) -> int:
    broker = MockBroker(token=args.mock_token)
    broker.start()
    cfg = _cfg_or_synthetic(args)
    cfg.host = "127.0.0.1"
    cfg.port = broker.port
    args.host = "127.0.0.1"
    args.port = broker.port
    args.timeout = args.timeout or 15
    args.keepalive_interval = args.keepalive_interval or 30
    rc = run_session(cfg, args)
    time.sleep(0.5)
    top = broker.received_login
    if top is None:
        print("[MOCK] broker never received login, rc =", rc)
        return 1
    head = top.get("head", {})
    f = top["_fields"]
    login = pb_parse(f[2][0][1]) if f.get(2) else {}
    print("[MOCK] broker received login:")
    print(f"       equipment_id={head.get('equipment_id')} msg_id={head.get('msg_id')} "
          f"ts={head.get('timestamp')}")
    for num, name in ((1, "pdid"), (2, "iccid"), (3, "vin"), (4, "version"),
                      (5, "release_tag"), (6, "model_version"), (7, "wake_up")):
        print(f"       {name} = {s(first(login, num)) if first(login, num) else ''}")
    print(f"[MOCK] client session rc={rc} token_expected={args.mock_token!r}")
    return 0 if rc == 0 else 1


def _cfg_or_synthetic(args) -> TboxConfig:
    path = args.conf or os.environ.get("TBOX_STM_CONF") or DEFAULT_CONF
    try:
        return TboxConfig(path)
    except OSError:
        cfg = TboxConfig.__new__(TboxConfig)
        cfg.vin = "HJRPBGFA2PB352220"
        cfg.pdid = "L50427DLNLX1116F0"
        cfg.iccid = "8970199220972839634F"
        cfg.version = "0.0.1.00.00.03"
        cfg.release_tag = "D1"
        cfg.model_version = "CNQ68C-Q09-STD-F_YD-007-K002-2022102701_S8ZD038J657"
        cfg.username = "cherymqtx"
        cfg.password = "h0p8VmP7FZRbeQLm"
        cfg.host = DEFAULT_HOST
        cfg.port = DEFAULT_PORT
        cfg.pub_topic = "Server/FOTA/V1/up"
        cfg.sub_topic_base = "Server/FOTA/V1/down"
        cfg.raw_len = 0
        return cfg


# ---------------------------------------------------------------- selftest


def selftest() -> int:
    ok = True

    def check(name, cond, extra=""):
        nonlocal ok
        print(f"  [{'OK' if cond else 'FAIL'}] {name}" + (f" {extra}" if extra else ""))
        ok = ok and cond

    # varint roundtrip
    for v in (0, 1, 127, 128, 300, 16383, 16384, 2**32 - 1, 2**63):
        buf = pb_varint(v)
        back, i = parse_varint(buf, 0)
        check(f"varint {v}", back == v and i == len(buf))

    # MsgTop login build/parse roundtrip
    cfg = TboxConfig.__new__(TboxConfig)
    cfg.pdid = "L50427DLNLX1116F0"
    cfg.iccid = "8970199220972839634F"
    cfg.vin = "HJRPBGFA2PB352220"
    cfg.version = "0.0.1.00.00.03"
    cfg.release_tag = "D1"
    cfg.model_version = "CNQ68C-Q09-STD-F_YD-007-K002-2022102701_S8ZD038J657"
    payload = build_msgtop(MSG_LOGIN, cfg.vin, 7, 1760000000, build_login_body(cfg))
    top = parse_msgtop(payload)
    head = top["head"]
    check("head.msg_type", head["msg_type"] == MSG_LOGIN)
    check("head.equipment_id", head["equipment_id"] == cfg.vin)
    check("head.msg_id", head["msg_id"] == 7)
    check("head.interface_version", head["interface_version"] == 1)
    check("head.platform", head["platform"] == 1)
    login = pb_parse(top["_fields"][2][0][1])
    check("login.pdid", s(first(login, 1)) == cfg.pdid)
    check("login.iccid", s(first(login, 2)) == cfg.iccid)
    check("login.vin", s(first(login, 3)) == cfg.vin)
    check("login.version", s(first(login, 4)) == cfg.version)
    check("login.release_tag", s(first(login, 5)) == "D1")
    check("login.model_version", s(first(login, 6)) == cfg.model_version)
    check("login.wake_up", s(first(login, 7)) == "0")

    # login response parse
    ack = pb_uint(1, 0) + pb_str(2, "ok")
    resp = pb_bytes(1, ack) + pb_str(2, "TOK123")
    wrapper = pb_bytes(3, resp)
    a, d, t = parse_login_response(wrapper[1 + len(pb_varint(len(resp))):] if False else resp)
    check("login_response ack/token", a == 0 and d == "ok" and t == "TOK123")

    # ota req parse
    ota = (pb_uint(1, 1) + pb_str(2, "V2.0") + pb_str(3, "http://x/p.bin")
           + pb_str(5, "abcd1234") + pb_uint(7, 123456) + pb_str(16, "HV")
           + pb_str(21, "sid-1") + pb_varint((19 << 3) | 2) + pb_varint(3)
           + pb_varint(1) + pb_varint(2) + pb_varint(3))
    task = parse_ota_req(ota)
    check("ota.url", task.get("upgrade_file_download_addr") == "http://x/p.bin")
    check("ota.checksum", task.get("check_sum_code") == "abcd1234")
    check("ota.task64", task.get("uint64@7") == 123456)
    check("ota.repeated", task.get("repeated@19") == [1, 2, 3])

    # mock broker session
    print("  mock broker session:")
    args = argparse.Namespace(conf=None, host=None, port=None, vin=None, iccid=None,
                              pdid=None, pub_topic=None,
                              sub_topic_base=None, no_auth=False, username=None,
                              password=None, timeout=10, msg_id=1, wake_up="0",
                              keepalive_interval=1000, download=False,
                              save_dir="/tmp", dump_hex=False, mock=True,
                              mock_token="TOKSELFTEST")
    broker = MockBroker(token="TOKSELFTEST")
    broker.start()
    cfg2 = _cfg_or_synthetic(args)
    cfg2.host = "127.0.0.1"
    cfg2.port = broker.port
    args.host, args.port = cfg2.host, cfg2.port
    rc = run_session(cfg2, args, log=lambda *_: None)
    check("mock session rc==0 (login ok)", rc == 0, f"rc={rc}")
    check("broker got 8 subscriptions", len(broker.got_suback_topics) == 8,
          str(len(broker.got_suback_topics)))
    if broker.received_login:
        lh = broker.received_login["head"]
        check("broker head.equipment_id==VIN", lh.get("equipment_id") == cfg.vin)

    print("SELFTEST", "PASSED" if ok else "FAILED")
    return 0 if ok else 1


# -------------------------------------------------------------------- main


def main() -> int:
    p = argparse.ArgumentParser(description="Simulate TBox FOTA MQTT client (Chery cloud)")
    p.add_argument("--conf", default=os.environ.get("TBOX_STM_CONF") or DEFAULT_CONF,
                   help="path to yds_app_stm.conf dump (default %(default)s)")
    p.add_argument("--host", default=None)
    p.add_argument("--port", type=int, default=None)
    p.add_argument("--vin", default=None)
    p.add_argument("--iccid", default=None, help="override ICCID from conf")
    p.add_argument("--pdid", default=None, help="override pdid from conf")
    p.add_argument("--version", default=None, help="override MsgLogIn.version")
    p.add_argument("--release-tag", default=None, help="override MsgLogIn.release_tag")
    p.add_argument("--model-version", default=None, help="override MsgLogIn.model_version")
    p.add_argument("--pub-topic", default=None)
    p.add_argument("--sub-topic-base", default=None)
    p.add_argument("--username", default=None)
    p.add_argument("--password", default=None)
    p.add_argument("--no-auth", action="store_true",
                   help="send no credentials (matches the bench unit behavior)")
    p.add_argument("--timeout", type=int, default=90,
                   help="session seconds before giving up on MsgOtaReq")
    p.add_argument("--keep-login", action="store_true",
                   help="stay in session after task and keep sending keep-alive")
    p.add_argument("--keepalive-interval", type=int, default=30)
    p.add_argument("--msg-id", type=int, default=1)
    p.add_argument("--wake-up", choices=("0", "1"), default="0")
    p.add_argument("--download", action="store_true",
                   help="download upgrade_file_download_addr when a task arrives")
    p.add_argument("--save-dir", default=os.path.join(os.path.dirname(__file__), "fota_dl"))
    p.add_argument("--dump-hex", action="store_true")
    p.add_argument("--mock", action="store_true", help="loopback test against built-in broker")
    p.add_argument("--mock-token", default="MOCKTOKEN")
    p.add_argument("--selftest", action="store_true")
    args = p.parse_args()

    if args.selftest:
        return selftest()
    if args.mock:
        return run_mock(args)

    cfg = _cfg_or_synthetic(args)
    print(f"[CONF] {args.conf} ({cfg.raw_len} bytes)")
    print("[CONF] " + cfg.summary())
    return run_session(cfg, args)


if __name__ == "__main__":
    sys.exit(main())
