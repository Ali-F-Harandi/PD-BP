#!/usr/bin/env python3
"""Re-deflate PNGs written with stored (uncompressed) zlib blocks, the pixels untouched.

The 3DS port's PNG writer (3ds/desktop/pd_png.c) has no deflate: a 1200x1440 docs shot came out 5 MB, served as is
by the website's manual and the app's HELP. `make -C 3ds docs-shots` runs this over what it wrote; any PNG works:

    python3 scripts/png_deflate.py docs/manual/shots/3ds-*.png

Only IDAT is recompressed (level 9) and only when that makes the file smaller; the other chunks are kept as they are.
Checks the decompressed scanlines are byte-identical before writing.
"""
import struct
import sys
import zlib


def chunks(data):
    pos = 8
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        kind = data[pos + 4:pos + 8]
        yield kind, data[pos + 8:pos + 8 + length]
        pos += 12 + length


def chunk(kind, body):
    return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)


def deflate(path):
    data = open(path, "rb").read()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit(f"{path}: not a PNG")
    parts = list(chunks(data))
    raw = zlib.decompress(b"".join(body for kind, body in parts if kind == b"IDAT"))
    packed = zlib.compress(raw, 9)
    assert zlib.decompress(packed) == raw
    out, wrote_idat = [data[:8]], False
    for kind, body in parts:
        if kind == b"IDAT":
            if not wrote_idat:
                out.append(chunk(b"IDAT", packed))
                wrote_idat = True
        else:
            out.append(chunk(kind, body))
    new = b"".join(out)
    if len(new) < len(data):
        open(path, "wb").write(new)
    print(f"{path}: {len(data)} -> {min(len(new), len(data))} bytes")


if __name__ == "__main__":
    for p in sys.argv[1:]:
        deflate(p)
