#!/usr/bin/env python3
"""The official game kits' catalog (docs/plans/game-kits.md's "Kit downloads"): what the website's GAME KITS page and the
app's OFFICIAL KITS list show about each kit in kits/official/ (its name, its game, the builds it fits and their hashes).

    python3 scripts/kits_catalog.py            # writes website/src/data/kits.json (the site's list at build time)
    python3 scripts/kits_catalog.py --check    # fails while that file is stale (make gen-check)

scripts/publish_kits.py writes the same entries, with each signed file's size and SHA-256, as catalog.json beside the
signed index.toml on dl.pokedaisy.com/kits/v1/, where the site's /api/kits/v1/kits.json and the app read it. The catalog
isn't signed: it only shows what a kit is. The app checks the kit's own signature (and the signed index's SHA-256) before
it keeps one. Revoked kits are left out; a kit retired in an app version says so (`retiredIn`). Facts only: titles,
versions and hashes, never anything of a game.
"""
import json
import os
import sys
import tomllib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
SRC = os.environ.get("KITS_SRC", os.path.join(ROOT, "kits", "official"))
SITE = os.path.join(ROOT, "website", "src", "data", "kits.json")
DEFAULT_MIN_APP = "1.7.0"
GBA_ENGINES = {"firered", "emerald"}


def _hashes(t):
    out = {}
    sha1 = t.get("sha1")
    if sha1:
        out["sha1"] = [s.lower() for s in (sha1 if isinstance(sha1, list) else [sha1])]
    crc = t.get("crc32")
    if crc:
        out["crc32"] = [c.lower() for c in (crc if isinstance(crc, list) else [crc])]
    return out


def _parts(kit):
    """What the kit maps past the companion's PARTY / BAG / BATTLE, from its tables (the site and app name them)."""
    config = kit.get("config", {})
    builds = kit.get("build", {}).values()
    has = lambda k: k in config or any(k in b.get("config", {}) for b in builds)
    parts = []
    if has("pokedex") or "names" in kit:
        parts.append("dex")
    if has("guideTables"):
        parts.append("guide")
    if "wide" in kit or any("wide" in b for b in builds) or "ds" in kit:
        parts.append("expand")
    if has("fieldItems") or has("fly"):
        parts.append("fly")
    return parts


def entry(kit, settings):
    """One kit's catalog entry (without its signed file's size and SHA-256)."""
    k, game = kit["kit"], kit["game"]
    kid, version = k["id"], k["version"]
    builds = []
    for name, b in kit.get("build", {}).items():
        builds.append({"name": name, "version": b.get("version", ""), **_hashes(b)})
    if not builds:
        builds.append({"name": "", "version": game.get("version", ""), **_hashes(game)})
    e = {
        "id": kid,
        "version": version,
        "file": f"{kid}-{version}.pdkit",
        "name": k["name"],
        "author": k["author"],
        "title": game["title"],
        "platform": "gba" if game["engine"] in GBA_ENGINES else "nds",
        "code": game.get("code", ""),
        "builds": builds,
        "parts": _parts(kit),
        "minApp": settings.get("minApp", {}).get(kid, DEFAULT_MIN_APP),
    }
    retired = settings.get("retired", {}).get(kid)
    if retired:
        e["retiredIn"] = retired
    return e


def kits(src=SRC):
    """Every kit in [src] as (folder, kit.toml) and the list's settings (index.toml)."""
    settings = tomllib.load(open(os.path.join(src, "index.toml"), "rb"))
    out = []
    for name in sorted(os.listdir(src)):
        path = os.path.join(src, name, "kit.toml")
        if os.path.isfile(path):
            out.append((os.path.join(src, name), tomllib.load(open(path, "rb"))))
    return out, settings


def catalog(extra=None, src=SRC):
    """The catalog: format 1, its kits (revoked versions left out). [extra] maps a kit id to fields to add (size, sha256)."""
    found, settings = kits(src)
    revoked = set(settings.get("revoked", []))
    entries = []
    for _, kit in found:
        e = entry(kit, settings)
        if f"{e['id']}:{e['version']}" in revoked:
            continue
        e.update((extra or {}).get(e["id"], {}))
        entries.append(e)
    return {"format": 1, "kits": entries}


def text(cat):
    return json.dumps(cat, indent=2, ensure_ascii=False) + "\n"


def main():
    want = text(catalog())
    if "--check" in sys.argv:
        have = open(SITE, encoding="utf-8").read() if os.path.exists(SITE) else ""
        if have != want:
            sys.exit("kits_catalog: website/src/data/kits.json is stale: run python3 scripts/kits_catalog.py")
        return
    open(SITE, "w", encoding="utf-8").write(want)
    print(f"kits_catalog: {len(json.loads(want)['kits'])} kit(s) -> {os.path.relpath(SITE, ROOT)}")


if __name__ == "__main__":
    main()
