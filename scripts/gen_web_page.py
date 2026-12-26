#!/usr/bin/env python3
"""The web companion's page for the Android app, from the one in linux/web.c (its PAGE string): one page, two hosts.
--check: fails when the app's copy is behind."""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/assets/web/companion.html"


def page() -> str:
    source = (ROOT / "linux/web.c").read_text()
    body = source.split("static const char PAGE[] =\n", 1)[1].split(";\n\n", 1)[0]
    lines = re.findall(r'^"((?:[^"\\]|\\.)*)"$', body, re.M)
    if len(lines) != len(body.splitlines()):
        sys.exit("linux/web.c: PAGE has a line this script can't read")
    escapes = {"n": "\n", '"': '"', "\\": "\\", "t": "\t"}
    return re.sub(r"\\(.)", lambda m: escapes[m[1]], "".join(lines))


if __name__ == "__main__":
    text = page()
    if "--check" in sys.argv:
        if not OUT.exists() or OUT.read_text() != text:
            sys.exit("app/src/main/assets/web/companion.html is behind linux/web.c: python3 scripts/gen_web_page.py")
        print("web page: the app's copy follows linux/web.c")
    else:
        OUT.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_text(text)
