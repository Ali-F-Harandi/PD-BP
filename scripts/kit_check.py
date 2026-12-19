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
import functools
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
import kit_rom  # noqa: E402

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
    for m in re.finditer(r"fun (kitRef\w+|kitBase\w+)\(name: String\)[^{]*= when \(name\) \{\n(.*?)(?<=\n)    else ->", text, re.S):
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
        if n not in ("kit.toml", "guide.txt", "manifest.toml", "signature") and not PICTURE.fullmatch(n):
            p.add(n, "a kit holds kit.toml, guide.txt and PNGs named a-z 0-9 _ - only")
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
        ok = name in ("", "kit", "game", "config", "wide", "names", "features", "map", "battle") or name.startswith("config.") or guide_table(name) or any(
            name == f"build.{b}" or name in (f"build.{b}.wide", f"build.{b}.names", f"build.{b}.features", f"build.{b}.map", f"build.{b}.battle")
            or name == f"build.{b}.config" or name.startswith(f"build.{b}.") and guide_table(name.removeprefix(f"build.{b}."))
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
    for t in ["map"] + [f"build.{b}.map" for b in builds]:
        if t in by:
            names = ent(t.replace("map", "names")) or ent("names")
            check_map(ent(t), p, t, names)
    for t in ["battle"] + [f"build.{b}.battle" for b in builds]:
        for k, (v, line) in (ent(t) if t in by else {}).items():
            if k not in ("partyGrid", "plainMons", "nationalSpecies"):
                p.add(f"{t}.{k} (line {line})", "isn't something [battle] has (partyGrid, plainMons, nationalSpecies)")
            elif not isinstance(v, bool):
                p.add(f"{t}.{k} (line {line})", "should be true or false")
    for t in ["guide"] + [f"build.{b}.guide" for b in builds]:
        check_bosses(by, p, t)
    for t in ["config"] + [f"build.{b}.config" for b in builds]:
        shiny = ent(t).get("shinyBelow", (0, 0)) if t in by else (0, 0)
        if isinstance(shiny[0], int) and shiny[0] and not 8 <= shiny[0] <= 4096:
            p.add(f"{t}.shinyBelow (line {shiny[1]})", "is 8 (the old games' 1 in 8192) to 4096, or 0")
    if rom:
        mine = next((b for b in builds if names_rom(ent(f"build.{b}"))), None)
        check_cursors({**ent("config"), **(ent(f"build.{mine}.config") if mine else {})}, p, rom)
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


def check_cursors(cfg, p, rom):
    """The battle cursors: the app uses them only where the ROM's own code has them too (KitProof.cursors)."""
    with open(rom, "rb") as f:
        found = kit_rom.find_globals(f.read())
    configs = g.load_configs(g.load_schema(g.CONFIG_SCHEMA))
    def at(k):
        v, base = cfg.get(k, (None,))[0], configs.get(cfg.get("base", (None,))[0])
        while v is None and base:
            v = next((x for n, x, *_ in base["entries"] if n == k), None)
            base = configs.get(base["base"]) if base["base"] else None
        return v if isinstance(v, int) else 0
    if at("shinyBelow") and not at("enemyParty") and cfg.get("base", ("",))[0][:7] not in ("firered", "leafgre"):
        p.note("shinyBelow", "SHINY ODDS also needs enemyParty (gEnemyParty)"
               + (f": the ROM's code has it at {found['enemyParty'][0]:#010x}" if "enemyParty" in found else ""))
    if kit_rom.cursors_proven(found, at("actionCursor"), at("moveCursor")):
        return
    if "actionCursor" in found and "moveCursor" in found:
        p.note("actionCursor / moveCursor", "battle picks walk the menus until [config] has the ones in the ROM's code: "
               f"actionCursor = {found['actionCursor'][0]:#010x}, moveCursor = {found['moveCursor'][0]:#010x}")
    else:
        p.note("actionCursor / moveCursor", "not found in the ROM's code, so the app won't use any: battle picks walk the menus")


def check_ds(by, ent, p, rom):
    """A DS kit: [game] (code, revision, crc32), [ds] (a gamedata/nds/ports.toml row's words), builds; nothing else."""
    game = ent("game")
    base = game["engine"][0]
    words = {w[0]: w[2] for w in nds.BASES[base][1]}
    builds = sorted({m.group(1) for n in by for m in [re.fullmatch(r"build\.([a-z0-9_-]{1,32})(\.ds|\.boundless)?", n)] if m})
    boundless = "boundless" in by or any(f"build.{b}.boundless" in by for b in builds)
    own = "cart" in by
    for name in by:
        if name not in ("", "kit", "game", "ds", "boundless", "cart") and not any(
                name in (f"build.{b}", f"build.{b}.ds", f"build.{b}.boundless") for b in builds):
            p.add(f"[{name}]", "a DS kit has only [kit], [game], [ds] (or [boundless] or [cart]) and builds")
    if own:
        for k, (v, line) in ent("cart").items():
            if k != "ownTables":
                p.add(f"cart.{k} (line {line})", "isn't something [cart] has (ownTables)")
            elif v is not True:
                p.add(f"cart.{k} (line {line})", "is true (leave [cart] out otherwise)")
        if boundless or "ds" in by or any(f"build.{b}.ds" in by for b in builds):
            p.add("[cart]", "a kit with [cart] ownTables has no [ds] or [boundless] (its cart's words are the app's own)")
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
        elif own:
            if base != "black" or (code, rev) not in (("IRBO", 0), ("IRAO", 0)):
                p.add(where, "[cart] ownTables is for a hack of Black or White (engine black, code IRBO or IRAO, revision 0)")
        elif (code, rev) in known or code == BOUNDLESS_CODE:
            p.add(where, f"PokeDaisy already reads {code} revision {rev}: a kit can't change that cart")
        crcs = [t["crc32"][0]] if isinstance(t.get("crc32", (None,))[0], str) else t.get("crc32", ([],))[0]
        if not crcs:
            p.add(where, "names its cart by crc32 (a DS cart is too big to hash with SHA-1 as it starts)")
        if rom and not builds:   # (a kit of several builds names this ROM in one of them: checked below)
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

    kit_words = check_words(ent("ds"), "ds", {}) if not boundless and not own else {}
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


# [names]: KitNames.kt's keys. A number key is (kind, low, high); "rom" is an address in the ROM (0 = none).
NAME_KEYS = {
    "species": ("rom",), "speciesCount": ("n", 0, 4096), "speciesNameLength": ("n", 4, 32), "speciesPointers": ("bool",),
    "speciesStride": ("n", 0, 1024), "speciesNameAt": ("n", 0, 1020),
    "baseStats": ("rom",), "baseStatsStride": ("n", 8, 1024), "typesAt": ("n", 0, 1022), "genderAt": ("n", 0, 1023),
    "growthAt": ("n", 0, 1023),
    "moves": ("rom",), "moveCount": ("n", 0, 4096), "moveNameLength": ("n", 4, 32), "movePointers": ("bool",),
    "moveStride": ("n", 0, 256), "moveNameAt": ("n", 0, 252), "movePacked": ("bool",),
    "battleMoves": ("rom",), "battleMovesStride": ("n", 4, 256), "powerAt": ("n", 0, 255), "typeAt": ("n", 0, 255),
    "items": ("rom",), "itemCount": ("n", 0, 4096), "itemStride": ("n", 4, 256), "itemNameAt": ("n", 0, 252),
    "itemNameLength": ("n", 4, 32), "itemNamePointer": ("bool",),
    "typeChart": ("rom",),
    "mapSections": ("rom",), "mapSectionCount": ("n", 0, 4096), "mapSectionFirst": ("n", 0, 1023),
    "mapSectionStride": ("n", 4, 64), "mapSectionNameAt": ("n", 0, 60), "mapSectionNamePointer": ("bool",),
    "mapSectionNameLength": ("n", 4, 32),
    "typeNames": ("types",), "mixedCase": ("bool",),
}
NAME_DEFAULTS = {"speciesNameLength": 11, "baseStatsStride": 28, "typesAt": 6, "growthAt": 19, "moveNameLength": 13,
                 "battleMovesStride": 12, "powerAt": 1, "typeAt": 2, "itemStride": 44, "itemNameLength": 14,
                 "mapSectionStride": 8, "mapSectionNameAt": 4, "mapSectionNameLength": 24}
TYPE_NAMES = ("Normal", "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel", "Fire", "Water", "Grass",
              "Electric", "Psychic", "Ice", "Dragon", "Dark", "Fairy")


def check_names(t, p, where):
    for k, (v, line) in t.items():
        kind = NAME_KEYS.get(k)
        w = f"{where}.{k} (line {line})"
        if kind is None:
            p.add(w, "isn't something [names] has")
        elif kind[0] == "bool":
            if not isinstance(v, bool):
                p.add(w, "true or false")
        elif kind[0] == "types":
            if not isinstance(v, list) or not all(isinstance(e, list) and len(e) == 2 and isinstance(e[0], int)
                                                  and isinstance(e[1], str) for e in v):
                p.add(w, "[[id, 'Name'], ...]")
                continue
            for i, n in v:
                if not 0 <= i <= 63:
                    p.add(w, "ids are 0 to 63")
                if n not in TYPE_NAMES:
                    p.add(w, f"{n!r} isn't one of the app's types ({', '.join(TYPE_NAMES)})")
            if len({i for i, _ in v}) != len(v):
                p.add(w, "has an id twice")
        elif not isinstance(v, int) or isinstance(v, bool):
            p.add(w, "a number")
        elif kind[0] == "rom" and v != 0 and not 0x08000000 <= v <= 0x09FFFFFF:
            p.add(w, "isn't in the ROM")
        elif kind[0] == "n" and not kind[1] <= v <= kind[2]:
            p.add(w, f"{kind[1]} to {kind[2]}")
    val = lambda k: t[k][0] if k in t else NAME_DEFAULTS.get(k, 0)
    for table, count in (("species", "speciesCount"), ("baseStats", "speciesCount"), ("moves", "moveCount"),
                         ("battleMoves", "moveCount"), ("items", "itemCount"), ("mapSections", "mapSectionCount")):
        if val(table) and not val(count):
            p.add(f"{where}.{count}", f"is needed with {table}")

    def in_record(k, at, length, stride):
        if isinstance(at, int) and isinstance(stride, int) and at + length > stride:
            p.add(f"{where}.{k}", f"is past the record's {stride} bytes")
    if val("baseStats"):
        in_record("typesAt", val("typesAt"), 2, val("baseStatsStride"))
        in_record("growthAt", val("growthAt"), 1, val("baseStatsStride"))
        if "genderAt" in t:
            in_record("genderAt", val("genderAt"), 1, val("baseStatsStride"))
    if val("battleMoves"):
        in_record("powerAt", val("powerAt"), 1, val("battleMovesStride"))
        in_record("typeAt", val("typeAt"), 2 if val("movePacked") else 1, val("battleMovesStride"))
    if val("species") and val("speciesStride"):
        in_record("speciesNameAt", val("speciesNameAt"), 4 if val("speciesPointers") else val("speciesNameLength"), val("speciesStride"))
    if val("moves") and val("moveStride"):
        in_record("moveNameAt", val("moveNameAt"), 4 if val("movePointers") else val("moveNameLength"), val("moveStride"))
    if val("items"):
        in_record("itemNameAt", val("itemNameAt"), 4 if val("itemNamePointer") else val("itemNameLength"), val("itemStride"))
    if val("mapSections"):
        pointer = t["mapSectionNamePointer"][0] if "mapSectionNamePointer" in t else True
        in_record("mapSectionNameAt", val("mapSectionNameAt"), 4 if pointer else val("mapSectionNameLength"), val("mapSectionStride"))
        if val("mapSectionFirst") + val("mapSectionCount") > 1024:
            p.add(f"{where}.mapSectionCount", "goes past section 1023")


# [map]: KitMap.kt's keys (since 1.7.2): an Emerald-style region map screen drawn from the ROM.
MAP_KEYS = {"tiles": ("rom",), "tilemap": ("rom",), "palette": ("rom",), "grid": ("rom",),
            "tilesSize": ("n", 0, 0x10000), "tilemapSize": ("n", 0, 0x10000), "paletteColours": ("n", 1, 256),
            "firstColour": ("n", 0, 255), "gridWidth": ("n", 1, 64), "gridHeight": ("n", 1, 64), "gridX": ("n", 0, 30),
            "gridY": ("n", 0, 20), "gridNone": ("n", 0, 255)}


# The same for style = 'firered' (KitScreensMap): FireRed's 30x20 screens, one a region.
SCREEN_KEYS = {"tiles": "rom", "palette": "rom", "names": "rom", "corners": "rom", "boxes": "rom", "regions": "rom",
               "tilemaps": "roms", "grids": "roms", "regionsStart": (0, 0x100), "first": (0, 255), "sections": (1, 256),
               "gridNone": (0, 255)}


def check_screens(t, p, where):
    in_rom = lambda v: isinstance(v, int) and not isinstance(v, bool) and 0x08000000 <= v <= 0x09FFFFFF
    for k, (v, line) in t.items():
        w, kind = f"{where}.{k} (line {line})", SCREEN_KEYS.get(k)
        if k == "style":
            continue
        if kind is None:
            p.add(w, "isn't something a 'firered' [map] has")
        elif kind == "rom" and not in_rom(v):
            p.add(w, "isn't in the ROM")
        elif kind == "roms" and not (isinstance(v, list) and 1 <= len(v) <= 8 and all(in_rom(x) for x in v)):
            p.add(w, "is a list of 1 to 8 ROM addresses")
        elif isinstance(kind, tuple) and not (isinstance(v, int) and not isinstance(v, bool) and kind[0] <= v <= kind[1]):
            p.add(w, f"{kind[0]} to {kind[1]}")
    for k in ("tiles", "palette", "tilemaps", "names", "corners", "boxes"):
        if k not in t:
            p.add(f"{where}.{k}", "is needed")
    maps, grids = (t.get(k, ([],))[0] for k in ("tilemaps", "grids"))
    if isinstance(maps, list) and isinstance(grids, list):
        if grids and len(grids) != len(maps):
            p.add(f"{where}.grids", f"has one a tilemap ({len(maps)})")
        if len(set(maps)) > 1 and not ("regions" in t and "regionsStart" in t):
            p.add(f"{where}.regions", "and regionsStart are needed with more than one screen")


def check_map(t, p, where, names):
    style = t.get("style", (None,))[0]
    if style == "firered":
        check_screens(t, p, where)
        return
    if style != "emerald":
        p.add(f"{where}.style", "is 'emerald' or 'firered' (the maps a kit can draw)")
    for k, (v, line) in t.items():
        w = f"{where}.{k} (line {line})"
        if k == "style":
            continue
        if k in ("tilesPacking", "tilemapPacking"):
            if v not in ("lz77", "smol", "none"):
                p.add(w, "is 'lz77', 'smol' or 'none'")
            continue
        kind = MAP_KEYS.get(k)
        if kind is None:
            p.add(w, "isn't something [map] has")
        elif not isinstance(v, int) or isinstance(v, bool):
            p.add(w, "a number")
        elif kind[0] == "rom" and not 0x08000000 <= v <= 0x09FFFFFF:
            p.add(w, "isn't in the ROM")
        elif kind[0] == "n" and not kind[1] <= v <= kind[2]:
            p.add(w, f"{kind[1]} to {kind[2]}")
    for k in ("tiles", "tilemap", "palette", "grid"):
        if k not in t:
            p.add(f"{where}.{k}", "is needed")
    for packing, size in (("tilesPacking", "tilesSize"), ("tilemapPacking", "tilemapSize")):
        if t.get(packing, (None,))[0] == "none" and not t.get(size, (0,))[0]:
            p.add(f"{where}.{size}", f"is needed with {packing} = 'none'")
    first, colours = t.get("firstColour", (112,))[0], t.get("paletteColours", (48,))[0]
    if isinstance(first, int) and isinstance(colours, int) and first + colours > 256:
        p.add(f"{where}.paletteColours", "goes past colour 255")
    if not names.get("mapSections", (0,))[0]:
        p.add(f"[{where}]", "needs [names] mapSections (the places its boxes and grid name)")


# The GUIDE: KitGuide.kt's [guide] tables, and KitGuideText's guide.txt.
BOSS_KEYS = {"title", "where", "flag", "doneVar", "doneAt", "trainer", "teams", "trainerVar", "trainers", "level"}
OWN_PAGES = {"HERE", "NEXT BOSS", "ALL BOSSES", "EVOLUTIONS"}


def guide_table(name):
    return name == "guide" or bool(re.fullmatch(r"guide\.boss\.[a-z0-9_-]{1,32}", name))


def check_bosses(by, p, root):
    """[guide] and its [guide.boss.<name>] tables (or a build's)."""
    mine = [n for n in by if n == root or n.startswith(root + ".")]
    titles = []
    for name in mine:
        t = {k: (v, line) for k, v, _, _, line in by[name]["entries"]}
        if name == root:
            for k, (v, line) in t.items():
                if k != "keep" or not isinstance(v, bool):
                    p.add(f"{root}.{k} (line {line})", "only keep = true / false")
            continue
        num = lambda v, a, b: isinstance(v, int) and not isinstance(v, bool) and a <= v <= b
        for k in ("title", "where"):
            label(p, f"{name}.{k}", t.get(k, (None,))[0])
        for k, (v, line) in t.items():
            w = f"{name}.{k} (line {line})"
            if k not in BOSS_KEYS:
                p.add(w, "isn't something a boss has")
            elif k in ("flag", "doneAt") and not num(v, 1, 0xFFFF):
                p.add(w, "1 to 65535")
            elif k in ("doneVar", "trainerVar") and not num(v, 0x4000, 0xFFFF):
                p.add(w, "a var (0x4000 and up)")
            elif k == "trainer" and not num(v, 1, 0xFFFFF):
                p.add(w, "a trainer's number (kit_trainers.py lists them)")
            elif k == "level" and not num(v, 1, 100):
                p.add(w, "1 to 100")
            elif k == "teams" and not (isinstance(v, dict) and 1 <= len(v) <= 16 and all(num(x, 1, 0xFFFFF) for x in v.values())):
                p.add(w, "{ NAME = trainer, ... }, 16 at most")
            elif k == "trainers" and not (isinstance(v, list) and v and all(num(x, 1, 0xFFFFF) for x in v)):
                p.add(w, "a list of trainers' numbers")
        if ("flag" in t) == ("doneVar" in t):
            p.add(f"[{name}]", "is done by a flag, or by doneVar and doneAt")
        for a, b in (("doneVar", "doneAt"), ("trainerVar", "trainers")):
            if (a in t) != (b in t):
                p.add(f"[{name}]", f"{a} and {b} go together")
        ways = sum(k in t for k in ("trainer", "teams", "trainers"))
        if ways > 1:
            p.add(f"[{name}]", "has one of trainer, teams, or trainerVar and trainers")
        if not ways and "level" not in t:
            p.add(f"[{name}]", "needs its trainer's number (or a level, when the team can't be read)")
        title, teams = t.get("title", ("",))[0], t.get("teams", ({},))[0]
        titles += [f"{title} {n}" for n in teams] if isinstance(teams, dict) and teams else [title]
    for n in sorted({n for n in titles if titles.count(n) > 1}):
        p.add(f"[{root}]", f"two bosses are called {n!r}: give each its own title (RIVAL 1, RIVAL 2)")
    if len(mine) > 121:
        p.add(f"[{root}]", "120 bosses at most")


def check_guide_text(text, p):
    """guide.txt: # page, ## section, ### entry, then hint: / areas: / has: lines and the answer."""
    pages, sections, entries, page_sections = [], 0, 0, set()
    where, body, hint, answer = None, False, False, 0

    def close():
        if where and where[0] == "entry":
            if hint and not answer:
                p.add(f"guide.txt line {where[1]}", "a hint but no answer")
            if answer > 2000:
                p.add(f"guide.txt line {where[1]}", "longer than 2000 characters")

    for n, raw in enumerate(text.split("\n"), 1):
        at, line = f"guide.txt line {n}", raw.strip()
        if any(ord(c) < 0x20 and c != "\t" or 0x7F <= ord(c) <= 0x9F or 0x200B <= ord(c) <= 0x200F or 0x202A <= ord(c) <= 0x202E
               or 0x2066 <= ord(c) <= 0x2069 or ord(c) == 0xFEFF for c in line):
            p.add(at, "a hidden character")
        if line.startswith("//"):
            continue
        m = re.match(r"(#+)\s+(.*)", line)
        if line.startswith("#"):
            if not m or len(m.group(1)) > 3:
                p.add(at, "a heading is #, ## or ### and a space")
                continue
            close()
            title = m.group(2).strip()
            hint, answer, body = False, 0, False
            if not 1 <= len(title) <= LIMITS["label"]:
                p.add(at, f"a heading is 1 to {LIMITS['label']} characters")
            if len(m.group(1)) == 1:
                title = title.upper().replace("É", "é")
                if title in OWN_PAGES:
                    p.add(at, f"{title!r} is a page the GUIDE makes itself: call yours something else")
                if title in pages:
                    p.add(at, f"there's a page {title!r} already")
                pages.append(title)
                page_sections, where = set(), ("page", n)
            elif not pages:
                p.add(at, "goes on a page (# ...)")
            elif len(m.group(1)) == 2:
                if title in page_sections:
                    p.add(at, f"this page has a section {title!r} already")
                page_sections.add(title)
                sections, where = sections + 1, ("section", n)
            elif not page_sections:
                p.add(at, "an entry goes under a section (## ...)")
            else:
                entries, where = entries + 1, ("entry", n)
        elif where is None or where[0] == "page":
            if line:
                p.add(at, "text goes under a section (## ...)")
        elif where[0] == "entry":
            f = re.fullmatch(r"(hint|areas|has):\s*(.*)", line) if not body else None
            if not f:
                body, answer = body or bool(line), answer + len(line)
            elif f.group(1) == "hint":
                hint = True
                if not f.group(2):
                    p.add(at, "the hint is empty")
            elif f.group(1) == "areas" and not 1 <= len([a for a in f.group(2).split(",") if a.strip()]) <= 12:
                p.add(at, "1 to 12 areas")
            elif f.group(1) == "has" and not re.fullmatch(r"(item|flag|caught)\s+(0x[0-9A-Fa-f]{1,6}|[0-9]{1,6})", f.group(2).strip()):
                p.add(at, "has: is item, flag or caught and a number")
    close()
    if not pages:
        p.add("guide.txt", "has no page (# ...)")
    if len(pages) > 16 or sections > 300 or entries > 2000:
        p.add("guide.txt", f"{len(pages)} pages, {sections} sections, {entries} entries (16, 300 and 2000 at most)")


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


EVO_LAYOUT = {"table": (0, 0x09FFFFFF), "perMon": (1, 32), "record": (4, 64), "conditionsEnd": (0, 255), "probeLevel": (1, 100)}


def evo_schemes():
    text = open(os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/DexDetails.kt"), encoding="utf-8").read()
    body = text.split("enum class EvoScheme", 1)[1].split("\n}", 1)[0]
    return set(re.findall(r"^    ([A-Z][A-Z0-9_]+)[,;]?\s*$", body, re.M))


def check_evo_layout(v, p, where):
    for k, x in v.items():
        if k == "scheme":
            if x not in evo_schemes():
                p.add(where, f"has no scheme {x!r} ({', '.join(sorted(evo_schemes()))})")
        elif k not in EVO_LAYOUT:
            p.add(where, f"has no {k} (scheme, {', '.join(EVO_LAYOUT)})")
        elif not isinstance(x, int) or isinstance(x, bool) or not EVO_LAYOUT[k][0] <= x <= EVO_LAYOUT[k][1]:
            p.add(where, f"{k} is {EVO_LAYOUT[k][0]} to {EVO_LAYOUT[k][1]}")
        elif k == "table" and x and x < 0x08000000:
            p.add(where, "table isn't in the ROM")
    if "scheme" not in v:
        p.add(where, "needs a scheme")


# --- the records a kit spells out (since 1.7.2): KitLayoutChecks.kt's rules ---

POCKET_NAMES = ["ITEMS", "POKE_BALLS", "TM_HM", "BERRIES", "KEY_ITEMS", "MEDICINE", "MAIL", "BATTLE_ITEMS", "MEGA_STONES"]
# field: (bytes it takes, -1 allowed)
PARTY_FIELDS = {"status": (4, False), "level": (1, False), "hp": (2, False), "flags": (1, False), "plainBox": (0x2C, False),
                "language": (1, True), "shinyBits": (1, True), "shinyModifier": (1, False)}
PARTY_RANGES = {"nicknameLen": (1, 20), "hpBits": (1, 16), "statusShift": (0, 31), "eggMask": (0, 255),
                "shinyBitsMask": (0, 255), "shinyBelow": (0, 4096)}
BATTLE_FIELDS = {"species": (2, False), "stats": (10, False), "moves": (8, False), "pp": (4, False), "type1": (1, False),
                 "type2": (1, False), "hp": (2, False), "maxHp": (2, False), "level": (1, False), "status1": (4, False),
                 "item": (2, False), "statStages": (8, False), "personality": (4, True), "otId": (4, True), "type3": (1, True)}
ODDS = {"land": 12, "water": 5, "rockSmash": 5, "oldRod": 2, "goodRod": 3, "superRod": 5}


@functools.lru_cache(None)
def kotlin_layout(name, cls):
    """A built-in layout's own fields ({field: number}), from `val NAME = Cls(...)` / `OTHER.copy(...)` in the app's
    sources; None when it can't be read (then only what the kit gives is checked)."""
    for f in ("Gen3Mon.kt", "NativeReader.kt", "GuideRom.kt"):
        m = re.search(rf"^val {re.escape(name)}\b[^=]*= (\w+)(\.copy)?\(((?:[^()]|\([^()]*\))*)\)", read_source(f), re.M)
        if not m:
            continue
        out = dict(kotlin_layout(m.group(1), cls) or {}) if m.group(2) else {}
        if not m.group(2) and m.group(1) != cls:
            return None
        for k, v in re.findall(r"(\w+) = (-?0x[0-9A-Fa-f]+|-?\d+|true|false)\b", re.sub(r"//.*", "", m.group(3))):
            out[k] = {"true": True, "false": False}[v] if v in ("true", "false") else int(v, 0)
        return out
    return None


def read_source(name):
    with open(os.path.join(g.DATA, name), encoding="utf-8") as fh:
        return fh.read()


def layout_values(by, table, schema, parent):
    """Every field a spelled-out layout ends up with: its own, over its `base`'s (a build's: the config's), over the
    class's defaults. A field nobody can tell is left out."""
    s = g.load_schema(schema)
    own = {e[0]: e[1] for e in by[table]["entries"]}
    out = {n: f["default"] for n, f in s["fields"].items() if isinstance(f.get("default"), int)}
    if schema == "gen3_party_mon":
        out["size"] = 100
    base = own.pop("base", None)
    if base is not None:
        known = kotlin_layout(base, s["class"])
        if known is None:
            return own
        out.update(known)
    elif parent is not None:
        out.update(parent)
    out.update(own)
    return out


def check_layouts(by, p, root):
    inherit = root != "config"

    def vals(field, schema):
        t = f"{root}.{field}"
        if t not in by:
            return None, t
        parent = None
        if inherit:
            parent = layout_values(by, f"config.{field}", schema, None) if f"config.{field}" in by else {}
        return layout_values(by, t, schema, parent), t

    def inside(v, t, name, size, n, none=False):
        x = v.get(name)
        if not isinstance(x, int) or (none and x == -1):
            return
        if x < 0 or x + n > size:
            p.add(f"{t}.{name}", f"(+{x:#x}) is outside the {size}-byte record")

    def ranges(v, t, table):
        for k, (lo, hi) in table.items():
            if isinstance(v.get(k), int) and not lo <= v[k] <= hi:
                p.add(f"{t}.{k}", f"is {lo} to {hi}")

    v, t = vals("partyMonLayout", "gen3_party_mon")
    if v:
        packed = v.get("rowe") or v.get("eliteRedux")
        size = v.get("size", 100)
        ranges(v, t, {"size": (0x4C if packed else 0x50, 128), **PARTY_RANGES})
        for k, (n, none) in PARTY_FIELDS.items():
            inside(v, t, k, size, n, none)
        inside(v, t, "maxHp", size, 2 if v.get("hasStats") is False else 12)
        inside(v, t, "nicknameOff", size, v.get("nicknameLen", 10))
        stride = next((e[1] for e in by[root]["entries"] if e[0] == "monStride"), None)
        if isinstance(stride, int) and not size <= stride <= 128:
            p.add(f"{root}.monStride", f"is the party layout's size ({size}) to 128")
        elif stride is None and size > 100:
            p.add(f"{root}.monStride", f"must be set: the party layout is {size} bytes")
    v, t = vals("battleMonLayout", "gen3_battle_mon")
    if v:
        size = v.get("size", 0x58)
        ranges(v, t, {"size": (0x40, 0x100)})
        for k, (n, none) in BATTLE_FIELDS.items():
            inside(v, t, k, size, n, none)
        inside(v, t, "ability", size, 2 if v.get("abilityU16") else 1)
    v, t = vals("pcStorage", "gen3_pc_storage")
    if v:
        fmt = v.get("format", "ENCRYPTED")
        if fmt == "CFRU" and f"{t}.cfru" not in by and "base" not in {e[0] for e in by[t]["entries"]}:
            p.add(t, "format CFRU needs its [cfru] table")
        if f"{t}.cfru" in by and fmt != "CFRU":
            p.add(t, "has a [cfru] table, so its format is CFRU")
        rec = {"ENCRYPTED": (80, 128), "PLAIN": (0x30, 128), "CFRU": (58, 58)}.get(fmt, (48, 128))
        ranges(v, t, {"boxes": (1, 32), "monsOff": (0, 0x1000), "recordSize": rec, "currentBoxOff": (-1, 0x1000)})
    v, t = vals("itemFlagsBag", "gen3_item_flags_bag")
    if v:
        ranges(v, t, {"off": (0, 0xFFFF), "count": (1, 4096)})
        if isinstance(v.get("pockets"), list) and any(not (1 <= a <= 4095 and 0 <= b <= 8) for a, b in v["pockets"]):
            p.add(f"{t}.pockets", "is [[item, pocket], ...], pockets 0 to 8")
    t = f"{root}.guideTables.wildLayout"
    if t in by:
        v = layout_values(by, t, "gen3_wild_layout", None)
        stride = v.get("stride")
        if isinstance(stride, int):
            last = (stride - 4) // 4 - 1
            ranges(v, t, {"stride": (8, 128), "sand": (-1, last), **{k: (0, last) for k in ("land", "water", "rockSmash", "fishing")}})
    t += ".odds"
    if t in by:
        for k, x, *_ in by[t]["entries"]:
            if not isinstance(x, list) or not all(isinstance(i, int) for i in x):
                continue
            if k in ODDS and len(x) != ODDS[k] or len(x) > 12:
                p.add(f"{t}.{k}", f"has {ODDS.get(k, 'up to 12')} chances, a slot each")
            elif x and (sum(x) != 100 or min(x) < 0):
                p.add(f"{t}.{k}", "'s chances add up to 100")


def check_config(by, p, root="config", inherit=False):
    if root not in by:
        p.add(f"[{root}]", "missing")
        return
    names, bases, keys = allowed_names()
    schema = g.load_schema(g.CONFIG_SCHEMA)

    def walk(tname, s, cls, whole=False):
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
        if whole and base is None:
            have = {e[0] for e in entries} | {k[len(tname) + 1:] for k in by if k.startswith(tname + ".")}
            missing = [n for n, f in s["fields"].items() if f["required"] and n not in have]
            if missing:
                p.add(f"[{tname}]", f"has no base, so it must set {', '.join(missing)}")
        for name, value, _, _, line in entries:
            where = f"{tname}.{name} (line {line})"
            f = s["fields"].get(name)
            if f is None:
                p.add(where, f"isn't a {cls} field (gamedata/schema/{s['name']}.toml)")
                continue
            if name == "evoLayout" and isinstance(value, dict) and "ref" not in value and "kotlin" not in value:
                check_evo_layout(value, p, where)   # spelled out (since 1.7.2): KitNode.evoLayout
                continue
            if name == "bagPocketOrder" and isinstance(value, list):   # by name (since 1.7.2): KitNode.pocketOrder
                if not 1 <= len(value) <= 16:
                    p.add(where, "has 1 to 16 pockets")
                for x in value:
                    if x not in POCKET_NAMES:
                        p.add(where, f"has no pocket {x!r} ({', '.join(POCKET_NAMES)})")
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
            crc = name.endswith(("Crc", "Crcs")) or name in ("statusMask", "magic")   # a code CRC32, a whole u32 (KitValueRules)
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
                # KitNode.record: without a `base` it starts from nothing, unless a table above it has one (or a build's).
                walk(sub, rs, rs["class"], not inherit if tname == root else whole and base is None)

    before = len(p.list)
    walk(root, schema, schema["class"])
    if len(p.list) == before:   # a wrong type or name is said already
        check_layouts(by, p, root)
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
    "tm": ["itemUseCbTmhm", "showPartyMenuForItemUse", "initPartyMenu", "setMainCallback2", "returnToField", "cleanupOverworld",
           "fadeScreen", "lockControls", "unlockControls"],
    "flash": ["flagGet", "setUpFieldMoveFlash", "fieldCallbacks"],   # fieldCallbacks: a list, each with its CRC
    "tradeEvo": ["getEvolutionTarget", "beginEvolutionScene", "returnToField", "lockControls"],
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
                     (f"{root}.tm", "tm"), (f"{root}.flash", "flash"), (f"{root}.tradeEvo", "tradeEvo"), (f"{root}.flight", "flight")]:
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
        spelled = [(f, x) for f in fns if f in t for x in (t[f][0] if isinstance(t[f][0], list) else [t[f][0]])
                   if isinstance(x, int) and (x != 0 or key in ("pc", "fly"))]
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
                "pc": [("script", EWRAM)], "fly": [("partyMenuSlotId", EWRAM)],
                "tm": [(f, EWRAM) for f in ("specialVarItemId", "itemUseCb", "partyMenu", "mainCallback2")],
                "flash": [(f, EWRAM) for f in ("menuFieldCallback", "postMenuFieldCallback", "partyMenuSlotId", "mapHeader")],
                "tradeEvo": [("afterEvolution", EWRAM)]}.get(key, [])
        for f, r in rams:
            v = t.get(f, (None,))[0]
            if isinstance(v, int) and v not in r and not ((key in ("fly", "tm", "flash", "tradeEvo") or f in ("party", "partyCount")) and v in IWRAM):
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
    if "guide.txt" in files:
        if len(files["guide.txt"]) > 256 * 1024:
            p.add("guide.txt", "bigger than 256 KB")
        try:
            check_guide_text(files["guide.txt"].decode("utf-8"), p)
        except UnicodeDecodeError:
            p.add("guide.txt", "isn't UTF-8 text")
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
