#!/usr/bin/env python3
"""linux/pd_version.h, the version the desktop and Switch builds show, from the app's versionName.

    python3 scripts/desktop_version.py           # writes it (`make bump` does)
    python3 scripts/desktop_version.py --check   # fails while it's stale (`make gen-check`, CI)

1.7.1 shipped for Windows, Linux and the Switch saying "1.7.0-beta-desktop": the header was typed by hand and the
version bump didn't touch it. It stays a plain header because several builds include it: the host, the GB / GBA / DS
cores and the Windows exe's version resource.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
HEADER = ROOT / "linux/pd_version.h"


def text(version):
    return f"""/* The version the desktop and Switch builds show: the game list's SETTINGS > VERSION, the cores' companion VERSION row and
 * what each core reports to its frontend. The app's versionName, written by scripts/desktop_version.py (`make bump`
 * runs it): don't edit. */
#pragma once
#define PD_DESKTOP_VERSION "{version}"
"""


def main():
    found = re.search(r'^\s*versionName = "([^"]+)"', (ROOT / "app/build.gradle.kts").read_text(), re.M)
    if not found:
        sys.exit("desktop_version.py: no versionName in app/build.gradle.kts")
    want = text(found[1])
    if "--check" in sys.argv[1:]:
        if HEADER.read_text() != want:
            sys.exit(f"linux/pd_version.h isn't the app's version ({found[1]}): run python3 scripts/desktop_version.py")
        return
    HEADER.write_text(want)


if __name__ == "__main__":
    main()
