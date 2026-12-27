#!/usr/bin/env python3
"""Signs a release's list of files, so PokeDaisy on a computer (or a 3DS) can put the new version in place by itself.

    python3 scripts/sign_update.py v1.7.3-beta.2 [--key 1]   # writes pokedaisy-update.txt and .sig in website/release-files/<tag>/
    python3 scripts/sign_update.py --check v1.7.3-beta.2     # that they're there, signed, and hold the files beside them
    python3 scripts/sign_update.py --new-key <n>             # make update-<n>.pem (once) and print its line for pd_update_keys.h
    python3 scripts/sign_update.py --public <n>              # print that line again

The keys are the owner's alone: ~/.config/pokedaisy/update-signing/update-<n>.pem (UPDATE_SIGNING_DIR moves it; never in the repo or
CI). A build installs only what a key of 3ds/core/pd_update_keys.h signed, so a key counts from the first release built with it in
the table. Run it after the last file of the release is in the folder and before release-files.mjs. Needs OpenSSL 3 (Homebrew's
openssl@3; OPENSSL picks another).
"""
import argparse
import hashlib
import os
import re
import subprocess
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
sys.path.insert(0, os.path.join(ROOT, "scripts"))
from sign_kit import openssl  # noqa: E402

KEYS = os.environ.get("UPDATE_SIGNING_DIR", os.path.expanduser("~/.config/pokedaisy/update-signing"))
TABLE = os.path.join(ROOT, "3ds/core/pd_update_keys.h")
TAG = re.compile(r"v\d+(\.\d+){2,3}(-[a-z]+\.\d+)?")
NAME = re.compile(r"[A-Za-z0-9_][A-Za-z0-9._-]{0,94}")
LIST, SIG = "pokedaisy-update.txt", "pokedaisy-update.sig"
# What a device can put in place itself (website/src/lib/updates.js names the same platforms).
UPDATES = re.compile(r"PokeDaisy-.*-(windows-x86_64|macos)\.zip|pokedaisy-linux-(x86_64|aarch64)\.zip|pokedaisy\.(3dsx|cia)")


def key_path(n):
    return os.path.join(KEYS, f"update-{n}.pem")


def public(n):
    der = subprocess.run([openssl(), "pkey", "-in", key_path(n), "-pubout", "-outform", "DER"], capture_output=True, check=True).stdout
    return der[-32:]


def table_line(raw):
    return "    { " + ", ".join(f"0x{b:02x}" for b in raw) + " },"


def table_keys():
    """The keys the builds hold (pd_update_keys.h), without the table's end."""
    rows = re.findall(r"^\s*\{([^}]*)\},", open(TABLE, encoding="utf-8").read(), re.M)
    keys = [bytes(int(v, 0) for v in r.split(",") if v.strip()) for r in rows]
    return [k for k in keys if len(k) == 32 and any(k)]


def listing(folder, tag):
    lines = ["pokedaisy-update 1", f"version {tag[1:]}"]
    for name in sorted(os.listdir(folder)):
        if not UPDATES.fullmatch(name):
            continue
        if not NAME.fullmatch(name):
            sys.exit(f"sign_update: {name} isn't a name the builds take")
        with open(os.path.join(folder, name), "rb") as f:
            digest = hashlib.file_digest(f, "sha256").hexdigest()
        lines.append(f"file {digest} {os.path.getsize(os.path.join(folder, name))} {name}")
    if len(lines) == 2:
        sys.exit(f"sign_update: no file to update from in {folder}")
    return "\n".join(lines) + "\n"


def verified(text, sig, raw):
    """Whether [raw] (a public key) signed [text], by OpenSSL."""
    with tempfile.TemporaryDirectory() as tmp:
        paths = [os.path.join(tmp, n) for n in ("key.der", "list", "sig")]
        for p, b in zip(paths, (bytes.fromhex("302a300506032b6570032100") + raw, text, sig)):
            with open(p, "wb") as f:
                f.write(b)
        return subprocess.run([openssl(), "pkeyutl", "-verify", "-pubin", "-keyform", "DER", "-inkey", paths[0], "-rawin", "-in", paths[1],
                               "-sigfile", paths[2]], capture_output=True).returncode == 0


def sign(folder, tag, key):
    if public(key) not in table_keys():
        print(f"sign_update: WARNING, key {key} isn't in pd_update_keys.h: no build takes this signature")
    text = listing(folder, tag).encode()
    out = os.path.join(folder, LIST)
    with open(out, "wb") as f:
        f.write(text)
    with tempfile.TemporaryDirectory() as tmp:
        s = os.path.join(tmp, "sig")
        subprocess.run([openssl(), "pkeyutl", "-sign", "-inkey", key_path(key), "-rawin", "-in", out, "-out", s], check=True)
        with open(s, "rb") as f:
            sig = f.read()
    if len(sig) != 64:
        sys.exit("sign_update: OpenSSL didn't give an Ed25519 signature")
    with open(os.path.join(folder, SIG), "w", encoding="ascii") as f:
        f.write(f"ed25519 {sig.hex()}\n")
    print(f"sign_update: {tag}, {len(text.splitlines()) - 2} files, signed with key {key}")


def check(folder, tag):
    try:
        with open(os.path.join(folder, LIST), "rb") as f:
            text = f.read()
        with open(os.path.join(folder, SIG), encoding="ascii") as f:
            sig = bytes.fromhex(f.read().removeprefix("ed25519 ").strip())
    except FileNotFoundError as e:
        sys.exit(f"sign_update: {os.path.basename(e.filename)} isn't there")
    if text.decode() != listing(folder, tag):
        sys.exit("sign_update: the list isn't of the files beside it: sign it again")
    if not any(verified(text, sig, raw) for raw in table_keys()):
        sys.exit("sign_update: no key of pd_update_keys.h signed it")
    print(f"sign_update: {tag} is signed")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("tag", nargs="?")
    ap.add_argument("--key", type=int, default=1)
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--folder", help="the files' folder, if not website/release-files/<tag>")
    ap.add_argument("--new-key", type=int)
    ap.add_argument("--public", type=int)
    a = ap.parse_args()
    if a.new_key:
        p = key_path(a.new_key)
        if os.path.exists(p):
            sys.exit(f"sign_update: {p} exists already")
        os.makedirs(KEYS, mode=0o700, exist_ok=True)
        os.close(os.open(p, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600))
        subprocess.run([openssl(), "genpkey", "-algorithm", "ed25519", "-out", p], check=True)
        print(f"sign_update: key {a.new_key} in {p} (back it up). Its line for 3ds/core/pd_update_keys.h, above the end of the table:")
        print(table_line(public(a.new_key)))
    elif a.public:
        print(table_line(public(a.public)))
    elif a.tag:
        if not TAG.fullmatch(a.tag):
            sys.exit("sign_update: a tag looks like v1.7.3-beta.2")
        folder = a.folder or os.path.join(ROOT, "website/release-files", a.tag)
        check(folder, a.tag) if a.check else sign(folder, a.tag, a.key)
    else:
        ap.error("a tag, --new-key or --public")


if __name__ == "__main__":
    main()
