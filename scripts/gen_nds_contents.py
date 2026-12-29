#!/usr/bin/env python3
"""gamedata/nds/contents.toml: what tells a DS cart the desktop companion reads from another dump of the same cart.

A DS cart is dumped more than one way (a DSi cart's DSi area whole or blank, the first 2 KB of the program encrypted or
not), so one cart has several SHA-1s. The game itself, from 0x8000 to the end the header gives, is the same in all of them,
and different in every hack. Reads the carts of the ROM folder:

    python3 scripts/gen_nds_contents.py [ROM folder]     (about 20 s)

A cart that isn't there keeps the row it has. Then `python3 linux/dsperate/gen_data.py`.
"""
import hashlib, os, re, struct, sys, zlib
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'gamedata/nds/contents.toml'
START = 0x8000
# White and White 2 (USA, Europe): only the dump without its DSi area is here; it reads as the listed one.
SAME_CART = {'f94d457895': 'whiteSha1', 'd41d43cc56': 'white2Sha1'}
HEAD = '''# What a DS cart holds, for the dumps of it whose SHA-1 the desktop companion doesn't list (Linux, Windows, Mac, Switch).
# Written by scripts/gen_nds_contents.py from the ROM folder; linux/dsperate/gen_data.py puts it in data_gen.h.
#   code, rev  the header's;  used  the end of the game's own data (header 0x80);
#   crc32      of the file from 0x8000 to there;  sha1  the listed dump it reads as.
'''


def read(path):
    data = Path(path).read_bytes()
    if len(data) < START:
        return None
    used = struct.unpack_from('<I', data, 0x80)[0]
    if not START < used <= len(data):
        return None
    return (hashlib.sha1(data).hexdigest(), data[12:16].decode('latin1'), data[30], used, zlib.crc32(data[START:used]))


def main():
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser('~/Downloads/Game ROMs & Emulation/nds'))
    generated = (ROOT / 'linux/dsperate/data_gen.h').read_text()
    bases = dict(re.findall(r'constexpr char (\w*[sS]ha1)\[\] = "([a-f0-9]{40})"', generated))
    listed = set(bases.values()) | set(re.findall(r'\{"([a-f0-9]{40})", \w+, "\w{4}"', generated))
    # Platinum's other two CPUE carts, by hand in ds_canonical_sha1.
    listed |= {'ce81046eda7d232513069519cb2085349896dec7', '8d15cd443d4e83e20493c79d3f9dc408c4f51ae0'}
    rows = {}
    if OUT.exists():
        for code, rev, used, crc, sha1 in re.findall(
                r'code = "(\w{4})"\nrev = (\d+)\nused = (0x[0-9a-f]+)\ncrc32 = (0x[0-9a-f]+)\nsha1 = "([a-f0-9]{40})"', OUT.read_text()):
            rows[sha1] = (code, int(rev), int(used, 0), int(crc, 0))
    with ProcessPoolExecutor(4) as pool:
        for cart in filter(None, pool.map(read, sorted(folder.rglob('*.nds')))):
            sha1 = bases[SAME_CART[cart[0][:10]]] if cart[0][:10] in SAME_CART else cart[0]
            if sha1 in listed:
                rows[sha1] = cart[1:]
    keys = [(r[0], r[1], r[2], r[3]) for r in rows.values()]
    assert len(set(keys)) == len(keys), 'two listed carts hold the same game'
    out = HEAD
    for sha1, (code, rev, used, crc) in sorted(rows.items(), key=lambda r: (r[1], r[0])):
        out += f'\n[[cart]]\ncode = "{code}"\nrev = {rev}\nused = {used:#010x}\ncrc32 = {crc:#010x}\nsha1 = "{sha1}"\n'
    OUT.write_text(out)
    print(f'{len(rows)} carts; not here: {sorted(listed - set(rows)) or "none"}')


if __name__ == '__main__':
    main()
