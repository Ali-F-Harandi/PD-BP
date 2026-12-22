#!/usr/bin/env python3
"""support_changes.py on two small invented releases: what's new, what moved, and what must never be said."""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import support_changes as s  # noqa: E402


def feature(fid, on, systems=("gba", "ds")):
    return {"id": fid, "label": fid.upper(), "says": f"What {fid} does.", "systems": list(systems), "on": on}


def support(devices, *features):
    return json.dumps({"devices": [{"id": d, "name": d.title(), "since": since, "plays": plays} for d, since, plays in devices],
                       "features": list(features)})


def cell(since=None, state="yes", **more):
    return {"state": state, **({"since": since} if since else {}), **more}


def compat(hacks, rows=()):
    return json.dumps({"hacks": [{"sha1": a, "title": t, "version": v} for a, t, v in hacks], "matrix": {"rows": [{"game": g, "version": v} for g, v in rows]}})


def table(*rows):
    return "\n".join(["| Game | Version | EXPAND | FLY |", "|---|---|---|---|", *(f"| {' | '.join(r)} |" for r in rows), "", "after"])


BOTH = {"gba": None, "ds": None}
NOW = {
    s.SUPPORT: support(
        [("phone", None, BOTH), ("desk", None, {"gba": None, "ds": "2.1.0"}), ("console", "2.1.0", {"gba": None})],
        feature("old", {"phone": {"gba": cell(), "ds": cell()}, "desk": {"gba": cell(), "ds": cell("2.1.0")}, "console": {"gba": cell("2.1.0")}}),
        feature("fresh", {"phone": {"gba": cell("2.1.0"), "ds": cell("2.1.0")}, "desk": {"gba": cell(state="no"), "ds": cell(state="no")}}),
        feature("spread", {"phone": {"gba": cell(), "ds": cell()}, "desk": {"gba": cell("2.1.0", "part", note="Half of it."), "ds": cell(state="no")}}),
        feature("later", {"phone": {"gba": cell("2.2.0"), "ds": cell(state="no")}, "desk": {"gba": cell(state="no"), "ds": cell(state="no")}})),
    s.COMPAT: compat([("a", "Known", "v1"), ("b", "Known", "v2"), ("c", "Newcomer", "v1")], [("Trio (3DS, Android + computers)", "USA")]),
    s.ROM_FEATURES: table(("Known ¹²", "1", "✅ ³", "✅"), ("Hidden (blocked ¹¹)", "1", "✅", "✅"), ("Slipped", "1", "—", "✅")),
}
THEN = {
    s.COMPAT: compat([("a", "Known", "v1"), ("z", "Gonegame", "v1")], [("Trio (3DS, Android only)", "USA")]),
    s.ROM_FEATURES: table(("Known", "1", "◐", "✅"), ("Hidden", "1", "—", "—"), ("Slipped", "1", "✅", "✅"), ("Gonegame", "1", "✅", "✅")),
}
BETA = {**THEN, s.SUPPORT: support(
    [("phone", None, BOTH), ("desk", None, {"gba": None, "ds": "2.1.0"}), ("console", "2.1.0", {"gba": None})],
    feature("old", {"phone": {"gba": cell(), "ds": cell()}, "desk": {"gba": cell(), "ds": cell("2.1.0")}, "console": {"gba": cell("2.1.0")}}),
    feature("fresh", {"phone": {"gba": cell("2.1.0"), "ds": cell("2.1.0")}, "desk": {"gba": cell("2.1.0"), "ds": cell(state="no")}}),
    feature("spread", {"phone": {"gba": cell(), "ds": cell()}, "desk": {"gba": cell(state="no"), "ds": cell(state="no")}}))}
s.at = lambda ref, path: {None: NOW, "v2.0.0": THEN, "v2.1.0-beta.1": BETA}[ref].get(path)
s.last_release = lambda before: "v2.0.0"

out, check = s.report("2.1.0", None)
said = "\n".join(out)
for want in ("- Desk now plays DS games (1 features)", "- Console, a new device: GBA games (1 features)", "- FRESH: What fresh does.\n  on Phone",
             "## Now also on Desk\n- SPREAD: What spread does. (GBA games) [Half of it.]", "## New games (since v2.0.0)\n- Newcomer: v1",
             "## New versions and languages (since v2.0.0)\n- Known: v2", "## Games that gained a feature (since v2.0.0)\n- EXPAND: Known 1"):
    assert want in said, f"missing: {want}\n\n{said}"
# A new device's own answers are its line above, not a list; a 3DS game whose bracket changed isn't new.
for never in ("OLD", "LATER", "Trio"):
    assert never not in said, f"{never} in\n{said}"
assert any("2.2.0: later (phone)" in c for c in check) and any(c.startswith("Slipped 1 went down") for c in check), check

out, check = s.report("2.1.0", "v2.1.0-beta.1")
said_beta = "\n".join(out)
assert "SPREAD" in said_beta and "FRESH" not in said_beta and "Console" not in said_beta, said_beta
assert "went down since v2.1.0-beta.1: fresh desk gba" in check, check
# The owner's rule: a removed or blocked game is never announced, nor pointed at in what's to check.
for text in (said, said_beta, "\n".join(check)):
    assert "Gonegame" not in text and "Hidden" not in text, text
assert s.version("1.7.2.1") > s.version("1.7.2")
print("support changes: ok")
