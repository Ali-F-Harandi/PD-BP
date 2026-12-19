# Making a game kit

A game kit teaches PokéDaisy a game it doesn't support yet, usually a ROM hack of FireRed, LeafGreen, Emerald, Ruby or
Sapphire. It's a small file (`.pdkit`) with one text file in it, `kit.toml`, that says where the game keeps its party,
bag, map, Pokédex and the rest. Players add it in the app (Settings > LIBRARY > GAME KITS, or by opening the file with
PokéDaisy) and the companion then reads that game.

This guide is for people who make kits. You need a computer with Python 3.11 or newer, a copy of this repository, the
ROM the kit is for, and the ROM the hack was made from.

> Game kits are new in PokéDaisy 1.7.0 and are switched off in release builds until then. To try one now, turn them on
> with a marker file: `adb shell mkdir -p /sdcard/Android/data/com.pokedaisy.app/files/features` and
> `adb shell touch /sdcard/Android/data/com.pokedaisy.app/files/features/game-kits`.

## What a kit can and can't hold

A kit holds **facts about a ROM**: addresses, sizes, which of the app's readers to use, and the ROM's hashes. It never
holds the game itself, its pictures or its text: names, sprites and maps always come from the player's own ROM. The app
refuses a kit that holds anything that looks like a game's data.

A kit can also hold up to 8 small PNG pictures you drew yourself (256 KB and 512 x 512 at most each). Only put in pictures
you made and have the right to share.

Nothing in a kit runs. Where a field names something (a Pokédex layout, a bag layout), it can only name one the app
already has. A field the app doesn't know, a number outside the ranges real games use, or an address outside the GBA's
memory makes the app refuse the kit and say which line.

A kit can be for a game the app already supports too (from 1.7.1): a kit names the exact ROM it's for (its SHA-1 or
CRC32), and for that ROM it wins over the app's own support, so a player who adds it gets the kit's reading. Use it to
fix or add something before an app update does (a hack's new build at moved addresses, its PC or FLY). A kit never
takes over by a game code alone, and `EXPAND` on such a game stays the app's own row unless the app doesn't know the
ROM's CRC32.

## The quick way: a hack edited in place

Most hacks of FireRed and Emerald were made by editing the original ROM: the game's code stays where it was, and the
tables the hack grew (more Pokémon, new moves, new maps) moved to the end of the ROM. For those, a script finds the moved
tables for you:

```bash
python3 scripts/kit_draft.py --hack "My Hack.gba" --retail "Pokemon - FireRed Version (USA).gba" \
    --base firered_rev0 --id yourname.my-hack --title "My Hack" --author "Your Name" --out my-hack
```

- `--retail` is the ROM the hack was made from. Its header tells you which: FireRed's code is `BPRE`, Emerald's `BPEE`,
  and byte 0xBC is the revision (0 or 1). `python3 scripts/kit_check.py --hash <ROM>` prints both.
- `--base` is that game in the app's own data (`gamedata/gen3/retail/*.toml`): `firered_rev0`, `firered_rev1`,
  `leafgreen_rev0`, `emerald`, `ruby_rev1` and so on.

It writes `my-hack/kit.toml` and lists every table it looked at: **moved** (found), **probably moved** (most of the code's
pointers agree: the line carries a "check it" comment), **pointers disagree** (look it up yourself) or **not checked** (no
pointer to it in the code). Then it runs the checker on the result.

The RAM addresses stay the base game's. That's right for a hack edited in place, but check it in the game: open the
companion and look at every tab.

## Writing one by hand

Start from the game in the app that's closest to yours. `scripts/export_kit.py` writes any of the app's own games out
as a kit, which shows the format with real values:

```bash
python3 scripts/export_kit.py emerald --id yourname.my-hack --title "My Hack" --engine emerald \
    --sha1 <the ROM's SHA-1> --out my-hack
```

A `kit.toml`:

```toml
format = 1

[kit]
id = 'yourname.my-hack'      # 3 to 64 of a-z, 0-9, . _ - (official. is ours)
name = 'My Hack'
author = 'Your Name'
version = 1                  # raise it with every new version of the kit

[game]
title = 'My Hack'
version = '2.1'              # the game's version, shown to players (optional)
engine = 'emerald'           # firered or emerald: what its engine is
kind = 'EMERALD'             # optional: which game the app reads it as (UNBOUND, GLAZED, ...)
code = 'BPEE'                # optional: the header's game code
sha1 = ['...']               # the ROM's SHA-1, crc32 = '...' or both
size = 33554432              # optional: the ROM's size in bytes

[config]
base = 'emerald'             # one of the app's games; then only what yours changes
moneyOff = 0x494

[config.pokedex]             # a record, spelled out: its base, then what changes
base = 'POKEDEX_EMERALD'
entries = 0x09123450

[wide]                       # optional: EXPAND and the field reads
base = '1f1c08fb'            # the CRC32 of a game EXPAND knows
gmain = 0x030022C0           # only addresses (pk_wide.h's names, lower case)
```

### Several builds in one kit

A game with several builds (versions, a QoL edition, a language) can be one kit. `[game]` holds what they share (title,
engine, code, size), and each build gets a `[build.<name>]` table with its own `version` and hashes. A build where
something moved gets its own `[build.<name>.config]` (and `[build.<name>.wide]` / `[build.<name>.names]`) with only what
differs: it builds on the kit's `[config]`, and a record spelled out there without a `base` starts from the kit's.

```toml
[game]
title = 'My Hack'
engine = 'emerald'
code = 'BPEE'

[build.v2-0]
version = '2.0'
sha1 = '...'

[build.v2-1]
version = '2.1'
sha1 = '...'

[build.v2-1.config.pokedex]   # 2.1 moved its Pokedex entries; the rest is 2.0's
entries = 0x09260000
```

### A game with its own Pokémon, moves or items

A game that added species, moves or items past its base game's tells the app where its own tables are, in `[names]`.
The kit holds only the addresses; the names are read from the player's ROM when the game starts.

```toml
[names]
species = 0x08F2B790      # its species names (11 bytes each), and how many
speciesCount = 1200
baseStats = 0x08F186E0    # its base stats (28 bytes each): types, growth rates
moves = 0x09D30258        # its move names (13 bytes each)
moveCount = 1001
battleMoves = 0x09D86419  # its move data (12 bytes each): power, type
items = 0x08FC2C7C        # its item records (a 14-byte name first)
itemCount = 900
typeChart = 0x0831ACE8
mixedCase = true          # its names are written "Bulbasaur", not "BULBASAUR"
```

### Quality of life features

The app finds the code each QoL feature changes (WILD ENCOUNTERS, INSTANT TEXT, REUSABLE TMS, NO HMS NEEDED, EXP SHARE,
LEVEL CAP, LOW HP BEEP, FIELD POISON, the POKéMON CENTER) by its shape, in any game. A hack that kept that code gets them
with no help from the kit. `[features]` is for the rest:

```toml
[features]
off = ['lowHpBeep', 'expShare']                        # not offered for this game
instantText = { at = 0x08004A10, crc32 = '1a2b3c4d' }  # where its code is, if the app's search missed it
hmFree = [{ at = 0x08069AE0, crc32 = '...' }, { at = 0x080B4F10, crc32 = '...' }]
```

- `off` lists features your game shouldn't offer: one it does its own way, or one that misbehaves in it.
- A feature with a place is looked for only there. Its `crc32` is the CRC32 of the 32 bytes at `at`, so the place only
  counts in the ROM you checked: `python3 scripts/kit_check.py --place <ROM> 0x08004A10` prints the whole line. The app
  checks the same code it looks for everywhere else, and writes its own change: a place only helps where that code
  moved, or where the search found two of it.
- The places, in order: `wildEncounters` StandardWildEncounter (gcc builds: the `ldr` of its switch), `instantText`
  RenderFont (Ruby and Sapphire: UpdateWindowText's PrintNextChar call, then its delay), `reusableTms` each `movs r0,
  #0xA9` before a TM's RemoveBagItem (FireRed has 3, Emerald 1), `hmFree` ScrCmd_checkpartymove then
  PartyHasMonWithSurf, `expShare` / `levelCap` Cmd_getexp (one place for both), `lowHpBeep` the `movs r0,
  #SE_LOW_HEALTH` before its PlaySE call, `fieldPoison` UpdatePoisonStepCounter's DoPoisonFieldEffect call,
  `pokemonCenter` gSpecials.

A build can have its own `[build.<name>.features]`; it replaces the kit's.

`python3 scripts/kit_check.py --hash <ROM>` prints the `[game]` lines for your ROM. If it prints two SHA-1s, list both:
the library hashes the file, the game hashes the ROM with bytes 0xC4 to 0xC9 cleared, and a few ROMs differ there.

### PC anywhere, FLY and the bag's USE

These call the game's own functions (the PC's special, the Fly map's warp, VarGet / RemoveBagItem and the medicine
routine), so a kit says where each is: `[config.fieldItems]` (from 1.7.1), the same table the app's own games have
(`gamedata/schema/gen3_field_items.toml`, with `.party` for USE / GIVE / TAKE, `.pc` and `.fly`). Start from one of the
app's own with `base` and change what moved:

```toml
[config.fieldItems]
base = 'FIELD_ITEMS_EMERALD'        # or FIELD_ITEMS_FIRERED_REV1, FIELD_ITEMS_LEAFGREEN_REV0 / _REV1, a hack's own
items = 0x09A00000                  # gItems, if the hack moved it

[config.fieldItems.pc]
base = 'PC_EMERALD'
specials = 0x09A10000               # gSpecials, if it moved

[config.fieldItems.fly]
base = 'FLY_EMERALD'
destinations = 0x09A20000           # the Fly list (sMapFlyDestinations / sMapHealLocations), if it moved
```

- **Every function has its code's CRC32** in the table's `codeCrcs`, in the table's order: the app runs none of them
  until the first 32 bytes at each have that CRC, every time the game starts, so a wrong address does nothing. A table
  that moves a function spells `codeCrcs` and every function they cover; `python3 scripts/kit_check.py --crcs <ROM>
  0x08... 0x08...` prints the list for those addresses, and `kit_check.py --rom` checks them on your ROM. The orders:
  `[config.fieldItems]` varGet, varSet, checkBagHasItem, removeBagItem, fieldControlsLocked; `.party` getMonData,
  setMonData, itemNoEffect, itemEffect, addBagItem; `.pc` setupScript, pcFn; `.fly` flagGet, setUpFieldMoveFly,
  getMapsecType, fadeScreen, lockControls, unlockControls, then setFlyWarpDestination (FireRed) or `.fly.healWarp`'s
  toHealLocation, toMapWarp, returnToField (Emerald). In the first two, a function left at 0 (or `'none'`) isn't in
  the list.
- The PC is its special (`special`, the index in `specials` whose entry is `pcFn`): the app checks that entry too. A
  game's own PC menu (`nativeMenu`) isn't a kit's.
- RAM the app writes (the party, `scratch`, the Fly script's `script`, `partyMenuSlotId`) must be in the GBA's work RAM,
  and `scratch` must be bytes the game never uses (the last 16 of EWRAM in the retail games).
- `kit_draft.py` adds the retail game's table to a hack edited in place (FireRed rev 1, LeafGreen, Emerald), with the
  ROM tables it reads followed into the hack.
- `FREE FLIGHT` isn't a kit's: the app lets it into a game only once its maps have been flown.
- Check each one in the game: the bag's PC button, `FLY` on the MAP tab to two towns, a Potion's `USE`.
- A worked example: `docs/game-kits/examples/epsilon-emerald-v1.0.5/` (a build the app reads by itself, written as a kit
  would be).

### A DS cart

A kit can also add a DS cart the app doesn't read yet when it's another language or build of HeartGold / SoulSilver,
Platinum, Black / White or Black 2 / White 2: the same game, with its code and data at other addresses. That's what the
app's own language carts are (`gamedata/nds/ports.toml`), and a DS kit is one of those rows:

```toml
[game]
title = 'My Platinum'
engine = 'platinum'          # heartgold, platinum, black or black2: the cart it's a build of
kind = 'PLATINUM'            # HEARTGOLD / SOULSILVER, BLACK / WHITE, BLACK2 / WHITE2 for the others
code = 'CPUJ'                # the header's game code (0x0C) and revision (0x1E)
revision = 0
crc32 = '...'                # the cart's CRC32 (a DS cart is too big to hash with SHA-1 as it starts)

[ds]                         # the row's words, named as in gamedata/nds/ports.toml
sFieldSystem = 0x02000000    # your cart's own addresses, from port_nds_fns.py (these are placeholders)
sSaveDataPtr = 0x02000000
# ... every word a platinum row has
```

- `python3 scripts/kit_check.py --hash <cart.nds>` prints the `[game]` lines.
- The words are found as the app's own were: `scripts/port_nds_fns.py <the US cart> <yours> --file ...` maps them from the
  US cart (`docs/DEVELOPMENT.md`'s "Language ports" says how, and how each was checked in the game). Every word a base's
  rows always have is needed; the menu ones (`PartyMenu_Init` and the like) are optional, and without them the cart's
  touch screen isn't followed on one screen.
- A cart the app already reads can't get a `[ds]` kit (but for a Boundless Black 2 build, below). The cart's names,
  pictures and Pokédex text are read from it as for any DS game, but a language whose text the app doesn't read yet
  shows wrong: only carts whose language the app already reads for that game come out right.
- A DS kit has no `[config]`, `[wide]`, `[names]` or `[features]`. Builds work as above, each with its own `code`,
  `revision` and `crc32`, and its own `[build.<name>.ds]` with only the words that differ.

### A Boundless Black 2 build

Boundless Black 2 moves the tables its added code keeps with every build, under the same header (code `IMWE`), so the
app knows each build by its ARM9 (`BoundlessBlack2.kt`). A build it doesn't know yet can come in a kit (from 1.7.1):
`[boundless]` in `[ds]`'s place, the build's ARM9 and where its tables are, over one of the builds the app knows:

```toml
[game]
title = 'Boundless Black 2'
version = 'v1.1'
engine = 'black2'
code = 'IMWE'
revision = 0
crc32 = '...'

[boundless]
base = 'v1.0.9'                     # a build the app knows: v1.0, v1.0.8, v1.0.9, v1.0.10 or v1.1.0
arm9Size = 0x902A4                  # the header's ARM9 size and the stored ARM9's CRC32 (kit_check.py --hash prints them)
arm9Crc = 0x12345678
itcmInArm9 = 0xBBBB4                # and any table that moved: chart, newSpecies, itemIconGaps, itemIconGapCount,
                                    # newMachines, itcmInArm9, ramShift (BoundlessBlack2.Build says what each is)
```

From 1.7.1-beta.5 a build can also say `arm9Offset` (the header's ARM9 offset: 0x1D0DA000 until v1.1.0, which moved it to
0x1D176000, the only two the app takes), `machineCount` and `machineStride` (the added machines' records: 25 of 6 bytes
until v1.1.0's 100 of 8). Over `base = 'v1.1.0'` they're v1.1.0's; an earlier app refuses a kit that names them, or that
starts from v1.0.10 or v1.1.0, so give such a kit the app version it needs.

The game's RAM, save and overlays stay Black 2's, so the offsets are all a build needs. Find them as the app's own were
(`docs/DEVELOPMENT.md`'s "Boundless Black 2": each table where the added code reads it), and check every tab in the game,
the DEX's added Pokémon and the Town Map's second region above all. A kit naming a build the app knows wins over its own
row. A worked example: `docs/game-kits/examples/boundless-black-2-v1.0.9/`.

### The fields

Every `[config]` field, what it's for and its type are in `gamedata/schema/gen3_config.toml` (the records in
`gamedata/schema/gen3_pokedex.toml`, `gen3_guide.toml` and the others). The app's own games in `gamedata/gen3/` show
real values with comments on where each came from. The ones that matter most:

- **The party, the bag, the battle**: `playerParty`, `playerPartyCount`, `battleMons`, `bagPockets`, `saveBlock1Ptr`,
  `saveBlock2Ptr`, `encryptionKeyOff`. Without these the companion shows nothing.
- **Names, icons and descriptions**: `monIconTable`, `itemIconTable`, `itemDescs`, the Pokédex record's tables.
- **The map**: `mapHeader` and `mapSecWide`. A FireRed-engine hack's own region map is read from its ROM by the app
  by itself; for others the base game's map shows.
- **GUIDE**: the guide record's `wildHeaders`, `trainers`, `mapGroups`.
- **Battle numbers**: `movesInfoBase` and `movesInfoStride`, a pokeemerald-expansion game's gMovesInfo (entry 0 and its
  size): each move's physical / special / status kind for INFO's damage ranges, checked against the move names' types
  and powers before it's used.

A field that names a value (`pokedex = 'POKEDEX_EMERALD'`, `pcStorage = 'PLAIN_PC_STORAGE'`) can name only what one
of the app's own games uses for it. `scripts/kit_check.py` says when a name isn't one.

### Finding addresses

- **A hack edited in place** (HexManiacAdvance, CFRU's patches, most FireRed and Emerald hacks): the code is the base
  game's, so its RAM is too, and every moved ROM table shows in the code's pointers. `kit_draft.py` does exactly this.
- **A hack with public source** (a pokeemerald or pokefirered fork, pokeemerald-expansion): build it and read the
  addresses from its `.map` file or with `nm` on its `.elf`. Check the build is byte for byte the release (same SHA-1)
  before trusting it.
- **A rebuilt hack without source**: compare memory. In mGBA, its memory viewer and search find the party (your first
  Pokémon's species and level next to each other), the bag, the money; save a memory dump in two places of the game and
  compare them to find what moved.

Always check in the game: the companion's PARTY, BAG, MAP, DEX and GUIDE, a battle (BATTLE tab), and a new map.

### Pictures

A PNG named after a picture the app rebuilds from a ROM, with `/` written as `-`, takes its place while the kit's game
runs: `partybg-firered.png` for the party screen's backdrop (`partybg/firered.png`). Use it for a picture your hack
redrew that the app can't find in its ROM.

## Checking it

```bash
python3 scripts/kit_check.py my-hack --rom "My Hack.gba"
```

It checks the kit the way the app does and says what the app would refuse, line by line. Then zip the folder into a
`.pdkit` (the files at the zip's top, no folder around them):

```bash
cd my-hack && zip -X ../my-hack.pdkit kit.toml *.png
```

Open the `.pdkit` with PokéDaisy on your device (or Settings > LIBRARY > GAME KITS > ADD A GAME KIT) and start the game.
The library tags it `KIT`, and its INFO and the companion's SETTINGS say the kit's name and yours.

## Sharing it

Share the `.pdkit` however you like; PokéDaisy doesn't host or list kits other people make. Players add it at their own
risk, and the app tells them a kit is its author's, not PokéDaisy's: questions and problems with the game it reads come
to you. Raise `version` with every new version you share, so players can tell them apart.

Some developers asked PokéDaisy not to support their games. A kit can still read such a game's companion, and the app
shows the developer's message the first time; please think of their wishes before you make one.

## With an AI assistant

`docs/game-kits/make-game-kit/SKILL.md` is a skill for Claude Code (or any assistant that reads one) that walks through
this guide with you: it runs the scripts, reads what they say, and fixes the kit until the checker takes it. Copy the
folder into `~/.claude/skills/` and ask it to "make a game kit for" your ROM.
