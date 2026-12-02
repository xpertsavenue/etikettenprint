"""Self-check for a421_probe (no printer needed): python tools/test_a421_probe.py"""
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).parent))
from a421_probe import pack, parse, print_job  # noqa: E402

# §5 example: 320x240, all white except the first dot → header 30 00 F0 00, 8 zero bytes then 40 image bytes
r = pack(320, 240, lambda x, y: x == 0 and y == 0)
assert r[:4] == bytes([0x30, 0x00, 0xF0, 0x00]), r[:4]
assert len(r) == 4 + 48 * 240
assert r[4:12] == bytes(8) and r[12] == 0x80 and r[13:52] == bytes(39)

# pad ≤ 2 → image first, then zeros
r = pack(368, 1, lambda x, y: x == 0)
assert r[4] == 0x80 and r[-2:] == bytes(2)

# wider than the head is refused
try:
    pack(400, 1, lambda x, y: False)
    raise AssertionError("400 dots accepted")
except ValueError:
    pass

# §4 job for the A421
job = print_job(b"RASTER", 2)
assert job == [b"\x1f\x11\x35\x00", b"\x1b\x40", b"\x1f\x11\x21\x02", b"\x1d\x76\x30\x00RASTER"]

# replies measured on the A421, two in one packet, one split over two reads
ev, rest = parse(bytes.fromhex("1A0458 1A07020408"))
assert ev == [(0x04, b"\x58"), (0x07, b"\x02\x04\x08")] and rest == b"", ev
ev, rest = parse(bytes.fromhex("1A08") + b"Q828G63R7830146" + bytes.fromhex("1A0F"))
assert ev == [(0x08, b"Q828G63R7830146")] and rest == b"\x1a\x0f", ev
ev, rest = parse(rest + b"\x0c")
assert ev == [(0x0F, b"\x0c")] and rest == b""
ev, _ = parse(bytes.fromhex("1A3B00010203 1A0458"))
assert ev == [(0x3B, bytes.fromhex("00010203")), (0x04, b"\x58")], ev
print("ok")
