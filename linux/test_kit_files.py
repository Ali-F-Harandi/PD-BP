#!/usr/bin/env python3
"""The desktop's .pdkit reader (kit_files.c) on good, damaged and wrong files: it reads what players download, so a file
that isn't a kit is refused with a reason and never crashes. usage: test_kit_files.py <linux-kit-files-test>"""
import random
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

EXE = sys.argv[1]
KIT = """format = 1
[kit]
id = '%s'
name = '%s'
author = 'Me'
version = %d
[game]
title = 'Game'
engine = 'emerald'
code = 'BPEE'
size = 8192
crc32 = '%s'
[config]
base = 'emerald'
"""


def kit(name="Good Kit", version=1, crc="12345678", id="a.kit"):
    return (KIT % (id, name, version, crc)).encode()


def packed(path, files, how=zipfile.ZIP_DEFLATED):
    with zipfile.ZipFile(path, "w", how) as z:
        for name, data in files:
            z.writestr(name, data)
    return path.read_bytes()


def find(folder, crc="12345678"):
    p = subprocess.run([EXE, str(folder), crc, "8192", "BPEE"], capture_output=True, text=True)
    assert p.returncode == 0, (p.returncode, p.stderr[-2000:])
    return p.stdout.strip().split("|")


def only(name, data, says, crc="12345678"):
    with tempfile.TemporaryDirectory() as d:
        (Path(d) / "x.pdkit").write_bytes(data)
        got = find(d, crc)
        assert got[0] == "-" and says in got[2] and (says or not got[2]), (name, got)


with tempfile.TemporaryDirectory() as tmp:
    d = Path(tmp) / "kits"
    d.mkdir()
    assert find(d) == ["-", "0", "", ""]
    good = packed(d / "one.pdkit", [("guide.txt", "# hello\n"), ("kit.toml", kit())])
    assert find(d)[:2] == ["Good Kit", "1"]
    packed(d / "STORED.PDKIT", [("kit.toml", kit("Newer", 3))], zipfile.ZIP_STORED)
    packed(d / "other.pdkit", [("kit.toml", kit("Other Game", 9, "0badf00d"))])
    (d / "notes.txt").write_text("not a kit")
    (d / ".hidden.pdkit").write_bytes(b"x")
    assert find(d) == ["Newer", "3", "", ""], find(d)          # the highest version of this game's, another game's left alone
    (d / "broken.pdkit").write_bytes(b"nope" * 20)
    got = find(d)
    assert got[0] == "Newer" and "broken.pdkit" in got[2] and not got[3], got  # a bad file beside it says so and stops nothing

    packed(d / "future.pdkit", [("kit.toml", kit("Good Kit", 9).replace(b"base = 'emerald'", b"base = 'nothing'"))])
    got = find(d)
    assert got[0] == "Newer" and "Good Kit" in got[2] and got[3] == "own", got  # this game's own reason comes first

    t = Path(tmp) / "t.pdkit"
    only("empty", b"", "couldn't be read")
    only("text", b"hello there, this is no zip at all", "isn't a game kit")
    only("no kit.toml", packed(t, [("readme.txt", "hi")]), "isn't a game kit")
    only("a folder in it", packed(t, [("kit/kit.toml", kit())]), "isn't a game kit")
    only("many files", packed(t, [(f"{i}.txt", "x") for i in range(40)] + [("kit.toml", kit())]), "too many files")
    only("a big kit.toml", packed(t, [("kit.toml", kit() + b"#" * 5_000_000)]), "too big")
    only("a big package", good + bytes(3 * 1024 * 1024), "too big")
    only("another config", packed(t, [("kit.toml", kit().replace(b"emerald'\n", b"nothing'\n", 2).replace(b"engine = 'nothing'", b"engine = 'emerald'"))]), "builds on")
    only("a removed game", packed(t, [("kit.toml", kit(crc="be0375e2"))]), "can't use a kit", "be0375e2")
    flipped = bytearray(good)
    at = good.index(b"kit.toml") + 12
    flipped[at] ^= 0x55
    only("a damaged file", bytes(flipped), "damaged")

    # Sizes and offsets that point anywhere, and bytes changed at random: refused or read, never a crash.
    random.seed(5)
    s = Path(tmp) / "shaken"
    s.mkdir()
    for round_ in range(8):
        for i in range(60):
            b = bytearray(good)
            for _ in range(random.randint(1, 4)):
                if random.random() < 0.5:
                    b[random.randrange(len(b))] = random.randrange(256)
                else:
                    struct.pack_into("<I", b, random.randrange(len(b) - 4), random.choice([0, 1, 0x7FFFFFFF, 0xFFFFFFFF, len(b), len(b) - 1]))
            (s / f"{i}.pdkit").write_bytes(bytes(b[: random.randint(1, len(b))] if random.random() < 0.2 else b))
        find(s)
print("kit files: ok")
