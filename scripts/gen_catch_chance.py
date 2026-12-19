#!/usr/bin/env python3
"""Gen 3's ball throw, for battle INFO's CATCH line -> CatchRulesGen.kt.

Two parts, both facts only:

  - The rules, read from the pinned pokefirered's Cmd_handleballthrow (src/battle_script_commands.c) and its
    constants: the balls' item ids, sBallCatchBonuses, each special ball's numbers (Net, Dive, Nest, Repeat, Timer,
    Luxury / Premier), the Safari Ball's catch rate from safariCatchFactor, the status bonuses, the caught line and the
    shake check's constants. Each is found by the statement that uses it and checked, so a pin that changed the
    function fails here rather than generating another game's numbers.
  - The engines: retail's function as each family's agbcc build has it (FireRed / LeafGreen, Emerald, Ruby /
    Sapphire), as a CRC32 of its halfwords with literal pools and bl targets left out (CatchChance.shape, the same walk
    as `shape` below), and the battle types it refuses a ball in, read from that code. Every language and revision of
    a family has the same shape (the ROM sweep below checks it); a hack that edited the function (Ash Gray, Gaia,
    Odyssey) doesn't, and CatchChance shows nothing there.

    DECOMPS=<dir holding pokefirered/> python3 scripts/gen_catch_chance.py [<gba ROM dir>]
    python3 scripts/gen_catch_chance.py --sweep [<gba ROM dir>]     # every ROM in the dir: found or not, and why

The ROM dir holds the No-Intro retail ROMs (default ~/Downloads/Game ROMs & Emulation/gba). Rerun if the pin or the
walk changes; CatchChanceTest checks the result against the ROMs it finds.
"""
import glob
import os
import re
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/CatchRulesGen.kt"
ROM_DIR = os.path.expanduser("~/Downloads/Game ROMs & Emulation/gba")

ENGINES = [
    # id, the English retail ROM it's taken from
    ("FIRERED", "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba"),
    ("EMERALD", "Pokemon - Emerald Version (USA, Europe).gba"),
    ("RUBY_SAPPHIRE", "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba"),
]
SCRIPT_CMD_HANDLEBALLTHROW = 0xEF


# --- the rules, from the decomp ---------------------------------------------------------------------------------

def defines(text):
    out = {}
    for m in re.finditer(r"^#define\s+(\w+)\s+(.+?)\s*(?://.*)?$", text, re.M):
        out[m.group(1)] = m.group(2)
    return out


def value(defs, name):
    expr = defs[name]
    expr = re.sub(r"\b([A-Z_][A-Z0-9_]*)\b", lambda m: str(value(defs, m.group(1))), expr)
    return int(eval(expr, {"__builtins__": {}}))


def one(pattern, text, what):
    found = re.findall(pattern, text, re.S)
    assert len(found) == 1, f"{what}: {len(found)} matches of {pattern!r}"
    return found[0]


def rules(root):
    src = open(os.path.join(root, "src/battle_script_commands.c")).read()
    items = defines(open(os.path.join(root, "include/constants/items.h")).read())
    battle = defines(open(os.path.join(root, "include/constants/battle.h")).read())
    pokemon = defines(open(os.path.join(root, "include/constants/pokemon.h")).read())
    maps = defines(open(os.path.join(root, "include/constants/map_types.h")).read())
    species = open(os.path.join(root, "include/pokemon.h")).read()
    battle_h = open(os.path.join(root, "include/battle.h")).read()
    controllers = open(os.path.join(root, "include/battle_controllers.h")).read()

    fn = one(r"static void Cmd_handleballthrow\(void\)\n\{(.*?)\n\}\n", src, "Cmd_handleballthrow")
    balls = {n: value(items, f"ITEM_{n}_BALL") for n in
             ("MASTER", "ULTRA", "GREAT", "POKE", "SAFARI", "NET", "DIVE", "NEST", "REPEAT", "TIMER", "LUXURY", "PREMIER")}
    assert list(balls.values()) == list(range(1, 13)), balls

    table = one(r"sBallCatchBonuses\[\] =\s*\{(.*?)\};", src, "sBallCatchBonuses")
    bonus = {m.group(1): int(m.group(2)) for m in re.finditer(r"\[ITEM_(\w+)_BALL - ITEM_ULTRA_BALL\]\s*=\s*(\d+)", table)}
    assert list(bonus) == ["ULTRA", "GREAT", "POKE", "SAFARI"], bonus

    def case(name):
        return one(r"case ITEM_%s_BALL:(.*?)break;" % name, fn, name)

    net = case("NET")
    assert "IS_BATTLER_OF_TYPE(gBattlerTarget, TYPE_WATER) || IS_BATTLER_OF_TYPE(gBattlerTarget, TYPE_BUG)" in net
    net_mult, net_else = map(int, re.findall(r"ballMultiplier = (\d+);", net))
    dive = case("DIVE")
    assert "GetCurrentMapType() == MAP_TYPE_UNDERWATER" in dive
    dive_mult, dive_else = map(int, re.findall(r"ballMultiplier = (\d+);", dive))
    nest = case("NEST")
    nest_level = int(one(r"\.level < (\d+)\)", nest, "nest level"))
    assert f"ballMultiplier = {nest_level} - gBattleMons[gBattlerTarget].level;" in nest
    nest_floor = int(one(r"if \(ballMultiplier <= (\d+)\)", nest, "nest floor"))
    nest_min = int(one(r"<= \d+\)\s*ballMultiplier = (\d+);", nest, "nest min"))
    repeat = case("REPEAT")
    assert "GetSetPokedexFlag(SpeciesToNationalPokedexNum(gBattleMons[gBattlerTarget].species), FLAG_GET_CAUGHT)" in repeat
    repeat_mult, repeat_else = map(int, re.findall(r"ballMultiplier = (\d+);", repeat))
    timer = case("TIMER")
    timer_base = int(one(r"ballMultiplier = gBattleResults\.battleTurnCounter \+ (\d+);", timer, "timer base"))
    timer_max = int(one(r"if \(ballMultiplier > (\d+)\)", timer, "timer cap"))
    assert f"ballMultiplier = {timer_max};" in timer
    plain = int(one(r"case ITEM_LUXURY_BALL:\s*case ITEM_PREMIER_BALL:\s*ballMultiplier = (\d+);", fn, "luxury / premier"))
    assert net_else == dive_else == nest_min == repeat_else == plain == 10, (net_else, dive_else, repeat_else, plain)
    assert nest_floor == nest_min - 1

    safari_num, safari_den = map(int, one(r"catchRate = gBattleStruct->safariCatchFactor \* (\d+) / (\d+);", fn, "safari"))
    assert "catchRate = gSpeciesInfo[gBattleMons[gBattlerTarget].species].catchRate;" in fn
    assert "u8 catchRate;" in fn and "u8 ballMultiplier = 0;" in src
    assert ("odds = (catchRate * ballMultiplier / 10)\n            * (gBattleMons[gBattlerTarget].maxHP * 3 - "
            "gBattleMons[gBattlerTarget].hp * 2)\n            / (3 * gBattleMons[gBattlerTarget].maxHP);") in fn
    double = one(r"status1 & \((STATUS1_\w+ \| STATUS1_\w+)\)\)\s*odds \*= 2;", fn, "x2 status")
    more, num, den = one(r"status1 & \(([^)]*)\)\)\s*odds = \(odds \* (\d+)\) / (\d+);", fn, "x1.5 status")
    mask = lambda names: sum(value(battle, n.strip()) for n in names.split("|"))
    caught_above = int(one(r"if \(odds > (\d+)\) // mon caught", fn, "caught"))
    a, b = map(int, one(r"odds = Sqrt\(Sqrt\((\d+) / odds\)\);\s*odds = (\d+) / odds;", fn, "shake odds"))
    assert "shakes < BALL_3_SHAKES_SUCCESS && Random() < odds" in fn
    shakes = one(r"enum\s*\{\s*BALL_NO_SHAKES,(.*?)\}", controllers, "ball shakes").split(",")
    shakes = [s.strip() for s in shakes if s.strip()].index("BALL_3_SHAKES_SUCCESS") + 1
    assert "u8 catchRate;" in species and "/* 0x08 */ u8 catchRate;" in species
    assert "/* 0x0A */ u16 evYield_HP:2;" in species
    stride = 0x1C
    assert re.search(r"u8 battleTurnCounter;\s*// 0x13", battle_h)
    return dict(
        balls=balls, bonus=bonus, net=(net_mult, value(pokemon, "TYPE_WATER"), value(pokemon, "TYPE_BUG")),
        dive=(dive_mult, value(maps, "MAP_TYPE_UNDERWATER")), nest=(nest_level, nest_min), repeat=repeat_mult,
        timer=(timer_base, timer_max), plain=plain, safari=(safari_num, safari_den),
        status_double=mask(double), status_more=(mask(more), int(num), int(den)), caught_above=caught_above,
        shake=(a, b), shakes=shakes, safari_type=value(battle, "BATTLE_TYPE_SAFARI"), stride=stride,
    )


# --- the engines, from the ROMs ---------------------------------------------------------------------------------

def h(d, o): return struct.unpack_from("<H", d, o)[0]
def w(d, o): return struct.unpack_from("<I", d, o)[0]


def lit(d, o):
    i = h(d, o)
    if i & 0xF800 != 0x4800: return None
    a = ((o + 4) & ~3) + ((i & 0xFF) << 2)
    return w(d, a) if a + 4 <= len(d) else None


def start_of(d, anchor):
    """Cmd_handleballthrow's start, from a pool word pointing at sBallCatchBonuses (CatchChance.find)."""
    table = w(d, anchor)
    for o in range(anchor - 2, max(0, anchor - 0x400), -2):
        # ldr r1, =sBallCatchBonuses; ldrh r0, [r2]; subs r0, #2; adds r0, r0, r1; ldrb r4, [r0]
        if lit(d, o) == table and (h(d, o) >> 8) & 7 == 1 and \
                [h(d, o + k) for k in (2, 4, 6, 8)] == [0x8810, 0x3802, 0x1840, 0x7804]:
            for s in range(o, max(0, o - 0x300), -2):
                if h(d, s) in (0xB570, 0xB5F0) and h(d, s + 2) == 0x2400:
                    return s
    return None


def shape(d, start):
    """The function's halfwords to its last `pop {r0}; bx r0` after the shake check's 0xFFFF0, its literal pools and
    jump table skipped (the table's entries added at the end, from the start), bl targets left out."""
    pool, o, end, seen, table = set(), start, None, False, None
    while o < start + 0x600:
        if o in pool: o += 2; continue
        x = h(d, o)
        if x & 0xF800 == 0x4800:
            a = ((o + 4) & ~3) + ((x & 0xFF) << 2); pool.update((a, a + 2))
            if w(d, a) == 0x000FFFF0: seen = True
        if x & 0xF800 == 0xF000: o += 4; continue
        if x == 0x4687 and table is None:  # mov pc, r0: the switch's table, loaded by an ldr just before
            for p in range(o - 2, o - 12, -2):
                v = lit(d, p)
                if v is not None and 0x08000000 + o < v < 0x0A000000:
                    table = v - 0x08000000; break
            if table is not None:
                for k in range(7): pool.update((table + 4 * k, table + 4 * k + 2))
        if seen and x == 0x4700 and h(d, o - 2) == 0xBC01: end = o + 2; break
        o += 2
    if end is None: return None
    out, o = [], start
    while o < end:
        if o in pool: o += 2; continue
        x = h(d, o)
        if x & 0xF800 == 0xF000: out += [0xF000, 0xF800]; o += 4; continue
        out.append(x); o += 2
    if table is not None:
        out += [(w(d, table + 4 * k) - (0x08000000 + start)) & 0xFFFFFFFF for k in range(7)]
    return end - start, zlib.crc32(struct.pack("<%dI" % len(out), *out)) & 0xFFFFFFFF


def refused(d, start):
    """The battle types tested before the Safari Ball check: movs r0, #imm [; lsls r0, r0, #s]; ands."""
    masks, o = [], start
    while h(d, o) != 0x2805:  # cmp r0, #ITEM_SAFARI_BALL
        x = h(d, o)
        if x & 0xFF00 == 0x2000:
            v, q = x & 0xFF, o + 2
            if h(d, q) & 0xF83F == 0 and h(d, q) != 0: v <<= (h(d, q) >> 6) & 0x1F; q += 2
            if h(d, q) & 0xFFC0 == 0x4000: masks.append(v)
        o += 2
    return masks


def engine_of(d, bonus):
    """(start, shape) for a ROM, or None: the anchor, the start and a live battle script table entry."""
    pat = bytes(bonus)
    i = d.find(pat)
    while i >= 0:
        ptr = struct.pack("<I", 0x08000000 + i)
        j = d.find(ptr)
        while j >= 0:
            if j % 4 == 0:
                s = start_of(d, j)
                if s is not None:
                    return s, shape(d, s), live(d, s)
            j = d.find(ptr, j + 1)
        i = d.find(pat, i + 1)
    return None


def live(d, start):
    """Whether a battle script command table the game's code loads has the function at handleballthrow's index."""
    p = struct.pack("<I", 0x08000000 + start + 1)
    j = d.find(p)
    while j >= 0:
        if j % 4 == 0 and j >= SCRIPT_CMD_HANDLEBALLTHROW * 4:
            t = struct.pack("<I", 0x08000000 + j - SCRIPT_CMD_HANDLEBALLTHROW * 4)
            k = d.find(t)
            while k >= 0:
                if k % 4 == 0: return True
                k = d.find(t, k + 1)
        j = d.find(p, j + 1)
    return False


def engines(rom_dir, bonus):
    out = []
    for eid, name in ENGINES:
        d = open(os.path.join(rom_dir, name), "rb").read()
        found = engine_of(d, bonus)
        assert found and found[1] and found[2], (eid, found)
        start, (length, crc), _ = found
        out.append((eid, length, crc, refused(d, start)))
    return out


def sweep(rom_dir, bonus, known):
    for f in sorted(glob.glob(os.path.join(rom_dir, "*.gba"))):
        d = open(f, "rb").read()
        found = engine_of(d, bonus)
        if not found:
            verdict = "no retail function"
        else:
            s, sh, alive = found
            eng = next((e for e in known if sh and (e[1], e[2]) == sh), None)
            verdict = (eng[0] if eng else f"edited ({sh})") + ("" if alive else ", its script table unused")
        print(f"{os.path.basename(f)[:64]:64} {verdict}")


def kotlin(r, eng):
    b = r["balls"]
    lines = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// GENERATED by scripts/gen_catch_chance.py from the pinned pokefirered's Cmd_handleballthrow and the retail",
        "// ROMs' builds of it - do not hand-edit; rerun the script instead.",
        "",
        "/** Gen 3's ball throw (battle_script_commands.c's Cmd_handleballthrow): its item ids and numbers. */",
        "internal object CatchRules {",
    ]
    for n, v in b.items():
        lines.append(f"    const val {n}_BALL = {v}")
    bo = r["bonus"]
    lines += [
        "    /** sBallCatchBonuses: the Ultra, Great, Poké and Safari Balls' multipliers, in tenths. */",
        f"    val BONUSES = intArrayOf({bo['ULTRA']}, {bo['GREAT']}, {bo['POKE']}, {bo['SAFARI']})",
        "    /** Every other ball's multiplier, in tenths (Luxury, Premier, and the special balls when their rule doesn't hold). */",
        f"    const val PLAIN = {r['plain']}",
        "    /** Net Ball: this multiplier on a Water or Bug type (the battler's two types). */",
        f"    const val NET = {r['net'][0]}",
        f"    const val NET_TYPE_A = {r['net'][1]}",
        f"    const val NET_TYPE_B = {r['net'][2]}",
        "    /** Dive Ball: this multiplier on a map of this type (GetCurrentMapType). */",
        f"    const val DIVE = {r['dive'][0]}",
        f"    const val DIVE_MAP_TYPE = {r['dive'][1]}",
        "    /** Nest Ball: NEST_LEVEL - level below NEST_LEVEL, never under NEST_MIN. */",
        f"    const val NEST_LEVEL = {r['nest'][0]}",
        f"    const val NEST_MIN = {r['nest'][1]}",
        "    /** Repeat Ball: this multiplier on a species the Pokédex has caught. */",
        f"    const val REPEAT = {r['repeat']}",
        "    /** Timer Ball: gBattleResults.battleTurnCounter + TIMER_BASE (a u8), at most TIMER_MAX. */",
        f"    const val TIMER_BASE = {r['timer'][0]}",
        f"    const val TIMER_MAX = {r['timer'][1]}",
        "    /** The Safari Ball's catch rate: gBattleStruct->safariCatchFactor * SAFARI_NUM / SAFARI_DEN (a u8). */",
        f"    const val SAFARI_NUM = {r['safari'][0]}",
        f"    const val SAFARI_DEN = {r['safari'][1]}",
        f"    const val BATTLE_TYPE_SAFARI = 0x{r['safari_type']:X}",
        "    /** status1 bits that double the odds (sleep, freeze), and those that multiply them by MORE_NUM / MORE_DEN. */",
        f"    const val STATUS_DOUBLE = 0x{r['status_double']:X}",
        f"    const val STATUS_MORE = 0x{r['status_more'][0]:X}",
        f"    const val MORE_NUM = {r['status_more'][1]}",
        f"    const val MORE_DEN = {r['status_more'][2]}",
        "    /** Odds over this catch at once; else SHAKES checks of Random() < SHAKE_B / Sqrt(Sqrt(SHAKE_A / odds)). */",
        f"    const val CAUGHT_ABOVE = {r['caught_above']}",
        f"    const val SHAKE_A = {r['shake'][0]}",
        f"    const val SHAKE_B = {r['shake'][1]}",
        f"    const val SHAKES = {r['shakes']}",
        "    /** struct SpeciesInfo (gBaseStats): its size, catchRate's and the EV yield's place. */",
        f"    const val BASE_STATS_SIZE = 0x{r['stride']:X}",
        "    const val CATCH_RATE_OFF = 0x08",
        "    const val EV_YIELD_OFF = 0x0A",
        "    /** struct BattleResults' battleTurnCounter. */",
        "    const val TURN_COUNTER_OFF = 0x13",
        "}",
        "",
        "/** Retail's Cmd_handleballthrow per family: [CatchChance.shape]'s length and CRC32, and the battle types its code",
        " * refuses a ball in (a trainer's, a tutorial's, FireRed's ghost). */",
        "internal val CATCH_ENGINES = listOf(",
    ]
    for eid, length, crc, masks in eng:
        lines.append(f"    CatchEngine(\"{eid}\", {length}, 0x{crc:08X}L, "
                     f"refused = {' or '.join('0x%X' % m for m in masks)}),")
    lines += [")", ""]
    return "\n".join(lines)


def main():
    args = sys.argv[1:]
    do_sweep = "--sweep" in args
    args = [a for a in args if a != "--sweep"]
    rom_dir = args[0] if args else ROM_DIR
    root = os.environ.get("DECOMPS")
    if not root:
        sys.exit("DECOMPS isn't set: point it at the directory holding pokefirered/")
    r = rules(os.path.join(root, "pokefirered"))
    bonus = [r["bonus"][k] for k in ("ULTRA", "GREAT", "POKE", "SAFARI")]
    eng = engines(rom_dir, bonus)
    if do_sweep:
        sweep(rom_dir, bonus, eng)
        return
    OUT.write_text(kotlin(r, eng))
    print(f"wrote {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
