#!/usr/bin/env python3
"""The PS Vita port's copies of shared files: fails when an original changed and its copy wasn't looked at.

vita/ builds its own versions of six files of 3ds/ (vita/README.md), so a fix to an original doesn't reach the Vita by
itself. vita/copies.txt holds each original's SHA-256 as it was when its copy was last brought up to date.

  python3 scripts/check_vita_copies.py            # the check (make gen-check, CI)
  python3 scripts/check_vita_copies.py --synced   # after carrying the change into the copy: records the originals
"""
import hashlib
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
LIST = ROOT / "vita" / "copies.txt"
COPIES = {
    "3ds/core/pd_library.c": "vita/core/pd_library.c",
    "3ds/core/pd_library_draw.c": "vita/core/pd_library_draw.c",
    "3ds/core/pd_library_saves.c": "vita/core/pd_library_saves.c",
    "3ds/core/pd_library_top.c": "vita/core/pd_library_top.c",
    "3ds/host/pd_session.c": "vita/host/pd_session.c",
    "3ds/host/pd_session.h": "vita/host/pd_session.h",
}


def sha(path):
    return hashlib.sha256((ROOT / path).read_bytes()).hexdigest()


def main():
    missing = [p for pair in COPIES.items() for p in pair if not (ROOT / p).is_file()]
    if missing:
        sys.exit("check_vita_copies: not found: " + ", ".join(missing))
    if "--synced" in sys.argv[1:]:
        LIST.write_text("# scripts/check_vita_copies.py --synced: the originals as vita/'s copies last followed them\n"
                        + "".join(f"{sha(p)}  {p}\n" for p in COPIES))
        print(f"vita/copies.txt: {len(COPIES)} originals recorded")
        return
    recorded = {}
    for line in LIST.read_text().splitlines():
        if line and not line.startswith("#"):
            digest, path = line.split(None, 1)
            recorded[path] = digest
    stale = [p for p in COPIES if recorded.get(p) != sha(p)]
    if stale:
        for p in stale:
            print(f"{p} changed: bring the change into {COPIES[p]} (git log -p {p}; diff {p} {COPIES[p]})")
        sys.exit("then: python3 scripts/check_vita_copies.py --synced")
    print(f"vita/: {len(COPIES)} copies follow their originals")


main()
