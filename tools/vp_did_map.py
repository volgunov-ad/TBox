#!/usr/bin/env python3
"""
Map VP DIDs to the CAN frames of the TBox private bus using the ROM tables of `TBOX_VP.bin`.

The VP firmware keeps its COM configuration in RAM (`_DAT_febe44d4`), but the static templates
it is built from are in the image. Three tables are used (offsets are the same in every image
of the `21DA...` family; the tool finds them by structure, not by fixed address):

  DID records     0x48 B each, +0x00 u16 bit offset, +0x04 u16 bit length, +0x10 u32 comIdx
                  (equals the record position in this image), +0x24 u32 type (1 = UINT,
                  2 = string, 3 = ...), +0x40 u16 frame index (0xffff = not bound)
                  The DID number is the record position: FUN_0003ee02(n) reads table[n*0x48].
  frame records   0x68 B each, +0x08 ptr to the signal list, +0x2c CAN-ID, +0x30 flag
                  (1 on the frames TBox itself emits), +0x34 DLC, 8 x 0xFF at +0x24
  signal lists    u32 pointers to DID records, 0 = end of frame

Stdlib only. Read-only: nothing but the image file is opened.

Examples:
  python tools/vp_did_map.py --image D:/Tools/1/Dashing/CAN/TBOX_VP.bin
  python tools/vp_did_map.py --image TBOX_VP.bin --did 220 --did 232
  python tools/vp_did_map.py --image TBOX_VP.bin --frame 4d
  python tools/vp_did_map.py --image TBOX_VP.bin --dump-frames

See docs/TBOX_REMOTE_CONTROL_RU.md, section 4.1.
"""

from __future__ import annotations

import argparse
import struct
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional

DID_REC = 0x48
FRAME_REC = 0x68
FF8 = b"\xff" * 8   # frame +0x24..0x2c; +0x20 is a small counter (2..7) on a few frames, 0xFF elsewhere


@dataclass
class Did:
    index: int          # position in the table (= record pointer order)
    offset: int         # ROM offset of the record
    did: int            # DID number, field +0x10
    bit_offset: int
    bit_length: int
    type_: int
    frame: int          # frame index, -1 when not bound (0xffff)

    @property
    def bound(self) -> bool:
        return self.frame >= 0

    @property
    def byte(self) -> int:
        return self.bit_offset >> 3

    @property
    def bit(self) -> int:
        return self.bit_offset & 7

    @property
    def length_bytes(self) -> Optional[int]:
        if self.bit_length % 8 == 0:
            return self.bit_length // 8
        return None


@dataclass
class Frame:
    index: int
    offset: int
    can_id: int
    flag: int
    dlc: int
    signal_list: int
    dids: List[int] = field(default_factory=list)


def _u16(data: bytes, off: int) -> int:
    return struct.unpack_from("<H", data, off)[0]


def _u32(data: bytes, off: int) -> int:
    return struct.unpack_from("<I", data, off)[0]


def _looks_like_did(data: bytes, off: int) -> bool:
    if off + DID_REC > len(data):
        return False
    did = _u32(data, off + 0x10)
    bit_len = _u16(data, off + 0x04)
    typ = _u32(data, off + 0x24)
    frame = _u16(data, off + 0x40)
    return (
        did < 0x400
        and 0 < bit_len <= 0x100
        and 1 <= typ <= 6
        and data[off + 0x42] == 0xFF
        and (frame == 0xFFFF or frame < 0x200)
    )


def find_did_table(data: bytes) -> int:
    """First offset from which 64 consecutive 0x48-byte records look like DID records (DID 0 is valid)."""
    step = 4
    last = len(data) - DID_REC * 64
    off = 0
    while off < last:
        if all(_looks_like_did(data, off + k * DID_REC) for k in range(64)):
            return off
        off += step
    raise SystemExit("DID table not found: no 64 consecutive DID-like records of 0x48 bytes")


def _is_signal_list(data: bytes, did_base: int, ptr: int) -> bool:
    """True when `ptr` starts a 0-terminated list of pointers to 0x48-byte DID records."""
    first = _u32(data, ptr)
    if not 0 < first < len(data) or (first - did_base) % DID_REC != 0:
        return False
    if not _looks_like_did(data, first):
        return False
    p = ptr
    while p + 4 <= len(data):
        v = _u32(data, p)
        if v == 0:
            return True
        if not 0 < v < len(data) or not _looks_like_did(data, v):
            return False
        p += 4
    return False


def find_frame_table(data: bytes, did_base: int) -> int:
    """First 0x68-byte record with 8 x 0xFF at +0x24, a valid CAN-ID and a signal list at +0x08."""
    step = 4
    last = len(data) - FRAME_REC
    off = 0
    while off < last:
        if data[off + 0x24:off + 0x2c] == FF8:
            can_id = _u32(data, off + 0x2c)
            flag = _u32(data, off + 0x30)
            dlc = _u32(data, off + 0x34)
            ptr = _u32(data, off + 0x08)
            if can_id < 0x800 and flag in (0, 1) and 1 <= dlc <= 8 and 0 < ptr < len(data):
                # +0x08 must point at a list of pointers to DID records (u32, 0 = end). The last
                # DID record (0x48 B) also carries FF8 at +0x24 and would otherwise pass as a frame.
                if _is_signal_list(data, did_base, ptr):
                    return off
        off += step
    raise SystemExit("frame table not found: no 0x68-byte record with FF8 at +0x24 + CAN-ID + DLC")


def parse_dids(data: bytes, base: int, count: int) -> List[Did]:
    out = []
    for k in range(count):
        off = base + k * DID_REC
        if off + DID_REC > len(data):
            break
        if not _looks_like_did(data, off):
            break
        frame = _u16(data, off + 0x40)
        out.append(Did(k, off, _u32(data, off + 0x10), _u16(data, off), _u16(data, off + 4),
                       _u32(data, off + 0x24), -1 if frame == 0xFFFF else frame))
    return out


def parse_frames(data: bytes, base: int) -> List[Frame]:
    out = []
    k = 0
    while True:
        off = base + k * FRAME_REC
        if off + FRAME_REC > len(data) or data[off + 0x24:off + 0x2c] != FF8:
            break
        can_id = _u32(data, off + 0x2c)
        flag = _u32(data, off + 0x30)
        dlc = _u32(data, off + 0x34)
        ptr = _u32(data, off + 0x08)
        if can_id >= 0x800 or flag not in (0, 1) or not 1 <= dlc <= 8 or not 0 < ptr < len(data):
            break
        out.append(Frame(k, off, can_id, flag, dlc, ptr))
        k += 1
    return out


def attach_dids(data: bytes, frames: List[Frame], dids: List[Did]) -> None:
    """Walk every frame's signal list (u32 pointers, 0 = end) and map each DID record to its frame."""
    by_offset = {d.offset: d for d in dids}
    for fr in frames:
        p = fr.signal_list
        while p + 4 <= len(data):
            v = _u32(data, p)
            if v == 0:
                break
            if v not in by_offset:
                break
            fr.dids.append(by_offset[v].index)
            by_offset[v].frame = fr.index
            p += 4
        if len(fr.dids) > 64:
            break


def by_did_number(dids: List[Did]) -> Dict[int, Did]:
    """The DID number is the record position: FUN_0003ee02(n) reads table[n*0x48].

    Field +0x10 (comIdx) equals the position in this image, it is kept only as a cross-check.
    """
    return {d.index: d for d in dids}


def _fmt_len(d: Did) -> str:
    if d.bit_length % 8 == 0 and d.bit_offset % 8 == 0:
        n = d.bit_length // 8
        return "%d B" % n if n != 1 else "1 B"
    return "%d bit" % d.bit_length


def _fmt_pos(d: Did) -> str:
    if d.bit_length % 8 == 0 and d.bit_offset % 8 == 0:
        return "byte %d" % d.byte
    return "byte %d bits %d..%d" % (d.byte, d.bit, d.bit + d.bit_length - 1)


def _num(s: str) -> int:
    """Hex without prefix, like `--did 220` in tbox_crt_did_probe.py; 0x220 and 220h also work."""
    t = s.strip().lower()
    if t.endswith("h"):
        return int(t[:-1], 16)
    if t.startswith("0x"):
        return int(t, 16)
    return int(t, 16)


def main(argv: Optional[List[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n", 1)[0])
    ap.add_argument("--image", required=True, help="path to TBOX_VP.bin")
    ap.add_argument("--did", action="append", default=[], type=_num,
                    help="DID in hex, e.g. 220 (repeatable)")
    ap.add_argument("--frame", action="append", default=[], type=_num,
                    help="frame index in hex, e.g. 4d (repeatable): list its DIDs")
    ap.add_argument("--dump-frames", action="store_true", help="print every frame with its DIDs")
    ap.add_argument("--dump-dids", action="store_true", help="print every bound DID")
    args = ap.parse_args(argv)

    data = Path(args.image).read_bytes()
    did_base = find_did_table(data)
    frame_base = find_frame_table(data, did_base)
    # the DID table ends where records stop looking like DID records
    count = 0
    while _looks_like_did(data, did_base + count * DID_REC):
        count += 1
    dids = parse_dids(data, did_base, count)
    frames = parse_frames(data, frame_base)
    attach_dids(data, frames, dids)

    print("image %s: %d bytes" % (args.image, len(data)))
    print("DID table   @ 0x%06x: %d records" % (did_base, len(dids)))
    print("frame table @ 0x%06x: %d frames" % (frame_base, len(frames)))
    bound = sum(1 for d in dids if d.bound)
    print("bound DIDs: %d of %d" % (bound, len(dids)))
    if not args.did and not args.frame and not args.dump_frames and not args.dump_dids:
        return 0

    by_num = by_did_number(dids)
    frames_by_idx = {f.index: f for f in frames}
    lines: List[str] = []
    for n in args.did:
        d = by_num.get(n)
        if d is None:
            lines.append("DID %#x: not in table" % n)
            continue
        if not d.bound:
            lines.append("DID %#06x: no frame (0x%x, type %d, %s)" % (n, d.offset, d.type_, _fmt_len(d)))
            continue
        fr = frames_by_idx.get(d.frame)
        if fr is None:
            lines.append("DID %#06x: frame %#x missing" % (n, d.frame))
            continue
        lines.append("DID %#06x: frame %#x -> CAN-ID %#x, flag %d, DLC %d; %s, %s, type %d (rec @0x%x)"
                     % (n, d.frame, fr.can_id, fr.flag, fr.dlc, _fmt_pos(d), _fmt_len(d), d.type_, d.offset))
    for n in args.frame:
        fr = frames_by_idx.get(n)
        if fr is None:
            lines.append("frame %#x: not found" % n)
            continue
        lines.append("frame %#x: CAN-ID %#x, flag %d, DLC %d, %d DIDs" % (n, fr.can_id, fr.flag, fr.dlc, len(fr.dids)))
        for di in fr.dids:
            d = dids[di]
            lines.append("    DID %#06x  %-18s %-7s type %d" % (d.did, _fmt_pos(d), _fmt_len(d), d.type_))
    if args.dump_frames:
        for fr in frames:
            lines.append("frame %#04x: CAN-ID %#5x flag %d DLC %d  DIDs: %s" % (
                fr.index, fr.can_id, fr.flag, fr.dlc,
                " ".join("%#x" % dids[i].did for i in fr.dids) or "-"))
    if args.dump_dids:
        for d in dids:
            if not d.bound:
                continue
            fr = frames_by_idx.get(d.frame)
            cid = "%#x" % fr.can_id if fr else "?"
            lines.append("DID %#06x  frame %#04x CAN-ID %5s  %-18s %-7s type %d" % (
                d.did, d.frame, cid, _fmt_pos(d), _fmt_len(d), d.type_))
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main())
