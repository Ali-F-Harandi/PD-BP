#!/usr/bin/env python3
"""A game kit for a new Boundless Black 2 build, read off its ROM (docs/game-kits/README.md's "A Boundless Black 2 build").

    python3 scripts/boundless_kit.py "Pokemon Boundless Black 2 (v1.1.1).nds" --version v1.1.1
    python3 scripts/boundless_kit.py ROM.nds --version v1.1.1 --add kits/official/boundless-black2
    python3 scripts/boundless_kit.py ROM.nds --version v1.1.1 --play SAVE.sav [--nds-dump native-capture/nds_dump/build/nds_dump]
    python3 scripts/boundless_kit.py --check "nds/Pokemon Boundless Black 2"*.nds

Every build moves the tables its added code keeps. This finds them all in the ROM, each exactly once and agreeing with the
rest of the cart, or says what it didn't find and writes nothing: the same search the app does by itself from 1.7.2
(BoundlessFinder.kt, whose comment says what each one is told by: change them together). It prints the [build.<name>]
tables over the closest build the app knows; --add puts them in a kit's kit.toml, one version up, and checks the kit. It
signs and publishes nothing.

--play runs the game headless (nds_dump) on a copy of v1.0's save (the Aspertia City lookout with Bianca,
test-fixtures' boundless_black2) with what was found: the field read, the Pokedex buffer, PC, FLY to Accumula Town, the
game's own ITCM code after both, and a wild battle on Route 1. --check compares the search with the app's own rows for
the builds it knows.
"""
import argparse
import hashlib
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import tomllib
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import port_nds  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
DATA = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data")

# BoundlessFinder.kt's and BoundlessBlack2.kt's constants.
CHART_BYTES, CHART_HASH, CHART_CRC = 324, 894036578, 0x0DB3259A
HASH_BASE = 16777619
FIRST_ITEM, LAST_ITEM = 639, 1178
NEW_ITEM_ICONS = 0x401
FIRST_MACHINE = (1024, 581)
PERSONALS, MOVES, ICON_SLACK = 1547, 920, 3
FIRST_NATIONAL, LAST_NATIONAL = 650, 1025
SAVE_CONTROL, GAME_SYSTEM = 0x0209A338, 0x021410F4
BUFFERS = (0x02208804, 0x02208904, 0x0220B680, 0x0220B3E8)   # dex header, dex data, the two flag banks (v1.0's)
SHIFT_REACH, MIN_REFS = 0x10000, 16
ITCM, ITCM_KEEP, ITCM_KEEP_LEN = 0x01FF8000, 0x01FFC000, 0x3000

ORDER = ("arm9Crc", "arm9Size", "arm9Offset", "chart", "newSpecies", "itemIconGaps", "itemIconGapCount", "newMachines",
         "machineCount", "machineStride", "itcmInArm9", "ramShift")
PLACES = ORDER[1:]
DECIMAL = {"itemIconGapCount", "machineCount", "machineStride"}
BASES = ("v1.0", "v1.0.8", "v1.0.9", "v1.0.10", "v1.1.0")   # kit_check.py's: the rows a kit may start from
KIT_ARM9_OFFSETS = (0x1D0DA000, 0x1D176000)                 # the two a kit's build can name (KitBoundless.kt)


class NotFound(Exception):
    pass


def u16(b, o):
    return struct.unpack_from("<H", b, o)[0]


def u32(b, o):
    return struct.unpack_from("<I", b, o)[0]


class Rom:
    """The cart, read a piece at a time (512 MB)."""

    def __init__(self, path):
        self.f = open(path, "rb")
        self.header = h = self.read(0, 0x200)
        if h[0xC:0x10] != b"IMWE" or h[:10] != b"POKEMON B2" or h[0x1E] != 0:
            raise NotFound(f"not Boundless Black 2 (code {h[0xC:0x10].decode('ascii', 'replace')}, not IMWE rev 0)")
        self.offset, self.ram, self.size = u32(h, 0x20), u32(h, 0x28), u32(h, 0x2C)
        self.stored = self.read(self.offset, self.size)
        cart = object.__new__(port_nds.Cart)
        cart.header = h
        self.arm9 = cart.arm9(self.read)[1]

    def read(self, off, n):
        self.f.seek(off)
        return self.f.read(n)

    def overlay(self, oid):
        e = self.read(u32(self.header, 0x50) + oid * 32, 32)
        start, end = struct.unpack("<2I", self.read(u32(self.header, 0x48) + u32(e, 0x18) * 8, 8))
        d = self.read(start, end - start)
        return u32(e, 4), port_nds.blz(d) if e[0x1F] & 1 else d

    def members(self, path):
        """How many members the archive at [path] has, by its head."""
        fnt = self.read(u32(self.header, 0x40), u32(self.header, 0x44))
        fid = 0xF000
        for name in path.strip("/").split("/"):
            e = (fid & 0xFFF) * 8
            p, here, found = u32(fnt, e), u16(fnt, e + 4), None
            while fnt[p]:
                n, is_dir = fnt[p] & 0x7F, fnt[p] & 0x80
                entry = fnt[p + 1:p + 1 + n].decode("latin1")
                p += 1 + n
                sub = u16(fnt, p) if is_dir else None
                p += 2 if is_dir else 0
                if entry == name:
                    found = sub if is_dir else here
                    break
                here += 0 if is_dir else 1
            if found is None:
                return None
            fid = found
        head = self.read(u32(self.read(u32(self.header, 0x48) + fid * 8, 4), 0), 0x1C)
        return u16(head, 0x18) if head[:4] == b"NARC" and head[0x10:0x14] == b"BTAF" else None


def one(found, what):
    if len(found) != 1:
        raise NotFound(f"{what}: {len(found)} places" + (f" ({', '.join(map(hex, found[:5]))})" if found else ""))
    return found[0]


def charts(d):
    top = pow(HASH_BASE, CHART_BYTES, 1 << 32)
    h, out = 0, []
    for i, b in enumerate(d):
        h = h * HASH_BASE + b - (d[i - CHART_BYTES] * top if i >= CHART_BYTES else 0) & 0xFFFFFFFF
        if h == CHART_HASH:
            at = i - CHART_BYTES + 1
            if at >= 0 and zlib.crc32(d[at:at + CHART_BYTES]) == CHART_CRC:
                out.append(at)
    return out


def species_words(d):
    n, out = LAST_NATIONAL - FIRST_NATIONAL + 1, []
    for align in (0, 1):
        v = [(w & 0x3FFF) - FIRST_NATIONAL for w in struct.unpack_from(f"<{(len(d) - align) // 2}H", d, align)]
        seen, distinct = [0] * n, 0
        for i, x in enumerate(v):
            if 0 <= x < n:
                distinct += seen[x] == 0
                seen[x] += 1
            if i >= n and 0 <= v[i - n] < n:
                seen[v[i - n]] -= 1
                distinct -= seen[v[i - n]] == 0
            if distinct == n:
                out.append(align + (i - n + 1) * 2)
    return out


def item_gaps(d):
    runs = []
    for align in (0, 1):
        v = struct.unpack_from(f"<{(len(d) - align) // 2}H", d, align)
        start = None
        for i, x in enumerate(v + (0,)):
            if start is not None and not (FIRST_ITEM <= x <= LAST_ITEM and x > v[i - 1]):
                runs.append((i - start, align + start * 2))
                start = None
            if start is None and FIRST_ITEM <= x <= LAST_ITEM:
                start = i
    runs.sort(reverse=True)
    if not runs or (len(runs) > 1 and runs[0][0] == runs[1][0]):
        raise NotFound("the items without an icon: no list longer than the others")
    n, at = runs[0]
    if at + n * 2 + 2 <= len(d) and LAST_ITEM < u16(d, at + n * 2) <= LAST_ITEM + 0x400:
        raise NotFound(f"the items without an icon go on past item {LAST_ITEM}: the build added items")
    return at, n


def machine_lists(d):
    """Every list that starts with the first added machine's record, (offset, records, stride): rising item ids, then past
    HM07 (the last added item) the machines an add-on put after it, going on from the last TM."""
    out, at = [], -1
    while (at := d.find(struct.pack("<2H", *FIRST_MACHINE), at + 1)) >= 0:
        stride = next((k for k in range(4, 17, 2) if at + k + 2 <= len(d) and u16(d, at + k) == FIRST_MACHINE[0] + 1), None)
        if stride is None:
            continue
        n, last, hm = 1, FIRST_MACHINE[0], False
        while at + n * stride + 4 <= len(d):
            item, move = struct.unpack_from("<2H", d, at + n * stride)
            if not (item == last + 1 if hm else last < item <= LAST_ITEM) or not 0 < move < MOVES:
                break
            if item == LAST_ITEM:
                hm = True
            else:
                last = item
            n += 1
        out.append((at, n, stride))
    return out


def blocks(d, ram):
    """The autoload list's blocks: (RAM address, size, where it sits in the unpacked ARM9)."""
    for o in range(0, 0x1000, 4):
        params = u32(d, o)
        if not ram < params < ram + len(d) - 0x20:
            continue
        start, end, first = struct.unpack_from("<3I", d, params - ram)
        if not (ram < start < end <= ram + len(d) and ram < first <= start and (end - start) % 16 == 0 and end - start < 0x400):
            continue
        out, at = [], first - ram
        for e in range(start - ram, end - ram, 16):
            address, size = struct.unpack_from("<2I", d, e)
            out.append((address, size, at))
            at += size
        return out
    return []


def itcm_image(loaded):
    for address, size, at in loaded:
        if ITCM <= address <= ITCM_KEEP and address + size >= ITCM_KEEP + ITCM_KEEP_LEN:
            return at - (address - ITCM)
    raise NotFound("no ITCM block over the PC and FLY jobs' window")


def machines(d, words, loaded):
    """The machine list the code reads: the only one it points at (an add-on leaves the hack's own beside its longer copy)."""
    lists = machine_lists(d)
    at = {address + a - start: (a, n, k) for a, n, k in lists for address, size, start in loaded if start <= a < start + size}
    read = [v for ram, v in at.items() if ram in words]
    if len(read) != 1:
        raise NotFound(f"the added machines: {len(lists)} lists, the code points at {len(read)}")
    return read[0]


def ram_shift(words):
    refs = {}
    for w in words:
        refs[w] = refs.get(w, 0) + 1
    found = [(s, sum(refs[b + s] for b in BUFFERS)) for s in range(-SHIFT_REACH, SHIFT_REACH + 1, 4)
             if all(b + s in refs for b in BUFFERS)]
    if len(found) != 1 or found[0][1] < MIN_REFS:
        raise NotFound(f"the buffers: {len(found)} shifts {found[:4]}")
    return found[0][0]


def find(rom):
    d = rom.arm9
    for path, want, what in (("/a/0/1/6", PERSONALS, "species and forms"), ("/a/0/2/4", LAST_ITEM + 1, "items"), ("/a/0/2/1", MOVES, "moves")):
        if (n := rom.members(path)) != want:
            raise NotFound(f"{n} {what} in {path}, not {want}: the build added some, which the app's code must learn first")
    words = struct.unpack_from(f"<{len(d) // 4}I", d)
    for g in (SAVE_CONTROL, GAME_SYSTEM):
        if g not in words:
            raise NotFound(f"the code doesn't name Black 2's {g:08X}")
    out = {"arm9Crc": zlib.crc32(rom.stored), "arm9Size": rom.size, "arm9Offset": rom.offset,
           "chart": one(charts(d), "the type chart"), "newSpecies": one(species_words(d), "the species words")}
    out["itemIconGaps"], out["itemIconGapCount"] = item_gaps(d)
    icons = rom.members("/a/0/2/5") or 0
    fewest = NEW_ITEM_ICONS + 2 * (2 + LAST_ITEM - FIRST_ITEM + 1 - out["itemIconGapCount"])
    if not fewest <= icons <= fewest + ICON_SLACK:
        raise NotFound(f"{out['itemIconGapCount']} items without an icon, but {icons} members in /a/0/2/5 ({fewest} expected)")
    loaded = blocks(d, rom.ram)
    out["newMachines"], out["machineCount"], out["machineStride"] = machines(d, words, loaded)
    out["itcmInArm9"] = itcm_image(loaded)
    at = out["itcmInArm9"] + ITCM_KEEP - ITCM
    if not 0 <= at <= len(d) - ITCM_KEEP_LEN:
        raise NotFound("the ITCM image isn't in the ARM9")
    out["ramShift"] = ram_shift(words)
    return out


def calls_proven(rom):
    """The functions PC and FLY's jobs call, against retail Black 2's (DsRetailCodeGen.kt): the ones that differ."""
    src = re.sub(r'" \+\s*"', "", open(os.path.join(DATA, "DsRetailCodeGen.kt"), encoding="utf-8").read())
    cart = src[src.index('DsRetailCart("IREO", 0'):]
    off, modules = [], {-1: (rom.ram, rom.arm9)}
    for w in re.search(r'"CALLS" to "([^"]+)"', cart).group(1).split(","):
        binary, address, length, crc = (int(x, b) for x, b in zip(w.split(":"), (10, 16, 16, 16)))
        if binary not in modules:
            modules[binary] = rom.overlay(binary)
        ram, d = modules[binary]
        if zlib.crc32(d[address - ram:address - ram + length]) != crc:
            off.append(f"{address:08X} ({'ARM9' if binary < 0 else f'overlay {binary}'})")
    return off


def app_builds():
    """The app's own rows (BoundlessBlack2.kt's Build(...)s), by version."""
    src = open(os.path.join(DATA, "BoundlessBlack2.kt"), encoding="utf-8").read()
    out = {}
    for version, crc, rest in re.findall(r'= Build\("([^"]+)", \w+, (0x[0-9A-F]+)L,([^)]*)\)', src):
        b = {"arm9Crc": int(crc, 16), "arm9Size": 0x900A4, "arm9Offset": 0x1D0DA000, "machineCount": 25, "machineStride": 6, "crcFrom": 0}
        b.update({k: int(v.rstrip("L"), 0) for k, v in re.findall(r"(\w+) = (0x[0-9A-Fa-f]+L?|\d+L?)\b", rest)})
        out[version] = b
    return out


def known_as(rom, builds):
    return next((v for v, b in builds.items() if b["arm9Offset"] == rom.offset and b["arm9Size"] == rom.size and
                 zlib.crc32(rom.stored[b["crcFrom"]:]) == b["arm9Crc"]), None)


def number(k, v):
    return str(v) if k in DECIMAL else f"0x{v:08X}" if k == "arm9Crc" else f"0x{v:X}"


def tables(found, builds, name, version, crc32, sha1):
    base = min(BASES, key=lambda v: (sum(builds[v][k] != found[k] for k in PLACES), -BASES.index(v)))
    lines = [f"[build.{name}]", f"version = '{version}'", f"crc32 = '{crc32}'", f"sha1 = '{sha1}'", "",
             f"[build.{name}.boundless]", f"base = '{base}'"]
    lines += [f"{k} = {number(k, found[k])}" for k in ORDER if k == "arm9Crc" or builds[base][k] != found[k]]
    return "\n".join(lines) + "\n"


def hashes(path):
    crc, sha = 0, hashlib.sha1()
    with open(path, "rb") as f:
        while block := f.read(1 << 22):
            crc = zlib.crc32(block, crc)
            sha.update(block)
    return f"{crc:08x}", sha.hexdigest()


def add(kit_dir, text, name, crc32, rom):
    path = os.path.join(kit_dir, "kit.toml")
    src = open(path, encoding="utf-8").read()
    doc = tomllib.loads(src)
    if name in doc.get("build", {}):
        raise NotFound(f"{path} has a [build.{name}] already (--name another)")
    for n, b in doc.get("build", {}).items():
        if crc32 in ([b["crc32"]] if isinstance(b.get("crc32"), str) else b.get("crc32", [])):
            raise NotFound(f"{path}'s [build.{n}] is this ROM")
    version = doc["kit"]["version"]
    head, n = re.subn(r"(?m)^version = \d+$", f"version = {version + 1}", src, count=1)
    if n != 1:
        raise NotFound(f"no `version = {version}` line in {path}")
    open(path, "w", encoding="utf-8").write(head.rstrip("\n") + "\n\n" + text)
    official = doc["kit"]["id"].startswith("official.")
    check = [sys.executable, os.path.join(ROOT, "scripts/kit_check.py"), kit_dir, "--rom", rom] + (["--official"] if official else [])
    if subprocess.run(check).returncode:
        open(path, "w", encoding="utf-8").write(src)
        raise NotFound("kit_check.py refused the kit: kit.toml put back as it was")
    print(f"{path}: [build.{name}] added, version {version + 1}.")
    if official:   # (signed and published by hand, with the owner's key)
        print("Next, by its owner: scripts/publish_kits.py --upload (signs it), then scripts/kits_catalog.py.")


# --play's way from the title to v1.0's save's field, then the checks. The player stands on the Aspertia City lookout.
BOOT = "wait 600\n" + "hold START 3\nwait 30\nhold A 3\nwait 150\n" * 8 + "wait 60\n" + "hold A 4\nwait 100\n" * 5
TO_GRASS = "hold LEFT 60\nwait 5\n" + "hold DOWN 120\nwait 5\n" * 3 + "hold DOWN 30\n"


def play(rom_path, save, nds_dump, found, rom):
    """Runs the game on a copy of [save] with what was found. Returns whether every check passed."""
    if not os.access(nds_dump, os.X_OK):
        raise NotFound(f"no nds_dump at {nds_dump} (native-capture/nds_dump/README.md builds it)")
    at = found["itcmInArm9"] + ITCM_KEEP - ITCM
    window = rom.arm9[at:at + ITCM_KEEP_LEN]
    with tempfile.TemporaryDirectory() as t:
        shutil.copy(save, os.path.join(t, "game.sav"))   # nds_dump writes the game's saves back: never the player's own
        open(os.path.join(t, "itcm.bin"), "wb").write(window)
        for n in ("field", "pc", "fly"):
            os.mkdir(os.path.join(t, n))
        script = (f"kitarm9 0x{found['arm9Size']:X} 0x{found['arm9Offset']:X}\nitcmkeep itcm.bin 0x{ITCM_KEEP:X}\n" + BOOT +
                  "fieldinfo\ndump field\nsavestate f.st\naction 1\nwait 200\ndump pc\nloadstate f.st\nwait 10\naction 2\nwait 10\n"
                  "action 3 0 397\nwait 900\nfieldinfo\ndump fly\n" + TO_GRASS + "hold UP 32\nhold DOWN 32\n" * 20 + "wait 900\nfieldinfo\n")
        r = subprocess.run([os.path.abspath(nds_dump), os.path.abspath(rom_path), "game.sav"], input=script, text=True, cwd=t,
                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        info = [line for line in r.stdout.splitlines() if line.startswith("fieldinfo")]

        def ran(action):
            return re.search(rf"^action {action}: job \d+ ran", r.stdout, re.M) is not None

        def kept(d):
            return open(os.path.join(t, d, "itcm.bin"), "rb").read()[ITCM_KEEP - ITCM:][:ITCM_KEEP_LEN] == window

        header = BUFFERS[0] + found["ramShift"] - 0x02000000
        main = open(os.path.join(t, "field", "mainram.bin"), "rb").read() if os.path.exists(os.path.join(t, "field", "mainram.bin")) else b""
        free = [" overlay 36 " in line and " event 00000000 " in line for line in info]
        checks = [
            ("the field, free", free[:1] == [True]),
            ("the Pokedex's buffer where the search put it", main[header:header + 8] == b"B2DEXEXT"),
            ("PC anywhere", ran(1)),
            ("FLY (its check, then to Accumula Town)", ran(2) and ran(3) and free[1:2] == [True]),
            ("the game's own ITCM code after both", bool(main) and kept("field") and kept("pc") and kept("fly")),
            ("a wild battle on Route 1", len(info) > 2 and " overlay 167 " in info[2] and " battle 3 " in info[2]),
        ]
        for what, ok in checks:
            print(f"  {'ok  ' if ok else 'FAIL'} {what}")
        if not all(ok for _, ok in checks):
            print("\n".join(r.stdout.splitlines()[-14:]))
        return all(ok for _, ok in checks)


def check(paths):
    builds, bad = app_builds(), 0
    for p in paths:
        try:
            rom = Rom(p)
            found = find(rom)
            name = known_as(rom, builds)
            if name is None:
                said = "a build the app has no row for, found: " + ", ".join(f"{k} {number(k, found[k])}" for k in PLACES)
            else:
                off = [f"{k} {number(k, found[k])}, not {number(k, builds[name][k])}" for k in PLACES if found[k] != builds[name][k]]
                said = f"{name}: " + ("every value the app's own" if not off else "; ".join(off))
                bad += bool(off)
            calls = calls_proven(rom)
            said += "; PC and FLY's functions " + ("changed: " + ", ".join(calls) if calls else "are Black 2's")
        except NotFound as e:
            said, bad = f"NOT FOUND: {e}", bad + 1
        print(f"{os.path.basename(p)}: {said}")
    return bad


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("rom", nargs="+")
    ap.add_argument("--version", help="the build's version as the hack names it: v1.1.1")
    ap.add_argument("--name", help="its [build.<name>] (else from --version)")
    ap.add_argument("--add", metavar="KIT_DIR", help="put it in this kit's kit.toml")
    ap.add_argument("--play", metavar="SAVE", help="v1.0's save: run the game headless on a copy of it first")
    ap.add_argument("--nds-dump", default=os.path.join(ROOT, "native-capture/nds_dump/build/nds_dump"))
    ap.add_argument("--check", action="store_true", help="compare the search with the app's own rows")
    a = ap.parse_args()
    if a.check:
        sys.exit(1 if check(a.rom) else 0)
    if len(a.rom) != 1 or not a.version:
        ap.error("one ROM and its --version")
    path, name = a.rom[0], a.name or re.sub(r"[^a-z0-9]+", "", a.version.lower())
    if not re.fullmatch(r"[a-z0-9_-]{1,32}", name):
        ap.error("--name is a-z, 0-9, _ and -, 32 at most")
    if "'" in a.version or "\n" in a.version:
        ap.error("--version can't hold a quote or a line break")
    try:
        rom, builds = Rom(path), app_builds()
        if (known := known_as(rom, builds)) is not None:
            print(f"The app reads this ROM by itself: its code is {known}'s. No kit needed (from the release that has that build).")
            return
        found = find(rom)
        if a.play and not play(path, a.play, a.nds_dump, found, rom):
            raise NotFound("the game didn't play as expected")
        if found["arm9Offset"] not in KIT_ARM9_OFFSETS:
            raise NotFound(f"its ARM9 is at 0x{found['arm9Offset']:X}, which no kit can name (1.7.1 takes it at two places only). "
                           "PokeDaisy 1.7.2 reads this build by itself")
        if found["ramShift"] < 0:
            raise NotFound("its buffers moved below v1.0's, which no kit can say. PokeDaisy 1.7.2 reads this build by itself")
        calls = calls_proven(rom)
        text = tables(found, builds, name, a.version, *hashes(path))
        print(text, flush=True)
        if calls:
            print(f"Careful: PC and FLY's functions changed at {', '.join(calls)}. A kit can't turn them off: try both "
                  "(--play) before you publish.\n")
        if a.add:
            add(a.add, text, name, re.search(r"crc32 = '(\w+)'", text).group(1), path)
    except NotFound as e:
        sys.exit(f"No kit: {e}.")


if __name__ == "__main__":
    main()
