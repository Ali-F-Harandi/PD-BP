#!/usr/bin/env python3
"""Writes the per-game code every platform builds from gamedata/ (see gamedata/README.md).

gamedata/ is where every platform's per-game data comes from; this is the only thing that
reads it. It checks every file against the schemas in gamedata/schema/ (and each schema
against the Kotlin class it describes), resolves `base` / `from`, and writes:
  - the app's NativeConfigsGen.kt: one Kotlin val per config, comments included;
  - the app's GameDataRecordsGen.kt: the records and lists in gamedata/gen3/records/;
  - each target in gamedata/targets/: 3ds.toml -> the 3DS / Linux companion's
    3ds/core/pd_configs_gen.h (its struct pd_config per config).

    python3 scripts/gen_gamedata.py           # write
    python3 scripts/gen_gamedata.py --check   # exit 1 if the written file is stale (CI)
    python3 scripts/gen_gamedata.py --new-schema <name> <File.kt> <Class>
                                              # start a schema from a Kotlin data class
"""
import glob
import os
import re
import sys
import tomllib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
GAMEDATA = os.path.join(ROOT, "gamedata")
SCHEMAS = os.path.join(GAMEDATA, "schema")
DATA = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data")
KOTLIN_OUT = os.path.join(DATA, "NativeConfigsGen.kt")
RECORDS_OUT = os.path.join(DATA, "GameDataRecordsGen.kt")
KIT_OUT = os.path.join(DATA, "KitConfigsGen.kt")
RECORDS = os.path.join(GAMEDATA, "gen3", "records")
TARGETS = os.path.join(GAMEDATA, "targets")

SCHEMA_VERSION = 1
CONFIG_SCHEMA = "gen3_config"
GROUP_ORDER = ["retail", "ports", "hacks"]
RETAIL_ORDER = ["firered", "leafgreen", "emerald", "ruby_sapphire"]
BLOCKED_GAMES = "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/BlockedGames.kt"
BLOCKED_SHA1S = "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/Poller.kt"
BLOCKED_ROMS_MAX = 8  # pd_blocked.h's PD_BLOCKED_ROMS
META_KEYS = {"base", "private", "lazy", "port", "blocked"}
TYPES = {"long", "int", "bool", "char", "string", "item_descs", "int_range", "long_list", "int_list", "int_set",
         "long_set", "int_map", "ref"}
KOTLIN_TYPES = {"Long": "long", "Int": "int", "Boolean": "bool", "Char": "char", "String": "string",
                "ItemDescTable": "item_descs", "IntRange": "int_range"}
ITEM_DESC_FIELDS = {"preset": "string", "base": "long", "stride": "int", "descOff": "int", "idOff": "int",
                    "first": "int", "count": "int", "next": "item_descs"}
PRESETS = {"vanilla": "vanillaItems", "japanese": "japaneseItems"}
NONE = "none"  # a nullable field's null


class GameDataError(Exception):
    pass


def fail(where, msg):
    raise GameDataError(f"{where}: {msg}")


# --- a small TOML reader that keeps what tomllib drops: comments and how numbers were written ---

class RawInt(int):
    """An int that remembers its literal (hex stays hex in the Kotlin)."""

    def __new__(cls, value, raw):
        o = super().__new__(cls, value)
        o.raw = raw
        return o


VALUE_TOKEN = re.compile(r"""\s*(?:(?P<num>[+-]?(?:0x[0-9A-Fa-f_]+|[0-9][0-9_]*))
                         |(?P<bool>true|false)(?![\w])
                         |(?P<lit>'[^'\n]*')
                         |(?P<str>"(?:[^"\\\n]|\\.)*")
                         |(?P<open>[\[{]))""", re.X)


def parse_value(text, pos, where):
    m = VALUE_TOKEN.match(text, pos)
    if not m:
        fail(where, f"can't read a value at {text[pos:pos + 30]!r}")
    if m.group("num"):
        raw = m.group("num")
        return RawInt(int(raw.replace("_", ""), 0), raw), m.end()
    if m.group("bool"):
        return m.group("bool") == "true", m.end()
    if m.group("lit"):
        return m.group("lit")[1:-1], m.end()
    if m.group("str"):
        return tomllib.loads("v = " + m.group("str"))["v"], m.end()
    pos = m.end()
    if m.group("open") == "[":
        items = []
        while True:
            pos = skip_ws(text, pos)
            if text[pos] == "]":
                return items, pos + 1
            v, pos = parse_value(text, pos, where)
            items.append(v)
            pos = skip_ws(text, pos)
            if text[pos] == ",":
                pos += 1
    table = {}
    while True:
        pos = skip_ws(text, pos)
        if text[pos] == "}":
            return table, pos + 1
        k = re.compile(r"([A-Za-z0-9_-]+)\s*=").match(text, pos)
        if not k:
            fail(where, f"bad inline table near {text[pos:pos + 30]!r}")
        v, pos = parse_value(text, k.end(), where)
        table[k.group(1)] = v
        pos = skip_ws(text, pos)
        if text[pos] == ",":
            pos += 1


def skip_ws(text, pos):
    while pos < len(text) and text[pos] in " \t":
        pos += 1
    return pos


def read_toml(path):
    """[(table name, {lead, entries: [(key, value, lead, trail, line)], end, line})], checked against tomllib."""
    rel = os.path.relpath(path, ROOT)
    # tomllib is the authority on the syntax; this reader must agree with it (checked at the end).
    try:
        with open(path, "rb") as fh:
            official = tomllib.load(fh)
    except tomllib.TOMLDecodeError as e:
        fail(rel, f"not valid TOML: {e}")
    with open(path, encoding="utf-8") as fh:
        lines = fh.read().split("\n")
    tables = [{"name": "", "lead": [], "entries": [], "end": [], "line": 0}]
    groups = [[]]  # comment groups since the last key / header, split at blank lines

    def flush_end():
        tables[-1]["end"] += [c for g in groups for c in g]

    for n, line in enumerate(lines, 1):
        t = line.strip()
        where = f"{rel}:{n}"
        if not t:
            if groups[-1]:
                groups.append([])
            continue
        if t.startswith("#"):
            groups[-1].append(t[1:][1:] if t[1:2] == " " else t[1:])
            continue
        h = re.fullmatch(r"\[([A-Za-z0-9_.-]+)\]", t)
        if h:
            lead = groups.pop() if groups[-1] else []  # the comments right above a header are its own
            flush_end()
            tables.append({"name": h.group(1), "lead": lead, "entries": [], "end": [], "line": n})
            groups = [[]]
            continue
        k = re.match(r"([A-Za-z0-9_-]+)\s*=", t)
        if not k:
            fail(where, f"can't read {t!r}")
        value, pos = parse_value(t, k.end(), where)
        rest = t[pos:].strip()
        if rest and not rest.startswith("#"):
            fail(where, f"unexpected {rest!r} after the value")
        lead = []
        for g in groups:
            if g:
                lead += ([""] if lead else []) + g
        tables[-1]["entries"].append((k.group(1), value, lead, (rest[1:].strip() or None) if rest else None, n))
        groups = [[]]
    flush_end()
    mine = {}
    for tab in tables:
        node = mine
        for part in filter(None, tab["name"].split(".")):
            node = node.setdefault(part, {})
        for key, value, *_ in tab["entries"]:
            node[key] = value
    if official != mine:
        fail(rel, "this file uses TOML the generator doesn't read (keep to one `key = value` a line)")
    return tables


# --- Kotlin data classes ---

def skip_string(s, j):
    q = s[j]
    j += 1
    while s[j] != q:
        j += 2 if s[j] == "\\" else 1
    return j + 1


def match_paren(s, i):
    """s[i] opens a bracket; the index just past its match (comments and strings skipped)."""
    depth, j = 0, i
    while j < len(s):
        if s.startswith("//", j):
            j = s.index("\n", j)
            continue
        if s.startswith("/*", j):
            j = s.index("*/", j) + 2
            continue
        if s[j] in "\"'":
            j = skip_string(s, j)
            continue
        if s[j] in "([{":
            depth += 1
        elif s[j] in ")]}":
            depth -= 1
            if depth == 0:
                return j + 1
        j += 1
    raise ValueError("unbalanced")


def kotlin_class_fields(kt_file, cls):
    """[{name, kotlin, default, comments}] of a data class's constructor."""
    src = open(os.path.join(DATA, kt_file), encoding="utf-8").read()
    m = re.search(rf"^data class {cls}\(", src, re.M)
    if not m:
        raise GameDataError(f"no `data class {cls}(` in {kt_file}")
    body = src[m.end():match_paren(src, m.end() - 1) - 1]
    body = re.sub(r",[ \t]*val ", ",\nval ", body)  # one line, several fields (data class TrainerMonLayout(...))
    fields, comments, in_doc = [], [], False
    for line in body.split("\n"):
        t = line.strip()
        if in_doc or t.startswith("/*"):
            in_doc = not t.endswith("*/")
            text = re.sub(r"^/\*\*?|\*/$", "", t).strip()
            text = text[1:].strip() if text.startswith("*") else text
            if text:
                comments.append(text)
            continue
        if t.startswith("//"):
            comments.append(t[2:].strip())
            continue
        f = re.match(r"val (\w+): ([^=]+?)(?:\s*=\s*(.*?))?,?(?:\s*//\s*(.*))?$", t)
        if f:
            fields.append({"name": f.group(1), "kotlin": f.group(2).strip(), "default": f.group(3),
                           "comments": comments + ([f.group(4)] if f.group(4) else [])})
            comments = []
    return fields


def schema_type(kotlin):
    return KOTLIN_TYPES.get(kotlin.rstrip("?").split("<")[0], "ref")


def toml_default(kotlin_value, ftype):
    v = kotlin_value.strip()
    if ftype == "ref" and re.fullmatch(r"[A-Za-z_][\w.]*", v) and v != "null":
        return "'" + v + "'"
    if v == "null":
        return f"'{NONE}'"
    if re.fullmatch(r"-?(0x[0-9A-Fa-f_]+|[0-9][0-9_]*)L?", v):
        return v.rstrip("L")
    if v in ("true", "false"):
        return v
    if re.fullmatch(r"'.'", v) or re.fullmatch(r'"[^"\\\']*"', v):
        return "'" + v[1:-1] + "'"
    return "{ kotlin = '" + v.replace("'", "\\'") + "' }" if "'" not in v else '{ kotlin = "' + v + '" }'


def new_schema(name, kt_file, cls):
    out = [f"# {cls}'s fields ({kt_file}), checked against it by scripts/gen_gamedata.py.",
           "# type: long | int | bool | char | string | item_descs | int_range | long_list | int_list | int_set |",
           "# long_set | int_map | ref (a Kotlin val's name);",
           "# record names the schema of a value a config may spell out as a sub-table.",
           "", f"version = {SCHEMA_VERSION}", f"kotlin_class = '{cls}'", f"kotlin_file = '{kt_file}'"]
    for f in kotlin_class_fields(kt_file, cls):
        out.append("")
        out += [("# " + c).rstrip() for c in f["comments"]]
        out += [f"[field.{f['name']}]", f"kotlin = '{f['kotlin']}'", f"type = '{schema_type(f['kotlin'])}'"]
        if f["default"] is not None:
            out.append(f"default = {toml_default(f['default'], schema_type(f['kotlin']))}")
    path = os.path.join(SCHEMAS, name + ".toml")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out) + "\n")
    print(f"gen_gamedata: wrote {os.path.relpath(path, ROOT)}")


# --- schemas ---

_schemas = {}


def load_schema(name):
    """A schema's fields: {name: {kotlin, type, nullable, required, record?}}, with its records loaded too."""
    if name in _schemas:
        return _schemas[name]
    path = os.path.join(SCHEMAS, name + ".toml")
    rel = os.path.relpath(path, ROOT)
    if not os.path.exists(path):
        raise GameDataError(f"no schema {rel}")
    tables = read_toml(path)
    top = dict((k, v) for k, v, *_ in tables[0]["entries"])
    if top.get("version") != SCHEMA_VERSION:
        fail(rel, f"schema version {top.get('version')}, this generator reads {SCHEMA_VERSION}")
    fields = {}
    for tab in tables[1:]:
        if not tab["name"].startswith("field."):
            fail(f"{rel}:{tab['line']}", f"unexpected table [{tab['name']}]")
        f = dict((k, v) for k, v, *_ in tab["entries"])
        if f.get("type") not in TYPES:
            fail(f"{rel}:{tab['line']}", f"type {f.get('type')!r} isn't one of {sorted(TYPES)}")
        f["nullable"] = f["kotlin"].endswith("?")
        f["required"] = "default" not in f
        fields[tab["name"][len("field."):]] = f
    schema = {"name": name, "class": top["kotlin_class"], "fields": fields}
    _schemas[name] = schema
    try:
        kotlin = {f["name"]: f["kotlin"] for f in kotlin_class_fields(top["kotlin_file"], top["kotlin_class"])}
    except GameDataError as e:
        fail(rel, str(e))
    for f in kotlin.keys() - fields.keys():
        fail(rel, f"{top['kotlin_class']} has `{f}` but the schema doesn't")
    for f in fields.keys() - kotlin.keys():
        fail(rel, f"the schema has `{f}` but {top['kotlin_class']} doesn't")
    for f, ktype in kotlin.items():
        if fields[f]["kotlin"] != ktype:
            fail(rel, f"`{f}` is {ktype} in {top['kotlin_class']}, {fields[f]['kotlin']} in the schema")
    for f in fields.values():
        if "record" in f:
            load_schema(f["record"])
    return schema


# --- configs ---

def file_rank(path):
    rel = os.path.relpath(path, os.path.join(GAMEDATA, "gen3"))
    group, name = rel.split(os.sep)[0], os.path.splitext(os.path.basename(rel))[0]
    g = GROUP_ORDER.index(group) if group in GROUP_ORDER else len(GROUP_ORDER)
    return (g, RETAIL_ORDER.index(name) if group == "retail" and name in RETAIL_ORDER else len(RETAIL_ORDER), rel)


def load_configs(schema):
    configs = {}
    # area_maps.toml is AREA maps' rows by ROM CRC32, scripts/gen_area_maps.py's, not configs.
    paths = [p for p in glob.glob(os.path.join(GAMEDATA, "gen3", "**", "*.toml"), recursive=True)
             if not p.startswith(RECORDS + os.sep) and os.path.basename(p) != "area_maps.toml"]
    for path in sorted(paths, key=file_rank):
        rel = os.path.relpath(path, ROOT)
        tables = read_toml(path)
        if tables[0]["entries"]:
            fail(f"{rel}:{tables[0]['entries'][0][4]}", "keys before the first [config.*]")
        for i, tab in enumerate(tables[1:]):
            where = f"{rel}:{tab['line']}"
            m = re.fullmatch(r"config\.([a-z0-9_]+)((?:\.\w+)*)", tab["name"])
            if not m:
                fail(where, f"[{tab['name']}] isn't [config.<lower_snake_name>] or a record of one")
            key, path_parts = m.group(1), [p for p in m.group(2).split(".") if p]
            if path_parts:
                if key not in configs or configs[key]["file"] != rel:
                    fail(where, f"[{tab['name']}] must follow [config.{key}] in the same file")
                add_record(configs[key], path_parts, tab, schema, rel)
                continue
            if key in configs:
                fail(where, f"config {key} is also in {configs[key]['file']}")
            meta, entries = {}, []
            for e in tab["entries"]:
                (meta.__setitem__(e[0], e[1]) if e[0] in META_KEYS else entries.append(e))
            check_entries(entries, schema, rel)
            configs[key] = {"key": key, "file": rel, "rank": (file_rank(path), i), "where": where,
                            "lead": tab["lead"], "entries": entries, "end": tab["end"],
                            "base": meta.get("base"), "private": meta.get("private", False),
                            "lazy": meta.get("lazy", False), "port": meta.get("port"),
                            "blocked": meta.get("blocked", False)}
    for c in configs.values():
        if c["base"] is not None and c["base"] not in configs:
            fail(c["where"], f"base {c['base']!r} isn't a config")
        for name, value, _, _, line in c["entries"]:
            if isinstance(value, dict) and "from" in value and value["from"] not in configs:
                fail(f"{c['file']}:{line}", f"from {value['from']!r} isn't a config")
    ports = {}
    for c in configs.values():
        root, chain = c, set()
        while root["base"]:
            if root["key"] in chain:
                fail(c["where"], "its base chain loops")
            chain.add(root["key"])
            root = configs[root["base"]]
        set_fields = {e[0] for e in root["entries"]}
        missing = [n for n, f in schema["fields"].items() if f["required"] and n not in set_fields]
        if missing:
            fail(root["where"], f"has no base, so it must set {', '.join(missing)}")
        if c["port"]:
            if c["port"] in ports:
                fail(c["where"], f"port {c['port']} is also {ports[c['port']]}")
            ports[c["port"]] = c["key"]
    return configs


def add_record(config, path_parts, tab, schema, rel):
    """A [config.<key>.<field>(.<field>...)] sub-table: the record that field holds, spelled out."""
    where = f"{rel}:{tab['line']}"
    entries, s = config["entries"], schema
    for depth, part in enumerate(path_parts):
        f = s["fields"].get(part)
        if f is None:
            fail(where, f"`{part}` isn't a {s['class']} field")
        if "record" not in f:
            fail(where, f"`{part}` holds no record to spell out (its schema field has no `record`)")
        s = load_schema(f["record"])
        existing = next((e for e in entries if e[0] == part), None)
        if depth == len(path_parts) - 1:
            if existing:
                fail(where, f"`{part}` is already set")
            base = None
            fields = []
            for e in tab["entries"]:
                if e[0] == "base":
                    base = e[1]
                else:
                    fields.append(e)
            check_entries(fields, s, rel)
            record = {"record": s["name"], "class": s["class"], "base": base, "entries": fields, "end": tab["end"]}
            if base is None:
                missing = [n for n, ff in s["fields"].items() if ff["required"] and n not in {e[0] for e in fields}]
                if missing:
                    fail(where, f"has no base, so it must set {', '.join(missing)}")
            entries.append((part, record, tab["lead"], None, tab["line"]))
        else:
            if not existing or not isinstance(existing[1], dict) or "record" not in existing[1]:
                fail(where, f"[{'.'.join(path_parts[:depth + 1])}] must come first")
            entries = existing[1]["entries"]


def check_entries(entries, schema, rel):
    seen = set()
    for name, value, _, _, line in entries:
        where = f"{rel}:{line}"
        f = schema["fields"].get(name)
        if f is None:
            fail(where, f"`{name}` isn't a {schema['class']} field (gamedata/schema/{schema['name']}.toml)")
        if name in seen:
            fail(where, f"`{name}` is set twice")
        seen.add(name)
        check_value(value, f["type"], f["nullable"], where, name)


def check_value(value, ftype, nullable, where, name):
    if isinstance(value, dict) and set(value) in ({"kotlin"}, {"ref"}, {"from"}, {"from", "field"}):
        if not all(isinstance(v, str) for v in value.values()):
            fail(where, f"`{name}`: {value} must hold strings")
        return
    if value == NONE:
        if not nullable:
            fail(where, f"`{name}` can't be {NONE}")
        return
    ok = {
        "long": lambda v: isinstance(v, int) and not isinstance(v, bool),
        "int": lambda v: isinstance(v, int) and not isinstance(v, bool) and -2**31 <= v < 2**31,
        "bool": lambda v: isinstance(v, bool),
        "char": lambda v: isinstance(v, str) and len(v) == 1,
        "string": lambda v: isinstance(v, str),
        "ref": lambda v: isinstance(v, str) and re.fullmatch(r"[A-Za-z_][\w.]*", v),
        "int_range": lambda v: isinstance(v, list) and len(v) == 2 and all(isinstance(x, int) for x in v),
        "long_list": lambda v: isinstance(v, list) and all(isinstance(x, int) and not isinstance(x, bool) for x in v),
        "int_list": lambda v: isinstance(v, list) and all(isinstance(x, int) and not isinstance(x, bool) for x in v),
        "int_set": lambda v: isinstance(v, list) and all(isinstance(x, int) and not isinstance(x, bool) for x in v)
        and len(set(v)) == len(v),
        "long_set": lambda v: isinstance(v, list) and all(isinstance(x, int) and not isinstance(x, bool) for x in v)
        and len(set(v)) == len(v),
        # a Map<Int, Int> as [[key, value], ...] (TOML's table keys can't be numbers)
        "int_map": lambda v: isinstance(v, list) and all(isinstance(p, list) and len(p) == 2 and all(
            isinstance(x, int) and not isinstance(x, bool) for x in p) for p in v) and len({p[0] for p in v}) == len(v),
        "item_descs": lambda v: isinstance(v, dict),
    }[ftype](value)
    if not ok:
        fail(where, f"`{name}` should be a {ftype}, not {value!r}")
    if ftype == "item_descs":
        for k, v in value.items():
            if k not in ITEM_DESC_FIELDS:
                fail(where, f"`{name}.{k}` isn't an item_descs field ({', '.join(ITEM_DESC_FIELDS)})")
            check_value(v, ITEM_DESC_FIELDS[k], k == "next", where, f"{name}.{k}")
        if value.get("preset") is not None:
            if value["preset"] not in PRESETS:
                fail(where, f"`{name}.preset` is one of {sorted(PRESETS)}")
            if set(value) - {"preset", "base", "count"}:
                fail(where, f"`{name}` with a preset takes only base and count")
        elif not {"base", "stride", "descOff"} <= set(value):
            fail(where, f"`{name}` needs base, stride and descOff (or a preset)")


def dependencies(c):
    deps = {c["base"]} if c["base"] else set()
    for _, value, *_ in c["entries"]:
        if isinstance(value, dict) and "from" in value:
            deps.add(value["from"])
    return deps


def in_order(configs):
    """Every config after the ones it builds on, else in file order (Kotlin initialises a file's vals top down)."""
    done, out = set(), []
    pending = sorted(configs.values(), key=lambda c: c["rank"])
    while pending:
        ready = next((c for c in pending if dependencies(c) <= done), None)
        if ready is None:
            fail(pending[0]["where"], "its base / from refs loop")
        pending.remove(ready)
        done.add(ready["key"])
        out.append(ready)
    return out


# --- Kotlin ---

def kt_name(key):
    return "NATIVE_" + key.upper()


def kt_int(v, long):
    # Hex addresses carry the L, as NativeReader.kt wrote them; a decimal literal is a Long where one is expected.
    raw = getattr(v, "raw", None) or str(int(v))
    return raw + ("L" if long and "x" in raw else "")


def kt_value(value, ftype, field, indent):
    if isinstance(value, dict) and "record" in value:
        return kt_call(f"{value['base']}.copy" if value["base"] else value["class"],
                       value["entries"], value["end"], load_schema(value["record"]), indent)
    if isinstance(value, dict) and "kotlin" in value:
        return value["kotlin"]
    if isinstance(value, dict) and "ref" in value:
        return value["ref"]
    if isinstance(value, dict) and "from" in value:
        return f"{kt_name(value['from'])}.{value.get('field', field)}"
    if value == NONE:
        return "null"
    if ftype in ("long", "int"):
        return kt_int(value, ftype == "long")
    if ftype == "bool":
        return "true" if value else "false"
    if ftype == "char":
        return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"
    if ftype == "string":
        return '"' + value.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'
    if ftype == "ref":
        return value
    if ftype == "int_range":
        return f"{kt_int(value[0], False)}..{kt_int(value[1], False)}"
    if ftype in ("long_list", "int_list"):
        return "emptyList()" if not value else \
            "listOf(" + ", ".join(kt_int(v, ftype == "long_list") + ("L" if ftype == "long_list" and "x" not in
                                                                         kt_int(v, False) else "") for v in value) + ")"
    if ftype in ("int_set", "long_set"):
        return "emptySet()" if not value else "setOf(" + ", ".join(
            kt_int(v, ftype == "long_set") + ("L" if ftype == "long_set" and "x" not in kt_int(v, False) else "")
            for v in value) + ")"
    if ftype == "int_map":
        return "emptyMap()" if not value else \
            "mapOf(" + ", ".join(f"{kt_int(k, False)} to {kt_int(v, False)}" for k, v in value) + ")"
    if ftype == "item_descs":
        args = {k: kt_value(v, ITEM_DESC_FIELDS[k], k, indent) for k, v in value.items() if k != "preset"}
        if value.get("preset"):
            return f"{PRESETS[value['preset']]}({', '.join(args[k] for k in ('base', 'count') if k in args)})"
        named = [f"{k} = {args[k]}" for k in ("idOff", "first", "count", "next") if k in args]
        return f"ItemDescTable({', '.join([args['base'], args['stride'], args['descOff']] + named)})"
    raise AssertionError(ftype)


def kt_comments(lines, indent):
    return [f"{indent}//" + (" " + l if l else "") for l in lines]


def kt_call(head, entries, end, schema, indent):
    """`head(` + one named argument a line + `)`, at the given indentation."""
    if not entries and not end:
        return head + "()"
    inner = indent + "    "
    out = [head + "("]
    for name, value, lead, trail, _ in entries:
        out += kt_comments(lead, inner)
        v = kt_value(value, schema["fields"][name]["type"], name, inner)
        out.append(f"{inner}{name} = {v}," + (f" // {trail}" if trail else ""))
    out += kt_comments(end, inner)
    out.append(indent + ")")
    return "\n".join(out)


def kotlin(configs, schema):
    out = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// Generated by scripts/gen_gamedata.py from gamedata/gen3/ - don't edit by hand: change the",
        "// TOML there and run `make gamedata` (gamedata/README.md). One val per config, each built on",
        "// its `base` with .copy(), so a config is still its own object (fireRedHackFor goes by identity).",
    ]
    last_file = None
    for c in in_order(configs):
        if c["file"] != last_file:
            out += ["", f"// ---- {c['file']} ----"]
            last_file = c["file"]
        out.append("")
        out += kt_comments(c["lead"], "")
        head = f"{kt_name(c['base'])}.copy" if c["base"] else "NativeConfig"
        decl = f"{'private ' if c['private'] else ''}val {kt_name(c['key'])}"
        if c["lazy"]:
            out.append(f"{decl} by lazy {{")
            out.append("    " + kt_call(head, c["entries"], c["end"], schema, "    "))
            out.append("}")
        else:
            out.append(f"{decl} = " + kt_call(head, c["entries"], c["end"], schema, ""))
    ports = sorted((c["port"], c["key"]) for c in configs.values() if c["port"])
    if ports:
        out += ["", "/** The ported configs, by game code + revision (\"BPRD0\"): gamedata/gen3/ports/. */",
                "val RETAIL_PORTS: Map<String, () -> NativeConfig> = mapOf("]
        out += [f"    \"{port}\" to {{ {kt_name(key)} }}," for port, key in ports]
        out.append(")")
    blocked = blocked_keys(configs)
    keys = [c["key"] for c in in_order(configs) if c["key"] not in blocked]
    out += ["", "/**", " * A config by its key here, as a game kit's `base` or `from` names it (KitConfigsGen.kt): never a",
            " * blocked game's (`blocked = true` in its TOML, or on a config it builds on).", " */",
            "internal fun kitBaseConfig(key: String): NativeConfig? = when (key) {"]
    out += [f"    \"{k}\" -> {kt_name(k)}" for k in keys]
    out += ["    else -> null", "}", "", "/** Every key [kitBaseConfig] knows, in the order they're built. */",
            "internal val KIT_BASE_KEYS: List<String> = listOf("]
    out += [f"    \"{k}\"," for k in keys]
    out.append(")")
    return "\n".join(out) + "\n"


# --- game kits: KitConfigsGen.kt (docs/plans/game-kits.md) ---

def blocked_keys(configs):
    """Configs of a blocked game: `blocked = true` on it or on a config it builds on (BlockedGames.kt)."""
    out = set()
    for c in configs.values():
        k = c
        while k is not None:
            if k.get("blocked"):
                out.add(c["key"])
                break
            k = configs.get(k["base"]) if k["base"] else None
    return out


def kit_schemas():
    """The config's schema and the records it spells out: what a kit's [config] tables can hold."""
    reach, todo = [], [CONFIG_SCHEMA]
    while todo:
        n = todo.pop()
        if n not in reach:
            reach.append(n)
            todo += [f["record"] for f in _schemas[n]["fields"].values() if "record" in f]
    return reach


def bare(kotlin):
    return kotlin[:-1] if kotlin.endswith("?") else kotlin


# An enum a kit may name any value of, by its short name (every other `ref` names what some config uses).
KIT_ENUMS = {"BoxRecordFormat": ("ENCRYPTED", "PLAIN", "CFRU")}


def kit_refs(configs, records, blocked):
    """{(schema name, field): {name: Kotlin expression}}: every name a kit may give a field - what a config that
    isn't a blocked game's sets it to (a val, a {ref} or a {kotlin} expression), and every record / list of its
    type. ("@base", class) is what a spelled-out record's `base` may name. Nothing a kit names is evaluated:
    it picks one of these compiled values."""
    refs = {}

    def add(key, name):
        refs.setdefault(key, {})[name] = name

    def walk(entries, schema):
        for name, value, *_ in entries:
            f = schema["fields"][name]
            if isinstance(value, dict) and "record" in value:
                if value["base"]:
                    add(("@base", value["class"]), value["base"])
                walk(value["entries"], load_schema(value["record"]))
            elif isinstance(value, dict) and ("ref" in value or "kotlin" in value):
                add((schema["name"], name), value.get("ref") or value.get("kotlin"))
            elif f["type"] == "ref" and isinstance(value, str) and value != NONE:
                add((schema["name"], name), value)
            elif f["type"] == "item_descs" and isinstance(value, dict):
                todo = [value]
                while todo:
                    d = todo.pop()
                    for v in d.values():
                        if isinstance(v, dict) and set(v) == {"ref"}:
                            add(("@item_descs", ""), v["ref"])
                        elif isinstance(v, dict):
                            todo.append(v)

    for c in configs.values():
        if c["key"] not in blocked:
            walk(c["entries"], load_schema(CONFIG_SCHEMA))
    for r in records.values():
        if r["kind"] == "record" and r.get("kotlin") is not False:
            walk(r["entries"], r["schema"])
            if r["base"]:
                add(("@base", r["schema"]["class"]), r["base"])
    # Records named after a blocked game are left out of every list below (the guard at the end checks the rest).
    marks = {k.upper() for k in blocked} | {k.upper().rsplit("_V", 1)[0] for k in blocked}
    listed = [r for r in records.values() if r.get("kotlin") is not False and not any(m in r["name"] for m in marks)]
    for sname in kit_schemas():
        for fname, f in _schemas[sname]["fields"].items():
            for r in listed:
                kind = r["schema"]["class"] if r["kind"] == "record" else f"List<{r['of']}>"
                if kind == bare(f["kotlin"]) and (f["type"] == "ref" or "record" in f):
                    add((sname, fname), r["name"])
    classes = {_schemas[n]["class"] for n in kit_schemas()}
    # What a spelled-out record's field is when nothing sets it (VANILLA_PARTY_MON), by name too.
    for sname in kit_schemas():
        for fname, f in _schemas[sname]["fields"].items():
            if "record" in f and isinstance(f.get("default"), str) and RECORD_NAME.fullmatch(f["default"]):
                add((sname, fname), f["default"])
    for r in listed:
        if r["kind"] == "record" and r["schema"]["class"] in classes:
            add(("@base", r["schema"]["class"]), r["name"])
    # A spelled-out record's `base` may also name any value a field of its class can name (a built-in Kotlin table, like
    # an Epsilon Emerald build's FIELD_ITEMS_*), so a kit can change a few of its numbers.
    for sname in kit_schemas():
        for fname, f in _schemas[sname]["fields"].items():
            cls = bare(f["kotlin"])
            if "record" in f and cls in classes:
                for name in refs.get((sname, fname), {}):
                    if RECORD_NAME.fullmatch(name):
                        add(("@base", cls), name)
    for (sname, fname, cls) in [(n, fn, bare(f["kotlin"])) for n in kit_schemas() for fn, f in _schemas[n]["fields"].items()]:
        for name in KIT_ENUMS.get(cls, ()):
            refs.setdefault((sname, fname), {})[name] = f"{cls}.{name}"
    refs = {k: v for k, v in refs.items() if k[0] != "@base" or k[1] in classes}
    # A guard on the walk above: nothing named after a blocked game reaches a kit.
    for key, names in refs.items():
        for name in names:
            if any(m in name for m in marks):
                raise GameDataError(f"kit refs: {name} ({key[0]}.{key[1]}) is a blocked game's")
    return refs


def kit_fn(prefix, cls, field=""):
    return f"{prefix}{cls}{field[:1].upper()}{field[1:]}"


KIT_ACCESSORS = {
    ("long", "Long"): "long", ("int", "Int"): "int", ("bool", "Boolean"): "bool", ("char", "Char"): "char",
    ("string", "String"): "string", ("string", "String?"): "stringOrNull", ("int_range", "IntRange?"): "intRangeOrNull",
    ("item_descs", "ItemDescTable?"): "itemDescsOrNull", ("long_list", "List<Long>"): "longList",
    ("int_list", "List<Int>"): "intList", ("int_set", "Set<Int>"): "intSet", ("long_set", "Set<Long>"): "longSet",
    ("int_map", "Map<Int, Int>"): "intMap", ("int", "Int?"): "intOrNull", ("long", "Long?"): "longOrNull",
}


def kit_kotlin(configs, records, schema):
    blocked = blocked_keys(configs)
    refs = kit_refs(configs, records, blocked)
    out = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// Generated by scripts/gen_gamedata.py from gamedata/schema/ - don't edit by hand (gamedata/README.md).",
        "// A game kit's [config] (docs/plans/game-kits.md) is read field by field into the same classes the",
        "// built-in configs are: one builder per schema, and for a field that names a value, the values it may",
        "// name (what a config that isn't a blocked game's gives it, and the records of its type). A kit picks one",
        "// of those compiled values by name; nothing it holds is evaluated.",
    ]
    fns = []
    for sname in sorted(kit_schemas()):
        s = _schemas[sname]
        cls = s["class"]
        out += ["", f"/** A [{cls}] from a kit's table ({sname}.toml), on [base] or, with none, from the table alone. */",
                f"internal fun {kit_fn('kitBuild', cls)}(t: KitNode, base: {cls}?): {cls} {{"]
        req = [n for n, f in s["fields"].items() if f["required"]]
        if req:
            out.append(f"    val b = base ?: {cls}(")
            for n in req:
                out.append(f"        {n} = {kit_arg(s, n, refs, fns, required=True)},")
            out.append("    )")
        else:
            out.append(f"    val b = base ?: {cls}()")
        out.append("    return b.copy(")
        for n in s["fields"]:
            out.append(f"        {n} = {kit_arg(s, n, refs, fns, required=False)},")
        out += ["    )", "}"]
        bases = refs.get(("@base", cls), {})
        out += ["", f"/** What a spelled-out [{cls}]'s `base` may name. */",
                f"internal fun {kit_fn('kitBase', cls)}(name: String): {cls} = when (name) {{"]
        out += [f"    \"{k}\" -> {v}" for k, v in sorted(bases.items())]
        out += [f"    else -> kitUnknown(\"base\", name)", "}"]
    out += fns
    out += ["", "/** A number an item_descs table names (`count = { ref = ... }`). */",
            "internal fun kitItemDescsRef(name: String): Long = when (name) {"]
    out += [f"    \"{k}\" -> {v}.toLong()" for k, v in sorted(refs.get(("@item_descs", ""), {}).items())]
    out += ["    else -> kitUnknown(\"itemDescs\", name)", "}"]
    cfg = _schemas[CONFIG_SCHEMA]
    out += ["", "/** A config's field by name, for a kit's `{ from = <config>, field = <name> }`. */",
            "internal fun kitConfigField(c: NativeConfig, name: String): Any? = when (name) {"]
    out += [f"    \"{n}\" -> c.{n}" for n in cfg["fields"]]
    out += ["    else -> kitUnknown(\"field\", name)", "}"]
    return "\n".join(out) + "\n"


def kit_arg(s, n, refs, fns, required):
    f = s["fields"][n]
    cls = s["class"]
    names = refs.get((s["name"], n), {})
    ref_fn = "null"
    if names:
        ref_fn = f"::{kit_fn('kitRef', cls, n)}"
        name = kit_fn('kitRef', cls, n)
        if not any(l.startswith(f"private fun {name}(") for l in fns):
            fns += ["", f"private fun {name}(name: String): {f['kotlin']} = when (name) {{"]
            fns += [f"    \"{k}\" -> {v}" for k, v in sorted(names.items())]
            fns += [f"    else -> kitUnknown(\"{n}\", name)", "}"]
    default = "null" if required else f"b.{n}"
    tparam = f"<{bare(f['kotlin'])}?>" if required else ""
    nullable = "true" if f["nullable"] else "false"
    if "record" in f:
        rcls = load_schema(f["record"])["class"]
        expr = (f"t.record{tparam}(\"{n}\", {default}, {nullable}, {ref_fn}) {{ node, base, current -> "
                f"{kit_fn('kitBuild', rcls)}(node, base?.let {{ {kit_fn('kitBase', rcls)}(it) }} ?: current) }}")
    elif f["type"] == "ref" and bare(f["kotlin"]) == "EvoLayout" and not required:
        # Written out as an inline table too (KitNode.evoLayout, since 1.7.2).
        expr = f"t.evoLayout(\"{n}\", {default}, {ref_fn})"
    elif (s["name"], n) == (CONFIG_SCHEMA, "bagPocketOrder"):
        # Written out as a list of pocket names too (KitNode.pocketOrder, since 1.7.2).
        expr = f"t.pocketOrder(\"{n}\", {default}, {ref_fn})"
    elif f["type"] == "ref":
        expr = f"t.ref{tparam}(\"{n}\", {default}, {nullable}, {ref_fn})"
    else:
        acc = KIT_ACCESSORS.get((f["type"], f["kotlin"]))
        if acc is None:
            raise GameDataError(f"{s['name']}.{n}: a kit can't read a {f['type']} as {f['kotlin']} yet (KIT_ACCESSORS)")
        expr = f"t.{acc}{tparam}(\"{n}\", {default}, {ref_fn})"
    if required and f["kotlin"].endswith("?") and "record" not in f and f["type"] != "ref":
        # Required but nullable ('none' is a value): set or not, not null or not.
        expr = expr.replace(f"t.{acc}{tparam}(\"{n}\", null,", f"t.{acc}(\"{n}\", null,")
        expr = f"(if (t.has(\"{n}\")) {expr} else kitMissing(\"{n}\"))"
    elif required:
        expr = f"kitRequired({expr}, \"{n}\")"
    return expr


# --- records: gamedata/gen3/records/ ---

RECORD_NAME = re.compile(r"[A-Z][A-Z0-9_]*")
LIST_TYPES = {"Int": "int", "Long": "long"}


def load_records():
    """{NAME: record} from gamedata/gen3/records/: [record.NAME] (a schema's class, optionally built on
    another record with `base`) and [list.NAME] (`of` = Int / Long, `items` = numbers or Kotlin names)."""
    records = {}
    for path in sorted(glob.glob(os.path.join(RECORDS, "*.toml"))):
        rel = os.path.relpath(path, ROOT)
        tables = read_toml(path)
        if tables[0]["entries"]:
            fail(f"{rel}:{tables[0]['entries'][0][4]}", "keys before the first [record.*] / [list.*]")
        for i, tab in enumerate(tables[1:]):
            where = f"{rel}:{tab['line']}"
            sub = re.fullmatch(r"record\.([A-Za-z0-9_]+)((?:\.[A-Za-z]\w*)+)", tab["name"])
            if sub:  # [record.NAME.field]: the record that field holds, spelled out (as under [config.key.field])
                parent = records.get(sub.group(1))
                if parent is None or parent["kind"] != "record":
                    fail(where, f"[{tab['name']}] must come after [record.{sub.group(1)}]")
                add_record(parent, sub.group(2)[1:].split("."), tab, parent["schema"], rel)
                continue
            m = re.fullmatch(r"(record|list)\.([A-Za-z0-9_]+)", tab["name"])
            if not m or not RECORD_NAME.fullmatch(m.group(2)):
                fail(where, f"[{tab['name']}] isn't [record.<UPPER_SNAKE>] or [list.<UPPER_SNAKE>]")
            kind, name = m.groups()
            if name in records:
                fail(where, f"{name} is also in {records[name]['file']}")
            # `of` / `items` are a list's own keys; a record's `items` is a field (FieldItemFns.items).
            keys = ("schema", "base", "of", "items") if kind == "list" else ("schema", "base", "kotlin")
            meta = {e[0]: e[1] for e in tab["entries"] if e[0] in keys}
            entries = [e for e in tab["entries"] if e[0] not in keys]
            r = {"name": name, "kind": kind, "file": rel, "where": where, "rank": (rel, i),
                 "lead": tab["lead"], "end": tab["end"], "entries": entries, "base": meta.get("base"),
                 "kotlin": meta.get("kotlin", True)}
            if kind == "list":
                if entries or meta.get("of") not in LIST_TYPES or not isinstance(meta.get("items"), list):
                    fail(where, "a list has `of` (Int or Long) and `items`, nothing else")
                for item in meta["items"]:
                    if not (isinstance(item, int) or (isinstance(item, str) and re.fullmatch(r"[A-Za-z_][\w.]*", item))):
                        fail(where, f"list item {item!r} isn't a number or a Kotlin name")
                r.update(of=meta["of"], items=meta["items"])
            else:
                if "schema" not in meta:
                    fail(where, "a record names its `schema`")
                r["schema"] = load_schema(meta["schema"])
                check_entries(entries, r["schema"], rel)
            records[name] = r
    for r in records.values():
        if r["kind"] != "record":
            continue
        root, seen = r, set()
        while root["base"] in records:
            if root["name"] in seen:
                fail(r["where"], "its base chain loops")
            seen.add(root["name"])
            base = records[root["base"]]
            if base["kind"] != "record" or base["schema"]["name"] != r["schema"]["name"]:
                fail(r["where"], f"base {root['base']} isn't a {r['schema']['class']} record")
            root = base
        if root["base"] is None:
            set_fields = {e[0] for e in root["entries"]}
            missing = [n for n, f in r["schema"]["fields"].items() if f["required"] and n not in set_fields]
            if missing:
                fail(root["where"], f"has no base, so it must set {', '.join(missing)}")
    return records


def record_kotlin(records):
    out = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// Generated by scripts/gen_gamedata.py from gamedata/gen3/records/ - don't edit by hand: change the",
        "// TOML there and run `make gamedata` (gamedata/README.md). Each one is built on first use, so",
        "// they can name each other and vals in any other file, whichever file is initialised first.",
    ]
    last_file = None
    for r in sorted(records.values(), key=lambda r: r["rank"]):
        # `kotlin = false` (plorpOS's Linux port, scripts/port_records.py): a record whose Kotlin val the app
        # still keeps itself, here for the 3DS / Linux target only.
        if r.get("kotlin") is False:
            continue
        if r["file"] != last_file:
            out += ["", f"// ---- {r['file']} ----"]
            last_file = r["file"]
        out.append("")
        out += kt_comments(r["lead"], "")
        if r["kind"] == "list":
            items = ", ".join(v if isinstance(v, str) else kt_int(v, r["of"] == "Long") for v in r["items"])
            out.append(f"val {r['name']}: List<{r['of']}> by lazy {{ listOf({items}) }}")
            continue
        cls = r["schema"]["class"]
        head = f"{r['base']}.copy" if r["base"] else cls
        out.append(f"val {r['name']}: {cls} by lazy {{")
        out.append("    " + kt_call(head, r["entries"], r["end"], r["schema"], "    "))
        out.append("}")
    return "\n".join(out) + "\n"


# --- C targets: gamedata/targets/ ---

def schema_default(field, where):
    if field["required"]:
        return None
    return field["default"]


class Resolver:
    """Follows a target's paths through configs, records and lists to plain values."""

    def __init__(self, configs, records, schema):
        self.configs, self.records, self.schema = configs, records, schema
        self.attached = {}  # {config: {name: record}}: a target's `records`, which `@name.` paths start from
        self.overrides = {}  # {config: {field: value}}: a target's `set`, on that config only (not what's built on it)

    def config_fields(self, key):
        c = self.configs[key]
        fields = self.config_fields(c["base"]) if c["base"] else {}
        for name, value, *_ in c["entries"]:
            fields[name] = value
        return fields

    def record_fields(self, name, where):
        r = self.records.get(name)
        if r is None or r["kind"] != "record":
            fail(where, f"{name} isn't a record in gamedata/gen3/records/ (still a Kotlin val?)")
        fields = dict(self.record_fields(r["base"], where)[0]) if r["base"] else {}
        for n, value, *_ in r["entries"]:
            fields[n] = value
        return fields, r["schema"]

    def value(self, fields, schema, name, where, key):
        """A field of a config / record: set, else its schema's default; `from` followed."""
        f = schema["fields"].get(name)
        if f is None:
            fail(where, f"`{name}` isn't a {schema['class']} field")
        v = fields[name] if name in fields else schema_default(f, where)
        if isinstance(v, dict) and "from" in v and set(v) <= {"from", "field"}:
            other = self.config_fields(v["from"])
            return self.value(other, self.schema, v.get("field", name), where, v["from"])
        return v, f

    def walk(self, key, path, where):
        fields, schema = dict(self.config_fields(key)), self.schema
        fields.update(self.overrides.get(key, {}))
        parts = path.split(".")
        if parts[0].startswith("@"):
            record = self.attached.get(key, {}).get(parts[0][1:])
            if record is None:
                fail(where, f"{path}: the target gives {key} no `{parts[0][1:]}` record (its `records`)")
            fields, schema = self.record_fields(record, where)
            parts = parts[1:]
        for depth, part in enumerate(parts):
            last = depth == len(parts) - 1
            if isinstance(fields, list):
                if not part.isdigit():
                    fail(where, f"{path}: `{part}` indexes a list")
                i = int(part)
                return (fields[i] if i < len(fields) else None), {"type": "long" if ftype == "long_list" else "int"}
            v, f = self.value(fields, schema, part, where, key)
            if last:
                return v, f
            ftype = f["type"]
            if ftype in ("long_list", "int_list", "int_range"):
                fields = [] if v == NONE else v or []
                continue
            if isinstance(v, dict) and "record" in v:  # a sub-table
                inner = self.record_fields(v["base"], where)[0] if v["base"] else {}
                inner = dict(inner)
                for n, val, *_ in v["entries"]:
                    inner[n] = val
                fields, schema = inner, load_schema(v["record"])
            elif v == NONE or v is None:
                if "record" not in f:
                    fail(where, f"{path}: {key} has no `{part}` and it holds no record with defaults")
                fields, schema = {}, load_schema(f["record"])
            elif isinstance(v, str):
                fields, schema = self.record_fields(v, where)
            else:
                fail(where, f"{path}: `{part}` of {key} is {v!r}, which a C target can't follow")
        raise AssertionError


def c_value(v, f, names, lists, where, none):
    if f["type"] in ("long_list", "int_list", "int_set", "long_set", "int_map") and (not isinstance(v, list) or not v):
        return "{ { 0 } }" if f["type"] == "int_map" else "{ 0 }"
    if f["type"] in ("long_list", "int_list", "int_set", "long_set", "int_map") and isinstance(v, list):
        return "{ " + ", ".join(c_value(i, {"type": "int"}, names, lists, where, None) if not isinstance(i, list)
                                else "{ " + ", ".join(str(int(x)) for x in i) + " }" for i in v) + " }"
    if f["type"] == "item_descs" and isinstance(v, dict) and "kotlin" not in v:  # RomItemText's ItemDescTable
        def num(x):
            if isinstance(x, dict):
                n = kotlin_const_expr(x.get("ref") or x.get("kotlin") or "")
                if n is None:
                    fail(where, f"{x} is Kotlin; the C needs the value in gamedata/")
                return str(n)
            return str(int(x))
        d = dict({"vanilla": dict(stride=44, descOff=0x14, idOff=0x0E), "japanese": dict(stride=40, descOff=0x10, idOff=0x0A)}
                 .get(v.get("preset"), {}))
        d.update({k: x for k, x in v.items() if k not in ("preset", "next")})
        fields = ", ".join(f".{k} = {num(d[k])}" for k in ("base", "stride", "descOff", "idOff", "first", "count") if k in d)
        if "idOff" not in d:
            fields += ", .idOff = -1"
        if v.get("next"):
            fields += ", .next = " + c_value(v["next"], f, names, lists, where, None)
        return "&(const struct pd_item_descs){ " + fields + " }"
    if isinstance(v, dict):
        expr = v.get("kotlin") or ""
        if expr.startswith("BattleMonLayout("):  # a hack's own struct BattlePokemon, spelled out
            kv = dict(re.findall(r"(\w+)\s*=\s*(0x[0-9A-Fa-f]+|\d+)", expr))
            kv.setdefault("species", "0"); kv.setdefault("speciesMask", "0xFFFF")
            fields = ["size", "species", "moves", "type1", "type2", "pp", "hp", "level", "maxHp", "status1", "speciesMask"]
            return "&(const struct pd_battle_layout){ " + ", ".join(
                f".{'status' if k == 'status1' else k} = {kv[k]}" for k in fields) + " }"
        if v.get("record") == "gen3_speciesinfo":  # an expansion game's gSpeciesInfo page, spelled out as a sub-table
            schema = load_schema("gen3_speciesinfo")
            kv = {n: val for n, val, *_ in v["entries"]}
            if v.get("base"):
                fail(where, "a gSpeciesInfo page is spelled out in full (no base)")
            return "&(const struct pd_dex_x){ " + ", ".join(
                f".{n} = {kv[n] if n in kv else fl['default']}" for n, fl in schema["fields"].items()
                if fl["type"] == "int") + " }"   # the C hosts read the offsets alone, no innates
        if expr in ("emptyList()", "emptyMap()", "null"):  # none: a NULL pointer, or an empty bank
            return "{ 0 }" if "SaveBank" in str(f.get("kotlin", "")) else "0"
        if expr.startswith("WildLayout("):  # a WildPokemonHeader of its own shape
            kv = {k: int(n, 0) for k, n in re.findall(r"(\w+)\s*=\s*(0x[0-9A-Fa-f]+|\d+)", expr)}
            d = dict(land=0, water=1, rockSmash=2, fishing=3); d.update(kv)
            text = ", ".join(f".{k} = {d[k]}" for k in ("stride", "land", "water", "rockSmash", "fishing"))
            odds = re.search(r"odds\s*=\s*WildOdds\.(\w+)", expr)
            if odds and odds.group(1) not in ("GEN3", "QUETZAL"):
                fail(where, f"{expr}: the C has no such odds (pd_guide.c)")
            if "sand" in d:  # the pointer's place + 1 (0 = the game has no such table)
                text += f", .sand = {d['sand'] + 1}"
            if odds and odds.group(1) == "QUETZAL":
                text += ", .quetzalOdds = true"
            return "&(const struct pd_wild_layout){ " + text + " }"
        if expr.startswith("NightWild("):
            kv = {k: n for k, n in re.findall(r"(\w+)\s*=\s*(0x[0-9A-Fa-f]+L?|-?\d+)", expr)}
            day = re.search(r"day\s*=\s*(\d+)\.\.(\d+)", expr)
            lo, hi = (day.group(1), day.group(2)) if day else ("7", "19")
            return (f"&(const struct pd_night_wild){{ .hourAddr = {kv['hourAddr'].rstrip('L')}, .dayFrom = {lo}, .dayTo = {hi}, "
                    f".skipGroup = {kv.get('skipGroup', '-1')}, .skipNum = {kv.get('skipNum', '-1')} }}")
        if expr.startswith("listOf(SaveBank("):  # one bank (the only shape so far)
            banks = re.findall(r"SaveBank\(firstId = (0x[0-9A-Fa-f]+|\d+), sb1Off = (0x[0-9A-Fa-f]+|\d+), count = (0x[0-9A-Fa-f]+|\d+)\)", expr)
            if len(banks) != 1:
                fail(where, f"{expr}: the C reads one bank")
            return "{ " + ", ".join(banks[0]) + " }"
        if expr.startswith("WildSetVar("):  # one var picks every map's header from its run
            m = re.fullmatch(r"WildSetVar\((0x[0-9A-Fa-f]+|\d+)\)", expr)
            if not m:
                fail(where, f"{expr} has a part the C can't read (it keeps the app's defaults: up to 4 sets)")
            return m.group(1)
        if expr.startswith("mapOf("):  # wildSetVars: (group shl 8 or num) to var
            pairs = re.findall(r"\((\d+) shl 8 or (\d+)\) to (0x[0-9A-Fa-f]+|\d+)", expr)
            if expr.count(" to ") != len(pairs):
                fail(where, f"{expr} has a part the C can't read")
            return "(const uint32_t[]){ " + ", ".join(f"0x{int(g) << 8 | int(n):X}, {v}" for g, n, v in pairs) + ", 0xFFFFFFFF }"
        if expr.startswith("BaseStatsLayout("):  # a hack's gBaseStats shape, spelled out
            kv = dict(re.findall(r"(\w+)\s*=\s*(0x[0-9A-Fa-f]+|\d+|true|false)", expr))
            known = {"stride", "genderOff", "eggGroupsOff", "abilitiesOff", "abilityU16", "statsU16", "typesOff", "catchRateOff",
                     "oldStatsOff"}
            if not set(kv) <= known or expr.count("=") != len(kv):
                fail(where, f"{expr} has a part the C can't read")
            kv.setdefault("stride", "28"); kv.setdefault("abilitiesOff", "0x16"); kv.setdefault("typesOff", "6")
            kv.setdefault("abilityU16", "false"); kv.setdefault("statsU16", "false")
            return "&(const struct pd_base_stats){ " + ", ".join(
                f".{k} = {kv[k]}" for k in ("stride", "abilitiesOff", "typesOff", "abilityU16", "statsU16")) + \
                (f", .growthOff = {kv['eggGroupsOff']} - 1" if "eggGroupsOff" in kv else "") + \
                (f", .oldStatsOff = {kv['oldStatsOff']}" if "oldStatsOff" in kv else "") + " }"
        n = kotlin_const_expr(v.get("ref") or expr)
        if n is None:
            fail(where, f"{v} is Kotlin; the C needs the value in gamedata/")
        return str(n)
    if v is None or v == NONE or (none is not None and v == none):
        return "0"
    if f["type"] == "string":
        return '"' + v.replace("\\", "\\\\").replace('"', '\\"') + '"'
    if f["type"] == "bool":
        return "true" if v else "false"
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, int):
        return (getattr(v, "raw", None) or str(int(v))).replace("_", "")
    if isinstance(v, str):
        if v not in lists and v.endswith("_BAG_POCKET_ORDER"):
            ids = kotlin_pocket_order(v, lists, where)
            if ids is not None:
                return "{ " + ", ".join(ids) + " }"
        if v in lists:
            return "{ " + ", ".join(c_value(i, {"type": "int"}, names, lists, where, None) for i in lists[v]["items"]) + " }"
        node = names
        for part in v.split("."):
            node = node.get(part) if isinstance(node, dict) else None
        if not isinstance(node, str):
            fail(where, f"{v} has no C name in the target's [names]")
        return node
    fail(where, f"can't write {v!r} in C")


POCKET_C = {"POCKET_ITEMS": "PD_POCKET_ITEMS", "POCKET_POKE_BALLS": "PD_POCKET_BALLS", "POCKET_TM_HM": "PD_POCKET_TMHM",
            "POCKET_BERRIES": "PD_POCKET_BERRIES", "POCKET_KEY_ITEMS": "PD_POCKET_KEY", "POCKET_MEDICINE": "PD_POCKET_MEDICINE",
            "POCKET_MAIL": "PD_POCKET_MAIL", "POCKET_BATTLE_ITEMS": "PD_POCKET_BATTLE_ITEMS", "POCKET_MEGA_STONES": "PD_POCKET_MEGA_STONES"}


def kotlin_const_expr(expr):
    """`NAME`, `NAME - 1` or `NAME + 2` of a Kotlin `const val NAME = <int>` (or a number); None if it's anything else."""
    m = re.fullmatch(r"\s*(\w+)\s*(?:([-+])\s*(\d+))?\s*", expr)
    if not m:
        return None
    base = m.group(1)
    if base.isdigit():
        n = int(base)
    else:
        n = None
        for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
            with open(path, encoding="utf-8") as fh:
                c = re.search(r"^(?:internal |private )?const val " + base + r"(?:\s*:\s*\w+)?\s*=\s*(\d+)\s*$", fh.read(), re.M)
            if c:
                n = int(c.group(1))
                break
        if n is None:
            return None
    if m.group(2):
        n = n + int(m.group(3)) if m.group(2) == "+" else n - int(m.group(3))
    return n


def kotlin_pocket_order(name, lists, where):
    """A hack's `val NAME = listOf(POCKET_*, ...)` in the app's data/ (not a gamedata list) as the port's pocket ids."""
    for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
        with open(path, encoding="utf-8") as fh:
            m = re.search(r"^val " + name + r"\s*(?::[^=]*)?=\s*([A-Za-z_]+\(.*?\)|[A-Z_]+)\s*$", fh.read(), re.S | re.M)
        if not m:
            continue
        body = m.group(1)
        if re.fullmatch(r"[A-Z_]+", body):  # an alias of another order
            if body in lists:
                return [POCKET_C[i] for i in lists[body]["items"]]
            return kotlin_pocket_order(body, lists, where)
        ids = re.findall(r"POCKET_[A-Z_]+", body)
        if not ids or any(i not in POCKET_C for i in ids):
            fail(where, f"{name}: can't read {body!r} as pocket ids")
        return [POCKET_C[i] for i in ids]
    return None


# --- A hack's own names (Kotlin SpeciesNames*.kt / ItemNames*.kt / MoveData*.kt) as C tables ---

TEXT_KINDS = {"species": "String", "items": "String", "moves": "MoveInfo", "typeNames": "String", "typeChart": "Int",
              "speciesTypes": "SpeciesTypes", "genderRatios": "Ratios", "mapsecs": "MapSecInfo", "mapsecsRom": "Boolean"}
KT_MAP = re.compile(r"^(?:internal |private )?val (\w+)(?:: Map<Int, (String|MoveInfo|Int|SpeciesTypes|MapSecInfo)>)?(?: = mapOf\(| by lazy \{ mapOf\(| by lazy \{)$")
# A table the app writes as another one plus its differences (`by lazy { base + mapOf(` ... `) }`).
KT_MAP_OVER = re.compile(r"^(?:internal |private )?val (\w+)(?:: Map<Int, (String|MoveInfo|Int|SpeciesTypes|MapSecInfo)>)? by lazy \{ (\w+) \+ mapOf\($")
KT_STR_ENTRY = re.compile(r'^\s*(\d+|0x[0-9A-Fa-f]+) to "((?:[^"\\]|\\.)*)",?\s*$')
KT_INT_ENTRY = re.compile(r"^\s*(\d+|0x[0-9A-Fa-f]+) to (-?\d+),?\s*$")
# An optional third type (Too Many Types 2's types[3]) is read and dropped: the 3DS tables keep two.
KT_TYPES_ENTRY = re.compile(r"^\s*(\d+|0x[0-9A-Fa-f]+) to SpeciesTypes\((\d+|TYPE_NONE), (\d+|TYPE_NONE)(?:, (?:\d+|TYPE_NONE))?\),?\s*$")
KT_MOVE_ENTRY = re.compile(r'^\s*(\d+|0x[0-9A-Fa-f]+) to MoveInfo\("((?:[^"\\]|\\.)*)", (\d+|TYPE_NONE), (\d+)\),?\s*$')
# A map section's name: `N to MapSecInfo("Name", region, x, y, w, h)` (MapSecData*.kt).
KT_MAPSEC_ENTRY = re.compile(r'^\s*(\d+|0x[0-9A-Fa-f]+) to MapSecInfo\("((?:[^"\\]|\\.)*)", -?\d+, \d+, \d+, \d+, \d+\),?\s*$')
KT_ESCAPES = {"\\": "\\", '"': '"', "$": "$", "n": "\n", "t": "\t", "'": "'"}


def kt_unescape(raw, where):
    out, i = [], 0
    while i < len(raw):
        c = raw[i]
        if c != "\\":
            out.append(c)
            i += 1
        elif raw[i + 1] in KT_ESCAPES:
            out.append(KT_ESCAPES[raw[i + 1]])
            i += 2
        elif raw[i + 1] == "u":
            out.append(chr(int(raw[i + 2:i + 6], 16)))
            i += 6
        else:
            fail(where, f"unknown escape {raw[i:i + 2]!r} in a Kotlin string")
    return "".join(out)


KT_UNHEX = re.compile(r'unhexRatios\("([0-9a-fA-F]*)"\)')


def kotlin_ratio_lines(lines, at, field, where):
    """A HackText's `genderRatios = ...` from line [at]: unhexRatios(".."), an intArrayOf( ... ) or another hack's copied with
    a few set (`hackX.genderRatios!!.copyOf().also { it[35] = 127 ... }`)."""
    m = KT_UNHEX.search(lines[at])
    if m:
        return list(bytes.fromhex(m.group(1)))
    head = lines[at].strip()[len(field) + 3:]
    body = []
    for entry in lines[at + 1:]:
        if entry.strip() in (")", "),", "}", "},"):
            break
        body.append(entry.strip())
    if head == "intArrayOf(":
        return [int(v) for v in re.findall(r"\d+", " ".join(body))]
    m = re.fullmatch(r"(\w+)\.genderRatios!!\.copyOf\(\)\.also \{", head)
    sets = [re.fullmatch(r"it\[(\d+)\] = (\d+)", b) for b in body]
    if not m or not all(sets):
        fail(where, f"can't read `{lines[at].strip()[:80]}` as gender ratios")
    out = kotlin_gender_ratios(f"{m.group(1)}.{field}", where)
    for s in sets:
        out[int(s.group(1))] = int(s.group(2))
    return out


def kotlin_gender_ratios(name, where):
    """The ratios (one byte a species id) of `val genderRatiosX: IntArray by lazy { unhexRatios("..") }`, or of the
    `genderRatios = unhexRatios("..")` inside `hackVal: HackText` (read up to that block's closing brace)."""
    hack, _, field = name.partition(".")
    for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
        with open(path, encoding="utf-8") as fh:
            lines = fh.read().split("\n")
        for n, line in enumerate(lines):
            if field:
                if not re.match(r"^(?:internal )?val " + hack + r": HackText by lazy \{$", line):
                    continue
                for entry in lines[n + 1:]:
                    if entry == "}":
                        break
                    if entry.strip().startswith(field + " = "):
                        return kotlin_ratio_lines(lines, lines.index(entry, n), field, where)
                fail(where, f"{hack} has no `{field} = `")
            elif re.match(r"^(?:internal )?val " + name + r": IntArray (?:by lazy \{|= unhex)", line):
                m = KT_UNHEX.search(line)
                if not m:
                    fail(where, f"{name} isn't one `unhexRatios(\"..\")` line")
                return list(bytes.fromhex(m.group(1)))
    fail(where, f"no gender ratios `{name}` in the app's data/")


def kotlin_text_table(name, kind, where):
    """{id: name} (species, items) or {id: (name, type, power)} (moves) of the Kotlin `val name`;
    `A + B` is A with B's entries laid over it (a language pack)."""
    if " RENAMED " in name:  # `moveData RENAMED moveNamesX`: the base table's moves under another language's names
        base, names = [n.strip() for n in name.split(" RENAMED ")]
        t = kotlin_text_table(base, kind, where)
        ren = kotlin_text_table(names, "species", where)
        return {k: ((ren.get(k, v[0]),) + tuple(v[1:])) for k, v in t.items()}
    if name.startswith("UPPER "):  # a game that prints its names in capitals (Config.gameCase)
        t = kotlin_text_table(name[6:], kind, where)
        return {k: ((v[0].upper(),) + tuple(v[1:]) if kind == "moves" else v.upper()) for k, v in t.items()}
    if "+" in name:
        merged = {}
        for part in name.split("+"):
            merged.update(kotlin_text_table(part.strip(), kind, where))
        return merged
    if "." in name:  # `hackVal.field`: one named table inside a HackText(...) the app lays over its base game
        hack, field = name.split(".")
        return kotlin_hack_table(hack, field, kind, where)
    for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
        with open(path, encoding="utf-8") as fh:
            lines = fh.read().split("\n")
        for n, line in enumerate(lines):
            m = KT_MAP.match(line) or KT_MAP_OVER.match(line)
            if not m or m.group(1) != name:
                continue
            if m.group(2) and m.group(2) != TEXT_KINDS[kind] and not (kind == "mapsecs" and m.group(2) == "String"):
                fail(where, f"{name} is a Map<Int, {m.group(2)}>, not a {kind} table")
            table = dict(kotlin_text_table(m.group(3), kind, where)) if m.re is KT_MAP_OVER else {}
            for entry in lines[n + 1:]:
                if entry.strip() == "mapOf(":
                    continue
                if entry.strip() in (")", ") }"):
                    return table
                if not entry.strip() or entry.strip().startswith("//"):
                    continue
                if kind == "typeChart":
                    e = KT_INT_ENTRY.match(entry)
                    if e:
                        table[int(e.group(1), 0)] = int(e.group(2))
                        continue
                if kind == "speciesTypes":
                    e = KT_TYPES_ENTRY.match(entry)
                    if e:
                        table[int(e.group(1), 0)] = tuple(255 if g == "TYPE_NONE" else int(g) for g in e.groups()[1:])
                        continue
                e = KT_MOVE_ENTRY.match(entry) if kind == "moves" else KT_STR_ENTRY.match(entry)
                if not e and kind == "mapsecs":
                    e = KT_MAPSEC_ENTRY.match(entry)
                if not e and kind == "typeNames":  # several to a line (the retail table)
                    pairs = re.findall(r'(\d+) to "([^"]*)"', entry)
                    if pairs:
                        table.update({int(k): v for k, v in pairs})
                        continue
                if not e:
                    fail(where, f"{os.path.basename(path)}: can't read {entry.strip()!r} in {name}")
                value = kt_unescape(e.group(2), where)
                table[int(e.group(1), 0)] = (value, 255 if e.group(3) == "TYPE_NONE" else int(e.group(3)), int(e.group(4))) if kind == "moves" else value
            fail(where, f"{name} in {os.path.basename(path)} never closes")
    fail(where, f"no `val {name}` in the app's data/")


def kotlin_hack_table(hack, field, kind, where):
    for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
        with open(path, encoding="utf-8") as fh:
            lines = fh.read().split("\n")
        for n, line in enumerate(lines):
            if not re.match(r"^(?:internal )?val " + hack + r": HackText by lazy \{$", line):
                continue
            for m in range(n + 1, len(lines)):
                if lines[m] == "}":  # the HackText's own closing brace: another hack's table isn't this one's
                    break
                one = re.fullmatch(field + r" = mapOf\((.*)\),?", lines[m].strip()) if kind in ("typeNames", "mapsecs") else None
                if one:  # all on one line (Epsilon Emerald's `typeNames = mapOf(18 to "Fairy"),`)
                    return {int(k): kt_unescape(v, where) for k, v in re.findall(r'(\d+) to "((?:[^"\\]|\\.)*)"', one.group(1))}
                # `base.moves + mapOf(`: what this build lays over another's, whose own table the TOML names before it.
                if not re.fullmatch(field + r" = (?:base\." + field + r" \+ )?mapOf\(", lines[m].strip()):
                    continue
                table = {}
                for entry in lines[m + 1:]:
                    if entry.strip() in ("),", ")"):
                        return table
                    if not entry.strip() or entry.strip().startswith("//"):
                        continue
                    if kind == "typeChart":
                        e = KT_INT_ENTRY.match(entry)
                    elif kind == "speciesTypes":
                        e = KT_TYPES_ENTRY.match(entry)
                    else:
                        e = (KT_MOVE_ENTRY if kind == "moves" else KT_STR_ENTRY).match(entry)
                    if not e:
                        fail(where, f"{os.path.basename(path)}: can't read {entry.strip()!r} in {hack}.{field}")
                    k = int(e.group(1), 0)
                    if kind == "typeChart":
                        table[k] = int(e.group(2))
                    elif kind == "speciesTypes":
                        table[k] = tuple(255 if g == "TYPE_NONE" else int(g) for g in e.groups()[1:])
                    elif kind == "moves":
                        table[k] = (kt_unescape(e.group(2), where), 255 if e.group(3) == "TYPE_NONE" else int(e.group(3)), int(e.group(4)))
                    else:
                        table[k] = kt_unescape(e.group(2), where)
                fail(where, f"{hack}.{field} never closes")
            fail(where, f"{hack} has no `{field} = mapOf(`")
    fail(where, f"no `val {hack}: HackText` in the app's data/")


def c_string(v):
    return '"' + v.replace("\\", "\\\\").replace('"', '\\"') + '"'


def ident(val):
    return re.sub(r"\W+", "_", val)


def c_text(texts, rel):
    """pd_text_gen.c: one dense array per Kotlin table (shared by the configs naming it), one struct pd_text per config."""
    arrays, structs = {}, []
    kinds = ("species", "items", "moves", "typeNames", "typeChart", "speciesTypes", "genderRatios", "mapsecs")
    for key, (spec, where) in texts.items():
        refs = []
        for kind in kinds:
            if kind not in spec:
                refs.append(("0", "0"))
                continue
            val = spec[kind]
            if val not in arrays:
                arrays[val] = (kind, kotlin_gender_ratios(val, where) if kind == "genderRatios" else kotlin_text_table(val, kind, where))
            table = arrays[val][1]
            refs.append((f"pd_{ident(val)}", str(len(table) if kind in ("typeChart", "genderRatios") else max(table) + 1)))
        structs.append((key, refs))
    out = [
        f"// Generated by scripts/gen_gamedata.py from the app's SpeciesNames*.kt / ItemNames*.kt / MoveData*.kt / TypeChart*.kt /",
        f"// SpeciesTypes*.kt / MapSecData*.kt ({rel}'s [text.*]) - don't edit by hand: change the Kotlin or the TOML and run `make gamedata`.",
        "// A hack's own names, dense by id (NULL = none); a config without one reads retail's (pd_tables.c).",
        '#include "pd_game.h"',
        '#include "pd_tables.h"',
    ]
    for val, (kind, table) in arrays.items():
        n = len(table) if kind in ("typeChart", "genderRatios") else max(table) + 1
        if kind == "genderRatios":
            out += ["", f"static const uint8_t pd_{ident(val)}[{n}] = {{"]
            out += [f"    {', '.join(str(v) for v in table[i:i + 24])}," for i in range(0, n, 24)]
        elif kind == "moves":
            out += ["", f"static const struct pd_move_info pd_{ident(val)}[{n}] = {{"]
            out += [f"    [{i}] = {{ {c_string(v[0])}, {v[1]}, {v[2]} }}," for i, v in sorted(table.items())]
        elif kind == "typeChart":
            out += ["", f"static const struct pd_type_pair pd_{ident(val)}[{n}] = {{"]
            out += [f"    {{ {k // 100}, {k % 100}, {v} }}," for k, v in sorted(table.items())]
        elif kind == "speciesTypes":
            out += ["", f"static const uint8_t pd_{ident(val)}[{n}][2] = {{"]
            out += [f"    [{i}] = {{ {v[0]}, {v[1]} }}," for i, v in sorted(table.items())]
        else:
            out += ["", f"static const char* const pd_{ident(val)}[{n}] = {{"]
            out += [f"    [{i}] = {c_string(v)}," for i, v in sorted(table.items())]
        out.append("};")
    for key, refs in structs:
        out += ["", f"const struct pd_text pd_text_{key} = {{"]
        for field, (arr, n) in zip(kinds, refs):
            out.append(f"    .{field} = {arr}, .{field}Count = {n},")
        if texts[key][0].get("mapsecsRom"):
            out.append("    .mapsecsRom = true,")
        out.append("};")
    return "\n".join(out) + "\n"


def c_packed_bag(key, spec, where):
    """A [packed_bag.*]: a bag with a bit per machine and a pocket per item (pd_game.h's struct pd_packed_bag), its tables the
    app's Kotlin vals (an IntArray of items, a Map of item to POCKET_*, whose numbers PD_POCKET_* keeps)."""
    def lines_of(name, head):
        for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
            with open(path, encoding="utf-8") as fh:
                m = re.search(r"^(?:internal )?val " + name + head + r"(.*?)^(?:    )?\)$", fh.read(), re.M | re.S)
            if m:
                return m.group(1)
        fail(where, f"no `val {name}` in the app's data/")
    flags = [int(v) for v in re.findall(r"\d+", lines_of(spec["flagItems"], r": IntArray = intArrayOf\("))]
    pockets = {int(k): int(v) for k, v in re.findall(r"(\d+) to (\d+)", lines_of(spec["itemPockets"], r": Map<Int, Int> by lazy \{\s*mapOf\("))}
    if not flags or not pockets:
        fail(where, f"[packed_bag.{key}] read no items")
    n = max(pockets) + 1
    out = ["", f"// [packed_bag.{key}]: {spec['flagItems']}, {spec['itemPockets']} (0xFF = no such item).",
           f"static const uint16_t pd_packed_{key}_flags[{len(flags)}] = {{"]
    out += [f"    {', '.join(str(v) for v in flags[i:i + 24])}," for i in range(0, len(flags), 24)]
    out += ["};", f"static const uint8_t pd_packed_{key}_pockets[{n}] = {{"]
    out += [f"    {', '.join(str(pockets.get(j, 255)) for j in range(i, min(i + 24, n)))}," for i in range(0, n, 24)]
    out += ["};", f"const struct pd_packed_bag pd_packed_bag_{key} = {{", f"    .stride = {int(spec['stride'])}, .flagPocket = {int(spec['flagPocket'])},",
            f"    .flagItems = pd_packed_{key}_flags, .flagCount = {len(flags)},",
            f"    .itemPockets = pd_packed_{key}_pockets, .itemPocketCount = {n},", "};"]
    return "\n".join(out) + "\n"


def c_loose_table(key, spec, where):
    """A [table.*]: one of the app's tables on its own, sparse (pd_tables.h's pd_species_types_row / pd_type_pair rows)."""
    kind = spec.get("kind")
    if kind not in ("speciesTypes", "typeChart"):
        fail(where, f"[table.{key}]: kind is speciesTypes or typeChart")
    t = kotlin_text_table(spec["from"], kind, where)
    struct, rows = (("pd_species_types_row", [f"{{ {k}, {a}, {b} }}" for k, (a, b) in sorted(t.items())]) if kind == "speciesTypes" else
                    ("pd_type_pair", [f"{{ {k // 100}, {k % 100}, {v} }}" for k, v in sorted(t.items())]))
    out = ["", f"// [table.{key}]: {spec['from']}.", f"const struct {struct} pd_table_{key}[] = {{"]
    out += [f"    {', '.join(rows[i:i + 8])}," for i in range(0, len(rows), 8)]
    return "\n".join(out + ["};", f"const int pd_table_{key}_count = {len(rows)};"]) + "\n"


def c_target(path, configs, records, schema):
    rel = os.path.relpath(path, ROOT)
    tables = read_toml(path)
    top = {k: v for k, v, *_ in tables[0]["entries"]}
    names, parts, wanted, texts, packed, loose = {}, {}, [], {}, {}, {}
    for tab in tables[1:]:
        where = f"{rel}:{tab['line']}"
        entries = {k: (v, line) for k, v, _, _, line in tab["entries"]}
        if tab["name"] == "names" or tab["name"].startswith("names."):
            node = names
            for p in tab["name"].split(".")[1:]:
                node = node.setdefault(p, {})
            node.update({k: v for k, (v, _) in entries.items()})
        elif tab["name"].startswith("text."):
            key = tab["name"][5:]
            if key not in configs:
                fail(where, f"{key} isn't a config")
            for k in entries:
                if k not in TEXT_KINDS:
                    fail(where, f"[text.{key}]: `{k}` isn't one of species / items / moves / typeNames / typeChart / speciesTypes / genderRatios / mapsecs / mapsecsRom")
            texts[key] = ({k: v for k, (v, _) in entries.items()}, where)
        elif tab["name"].startswith("packed_bag."):
            packed[tab["name"][11:]] = ({k: v for k, (v, _) in entries.items()}, where)
        elif tab["name"].startswith("table."):
            loose[tab["name"][6:]] = ({k: v for k, (v, _) in entries.items()}, where)
        elif tab["name"].startswith("part."):
            parts[tab["name"][5:]] = [(k, v, f"{rel}:{line}") for k, (v, line) in entries.items()]
        elif tab["name"].startswith("config."):
            key = tab["name"][7:]
            if key not in configs:
                fail(where, f"{key} isn't a config")
            for p in entries.get("parts", ([], 0))[0]:
                if p not in parts:
                    fail(where, f"no [part.{p}]")
            attached = entries.get("records", ({}, 0))[0]
            for name in attached.values():
                if records.get(name, {}).get("kind") != "record":
                    fail(where, f"{name} isn't a record in gamedata/gen3/records/")
            # `set = { field = value }`: config fields the target sets itself, as the app's code does with a .copy(...)
            # (retail FireRed rev 0's trainer card: Poller.kt's NATIVE_FIRERED_REV0.copy(trainerCard = ...)).
            for f in entries.get("set", ({}, 0))[0]:
                if f not in schema["fields"]:
                    fail(where, f"set: `{f}` isn't a config field")
            # `values = { cfield = value }`: a C field's value the config doesn't hold at all (the app keeps it in Kotlin:
            # PokeDaisyActivity.switchAddrsFor's party menu grid).
            wanted.append((key, entries["name"][0], entries["parts"][0], tab["lead"], where, attached,
                           entries.get("set", ({}, 0))[0], entries.get("values", ({}, 0))[0]))
        else:
            fail(where, f"unexpected [{tab['name']}]")
    lists = {n: r for n, r in records.items() if r["kind"] == "list"}
    res = Resolver(configs, records, schema)
    res.attached = {w[0]: w[5] for w in wanted}
    res.overrides = {w[0]: w[6] for w in wanted}
    out = [
        f"// Generated by scripts/gen_gamedata.py from gamedata/ ({rel}) - don't edit by hand: change",
        "// the TOML there and run `make gamedata` (gamedata/README.md). Included by pd_game.c only.",
        f"#ifndef PD_CONFIGS_GEN_H",
        f"#define PD_CONFIGS_GEN_H",
        "",
        f'#include "pd_game.h"',
    ]
    out += [f"extern const struct pd_text pd_text_{key};" for key in texts]
    out += [f"extern const struct pd_packed_bag pd_packed_bag_{key};" for key in packed]
    for key, cname, want, lead, where, _, _, values in wanted:
        c = configs[key]
        out.append("")
        out += kt_comments(lead, "")
        out.append(f"// {c['file']}: {key} ({', '.join(want)})")
        out.append(f"static const struct {top['struct']} {top['prefix']}{cname} = {{")
        for part in want:
            for field, spec, fwhere in parts[part]:
                spec_path, none = (spec["path"], spec.get("none")) if isinstance(spec, dict) else (spec, None)
                if field in values:  # a value the config doesn't hold (the app keeps it in Kotlin)
                    v, f = values[field], {"type": "bool" if isinstance(values[field], bool) else "int"}
                else:
                    v, f = res.walk(key, spec_path, fwhere)
                out.append(f"    .{field} = {c_value(v, f, names, lists, fwhere, none)},")
        done = {field for part in want for field, *_ in parts[part]}
        for field, v in values.items():  # a value of a field no part names
            if field not in done:
                out.append(f"    .{field} = {c_value(v, {'type': 'bool' if isinstance(v, bool) else 'int'}, names, lists, where, None)},")
        if key in texts:
            out.append(f"    .text = &pd_text_{key},")
        out.append("};")
    out += ["", "#endif"]
    outputs = [(os.path.join(ROOT, top["output"]), "\n".join(out) + "\n")]
    if texts:
        outputs.append((os.path.join(ROOT, top["text_output"]), c_text(texts, rel) + "".join(c_packed_bag(k, v, w) for k, (v, w) in packed.items())
                        + "".join(c_loose_table(k, v, w) for k, (v, w) in loose.items())))
    if "kit_output" in top:
        outputs.append((os.path.join(ROOT, top["kit_output"]), c_kit(top, rel, names, parts, wanted, lists, res, configs, records, schema)))
    if "blocked_output" in top:
        outputs.append((os.path.join(ROOT, top["blocked_output"]), c_blocked(rel)))
    return outputs


# --- games removed at their makers' request: the port's copy of the app's list (pd_blocked_gen.c) ---

def c_blocked(rel):
    """BlockedGames.kt as C. The app's list is the only one written by hand: anything here it can't read stops the build."""
    with open(os.path.join(ROOT, BLOCKED_GAMES), encoding="utf-8") as f:
        kt = re.sub(r"/\*.*?\*/", "", f.read(), flags=re.S)
    with open(os.path.join(ROOT, BLOCKED_SHA1S), encoding="utf-8") as f:
        sha1s = dict(re.findall(r'const val (\w+_SHA1)\s*=\s*"([0-9a-fA-F]{40})"', f.read()))

    def text(src, what):
        """A string, strings added up, or the name of a val that is one of those."""
        src = src.strip().rstrip(",")
        if re.fullmatch(r"\w+", src):
            m = re.search(rf"val {src}\s*=\s*((?:\"[^\"]*\"\s*\+?\s*)+)", kt)
            src = m.group(1) if m else ""
        if not re.fullmatch(r'\s*"[^"\\$]*"(\s*\+\s*"[^"\\$]*")*\s*', src):
            fail(rel, f"{BLOCKED_GAMES}: can't read {what}")
        return "".join(re.findall(r'"([^"]*)"', src))

    games = []
    for m in re.finditer(r"val (\w+) = BlockedGame\((.*?)\n    \)", kt, re.S):
        name, body = m.group(1), m.group(2)
        part = dict(re.findall(r"(?ms)^        (\w+) = (.*?)(?=^        \w+ = |\Z)", re.sub(r"(?m)//.*$", "", body.replace("https://", "https:@@")) + "\n"))
        shas = re.findall(r"TelemetrySampler\.(\w+)", part.get("sha1s", ""))
        crcs = re.findall(r'"([0-9a-f]{8})"', part.get("crc32s", ""))
        if not shas or len(shas) != len(crcs) or any(n not in sha1s for n in shas):
            fail(rel, f"{BLOCKED_GAMES}: {name}'s hashes couldn't be read (a SHA-1 and a CRC32 for each ROM)")
        action = part.get("action", "").strip().rstrip(",").replace("https:@@", "https://")
        if re.fullmatch(r"\w+", action):
            a = re.search(rf"val {action}\s*=\s*(BlockedAction\([^)]*\))", kt)
            action = a.group(1) if a else "?"
        link = re.fullmatch(r'BlockedAction\("([^"]*)", "(https://[^"]*)"\)', action)
        if action and not link:
            fail(rel, f"{BLOCKED_GAMES}: can't read {name}'s action")
        games.append((name, text(part.get("title", ""), f"{name}'s title"), text(part.get("reason", ""), f"{name}'s reason"),
                      link.groups() if link else None, [sha1s[n].lower() for n in shas], crcs))
    listed = re.search(r"val ALL: List<BlockedGame> = listOf\(([^)]*)\)", kt)
    names = [n.strip() for n in listed.group(1).split(",") if n.strip()] if listed else []
    if names != [g[0] for g in games]:
        fail(rel, f"{BLOCKED_GAMES}: ALL has {names}, the games read are {[g[0] for g in games]}")
    out = ["// Generated by scripts/gen_gamedata.py from the app's BlockedGames.kt - don't edit by hand: change the list",
           "// there and run `make gamedata`. Games PokeDaisy doesn't read, at their makers' request (pd_blocked.h).",
           '#include "pd_blocked.h"', "", "const struct pd_blocked_game pd_blocked_games[] = {"]
    for _, title, reason, link, shas, crcs in games:
        out += [f'    {{ "{title}",', f'      "{reason}",',
                f'      "{link[0]}", "{link[1]}",' if link else "      NULL, NULL,",
                "      { " + ",\n        ".join(f'"{x}"' for x in shas) + " },",
                "      { " + ", ".join(f"0x{c}" for c in crcs) + " } },"]
        if len(shas) >= BLOCKED_ROMS_MAX:
            fail(rel, f"{BLOCKED_GAMES}: more ROMs of one game than pd_blocked.h's PD_BLOCKED_ROMS")
    out += ["    { NULL, NULL, NULL, NULL, { NULL }, { 0 } },", "};"]
    return "\n".join(out) + "\n"


# --- game kits on the 3DS / desktop core: what a kit's [config] may set there (3ds/core/pd_kit.c) ---

# The records the target attaches (`@items.`) and where a kit's [config] spells the same one out.
KIT_ATTACHED = {"items": "fieldItems", "flash": "fieldItems.flash", "tm": "fieldItems.tm", "tradeevo": "fieldItems.tradeEvo"}


def c_kit_field(path, schema, where):
    """The schema field a target's path ends in (an index into a list: that list's element)."""
    fields, f = schema, None
    for p in path.split("."):
        if p.isdigit():
            return dict(f, type="long", default=None, index=True)
        f = fields["fields"].get(p)
        if f is None:
            fail(where, f"{path}: no `{p}` in {fields['class']}")
        if "record" in f:
            fields = load_schema(f["record"])
    return f


def c_kit(top, rel, names, parts, wanted, lists, res, configs, records, schema):
    """pd_kit_fields_gen.h: every config field the port reads by the name a kit gives it, the configs and records a kit may
    build on, and the values it may name. Everything comes from the target's own parts, so a kit can set what the port reads."""
    struct, prefix = top["struct"], top["prefix"]
    blocked = blocked_keys(configs)
    out = [
        f"// Generated by scripts/gen_gamedata.py from gamedata/ ({rel}) - don't edit by hand: change",
        "// the TOML there and run `make gamedata` (gamedata/README.md). Included by pd_game.c only (pd_kit.h reads it).",
        "#ifndef PD_KIT_FIELDS_GEN_H",
        "#define PD_KIT_FIELDS_GEN_H",
        "",
        '#include "pd_kit.h"',
    ]
    specs = []  # (C field, the kit's path, the path the resolver follows, none, where)
    for part in parts.values():
        for field, spec, where in part:
            path, none = (spec["path"], spec.get("none")) if isinstance(spec, dict) else (spec, None)
            kit = path
            if path.startswith("@"):
                head, _, tail = path[1:].partition(".")
                kit = f"{KIT_ATTACHED[head]}.{tail}"
            specs.append((field, kit, path, none, where))

    # Configs a kit may build on that the port has no game for (retail before the app lays its own pages over it).
    extra = []
    for key in top.get("kit_bases", []):
        if key not in configs:
            fail(rel, f"kit_bases: {key} isn't a config")
        cname = f"PD_KIT_BASE_{key.upper()}"
        extra.append((key, cname))
        out += ["", f"static const struct {struct} {cname} = {{"]
        for field, _, path, none, where in specs:
            if not path.startswith("@"):
                v, f = res.walk(key, path, where)
                out.append(f"    .{field} = {c_value(v, f, names, lists, where, none)},")
        out.append("};")
    bases = [(w[0], f"{prefix}{w[1]}") for w in wanted if w[0] not in blocked] + extra
    out += ["", "const struct pd_kit_base pd_kit_bases[] = {"]
    out += [f'    {{ "{k}", &{c} }},' for k, c in sorted(bases)] + ["    { NULL, NULL },", "};"]

    # A record by name: a config that has it, whose fields under the record's path are then the record's values.
    found = {}
    for key, cname in bases:
        fields = dict(res.config_fields(key))
        fields.update(res.overrides.get(key, {}))
        todo = [(n, v) for n, v in fields.items()]
        todo += [(KIT_ATTACHED[n], r) for n, r in res.attached.get(key, {}).items()]
        while todo:
            path, v = todo.pop()
            if isinstance(v, str) and records.get(v, {}).get("kind") == "record":
                found.setdefault((v, path), cname)
                todo += [(f"{path}.{n}", x) for n, x in res.record_fields(v, rel)[0].items()]
    out += ["", "const struct pd_kit_record pd_kit_records[] = {"]
    out += [f'    {{ "{n}", "{p}", &{c} }},' for (n, p), c in sorted(found.items())] + ["    { NULL, NULL, NULL },", "};"]

    # The values a kit may name: the target's own C names.
    ptrs, nums = [], []
    for k, v in names.items():
        if isinstance(v, dict):
            nums += [(k2, c) for k2, c in v.items()] + [(f"{k}.{k2}", c) for k2, c in v.items()]
        elif v.startswith("&"):
            ptrs.append((k, v))
    out += ["", "const struct pd_kit_value pd_kit_values[] = {"]
    out += [f'    {{ "{k}", {c}, 0 }},' for k, c in sorted(ptrs)]
    out += [f'    {{ "{k}", NULL, {c} }},' for k, c in sorted(nums)] + ["    { NULL, NULL, 0 },", "};"]

    # The bag orders the configs name, for a kit that names one too.
    orders = {}
    for key in configs:
        if key in blocked:
            continue
        v = dict(res.config_fields(key)).get("bagPocketOrder")
        if isinstance(v, str) and v not in orders:
            orders[v] = [POCKET_C[i] for i in lists[v]["items"]] if v in lists else kotlin_pocket_order(v, lists, rel)
    out += ["", "const struct pd_kit_order pd_kit_orders[] = {"]
    out += [f'    {{ "{n}", {len(o)}, {{ {", ".join(o)} }} }},' for n, o in sorted(orders.items())] + ["    { NULL, 0, { 0 } },", "};"]

    kinds = {"int": "PD_KF_NUMBER", "long": "PD_KF_NUMBER", "bool": "PD_KF_BOOL", "string": "PD_KF_TEXT", "item_descs": "PD_KF_ITEM_DESCS",
             "long_list": "PD_KF_LIST", "int_list": "PD_KF_LIST", "int_set": "PD_KF_LIST", "long_set": "PD_KF_LIST", "int_map": "PD_KF_PAIRS"}
    out += ["", f"#define FIELD(path, f, kind, none, def, ...) {{ path, offsetof(struct {struct}, f), sizeof(((struct {struct}*) 0)->f), kind, none, def, __VA_ARGS__ }}",
            f"#define LIST(path, f, kind) {{ path, offsetof(struct {struct}, f), sizeof(((struct {struct}*) 0)->f), kind, "
            f"(int) sizeof(((struct {struct}*) 0)->f[0]), 0, NULL }}",
            "const struct pd_kit_field pd_kit_fields[] = {"]
    for field, kit, path, none, where in specs:
        head = path.partition(".")[0]
        f = c_kit_field(kit, schema, where)
        if field == "bagOrder":
            out.append(f'    FIELD("{kit}", {field}, PD_KF_POCKETS, PD_KIT_NO_NONE, 0, NULL),')
            continue
        kind = kinds.get(f["type"])
        if kind in ("PD_KF_LIST", "PD_KF_PAIRS"):
            out.append(f'    LIST("{kit}", {field}, {kind}),')
            continue
        if kind is None:
            kind = "PD_KF_NAMED"
        num, ptr = "0", "NULL"
        default = None if f["required"] else f["default"]
        if default is not None and default != NONE:
            try:
                c = c_value(default, f, names, lists, where, none)
            except GameDataError:
                c = "0"
            if c.startswith(("&", '"')):
                ptr = c
            elif re.fullmatch(r"-?(0x[0-9A-Fa-f]+|\d+)|true|false|PD_\w+", c):
                num = c
        out.append(f'    FIELD("{kit}", {field}, {kind}, {"PD_KIT_NO_NONE" if none is None else none}, {num}, {ptr}),')
    out += ["    { NULL, 0, 0, 0, 0, 0, NULL },", "};", "#undef FIELD", "#undef LIST", "", "#endif"]
    return "\n".join(out) + "\n"


# --- Game Boy games (3ds/core/pd_gb_gen.c): their names, type tables and the small int tables the readers use ---

GB_TEXTS = {
    # key: (species, items, moves, typeNames, typeChart, speciesTypes), as the app's ActiveTables picks them
    "gb_yellow": ("speciesNamesYellow", "itemNamesYellow", "moveDataYellow", "typeNamesYellow",
                  "typeEffectivenessYellow", "speciesTypeDataYellow"),
    "gb_yellow_de": ("speciesNamesYellow + speciesNamesYellowDe", "itemNamesYellow + itemNamesYellowDe",
                    "moveDataYellow RENAMED moveNamesYellowDe", "typeNamesYellow", "typeEffectivenessYellow",
                    "speciesTypeDataYellow"),
    "gb_yellow_fr": ("speciesNamesYellow + speciesNamesYellowFr", "itemNamesYellow + itemNamesYellowFr",
                    "moveDataYellow RENAMED moveNamesYellowFr", "typeNamesYellow", "typeEffectivenessYellow",
                    "speciesTypeDataYellow"),
    "gb_yellow_it": ("speciesNamesYellow + speciesNamesYellowIt", "itemNamesYellow + itemNamesYellowIt",
                    "moveDataYellow RENAMED moveNamesYellowIt", "typeNamesYellow", "typeEffectivenessYellow",
                    "speciesTypeDataYellow"),
    "gb_yellow_es": ("speciesNamesYellow + speciesNamesYellowEs", "itemNamesYellow + itemNamesYellowEs",
                    "moveDataYellow RENAMED moveNamesYellowEs", "typeNamesYellow", "typeEffectivenessYellow",
                    "speciesTypeDataYellow"),
    "gb_yellow_legacy": ("speciesNamesYellow", "itemNamesYellow", "moveDataYellowLegacy", "typeNamesYellowLegacy",
                         "typeEffectivenessYellowLegacy", "speciesTypeDataYellow"),
    "gb_pure_rgb": ("speciesNamesPureRgb", "itemNamesPureRgb", "moveDataPureRgb", "typeNamesPureRgb",
                    "typeEffectivenessPureRgb", "speciesTypeDataPureRgb"),
    "gb_brown": ("speciesNamesBrown", "itemNamesBrown", "moveDataBrown", "typeNamesBrown", "typeEffectivenessBrown",
                 "speciesTypeDataBrown"),
    "gb_brown_v601": ("speciesNamesBrown", "itemNamesBrownV601", "moveDataBrownV601", "typeNamesBrown",
                      "typeEffectivenessBrown", "speciesTypeDataBrown"),
    "gb_shin_red": ("speciesNamesYellow", "itemNamesShinRed", "moveDataShinRed", "typeNamesShinRed",
                    "typeEffectivenessShinRed", "speciesTypeDataYellow"),
    "gb_crystal": ("speciesNamesCrystal", "itemNamesCrystal", "moveDataCrystal", "typeNamesCrystal",
                   "typeEffectivenessCrystal", "speciesTypeDataCrystal"),
    "gb_gold_silver": ("speciesNamesCrystal", "itemNamesGoldSilver", "moveDataCrystal", "typeNamesCrystal",
                       "typeEffectivenessCrystal", "speciesTypeDataCrystal"),
    "gb_crystal_de": ("speciesNamesCrystal + speciesNamesCrystalDe", "itemNamesCrystal + itemNamesCrystalDe",
                      "moveDataCrystal RENAMED moveNamesCrystalDe", "typeNamesCrystal", "typeEffectivenessCrystal",
                      "speciesTypeDataCrystal"),
    "gb_gold_silver_de": ("speciesNamesCrystal + speciesNamesGoldSilverDe", "itemNamesGoldSilver + itemNamesGoldSilverDe",
                          "moveDataCrystal RENAMED moveNamesGoldSilverDe", "typeNamesCrystal", "typeEffectivenessCrystal",
                          "speciesTypeDataCrystal"),
    "gb_crystal_clear": ("speciesNamesCrystal", "itemNamesCrystalClear", "moveDataCrystal", "typeNamesCrystal",
                         "typeEffectivenessCrystal", "speciesTypeDataCrystal"),
    "gb_prism": ("speciesNamesPrism", "itemNamesPrism", "moveDataPrism", "typeNamesPrism",
                 "typeEffectivenessPrism", "speciesTypeDataPrism"),
    "gb_ambrosia": ("speciesNamesAmbrosia", "itemNamesAmbrosia", "moveDataAmbrosia", "typeNamesAmbrosia",
                    "typeEffectivenessAmbrosia", "speciesTypeDataAmbrosia"),
    "gb_polished": ("speciesNamesPolishedCrystal", "itemNamesPolishedCrystal", "moveDataPolishedCrystal",
                    "typeNamesPolishedCrystal", "typeEffectivenessPolishedCrystal", "speciesTypeDataPolishedCrystal"),
    "gb_polished_faithful": ("speciesNamesPolishedCrystal",
                             "itemNamesPolishedCrystal + itemNamesPolishedCrystalFaithfulChanges",
                             "moveDataPolishedCrystal + moveDataPolishedCrystalFaithfulChanges",
                             "typeNamesPolishedCrystal", "typeEffectivenessPolishedCrystal",
                             "speciesTypeDataPolishedCrystal + speciesTypeDataPolishedCrystalFaithfulChanges"),
    **{f"gb_polished_v330{c}": ("speciesNamesPolishedCrystal", f"itemNamesPolishedCrystal + itemNamesPolishedCrystalV330{k}Changes",
                                f"moveDataPolishedCrystal + moveDataPolishedCrystalV330{k}Changes", "typeNamesPolishedCrystal",
                                "typeEffectivenessPolishedCrystal",
                                f"speciesTypeDataPolishedCrystal + speciesTypeDataPolishedCrystalV330{k}Changes")
       for c, k in (("", ""), ("_faithful", "Faithful"))},
}
# Their place names (ActiveTables' activeMapSecData): Gen 1 by wCurMap, Gen 2 by landmark.
GB_MAPSECS = {"gb_yellow": "mapSecDataYellow", "gb_yellow_legacy": "mapSecDataYellow",
              **{f"gb_yellow_{l}": f"mapSecDataYellow + mapNamesYellow{l.capitalize()}" for l in ("de", "fr", "it", "es")},
              "gb_brown": "mapSecDataBrown", "gb_brown_v601": "mapSecDataBrownV601",
              "gb_shin_red": "mapSecDataYellow", "gb_pure_rgb": "mapSecDataPureRgb", "gb_crystal": "mapSecDataCrystal",
              "gb_gold_silver": "mapSecDataGoldSilver",
              "gb_crystal_de": "mapSecDataCrystal + landmarkNamesCrystalDe",
              "gb_gold_silver_de": "mapSecDataGoldSilver + landmarkNamesGoldSilverDe", "gb_crystal_clear": "mapSecDataCrystalClear", "gb_prism": "mapSecDataPrism",
              "gb_ambrosia": "mapSecDataAmbrosia",
              "gb_polished": "mapSecDataPolishedCrystal", "gb_polished_faithful": "mapSecDataPolishedCrystal",
              **{f"gb_polished_v330{c}": "mapSecDataPolishedCrystal + mapSecDataPolishedCrystalV330Changes" for c in ("", "_faithful")}}
GB_INT_TABLES = {  # C name: (Kotlin intArrayOf val, C element type)
    "pd_gb_internal_to_dex_yellow": "gen1InternalToDexYellow",
    "pd_gb_internal_to_dex_pure_rgb": "gen1InternalToDexPureRgb",
    "pd_gb_internal_to_dex_yellow_legacy": "gen1InternalToDexYellowLegacy",
    "pd_gb_internal_to_dex_brown": "gen1InternalToDexBrown",
    "pd_gb_gender_crystal": "gen2GenderRatiosCrystal",
    "pd_gb_gender_prism": "gen2GenderRatiosPrism",
    "pd_gb_gender_ambrosia": "gen2GenderRatiosAmbrosia",
    "pd_gb_gender_polished": "gen2GenderRatiosPolishedCrystal",
    "pd_gb_tm_crystal": "gen2TmItemsCrystal",
    "pd_gb_tm_prism": "gen2TmItemsPrism",
    "pd_gb_tm_ambrosia": "gen2TmItemsAmbrosia",
    "pd_gb_tm_polished": "gen2TmItemsPolishedCrystal",
    "pd_gb_polished_variants": "polishedVariantForms",
}


def kotlin_int_array(name):
    for path in sorted(glob.glob(os.path.join(DATA, "*.kt"))):
        with open(path, encoding="utf-8") as fh:
            m = re.search(r"^val " + name + r" = intArrayOf\((.*?)^\)", fh.read(), re.S | re.M)
        if m:
            items = [i.strip() for i in re.sub(r"//.*", "", m.group(1)).split(",") if i.strip()]
            for i in items:
                if not re.fullmatch(r"-?(?:0x[0-9A-Fa-f]+|\d+)", i):
                    fail("pd_gb_gen.c", f"`val {name}`: `{i}` isn't one number (an expression would shift the table)")
            return [int(i, 0) for i in items]
    fail("pd_gb_gen.c", f"no `val {name} = intArrayOf(` in the app's data/")


def gb_output():
    texts = {k: ({"species": v[0], "items": v[1], "moves": v[2], "typeNames": v[3], "typeChart": v[4],
                  "speciesTypes": v[5], **({"mapsecs": GB_MAPSECS[k]} if k in GB_MAPSECS else {})},
                 "scripts/gen_gamedata.py GB_TEXTS") for k, v in GB_TEXTS.items()}
    text = c_text(texts, "scripts/gen_gamedata.py's GB_TEXTS")
    out = [text.rstrip("\n"), ""]
    for cname, kname in GB_INT_TABLES.items():
        vals = kotlin_int_array(kname)
        ctype = "uint32_t" if max(vals) > 0xFFFF else "uint16_t"
        out += [f"const {ctype} {cname}[{len(vals)}] = {{"]
        out += ["    " + ", ".join(str(v) for v in vals[i:i + 16]) + "," for i in range(0, len(vals), 16)]
        out += ["};", f"const int {cname}_count = {len(vals)};", ""]
    return [(os.path.join(ROOT, "3ds/core/pd_gb_gen.c"), "\n".join(out))]


def main():
    if "--new-schema" in sys.argv:
        i = sys.argv.index("--new-schema")
        try:
            new_schema(*sys.argv[i + 1:i + 4])
        except (TypeError, GameDataError) as e:
            sys.exit(f"gen_gamedata: --new-schema <name> <File.kt> <Class>: {e}")
        return
    try:
        schema = load_schema(CONFIG_SCHEMA)
        configs = load_configs(schema)
        records = load_records()
        outputs = [(KOTLIN_OUT, kotlin(configs, schema)), (RECORDS_OUT, record_kotlin(records)),
                   (KIT_OUT, kit_kotlin(configs, records, schema))]
        for target in sorted(glob.glob(os.path.join(TARGETS, "*.toml"))):
            outputs += c_target(target, configs, records, schema)
        outputs += gb_output()
    except GameDataError as e:
        sys.exit(f"gen_gamedata: {e}")
    summary = f"{len(configs)} configs, {len(records)} records"
    if "--check" in sys.argv:
        stale = [os.path.relpath(path, ROOT) for path, text in outputs
                 if (open(path, encoding="utf-8").read() if os.path.exists(path) else "") != text]
        if stale:
            sys.exit(f"gen_gamedata: {', '.join(stale)} stale or edited by hand - run `make gamedata` and commit the result")
        print(f"gen_gamedata: {len(outputs)} files up to date ({summary})")
        return
    for path, text in outputs:
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(text)
    print(f"gen_gamedata: {summary} -> {', '.join(os.path.relpath(p, ROOT) for p, _ in outputs)}")


if __name__ == "__main__":
    main()
