# 3DS and DS games: parity with the GBA games

Working plan (2026-12-04). The bar is what retail FireRed / Emerald get today: companion data, features and
quality-of-life rows. 3DS games first (X / Y, Omega Ruby / Alpha Sapphire, Sun / Moon, X / Y Legacy, on Azahar,
Android only), then the DS games. `docs/ROM_FEATURES.md` stays the per-ROM truth; this file is the order of work
and is trimmed as items land.

Sizes: **S** = data we already hold or the cart gives, no new address. **M** = a new RAM read, mapped headless
(`n3ds_dump` / `nds_dump`) and pinned by a fixture or dump test. **L** = writes to the game or calls into it,
each proven headless and then on a device. **n/a** = the game has it itself or it can't apply.

## Where it stands (2026-12-04, after the fifth session)

Done, each with tests or renders but **none of it tried on a device**:

- 3DS: the summary's STATS (IVs, EVs, nature) and LEARN, per-form types, the player's battler from its party record;
  money on the status bar, HOME's TRAINER card and a plain CARD tab; BOXES (view only); DEX (list with SHOW, entry
  with abilities, base stats, family, areas, moves, category and Pokedex text); GUIDE's HERE; MAP as a tab with PLACES
  and ME (Sun / Moon's places too, Omega Ruby / Alpha Sapphire's own pins); item descriptions; fast-forward at FF
  SPEED and the slow motion hold; `3DS RESOLUTION`; RESTORE BACKUP; the library menu without what can't work.
- 3DS, second session: SPOILERS (loaded and fed for a 3DS game, and applied on DEX, GUIDE, LEARN and the HUD's WILD);
  the DEX list's TYPE, NAME, SORT and PARTY + PC; GAME SPEED and the SPEED CYCLE hotkey; SETTINGS without the rows
  that can't work there; GUIDE > NEXT BOSS on X / Y and Omega Ruby / Alpha Sapphire; the manual and README now say a
  3DS battle has a BATTLE tab.
- 3DS, third session: the tables in the game's code (`Gen6Code`: the machines' moves, the items' pictures): TMs / HMs
  in the DEX entry and LEARN, who can use a TM under it in the bag, item pictures in the bag and the summary (every
  family); a move's category, accuracy, PP and priority on the move page and the battle rows; GAME VOLUME / MUTE GAME
  into the 3DS core (a new native call, not built here).
- 3DS, fifth session: the foe's own record, its team and wild-or-trainer in X / Y and Omega Ruby / Alpha Sapphire
  battles (from a headless walk into two wild battles), and SHINY ALERT on them.
- DS, fourth session: GUIDE > HERE's PEOPLE (gifts, eggs, in-game trades) for Platinum and HeartGold / SoulSilver.
- 3DS, fourth session: the move page's description (the cart's own text) and its type lists by Gen 6's chart
  (`OwnTypeChart`: the shared type tables had fallen back to the old games'); HT / WT on a DEX entry; a TM named with its
  move in the bag; the STATS page rendered from a real X save (`xStats`, opt-in).
- DS: BOXES (view only), a plain CARD tab and HOME's play time and badges, the DEX's AREA, the GUIDE's EVOLUTIONS
  (the hacks too), the held Mail mark.

Check on a device before it ships (RP6 or Thor, a 3DS game and a DS game each):

1. A 3DS game's tab bar: DEX, MAP, GUIDE, BOXES and CARD appear a few seconds after the field loads, and the bar
   doesn't flicker as the place changes. Icons show in DEX, GUIDE and BOXES (they load a moment after the page).
2. Money, play time and badges match the game's own trainer card; BOXES matches the PC; a Pokemon moved in the PC shows
   within about five seconds.
3. The BATTLE tab in a 3DS battle: the code adds it whenever a battle is read, and the manual says so since this
   session. See what it shows on two screens and in the companion window, and put the manual back if it isn't there.
4. `3DS RESOLUTION` changes the picture at once from the companion, and survives a restart; ORIGINAL and 5x both run.
5. FF at each FF SPEED, and SLOWMO HOLD, on a 3DS game.
6. DS: BOXES on Platinum, HeartGold / SoulSilver and Black / White 2 (other carts than the US ones show the tab only
   if the editor's tables know them); CARD's badges; the DEX's AREA page and GUIDE > EVOLUTIONS.
7. The frame cost of the extra reads on a weak device (a 3DS game's boxes are 216 KB every fifth sample, a DS game's
   about 100 KB).
8. SPOILERS on a 3DS game: the row keeps its choice across a restart; HIDE turns unmet names into ??? on DEX, GUIDE,
   LEARN and WILD; an early save's question shows somewhere (its card may have no host over a 3DS game: then it only
   comes up on the companion, from DEX or GUIDE).
9. GAME SPEED at 0.5x and 2x and SPEED CYCLE on a 3DS game, and that FF still wins while it's on; the game starts at
   the kept speed.
10. A 3DS game's SETTINGS: no REWIND, CHEATS, SPEED OPTIONS, SHADERS or OVERLAY rows, and no group title left empty.
11. NEXT BOSS on X / Y and Omega Ruby / Alpha Sapphire against the game: the right leader for the badges held.
12. The 3DS core builds with the new `setVolume` call, and GAME VOLUME, MUTE GAME and the MUTE hotkey change a 3DS
    game's sound at once.
13. The bag's item pictures and a held item's in the summary (X / Y, Omega Ruby / Alpha Sapphire, Sun / Moon); a TM
    open in the bag shows who can use it; LEARN lists the bag's TMs; a DEX entry's TM / HM list.
14. BATTLE > SUGGESTIONS and INFO's verdicts in a 3DS battle: the shared screens work type matchups out by Gen 6's
    chart now (before, a 3DS type label matched no type there).
15. NEXT BOSS's BEATEN tag on the League in X / Y and Omega Ruby / Alpha Sapphire: absent before the first Hall of
    Fame entry, there after it.
16. DS: GUIDE > HERE's PEOPLE in Platinum and HeartGold / SoulSilver (a gift, an egg, a trade and a gym leader's TM,
    with its ball once received), and the same gifts on a DEX entry's AREA.
17. A 3DS move's page: category, accuracy, the game's description and the AGAINST TYPES lists; a DEX entry's HT / WT.

18. A 3DS battle's foe (X / Y, Omega Ruby / Alpha Sapphire): INFO's foe card shows its ability and item, STATS with
    FOE IVS on; a trainer's battle shows FOE TEAM and a wild one doesn't; SHINY ALERT's count goes up by one a wild
    battle and not on a trainer's.


Next, in order: the device checks above; the 3DS battle's own records (foe team, trainer or wild, status: items 6 and 7), which
SHINY ALERT, HUNT, NUZLOCKE and BOSS RETRY wait on; then the write features (32 on).

## Part 1: 3DS games

Today: PARTY, BAG, HOME, STATES, the one-screen battle corner, the HUD (party, minimap, WILD, TOUCH), ZOOM and
the free camera, states, FF at 300%, texture packs. Everything else below is missing.

### 1a. Companion data

| # | Gap | GBA has | Size | Notes |
|---|-----|---------|------|-------|
| 1 | ~~Summary: ability, nature, stats, IVs / EVs, held item's name, EXP bar~~ done 2026-12-04 | STATS page, FOE IVS | S | All inside the PK6 we already decrypt; ability / nature names are loaded from the cart and unused |
| 2 | ~~Types of forms (Megas, regional, Rotom...)~~ done for the party; battlers still by species | per-form types | S | Personal records' form pointer (+0x1C form stats index, +0x20 count) |
| 3b | ~~A move's category, accuracy, PP and priority~~ done 2026-12-04 (the cart's move records +2, +4, +5, +6 -> `ownMoveFacts`): the move page and the battle rows' physical / special marks. What it does is the cart's own description text (two files after the move names; Sun / Moon one before) | move page | S | |
| 3 | Base stats, abilities per species, growth rate, egg groups | dex INFO, stat recompute | S | Same personal records |
| 4 | ~~Level-up moves, evolutions, TMs / HMs~~ done 2026-12-04: the machines' moves are a u16 list in the game's code in the items' order (`Gen6Code`, every family), who can use one is the personal record's bits at +0x28; shown in the DEX entry and as LEARN's TMs IN THE BAG | DEX MOVES / EVOLVE, LEARN | S | Cart GARCs (level-up, evolution, personal's TM bits), found per family |
| 5 | ~~Item descriptions~~ and ~~item icons~~ done 2026-12-04 (X / Y `a/0/9/4`, Omega Ruby / Alpha Sapphire `a/0/9/2`: 30 x 30 pictures in the species icons' format; which picture an item draws is a u32 table in the game's code, found by its contents: `Gen6Code`; Sun / Moon `a/0/6/1`, 32 x 32 BFLIMs stored turned like their species icons). A held item's picture in the summary goes through `itemIconLookup` | bag text + icons | S | |
| 6 | ~~Battlers~~: the player's from its party record, the foe's from its own record since 2026-12-04 (form, gender, shininess, nature, IVs, ability, item: item 7). Left: stat stages | INFO cards, FOE DETAILS | M | |
| 7 | ~~Foe team, trainer vs wild~~ read 2026-12-04 in X / Y and Omega Ruby / Alpha Sapphire (`Gen6Reader.foeSide`): a battler's record +0 is the game's own Pokémon object (its record at the word +4, the party's layout), +0x210 points 0x74 into the battle's table of parties (six objects and a count each); a wild foe carries the player's trainer ID. Found by walking an Omega Ruby save headless from Slateport to Route 110's grass (`n3ds_dump` fed live) and dumping two wild battles; `aRealBattlesFoe` reads such dumps (opt-in). X reads the same (an early save walked from Vaniville to Route 2's grass, a wild battle dumped). **Not yet seen: a trainer battle (the wild test, a party of several), a device.** Left: doubles, Sun / Moon, the team's HP as the battle goes on (read when the foe that's out changes) | FOE TEAM, BOSS RETRY, SHINY ALERT | M | |
| 8 | ~~Trainer: name, ID, money, play time, badges~~ read 2026-12-04 (`Gen6Reader.SaveBlocks`, every family): money on the status bar, HOME's TRAINER card. No CARD tab yet | status bar money, HOME TRAINER, CARD | M | Save blocks live in RAM beside the bag (MyStatus is mapped; Misc / PlayTime / badges to map) |
| 9 | ~~Pokedex seen / caught~~ read 2026-12-04, per species (HOME's counts, the DEX tab's marks) | DEX tab, GUIDE "N of M caught here", SPOILERS | M | Zukan block |
| 10 | ~~PC boxes~~ read 2026-12-04 (31 boxes, Sun / Moon 32), BOXES tab on; drawn in the GBA PC's pixel look, the 3DS smooth look still to do | BOXES tab, DEX PARTY + PC, MISSING | M | Box block in RAM, PK6 box records |
| 11 | Event flags / progress: the block's address is mapped (X / Y, OR / AS; Sun / Moon's unchecked), nothing reads it yet | GUIDE done marks, NEXT BOSS | M | EventWork block |
| 11b | A trainer's beaten bit (X / Y): in the save file from 0x14D7F, a bit a trainer number (2026-12-04: all thirteen bosses' bits set in four post-League saves, none in six early ones). Not usable as NEXT BOSS's done mark: other post-League saves have League and gym bits clear again (the game resets some), so badges stay the signal. The League's done mark is the Hall of Fame's first entry instead (`SaveBlocks.hallOfFame`: bag + 0x170A0 in X / Y, + 0x17BC8 in Omega Ruby / Alpha Sapphire, the save file's block at 0x19400 / 0x19E00, found in the dumps of two real saves) | - | - | |
| 12 | Repel steps, ball count | HUD REPEL / balls | M | Misc block; balls are in the Items pocket by id |
| 13 | Player tile position (XY / ORAS) | exact map pin | M | Sun / Moon has it through the camera target |

### 1b. Companion tabs

| # | Gap | Size | Needs |
|---|-----|------|-------|
| 14 | BATTLE tab (INFO / SUGGESTIONS): the session has put the battlers on the snapshot since 2026-11-15 and nothing holds the tab back, so the manual and README now say it's there (rendered: `xBattle`). Still to see on a device, then make it whole (foe team, stat stages, doubles) | M | 1, 3, 6, 7 |
| 15 | ~~MAP tab: Town Map, the pin, tap a place for its name~~ done 2026-12-04. Sun / Moon's places too (each outdoor zone's arrival point). PLACES and ME too, and Omega Ruby / Alpha Sapphire's own pins (the boy's and the girl's: plain 16-bit pictures the decoder didn't read) | S | Town Map and spots are read already |
| 16 | DEX tab: ~~list with seen / caught, abilities, base stats, family, areas, level-up moves~~ done 2026-12-04 as its own screen (`XyDex.kt`, fed whole by the session). A SHOW filter and the Pokédex text too. TYPE, NAME (a first letter), SORT (a base stat), PARTY + PC and SPOILERS too. Left: pictures, the regional dexes' order, forms, the 3DS smooth look | M | 3, 4, 9; AREA from `Gen6Wild` |
| 17 | GUIDE: ~~HERE's wild Pokémon with caught marks~~ done 2026-12-04 (`XyGuideTab`). NEXT BOSS on retail X / Y and Omega Ruby / Alpha Sapphire too (`Gen6Trainers.Game`: X / Y's trainer records `a/0/3/8`, teams `a/0/4/0`, names text file 21; OR / AS `a/0/3/6`, `a/0/3/8`, file 22, 24-byte records with the team size at byte 7; gyms by badge bit, the League's five after the eighth, marked BEATEN once the save is in the Hall of Fame; checked on the X and Omega Ruby carts, and Y and Alpha Sapphire's carts name the same people at the same numbers with teams of the same levels). EVOLUTIONS (the party's next steps) too. Left: NEXT BOSS on Sun / Moon, which waits on its event flags (no badges to go by; found 2026-12-04 for when they're read: trainer records `a/1/0/5`, 20 bytes with the team size at byte 3 as X / Y's; teams `a/1/0/6` in 32-byte entries, level at +0x0E, species +0x10, form +0x12, four moves from +0x18; names text file 105, where the four kahunas' first battles are 23, 90, 154 and 155 and the League's four 152, 153, 149 and 156), and X / Y Legacy (their own trainer numbers: find each by name in the cart's trainer names, as the X cart test does), items on the map, hand-written pages | M | 9, 11; trainer GARCs |
| 18 | ~~CARD tab, HOME's TRAINER card~~ done 2026-12-04: a plain card in the menus' windows (`GlanceCardScreen`), not a drawing of the game's own | M | 8 (drawn in our pieces, the 3DS games' smooth look) |
| 19 | ~~BOXES tab~~ done 2026-12-04 (view only) | M | 10 |
| 20 | LEARN page: ~~the next level-up moves~~ done 2026-12-04 (`XyLearnSection`, the list alone). The bag's TMs / HMs too. Left: move advice (verdicts) | S | 3, 4 |
| 21 | HUNT, NUZLOCKE, BOSS RETRY (each lives in the shared runtime, which a 3DS game doesn't start: feed them from the session like SPOILERS and SHINY ALERT). ~~SHINY ALERT~~ done 2026-12-04 for X / Y and Omega Ruby / Alpha Sapphire (`n3dsShinyAlert`). ~~SPOILERS~~ done 2026-12-04: no shared runtime starts for a 3DS game, so the activity starts it under the title id and feeds it each snapshot; DEX, GUIDE, LEARN and the HUD's WILD hide by it | M | 7, 9; a foe's shiny bit |
| 22 | ACHIEVEMENTS | n/a | RetroAchievements has no 3DS sets |

### 1c. Playing

| # | Gap | Size | Notes |
|---|-----|------|-------|
| 23 | Resume state on launch, undo save / load | M | States exist; the save-matches-state rule must hold first |
| 24 | ~~FF SPEED, slow motion~~ done 2026-12-04 (not tried on a device). GAME SPEED too (the row was there and did nothing). SPEED CYCLE too. Left: SCENE SPEEDS, SMART FF | M | `setSpeed(percent)` exists; the battle wait is read |
| 25 | RESTORE BACKUP in the library | S | `n3ds/backups/<title id>` isn't listed |
| 26 | Stray library items on a `.3ds` (SAVE EDITOR, LINK PLAY, CHEATS) | S | Hide until they work |
| 26b | ~~Stray companion SETTINGS rows~~ done 2026-12-04: REWIND, CHEATS, SPEED OPTIONS (FF MODE, FF MUSIC, SCENE SPEEDS), SHADERS and OVERLAY are left out on a 3DS game (`CompanionSettings.notInThisGame`). GAME VOLUME / MUTE GAME reach Azahar since 2026-12-04 (`N3dsNative.setVolume`, a new JNI call: **written without a native build**, this worktree has the 3DS core off, so build it and listen). Still to look at: ASPECT, and each QUALITY OF LIFE row's N/A | S | |
| 27 | ~~RESOLUTION setting~~ done 2026-12-04: `3DS RESOLUTION` on both screens, ORIGINAL to 5x, 3x by default (not tried on a device) | S | `setResolution` exists |
| 28 | Cloud sync of the save | M | `Cloud.kt` turns 3DS away |
| 29 | Cheats | L | Azahar has a cheat engine; no JNI for it yet |
| 30 | Rewind | n/a for now | 13 MB states |
| 31 | Tips for 3DS features (ZOOM, free camera, TOUCH) | S | |

### 1d. Features that change the game (each proven headless, then on a device)

| # | Gap | Size | Notes |
|---|-----|------|-------|
| 32 | Bag USE: keep-away sprays, medicine; GIVE / TAKE | L | Plain RAM edits of party + bag (PK6 re-encrypted, checksum) on a free field, the DS `DsBag` way |
| 33 | AUTO REFILL | L | After 12 and 32 |
| 34 | WILD ENCOUNTERS off | L | Zero the zone's rates in RAM, the DS way |
| 35 | LEVEL CAP | L | Battle code patch per cart |
| 36 | POKéMON switch from the companion | L | Taps on the party screen, closed loop on the battle UI read |
| 37 | TRADE EVOS, QUICK HATCH, PC anywhere, FLY | L | Need game calls; nothing calls a 3DS game yet. Last |
| 38 | Save editor, trades, COLLECTION, MISSING for Gen 6 / 7 saves | L | A PK6 / PK7 save model behind `SaveModel.kt` |
| - | EXPAND, REUSABLE TMS, EXP SHARE, MAKEOVER | n/a | ZOOM stands in; Gen 6+ has the other two itself |

## Part 2: DS games

Retail Platinum, HeartGold / SoulSilver, Black / White and their sequels are close already. What they lack
against GBA:

### 2a. Companion data and tabs

| # | Gap | Size | Notes |
|---|-----|------|-------|
| D1 | ~~BOXES tab, DEX PARTY + PC filter~~ done 2026-12-04 (`DsBoxes`: the PC block in the SaveData's body at the file's own offset, Gen 5's live image; checked on dumps of US Platinum, HeartGold, Black and Black 2 with players' saves; the other carts the editor's tables know are read the same way, a wrong place showing no tab since every record's checksum must hold). Left: WITHDRAW / DEPOSIT | M, then L | The save editor already decodes these boxes from the file; read them from RAM |
| D2 | CARD tab: HOME's TRAINER card has the play time and badges since 2026-12-04 (`gen4TrainerGlance` / `gen5TrainerGlance`); and the CARD tab is the plain card (`GlanceCardScreen`) | M | Trainer data is in the save image; drawn in our pieces |
| D3 | ~~DEX AREA section~~ done 2026-12-04 (`DexDetails.worldCatchSpots` over `GuideWorld.wildMaps` / `encounterSets`) | S | `Gen4World` / `Gen5World` wild sets, no `guideTables` needed |
| D4 | ~~GUIDE EVOLUTIONS page~~ done 2026-12-04 from the DEX's links, the DS hacks too (not rendered) | S | DEX EVOLVE already reads the cart's evolutions |
| D5 | ~~GUIDE HERE's PEOPLE (gifts, eggs, trades)~~ done 2026-12-04 for HeartGold / SoulSilver and Platinum, from each map's own script (`gen_gen4_guide.py`: a done mark only where the script names its own got / received flag; daily berry lotteries left out). The generator's Platinum half was ported to the decomp's per-map layout the same day (every committed line reproduced, nothing else changed: a map whose header says `overrideNoEncounters`, Turnback Cave's rooms, keeps no wild list, as the cart's own header table has it). Left: Black / White and their sequels (no decomp: their scripts would have to be read from the cart) | M | |
| D6 | Move advice card on the HUD | M | Needs the DS games' "forget a move" screen read from memory, per cart: not the small job first thought |
| D7 | Guides, move stats and SUGGESTIONS for the hacks (Renegade, Redux, Origin, Heartfelt, Sacred / Storm, Boundless) | M | Read the cart's own tables as `NdsArt` does for names |
| D8 | AREA map | L | A DS map renderer; later |
| D9 | Diamond / Pearl: battle, map, dex, guide, every feature | L | Platinum's code at other addresses |

### 2b. Bugs found while listing

| # | Bug | Size |
|---|-----|------|
| D10 | ~~Held Mail marker checks GBA's ids~~ fixed 2026-12-04 | S |
| D11 | Android never tells the shared runtime a game is a DS game (`playback.start` without `nds`), iOS does. Left alone: Android's engine has its own DS paths, and what turning it on changes needs a device look | S |
| D12 | COMPANION > LAST BALL row shows on DS, its button never does. The row is one global setting shown in every game (Game Boy games and hacks without the button too): not a DS bug, see D15 | S |

### 2c. Features

| # | Gap | Size | Notes |
|---|-----|------|-------|
| D13 | Language carts: bag USE / GIVE / TAKE, HM-free, trade evos, LEVEL CAP, SHINY ODDS only on the US carts | M each | `port_nds_fns.py` + a headless run per cart |
| D14 | POKéMON switch on Platinum and Black / White | L | HG / SS and B2 / W2 have it |
| D15 | LAST BALL | L | Bag tap sequence through `NdsBattleTaps` |
| D16 | INSTANT TEXT on Gen 5 | L | |
| D17 | BIKE / ROD on Gen 5 and the hacks | L | Registered-item shortcut |
| D18 | POKéMON CENTER (heal, relearn, forget, nickname), QUICK HATCH | L | `pk_nds_call` jobs per cart |
| D19 | TMs from the bag, FLASH, Rare Candy / stones | L | |
| D20 | FREE FLIGHT / scenic FLY | L | `docs/plans/ds-free-flight.md` |
| D21 | WILD PIN | L | Encounter slots are in RAM (WILD ENCOUNTERS already edits rates) |
| D22 | LOW HP BEEP, FIELD POISON, RUN INDOORS | L | Low value; last |
| D23 | DSperate / BananaDS: everything gated `!dsperate` | L | RAM-only features could run there (bag edits, repels do) |
| D24 | REWIND, LINK PLAY, MAKEOVER, HIDE BATTLE MENU | n/a for now | DS has its own floating battle menu |

## How the save's blocks were found (2026-12-04)

The games keep the whole save in memory, block after block without the file's 0x200 padding. `n3ds_dump` booted
each game with a player's save to the field and dumped memory; every 0x200-aligned block of the save file was then
looked up in the dump (scratch scripts: a 48-byte window per block, then the named blocks whole). Each named block
was found once. Offsets are kept from the bag's base, so X / Y Legacy (0x10 later) share X's. To redo for a new
cart: boot, `dump`, match the file's blocks, read money / play time back.

## Order of work

1. **3DS, cart and PK6 only** (1 to 5, 15, 20, 25 to 27, 31, and 14's decision). No new addresses: unit tests on
   the carts in the ROM folder plus renders.
2. **3DS, new reads** (6 to 13), then the tabs they unlock (16 to 19, 21) and 24. Needs `n3ds_dump` built on this
   Mac and the saves in `~/Downloads/3ds-saves` / `XY Citra Saves`; each address checked on two saves per family.
3. **3DS session** (23, 28).
4. **3DS writes** (32 to 36), one at a time, device check on the RP6 / Thor after asking.
5. **DS quick ones** (D3, D4, D6, D10 to D12), then D1, D2, D5, D7.
6. **DS features** (D13 onward) by player value: D13, D14, D15, D18.
7. 37, 38, D8, D9, D20 are projects of their own.

Every step: its `ROM_FEATURES.md` / README row, the manual (`3ds-games.md`, `supported-games.md`), NEW tags and
eight translations for new rows, `make test-quick` and the changed screens rendered.
