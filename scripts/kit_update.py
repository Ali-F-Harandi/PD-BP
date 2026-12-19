#!/usr/bin/env python3
"""A game kit for a new build of its game (docs/game-kits/README.md): follows every address of the kit from the build it
was made for into the new one, and writes the new build into the kit as [build.<name>].

    python3 scripts/kit_update.py <kit folder> --old <the ROM the kit is for> --new <the new ROM> --version "1.2"
                                  [--name v1-2] [--out <folder>]

Each address is found by the code that loads it in both ROMs (scripts/kit_move.py): the RAM a rebuild moved, the ROM
tables, the functions PC / FLY / USE call (their CRC32s worked out again) and the places in [features]. Only what moved
is written. What it can't find it lists and leaves as a comment in the kit, to find by hand. What isn't an address
(counts, offsets inside a record or the save) stays as it was, so a build that changed its save or grew a table needs
those looked at. The kit's version goes up by one, and kit_check.py runs on it. The kit's old builds stay in it.

    python3 scripts/kit_update.py --check [<gba ROM dir>]   how it does on builds the app already knows both of

Everything found is a claim: play the new build with the kit before you share it.
"""
import argparse
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_gamedata as g  # noqa: E402
import kit_check  # noqa: E402
import kit_move  # noqa: E402
import kit_rom  # noqa: E402

# Config fields that hold a routine's address (the rest hold tables or RAM), besides the tables in FIELD_FUNCTIONS.
ROUTINES = {"handleInputChooseAction", "handleInputChooseMove", "completeWhenChoseItem", "waitForMonSelection",
            "handleInputChooseTarget", "summaryMainCb", "toHealLocation", "toMapWarp", "returnToField", "setFlyWarpDestination"}
ROUTINES |= {"useFuncs"} | {f for fns in kit_check.FIELD_FUNCTIONS.values() if fns for f in fns}


def is_address(v):
    return isinstance(v, int) and not isinstance(v, bool) and (kit_rom.is_ram(v) or kit_move.is_rom(v))


def spelled(v):
    """A layout gamedata writes as Kotlin (EvoLayout(EvoScheme.X, table = 0x...L, perMon = 8)), as a kit spells it out."""
    m = re.fullmatch(r"EvoLayout\(EvoScheme\.(\w+)((?:, \w+ = \(?\w+\)?)*)\)", v["kotlin"]) if isinstance(v, dict) and "kotlin" in v else None
    if not m:
        return v
    return {"scheme": m.group(1), **{k: int(n.strip("()").rstrip("L"), 0) for k, n in re.findall(r", (\w+) = (\(?\w+\)?)", m.group(2))}}


def hexa(v):
    return f"0x{v:08X}"


DATA = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data")
UNKNOWN = object()


class Kotlin:
    """The records the app still writes by hand in Kotlin (`val X = Y.copy(a = 0x...L, pc = PcFns(...))`): their fields."""

    def __init__(self):
        self.vals, self.params = {}, {}
        for n in sorted(os.listdir(DATA)):
            if n.endswith(".kt") and not n.endswith("ConfigsGen.kt"):
                text = re.sub(r"//[^\n]*|/\*.*?\*/", "", open(os.path.join(DATA, n), encoding="utf-8").read(), flags=re.S)
                for m in re.finditer(r"(?m)^(?:internal |private )?val ([A-Z][A-Z0-9_]+)(?:: \w+\??)? = ([A-Z]\w*)(\.copy)?\(", text):
                    self.vals[m.group(1)] = (text, m.start(2))
                for m in re.finditer(r"(?m)^(?:internal )?(?:data )?class (\w+)\(", text):
                    body = text[m.end():g.match_paren(text, m.end() - 1) - 1]
                    self.params[m.group(1)] = re.findall(r"(?m)(?:^|,)\s*(?:val|var) (\w+):", body)

    @staticmethod
    def split(body):
        out, depth, start = [], 0, 0
        for i, c in enumerate(body):
            depth += c in "([{"
            depth -= c in ")]}"
            if c == "," and depth == 0:
                out.append(body[start:i])
                start = i + 1
        return [a.strip() for a in out + [body[start:]] if a.strip()]

    def call(self, text, at):
        """(head, the arguments' text) of the call at [at]."""
        o = text.index("(", at)
        return text[at:o], text[o + 1:g.match_paren(text, o) - 1]

    def value(self, v):
        n = re.fullmatch(r"-?(0x[0-9A-Fa-f_]+|\d+)L?", v)
        if n:
            return int(v.rstrip("L").replace("_", ""), 0)
        if v in ("true", "false"):
            return v == "true"
        if v == "null":
            return "none"
        if re.match(r"(listOf|setOf)\(", v):
            items = [self.value(x) for x in self.split(self.call(v, 0)[1])]
            return UNKNOWN if UNKNOWN in items else items
        if v.startswith("EvoLayout("):
            s = spelled({"kotlin": v})
            return UNKNOWN if "kotlin" in s else s
        if v in self.vals:
            return self.record(v)
        if re.match(r"[A-Z]\w*(\.copy)?\(", v):
            return self.fields(*self.call(v, 0))
        return UNKNOWN

    def fields(self, head, body):
        out = self.record(head[:-5]) if head.endswith(".copy") else {}
        if not isinstance(out, dict):
            out = {}
        for i, a in enumerate(self.split(body)):
            m = re.match(r"(\w+) = (.*)$", a, re.S)
            named = self.params.get(head, [])
            if not m and i >= len(named):
                continue
            k, v = (m.group(1), self.value(m.group(2))) if m else (named[i], self.value(a))
            for x in [x for x in out if x == k or x.startswith(k + ".")]:
                del out[x]
            if isinstance(v, dict) and "scheme" not in v:
                out.update({f"{k}.{x}": y for x, y in v.items()})
            elif v is not UNKNOWN:
                out[k] = v
        return out

    def record(self, name):
        if name not in self.vals:
            return None
        text, at = self.vals[name]
        return self.fields(*self.call(text, at))


class Values:
    """A config's fields with everything they inherit, flat: 'pokedex.entries' -> value."""

    def __init__(self):
        self.configs = g.load_configs(g.load_schema(g.CONFIG_SCHEMA))
        self.records = g.load_records()
        self.kotlin = Kotlin()

    def record(self, v):
        """A record's fields (a name in gamedata/gen3/records/, or one spelled out); None when [v] isn't one."""
        if isinstance(v, str) and re.fullmatch(r"[A-Z][A-Z0-9_]+", v):
            # One the app writes in Kotlin, with what gamedata's copy of it adds (a val's own arithmetic).
            r = self.kotlin.record(v)
            if r:
                t = self.records.get(v)
                return {**(self.over(self.record(t["base"]) if t["base"] else {}, t["entries"]) if t else {}), **r}
        if isinstance(v, str) and v in self.records:
            base, entries = self.records[v]["base"], self.records[v]["entries"]
        elif isinstance(v, dict) and "record" in v:
            base, entries = v["base"], v["entries"]
        else:
            return None
        return self.over(self.record(base) if base else {}, entries)

    def over(self, flat, entries):
        out = dict(flat or {})
        for name, value, *_ in entries:
            for k in [k for k in out if k == name or k.startswith(name + ".")]:
                del out[k]
            r = self.record(value)
            if r is None:
                out[name] = spelled(value)
            else:
                out.update({f"{name}.{k}": x for k, x in r.items()})
        return out

    def config(self, key):
        c = self.configs[key]
        return self.over(self.config(c["base"]) if c["base"] else {}, c["entries"])

    def raw(self, key, field):
        """What a config (or the nearest it builds on) sets [field] to, as written; None when none does."""
        c = self.configs[key]
        while c:
            for name, value, *_ in c["entries"]:
                if name == field:
                    return value
            c = self.configs[c["base"]] if c["base"] else None
        return None

    def named(self, name):
        """Whether a kit can name this record (one the app has that isn't a blocked game's)."""
        return name in self.records or name in self.kotlin.vals

    def kit(self, by, root, start):
        """The kit's [config] (or a build's, on [start]) with its sub-tables."""
        out = dict(start)
        for name in sorted(n for n in by if n == root or n.startswith(root + ".")):
            path = name[len(root) + 1:]
            pre = path + "." if path else ""
            for k, (v, *_rest) in by[name].items():
                if k == "base" and not path:
                    continue
                if k == "base":
                    v, full = v, path
                else:
                    full = pre + k
                for x in [x for x in out if x == full or x.startswith(full + ".")]:
                    del out[x]
                r = self.record(v)
                if r is None:
                    out[full] = spelled(v)
                else:
                    out.update({f"{full}.{x}": y for x, y in r.items()})
        return out


class Update:
    def __init__(self, old, new):
        self.old, self.new, self.mover = old, new, kit_move.Mover(old, new)
        self.report, self.missing = [], []
        self.found = kit_rom.find_globals(new)

    def move(self, name, v):
        leaf = name.rsplit(".", 1)[-1]
        # RAM no game uses, where the app writes what it hands a call: still free when nothing in the new ROM points at it.
        if leaf in ("scratch", "script") and kit_rom.is_ram(v):
            if not any(v <= w < v + 12 for w in self.mover.new.ram):
                return v
            self.missing.append((name, v, "the new build uses that RAM"))
            self.report.append(f"  ?  {name} {hexa(v)}: the new build uses that RAM")
            return None
        # A RAM global the app's own search knows in the new ROM: both must agree, else it isn't taken.
        n, how = self.mover.move(v, code=leaf in ROUTINES and kit_move.is_rom(v))
        seen = self.found.get(leaf) if "." not in name else None
        if seen and n is None:
            n, how = seen[0], "found by the code the mapped games share"
        elif seen and n != seen[0]:
            n, how = None, f"{how}, but the code the mapped games share has {hexa(seen[0])}"
        if n is None:
            self.missing.append((name, v, how))
            self.report.append(f"  ?  {name} {hexa(v)}: {how}")
        elif n != v:
            self.report.append(f"     {name} {hexa(v)} -> {hexa(n)} ({how})")
        return n

    def value(self, name, v):
        """[v] with its addresses followed: an address, an inline table of them, or itself."""
        if is_address(v):
            n = self.move(name, v)
            return v if n is None else n
        if isinstance(v, dict) and "record" not in v:
            return {k: self.value(f"{name}.{k}", x) for k, x in v.items()}
        if isinstance(v, list) and v and all(is_address(x) for x in v):
            xs = [self.move(name, x) for x in v]
            return v if None in xs else xs   # whole or not at all: never half the old build's
        return v

    def crcs(self, values):
        """codeCrcs of each [fieldItems] table in [values] (moved): worked out again where the new code differs only in
        what a rebuild moves; a routine that changed is reported, and its old CRC kept (so the app leaves it alone)."""
        out = {}
        for sub, key in (("fieldItems", "fieldItems"), ("fieldItems.party", "party"), ("fieldItems.pc", "pc"), ("fieldItems.fly", "fly"),
                         ("fieldItems.tm", "tm"), ("fieldItems.flash", "flash"), ("fieldItems.tradeEvo", "tradeEvo")):
            was = values["old"].get(f"{sub}.codeCrcs")
            if not isinstance(was, list):
                continue
            names = list(kit_check.FIELD_FUNCTIONS[key])
            if key == "fly":
                names += ["healWarp.toHealLocation", "healWarp.toMapWarp", "healWarp.returnToField"] \
                    if any(k.startswith(f"{sub}.healWarp.") for k in values["old"]) else ["setFlyWarpDestination"]
            # (name, old address, new one) of each function its CRCs cover; FLASH's callbacks are a list.
            used = []
            for n in names:
                o, w = values["old"].get(f"{sub}.{n}"), values["new"].get(f"{sub}.{n}")
                if isinstance(o, list) or isinstance(o, int) and (o or key in ("pc", "fly")):
                    used += [(n, x, y) for x, y in zip(o, w)] if isinstance(o, list) else [(n, o, w)]
            if len(used) != len(was):
                self.report.append(f"  ?  {sub}.codeCrcs: {len(was)} CRCs for {len(used)} functions: work them out by hand")
                continue
            now = []
            for (n, a, b), c in zip(used, was):
                real = kit_check.code_crc(self.new, b) if isinstance(b, int) else None
                if real != c and not self.mover.same_start(a, b, 16):
                    self.report.append(f"  ?  {sub}.{n}: its code changed in the new build: not used until checked")
                    self.missing.append((f"{sub}.{n}", b, "its code changed"))
                    real = c
                now.append(real)
            if now != was:
                out[f"{sub}.codeCrcs"] = now
        return out


def toml(v):
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, int):
        return hexa(v) if v >= 0x02000000 else getattr(v, "raw", None) or str(int(v))
    if isinstance(v, str):
        return f"'{v}'" if "'" not in v else '"' + v.replace("\\", "\\\\").replace('"', '\\"') + '"'
    if isinstance(v, list):
        crcs = v and all(isinstance(x, int) and x > 0xFFFF for x in v)
        return "[" + ", ".join(hexa(x) if crcs else toml(x) for x in v) + "]"
    return "{ " + ", ".join(f"{k} = {toml(x)}" for k, x in v.items()) + " }"


def wide_row(crc):
    """EXPAND's addresses of the ROM with this CRC32 ({pk_wide.h's name: address}), or None."""
    cpp = os.path.join(os.path.dirname(kit_check.PK_WIDE_H), "pk_wide_games.h")
    m = re.search(r"\{ 0x" + crc + r", \w+, \{ ([^}]*) \}", open(cpp, encoding="utf-8").read())
    if not m:
        return None
    text = open(kit_check.PK_WIDE_H, encoding="utf-8").read()
    names = re.findall(r"(?m)^\s+PK_WIDE_([A-Z0-9_]+),", "    PK_WIDE_VMAP" + text.split("enum {\n    PK_WIDE_VMAP", 1)[1].split("    PK_WIDE_ADDRS,", 1)[0])
    return dict(zip([n.lower() for n in names], (int(x, 16) for x in m.group(1).split(", "))))


def like(key, old, new, kid, title, author):
    """(a new kit's text, the Update): the game in ROM [new] read as the app's config [key], whose own ROM is [old]."""
    v = Values()
    if key not in v.configs or key in g.blocked_keys(v.configs):
        sys.exit(f"kit_draft: {key!r} isn't a config a kit can build on (gamedata/gen3/)")
    # The plain retail configs are what hacks build on: the _retail ones have the DEX, GUIDE and battle parts too.
    plain = key.removesuffix("_retail")
    if f"{plain}_retail" in v.configs:
        key = f"{plain}_retail"
    up = Update(open(old, "rb").read(), open(new, "rb").read())
    top = v.config(key)
    # The tables the app keeps beside a config, by the game's name: what a kit spells out in [config.fieldItems].
    names = {}
    if not any(k.startswith("fieldItems.") for k in top) and v.named(f"FIELD_ITEMS_{plain.upper()}"):
        names["fieldItems"] = f"FIELD_ITEMS_{plain.upper()}"
    if names or any(k.startswith("fieldItems.") for k in top):
        for sub, name in (("tm", "TM"), ("flash", "FLASH"), ("tradeEvo", "TRADE_EVO")):
            if v.named(f"{name}_{plain.upper()}"):
                names[f"fieldItems.{sub}"] = f"{name}_{plain.upper()}"
    was = dict(top)
    for path, name in names.items():
        was.update({f"{path}.{k}": x for k, x in v.record(name).items()})
    was = {k: x for k, x in was.items() if not k.startswith(("fieldItems.flight", "levelUpAll"))}
    now = {k: up.value(k, x) for k, x in was.items()}
    now.update(up.crcs({"old": was, "new": now}))
    for k in ("actionCursor", "moveCursor", "partyMenu", "enemyParty", "battlerPartyIndexes"):
        if k in up.found:
            now[k] = up.found[k][0]
    # A field table with a call that wasn't found never runs (its CRCs are checked): left out, with what it still needs.
    dropped, lost = {}, {}
    for name, *_ in up.missing:
        if name.startswith("fieldItems."):
            lost.setdefault(name.rpartition(".")[0].replace(".healWarp", "").replace(".withoutMove", ""), []).append(name)
    for table in ("fieldItems", "fieldItems.party", "fieldItems.pc", "fieldItems.fly", "fieldItems.tm", "fieldItems.flash", "fieldItems.tradeEvo"):
        need = [t for t in ("fieldItems", "fieldItems.party") if t in dropped and t != table and (t == "fieldItems" or table != "fieldItems.pc")]
        if any(k.startswith(table + ".") for k in now) and (table in lost or need):
            dropped[table] = list(dict.fromkeys(lost.get(table, []))) or [f"[config.{need[0]}] first"]
    for table in dropped:
        now = {k: x for k, x in now.items() if not k.startswith(table + ".")}
    bases = kit_check.allowed_names()[1]
    classes = {"": "FieldItemFns", "party": "PartyItemFns", "pc": "PcFns", "fly": "FlyFns", "tm": "TmFns", "flash": "FlashFns", "tradeEvo": "TradeEvoFns"}

    def may_name(table, name):
        """Whether a kit may write base = [name] for this table (a few of the app's records aren't a kit's to name)."""
        if not table.startswith("fieldItems"):
            return bool(name)
        return name in bases.get(f"kitBase{classes.get(table.partition('.')[2])}", ())

    # Each table starts from its record (base = its name): what differs from that is written.
    tables = {"": [(k, x) for k, x in now.items() if "." not in k and x != top.get(k)]}
    if any(k.startswith("levelUpAll.") for k in top) or top.get("levelUpAll") not in (None, g.NONE):
        tables[""].append(("levelUpAll", g.NONE))
    if "fieldItems" in dropped and any(k.startswith("fieldItems.") for k in top):
        tables[""].append(("fieldItems", g.NONE))
    records = sorted({k.split(".")[0] for k in now if "." in k})
    for field in records:
        raw = names.get(field) or v.raw(key, field)
        base = raw if isinstance(raw, str) else raw["base"] if isinstance(raw, dict) else None
        if not may_name(field, base):   # a table a kit can't name: every number of it is written
            base = None
        start = {f"{field}.{k}": x for k, x in (v.record(base) if base else {}).items()}
        mine = {k: x for k, x in now.items() if k.startswith(field + ".")}
        paths = sorted({k.rpartition(".")[0] for k in mine})
        out = {p: [] for p in paths}
        for p, name in names.items():
            if p.startswith(field + ".") and may_name(p, name):
                start.update({f"{p}.{k}": x for k, x in v.record(name).items()})
        for k, x in mine.items():
            if x != start.get(k):
                out[k.rpartition(".")[0]].append((k.rpartition(".")[2], x))
        if field == "fieldItems" and any(x != was[k] for k, x in mine.items()):
            if base:
                out[field].append(("flight", g.NONE))
        if field == "fieldItems" and base:
            out[field] += [(p.partition(".")[2], g.NONE) for p in dropped if p not in names and any(k.startswith(p + ".") for k in start)]
        if not any(out.values()) and field not in names:
            continue
        for p in paths:
            b = base if p == field else names.get(p) if may_name(p, names.get(p)) else None
            if out[p] or b:
                tables[p] = ([("base", b)] if b else []) + out[p]
    facts = kit_check.rom_facts(new)
    sha1s = list(dict.fromkeys([facts["sha1"], facts["game_sha1"]]))
    lines = ["format = 1", "", "[kit]", f"id = {toml(kid)}", f"name = {toml(title)}", f"author = {toml(author)}", "version = 1", "",
             "[game]", f"title = {toml(title)}", f"engine = '{'emerald' if facts['code'].startswith(('BPE', 'AXV', 'AXP')) else 'firered'}'",
             f"code = '{facts['code']}'", f"sha1 = {toml(sha1s[0] if len(sha1s) == 1 else sha1s)}", f"crc32 = '{facts['crc32']}'",
             f"size = {facts['size']}", "",
             f"# Drafted by scripts/kit_draft.py from {key}: each address followed into this ROM by the code that loads it. Check",
             "# every part in the game (PARTY, BAG, MAP, DEX, GUIDE, a battle). Names and counts are still that game's: [names]."]
    for table, need in dropped.items():
        lines.append(f"# Left out: [config.{table}], which still needs " + ", ".join(n.removeprefix(table + ".") for n in need))
    for name, at, how in up.missing:
        if any(name.startswith(t + ".") for t in dropped):
            continue
        lines.append(f"# Not found, find it by hand: {name}" + (f" ({key}'s: {hexa(at)})" if isinstance(at, int) else "") + f": {how}")
    for p in sorted(tables):
        lines += ([""] if p else []) + [f"[config{'.' + p if p else ''}]"] + ([f"base = '{key}'"] if not p else []) + \
            [f"{k} = {toml(x)}" for k, x in tables[p]]
    crc = kit_check.rom_facts(old)["crc32"]
    row = wide_row(crc)
    if row:
        moved, lost = {}, []
        for k in kit_check.wide_fields():
            if is_address(row.get(k)):
                n, _ = up.mover.move(row[k])
                (lost.append(k) if n is None else moved.update({k: n}) if n != row[k] else None)
        if lost:
            up.report.append(f"  ?  EXPAND: {', '.join(lost)} not found, so no [wide]")
        else:
            lines += ["", "# EXPAND and the field reads: walk through a town, a route and a cave with EXPAND on.", "[wide]", f"base = '{crc}'"] + \
                [f"{k} = {hexa(x)}" for k, x in moved.items()]
    return "\n".join(lines) + "\n", up


def which_build(by, facts):
    """The kit's table for the old ROM: 'game' or 'build.<name>'; None when the kit isn't for it."""
    for name, t in by.items():
        if name == "game" or re.fullmatch(r"build\.[a-z0-9_-]+", name):
            listed = lambda k: [x.lower() for x in ([t[k][0]] if isinstance(t.get(k, (None,))[0], str) else t.get(k, ([],))[0])]
            if {facts["sha1"], facts["game_sha1"]} & set(listed("sha1")) or facts["crc32"] in listed("crc32"):
                return name
    return None


def table_moved(up, by, name):
    """A [names] / [wide] / [map] / [features] table with its addresses followed: {key: value}, or None when nothing moved."""
    if name not in by:
        return None
    out, changed = {}, False
    short = name.rsplit(".", 1)[-1]
    for k, (v, *_) in by[name].items():
        if short == "features" and k != "off":
            places = []
            for p in (v if isinstance(v, list) else [v]):
                n, how = up.mover.move(p["at"], code=True)
                crc = kit_check.place_crc(up.new, n) if n is not None else None
                if crc is None:
                    up.missing.append((f"{name}.{k}", p["at"], how))
                    up.report.append(f"  ?  {name}.{k} {hexa(p['at'])}: {how}")
                    places.append(p)
                    continue
                places.append({"at": n, "crc32": f"{crc:08x}"})
            x = places if isinstance(v, list) else places[0]
        else:
            x = up.value(f"{short}.{k}", v)
        changed |= x != v
        out[k] = x
    return out if changed else None


def update(text, old, new, facts, version, build):
    """(the kit's text with the new build, the Update) for the kit in [text]."""
    import tempfile
    with tempfile.NamedTemporaryFile("w", suffix=".toml", delete=False, encoding="utf-8") as f:
        f.write(text)
    try:
        by = {t["name"]: {k: (v, line) for k, v, _, _, line in t["entries"]} for t in g.read_toml(f.name)}
    finally:
        os.unlink(f.name)
    if "config" not in by:
        sys.exit("kit_update: only a GBA kit with a [config] (a Boundless Black 2 build: scripts/boundless_kit.py)")
    source = which_build(by, kit_check.rom_facts(old))
    if source is None:
        sys.exit("kit_update: --old isn't a ROM this kit names")
    if which_build(by, facts):
        sys.exit("kit_update: the kit already names the new ROM")
    if f"build.{build}" in by:
        sys.exit(f"kit_update: the kit has a [build.{build}]: give another --name")
    up = Update(open(old, "rb").read(), open(new, "rb").read())
    v = Values()
    base = by["config"].get("base", (None,))[0]
    top = v.kit(by, "config", v.config(base) if base else {})
    was = v.kit(by, f"{source}.config", top) if source != "game" else top
    flight = [k for k in was if k.startswith("fieldItems.flight")]
    # A config's records a kit can't spell out (no `record` in the schema: LEVEL UP ALL's tables): the app's, by name.
    fields = g.load_schema(g.CONFIG_SCHEMA)["fields"]
    whole = [k for k in was if "." in k and "record" not in fields.get(k.split(".")[0], {}) ]
    now = {k: up.value(k, x) for k, x in was.items() if k not in flight and k not in whole}
    now.update(up.crcs({"old": was, "new": now}))
    if flight and any(now[k] != was[k] for k in now if k.startswith("fieldItems.")):
        now["fieldItems.flight"] = "none"   # FREE FLIGHT's addresses are never a kit's: off rather than the old build's
    elif flight:
        now.update({k: was[k] for k in flight})
    for field in {k.split(".")[0] for k in whole}:
        if any(is_address(was[k]) and up.mover.move(was[k])[0] != was[k] for k in whole if k.startswith(field + ".")):
            now[field] = "none"
            up.report.append(f"     {field}: off in the new build (it's the app's own, and a kit can't spell it out)")
    # The battle cursors, where the kit has none: the app takes only the ones it finds in the code itself.
    if all(k in up.found for k in ("actionCursor", "moveCursor")):
        now.update({k: up.found[k][0] for k in ("actionCursor", "moveCursor")})
    # A build's config goes on the kit's: what differs from that, in its own sub-tables.
    subs = {}
    for k, x in now.items():
        if x != top.get(k):
            path, _, leaf = k.rpartition(".")
            subs.setdefault(path, []).append((leaf, x))
    sha1s = list(dict.fromkeys([facts["sha1"], facts["game_sha1"]]))
    one = lambda xs: toml(xs[0] if len(xs) == 1 else xs)
    lines = ["", f"# Written by scripts/kit_update.py from the kit's {source.replace('build.', '')}. Check it in the game before sharing it.",
             f"[build.{build}]", f"version = {toml(version)}", f"sha1 = {one(sha1s)}", f"crc32 = '{facts['crc32']}'", f"size = {facts['size']}"]
    was_size = by["game"].get("size", (None,))[0]
    if was_size == facts["size"]:
        lines.pop()
    for name, at, how in up.missing:
        lines.append(f"# Not found, find it by hand: {name}" + (f" (was {hexa(at)})" if isinstance(at, int) else "") + f": {how}")
    for path in sorted(subs):
        lines += ["", f"[build.{build}.config{'.' + path if path else ''}]"] + [f"{k} = {toml(x)}" for k, x in subs[path]]
    for t in ("wide", "names", "features", "map"):
        own = f"{source}.{t}" if source != "game" and f"{source}.{t}" in by else t
        moved = table_moved(up, by, own)
        if moved is None and own != t:   # the old build's own table, unmoved: the new build isn't on the kit's
            moved = {k: x for k, (x, *_) in by[own].items()}
        if moved is not None:
            counts = [k for k in moved if k.endswith("Count")]
            if counts:
                up.report.append(f"     {', '.join(counts)}: the old build's. Raise them if the new one added any")
            lines += [""] + (["# Counts are the old build's: raise them if this one added any."] if counts else []) + [f"[build.{build}.{t}]"] + [f"{k} = {toml(x)}" for k, x in moved.items()]
    if source != "game" and f"{source}.battle" in by:
        lines += ["", f"[build.{build}.battle]"] + [f"{k} = {toml(x)}" for k, (x, *_) in by[f"{source}.battle"].items()]
    text = re.sub(r"(?ms)(^\[kit\]\n.*?^version\s*=\s*)(\d+)", lambda m: m.group(1) + str(int(m.group(2)) + 1), text, count=1)
    return text.rstrip("\n") + "\n" + "\n".join(lines) + "\n", up


# Builds the app has both configs of, by their ROM's name: the older one's addresses followed must be the newer one's.
PAIRS = [
    ("epsilon_emerald_v1_0_4", "Pokemon Epsilon Emerald (v1.0.4).gba", "epsilon_emerald_v1_0_5", "Pokemon Epsilon Emerald (v1.0.5).gba"),
    ("mariomon_v1_5_1", "Super Mariomon (v1.5.1 Anniversary).gba", "mariomon_v1_5_2", "Super Mariomon (v1.5.2 Anniversary).gba"),
    ("monomyth", "Pokemon Monomyth (v1.0).gba", "monomyth_v1_1", "Pokemon Monomyth (v1.1).gba"),
    ("monomyth_v1_1", "Pokemon Monomyth (v1.1).gba", "monomyth_v1_2", "Pokemon Monomyth (v1.2).gba"),
    ("soulgold_v1_2", "Pokemon SoulGold (v1.2).gba", "soulgold_v1_2_1", "Pokemon SoulGold (v1.2.1).gba"),
    ("elite_redux_v2_65_4_1b", "Pokemon Elite Redux (2.65.4.1b).gba", "elite_redux_v2_65_5_2b", "Pokemon Elite Redux (2.65.5.2b).gba"),
    ("journey", "Pokemon Journey (v1.0.3).gba", "journey_v1_0_4", "Pokemon Journey (v1.0.4).gba"),
    ("recharged_yellow_v1_9_4", "Pokemon Recharged Yellow (v1.9.4).gba", "recharged_yellow_v1_9_7", "Pokemon Recharged Yellow (v1.9.7).gba"),
    ("recharged_emerald_v2_2_5", "Pokemon Recharged Emerald (v2.2.5).gba", "recharged_emerald_v2_2_8", "Pokemon Recharged Emerald (v2.2.8).gba"),
    ("gen3_evolved", "Pokemon Generation 3 Evolved (v1.0.22).gba", "gen3_evolved_v1_0_26", "Pokemon Generation 3 Evolved (v1.0.26).gba"),
    ("amethyst", "Pokemon Amethyst (v1.3.0).gba", "amethyst_v1_4_1", "Pokemon Amethyst (v1.4.1).gba"),
    ("rhythm", "Pokemon Rhythm (v1.4.0).gba", "rhythm_v1_6_0", "Pokemon Rhythm (v1.6.0).gba"),
]
# Field tables of two builds (gamedata/gen3/records/): PC / FLY / USE ('' = the table itself), the TM screen, FLASH and
# trade evolutions, with their functions and codeCrcs. {B} stands for each side's ending of the records' names.
FIELD_PAIRS = [
    ("LEAFGREEN_REV0", "Pokemon - LeafGreen Version (USA).gba", "LEAFGREEN_REV1", "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba",
     {"": "FIELD_ITEMS_{B}", "tm": "TM_{B}", "flash": "FLASH_{B}", "tradeEvo": "TRADE_EVO_{B}"}),
    ("FIRERED_REV0", "Pokemon - FireRed Version (USA).gba", "FIRERED_REV1", "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba",
     {"tm": "TM_{B}", "flash": "FLASH_{B}"}),
    ("EMERALD", "Pokemon - Emerald Version (USA, Europe).gba", "EMERALD_LEGACY", "Pokemon Emerald Legacy (v1.1.4).gba",
     {"tm": "TM_{B}", "flash": "FLASH_{B}"}),
    ("RECHARGED_EMERALD_V2_2_5", "Pokemon Recharged Emerald (v2.2.5).gba", "RECHARGED_EMERALD_V2_2_8", "Pokemon Recharged Emerald (v2.2.8).gba",
     {"tm": "TM_{B}", "flash": "FLASH_{B}"}),
    ("SOULGOLD_V1_2", "Pokemon SoulGold (v1.2).gba", "SOULGOLD_V1_2_1", "Pokemon SoulGold (v1.2.1).gba", {"flash": "FLASH_{B}"}),
    ("IMPERIUM", "Pokemon Emerald Imperium (v1.3.1).gba", "LAZARUS", "Pokemon Lazarus (v2.0).gba", {"": "FIELD_ITEMS_{B}", "flash": "FLASH_{B}"}),
]


def check(rom_dir):
    v, right, missed, wrong, done = Values(), 0, 0, 0, 0
    for a, rom_a, b, rom_b, *records in PAIRS + FIELD_PAIRS:
        paths = [os.path.join(rom_dir, r) for r in (rom_a, rom_b)]
        if not all(os.path.isfile(p) for p in paths):
            print(f"{a} -> {b}: no ROM, skipped")
            continue
        done += 1
        up = Update(*(open(p, "rb").read() for p in paths))
        A, B = (v.config(x) if not records else {f"fieldItems.{sub + '.' if sub else ''}{k}": y for sub, name in records[0].items()
                                                  for k, y in v.record(name.replace("{B}", x)).items()} for x in (a, b))
        r = [0, 0, 0]
        for k, x in A.items():
            if ".flight." in k:
                continue
            for x, y in zip(*((z if isinstance(z, list) else list(z.values()) if isinstance(z, dict) else [z]) for z in (x, B.get(k)))):
                if not is_address(x) or not is_address(y):
                    continue
                n = up.move(k, x)
                r[0 if n == y else 1 if n is None else 2] += 1
                if n not in (None, y):
                    print(f"  WRONG {k} {hexa(x)}: {hexa(n)}, not {hexa(y)}")
        new = {k: up.value(k, x) for k, x in A.items()}
        crcs = up.crcs({"old": A, "new": new})
        for k in (k for k in A if k.endswith(".codeCrcs") and ".flight." not in k and isinstance(A[k], list) and isinstance(B.get(k), list)):
            # A routine it couldn't follow keeps its old CRC (the app then leaves it alone): not found, not wrong.
            if any(n not in (o, y) for n, o, y in zip(crcs.get(k, A[k]), A[k], B[k])):
                print(f"  WRONG {k}: {crcs.get(k, A[k])}, not {B[k]}")
                r[2] += 1
        right, missed, wrong = right + r[0], missed + r[1], wrong + r[2]
        print(f"{a} -> {b}: {r[0]} right, {r[1]} not found, {r[2]} wrong")
    print(f"kit_update: {right} right, {missed} not found, {wrong} wrong over {done} updates")
    sys.exit(1 if wrong else 0)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("kit", nargs="?", help="the kit's folder")
    ap.add_argument("--old", help="the ROM the kit is for")
    ap.add_argument("--new", help="the new build's ROM")
    ap.add_argument("--version", help="the new build's version, as players know it")
    ap.add_argument("--name", help="the [build.<name>] to write (a-z, 0-9, - _); from the version when left out")
    ap.add_argument("--out", help="where to write the kit (its own folder when left out)")
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    if a.check:
        check(os.path.expanduser(a.kit or "~/Downloads/Game ROMs & Emulation/gba"))
    if not (a.kit and a.old and a.new and a.version):
        ap.error("give the kit, --old, --new and --version")
    name = a.name or re.sub(r"[^a-z0-9]+", "-", "v" + a.version.lower().lstrip("v")).strip("-")[:32]
    if not re.fullmatch(r"[a-z0-9_-]{1,32}", name):
        ap.error("--name is a-z, 0-9, - and _")
    path = os.path.join(a.kit, "kit.toml")
    facts = kit_check.rom_facts(a.new)
    if facts.get("ds"):
        sys.exit("kit_update: that's a DS cart (a Boundless Black 2 build: scripts/boundless_kit.py)")
    text, up = update(open(path, encoding="utf-8").read(), a.old, a.new, facts, a.version, name)
    out = a.out or a.kit
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, "kit.toml"), "w", encoding="utf-8") as f:
        f.write(text)
    print("\n".join(up.report) or "     nothing moved")
    print(f"kit_update: [build.{name}] written to {os.path.join(out, 'kit.toml')}: "
          f"{sum(1 for r in up.report if '->' in r)} moved, {len(up.missing)} to find by hand", flush=True)
    official = re.search(r"(?m)^id\s*=\s*['\"]official\.", text) is not None
    sys.exit(subprocess.run([sys.executable, os.path.join(os.path.dirname(os.path.abspath(__file__)), "kit_check.py"), out,
                             "--rom", a.new] + (["--official"] if official else [])).returncode)


if __name__ == "__main__":
    main()
