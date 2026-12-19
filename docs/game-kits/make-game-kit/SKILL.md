---
name: make-game-kit
description: Make a PokéDaisy game kit (.pdkit) for a GBA Pokémon ROM hack the app doesn't support yet: identify the ROM and the game it was made from, draft the kit with scripts/kit_draft.py or by hand from the closest game the app knows, check it with scripts/kit_check.py until the app would take it, and zip it. Use when someone says "make a game kit for <ROM>", "PokeDaisy doesn't support my hack, can I add it?", "write a pdkit", or "fix my game kit".
---

# Make a PokéDaisy game kit

You're helping someone make a game kit: a small file that teaches PokéDaisy where a GBA Pokémon game keeps its party,
bag, map and so on. The full guide is `docs/game-kits/README.md` in the PokéDaisy repository; read it first. Work in a
checkout of that repository (the scripts live in `scripts/`, the app's game data in `gamedata/`). Python 3.11+.

## Rules you never bend

- A kit holds facts (addresses, sizes, hashes, names of the app's own values). Never put a ROM, a save, BIOS, or the
  game's pictures or text in it. Pictures only if the person drew them themselves.
- Never upload, send or share the person's ROM anywhere. Everything runs on their computer.
- Don't guess addresses and present them as found. Say what each one rests on (the draft script's word, a build's map
  file, a memory search), and what the person must check in the game.
- The kit's `id` is the person's own (`theirname.game`); never `official.`.

## Steps

1. **The ROM.** Ask for its path and run `python3 scripts/kit_check.py --hash "<ROM>"`. Read its title, game code and
   revision: `BPRE` FireRed, `BPGE` LeafGreen, `BPEE` Emerald, `AXVE` Ruby, `AXPE` Sapphire (other letters: other
   languages). A DS cart (`.nds`) can have a kit only as another language or build of HeartGold / SoulSilver (`IPK`,
   `IPG`), Platinum (`CPU`), Black / White (`IRB`, `IRA`) or Black 2 / White 2 (`IRE`, `IRD`): follow the guide's "A DS
   cart" (its words from `scripts/port_nds_fns.py`, never guessed), then go to step 6. Anything else: a kit can't help
   yet; say so and stop.
2. **Already supported?** If PokéDaisy already supports it, no kit is needed: check the README's Supported games table,
   and `grep -ri <the sha1> shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/Poller.kt`.
3. **The base game.** Ask which game it was made from, or tell from the code and revision. The person needs that
   original ROM too. Its config key is in `gamedata/gen3/retail/` (`firered_rev0`, `firered_rev1`, `leafgreen_rev0`,
   `emerald`, `ruby_rev1` ...): match the revision.
4. **Draft.** For a hack edited in place (most hacks; ask, or try it and read the result):
   `python3 scripts/kit_draft.py --hack "<ROM>" --retail "<base ROM>" --base <key> --id <id> --title "<title>" --author "<name>" --out <folder>`.
   Explain its report: moved tables, "probably moved" ones to check, ones it couldn't check. If nearly everything is
   "not checked" or "pointers disagree", the hack was rebuilt rather than edited: go to step 5's other ways.
   If the hack is based on another hack PokéDaisy supports (it says "based on Unbound" and the like), start from that
   game instead: `python3 scripts/export_kit.py <its config key> ...` and change what differs.
5. **Fill what's missing.** For a hack with public source: build it, compare its SHA-1 with the release, and read
   addresses from its `.map` / `nm`. Without source: guide the person through mGBA's memory search (their first
   Pokémon's species and level, their money) and give them the numbers to look for. Every field is in
   `gamedata/schema/gen3_config.toml`; the app's own games in `gamedata/gen3/` show real values with their sources.
   QoL features (INSTANT TEXT, EXP SHARE and the rest) need nothing in the kit when the hack kept their code. One the
   game does its own way, or that misbehaves in it, goes in `[features]`' `off`; a feature's moved code gets a place
   from `python3 scripts/kit_check.py --place "<ROM>" <address>` (the guide's "Quality of life features" lists which
   function each one is). Only give a place you found in the code, never a guess.
6. **Check** with `python3 scripts/kit_check.py <folder> --rom "<ROM>"` and fix every line it prints, until it says the
   app would take it. A field that names a value must name one the app has: the error says which; pick the closest from
   the games in `gamedata/gen3/`.
7. **Zip** the folder's files (no folder inside the zip): `cd <folder> && zip -X ../<name>.pdkit kit.toml *.png`.
8. **Try it in the game.** The person opens the `.pdkit` with PokéDaisy (game kits are behind a flag before 1.7.0: the
   guide says how to turn them on), starts the game and looks at PARTY, BAG, MAP, DEX, GUIDE and a battle. Whatever reads
   wrong points at a field: find it, fix it, raise `version`, check and zip again.

## When you're done

Tell the person what the kit covers, what's still the base game's guess, and what they checked in the game. Remind them:
they share the kit themselves (PokéDaisy doesn't host it), questions about it come to them, and they should raise
`version` with every new one.
