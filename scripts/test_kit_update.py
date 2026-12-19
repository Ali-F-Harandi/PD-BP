#!/usr/bin/env python3
"""scripts/kit_move.py and kit_update.py on a made-up game: no ROM needed. Run: python3 scripts/test_kit_update.py
(`python3 scripts/kit_update.py --check <gba ROM dir>` tries them on real builds.)"""
import os
import random
import struct
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import kit_check  # noqa: E402
import kit_move  # noqa: E402
import kit_update  # noqa: E402

ROM = 0x08000000


def noise(seed, n, lo=0, hi=256):
    r = random.Random(seed)
    return bytes(r.randrange(lo, hi) for _ in range(n))


def game(shift, table_shift, ram_shift, seed=7):
    """A little ROM: 40 routines that each load one of ten addresses, [shift] bytes of new code before them, the tables
    [table_shift] on and the RAM [ram_shift] on. -> (bytes, addresses)"""
    r = random.Random(seed)
    tables = [ROM + 0x8000 + table_shift + 0x100 * k for k in range(5)]
    ram = [0x02020000 + ram_shift + 0x40 * k for k in range(5)]
    addrs = tables + ram
    code = bytearray(b"\0" * 0x200 + noise(1, shift, 0x20, 0x60))
    at = []
    for k in range(40):
        code += b"\xC0\x46" * ((-len(code) % 4) // 2)
        at.append(ROM + len(code) | 1)
        body = [0xB510] + [0x1C00 + r.randrange(0x40) for _ in range(6)] + [0x4802] + [0x3000 + r.randrange(0x100) for _ in range(4)]
        body[7] = 0x4800 | 2                       # ldr r0, [pc, #8]: the word after the return
        body = body[:8] + body[8:11] + [0xBD10]    # pop {r4, pc}
        code += struct.pack("<12H", *body) + struct.pack("<I", addrs[k % 10])
    out = bytearray(b"\xFF" * 0x10000)
    out[:len(code)] = code
    for k, t in enumerate(tables):
        out[t - ROM:t - ROM + 0x80] = noise(100 + k, 0x80)
    lone = ROM + 0xC000 + table_shift
    out[lone - ROM:lone - ROM + 0x40] = noise(999, 0x40)
    out[0xAC:0xB0] = b"BPEE"
    return bytes(out), {"tables": tables, "ram": ram, "code": at, "lone": lone}


def main():
    old, a = game(0, 0, 0)
    new, b = game(0x30, 0x400, 0x88)
    m = kit_move.Mover(old, new)
    for k in ("tables", "ram"):
        assert [m.move(x)[0] for x in a[k]] == b[k], (k, [m.move(x) for x in a[k]])
    assert [m.move(x, code=True)[0] for x in a["code"]] == b["code"]
    assert m.move(a["lone"]) == (b["lone"], "the same first 32 bytes"), m.move(a["lone"])
    assert m.move(0x02030000)[0] is None, "RAM nothing loads isn't guessed"
    # A routine that changed isn't taken for the old one.
    broken = bytearray(new)
    broken[(b["code"][3] & ~1) - ROM + 4:(b["code"][3] & ~1) - ROM + 6] = b"\x00\xBF"
    assert kit_move.Mover(old, bytes(broken)).move(a["code"][3], code=True)[0] is None

    with tempfile.TemporaryDirectory() as d:
        paths = [os.path.join(d, n) for n in ("old.gba", "new.gba")]
        for p, data in zip(paths, (old, new)):
            open(p, "wb").write(data)
        text = f"""format = 1

[kit]
id = 'me.test'
name = 'Test'
author = 'Me'
version = 4

[game]
title = 'Test'
engine = 'emerald'
crc32 = '{kit_check.rom_facts(paths[0])["crc32"]}'

[config]
base = 'emerald'
playerParty = {a['ram'][0]:#x}
monIconTable = {a['tables'][0]:#x}

[names]
species = {a['tables'][1]:#x}
speciesCount = 10
"""
        out, up = kit_update.update(text, paths[0], paths[1], kit_check.rom_facts(paths[1]), "1.1", "v1-1")
        for want in ("version = 5", "[build.v1-1]", f"playerParty = 0x{b['ram'][0]:08X}", f"monIconTable = 0x{b['tables'][0]:08X}",
                     f"species = 0x{b['tables'][1]:08X}", "speciesCount = 10"):
            assert want in out, (want, out)
        # What the made-up game doesn't have is listed, never invented.
        assert any(n == "saveBlock1Ptr" for n, *_ in up.missing) and "# Not found, find it by hand: saveBlock1Ptr" in out
        assert text.split("version = 4")[1].strip() in out, "the kit's own tables stay as they were"
    print("test_kit_update: OK")


if __name__ == "__main__":
    main()
