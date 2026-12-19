#!/usr/bin/env python3
"""The Azahar submodules hold nothing but our patches, and our builds never take their key blob.

Two trees: Azahar (third_party/azahar, n3ds/) and Azahar RF, the second 3DS core (third_party/azahar-rf, n3dsrf/,
azahar-rf-pokedaisy.patch). Each is checked the same way.

Like check_melonds_patch.py: the build applies third_party/patches/azahar-pokedaisy.patch to the submodule's working tree
(apply_azahar_patch.cmake), .gitmodules sets `ignore = dirty`, and this check (part of `make check`) passes only a
submodule that is clean or changed by exactly the patch. To keep an edit:

    git -C third_party/azahar diff > third_party/patches/azahar-pokedaisy.patch

Azahar's CMake turns ENABLE_BUILTIN_KEYBLOB on by default (console keys, obfuscated, in src/core/hw/default_keys.h). We
never ship keys: n3ds/src/main/cpp/CMakeLists.txt forces it off and stops the configure if it comes back on, and this
check fails if either line goes.
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
# (tree, patch, build): Azahar, then Azahar RF. Azahar has a second build too: the desktop 3DS core (libretro/n3ds), checked
# for its key lines alone (EXTRA_BUILDS).
TREES = (
    ("azahar", "azahar-pokedaisy.patch", ROOT / "n3ds" / "src" / "main" / "cpp" / "CMakeLists.txt"),
    ("azahar-rf", "azahar-rf-pokedaisy.patch", ROOT / "n3dsrf" / "src" / "main" / "cpp" / "CMakeLists.txt"),
)
AZAHAR = ROOT / "third_party" / "azahar"
PATCH = ROOT / "third_party" / "patches" / "azahar-pokedaisy.patch"
BUILD = TREES[0][2]
FIX = "git -C third_party/azahar diff > third_party/patches/azahar-pokedaisy.patch"
KEYBLOB_LINES = (
    'set(ENABLE_BUILTIN_KEYBLOB OFF CACHE BOOL "" FORCE)',
    "if(ENABLE_BUILTIN_KEYBLOB)",
)


def git(*args: str, stdin: bytes | None = None) -> bytes:
    return subprocess.run(["git", "-C", str(AZAHAR), *args], input=stdin, capture_output=True, check=True).stdout


def patch_id(diff: bytes) -> str:
    out = git("patch-id", "--stable", stdin=diff).split()
    return out[0].decode() if out else ""


def keyblob_off() -> int:
    if not BUILD.exists():
        print(f"Azahar keys: {BUILD.relative_to(ROOT)} missing")
        return 1
    text = BUILD.read_text()
    missing = [line for line in KEYBLOB_LINES if line not in text]
    if missing:
        print(f"Azahar keys: {BUILD.relative_to(ROOT)} must force ENABLE_BUILTIN_KEYBLOB off and refuse it on; missing:")
        for line in missing:
            print(f"  {line}")
        return 1
    print("Azahar keys: the build forces the key blob off")
    return 0


def patch_only() -> int:
    if not (AZAHAR / ".git").exists():
        print(f"Azahar patch: no {AZAHAR.relative_to(ROOT)} checkout, skipped (make submodules)")
        return 0
    untracked = [line[3:] for line in git("status", "--porcelain", "--untracked-files=all", "--ignore-submodules=all")
                 .decode().splitlines() if line.startswith("??")]
    if untracked:
        print(f"Azahar patch: files in {AZAHAR.relative_to(ROOT)} the patch doesn't have:")
        for name in untracked:
            print(f"  {name}")
        print(f"Delete them, or add them to the patch: git -C {AZAHAR.relative_to(ROOT)} add -N <file>, then {FIX}")
        return 1
    diff = git("diff", "--no-color", "--no-ext-diff", "--ignore-submodules=all", "HEAD")
    if not diff:
        print("Azahar patch: submodule clean (the build applies the patch)")
        return 0
    if patch_id(diff) == patch_id(PATCH.read_bytes()):
        print("Azahar patch: submodule holds exactly the patch")
        return 0
    print(f"Azahar patch: {AZAHAR.relative_to(ROOT)} has changes that aren't the patch:")
    print(git("diff", "--stat", "--ignore-submodules=all", "HEAD").decode().rstrip())
    print(f"To keep them: {FIX}")
    print(f"To drop them: git -C {AZAHAR.relative_to(ROOT)} checkout . (the next build applies the patch again)")
    return 1


EXTRA_BUILDS = (ROOT / "libretro" / "n3ds" / "CMakeLists.txt",)


def check_all() -> int:
    global AZAHAR, PATCH, BUILD, FIX
    failed = 0
    for build in EXTRA_BUILDS:
        BUILD = build
        print(f"[{build.relative_to(ROOT)}]")
        failed |= keyblob_off()
    for tree, patch, build in TREES:
        AZAHAR = ROOT / "third_party" / tree
        PATCH = ROOT / "third_party" / "patches" / patch
        BUILD = build
        FIX = f"git -C third_party/{tree} diff > third_party/patches/{patch}"
        print(f"[{tree}]")
        failed |= keyblob_off() | patch_only()
    return failed


if __name__ == "__main__":
    sys.exit(check_all())
