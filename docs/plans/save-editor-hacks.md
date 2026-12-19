# Save editor and trades for ROM hacks

Branch `feature/save-editor-hacks` (2026-11-25). The SAVE EDITOR / TRADE SAVES / MISSING / COLLECTION read a save with
the rules of the game it belongs to, not always retail's.

## How it works

- `Gen3Rules` (shared `companion/data/save/Gen3Rules.kt`) is everything the editor asks of a game: names, base stats,
  abilities, gender ratios, growth rates, learnsets, TM / HM moves, which items go in which pocket, the regional dex, the
  egg's species. Retail's come from the generated tables (`RetailGen3Rules` over `Gen3GameData` / `Gen3Legal`); a hack's
  are read from its ROM (`RomGen3Rules` over `Gen3RomTables`).
- The tables a hack's rules need come from its `NativeConfig` (`gen3RomTables`: the dex's evolutions / TM tables, the
  guide's learnsets, `itemDescs`' gItems) plus the names and gBattleMoves, which the configs don't carry: found by
  `Gen3RomScan` (a 32 MB ROM) or, for a hack edited in place, retail's own addresses (`InPlaceBase`).
- A save file carries its rules (`Gen3SaveFile.rules`, `Gen3SaveData.rules`): `Gen3SaveReader.open(path, format,
  rules)`. A hack edited in place gets its tables where retail's code points (`InPlaceBase.pools`: the Game Freak header's
  and the literal pools' words, a majority vote; a rebuild's words disagree and it keeps retail's). `Gen3SaveReader.formatFor` picks a hack's `Gen3SaveFormat` by the ROM's SHA-1 (`HACKS`); `rulesFor` gives a
  hack its rules, a non-retail English FireRed / Emerald cart (a randomizer's output, an unknown in-place edit) its own
  ROM's at its base cart's addresses with retail's family, and a retail dump retail's tables.
- `Gen3Rules.family`: trades only link two saves of one family (`Gen3Trade.linkBlocker`). Retail and randomized carts are
  `RETAIL`; each hack is its own. MISSING follows the hack's own dex; Pal Park takes only `RETAIL` saves.

## Done

| Hack | Format | Checked |
|---|---|---|
| Emerald Legacy v1.1.4 | `EMERALD_LEGACY` (its own SaveBlock1: 120-slot ITEMS, flags 0x13D8, vars 0x1510) | the save reads; an edited save (money, a Lv30 lead, balls) booted headless in mgba_dump and the game showed it |
| Emerald Kaizo v2.0 | `EMERALD_KAIZO` (retail's layout) | by hash; no save of its own (retail Emerald's boots in it) |
| Glazed 9.2.0 | `GLAZED` | the save reads (CHIMCHAR Lv6) |
| Orange Islands (both builds) | `ORANGE_ISLANDS` | the save reads (PIKACHU Lv10) |
| Ultra Violet v1.22 | `ULTRA_VIOLET` | the save reads (CHARMANDER Lv6) |
| Ash Gray (both builds) | `ASH_GRAY` | by hash; no save of its own (retail FireRed's boots in it) |
| Recharged Emerald v2.2.5 / v2.2.8 / Rebalanced v2.2.8 | `RECHARGED_EMERALD_*` (its own SaveBlock1, a Medicine pocket, no seen copies; Rebalanced's 4-byte lead, `blockLead`), its 48-byte gItems with no id (`ItemLayout.RECHARGED`) | all three saves read; edited ones (money, a level, a Medicine item) booted headless in mgba_dump and the game's RAM held each edit |
| Emerald Seaglass v3.0 | `SEAGLASS` (expansion: bigger pockets, 999 a stack, flags 0x13C0 / vars 0x14EC, the Pokédex's bits in SaveBlock1 at 0x28FC / 0x2932 for its own 430-number dex), packed records (`Gen3Rules.packedRecords`), rules from its gSpeciesInfo / gMovesInfo / gItemsInfo (`ExpansionGen3Rules`) | your save and a further one from its Discord read with every level, ability and item right; an edited one (a level, IVs, EVs, nature, shiny, a move, a held item, money, balls) booted headless and the game's RAM held each edit |
| Lazarus v2.0 | `LAZARUS` (expansion, Seaglass's way: retail's sectors, SaveBlock2's key + 0xB0 and National magic + 0x1E, flags 0x12E8 / vars 0x1414, a bag of 50 / 30 / 20 / 70 / 46 from 0x560, the Pokédex's bits at 0x32A8 / 0x3329 for its 1028 numbers; the National flag and var read off its own IsNationalPokedexEnabled), rules `ExpansionGen3Rules` (gSpeciesInfo 0xD4 a species, gMovesInfo 0x088CFAC8 0x34 a move, gItemsInfo 0x50 an item, Seaglass's fields) | your save, an older one and two from its Discord read (up to 59 in the PC) with every level, move and item named, every edit read back; an edited one (money, a level, IVs, nature, shiny, a move, a held item) booted headless and the game's RAM held each edit |
| Unbound's French / Italian / Spanish ("No ZA") translations | `UNBOUND`, English's tables (French's move names moved: 0x081B2980, named to 893; Spanish's run into other text past 922) | the French save and English's read and edit in each, every name in its language; the French save edited (its lead into box 25's last slot) booted in the French game with every edit |
| Amethyst v1.3.0 / v1.4.1 / v1.4.3, GS Chronicles v2.7.6, Sword and Shield Ultimate Plus v1.2.1.2 (all four builds) | `AMETHYST` (a TM case of 106, so Berries move), `GS_CHRONICLES` (signature 0x66290096), `SWORD_SHIELD`: CFRU's save; `CfruTables` each (TM lists by their first moves or HM moves, CFRU's 256-level EXP rows, Sword and Shield's 13-byte ability names, Amethyst's regional dex by number) | every block compared with each game's RAM; saves read and edit; edited ones booted in each game |
| Dreamstone Mysteries | `DREAMSTONE` (seven pockets, Medicine and Battle Items: `BagPocket.BATTLE`), its own pocket numbers (`ExpansionTables.pocketIds`) | the save reads and edits; an edited one booted in the game |
| Wishes of Tomorrow 1.2.6, Heart and Soul v2.0.6 | `WISHES`, `HEART_AND_SOUL` (its SaveBlock1 4 bytes longer at the front), newer gItemsInfo (names behind pointers, the pocket bits 3-7 of + 0x0A, a TM list of their own: `newerItems`), expansion 1.12+'s evolution records with conditions | both saves each (Wishes' randomizer build too; Heart and Soul's from its Discord) read and edit; edited ones booted in each game |
| Too Many Types 2 v1.5.2 | `TMT2` (its three types move gSpeciesInfo's name to + 0x2E and the growth rate to + 0x17, PP + 0x10; seven pockets) | the save reads and edits; an edited one booted in the game |
| Gaia v3.2 | `GAIA`: CFRU's chunks and parasite without sectors 30 / 31, vanilla's 14 boxes unencrypted (`cfruLite`); its parasite is RAM 0x0203C000 on (Items, Key Items, Balls and the Pokédex's bits there); FireRed-shaped rules given outright (`Hack.romTables`: 16 evolutions a species, 721 numbers, `plainRecords`) | the save reads and edits; an edited one booted in the game |
| Let's Go Pikachu / Eevee (all four builds) | `LETS_GO`: Gaia's save with FireRed's SaveBlock1 and bag, the Pokédex's bits the parasite's + 0xC8 / + 0x133; FireRed-shaped rules (987 species, moves to 510 past a placeholder at 355, gItems' ids not trusted: `ItemLayout.FIRERED_NO_ID`) | each build's save reads and edits; an edited one booted in the game, its lead in box 14's last slot |
| Elysium v2.5.0 (Parts A and B) | `ELYSIUM`: FireRed's save in CFRU's 0xFF0 chunks (`cfruLite`, the parasite's tails empty), FireRed's SaveBlock1 / PC / bag; rules where FireRed rev 0's code points | the save reads and edits in both parts; an edited one booted in Part A, its lead in box 14's last slot |
| Clover v1.3.3 | `CLOVER`: FireRed's save, its bag moved and grown in SaveBlock1 (+ 0x1850: Items 190, Key Items 30, Balls 26, TMs 58, Berries 52); rules where FireRed rev 0's code points | a save it wrote headless (retail FireRed's booted in it, the bag cleared and given items by its own script, saved from its menu) reads and edits; an edited one booted in the game |
| FireRed Rocket Edition | retail FireRed's layout; its moved moves / ability names found by following rev 0's pointers (`InPlaceBase.follow`) | retail FireRed's save (which it boots) reads with its own names and moves; an edited one booted headless with the money and the item |
| Unbound v2.1.1.1 (English), Radical Red v4.1 | `UNBOUND` / `RADICAL_RED` (CFRU's save: `CfruSave`, below), rules from the ROM (`CfruGen3Rules`: gBaseStats' hidden ability at +0x1A, 3-byte learnsets, 128 TM / HM bits, 16 evolutions a species, gItems by slot with FireRed's pocket numbers, gExperienceTables 256 levels a row) | the player's saves and two made headless with a Pokémon in all 25 boxes (saved in game) read, every PC record packs back as it was, edits read back; edited ones (money, the lead Lv30 / shiny / IVs / nature / a held item, balls) booted headless in both games, the game's RAM held each edit and all 25 boxes |
| Randomized FireRed / Emerald | retail's, rules from the ROM | over 100 species' learnsets differ from retail's in a UPR output |

`HackSaveTest` (shared androidUnitTest) covers these with the player's ROMs and saves (`-DromDir`), skipping quietly
without them. `HACK_SAVE_OUT=<file>` writes the edited Legacy save to boot.

## Safety sweep (2026-11-25)

`EditorRomSweepTest` runs every ROM in the ROM folders as the editor would take it: a GBA ROM it opens must read its
save with each party level matching its experience and every species, move and item named; Elysium and Clover open
with their own layouts (they were turned away then); each DS cart gets its own tables and trade family. What it found and what changed:
- Elysium (both parts) was offered and then called "corrupted" (it saves in CFRU's chunks): turned away then, `ELYSIUM` now.
- Retail Emerald's Magma Emblem / Old Sea Map (375 / 376) had no names (the shared table stops at 374).
- Heartfelt Gold opened as plain HeartGold (species past 493, moves past 467): `readSaveTables` turned it away; it has its own
  tables now (below).
- Blaze Black 2 / Volt White 2 Redux changed 15 TMs; the Gen 5 editor used retail Black's list for every cart: it reads
  each cart's own from its ARM9 now (`NdsArt.gen5TmMoves`). Sacred Gold / Storm Silver keep HeartGold's 100 (checked).
- DS hacks edited in place trade only with the same hack (the user's call, 2026-11-25): `Gen4GameData.family` /
  `Gen5GameData.family` (`renegade-platinum`, `sacred-gold` for both, `redux` for both), and Pal Park / Poké Transfer
  are for the retail games only.

## Heartfelt Gold (2026-11-25)

hg-engine over the US HeartGold, mapped from the player's save and its cart (`Gen4Layout.HEARTFELT`, `NdsArt.heartfeltSaveTables`):
- The save: HG / SS's footers, the general block 0xFFA0, the PC block 0x1E4FC at 0x10000 (30 boxes of 0x1000, curBox 0x1E000, the
  modified flags 0x1E004, names 0x1E008). The bag grown (245 / 92 / 101 / 12 / 40 / 64 / 26 / 30), everything after it 0x1F0 later.
- Its Pokédex (+0x14A8): retail's struct, the caught bits widened to 0xC0 bytes from +0x04 (a bit per species id), the seen bits at
  +0x400, the seen genders at +0x500 / +0x600; Spinda, the forms, Unown, the languages (to ARCEUS) and the National byte where retail
  has them. Deoxys' nibbles still sit at caught / seen + 60, which only form ids (505-512) would use.
- The record (hg-engine's pokemon.h): retail's 136 bytes, but experience 21 bits with the ability's ninth bit at bit 31 of that word
  (`Gen4GameData.hgEngine`). A hidden ability isn't one of the personal record's two: a reroll keeps it.
- The cart: personal records `/a/0/0/2` (1535, 44 bytes; abilities a byte), the level-up moves one table in `/a/0/3/3` member 0 (41
  u32 a species: move, then level; 0xFFFF ends), evolutions `/a/0/3/4` (9 x 6 bytes, a form in a target's bits 11-15), TM / HM bits
  `/a/0/2/8` member 14 (44 bytes a species; the personal records' are empty), hidden abilities member 7, item data `/a/0/1/7` at each
  item's own id (2685). Its TMs are HeartGold's.
- Checked: the player's save edited (money, a level, IVs, a nature, friendship, a new move, five Super Potions, the dex) booted in
  nds_dump, the party summary and the bag showing each, saved in the game on top and read back (`Gen4SaveTest.heartfeltGoldSave`,
  `HEARTFELT_EDIT_OUT` / `HEARTFELT_READBACK`).

## Origin HeartGold (2026-11-25)

hg-engine over the Japanese HeartGold (English patch), mapped from a player's save from its Discord and its cart
(`Gen4Layout.ORIGIN`, `NdsArt.originSaveTables`):
- The save: HG / SS's footers, the general block 0xF7CC, the PC block 0x18408 at 0xF800 (24 boxes, curBox 0x18000, flags 0x18004,
  names 0x18008). The TM pocket 151 (its 130 TMs), everything after it 0xC8 later.
- Its Pokédex (+0x13A8): HeartGold's struct with the four flag arrays (caught, seen, the two genders) 0xC8 bytes each (a bit per
  species id), Deoxys' nibbles in each array's last word (+0xC4), no language bytes: Spinda 0x324, the form bytes 0x328, Unown
  0x32C / 0x348, the international byte 0x365, the National one 0x367, Rotom 0x368, Shaymin 0x36C, Giratina 0x36D, Pichu 0x36E.
- The record: retail's 136 bytes, but the ability's id is a u16 at block B + 0x1A and block A's ability byte is its slot (0, 1,
  2 for the hidden one), not tied to the personality (`Gen4GameData.originRecord`, `Gen4BoxMon.abilitySlot`). Nicknames run to
  ten letters though the Pokémon's language is Japanese.
- The cart: species ids 1..1440 (the National Dex's 1025 are their numbers, forms after), 52-byte personal records with three u16
  abilities (0x16, 0x18, hidden 0x1A), level-up moves { u16 level, u16 move } to (0xFFFF, 0) (a level of 0xFFFF only by the move
  reminder: left out), evolutions of ten entries, item data at each id (791), its 138 machines from the ARM9 (TM93-TM130 are items
  537..574) by its party menu's rule (the move in the species' `/data/tutor_moves.narc` list or its level-up moves, RETURN anyone,
  MEW every one), abilities' names bank 711. Icons: `/data/pokeicon.narc`, 7 + 2 x id.
- A trade evolution keeps the ability's slot (`Gen4GameData.evolvedAbility`; Heartfelt's hidden one stays hidden by its own list).
- Checked: the save edited (money, a level, IVs, a nature, a new move, an item, the dex) booted in nds_dump, the summary showing each,
  saved in the game on top and read back (`Gen4SaveTest.originHeartGoldSave`, `ORIGIN_EDIT_OUT` / `ORIGIN_READBACK`).

## Not yet, and why

- **Emerald Imperium, Team Rocket Edition 2026, Generation 3 Evolved**: their save is one block (28 sectors, ids 0-27 rotated;
  Gen 3 Evolved's 18) with no
  second slot, so there's no older copy to leave as the game's fallback while writing: needs its own way to write safely.
- **The other pokeemerald-expansion hacks (SoulGold and Heartfelt / Origin HeartGold done, below)**:
  Seaglass's way in is there (`Gen3BoxMon`'s packed fields, `ExpansionGen3Rules`, `Gen3SaveFormat.dexOwnedSb1Off`). Each
  still needs its own check: its SaveBlock1 (pockets, flags, vars, where its Pokédex bits sit), its record's bits (older
  builds keep vanilla's 16-bit fields; SoulGold's 96-byte plaintext struct is another thing; Elite Redux's packed 0x4C
  bytes another), its gSpeciesInfo / gMovesInfo / gItemsInfo offsets (each entry's size and fields move between
  versions), and an edited save booted in the game. Lazarus (done) took a SaveBlock1 map against the game's RAM and the
  National Pokédex check read off its own code; the rest was Seaglass's.
  Gotchas met on Seaglass: its gMovesInfo isn't in any config (a pointer to "Pound"), a cleared party slot keeps
  ZeroMonData's worked-out stats (HP 10, the rest 5), an emptied record's nickname 11th letter lives above the
  experience, and the 0x895 beside the save-block pointers is another flag: FLAG_SYS_NATIONAL_DEX is retail's 0x896
  (IsNationalPokedexEnabled's own byte and bit, read by disassembling it).
- **Elite Redux** (looked at 2026-11-25): one 20-sector block, sectors 20-31 blank: no second slot, so it waits with
  Imperium's (above).
- **Emerald Rogue** (looked at 2026-11-25, left out: the user's call): two normal slots, 104-byte party records at SaveBlock1
  + 0x238, money + 0x4A8, one 450-slot bag; the PC's boxes 10-13 hold its own RogueSaveBlock (bytes 0x5DC1-0x8340). The
  catch is `sRunRestoreBlock`: a run's start snapshots money, party and bag and its end puts them back, so an edit to a
  save made mid-run is undone (a Pokémon moved into the party lost). It would need its in-a-run flag read and every
  mid-run save refused; its encryption key's offset (0x4C in the config, 0xAC in a source comment) wants checking too.
- **Quetzal, R.O.W.E., Monomyth, Mariomon**: their own party structs (the BOXES tab's notes in CLAUDE.md); not looked at
  for the editor.

## CFRU's save (Unbound, Radical Red)

From CFRU's public `src/save.c` / `src/pokemon_storage_system.c` and checked against the games' RAM byte for byte (saves
made headless, a Pokémon deposited in every box, saved in game):
- Chunks of 0xFF0 bytes, the footer where retail's is; the checksum sums the chunk's own size. Signature 0x08012025, or
  the hack's own (Unbound 0x01121999). SaveBlock2 0xF24 (id 0), SaveBlock1 0x3D68 (ids 1-4), the PC 0x83D0 (ids 5-13).
- The parasite (RAM 0x0203B174, 0xEC4 bytes, no checksum): 0xCC in id 0's tail (from 0xF24), 0x258 in id 4's (from
  0xD98), 0xBA0 in id 13's (from 0x450). Sectors 30 and 31 (RAM 0x0203C038, 0xFF0 each, no footer) sit outside both
  slots and are written in place.
- The PC: 25 boxes of 58-byte CompressedPokemon: 1-19 in the PC block (+4), 20-22 in sectors 30 / 31 (+0xB0C), 23-24 in
  SaveBlock1 (+0x1F08), 25 in SaveBlock2 (+0xB0). Names at the PC block's +0x8344 (15-25 counting back 9 bytes each from
  there), wallpapers +0x83C2 (15-25 at +0x8128). Unbound's box 25 is its "Preset" box. A record keeps no PP (worked out
  from the moves and PP Ups), contest stats or ribbons.
- The bag: Items in the parasite (+0x9AC, 194 slots); Key Items (+0x1F0, 75), Balls (+0x31C, 50), TMs (+0x3E4, 128) and
  Berries (+0x5E4, 75) in sectors 30 / 31. The encryption key is 0. The Pokédex's bits in SaveBlock1: seen +0x310, caught
  +0x38D (Unbound, 125 bytes) / +0x3B4 (Radical Red, 164); no National switch.
- Party records are vanilla's 100 bytes, but plaintext: the substructs in Growth / Attacks / EVs / Misc order, the
  checksum left 0, the ball Growth's 11th byte, the hidden ability the IV word's top bit.

## Rules keep only what they read (2026-11-25)

A hack's rules used to hold its whole ROM (32 MB), and the editor keeps rules for every hack ROM whose save it reads (the
game list, the collection, MISSING): with several hacks in the library the test JVM ran out of memory (`readAll` gave up,
quietly). `RomBytes.compact` builds the rules over the ROM, asks every question they answer once (every species, move,
item and ability, each learnset to level 100, every level's experience, the trade evolutions), then keeps only the 4 KB
pages that took. Rules are kept per ROM (`Gen3SaveReader.rulesFor`), so Unbound and its translations don't share names.

## SoulGold (2026-11-25)

Its save is vanilla's (0xF80 chunks, two slots of 14 sectors, sectors 28-31 left alone; sector 0's bytes past 0xFE0 are
outside any chunk and stay as they are). The PC block is 15 boxes of 76-byte records from + 4, box names + 0x859C (15 x 9),
wallpapers + 0x8623 (15), then more data to + 0x87B8 (kept). The party is 6 x 96 bytes at SaveBlock1 + 0x238 (count + 0x234),
money + 0x478 XOR SaveBlock2's key + 0xB4. Each block compared with the game's RAM (`soulgold` fixture).

The record, from the game's own GetMonData / SetMonData (v1.1.4: 0x081ED711 / 0x081EDD69, called headless on the party's
Cyndaquil with every field number, and every field set to 1 to see which bytes move):
- Header: personality 0x00, OT id 0x04, nickname 0x08 (12 bytes), language 0x14, flags 0x15 (has species bit 1), OT name
  0x16 (7), markings 0x1D, 0x1E-0x1F (bit 15 = field 87, the shiny flag); no checksum, unencrypted.
- Growth 0x20: species:11 + tera:5 (u16), held item:10 + ball:6 (u16, field 48), experience u32 (0x24), 0x28 field 20,
  0x29 unknown (0 / 4 seen), 0x2A low byte unknown, friendship 0x2B (field 40).
- Attacks 0x2C: four u16 moves (11 bits; move 4's bits 12-13 the ability number, field 56; bits 14 / 15 fields 91 / 92),
  four PP bytes (7 bits; bit 7 fields 93-95). v1.2.1 packs these differently (`SOULGOLD_V1_2_1_PARTY_MON`).
- EVs 0x38 (6), contest stats after (0x42 / 0x43 fields 57 / 58).
- Misc 0x44: Pokérus, met location 0x45, origins 0x46 (met level 7 bits, game 4, field 59 at bit 11), IV word 0x48 (IVs as
  vanilla, egg bit 30). No ribbons.
- Party: status 0x4C, level 0x50, mail 0x51, HP 0x52, max HP 0x54, Attack ... Sp. Def 0x56-0x5E. Stats work out from base
  stats, IVs, EVs and nature as vanilla's (checked on the Cyndaquil).
- Field numbers: personality 0, OT id 2, species 18, held item 19, moves 21-24, PP 25-28, experience 33, EVs 34-39,
  friendship 40, met location 45, met level 46, met game 47, ball 48, IVs 49-54, egg 55, ability number 56, level 65, max HP
  66, stats 67-71, mail 72, species-or-egg 73, IV word 74.
More fields, set one at a time from a saved state (a batch stopped the emulator): language + hidden nature 0x14 (fields 3 / 12,
expansion's byte), bad-egg / egg bits 0x15 (4 / 6), HP lost + the shiny flag in the u16 at 0x1E (10 / 11, expansion's), PP Ups 0x2A
(29), contest stats 0x3E-0x43 (30-32, 41, 57, 58), Pokérus 0x44 (42-44); 0x28 / 0x29 still unknown (field 20 is 0x28).

Built: `SoulGoldSave` turns its records into expansion's packed 80 / 100-byte ones (`Gen3SaveFormat.SOULGOLD`, unencrypted:
`ExpansionTables.plain`; the 11th letter above the experience, the 12th beside the ball, the ability number and 0x28 / 0x29 in the
ribbons word), the party appended after SaveBlock1, the PC as vanilla's with 15 boxes, and back, byte for byte. **Each slot owns two
sectors past the slots** (28 / 30 for slot 0, 29 / 31 for slot 1; 0x900 and 0x52C bytes, the pair's data the same), stamped with its
counter: a slot whose pair says another counter is "corrupted" (the game's message, then the older slot). A write copies the loaded
slot's pair onto the new slot's with the new counter and their own ids. Its sector writer (0x0822F92A in v1.1.4) also keeps 0x798
bytes of the PC block's + 0x9B00 in SaveBlock1's last sector from + 0x61A: carried along as part of SaveBlock1's bytes.
Rules: `ExpansionGen3Rules` over gSpeciesInfo (0x118, the name + 0x33), gMovesInfo (0x48), gItemsInfo (names behind pointers, pockets
0-7: Items, Medicine, Held Items, Balls, TMs, Mega Stones, Berries, Key Items: `BagPocket.HELD` / `MEGA`) and its TM list (100 TMs,
HM01-HM10). Checked: v1.1.4 / v1.2 saves (the player's and two from its Discord) read, convert there and back byte for byte and edit;
edited ones booted in v1.1.4 and v1.2 and the game's RAM held each edit. Not yet: v1.2.1 (its moves packed another way).

