#!/usr/bin/env python3
"""
Map VP DIDs to the CAN frames of the TBox private bus using the ROM tables of `TBOX_VP.bin`.

The VP firmware keeps its COM configuration in RAM (`_DAT_febe44d4` in the `21DA...` image), but the
static templates it is built from are in the image. Three tables are used; the tool finds them by
structure, not by fixed address, and works on both known image families (`21DA...` = `JX65_CL` 2022,
`00.00.03` = `JX65_EX` 2025, see docs/TBOX_REMOTE_CONTROL_RU.md section 4.1):

  DID records     0x48 B each, +0x00 u16 bit offset, +0x04 u16 bit length, +0x10 u32 comIdx
                  (equals the record position in this image), +0x24 u32 type (1 = UINT,
                  2 = string, 3 = ...), +0x40 u16 frame index (0xffff = not bound)
                  The DID number is the record position: FUN_0003ee02(n) reads table[n*0x48].
  frame records   0x68 B each, +0x08 ptr to the signal list, +0x2c CAN-ID, +0x30 flag,
                  +0x34 DLC. 8 x 0xFF at +0x24 on almost every frame (121 of 123 in `JX65_EX`);
                  a few frames carry other data there, so the FF8 is a search hint, not a check.
  signal lists    u32 pointers to DID records, 0 = end of frame

Pointers in the records are ROM addresses. `--base` is the address of file offset 0: 0 for a raw
dump (`TBOX_VP.bin`), 0x10000 for the `uds_core_file-*.mot` S-record images of the 2023+ firmwares.

Stdlib only. Read-only: nothing but the image file is opened.

Examples:
  python tools/vp_did_map.py --image D:/Tools/1/Dashing/CAN/TBOX_VP.bin
  python tools/vp_did_map.py --image TBOX_VP.bin --did 220 --did 232
  python tools/vp_did_map.py --image TBOX_VP.bin --frame 4d
  python tools/vp_did_map.py --image TBOX_VP.bin --dump-frames
  python tools/vp_did_map.py --image uds_core_file-703002186AA-00.00.03.mot.bin --base 0x10000 --did 220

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


def _to_off(data: bytes, base: int, addr: int) -> Optional[int]:
    """ROM address -> file offset; None when outside the image."""
    off = addr - base
    if 0 <= off < len(data):
        return off
    return None


def _is_signal_list(data: bytes, base: int, did_base: int, ptr: int) -> bool:
    """True when `ptr` (ROM address) starts a 0-terminated list of pointers to 0x48-byte DID records."""
    p = _to_off(data, base, ptr)
    if p is None:
        return False
    first = _u32(data, p)
    first_off = _to_off(data, base, first)
    if first_off is None or (first_off - did_base) % DID_REC != 0:
        return False
    if not _looks_like_did(data, first_off):
        return False
    while p + 4 <= len(data):
        v = _u32(data, p)
        if v == 0:
            return True
        v_off = _to_off(data, base, v)
        if v_off is None or not _looks_like_did(data, v_off):
            return False
        p += 4
    return False


def _is_frame_head(data: bytes, base: int, did_base: int, off: int) -> bool:
    """Record at `off` has a plausible CAN-ID / flag / DLC and +0x08 points at a signal list.

    The FF8 at +0x24 is not required: in `JX65_EX` frames 0x2a and 0x55 carry other data there.
    """
    if off + FRAME_REC > len(data):
        return False
    can_id = _u32(data, off + 0x2c)
    flag = _u32(data, off + 0x30)
    dlc = _u32(data, off + 0x34)
    if not (can_id < 0x800 and flag in (0, 1) and 1 <= dlc <= 8):
        return False
    # +0x08 must point at a list of pointers to DID records (u32, 0 = end). The last
    # DID record (0x48 B) also carries FF8 at +0x24 and would otherwise pass as a frame.
    return _is_signal_list(data, base, did_base, _u32(data, off + 0x08))


def find_frame_table(data: bytes, did_base: int, base: int = 0) -> int:
    """First 0x68-byte record with FF8 at +0x24, a valid CAN-ID and a signal list at +0x08.

    Frames without the FF8 fill are found only by walking the table from its start (see
    `parse_frames`), they never come first: the first frame of both known images carries FF8.
    """
    step = 4
    last = len(data) - FRAME_REC
    off = 0
    while off < last:
        if data[off + 0x24:off + 0x2c] == FF8 and _is_frame_head(data, base, did_base, off):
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


def parse_frames(data: bytes, base: int, did_base: int, base_addr: int = 0) -> List[Frame]:
    """Walk the frame table from `base` until a record stops looking like a frame head.

    A record is accepted with or without FF8 at +0x24 as long as its CAN-ID / flag / DLC are valid
    and +0x08 points at a signal list; the table ends at the first record that fails.
    """
    out = []
    k = 0
    while _is_frame_head(data, base_addr, did_base, base + k * FRAME_REC):
        off = base + k * FRAME_REC
        out.append(Frame(k, off, _u32(data, off + 0x2c), _u32(data, off + 0x30),
                         _u32(data, off + 0x34), _u32(data, off + 0x08)))
        k += 1
    return out


def attach_dids(data: bytes, frames: List[Frame], dids: List[Did], base_addr: int = 0) -> None:
    """Walk every frame's signal list (u32 pointers, 0 = end) and map each DID record to its frame."""
    by_offset = {d.offset: d for d in dids}
    for fr in frames:
        p = _to_off(data, base_addr, fr.signal_list)
        if p is None:
            continue
        while p + 4 <= len(data):
            v = _to_off(data, base_addr, _u32(data, p))
            if v is None or v == 0:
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
    ap.add_argument("--image", required=True, help="path to TBOX_VP.bin or a uds_core_file-*.mot image")
    ap.add_argument("--base", default=0, type=_num,
                    help="ROM address of file offset 0 (hex): 0 for a raw TBOX_VP.bin dump (default), "
                         "0x10000 for the S-record images of the 2023+ firmwares")
    ap.add_argument("--did", action="append", default=[], type=_num,
                    help="DID in hex, e.g. 220 (repeatable)")
    ap.add_argument("--frame", action="append", default=[], type=_num,
                    help="frame index in hex, e.g. 4d (repeatable): list its DIDs")
    ap.add_argument("--dump-frames", action="store_true", help="print every frame with its DIDs")
    ap.add_argument("--dump-dids", action="store_true", help="print every bound DID")
    args = ap.parse_args(argv)
    base_addr = args.base

    data = Path(args.image).read_bytes()
    did_base = find_did_table(data)
    frame_base = find_frame_table(data, did_base, base_addr)
    # the DID table ends where records stop looking like DID records
    count = 0
    while _looks_like_did(data, did_base + count * DID_REC):
        count += 1
    dids = parse_dids(data, did_base, count)
    frames = parse_frames(data, frame_base, did_base, base_addr)
    attach_dids(data, frames, dids, base_addr)

    def addr(off: int) -> str:
        return "0x%06x" % off if base_addr == 0 else "0x%06x (ROM 0x%06x)" % (off, off + base_addr)

    print("image %s: %d bytes" % (args.image, len(data)))
    print("DID table   @ %s: %d records" % (addr(did_base), len(dids)))
    print("frame table @ %s: %d frames" % (addr(frame_base), len(frames)))
    bound = sum(1 for d in dids if d.bound)
    print("bound DIDs: %d of %d" % (bound, len(dids)))
    no_ff8 = [f.index for f in frames if data[f.offset + 0x24:f.offset + 0x2c] != FF8]
    if no_ff8:
        print("frames without FF8 at +0x24: %s" % " ".join("%#x" % i for i in no_ff8))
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
