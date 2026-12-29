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
**Named backups** (2026-12-24, `NamedBackups` in shared, `GameBackups` on Android, `IosNamedBackups.kt`; window `LibraryBackupsDialog`): kept until the player
deletes them because they're in `pokedaisy-backups/named/` (a 3DS game's in `backups/named/<title id>/`), and every rotation, older versions' and the C hosts'
included, only looks at files directly in the backups folder. Never put one beside the dated ones. The name is in the file's name. `SaveBackups.list` stays the
dated ones alone: the "is the newest backup this save?" checks read its first entry.
A save the game is writing always finishes before the core stops (`pkFinishSave`, from EmulatorEngine before the suspend
state and before `pkDeinit`): frames run unheard while mGBA's savedata `dirty` flag is set. Leaving mid-"SAVING..." and
then swiping the app from recents used to leave the newer slot half written ("The save file is corrupted"; checked
headless on Emerald: 276 frames to finish).

**The armGBA core's states hold every console's save** (`unserialize_keeping_saves` in `libretro/pd_libretro.c`): its unserialize
puts them back, so each console's own `savedata.storage` is copied out before and back in after, for any load (a slot, rewind, UNDO
TURN, BOSS RETRY). Not through `RETRO_MEMORY_SAVE_RAM`: with LINK PLAY's pair file armGBA writes the players' saves itself and gives
no SAVE_RAM, and until 2026-12-27 a state load there wrote every linked player's old save over the newer file. Anything new that
loads a state goes through `retro_unserialize`, never `mgba_retro_unserialize`. `libretro/test/state_save_test.c` (its own made-up
game, one to four players, run by `scripts/ci/libretro.sh`). A linked netplay rollback is left to armGBA.

**SoulGold checks the chip for the save it loaded before it saves** (2026-12-28, a Steam Deck report: "Please exchange the backup
memory"). With the newer save kept, a state from two or more in-game saves back names one that is gone, and the game then refuses every
save, in each later session too, as RESUME carries that RAM on. `pd_save_note_refresh` (`3ds/core/pd_save_note.c`, called by
`unserialize_keeping_saves` and `pd_armgba_load_state`) writes the chip's newest save into the game's own record after a load: the
configs' `saveCounter`, and 1.2.1's `loadedSave` too. It leaves a state made mid-save alone (the game goes on writing by that counter),
told from the save memory the state itself holds, so it runs before the kept save goes back. A new SoulGold version needs both addresses.
Not covered: 1.1.4 / 1.2 with no save on the chip, LINK PLAY, a core whose states hold no save. Android's manual loads bring the
state's own save back, so the two agree there. `make -C 3ds test-save-note`.
**GBA SLOT** (library menu of Diamond to SoulSilver, `Prefs.romGbaSlot`, NEW tag): the DS game writes the GBA game's save itself when it
migrates, but never the file. The core gets the 128 KB chip at the start and hands it back once (`pk_nds_slot2_save`) when nothing wrote
it for 60 frames **and** the DS save is on the disk: a stop in between leaves the six in both games, never in neither. `GbaSlotSave`
parses it (checksums, party) before `SaveFileEdits.commit` / `commitIosSaveEdit` puts it over the file it read, on the emu thread. A file
that isn't a sound save of that game is never shown to the DS game (it gets an erased chip, never written back). Loading a DS state keeps the slot's save as it is now
(`slot2Restore`; DSperate's cart is moved over): a state must not bring the six back, so one from before a migration has them in neither game
(the manual sends the player to RESTORE BACKUP).
On the computers `3ds/core/pd_gba_slot.c` is `GbaSlot.kt` / `GbaSlotSave` in C (**change both**; `make -C 3ds test-gba-slot`) and the pick is a line in
`<saves>/pokedaisy/gba-slot.txt`. The host writes the DS save on its own thread, so `gba_slot_store` (`linux/main.c`) writes it itself and checks it before
the GBA game's file. Closing the program mid-save: `slotClosing` runs the core once more, and it finishes both saves with **several** `finish_save` calls,
since one stops after 2 s of real time (a phone's limit) and on a busy computer that left the six in both games.

**The SDL host writes the battery save on a thread of its own** (`linux/save_writer.c`, from `sram_write` in `linux/main.c`,
every 120 frames when it changed): on a Switch the main thread's write, flush and rename held the picture for 80 to 265 ms at
each save. One write at a time, from a copy; only a finished write moves the comparison on, so a failed one is written
again. As the game closes, a write still going is waited for and the last one is on the main thread, before the resume state
and the cloud copy. A save shared with the firmware's emulators stays on the main thread. `linux/test_save_writer.c`.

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
neither (`SaveFileEdits.writeBoth`). Icons come from the ROM file: GBA by `RomMonIcons.forRom` (the game's config by hash, else the tables its Game Freak ROM header names at 0x08000138 - a rebuild that moved them still says where - else its base game's; each checked against the file), DS by `NdsArt.monIcons` (the cart's icon archive, decoded one at a time: no play needed); an egg goes to `MonIconLoader.load(species, egg = true)`, since Gen 3's egg id 412 is BURMY on the DS. A Pokémon in a list is drawn by `load(mon)`: DS and 3DS carts go by its form too (`FormIconLoader`, `SaveMon.form`), but the Vault's icons and the hacks that number forms among their species (Boundless Black 2, Heartfelt Gold, Origin HeartGold) still show the first form. Values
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

**A 3DS game's resume state is asked for with the game already paused** (`pauseGame`: `setPaused`, then `saveResume`; `endN3ds` after it).
Azahar can't take a state while the game's own file or network work runs, and that work only ends as the run loop runs. Until 1.7.3 beta 4 a
paused game skipped the state at once, and the one before it stayed: its save digest still matched, so the game opened far back without a
word. Now a paused game runs on for that work, up to `ASYNC_WAITS` passes (`settlePaused` in `pk_n3ds_jni.cpp`), with stand-in surfaces for
any that went away, since a frame that meets a dead surface never ends. A state still not written says so in the log ("resume state not written").

**A DS form's stats in the editor** (`Gen4GameData.stats` / `Gen5GameData.stats`, 2026-12-22): a party Pokemon's stats are worked out
from its form's own base stats (`formSpecies` + `formPersonal`, the game's GetMonBaseStat_HandleAlternateForm), falling back to the
species' where the cart has no record for the form. Before, a Rotom or Deoxys form put in the party got plain Rotom's / Deoxys's stats
until the game redid them (a box, a level up). `DsFormsTest`'s Platinum party test checks it.
The desktop hosts' editor does the same (`pd_ds_cart_base_form`, `form_record`): Gen 5 by the record's own 0x1C / 0x20, Gen 4 by
pret's fixed numbers only on a cart with retail's 508 / 501 records (hg-engine hacks have 1,300+ numbered their own way and keep the
species' stats). `make -C 3ds test-ds-art` with `PD_DS_ROM` / `PD_DS_GAME` checks it per cart.

## Moving a Pokémon in a running DS game (computers and Linux handhelds)

`ds_box_move` / `ds_box_move_to` (`linux/dsperate/companion.cpp`) write the live save image. Two things lost Pokémon until 2026-12-27:
- **Gen 4 saves its boxes only when told they changed.** HG / SS by a bit a box (`mark_box`); Platinum, Diamond and Pearl by word 3 of
  SaveData (+ 0x0C, pokediamond's `largeSectorChanged`), before the block our layouts start at, so the layout's `modifiedFlags` is -1
  and `boxes_changed` sets it. Without it the next save in the game wrote the party and not the boxes: a deposited Pokémon gone, a
  withdrawn one twice. Platinum had this from 1.7.1 on. Check a new move in the saved file, not in RAM.
- **On the field every second frame ends with party records decrypted** (`ds_party_settled`; never two such frames in a row in Diamond,
  Pearl and HeartGold). A move then shifts records under the game's hands: a deposit in Platinum on such a frame left the rest of the
  party marked Bad Eggs (flags 4) in the save. The hosts run to a settled frame first (`settle_party`), and the move refuses otherwise.
  The HeartGold fixture is such a frame.

## Wonder Cards in DS saves

SAVE EDITOR > TRAINER > WONDER CARDS (`save/GiftCards.kt`, `ui/SaveGiftCards.kt`, NEW tag `GIFT_CARDS`, 1.7.3; every host that opens DS saves): a card file the
player picks goes into the save as the game would have received it. **No card is ever bundled, linked or named**; the tests make up their own.
- A save shows the window only when its block proves itself (`GiftCardEditor.gifts` is null otherwise): HG / SS and Platinum by the block's own
  CRC, Diamond / Pearl by the marker words, Gen 5 by its CRC. A hack that moved the block has no window.
- The block's size for the CRC is rounded up by the game: Platinum's covers 0x132C bytes, not the 0x1328 its struct adds up to.
- A gift's link to its card counts from 0 in Platinum / HG / SS (3: none) and from 1 in Diamond / Pearl (0: none).
- Card numbers index the received flags. The last one (0x7FF) is the menu's own switch, so a card can't have it.
- It needs the Pokédex (`pokedexObtained`, the byte before the National one). Platinum's National byte is at 0x31B of its Pokédex, not 0x319:
  `recordedLanguages` is 496 long. Both `Gen4Layout.PLATINUM` and the C save tools (`pd_ds_save.c`, `pd_save_ds.c`) had it wrong once.
- Gen 5's block is encrypted with a seed the save keeps; a card copied out of a save says "picked up", which ADD A CARD clears.
- Refused: kinds that aren't a gift to pick up (battle rules, photos, Pass Powers), another game's card, one already had, a full album.
  Nothing is thrown away to make room: that's the game's menu.
- **The computers and the Switch have a C copy**, `3ds/core/pd_gifts.c` (names from the cart in `pd_library_saves_ds.c`, its rows in TRAINER in
  `pd_library_saves.c` and the Vita's copy, the file from the host's `pick_card`). A change to what's read or written goes in both, then compare them:
  `GiftCardsRealTest` with `GIFT_DUMP=<folder>` writes what the app answers for thousands of made-up cards on every retail cart here and the saves it
  makes, `make -C 3ds test-gifts GIFTS=<folder>` does the same and compares byte for byte. The folder holds saves: never in the repo.

## JOURNEY in the save editor

`SaveJourney` reads it all from `MonSaveEditor.snapshot()` and writes its one edit back with `restore()`, so the editors know nothing of it.

- **BRING BACK** clears exactly the flag the game's own Hall of Fame script clears (`OneTime`: pokeemerald, pokefirered, HeartGold's
  scr_seq_T10R0701), only after a win at the League and only for one never caught. No adding to the Day Care, no new roamer.
- **A short safe list goes past "what the game does itself"** (the user's pick, 2026-12-26, over free flag editing and over nothing): one-time
  Pokémon the game never brings back (`Flags.again`: only where the map's script shows it whenever that one flag is clear, and only while the
  Pokédex hasn't it caught), and items lying around (`pickups`, PUT BACK). Never a list of every flag: most run the story.
- An item is in the list only if no script reads its flag: checked against each game's decomp for Emerald, Ruby / Sapphire, FireRed / LeafGreen,
  HeartGold / SoulSilver and Platinum. Key items and HMs are out by pocket, two more by `ASKED_ABOUT`. A new game needs the same check first
  (Game Boy, Diamond / Pearl and Gen 5 aren't checked, so they have no list).
- Emerald and FireRed have a flag for "it got away". **HeartGold hides them with the same flag before the story gets there**, so GONE needs
  the League won and, for three of them, more (`needs`). Kyogre and Groudon are left out (of the fought ones too: weather and story): both versions' script tests Kyogre's flag. Platinum brings none back.
- The Hall of Fame is outside the slots in Gen 3 to 5 and has its own checksum: checked before it's read, since some hacks keep other
  data in Gen 3's two sectors.
- A Day Care's level now = the record's experience + its steps. In Gen 1 and 2 the experience is added to the record itself, and the level byte stays the old one.
- Places found on real saves here, not in any source: Gen 5's Day Care and Hall of Fame, Gen 6's. **Gen 2's come from the carts' code only**
  (no save here has any of them filled). Not read: Gen 5's and 6's eggs waiting and roaming, Diamond / Pearl's bosses and roaming, all of Gen 7.
- Only retail layouts in Gen 3 (`format.retail`); a cart with other rules keeps the Day Care and Hall of Fame but no bosses or MET ONCE.
- **The computers and consoles have a C copy**, `3ds/core/pd_journey.c` (its glue `pd_library_saves_journey.c`, its tab in `pd_library_saves.c` and the
  Vita's copy). Its lists, `pd_journey_gen.c`, are written from `SaveJourney`'s by shared's `JourneyTablesTest` (`UPDATE_JOURNEY=1`), which fails when
  they're stale: change a list in Kotlin only. A change to how something is read goes in both, then compare them: `SaveJourneyRealTest` with
  `JOURNEY_DUMP=<folder>` writes what the app reads in the saves here and in copies with everything planted, `make -C 3ds test-journey JOURNEYS=<folder>`
  reads the same files. The folder holds saves: never in the repo. Place names stay English there, as in the C GUIDE. `test-journey-page` drives the tab.

## Memory Link in the save editor

`SaveMemoryLink`, read from Black 2's code and the program it sends to the other DS (no source had it).

- **0x7E000 / 0x7E400 is not Memory Link**, as offset lists online say: it's Mystery Gift's spare album. The link is at 0x7E800, one copy,
  outside both halves of the save, so `Gen5SaveEditor` keeps it beside its working data and nothing in the save proper changes.
- The same block starts with the Key System's 0x38 bytes. An existing block keeps them; a new one gets the save's own (0x25828). Never
  offer to change a key: that's a cheat, not something the link does.
- The rules in `plan` are the game's: flags only ever added, props only before the Prop Case and after a musical, the team only with the ending.
- A damaged block is refused, not replaced: the game shuts its Key System then too.
- The memories' titles and hints come from the cart (a/0/0/2 file 67). No titles (Boundless Black 2, or a hack without the list) = no MEMORY LINK.
- **The computers and the Switch have a C copy**, `3ds/core/pd_memory_link.c` (the block is `struct pd_ds_save`'s `link`; the other game's save is read
  through the editor's second side in `pd_library_saves_ds.c`; its rows on JOURNEY in `pd_library_saves.c` and the Vita's copy). A change to the rules goes in
  both, then compare them: `SaveMemoryLinkRealTest` with `MEMORY_LINK_DUMP=<folder>`, then `make -C 3ds test-memory-link LINKS=<folder>`. The folder holds
  saves: never in the repo.
- A link alone writes only the block, on both: neither copy of the save proper is refreshed from the other.

## LOOK AT A SAVE (Brilliant Diamond / Shining Pearl)

`Gen8Save` / `Gen8Names` (shared), `SaveViewActivity` (Android), `IosSaveView`; the pages are the SAVE EDITOR's own with `MonSaveEditor.readOnly`.
The computers and the Switch have a C copy: `3ds/core/pd_gen8_save.c` (the reader; names from `gen_gen8_names.py`) and `pd_library_view.c`, a page
of its own beside the Vault's rather than a mode of `pd_library_saves.c`, so nothing it reaches can write a save.

- **Read only on purpose.** There's no writer and no path for one. A new control on the editor's pages has to hide itself when `readOnly`.
- **Never tried on a real save** (none here, 2026-12-24): the layout comes from its public description and the tests from made-up saves
  (`SyntheticGen8`). A save that doesn't fit is refused (size + update number, party count, party checksums), so a wrong place shows as a refusal
  or as Bad Eggs. Try a real one before trusting a new field. The file's MD5 being wrong is only a line on the page, not a refusal.
- An update of the games changes the file's size: a new one needs its row in `Gen8SaveFile`.
- The app has no cart to read here, so the names are ours (English) and there are no base stats or full PP: 0 there means "not known", shown as "-".
- Its item numbers aren't the DS or 3DS games': never pass one to another editor. Species are National numbers, so a DS cart's icons fit.
- The manual says where the feature is, never how to get a save off a console.
- **A field read differently changes in both copies**, then compare them: `GEN8_DUMP=<folder>` on `Gen8SaveDumpTest` writes made-up saves and all
  the app reads out of each, `make -C 3ds test-gen8-save GEN8=<folder>` reads them again. `test-view-page` drives the C page (`VIEW_PAGES`).
- The host gives the C page its files (`pick_save`, `find_saves`, `found_save`): a host without them has no such page. The library lists every DS game
  for it, saves or not (`tools_list`), since it only wants one for the sprites, and takes the first cart that has icons to give.

## Sets as text and CHECK

MORE on a Pokemon's page (`SaveMonMore`): COPY AS TEXT / COPY THE PARTY (`SetText.write`), PASTE A SET (`SetPaste`) and CHECK (`MonCheck`).

**The computers and consoles have a C copy**, `3ds/core/pd_set_text.c` (its glue `pd_library_saves_text.c`, its rows in `pd_library_saves.c`, English
names from `gen_set_names.py`). A rule or a sentence changed in one is changed in the other: the C uses the app's English sentences as its
translation keys. `SET_TEXT_OUT=<dir>` on `SetTextRealTest`, then `make -C 3ds test-set-text SET_TEXTS=<dir>` compares the two on every Pokemon of
the saves here. Copying and pasting need the host's `copy_text` / `paste_text`: a host without a clipboard (Switch, 3DS, Vita) shows CHECK alone, and
Xbox can't paste (its clipboard answers later). The names shown differ in letter case: the C shows a GBA cart's own capitals.

- **A set changes a Pokemon the save has, of the same species.** It never makes one: cloning and making Pokemon are left out on the user's
  decision. Everything goes through `MonSaveEditor`'s own setters, so a new rule there holds for a paste too. `plan` runs it all on the working copy and
  puts it back; the screen shows that and `apply` runs it again.
- **What the text leaves out stays**, unlike the battle sites, where no level is 100 and no IVs are 31. So the copy writes every line, zeros
  included, and pasting it back changes nothing (`SetTextRealTest` does it for every Pokemon in the saves here).
- **English names go by number only in the retail games** (`SetNames.retail`). A hack's numbers may be other moves, so its own names are used.
- **Gen 5's hidden ability mark is block B + 0x1A bit 0**; + 0x18 bit 0 is the fateful encounter's (the C editor read that one until 2026-12-26).
  A new personality keeps the ability in the record, which one brought from an older game can have against its number.
- Game Boy: DVs are written twice their size, stat experience as the EVs that raise a stat as much.
- **CHECK says `?` for whatever an honest Pokemon can have** (events, moves from older games, and egg moves where the game's aren't read: the 3DS games) and `!` only for what the game
  never makes. The nature / IV roll (Gen 3, and Gen 4 up to SoulSilver) is a `?`: eggs and every change made in our own editor break it. Where it was met
  isn't checked, and the page must go on saying so.

## 3DS games' saves in the save tools

`Gen6Save` / `Gen6Editor` / `Gen6Trade` (shared), `N3dsSaveTables` (Android's cart side: the 3DS cart readers are in `app/`).
`N3dsSaveEditorTest` runs them on real saves of every game but X / Y Legacy, which is why those two aren't in `N3dsSaveTables.layoutFor`.

- **One copy, no fallback.** A `main` has a single block table at its end ("FEEB", each block's CRC); there's no older save for the game to
  fall back to, so a wrong byte is a lost save. `withData` rewrites only the changed blocks' checksums.
- **Gen 7 signs its save** (0x80 bytes at +0x100 of block 36). Moon, headless: an edit with right checksums, or one byte of the signature
  flipped, stays at the title screen. So Sun to Ultra Moon are read only (`Gen6SaveEditor.writable`): every change throws
  `SaveEditRefused`, `build` throws. No key goes in this repo.
- **The encryption constant never changes**, a shiny reroll picks a new personality only. A Pokemon from an older game (`fromOlderGame`)
  got its nature, gender and ability from its personality there, so those stay.
- **A trade's mark** (`Gen6BoxMon.handOver`) is what the traded Pokemon in two real saves have: handler name, gender and place, the
  species' first friendship, no affection, memory 4 with place 9 and one of 13 feelings (place 0 is only on ones brought from older games).
  Back with its first trainer the handler flag clears and its own friendship shows.
- **The Pokedex keeps more than seen and caught.** In saves only the games wrote, a seen species with forms has one marked and exactly one
  shown, and Omega Ruby / Alpha Sapphire's DexNav counts every seen species at least once. The forms' bit order is a table in the cart's
  code (`Gen6Code.dexForms`), never a list of ours. Registering a real save's own Pokemon must change nothing: the test asks that.
- **Not checked, no save shows it**: how X / Y mark a species caught with one from an older game (they may keep a flag of its own for it, at
  the Pokedex +0x64C), and the place and date a traded egg gets. We mark it caught, and leave the egg as it was.
- **Medicine and Berries start 8 bytes later in Omega Ruby / Alpha Sapphire** (two more machines), and X's Berries run past the 64 the live
  bag reads (67 kinds).
- **Which file**: `N3dsSaves.current`: the player's `.sav` copy while an edit of it waits for the next boot, else `main`. Writing `main`
  under a waiting copy would lose the edit at the boot. `SaveFileEdits.saveOf` is the one to call for any game, never
  `SavesLocation.saveFor`.
- **Staging files land in the save archive's folder**, where every file is the game's: `N3dsSaves.prepare` deletes a crash's leftovers.
- The states key is the title id, never the cart's CRC (a 3 GB read).

**On the computers** it's a C twin: `3ds/core/pd_ctr_save.c` (the save), `pd_library_saves_ctr.c` (its side of the pages' `lib_dsed_*` calls),
`linux/n3ds/save_cart.cpp` (the names, stats and moves out of the cart), all behind `PD_N3DS_SAVES`, which Linux, Windows and the Mac set and
the Switch doesn't. A change to one side goes in the other.
The game menu's IMPORT SAVE takes only a save that reads as that 3DS game's (every one is called `main`), and RESTORE BACKUP looks in the 3DS
folders under `pokedaisy-backups/3DS` (`backups_of` in `linux/library.c`, the save tools' backups too). The console's two all-zero ids are "0" there (`linux/n3ds_backups.h`):
spelled out, a backup's path passed Windows' 260 characters in a Downloads folder and no 3DS game that had saved opened again (1.7.2.4). A backup's
path must stay shorter than its save's own; `pd_n3ds_backups_tidy` moves the older ones in. `pd_win_compat.h` is forced on Windows' C files
alone, it isn't C++; and a cart is up to 4 GB, so a place in it is never a `long` (32 bits on Windows).

- **Compare the two after any change**: `N3DS_SAVE_DUMP=<folder>` on `N3dsSaveDumpTest` writes what Android reads and what a long run of
  edits and trades leaves, `linux/n3ds/test_saves.cpp` does it over. `<folder>/sets` is the same for sets as text and CHECK
  (`3ds/test/set_text_test.c`, built with `PD_N3DS_SAVES` and the two cart files). The folder holds copies of real saves: never in the repo.
- **The save** is `<saves>/Azahar/sdmc/.../<title>/data/00000001/main` (`n3ds_save_main`), its backups where main.c's boot backup puts them.
- **RESUME would undo an edit**: its state holds the old save and the core writes it back. The stamp beside the state covers the game's own
  `main` (`stampTitle` in main.c), so a changed one starts from the save. A stamp from before that counts only if `main` isn't newer.
- The names are read in the language the save plays in, so a list of names can't be compared across two saves.

## The Vault

On in the Android app since 1.7.3 (the user, 2026-12-24; `-Ppokedaisy.vault=false` builds without it). Off elsewhere (iPhone: `POKEDAISY_FEATURE_VAULT=YES`
or a `features/vault` file; desktop: `PD_VAULT=1` or `<data>/features/vault`). Turning it on there is the user's call. Its manual page is
`docs/manual/vault.md`; the iPhone and desktop sections wait in `docs/manual-drafts/vault.md`.

**One file on every host.** `VaultBook` (Kotlin) and `3ds/core/pd_vault.c` read and write the same `pokedaisy.vault`, byte for byte:
`3ds/test/vault/sample.vault` and `sample2.vault` are written by one and checked by both (`VaultTest.theDesktopsFileIsOurs`,
`make -C 3ds test-vault`). A change to the format goes in both, with a new version number, or a computer calls a phone's Vault damaged.
The file says the oldest version that can hold what's in it: 1 for GBA and DS Pokemon alone, 2 once a Game Boy or 3DS one is in a box or
in TAKEN OUT.

**A Game Boy Pokemon has no personality.** The card's number is `gbMonKey`, whose species byte changes as it evolves, so sameness is
trainer ID + DVs + one line of evolution (`GbBoxMon.isSameAs`, `pd_gbs_same_line`), never that number. Its cart's header has no game code:
the save's home is written with `GbCart.code` (`pd_gbs_cart.code`), the same on both sides. Its boxes are lists of 20 without gaps: one
landing goes to the end and the ones behind one that left move up, so moving several counts places again (`VaultDesk.each`, `deposit` in
`pd_library_vault.c`).

**What moves where**: Game Boy games among themselves (the Time Capsule's rules between the generations), X / Y / Omega Ruby / Alpha Sapphire
among themselves. DS to 3DS is left out on purpose: the games only did it through an online service, and no save here shows the result.
Sun to Ultra Moon aren't taken, as those saves are never written (`VaultSide.takes`).

**Two copies may be left, never none.** The Vault and the saves of one SAVE go through the trade journal (`SaveTradeJournal`,
`linux/save_journal.c`), the Vault first, and the next open finishes or undoes what a crash cut short. What the journal depends on:
- Every file is flushed (fsync, and its folder after the rename) before the journal goes. Without it a power cut could keep the journal's
  removal and lose a rename.
- **A save that has moved on isn't put back.** If a save was played after the crash, undoing the change would delete progress, and finishing
  it would too. Then the Vault keeps its side, so the Pokemon may be there twice; the other way round it could be nowhere.
- A folder that's gone (an SD card out) holds up only its own games, never every game's start.

**PUT BACK looks in the saves first**, by what stays the same through play (`Vault`'s identity of a Pokemon, not its bytes: it levels up).
A save that can't be read is named, never taken as "not there".

**A ROM hack's Pokemon goes home only to a build that reads it as the same species** (`Vault.renumbered`: its National Pokedex number
there, or its name when it has none). A version that renumbered its species would turn it into another one.

**The desktop's Vault** (`pd_library_vault.c`, moves in `pd_vault_moves.c`, folder in `linux/vault_files.c`) opens retail carts' saves only, like
its save editor: a hack's or a 3DS game's Pokemon is shown and stays. It has no box names, FIND, SORT, LIVING DEX, export or folder move. The 3DS and Vita
builds compile the page but give no `vault_read` / `vault_write`, so it has no card there.

**Checking a write against the games**: `make -C 3ds test-vault VAULT_SAVES="IPGE=<sav>=<nds> ..."` moves every Pokemon out and home in memory and
wants the same bytes back; `test-vault-page` drives the page by its keys. Then boot the written save in `mgba_dump` / `nds_dump`, save in the
game, and compare the PC records (done 2026-12-24 for Emerald and SoulSilver from the desktop: none differed).
