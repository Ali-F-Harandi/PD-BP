#!/usr/bin/env python3
"""Signs an official game kit (docs/plans/game-kits.md) into a .pdkit the app shows as OFFICIAL.

    python3 scripts/sign_kit.py <kit dir> [--key 1] [--min-app 1.7.0] [--out <file.pdkit>]
    python3 scripts/sign_kit.py --new-key <n>      # make official-<n>.pem (once; then put its public key in KitKeys)
    python3 scripts/sign_kit.py --public <n>       # print key n's public key (hex)

<kit dir> holds kit.toml, its pictures (*.png) and its guide.txt. The script writes manifest.toml (the kit's id, version, the lowest
app version and every file's SHA-256), signs it with Ed25519 and zips the lot. The keys are the owner's alone:
~/.config/pokedaisy/kit-signing/official-<n>.pem (KIT_SIGNING_DIR moves it; never in the repo or CI). It refuses a kit
whose id doesn't start with "official.", and one for a blocked game (BlockedGames.kt): an official kit is our own
support, which those games don't get. Needs OpenSSL 3 (Homebrew's openssl@3; OPENSSL picks another).
"""
import argparse
import base64
import hashlib
import os
import re
import subprocess
import sys
import tempfile
import tomllib
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
DATA = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data")
KEYS = os.environ.get("KIT_SIGNING_DIR", os.path.expanduser("~/.config/pokedaisy/kit-signing"))
PICTURE = re.compile(r"[a-z0-9_-]{1,32}\.png")


def openssl():
    for o in (os.environ.get("OPENSSL"), "/opt/homebrew/opt/openssl@3/bin/openssl", "openssl"):
        if not o:
            continue
        try:
            v = subprocess.run([o, "version"], capture_output=True, text=True).stdout
        except FileNotFoundError:
            continue
        if re.match(r"OpenSSL [3-9]", v):
            return o
    sys.exit("sign_kit: needs OpenSSL 3 or newer (brew install openssl@3, or set OPENSSL)")


def key_path(n):
    return os.path.join(KEYS, f"official-{n}.pem")


def public_hex(n):
    der = subprocess.run([openssl(), "pkey", "-in", key_path(n), "-pubout", "-outform", "DER"],
                         capture_output=True, check=True).stdout
    return der[-32:].hex()


def blocked_hashes():
    """The SHA-1s and CRC32s BlockedGames.kt lists (its SHA-1s are TelemetrySampler constants)."""
    text = open(os.path.join(DATA, "BlockedGames.kt"), encoding="utf-8").read()
    poller = open(os.path.join(DATA, "Poller.kt"), encoding="utf-8").read()
    consts = dict(re.findall(r'const val (\w+) = "([0-9a-f]{40})"', poller))
    sha1s = {consts[n] for n in re.findall(r"TelemetrySampler\.(\w+_SHA1)", text) if n in consts}
    crcs = set(re.findall(r'"([0-9a-f]{8})"', text))
    if not sha1s or not crcs:
        sys.exit("sign_kit: couldn't read BlockedGames.kt's list")
    return sha1s, crcs


def sign(kit_dir, key, min_app, out):
    names = sorted(os.listdir(kit_dir))
    files = [n for n in names if n in ("kit.toml", "guide.txt") or PICTURE.fullmatch(n)]
    extra = [n for n in names if n not in files and not n.startswith(".") and n not in ("manifest.toml", "signature")]
    if extra:
        sys.exit(f"sign_kit: a kit can't hold {', '.join(extra)}")
    if "kit.toml" not in files:
        sys.exit(f"sign_kit: {kit_dir} has no kit.toml")
    kit = tomllib.load(open(os.path.join(kit_dir, "kit.toml"), "rb"))
    kid, version = kit["kit"]["id"], kit["kit"]["version"]
    if not kid.startswith("official."):
        sys.exit(f"sign_kit: an official kit's id starts with official. ({kid})")
    sha1s, crcs = blocked_hashes()
    game = kit.get("game", {})
    listed = lambda v: {v.lower()} if isinstance(v, str) else {x.lower() for x in v}
    if listed(game.get("sha1", [])) & sha1s or listed(game.get("crc32", [])) & crcs:
        sys.exit("sign_kit: that game is on BlockedGames: no official kit for it")
    blobs = {n: open(os.path.join(kit_dir, n), "rb").read() for n in files}
    manifest = ["format = 1", f'id = "{kid}"', f"version = {version}"]
    if min_app:
        manifest.append(f'minApp = "{min_app}"')
    manifest.append("files = [" + ", ".join(f'["{n}", "{hashlib.sha256(b).hexdigest()}"]' for n, b in blobs.items()) + "]")
    manifest = ("\n".join(manifest) + "\n").encode()
    with tempfile.TemporaryDirectory() as tmp:
        m, s = os.path.join(tmp, "manifest.toml"), os.path.join(tmp, "sig")
        open(m, "wb").write(manifest)
        subprocess.run([openssl(), "pkeyutl", "-sign", "-inkey", key_path(key), "-rawin", "-in", m, "-out", s], check=True)
        sig = open(s, "rb").read()
    if len(sig) != 64:
        sys.exit("sign_kit: OpenSSL didn't give an Ed25519 signature")
    out = out or os.path.join(os.getcwd(), f"{kid}-{version}.pdkit")
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for n, b in [("kit.toml", blobs["kit.toml"])] + [(n, b) for n, b in blobs.items() if n != "kit.toml"]:
            z.writestr(zipfile.ZipInfo(n, (2026, 1, 1, 0, 0, 0)), b)
        z.writestr(zipfile.ZipInfo("manifest.toml", (2026, 1, 1, 0, 0, 0)), manifest)
        z.writestr(zipfile.ZipInfo("signature", (2026, 1, 1, 0, 0, 0)),
                   f"ed25519 {key} {base64.b64encode(sig).decode()}\n")
    print(f"sign_kit: {kid} v{version} signed with key {key} -> {out}")
    return out


def sign_bytes(data, key):
    """An Ed25519 signature line (`ed25519 <key> <base64>`) over [data], as the app's KitPackage.checkSigned reads it."""
    with tempfile.TemporaryDirectory() as tmp:
        m, s = os.path.join(tmp, "data"), os.path.join(tmp, "sig")
        open(m, "wb").write(data)
        subprocess.run([openssl(), "pkeyutl", "-sign", "-inkey", key_path(key), "-rawin", "-in", m, "-out", s], check=True)
        sig = open(s, "rb").read()
    if len(sig) != 64:
        sys.exit("sign_kit: OpenSSL didn't give an Ed25519 signature")
    return f"ed25519 {key} {base64.b64encode(sig).decode()}\n"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("kit_dir", nargs="?")
    ap.add_argument("--key", type=int, default=1)
    ap.add_argument("--min-app")
    ap.add_argument("--out")
    ap.add_argument("--new-key", type=int)
    ap.add_argument("--public", type=int)
    a = ap.parse_args()
    if a.new_key:
        p = key_path(a.new_key)
        if os.path.exists(p):
            sys.exit(f"sign_kit: {p} exists already")
        os.makedirs(KEYS, mode=0o700, exist_ok=True)
        subprocess.run([openssl(), "genpkey", "-algorithm", "ed25519", "-out", p], check=True)
        os.chmod(p, 0o600)
        print(f"sign_kit: key {a.new_key} in {p}; public key {public_hex(a.new_key)} (back it up)")
    elif a.public:
        print(public_hex(a.public))
    elif a.kit_dir:
        sign(a.kit_dir, a.key, a.min_app, a.out)
    else:
        ap.print_help()


if __name__ == "__main__":
    main()
