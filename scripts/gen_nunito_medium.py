#!/usr/bin/env python3
"""Writes app/src/main/assets/fonts/Nunito-Medium.ttf: the labels of VIEW MODERN's buttons and tabs.

Nunito comes with the app in two weights, 600 and 800 (both cut from the same variable font, so each letter has the same
points in both). 500 lies on the line through them: every point and advance moved half as far the other way as it is from
600 to 800. No font tools needed, and the font needs no hinting tables at the sizes it's drawn.

    python3 scripts/gen_nunito_medium.py          (rerun after changing either of the two)
    python3 scripts/gen_nunito_medium.py --check  (make gen-check: fails while the font is older than they are)
"""
import os
import struct
import sys

FONTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app/src/main/assets/fonts")
LIGHT, HEAVY, OUT = (os.path.join(FONTS, "Nunito-%s.ttf" % w) for w in ("SemiBold", "ExtraBold", "Medium"))
WEIGHT, LIGHT_WEIGHT, HEAVY_WEIGHT = 500, 600, 800
T = (WEIGHT - LIGHT_WEIGHT) / (HEAVY_WEIGHT - LIGHT_WEIGHT)


def tables(path):
    with open(path, "rb") as f:
        b = f.read()
    out = {}
    for i in range(struct.unpack(">H", b[4:6])[0]):
        tag, _, offset, length = struct.unpack(">4sIII", b[12 + 16 * i:28 + 16 * i])
        out[tag.decode()] = b[offset:offset + length]
    return b[:4], out


def glyphs(t):
    count = struct.unpack(">H", t["maxp"][4:6])[0]
    if struct.unpack(">h", t["head"][50:52])[0]:
        loca = struct.unpack(">%dI" % (count + 1), t["loca"][:4 * (count + 1)])
    else:
        loca = [2 * x for x in struct.unpack(">%dH" % (count + 1), t["loca"][:2 * (count + 1)])]
    return [t["glyf"][loca[i]:loca[i + 1]] for i in range(count)]


def outline(g):
    """A simple glyph's contour ends, on-curve flags, xs and ys."""
    contours = struct.unpack(">h", g[:2])[0]
    ends = struct.unpack(">%dH" % contours, g[10:10 + 2 * contours])
    p = 10 + 2 * contours
    p += 2 + struct.unpack(">H", g[p:p + 2])[0]
    flags = []
    while len(flags) <= ends[-1]:
        flags.append(g[p])
        p += 1
        if flags[-1] & 8:
            flags += [flags[-1]] * g[p]
            p += 1

    def axis(p, short, same):
        out, v = [], 0
        for f in flags:
            if f & short:
                v += g[p] if f & same else -g[p]
                p += 1
            elif not f & same:
                v += struct.unpack(">h", g[p:p + 2])[0]
                p += 2
            out.append(v)
        return out, p

    xs, p = axis(p, 2, 16)
    ys, p = axis(p, 4, 32)
    return ends, [f & 1 for f in flags], xs, ys


def mix(a, b):
    return round(a + (b - a) * T)


def mixed(a, b):
    """The glyph between (here: before) [a] and [b]; one made of other glyphs keeps its parts."""
    if len(a) < 10 or a[0] & 0x80:
        return a
    ends, on, ax, ay = outline(a)
    ends_b, _, bx, by = outline(b)
    assert ends == ends_b, "the two weights' outlines differ"
    xs, ys = [mix(p, q) for p, q in zip(ax, bx)], [mix(p, q) for p, q in zip(ay, by)]
    flags, dx, dy = bytearray(on), bytearray(), bytearray()
    for values, out, short, same in ((xs, dx, 2, 16), (ys, dy, 4, 32)):
        last = 0
        for i, v in enumerate(values):
            d, last = v - last, v
            if d == 0:
                flags[i] |= same
            elif abs(d) < 256:
                flags[i] |= short | (same if d > 0 else 0)
                out.append(abs(d))
            else:
                out += struct.pack(">h", d)
    g = struct.pack(">5h", len(ends), min(xs), min(ys), max(xs), max(ys)) + struct.pack(">%dH" % len(ends), *ends) + b"\0\0"
    g += bytes(flags + dx + dy)
    return g + b"\0" * (-len(g) % 4)


def renamed(name):
    """The name table with SemiBold read as Medium."""
    _, count, strings = struct.unpack(">3H", name[:6])
    records, text = b"", b""
    for i in range(count):
        platform, encoding, language, kind, length, offset = struct.unpack(">6H", name[6 + 12 * i:18 + 12 * i])
        s = name[strings + offset:strings + offset + length]
        for old, new in (("Semi Bold", "Medium"), ("SemiBold", "Medium")):
            for code in ("utf-16-be", "latin-1"):
                s = s.replace(old.encode(code), new.encode(code))
        records += struct.pack(">6H", platform, encoding, language, kind, len(s), len(text))
        text += s
    return struct.pack(">3H", 0, count, 6 + len(records)) + records + text


def checksum(b):
    b += b"\0" * (-len(b) % 4)
    return sum(struct.unpack(">%dI" % (len(b) // 4), b)) & 0xFFFFFFFF


def build():
    version, t = tables(LIGHT)
    _, heavy = tables(HEAVY)
    a, b = glyphs(t), glyphs(heavy)
    assert len(a) == len(b)
    out = [mixed(p, q) for p, q in zip(a, b)]
    loca = [0]
    for g in out:
        loca.append(loca[-1] + len(g))
    t["glyf"], t["loca"] = b"".join(out), struct.pack(">%dI" % len(loca), *loca)
    metrics = struct.unpack(">H", t["hhea"][34:36])[0]
    assert metrics == struct.unpack(">H", heavy["hhea"][34:36])[0]
    hmtx = bytearray(t["hmtx"])
    for i in range(metrics):
        wide = [struct.unpack(">H", m[4 * i:4 * i + 2])[0] for m in (t["hmtx"], heavy["hmtx"])]
        hmtx[4 * i:4 * i + 2] = struct.pack(">H", mix(*wide))
        if len(out[i]) >= 10:
            hmtx[4 * i + 2:4 * i + 4] = out[i][2:4]
    t["hmtx"] = bytes(hmtx)
    head = bytearray(t["head"])
    head[8:12] = bytes(4)
    head[50:52] = b"\0\1"   # 32-bit glyph offsets
    t["head"] = bytes(head)
    t["OS/2"] = t["OS/2"][:4] + struct.pack(">H", WEIGHT) + t["OS/2"][6:]
    t["name"] = renamed(t["name"])
    for hints in ("fpgm", "prep", "cvt ", "gasp"):
        t.pop(hints, None)
    tags = sorted(t)
    top = 1
    while top * 2 <= len(tags):
        top *= 2
    header = version + struct.pack(">4H", len(tags), top * 16, top.bit_length() - 1, (len(tags) - top) * 16)
    start, body = 12 + 16 * len(tags), b""
    for tag in tags:
        if tag == "head":
            head_at = start + len(body)
        header += struct.pack(">4sIII", tag.encode(), checksum(t[tag]), start + len(body), len(t[tag]))
        body += t[tag] + b"\0" * (-len(t[tag]) % 4)
    font = bytearray(header + body)
    font[head_at + 8:head_at + 12] = struct.pack(">I", (0xB1B0AFBA - checksum(bytes(font))) & 0xFFFFFFFF)
    return bytes(font)


def main():
    font = build()
    if "--check" in sys.argv:
        old = open(OUT, "rb").read() if os.path.exists(OUT) else b""
        if old != font:
            sys.exit("Nunito-Medium.ttf is stale: run python3 scripts/gen_nunito_medium.py")
        return
    with open(OUT, "wb") as f:
        f.write(font)
    print("%s: %d bytes" % (os.path.normpath(OUT), len(font)))


if __name__ == "__main__":
    main()
