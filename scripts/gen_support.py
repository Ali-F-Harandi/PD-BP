#!/usr/bin/env python3
"""What works where: support/, checked against the code, written as website/src/data/support.json, the lists of games
(README, docs/ROM_FEATURES.md, the manual: support_games.py) and the app's own table (SupportGen.kt: INFO, N/A rows).

    python3 scripts/gen_support.py            # write them (after the checks)
    python3 scripts/gen_support.py --check    # fail on a wrong or stale answer (make gen-check, CI)
    python3 scripts/gen_support.py --open     # the games nobody has tried on a build, and the cells nothing checks

support/README.md says how the tables are written. The checks, each naming what to change:
  - the tables are well formed, every build a feature's systems need has an answer, manual links point at a heading;
  - a build's code says the same as its answer where the feature names a flag (iOS's overrides, the C cores' host.*,
    the DS and 3DS cores' shell.has*);
  - every row of SETTINGS' groups and every NewFeatures id belongs to a feature, or is listed as not being one;
  - every game of support/games/ answers every tab and column, and every column has a feature;
  - every DOWNLOAD card has a device;
  - every GBA / Game Boy game of compat.json the C cores don't know is a [[limit]], and the DS carts match theirs.
It proves a feature is wired, not that it plays right, and it reads no ROM.
"""
import json
import re
import sys
import tomllib
import unicodedata
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import support_games  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "website/src/data/support.json"
MANUAL = ROOT / "docs/manual/what-works.md"
APP = ROOT / "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/SupportGen.kt"
KOTLIN = ROOT / "shared-ui/src/commonMain/kotlin/com/pokedaisy/app/companion"
VERSION = re.compile(r"^\d+\.\d+\.\d+(\.\d+)?$")
STATES = {"none", "basic", "unchecked"}

problems = []


def bad(where, what):
    problems.append(f"{where}: {what}")


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def answers(feature, build, cell, systems):
    """A cell as {system: {state, since?, note?}} over [systems], the ones this build plays and the feature has."""
    where = f"features.toml: {feature}, {build}"
    out = {s: {"state": "no"} for s in systems}
    for part in cell if isinstance(cell, list) else [cell]:
        if isinstance(part, str):
            part = {"since": part}
        extra = set(part) - {"since", "state", "systems", "note"}
        if extra:
            bad(where, f"unknown {', '.join(sorted(extra))}")
        since = part.get("since", "")
        if since not in ("yes", "no") and not VERSION.match(since):
            bad(where, f'"{since}" is not a version, "yes" or "no"')
        if part.get("state", "part") != "part":
            bad(where, f'state is "part" or left out, not "{part["state"]}"')
        if part.get("state") == "part" and not part.get("note"):
            bad(where, "a part needs a note saying which part")
        for s in part.get("systems", systems):
            if s not in out:
                bad(where, f"{s} is not a system this build plays the feature on")
                continue
            got = {"state": "no" if since == "no" else part.get("state", "yes")}
            if VERSION.match(since):
                got["since"] = since
            if part.get("note"):
                got["note"] = part["note"]
            out[s] = got
    return out


# ---- what the code says ------------------------------------------------------------------------------------------------

def strip_comments(text):
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S)


def assigned(text, owner, name):
    """The values [owner].[name] is given, a chain (a = b = false) by its last one."""
    return [re.split(r"(?<![=!<>])=(?!=)", m.group(1))[-1].strip() for m in
            re.finditer(rf"\b{owner}(?:\.|->)(?:{name})\s*=(?!=)\s*([^;]+);", text)]


def is_off(value):
    return value in ("false", "0")


def code_says(kind, name, build, text, shell_header):
    """Whether the build's code switches [name] on, or None where it never mentions it and that settles nothing."""
    if kind == "app":
        m = re.search(rf"override va[lr] {name}\b([^\n]*)", text)
        return bool(m) and not re.search(r"^\s*(:[^=]+)?(get\(\) *)?= *(false|null|emptyList\(\))\s*$", m.group(1))
    if kind == "core":
        return any(not is_off(v) for v in assigned(text, "host", name))
    default = re.search(rf"\b{name}=(true|false)\b", shell_header)
    if not default:
        bad("features.toml", f"no shell flag {name} in linux/libretro-ds/companion_ui.h")
        return None
    values = assigned(text, "shell", name)
    return any(not is_off(v) for v in values) or (default.group(1) == "true" and not values)


FLAG_BUILDS = {
    "app": ["ios"], "core": ["desktop", "homebrew", "vita"], "ds": ["ds-melonds", "ds-dsperate", "desktop-3ds"],
}


def check_flags(features, builds):
    """Each flag against its answer. Returns how many pairs were compared."""
    text = {b: strip_comments("\n".join(read(p) for p in d["source"])) for b, d in builds.items()}
    header = strip_comments(read("linux/libretro-ds/companion_ui.h"))
    android_only = set(re.search(r"ANDROID_ONLY = setOf\(([^)]*)\)", read(KOTLIN / "SharedSetting.kt")).group(1).split(", "))
    compared, named_shared = 0, set()
    for f in features:
        for kind, name in f.get("flag", {}).items():
            if kind == "shared":
                named_shared.add(name)
                if (name in android_only) == (f["on"].get("ios", "no") != "no"):
                    bad(f"features.toml: {f['id']}, ios", f"SharedSetting.ANDROID_ONLY says otherwise ({name})")
                compared += 1
                continue
            if kind not in FLAG_BUILDS:
                bad(f"features.toml: {f['id']}", f'unknown flag kind "{kind}"')
                continue
            for build in FLAG_BUILDS[kind]:
                if build not in f["on"]:
                    continue
                said = code_says(kind, name, build, text[build], header)
                if said is None:
                    continue
                compared += 1
                got = answers(f["id"], build, f["on"][build], [s for s in builds[build]["systems"] if s in f["systems"]])
                has = any(a["state"] != "no" for a in got.values())
                if said != has:
                    bad(f"features.toml: {f['id']}, {build}",
                        f"says {'it has it' if has else 'no'}, but {builds[build]['source'][0]} "
                        f"{'switches ' + name + ' on' if said else 'never switches ' + name + ' on'}")
                elif kind == "core" and "gb" in got and got["gb"]["state"] != "no":
                    values = [v for v in assigned(text[build], "host", name) if not is_off(v)]
                    if values and all(re.match(r"PD_BE_IS_GBA\(\) *(&&|$)", v) for v in values):
                        bad(f"features.toml: {f['id']}, {build}", f"says gb too, but {name} is for GBA games only")
    for name in android_only - named_shared:
        bad("features.toml", f'no feature has flag shared = "{name}" (SharedSetting.ANDROID_ONLY)')
    return compared


def check_names(features, others):
    """Every settings row and NewFeatures id is a feature's, or listed as not one."""
    rows = read(KOTLIN / "ui/SettingRows.kt")
    consts = dict(re.findall(r'const val (\w+_PAGE) = "([^"]+)"', rows))
    labels = set()
    for start in ("val SETTINGS_GROUPS", "val SETTINGS_PAGES"):
        at = rows.index(start)
        block = strip_comments(rows[at:rows.index("\n)", at)])
        for body in re.findall(r"listOf\(((?:[^()])*)\)", block):
            labels |= {consts.get(x, x.strip('"')) for x in re.findall(r'"[^"]+"|\b\w+_PAGE\b', body)}
    ids = set(re.findall(r'const val (\w+) *= *"', read(KOTLIN / "NewFeatures.kt")))
    for what, known, key in (("settings row", labels, "labels"), ("NewFeatures id", ids, "new")):
        named = [n for f in features + others for n in f.get(key, [])]
        for n in sorted(known - set(named)):
            bad("features.toml", f"no feature names the {what} {n}: give it one, or list it under [[not-feature]]")
        for n in sorted(set(named) - known):
            bad("features.toml", f"{n} is not a {what} any more")
        for n in sorted({n for n in named if named.count(n) > 1}):
            bad("features.toml", f"the {what} {n} is named twice")


def check_game_rules(features):
    """A tab README's table has, no game in two of a feature's lists."""
    for f in features:
        if "tab" in f and f["tab"] not in support_games.TABS:
            bad(f"features.toml: {f['id']}", f"no tab {f['tab']} in support/games/ ({', '.join(support_games.TABS)})")
        if f.get("others", "no") not in ("varies", "no", "yes"):
            bad(f"features.toml: {f['id']}", 'others is "varies", "no" or "yes"')
        if "others" not in f and {"games", "some", "without"} & set(f):
            bad(f"features.toml: {f['id']}", "games, some and without go with others")


def check_games(features, games):
    """support/games/: every game complete, every column a feature, the official ones as the website has them."""
    support_games.check(games, bad, read("docs/ROM_FEATURES.md"))
    used = {f["column"] for f in features if "column" in f}
    for c in set(support_games.COLUMNS) - used:
        bad("features.toml", f'no feature has column = "{c}" (scripts/support_games.py\'s COLUMNS)')
    for c in used - set(support_games.COLUMNS):
        bad("features.toml", f'there is no column "{c}" in support/games/')
    js = read("website/src/lib/gameRows.js")
    site = {a or b for a, b in re.findall(r"""'([^']+)'|"([^"]+)\"""", js[js.index("OFFICIAL = ["):js.index("OFFICIAL_PREFIXES")])}
    here = {g["name"] for g in games if g.get("official") and not g["name"].startswith("Mystery Dungeon: ")}
    for name in site ^ here:
        bad("games/", f"{name}: official here and in website/src/lib/gameRows.js, or in neither")


def check_manual(features, devices):
    def headings(page):
        out = set()
        for line in read(f"docs/manual/{page}").split("\n"):
            m = re.match(r"^#{2,6}\s+(.+?)\s*$", line)
            if m:  # github-slugger's way, which the site uses: letters, digits, "-" and "_" kept, each space a dash
                text = re.sub(r"[`*]", "", m.group(1)).lower()
                out.add("".join(c for c in text if c in " -_" or unicodedata.category(c)[0] in "LNM").replace(" ", "-"))
        return out
    seen = {}
    links = [(f"features.toml: {f['id']}", f["manual"]) for f in features]
    links += [(f"platforms.toml: {d}", v["guide"]) for d, v in devices.items()]
    for where, link in links:
        page, _, anchor = link.partition("#")
        if not (ROOT / "docs/manual" / page).exists():
            bad(where, f"docs/manual/{page} doesn't exist")
            continue
        seen.setdefault(page, headings(page) if anchor else None)
        if anchor:
            if seen[page] is None:
                seen[page] = headings(page)
            if anchor not in seen[page]:
                bad(where, f"docs/manual/{page} has no heading for #{anchor}")


def game_key(game):
    return game["title"], game.get("version") or ""


def check_limits(limits, compat, builds):
    """The C cores' own list (3ds/core/pd_game.c) against the [[limit]]s: all three of its builds read games by it."""
    core = read("3ds/core/pd_game.c").lower()
    games = compat["hacks"] + compat["gameBoy"]
    unread = {game_key(g) for g in games if g["sha1"] not in core}
    listed = {}
    for limit in limits:
        if limit["state"] not in STATES:
            bad("platforms.toml", f'a limit\'s state is one of {", ".join(sorted(STATES))}, not "{limit["state"]}"')
        for b in limit["builds"]:
            if b not in builds:
                bad("platforms.toml", f"a limit names an unknown build, {b}")
        for name in limit["games"]:
            title, _, version = name.partition("|")
            keys = {game_key(g) for g in games if g["title"] == title and (not version or g.get("version") == version)}
            if not keys:
                bad("platforms.toml", f"limit: compat.json has no {name} (renamed, removed or blocked?)")
            if keys - unread:
                bad("platforms.toml", f"limit: the C cores read {name} now (3ds/core/pd_game.c): take it out")
            for k in keys:
                if k in listed:
                    bad("platforms.toml", f"limit: {name} is listed twice")
                listed[k] = limit["state"]
    for title, version in sorted(unread - set(listed)):
        bad("platforms.toml", f"the C cores don't know {title} {version}".rstrip() +
            ": add it to their list (gamedata/targets/3ds.toml, 3ds/core/pd_game.c) or to a [[limit]]")


def check_ds(ds):
    """The DS carts the desktop's companion reads: the nine US bases and the language ports it was generated with."""
    ports = re.search(r"Port ports\[\] = \{(.*?)\};", read("linux/dsperate/data_gen.h"), re.S).group(1)
    known = {"CPUE", "IPKE", "IPGE", "IRBO", "IRAO", "IREO", "IRDO", "ADAE", "APAE"} | set(re.findall(r'"([A-Z0-9]{4})"', ports))
    listed = [*ds["carts"], *ds["part"]]
    if known != set(listed) or len(listed) != len(known):
        bad("platforms.toml", f"ds-companion's carts are {sorted(known)} in linux/dsperate (data_gen.h), not {sorted(listed)}")


def check_downloads(devices):
    cards = set(re.findall(r"^\s*id: '([\w-]+)', name:", read("website/src/lib/downloads.js"), re.M))
    used = {d["download"] for d in devices.values()}
    for c in cards - used:
        bad("platforms.toml", f"no device has the DOWNLOAD card {c} (website/src/lib/downloads.js)")
    for c in used - cards:
        bad("platforms.toml", f"website/src/lib/downloads.js has no DOWNLOAD card {c}")


# ---- the tables --------------------------------------------------------------------------------------------------------

def load():
    with open(ROOT / "support/platforms.toml", "rb") as f:
        platforms = tomllib.load(f)
    with open(ROOT / "support/features.toml", "rb") as f:
        features = tomllib.load(f)
    features["game"] = []
    for name in support_games.FILES:
        with open(ROOT / f"support/games/{name}.toml", "rb") as f:
            features["game"] += [{"file": name} | g for g in tomllib.load(f)["game"]]
    return platforms, features


def version(v):
    return tuple(int(x) for x in v.split(".")) if v[0].isdigit() else (0,)


def expand(where, names, families, known):
    """A list of games with its families spelled out, each a name support/games/ has."""
    out = [g for n in names for g in families.get(n, [n])]
    for g in out:
        if g not in known:
            bad(where, f"no game {g} in support/games/")
    for g in sorted({g for g in out if out.count(g) > 1}):
        bad(where, f"{g} twice")
    return out


def build_json(platforms, table):
    systems, builds, devices = platforms["systems"], platforms["build"], platforms["device"]
    features, groups = table["feature"], {g["id"] for g in table["group"]}
    ids = [f["id"] for f in features]
    for i in sorted({i for i in ids if ids.count(i) > 1}):
        bad("features.toml", f"two features are called {i}")
    allowed = {"id", "group", "label", "says", "systems", "manual", "column", "needs", "tab", "games", "some", "without", "others",
               "labels", "new", "flag", "device", "on"}
    for name, d in devices.items():
        for s, b in d["plays"].items():
            if b not in builds or s not in builds[b]["systems"]:
                bad(f"platforms.toml: {name}", f"plays {s} on {b}, which doesn't")
    known = {g["name"] for g in table["game"] if g.get("tabs")}
    out = []
    for f in features:
        where = f"features.toml: {f['id']}"
        for k in {"id", "group", "label", "says", "systems", "manual", "on"} - set(f):
            bad(where, f"needs {k}")
        if set(f) - allowed:
            bad(where, f"unknown {', '.join(sorted(set(f) - allowed))}")
        if f["group"] not in groups:
            bad(where, f"no group {f['group']}")
        if f.get("needs", "nothing") not in ("nothing", "companion"):
            bad(where, 'needs is "nothing" or "companion"')
        how = [k for k in ("needs", "tab", "column", "others") if k in f]
        if len(how) != 1:
            bad(where, f"say how it depends on the game with one of needs, tab, column or others ({' and '.join(how) or 'none'} now)")
        if not set(f["systems"]) <= set(systems):
            bad(where, "unknown system")
        need = {b for b, d in builds.items() if set(d["systems"]) & set(f["systems"])}
        for b in sorted(need - set(f["on"])):
            bad(where, f"no answer for {b}")
        for b in sorted(set(f["on"]) - need):
            bad(where, f"an answer for {b}, which plays none of its systems")
        for d in set(f.get("device", {})) - set(devices):
            bad(where, f"no device {d}")
        for text in (f["says"], *(p.get("note", "") for c in f["on"].values() for p in (c if isinstance(c, list) else [c]) if isinstance(p, dict))):
            if re.search(r"[–—]| - ", text):
                bad(where, f'a dash in "{text}" (the manual\'s writing rules)')
        by_build = {b: answers(f["id"], b, f["on"][b], [s for s in builds[b]["systems"] if s in f["systems"]])
                    for b in need if b in f["on"]}
        on = {}
        for name, d in devices.items():
            cells = {}
            for s, b in d["plays"].items():
                if s not in f["systems"] or b not in by_build:
                    continue
                own = f.get("device", {}).get(name)
                cell = answers(f["id"], name, own, [s])[s] if own is not None else by_build[b][s]
                # A device or build newer than the feature: there since that one's first release.
                first = max((x["since"] for x in (d, builds[b]) if "since" in x), key=version, default=None)
                if first and cell["state"] != "no" and version(cell.get("since", "0")) < version(first):
                    cell = cell | {"since": first}
                cells[s] = cell
            if cells:
                on[name] = cells
        out.append({k: f[k] for k in ("id", "group", "label", "says", "systems", "manual", "column", "needs", "tab", "others") if k in f} |
                   {k: expand(where, f[k], platforms["families"], known) for k in ("games", "some", "without") if k in f} | {"on": on})

    ds = platforms["ds-companion"]
    for i in set(ds["keeps"]) - set(ids):
        bad("platforms.toml: ds-companion", f"keeps {i}, which is no feature")
    for name, r in ds.get("reads", {}).items():
        if name not in known:
            bad("platforms.toml: ds-companion", f"reads {name}, which support/games/ doesn't have")
        has = set(r["has"]).union(*r.get("later", {}).values())
        for i in has - set(ids):
            bad(f"platforms.toml: ds-companion's {name}", f"has {i}, which is no feature")
        for b, lacks in r.get("without", {}).items():
            if b not in ds["builds"] or set(lacks) - has:
                bad(f"platforms.toml: ds-companion's {name}", f"without {b}: a build of ds-companion's and features in has or later")

    def on_devices(names):
        return {d: [s for s, b in v["plays"].items() if b in names] for d, v in devices.items() if set(v["plays"].values()) & set(names)}
    return {
        "_generated": "by scripts/gen_support.py from support/*.toml: don't edit",
        "systems": [{"id": i, "name": n} for i, n in systems.items()],
        "devices": [{"id": i} | {k: d[k] for k in ("name", "says", "download", "guide", "preview", "note", "since") if k in d} |
                    {"plays": {s: builds[b].get("since") for s, b in d["plays"].items()}} for i, d in devices.items()],
        "groups": table["group"],
        "features": out,
        "limits": [{"devices": on_devices(x["builds"]), "state": x["state"], "games": x["games"]} for x in platforms["limit"]],
        "dsCompanion": {"devices": list(on_devices(platforms["ds-companion"]["builds"])),
                        **{k: platforms["ds-companion"][k] for k in ("carts", "hacks", "keeps", "note")},
                        "reads": {n: {"since": r["since"], "has": r["has"], "later": r.get("later", {}),
                                      "without": {d: lacks for b, lacks in r.get("without", {}).items() for d in on_devices([b])}}
                                  for n, r in ds.get("reads", {}).items()}},
    }


# ---- the manual's page -------------------------------------------------------------------------------------------------

PAGE = """---
title: What works where
summary: Which devices play which games, and what each version of PokeDaisy doesn't have yet.
section: start
order: 6
keywords: [compatibility, platform, platforms, differences, supported, missing feature, which version, comparison, compare, windows vs android, ios vs android]
---

PokeDaisy runs on {count} kinds of device, and the features reach them one by one. Android gets most of them first.

The website's [What works page](https://pokedaisy.com/compatibility/) answers this for your own device and your own game: pick them there, or drop your ROM on it. This page is the short version, and it works offline.

## Which device plays what

{table}

Every game of a system plays, whether PokeDaisy knows it or not. The companion needs [a game it reads](supported-games.md), and most features need the companion.

## What each device doesn't have yet

Each name links to its part of the manual.

{missing}
"""


def manual_page(data):
    """docs/manual/what-works.md: support.json in the manual's words, for the app's HELP and for reading offline."""
    short = {"gb": "Game Boy", "gba": "GBA", "ds": "DS", "3ds": "3DS"}
    systems = [s["id"] for s in data["systems"]]
    rows = ["| Device | " + " | ".join(short[s] for s in systems) + " |", "|" + " --- |" * (len(systems) + 1)]
    rows += [f"| {d['name']} | " + " | ".join("Yes" if s in d["plays"] else "No" for s in systems) + " |" for d in data["devices"]]
    parts = []
    for d in data["devices"]:
        lacks, some = {}, []
        for f in data["features"]:
            mine = [s for s in f["systems"] if s in d["plays"]]
            if not mine:
                continue
            cells = {s: f["on"][d["id"]][s] for s in mine}
            has = [s for s in mine if cells[s]["state"] != "no"]
            # The manual's links take plain anchors only (docs.js): a heading with an accent gets its page.
            name = f"[{f['label']}]({f['manual'] if f['manual'].isascii() else f['manual'].split('#')[0]})"
            if not has:
                lacks.setdefault(f["group"], []).append(name)
                continue
            notes = [f"only in {' and '.join(short[s] for s in has)} games"] if len(has) < len(mine) else []
            notes += sorted({c["note"].rstrip(".") for c in cells.values() if c.get("note") and c["state"] == "part"})
            if notes:
                some.append(f"- {name}: {'. '.join(n[0].lower() + n[1:] if i == 0 and n.startswith('Only') else n for i, n in enumerate(notes))}.")
        lines = [f"### {d['name']}", ""]
        if lacks:
            lines += [f"- **{g['name']}:** {', '.join(lacks[g['id']])}." for g in data["groups"] if g["id"] in lacks]
        else:
            lines += ["Nothing on this page is missing here."]
        if some:
            lines += ["", "In part:", "", *some]
        parts.append("\n".join(lines))
    return PAGE.format(count=len(data["devices"]), table="\n".join(rows), missing="\n\n".join(parts))


# ---- the app's table ---------------------------------------------------------------------------------------------------

LETTER = {"yes": "y", "part": "p", "no": "n", "na": "a"}


def in_game(f, game):
    """What [f] needs of a game, a letter: y has it, p partly, m in some versions only, v depends (nothing says more), n no,
    a doesn't apply. website/src/lib/support.js' inGame, with its merged p told apart (m); support.test.js compares them."""
    if "needs" in f:
        return "y"
    name = f.get("tab") or f.get("column")
    if not name:
        for key, letter in (("games", "y"), ("some", "p"), ("without", "n")):
            if game["name"] in f.get(key, []):
                return letter
        return {"varies": "v", "yes": "y", "no": "n"}[f["others"]]
    rows = game.get("tabs" if "tab" in f else "features", [])
    got = {LETTER[mark] for r in rows for mark in LETTER for x in r.get(mark, []) if support_games.cell(x)[0] == name} - {"a"}
    if len(got) < 2:
        return got.pop() if got else "a" if rows else "n"
    return "m" if "n" in got else "p"


def kotlin(data, table):
    """SupportGen.kt: the answers for the devices the app itself runs on, and the names the website knows its titles by."""
    q = lambda s: json.dumps(s, ensure_ascii=False).replace("$", "\\$")
    systems = [s["id"] for s in data["systems"]]
    labels = {f["id"]: f.get("labels", []) for f in table["feature"]}

    def on(f, devices):
        return "".join("a" if s not in f["systems"] else max(
            (LETTER[f["on"][d][s]["state"]] for d in devices if s in f["on"].get(d, {})), key="npy".index, default="n") for s in systems)
    js = read("website/src/lib/support.js")
    part = lambda start: js[js.index(start):js.index("\n]" if start.endswith("[") else "\n}", js.index(start))]
    strings = lambda text: [a or b for a, b in re.findall(r"""'([^']*)'|"([^"]*)\"""", text)]
    pairs = lambda start: [(a or b or c, d or e) for a, b, c, d, e in
                           re.findall(r"""(?:'([^']+)'|"([^"]+)"|\b(\w+)): (?:'([^']+)'|"([^"]+)")""", part(start))]
    gb = [strings(line) for line in part("const GB_TITLES = [").split("\n")[1:]]
    out = ["package com.pokedaisy.app.companion.data", "", "import com.pokedaisy.app.companion.i18n.tk", "",
           "// By scripts/gen_support.py from support/*.toml (and website/src/lib/support.js' names): don't edit.", "",
           "internal val SUPPORT_FEATURES: List<SupportFeature> by lazy { listOf("]
    everywhere = [d["id"] for d in data["devices"]]
    for f in data["features"]:
        mine = "".join(f", {q(x)}" for x in labels[f["id"]])
        out.append(f'    SupportFeature({q(f["id"])}, tk({q(f["label"])}), "{on(f, ["android"])}", "{on(f, ["ios"])}", "{on(f, everywhere)}"{mine}),')
    out += [") }", "", "internal val SUPPORT_GAMES: List<SupportGame> by lazy { listOf("]
    for g in table["game"]:
        if g.get("tabs"):
            system = {"GB": "gb", "GBC": "gb"}.get(g.get("system"), g.get("system", "GBA").lower())
            out.append(f'    SupportGame({q(g["name"])}, {systems.index(system)}, "{"".join(in_game(f, g) for f in data["features"])}"),')
    out += [") }", ""]
    for name, found in (("SUPPORT_TITLES", pairs("const TITLE_OF = {") + [(t, row[0]) for row in gb for t in row[1:]]), ("SUPPORT_CODES", pairs("export const CODES = {"))):
        out += [f"internal val {name}: Map<String, String> by lazy {{ mapOf("] + [f"    {q(a)} to {q(b)}," for a, b in found if a != b] + [") }", ""]
    return "\n".join(out)


def main():
    platforms, table = load()
    features, builds = table["feature"], platforms["build"]
    data = build_json(platforms, table)
    compared = check_flags(features, builds)
    check_names(features, table["not-feature"])
    check_games(features, table["game"])
    check_game_rules(features)
    check_manual(features, platforms["device"])
    compat = json.loads(read("website/src/data/compat.json"))
    check_limits(platforms["limit"], compat, builds)
    check_ds(platforms["ds-companion"])
    check_downloads(platforms["device"])
    written = {OUT: json.dumps(data, ensure_ascii=False, indent=1) + "\n"}
    if not problems: # an incomplete table has cells missing
        written[MANUAL] = manual_page(data)
        written[APP] = kotlin(data, table)
        written |= {ROOT / p: text for p, text in support_games.written(table["game"], read, bad).items()}

    if "--open" in sys.argv:
        for x in platforms["limit"]:
            if x["state"] == "unchecked":
                print(f"Never tried on {', '.join(x['builds'])}:", *x["games"], sep="\n  ")
        loose = [f["id"] for f in features if not f.get("flag")]
        print(f"{len(loose)} features have no flag, so only their names are checked:\n  " + ", ".join(loose))
        return 0
    if problems:
        print("\n".join(problems), file=sys.stderr)
        print(f"support/: {len(problems)} to fix (support/README.md says how)", file=sys.stderr)
        return 1
    if "--check" in sys.argv:
        stale = [p for p, text in written.items() if not p.exists() or p.read_text(encoding="utf-8") != text]
        for p in stale:
            print(f"{p.relative_to(ROOT)} is stale: python3 scripts/gen_support.py", file=sys.stderr)
        if stale:
            return 1
    else:
        for p, text in written.items():
            p.write_text(text, encoding="utf-8")
    print(f"support: {len(features)} features, {len(platforms['device'])} devices, {compared} answers match the code")
    return 0


if __name__ == "__main__":
    sys.exit(main())
