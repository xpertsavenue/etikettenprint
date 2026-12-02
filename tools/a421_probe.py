"""A421 probe: talk to the label printer over its Bluetooth COM port (docs/druckerprotokoll.md).

Run with:  uv run --no-project --with pyserial==3.5 --with pillow==11.1.0 python tools/a421_probe.py <cmd> ...
  status                         handshake + read-only queries, decoded
  print --w 40 --h 30 [--copies N] [--density N] [--dry-run]
                                 one test label (frame, arrow, ruler); --dry-run writes the bytes to a file only
Only commands from §3.1 are ever sent.
"""
import argparse
import datetime
import pathlib
import sys
import time

DOTS_PER_MM = 8
HEAD_BYTES = 48  # 384 dots
LOG_DIR = pathlib.Path(__file__).parent / "logs"

HANDSHAKE = [b"\x1f\x11\x38", b"\x1f\x11\x12", b"\x1f\x11\x13", b"\x1f\x11\x07"]
QUERIES = [b"\x1f\x11\x08", b"\x1f\x11\x09", b"\x1f\x11\x0e"]


def pack(width: int, height: int, black) -> bytes:
    """GS v 0 payload per §5: header + rows, MSB = leftmost dot, padded to 48 bytes (pad > 2 → zeros first)."""
    wb = width // 8
    if wb > HEAD_BYTES:
        raise ValueError(f"image is {wb * 8} dots wide, the head has {HEAD_BYTES * 8}")
    pad = HEAD_BYTES - wb
    out = bytearray([HEAD_BYTES, 0, height & 0xFF, height >> 8])
    for y in range(height):
        row = bytearray(wb)
        for x in range(wb * 8):
            if black(x, y):
                row[x >> 3] |= 0x80 >> (x & 7)
        out += (bytes(pad) + row) if pad > 2 else (row + bytes(pad))
    return bytes(out)


def print_job(raster: bytes, copies: int = 1) -> list:
    """§4: the four blocks the original sends for the M108TA (A421)."""
    return [b"\x1f\x11\x35\x00", b"\x1b\x40", bytes([0x1F, 0x11, 0x21, copies]), b"\x1d\x76\x30\x00" + raster]


def parse(buf: bytes):
    """Split printer replies (`1A code data…`) into (code, data) pairs; returns (events, rest-to-keep)."""
    sizes = {0x03: 1, 0x04: 1, 0x05: 1, 0x06: 1, 0x09: 1, 0x0B: 1, 0x0C: 1, 0x0F: 1, 0x17: 1, 0x3B: 4, 0x5E: 1}
    events, i = [], 0
    while i < len(buf):
        if buf[i] not in (0x1A, 0x1B):
            i += 1
            continue
        if i + 1 >= len(buf):
            break
        code = buf[i + 1]
        if code == 0x07:  # firmware: count unknown → rest of packet, at most 3 bytes
            n = min(3, len(buf) - i - 2)
        elif code == 0x08:  # serial number: up to 15 ASCII
            n = 0
            while n < 15 and i + 2 + n < len(buf) and buf[i + 2 + n] not in (0x1A, 0x1B):
                n += 1
        else:
            n = sizes.get(code, 1)
        if i + 2 + n > len(buf):
            break  # incomplete, keep for next read
        events.append((code, bytes(buf[i + 2:i + 2 + n])))
        i += 2 + n
    return events, bytes(buf[i:])


def describe(code: int, d: bytes) -> str:
    v = d[0] if d else None
    return {
        0x03: lambda: "Temperatur " + ("ZU HEISS" if v == 0xA9 else "normal" if v == 0xA8 else hex(v)),
        0x04: lambda: "Akku " + ({0xA1: "10 %", 0xA2: "5 %", 0xA3: "3 %", 0xA4: "lädt"}.get(v) or f"{v} %"),
        0x05: lambda: f"Deckel-Wert {v:02X}",
        0x06: lambda: "Papier " + ("FEHLT" if v == 0x88 else "da" if v == 0x89 else hex(v)),
        0x07: lambda: "Firmware " + ".".join(str(b) for b in d),
        0x08: lambda: "Seriennummer " + d.decode("ascii", "replace"),
        0x09: lambda: f"Auto-Aus Stufe {v}",
        0x0B: lambda: "Druck ABGEBROCHEN" if v == 0xB8 else hex(v),
        0x0C: lambda: f"Papiertyp {v:02X}",
        0x0F: lambda: "Druck fertig" if v == 0x0C else hex(v),
        0x17: lambda: f"Update-Status {v}",
    }.get(code, lambda: "unbekannt")() + f"  [1A {code:02X} {d.hex(' ').upper()}]"


def test_image(w_mm: float, h_mm: float):
    """Printable area per §1 (1 mm side, 1.5 mm top/bottom margin): frame, up-arrow, ruler, 'OBEN LINKS'."""
    from PIL import Image, ImageDraw
    w = min(int((w_mm - 2) * DOTS_PER_MM) // 8 * 8, HEAD_BYTES * 8)
    h = int((h_mm - 3) * DOTS_PER_MM)
    img = Image.new("L", (w, h), 255)
    g = ImageDraw.Draw(img)
    g.rectangle([0, 0, w - 1, h - 1], outline=0, width=3)
    for mm in range(0, w // DOTS_PER_MM + 1):  # ruler along the top edge: tick per mm, long per 5 mm
        x = min(mm * DOTS_PER_MM, w - 1)
        g.line([x, 0, x, 24 if mm % 5 == 0 else 12], fill=0, width=2)
    cx, cy = w // 2, h // 2
    g.polygon([(cx, cy - 60), (cx - 30, cy - 20), (cx + 30, cy - 20)], fill=0)
    g.rectangle([cx - 10, cy - 20, cx + 10, cy + 30], fill=0)
    g.text((10, 32), "OBEN LINKS", fill=0)
    g.text((10, h - 24), f"{w_mm:g}x{h_mm:g}mm  img {w}x{h}", fill=0)
    return img


def open_port(port: str):
    import serial
    s = serial.Serial(port, 115200, timeout=0.2, write_timeout=10)
    time.sleep(0.8)
    return s


def exchange(s, data: bytes, wait: float, log) -> list:
    s.write(data)
    s.flush()
    log(f"> {data[:16].hex(' ').upper()}{' …' if len(data) > 16 else ''} ({len(data)} B)")
    buf, events, end = b"", [], time.time() + wait
    while time.time() < end:
        buf += s.read(256)
        ev, buf = parse(buf)
        for e in ev:
            log("< " + describe(*e))
        events += ev
    return events


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["status", "print"])
    ap.add_argument("--port", default="COM6")
    ap.add_argument("--w", type=float, default=40)
    ap.add_argument("--h", type=float, default=30)
    ap.add_argument("--copies", type=int, default=1)
    ap.add_argument("--density", type=int)
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()
    LOG_DIR.mkdir(exist_ok=True)
    logfile = LOG_DIR / f"{datetime.datetime.now():%Y%m%d-%H%M%S}-{a.cmd}.log"

    def log(msg):
        print(msg)
        with open(logfile, "a", encoding="utf-8") as f:
            f.write(msg + "\n")

    if a.cmd == "print":
        img = test_image(a.w, a.h)
        raster = pack(img.width, img.height, lambda x, y: img.getpixel((x, y)) < 128)
        job = print_job(raster, a.copies)
        if a.dry_run:
            img.save(logfile.with_suffix(".png"))
            logfile.with_suffix(".bin").write_bytes(b"".join(job))
            log(f"dry run: {len(raster)} B raster, image {img.width}x{img.height}, files next to {logfile.name}")
            return
    s = open_port(a.port)
    try:
        for c in HANDSHAKE + QUERIES:
            exchange(s, c, 0.7, log)
        if a.cmd == "print":
            if a.density:
                exchange(s, bytes([0x1F, 0x11, 0x02, a.density]), 0.5, log)
            ev = []
            for block in job[:-1]:
                ev += exchange(s, block, 0.3, log)
            ev += exchange(s, job[-1], 20, log)
            done = any(c == 0x0F and d == b"\x0c" for c, d in ev)
            log("Ergebnis: " + ("fertig gemeldet" if done else "KEINE Fertig-Meldung innerhalb 20 s"))
    finally:
        s.close()


if __name__ == "__main__":
    sys.exit(main())
