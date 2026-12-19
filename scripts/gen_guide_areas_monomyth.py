#!/usr/bin/env python3
"""
The GUIDE's per-area data (HERE's ITEMS and PEOPLE) for Pokémon Monomyth v1.2, read from the ROM the user owns
(Team Monomyth's closed game on its own pokeemerald build: no source, nothing downloaded), in the line format
gen_guide_areas_rom.py writes:

    python3 scripts/gen_guide_areas_monomyth.py "<Pokemon Monomyth (v1.2).gba>" [--out FILE] [--rows]

Writes shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/GuideAreasMonomythV12Gen.kt (--out another file, --rows prints
the lines instead). gen_guide_areas_rom.py's logic on Emerald's engine with Monomyth's own numbers, every table and
rule found in the ROM (no address is written here):

  - gMapGroups by shape (pointers to lists of 0x1C-byte map headers); a map's area is its header's mapsec (+0x14).
  - gItems by shape (32-byte records from its "????????" item 0): the item count bounds every item id, and the key
    pocket is its last pocket (the byte at +3, >> 3).
  - gStdScripts from the literal pair (start, end) its callstd handlers load: STD_OBTAIN_ITEM is the entry that starts
    `additem 0x8000, 0x8001`, STD_FIND_ITEM the one that starts `lock; faceplayer` and whose `checkitemspace 0x8000,
    0x8001` follows its copyvars; every entry that runs into one of them counts as it.
  - Item balls: `setorcopyvar 0x8000 ITEM; setorcopyvar 0x8001 N; callstd STD_FIND_ITEM` at the start of the
    object's script (only `callnative`, `lock`, `faceplayer`, `call` and `goto` may come first), the object's flag
    (+0x14) marking it picked up. A find further in (an NPC's branch, a tree or rock that talks first and grows
    again) is not a ball. Most balls share one script whose `callnative` copies the ball's own
    object template field into VAR_RESULT and finds that: the field's offset is read from that native's
    `ldrh r0, [r0, #off]` (its code is checked instruction by instruction). Balls whose script picks a random item
    (no fixed item) are left out.
  - Hidden items: GetInteractedBackgroundEventScript's switch on the bg event's kind (+5) is found by its code; the
    kinds whose case is the hidden-item one, and that case's `VAR_0x8004 = (word >> SHIFT) + BASE` (the flag it
    checks) and `VAR_0x8005 = word` (the item), give each hidden item's item and flag; the quantity is the `additem
    0x8005, N` of the script that case returns.
  - Gifts: `giveitem` (STD_OBTAIN_ITEM) and `additem` in any script reachable from a map's objects, step triggers, bg
    scripts and map scripts, and a find (STD_FIND_ITEM) in a script only one event uses (one that talks first; a find
    shared by many events is a tree, a rock or an NPC's random gift) (KEY for a key-pocket item, ITEM in an item ball's own script), `givemon`
    (both of its forms: MON) and `giveegg` (EGG), each flagged with the setflag after it or the checkflag before it. A
    script handing out more than 5 different things is a shop or a menu: dropped.

Script commands are decoded with Monomyth's own argument sizes (its 247 commands, read off its command table's
handlers); a command past them stops that path.
"""
import collections
import hashlib
import os
import re
import struct
import sys

SHA1 = "742e62ffa5a8d607171fdb8477eb1f417dc36086"
NAME = "MONOMYTH_V1_2"
BASE = 0x08000000
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin", "com",
                   "pokedaisy", "app", "companion", "data", "GuideAreasMonomythV12Gen.kt")
MAX_SPECIES = 0x4000  # a var's id (0x4000+) is no species
MAX_GIFTS_PER_SCRIPT = 5

# Argument codes: B 1 byte, H 2, W 4 (S a script pointer), digits that many opaque bytes. Monomyth's commands 0x00-0xF6.
ARG_SPECS = (
    ("00 01 02 03 0c 0d 27 2d 2e 30 32 35 43 5a 5d 5e 5f 66 68-6d 72 76 78 8b-8e 94 96 a0 a3 a5 ae b2 b7"
     " c5 c7-cc cf d0 d4 d6 d8-da e5 e6 e7 ed", ""),
    ("04 05 23 24 67 86-88 9b b8-ba bd be db df ee f6", "W"),
    ("06 07 0f 11 12 13 1d 85 bb bc bf", "BW"),
    ("08 09 0e 37 38 77 7e 97 a6 c3 dc f3", "B"),
    ("0a 0b 10 14 1b 1c 3c 6e 98 ab c0 c1 c2", "BB"),
    ("15 20", "WW"),
    ("16-1a 21 22 26 2c 42 44-47 49 4a a1 ac ad af b0 ec f1 f5", "HH"),
    ("1e 1f", "WB"),
    ("25 28 29 2a 2b 2f 31 34 36 48 4b-4e 51 53 55 60-62 64 7a 7c 89 8f 99 9a 9c 9e 9f a4 a7 b3-b5"
     " cd ce d3 d5 e3 e9 ea eb f4", "H"),
    ("33 5b 65 d2", "HB"),
    ("39-3b 3d-41 c4 d1 d7 e0", "7"),
    ("4f", "HW"),
    ("50", "HWBB"),
    ("52 54 56 58 59 75 a9", "HBB"),
    ("57 63 f0", "HHH"),
    ("6f 73 74", "4"),
    ("70 71", "5"),
    ("79", "HBHWWB"),
    ("7b", "BBH"),
    ("7d 7f-84 9d c6 dd de e1", "BH"),
    ("8a 93", "BBB"),
    ("90-92", "WB"),
    ("95", "3"),
    ("a2", "HHHH"),
    ("a8", "HBBB"),
    ("aa", "HBHHBB"),
    ("b1", "BHHH"),
    ("b6", "HBHBW"),
    ("e2", "BHH"),
    ("e4 f2", "BBBHH"),
    ("e8", "BW"),
    ("ef", "HBHWHHHH"),
)
ARG_SIZE = {"B": 1, "H": 2, "W": 4, "S": 4, "3": 3, "4": 4, "5": 5, "7": 7}
# trainerbattle's arguments by its type byte (S: the script it continues with); type 18's continuation is in code.
TB_TYPES = {0: "HHWW", 1: "HHWWS", 2: "HHWWS", 3: "HHW", 4: "HHWWW", 5: "HHWW", 6: "HHWWWS", 7: "HHWWW",
            8: "HHWWWS", 9: "HHWW", 10: "HHWW", 11: "HHWW", 12: "HHWW", 13: "HHW", 14: "HHWWS", 15: "HHWWS",
            16: "HHWWWS", 17: "HHWWWS", 18: None, 19: "HHWW"}
END, RETURN, CALL, GOTO, GOTO_IF, CALL_IF, GOTOSTD, CALLSTD = 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09
BRANCH_E8 = 0xE8  # a goto_if of its own: byte, then the target
CALLNATIVE, SETVAR, SETORCOPYVAR, SETFLAG, CHECKFLAG = 0x23, 0x16, 0x1A, 0x29, 0x2B
ADDITEM, CHECKITEMSPACE, TRAINERBATTLE, GIVEMON, GIVEEGG, GIVEMON_MOVES = 0x44, 0x46, 0x5C, 0x79, 0x7A, 0xEF
LOCK, FACEPLAYER = 0x6A, 0x5A
STOPS = {0x02, 0x03, 0x05, 0x08, 0x0C, 0x0D, 0x5E, 0x5F}
VAR_8000, VAR_8001, VAR_8004, VAR_8005, VAR_RESULT = 0x8000, 0x8001, 0x8004, 0x8005, 0x800D


def build_sizes():
    out = {}
    for ops, spec in ARG_SPECS:
        for o in ops.split():
            lo, hi = (int(x, 16) for x in o.split("-")) if "-" in o else (int(o, 16),) * 2
            for k in range(lo, hi + 1):
                out[k] = spec
    return out


ARGS = build_sizes()


class Rom:
    def __init__(self, data):
        self.d = data

    def u8(self, a): return self.d[a - BASE]
    def u16(self, a): return struct.unpack_from("<H", self.d, a - BASE)[0]
    def u32(self, a): return struct.unpack_from("<I", self.d, a - BASE)[0]
    def isrom(self, p): return BASE <= p <= BASE + len(self.d) - 4
    def raw(self, a, n): return self.d[a - BASE:a - BASE + n]


def fail(msg):
    raise RuntimeError(msg)


def find_map_groups(r):
    """(gMapGroups, group count): the longest run of pointers to lists of map headers."""
    def header_ok(h):
        return r.isrom(h) and h % 4 == 0 and r.isrom(r.u32(h)) and r.isrom(r.u32(h + 4)) and r.u8(r.u32(h + 4)) < 64
    words = memoryview(r.d)[:len(r.d) // 4 * 4].cast("I")
    best = None
    for i, w in enumerate(words):
        if not (BASE <= w < BASE + len(r.d) - 4) or w % 4:
            continue
        g, n = BASE + 4 * i, 0
        while n < 64:
            lst = r.u32(g + 4 * n)
            if not r.isrom(lst) or lst % 4 or not header_ok(r.u32(lst)):
                break
            n += 1
        if n >= 20 and (best is None or n > best[1]):
            best = (g, n)
    if best is None:
        fail("no gMapGroups in the ROM")
    return best


def maps(r, groups, count):
    """(group, num, header) of every map. A group's list ends where the next list in ROM order starts (the lists
    aren't in group order), each header counted once."""
    out, seen = [], set()
    starts = sorted({r.u32(groups + 4 * gi) for gi in range(count)} | {groups})
    for gi in range(count):
        lst = r.u32(groups + 4 * gi)
        end = next((s for s in starts if s > lst), None)
        for mi in range(256):
            p = lst + 4 * mi
            if end is not None and p >= end:
                break
            h = r.u32(p)
            if not r.isrom(h) or h % 4:
                break
            if r.isrom(r.u32(h)) and r.isrom(r.u32(h + 4)) and h not in seen:
                seen.add(h)
                out.append((gi, mi, h))
    return out


def find_items(r):
    """(gItems, item count, pocket by item): the longest run of 32-byte records from a "????????" item 0 (its
    name at +6, a description pointer at +0x1C, field-use functions at +0x14 / +0x18)."""
    def rec_ok(e):
        name = r.raw(e + 6, 14)
        if 0xFF not in name:
            return False
        desc, f1, f2 = r.u32(e + 0x1C), r.u32(e + 0x14), r.u32(e + 0x18)
        return r.isrom(desc) and (f1 == 0 or r.isrom(f1)) and (f2 == 0 or r.isrom(f2)) and r.u8(e + 3) >> 3 < 16
    best = None
    for m in re.finditer(re.escape(b"\xac" * 8 + b"\xff"), r.d):
        e = BASE + m.start() - 6
        if e % 4:
            continue
        n = 0
        while rec_ok(e + 32 * n):
            n += 1
        if n >= 100 and (best is None or n > best[1]):
            best = (e, n)
    if best is None:
        fail("no gItems in the ROM")
    e, n = best
    return e, n, [r.u8(e + 32 * i + 3) >> 3 for i in range(n)]


def find_std(r):
    """({obtain-item std ids}, {find-item std ids}): gStdScripts is the [start, end) pair its handlers' literal pools hold."""
    words = memoryview(r.d)[:len(r.d) // 4 * 4].cast("I")
    pairs = collections.Counter()
    for i in range(len(words) - 1):
        s, e = words[i], words[i + 1]
        if BASE <= s < e <= s + 4 * 64 and (e - s) % 4 == 0 and r.isrom(e):
            if all(r.isrom(r.u32(p)) for p in range(s, e, 4)):
                pairs[s, e] += 1
    obtain = find = None
    for (s, e), hits in pairs.most_common():
        if hits < 2:
            break
        entries = [r.u32(p) for p in range(s, e, 4)]
        ob = [k for k, a in enumerate(entries) if r.raw(a, 5) == bytes([ADDITEM]) + struct.pack("<HH", VAR_8000, VAR_8001)]
        # Std_FindItem: lock; faceplayer; ... (two other entries jump into its middle)
        fi = [k for k, a in enumerate(entries)
              if r.raw(a, 2) == bytes([LOCK, FACEPLAYER]) and bytes([CHECKITEMSPACE]) + struct.pack("<HH", VAR_8000, VAR_8001) in r.raw(a, 24)
              and bytes([0x19]) + struct.pack("<HH", VAR_8004, VAR_8000) in r.raw(a, 24)]
        if len(ob) == 1 and len(fi) == 1:
            # Every entry that runs into either one counts as it (Monomyth's 13 and 14 enter Std_FindItem past its
            # lock / faceplayer).
            core = {"obtain": entries[ob[0]], "find": [a for a, op, _ in decode(r, entries[fi[0]]) if op == CHECKITEMSPACE][0]}
            reach = [{a for a, _, _ in decode(r, x)} for x in entries]
            obtain = {k for k in range(len(entries)) if core["obtain"] in reach[k]}
            find = {k for k in range(len(entries)) if core["find"] in reach[k]}
            print("gStdScripts at %#x (%d entries): obtain-item %s, find-item %s" % (s, len(entries), sorted(obtain),
                  sorted(find)), file=sys.stderr)
            break
    if obtain is None:
        fail("no gStdScripts with an obtain-item and a find-item entry")
    return obtain, find


def thumb_ldr_lit(r, pc):
    """The word an `ldr rX, [pc, #imm]` at pc loads."""
    return r.u32(((pc + 4) & ~3) + 4 * (r.u16(pc) & 0xFF))


# GetInteractedBackgroundEventScript's switch: ldrb r0, [r1, #5]; cmp r0, #N; bhi; lsls r0, r0, #2; ldr r1, =table;
# adds r0, r0, r1; ldr r0, [r0]; mov pc, r0.
BG_SWITCH = re.compile(rb"\x48\x79(.)\x28.\xd8\x80\x00.\x49\x40\x18\x00\x68\x87\x46", re.S)
# Its hidden-item case: ldr r0, =VAR_0x8004; lsrs r1, r2, #SHIFT; movs r3, #IMM; lsls r3, r3, #SH; adds r1, r1, r3;
# strh r1, [r0]; ldr r1, =VAR_0x8005; strh r2, [r1] (r2: the bg event's word at +8).
HIDDEN_CASE = re.compile(rb".\x48(..)(.)\x23(..)\xc9\x18\x01\x80.\x49\x0a\x80", re.S)


def find_hidden(r):
    """(hidden kinds, shift, base, script): the bg kinds whose switch case is the hidden-item one, its flag rule
    flag = ((word >> shift) + base) & 0xFFFF, and the script it returns while the flag is clear."""
    found = []
    for m in BG_SWITCH.finditer(r.d):
        at = BASE + m.start()
        top = m.group(1)[0]
        table = thumb_ldr_lit(r, at + 8)
        if not r.isrom(table):
            continue
        cases = [r.u32(table + 4 * k) for k in range(top + 1)]
        if not all(r.isrom(c) and c & 1 == 0 for c in cases):
            continue
        for c in set(cases):
            h = HIDDEN_CASE.match(r.d, c - BASE)
            if not h:
                continue
            lsrs, imm, lsls = struct.unpack("<H", h.group(1))[0], h.group(2)[0], struct.unpack("<H", h.group(3))[0]
            if lsrs & 0xF83F != 0x0811 or lsls & 0xF83F != 0x001B:  # lsrs r1, r2, #n / lsls r3, r3, #n
                continue
            shift, base = (lsrs >> 6) & 0x1F, imm << ((lsls >> 6) & 0x1F)
            # FlagGet inlined, then `cmp r0, #1; beq <return NULL>; ldr r0, =script`.
            tail = re.compile(rb"\x01\x28.\xd0.\x48", re.S).search(r.d, c - BASE, c - BASE + 0x80)
            if not tail:
                continue
            script = thumb_ldr_lit(r, BASE + tail.start() + 4)
            kinds = [k for k, x in enumerate(cases) if x == c]
            found.append((tuple(kinds), shift, base, script, at))
    if len(found) != 1:
        fail("GetInteractedBackgroundEventScript's hidden-item case: %d matches" % len(found))
    kinds, shift, base, script, at = found[0]
    print("bg event switch at %#x: kinds %s are hidden items, flag = ((word >> %d) + %#x) & 0xFFFF, script %#x"
          % (at, list(kinds), shift, base, script), file=sys.stderr)
    return kinds, shift, base, script


# A callnative that copies the object the player talked to's template field into VAR_RESULT:
# ldr r3, =gSpecialVar_Result; ldr r0, =gMapHeader; ldr r2, [r0, #4]; ldr r0, =gSpecialVar_LastTalked; ldrh r1, [r0];
# ldr r2, [r2, #4]; lsls r0, r1, #1; adds r0, r0, r1; lsls r0, r0, #3; adds r0, r0, r2; subs r0, #0x18;
# ldrh r0, [r0, #off]; strh r0, [r3]; bx lr.
BALL_NATIVE = re.compile(rb".\x4b.\x48\x42\x68.\x48\x01\x88\x52\x68\x48\x00\x40\x18\xc0\x00\x80\x18\x18\x38(..)\x18\x80\x70\x47",
                         re.S)


def ball_field(r, native):
    """The object template field a ball-native reads, else None."""
    if not r.isrom(native) or not native & 1:
        return None
    m = BALL_NATIVE.match(r.d, (native & ~1) - BASE)
    if not m:
        return None
    ins = struct.unpack("<H", m.group(1))[0]
    if ins & 0xF83F != 0x8800:  # ldrh r0, [r0, #off]
        return None
    return 2 * ((ins >> 6) & 0x1F)


unknown_ops = collections.Counter()


def decode(r, start):
    """[(addr, op, raw)] of every command reachable from start, each once, by address."""
    out, todo, seen = [], [start], set()
    while todo:
        a = todo.pop()
        while r.isrom(a) and a not in seen:
            seen.add(a)
            op = r.u8(a)
            if op == TRAINERBATTLE:
                spec = TB_TYPES.get(r.u8(a + 1), "HHWW")
                if spec is None:
                    break  # type 18: its continuation is in code
                n = 2 + sum(ARG_SIZE[c] for c in spec)
                out.append((a, op, r.raw(a, n)))
                k = a + 2
                for c in spec:
                    if c == "S" and r.isrom(r.u32(k)):
                        todo.append(r.u32(k))
                    k += ARG_SIZE[c]
                a += n
                continue
            spec = ARGS.get(op)
            if spec is None:
                unknown_ops[op] += 1
                break
            n = 1 + sum(ARG_SIZE[c] for c in spec)
            raw = r.raw(a, n)
            out.append((a, op, raw))
            if op in (CALL, GOTO):
                todo.append(struct.unpack_from("<I", raw, 1)[0])
            elif op in (GOTO_IF, CALL_IF, BRANCH_E8):
                todo.append(struct.unpack_from("<I", raw, 2)[0])
            if op in STOPS:
                break
            a += n
    return sorted(out)


BALL_HEAD_OPS = {CALLNATIVE, SETORCOPYVAR, LOCK, FACEPLAYER, CALL, GOTO}


def ball_head(r, start):
    """The commands an item ball runs before its find, straight from start (following call and goto), else []."""
    out, a = [], start
    while r.isrom(a) and len(out) < 8:
        op = r.u8(a)
        spec = ARGS.get(op)
        if spec is None:
            return []
        n = 1 + sum(ARG_SIZE[c] for c in spec)
        raw = r.raw(a, n)
        out.append((a, op, raw))
        if op == CALLSTD:
            return out
        if op not in BALL_HEAD_OPS:
            return []
        a = struct.unpack_from("<I", raw, 1)[0] if op in (CALL, GOTO) else a + n
    return []


def var_pair(cmds, i):
    """(item, qty) when cmds[i-2:i] are setorcopyvar VAR_0x8000 / VAR_0x8001 (finditem's and giveitem's preamble)."""
    if i < 2 or cmds[i - 2][1] != SETORCOPYVAR or cmds[i - 1][1] != SETORCOPYVAR:
        return None
    a, b = struct.unpack_from("<HH", cmds[i - 2][2], 1), struct.unpack_from("<HH", cmds[i - 1][2], 1)
    if a[0] != VAR_8000 or b[0] != VAR_8001:
        return None
    return a[1], b[1]


def flag_near(cmds, i):
    """The flag a gift at cmds[i] is marked with: the next setflag, else a checkflag before it."""
    for _, op, raw in cmds[i + 1:i + 12]:
        if op == SETFLAG:
            return struct.unpack_from("<H", raw, 1)[0]
        if op in (END, RETURN):
            break
    for _, op, raw in reversed(cmds[max(0, i - 12):i]):
        if op == CHECKFLAG:
            return struct.unpack_from("<H", raw, 1)[0]
    return 0


def map_scripts(r, h):
    """The scripts a map header's map-script list runs (types 2 and 4 are tables of {var, value, script})."""
    out, a = [], r.u32(h + 8)
    for _ in range(32 if r.isrom(a) else 0):
        t = r.u8(a)
        if t == 0:
            break
        p = r.u32(a + 1)
        if r.isrom(p):
            if t in (2, 4):
                for k in range(64):
                    if r.u16(p + 8 * k) == 0:
                        break
                    s = r.u32(p + 8 * k + 4)
                    if r.isrom(s):
                        out.append(s)
            else:
                out.append(p)
        a += 5
    return out


def generate(r):
    groups, count = find_map_groups(r)
    all_maps = maps(r, groups, count)
    print("gMapGroups at %#x, %d groups, %d maps" % (groups, count, len(all_maps)), file=sys.stderr)
    items_at, n_items, pockets = find_items(r)
    key_pocket = max(pockets)
    print("gItems at %#x, %d items, key pocket %d (%d key items)" % (items_at, n_items, key_pocket,
                                                                    pockets.count(key_pocket)), file=sys.stderr)
    std_obtain, std_find = find_std(r)
    hidden_kinds, h_shift, h_base, h_script = find_hidden(r)
    h_cmds = decode(r, h_script)
    h_qty = [struct.unpack_from("<H", raw, 3)[0] for _, op, raw in h_cmds
             if op == ADDITEM and struct.unpack_from("<H", raw, 1)[0] == VAR_8005]
    if len(set(h_qty)) != 1 or h_qty[0] >= 0x4000:
        fail("hidden-item script %#x: additem VAR_0x8005 quantities %s" % (h_script, h_qty))
    h_qty = h_qty[0]
    stats = collections.Counter()

    # Pass 1: each object's script, its item ball if it is one.
    objects = []  # (sec, object, cmds)
    for gi, mi, h in all_maps:
        ev = r.u32(h + 4)
        n_obj, objs = r.u8(ev), r.u32(ev + 4)
        for k in range(n_obj if r.isrom(objs) else 0):
            o = objs + 0x18 * k
            s = r.u32(o + 0x10)
            if r.isrom(s):
                objects.append((r.u8(h + 0x14), o, decode(r, s)))
    rows, balls = set(), set()
    natives = {}
    for sec, o, _ in objects:
        cmds = ball_head(r, r.u32(o + 0x10))
        for j, (_, op, raw) in enumerate(cmds):
            pair = var_pair(cmds, j) if op == CALLSTD and raw[1] in std_find else None
            if not pair:
                continue
            item, qty = pair
            if item == VAR_RESULT:  # the shared script: the native puts the ball's own field in VAR_RESULT
                fields = [natives.setdefault(n, ball_field(r, n)) for n in
                          (struct.unpack_from("<I", c[2], 1)[0] for c in cmds[:j] if c[1] == CALLNATIVE)]
                fields = [f for f in fields if f is not None]
                if len(fields) != 1:
                    continue
                item = r.u16(o + fields[0])
                stats["ball from its field"] += 1
            else:
                stats["ball in its script"] += 1
            if 0 < item < n_items and 0 < qty < 0x4000:
                rows.add((sec, "ITEM", item, r.u16(o + 0x14), qty, 0, ""))
                balls.add(o)
    # Item balls whose script hands out a var's item (a random one from the area's pool): no fixed item to show.
    stats["objects giving a var's item"] = sum(1 for _, o, cmds in objects if o not in balls and any(
        op == ADDITEM and struct.unpack_from("<H", raw, 1)[0] >= 0x4000 for _, op, raw in cmds))

    # Pass 2: every script's gifts; hidden items from the bg events.
    scripts = [(sec, r.u32(o + 0x10), cmds, o in balls) for sec, o, cmds in objects]
    for gi, mi, h in all_maps:
        sec, ev = r.u8(h + 0x14), r.u32(h + 4)
        n_coord, n_bg = r.u8(ev + 2), r.u8(ev + 3)
        coords, bgs = r.u32(ev + 12), r.u32(ev + 16)
        for k in range(n_coord if r.isrom(coords) else 0):
            s = r.u32(coords + 0x10 * k + 0xC)
            if r.isrom(s):
                scripts.append((sec, s, decode(r, s), False))
        for k in range(n_bg if r.isrom(bgs) else 0):
            b = bgs + 0xC * k
            kind, word = r.u8(b + 5), r.u32(b + 8)
            if kind in hidden_kinds:
                item, flag = word & 0xFFFF, ((word >> h_shift) + h_base) & 0xFFFF
                if 0 < item < n_items:
                    rows.add((sec, "HIDDEN", item, flag, h_qty, 0, ""))
                    stats["hidden"] += 1
            elif r.isrom(word):
                scripts.append((sec, word, decode(r, word), False))
        for s in map_scripts(r, h):
            scripts.append((sec, s, decode(r, s), False))
    uses = collections.Counter(start for _, start, _, _ in scripts)
    for sec, start, cmds, ball in scripts:
        before = set(rows)
        gives = std_obtain | std_find if uses[start] == 1 and not ball else std_obtain
        for i, (_, op, raw) in enumerate(cmds):
            pair = var_pair(cmds, i) if op == CALLSTD and raw[1] in gives else None
            if op == ADDITEM:
                pair = struct.unpack_from("<HH", raw, 1)
            if pair and 0 < pair[0] < n_items and 0 < pair[1] < 0x4000:
                kind = "ITEM" if ball else "KEY" if pockets[pair[0]] == key_pocket else "GIFT"
                rows.add((sec, kind, pair[0], flag_near(cmds, i), pair[1], 0, ""))
            elif op in (GIVEMON, GIVEMON_MOVES, GIVEEGG):
                species = struct.unpack_from("<H", raw, 1)[0]
                if 0 < species < MAX_SPECIES:
                    rows.add((sec, "EGG" if op == GIVEEGG else "MON", species, flag_near(cmds, i), 1, 0, ""))
        new = rows - before
        if len({(x[1], x[2]) for x in new}) > MAX_GIFTS_PER_SCRIPT:
            rows.difference_update(new)
            stats["scripts dropped as shops / menus"] += 1
    if unknown_ops:
        print("unknown script commands (paths stopped there): %s" % dict(unknown_ops.most_common(8)), file=sys.stderr)
    print("found: %s" % dict(stats), file=sys.stderr)
    return rows


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) < 1:
        sys.exit(__doc__)
    data = open(args[0], "rb").read()
    got = hashlib.sha1(data).hexdigest()
    if got != SHA1:
        sys.exit("%s: SHA-1 %s, not Monomyth v1.2's %s" % (args[0], got, SHA1))
    rows = generate(Rom(data))
    lines = sorted("%d|%s|%d|%d|%d|%d|%s" % x for x in rows)
    kinds = collections.Counter(l.split("|")[1] for l in lines)
    print("%d lines: %s" % (len(lines), dict(sorted(kinds.items()))), file=sys.stderr)
    if "--rows" in sys.argv:
        print("\n".join(lines))
        return
    out = sys.argv[sys.argv.index("--out") + 1] if "--out" in sys.argv else OUT
    text = ["package com.pokedaisy.app.companion.data", "",
            "// Generated by scripts/gen_guide_areas_monomyth.py from the Monomyth v1.2 ROM; don't edit by hand.",
            "// %d things in %d areas. Line format: mapsec|kind|id|flag|qty|wants|where (see GuideAreas.kt)."
            % (len(lines), len({l.split('|')[0] for l in lines})),
            "internal val GUIDE_AREAS_%s_RAW: List<String> = listOf(" % NAME]
    for k in range(0, len(lines), 800):
        text += ['    """'] + lines[k:k + 800] + ['""",']
    text.append(")")
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(text) + "\n")
    print("wrote %s" % os.path.normpath(out), file=sys.stderr)


main()
