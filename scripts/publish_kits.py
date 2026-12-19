#!/usr/bin/env python3
"""Publishes the official game kits (kits/official/, docs/plans/game-kits.md) to dl.pokedaisy.com/kits/v1/.

    python3 scripts/publish_kits.py [--key 1] [--out build/kits/v1] [--upload]

Signs every kits/official/<kit>/ into <id>-<version>.pdkit (scripts/sign_kit.py; the lowest app version is the
kit's minApp in kits/official/index.toml, else 1.7.0), writes index.toml (each kit's id, version, file, SHA-256 and
size, the revoked versions and the retired ones) and signs it into index.sig, and writes catalog.json (scripts/kits_catalog.py:
what the website's GAME KITS page and the app's OFFICIAL KITS list show, with each file's size and SHA-256). --upload puts
them in the R2 bucket that serves dl.pokedaisy.com (wrangler, signed in once: `npx wrangler login`): the kits immutable,
the lists fresh. Run `python3 scripts/kits_catalog.py` after changing kits/official/ too (the site's copy, make gen-check).
"""
import argparse
import hashlib
import os
import subprocess
import sys
import tomllib

sys.path.insert(0, os.path.dirname(__file__))
import kits_catalog  # noqa: E402
import sign_kit  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
SRC = os.environ.get("KITS_SRC", os.path.join(ROOT, "kits", "official"))
BUCKET = "pokedaisy-downloads"
PREFIX = "kits/v1"
DEFAULT_MIN_APP = "1.7.0"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--key", type=int, default=1)
    ap.add_argument("--out", default=os.path.join(ROOT, "build", "kits", "v1"))
    ap.add_argument("--upload", action="store_true")
    a = ap.parse_args()
    settings = tomllib.load(open(os.path.join(SRC, "index.toml"), "rb"))
    revoked = settings.get("revoked", [])
    retired = settings.get("retired", {})
    min_apps = settings.get("minApp", {})
    os.makedirs(a.out, exist_ok=True)
    entries = []
    for name in sorted(os.listdir(SRC)):
        d = os.path.join(SRC, name)
        if not os.path.isfile(os.path.join(d, "kit.toml")):
            continue
        check = subprocess.run([sys.executable, os.path.join(os.path.dirname(__file__), "kit_check.py"), d, "--official"])
        if check.returncode:
            sys.exit(f"publish_kits: {name} doesn't pass kit_check.py")
        kit = tomllib.load(open(os.path.join(d, "kit.toml"), "rb"))["kit"]
        kid, version = kit["id"], kit["version"]
        file = f"{kid}-{version}.pdkit"
        path = sign_kit.sign(d, a.key, min_apps.get(kid, DEFAULT_MIN_APP), os.path.join(a.out, file))
        data = open(path, "rb").read()
        entries.append((kid, version, file, hashlib.sha256(data).hexdigest(), len(data)))
    lines = ["format = 1", "revoked = [" + ", ".join(f"'{r}'" for r in revoked) + "]"]
    for i, (kid, version, file, sha, size) in enumerate(entries, 1):
        lines += ["", f"[k{i}]", f"id = '{kid}'", f"version = {version}", f"file = '{file}'", f"sha256 = '{sha}'",
                  f"size = {size}", f"minApp = '{min_apps.get(kid, DEFAULT_MIN_APP)}'"]
        if kid in retired:
            lines.append(f"retiredIn = '{retired[kid]}'")
    index = ("\n".join(lines) + "\n").encode()
    open(os.path.join(a.out, "index.toml"), "wb").write(index)
    open(os.path.join(a.out, "index.sig"), "w").write(sign_kit.sign_bytes(index, a.key))
    extra = {kid: {"size": size, "sha256": sha} for kid, _, _, sha, size in entries}
    open(os.path.join(a.out, "catalog.json"), "w", encoding="utf-8").write(kits_catalog.text(kits_catalog.catalog(extra, SRC)))
    print(f"publish_kits: {len(entries)} kit(s), {len(revoked)} revoked -> {a.out}")
    if a.upload:
        for f in [e[2] for e in entries] + ["index.toml", "index.sig", "catalog.json"]:
            fresh = not f.endswith(".pdkit")
            subprocess.run(["npx", "--yes", "wrangler", "r2", "object", "put", f"{BUCKET}/{PREFIX}/{f}", "--remote",
                            "--file", os.path.join(a.out, f), "--content-type",
                            "application/zip" if f.endswith(".pdkit") else "application/json" if f.endswith(".json") else "text/plain",
                            "--cache-control", "public, max-age=300" if fresh else "public, max-age=31536000, immutable"],
                           check=True)
        print(f"publish_kits: uploaded to {BUCKET}/{PREFIX}/")


if __name__ == "__main__":
    main()
