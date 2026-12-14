#!/usr/bin/env python3
"""Checks a game kit on a computer before you share it (docs/game-kits/README.md; the app's own rules are
docs/plans/game-kits.md's).

    python3 scripts/kit_check.py <kit folder or .pdkit> [--rom <the game's ROM>]
    python3 scripts/kit_check.py --hash <ROM>           # what to put in [game] sha1 / crc32 / size / code
    python3 scripts/kit_check.py --place <ROM> 0x08...  # a [features] place: its { at, crc32 }
    python3 scripts/kit_check.py --crcs <ROM> 0x08... 0x08...  # a [config.fieldItems] table's codeCrcs, in that order

It reads the kit the way the app does: the same TOML (gen_gamedata.py's reader), every [config] field against
gamedata/schema/, the names a field may give against the values the app has (KitConfigsGen.kt), the number ranges, the
[wide] addresses against pk_wide.h, the pictures' names, sizes and PNG headers, and that nothing in it is a game's data.
With --rom it also checks the kit names that ROM. Exit 0 when the app would take it; else it says why, line by line.
This is a helper: the app checks again, and its word is the one that counts.
"""
import argparse
import hashlib
import io
import os
import re
import struct
import sys
import tempfile
import zipfile
import zlib

sys.path.insert(0, os.path.dirname(__file__))
import gen_gamedata as g  # noqa: E402
import gen_nds_ports as nds  # noqa: E402

ROOT = g.ROOT
KIT_GEN = os.path.join(g.DATA, "KitConfigsGen.kt")
PK_WIDE_H = os.path.join(ROOT, "shared/src/commonMain/cpp/pk_wide.h")
LIMITS = {"package": 2 * 1024 * 1024, "unpacked": 4 * 1024 * 1024, "entries": 16, "toml": 256 * 1024,
          "picture": 256 * 1024, "side": 512, "pictures": 8, "label": 64}
PICTURE = re.compile(r"[a-z0-9_-]{1,32}\.png")
ID = re.compile(r"[a-z0-9][a-z0-9._-]{2,63}")
KINDS = {"FIRERED", "EMERALD", "UNBOUND", "GAIA", "RADICAL_RED", "ODYSSEY", "HEART_AND_SOUL", "LAZARUS", "ROWE",
         "EMERALD_ROGUE", "AMETHYST", "EMERALD_SEAGLASS", "CELIA", "TMT2", "SOULGOLD", "GLAZED", "IMPERIUM", "QUETZAL",
         "ORANGE_ISLANDS", "RECHARGED_YELLOW", "MARIOMON", "SWORD_SHIELD", "GS_CHRONICLES", "ELITE_REDUX", "TEAM_ROCKET",
         "WISHES", "DREAMSTONE", "MONOMYTH", "RHYTHM", "OOPS_ALL_EEVEES", "CERULEUM", "RECORDKEEPERS", "GEN3_EVOLVED",
         "HNS_LEGENDS"}
OFFICIAL = [False]   # --official: one of PokeDaisy's own kits (kits/official/), signed by scripts/sign_kit.py
BOUNDLESS_CODE = "IMWE"
BOUNDLESS_BASES = ("v1.0", "v1.0.8", "v1.0.9", "v1.0.10", "v1.1.0")   # BoundlessBlack2.BUILDS (v1.0.10 from 1.7.1-beta.4, v1.1.0 from 1.7.1-beta.5)
BOUNDLESS_FIELDS = {"arm9Crc": (0, 0xFFFFFFFF), "arm9Size": (0x80000, 0x200000), "chart": (0, 0x400000),
                    "newSpecies": (0, 0x400000), "itemIconGaps": (0, 0x400000), "itemIconGapCount": (0, 540),
                    "newMachines": (0, 0x400000), "itcmInArm9": (0, 0x400000), "ramShift": (0, 0x10000)}
# KitBoundless.OPTIONAL (from 1.7.1-beta.5): the header's ARM9 offset (one of the two the native check knows) and the added machines' records.
BOUNDLESS_OPTIONAL = {"arm9Offset": (0x1D0DA000, 0x1D176000), "machineCount": (1, 540), "machineStride": (4, 16)}
LOGO = bytes([0x24, 0xFF, 0xAE, 0x51, 0x69, 0x9A, 0xA2, 0x21])


class Problems:
    def __init__(self):
        self.list = []
        self.notes = []

    def add(self, where, what):
        self.list.append(f"{where}: {what}")

    def note(self, where, what):   # worth a look, but the app would take it
        self.notes.append(f"{where}: {what}")


# --- the ROM ---

def is_nds(data):
    return len(data) >= 0x200 and data[0xC0:0xC0 + 8] == bytes([0x24, 0xFF, 0xAE, 0x51, 0x69, 0x9A, 0xA2, 0x21])


def arm9_facts(data):
    """A DS cart's stored ARM9 (the header's offset 0x20, size 0x2C) as (size, CRC32): what a [boundless] build is told by."""
    off, size = struct.unpack_from("<I", data, 0x20)[0], struct.unpack_from("<I", data, 0x2C)[0]
    if off + size > len(data):
        return None
    return size, zlib.crc32(data[off:off + size]) & 0xFFFFFFFF, off


def rom_facts(path):
    data = open(path, "rb").read()
    if is_nds(data):
        return {"ds": True, "crc32": f"{zlib.crc32(data) & 0xFFFFFFFF:08x}", "size": len(data),
                "code": data[0xC:0x10].decode("ascii", "replace"), "revision": data[0x1E],
                "title": data[0:12].decode("ascii", "replace").rstrip("\0"), "sha1": hashlib.sha1(data).hexdigest(), "game_sha1": None,
                "arm9": arm9_facts(data)}
    masked = bytearray(data)
    masked[0xC4:0xCA] = b"\0" * min(6, max(0, len(data) - 0xC4))
    plain = hashlib.sha1(data).hexdigest()
    game = hashlib.sha1(bytes(masked)).hexdigest()
    return {
        "sha1": plain, "game_sha1": game, "crc32": f"{zlib.crc32(data) & 0xFFFFFFFF:08x}", "size": len(data),
        "code": data[0xAC:0xB0].decode("ascii", "replace") if len(data) >= 0xB0 else "?",
        "title": data[0xA0:0xAC].decode("ascii", "replace").rstrip("\0"), "revision": data[0xBC] if len(data) > 0xBC else -1,
    }


def print_hash(path):
    f = rom_facts(path)
    if f.get("ds"):
        print(f"title {f['title']!r}, code {f['code']}, revision {f['revision']} (a DS cart)")
        print("[game]")
        print(f"code = '{f['code']}'")
        print(f"revision = {f['revision']}")
        print(f"crc32 = '{f['crc32']}'")
        print(f"size = {f['size']}")
        if f["code"] == BOUNDLESS_CODE and f["arm9"]:
            print("[boundless]   # its ARM9; the table offsets are the build's own (docs/game-kits/README.md)")
            print(f"arm9Size = 0x{f['arm9'][0]:X}")
            print(f"arm9Crc = 0x{f['arm9'][1]:08X}")
            if f["arm9"][2] != BOUNDLESS_OPTIONAL["arm9Offset"][0]:
                print(f"arm9Offset = 0x{f['arm9'][2]:X}   # (from 1.7.1-beta.5)")
        return
    print(f"title {f['title']!r}, code {f['code']}, revision {f['revision']}")
    sha1s = [f["sha1"]] + ([f["game_sha1"]] if f["game_sha1"] != f["sha1"] else [])
    print("[game]")
    print(f"code = '{f['code']}'")
    print("sha1 = [" + ", ".join(f"'{s}'" for s in sha1s) + "]")
    print(f"crc32 = '{f['crc32']}'")
    print(f"size = {f['size']}")
    if len(sha1s) > 1:
        print("# Two SHA-1s: the library hashes the file, the game the ROM with bytes 0xC4-0xC9 zeroed. List both.")


# --- what the app knows ---

def allowed_names():
    """{(class, field): {names}} and {class: {base names}} from KitConfigsGen.kt; and the config keys a kit may build on."""
    text = open(KIT_GEN, encoding="utf-8").read()
    names, bases = {}, {}
    # The generated functions are named kitRef<Class><Field>; read them with their names as written.
    for m in re.finditer(r"fun (kitRef\w+|kitBase\w+)\(name: String\)[^{]*= when \(name\) \{\n(.*?)\n    else ->", text, re.S):
        vals = set(re.findall(r'^\s+"((?:[^"\\]|\\.)*)" ->', m.group(2), re.M))
        (bases if m.group(1).startswith("kitBase") else names)[m.group(1)] = vals
    native = open(g.KOTLIN_OUT, encoding="utf-8").read()
    keys = set(re.findall(r'^    "([a-z0-9_]+)" -> NATIVE_', native.split("internal fun kitBaseConfig", 1)[1], re.M))
    return names, bases, keys


def wide_fields():
    text = open(PK_WIDE_H, encoding="utf-8").read()
    body = "    PK_WIDE_VMAP" + text.split("enum {\n    PK_WIDE_VMAP", 1)[1].split("    PK_WIDE_ADDRS,", 1)[0]
    return [n.lower() for n, c in re.findall(r"^\s+PK_WIDE_([A-Z0-9_]+),(.*)$", body, re.M) if "not an address" not in c]


def number_ok(v):
    return -0x10000 <= v <= 0x0E00FFFF


def address_ok(v):
    return v == 0 or 0x02000000 <= v <= 0x0203FFFF or 0x03000000 <= v <= 0x03007FFF or 0x08000000 <= v <= 0x09FFFFFF


# --- the kit ---

def load(path, p):
    """{name: bytes} of the kit (a folder or a .pdkit)."""
    files = {}
    if os.path.isdir(path):
        for n in sorted(os.listdir(path)):
            if n.startswith(".") or n == "README.md":
                continue
            fp = os.path.join(path, n)
            if os.path.isfile(fp):
                files[n] = open(fp, "rb").read()
    else:
        raw = open(path, "rb").read()
        if len(raw) > LIMITS["package"]:
            p.add(path, "bigger than 2 MB")
        with zipfile.ZipFile(io.BytesIO(raw)) as z:
            for info in z.infolist():
                if info.is_dir() or info.filename.startswith("__MACOSX/"):
                    continue
                if "/" in info.filename or "\\" in info.filename:
                    p.add(info.filename, "a kit's files sit at its top (no folders)")
                    continue
                files[info.filename] = z.read(info)
    return files


def check_files(files, p):
    if len(files) > LIMITS["entries"]:
        p.add("kit", f"{len(files)} files ({LIMITS['entries']} at most)")
    if sum(len(b) for b in files.values()) > LIMITS["unpacked"]:
        p.add("kit", "more than 4 MB unpacked")
    pictures = 0
    for n, b in files.items():
        if n not in ("kit.toml", "manifest.toml", "signature") and not PICTURE.fullmatch(n):
            p.add(n, "a kit holds kit.toml and PNGs named a-z 0-9 _ - only")
        if b[0x04:0x0C] == LOGO or b[0xC0:0xC8] == LOGO or b[0x104:0x10A] == bytes([0xCE, 0xED, 0x66, 0x66, 0xCC, 0x0D]):
            p.add(n, "holds a game cartridge's data: a kit never can")
        if PICTURE.fullmatch(n):
            pictures += 1
            if len(b) > LIMITS["picture"]:
                p.add(n, "bigger than 256 KB")
            if b[:8] != b"\x89PNG\r\n\x1a\n" or b[12:16] != b"IHDR":
                p.add(n, "isn't a PNG")
            else:
                w, h = struct.unpack(">II", b[16:24])
                if not (1 <= w <= LIMITS["side"] and 1 <= h <= LIMITS["side"]):
                    p.add(n, f"is {w} x {h} (512 x 512 at most)")
    if pictures > LIMITS["pictures"]:
        p.add("kit", f"{pictures} pictures ({LIMITS['pictures']} at most)")
    if "kit.toml" not in files:
        p.add("kit", "has no kit.toml")


def label(p, where, v):
    if not isinstance(v, str) or not v.strip() or len(v.strip()) > LIMITS["label"]:
        p.add(where, f"1 to {LIMITS['label']} characters")


def check_toml(text, p, rom):
    if len(text) > LIMITS["toml"]:
        p.add("kit.toml", "bigger than 256 KB")
    with tempfile.NamedTemporaryFile("w", suffix=".toml", delete=False, encoding="utf-8") as tf:
        tf.write(text)
    try:
        tables = g.read_toml(tf.name)
    except g.GameDataError as e:
        p.add("kit.toml", str(e).split(": ", 1)[-1])
        return
    finally:
        os.unlink(tf.name)
    by = {t["name"]: t for t in tables}
    ent = lambda name: {k: (v, line) for k, v, _, _, line in by[name]["entries"]} if name in by else {}
    builds = sorted({m.group(1) for n in by for m in [re.fullmatch(r"build\.([a-z0-9_-]{1,32})(\..*)?", n)] if m})
    ds = ent("game").get("engine", (None,))[0] in nds.BASES
    for name in by if not ds else []:
        ok = name in ("", "kit", "game", "config", "wide", "names", "features") or name.startswith("config.") or any(
            name == f"build.{b}" or name in (f"build.{b}.wide", f"build.{b}.names", f"build.{b}.features") or name == f"build.{b}.config"
            or name.startswith(f"build.{b}.config.") for b in builds)
        if not ok:
            p.add(f"[{name}]", "a kit has no such table")
    top = ent("")
    if top.get("format", (None,))[0] != 1:
        p.add("format", "must be 1")
    for k in top:
        if k != "format":
            p.add(k, "isn't a key the kit's top has")
    kit = ent("kit")
    if not kit:
        p.add("[kit]", "missing")
    kid = kit.get("id", ("",))[0]
    if not ID.fullmatch(str(kid)):
        p.add("kit.id", "3 to 64 of a-z, 0-9, . _ -")
    if str(kid).startswith("official.") != OFFICIAL[0]:
        p.add("kit.id", "official. ids are for kits PokeDaisy signs" if not OFFICIAL[0] else "an official kit's id starts with official.")
    label(p, "kit.name", kit.get("name", (None,))[0])
    label(p, "kit.author", kit.get("author", (None,))[0])
    if not isinstance(kit.get("version", (None,))[0], int) or not 1 <= kit["version"][0] <= 1_000_000:
        p.add("kit.version", "a number from 1")
    for k in kit:
        if k not in ("id", "name", "author", "version"):
            p.add(f"kit.{k}", "isn't something [kit] has")
    if ds:
        label(p, "game.title", ent("game").get("title", (None,))[0])
        check_ds(by, ent, p, rom)
        return
    game = ent("game")
    if not game:
        p.add("[game]", "missing")
    label(p, "game.title", game.get("title", (None,))[0])
    if "version" in game:
        label(p, "game.version", game["version"][0])
    if game.get("engine", (None,))[0] not in ("firered", "emerald"):
        p.add("game.engine", "firered or emerald (GBA), or heartgold, platinum, black or black2 (DS)")
    if "revision" in game:
        p.add("game.revision", "is a DS cart's (a GBA game is named by its hashes)")
    if "kind" in game and game["kind"][0] not in KINDS:
        p.add("game.kind", f"one of {', '.join(sorted(KINDS))}")
    listed = lambda k: [game[k][0]] if isinstance(game.get(k, (None,))[0], (str, int)) else (game.get(k, ([],))[0] or [])
    sha1s = [s.lower() for s in listed("sha1")]
    crcs = [c.lower() for c in listed("crc32")]
    sizes = listed("size")
    if not sha1s and not crcs and not builds:
        p.add("game", "name the game by sha1 or crc32 (kit_check.py --hash <ROM> prints them)")
    for s in sha1s:
        if not re.fullmatch(r"[0-9a-f]{40}", s):
            p.add("game.sha1", f"{s!r} isn't 40 hex digits")
    for c in crcs:
        if not re.fullmatch(r"[0-9a-f]{8}", c):
            p.add("game.crc32", f"{c!r} isn't 8 hex digits")
    for k in game:
        if k not in ("title", "version", "engine", "kind", "code", "sha1", "crc32", "size", "revision"):
            p.add(f"game.{k}", "isn't something [game] has")
    for b in builds:
        bt = ent(f"build.{b}")
        for k in bt:
            if k not in ("title", "version", "engine", "kind", "code", "sha1", "crc32", "size"):
                p.add(f"build.{b}.{k}", "isn't something a build has")
        bl = lambda k: [bt[k][0]] if isinstance(bt.get(k, (None,))[0], str) else (bt.get(k, ([],))[0] or [])
        if not bl("sha1") and not bl("crc32"):
            p.add(f"[build.{b}]", "names its ROM by sha1 or crc32")
        sha1s += [x.lower() for x in bl("sha1")]
        crcs += [x.lower() for x in bl("crc32")]
        if f"build.{b}.config" in by and any(e[0] == "base" for e in by[f"build.{b}.config"]["entries"]):
            p.add(f"build.{b}.config.base", "a build's config builds on the kit's (no base)")
    if rom:
        f = rom_facts(rom)
        if not ({f["sha1"], f["game_sha1"]} & set(sha1s) or f["crc32"] in crcs):
            p.add("game", f"doesn't name {os.path.basename(rom)} (sha1 {f['sha1']}, crc32 {f['crc32']})")
        if sizes and f["size"] not in sizes:
            p.add("game.size", f"the ROM is {f['size']} bytes")
        if "code" in game and game["code"][0] != f["code"]:
            p.add("game.code", f"the ROM's is {f['code']}")
    def names_rom(t):   # the ROM --rom gave is the one [game] / this build names (its CRCs are checked on it alone)
        if not rom:
            return False
        f = rom_facts(rom)
        lst = lambda k: [t[k][0]] if isinstance(t.get(k, (None,))[0], str) else (t.get(k, ([],))[0] or [])
        return bool({f["sha1"], f["game_sha1"]} & {x.lower() for x in lst("sha1")} or f["crc32"] in [x.lower() for x in lst("crc32")])
    check_config(by, p, "config")
    check_field_items(by, p, rom if names_rom(game) else None, "config.fieldItems")
    for b in builds:
        if f"build.{b}.config" in by:
            check_config(by, p, f"build.{b}.config", inherit=True)
            check_field_items(by, p, rom if names_rom(ent(f"build.{b}")) else None, f"build.{b}.config.fieldItems")
    for t in ["names"] + [f"build.{b}.names" for b in builds]:
        if t in by:
            check_names(ent(t), p, t)
    for t in ["features"] + [f"build.{b}.features" for b in builds]:
        if t in by:
            check_features(ent(t), p, t, rom)
    if "wide" in by:
        fields = wide_fields()
        for k, (v, line) in ent("wide").items():
            if k == "base":
                if not re.fullmatch(r"[0-9a-f]{8}", str(v).lower()):
                    p.add(f"wide.base (line {line})", "the CRC32 of a game EXPAND knows, 8 hex digits")
            elif k not in fields:
                p.add(f"wide.{k} (line {line})", "isn't an address EXPAND has (pk_wide.h)")
            elif not isinstance(v, int) or not address_ok(v):
                p.add(f"wide.{k} (line {line})", "isn't in the GBA's RAM or ROM")
        if "base" not in ent("wide"):
            p.add("[wide]", "needs base")


def check_ds(by, ent, p, rom):
    """A DS kit: [game] (code, revision, crc32), [ds] (a gamedata/nds/ports.toml row's words), builds; nothing else."""
    game = ent("game")
    base = game["engine"][0]
    words = {w[0]: w[2] for w in nds.BASES[base][1]}
    builds = sorted({m.group(1) for n in by for m in [re.fullmatch(r"build\.([a-z0-9_-]{1,32})(\.ds|\.boundless)?", n)] if m})
    boundless = "boundless" in by or any(f"build.{b}.boundless" in by for b in builds)
    for name in by:
        if name not in ("", "kit", "game", "ds", "boundless") and not any(
                name in (f"build.{b}", f"build.{b}.ds", f"build.{b}.boundless") for b in builds):
            p.add(f"[{name}]", "a DS kit has only [kit], [game], [ds] (or [boundless]) and builds")
    if boundless and ("ds" in by or any(f"build.{b}.ds" in by for b in builds)):
        p.add("[ds]", "a Boundless Black 2 kit has [boundless], not [ds] (its cart's words are Black 2's)")
    for k in game:
        if k not in ("title", "version", "engine", "kind", "code", "revision", "sha1", "crc32", "size"):
            p.add(f"game.{k}", "isn't something [game] has")
    known = {(r["code"], r["rev"]) for r in nds.load()} | {("CPUE", 1), ("CPUF", 0), ("IPKE", 0), ("IPKD", 0), ("IPKF", 0),
        ("IPGE", 0), ("IPGD", 0), ("IPGF", 0), ("IRBO", 0), ("IRBF", 0), ("IRAO", 0), ("IRAF", 0), ("IREO", 0), ("IRDO", 0),
        ("ADAE", 5), ("APAE", 5)}
    if "kind" in game and game["kind"][0] not in nds.KINDS[base]:
        p.add("game.kind", f"a {base} cart's is {' or '.join(sorted(nds.KINDS[base]))}")

    def cart(t, where, parent=None):
        code = t.get("code", (parent or {}).get("code", (None,)))[0]
        rev = t.get("revision", (parent or {}).get("revision", (None,)))[0]
        if not isinstance(code, str) or not re.fullmatch(r"[A-Z0-9]{4}", code) or not isinstance(rev, int):
            p.add(where, "names its cart's code and revision (kit_check.py --hash <cart> prints them)")
        elif boundless:
            if base != "black2" or code != BOUNDLESS_CODE or rev != 0:
                p.add(where, f"[boundless] is for Boundless Black 2 (engine black2, code {BOUNDLESS_CODE}, revision 0)")
        elif (code, rev) in known or code == BOUNDLESS_CODE:
            p.add(where, f"PokeDaisy already reads {code} revision {rev}: a kit can't change that cart")
        crcs = [t["crc32"][0]] if isinstance(t.get("crc32", (None,))[0], str) else t.get("crc32", ([],))[0]
        if not crcs:
            p.add(where, "names its cart by crc32 (a DS cart is too big to hash with SHA-1 as it starts)")
        if rom:
            f = rom_facts(rom)
            if f.get("ds") and code == f["code"] and rev == f["revision"] and f["crc32"] not in [c.lower() for c in crcs]:
                p.add(where, f"the cart's crc32 is {f['crc32']}")

    def check_words(t, where, inherited):
        have = dict(inherited)
        for k, (v, line) in t.items():
            if k not in words:
                p.add(f"{where}.{k} (line {line})", f"isn't a word a {base} cart has (gamedata/nds/ports.toml's names)")
            elif not isinstance(v, int) or isinstance(v, bool) or (v and not 0x02000000 <= v <= 0x023FFFFF):
                p.add(f"{where}.{k} (line {line})", "isn't in the DS's main RAM")
            else:
                have[k] = v
        for k, required in words.items():
            if required and not have.get(k):
                p.add(f"[{where}]", f"needs {k}")
        return have

    def boundless_fields(t, where, parent):
        have = dict(parent)
        for k, (v, line) in t.items():
            w = f"{where}.{k} (line {line})"
            if k == "base":
                if v not in BOUNDLESS_BASES:
                    p.add(w, f"one of {', '.join(BOUNDLESS_BASES)}")
                else:
                    have["base"] = v
            elif k in BOUNDLESS_OPTIONAL:
                lo, hi = BOUNDLESS_OPTIONAL[k]
                if not isinstance(v, int) or isinstance(v, bool) or (v not in (lo, hi) if k == "arm9Offset" else not lo <= v <= hi):
                    p.add(w, f"is {lo:#x} or {hi:#x}" if k == "arm9Offset" else f"is {lo} to {hi}")
                else:
                    have[k] = v
            elif k not in BOUNDLESS_FIELDS:
                p.add(w, f"isn't something [boundless] has ({', '.join(list(BOUNDLESS_FIELDS) + list(BOUNDLESS_OPTIONAL))}, base)")
            elif not isinstance(v, int) or isinstance(v, bool) or not BOUNDLESS_FIELDS[k][0] <= v <= BOUNDLESS_FIELDS[k][1]:
                p.add(w, f"is {BOUNDLESS_FIELDS[k][0]:#x} to {BOUNDLESS_FIELDS[k][1]:#x}")
            elif k == "ramShift" and v % 4:
                p.add(w, "is a multiple of 4")
            else:
                have[k] = v
        return have

    def boundless_build(have, where, t):
        if "base" not in have:
            for k in BOUNDLESS_FIELDS:
                if k not in have:
                    p.add(f"[{where}]", f"needs {k} (or a `base` build that has it)")
        if rom and rom_facts(rom).get("ds"):
            f = rom_facts(rom)
            crcs = [t["crc32"][0]] if isinstance(t.get("crc32", (None,))[0], str) else t.get("crc32", ([],))[0]
            if f["crc32"] in [str(c).lower() for c in crcs] and f["arm9"]:
                if "arm9Size" in have and have["arm9Size"] != f["arm9"][0]:
                    p.add(f"{where}.arm9Size", f"the cart's ARM9 is 0x{f['arm9'][0]:X} bytes")
                if "arm9Crc" in have and have["arm9Crc"] != f["arm9"][1]:
                    p.add(f"{where}.arm9Crc", f"the cart's ARM9 has CRC32 0x{f['arm9'][1]:08X}")
                if have.get("arm9Offset", BOUNDLESS_OPTIONAL["arm9Offset"][0] if have.get("base") != "v1.1.0" else 0x1D176000) != f["arm9"][2]:
                    p.add(f"{where}.arm9Offset", f"the cart's ARM9 is at 0x{f['arm9'][2]:X}")

    kit_words = check_words(ent("ds"), "ds", {}) if not boundless else {}
    top_boundless = boundless_fields(ent("boundless"), "boundless", {}) if boundless else {}
    if boundless and ("crc32" in game or "sha1" in game):
        boundless_build(top_boundless, "boundless", game)
    if "crc32" in game or "sha1" in game:
        cart(game, "game")
    elif not builds:
        p.add("game", "names its cart by crc32 (or each [build.<name>] does)")
    if rom and rom_facts(rom).get("ds"):
        f = rom_facts(rom)
        named = [game] + [ent(f"build.{b}") for b in builds]
        if not any(f["crc32"] in [str(c).lower() for c in ([t["crc32"][0]] if isinstance(t.get("crc32", (None,))[0], str) else t.get("crc32", ([],))[0])] for t in named):
            p.add("game", f"doesn't name {os.path.basename(rom)} (crc32 {f['crc32']})")
    for b in builds:
        bt = ent(f"build.{b}")
        for k in bt:
            if k not in ("title", "version", "kind", "code", "revision", "sha1", "crc32", "size"):
                p.add(f"build.{b}.{k}", "isn't something a DS build has")
        if "kind" in bt and bt["kind"][0] not in nds.KINDS[base]:
            p.add(f"build.{b}.kind", f"a {base} cart's is {' or '.join(sorted(nds.KINDS[base]))}")
        cart(bt, f"build.{b}", game)
        if boundless:
            boundless_build(boundless_fields(ent(f"build.{b}.boundless"), f"build.{b}.boundless", top_boundless), f"build.{b}.boundless", bt)
        if f"build.{b}.ds" in by:
            check_words(ent(f"build.{b}.ds"), f"build.{b}.ds", kit_words)


NAME_KEYS = {"species": "rom", "speciesCount": "count", "speciesNameLength": "len", "baseStats": "rom", "moves": "rom",
             "moveCount": "count", "moveNameLength": "len", "battleMoves": "rom", "items": "rom", "itemCount": "count",
             "itemStride": "stride", "typeChart": "rom", "mixedCase": "bool"}


def check_names(t, p, where):
    for k, (v, line) in t.items():
        kind = NAME_KEYS.get(k)
        w = f"{where}.{k} (line {line})"
        if kind is None:
            p.add(w, "isn't something [names] has")
        elif kind == "bool":
            if not isinstance(v, bool):
                p.add(w, "true or false")
        elif not isinstance(v, int) or isinstance(v, bool):
            p.add(w, "a number")
        elif kind == "rom" and v != 0 and not 0x08000000 <= v <= 0x09FFFFFF:
            p.add(w, "isn't in the ROM")
        elif kind == "count" and not 0 <= v <= 4096:
            p.add(w, "0 to 4096")
        elif kind == "len" and not 4 <= v <= 32:
            p.add(w, "4 to 32")
        elif kind == "stride" and not 16 <= v <= 64:
            p.add(w, "16 to 64")
    for table, count in (("species", "speciesCount"), ("baseStats", "speciesCount"), ("moves", "moveCount"),
                         ("battleMoves", "moveCount"), ("items", "itemCount")):
        if t.get(table, (0,))[0] and not t.get(count, (0,))[0]:
            p.add(f"{where}.{count}", f"is needed with {table}")


# [features]: KitFeatures.kt's KitFeature, each with how many places it takes.
FEATURES = {"wildEncounters": (1, 1), "instantText": (1, 2), "reusableTms": (1, 3), "hmFree": (2, 2), "expShare": (1, 1),
            "levelCap": (1, 1), "lowHpBeep": (1, 1), "fieldPoison": (1, 1), "pokemonCenter": (1, 1)}
PLACE_BYTES = 32


def place_crc(data, at):
    o = at - 0x08000000
    return None if o < 0 or o + PLACE_BYTES > len(data) else zlib.crc32(data[o:o + PLACE_BYTES]) & 0xFFFFFFFF


def check_features(t, p, where, rom):
    data = open(rom, "rb").read() if rom else None
    off = t.get("off", ([], 0))
    if "off" in t:
        if not isinstance(off[0], list) or not all(isinstance(x, str) for x in off[0]):
            p.add(f"{where}.off (line {off[1]})", "a list of features, like ['instantText']")
        else:
            for x in off[0]:
                if x not in FEATURES:
                    p.add(f"{where}.off (line {off[1]})", f"{x!r} isn't a feature ({', '.join(FEATURES)})")
    for k, (v, line) in t.items():
        if k == "off":
            continue
        w = f"{where}.{k} (line {line})"
        if k not in FEATURES:
            p.add(w, f"isn't something [features] has ({', '.join(FEATURES)}, off)")
            continue
        if isinstance(off[0], list) and k in off[0]:
            p.add(w, "is also off")
        places = [v] if isinstance(v, dict) else v if isinstance(v, list) else None
        lo, hi = FEATURES[k]
        if places is None or not all(isinstance(x, dict) for x in places):
            p.add(w, "a place, { at = 0x08..., crc32 = '...' }, or a list of them")
            continue
        if not lo <= len(places) <= hi:
            p.add(w, f"takes {lo}" + (f" to {hi}" if hi != lo else "") + " place(s)")
        for x in places:
            extra = set(x) - {"at", "crc32"}
            if extra:
                p.add(w, f"a place is only `at` and `crc32` (not {', '.join(sorted(extra))})")
            at, crc = x.get("at"), str(x.get("crc32", "")).lower()
            if not isinstance(at, int) or not 0x08000000 <= at <= 0x09FFFFFF - PLACE_BYTES or at % 2:
                p.add(w, "`at` isn't a place of code in the ROM")
                continue
            if not re.fullmatch(r"[0-9a-f]{8}", crc):
                p.add(w, f"`crc32` is 8 hex digits: kit_check.py --place <ROM> {at:#x} prints it")
                continue
            if data is not None:
                real = place_crc(data, at)
                if real != int(crc, 16):
                    p.add(w, f"the ROM's {PLACE_BYTES} bytes at {at:#x} have CRC32 {real:08x}" if real is not None else f"{at:#x} is past the ROM's end")


def print_place(path, at):
    data = open(path, "rb").read()
    crc = place_crc(data, at)
    if crc is None:
        sys.exit(f"{at:#x} is past the ROM's end")
    print(f"{{ at = 0x{at:08X}, crc32 = '{crc:08x}' }}")


def check_config(by, p, root="config", inherit=False):
    if root not in by:
        p.add(f"[{root}]", "missing")
        return
    names, bases, keys = allowed_names()
    schema = g.load_schema(g.CONFIG_SCHEMA)

    def walk(tname, s, cls):
        t = by[tname]
        entries = [e for e in t["entries"] if e[0] != "base"]
        base = next((e[1] for e in t["entries"] if e[0] == "base"), None)
        if tname == root and inherit:
            pass
        elif tname == "config":
            if base is not None and base not in keys:
                p.add("config.base", f"{base!r} isn't a game the app has (or it's a blocked one)")
        elif base is not None and base not in bases.get(f"kitBase{cls}", set()):
            p.add(f"{tname}.base", f"{base!r} isn't a {cls} the app has")
        for name, value, _, _, line in entries:
            where = f"{tname}.{name} (line {line})"
            f = s["fields"].get(name)
            if f is None:
                p.add(where, f"isn't a {cls} field (gamedata/schema/{s['name']}.toml)")
                continue
            try:
                g.check_value(value, f["type"], f["nullable"], where, name)
            except g.GameDataError as e:
                p.add(where, str(e).split(": ", 1)[-1])
                continue
            fn = f"kitRef{cls}{name[:1].upper()}{name[1:]}"
            named = value.get("ref") or value.get("kotlin") if isinstance(value, dict) else \
                value if f["type"] == "ref" and isinstance(value, str) and value != g.NONE else None
            if named is not None and named not in names.get(fn, set()):
                p.add(where, f"{named[:60]!r} isn't a value the app has for it")
            if isinstance(value, dict) and "from" in value and value["from"] not in keys:
                p.add(where, f"from {value['from']!r} isn't a game the app has")
            nums = [value] if isinstance(value, int) and not isinstance(value, bool) else \
                [x for x in value if isinstance(x, int)] if isinstance(value, list) else []
            crc = name.endswith("Crc") or name.endswith("Crcs")   # a code CRC32 (KitValueRules.crc)
            for n in nums:
                if not (0 <= n <= 0xFFFFFFFF if crc else number_ok(n)):
                    p.add(where, f"{n:#x} " + ("isn't a CRC32" if crc else "is out of range"))
        for sub in sorted(by):
            if sub.startswith(tname + ".") and sub.count(".") == tname.count(".") + 1:
                field = sub.rsplit(".", 1)[1]
                f = s["fields"].get(field)
                if f is None or "record" not in f:
                    p.add(f"[{sub}]", "isn't a record a config spells out")
                    continue
                rs = g.load_schema(f["record"])
                walk(sub, rs, rs["class"])

    walk(root, schema, schema["class"])
    if not inherit and next((e[1] for e in by[root]["entries"] if e[0] == "base"), None) is None:
        missing = [n for n, f in schema["fields"].items() if f["required"] and n not in {e[0] for e in by["config"]["entries"]}]
        if missing:
            p.add("config", f"has no base, so it must set {', '.join(missing)}")


# --- [config.fieldItems]: PC anywhere, FLY, bag USE ---

# The functions each table's codeCrcs cover, in order (FieldItems.kt's / Fly.kt's / Pc.kt's `functions`): the app runs
# none of them until the first 32 bytes at each have its CRC32. 0 = not there (left out of the list).
FIELD_FUNCTIONS = {
    "fieldItems": ["varGet", "varSet", "checkBagHasItem", "removeBagItem", "fieldControlsLocked"],
    "party": ["getMonData", "setMonData", "itemNoEffect", "itemEffect", "addBagItem"],
    "pc": ["setupScript", "pcFn"],
    "fly": ["flagGet", "setUpFieldMoveFly", "getMapsecType", "fadeScreen", "lockControls", "unlockControls"],
    "flight": None,   # FREE FLIGHT: never a kit's (the app lets in only games flown headless)
}
EWRAM = range(0x02000000, 0x02040000)
IWRAM = range(0x03000000, 0x03008000)
ROM_RANGE = range(0x08000000, 0x0A000000)


def code_crc(data, addr):
    o = (addr & ~1) - 0x08000000
    return None if o < 0 or o + PLACE_BYTES > len(data) else zlib.crc32(data[o:o + PLACE_BYTES]) & 0xFFFFFFFF


def check_field_items(by, p, rom, root):
    """A kit's own [config.fieldItems] (+ .party, .pc, .fly, .fly.healWarp): KitFieldChecks.kt's rules, and with --rom
    every function's CRC as the app checks it when the game starts. A table that moves a function spells codeCrcs too,
    and one that spells codeCrcs spells every function it covers (else the order can't be checked here)."""
    data = open(rom, "rb").read() if rom else None
    for sub, key in [(root, "fieldItems"), (f"{root}.party", "party"), (f"{root}.pc", "pc"), (f"{root}.fly", "fly"),
                     (f"{root}.flight", "flight")]:
        if sub not in by:
            continue
        t = {e[0]: (e[1], e[4]) for e in by[sub]["entries"]}
        if key == "flight":
            p.add(f"[{sub}]", "FREE FLIGHT isn't a kit's to turn on (the app lets in only games it has flown)")
            continue
        fns = list(FIELD_FUNCTIONS[key])
        if key == "fly":
            hw = by.get(f"{sub}.healWarp")
            if hw is not None or "healWarp" in t:
                fns += ["toHealLocation", "toMapWarp", "returnToField"]
                hwt = {e[0]: (e[1], e[4]) for e in hw["entries"]} if hw else {}
                t.update({k: v for k, v in hwt.items() if k in ("toHealLocation", "toMapWarp", "returnToField")})
            else:
                fns += ["setFlyWarpDestination"]
        if key == "pc" and "nativeMenu" in t:
            p.add(f"{sub}.nativeMenu", "a kit's PC is the PC's special (not a game's own PC menu)")
        moved = [f for f in fns if f in t]
        if moved and "codeCrcs" not in t:
            p.note(f"[{sub}]", f"moves {', '.join(moved)} and keeps its base's codeCrcs: right only if their code didn't change "
                               "(the app checks on the game's start; kit_check.py --crcs <ROM> <every function> prints the list)")
            continue
        if "codeCrcs" not in t:
            continue
        # fieldItems / party leave a function at 0 (or none) out of the list; pc / fly keep every one.
        spelled = [(f, t[f][0]) for f in fns if f in t and isinstance(t[f][0], int) and (t[f][0] != 0 or key in ("pc", "fly"))]
        crcs, line = t["codeCrcs"]
        if not isinstance(crcs, list) or not all(isinstance(c, int) for c in crcs):
            p.add(f"{sub}.codeCrcs (line {line})", "a list of CRC32s")
            continue
        missing = [f for f in fns if f not in t]
        if missing:
            # The rest are its base's: fine when they're 0 there (left out of the list). The app counts them all.
            if len(crcs) != len(spelled):
                p.note(f"[{sub}]", f"spells codeCrcs but not {', '.join(missing)}: can't check the list here (the app does)")
                continue
            p.note(f"[{sub}]", f"spells codeCrcs but not {', '.join(missing)}: checked as if they're 0 in its base")
        addrs = spelled
        if len(crcs) != len(addrs):
            p.add(f"{sub}.codeCrcs (line {line})", f"{len(crcs)} CRCs for {len(addrs)} functions ({', '.join(f for f, _ in addrs)}): one each, in that order")
            continue
        for (f, a), c in zip(addrs, crcs):
            if a not in ROM_RANGE:
                p.add(f"{sub}.{f}", f"{a:#x} isn't in the cart's ROM")
            elif data is not None:
                real = code_crc(data, a)
                if real != c and not (key == "fly" and f == "getMapsecType" and t.get("getMapsecTypeAltCrc", (None,))[0] == real):
                    p.add(f"{sub}.{f}", f"the ROM's 32 bytes at {a:#x} have CRC32 {real:#010x}, not {c:#010x}" if real is not None else f"{a:#x} is past the ROM's end")
        if key == "pc" and data is not None and all(isinstance(t.get(k, (None,))[0], int) for k in ("specials", "special", "pcFn")):
            o = t["specials"][0] - 0x08000000 + 4 * t["special"][0]
            entry = struct.unpack_from("<I", data, o)[0] if 0 <= o <= len(data) - 4 else None
            if entry != t["pcFn"][0]:
                p.add(f"{sub}.special", f"gSpecials[{t['special'][0]}] is {entry:#x}, not pcFn" if entry is not None else "past the ROM's end")
        rams = {"party": [("party", EWRAM), ("partyCount", EWRAM), ("scratch", EWRAM)],
                "pc": [("script", EWRAM)], "fly": [("partyMenuSlotId", EWRAM)]}.get(key, [])
        for f, r in rams:
            v = t.get(f, (None,))[0]
            if isinstance(v, int) and v not in r and not ((key == "fly" or f in ("party", "partyCount")) and v in IWRAM):
                p.add(f"{sub}.{f}", f"{v:#x} isn't in the GBA's work RAM")


def print_crcs(path, addrs):
    data = open(path, "rb").read()
    out = []
    for a in addrs:
        c = code_crc(data, a)
        if c is None:
            sys.exit(f"{a:#x} isn't in the ROM")
        out.append(f"0x{c:08X}")
    print(f"codeCrcs = [{', '.join(out)}]")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("kit", nargs="?")
    ap.add_argument("--rom")
    ap.add_argument("--hash", metavar="ROM")
    ap.add_argument("--place", nargs=2, metavar=("ROM", "ADDRESS"), help="a [features] place's { at, crc32 } line")
    ap.add_argument("--crcs", nargs="+", metavar="ROM ADDRESS", help="a fieldItems table's codeCrcs for these functions")
    ap.add_argument("--official", action="store_true", help="one of PokeDaisy's own kits (kits/official/)")
    a = ap.parse_args()
    OFFICIAL[0] = a.official
    if a.hash:
        print_hash(a.hash)
        return
    if a.place:
        print_place(a.place[0], int(a.place[1], 0))
        return
    if a.crcs:
        if len(a.crcs) < 2:
            sys.exit("--crcs <ROM> <address> [<address> ...]")
        print_crcs(a.crcs[0], [int(x, 0) for x in a.crcs[1:]])
        return
    if not a.kit:
        ap.print_help()
        return
    p = Problems()
    files = load(a.kit, p)
    check_files(files, p)
    if "kit.toml" in files:
        try:
            text = files["kit.toml"].decode("utf-8")
        except UnicodeDecodeError:
            p.add("kit.toml", "isn't UTF-8 text")
        else:
            check_toml(text, p, a.rom)
    for line in p.notes:
        print("  note: " + line)
    if p.list:
        print(f"kit_check: {len(p.list)} problem(s)")
        for line in p.list:
            print("  " + line)
        sys.exit(1)
    print("kit_check: the app would take it" + (f" for {os.path.basename(a.rom)}" if a.rom else ""))


if __name__ == "__main__":
    main()
