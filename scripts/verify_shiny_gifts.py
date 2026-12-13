#!/usr/bin/env python3
"""SHINY ODDS on starters and gifts, headlessly - no device.

    scripts/verify_shiny_gifts.py [--only KEY[,KEY]] [--all | --languages]

The same inputs as scripts/verify_shiny.py (build/ports' json, scripts/host_roms.conf's saves, the pokedaisy-capture
image). By default English FireRed rev 0 / rev 1, LeafGreen rev 1, Ruby rev 1 and Emerald; --all: every retail version
verify_shiny.py knows (every language's carts too: their party from build/ports). For each it boots the game's save and:

  given   dumps the RAM on the field, pokes `givemon PIKACHU 5; end` into EWRAM, calls ScriptContext_SetupScript on it
          and dumps it again 30 frames later, with a savestate (the gift in the party, nothing else changed)
  (JVM)   ShinyGiftVerifyTest: ShinyOdds.Roller over the two dumps as on the device -> shiny.txt (the rewritten gift
          over party slot 0, so it leads) and plain.txt (the gift as made, the same way)
  shiny   from the state: shiny.txt, then `setwildbattle PIKACHU 5; dowildbattle; end`, to the action menu -> shot + dump
  plain   the same with plain.txt
  (JVM)   the lead still reads (checksum, not a bad egg), shiny in one battle and not the other, gBattleMons' too

and here: the two battles' frames differ (the game drew the lead in other colours). Writes build/shiny-gifts/report.md.
"""
import os
import shutil
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import verify_shiny as vs  # noqa: E402

OUT = os.path.join(vs.ROOT, "build", "shiny-gifts")
DEFAULT = ["BPRE0", "BPRE1", "BPGE1", "AXVE1", "BPEE0"]
# gPlayerParty and gPlayerPartyCount by engine (the configs' playerParty / playerPartyCount): the last slot is freed before
# the gift, since a full party would send it to the PC.
PARTY = {"BPR": (0x02024284, 0x02024029), "BPG": (0x02024284, 0x02024029), "BPE": (0x020244EC, 0x020244E9),
         "AXV": (0x03004360, 0x03004350), "AXP": (0x03004360, 0x03004350),
         "BPEJ0": (0x02024190, 0x0202418D)}   # Japanese Emerald: its own build (gamedata's emerald_ja)
# givemon SPECIES_PIKACHU, 5, ITEM_NONE, 0, 0, 0; end (ScrCmd_givemon in pokefirered / pokeemerald / pokeruby).
# The language carts' own, from scripts/port_retail.py's build/ports/ports.json (fields playerParty / playerPartyCount).
def port_party():
    import json
    out = {}
    for p in json.load(open(os.path.join(vs.PORTS, "ports.json"), encoding="utf-8")):
        f = p.get("fields", {})
        if "playerParty" in f and "playerPartyCount" in f:
            out[p["key"]] = (f["playerParty"][0], f["playerPartyCount"][0])
    return out


GIVE = [0x79, 0x19, 0x00, 0x05, 0x00, 0x00] + [0] * 9 + [0x02]


def jvm():
    subprocess.run([os.path.join(vs.ROOT, "gradlew"), "-p", vs.ROOT, ":shared:testDebugUnitTest",
                    "--tests", "*ShinyGiftVerifyTest", "--rerun", "-q"], check=True)


def main():
    vs.OUT = OUT   # verify_shiny's docker() runs its script in, and mounts, its OUT
    todo = [r for r in vs.runs() if not r["hack"]]
    if "--only" in sys.argv:
        only = set(sys.argv[sys.argv.index("--only") + 1].split(","))
        todo = [r for r in todo if r["key"] in only]
    elif "--languages" in sys.argv:   # every cart but the English ones
        todo = [r for r in todo if r["code"][3] != "E"]
    elif "--all" not in sys.argv:
        todo = [r for r in todo if r["key"] in DEFAULT]
    shutil.rmtree(OUT, ignore_errors=True)
    os.makedirs(os.path.join(OUT, "roms"))
    with open(os.path.join(OUT, "runs.tsv"), "w", encoding="utf-8") as f:
        for r in todo:
            f.write(f"{r['key']}\t{r['code']}\t{r['rev']}\t{r['path']}\n")

    ports = port_party()
    given = []
    for r in todo:
        key, fn, ram = r["key"], r["fn"], r["ram"]
        d = os.path.join(OUT, key)
        for sub in ("before", "given", "shiny", "plain"):   # mgba_dump's dump writes into an existing folder
            os.makedirs(os.path.join(d, sub))
        shutil.copy(r["path"], os.path.join(OUT, "roms", key + ".gba"))
        shutil.copy(r["save"], os.path.join(d, "game.sav"))
        party, count = ports.get(key) or PARTY.get(key) or PARTY[r["code"][:3]]
        free = vs.pokes(party + 5 * 100, [0] * 100) + [f"poke8 0x{count:X} 0x05"]
        lines = r["boot"].rstrip("\n").split("\n") + free + ["wait 2", f"dump /work/{key}/before"] + vs.pokes(ram, GIVE)
        lines += [f"call 0x{fn:08X} 0x{ram:08X}", "wait 30", f"savestate /work/{key}/given.ss", f"dump /work/{key}/given"]
        open(os.path.join(d, "given.txt"), "w").write("\n".join(lines) + "\n")
        given.append(f"./mgba_dump roms/{key}.gba {key}/game.sav < {key}/given.txt > {key}/given.log 2>&1; echo given {key}")
    vs.docker(given)
    jvm()

    battles = []
    for r in todo:
        key, fn, ram = r["key"], r["fn"], r["ram"]
        d = os.path.join(OUT, key)
        for run in ("shiny", "plain"):
            f = os.path.join(d, run + ".txt")
            extra = [l for l in open(f).read().split("\n") if l] if os.path.exists(f) else []
            lines = [f"loadstate /work/{key}/given.ss"] + extra + vs.pokes(ram, vs.WHOLE) + [f"call 0x{fn:08X} 0x{ram:08X}"]
            lines += ["wait 1300", "hold A 4", "wait 400", f"shot /work/{key}/{run}.ppm", f"dump /work/{key}/{run}"]
            open(os.path.join(d, run + "_battle.txt"), "w").write("\n".join(lines) + "\n")
            battles.append(f"./mgba_dump roms/{key}.gba {key}/game.sav < {key}/{run}_battle.txt > {key}/{run}.log 2>&1; echo {run} {key}")
    vs.docker(battles)
    jvm()
    shutil.rmtree(os.path.join(OUT, "roms"), ignore_errors=True)

    rows_jvm = {}
    for line in open(os.path.join(OUT, "jvm.tsv"), encoding="utf-8"):
        f = line.rstrip("\n").split("\t")
        rows_jvm[f[0]] = f[1:]
    rows, passed = [], 0
    for r in todo:
        key = r["key"]
        j = rows_jvm.get(key, ["?"] * 4)
        d = os.path.join(OUT, key)
        try:
            a, b = vs.ppm(os.path.join(d, "shiny.ppm")), vs.ppm(os.path.join(d, "plain.ppm"))
            diff = sum(1 for i in range(0, min(len(a), len(b)), 3) if a[i:i + 3] != b[i:i + 3])
        except OSError:
            diff = -1
        ok = len(j) >= 4 and j[0] != "none" and j[1] == "rewritten" and j[2] == "shiny/shiny" and j[3] == "plain/plain" and diff > 0
        passed += ok
        rows.append(f"| {key} | {' | '.join(j[:4])} | {diff} | {'yes' if ok else '**NO**'} |")
    report = ["| Version | Gift's slot | Rewrite | Shiny battle (party/battler) | Plain battle | Pixels differ | Pass |",
              "| --- | --- | --- | --- | --- | --- | --- |"] + rows
    open(os.path.join(OUT, "report.md"), "w").write("\n".join(report) + "\n")
    print("\n".join(report))
    print(f"\n{passed} of {len(todo)} passed")
    sys.exit(0 if passed == len(todo) else 1)


if __name__ == "__main__":
    main()
