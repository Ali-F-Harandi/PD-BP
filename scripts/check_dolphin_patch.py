#!/usr/bin/env python3
"""The Dolphin submodule holds nothing but our patch, and no build we hand out takes its built-in Wii keys.

Like check_azahar_patch.py: the wii module's build applies third_party/patches/dolphin-pokedaisy.patch to the
submodule's working tree (apply_dolphin_patch.cmake, from wii/src/main/cpp/hook.cmake), .gitmodules sets
`ignore = dirty`, and this check (part of `make check`) passes only a submodule that is clean or changed by exactly
the patch. Dolphin's own nested submodules (Externals/*) and the files its Android build writes (ignored by Dolphin's
.gitignore) don't count. To keep an edit:

    git -C third_party/dolphin diff -U0 HEAD > third_party/patches/dolphin-pokedaisy.patch

The patch has no context lines (applied with --unidiff-zero): its IOSC.cpp hunks sit beside Dolphin's built-in Wii
keys, which this repository never carries. Its IOSC.cpp hunks may only add lines.
"""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOLPHIN = ROOT / "third_party" / "dolphin"
PATCH = ROOT / "third_party" / "patches" / "dolphin-pokedaisy.patch"
FIX = "git -C third_party/dolphin diff -U0 HEAD > third_party/patches/dolphin-pokedaisy.patch"


def git(*args: str, stdin: bytes | None = None) -> bytes:
    return subprocess.run(["git", "-C", str(DOLPHIN), *args], input=stdin, capture_output=True, check=True).stdout


def patch_id(diff: bytes) -> str:
    out = git("patch-id", "--stable", stdin=diff).split()
    return out[0].decode() if out else ""


# The lines that keep Dolphin's built-in Wii keys out of anything handed out (wii/src/main/cpp/hook.cmake refuses the
# build while they're in the source; wii/build.gradle.kts lets only a local debug build past it).
KEY_GUARD = {
    ROOT / "wii" / "src" / "main" / "cpp" / "hook.cmake": (
        'string(FIND "${PK_WII_IOSC}" "PK_WII_NO_BUILTIN_KEYS" PK_WII_KEYS_OUT)',
        "if(NOT PK_WII_LOCAL_KEYS)",
        "message(FATAL_ERROR \"Dolphin's built-in Wii keys are still in IOSC.cpp: PokeDaisy never ships console keys\")",
    ),
    ROOT / "wii" / "build.gradle.kts": (
        'if (wiiLocalKeys) arguments += "-DPK_WII_LOCAL_KEYS=ON"',
        "if (wiiLocalKeys && handedOut != null) {",
    ),
}


def keys_guarded() -> int:
    bad = 0
    for path, lines in KEY_GUARD.items():
        text = path.read_text()
        missing = [line for line in lines if line not in text]
        if missing:
            bad = 1
            print(f"Dolphin keys: {path.relative_to(ROOT)} must keep the built-in keys out of a release; missing:")
            for line in missing:
                print(f"  {line}")
    if not bad:
        print("Dolphin keys: a build with the built-in Wii keys is refused outside a local debug build")
    return bad


def patch_keyless() -> int:
    """The patch file never holds key bytes: no context lines anywhere, and IOSC.cpp's hunks only add lines."""
    section, bad = "", []
    for line in PATCH.read_text().splitlines():
        if line.startswith("diff --git "):
            section = line
        elif line.startswith(" "):
            bad.append(f"a context line in {section.split()[-1]}")
        elif "IOSC.cpp" in section and line.startswith("-") and not line.startswith("---"):
            bad.append("a removed IOSC.cpp line")
    if bad:
        print(f"Dolphin patch: {PATCH.relative_to(ROOT)} must hold no key bytes, but has {bad[0]} (and {len(bad) - 1} more).")
        print(f"Re-make it with: {FIX}")
        return 1
    print("Dolphin patch: no context, IOSC.cpp only adds lines")
    return 0


def main() -> int:
    if not (DOLPHIN / ".git").exists():
        print("Dolphin patch: no third_party/dolphin checkout, skipped (native-capture/wii_dump/README.md)")
        return 0
    untracked = [line[3:] for line in git("status", "--porcelain", "--untracked-files=all", "--ignore-submodules=all")
                 .decode().splitlines() if line.startswith("??")]
    if untracked:
        print("Dolphin patch: files in third_party/dolphin the patch doesn't have:")
        for name in untracked:
            print(f"  {name}")
        print(f"Delete them, or add them to the patch: git -C third_party/dolphin add -N <file>, then {FIX}")
        return 1
    diff = git("diff", "-U0", "--no-color", "--no-ext-diff", "--ignore-submodules=all", "HEAD")
    if not diff:
        print("Dolphin patch: submodule clean (the build applies the patch)")
        return 0
    if patch_id(diff) == patch_id(PATCH.read_bytes()):
        print("Dolphin patch: submodule holds exactly the patch")
        return 0
    print("Dolphin patch: third_party/dolphin has changes that aren't the patch:")
    print(git("diff", "--stat", "--ignore-submodules=all", "HEAD").decode().rstrip())
    print(f"To keep them: {FIX}")
    print("To drop them: git -C third_party/dolphin checkout . (the next build applies the patch again)")
    return 1


if __name__ == "__main__":
    sys.exit(keys_guarded() | patch_keyless() | main())
