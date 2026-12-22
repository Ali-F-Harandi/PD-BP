#!/usr/bin/env python3
"""What a release changed in "what works where": the start of its notes, read from support/ and the games table.

    python3 scripts/support_changes.py 1.7.3                      # what has that version, and the games since the last release
    python3 scripts/support_changes.py 1.7.3 --since v1.7.3-beta.1  # only what changed since a tag (a later beta's notes)

New devices first, and systems a device plays now (with a count: what they have isn't listed line by line). Then the features
nothing had before, the ones that came to more devices, new games and versions, and what a game gained. Lines to write the notes from, not the notes. It prints "to check" on
stderr: answers waiting for a later version, and answers that went down, which a fix or a mistake explains.

A game that's gone from the tables isn't mentioned anywhere: the owner's rule, a removed or blocked game is never announced.
Only reads (git show for the tag): support/README.md says how the tables work, docs/RELEASING.md where this fits.
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from gen_support import ROOT, version  # noqa: E402

SUPPORT = "website/src/data/support.json"
COMPAT = "website/src/data/compat.json"
ROM_FEATURES = "docs/ROM_FEATURES.md"
SHORT = {"gb": "Game Boy", "gba": "GBA", "ds": "DS", "3ds": "3DS"}
RANK = {"no": 0, "part": 1, "yes": 2}
MARK = {"✅": 2, "◐": 1, "—": 0, "-": 0}
NOTE = re.compile(r"[⁰¹²³⁴⁵⁶⁷⁸⁹]+")


def git(*args):
    r = subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True)
    return r.stdout if r.returncode == 0 else None


def at(ref, path):
    """[path] at a tag, or in this tree (ref None); None where it isn't there."""
    if ref:
        return git("show", f"{ref}:{path}")
    p = ROOT / path
    return p.read_text(encoding="utf-8") if p.exists() else None


def last_release(before):
    """The newest final tag older than [before]."""
    tags = [t for t in (git("tag", "-l", "v*") or "").split() if re.fullmatch(r"v\d+\.\d+\.\d+(\.\d+)?", t)]
    older = [t for t in tags if version(t[1:]) < version(before)]
    return max(older, key=lambda t: version(t[1:]), default=None)


def cells(support):
    """{(feature, device, system): (rank, since, note)} of a support.json."""
    return {(f["id"], d, s): (RANK[c["state"]], c.get("since"), c.get("note"))
            for f in support["features"] for d, on in f["on"].items() for s, c in on.items()}


def arrived(now, ver, then=None):
    """The (device, system) pairs that came with [ver], or that [then] doesn't have."""
    had = {(d["id"], s) for d in then["devices"] for s in d["plays"]} if then else None
    return {(d["id"], s) for d in now["devices"] for s, since in d["plays"].items()
            if ((d["id"], s) not in had if had is not None else ver in (since, d.get("since")))}


def gained(now, ver, then=None):
    """The cells that came with [ver], or that are better than in [then], but for a device's or a system's that's new itself."""
    new = arrived(now, ver, then)
    return {k for k in better(now, ver, then) if k[1:] not in new}


def better(now, ver, then):
    have = cells(now)
    if then is None:
        return {k for k, (rank, since, _) in have.items() if rank and since == ver}
    old = cells(then)
    return {k for k, (rank, _, _) in have.items() if rank > old.get(k, (0,))[0]}


def features(now, new):
    """([new features], {devices: [features]}) as (label, says, where, note) lines of the cells [new]."""
    have, names = cells(now), {d["id"]: d["name"] for d in now["devices"]}
    fresh, came = [], {}
    for f in now["features"]:
        mine = [k for k in new if k[0] == f["id"]]
        if not mine:
            continue
        devices = [d for d in names if any(k[1] == d for k in mine)]
        systems = [s for s in f["systems"] if any(k[2] == s for k in mine)]
        # Named only where it's not every kind of game the feature is for.
        where = "" if len(systems) == len(f["systems"]) else ", ".join(SHORT[s] for s in systems) + " games"
        notes = sorted({have[k][2] for k in mine if have[k][2]})
        line = (f["label"], f["says"], where, notes)
        before = any(rank and k not in new for k, (rank, _, _) in have.items() if k[0] == f["id"])
        if before:
            came.setdefault(tuple(devices), []).append(line)
        else:
            fresh.append((line, devices))
    return fresh, came, names


def builds(text):
    """{a build's key: (title, version)} of a compat.json: its hash, or its code and revision for an official cart."""
    if not text:
        return None
    data, out = json.loads(text), {}
    for kind in ("hacks", "gameBoy", "dsHacks", "tableHacks", "ds"):
        for b in data.get(kind, []):
            key = b.get("sha1") or (b["title"], b.get("version"), b.get("code"), b.get("rev"))
            out[key] = (b["title"], b.get("version") or (f"{b['code']} rev {b['rev']}" if kind == "ds" else ""))
    for b in data.get("retail", []):
        for rev in b["revs"]:
            out[b["title"], b["code"], rev] = (b["title"], f"{b['code']} rev {rev}")
    # The 3DS games are known by their title id, not here: README's rows have them, whatever their bracket says.
    for r in data["matrix"]["rows"]:
        if "(3DS" in r["game"]:
            name = r["game"].split(" (")[0]
            out[name, r["version"]] = (name, r["version"])
    return out


def feature_key(game, ver):
    """A ROM_FEATURES row's name for the list: its system's bracket dropped."""
    return re.sub(r" \((GB|GBC|DS|3DS)[^)]*\)", "", game) + (f" {ver}" if ver else "")


def rom_features(md):
    """{(game, version): {column: rank}} of ROM_FEATURES' first table, blocked games left out."""
    out, columns = {}, None
    for line in (md or "").split("\n"):
        row = [NOTE.sub("", c).strip() for c in line.strip().strip("|").split("|")]
        if columns is None:
            if row[:2] == ["Game", "Version"]:
                columns = row[2:]
        elif not line.startswith("|"):
            break
        elif not set(row[0]) <= {"-", " ", ":"} and "(blocked" not in row[0]:
            out[row[0], row[1]] = {c: MARK.get(v[:1], 0) for c, v in zip(columns, row[2:])}
    return out


def report(ver, since):
    now = json.loads(at(None, SUPPORT))
    tag = since or last_release(ver)
    then = json.loads(at(since, SUPPORT) or "null") if since else None
    out, check = [], []
    if since and then is None:
        check.append(f"{since} is from before support/: the features are everything with {ver}, not what changed since it")
    fresh, came, names = features(now, gained(now, ver, then))

    def put(line):
        label, says, where, notes = line
        out.append(f"- {label}: {says}" + (f" ({where})" if where else "") + "".join(f" [{n}]" for n in notes))

    new = arrived(now, ver, then)
    total = {p: sum(1 for k, (rank, _, _) in cells(now).items() if rank and k[1:] == p) for p in new}
    if new:
        out.append("## New devices and systems")
        for d in now["devices"]:
            mine = [s for s in d["plays"] if (d["id"], s) in new]
            if mine:
                what = f"{d['name']}, a new device:" if len(mine) == len(d["plays"]) else f"{d['name']} now plays"
                out.append(f"- {what} " + ", ".join(f"{SHORT[s]} games ({total[d['id'], s]} features)" for s in mine))
    if fresh:
        out.append("\n## New features")
        for line, devices in fresh:
            put(line)
            out.append(f"  on {', '.join(names[d] for d in devices)}")
    for devices, lines in sorted(came.items(), key=lambda x: (-len(x[0]), x[0])):
        out.append(f"\n## Now also on {', '.join(names[d] for d in devices)}")
        for line in lines:
            put(line)

    old, have = builds(at(tag, COMPAT)) if tag else None, builds(at(None, COMPAT))
    if old is not None:
        known = {title for title, _ in old.values()}
        new = {}
        for key, (title, v) in have.items():
            if key not in old:
                new.setdefault(title, set()).add(v)
        for heading, pick in (("New games", lambda t: t not in known), ("New versions and languages", lambda t: t in known)):
            mine = sorted((t for t in new if pick(t)), key=str.lower)
            if mine:
                out.append(f"\n## {heading} (since {tag})")
                out += [f"- {t}" + (f": {', '.join(sorted(x for x in new[t] if x))}" if any(new[t]) else "") for t in mine]
        was = rom_features(at(tag, ROM_FEATURES))
        more = {}
        for key, cols in rom_features(at(None, ROM_FEATURES)).items():
            if key in was:
                got = [c for c, rank in cols.items() if rank > was[key].get(c, 0)]
                lost = [c for c, rank in cols.items() if rank < was[key].get(c, 0)]
                if got:
                    more.setdefault(tuple(got), []).append(feature_key(*key))
                if lost:
                    check.append(f"{' '.join(key)} went down in ROM_FEATURES: {', '.join(lost)}")
        if more:
            out.append(f"\n## Games that gained a feature (since {tag})")
            out += [f"- {', '.join(cols)}: {', '.join(sorted(set(who)))}" for cols, who in sorted(more.items())]
    else:
        check.append(f"no earlier release tag here (git fetch --tags): the games are left out")

    later = {}
    for (f, d, _), (rank, since_v, _) in cells(now).items():
        if rank and since_v and version(since_v) > version(ver):
            later.setdefault(since_v, set()).add(f"{f} ({d})")
    for v, who in sorted(later.items()):
        check.append(f"not in {ver} yet, they say {v}: {', '.join(sorted(who))}")
    if then:
        for key, (rank, _, _) in cells(then).items():
            if rank > cells(now).get(key, (rank,))[0]:
                check.append(f"went down since {since}: {' '.join(key)}")
    return out, check


def main():
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("version", help="the release, as support/ writes it: 1.7.3")
    p.add_argument("--since", help="a tag to compare with instead: what a later beta changed")
    a = p.parse_args()
    ver = a.version.lstrip("v").split("-")[0]
    if not re.fullmatch(r"\d+\.\d+\.\d+(\.\d+)?", ver):
        p.error(f'"{a.version}" is not a version')
    if a.since and git("rev-parse", "--verify", "-q", a.since) is None:
        p.error(f"no tag {a.since} here (git fetch --tags)")
    out, check = report(ver, a.since)
    print("\n".join(out).strip() or f"Nothing in support/ says {ver}.")
    if check:
        print("\nTo check, not for the notes:\n" + "\n".join(f"- {c}" for c in check), file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
