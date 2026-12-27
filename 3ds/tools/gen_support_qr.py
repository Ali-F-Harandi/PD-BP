#!/usr/bin/env python3
"""The support window's art for the C builds (3ds/core/pd_support_qr_gen.c): the sites' QR codes, from the addresses in
SupportAsk.kt, and their marks and the heart, from PixelIcons.kt.

    python3 3ds/tools/gen_support_qr.py [--check]

Every address fits a version 3 code (29 x 29) with error correction M: 44 data bytes and 26 of correction in one block,
so this is only the part of the QR standard that needs.
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SOURCE = os.path.join(ROOT, "shared-ui/src/commonMain/kotlin/com/pokedaisy/app/companion/SupportAsk.kt")
ICONS = os.path.join(ROOT, "shared-ui/src/commonMain/kotlin/com/pokedaisy/app/companion/ui/PixelIcons.kt")
OUT = os.path.join(ROOT, "3ds/core/pd_support_qr_gen.c")
SIZE, DATA, EC = 29, 44, 26

EXP, LOG = [0] * 512, [0] * 256
x = 1
for i in range(255):
    EXP[i], LOG[x] = x, i
    x = x << 1 ^ (0x11D if x & 0x80 else 0)
for i in range(255, 512):
    EXP[i] = EXP[i - 255]


def correction(data):
    gen = [1]
    for i in range(EC):
        gen = [(gen[j] if j < len(gen) else 0) ^ (EXP[LOG[gen[j - 1]] + i] if j and gen[j - 1] else 0) for j in range(len(gen) + 1)]
    rest = list(data) + [0] * EC
    for i in range(len(data)):
        if rest[i]:
            for j, g in enumerate(gen):
                if g:
                    rest[i + j] ^= EXP[LOG[rest[i]] + LOG[g]] if j else 0
    return rest[len(data):]


def codewords(text):
    raw = text.encode("ascii")
    if len(raw) > DATA - 2:
        sys.exit(f"gen_support_qr: {text} is too long for a version 3 code")
    bits = "0100" + f"{len(raw):08b}" + "".join(f"{b:08b}" for b in raw) + "0000"
    data = [int(bits[i:i + 8].ljust(8, "0"), 2) for i in range(0, len(bits), 8)]
    data += [(0xEC, 0x11)[i % 2] for i in range(DATA - len(data))]
    return data + correction(data)


MASKS = [
    lambda r, c: (r + c) % 2 == 0, lambda r, c: r % 2 == 0, lambda r, c: c % 3 == 0, lambda r, c: (r + c) % 3 == 0,
    lambda r, c: (r // 2 + c // 3) % 2 == 0, lambda r, c: r * c % 2 + r * c % 3 == 0,
    lambda r, c: (r * c % 2 + r * c % 3) % 2 == 0, lambda r, c: ((r + c) % 2 + r * c % 3) % 2 == 0,
]


def draw(words, mask):
    m = [[None] * SIZE for _ in range(SIZE)]
    for top, left in ((0, 0), (0, SIZE - 7), (SIZE - 7, 0)):  # the corners, each with its light border
        for r in range(-1, 8):
            for c in range(-1, 8):
                if 0 <= top + r < SIZE and 0 <= left + c < SIZE:
                    ring = max(abs(r - 3), abs(c - 3))
                    m[top + r][left + c] = ring != 2 and ring != 4
    for r in range(-2, 3):  # version 3's one alignment mark
        for c in range(-2, 3):
            m[22 + r][22 + c] = max(abs(r), abs(c)) != 1
    for i in range(8, SIZE - 8):
        m[6][i] = m[i][6] = i % 2 == 0
    fmt = mask  # correction M is 00
    rem = fmt << 10
    for i in range(14, 9, -1):
        if rem >> i & 1:
            rem ^= 0x537 << (i - 10)
    fmt = (fmt << 10 | rem) ^ 0x5412
    around = [(8, c) for c in (0, 1, 2, 3, 4, 5, 7, 8)] + [(r, 8) for r in (7, 5, 4, 3, 2, 1, 0)]
    split = [(SIZE - 1 - i, 8) for i in range(7)] + [(8, SIZE - 8 + i) for i in range(8)]
    for i in range(15):
        for r, c in (around[i], split[i]):
            m[r][c] = bool(fmt >> (14 - i) & 1)
    m[SIZE - 8][8] = True
    bits = "".join(f"{w:08b}" for w in words)
    at, up, col = 0, True, SIZE - 1
    while col > 0:
        if col == 6:
            col -= 1
        for r in (range(SIZE - 1, -1, -1) if up else range(SIZE)):
            for c in (col, col - 1):
                if m[r][c] is None:
                    m[r][c] = (at < len(bits) and bits[at] == "1") ^ MASKS[mask](r, c)
                    at += 1
        up, col = not up, col - 2
    return m


def penalty(m):
    total = 0
    for grid in (m, list(zip(*m))):
        for line in grid:
            text = "".join("1" if v else "0" for v in line)
            total += sum(len(run.group()) - 2 for run in re.finditer(r"0{5,}|1{5,}", text))
            total += 40 * (text.count("10111010000") + text.count("00001011101"))
    total += 3 * sum(m[r][c] == m[r][c + 1] == m[r + 1][c] == m[r + 1][c + 1] for r in range(SIZE - 1) for c in range(SIZE - 1))
    dark = sum(map(sum, m)) * 100 / SIZE ** 2
    return total + 10 * int(abs(dark - 50) // 5)


def main():
    with open(SOURCE, encoding="utf-8") as f:
        sites = re.findall(r'^\s*[A-Z]+\("[^"]+", "(https://[^"]+)"', f.read(), re.M)
    if len(sites) != 3:
        sys.exit("gen_support_qr: SupportAsk.kt should have three sites")
    # The rest of the C copy is by hand (pd_support.c): the same hours and the same addresses as the app's.
    with open(SOURCE, encoding="utf-8") as f:
        hours = re.search(r"ASK_HOURS = listOf\(([^)]*)\)", f.read()).group(1)
    with open(os.path.join(ROOT, "3ds/core/pd_support.c"), encoding="utf-8") as f:
        copy = f.read()
    if re.search(r"ASK_HOURS\[\] = \{([^}]*)\}", copy).group(1).split() != hours.split():
        sys.exit("gen_support_qr: pd_support.c's ASK_HOURS aren't SupportAsk.kt's")
    if re.findall(r'\{ "[^"]+", "(https://[^"]+)" \}', copy) != sites:
        sys.exit("gen_support_qr: pd_support.c's sites aren't SupportAsk.kt's")
    out = ["// Generated by 3ds/tools/gen_support_qr.py from SupportAsk.kt and PixelIcons.kt - don't edit by hand.",
           "// A code's row each: its left dot the highest of 29 bits, 1 = dark; dark on light, four light dots around it.", '#include "pd_support.h"', "",
           "const uint32_t pd_support_qr[PD_SUPPORT_SITES][PD_SUPPORT_QR] = {"]
    for url in sites:
        words = codewords(url)
        best = min((draw(words, k) for k in range(8)), key=penalty)
        rows = [f"0x{int(''.join('1' if v else '0' for v in line), 2):08x}" for line in best]
        out.append(f"    {{ // {url}")
        out += ["        " + ", ".join(rows[i:i + 8]) + "," for i in range(0, SIZE, 8)]
        out.append("    },")
    out += ["};", "", "// The marks: BUY ME A COFFEE, PATREON, KO-FI, then the heart; a letter a colour, a dot nothing (pd_support_draw.c).",
            "const char* const pd_support_marks[PD_SUPPORT_SITES + 1][PD_SUPPORT_MARK] = {"]
    with open(ICONS, encoding="utf-8") as f:
        icons = f.read()
    for name in ("coffee", "patreon", "kofi", "heart"):
        rows = re.findall(r'"([^"]+)"', re.search(rf"val {name} = listOf\((.*?)\n    \)", icons, re.S).group(1))
        out.append("    { " + ", ".join(f'"{r}"' for r in rows) + " },")
    text = "\n".join(out + ["};", ""])
    if "--check" in sys.argv:
        with open(OUT, encoding="utf-8") as f:
            if f.read() != text:
                sys.exit("gen_support_qr: pd_support_qr_gen.c is out of date: run 3ds/tools/gen_support_qr.py")
        return
    with open(OUT, "w", encoding="utf-8") as f:
        f.write(text)


main()
