#!/usr/bin/env python3
"""Unit tests for tools/vp_did_map.py (stdlib): DID -> frame -> CAN-ID over a synthetic VP image."""

from __future__ import annotations

import struct
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

import vp_did_map as m  # noqa: E402

DID_REC = m.DID_REC
FRAME_REC = m.FRAME_REC


def did_rec(bit_offset: int, bit_len: int, com_idx: int, typ: int, frame: int) -> bytes:
    r = bytearray(DID_REC)
    struct.pack_into("<H", r, 0x00, bit_offset)
    struct.pack_into("<H", r, 0x04, bit_len)
    struct.pack_into("<I", r, 0x10, com_idx)
    struct.pack_into("<I", r, 0x24, typ)
    r[0x42] = 0xFF
    struct.pack_into("<H", r, 0x40, frame)
    return bytes(r)


def frame_rec(list_ptr: int, can_id: int, flag: int, dlc: int) -> bytes:
    r = bytearray(FRAME_REC)
    struct.pack_into("<I", r, 0x08, list_ptr)
    r[0x24:0x2C] = b"\xff" * 8
    struct.pack_into("<I", r, 0x2C, can_id)
    struct.pack_into("<I", r, 0x30, flag)
    struct.pack_into("<I", r, 0x34, dlc)
    return bytes(r)


def build_image() -> bytes:
    """DID table (80 records) + signal lists (0x0, 0x10, 0x20, 0x30, padding) + frame table (5).

    Mirrors the real image: record 0 is DID 0 (valid), the last DID record also carries FF8 at
    +0x24 (so the frame search must not take it for a frame), lists are 0-terminated.
    """
    did_base = 0x1000
    n_dids = 80
    img = bytearray(0x1000)
    # 4 frames: 0x100 (Tx), 0x200 (Rx), 0x300 (Rx), 0x400 (Tx)
    layout = [(0x100, 1, 8, 0, 7), (0x200, 0, 6, 7, 13), (0x300, 0, 6, 13, 19), (0x400, 1, 8, 19, 20)]
    for i in range(n_dids):
        fr = 0xFFFF
        for k, (_, _, _, lo, hi) in enumerate(layout):
            if lo <= i < hi:
                fr = k
        bit_len = 0x10 if i % 11 == 0 else (8 if i % 3 == 0 else 2)
        img += did_rec((i % 8) * 4, bit_len, i, 2 if i == 0 else 1, fr)
    # The real image's last DID record carries 0xFF fill from +0x28 up to +0x48 (so +0x24..+0x2c
    # is not FF8 there, but +0x28.. is); emulate the same fill, keeping type, +0x40 and +0x42 intact.
    img[-DID_REC + 0x28:-DID_REC + 0x40] = b"\xff" * 0x18
    img[-DID_REC + 0x43] = 0xFF
    # signal lists
    lists_base = len(img)
    list_ptrs = []
    list_bytes = []
    for can_id, flag, dlc, lo, hi in layout:
        list_ptrs.append(lists_base + sum(len(b) for b in list_bytes))
        list_bytes.append(b"".join(struct.pack("<I", did_base + i * DID_REC) for i in range(lo, hi)) + struct.pack("<I", 0))
    img += b"".join(list_bytes)
    img += b"\x00" * 4
    frame_base = len(img)
    for k, (can_id, flag, dlc, lo, hi) in enumerate(layout):
        img += frame_rec(list_ptrs[k], can_id, flag, dlc)
    img += b"\x00" * 0x100
    return bytes(img)


class VpDidMapTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data = build_image()
        cls.did_base = m.find_did_table(cls.data)
        cls.frame_base = m.find_frame_table(cls.data, cls.did_base)
        n = 0
        while m._looks_like_did(cls.data, cls.did_base + n * DID_REC):
            n += 1
        cls.dids = m.parse_dids(cls.data, cls.did_base, n)
        cls.frames = m.parse_frames(cls.data, cls.frame_base)
        m.attach_dids(cls.data, cls.frames, cls.dids)

    def test_finds_tables(self):
        self.assertEqual(self.did_base, 0x1000)
        self.assertGreater(self.frame_base, 0x1000 + 80 * DID_REC)
        self.assertEqual((self.frame_base - 0x1000) % 4, 0)

    def test_frame_count_and_ids(self):
        self.assertEqual([f.can_id for f in self.frames], [0x100, 0x200, 0x300, 0x400])
        self.assertEqual([f.flag for f in self.frames], [1, 0, 0, 1])
        self.assertEqual([f.dlc for f in self.frames], [8, 6, 6, 8])

    def test_binding_matches_plus40(self):
        by_num = m.by_did_number(self.dids)
        for d in self.dids:
            raw = struct.unpack_from("<H", self.data, d.offset + 0x40)[0]
            self.assertEqual(d.frame, -1 if raw == 0xFFFF else raw, d.index)
        self.assertEqual(by_num[0].frame, 0)
        self.assertEqual(by_num[19].frame, 3)
        self.assertEqual([self.dids[i].did for i in self.frames[1].dids], list(range(7, 13)))

    def test_bit_geometry(self):
        by_num = m.by_did_number(self.dids)
        d = by_num[17]
        self.assertEqual((d.byte, d.bit), (0, 4))
        self.assertEqual(d.bit_length, 2)
        self.assertEqual(m._fmt_pos(d), "byte 0 bits 4..5")
        d0 = by_num[0]
        self.assertEqual(d0.length_bytes, 2)
        self.assertEqual(m._fmt_pos(d0), "byte 0")
        self.assertEqual(m._fmt_len(d0), "2 B")

    def test_hex_argument(self):
        self.assertEqual(m._num("220"), 0x220)
        self.assertEqual(m._num("0x220"), 0x220)
        self.assertEqual(m._num("e6"), 0xE6)
        self.assertEqual(m._num("220h"), 0x220)

    def test_main_output(self):
        import io
        from contextlib import redirect_stdout
        buf = io.StringIO()
        with redirect_stdout(buf):
            rc = m.main(["--image", str(self._write()), "--did", "11", "--frame", "1"])
        self.assertEqual(rc, 0)
        out = buf.getvalue()
        self.assertIn("DID table   @ 0x001000: 80 records", out)
        self.assertIn("frame table @ 0x", out)
        self.assertIn("DID 0x0011: frame 0x2 -> CAN-ID 0x300, flag 0, DLC 6; byte 0 bits 4..5, 2 bit", out)
        self.assertIn("frame 0x1: CAN-ID 0x200, flag 0, DLC 6, 6 DIDs", out)
        self.assertIn("DID 0x0007  byte 3 bits 4..5   2 bit", out)

    def test_missing_did(self):
        import io
        from contextlib import redirect_stdout
        buf = io.StringIO()
        with redirect_stdout(buf):
            rc = m.main(["--image", str(self._write()), "--did", "7ff"])
        self.assertEqual(rc, 0)
        self.assertIn("DID 0x7ff: not in table", buf.getvalue())

    @classmethod
    def _write(cls):
        import tempfile
        f = tempfile.NamedTemporaryFile(delete=False, suffix=".bin")
        f.write(cls.data)
        f.close()
        return f.name


if __name__ == "__main__":
    unittest.main()
