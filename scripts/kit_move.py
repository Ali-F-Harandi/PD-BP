"""Follows addresses from one build of a GBA game into another (kit_update.py): where the old ROM's code loads an address
from a literal pool, the same code in the new ROM loads where it went. Four ways, best first:

  code     places that load it (a `ldr rN, [pc, #imm]` and the instructions around it, with what a rebuild moves blanked)
           are looked up in the new ROM, and their pool words vote;
  routine  a function nothing loads: its own instructions, call targets and pool offsets blanked, found once in the new ROM;
  bytes    a table nothing loads: its first bytes, found once in the new ROM;
  between  neither: the nearest addresses the code does load, on both sides of it, all moved by the same amount.

Nothing found, or places that disagree: None, with why. An answer is a claim to check in the game, never proof."""
import bisect
import collections
import struct

import kit_rom

BEFORE, AFTER = 5, 6
MASK = (1 << 64) - 1
MULT = 0x9E3779B97F4A7C15
MIN_SHARE = 0.8
INSIDE = 0x30
NEAR, NEAR_BYTES = 2, 0x40000   # how many known addresses on each side must agree, and how near they must be
ROM = 0x08000000


def is_rom(v):
    return 0x08000000 <= v < 0x0A000000


def blank(c):
    """An instruction without what a rebuild moves: a pool load's offset, a call's target."""
    top = c & 0xF800
    return c & 0xFF00 if top == 0x4800 else top if top in (0xF000, 0xF800) else c


class Build:
    def __init__(self, data):
        self.data = data
        self.h = kit_rom.halves(data)
        self.w = kit_rom.words(data)
        self._sites = self._ram = None

    @property
    def ram(self):
        """The RAM addresses its code loads."""
        if self._ram is None:
            h, w = self.h, self.w
            self._ram = {w[p] for i, c in enumerate(h) if c & 0xF800 == 0x4800
                         for p in [(((i * 2 + 4) & ~3) + (c & 0xFF) * 4) >> 2] if p < len(w) and kit_rom.is_ram(w[p])}
        return self._ram

    @property
    def sites(self):
        """fingerprint -> the one address loaded there (None where two places with the same code load different ones)."""
        if self._sites is None:
            h, w, nw, out = self.h, self.w, len(self.w), {}
            b = [blank(c) for c in h]
            for k, v in enumerate(w):   # the pools' own addresses, right after a short routine's code
                if v >> 25 == 4 or kit_rom.is_ram(v):
                    b[2 * k] = b[2 * k + 1] = 0xFFFF
            for i in range(BEFORE, len(h) - AFTER):
                if b[i] & 0xF800 != 0x4800 and h[i] & 0xF800 != 0x4800:
                    continue
                p = (((i * 2 + 4) & ~3) + (h[i] & 0xFF) * 4) >> 2
                if p >= nw:
                    continue
                v = w[p]
                if not (kit_rom.is_ram(v) or is_rom(v)):
                    continue
                x = 0
                for c in b[i - BEFORE:i + AFTER + 1]:
                    x = ((x ^ c) * MULT + 1) & MASK
                out[x] = v if out.get(x, v) == v else None
            self._sites = out
        return self._sites

    def blanked(self, i, n):
        """The [n] halfwords from [i] as a routine is compared: [blank], and the addresses in its pools and jump tables."""
        out = [blank(c) for c in self.h[i:i + n]]
        for k in range(i + (i & 1), i + n - 1, 2):
            v = self.w[k >> 1] if k + 1 < len(self.h) and k >> 1 < len(self.w) else 0
            if is_rom(v) or kit_rom.is_ram(v):
                out[k - i] = out[k - i + 1] = -1
        return out

    def at(self, v, n):
        o = v - ROM
        return self.data[o:o + n] if 0 <= o and o + n <= len(self.data) else b""


class Mover:
    def __init__(self, old, new):
        self.old, self.new = Build(old), Build(new)
        self.votes = collections.defaultdict(collections.Counter)
        there = self.new.sites
        for x, v in self.old.sites.items():
            n = there.get(x)
            if v is not None and n is not None:
                self.votes[v][n] += 1
        self._code = None
        self.known = sorted(v for v, c in self.votes.items() if c.most_common(1)[0][1] >= MIN_SHARE * sum(c.values()))

    def code_moved_by(self, v):
        """How far the code round [v] went: what most of the nearest known routines (6 each side) say, or None."""
        if self._code is None:
            self._code = [k for k in self.known if k & 1 and is_rom(k)]
        i = bisect.bisect_left(self._code, v)
        near = [k for k in self._code[max(0, i - 6):i + 6] if abs(k - v) <= NEAR_BYTES]
        c = collections.Counter(self.votes[k].most_common(1)[0][0] - k for k in near)
        by, n = c.most_common(1)[0] if c else (0, 0)
        return by if n >= 3 and 2 * n > len(near) else None

    def moved_by(self, v):
        """How far the nearest known addresses went: the NEAR on each side of [v], or NEAR in its first INSIDE bytes (a
        table whose records' fields the code loads by themselves), when they all agree; else None."""
        i = bisect.bisect_left(self.known, v)
        inside = {self.votes[k].most_common(1)[0][0] - k for k in self.known[i:i + 8] if k - v <= INSIDE}
        if len(inside) == 1 and len([k for k in self.known[i:i + 8] if k - v <= INSIDE]) >= NEAR:
            return inside.pop()
        near = [k for k in self.known[max(0, i - NEAR):i + NEAR] if k >> 24 == v >> 24 and abs(k - v) <= NEAR_BYTES]
        if len([k for k in near if k <= v]) < NEAR or len([k for k in near if k >= v]) < NEAR:
            return None
        by = {self.votes[k].most_common(1)[0][0] - k for k in near}
        return by.pop() if len(by) == 1 else None

    def move(self, v, code=False):
        """(address in the new build | None, how). `code`: it's a function's (its body may be looked for)."""
        c = self.votes.get(v) or (self.votes.get(v ^ 1) if code else None)
        odd = 0 if v in self.votes else 1
        # Routines that are nearly copies of one another (the bag's, the menus' tasks) can trade a lone vote: the shift
        # of the code round it, with the same instructions there, says more.
        if code and (not c or sum(c.values()) < 2):
            by = self.code_moved_by(v)
            if by is not None and self.same_start(v, v + by, 12):
                return v + by, "the code round it moved alike"
        if c:
            top, n = c.most_common(1)[0]
            total = sum(c.values())
            if n >= MIN_SHARE * total:
                return top ^ (odd if code else 0), f"{n} of {total} places in the code"
            return None, f"its places in the code disagree ({', '.join(hex(a) for a, _ in c.most_common(3))})"
        if kit_rom.is_ram(v):
            by = self.moved_by(v)
            return (None, "nothing loads it in both builds") if by is None else (v + by, "its neighbours moved alike")
        b = self.old.at(v & ~1 if code else v, 32)
        if len(b) == 32 and len(set(b)) >= 6 and b == self.new.at(v & ~1 if code else v, 32):
            return v, "unchanged where it was"
        at, how = self.routine(v) if code else self.same_bytes(v)
        by = None if at is not None else self.moved_by(v)
        if by == 0:   # the bytes there aren't the same: its neighbours are numbers both games load, not addresses
            by = None
        if by is None or code and not self.same_start(v, v + by):
            return at, how
        return v + by, "its neighbours moved alike"

    def same_start(self, v, n, count=6):
        """Whether a routine starts alike in both builds ([count] instructions, blanked)."""
        a, b = (((x & ~1) - ROM) >> 1 for x in (v, n))
        one, two = self.old.blanked(a, count), self.new.blanked(b, count)
        return len(one) == count and one == two

    def routine(self, v):
        at = ((v & ~1) - ROM) >> 1
        end = at
        h = self.old.h
        while end < len(h) and end - at < 48:   # to its return, at most 48 instructions
            end += 1
            if h[end - 1] & 0xFF87 == 0x4700 or h[end - 1] & 0xFF00 == 0xBD00:
                break
        want = self.old.blanked(at, end - at)
        if len(want) < 6:
            return self.short_routine(v, at, end - at)
        # The longest run with nothing blanked anchors the search; every instruction is then compared.
        best, start = (0, 0), None
        for k, c in enumerate(want + [-1]):
            whole = c >= 0 and c & 0xF800 not in (0x4800, 0xF000, 0xF800)
            if whole and start is None:
                start = k
            elif not whole and start is not None:
                best, start = max(best, (k - start, -start)), None
        run, skip = best[0], -best[1]
        if run < 3:
            return None, "nothing in the routine to look for"
        needle = self.old.data[(at + skip) * 2:(at + skip + run) * 2]
        hits, pos = [], self.new.data.find(needle)
        while pos >= 0 and len(hits) < 2:
            if pos % 2 == 0:
                s = pos // 2 - skip
                if s >= 0 and self.new.blanked(s, len(want)) == want:
                    hits.append(s)
            pos = self.new.data.find(needle, pos + 1)
        if len(hits) == 1 and self.alike(self.old, needle, skip, want, at) != 1:
            return None, "the old ROM has another routine just like it"
        if len(hits) != 1:
            return None, "its code isn't in the new ROM as it was" if not hits else "its code is in the new ROM more than once"
        return ROM + hits[0] * 2 | (v & 1), f"the same {len(want)} instructions"

    def short_routine(self, v, at, n):
        """A routine of a few instructions (a byte set, cleared or asked for), by the ones beside it: each stretch of code
        around it that both ROMs hold once; every one found must say the same."""
        found = set()
        for before, after in ((12, 0), (6, 6), (0, 12)):
            want = self.old.blanked(at - before, before + n + after)
            runs, k = [], 0
            while k < len(want):
                e = k
                while e < len(want) and want[e] >= 0 and want[e] & 0xF800 not in (0x4800, 0xF000, 0xF800):
                    e += 1
                if e > k:
                    runs.append((e - k, k))
                k = max(e, k + 1)
            if not runs or sum(c >= 0 for c in want) < 10:
                continue
            size, skip = max(runs)
            needle = struct.pack(f"<{size}H", *want[skip:skip + size])
            if self.alike(self.old, needle, skip, want, at) != 1:
                continue
            hits, pos = [], self.new.data.find(needle)
            while pos >= 0 and len(hits) < 2:
                s = pos // 2 - skip
                if pos % 2 == 0 and s >= 0 and self.new.blanked(s, len(want)) == want:
                    hits.append(s + before)
                pos = self.new.data.find(needle, pos + 1)
            if len(hits) == 1:
                found.add(hits[0])
        if len(found) != 1:
            return None, "a routine too short to look for"
        return ROM + 2 * found.pop() + (v & 1), "the short routines beside it"

    @staticmethod
    def alike(build, needle, skip, want, at):
        """How many routines of [build] read like the one at [at] (2 = more than one)."""
        n, pos = 0, build.data.find(needle)
        while pos >= 0 and n < 2:
            s = pos // 2 - skip
            n += pos % 2 == 0 and s >= 0 and build.blanked(s, len(want)) == want
            pos = build.data.find(needle, pos + 1)
        return n

    def same_bytes(self, v):
        b = self.old.at(v, 32)
        if len(b) < 32 or len(set(b)) < 6:
            return None, "nothing loads it, and its first bytes say too little"
        first = self.new.data.find(b)
        if first < 0 or self.new.data.find(b, first + 1) >= 0 or self.old.data.count(b) != 1:
            return None, "nothing loads it, and its first bytes aren't in the new ROM once"
        return ROM + first, "the same first 32 bytes"
