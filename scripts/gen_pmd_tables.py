#!/usr/bin/env python3
"""Writes the companion's tables for Pokemon Mystery Dungeon: Red Rescue Team (from pret/pmd-red) and Explorers of Sky
(from the player's own cart):

    scripts/gen_pmd_tables.py [<pmd-red checkout>]      (default: $DECOMPS/pmd-red)
    scripts/gen_pmd_tables.py --check [<checkout>]      (fails while the generated file is stale)
    scripts/gen_pmd_tables.py sky <Explorers of Sky (USA).nds> [--check]
    scripts/gen_pmd_tables.py td <Time (USA).nds> <Darkness (USA).nds> [<Time (Europe)> <Darkness (Europe)>] [--check]

Explorers of Time / Darkness keep Sky's files and formats with their string blocks earlier (found here by their first
entries); the four carts' English tables are the same, so one set (PmdTd*Gen.kt) is written from the first and the others
are checked against it.

Explorers of Sky (US, C2SE, SHA-1 5fa96ca8...) is read from the cart's own files: MESSAGE/text_e.str's string blocks (the
species from 8734, the moves from 8173, the items from 6773, the dungeons from 16564: pmdsky-debug / SkyTemple's numbers,
checked by their first names here), BALANCE/monster.md (types at 0x14, National Dex number at 0x4; entries 600 on are the
female forms, which share their species' name) and BALANCE/waza_p.bin (a SIR0 file: 26-byte move records, power at 0, type
at 2, PP at 8). Writes PmdSky{Species,Types,Dex,Moves,Items}Gen.kt.

pret/pmd-red (pinned at PMD_RED_COMMIT) builds the US cart byte for byte (its red.sha1: 9f4cfc5b...), so its data files
are the game's own: data/monster/monster_data.json + monster_names.s (species: names, types, National Dex number),
data/move/move_data.json + move_names.s, data/item/item_data.json + item_names.s, and src/strings.c's gDungeonNames.

The game numbers its species, moves, items and types its own way. Species and moves keep the game's ids (that's what
RAM holds); types are turned into Gen 3's ids (FireRed's TYPE_* numbering), so the shared type names and chart apply.

Writes shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/PmdRedTablesGen.kt.
"""
import json
import os
import re
import struct
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/PmdRedTablesGen.kt')
PMD_RED_COMMIT = '69fd3c11cb8d90fc727984344ef5f3e90226f2c8'

# Gen 3's type ids (pokefirered's include/constants/pokemon.h), by name.
GEN3_TYPES = {
    'NORMAL': 0, 'FIGHTING': 1, 'FLYING': 2, 'POISON': 3, 'GROUND': 4, 'ROCK': 5, 'BUG': 6, 'GHOST': 7, 'STEEL': 8,
    'MYSTERY': 9, 'FIRE': 10, 'WATER': 11, 'GRASS': 12, 'ELECTRIC': 13, 'PSYCHIC': 14, 'ICE': 15, 'DRAGON': 16, 'DARK': 17,
}
TYPE_NONE_GEN3 = 9  # PMD's TYPE_NONE (a second type of none, a typeless move) -> Gen 3's ??? slot


def read(path):
    with open(path, encoding='utf-8') as f:
        return f.read()


def labels(path):
    """`.global X` / `X:` / `.string "..."` blocks of a names .s file: label -> text."""
    out = {}
    for m in re.finditer(r'^(\w+):\s*\n\s*\.(?:string|asciz) "((?:[^"\\]|\\.)*)"', read(path), re.M):
        out[m.group(1)] = m.group(2).replace('\\0', '').replace('\\"', '"')
    return out


def pmd_types(src):
    out = {}
    for m in re.finditer(r'#define TYPE_(\w+) (0x[0-9A-Fa-f]+|\d+)', read(os.path.join(src, 'include/constants/type.h'))):
        out[int(m.group(2), 0)] = m.group(1)
    return out


def gen3_type(name):
    name = name.removeprefix('TYPE_')
    if name == 'NONE':
        return None
    return GEN3_TYPES[name]


def enum_values(text, prefix):
    """Values of a C enum's `PREFIX_X` members (implicit counting, `= n` resets)."""
    out, n = {}, 0
    for m in re.finditer(r'\b(' + prefix + r'\w+)\s*(?:=\s*(\w+))?\s*,', text):
        if m.group(2):
            n = int(m.group(2), 0) if re.match(r'^(0x[0-9a-fA-F]+|\d+)$', m.group(2)) else out[m.group(2)]
        out[m.group(1)] = n
        n += 1
    return out


def kt_string(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"').replace('$', '\\$') + '"'


def generate(src):
    # Strings are pooled across files (a move's name can be a species category's label): every data .s file's labels.
    names = {}
    for root, _, files in os.walk(os.path.join(src, 'data')):
        for f in files:
            if f.endswith('.s'):
                names.update(labels(os.path.join(root, f)))
    monsters = json.loads(read(os.path.join(src, 'data/monster/monster_data.json')))
    moves = json.loads(read(os.path.join(src, 'data/move/move_data.json')))
    items = json.loads(read(os.path.join(src, 'data/item/item_data.json')))

    dungeon_ids = enum_values(read(os.path.join(src, 'include/constants/dungeon.h')), 'DUNGEON_')
    strings = read(os.path.join(src, 'src/strings.c'))
    table = strings[strings.index('gDungeonNames[NUM_DUNGEONS]'):]
    table = table[:table.index('};')]
    dungeons = {}
    for m in re.finditer(r'\[(DUNGEON_\w+)\]\s*=\s*\{\s*_\("((?:[^"\\]|\\.)*)"\)', table):
        dungeons[dungeon_ids[m.group(1)]] = m.group(2)
    assert dungeons.get(0) == 'Tiny Woods', dungeons.get(0)
    # Dungeons whose stairs go up (floors read 1F, 2F, ... in the game; the rest B1F, B2F): gDungeons' stairDirectionUp.
    goes_up = sorted(dungeon_ids[d['name']] for d in json.loads(read(os.path.join(src, 'data/dungeon/dungeon_data.json')))
                     if d.get('stairDirectionUp'))
    assert dungeon_ids['DUNGEON_MT_STEEL'] in goes_up and 0 not in goes_up, goes_up

    assert len(monsters) == 424 and monsters[66]['dexInternal'][0] == 66, 'monster_data.json is not the one this expects'
    species, types, dex = {}, {}, {}
    for i, m in enumerate(monsters):
        if i == 0:
            continue
        species[i] = names[m['name']]
        t = [gen3_type(x) for x in m['types']]
        t1 = t[0] if t[0] is not None else TYPE_NONE_GEN3
        t2 = t[1] if len(t) > 1 and t[1] is not None else t1
        types[i] = (t1, t2)
        dex[i] = m['dexInternal'][0]
    assert species[66] == 'Machop' and species[4] == 'Charmander' and types[66] == (1, 1), 'species check'

    move_rows = {}
    for i, m in enumerate(moves):
        if i == 0:
            continue
        t = gen3_type(m['type'])
        move_rows[i] = (names[m['name']], TYPE_NONE_GEN3 if t is None else t, m['basePower'], m['basePP'])
    assert move_rows[0x5c][0] == 'Low Kick', move_rows[0x5c]

    item_rows = {}
    for i, it in enumerate(items):
        if i == 0:
            continue
        # {ORB} / {TM} are the item's icon glyph in the game's font: the companion draws its own icons.
        item_rows[i] = re.sub(r'\{(ORB|TM)\}', '', names[it['name']]).replace('{POKE}', 'Poké')

    lines = [
        '// Generated by scripts/gen_pmd_tables.py from pret/pmd-red @ ' + PMD_RED_COMMIT[:12] + ' - do not edit.',
        '// Pokemon Mystery Dungeon: Red Rescue Team (US). Species, moves and items by the game\'s own ids; types as Gen 3\'s.',
        'package com.pokedaisy.app.companion.data',
        '',
        'val speciesNamesPmdRed: Map<Int, String> = mapOf(',
    ]
    lines += [f'    {k} to {kt_string(v)},' for k, v in species.items()]
    lines += [')', '', 'val speciesTypeDataPmdRed: Map<Int, SpeciesTypes> = mapOf(']
    lines += [f'    {k} to SpeciesTypes({a}, {b}),' for k, (a, b) in types.items()]
    lines += [')', '', '/** The National Dex number of each of the game\'s species (its forms share their species\'). */',
              'val nationalDexPmdRed: Map<Int, Int> = mapOf(']
    lines += [f'    {k} to {v},' for k, v in dex.items()]
    lines += [')', '', 'val moveDataPmdRed: Map<Int, MoveInfo> = mapOf(']
    lines += [f'    {k} to MoveInfo({kt_string(n)}, {t}, {p}),' for k, (n, t, p, _) in move_rows.items()]
    lines += [')', '', '/** Each move\'s full PP (its basePP: what a team member has on entering a dungeon). */',
              'val movePpPmdRed: Map<Int, Int> = mapOf(']
    lines += [f'    {k} to {pp},' for k, (_, _, _, pp) in move_rows.items()]
    lines += [')', '', 'val itemNamesPmdRed: Map<Int, String> = mapOf(']
    lines += [f'    {k} to {kt_string(v)},' for k, v in item_rows.items()]
    lines += [')', '', 'val dungeonNamesPmdRed: Map<Int, String> = mapOf(']
    lines += [f'    {k} to {kt_string(v)},' for k, v in sorted(dungeons.items())]
    lines += [')', '', '/** Dungeons going up: their floors read 1F, 2F, ... (gDungeons\' stairDirectionUp). */',
              'val dungeonGoesUpPmdRed: Set<Int> = setOf(' + ', '.join(map(str, goes_up)) + ')', '']
    return '\n'.join(lines)


SKY_SHA1 = '5fa96ca8d8dd6405d6cd2bad73ed68bc73a9d152'
SKY_DIR = os.path.join(ROOT, 'shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data')
# One file a table: a JVM class initializer holds at most 64 KB of code, and all of them in one file went past it.
SKY_FILES = ['Species', 'Types', 'Dex', 'Moves', 'Items']
# MESSAGE/text_e.str's blocks in the US cart.
SKY_SPECIES, SKY_MOVES, SKY_ITEMS, SKY_DUNGEONS = 8734, 8173, 6773, 16564
SKY_ITEM_COUNT, SKY_DUNGEON_COUNT = 1400, 180


def nds_files(rom):
    """The cart's file system (FNT walked, FAT for the bytes): path -> bytes."""
    u16 = lambda o: struct.unpack_from('<H', rom, o)[0]
    u32 = lambda o: struct.unpack_from('<I', rom, o)[0]
    fnt, fat = u32(0x40), u32(0x48)
    out = {}

    def walk(dir_id, path):
        o = fnt + (dir_id & 0xFFF) * 8
        p, fid = fnt + u32(o), u16(o + 4)
        while True:
            n = rom[p]; p += 1
            if n == 0:
                return
            name = rom[p:p + (n & 0x7F)].decode('latin-1'); p += n & 0x7F
            if n & 0x80:
                walk(u16(p), path + name + '/'); p += 2
            else:
                out[path + name] = rom[u32(fat + 8 * fid):u32(fat + 8 * fid + 4)]; fid += 1
    walk(0xF000, '')
    return out


def sky_name(s):
    """A name as the game prints it: its formatting tags dropped; None for an unused entry."""
    s = re.sub(r'\[[^\]]*\]', '', s).strip()
    # "~27" is a byte written as hex (the US text's apostrophes: Farfetch~27d).
    s = re.sub(r'~([0-9A-Fa-f]{2})', lambda m: chr(int(m.group(1), 16)), s)
    return None if not s or set(s) <= set('?$') else s


def generate_sky(rom):
    import hashlib
    if hashlib.sha1(rom).hexdigest() != SKY_SHA1:
        sys.exit('not the US Explorers of Sky cart (SHA-1 ' + SKY_SHA1 + ')')
    return explorers_files(explorers_tables(rom, sky=True), 'PmdSky', 'Explorers of Sky (US)')


TD_SHA1S = {
    '19763f0065a6b32f7b5c2a936404a65eafb0238a': 'Time (USA)', 'ee69bb80ff278851fb5074a118039bd4a86f01e0': 'Darkness (USA)',
    'b1917415190c8d5d9b65b17b75d350ac661959a2': 'Time (Europe)', 'b91a9716f08e2780ab4392331de2349aaec3d42a': 'Darkness (Europe)',
}


def generate_td(roms):
    """Explorers of Time / Darkness: one set of tables from the first cart, every other cart checked to give the same."""
    import hashlib
    tables = None
    for path in roms:
        rom = open(path, 'rb').read()
        name = TD_SHA1S.get(hashlib.sha1(rom).hexdigest())
        if name is None:
            sys.exit(f'{path}: not a known Explorers of Time / Darkness cart')
        t = explorers_tables(rom, sky=False)
        if tables is None:
            tables = t
        elif t != tables:
            diff = [k for k in t if t[k] != tables[k]]
            # The European carts renamed a dungeon or two (Crystal Lake is Shining Lake there): kept as an override.
            if diff == ['dungeons'] and 'Europe' in name:
                europe = {k: v for k, v in t['dungeons'].items() if tables['dungeons'].get(k) != v}
                if tables.get('dungeons_europe', europe) != europe:
                    sys.exit(f'{name}: its dungeon names differ from the other European cart\'s')
                tables['dungeons_europe'] = europe
            else:
                sys.exit(f'{name}: its tables differ from the first cart\'s ({", ".join(diff)})')
        print(f'{name}: checked', file=sys.stderr)
    return explorers_files(tables, 'PmdTd', 'Explorers of Time / Darkness (US and Europe, English text)')


def explorers_tables(rom, sky):
    """The tables of an Explorers game's cart: its string blocks found by their first entries, its data files read."""
    fs = nds_files(rom)
    t = fs['MESSAGE/text_e.str']
    n = struct.unpack_from('<I', t, 0)[0] // 4
    offs = [struct.unpack_from('<I', t, 4 * i)[0] for i in range(n)] + [len(t)]
    strs = [t[offs[i]:offs[i + 1]].split(b'\0')[0].decode('latin-1') for i in range(n)]
    if sky:
        species_at, moves_at, items_at, dungeons_at = SKY_SPECIES, SKY_MOVES, SKY_ITEMS, SKY_DUNGEONS
    else:
        # Time / Darkness keep Sky's blocks in Sky's order, earlier (US: 6488, 5927, 4927, 12746; Europe one later).
        species_at, moves_at = strs.index('Bulbasaur') - 1, strs.index('Iron Tail') - 1
        items_at, dungeons_at = strs.index('Stick') - 1, strs.index('Test Dungeon')
    assert strs[species_at + 1] == 'Bulbasaur' and strs[moves_at + 1] == 'Iron Tail', 'string blocks moved'
    assert strs[items_at + 1] == 'Stick' and strs[dungeons_at + 1] == 'Beach Cave', 'string blocks moved'
    item_count = moves_at - items_at

    md = fs['BALANCE/monster.md']
    count = struct.unpack_from('<I', md, 4)[0]
    entry = (len(md) - 8) // count   # Sky's are 68 bytes, Time / Darkness's 76 (the same fields up front)
    types_by_id = {i + 1: GEN3_TYPES[k] for i, k in enumerate(['NORMAL', 'FIRE', 'WATER', 'GRASS', 'ELECTRIC', 'ICE',
        'FIGHTING', 'POISON', 'GROUND', 'FLYING', 'PSYCHIC', 'BUG', 'ROCK', 'GHOST', 'DRAGON', 'DARK', 'STEEL'])}
    species, types, dex = {}, {}, {}
    for i in range(1, count):
        name = sky_name(strs[species_at + i % 600])
        if name is None:
            continue
        o = 8 + entry * i
        t1 = types_by_id.get(md[o + 0x14], TYPE_NONE_GEN3)
        t2 = types_by_id.get(md[o + 0x15], t1)
        species[i], types[i], dex[i] = name, (t1, t2), struct.unpack_from('<H', md, o + 4)[0]
    assert species[1] == 'Bulbasaur' and dex[438] == 403, 'species check'

    w = fs['BALANCE/waza_p.bin']
    assert w[:4] == b'SIR0'
    table, learnsets = struct.unpack_from('<II', w, struct.unpack_from('<I', w, 4)[0])
    moves = {}
    for i in range(1, (learnsets - table) // 26):
        name = sky_name(strs[moves_at + i])
        if name is None:
            continue
        o = table + 26 * i
        moves[i] = (name, types_by_id.get(w[o + 2], TYPE_NONE_GEN3), struct.unpack_from('<H', w, o)[0], w[o + 8])
    items = {i: sky_name(strs[items_at + i]) for i in range(1, item_count)}
    items = {k: v for k, v in items.items() if v}
    dungeons = {i: sky_name(strs[dungeons_at + i]) for i in range(SKY_DUNGEON_COUNT)}
    dungeons = {k: v for k, v in dungeons.items() if v}
    return {'species': species, 'types': types, 'dex': dex, 'moves': moves, 'items': items, 'dungeons': dungeons,
            'up': dungeons_going_up(rom, sky)}


# Sky's DUNGEON_RESTRICTIONS (pmdsky-debug, arm9.yml, US): 12 bytes a dungeon, bit 0 of its flags = the dungeon goes up.
SKY_RESTRICTIONS, SKY_RESTRICTIONS_LEN = 0x020A0C64, 0xC00


def dungeons_going_up(rom, sky):
    """The dungeons whose floors read 1F, 2F, ...: Sky's restrictions table through its arm9 (stored uncompressed), Time /
    Darkness' own table found by its shape - 18-byte rows, the first byte the up flag, a u16 turn limit at +14 - matching
    Sky's flags for every dungeon they share (checked when this was written)."""
    if sky:
        arm9_rom, arm9_ram = struct.unpack_from('<I', rom, 0x20)[0], struct.unpack_from('<I', rom, 0x28)[0]
        at = arm9_rom + SKY_RESTRICTIONS - arm9_ram
        rows = [rom[at + 12 * i:at + 12 * i + 12] for i in range(SKY_RESTRICTIONS_LEN // 12)]
        assert all(r[8:10] != b'\0\0' for r in rows[:100]), 'not the restrictions table'
        return [i for i, r in enumerate(rows) if r[0] & 1]
    def row(x):
        r = rom[x:x + 18]
        return len(r) == 18 and r[0] in (0, 1) and r[1] in (0, 1) and r[7] == 0 and r[16] == r[17] == 0 and (r[14] or r[15])
    best = (0, 0)
    x = 0
    pat = b'\xe8\x03\x00\x00'                  # 1000 turns, the usual limit: a row's +14
    while True:
        x = rom.find(pat, x + 1)
        if x < 0:
            break
        start = x - 14
        if not row(start) or row(start - 18):
            continue
        n = 0
        while row(start + 18 * n):
            n += 1
        best = max(best, (n, start))
    n, start = best
    assert n == 100, f'Time / Darkness restrictions table: {n} rows'
    return [i for i in range(n) if rom[start + 18 * i] & 1]


def explorers_files(t, prefix, game):
    species, types, dex, moves, items, dungeons = t['species'], t['types'], t['dex'], t['moves'], t['items'], t['dungeons']
    mode = 'sky' if prefix == 'PmdSky' else 'td'
    head = [
        f'// Generated by scripts/gen_pmd_tables.py {mode} from the player\'s {game} cart - do not edit.',
        '// Species, moves and items by the game\'s own ids (600 on: the female forms); types as Gen 3\'s.',
        'package com.pokedaisy.app.companion.data',
        '',
    ]
    def table(name, kind, rows):
        return [f'val {name}: Map<Int, {kind}> = mapOf('] + rows + [')', '']
    files = {
        'Species': table(f'speciesNames{prefix}', 'String', [f'    {k} to {kt_string(v)},' for k, v in species.items()]),
        'Types': table(f'speciesTypeData{prefix}', 'SpeciesTypes', [f'    {k} to SpeciesTypes({a}, {b}),' for k, (a, b) in types.items()]),
        'Dex': table(f'nationalDex{prefix}', 'Int', [f'    {k} to {v},' for k, v in dex.items()]),
        'Moves': table(f'moveData{prefix}', 'MoveInfo', [f'    {k} to MoveInfo({kt_string(n)}, {t}, {p}),' for k, (n, t, p, _) in moves.items()]) +
            table(f'movePp{prefix}', 'Int', [f'    {k} to {pp},' for k, (_, _, _, pp) in moves.items()]),
        'Items': table(f'itemNames{prefix}', 'String', [f'    {k} to {kt_string(v)},' for k, v in items.items()]) +
            table(f'dungeonNames{prefix}', 'String', [f'    {k} to {kt_string(v)},' for k, v in dungeons.items()]) +
            ['/** Dungeons going up: their floors read 1F, 2F, ... (the cart\'s dungeon restrictions table). */',
             f'val dungeonGoesUp{prefix}: Set<Int> = setOf(' + ', '.join(map(str, t['up'])) + ')', ''],
    }
    if 'dungeons_europe' in t:
        files['Items'] += ['/** The European carts\' own dungeon names, where they differ (over [dungeonNames' + prefix + ']). */'] + \
            table(f'dungeonNames{prefix}Europe', 'String', [f'    {k} to {kt_string(v)},' for k, v in t['dungeons_europe'].items()])
    return {os.path.join(SKY_DIR, f'{prefix}{k}Gen.kt'): '\n'.join(head + v) for k, v in files.items()}


def main():
    if len(sys.argv) > 2 and sys.argv[1] in ('sky', 'td'):
        roms = [a for a in sys.argv[2:] if a != '--check']
        out = generate_sky(open(roms[0], 'rb').read()) if sys.argv[1] == 'sky' else generate_td(roms)
        if '--check' in sys.argv:
            stale = [p for p, text in out.items() if not os.path.isfile(p) or read(p) != text]
            if stale:
                sys.exit('stale: ' + ', '.join(os.path.basename(p) for p in stale) + f': rerun scripts/gen_pmd_tables.py {sys.argv[1]} <roms>')
            print('up to date')
            return
        for path, text in out.items():
            with open(path, 'w', encoding='utf-8') as f:
                f.write(text)
            print(f'wrote {path}: {text.count(chr(10))} lines')
        return
    args = [a for a in sys.argv[1:] if a != '--check']
    check = '--check' in sys.argv[1:]
    src = args[0] if args else os.path.join(os.environ.get('DECOMPS', ''), 'pmd-red')
    if not os.path.isfile(os.path.join(src, 'red.sha1')):
        sys.exit(f'no pmd-red checkout at {src} (set DECOMPS or pass the path)')
    head = subprocess.run(['git', '-C', src, 'rev-parse', 'HEAD'], capture_output=True, text=True).stdout.strip()
    if head and head != PMD_RED_COMMIT:
        print(f'warning: pmd-red is at {head[:12]}, the tables were checked at {PMD_RED_COMMIT[:12]}', file=sys.stderr)
    text = generate(src)
    if check:
        if not os.path.isfile(OUT) or read(OUT) != text:
            sys.exit(f'{OUT} is stale: rerun scripts/gen_pmd_tables.py')
        print('PmdRedTablesGen.kt is up to date')
        return
    with open(OUT, 'w', encoding='utf-8') as f:
        f.write(text)
    print(f'wrote {OUT}: {text.count(chr(10))} lines')


if __name__ == '__main__':
    main()
