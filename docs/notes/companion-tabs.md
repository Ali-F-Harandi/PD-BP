# Companion tabs: HOME, MISSIONS, tab bar and MORE, HUNT, SPOILERS, BOXES, CARD, DEX, moves, IVs, bag

**SHINY HUNT** (the HUNT tab, behind a third flag `FlaggedFeatures.shinyHunt` / `FeatureFlags.shinyHunt`, marker `shiny-hunt`, for 1.7.0;
NEW tag `SHINY_HUNT`; `docs/plans/shiny-hunt.md`): a game's hunts in Prefs `hunts_<crc>` (`HuntLog`), counted by `HuntCounter` from the samples
(`ShinyHunts.onSample` via `GameRuntime`) and state loads (`stateLoaded`: a RESETS try is the first Pokémon read after one); `loadHeld()` holds
LOAD STATE / RESTART GAME over a shiny (EmulatorEngine's pending load, `restartGame`). The HUD's count is `FieldHudPart.HUNT` (`HudStatus`).
A DS game's memory still holds the last try's battle while it boots again after a reset, so a gift that joins a party read empty
since the load counts whatever battle was read before it (Black / White's starter, then the rival's battle).

**SPOILERS** (companion SETTINGS > COMPANION, per ROM `Prefs.spoilersFor`, behind a fourth flag `FlaggedFeatures.spoilerFree` / marker
`spoiler-free`, for 1.7.0; NEW tag `SPOILER_FREE`; `docs/plans/spoiler-free.md`, manual `spoilers.md`): `Spoilers` (companion/Spoilers.kt) is the one
check every screen asks - `seen` / `seenNational` (the Pokédex's mark, the species the companion read, what was tapped open: `reveal`), `moveAhead`,
`hiding`. A screen that names a Pokémon, a move to come or a foe's hidden facts goes through it. Asked by `SpoilerAskHost` (FeatureTip.kt) on an early
save's first moments in game, else on the first DEX / GUIDE open (`pageOpened`); unanswered = SHOW.

**TYPES tab** (2026-12-22, 1.7.3, two players' threads; NEW tag `TYPES_TAB`, under MORE, never a bar filler; manual `types.md`): `TypesScreen` over
`TypeTable` (shared). The chart is the running game's (`TypeTable.ofGame`: `activeTypeNames` / `activeTypeEffectiveness`), so a new hack's chart
needs nothing here. Null (an unsupported ROM, no chart mapped, a 3DS game not read yet) falls back to one of `StandardChart`'s three, the player's pick in
`Prefs.standardTypeChart`. It's in `WITHOUT_GAME_DATA` with ACHIEVEMENTS: the tabs that open in a ROM the companion can't read (a blocked game still shows
its notice). Names no Pokémon has (`???`, NONE, TYPELESS, Gen 1's BIRD) are left out. The picks are kept by name in `TypesPick` across tabs and games.

**MISSIONS tab** (2026-11-25, `docs/plans/missions-tab.md`; NEW tag `MISSIONS_TAB`, under MORE; behind `FlaggedFeatures.missions` /
`FeatureFlags.missions`, on since 2026-11-29 (1.7.0): `-Ppokedaisy.missions=false` builds without it, ui-preview on, `-PflagsOff=true` off; off, the tab isn't in
`COMPANION_TABS` and the sample skips the read, `MissionLogs.enabled`; manual `docs/manual/missions.md`): a game's own mission log, Unbound's
Mission Log for now (EN / FR / IT / ES, one address set). `NativeConfig.missions` = a `MissionTable` record (`gamedata/gen3/records/missions.toml`,
written by `scripts/gen_unbound_missions.py` from the ROM: addresses only) -> `MissionLogs.read` (`Missions.kt`) on each sample: 16-byte records
(name, var, active / reward / done thresholds, person, mapsec, kind 0-5), CFRU's expanded flags 0x900+ / vars 0x5000+ at fixed EWRAM, the start
menu's story line by running the game's own GetStory in `ThumbEval` (a small Thumb-1 interpreter over ROM + RAM, writes to an overlay, VarGet /
FlagGet answered from the save; `MissionsTest` checks it against the game's call for 91 chapters, the fixture's `story_calls.txt`). Words only
from the ROM (`RomMissionText`, `{FD}02` per kind, the rival's name as the game prints it); previews and the manual's shot run on an invented
log (`test-fixtures/.../InventedMissions.kt`, which ui-preview copies in). Only started missions show, as in the game. Lazarus and Super
Mariomon (every build) on `LAYOUT_QUEST_MENU`: the expansion quest menu's 28-byte records in place, five state bits a quest in SaveBlock2
(unlocked, active, reward, done) and a bit per sub-quest (`missions_quest_menu.toml` by `scripts/gen_quest_menu_missions.py`, checked
against the game's QuestMenu_GetSetQuestState headless; `QuestMenuMissionsTest`). Odyssey and Rhythm on `LAYOUT_FLAG_QUESTS` (records with an unlock
and a done flag, their shape on the record; Rhythm's three lists under the game's own headings, `categoryNames`;
`missions_flag_quests.toml` by `scripts/gen_flag_quest_missions.py`; the chip says QUESTS there). After
`gen_gamedata.py --new-schema gen3_missions`, set its three list fields back to long_list / int_list (it writes ref). Elite Redux has the quest menu's code but no way to open it: no tab. Another game: a `MissionTable` layout of its own.

**HOME tab** (2026-11-24, 1.7.0, `docs/plans/companion-home.md`; NEW tag `HOME_TAB`): the first tab for everyone, a house icon chip
counted in the bar's five (`Prefs.companionTabs` puts it first on an older pick once, the last tab going under MORE; hideable in TAB BAR);
the companion opens on the bar's first tab (`initialTab` ""). A status bar along its top (`GameStatusBar`: the game, money, the clock, the battery; left out while STATUS BAR is on COMPANION), cards (`HomeCard`: PARTY, MAP, TRAINER) and eight shortcuts
from SETTINGS > HOME TAB, which EDIT at the strip's end opens (`Prefs.homeCards` / `homeShortcuts`, shared by every game). `HomeLayouts` (pure, `HomeLayoutTest` over every
companion size) picks COMPACT / STANDARD / WIDE / TALL from the tab's room in GBA pixels and drops a card that doesn't fit rather than
scroll; `HomeScreen` draws it from the menus' pieces, the map through the HUD's `MiniMapPicture`. BACK from a tab HOME opened returns to HOME.

**Round two** (2026-12-17, the user's calls; NEW tag `HOME_ACTIONS`): the party is always six rows, one Pokémon each (`HomeLayouts.Row`: THREE / TWO / LINE / SLIM, the least
important left out first, never a squeezed name; in MODERN a card each with a gap, in RETRO one ruled window); a shortcut is a tab id or a QUICK MENU action (`HomeTab.idOf`: `QUICK.PC`), run by the menu's own
`QuickActions` on HOME's notices (`HomeShortcuts.kt`, `QuickActions.on`), never a second copy of one; PC, WILD and FF come first by default, and a
player still on the old default gets the new one (`HomeTab.savedShortcuts`). In MODERN an action has a `ModernGlyph` (a new `QuickAction`: one there too).
A new card: its `HomeCard`, its heights in `HomeLayouts.cardHeight`, its content in `HomeScreen`, the manual's HOME section.

**Tab bar + GUIDE**: at most 6 tabs sit next to the SETTINGS gear (`MAX_BAR_TABS`; the C hosts' `PD_MAX_BAR_TABS` is 5), HOME always
first (`HomeTab.first`), the others in the player's own order; the
player picks them in SETTINGS > TAB BAR (`Prefs.companionTabs`, shared by every game — only
tabs the running game has count). The rest open from **MORE** (`MoreScreen.kt`, the user's design, 2026-10-18): an
icon-only chip left of the gear, which always ends the bar (`PixelIcons.more`, `IconTabChip` like the gear; the other chips stay text - the user's
call), gone when nothing is off the bar, opening a grid of app tiles - a coloured `TabIcons` bitmap per tab (our own
drawings, colours kept in dark mode) over its name - with a line and a TAB BAR button to SETTINGS' page under them. A tab
opened from it keeps MORE lit and BACK returns to it (`barIndex`). In a
battle BATTLE takes the last chosen tab's place, and when it ends the tab that was open before
it comes back. Tabs go by id (`"ITEMS"`); only the chip / MORE tile shows the game's own word
(`companionTabLabel`: BAG, Unbound's CUBE, R.O.W.E.'s INVENTORY - read off each ROM's START menu
in `native-capture/menu-shots/*/start.png`). The GUIDE tab (`GuideScreen.kt`) shows
hand-written pages per game (`companion/data/Guide*.kt`: TIPS / WHERE IS / STUCK?, with
`Have` checks marking what the save already has) plus pages read live from ROM + save:
HERE (the current map's wild encounters), NEXT BOSS (`GameGuide.bosses`, first one whose
badge/`FLAG_DEFEATED_*` flag is unset; teams from `gTrainers`, default moves from the
learnsets) and EVOLUTIONS (`Evolutions.kt`). ROM/save addresses live in `GuideTables`
(`GuideRom.kt`). The battle INFO pane (`BattleInfoScreen.kt`) is ordered by what a player asks
mid-battle, split 50/50 YOU/FOE: battler cards on top, your moves with a plain-words verdict
(SUPER 2x / RESISTED ½x / NEUTRAL 1x / IMMUNE 0x) bottom-left, the foe's WEAK TO / RESISTS
bottom-right — sized to fit a single battle without scrolling. The FOE TEAM
(`gEnemyParty`) sits in its bottom bar like the summary's party strip; unsent foes are
Poké Balls until tapped (a tapped foe gets a NEXT / FAINTED / RESERVE / UNSEEN pill by its name). SUGGESTIONS (`SuggestionsScreen.kt`) is built from INFO's pieces
(`BattlerCard`, `BattleMoveRow`, `FoeTeamStrip`): a VS line for the foe, then the top three
picks, each split 50/50 like INFO — the Pokémon's card (1ST/2ND/3RD, OUT on the one already
in battle), then its best move with the verdict. Change the shared pieces, and both panes follow. **FOE DETAILS** (GitHub #34): the foe column scrolls on past
its matchups to `FoeFacts` (ability named from the ROM via `PokedexSource.abilityName`, held item, gBattleMons'
stats + stage pills) and its moves, verdicts flipped to what they do to *you* (`BattleMoveRow(threat = true)`). The
floating bottom-right button (`PixelIcons.expand` / `shrink`, `Prefs.foeDetails`, kept across battles) gives the
foe the page; the player shrinks to a strip (YOU + sprite level with the foe card's side label / icon, upright HP
bars). The ability / item / stats offsets live on `BattleMonLayout` (vanilla / CFRU: u8 ability +0x20, item +0x2E;
expansion, SoulGold, HnS: u16 +0x20, item +0x30; stats +0x02, stages +0x18 everywhere), checked on every `*_battle`
fixture. A reserve foe (FOE TEAM tap) shows its party stats; its ability isn't read yet. A move's verdict goes through `moveMultiplierPct`, not the chart alone: Freeze-Dry (2x on Water), Flying Press (Fighting and Flying), Thousand Arrows (1x on Flying), by name in each game's spelling. Everything is hint-first (title, tap = hint, tap = answer) and only one entry
is open at a time. The first GUIDE open per game shows an "AI-written, may be wrong" notice.
Guide facts come from the game's own data (the decomp's map scripts for FireRed/Emerald),
written in our own words — never copied from community docs; mark a guide
`verified = false` until it's been checked against the game. Emerald's guide (`GuideEmerald.kt`,
`verified = false`) and its live tables (`GUIDE_TABLES_EMERALD`, plus the FOE TEAM addresses on
`NATIVE_EMERALD_RETAIL`) came from the pinned pokeemerald built unpatched with agbcc — sha1
`f3ae0881…`, byte-identical to retail — and its ELF; struct offsets via `offsetof` compiled with
agbcc. That built ROM stands in for retail in tests/previews: `gradle render -Pgame=EMERALD
-Prom=<pokeemerald.gba>` feeds HERE / NEXT BOSS from it plus the `emerald_vanilla` save fixture.
`guideTablesMatchRom` checks each game's probe trainer (BROCK 414 / ROXANNE 265).

**TRAINER CARD (the CARD tab, off the bar by default, so under MORE)**: retail FireRed /
LeafGreen / Emerald only (`NativeConfig.trainerCard`; the hacks copy the retail
configs, so it is set on the retail ones alone; the German / French / Italian / Spanish carts, 2026-11-18, have their own
`CardStyle.KANTO_DE` ... `HOENN_ES`: their tiles, font and widths as `*_CARD_*` blobs, their words read from the cart as a
`*_CARD_TEXT` blob - never typed into the app - and FireRed's moved lines in `TrainerCardArt.EURO_KANTO`; English Ruby / Sapphire,
2026-12-16, `CardStyle.RUBY_SAPPHIRE` / `_REV0`: their own card through `renderRubySapphire`, the old text engine's font 3, Emerald's
palettes, its backdrop drawn in code, the Battle Tower line from `battleTowerOff`; ROM_FEATURES' note 118). `TrainerCard.kt` reads what `SetPlayerCardData` gathers (name, ID, play time, money, caught
count regional until the National Dex, badge flags, stars, game stats XOR the encryption key, FireRed's
Sticker Man vars); `TrainerCardArt.kt` draws the game's own card from ROM blobs `RomArt` caches raw
(`rom-art/trainercard/*.bin`: card tiles, tilemaps, a palette per star count, badges, trainer pics,
FONT*NORMAL + widths) with trainer_card.c's layers and coordinates. It matched headless screenshots of
the real card for both saves, front and back, pixel for pixel (`TrainerCardTest` pins those CRCs).
Font gotcha: FireRed's FONT_NORMAL letterSpacing is 1, but RenderText only adds it to Japanese text.

**Unbound gets the same card, not a copy of its own** (the user's call: hacks borrow the look, matched
in colour): `CardStyle.UNBOUND` = FireRed's card from its ROM (Unbound kept those blobs) through
`unboundPurple` (hue 266, sampled from Unbound's card headless), with Unbound's protagonists, which
replace Red / Leaf at pic ids 135/136 in its own front-pic tables (`gen_rom_art_sigs.py` `UB*\*`). Its
ROM changed FireRed's badge strip and dropped the 0-star palette, so no badges are drawn and every star
count starts from the 1-star palette. Save data: FireRed's layout + CFRU dex flags (`TRAINER*CARD_UNBOUND`on`NATIVE_UNBOUND_WITH_DEX`only). **SoulGold, Lazarus,
Recharged Yellow** (2026-10-15) draw their own cards (`CardStyle.SOULGOLD` / `.LAZARUS` / `.RECHARGED_YELLOW(_V1_9)`): found from
headless VRAM dumps of the open card + each card's code, every save field poked in and reopened. Their quirks are
`TrainerCardSave` fields: caught bits alone (`caughtOnly`), Lazarus's drawn stars by its own rule (`drawnStarFlags`) and
its regional loop's one-past-the-end bit (`regionalStrayBit`), SoulGold's frontier-record / achievement stars and 7-digit
money, Recharged Yellow's plain stats, flag-only National Dex and six icons on the back (`backIcons`, read from the ROM
on the bus); their wording / text colours / glyph clipping are `TrainerCardArt.Words` / `Layout`. Other hacks: no card yet.
The tab shows the card cropped to itself (no BG2 backdrop) at the largest whole scale (5x on the
Thor); a tap flips it (squash, like the game), and the time colon blinks via an infinite transition
(a`delay`loop never lets Compose tests go idle, which hung ui-preview once).

**BOXES tab** (`BoxesScreen.kt`, under MORE, NEW tag; retail FireRed / LeafGreen / Emerald / Ruby / Sapphire in every language,
the in-place hacks of retail (Kaizo, Glazed, Orange Islands, Ultra Violet, Rocket Edition, Ash Gray, Ghost Grey), the CFRU hacks
(Unbound, Radical Red, Amethyst, Sword and Shield, GS Chronicles: CFRU's 25 boxes, each with its own gBattleMoves / gExperienceTables -
CFRU's EXP rows are 256 long and medium slow is a point under vanilla's; Odyssey / Gaia: vanilla's 14 boxes in plaintext,
`PLAIN_PC_STORAGE`), SoulGold; each checked by a `<hack>_boxes` fixture of the game's own SendMonToPC): the
PC's boxes read live (`readPcBoxes`: gPokemonStoragePtr, set by the Poller on retail English FireRed / Emerald as
`pokemonStoragePtr` = saveBlock2Ptr + 4 - their configs are the hacks' bases - and in the TOML for the rest, the language ports'
mapped by port_retail.py and checked by verify_ports.py's BOXES column; Ruby / Sapphire's gPokemonStorage is static,
`STATIC_PC_STORAGE`; the Poller drops it on a non-retail hash under a port's code); a box record's level from the ROM's growth rate and its stats
from the ROM's base stats, `decodeBoxMon` / `gen3Stats` / `PokedexSource.growthRate`). How a game keeps them is its `pcStorage`
(`PcStorageLayout`): vanilla's encrypted 80-byte records; SoulGold's 15 boxes of 76-byte plaintext ones behind saveBlock2Ptr + 8;
CFRU's 25 boxes of 58-byte compressed ones (no PP: worked out from the ROM's gBattleMoves) at fixed addresses, boxes 20-25 elsewhere in
EWRAM (`UNBOUND_PC_STORAGE`, from CFRU's public src/pokemon_storage_system.c, checked by calling the game's SendMonToPC headless:
`unbound_boxes`). Other CFRU hacks likely share it but weren't checked. **Drawn in our own pieces, not the ROM's
PC art** (the user's call: one look every game can have, close to the game's, not 1:1) but **in its colours** (the
user's next call: sampled from FireRed's PC screen - `PcColors`: the PKMN DATA panel, picture well, peach backdrop, arrows;
`BoxWallpapers`: each Gen 3 wallpaper's frame / edge bevels, header-strip sky bands and fill, under patterns of our own;
Emerald's own set for the games that run as EMERALD - several frames and every header differ - while the screen around
them is the same in both).
Panel and box fill the tab (its peach backdrop is the screen's, CompanionScreen's `PcBackdrop`, like the bag's); icons at
whole scales, allowed past their cells like the game's. A new game needs only its storage read. **The PC's moves** (`BoxSwap.kt`,
FireRed rev 1, LeafGreen rev 0 / 1 and Emerald; the German / French / Italian / Spanish ones and English FireRed rev 0 from
`BOX_SWAP_PORTS`, mapped by port_field_items.py under the bag tables' keys - Japanese too, its GetBoxMonData from GetMonData's call; Ruby / Sapphire with ExpandBoxMon on their static gPokemonStorage
(`BoxSwapFns.staticStorage`, `BOX_SWAP_RUBY` / `_SAPPHIRE`) - and so Ultra Violet / Rocket Edition /
Ash Gray / Ghost Grey, which run rev 0's bag table; each checked by `scripts/verify_box_swap.py`, the game's functions called headless,
not yet an in-game save and reboot: `boxSwapFor`, only with vanilla boxes at the table's own storage pointer - the CFRU hacks
share FireRed rev 0's bag tables, and BoxMonToMon on a compressed record would wreck it), each in the running game the PC's own way, on
the bag's field gate: a box Pokémon's summary has WITHDRAW (`withdrawFromBox`: BoxMonToMon into gPlayerParty[count], the slot zeroed,
count + 1), which with six in the party opens SWAP's pick instead (`swapWithBox`: BoxMonToMon out, the party one's 80 bytes in +
BoxMonRestorePP); a party one's has DEPOSIT (`depositToBox`, a box pick: its 80 bytes into the box's first free slot +
BoxMonRestorePP, the party moved up and zeroed behind - CompactPartySlots - count - 1). Mail, the last fighter and a full box refused;
each checked headless on FireRed and Emerald with an in-game save and a reboot. The summary's Pokémon (party or box, six at a time) are
a column on the right with Back under it (`PartyColumn`, like battle INFO's foe team), the PC's button with STATS / LEARN. Then the move
plays over the tab (`BoxSwapAnimation`: white, shrunk in whole steps to a spark, the sparks cross on two arcs - one for DEPOSIT /
WITHDRAW - a burst) and its message stays in a window under the wells until OK (the user's call: no popup after it); a tap skips to the
message, LIGHT COMPANION starts there. A refusal is a popup (`BoxSwapNotice`). Its functions were found in retail by masked bytes from
the decomp build (the `$DECOMPS` FireRed map is shifted, 0x120 there): a new game needs its own.

**DEX entry sections (GitHub #28)**: chips over the entry's right column switch INFO / EVOLVE / AREA / MOVES
(`DexSection`, `ui/DexDetailPages.kt`; `DexUiState.section` sticks while stepping entries), data from
`DexDetails` (`data/DexDetails.kt`, process-wide caches per ROM, IO only). EVOLVE = the whole family both ways, each
row decoded into `EvoReq`s by the game's `EvoScheme` - methods past vanilla's 15 are numbered differently in every
engine (CFRU vs Radical Red, Gaia, expansion before 1.12, Lazarus one lower, Rogue's own 47+, Quetzal / R.O.W.E. to
42 / 31; expansion 1.12+ is EVO_LEVEL / TRADE / ITEM ... + an `IF_*` condition list ending at `conditionsEnd`, 37 in
TMT2, 39 in SoulGold / Heart and Soul), each checked against its ROM's own table (`DexDetailsTest`); an unnamed method
reads "Special condition" and gives way to a named one to the same target. Layouts: `PokedexTables.evolutions` (vanilla)
or `evoLayout` (a table, or `SpeciesInfoDex.evolutionsOff`). AREA = every wild header's slots (all time-of-day sets) by
map section via `GuideTables.mapGroups` (gMapGroups; Unbound XORs it, SoulGold's sections are u16; a wrong / missing one
is found by shape in the first 16 MB), plus gifts / trades from the area data. MOVES = level-up from
`GuideTables.learnsets` / `SpeciesInfoDex.levelUpOff` / `PokedexTables.levelUpLearnsets`, then TM / HM
(`tmhmLearnsets` + `tmhmMoves`, retail only, checked on BULBASAUR) or expansion's `teachableOff` list; CFRU / Gaia /
Glazed / Odyssey say level-up only. Then MOVE TUTORS (the original FireRed / LeafGreen / Emerald tables and hacks that kept them) and EGG MOVES
(`DexDetails.otherMoves`, `EggMoves`, 1.7.3), which carry no address per game: `gamedata/gen3/records/egg_moves.toml` lists the places in
the games' code that point at each table, tried in turn and taken only when the whole table is well formed. A CFRU hack's vanilla table is
still in its ROM, dead: go by the pointer, never by searching for the table. pokeemerald-expansion has a list per species right after
`teachableOff`; Gold / Silver / Crystal's is found by shape in bank 8. A new GBA game with a table of its own only needs its pointer added
(`EggMovesTest` prints every ROM with `EGG_MOVES_OUT`). The DS games' are `DsMoves` (C: `3ds/core/pd_ds_moves.c`, change
both; `DsMovesTest` with `DS_MOVES_OUT` writes what `make -C 3ds test-ds-moves DS_MOVES=<folder>` compares): two columns of `NdsArt`'s dex file
("-" none, empty not read) and CHECK's lists. Found by shape in every language and hack. Traps: go by the personal records' path for which game it is
(Platinum Reforged also has files under HeartGold's paths, Pearl only has `personal_pearl`); a tutor table's rows skip the egg and the Bad Egg, so
forms come two sooner; the starters' three and the dragons' move are in no table (a Gen 4 script, a Gen 5 bit). Tutors aren't read in Boundless
Black 2, Heartfelt Gold and Origin HeartGold (their tables are longer than the one we know), so no MOVE TUTORS list shows there. Celia has no evolutions or learnsets located; Rogue no learnsets (its baked profiles).

**AREA > ALL MY GAMES** (`ui/DexAllGames.kt`, `CatchGames`, 1.7.3): which library games have the Pokémon. Each game's wild places are one
small text file (`data/CatchIndex.kt`, `CatchFiles`: named by path, size, time and versionCode, so an update reads them all again; "nothing"
= read, no places). The decoders keep the game they read in process-wide globals, so **never read another ROM in the process that plays**:
Android reads them in `CatchIndexService`'s own process (`:games`, `RomFileCore` in `EmulatorCore.current`; `PokeDaisyApp` sets up only what
reading needs there), and the running game writes its own file when its DEX opens (all iOS has, and what adds a zipped DS game or a best
effort match that needs RAM). A ROM that brings the process down three times is left out. Games are matched by national number, by name when
either has Pokémon of its own (`ownPokemonOf`). SPOILERS on HIDE holds the places back until a tap. A new `activeGame`-like global that a
ROM read depends on has to be reset in `CatchIndex.read`.

**DEX forms**: species ids that share a dex number (regional forms, Megas) share an entry, an icon each under the picture (`FormStrip`;
`DexUiState.openForm(national, species)`, which every link uses; setting `open` goes back to the number's own species). They come from the
game's own tables (`PokedexSource.formsOf`, no list per game): a slot with no name, stats or picture isn't a form (its links open the usual
page), one that differs from an earlier one only in size (a Totem) shares its icon. `entry(t, national)` stays the number's own page. DS games (1.7.3): the cart's form rows (`Gen4Dex.Pages.forms`: `DsForms` ids, Boundless's and the other hacks' own) that NdsArt drew
a front picture for (`Gen4Dex.formsOf`), kept only once the pages are in; a form's page is its row with the species' number.

**DEX list filters**: under the seen / caught rows (`DexFilter`; PARTY + PC = `dexHoldings`, only where the boxes are read) the
list has TYPE (a seen type, then `TypeRelation` IS / HITS {0} HARD / RESISTS {0} over the running game's chart), NAME (`DexNameSearch`:
a letter grid in the left column, contains, keys that would find nothing dimmed; names that aren't Latin - kana, Hangul, `dexNameKeysFitGrid` -
get a pick-list of first letters instead, `DexUiState.letter`; with SPOILERS on HIDE both only see entries the player may, `dexVisibleNameOf`)
and SORT (`DexSort`: a base stat, highest first, read by `rememberDexStats` for seen entries only while one is on; Gen 1's five stats are
HP / ATK / DEF / SPEED / SPECIAL, `gen1Stat`, every other game's the dex page's six, `DexSort.offered` / `sortFor`). The rules are pure in `DexQuery.kt` (`DexQueryTest`); `rememberDexList`
gives the list and the entry page the same order. ui-preview `emerald-dex-list-*` (needs `-Prom`).

**Move advice (GitHub #45, phases 1-2: the original games only)**: `MoveAdvisor` (`data/MoveAdvice.kt`) scores a moveset
as the mean over defending types of its best hit (power x accuracy x1.5 own type x the stat it runs on - Gen 3 splits
physical / special by type) plus status / side-effect tiers by gBattleMoves effect (a share of that score, less for a second
of a kind); the best swap wins, SKIP under `MIN_GAIN` (`MIN_GAIN_HM` to learn an HM); HMs are never forgotten. Ties prefer
forgetting a weaker move of the new move's type. Data: `MoveStatsGen.kt` (`scripts/gen_move_stats.py`, pokefirered's
gBattleMoves - shared by FR/LG/R/S/E, `movesAreVanilla` = FIRERED / EMERALD kinds), TM items 289..346 -> `DexDetails.tmhmMoves`.
`MoveLearning` gathers a mon's next 4 level-up moves + bag TMs (`options`) and a TM's party fit (`learners`), on IO, cached for
the UI to start from. UI: the summary's LEARN button (`CanLearnSection`, moves left with a FORGET tag on the pick's victim) and
the ITEMS bar's `TmLearnersRow` (`ItemsScreen(itemExtra = ...)`); verdicts follow BATTLE HINTS, facts don't.
An expansion hack gets it with `machineItems` in its `[pokedex]` (gTMHMItemMoveIds; Wishes 1.3.2), or by its item names (SoulGold, below): `ExpansionAdvice`
names each effect number by a vote of the original games' moves, and a move it can't name gets no verdict. Read its whole list
(`WishesLearnTest` writes `app/build/wishes_learn.txt`) before turning on another game: that's how recoil read from the shared argument
byte was caught. The type numbers there aren't the old games' (9 is Steel, not ???). Other hacks need their
own move stats (their generators read gBattleMoves already) and TM item -> move mapping; phase 3 (the game's "forget a move?"
prompt) needs per-game addresses. **SoulGold** (2026-12-25, `ExpansionMachines.byName`): an expansion teachable list is
bare move ids, so which bag TM is which move comes from the item table's names, checked against the ROM's {item, move} list (v1.2.1:
0x0875B194). Traps there: "TM Hidden Power" has no number, "Will-o-Wisp" another case than the move, "TM Case" is no machine. Another
expansion hack goes in `byName` once its names pass the same check. Its verdicts are `ExpansionAdvice`'s in v1.1.4 and v1.2.1; v1.2's move table
isn't mapped (`movesInfoBase` 0), so it has the list without them (`expansionListOnly`).

**IVs / EVs (summary STATS, battle INFO STATS)**: `decodePartyMon` reads them from the BoxPokemon itself
into `Mon.stats` (`MonStats.kt`): EVs substruct, Misc +4's IV word (plaintext CFRU boxes: +0x38 / +0x48),
nature = PID % 25 XOR expansion's `hiddenNatureModifier` (+0x12 bits 3-7, 0 elsewhere: Mints), stats from the
party fields. Checked on every fixture by recomputing the stored stats from the ROM's base stats (equal, or
1 below where EVs came after the last level-up); SoulGold's 96-byte struct
"didn't add up" until 2026-12-25 because the IV word and the Mint byte were read at vanilla's places: v1.2.1's IV word is 8 bytes sooner
(`plainIvs`) and the nature modifier is by the language byte (+0x14). Every capture of its builds matches now (`SoulGoldSummaryTest`), its EXP bar
on the ROM's growth rates. The ability slot isn't in its IV word but above move 4
(`abilitySlotAt` / `abilitySlotBit`: v1.2.1's +0x33 bits 5-6, read off GetBoxMonData's field 56; the older builds' bits 4-5, off v1.1.4's trained
party, whose slots are 0 and 1: a 2 there is unseen). 2 = the hidden ability; the species' three come from its own FORM's page (`DexEntry.abilityIn`).
`abilitySlotReadable` stays false for every other expansion game until its slot is read too.
**SoulGold's innates** (`Innates.kt`, v1.2.1 only: `SpeciesInfoDex.innates`, null everywhere else): three more u16 abilities at gSpeciesInfo +0x20, all
working beside the slot's, from Lv75 / 85 / 95 (0x087DD8FC). Flag 0x93D (Artifact of Order) turns them off, 0xA0F (Chaos) all on; a battle facility
ignores both and has its own off flag, 0x1031. `Innates.mode` is set by `buildSnapshotView`; the facility check leaves out the game's last case (two
map checks between battles). Matchups and verdicts don't count innates (on purpose, 2026-12-25). BATTLE FOCUS doesn't show them.
The C hosts still read none (`pd_party_layout_soulgold`, `hasStats` false): they need the same two offsets.
The DS games (2026-11-14) read theirs in `decodeGen4PartyMon` (every Gen 4 / 5 game): block B +0x10's IV word (Gen 3's order),
block A +0x10's EVs, the party fields' stats; nature = personality % 25 in Gen 4, Gen 5's own byte at block B +0x19 (it can
differ). `DsStatsTest`: Black 2 / White 2 fixtures against the carts' personal records (KYUREM's forms by hand), Platinum /
SoulSilver by public base stats. Hidden Power's power on the retail carts only (`retailDsGame`: not Origin / Renegade / Redux).
Battlers get theirs by matching species / level / HP
against the party and `Telemetry.battleFoes` (gEnemyParty, now read in wild battles too; `enemyParty` stays
trainer-only for FOE TEAM). Hidden Power's power shows only on FIRERED/EMERALD kinds (expansion uses a flat
60). Foe IVs sit behind SETTINGS > FOE IVS (`Prefs.showFoeIvs`, off): INFO's STATS button.
The Game Boy games (2026-11-13) carry DVs in the same `MonStats` (`StatKind`: GEN1 / GEN2 = four DVs, HP's from their
low bits, stat experience for EVs, Special in both special slots - Gen 1's one Special stat too; POLISHED = six DVs, EVs and
its nature, the personality byte's low 5 bits, Gen 3's numbering), from the party struct and, for a wild foe, the battle
struct's DVs (`gen1WildFoe` / `gen2WildFoe` -> `battleFoes`) with the stats from the unmodified copy - wEnemyMon's carry stat
stages (a LEER halves Gen 1's Defense): Gen 1's wEnemyMonUnmodifiedMaxHP CD24 in every cart, Gen 2's wEnemyStats
(`Gen2Config.enemyStats`: Crystal and hacks C6C1, Gold / Silver CB9F; Polished Crystal keeps stages out of its struct).
`GbStatsTest` works every fixture's stats out again from base stats (the carts' own with `-DromDir`). Gen 2's Hidden Power (`gen2HiddenPower*`) only on Gold / Silver / Crystal / Crystal Clear; none on Gen 1 / Polished.

**Held-item marker** (PARTY slots): the game's own (`sHeldItemGfx`, an item over Mail, 8x8 each - `RomArt.HOLD_ICONS`, FireRed's
bytes = Emerald's) at the icon's top-left + (16, 22) - the party menu's sprite coords (20, 50) by the icon's (16, 40) - moving
with the icon; `Mon.heldItem` / `MonView.heldItemId` from the Growth substruct (CFRU plaintext boxes: +2). GbaPartySlot and the
palette slot both draw it.

**Bag favorites** (ITEMS): the star button beside USE in an item's description bar stars it for this ROM only
(`FavoriteItems`, Compose state; `Prefs.favoriteItemsFor(crc)`, loaded in `loadRom`, item ids). Starred items come first
in the DEFAULT order (bag order kept among them) and carry a gold star (`PixelIcons.star`, `OptionColors.favorite`) in
every order. A FAVORITES tab (`FAVORITES_TAB`, under ALL) lists them alone, shown only while the bag holds one
(unstarring the last goes back to ALL); ui-preview `*-items-favorite`, `*-items-favorites-tab`.

**Item descriptions are read from the player's ROM, never bundled** (they're the games' prose; names stay bundled):
`itemDescription(id)` -> `RomItemText` (through `PokedexSource.reader`, cached per ROM) with the game's
`NativeConfig.itemDescs` (`ItemDescTable`: base / stride / description-pointer offset, `vanillaItems` / `japaneseItems`
for struct Item; expansion's gItemsInfo has it 8 bytes before the name; Rogue chains gRogueItems via `next`). The Poller
picks it on detect (`matchesRom` checks vanilla ones).
No ROM = "". Yellow keeps our own hand-written text (`ItemDescriptionsYellow.kt`).
The generators no longer write descriptions; `RomItemTextTest` pins a few per game. A new game needs its `itemDescs`.
