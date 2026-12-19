#!/usr/bin/env python3
"""The melonDS submodule holds nothing but our ordered patch set.

The build applies third_party/patches/melonds-pokedaisy.patch, melonds-pokedaisy-mmap.patch,
melonds-pokedaisy-metal.patch, and melonds-pokedaisy-jit.patch to the submodule's working tree (apply_melonds_patch.cmake), so .gitmodules sets
`ignore = dirty` for it and `git status` stays quiet. That would also hide an edit inside melonDS that never reached
the patches, so this check (part of `make check`) verifies the ordered patch set applies cleanly to HEAD and passes
only a submodule that is clean or matches the exact combined patch set by `git patch-id`.
"""
from __future__ import annotations

import re
import subprocess
import sys
import tarfile
import tempfile
from io import BytesIO
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MELONDS = ROOT / "third_party" / "melonds"
PATCHES = [
    ROOT / "third_party" / "patches" / "melonds-pokedaisy.patch",
    ROOT / "third_party" / "patches" / "melonds-pokedaisy-mmap.patch",
    ROOT / "third_party" / "patches" / "melonds-pokedaisy-metal.patch",
    ROOT / "third_party" / "patches" / "melonds-pokedaisy-jit.patch",
]
FIX = "update third_party/patches/melonds-pokedaisy*.patch to match third_party/melonds"


def git(*args: str, cwd: Path = MELONDS, stdin: bytes | None = None) -> bytes:
    return subprocess.run(["git", "-C", str(cwd), *args], input=stdin, capture_output=True, check=True).stdout


def patch_id(diff: bytes) -> str:
    out = git("patch-id", "--stable", stdin=diff).split()
    return out[0].decode() if out else ""


def touched_paths(patches: list[Path]) -> list[str]:
    paths: list[str] = []
    seen: set[str] = set()
    for p in patches:
        for m in re.finditer(r"^diff --git a/(.+?) b/(.+?)$", p.read_text(encoding="utf-8", errors="replace"), re.M):
            for name in (m.group(1), m.group(2)):
                if name not in seen:
                    seen.add(name)
                    paths.append(name)
    return paths


def expected_combined_diff() -> bytes:
    paths = touched_paths(PATCHES)
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        archive = git("archive", "--format=tar", "HEAD", "--", *paths)
        with tarfile.open(fileobj=BytesIO(archive)) as tf:
            tf.extractall(work)
        git("init", "-q", cwd=work)
        git("add", "-A", cwd=work)
        for p in PATCHES:
            res = subprocess.run(
                ["git", "-C", str(work), "apply", str(p)],
                capture_output=True,
                text=True,
            )
            if res.returncode != 0:
                raise RuntimeError(f"{p.name} failed to apply cleanly:\n{res.stderr.strip()}")
        return git("diff", "--no-color", "--no-ext-diff", cwd=work)


def main() -> int:
    if not (MELONDS / ".git").exists():
        print("melonDS patch: no third_party/melonds checkout, skipped (make submodules)")
        return 0
    for p in PATCHES:
        if not p.is_file():
            print(f"melonDS patch: missing patch file {p}")
            return 1
    try:
        expected = expected_combined_diff()
    except RuntimeError as e:
        print(f"melonDS patch: {e}")
        return 1
    untracked = [line[3:] for line in git("status", "--porcelain", "--untracked-files=all").decode().splitlines()
                 if line.startswith("??")]
    if untracked:
        print("melonDS patch: files in third_party/melonds the patches don't have:")
        for name in untracked:
            print(f"  {name}")
        print(f"Delete them, or add them to the appropriate patch ({FIX})")
        return 1
    diff = git("diff", "--no-color", "--no-ext-diff", "HEAD")
    if not diff:
        print("melonDS patch: submodule clean (the build applies the patches)")
        return 0
    if patch_id(diff) == patch_id(expected):
        print("melonDS patch: submodule holds exactly the patch set")
        return 0
    print("melonDS patch: third_party/melonds has changes that aren't in the patch set:")
    print(git("diff", "--stat", "HEAD").decode().rstrip())
    print(f"To keep them: {FIX}")
    print("To drop them: git -C third_party/melonds checkout . (the next build applies the patches again)")
    return 1


if __name__ == "__main__":
    sys.exit(main())
