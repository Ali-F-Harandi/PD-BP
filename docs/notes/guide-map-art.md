# GUIDE text and tables, region maps, art rebuilt from the ROM

**Which guide a game gets is a `GuideId` on its `GuideTables`** (FIRERED / LEAFGREEN / EMERALD /
RUBY / SAPPHIRE / HEART_AND_SOUL / UNBOUND / RADICAL_RED / ODYSSEY / GAIA / AMETHYST / CELIA), not its `GameKind`: LeafGreen runs as FIRERED and Ruby/Sapphire as EMERALD, but
their guides differ; with no live tables it falls back to the kind. Ruby/Sapphire
(`GuideRubySapphire.kt`, one text built per version: MAGMA vs AQUA, GROUDON vs KYOGRE, LATIOS vs
LATIAS; `verified = false`) come from pret/pokeruby cloned into `$DECOMPS/pokeruby` (its
`ruby_rev1`/`sapphire_rev1` builds byte-match the user's ROMs; build with `make CPP=cpp` after
`/opt/agbcc/install.sh`). LeafGreen shares FireRed's text built with `leafGreen = true` (Game
Corner prizes) and its own area data (trades). Version branches in decomp sources (`.ifdef
LEAFGREEN`, `#if defined(FIRERED)`) are resolved by `gen_guide_areas.py`'s `preprocess()`.

**Hack guides** (Heart and Soul, Unbound, Radical Red, Odyssey, Gaia, Amethyst, Celia: `Guide<Hack>.kt`,
`verified = false`) are NEXT BOSS + a few TIPS; WHERE IS is generated from area data
(`generatedWhereIs`: HMs, KEY items, gift mons). Heart and Soul's area data comes from its source
(`$DECOMPS/pokehns`, `gen_guide_areas.py hns`); the closed hacks' from `scripts/gen_guide_areas_rom.py`
reading the ROM's maps + script bytecode (see docs/DEVELOPMENT.md's GUIDE section). `Boss.variants` lists
several teams (Unbound's per difficulty) and `Boss.doneIf` overrides the flag check (HnS's League
var); `Boss.variantsFor` lets the teams follow the save (Amethyst's badge-scaled gyms). Amethyst v1.4.1 shares v1.3.0's guide
text but has its own area data (`GuideId.AMETHYST_V141`) and, via `amethystV141`, its own species / item names (species
renumbered past 1233). Expansion
trainers need `TrainerMonLayout` on the `GuideTables`; `altTrainers` reads a hack's extra trainer
tables. The expansion hacks without source (Lazarus, Seaglass, TMT2, SoulGold, Glazed, Imperium, Quetzal) get NEXT
BOSS + HERE only (`Guide<Hack>.kt`, tables found in their ROMs, HERE checked by walking grass headless
until a wild battle): no area data, since the ROM reader only knows the FireRed engine's maps and script
commands. TMT2 lists 11 land slots, so its last 1% reads past the table (in the game too); `merge` drops
slots whose levels can't be real. Lazarus picks a map's wild header by its clock (a player's report, 2026-10-20: night Pokémon missing from
HERE): 37 outdoor maps have a night header right after the day one, read from 20:00 to 6:59 by gLocalTime's hour
(`GuideTables.nightWild`, `GBA_VAR_HOUR` in `SaveProgress`); HERE follows the clock and lists the other time's
extras (AT NIGHT / BY DAY), the DEX's AREA both. Which heading the extras get is `otherTimeIsNight`, by the game's own
sets (`isNightSet`), never a set number: Heart and Soul's night is set 3 of 4, and the HUD's WILD of 1.7.2's betas
(`set != 1`) called its day-only Pokémon AT NIGHT after dark. Those rows have no PIN (the pin writes the set the game reads now).

**HERE covers the whole area, for every game with a guide (the user's standing rule)**: not just
the wild Pokémon but TO DO (hand-written entries tagged `areas = listOf("ROUTE 104", …)`, matched
to the current map section's name via `areaKey()`), PEOPLE (gifts, gift Pokémon/eggs, in-game
trades) and ITEMS (item balls, hidden items). PEOPLE/ITEMS are generated per region map section
(so a city's buildings count with it) by `scripts/gen_guide_areas.py` from the
pinned decomp's map.json events + scripts.inc → `GuideAreas{FireRed,LeafGreen,Emerald,RubySapphire}Gen.kt`, each with the
flag that marks it done (a ball in the UI; needs save flags). When adding a guide for another game, generate its area data too
and tag its hand-written entries with areas. HERE shows whenever a game has area data, even
without the ROM tables (then no wild list).

**Heart and Soul's rock smash table is HEADBUTT's too** (most maps hold tree Pokémon, a few rocks'):
`GuideTables.rockSmashHeadbutt` makes HERE and the HUD's WILD head it HEADBUTT / ROCK SMASH (`MapEncounters.rockSmashHeading`),
still pinned as ROCK_SMASH. The DEX's AREA keeps ROCK SMASH.

**ROM art - no game art is bundled** (`assets/` holds only fonts and SMOOTHING's shaders): FireRed's / Emerald's party-menu art
(`partyfr/`, `partyem/`: slot frames, Poke Ball, status icons, small font), Heart and Soul's (`partyhns/`,
smol: `HNS_PARTY_*` / `_BALL_*` / `_STATUS_*` / `_FONT_SMALL` + Emerald's slot tilemaps) and the CFRU hacks'
(`partycfru/`: the shared 112x40 slot frames `CFRU_*`, each hack's status icons `UB_` / `RR_` / `OD_` /
`AM_STATUS_GFX` on FireRed's palette; Unbound's Poke Ball and every CFRU font are FireRed's own bytes,
so their styles use `partyfr/`), party backdrops (`partybg/firered.png`, `emerald.png`, `hns.png`,
`cfru_tile.png`) and region maps (`regionmap/*.png`) are rebuilt from the
player's ROM by `RomArt` (`companion/data/RomArt.kt`): one background scan per ROM on its first
launch (~0.9 s for 32 MB on the Thor), written to `filesDir/rom-art/` under those same paths and
shared by every game (hacks without a backdrop of their
own use FireRed's, else Emerald's). Blobs are found by fingerprint, not address -
`RomArtSigsGen.kt` from `scripts/gen_rom_art_sigs.py`, hashes/CRCs only - so retail,
LeafGreen and hacks that kept the art all match. Adding art means new sigs + a bump of
`RomArt.SCAN_VERSION` (ROMs scanned before get rescanned). Load art through `GameArt.get`
(`AssetImages.kt`; rom-art, then assets) keyed on `rememberArtGeneration()`, so it shows up
once a scan lands; with no art the party tab falls back to the `PartyPalette` slot and the map to
text. `gen_party_assets.py` / `gen_cfru_party_assets.py` only generate the `PartySlotStyle`s now (no
PNGs). `RomArtTest` pins the pixels (the hacks' matched the PNGs once bundled, pixel for pixel);
ui-preview rebuilds the art from the decomp builds (or `-PartRoms` / `-Prom`), Paparazzi from the ROMs.

**Lazarus's own region map** is Emerald's `region_map.c` with its own art (gcc build):
`RomArt` rebuilds `regionmap/lazarus.png` from fingerprints (`LZ_REGION_*`, from the
Lazarus ROM in `gen_rom_art_sigs.py`), and `gen_expansion_tables.py` writes its section
rects + cursor grid (`regionLayoutsLazarus`). **CFRU hacks' tables** (Radical Red:
`scripts/gen_cfru_tables.py`) are found by comparing a retail FireRed rev 0 ROM's literal
pools word for word: CFRU repoints them, so the word at the same offset is the hack's table.

**FireRed-engine hacks' own region maps** (Unbound, Odyssey, Gaia, Amethyst, Radical Red) come
from`RomRegionMap` (`companion/data/RomRegionMap.kt`), not fingerprints: those hacks keep
FireRed 1.0's `region_map.c`code and only repoint its data, so it follows that code's literal
pools (tiles, palette, 4 tilemaps, names, corner/size tables, the Sevii list + the`cmp r0, #SEVII_MAPSEC_START-1`hacks move) on every launch, caches the screens (backdrop border
cropped) as`rom-art/regionmap/rom-<crc>-v<N>-<i>.png`, and `lookupLocation`prefers it for every
game but FireRed. Needs a BPRE rev 0 ROM whose pointers land on valid data, else nothing
(Celia's hack, LeafGreen).`RomRegionMapTest`pins it; ui-preview:`-Pgame=UNBOUND -Prom=<rom>`.
The Map tab (`MapScreen.kt`) draws the region map like the game: the place name in the game's
own label (`MapLabelStyle`, sampled headless: FireRed family = a darkening strip top-left, white
text, plus a second strip for a dungeon on that tile; Emerald family = the framed window
bottom-right), the player's head (`regionmap/player*{red,leaf,brendan,may}.png`, from the ROM by
`RomArt`, picked by `SaveBlock2.playerGender`) on the tile the game puts it (`PlayerMapTile`=
region_map.c's GetPlayerPositionOnRegionMap, from`gMapHeader`'s layout size + mapType; indoors
it keeps the last outdoor tile), and FireRed's map cursor (four white 2px corners that swap
between two sizes every 20 frames, from `graphics/region_map/cursor.png`), for every game.
Tapping a tile names it via the game's own cursor grid (`RegionMapModel.pick`; FireRed/Emerald
grids are `RegionMapLayoutsGen.kt`from`scripts/gen_region_map_layouts.py`, FireRed-engine
hacks' come from the ROM by `RomRegionMap`, other games fall back to the smallest section rect);
PLACES lists every town / route / place to jump to (the "where is X?" answer), the region
button flips Kanto / Sevii maps, ME returns to the player. `MapSecData.kt`'s dungeons and other
"not on the map" sections are 0,0,0,0 (they used to sit at a fake (4,4)); the grid's dungeon
layer places them (`RegionMapModel.tilesOf`). ui-preview: `-Ponly=map` renders the tapped /
PLACES / region states too.
