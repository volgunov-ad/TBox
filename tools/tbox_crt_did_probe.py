#!/usr/bin/env python3
"""
Read 16-bit DIDs from the TBox CRT module over UDP (tbox-proxy wire format).

Stdlib only, read-only: every request is a CRT GetDid (cmd 0x47) frame built exactly like
`TboxProtocol.fillHeader` + `xorSum` in the app (13-byte header, XOR from index 9).

Needs a network path to the TBox (HU usb0 / RNDIS on the PC). With the bench TBox in the
`PID_7252` (CDC ECM) USB configuration there is no such path from a Windows PC — see
docs/TBOX_PROXY_RU.md, "Подключение TBox к ПК".

On the bench CRT 3.3.9 (02.12.2026) cmd 0x47 is rejected (`invalid Cmd`). The script still
builds that frame for the other firmware; on this block the value of DID 0x220 shows up in
mculog when a vctrl frame arrives with keystate ON. See docs/TBOX_REMOTE_CONTROL_RU.md §4.2.

Examples:
  python tools/tbox_crt_did_probe.py                       # default set incl. 0x220
  python tools/tbox_crt_did_probe.py --did 220 --did 33
  python tools/tbox_crt_did_probe.py --host 192.168.225.1 --port 50047 --timeout 3
  python tools/tbox_crt_did_probe.py --raw 47,01,02,20     # arbitrary CRT payload

Default DIDs: 0x220 (_CurrentTelematicsMode, Remote Mode gate of VCTL in the car's `21DA…` VP image),
0x232 (the same flag in the other `6F7E…` VP image, kept for cross-check), 0x33 (engine state),
0xE6 (door lock state), 0x233, 0x234. Values 1 or 2 on the Remote Mode DID mean Remote Mode.

See docs/TBOX_REMOTE_CONTROL_RU.md §4.1.
"""

from __future__ import annotations

import argparse
import socket
import struct
import sys
import time

MAGIC = b"\x8e\x5d"
CRT_TID = 0x23
SELF_SID = 0x50
CMD_GET_DID_16 = 0x47
DEFAULT_DIDS = [0x220, 0x232, 0x33, 0xE6, 0x233, 0x234]


def build_frame(tid: int, sid: int, cmd: int, payload: bytes) -> bytes:
    header = bytearray(13)
    header[0:2] = MAGIC
    total = len(payload) + 10
    header[2] = (total >> 8) & 0xFF
    header[3] = total & 0xFF
    header[6] = 0x01
    header[8] = tid & 0xFF
    header[9] = sid & 0xFF
    header[10] = (len(payload) >> 8) & 0xFF
    header[11] = len(payload) & 0xFF
    header[12] = cmd & 0xFF
    data = bytes(header) + payload
    checksum = 0
    for b in data[9:]:
        checksum ^= b
    return data + bytes([checksum & 0xFF])


def parse_frame(pkt: bytes):
    if len(pkt) < 14 or pkt[0:2] != MAGIC:
        return None
    length = (pkt[10] << 8) | pkt[11]
    if len(pkt) < 14 + length:
        return None
    body = pkt[13:13 + length]
    checksum = 0
    for b in pkt[:13 + length][9:]:
        checksum ^= b
    xor_ok = (checksum & 0xFF) == pkt[13 + length]
    return {
        "tid": pkt[8],
        "sid": pkt[9],
        "cmd": pkt[12],
        "body": body,
        "xor_ok": xor_ok,
    }


def hexs(data: bytes) -> str:
    return " ".join("%02X" % b for b in data)


def get_did_payload(did: int) -> bytes:
    return bytes([1, (did >> 8) & 0xFF, did & 0xFF])


def query(sock: socket.socket, host: str, port: int, payload: bytes, timeout: float) -> list:
    frame = build_frame(CRT_TID, SELF_SID, CMD_GET_DID_16, payload)
    print(">>> " + hexs(frame))
    sock.sendto(frame, (host, port))
    replies = []
    deadline = time.time() + timeout
    while time.time() < deadline and len(replies) < 4:
        sock.settimeout(max(0.05, deadline - time.time()))
        try:
            pkt, addr = sock.recvfrom(4096)
        except socket.timeout:
            break
        parsed = parse_frame(pkt)
        if parsed is None:
            print("<<< raw %d bytes from %s: %s" % (len(pkt), addr, hexs(pkt)))
            continue
        body = parsed["body"]
        line = "<<< from %s tid=0x%02X sid=0x%02X cmd=0x%02X len=%d xor_ok=%s" % (
            addr, parsed["tid"], parsed["sid"], parsed["cmd"], len(body), parsed["xor_ok"])
        print(line)
        print("<<< body: " + hexs(body))
        if len(body) >= 4:
            status = struct.unpack(">i", body[:4])[0]
            print("<<< status(4 BE)=%d (0x%08X)  rest: %s" % (status, status & 0xFFFFFFFF, hexs(body[4:])))
            for i in range(4, len(body) - 2):
                if body[i] == payload[1] and body[i + 1] == payload[2]:
                    print("<<< DID 0x%02X%02X value = %d (0x%02X) at body[%d]" % (
                        payload[1], payload[2], body[i + 2], body[i + 2], i + 2))
        replies.append(parsed)
    if not replies:
        print("<<< no reply (no network path to the TBox, or CRT silent on this cmd)")
    return replies


def main() -> int:
    ap = argparse.ArgumentParser(description="Read 16-bit DIDs from the TBox CRT module (read-only).")
    ap.add_argument("--host", default="192.168.225.1")
    ap.add_argument("--port", type=int, default=50047)
    ap.add_argument("--timeout", type=float, default=2.0)
    ap.add_argument("--did", action="append", type=lambda s: int(s, 16), help="DID in hex, e.g. 220 (repeatable)")
    ap.add_argument("--raw", help="arbitrary CRT GetDid payload as comma-separated hex bytes")
    args = ap.parse_args()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind(("0.0.0.0", 0))
    print("local %s -> %s:%d" % (sock.getsockname(), args.host, args.port))
    try:
        if args.raw:
            payload = bytes(int(p, 16) for p in args.raw.split(",") if p.strip())
            query(sock, args.host, args.port, payload, args.timeout)
        for did in (args.did or DEFAULT_DIDS):
            print("\n--- DID 0x%03X" % did)
            query(sock, args.host, args.port, get_did_payload(did), args.timeout)
            time.sleep(0.3)
    finally:
        sock.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
