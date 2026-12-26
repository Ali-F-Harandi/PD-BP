# How a ROM is recognised: BEST EFFORT, retail dumps, randomized, engine proofs, unsupported

**NOT SUPPORTED / ASK FOR SUPPORT**: the library tags ROMs whose cached verdict is unsupported (`RomFolder.unsupported`;
imported ROMs are checked into the same cache by `checkImported`, linked ones by the scan); the companion's NOT SUPPORTED
page and the library INFO of such a ROM open `RomSupportRequest.url` - the website's game request form (`/feedback/`)
prefilled through its #hash with the file name, game code, size and SHA-1, like the website's ROM check.

**BEST EFFORT** (`BestEffort.kt`): an unsupported ROM of a Gen 3 base game (header code BPR/BPG/BPE/AXV/AXP) is read
through every `BestEffort.candidates` config of that family, **automatically** (the sampler every 5 samples while
unsettled; there is no TRY button). What a config would *show* is checked against the ROM, not just its RAM - a Galar hack
once read as Emerald with a real party and wrong names, sprites and map. `RomNames` scans the ROM once for every
candidate's names (loose: case, spaces, `-.'`, é/♀/♂ ignored - the shared tables use modern spellings) and
`RomNameTables` locates each config's species / move / item / map-section tables in it by votes on its names' offsets
(inline arrays, or pointer tables via a second pass), so names are checked **at their ids** wherever a rebuild moved
them. A `Fit` is SURE when its party reads, its species table agrees (0.95) with no extra species past its last, it covers
0.7 of the ROM's species names, its map names hold (or come from `RomRegionMap`), and what it shows (party, moves, bag,
current map) is confirmed - and no other game is as sure (`Verdict.sure`: fewer ROM `Part`s off, or 0.15 more of its own
names in the ROM, else it's the player's call). Parts (`DEX`, `GUIDE`, `ITEM_TEXT`, `MON_ICONS`, `ITEM_ICONS`) that don't
hold are switched off - no sprites rather than wrong ones. Before a party, a ROM whose names + map table point at one game
gets it as a guess (`Verdict.guess`), dropped after ~10 min without a party. Otherwise the companion shows **WHICH GAME
IS THIS?** (`GamePicker.kt`) in place of NOT SUPPORTED: ranked, LIKELY tags, NONE OF THESE (`BestEffortStore.decline`) /
ASK FOR SUPPORT; also reachable from the match notice's WRONG GAME?, SETTINGS > GAME > PLAYS AS and the library INFO's
PICK A GAME. A pick (`Source.PICKED`) is confirmed once a party reads, else a WRONG GAME? notice (PICK AGAIN / KEEP).
`best-effort.tsv` rows carry source + verified; 4-column rows from before are re-checked as guesses. `BestEffortTest`
pins it over 26 real ROMs + saves: each SURE of its own config, and with its own game's configs removed nothing is sure
except three engine siblings (Orange Islands / Odyssey -> FireRed rev 0, Unbound -> Amethyst), every name confirmed.
Library: `CompanionSupport.verdict` (SUPPORTED / MATCHED / PARTIAL / TRYABLE / UNSUPPORTED) cached by `RomFolder` as
1/M/P/T/U; linked-folder TRYABLE ROMs are listed with NOT SUPPORTED, PARTIAL ones tagged PARTIALLY SUPPORTED.

**Sharing a BEST EFFORT match** (opt-in, `BestEffortShare.kt`): the fresh-match notice asks (`BestEffortShareNotice`,
listing `BestEffortReport.shareFields` value by value); only SHARE sends - one Firestore REST create into project `pokedaisy`,
collection `bestEffortReports`, no SDK / API key / ids: sha1, size, gameCode, revision, matchedAs, full, off,
appVersion (`BestEffortReport`), values regex-checked before sending (`BestEffortShareTest`). Offline: queued in
`filesDir/best-effort-share-queue.jsonl`, sent on the next activity start; a 4xx drops it. `website/firestore.rules`
accepts exactly that shape and nothing can read it back - change the three together. Firestore must be enabled in the
Firebase console and the rules deployed (`cd website && firebase deploy --only firestore:rules`) for sends to land.

**Collection dumps of retail** (`RetailDumps`, `RetailDumpsGen.kt` from `scripts/gen_retail_dumps.py`): English
FireRed rev 0 / 1 and Emerald with the end's padding trimmed and / or a flash-cart patch (flash code + its chip descriptors,
Emerald's siirtc, the save warnings reworded, AgbMain's WAITCNT value) and things of a repack's own in retail's empty space
(64 KB+ runs of 0xFF) read as retail - library, `detect()` and the website's `retailDumpOf` alike: bytes [0, data end) with
those ranges (and the GPIO bytes) zeroed hash to the table's SHA-1. Anything else changed stays a hack.
The pokefirered map in `$DECOMPS` isn't byte-identical to retail (code 0x93C off), so FireRed's ranges are found by bytes.

**Repacked originals aren't hacks (2026-12-20)**: the library's kind (`GameTitles.categoryOf`) asks `RetailCopies` before calling an unknown SHA-1 a
HACK: the CRC32 of the start of gTrainers and of the wild encounters (Red Rescue Team: two parts of its data) is the original's in every collection copy
(save patch, intro, moved music) and in no hack. `RetailCopiesGen.kt` from `scripts/gen_retail_copies.py <gba folder>` (`--list` says what each ROM is
taken for; rerun it after a new original). An unknown Game Boy cart is a hack only with a main game's header title. It decides the cover and HACKS alone,
never how a game is read. The immersive views' placeholder is `LibraryShowcase.kind`; `shape` is the console.

**Randomized retail (2026-10-31)**: English FireRed rev 0 / 1 and Emerald run through Universal Pokemon Randomizer ZX 4.6.1
(any settings / seed) read as retail (`RandomizedRetail.kt`, `RandomizedRetailGen.kt` from `scripts/gen_randomized_retail.py`
with `UPR_SRC` = a UPR checkout, facts only - it's GPLv3): bytes [0, end) with the species names upper-cased (`fold`) and
every site UPR may write zeroed (`mask`: its offsets file, IPS records and map / table scans redone on retail, strided, on top
of `RetailDumps`' ranges) hash to `sha1`; `--check <folder>` proves a batch of outputs inside it. Retail's config,
`ramVerified`, retail's shiny check; `randomizedRetail` (ActiveTables, a `HackText`, `runningRandomized` / `gameRandomized`)
carries types, growth rates, gBattleMoves (+ `MoveStats`, effect names `vanillaMoveEffectNames`), the type chart and the
GUIDE's item / trade / gift species read from the ROM. Retail-data probes skip on it (BULBASAUR's evolution and TMs, the
guide's probe trainer name: UPR renames BROCK). Hand-written guide lines naming what a randomizer moves are
`Randomized.HIDE` (gifts, legendaries, stones), TIPS has a `Randomized.ONLY` line; `gameGuide(id)` filters. EXPAND / field
reads go by retail's CRC (`WideScreen.tablesCrc`; mgba_dump `wideon MARGIN CRC`). Library: "Pokémon FireRed (Randomized)";
website: `compat.json`'s `randomizedRetail`. docs/DEVELOPMENT.md's "Randomized ROMs" (and how to redo it for a new UPR).

**Retail engine (2026-11-07)**: an unrecognised BPRE (rev 0 / 1) / BPEE hack edited in place is proven by its code, not its hash
(`RetailEngine.kt`, `RetailEngineGen.kt` from `scripts/gen_retail_engine.py`: per RAM global up to 16 retail `ldr pc` sites, CRC32 of
the code around each, pool word must still hold the address; CRCs and offsets only). Proven: retail's cursors (`knownCursorAddrs`) and
gPartyMenu (`retailEnginePartyMenu`) while BEST EFFORT reads it as retail FireRed / Emerald, and EXPAND / field reads by a row rebuilt
from retail's with its repointed ROM tables followed (`WideScreen.tablesCrc` -> `pkWideAddDerived`; the far-off people's tables may
drop to 0). Rerun the generator after touching retail's rows in pk_wide_games.h; `--row HACK` + mgba_dump's `widerow` checks one
headless. `RetailEngineTest` rebuilds every in-place hack's hand-made row and refuses the rebuilds. docs/DEVELOPMENT.md's "Retail engine".

**Engine sites and self-read expansion hacks (2026-12-02)** (docs/DEVELOPMENT.md's "Engine sites" and "Expansion hacks read by
themselves"): `EngineSites.kt` finds a ROM's RAM globals from its own code (fingerprints of where the mapped games load each one:
`EngineSitesGen.kt` from `scripts/gen_engine_sites.py`, `--loo` to measure; **rerun it after mapping a game or build**, then
`3ds/tools/gen_engine_sites.py` for the desktop core's copy). BEST EFFORT
tries each candidate moved onto them (`NativeConfig.movedTo`, `Match.moved`, best-effort.tsv's 7th column): used unasked only for the
same game (`MOVED_IN_ROM_MIN` / `MOVED_COVERS_MIN`), and a config that reads the ROM as it is always wins. An expansion hack with no
kept match is read with no config at all (`ExpansionAuto.kt`, `GameKind.EXPANSION`: tables from the RHHEXP block and the Game Freak
header, names through `MappedExpansionText`, the save key / bag pockets / battle record settled from the running game; the bag and
money stay hidden until the key is known), tagged PARTIALLY SUPPORTED in the library. A kit, a blocked game and the player's pick
come first. gBagPockets has three shapes: 8-byte records, 1.18's 12-byte ones, and 1.18's first
builds' 8-byte ones whose u16 numbers the pocket over its capacity (Super Emerald before v1.8). `EngineSitesTest`, `MovedBuildTest`, `ExpansionAutoTest`, `ExpansionAutoSamplerTest` (Homestead with a byte changed so no hash knows it, checked
against its own screens), and `BestEffortTest` after any change there. The website's ROM check doesn't know them yet.

**Unsupported ROMs**: `CompanionSupport.isSupported(file)` (FireRed/Emerald game code, ≤16 MB,
retail LeafGreen rev 0/1 / Ruby / Sapphire rev 1/2 — `TelemetrySampler.OTHER_RETAIL_CODES`,
read as FireRed / Emerald — or a >16 MB hack whose SHA1 is in `TelemetrySampler.SUPPORTED_HACK_SHA1S`) mirrors the
Poller's live `detect()`. The library asks "add anyway?" before importing a ROM that fails
it; in game, `SnapshotView.unsupported` swaps every companion tab but SETTINGS for a
"not supported" notice. Adding a hack to `detect()` means adding its hash to that set too,
and its name to `GameTitles.BY_SHA1` (`GameTitlesTest` checks), its version in the `*_V<ver>_SHA1`
constant's name, and regenerating the website's `website/src/data/compat.json` (`SiteDataExportTest`
fails while it's stale: `UPDATE_SITE_DATA=1 ./gradlew :app:testDebugUnitTest --tests '*SiteDataExportTest'`).
