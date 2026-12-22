"""The games PokeDaisy reads, one table (support/games/*.toml), and the three lists made from it: README's "Supported games",
docs/ROM_FEATURES.md's table and the manual's supported-games page. gen_support.py runs this; support/README.md has the format.

Each list sits between two marker comments in its document; the words around them are written by hand.
"""
import re

FILES = ("gameboy", "gba", "ds", "3ds", "gba-hacks", "blocked")  # README's order, too
TABS = ("Party", "Bag", "Battle", "Map", "Dex", "Guide")
COLUMNS = ("EXPAND", "Battle buttons", "One-press picks", "POKéMON switch", "Field items", "FLY", "Trainer card", "Field reads",
           "Bike / surf", "Wild encounters", "PC anywhere", "Reusable TMs", "Player look", "Shiny odds", "TMs from the bag", "FLASH",
           "Area map", "Wild pin")
SYSTEMS = ("GBA", "GB", "GBC", "DS", "3DS")
MARKS = {"yes": "✅", "part": "◐", "no": "—", "na": "n/a"}
README, FEATURES, MANUAL = "README.md", "docs/ROM_FEATURES.md", "docs/manual/supported-games.md"
UP = str.maketrans("0123456789", "⁰¹²³⁴⁵⁶⁷⁸⁹")
START, END = "<!-- games{0}: scripts/gen_support.py writes this from support/games/, don't edit -->", "<!-- end of games{0} -->"


def full_name(g):
    """README's name: the system in brackets, for anything but a GBA game ("Platinum (DS)")."""
    system = g.get("system", "GBA")
    return g["name"] + ("" if system == "GBA" else f" ({', '.join(x for x in (system, g.get('note')) if x)})")


def cell(text):
    """"FLY 13 73" -> ("FLY", ["13", "73"]): a column and its notes' numbers."""
    m = re.fullmatch(r"(.+?)((?: \d+)*)", text)
    return m.group(1), m.group(2).split()


def cells(row, names):
    """{column: "✅ ¹²"} of a row's yes / part / no / na lists."""
    out = {}
    for key, mark in MARKS.items():
        for text in row.get(key, []):
            name, notes = cell(text)
            out[name] = " ".join([mark, *(n.translate(UP) for n in notes)])
    return [out[n] for n in names]


def check(games, bad, features_md):
    """Every game complete and said once; every note a number docs/ROM_FEATURES.md explains."""
    notes = set(re.findall(r"^(\d+)\. ", features_md, re.M)) | {n.translate(str.maketrans("⁰¹²³⁴⁵⁶⁷⁸⁹", "0123456789")) for n in re.findall(r"^([⁰¹²³⁴⁵⁶⁷⁸⁹]+) ", features_md, re.M)}
    seen = set()
    for g in games:
        where = f"games/{g['file']}.toml: {g.get('name', '?')}"
        for k in set(g) - {"file", "name", "system", "note", "official", "manual", "manual_with", "manual_by_hand", "tabs", "features"}:
            bad(where, f"unknown {k}")
        if g.get("system", "GBA") not in SYSTEMS:
            bad(where, f"system is one of {', '.join(SYSTEMS)}")
        if g["name"] in seen:
            bad(where, "two games are called that (a game's versions are its [[game.tabs]] and [[game.features]])")
        seen.add(g["name"])
        if not g.get("features"):
            bad(where, "no [[game.features]]: what it has, column by column")
        for part, names in (("tabs", TABS), ("features", COLUMNS)):
            versions = [r.get("versions") for r in g.get(part, [])]
            for v in {v for v in versions if versions.count(v) > 1}:
                bad(where, f"two {part} rows for {v}")
            for row in g.get(part, []):
                at = f"{where} {row.get('versions', '?')}"
                if not row.get("versions"):
                    bad(where, f"a {part} row without versions")
                for k in set(row) - {"versions", "notes", *MARKS}:
                    bad(at, f"unknown {k}")
                said = [cell(x) for k in MARKS for x in row.get(k, [])]
                got = [n for n, _ in said]
                for n in names:
                    if got.count(n) != 1:
                        bad(at, f"{part}: {n} is {'missing: yes, part, no or na' if n not in got else 'there twice'}")
                for n in got:
                    if n not in names:
                        bad(at, f"{part}: there is no {n}")
                for n in {str(x) for x in row.get("notes", [])} | {x for _, ns in said for x in ns}:
                    if n not in notes:
                        bad(at, f"note {n} isn't in docs/ROM_FEATURES.md")
        ways = [k for k in ("manual", "manual_with", "manual_by_hand") if g.get(k)]
        if len(ways) != 1:
            bad(where, "the manual's line for it: one of manual (its words), manual_with (the game whose line names it too) or manual_by_hand")
    for g in games:
        if g.get("manual_with") and not any(o["name"] == g["manual_with"] and o.get("manual") for o in games):
            bad(f"games/{g['file']}.toml: {g['name']}", f"manual_with: {g['manual_with']} has no line of its own")
        for line in g.get("manual", []):
            text = line if isinstance(line, str) else " ".join(line)
            if re.search(r"[–—]| - ", text) or "|" in text:
                bad(f"games/{g['file']}.toml: {g['name']}", f'a dash or a | in "{text}" (the manual\'s writing rules)')


def table(head, align, rows):
    return "\n".join("| " + " | ".join(r) + " |" for r in (head, align, *rows))


def lists(games):
    """{(document, section): its text}."""
    listed = [g for g in games if g["file"] != "blocked"]
    out = {(README, ""): table(("Game", "Version", *TABS), ("---", "---", *[":---:"] * len(TABS)),
                               [(full_name(g), r["versions"], *cells(r, TABS)) for g in listed for r in g.get("tabs", [])])}
    rows = []
    for g in games:
        name = full_name(g) + (" (blocked ¹¹)" if g["file"] == "blocked" else "")
        for r in g["features"]:
            rows.append((name, " ".join([r["versions"], *(str(n).translate(UP) for n in r.get("notes", []))]), *cells(r, COLUMNS)))
    out[FEATURES, ""] = table(("Game", "Version", *COLUMNS), ("---", "---", *[":---:"] * len(COLUMNS)), rows)

    def bullets(pick):
        return "\n".join(f"- {x}" for g in listed if pick(g) for x in g.get("manual", []) if isinstance(x, str))
    system = lambda g: g.get("system", "GBA")
    out[MANUAL, " gameboy"] = bullets(lambda g: system(g) in ("GB", "GBC"))
    out[MANUAL, " ds"] = bullets(lambda g: system(g) == "DS" and g.get("official"))
    out[MANUAL, " ds-hacks"] = bullets(lambda g: system(g) == "DS" and not g.get("official"))
    out[MANUAL, " 3ds"] = bullets(lambda g: system(g) == "3DS")
    hacks = [x for g in sorted(listed, key=lambda g: bool(g.get("official"))) for x in g.get("manual", []) if not isinstance(x, str)]
    out[MANUAL, " hacks"] = table(("Hack", "Version"), ("---", "---"), hacks)
    out[MANUAL, " removed"] = table(("Game", "Why"), ("---", "---"), [x for g in games if g["file"] == "blocked" for x in g["manual"]])
    return out


def written(games, read, bad):
    """{document: its whole text with the lists put in}."""
    docs = {}
    for (doc, section), text in lists(games).items():
        whole = docs.get(doc) or read(doc)
        start, end = START.format(section), END.format(section)
        a, b = whole.find(start), whole.find(end)
        if a < 0 or b < a:
            bad(doc, f"its games{section} markers are gone: {start} ... {end}")
            continue
        docs[doc] = f"{whole[:a]}{start}\n\n{text}\n\n{whole[b:]}"
    return docs
