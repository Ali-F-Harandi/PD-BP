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
- 3DS, sixth session (2026-12-14): SHINY HUNT, NUZLOCKE and BOSS RETRY fed from the session (`GameRuntime.startExternal` /
  `observeExternal`, which SPOILERS and SHINY ALERT now go through too): HUNT everywhere, its encounters and NUZLOCKE / BOSS
  RETRY where the foe is read (X / Y, Omega Ruby / Alpha Sapphire). The shared screens name and draw a 3DS species through
  the cart (`ownSpeciesNames`, `monIconLookup`); NUZLOCKE's area is the zone's place, its caught marks the Pokédex's
  (`SnapshotView.ownCaught`).
- 3DS, seventh session (2026-12-14): Sun / Moon / Ultra Sun / Ultra Moon's foe, its team and wild-or-trainer (item 7), so
  SHINY ALERT, HUNT's encounters, NUZLOCKE and BOSS RETRY reach them too. Their battler record is X's shape with its
  pieces moved: the link into the battle's table at +0x2F8 (0xD4 past its start), the Pokémon object's party stats apart
  (its +8). Found in an Ultra Sun encounter save's battle (a wild Tapu Koko) and checked on the Moon save in Poni Wilds' grass.
  Then their battle stats and stat stages (record +0x1DA: Attack, Defense, Sp. Atk, Sp. Def, Speed, then seven stage bytes
  0x10 on, 6 = none; a Granbull's Intimidate read -1 and Swords Dance +2 on top, Attack's place seen, the rest by Black /
  White's order) and FOE TEAM's member that's out following its record's HP.
- 3DS, eighth session (2026-12-15): Omega Ruby / Alpha Sapphire's battle stats and stat stages (record +0xF6, the stages
  at +0x104; X not yet, no X record looked at), RESUME GAMES for 3DS games (item 23: `N3dsResume`, a state and the save
  folder's digest beside it), the HUD's Poke Balls (item 12's half: Gen 6 / 7 keep them in the Items pocket, counted by id).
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
19. 3DS HUNT / NUZLOCKE / BOSS RETRY (X / Y, Omega Ruby / Alpha Sapphire): the tabs under MORE; an ENCOUNTERS hunt counts
    one a wild battle, a RESETS hunt counts LOAD SLOT and RESTART GAME; NUZLOCKE's first wild battle in a place uses it up
    (named with the cart's words, its icon right) and a catch joins the run; BOSS RETRY's card after a lost trainer battle,
    RETRY back at its start (the state is written as the battle is first read: check it isn't too late or too slow).
    Sun / Moon / Ultra Sun / Ultra Moon the same (item 7's Sun / Moon reads, 2026-12-14).
20. 3DS RESUME GAMES: leave a game (HOME, CLOSE GAME, another game) and open it again: back where it was. Save in the
    game, close it with the app killed in the background, open it: it starts from the save (the resume point set aside).
    RESTART GAME starts from the save. A state while the game's async work runs is skipped (the native side), so a resume
    may sometimes be missing: how often? The HUD's Poke Balls in a 3DS game; Omega Ruby's STATS pills after a stat move.
21. 3DS FF MODE SMART: FF on, a battle's commands and moves at 1x and its turns fast; the X menu, party and bag at 1x, the
    field fast; NORMAL fast everywhere; the FF hold and slow motion still work over it.
22. DS POKéMON switch on Platinum, Black and White (single battles): BEST's pick goes in; BACK out of Platinum's bag and party.
23. Tips in a 3DS game: after half an hour on the field a card shows (ZOOM with EXPAND on, the QUICK MENU, the HUD); the
    triggers card in the first 3DS game on one screen, worded for 3DS; none while the touch screen floats in or in a battle.
24. DS LAST BALL on Platinum, HeartGold and Black: the ball button in a wild battle opens the bag, picks the ball and throws it;
    after a throw the next one goes by LAST USED ITEM.
25. 3DS games: STATES' UNDO SAVE puts the slot's last state back, UNDO LOAD returns to before the last load; SCENE SPEEDS'
    BATTLE / MENU with FF off; the LEARN page's verdicts; the ZOOM tip's wording; the BATTLE tab's POKEMON pick in X / ORAS
    after two or three switches (a party of four or more: the screen's order); the HUD's steps left in Omega Ruby, Sun and Ultra Sun
    after a keep-away spray (Sun / Ultra Sun: 250 for a Max Repel); AUTO REFILL there (another spray on at 20 steps left,
    one fewer in the bag). DS hacks: LEARN's verdicts on Renegade.

21 to 25 were played on the RP6 on 2026-12-15, eleven bugs fixed after it and looked at again there the same day, all good:
LEARN, Ultra Sun's bag, the party's HP, PP and FNT during X's battle, FF SMART and the battle buttons after a resume (at the
command menu, with the bag or the party open), the HUD's steps left, Omega Ruby's girl, LAST BALL and POKéMON on Black. That
pass found one more: Omega Ruby's steps left are one byte, so a refill to 270 made the game say the spray wore off at 256
(`SaveBlocks.repelMax`, 255 now), fixed and played there too: two refills of the biggest spray at 4x, no message.
Not tried there: Platinum, Renegade, LAST USED ITEM, four or more
in a 3DS party, the timed tips.


The same evening, headless: trainer and double battles in X, Omega Ruby and Sun, X's stats and stages, X's REPEL count,
POKéMON from the companion in Sun / Moon (items 6, 7, 12, 33, 36). Then on the RP6 (a test build beside the released app,
test saves, every trainer made a double): X's double battle played through (both ones' moves, who to hit, back, a switch, a
stage, a resume in the middle), X's steps left and AUTO REFILL, Sun's pick from six and a wild one calling another. It found
five, all fixed and seen right there again but the FOE TEAM strip: a special move had no mark on any 3DS game (the
moves' category read one off, in the released app too), a double's second foe was a closed ball in the FOE TEAM and one
number stood for both foes; a resume after going back from the second one's menu left X without its buttons; Pokémon edited
outside the game that share an encryption constant all read as OUT; and Sun's battle counted an empty place as a second one
of the player's when a wild one called another (the places' own records now, `battlePlacesPath`). Not tried on a device:
Omega Ruby's and Sun's trainer doubles. Not seen at all: X / Y's hordes and triple battles, Ultra Sun / Ultra Moon's double.

Next, in order: the write features left (35 on).

## Part 1: 3DS games

Today: PARTY, BAG, HOME, STATES, the one-screen battle corner, the HUD (party, minimap, WILD, TOUCH), ZOOM and
the free camera, states, FF at 300%, texture packs. Everything else below is missing.

### 1a. Companion data

| # | Gap | GBA has | Size | Notes |
|---|-----|---------|------|-------|
| 1 | ~~Summary: ability, nature, stats, IVs / EVs, held item's name, EXP bar~~ done 2026-12-04 | STATS page, FOE IVS | S | All inside the PK6 we already decrypt; ability / nature names are loaded from the cart and unused |
| 2 | ~~Types of forms (Megas, regional, Rotom...)~~ done for the party; battlers still by species | per-form types | S | Personal records' form pointer (+0x1C form stats index, +0x20 count) |
| 3b | ~~A move's category, accuracy, PP and priority~~ done 2026-12-04 (the cart's move records +2, +4, +5, +6 -> `ownMoveFacts`): the move page and the battle rows' physical / special marks. What it does is the cart's own description text (two files after the move names; Sun / Moon one before) | move page | S | |
| 3 | ~~Base stats, abilities per species, growth rate, egg groups~~ done; egg groups, gender ratio and catch rate on the DEX INFO 2026-12-15 (`Gen6Personal.Info`) | dex INFO, stat recompute | S | Same personal records |
| 4 | ~~Level-up moves, evolutions, TMs / HMs~~ done 2026-12-04: the machines' moves are a u16 list in the game's code in the items' order (`Gen6Code`, every family), who can use one is the personal record's bits at +0x28; shown in the DEX entry and as LEARN's TMs IN THE BAG | DEX MOVES / EVOLVE, LEARN | S | Cart GARCs (level-up, evolution, personal's TM bits), found per family |
| 5 | ~~Item descriptions~~ and ~~item icons~~ done 2026-12-04 (X / Y `a/0/9/4`, Omega Ruby / Alpha Sapphire `a/0/9/2`: 30 x 30 pictures in the species icons' format; which picture an item draws is a u32 table in the game's code, found by its contents: `Gen6Code`; Sun / Moon `a/0/6/1`, 32 x 32 BFLIMs stored turned like their species icons). A held item's picture in the summary goes through `itemIconLookup` | bag text + icons | S | |
| 6 | ~~Battlers~~: the player's from its party record, the foe's from its own record since 2026-12-04 (form, gender, shininess, nature, IVs, ability, item: item 7). Stat stages and the battle's stats in Sun / Moon / Ultra Sun / Ultra Moon since 2026-12-14 (`Config.recordStatsAt`), Omega Ruby / Alpha Sapphire since 2026-12-15 (+0xF6, stages +0x104: `recordStagesAt`). X / Y's too (the same places; both sides' Growl dumped before and after). Doubles since 2026-12-15 (`Gen6Reader.battlerRecords`): X / ORAS's command panel names the one asked at +0xDC, then player / foe by turns from +0xE0; Sun / Moon's list at 0x30000404 is each side's whole party with the ones out first; who stands where is the scene's four places, 12 bytes each from the battler's record, at [0x30000380] +0x1B8, +0x140, +0x1C4, then +0x310, Ultra Sun's +0x318 (`battlePlacesPath`; the list's count showed all six, the bytes at +0x3B8 count empty places), the one asked at +0x1D0's +0x10. The controller moves (0x73500 in X's double, past the search): found by `battleUiRoot`, the word 0x08000158 -> +0x264 -> +0x7C in five battles (X, X Legacy, Omega Ruby). A third panel ("which target") is menu 3 in X / ORAS and 6 in Sun / Moon. Read back from real dumps by `aRealTrainersBattlers` (opt-in) | INFO cards, FOE DETAILS | M | |
| 7 | ~~Foe team, trainer vs wild~~ read 2026-12-04 in X / Y and Omega Ruby / Alpha Sapphire (`Gen6Reader.foeSide`): a battler's record +0 is the game's own Pokémon object (its record at the word +4, the party's layout), +0x210 points 0x74 into the battle's table of parties (six objects and a count each); a wild foe carries the player's trainer ID. Found by walking an Omega Ruby save headless from Slateport to Route 110's grass (`n3ds_dump` fed live) and dumping two wild battles; `aRealBattlesFoe` reads such dumps (opt-in). X reads the same (an early save walked from Vaniville to Route 2's grass, a wild battle dumped). Trainer battles seen 2026-12-15 headless: X's Youngster (one) and rival (six, in order), Sun's and Omega Ruby's pairs (two trainers, each Pokémon with its own trainer's ID). **Not yet seen on a device.** Sun / Moon / Ultra Sun / Ultra Moon since 2026-12-14: the same objects, the record's link at +0x2F8 (0xD4 into the table) and the object's party stats apart at its +8 (`Config.recordBattle` / `battleBack` / `battleStatsAt`); an Ultra Sun encounter save's Tapu Koko and a Moon wild battle in Poni Wilds dumped. FOE TEAM's member that's out follows its record's HP (`N3dsCompanionData.withActiveHp`); the others keep what they had when last out. A double battle's second foe is found by its object (`FoeSide.objects`) | FOE TEAM, BOSS RETRY, SHINY ALERT | M | |
| 8 | ~~Trainer: name, ID, money, play time, badges~~ read 2026-12-04 (`Gen6Reader.SaveBlocks`, every family): money on the status bar, HOME's TRAINER card. No CARD tab yet | status bar money, HOME TRAINER, CARD | M | Save blocks live in RAM beside the bag (MyStatus is mapped; Misc / PlayTime / badges to map) |
| 9 | ~~Pokedex seen / caught~~ read 2026-12-04, per species (HOME's counts, the DEX tab's marks) | DEX tab, GUIDE "N of M caught here", SPOILERS | M | Zukan block |
| 10 | ~~PC boxes~~ read 2026-12-04 (31 boxes, Sun / Moon 32), BOXES tab on; drawn in the GBA PC's pixel look, the 3DS smooth look still to do | BOXES tab, DEX PARTY + PC, MISSING | M | Box block in RAM, PK6 box records |
| 11 | Event flags / progress: the block's address is mapped (X / Y, OR / AS; Sun / Moon's unchecked), nothing reads it yet | GUIDE done marks, NEXT BOSS | M | EventWork block |
| 11b | A trainer's beaten bit (X / Y): in the save file from 0x14D7F, a bit a trainer number (2026-12-04: all thirteen bosses' bits set in four post-League saves, none in six early ones). Not usable as NEXT BOSS's done mark: other post-League saves have League and gym bits clear again (the game resets some), so badges stay the signal. The League's done mark is the Hall of Fame's first entry instead (`SaveBlocks.hallOfFame`: bag + 0x170A0 in X / Y, + 0x17BC8 in Omega Ruby / Alpha Sapphire, the save file's block at 0x19400 / 0x19E00, found in the dumps of two real saves) | - | - | |
| 12 | ~~Repel steps~~ done for Omega Ruby / Alpha Sapphire 2026-12-15 (one byte at the bag's base + 0x16BFE, `SaveBlocks.repel`: 0, then 250 on a Max Repel and one less a step, headless); Ultra Sun / Ultra Moon too (bag + 0x2024, a count twice the steps: 500 for a Max Repel, headless on the player's Ultra Sun save) and Sun / Moon (bag + 0x1F64, the same units, headless on a Sun save). X / Y since the same evening (bag + 0x160D6, one byte, the spray's item id in the word before it: a Max Repel 0 -> 250, 248 after two steps; with 0x0103 written it wore off at 0x0100; X Legacy's counts down at its own bag's). ~~Ball count~~ done 2026-12-15 (`N3DS_BALL_ITEMS`: the HUD finds them in the Items pocket by id) | HUD REPEL / balls | M | Misc block |
| 13 | Player tile position (XY / ORAS) | exact map pin | M | Sun / Moon has it through the camera target |

### 1b. Companion tabs

| # | Gap | Size | Needs |
|---|-----|------|-------|
| 14 | BATTLE tab (INFO / SUGGESTIONS): the session has put the battlers on the snapshot since 2026-11-15 and nothing holds the tab back, so the manual and README now say it's there (rendered: `xBattle`). Still to see on a device, then make it whole (foe team, stat stages, doubles) | M | 1, 3, 6, 7 |
| 15 | ~~MAP tab: Town Map, the pin, tap a place for its name~~ done 2026-12-04. Sun / Moon's places too (each outdoor zone's arrival point). PLACES and ME too, and Omega Ruby / Alpha Sapphire's own pins (the boy's and the girl's: plain 16-bit pictures the decoder didn't read) | S | Town Map and spots are read already |
| 16 | DEX tab: ~~list with seen / caught, abilities, base stats, family, areas, level-up moves~~ done 2026-12-04 as its own screen (`XyDex.kt`, fed whole by the session). A SHOW filter and the Pokédex text too. TYPE, NAME (a first letter), SORT (a base stat), PARTY + PC and SPOILERS too. Left: pictures, the regional dexes' order, forms, the 3DS smooth look | M | 3, 4, 9; AREA from `Gen6Wild` |
| 17 | GUIDE: ~~HERE's wild Pokémon with caught marks~~ done 2026-12-04 (`XyGuideTab`). NEXT BOSS on retail X / Y and Omega Ruby / Alpha Sapphire too (`Gen6Trainers.Game`: X / Y's trainer records `a/0/3/8`, teams `a/0/4/0`, names text file 21; OR / AS `a/0/3/6`, `a/0/3/8`, file 22, 24-byte records with the team size at byte 7; gyms by badge bit, the League's five after the eighth, marked BEATEN once the save is in the Hall of Fame; checked on the X and Omega Ruby carts, and Y and Alpha Sapphire's carts name the same people at the same numbers with teams of the same levels). EVOLUTIONS (the party's next steps) too. Left: NEXT BOSS on Sun / Moon, which waits on its event flags (no badges to go by; found 2026-12-04 for when they're read: trainer records `a/1/0/5`, 20 bytes with the team size at byte 3 as X / Y's; teams `a/1/0/6` in 32-byte entries, level at +0x0E, species +0x10, form +0x12, four moves from +0x18; names text file 105, where the four kahunas' first battles are 23, 90, 154 and 155 and the League's four 152, 153, 149 and 156) (X / Y Legacy's done 2026-12-15: it keeps X's numbers, each boss's name at its number, with its own teams read from its cart), items on the map, hand-written pages | M | 9, 11; trainer GARCs |
| 18 | ~~CARD tab, HOME's TRAINER card~~ done 2026-12-04: a plain card in the menus' windows (`GlanceCardScreen`), not a drawing of the game's own | M | 8 (drawn in our pieces, the 3DS games' smooth look) |
| 19 | ~~BOXES tab~~ done 2026-12-04 (view only) | M | 10 |
| 20 | ~~LEARN page: the next level-up moves~~ done 2026-12-04, the bag's TMs / HMs too. ~~Move advice (verdicts)~~ done 2026-12-15: the shared `CanLearnSection` over `xyLearnOptions` (`OwnMoveFacts.info` gives `lookupMove` the cart's moves; the advisor takes the cart's type ids, its physical / special from the move records, and leaves status moves unrated: their effects aren't read) | S | 3, 4 |
| 21 | ~~HUNT, NUZLOCKE, BOSS RETRY~~ done 2026-12-14 (`GameRuntime.startExternal` / `observeExternal`, BOSS RETRY through Azahar's states: `n3dsCaptureRetry`); Sun / Moon too since their foe is read (item 7, 2026-12-14); the game's own soft reset isn't seen by a RESETS hunt. ~~SHINY ALERT~~ done 2026-12-04 for X / Y and Omega Ruby / Alpha Sapphire (`n3dsShinyAlert`). ~~SPOILERS~~ done 2026-12-04: no shared runtime starts for a 3DS game, so the activity starts it under the title id and feeds it each snapshot; DEX, GUIDE, LEARN and the HUD's WILD hide by it | M | 7, 9; a foe's shiny bit |
| 22 | ACHIEVEMENTS | n/a | RetroAchievements has no 3DS sets |

### 1c. Playing

| # | Gap | Size | Notes |
|---|-----|------|-------|
| 23 | ~~Resume state on launch~~ done 2026-12-15 (`N3dsResume`: written as the game goes to the background or is left, loaded as it opens only over the save it was taken with, by the save folder's digest; another core's waits). UNDO SAVE / UNDO LOAD too (2026-12-15: a save is written beside the slot and keeps the old one as its `.bak`, a load first keeps the moment before as `undo_load`) | M | |
| 24 | ~~FF SPEED, slow motion~~ done 2026-12-04 (not tried on a device). GAME SPEED too (the row was there and did nothing). SPEED CYCLE too. SMART FF too (2026-12-15, `N3dsSpeed`: the battle's wait and the game's menus / screens at GAME SPEED; FF MODE back in SPEED OPTIONS). SCENE SPEEDS' BATTLE / MENU too (2026-12-15, `N3dsSpeed`: FF off; TEXT / BIKE / SURF N/A, nothing reads them) | M | `setSpeed(percent)` exists; the battle wait is read |
| 25 | ~~RESTORE BACKUP in the library~~ done (lists `N3dsSaves.backups`) | S | |
| 26 | ~~Stray library items on a `.3ds`~~ done (no SAVE EDITOR, LINK PLAY, CHEATS or SAVE FOLDER there) | S | |
| 26b | ~~Stray companion SETTINGS rows~~ done 2026-12-04: REWIND, CHEATS, SPEED OPTIONS (FF MODE, FF MUSIC, SCENE SPEEDS), SHADERS and OVERLAY are left out on a 3DS game (`CompanionSettings.notInThisGame`). GAME VOLUME / MUTE GAME reach Azahar since 2026-12-04 (`N3dsNative.setVolume`, a new JNI call: **written without a native build**, this worktree has the 3DS core off, so build it and listen). Still to look at: ASPECT, and each QUALITY OF LIFE row's N/A | S | |
| 27 | ~~RESOLUTION setting~~ done 2026-12-04: `3DS RESOLUTION` on both screens, ORIGINAL to 5x, 3x by default (not tried on a device) | S | `setResolution` exists |
| 28 | Cloud sync of the save | M | `Cloud.kt` turns 3DS away |
| 29 | ~~Cheats~~ done 2026-12-24 (`N3dsNative.setCheats`, Azahar's engine); a device try is owed | L | |
| 30 | Rewind | n/a for now | 13 MB states |
| 31 | ~~Tips for 3DS features~~ done 2026-12-15: the tip scheduler runs in a 3DS game (its field = the session's FIELD scene, camera free, nothing held; a floating touch screen blocks), ZOOM's TRY IT pulls the camera, the DS triggers card says 3DS. The ZOOM card says what ZOOM and the right stick do to a 3DS game's camera (2026-12-15) | S | |

### 1d. Features that change the game (each proven headless, then on a device)

| # | Gap | Size | Notes |
|---|-----|------|-------|
| 32 | ~~Bag USE: keep-away sprays, medicine; GIVE / TAKE~~ done 2026-12-15 in every 3DS game: `N3dsBag` (pure: the party's records decrypted, changed and encrypted again, the bag's entry down or out, or up), what each item does from the cart (`Gen6Items`), run by `N3dsSession.bagJob` (read, worked out, written, read back; put back whole if it didn't take). Headless on X, Omega Ruby, Sun and Ultra Sun with a save in the game and a reboot. TMs done 2026-12-15 too (row 32b). Left: Rare Candy / stones, vitamins; a device check | L | Sun / Moon's own bag drops entries at 0 the next time it's opened, so leaving one there is the game's way |
| 32b | ~~POKéMON CENTER (heal, relearn, forget, nickname), TMs from the bag, party and move order~~ done 2026-12-15 in every 3DS game: `N3dsParty` (pure) over `N3dsBag`'s records, the same read / write / read back. Headless on X, Omega Ruby, Sun and Ultra Sun, on top of the games' own SWITCH too. Found on the way: the party's order is a list of pointers 0x8C before the records (`Gen6Reader.partyOrder`), which a SWITCH in the game changes, so PARTY showed the old order until a reload (fixed in the app and the desktop reader). Left: a device check | L | |
| 32c | ~~QUICK HATCH~~ done 2026-12-16 in every 3DS game: the Egg's cycles to 0 (`N3dsParty.hatch`), hatched on the next step headless in X, Omega Ruby and Sun. Left: a device check | S | |
| 33 | ~~AUTO REFILL~~ done 2026-12-15 in every 3DS game (X / Y's count: one byte, as ORAS's, so it stops at 255 too): `N3dsRepelRefill`, the bag's Items entry down (or out, the rest moved up) then the count up by the spray's steps (stopping at 255 on ORAS, whose count is one byte, as on the DS games), on the free field; the writes checked headless on Sun (the bag showed one fewer, the count went on down from the new value) | L | |
| 34 | ~~WILD ENCOUNTERS off~~ done 2026-12-16 in every 3DS game: `N3dsWild`. Each step grows the chance of a battle by a row of a small table in the field module's data (growth, steps, most, free steps), so with every row's steps and most at 0 the chance is 0 on the step that would roll; kept by the session's scene loop while the field is up, written only over bytes that are the table's. The zone's header rates didn't work because Omega Ruby's grass goes straight to its row. Headless on Omega Ruby's Route 110: 110 steps in grass with it off, no battle and the chance at 0 throughout; put back, a battle in the first lap; Ultra Sun's Resolution Cave: 9 laps off without one, on again a battle in the third. X and Sun have the same two routines in their code. Left: a device check | L | |
| 35 | LEVEL CAP | L | Battle code patch per cart |
| 36 | POKéMON switch from the companion | done | 2026-12-15: POKéMON, the party screen's place, SWITCH (`N3dsBattleTaps.switchTo`); the screen's order followed from the one out (`N3dsPartyOrder`: the battle's own list keeps the party's order, a switch trades two places on the screen), checked headless on Omega Ruby both ways, X, and Moon (the third and the sixth of six; its SWITCH plate fades in, so it's tapped again while the party is still up). One that's out is refused. Left: the faint replacement screen (the same six places in X), the BATTLE tab's own buttons in a double |
| 37 | TRADE EVOS, PC anywhere, FLY | L | Need game calls; nothing calls a 3DS game yet. Last |
| 38 | Save editor, trades, COLLECTION, MISSING for Gen 6 / 7 saves | L | A PK6 / PK7 save model behind `SaveModel.kt` |
| - | REUSABLE TMS, EXP SHARE, MAKEOVER | n/a | Gen 6+ has the first two itself |
| - | EXPAND | done | 2026-12-11, the top screen's 3D drawn wider (docs/plans/3ds-expand-battle-zoom.md); BATTLE ZOOM too |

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
| D7 | Guides, ~~move stats~~ and SUGGESTIONS for the hacks (Renegade, Redux, Origin, Heartfelt, Sacred / Storm, Boundless). Move stats done 2026-12-15 (`DsMoveStats.hackStats` from `NdsArt.readHackMoves`: every hack on the retail move records, not Origin), so LEARN and a TM's party row give verdicts there | M | Read the cart's own tables as `NdsArt` does for names |
| D8 | AREA map | L | Built 2026-12-24 from the movement grids (`DsAreaMap.kt`), a plan of the place; not its 3D picture |
| D9 | ~~Diamond / Pearl: battle, map, dex, guide~~, every feature | L | Platinum's code at other addresses. The four done 2026-12-24 for the USA carts (ROM_FEATURES note 67); the code helpers and the other languages are left |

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
| D14 | ~~POKéMON switch on Platinum and Black / White~~ done 2026-12-15 (HeartGold's panels and arrow on Platinum, Black 2's on Black: each played headless, the reads over the dumps in `PlatinumSwitchDumpTest` / `BlackSwitchDumpTest`) | L | |
| D15 | LAST BALL: ~~Platinum, HeartGold / SoulSilver, Black / White~~ done 2026-12-15 (`NdsBattleTaps` layouts' `bag`, the bag's cursor through FieldSystem +0x98 / +0x94, Black / White's GameSystem +0x238: LAST USED ITEM or the ball's panel on the page the pocket opens on; HeartGold only a one-page pocket, its opening page unchecked). Left: Black 2 / White 2 (its cursor block is the GameSystem's +0x23C, 8 bytes longer than Black's: the fields need a throw headless to place; Humilau's water gave none), and other pages (the first arrow tap is lost) | L | Bag tap sequence through `NdsBattleTaps` |
| D16 | INSTANT TEXT on Gen 5 | L | |
| D17 | BIKE / ROD on Gen 5 and the hacks | L | Registered-item shortcut. Black (2026-12-15, headless): Y's list is in the save image at +0x21500 (16 bytes, 0x19 = empty), a byte an item: 0 with the Bicycle registered by the bag's check box, 4 with the Super Rod (not the item id, nor its key items slot or its item data's bytes: the table that maps them isn't found). Y did nothing headless, even with the game's own registration, so try Y on a device first |
| D18 | ~~POKéMON CENTER (heal, relearn, forget, nickname), QUICK HATCH~~ done 2026-12-15 (QUICK HATCH on Platinum, HeartGold / SoulSilver USA the last of it, beside Gen 5's) | L | `pk_nds_call` jobs per cart |
| D19 | TMs from the bag, FLASH, Rare Candy / stones | L | |
| D20 | FREE FLIGHT / scenic FLY | L | `docs/plans/ds-free-flight.md` |
| D21 | ~~WILD PIN~~ done 2026-12-15 (Platinum, HeartGold / SoulSilver USA beside Gen 5's, with Gen 5's heal after a state load) | L | Encounter slots are in RAM (WILD ENCOUNTERS already edits rates) |
| D22 | ~~LOW HP BEEP, FIELD POISON~~ done 2026-12-15 (Platinum, HeartGold / SoulSilver USA beside Gen 5's beep; Gen 5 has no field poison). Left: RUN INDOORS | L | Low value; last |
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
