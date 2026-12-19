"""What the kit scripts read out of a GBA ROM (kit_check.py, kit_draft.py, kit_update.py): its words, the RAM globals its
code loads (EngineSitesGen.kt's fingerprints, the search the app itself runs) and the app's check of a kit's battle
cursors (KitBattle.kt's KitProof). Addresses only, nothing of the game's."""
import array
import collections
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SITES = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/EngineSitesGen.kt")
BEFORE, AFTER, MIN_VOTES, MIN_SHARE, MULT = 5, 6, 2, 0.8, 1000003   # EngineSites.kt's


def words(data):
    """The ROM's aligned 32-bit words."""
    w = array.array("I")
    w.frombytes(data[:len(data) & ~3])
    if sys.byteorder != "little":
        w.byteswap()
    return w


def halves(data):
    h = array.array("H")
    h.frombytes(data[:len(data) & ~1])
    if sys.byteorder != "little":
        h.byteswap()
    return h


def is_ram(v):
    return 0x02000000 <= v < 0x02040000 or 0x03000000 <= v < 0x03008000


def site_table():
    """fingerprint -> the global (a NativeConfig field) loaded there."""
    out = {}
    with open(SITES, encoding="utf8") as f:
        text = f.read()
    for m in re.finditer(r'"(\w+)" to listOf\((.*?)\n    \)', text, re.S):
        for piece in re.findall(r'"([0-9a-f]+)"', m.group(2)):
            for k in range(0, len(piece), 8):
                out[int(piece[k:k + 8], 16)] = m.group(1)
    return out


def find_globals(data):
    """field -> (address, votes, all votes), as EngineSites.find has it."""
    h, w, tab = halves(data), words(data), site_table()
    nh, nw = len(h), len(w)
    votes = collections.defaultdict(collections.Counter)
    for i, insn in enumerate(h):
        if insn & 0xF800 != 0x4800 or i < BEFORE or i + AFTER >= nh:
            continue
        p = (((i * 2 + 4) & ~3) + (insn & 0xFF) * 4) >> 2
        if p >= nw or not is_ram(w[p]):
            continue
        x = 0
        for k in range(-BEFORE, AFTER + 1):
            c = h[i + k]
            top = c & 0xF800
            c = c & 0xFF00 if top == 0x4800 else top if top in (0xF000, 0xF800) else c
            x = (x * MULT + c + k + 17) & 0xFFFFFFFF
        f = tab.get(x)
        if f:
            votes[f][w[p]] += 1
    out = {}
    for f, c in votes.items():
        top, n = c.most_common(1)[0]
        total = sum(c.values())
        if n >= MIN_VOTES and n >= MIN_SHARE * total:
            out[f] = (top, n, total)
    return out


def cursors_proven(found, action, move):
    """The app's rule for a kit's battle cursors (KitProof.cursors): the ROM's code has both where the config says.
    `found`: find_globals' answer."""
    return bool(action and move) and found.get("actionCursor", (0,))[0] == action and found.get("moveCursor", (0,))[0] == move
