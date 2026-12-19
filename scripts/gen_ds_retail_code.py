#!/usr/bin/env python3
"""The DS helpers' code on the retail US carts, fingerprinted -> DsRetailCodeGen.kt.

A DS hack that keeps its retail cart's header (Renegade Platinum, Sacred Gold / Storm Silver, the Redux pair, Heartfelt
Gold) runs on the retail cart's native tables: the addresses EXP SHARE patches, NO HMS NEEDED hooks, and the bag's, the
trade evolutions' and the PC / FLY calls' functions (shared/src/commonMain/cpp/nds/pk_nds_call.cpp, pk_nds_field.cpp).
Whether a hack left that code alone isn't something its name says: DsRetailCode.kt proves it per helper from the
player's own file, against what this writes.

For each retail cart and each helper: every address the helper's native table names (its functions, its hooks, its
patch sites), as a window of the code there - which binary it is in (the ARM9, or an overlay by id, unpacked), its RAM
address, how long, and the window's CRC32. A window is one routine: from its start to the next routine's (the next
`push {..., lr}` on a word, 0x200 bytes at most), so a change in the routine after it doesn't count against it. An
overlay address is placed by the check word the table already carries beside it (many overlays share an address
range). By RAM address, not file offset: a hack that grew an overlay at its front and loads it lower (the Redux pair's
battle overlay, its type chart added before the code) keeps the code where the tables say. CRCs and addresses only.

    python3 scripts/gen_ds_retail_code.py [<nds ROM dir>]          write DsRetailCodeGen.kt
    python3 scripts/gen_ds_retail_code.py --hack <file.nds> [dir]  which helpers a hack's code proves, and what differs

The dir (default ~/Downloads/Game ROMs & Emulation/nds) holds the retail US carts under their No-Intro names. Rerun
after changing a native table; DsRetailCodeTest fails while a table names an address the fingerprints don't cover.
"""
import os
import re
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/DsRetailCodeGen.kt"
CALL = ROOT / "shared/src/commonMain/cpp/nds/pk_nds_call.cpp"
FIELD = ROOT / "shared/src/commonMain/cpp/nds/pk_nds_field.cpp"
DEFAULT_ROMS = "~/Downloads/Game ROMs & Emulation/nds"

WINDOW_MAX = 0x200
WINDOW_MIN = 0x10
# code, revision -> its file, each helper's table in pk_nds_call.cpp, its EXP_GAMES row (pk_nds_field.cpp's callSet)
CARTS = [
    ("CPUE", 1, "Pokemon - Platinum Version (USA) (Rev 1).nds",
     {"CALLS": "PLATINUM", "BAG": "PLATINUM_ITEMS", "EVO": "PLATINUM_EVO", "HM": "PLATINUM_HM"}, 1),
    ("IPKE", 0, "Pokemon - HeartGold Version (USA).nds",
     {"CALLS": "HEARTGOLD", "BAG": "HEARTGOLD_ITEMS", "EVO": "HEARTGOLD_EVO", "HM": "HEARTGOLD_HM"}, 2),
    ("IPGE", 0, "Pokemon - SoulSilver Version (USA).nds",
     {"CALLS": "HEARTGOLD", "BAG": "HEARTGOLD_ITEMS", "EVO": "HEARTGOLD_EVO", "HM": "HEARTGOLD_HM"}, 2),
    ("IRBO", 0, "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds",
     {"CALLS": "BLACK", "BAG": "BLACK_ITEMS", "EVO": "BLACK_EVO", "HM": "BLACK_HM"}, 3),
    ("IRAO", 0, "Pokemon - White Version (USA, Europe) (NDSi Enhanced) [b].nds",
     {"CALLS": "WHITE", "BAG": "WHITE_ITEMS", "EVO": "WHITE_EVO", "HM": "WHITE_HM"}, 4),
    ("IREO", 0, "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds",
     {"CALLS": "BLACK2", "BAG": "BLACK2_ITEMS", "EVO": "BLACK2_EVO", "HM": "BLACK2_HM"}, 5),
    ("IRDO", 0, "Pokemon - White Version 2 (USA, Europe) (NDSi Enhanced) [b].nds",
     {"CALLS": "WHITE2", "BAG": "WHITE2_ITEMS", "EVO": "WHITE2_EVO", "HM": "WHITE2_HM"}, 6),
]
FEATURES = ["EXP", "HM", "BAG", "EVO", "CALLS"]


def u32(d, o):
    return struct.unpack_from("<I", d, o)[0]


def blz(data):
    """Nintendo's backward LZ, as the cart's loader undoes it; the data itself when it isn't packed."""
    if len(data) < 8:
        return data
    inc, hdr = u32(data, len(data) - 4), u32(data, len(data) - 8)
    enc_len, hlen = hdr & 0xFFFFFF, hdr >> 24
    if inc == 0 or hlen < 8 or hlen > 11 or enc_len > len(data) or enc_len < hlen:
        return data
    out = bytearray(data) + bytearray(inc)
    keep = len(data) - enc_len
    src, dst = len(data) - hlen, len(out)
    while src > keep:
        src -= 1
        flags = out[src]
        for _ in range(8):
            if src <= keep:
                break
            if flags & 0x80:
                src -= 2
                v = (out[src + 1] << 8) | out[src]
                disp = (v & 0xFFF) + 3
                for _ in range((v >> 12) + 3):
                    dst -= 1
                    out[dst] = out[dst + disp]
            else:
                src -= 1
                dst -= 1
                out[dst] = out[src]
            flags = (flags << 1) & 0xFF
    return bytes(out)


class Cart:
    """A cart's code as it sits in RAM: region -1 the ARM9, else an overlay's id -> (RAM address, bytes)."""

    def __init__(self, path):
        d = Path(path).read_bytes()
        self.code, self.rev = d[0x0C:0x10].decode("latin1"), d[0x1E]
        off, ram, size = u32(d, 0x20), u32(d, 0x28), u32(d, 0x2C)
        raw = d[off:off + size]
        # The module parameters, 0x1C before the nitro code's magic: +0x14 is where the packed part ends in RAM.
        arm9 = raw
        for i in range(0, size - 8, 4):
            if u32(raw, i) == 0xDEC00621 and u32(raw, i + 4) == 0x2106C0DE:
                end = u32(raw, i - 0x1C + 0x14)
                if end:
                    arm9 = blz(raw[:end - ram]) + raw[end - ram:]
                break
        self.regions = {-1: (ram, arm9)}
        fat, table, tsize = u32(d, 0x48), u32(d, 0x50), u32(d, 0x54)
        for i in range(tsize // 32):
            oid, oram, _, _, _, _, fid, flags = struct.unpack_from("<8I", d, table + 32 * i)
            data = d[u32(d, fat + 8 * fid):u32(d, fat + 8 * fid + 4)]
            self.regions[oid] = (oram, blz(data) if (flags >> 24) & 1 else data)

    def holding(self, addr, n=4):
        return [r for r, (ram, data) in self.regions.items() if ram <= addr and addr + n <= ram + len(data)]

    def word(self, region, addr):
        ram, data = self.regions[region]
        return u32(data, addr - ram)

    def half(self, region, addr):
        ram, data = self.regions[region]
        return struct.unpack_from("<H", data, addr - ram)[0]


def table_text(src, name):
    m = re.search(r"^const \w+ %s = \{" % re.escape(name), src, re.M)
    if not m:
        sys.exit(f"no table {name} in {CALL.name}")
    i = m.end()
    depth = 1
    while depth:
        depth += {"{": 1, "}": -1}.get(src[i], 0)
        i += 1
    return re.sub(r"//[^\n]*", "", src[m.end():i - 1])


ADDR = r"0x0[0-9A-Fa-f]{7}"


def table_addresses(text):
    """(address, its check word or None) for everything in main RAM a table names."""
    words = {}
    for a, w in re.findall(r"\{\s*(%s)\s*,\s*(0x[0-9A-Fa-f]{8})\s*\}" % ADDR, text):
        words[int(a, 16)] = int(w, 16)
    for a, w in re.findall(r"\{\s*(%s)\s*,\s*PK_NDS_HM_\w+\s*,\s*\{\s*(0x[0-9A-Fa-f]{8})" % ADDR, text):
        words[int(a, 16)] = int(w, 16)
    plain = re.sub(r"\{\s*%s\s*,\s*0x[0-9A-Fa-f]{8}\s*\}" % ADDR, "", text)
    plain = re.sub(r"\{\s*0x[0-9A-Fa-f]{8}(\s*,\s*0x[0-9A-Fa-f]{8}){3}\s*\}", "", plain)   # a hook's original words
    out = dict((a, w) for a, w in words.items())
    for a in re.findall(ADDR, plain):
        v = int(a, 16) & ~1
        if 0x02000000 <= v < 0x02400000 and (v & ~3) not in words and v not in out:
            out[v] = None
    return out


def exp_sites(src, call_set):
    """EXP_GAMES' row for a callSet: [(address, original halfword)]."""
    m = re.search(r"const ExpGame EXP_GAMES\[\] = \{(.*?)\n\};", src, re.S)
    for row in re.findall(r"\{(\d+), \{(.*?)\}, \d\},", m.group(1)):
        if int(row[0]) == call_set:
            return [(eval(a), int(o, 16) if o != "THUMB_NOP" else 0x46C0)
                    for a, o in re.findall(r"\{([^{},]+),\s*(0x[0-9A-Fa-f]+|THUMB_NOP)\s*,", row[1])]
    sys.exit(f"no EXP_GAMES row for callSet {call_set}")


def looks_like_code(cart, region, addr):
    """A Thumb routine's start: `push {..., lr}`."""
    return cart.half(region, addr & ~1) >> 8 in (0xB5, 0xB4)


def routine_end(data, start):
    """Where the routine at `start` (an offset) ends: the next routine's `push` on a word, WINDOW_MAX at most."""
    stop = min(len(data), start + WINDOW_MAX)
    for o in range(start + WINDOW_MIN, stop - 1, 4):
        if data[o + 1] in (0xB5, 0xB4):
            return o
    return stop


def windows_for(cart, addrs, what):
    """[(region, offset, length)] covering each address, merged."""
    spans = {}
    for addr, word in sorted(addrs.items()):
        regions = cart.holding(addr & ~3)
        if word is not None:
            regions = [r for r in regions if cart.word(r, addr & ~3) == word]
        elif len(regions) > 1:
            regions = [r for r in regions if looks_like_code(cart, r, addr)]
        if len(regions) != 1:
            if word is None and not regions:
                continue   # a constant that only looks like an address
            sys.exit(f"{cart.code} {what}: {addr:08X} is in {len(regions)} binaries ({regions[:6]})")
        ram, data = cart.regions[regions[0]]
        start = (addr & ~3) - ram
        spans.setdefault(regions[0], []).append((start, routine_end(data, start)))
    out = []
    for region, ss in sorted(spans.items()):
        ss.sort()
        merged = [list(ss[0])]
        for s, e in ss[1:]:
            if s <= merged[-1][1]:
                merged[-1][1] = max(merged[-1][1], e)
            else:
                merged.append([s, e])
        out += [(region, s, e - s) for s, e in merged]
    return out


def exp_windows(cart, sites):
    regions = [r for r in cart.holding(sites[0][0], 2) if all(cart.half(r, a) == o for a, o in sites)]
    if len(regions) != 1:
        sys.exit(f"{cart.code} EXP: its sites are in {len(regions)} overlays")
    ram, data = cart.regions[regions[0]]
    lo = (min(a for a, _ in sites) - 0x140) & ~3
    hi = (max(a for a, _ in sites) + 0x80) & ~3
    return [(regions[0], lo - ram, hi - lo)]


def fingerprints(cart, tables, call_set):
    call, field = CALL.read_text(encoding="utf8"), FIELD.read_text(encoding="utf8")
    out = {"EXP": exp_windows(cart, exp_sites(field, call_set))}
    for feature, name in tables.items():
        out[feature] = windows_for(cart, table_addresses(table_text(call, name)), name)
    # (binary, RAM address, length, crc)
    return {f: [(r, cart.regions[r][0] + o, n, zlib.crc32(cart.regions[r][1][o:o + n])) for r, o, n in w] for f, w in out.items()}


def write(rom_dir):
    lines = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// Generated by scripts/gen_ds_retail_code.py from the retail US carts and the native tables - don't edit.",
        "// Per helper: `binary:address:length:crc32` (hex; binary -1 = the ARM9, else an overlay's id, unpacked; the RAM",
        "// address the window sits at). No code.",
        "",
        "val DS_RETAIL_CODE: List<DsRetailCart> = listOf(",
    ]
    for code, rev, name, tables, call_set in CARTS:
        f = Path(rom_dir) / name
        if not f.is_file():
            sys.exit(f"{name} isn't in {rom_dir}")
        cart = Cart(f)
        if (cart.code, cart.rev) != (code, rev):
            sys.exit(f"{name} is {cart.code} rev {cart.rev}, not {code} rev {rev}")
        prints = fingerprints(cart, tables, call_set)
        lines.append(f'    DsRetailCart("{code}", {rev}, mapOf(')
        for feat in FEATURES:
            text = ",".join(f"{r}:{o:x}:{n:x}:{c:08x}" for r, o, n, c in prints[feat])
            chunks = [text[i:i + 100] for i in range(0, len(text), 100)]
            lines.append(f'        "{feat}" to "' + '" +\n            "'.join(chunks) + '",')
        lines.append("    )),")
        print(f"{code} rev {rev}: " + ", ".join(f"{k} {len(v)}" for k, v in prints.items()), file=sys.stderr)
    lines.append(")")
    OUT.write_text("\n".join(lines) + "\n", encoding="utf8")


def check_hack(hack_path, rom_dir):
    hack = Cart(hack_path)
    row = next((c for c in CARTS if (c[0], c[1]) == (hack.code, hack.rev)), None)
    if not row:
        sys.exit(f"{hack.code} rev {hack.rev}: no retail cart of that header here")
    base = Cart(Path(rom_dir) / row[2])
    for feat, wins in fingerprints(base, row[3], row[4]).items():
        bad = []
        for r, a, n, c in wins:
            ram, data = hack.regions.get(r, (0, b""))
            if a < ram or a - ram + n > len(data) or zlib.crc32(data[a - ram:a - ram + n]) != c:
                bad.append(f"{'arm9' if r < 0 else 'ov%d' % r}@{a:08X}")
        print(f"{feat:5s} {'retail' if not bad else 'CHANGED: ' + ' '.join(bad[:8])}  ({len(wins)} windows)")


def main():
    args = sys.argv[1:]
    hack = None
    if args and args[0] == "--hack":
        hack, args = args[1], args[2:]
    rom_dir = os.path.expanduser(args[0] if args else DEFAULT_ROMS)
    if hack:
        check_hack(hack, rom_dir)
    else:
        write(rom_dir)


if __name__ == "__main__":
    main()
