# Save files, resume, backups, REWIND, SAVE EDITOR, PAL PARK, POKe TRANSFER

**Instant companion on a resume** (`SnapshotCache`, `<state>.companion` beside every savestate, a few KB): a launch
that resumes from a state shows the party / bag / map / status bar as that state left them
(`TelemetryStore.showCached`, set before the engine starts) and the live data replaces it in place once it has data
(`hasData`); DEX / GUIDE / CARD need ROM tables, so only their tab chips are kept (`SnapshotView.cachedTabs`) and they
wait on LOADING. A resume that doesn't load (save changed) drops the copy. Icons read live from the ROM reload on
`DecompIconSource.generation`. The 5-6 s LOADING it replaced was mostly detection; retail FireRed / Emerald are now
recognised at once by their masked hash (`RETAIL_SHA1S`). The open tab (`selectedLabel`, `backTab`, `settingsUi`) lives outside `key(snapshot.game)`, so the
game being detected mid-launch no longer sends a player who opened SETTINGS back to PARTY.

**Save files are sacred**: an mGBA state carries the save as it was, and loading one
(`SAVESTATE_SAVEDATA`) writes that copy over the save file. So the auto-resume first checks
`pkStateMatchesSave`: if the file changed since the state was made (RetroArch played it, the saves
folder moved, a save copied in), the state is set aside as `resume.replaced` and the game boots
from the file (a real report: a resume state from a blank first boot wiped an Unbound save to all
0xFF). The save reaches mGBA through `pk_save_vf` (`pk_savevf.c`): mGBA maps it with a shared writable mmap and never checks the result, so a save opened read-only (another app's file without All files access) gave it NULL and the first flash read crashed (GBASavedataReadFlash on Crashlytics); a map the file can't give is a copy in memory now, written back on sync / unmap. Every start also copies the save to `<saves>/pokedaisy-backups/` first (`SaveBackups`, newest
10 distinct), which the library's RESTORE BACKUP lists. Settings > FOLDERS > SAVE BACKUPS (`Prefs.saveBackups` /
`saveBackupsKeep` / `saveBackupsDir`, read through `SaveBackups.settings`, NEW tag) can turn that start's copy off, keep 1-50,
or put every game's in one folder (RESTORE BACKUP lists both places); the save editor's backups ignore the switch (`force`). Never add a path that writes the save
without both.
A save the game is writing always finishes before the core stops (`pkFinishSave`, from EmulatorEngine before the suspend
state and before `pkDeinit`): frames run unheard while mGBA's savedata `dirty` flag is set. Leaving mid-"SAVING..." and
then swiping the app from recents used to leave the newer slot half written ("The save file is corrupted"; checked
headless on Emerald: 276 frames to finish).

**Sleep (screen off) doesn't stop the game**: `onPause` with the device non-interactive calls `EmulatorEngine.sleep`, which
finishes a save in progress, writes the resume state (in case Android ends the app meanwhile) and holds the loop between
frames with the core up; `startGame` wakes it (`engine.sleeping`) and drops that state - no core restart or state load on
wake (players saw every wake as the game restarting). HOME, another app or a close still stop it. A paused activity no longer
always means a stopped engine: check `engine.running` (onNewIntent, onDestroy do).

**Where a save is** (`SavesLocation.saveFor`, every save path goes through it): the game's own folder (library
menu > SAVE FOLDER, `Prefs.romSaveDir`, by file name; setting it copies the current save over if the folder has
none - never moves it), else the first of the saves folder and Settings > FOLDERS > ALSO LOOK IN (`Prefs.extraSaveDirs`)
holding one - played and written where it is, so RetroArch's per-core folders keep their saves - else a new one in the
saves folder. Only the folders themselves, never below (a user's synced RetroArch/saves pulled in Syncthing's
`.stversions` when FOLDERS listed recursively; that list now skips hidden folders). `SavesLocationTest` pins the order.

**SAVE EDITOR / save editing** (was PC BOXES, renamed 2026-11-03; a game's library menu, `SaveEditorActivity`, `companion/data/save/`,
docs/DEVELOPMENT.md's "PC BOXES"; on for everyone since 2026-11-01, its flag gone; the library's TOOLS has SAVE EDITOR (`EXTRA_PICK`: the game
picked first) and TRADE SAVES (`EXTRA_TRADE`: the two games picked, then the trade alone, BACK out to TOOLS - the user's call: it read as a page
inside the editor); manual `save-trade.md`, NEW tag `SAVE_TRADE`):
the save *file* read and written with the game closed, never game RAM. Writes go the game's way (`Gen3SaveFile.withBlocks`:
the other slot, counter + 1, rotation + 1, checksums over each chunk's real size) so the loaded slot stays the game's fallback,
and only after `SaveFileEdits` has a backup, a still-unchanged file and a read-back; then `boot_fresh`. Retail-layout games only
(`Gen3SaveFormat`, `Gen3SaveData.mismatch()` refuses other layouts). PC records move byte for byte; TRADE (`Gen3Trade`) keeps the
games' own rules and after-effects (pret's `trade.c` / `link.c`: Sevii link flag, National Dex / regional dex, eggs, Mew / Deoxys'
fateful bit, the Pokédex's three seen copies, trade evolutions + EvolutionRenameMon, R/S's National Dex) and writes both saves or
neither (`SaveFileEdits.writeBoth`). Icons come from the ROM file: GBA by `RomMonIcons.forRom` (the game's config by hash, else the tables its Game Freak ROM header names at 0x08000138 - a rebuild that moved them still says where - else its base game's; each checked against the file), DS by `NdsArt.monIcons` (the cart's icon archive, decoded one at a time: no play needed); an egg goes to `MonIconLoader.load(species, egg = true)`, since Gen 3's egg id 412 is BURMY on the DS. Values
(money, coins, the bag, a Pokémon's held item and moves) take only what `Gen3Legal` allows (`SaveTablesGen.kt` from
`scripts/gen_save_tables.py`: each game's pocket items, learnsets, TM / tutor sets, pre-evolutions); the editor throws before a
byte changes otherwise, and key items / HMs are never taken away. Round two (2026-11-15, NEW tag `SAVE_EDITOR_PLUS`; the user's call:
*game-possible values only*): pages POKéMON / BAG / TRAINER and a Pokémon's page (`SaveMonPage.kt`); nature / gender / shiny /
ability by a new personality keeping the rest (`Gen3Personality`), IVs, EVs (510), level up from the one read, friendship, a nickname
for the save's own OT; party <-> PC moves and party trades with the PC's rules (`SaveEditRefused` carries the reason); box rename /
sort / search / release; Pokédex marks and the event tickets as their distribution scripts gave them (`Gen3Events.kt`).
docs/DEVELOPMENT.md's "Round two". **HeartGold / SoulSilver and Platinum USA rev 1** too (`Gen4Save.kt` behind `SaveModel.kt`'s interfaces,
`Gen4Layout` for each game's offsets, the cart's own tables: `NdsArt.readSaveTables`): every page (BAG / TRAINER through `TrainerBagEditor`,
which Gen 3's editor implements too); HG / SS's edit goes into the other half with every PC box flagged changed, Platinum's is a full save
(global + 1, each block into its other copy). Checked by booting edited real saves in `nds_dump` and saving in the game on top. Nicknames /
box names (`Gen4Text.encode`), GIVE / TAKE through the bag, and HG / SS / Platinum trades (`Gen4Trade`, `TradeRules`; Pokédex as pokedex.c
registers a received one) too. English **Diamond / Pearl** too (2026-11-16, `Gen4Layout.DP`, NEW tag `SAVE_EDITOR_DP`; pret/pokediamond and a new game played
headless to the player's room, `Pokemon - Diamond Version (USA) (Rev 5).sav` beside the ROM): Platinum's save code with blocks of 0xC100 / 0x121E0,
the general block's structs earlier, a Pokédex with Deoxys' forms in the flag arrays' top bits, no Rotom / Shaymin / Giratina forms and languages
for 14 species only (`MEISTER_SPECIES`, `languageByte`); Pearl's personal data is its own file; Pal Park leaves Platinum's met-location field out;
Platinum-only forms aren't traded to it. An edited save (a HeartGold Pokémon traded in, money, Potions) booted in nds_dump, shown by the bag and the
trainer card, saved in game on top and read back (`aRealDiamondSave`, `DIAMOND_EDIT_OUT` / `DIAMOND_READBACK`). Not yet: DS play time, other
languages' Diamond / Pearl. The 3DS port has the Gen 3 editor (every page) and trades (party too) in C (`3ds/core/pd_save.c`,
`pd_library_saves.c`; names typed on the console's swkbd): its tables come from the app's generated Kotlin by `3ds/tools/gen_save_tables.py`
(rerun it after changing `SaveTablesGen.kt` / `SaveSpeciesGen.kt` / `SpeciesDexGen.kt`; `make -C 3ds test-save` fails while it's stale). Its TRAINER > MISSING (`pd_missing_list` / `pd_missing_add`:
the other GBA saves read one by one) lists the gaps and where to get each, without opening the trade for you (the library's pages would have to
switch under it); TRADE AND BACK is `pd_trade_back`. No Pal Park there: the 3DS app reads no DS save.

**ROM hacks in the editor** (2026-11-25, `docs/plans/save-editor-hacks.md`; behind `FeatureFlags.saveEditorHacks`, on since 2026-11-29 (1.7.0; off 2026-11-27 to 11-29): `-Ppokedaisy.saveEditorHacks=false` builds without it / marker `save-editor-hacks` -> `SaveEditorHacks.enabled`, set at process, library, editor and game start; off, `Gen3SaveReader.formatFor` turns a `HACKS` cart away and `NdsArt.readSaveTables` / `readGen5SaveTables` a non-RETAIL family, so the editor, its tools, cloud trades and the web's rules sheets all leave hacks alone, while randomized / in-place carts under retail's layout still read; tests that read hacks set it on; manual text in `docs/manual/save-trade.md`'s ROM hacks, the cloud parts in the cloud sync draft): a save carries its `Gen3Rules` (`Gen3SaveReader.formatFor` / `rulesFor`): retail's generated tables, a known hack's read from its ROM (Legacy, Kaizo, Recharged Emerald, Seaglass, Lazarus, Dreamstone, Wishes, Heart and Soul, TMT2, SoulGold, Clover, Glazed, Orange Islands, Ultra Violet, Ash Gray, Rocket Edition: `Gen3SaveReader.HACKS`; the expansion hacks (`Gen3SaveFormat.SEAGLASS` / `LAZARUS` / `DREAMSTONE` / `WISHES` / `HEART_AND_SOUL` / `TMT2`: each its own SaveBlock1, its pocket numbers `ExpansionTables.pocketIds`, newer builds' item names behind pointers and own TM list `newerItems`, evolution numbering from the dex's `EvoLayout`): packed records `Gen3Rules.packedRecords` read / written by `Gen3BoxMon`, rules `ExpansionGen3Rules`, Pokédex bits in SaveBlock1 `Gen3SaveFormat.dexOwnedSb1Off`; an in-place hack's tables where retail's code points, `InPlaceBase.follow`; Recharged's Medicine pocket is `BagPocket.MEDICINE`, its 48-byte items `ItemLayout.RECHARGED`, Rebalanced's 4 bytes `Gen3SaveFormat.blockLead`), a randomized / in-place-edited English FireRed or Emerald its own ROM's at retail's addresses. Trades link one `family` only; Pal Park takes `RETAIL` only. The DS games have a `family` too (`Gen4GameData` / `Gen5GameData`: Renegade Platinum, Sacred Gold with Storm Silver, the Redux pair, Heartfelt Gold's own: `Gen4Layout.HEARTFELT`, 30 boxes, its Pokédex's seen / gender bits moved, hg-engine's records with experience in 21 bits and an ability's ninth bit at the top, `Gen4GameData.hgEngine`, species ids past the Dex `nationalNumbers`, learnsets / TM bits from its own files; Origin HeartGold's own too: `Gen4Layout.ORIGIN`, 24 boxes, 0xC8-byte dex arrays with no language bytes, its ability id at block B + 0x1A with its slot in block A's ability byte, `Gen4GameData.originRecord`, three abilities a species, its machines by its own rule, `NdsArt.originSaveTables`; a trade evolution keeps the ability's slot, `evolvedAbility`), Gen 5 TMs come from each cart's ARM9; `EditorRomSweepTest` runs every ROM in the folders through it. **CFRU** (Unbound and its translations, Radical Red, Amethyst, GS Chronicles, Sword and Shield; Gaia, Let's Go and Elysium as `cfruLite`: the chunks and parasite only, vanilla's PC, the parasite RAM 0x0203C000 on: `Gen3SaveFormat.UNBOUND` / `RADICAL_RED` / `AMETHYST` / `GS_CHRONICLES` / `SWORD_SHIELD`, `CfruSave.kt`, `CfruRules.kt`): 0xFF0 chunks, the parasite in three sectors' tails and sectors 30 / 31 outside the slots, 25 boxes of 58-byte records spread over four blocks; `CfruSave.toVirtual` gives the editor vanilla's shape (25 boxes of 80-byte records, SaveBlock1 with the parasite and 30 / 31 after it) and `toReal` packs it back. Its records are plaintext in G-A-E-M order, checksum 0 (`Gen3Rules.plainRecords`), the hidden ability the IV word's top bit (`hiddenAbilityBit`); gItems by slot (its itemId field is junk); a write is checked against what CFRU keeps (full PP, no contest stats / ribbons). **A hack's rules keep only the ROM pages they read** (`RomBytes.compact`: every answer read once, then the 32 MB let go) and are kept per ROM (`Gen3SaveReader.rulesFor`, several ROMs share a format): the game list, the collection and MISSING read every save. **SoulGold** (`SoulGoldSave`): its 76 / 96-byte records converted to expansion's packed ones and back; each slot owns sectors 28 / 30 or 29 / 31, stamped with its counter (a write copies them over, else the game calls the slot corrupted). Imperium / Team Rocket 2026 / Gen 3 Evolved (one save block, no second slot) and the rest: not yet (the plan says why).

**PAL PARK** (TOOLS, `EXTRA_PAL_PARK`; `save/PalPark.kt`, `ui/PalParkScreen.kt`, NEW tag `PAL_PARK`, 2026-11-16): six Pokémon from a GBA save's PC into an
HG / SS / Platinum save, by pret/pokeplatinum's own migration (decompiled: `src/main_menu/gba_migrator.c`'s rules, `gba_pokemon.c`'s
BoxMonGBAToBoxMon, then scrcmd_catching_show.c's store with UpdateMonStatusAndTrainerInfo case 2 = met at Pal Park (55) today at its level;
HG / SS's overlay isn't decompiled, its scrcmd_12.c stores the same way and its ball setter fills HGSS_Pokeball too). The National Pokédex and a
GBA cart in the DS game's language (main_menu.c) gate it; the day's wait and the park itself are left out. Its item map, refused items, HMs,
new-ability species and GBA -> DS charset are `PalParkTablesGen.kt` from `scripts/gen_pal_park_tables.py` (`$DECOMPS/pokeplatinum`, `--check`).

**MISSING** (the editor's TRAINER > POKéDEX, `save/MissingDex.kt`, `ui/SaveMissingPage.kt`, NEW tag `SAVE_MISSING`): what a save's dex hasn't
caught (regional until National, the dex's order) and the other saves' Pokémon that could fill it, each judged by `Gen3Trade` / `Gen4Trade` /
`PalPark`; a row opens TRADE or PAL PARK with it picked (the editor must have no unsaved edits). Pal Park checked in HeartGold (2026-11-16: a real Emerald six
booted in nds_dump, the memo "Arrived at", saved in game on top, read back); Platinum too (2026-11-16: the same six into a copy of
the headless Platinum save with its National Pokédex switched on, its save window counting them, saved in game on top, read back; then on
through POKé TRANSFER into Black, saved in game there and read back).

**TRADE AND BACK** (TRADE, `save/TradeBack.kt`, NEW tag `TRADE_BACK`): a Pokémon picked alone that the other save would evolve goes there and
straight back by two `TradeRules.send`s (waiting in the partner's first free PC slot; a party one steps back to its place), both editors put
back (`MonSaveEditor.snapshot` / `restore`) if either leg is refused. MISSING lists it (`Way.TRADE_BACK`) and a pre-evolution in another save
that evolves as it arrives (`Way.EVOLVES`).

**COLLECTION** (TOOLS, `EXTRA_COLLECTION`; `save/SaveCollection.kt`, `ui/SaveCollectionScreen.kt`, NEW tag `SAVE_COLLECTION`): every readable save's party
and PC in one list (search, game, shiny, order); OPEN (the editor on it, `load(focus)`), TRADE (`pickA`) and PAL PARK (`palPick`) all come back
to it read again (`backToCollection`).

**POKé TRANSFER** (TOOLS, `EXTRA_POKE_TRANSFER`; `save/PokeTransfer.kt`, `save/Gen5Save.kt`, `ui/PokeTransferScreen.kt`, NEW tag `POKE_TRANSFER`, 2026-11-16):
six from an HG / SS / Pt PC into a Black / White / B2 / W2 PC by the Lab's rules (National Pokédex, one language, no egg / HM / Spiky-eared Pichu,
items back to the Gen 4 bag) and PKHeX's PK4 -> PK5 with the game's own date (met at 30001 today at its level, friendship 70, nature byte,
full PP). The Gen 5 file: two equal copies, a CRC16 per block inline and in the checksum block's table (`Gen5Layout`); the Pokédex
registered PKHeX's SetDex way with its form / shiny-display slips fixed. Checked end to end 2026-11-16: an Emerald six through Pal Park
into HeartGold, then six through Poké Transfer into the player's Black, booted in nds_dump (the memo "Apparently arrived at Lv. 30",
Johto), saved in game, read back. **Black / White and their sequels in the editor** (`Gen5SaveEditor`: every page, NEW tag `SAVE_EDITOR_GEN5`, 2026-11-16): the blocks it
touches (box names, the 24 boxes, bag 0x18400, party, trainer, the money block, the Pokédex) found by their CRCs in the player's Black and Black 2
saves (`Gen5Layout.editedBlocks`); the cart gives level-up moves, evolutions, PP, item pockets (bits 7-10 of a/0/2/4's u16 at +8: items, medicine,
TMs, berries, key) and the regional dex (a/0/1/6 member 668 / 709). Gen 5 keeps the nature in its own byte (any nature, any personality); the
ability is personality bit 16, a hidden one kept; TMs are one each. MISSING on a Gen 5 save looks at the Gen 4 saves through Poké Transfer
(`Way.POKE_TRANSFER`, a row opens the transfer with it picked); Gen 5 saves trade with each other (`Gen5Trade`, 2026-11-16: the cart's trade evolutions, method 7 = traded for that species, so `TradeRules.evolution` takes the swap's partner; an item Black / White lack refused; a real Black -> Black 2 trade booted, saved in game, every CRC checked). Checked 2026-11-16: an
edited Black save (money, a level, IVs / EVs, a nature, PC -> party, an item given) booted in nds_dump, shown by the game's own party and trainer
card, saved in game on top and read back (`Gen5SaveTest`, `POKE_TRANSFER_EDIT_OUT`).

**REWIND** (Settings, `Prefs.rewind`, off by default; REWIND HOLD hotkey, R on a keyboard): `pk_rewind.c` - mGBA's own
diff ring (`mCoreRewindContext`, 600 entries, one every 2 frames: ~20 s, rewinds at 2x) but with states taken / loaded
WITHOUT `SAVESTATE_SAVEDATA`: mGBA's `mCoreRewindRestore` would write the state's save over the save file every
rewound frame. Muted and 1x while held; at the oldest entry the frame stands still. Our native target must get
mGBA's own `USE_PTHREADS` (CMakeLists.txt): without it mGBA's headers fall back to `DISABLE_THREADING`, our
`mCoreRewindContext` came out ~100 bytes short of libmgba's, and REWIND OFF ran Deinit on garbage thread / mutex fields
past `g` - the game froze and the core lock deadlocked the next close (an ANR on Glazed); `pk_rewind.c` `#error`s on it now. Verified on the API 32 emulator
(`Pixel_3a_API_32_arm64-v8a`, arm64 like the Thor: `adb root`, push a ROM and `chown` it to the app's uid, prefs via
`run-as`, hold keys with `sendevent` on the `qwerty2` device).

**3DS games' save work before the boot** (`N3dsSaves.importIfNewer`, `prepare`: the backup, the format file) runs on the game
thread through `N3dsSession.beforeBoot`, after the game before it has stopped. Never on the UI thread: a slow SD card froze
the app as Y Legacy opened (an ANR in 1.7.2 beta 5, Retroid Pocket Flip 2).
Three things hang on that order. RESUME GAMES' check of the state against the save (`N3dsResume.check`) runs in
`loadStateWhenUp`'s `check`, once `coreReady` (so after the import): checked on the UI thread before it, a state older than an
edited copy loaded over it. A throw in that work refuses the boot (`N3dsSaves.NOT_READY`): a save left without its format file
boots formatted away. So does an edited copy that couldn't be brought in: played on without it, the game's newer save went
over the edit at the close, with no backup of it. And the game thread checks `retired` after it and after the bind: `stop` gives up waiting after 5 s and
would leave a core booting with nobody in charge.
