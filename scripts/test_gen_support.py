#!/usr/bin/env python3
"""Each of gen_support.py's checks fails on the mistake it's for: the real tables, one thing wrong at a time."""
import contextlib
import copy
import io
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import gen_support as g  # noqa: E402

PLATFORMS, TABLE = g.load()


def run(change=None, read=None):
    """What the checks say with [change] made to copies of the tables, or [read] answering for the repo's files."""
    platforms, table = copy.deepcopy(PLATFORMS), copy.deepcopy(TABLE)
    if change:
        change(platforms, {f["id"]: f for f in table["feature"]}, table)
    real_load, real_read, real_out, real_argv = g.load, g.read, g.OUT, sys.argv
    g.problems.clear()
    g.load = lambda: (platforms, table)
    if read:
        g.read = lambda p: read(str(p), real_read(p))
    sys.argv = ["gen_support.py", "--check"]
    err = io.StringIO()
    try:
        with contextlib.redirect_stderr(err), contextlib.redirect_stdout(io.StringIO()):
            code = g.main()
    finally:
        g.load, g.read, g.OUT, sys.argv = real_load, real_read, real_out, real_argv
    return code, err.getvalue()


def swap(path, a, b):
    def read(p, text):
        if not p.endswith(path):
            return text
        assert a in text, f"{path} no longer has {a!r}: change this test's line"
        return text.replace(a, b, 1)
    return read


def on(feature, build, value):
    return lambda p, f, t: f[feature]["on"].__setitem__(build, value)


def game(name, change):
    return lambda p, f, t: change(next(g for g in t["game"] if g["name"] == name))


CASES = [
    ("a wired feature marked no", on("exp-share", "desktop", "no"), None, "expShareSupported on"),
    ("a feature marked there with nothing wired", on("exp-share", "homebrew", "1.7.2"), None, "never switches expShareSupported on"),
    ("the iOS app's override gone", None, swap("IosCompanionSettings.kt", "override val levelCapSupported", "val was"), "level-cap, ios"),
    ("a DS core's flag turned off", None, swap("pd_ds_overlay.cpp", "shell.hasHmFree = hm_free_supported()", "shell.hasHmFree = false"), "no-hms, ds-melonds"),
    ("a Game Boy answer the code's own gate refuses", on("battle-coach", "desktop", "1.7.2"), None, "for GBA games only"),
    ("a build left out", lambda p, f, t: f["pc"]["on"].pop("vita"), None, "no answer for vita"),
    ("a version that isn't one", on("pc", "ios", "1.7.2-beta.1"), None, "is not a version"),
    ("a part with no note", on("pc", "ios", {"since": "1.7.0", "state": "part"}), None, "needs a note"),
    ("a new settings row", None, swap("SettingRows.kt", '"HIDE BATTLE MENU")', '"HIDE BATTLE MENU", "BRAND NEW")'), "settings row BRAND NEW"),
    ("a new NewFeatures id", None, swap("NewFeatures.kt", "const val HUD =", 'const val BRAND_NEW = "x"\n    const val HUD ='), "NewFeatures id BRAND_NEW"),
    ("a dead manual link", lambda p, f, t: f["pc"].__setitem__("manual", "bag.md#nowhere"), None, "no heading for #nowhere"),
    ("a game without an answer for a column", game("Homestead", lambda g: g["features"][0]["no"].remove("FLY")), None, "FLY is missing"),
    ("a game with two answers for a tab", game("Gaia", lambda g: g["tabs"][0]["yes"].append("Battle")), None, "Battle is there twice"),
    ("a column with no feature", lambda p, f, t: f["wild-pin"].__setitem__("column", "Wild pen"), None, 'column = "Wild pin"'),
    ("a note nobody wrote", game("Gaia", lambda g: g["features"][0].__setitem__("notes", [999])), None, "note 999"),
    ("a game added twice", lambda p, f, t: t["game"].append(dict(t["game"][0])), None, "two games are called that"),
    ("a game the manual doesn't name", game("Gaia", lambda g: g.pop("manual")), None, "the manual's line for it"),
    ("an official game the website calls a hack", game("Crystal", lambda g: g.pop("official")), None, "Crystal: official here and"),
    ("a game changed with its lists left alone", game("Gaia", lambda g: g["tabs"][0].__setitem__("versions", "3.3")), None, "README.md is stale"),
    ("a list's markers gone", None, swap("ROM_FEATURES.md", "<!-- end of games -->", ""), "markers are gone"),
    ("a game the C cores don't know", None, swap("3ds/core/pd_game.c", "b4776b82a4c7915d0fadeaa27e013523f99dfd94", "0"), "don't know Pokémon Unbound"),
    ("a limit on a game they learned", lambda p, f, t: p["limit"][0]["games"].append("Pokémon Unbound"), None, "read Pokémon Unbound"),
    ("a limit on a game compat.json leaves out", lambda p, f, t: p["limit"][1]["games"].append("Pokémon Ghost Grey"), None, "renamed, removed or blocked"),
    ("a DS cart the computers stopped reading", lambda p, f, t: p["ds-companion"]["carts"].remove("IRDD"), None, "ds-companion's carts"),
    ("a download card with no device", lambda p, f, t: p["device"].pop("vita"), None, "DOWNLOAD card vita"),
    ("a dash in a note", on("pc", "ios", {"since": "yes", "note": "Here — and there."}), None, "a dash in"),
    ("a changed answer with the JSON left alone", on("missions", "desktop", "1.7.1"), None, "is stale"),
]

code, err = run()
assert code == 0, f"the tables themselves fail:\n{err}"
for name, change, read, want in CASES:
    code, err = run(change, read)
    assert code == 1, f"{name}: passed"
    assert want in err, f"{name}: wrong words\n{err}"
print(f"support checks: {len(CASES)} mistakes caught")
