# GBA hacks on Emerald / Ruby / Sapphire and pokeemerald-expansion

**SoulGold v1.1.4** (`NATIVE_SOULGOLD`; v1.2 = `NATIVE_SOULGOLD_V1_2`, a rebuild at shifted addresses, same save
format, v1.1.4's generated tables but TM75 via `soulGoldV12`; a second v1.2 build = `NATIVE_SOULGOLD_V1_2B`, same RAM, ROM data 0x98-0xA4 earlier; a third = `NATIVE_SOULGOLD_V1_2C`, same RAM, ROM data 0x18C-0x198 later, wild / map tables 0x2DF30; v1.2.1 = `NATIVE_SOULGOLD_V1_2_1` (two builds, 2 bytes of item data apart; "Soulgold" in the header), v1.2's tables, IWRAM and battle globals, but EWRAM moved (the party globals -0x1BC / -0x1C0, gMapHeader / gObjectEvents +8, gBagPockets +0xC) and ROM data 0x7A38-0xBEE8; gPartyMenu comes from `NativeConfig.partyMenu`, newer expansion, no source) breaks several vanilla
assumptions, each a `NativeConfig` field now: its struct Pokemon is 96 bytes and plaintext
(`SOULGOLD_PARTY_MON`: 12-char nicknames push the egg flags to +0x15, status at +0x4C, level/HP
from +0x50), BattlePokemon is 0x98 bytes (`SOULGOLD_BATTLE_MON`), mapsec ids are u16 with mapType a
byte later (`mapSecWide`), and the bag has 8 pockets (Items holds 150). gPlayerPartyCount is 0x02038DD5, right before gEnemyParty (a wrong
guess once showed only the first mon - test party code on a save with a full party). Mon icons have a palette
per species (`gSpeciesInfo`+0x94, `IconTables.monIconPalettes`), not vanilla's 6 shared ones. Eggs in the
expansion hacks keep their species, so they're flagged (`Mon.isEgg`) and drawn with `NativeConfig.eggSpecies`'
icon (SoulGold 1578, Lazarus 1561: gSpeciesInfo's unnamed last entry; Heart and Soul / Seaglass: none found). Its art is smol-compressed:
`RomBlob(smol = true)` blobs go through `Smol.decompressAny` (tile modes 1-6 and the tilemap mode 8),
`scripts/smol.py` is the generator's twin. The bag's night sky (`bagbg/soulgold.png`) is a
`BagPalette.backdropArt`, drawn still (the game scrolls it). Its Johto map is Emerald's region_map.c
with smol art (`SG_REGION_*` -> `regionmap/soulgold.png`) and a u16 cursor grid
(`RegionLayout(cellBytes = 2)`, two layers), placed a row higher than Emerald's: offset (1, 1). Its
POKéDEX (`POKEDEX_SOULGOLD`): no Emerald-style nationalMagic (the game never sets one), so the tab
opens on Johto like the game; FLAG_SYS_POKEDEX_GET is 0x98D (to open its dex headlessly).

**Emerald Rogue v2.2.1-EX** (`NATIVE_EMERALD_ROGUE`): source is public (Pokabbie/pokeemerald-rogue,
`expansion` branch = v2.2.1, cloned into `$DECOMPS/pokerogue`) for struct layouts; addresses come from headless
captures of the user's save (pulled from the Thor's SD card: `/storage/XXXX-XXXX/RetroArch/saves/mGBA/`) and
the ROM. 104-byte party mons (`NativeConfig.monStride`); one sorted 450-slot bag behind 9 `gBagPockets` views;
SaveBlock2 key `+0x4C`; the hub (mapsec 0) is named by `SaveBlock2.pokemonHubName` (`hubNameOff` ->
`Telemetry.mapSecName`); icons from `gSpeciesInfo` / `gItemIconTable` plus `gRogueItems` for its own items
(`IconTables.extraItemIconTable`); item names and Rogue's mapsec table + grid on Emerald's Hoenn
map from `scripts/gen_rogue_tables.py`, which also writes Rogue's moves (Mainline table - its Revised mode's
isn't read), species types and Gen 6+ type chart (vanilla type ids + Fairy 18). Battle globals came from live
`dumpFixture` dumps mid-battle on the Thor (`emerald_rogue_battle` fixture): battle_main.c's EWRAM_DATA keep
their declaration order, and `BattlePokemon` (0x60) / `BattleStruct.monToSwitchIntoId` (0x3C) offsets were
confirmed by compiling Rogue's headers with host `clang --target=arm-none-eabi` (stub `string.h`, empty
`generated/*`). Touch battle input stays off.

**Glazed / Emerald Imperium / Quetzal (2026-10-09)**: three more BPEE hacks, found headless from the user's saves
(`glazed*`, `imperium*`, `quetzal*` fixtures). **Glazed 9.2.0** is an in-place binary edit of retail Emerald: its RAM,
code and table addresses are retail's (compare literal pools word for word with retail - only the type chart moved),
its names sit in retail's 412 / 355 / 377 slots (`gen_glazed_tables.py`), FAIRY is type 9, its own Tunod / Johto
region map is written over retail's blobs (`GZ_REGION_*`, a 64x32 tilemap). **Imperium v1.3.1** is expansion 1.10.0
(`gen_expansion_tables.py imperium`, `IMP_REGION_*`): 1.10 also packs experience into 21 bits (`Mon.masked`). **Quetzal**
is its own engine: a 104-byte plaintext struct (`QUETZAL_PARTY_MON`: 10-bit HP at +0x23, egg = IV bit 30), its own
SaveBlock1 layout and a "BAG3" bit-stream bag (`Bag3Layout`) instead of gBagPockets (`gen_quetzal_tables.py`). Its wild
Pokémon walk the grass (no random encounters): script a battle (setwildbattle takes a second mon's fields;
ScriptContext_SetupScript 0x080DB9CC). Its Town Map is FireRed's Kanto / Sevii art, pixel for pixel, redrawn for Emerald's
region_map.c (8bpp affine, `QTZ_*`) 3 tiles left / 2 up of FireRed's screen, and its mapsec ids are FireRed's: FireRed's
rects and grids, shifted (`mapSecDataQuetzalOnMap`). Its Hoenn is Emerald's map byte for byte and its Johto its own (`QTZ_JOHTO_*`, Emerald's palette; the game loads them at 0x0818A7xx): the ROM's boxes +1, +2 (gRegionMapEntries is `{x, y, w, h, names**}` from 0x09229554), images 4 and 5, a tap goes by the boxes (no cursor grid read). Glazed's and Quetzal's party menus are Emerald's slots on TMT2's olive stripes.
DEX: Glazed is `POKEDEX_EMERALD` (retail's tables rewritten in place, its own 1..386); Imperium's is gSpeciesInfo-based;
Quetzal's needed new shapes (`entryCategoryPtr`, `BaseStatsLayout`, `DexFlags.seenLevels` / `caughtRegions`). CARD:
`CardStyle.GLAZED` (its badges / pics / font, 7-digit money, `NativeConfig.maxMoney` 9,999,999) and `.IMPERIUM` (its font,
three relabelled lines); the card's "all Hoenn caught" star reads each game's own regional list. Quetzal has no card on its
menus (Emerald's card code survives, reachable only from the cable club) and would need an outfit-based player pic, flag
banks and per-region badges: no CARD tab there. TMT2's battle block is its own order (PP at +0x26, `TMT2_BATTLE_MON`);
Amethyst's is rev 0's plus rev 1's three foe fields, its own target-select handler (`*_battle` fixtures).
R.O.W.E. v2.x (BelialClover's own pokeemerald fork, no expansion): a bit-packed 0x4C-byte plaintext struct Pokemon with no
IVs (`ROWE_PARTY_MON` / `decodeRoweMon`; nature stored, not PID % 25), vanilla-shaped grown tables (`gen_rowe_tables.py`;
u16 base stats: `BaseStatsLayout.statsU16`), three region maps picked by gMapHeader.region (`RW_*`), a 10-pocket bag; the
ROM carries its own symbol table (0x08FB0670) naming most globals. Its system flags were renumbered (none of 0x800+ set on
the save), so no CARD or GUIDE yet.
Rogue's DEX: a 2-bit state per *species id* (`DexFlags.bySpecies` / `seenOrCaught`: pokedexBitFlags1 bit 0, ...2 bit 1),
its own species names (`SpeciesNamesRogue`: ids are national only up to 905). Heart and Soul's map: its Pokégear's
Johto + Kanto map (`HNS_REGION_*`, smol; the JK entries + grid, MAPSEC_NONE 0x7D) - FLAG 0x8FF picks it in game.
Guides for the three (live pages only, no area data): Glazed's Tunod gyms; Imperium's (0x78-byte trainers, a 24-byte
`WildLayout`, random Elite Four teams as variants); Quetzal's three regions as separate campaigns (`GameGuide.bossesFor`
by map group, NORMAL / HARD variants, Johto / Kanto trainers in `altTrainers`, `GuideTables.flagBanks` / `varBanks` for
its 0x1000+ flags and 0x5000+ vars). Quetzal's Johto maps (groups 34-35) name their sections from a
table of their own (0x0922A7E8): `NativeConfig.altMapSecGroups` reads them as 0x100 + id, where the generator puts them.

**Royal Sapphire v1.7 (2026-12-05)** (`NATIVE_ROYAL_SAPPHIRE`): retail **Sapphire rev 1** edited in place but padded to 32 MB,
so detect()'s `OTHER_RETAIL_CODES` branch hashes an oversized AXVE / AXPE ROM before bailing on the 16 MB limit
(`TelemetrySampler.rubySapphireHackConfig`); both ROMs hold zeros at 0xC4-0xC9, so mGBA's RTC leaves the bus hash equal to the
file's. Its names / types / moves / places are a diff over Sapphire's (`hackTextRoyalSapphire`, `scripts/gen_royal_sapphire_tables.py`),
and **only gWildMonHeaders moved** (0x0839D2B4 -> 0x0859E840, 109 headers to 97): that's `GUIDE_TABLES_ROYAL_SAPPHIRE`, and without
it HERE / the HUD's WILD / the DEX's AREA silently find nothing. A hack with its own text counts as a `rebuild` to
`tmCandidatesFor` / `flashCandidatesFor`, whose rebuild branch knew only BPEE - an AXVE / AXPE header got an empty list, so the TM
screen and FLASH were off until that branch learned those codes. EXPAND and the field reads take retail Sapphire rev 1's row
through `retailTablesCrc` (no `gen_wide_tables.py` row). docs/DEVELOPMENT.md's "Royal Sapphire", ROM_FEATURES' note 99.

**Light Platinum+ (2026-12-10)** is the same kind of hack at retail Ruby rev 0's own 16 MB (`NATIVE_LIGHT_PLATINUM` over `port_axve0`), so that branch hashes every AXVE / AXPE ROM now, whatever its size; its own map / boxes / grid go by `runningLightPlatinum`, and the save editor turns its saves away (`NOT_RETAIL_SAVES`: its species aren't Ruby's). ROM_FEATURES' note 104. The game without the "+" (`NATIVE_LIGHT_PLATINUM_ORIGINAL`, note 132) is its own text and map: `runningLightPlatinum` is false for it.

**Emerald Kaizo v2.0 (2026-10-11)**: retail Emerald edited in place (16 MB, 95% byte for byte): retail's code, RAM and
save, so `NATIVE_EMERALD_KAIZO` is `NATIVE_EMERALD_RETAIL` + its moves and its wild table. It replaced 29 moves and
rebalanced 217 (names, types and powers from its gBattleMoves) - a `GameText` (`KAIZO_TEXT`, `gen_emerald_lang_tables.py
kaizo` -> `EmeraldTextKaizoGen.kt`), so its names show as the ROM has them; gWildMonHeaders moved to 0x08E3D4A4
(`GUIDE_TABLES_EMERALD_KAIZO`); trainers, base stats and TM compatibility are rewritten in place (read live). Detected by
the small-BPEE hash check. The user has no Kaizo save: the `emerald_kaizo*` fixtures are retail Emerald's save booted in
it. The GUIDE's hand-written pages are retail Emerald's; NEXT BOSS and HERE read Kaizo's own tables.

**Elite Redux 2.65.3b / 2.65.4.1b (2026-10-16)** (`GameKind.ELITE_REDUX`, `NATIVE_ELITE_REDUX_*`): its own pokeemerald rebuild
(gcc), 32 MB BPEE; its source is public but untagged, so every address came from the ROMs and headless dumps of its one save
(`~/Downloads/Game ROMs & Emulation/rom saves from discord/saves/`). It breaks several engine assumptions, each a switch now:
a packed plaintext 0x4C-byte party mon (`ELITE_REDUX_PARTY_MON`: no IVs - all 31, `speedDown` = Speed 0 -, the nature stored);
a 0x68-byte BattlePokemon with species at +0x14 (`BattleMonLayout.species` / `stats` / `statStages` are fields now); the bag one
owned bit per item, no counts (`NativeConfig.itemFlagsBag`, `bagHasCounts`: the ITEMS tab drops "× N"); money plain (it zeroes
the encryption key); a battle menu with no BAG (`battleHasBag`) whose cursor values are FIGHT 0 / POKéMON 1 / RUN 2 / INFO 3 and
whose moves are a column (`BattleInputController.MenuCells.ELITE_REDUX`, picked by the activity for this kind); species ids to
2901 (BestEffort's MAX_SPECIES 4095); dex flags by dex number in SaveBlock1, ability names behind pointers
(`PokedexTables.abilityNamePtr`), categories behind pointers up to 20 chars, trainer names behind pointers
(`GuideTables.trainerNamePtr`). Its gym leaders have several teams levelled to the level cap: no NEXT BOSS, HERE only. Emerald's
party slots (names in its mixed case), backdrop, bag and Hoenn map (RomArt finds them in its ROM). The builds differ: EWRAM past
the battle globals +8 in 2.65.4.1b, every ROM table moved (`eliteRedux265_3`: 2.65.3b's few name / type / move differences).
2.65.5.2b (2026-12-10, `eliteRedux265_5`, its added moves / items as differences too): each RAM global found by how many of the
code's words point at it (the same count as 2.65.4.1b's, a shift apart), then read in dumps; do the next build that way.
EXPAND / field reads / WILD ENCOUNTERS (2026-10-16): its own WIDE rows on the EX family (R.O.W.E.'s 12-bit metatiles / 2048
primaries, object gfx ids 271+ from vars, no sprite palette tag list: SPRITE_PAL_TAGS 0 like Rogue), exact on both builds; its
wild switch 0x0203D214 / 0x0203D21C (2.65.4.1b reads the player's coordinates before the header lookup: gccRead's call window is
11 lines now). Its R button is an auto run of its own. Trainer battles: gBattleTypeFlags' TRAINER is vanilla's 8, gEnemyParty the same packed mons (`elite_redux_trainer*` fixtures); a single
battle never opens the target screen (no move targets user-or-selected), so its handler was read in a forced double battle.
No field items, FLY or card; its START menu has its own PC.

**Team Rocket Edition: Dragonsden Version 1.5 (2026-10-21)** (`GameKind.TEAM_ROCKET`, `NATIVE_TEAM_ROCKET`; not FireRed Rocket
Edition): DragonsdenTV's closed BPEE build (32 MB, gcc) on an older pokeemerald-expansion - vanilla struct shapes with expansion's
ids (National Dex species to 1395 = SPECIES_EGG, 755 moves, expansion's items in vanilla's 44-byte gItems, 36-byte base stats).
Mapped from its one save (`~/Downloads/Game ROMs & Emulation/rom saves from discord/mGBA Romhack Saves/Pokemon - Team Rocket
Edition.srm`) and the ROM; the version is on its START menu. Gotchas: the party mon is vanilla's encrypted 100 bytes but
language + flags share +0x12 (hasSpecies bit 4, isEgg bit 5) and the OT name starts at +0x13, so expansion's Mint XOR must stay off
(`PartyMonLayout.natureModifier`); BattlePokemon is 0x5C (a third type at +0x24); monToSwitchIntoId is gBattleStruct + 0x62; its
setwildbattle takes a second mon's fields (ScriptContext_SetupScript 0x080CEDC5); its Kanto / Johto towns are Hoenn maps under
Kanto names (the save's "Rustboro" is CELADON CITY, mapsec 0x5E); gItems has a few slots whose itemId is another's (names go by
slot). Its party menu is Emerald's slots on FireRed's teal backdrop (`buildGameBackground`). No DEX (a regional order of its own:
the summary shows CROBAT as No. 067), region map, EXPAND, field reads or field items yet; GUIDE is HERE only.

**Team Rocket Edition 2026, Spanish v3.0.9 (2026-11-01, aelias22's PR #352)** (`NATIVE_TEAM_ROCKET_V3`, `teamRocketV3` under
`GameKind.TEAM_ROCKET`, set by the Poller like `eliteRedux265_3`): a rebuild on expansion 1.14.4 with none of v1.5's addresses, so
its own config (`[config.team_rocket_v3]`) and tables (`gen_expansion_tables.py team_rocket_v3`, Spanish charmap). Its bag's eight
pockets show as eight tabs (`activePocketOrder`, `TEAM_ROCKET_V3_BAG_POCKET_ORDER`, `POCKET_MEGA_STONES`); DEX from its gSpeciesInfo
(1-1062); seven region maps (RomArt's `TR3_*`, a section's map picked by its id range, `region_maps` in the generator). No EXPAND,
field reads or field items. v3.1 (2026-11-12, `NATIVE_TEAM_ROCKET_V3_1`) is the same RAM and tables, its ROM moved (`gen_expansion_tables.py team_rocket_v3_1` checks the tables
equal, `same_as`).

**Wishes of Tomorrow 1.2.6 (2026-10-22)** (`GameKind.WISHES`, `NATIVE_WISHES`): FlatFoot Labs' closed BPEE build (32 MB) on
pokeemerald-expansion 1.15.3 (its RHHEXP block). No save existed: two new games played headless (randomizer off / on), party,
bag and dex flags given through its own script commands (`callnative ScrCmd_createmon` 0x0A200DD5; FLAG_SYS_POKEMON_GET 0x880:
896 trainer flags), saved in game next to RetroArch's. RAM by literal-pool reference counts against a build of the expansion tag
(`nm`; its globals sit a constant few bytes off the reference's), each then read live. Its BattlePokemon is 0x88, its struct
Trainer 0x38 (gTrainers[3][896], EASY empty); a Mega Evolution is its own species id (TYRANITAR 926). Its first-A-is-swallowed
main menu needs two A presses headless. Its **randomizer** swaps species at run time (wild and trainers, never the ROM's tables)
by a hash of species and SaveBlock2's trainer ID (`WishesRandomizer`, checked against the game's own function); the GUIDE's wild
lists and the DEX's AREA follow it through `GuideRandomizer` (`GuideTables.trainerIdVar`). DEX: expansion's Hoenn list (u32
entries) + National. MAP: its JOKAIM TOWN MAP, Emerald's kind of 8bpp affine screen with smol art (RomArt's `WSH_REGION_*`,
the first of six regions in its map code's table at 0x08CDC868 - the others, FireRed-style Kanto / Sevii and one more, the game
never shows for its places), its own cursor grid (`place_min` 0xD1) and Emerald's Brendan / May heads, as in the game. No
EXPAND, field reads, field items (so no FLY) or card yet; GUIDE is HERE only.

**Dreamstone Mysteries (2026-10-23)** (`GameKind.DREAMSTONE`, `NATIVE_DREAMSTONE`; dsmyst's Cormoria, BPEE 32 MB, no version in
the game - its debug menu's EXPANSION VERSION says "v1.11.2 Development Build"): closed, so pokeemerald-expansion's 1.11.2 tag
built plain (Debian's arm-none-eabi-gcc 12, in a container) was the map - every RAM global sits within a few bytes of that
build's, then checked in dumps, and struct offsets came from `offsetof` compiled against its headers. No save existed: a new
game was played headless and given five Pokémon through its own `callnative ScrCmd_createmon` (0x0A1EDA35: side, slot 6,
species, level, a u32 of optional-field bits) - `~/Documents/RetroArch/saves/mGBA/Pokemon Dreamstone Mysteries.sav`, the
`dreamstone` README. Gotchas: its script commands run through the ROM's 0x0A000000 mirror (a ROM scan for 0x08 code
pointers misses gScriptCmdTable, 0x0826CF9C; find it in the script context in RAM instead); the field-controls lock is the
byte 0x030015C0 (its ScriptContext_SetupScript also sets special flag 0x4005, which is not the lock); PC anywhere, FLY and QUICK MENU's BIKE / ROD (`FIELD_ITEMS_DREAMSTONE`, its own key
item ids in `KeyItems`) but no bag USE; its map-name sign is expansion's Black / White banner (pk_wide.c's `bannerSign`);
its player always runs (`find_wide_addrs.py` takes two-tile steps); gTrainers is [3][855] by difficulty
(var 0x40A8; 0 reads the first table where it has a team: `altTrainers`); the clock seeds the RNG, so a fair fight replays
differently each run (`dreamstone_trainer_next` pokes the foe's HP). Imperium's gSpeciesInfo DEX (`POKEDEX_DREAMSTONE`: its
own 315-entry Cormoria list, which the game titles HOENN), party palette and backdrop; Emerald's bag; its TOWN MAP is a
FireRed-like screen (RomArt's `DSM_REGION_*`), no player head (the player picks one of five looks).

**Monomyth v1.0 (2026-10-31)** (`GameKind.MONOMYTH`, `NATIVE_MONOMYTH`; Team Monomyth's Athanto game): its own game code

**MONE** (32 MB), so it rides `HACK_GAME_CODES` like Ultra Violet's PUVV and is detected by hash. A closed pokeemerald build
(gcc): globals sit in EWRAM behind section anchors, so a literal-pool word points near a variable, not at it - find RAM by
diffing dumps, not by counting pool references. Vanilla's shapes with its own twists, each a switch now: party substructs
XORed with a key of its own (`PartyMonLayout.monomythKey`, its box decryption at 0x08068198), 250 flavour-only natures
(`monomythNature`, carried as `MONOMYTH_NATURE_BASE` + index so no stat arrows), a rearranged 0x58-byte BattlePokemon
(`MONOMYTH_BATTLE_MON`), a struct Main in its own order (`frameCounterOff`: no intrCheck; inBattle 0x17 bytes before callback1, at 0x02020601), 4 bytes
before SaveBlock1's `pos`, the key at SaveBlock2 +0x40, its own EXP curves past Lv70 (`expTablesMonomyth`) trainer
parties behind a u32 (`GuideTables.trainerMonStrides` / `trainerMonHeader`) and party icons packed by its own tile coder
(`MonomythIcons`, `monIconPacked`: an ARM routine at 0x081C4284 it runs from the stack). Its system flags sit 0x20 above vanilla's
(POKéMON 0x880, badges 0x887+), Heroic mode is flag 0x8A3. The user's save (`~/Documents/RetroArch/saves/mGBA/Pokemon
Monomyth (v1.0).srm`, a copy of theirs) is every fixture's; its setwildbattle takes species, level, item, a byte and a word
(ScriptContext_SetupScript 0x08090871). Tables: `scripts/gen_monomyth_tables.py`. DEX: `POKEDEX_MONOMYTH` (its one ATHANTO dex: 0x28-byte entries with 14-byte
categories, smol front pictures, packed egg groups: `BaseStatsLayout.eggGroupsPacked`, `EvoScheme.MONOMYTH`). MAP: its
PokeNav's ATHANTO MAP (RomArt's `MMY_REGION_*`, a mode-0 text screen of its own; one head for either gender). EXPAND and
field reads have a WIDE family of its own (`PK_WIDE_FAMILY_MM`: inBattle at -0x17 from callback1, `CAMERA_WIDE` s16 camera
offsets, `MAX_SPRITES` 80; it doesn't rewrite DISPCNT each frame, so mgba_dump's `layers` goes before the boot); PC
anywhere is special 57 (`FIELD_ITEMS_MONOMYTH`); STEADY needed `M4aSongs`' flipped-header signature. Its StandardWildEncounter has no switch (no WILD ENCOUNTERS),
and a look-alike gcc shape there taught `WildEncounters.gccRead` to want the HEADER_NONE compare. FLY (2026-12-18, `FLY_MONOMYTH*`) is
Emerald's heal warp, but it has no FlagGet (flags read from SaveBlock1 + 0x18C4: `FlyFns.flagsPtr`) and its party menu offers Fly
by bit 4 of GetMonData(mon, 89), not by the move (`moveBitField` / `moveBit`). No bag USE, card or far-off characters in EXPAND.

**Monomyth v1.1 (2026-11-04)** (`NATIVE_MONOMYTH_V1_1`, still `GameKind.MONOMYTH`): v1.0 rebuilt, the RAM and save unchanged (every pool word
pointing at RAM reads the same; v1.0's save is its fixtures'), the ROM moved, one table set for both (`gen_monomyth_tables.py` with both ROMs
checks it). Its header's game code is **BPEE**, so it's found by hash with the big BPEE hacks, and anything going by game code sees Emerald:
`fanfareSongId` turns it away by its title, so it borrows a fanfare like v1.0 (it has its own song table; which song is its level-up isn't mapped). The next build: map the ROM by word pairs (v1.0 word -> the word at
the shifted place) before anything else; if the RAM words still agree, it's a config over this one. **v1.2 (2026-11-16)**: they didn't all agree -
a word went in before gMapHeader (it and the RAM after it +4, the battle globals not), so check every RAM word, not a sample; its one changed
table entry is an overlay (`moveDataMonomythV1_2`, `monomythV1_2`, `gen_monomyth_tables.py`'s NEWER_DIFFS).

**Emerald Legacy v1.1.4 (2026-10-14)**: BPEE, 16 MB, but a rebuild - its public source (`$DECOMPS/pokelegacy`, tag V1.1.4)
built with agbcc is the release byte for byte, so take every address from that ELF (`nm`) and every struct offset / constant
from agbcc compiling `offsetof` against its headers, never from retail. Runs as `GameKind.EMERALD` under `LEGACY_TEXT`
(`emeraldLegacy`, like Kaizo); anything keyed on `"BPEE"` / EMERALD with retail addresses must check `emeraldLegacy` first
(switch, RegionMapWatch, field items, the PC BOXES editor refuses it). Its SaveBlock1 grew (120-slot ITEMS, 960 trainer
flags: system flags at 0x8C0), species 412-414 are Deoxys forms (egg 415, flagged), ~40 maps pick a second wild header by
a var (`GuideTables.wildSetVars`), its card has a fifth star (MEW) on a black card (`CardStyle.LEGACY`). docs/DEVELOPMENT.md.

**Orange Islands / Unbound FR / Quetzal ES (2026-10-09)**: **Orange Islands** (`GameKind.ORANGE_ISLANDS`,
`NATIVE_ORANGE_ISLANDS`) is retail FireRed rev 0 edited in place at 16 MB - the size of retail, so detect() now hashes a
small BPRE ROM once too (like Seaglass's BPEE check; an unknown hash falls through to retail). Its two builds (Beta 5.7
and an unversioned one, `*_UNVERSIONED_SHA1` -> no version on the site) share every address. Retail rev 0's RAM and battle
code; its own names, CRYSTL type 23 + chart, repointed wild headers (`gen_orange_islands_tables.py`); its archipelago map
comes from `RomRegionMap`; FireRed's party art over its cream stripes; no CARD (its card is its own art). **Unbound v2.1.1.1
FR** is English Unbound's code and RAM with French text: `NATIVE_UNBOUND_FR` (the Poller sets `nativeCfg` for it; English
Unbound still leaves it null), names via a `GameText` keyed `UNBOUND_FR_TEXT` over Unbound's own moves / map sections
(`GameText(englishMoves = ...)`), `gen_unbound_fr_tables.py`; its header's revision byte is 0x9E, so `RomRegionMap` turns
away only rev 1 now. Its Spanish v1.25 build with the Mega Evolutions (`NATIVE_UNBOUND_ES_ZA`) moved its species / item
tables but still carries the old ones, so a table probe passes there for either build: it goes by hash, and `unboundEsZa`
(its `romGameCode`) moves UnboundIconSource's and the bag's tables. **Quetzal Spanish** (`NATIVE_QUETZAL_ES`) is English's RAM with every ROM address moved (mapped
through English's literal pools). Both Quetzal releases carry English / Spanish / Latin American / Portuguese names and
pick them per kind from the save's IDIOMA options: `readQuetzalNames` -> `quetzalNames` (set by the Poller every sample),
overlays in `QuetzalNamesGen.kt` (`gen_quetzal_tables.py --languages`; Portuguese not generated). Quetzal's money passes
999,999 (`maxMoney`). Headless saves: `orange_islands(_battle)`, `unbound_fr`, `quetzal_es(_battle)`, `quetzal_johto` (a
second English save, in Johto's map groups). Orange Islands' battle POKéMON switch would need a `switchAddrsFor` entry
(FireRed's list menu, gPartyMenu 0x0203B0A0) - not added (PokeDaisyActivity).

**Quetzal Alpha 0.8.4 (2026-10-13)**: English / Spanish and their Moemon Hotfix builds (`NATIVE_QUETZAL_V084`, `_ES`,
`NATIVE_QUETZAL_MOEMON_V084(_ES)`; `quetzalV084` on the config -> ActiveTables' `quetzalV084`, set by the Poller like
`amethystV141`). The release before Alpha 9, Hoenn alone (34 map groups): Emerald's region map art and rects, vanilla
`gRegionMapEntries` (one language a build, no LUGARES option - `readQuetzalNames` skips that byte), vanilla gBagPockets
(11 pockets, quantity ^ key) instead of BAG3, caught = a seen level of 2+ (`DexFlags.caughtFromLevel`, no per-region
arrays), its own gMain / save pointers / handlers, 16 moves of its own power (`QuetzalV084Gen.kt`, `gen_quetzal_tables.py
--v084`, which checks every other table against Alpha 9's: species / items are Alpha 9's first 1520 / 879, egg 1520).
The Moemon builds are their base build's code and tables, moved; only the pictures differ. **No 0.8.4 save exists**:
Spanish Alpha 9's loads in all four (English Alpha 9's stand in Kanto / Johto and fade to black), party / money / map /
dex intact, its bag misread by 0.8.4 as by our decode (the game's own bag screen shows the same junk). Fixtures
`quetzal_084`, `quetzal_es_084`, `quetzal_moemon_084`, `quetzal_moemon_es_084` and their `_battle`s; **the Moemon battle
dumps had the build's decompressed battle sprites and their palettes zeroed** (its pictures are never committed - do the
same for any new Moemon capture). Cursors, the four handlers and the POKéMON switch (gPartyMenu 0x0203EA08, a list) were
checked headless on all four. No EXPAND (not mapped).

**Quetzal Alpha 9 v1 (2026-10-15)**: English / Spanish (`NATIVE_QUETZAL_V1` / `_ES_V1`, `quetzalV1`): v0 rebuilt, v0's RAM, every ROM
table moved (each checked equal to v0's, `gen_quetzal_tables.py --v1`, `QuetzalV1Test`); the v0 saves load in it. Its bag is a new
`BAG4` record (`Bag4Layout`, read before `bag3`: v1 rewrites a v0 BAG3 on load) whose item lists are in the ROM - a fixture test
needs the ROM file (`RomFileReader.withRam`). Spanish v0's dex config read English's evolution / learnset tables until then.

**Recharged Emerald (2026-10-14)** (v2.2.5, v2.2.8, Rebalanced v2.2.8; `NATIVE_RECHARGED_EMERALD_*`): Jaizu's pokeemerald rebuilt
with modern gcc, like Recharged Yellow, but on Emerald's ids, so it runs as `GameKind.EMERALD` with `ActiveTables.emeraldHack` (a
`HackText`: the class the FireRed hacks' `fireRedHack` uses, renamed from FireRedHackText) laying its names (mixed case, `ownCase`)
and Rebalanced's types / move powers over Emerald's (`gen_recharged_emerald_tables.py`). Anything keyed on EMERALD + BPEE that
assumes retail's RAM must check `runningEmeraldHack` (the POKéMON switch does; RegionMapWatch and FIELD items gate themselves by
reference counts / CRCs). Its SaveBlock1 differs past the bag (6 pockets, flags +0x1344), so retail Emerald's save boots it only
rewritten by `scripts/convert_save_recharged_emerald.py` (converted saves next to RetroArch's; `recharged_emerald*` fixtures).
Rebalanced has 4 more bytes in front of both save blocks (`saveBlock1PosOff`, `playerGenderOff`) and 0x24-byte wild headers. The
game-clear flag moved to 0x863. Its art is recompressed and partly redrawn, so it has its own RomArt fingerprints (`RE_*`: `partyre/`, its backdrop, its Hoenn
map and map heads, found by matching VRAM against the ROM's LZ77 streams). FIELD items come from its config
(`NativeConfig.fieldItems`, see USE on a Pokémon below). No EXPAND (its overworld sprites load tiles at run time), FLY or CARD.

**Super Mariomon (2026-10-11)**: six releases (`NATIVE_MARIOMON_*`, `GameKind.MARIOMON`), an old pokeemerald-expansion
built with agbcc - retail Emerald's code word for word where the expansion left it, so its RAM came from retail's literal
pools (`pref`-style: the bytes before each pool word matched in the ROM) and was then checked in captures. Two RAM layouts
(v1.5.x; v1.2.1-v1.4.2, most EWRAM 0x100-0xA00 lower) and two table sets (`mariomonV13`, set by the Poller like
`amethystV141`; `gen_mariomon_tables.py`); v1.4.2 (2026-12-10) mixes them (`mariomonV14`: v1.5's species and icons,
five types of its own, v1.3's moves and map), so a table choice keyed on `mariomonV13` alone must ask it too. Gotchas: its saves use 4084-byte sectors and v1.5 grew SaveBlock1 (a Medicine
pocket at its end), so v1.3 / v1.2.x call the v1.5.1 save corrupt - `scripts/trim_save_block1.py` cuts it to 0x3E28 and
they load it with the same party (their fixtures). Species names 387-905 are blank (the Mario species start at 906: dex
No. != species id); gTypeEffectiveness is u32 uq4.12 (not u16); struct Item has no itemId (0x28 bytes); struct Trainer is
0x2C bytes with two more parties picked by flags 0x29 / 0x885 (NEXT BOSS shows the default one) and TrainerMons without
moves get their level-up moves (`GuideTables.learnsetPairs`). Its region map's tilemap names 21 tiles past its graphics
(bottom right, under the game's text box): `emeraldRegionMap` leaves such cells transparent. The party menu is a 2-column
grid where DOWN walks 0 -> 2 -> 4 -> 5 (`grid = true`). The TATTLEDEX is its WORLD dex (sHoennToNationalOrder): 152
entries in v1.5, the 153rd (BOWSER) hidden like Emerald's Jirachi / Deoxys. No CARD: its MARIO card is its own art.
