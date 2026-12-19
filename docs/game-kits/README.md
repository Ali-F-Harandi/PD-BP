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

The one kind of text a kit may hold is yours: guide pages you wrote yourself, in your own words (`guide.txt`, below). Never
paste in somebody else's guide, or the game's own text.

A kit can also hold up to 8 small PNG pictures you drew yourself (256 KB and 512 x 512 at most each). Only put in pictures
you made and have the right to share.

Nothing in a kit runs. Where a field names something (a Pokédex layout, a way to read evolutions), it can only name one the
app already has. A field the app doesn't know, a number outside the ranges real games use, or an address outside the GBA's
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

## A rebuilt hack

A hack compiled from a decompilation's source (most newer ones, on pokeemerald-expansion) has none of the original's
addresses. Start it from a game the app already supports on the same engine, the nearer its engine version the better:

```bash
python3 scripts/kit_draft.py --hack "My Hack.gba" --like "Pokemon Lazarus (v2.0).gba" --base lazarus \
    --id yourname.my-hack --title "My Hack" --author "Your Name" --out my-hack
```

`--like` is that other game's ROM and `--base` its key in the app's data. The two share most of their code, so the script
finds each address by the code that loads it in both. Between two hacks on near versions it finds about two thirds to three
quarters of them. The rest are listed as comments in the kit: find those by hand ("Finding addresses"). A table of
calls with one still missing is left out, with a line saying what it needs. The names and counts are still the other game's:
give your game's own in `[names]`. Run `python3 scripts/kit_trainers.py my-hack --rom "My Hack.gba"` too: if the trainers'
names or levels read as nonsense, the two games lay them out differently, so leave `[config.guideTables]` out until you
have your game's own.

An answer across two games is a good lead, not a proof. Look at every tab in the game before you share the kit.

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

# A record, spelled out: its base, then what changes
[config.pokedex]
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

### When the game gets a new build

`scripts/kit_update.py` follows your kit into the new build. It needs both ROMs, the one your kit is for and the new one:

```bash
python3 scripts/kit_update.py my-hack --old "My Hack 1.0.gba" --new "My Hack 1.1.gba" --version 1.1
```

It finds each address by the code that loads it in both ROMs, writes the new build into your `kit.toml` as
`[build.v1-1]` (only what moved), works out the CRC32s of the functions again, adds one to the kit's version and runs
`kit_check.py`. The old build keeps working. What it can't find it prints with a `?` and leaves as a comment in the kit,
to find by hand. What isn't an address stays as it was: look at the counts in `[names]` if the new build added
anything, and at the save's offsets if it changed its save. Then play the new build with the kit before you share it.

Tried on 18 pairs of builds the app knows both of, it found 629 of 664 addresses and got none wrong
(`python3 scripts/kit_update.py --check <folder of ROMs>`). It does less well on a build whose engine was updated too.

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

Those are the old games' shapes, the defaults. A game built another way says how its records are laid out (from 1.7.2;
an app before 1.7.2 refuses a kit with these keys):

- **Names behind pointers**: `speciesPointers`, `movePointers` or `itemNamePointer = true`, the record holding the name's
  address instead of the name.
- **Names inside bigger records**: `speciesStride` / `speciesNameAt` (pokeemerald-expansion's gSpeciesInfo: 0x108 and
  0x2C), `moveStride` / `moveNameAt`, `itemStride` / `itemNameAt` / `itemNameLength`.
- **Base stats and moves of another size**: `baseStatsStride` with `typesAt`, `genderAt`, `growthAt`;
  `battleMovesStride` with `powerAt` and `typeAt`. `movePacked = true` reads expansion's packed u16 at `typeAt` (type in
  bits 0-4, power in bits 7-15).
- **Places**: `mapSections` and `mapSectionCount`, the game's gRegionMapEntries (`{x, y, w, h, name pointer}`;
  `mapSectionFirst`, `mapSectionStride`, `mapSectionNameAt` and `mapSectionNamePointer` for other shapes). The MAP tab,
  the status bar and GUIDE name places from it.
- **Types by name**: `typeNames = [[18, 'Fairy']]` says which of the app's types an id past the old 17 is (its colour, its
  chart), when the game numbers them its own way.

A `[names]` table works on any game, its tables or the base game's: the kit's names go over them. Worked examples:
`docs/game-kits/examples/elite-redux-2.65.5.2b/` (pointers, other record sizes),
`docs/game-kits/examples/journey-v1.0.3/` (pokeemerald-expansion's records).

### Its own region map

**Emerald's kind.** A game that redrew its region map on Emerald's region map code (an 8-bit screen, 64 tiles wide, and a
cursor grid) can have it drawn from the ROM (from 1.7.2), with its places' boxes from `[names]` `mapSections`:

```toml
[map]
style = 'emerald'
tiles = 0x087F8E10        # its tiles, tilemap and palette, as the game loads them
tilemap = 0x087F9BE0      # (tilesPacking / tilemapPacking: 'lz77', the default, 'smol' or 'none' with a size)
palette = 0x083E5D60
paletteColours = 32       # how many colours it loads, from colour 112 (firstColour)
grid = 0x083E6E50         # the cursor grid: a section id per cell
gridWidth = 28
gridHeight = 15
gridX = 1                 # where the grid's first cell is on the screen, in tiles
gridY = 2
gridNone = 0x58           # the id of a cell with no place
```

The picture is drawn once into the app's own files and the MAP tab shows it with the player's place, the cursor and the
place names. Worked examples: `docs/game-kits/examples/light-platinum/`, `docs/game-kits/examples/super-mariomon-v1.4.2/`.

**FireRed's kind.** A hack of FireRed 1.0 edited in place needs no `[map]`: the app follows the game's own code. A game
that keeps FireRed's map code somewhere else (a rebuilt hack, or one made from another FireRed or LeafGreen) can say where
its screens are:

```toml
[map]
style = 'firered'
tiles = 0x083EF68C          # LZ77, and the palette
palette = 0x083EF34C
tilemaps = [0x083F090C, 0x083F0B6C, 0x083F0C7C, 0x083F0D60]   # a 30 x 20 screen for each region, up to 8
names = 0x083F1D1C          # a pointer to each place's name
corners = 0x083F1ED0        # each place's x and y on the map, then its width and height
boxes = 0x083F21E8
grids = [0x083F2500, 0x083F2794, 0x083F2A28, 0x083F2CBC]      # optional: each screen's cursor grid
regions = 0x083F1B14        # which places are on the other screens, from place regionsStart on
regionsStart = 0x8F
first = 0x58                # optional: the first place's id, how many there are, and the grids' empty cell (FireRed's)
sections = 109
gridNone = 0xC5
```

`python3 scripts/kit_map.py "My Hack.gba" --from "FireRed 1.0.gba"` writes that table for you: it follows FireRed's own
addresses into the game, by its code or by what the tables hold, and says which ones you have to find by hand.

### A game with its own records

A rebuilt game can keep its Pokémon, its battle, its bag or its boxes in a shape of its own. If one of the app's games
has the same shape, name it (`battleMonLayout = 'EXPANSION_BATTLE_MON'`). If none does, spell it out (from 1.7.2), on
top of the closest one or from nothing:

```toml
[config]
base = 'emerald_retail'
monStride = 104             # one Pokémon of the party, in bytes
bagPocketOrder = ['ITEMS', 'MEDICINE', 'POKE_BALLS', 'TM_HM', 'BERRIES', 'KEY_ITEMS']

# A Pokémon of the party: where each thing is in it
[config.partyMonLayout]
base = 'VANILLA_PARTY_MON'
size = 104
status = 0x50
level = 0x54
hp = 0x56
maxHp = 0x58                # the other stats follow it

# The same for a Pokémon in battle
[config.battleMonLayout]
base = 'EXPANSION_BATTLE_MON'
size = 0x8C
type3 = 0x24

# The PC: how many boxes, how big a record, and 'ENCRYPTED' (the old games'), 'PLAIN' or 'CFRU'
[config.pcStorage]
boxes = 18

# A map's wild Pokémon: the record's size, and which pointer is which
[config.guideTables.wildLayout]
stride = 24
fishing = 4

# The chance of each slot, if the game changed them
[config.guideTables.wildLayout.odds]
land = [10, 10, 10, 10, 10, 10, 10, 10, 5, 5, 5, 5]
water = [60, 30, 5, 4, 1]
rockSmash = [60, 30, 5, 4, 1]
oldRod = [70, 30]
goodRod = [60, 20, 20]
superRod = [40, 40, 15, 4, 1]
```

- Every field is in `gamedata/schema/`: `gen3_party_mon.toml`, `gen3_battle_mon.toml`, `gen3_pc_storage.toml`,
  `gen3_wild_layout.toml`, and `gen3_item_flags_bag.toml` for a bag that only keeps whether you own an item.
- Without a `base`, a field you leave out is the old games'. `battleMonLayout` has no such defaults: give it a `base` or
  every field the checker asks for.
- The pockets are the game's own, in its order: `ITEMS`, `POKE_BALLS`, `TM_HM`, `BERRIES`, `KEY_ITEMS`, `MEDICINE`, `MAIL`,
  `BATTLE_ITEMS` and `MEGA_STONES`. Name two of them `ITEMS` to show them together. With any of the last four, the BAG tab
  shows your game's own tabs.
- Every field has to be inside its record, or the app refuses the kit. One that's inside and wrong shows as odd numbers:
  compare the app with the game's own screens, with a Pokémon that's hurt, poisoned and has used a few moves.

### Its own evolutions

`[config.pokedex]`'s `evoLayout` can name one of the app's layouts or spell one out (from 1.7.2):
`evoLayout = { scheme = 'EXPANSION', table = 0x0844A7AC, perMon = 10 }`. `scheme` is how the game numbers its evolution
methods (VANILLA, CFRU, EXPANSION, ...: `kit_check.py` lists them), `table` its evolution table, `perMon` how many a
Pokémon has, `record` a record's size (8).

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

### The battle buttons and SHINY ODDS

The companion's battle buttons need to know where your game's battle keeps its menus (`battlerControllerFuncs` and the
`handleInput...` handlers, in `[config]`). With those alone a pick presses its way through the menus, which is slow. From
1.7.2 a kit can give the rest:

```toml
[config]
actionCursor = 0x0201C84C    # gActionSelectionCursor and gMoveSelectionCursor: a pick is one press
moveCursor = 0x0201C850
partyMenu = 0x02036BF4       # gPartyMenu: POKéMON switches for you
enemyParty = 0x02036EEC      # gEnemyParty: the trainer's team in a battle, and SHINY ODDS
shinyBelow = 8               # the game's shiny check: shiny below this value (8 in the old games, 16 for 1 in 4096)

[battle]                     # optional: each from the game your kit reads as when left out
partyGrid = true             # the battle's party menu is two columns, not one list
plainMons = true             # its Pokémon aren't encrypted in memory (CFRU's hacks)
nationalSpecies = true       # its species ids are National Dex numbers (pokeemerald-expansion's)
```

- The app writes to the two cursors, so a slip would pick the wrong move. It uses them only when it finds the same two
  addresses in the ROM's own code; otherwise picks walk the menus. A kit whose game keeps its base's memory needs
  nothing here. `kit_check.py --rom` prints the right ones when yours don't agree, and `kit_draft.py` fills them in.
- Check in a battle: FIGHT and each of the four moves, BAG, RUN, and POKéMON with three or more in the party.
- `shinyBelow` turns on the shiny marks, the shiny icons and `SHINY ODDS`. Check it on a Pokémon you know is shiny, and
  that `SHINY ODDS` makes a wild one shiny in the game's own colours.

### Its bosses and guide

From 1.7.2 a kit can have a GUIDE of its own. Without one, the game keeps the guide of the game it's read as, which is
wrong for a hack with a story of its own.

**The boss list** is in `kit.toml`, one table a boss, in the order they're fought. `NEXT BOSS`, `ALL BOSSES` and
`LEVEL CAP` all follow it. The teams are read from the ROM, so a boss only says who it is:

```toml
[guide.boss.first-gym]
title = 'LEADER NAME'
where = 'TOWN GYM'
flag = 0x867             # the event flag set once it's beaten (a badge, or the trainer's own flag)
trainer = 265            # its number in the game's trainer table

[guide.boss.rival-2]
title = 'RIVAL 2'        # every title is its own
where = 'ROUTE 110'
doneVar = 0x4051         # or: a var that reaches doneAt
doneAt = 3
trainerVar = 0x4023      # its 0, 1, 2... pick the team (your starter, say)
trainers = [520, 523, 526]

[guide.boss.second-gym]
title = 'ANOTHER LEADER'
where = 'CITY GYM'
flag = 0x868
teams = { NORMAL = 266, HARD = 731 }   # or: a team a difficulty, each shown
level = 24                             # optional: the game's own level cap here
```

- `python3 scripts/kit_trainers.py <kit folder> --rom <ROM> NAME` lists the trainers by that name, each with its number
  and its team's levels. It reads them with your kit's `[config.guideTables]`, so wrong names or levels mean that table
  isn't right yet.
- In most games beating trainer `n` sets flag `0x500 + n`. Gym leaders set their badge's flag too (Emerald's eight are
  `0x867` to `0x86E`, FireRed's `0x820` to `0x827`).
- `level` is for a game that sets its own level caps, or a team the app can't read. Without it `LEVEL CAP` is the team's
  highest level. Bosses at `where = 'POKéMON LEAGUE'` count as one run, with one cap.
- A build can have its own list: `[build.<name>.guide.boss.<boss>]`.

**The pages** are in a plain text file beside `kit.toml`, named `guide.txt`:

```text
# WHERE IS
## KEY ITEMS
A line here shows under the heading.

### The bike
hint: Ask in the third town.
areas: ROUTE 3, OAKVALE
has: item 259
The shop's owner gives it away once you've found the parcel.

He's on the second floor.

# TIPS
## BEFORE THE FIRST GYM
### Train on the hill
The grass on top has stronger ones than the road.
```

- `#` is a page (a tab of the GUIDE), `##` a section of it, `###` an entry. An entry shows its title, a tap shows its
  hint and another tap the answer, so nobody is spoiled by looking.
- Under an entry's title, before the answer: `hint:`, `areas:` (up to 12, as the game's own map names them: the entry
  also shows on `HERE` while the player is there) and `has:` (`item 259`, `flag 0x4A1` or `caught 25`: ticked once they
  have it).
- A blank line starts a new line of the answer. Lines that start with `//` are notes to yourself.
- `HERE`, `NEXT BOSS`, `ALL BOSSES` and `EVOLUTIONS` are the app's own pages, so yours need other names.
- At most 16 pages, 300 sections and 2,000 entries, with 2,000 characters to an answer. Plain text only: no links.
- Before the first read, players see who wrote it: your name from `[kit]`.

Your guide takes the place of the guide of the game yours is read as. To add to that one instead (a harder version of a
game whose story is the same), set `keep`; a page of yours with the same name as one of its pages replaces that page:

```toml
[guide]
keep = true
```

A DS kit can have a `guide.txt` too. Its pages are added to its game's guide.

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
- **A TM's or HM's `USE`, `FLASH` and `TRADE EVOS`** (from 1.7.2) are three more tables in there, made the same way:
  `[config.fieldItems.tm]` (`base = 'TM_EMERALD'`, `TM_FIRERED_REV1`...), `.flash` (`'FLASH_EMERALD'`...) and `.tradeEvo`
  (`'TRADE_EVO_EMERALD'`...). Their fields are in `gamedata/schema/gen3_tm.toml`, `gen3_flash.toml` and `gen3_trade_evo.toml`.
  All three need `.party`. The order of their `codeCrcs`: `.tm` itemUseCbTmhm, showPartyMenuForItemUse, initPartyMenu,
  setMainCallback2, returnToField, cleanupOverworld, fadeScreen, lockControls, unlockControls; `.flash` flagGet,
  setUpFieldMoveFlash, then each of `fieldCallbacks`; `.tradeEvo` getEvolutionTarget, beginEvolutionScene, returnToField,
  lockControls. A hack edited in place mostly needs none of them: the app tries the original game's and their CRCs decide.
  Try them on a save you can lose: teach a TM to the end, light a dark cave, and let a Pokémon that evolves by trading
  evolve from its summary.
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

### A hack of Black or White on its own header

A hack edited in place on retail Black or White's cart, with its own species' types, moves, machines and wild rates (the
way Blaze Black and Volt White are), can be named by its CRC32 and read with its tables from the cart (from 1.7.2):

```toml
[game]
title = 'My Hack'
engine = 'black'
code = 'IRBO'             # or IRAO for White (kind = 'WHITE')
revision = 0
crc32 = '...'

[cart]
ownTables = true
```

There is no `[ds]`: the cart's words are Black's or White's own. The helpers that patch or call the game's code (NO HMS
NEEDED, the bag's USE, PC and FLY) go by what the cart's code proves, as for any hack on a retail header. A worked
example: `docs/game-kits/examples/blaze-black-volt-white-v3.1/`.

### A Boundless Black 2 build

From 1.7.2 the app looks a build it doesn't know up in the cart itself (`BoundlessFinder.kt`), so a kit is for players on
1.7.1. `scripts/boundless_kit.py` does the same search and writes the kit's tables:

```bash
python3 scripts/boundless_kit.py "Pokemon Boundless Black 2 (v1.1.1).nds" --version v1.1.1                 # prints them
python3 scripts/boundless_kit.py ROM.nds --version v1.1.1 --play SAVE.sav --add my-kit                     # plays it, then adds them
```

It finds every value below, each exactly once and agreeing with the rest of the cart, or says what it didn't find and
writes nothing: a build with more species, items or moves needs the app's code changed, and one whose ARM9 is at a third
place can't be a kit (the app's own search takes it). `--play` (with `native-capture/nds_dump` built, on a copy of a v1.0
save standing on the Aspertia City lookout) runs the field read, PC, `FLY`, the game's own code after both and a wild
battle. `--check` compares the search with the builds the app knows. What follows is what it writes.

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

The game's RAM, save and overlays stay Black 2's, so the offsets are all a build needs. By hand, find them as the app's own were
(`docs/DEVELOPMENT.md`'s "Boundless Black 2": each table where the added code reads it), and check every tab in the game,
the DEX's added Pokémon and the Town Map's second region above all. A kit naming a build the app knows wins over its own
row, but the helpers the app only runs on builds it was tried on (USE in the bag, TRADE EVOS, the POKéMON CENTER, ALWAYS
CATCH and the like) stay off in it. A worked example: `docs/game-kits/examples/boundless-black-2-v1.0.9/`.

### The fields

Every `[config]` field, what it's for and its type are in `gamedata/schema/gen3_config.toml` (the records in
`gamedata/schema/gen3_pokedex.toml`, `gen3_guide.toml` and the others). The app's own games in `gamedata/gen3/` show
real values with comments on where each came from. The ones that matter most:

- **The party, the bag, the battle**: `playerParty`, `playerPartyCount`, `battleMons`, `bagPockets`, `saveBlock1Ptr`,
  `saveBlock2Ptr`, `encryptionKeyOff`. Without these the companion shows nothing.
- **Names, icons and descriptions**: `monIconTable`, `itemIconTable`, `itemDescs`, the Pokédex record's tables.
- **The map**: `mapHeader` and `mapSecWide`. A FireRed-engine hack's own region map is read from its ROM by the app
  by itself; for others the base game's map shows, unless the kit has a `[map]`.
- **GUIDE**: the guide record's `wildHeaders`, `trainers`, `mapGroups`.
- **Battle numbers**: `movesInfoBase` and `movesInfoStride`, a pokeemerald-expansion game's gMovesInfo (entry 0 and its
  size): each move's physical / special / status kind for INFO's damage ranges, checked against the move names' types
  and powers before it's used.

A field that names a value (`pokedex = 'POKEDEX_EMERALD'`, `pcStorage = 'PLAIN_PC_STORAGE'`) can name only what one
of the app's own games uses for it; a record of your game's own is spelled out instead ("A game with its own records"). `scripts/kit_check.py` says when a name isn't one.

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
cd my-hack && zip -X ../my-hack.pdkit kit.toml *.png   # and guide.txt, if it has one
```

Open the `.pdkit` with PokéDaisy on your device (or Settings > LIBRARY > GAME KITS > ADD A GAME KIT) and start the game.
The library tags it `KIT`, and its INFO and the companion's SETTINGS say the kit's name and yours.

**On a computer, Steam Deck or Switch** (from 1.7.2): put the `.pdkit` in the `kits` folder beside `saves` and start the
game. The game's first seconds say `GAME KIT` and its name, or why it wasn't used, and the log (`DATA/logs/`) has the same
line for every kit file that couldn't be read. These versions read a GBA kit's `[game]`, `[config]`, `[names]`, `[map]`,
`[wide]`, `[battle]`, `[build...]` and `[features] off`. They pass over the rest: DS kits, `guide.txt` and `[guide]`'s bosses,
the places in `[features]`, pictures, `[config.fieldItems.party]` (USE, GIVE and TAKE on a Pokémon) and any value they have
no use for. A kit that builds on a game they don't have (`base`) is refused, so check there too if your players use them.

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
