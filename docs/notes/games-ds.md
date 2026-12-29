# DS games, DS cores, DS LAYOUT, DS RESOLUTION, DS ports

**Nintendo DS (2026-10-19; on for players from 1.3.0, `TelemetrySampler.NDS_SUPPORT = true` like the Game Boy's switch,
the cart list `NDS_GAMES`, which the website's ROM check reads by header through compat.json's `ds`)**: Platinum (USA rev 1)
and HeartGold / SoulSilver (USA) on melonDS (`third_party/melonds` at 1.1; our changes are one patch, `third_party/patches/melonds-pokedaisy.patch`,
applied at configure time - edit the submodule, then `git -C third_party/melonds diff >` it; `ignore = dirty` hides it from
`git status`, `scripts/check_melonds_patch.py` in `make check` fails on anything else in there). App code in
`app/src/main/cpp/nds/` (core, field read, function caller, EXPAND from the game's own polygons, STEADY = a second melonDS
from the game's state with its ARM9 stopped, its ARM7 FIFO drained every frame), `Gen4*.kt` / `NdsArt.kt` (reads from the
SaveData in RAM; art, DEX pages from the player's cart, never bundled), the DS bottom screen on the bottom display
(`NdsBottomScreen.kt`; SWAP SCREENS trades the two: the stage to the second display, `NdsBottomHost` as the activity's content; on one screen - GitHub #244 - the touch screen takes the companion's place, `DsTouchPane`: the side
panel locked at half the screen sideways, `SidePanel.setDsScreen`, the dock under the game upright). Addresses from pret's pokeplatinum / pokeheartgold `.xMAP`s; headless with
`native-capture/nds_dump` (its README); docs/DEVELOPMENT.md's "Nintendo DS". DEX on both (`POKEDEX_PLATINUM` /
`_HEARTGOLD`, pages from the cart); GUIDE on both (`GuidePlatinum.kt`, `GuideHeartGold.kt` over `Gen4World`:
`scripts/gen_gen4_guide.py` writes the wild sets, boss teams and HERE's items from the decomps; gym leaders go by badge -
HG / SS clears the leaders' trainer flags for rematches; `readGen4Progress` adds the badges and the DS clock's hour).
HG / SS's hidden items go by the entry's own index in `sHiddenItemParam` (its last number), not its place in the table: until 2026-12-26 the
GUIDE read them by place, so most had another one's item and flag.

**Diamond / Pearl's MAP, DEX, GUIDE and CATCH (USA rev 5, 2026-12-24)**: Platinum's code with `diamondPearl` (and `pearlVersion`, for the
wild sets). `scripts/gen_dp_world.py` writes everything from pret/pokediamond; its script reader has the 16 commands whose arguments
aren't Platinum's (`DP_COMMANDS`), so check that list first when a gift is missing. pokediamond names the player's house the rival's
and the other way round. One rom-art folder serves every DS game: the Town Map's drawing is Platinum's to the pixel, so they share it, but the player's
heads (`sinnohHead`) and the DEX pictures have names of their own, and Pearl has its own built marker (its DEX pages aren't Diamond's). HMs:
SURF goes with the Relic Badge, DEFOG with the Fen Badge, HM04 is on the Lost Tower's top floor, HM05 in the Great Marsh.
`linux/dsperate/gen_data.py` reads `sinnohTownMap` and `NdsArt.townMap` by name.

**DSperate, the second DS core (DS CORE, SCREEN group on both screens, `Prefs.dsCore` AUTO / MELONDS / DSPERATE, NEW tag;
2026-11-10)**: `third_party/dsperate` (the Linux port's submodule) is built into the APK too, for weak devices (AUTO = DSperate
where `DevicePerformance.looksWeak` or a 32-bit process: `companion/DsCoreSettings.kt`). `nds/pk_nds_core.cpp` hands pk_nds.h's
calls to `pk_nds.cpp` (`pk_ndsm_*`) or `pk_nds_dsp.cpp` (`pk_ndsd_*`); a new pk_nds call goes in `pk_nds_cores.h`'s list and
both cores. `nds/dsperate.cmake` makes the NDK fixes in the build directory, never in the submodule (the Linux port builds it
unmodified; a moved line fails the configure). On DSperate DS RESOLUTION is off and greyed out; EXPAND is `pk_nds_dsp_wide.cpp`, `pk_nds_wide.cpp`'s
twin over DSperate's 3D engine (hooks put into the build copies by `dsperate_fix` / `dsperate_fix_header`): change the two together; DS 60 FPS is
`pk_nds_dsp_smooth.cpp`, over melonDS's own scene code (`pk_nds_smooth_scene.h`: a change there is both cores'); pk_nds_call's jobs (PC / FLY / the
bag / TRADE EVOS) run there, not on BananaDS. What a core runs is `DsCore`'s (`runsGameCalls`, `movesClock`...): never gate on `PokeDaisyActivity.dsperate`, which
is true on BananaDS too. The code helpers (EXP SHARE, LEVEL CAP, ALWAYS CATCH, LOW HP BEEP,
FIELD POISON, EASY FISHING, NO HMS NEEDED, INSTANT TEXT, REUSABLE TMS) run on every core: `pk_nds_helpers_tick` +
`pk_nds_call_hm_free` after each frame, writes through a write16 that tells that core's recompiler (DSperate's `ds::mem::store_code`,
melonDS / BananaDS's `JIT.CheckAndInvalidate`); a new code helper goes there, never in one core's glue alone. Gen 4's task queue fix (`pk_nds_task_queue_tick`, always on) is one too. **It writes only once the game has unpacked that code** (`pk_nds_code_settle.h`: a hook
put in mid-unpack gets copied into other functions; White died on a white screen, 2026-12-17). States never cross cores (`pk_nds_state_matches_save` 2; the other core's
resume is parked, `SaveStates.parkedResume`). Headless: `native-capture/dsp_dump` (nds_dump's commands, arm64 Linux only), which
can't show 32-bit ARM's alignment faults: a byte buffer cast to `u16*` / `u32*` in DSperate's NEON code faulted on a Galaxy Tab A
(fixed in the build copy, docs/DEVELOPMENT.md); try a new DSperate on a 32-bit device. HeartGold there: DSperate 60 fps, melonDS 16.

**BananaDS, the third DS core (DS CORE's BANANADS, NEW tag `DS_CORE_BANANADS`)**: BananaOS's DS emulator (`third_party/bananads`, the
SuperDrastic repository's `bananads/`, GPL-3.0) on its own melonDS (`third_party/melonds-bananads`, the commit BananaDS pins), built by
`app/src/main/cpp/bananads/CMakeLists.txt` (an ExternalProject of the app's CMake) into `libpkbananads.so`: BananaDS's melonDS patches,
then `melonds-expand.patch` (EXPAND's hooks remade for that melonDS, `SPU::MixShift`), on a copy in the build folder; the Banana 2D
engine over melonDS's software 3D (`BananaRenderer`, BananaDS's render.renderer software). **Not its Gengis Engine**: Gengis carries C ports
of DraStic's reverse-engineered 3D routines (its README's Provenance), so it isn't built, and BananaDS's hires (DS RESOLUTION) goes with it. Its own library because the two melonDS
trees can't share one; only `pk_ndsb_*` are exported (`exports.map`, `-Bsymbolic`), and it's built with native ELF TLS (melonDS
reads a thread-local constantly), so libpokedaisy `dlopen`s it (`nds/pk_nds_bnd_load.cpp`): Android 10+ and AArch64 only,
DS CORE offers BANANADS only there (`DsCore.bananaRuns`, set at app start; a saved BANANADS runs melonDS elsewhere). `bananads/pk_nds_bnd.cpp` is pk_nds.cpp's melonDS glue at DSperate's feature level plus
DS CPU BOOST and EXPAND (`pk_nds_wide.cpp` built a second time, `PK_NDS_BANANADS`); no DS RESOLUTION, PC / FLY / TRADE EVOS calls or STEADY;
the code helpers and `pk_ndsb_code_write` as on the other cores (untried on a device). Its hires paths stay in the glue, never taken (scale 1). Its settings were measured on the Thor
(uncapped FF on Black's Route 2): the 2D on its own thread at every scale, lazy frame ends, the adaptive scheduler slice
(`slice_idle` 512, only for carts the field read knows: Golden Sun: Dark Dawn broke with it on BananaOS), at most 240 frames a
second read back in uncapped FF and the sound mixed a quarter as often between them.

**3D commands past a full FIFO (melonDS and BananaDS)**: the JIT stops the CPU for a full geometry FIFO only at the end of its block, so
a game's drawing loop can write more than `CmdStallQueue`'s 64 entries first. melonDS dropped the rest: half a command stayed in
`ExecParams`, every matrix after it was a word off, and nothing 3D was drawn again, states included (Boundless Black 2 after an
evolution, above all on BANANADS with FF: a top screen of one colour). Both patches keep them in `CmdStallMore` (`GPU3D.h`), saved in a
state section of its own (`PKGX`) only when there are some, and swap-buffers clears `ExecParamCount`, which mends a state made with
the damage. A melonDS update must keep all three. DSperate has no FIFO to fill.

**DS hacks on a retail header get a helper only where their code proves it (2026-12-02)**: `DsRetailCode.kt` compares the player's
file with the retail cart's code at every address a helper's native table names (`DsRetailCodeGen.kt` from
`scripts/gen_ds_retail_code.py`, which parses `pk_nds_call.cpp` / `pk_nds_field.cpp`: **rerun it after changing a native table**, with
the retail carts at hand; `--hack FILE` says what a hack proves). `DsWildRates.cartFeatures` / `expShareUnproven` gate EXP SHARE, NO
HMS NEEDED, TRADE EVOS and the bag on it: Renegade Platinum, Sacred Gold / Storm Silver and the Redux pair prove all (a Gen 5 hack's
bag stays off anyway: its USE goes by the app's list of retail item effects), Heartfelt Gold the party move checks and the PC / FLY calls.
A cart whose address was only worked out (German Platinum's EXP routine) goes in `DsExpRoutine.UNSEEN_CARTS`: the row is offered only where
the player's own file has the routine there. A plain cart in the `EXP_GAMES` tables gets no such check. Diamond / Pearl's routine is Platinum's
but for two constants, so its masked checksum differs.
Windows are one routine each, by RAM address (the Redux battle overlay loads lower and keeps its code in place). `DsRetailCodeTest`; docs/DEVELOPMENT.md's "DS hacks proven by their code".

**Diamond / Pearl in the computers' companion** (2026-12-27; `linux/dsperate/companion.cpp`'s `Sinnoh`, `ds-diamond-test`): Platinum's reader
with their own offsets, all 20 carts told apart by SHA-1, since one game code can have two builds. Names come off the cart (`cart_names.h`: `ds_name_lines` reads the
app's `NAMES_DIAMOND*` banks, `ds_use_names` puts them under `ds_species` / `ds_move` / `ds_item` / `ds_place`, English where the cart has no line); the other
DS games still show English, whatever their cart. The guide files its places by their English names: `ds_place_english`, never `ds_place`. The kana and
Hangul are `linux/names_font_gen.c` (`linux/gen_names_font.py`, needs Pillow, not in `gen-check`), looked in after the menus' own letters; the DS cores and
the host each set it (`pd_font_names_set`), because the host draws the status bar and the HUD itself: a letter that is `?` in only one of them is that. The battle strip and the BATTLE tab's taps are Platinum's but for two offsets (`battle_taps.cpp`'s `diamond_pearl()`: the panel's text object at BattleInput +0x4CC, the bag's cursor at FieldSystem +0x94), and the strip's words are English. A party status no Pokémon can have is a half-decrypted record (`sane()`, the app's `dsStatusValid`): the HUD showed FRZ now and then on a healthy party; a read refused for it leaves the last good one up, in Platinum too. `GUIDE` is `gen_guide.py`'s `dp*` tables, one set for both versions but the wild Pokémon (`diamond*` / `pearl*`), from `GuideDiamond.kt`: a boss helper with a new name there has to be known to `boss_data`. The Town Map (grid, marks, places) is Platinum's, asserted in `gen_data.py`; only the heads differ, and their front pictures are scrambled
from the last word back. `FLY` offers the towns the game's own check answers for, as Platinum's. A frame can end halfway through a party record, which reads as no party: `read_party()` looks again a frame later. What Android leaves off (Repel, INSTANT TEXT, REUSABLE TMS) is off here too. To compare with the
app: `DiamondCaptureTest` writes its answers for a folder of captures (`DIAMOND_RAM`), and the test takes that folder as its third argument.
**A live box move has two traps**, both in `ds_box_move`; the details are in `saves.md`.

**AREA MAP** (`DsAreaMap.kt`, 2026-12-24; docs/DEVELOPMENT.md's "AREA maps" has the files): a plan from the cart's movement grids in our own
colours, not the game's picture. The grid doesn't say whether a blocked tile is a tree, a house or a cliff. Gen 5's rail maps (the
"NG" land files) have no grid and get no map; the Underground is left out by size. Gen 5's hidden items are in code, so they aren't marked. Most Gen 4 rooms leave the rest of their block walkable: `inside` drops plain floor that runs to the
edge with no door by it, or every room counts as larger than a screen. HeartGold / SoulSilver's region map is its own view
(`PokegearMapView`): a new map button goes there as well as in `MapButtons`. `playerHeadAsset` (MapScreen.kt) picks the head for every map, the HUD's too.
On the computers and the Switch (2026-12-27): `3ds/core/pd_area_ds.c` is the same reader and drawing, `linux/dsperate/area_cart.cpp` holds
the cart's open file and lends it to the shared MAP page (`pd_ui.areaLent`), whose region map is the DS companion's own (`map_view.cpp`). A
change to `DsAreaMap.kt` or `DsAreaPaint.kt` goes there too: `DsAreaMapTest` with `DS_AREA_OUT=<folder>`, then `make -C 3ds test-area-ds
DS_AREAS=<folder>` compares every cart's maps, pictures and items. The player's tile is `DsCompanion.tileX` / `tileY`, by the live object where
there is one. `ds-areas-test` (linux/libretro-ds) goes through the pages on the RAM captures. HeartGold / SoulSilver's region map
names no place by the maps' own number, so only the player's place opens from there.

**NO HMS NEEDED on the other Gen 4 DS carts (2026-12-02)**: `scripts/gen_ds_hm_ports.py <nds dir>` finds the helper's two party move
checks in each Platinum / HeartGold / SoulSilver cart's ARM9 (the US routine with its calls left open, one place each), reads the
seven routines from their calls and writes `pk_nds_hm_ports_gen.h` for the builds that aren't at the US addresses; `DsHmFree.GEN4_BUILDS`
lists the carts (the script prints it: **rerun it with the carts at hand after touching `PLATINUM_HM` / `HEARTGOLD_HM`**). The native
side picks the table by the seven first words in memory (`hmFnsIn`), never Origin HeartGold (callSet 7; `cartFeatures` turns it away
too: it sits on the Japanese cart's header). Hooks in / out checked headless on 21 carts; the helper's answers on Japanese and
Spanish HeartGold with the player's HeartGold save. The bag and TRADE EVOS also run on the four builds whose code is the US cart's
(`DsBag.US_CODE_BUILDS`: Europe rev 10 HeartGold / SoulSilver / Platinum, US Platinum rev 0, and - the same code but for each
cart's own data pointers - the German, French and Italian HeartGold / SoulSilver and Spanish SoulSilver; `usCodeFamily` natively).

**French DS carts (2026-11-06)**: Platinum rev 0, HeartGold / SoulSilver, Black, White (`CPUF`, `IPKF`, `IPGF`, `IRBF`, `IRAF`): the US builds at other addresses, each run headless beside its US
cart with one script; everything but the addresses is shared. Another language: `scripts/port_nds_fns.py` (functions matched by structure and call anchors, wrong = 0 on
every known pair: `--check scripts/port_nds_fns_known.txt`, `scripts/test_port_nds_fns.py`; an UNRESOLVED hint is a lead to check live,
never an answer), docs/DEVELOPMENT.md's "French carts". Dry run (2026-11-07): B/W, B2W2 ES / DE / IT / JP / KR 13 of 14 (the BGM depth
isn't loaded from a pool), HG / SS ES / IT / KR / Europe rev 10 all 23, Japanese 20 of 23.

**DS language ports (2026-11-07)**: every cart after the French ones is a row of `gamedata/nds/ports.toml` (Spanish / Italian HG / SS,
Europe rev 10 of both, Japanese / Korean HG / SS, German / Spanish / Italian / Japanese / Korean B/W, B2/W2 in FR / DE / ES / IT / KR and
JP rev 1, Spanish / Italian Platinum, Diamond / Pearl in every language (Europe's English ones: header rev 13; Japanese Pearl's rev 1 / 6 aren't rev 0 / 5's build): bases `heartgold` / `platinum` / `black` / `black2` / `diamond`, callSet 100 / 300 / 200 / 200 / 400 + n), not a hand-written table: `scripts/gen_nds_ports.py`
(`make gamedata`, `make check`) writes `pk_nds_ports_gen.h` (the native field / touch / call tables built from the US ones) and
`NdsPortsGen.kt` (`DsPorts`: configs, detection, titles, DS LAYOUT). A new cart: its row, then headless beside its US cart (docs/DEVELOPMENT.md's "Language ports"). Korean HG / SS saves have their own
footer magic (0x20070903); JP / KR text banks are numbered their own way (`NdsArt`'s `*_JA` / `*_KO`).
A dump with an encrypted secure area (0x4000 to 0x47FF; another SHA-1 than No-Intro's decrypted one) doesn't boot on our cores: the
row's SHA-1 is the decrypted dump's. The desktop companion (Linux, Windows, Mac, Switch) takes a cart by SHA-1, and one cart has several (a DSi
cart's DSi area whole or blank; most of ours are No-Intro's `[b]` ones): an unlisted digest is looked up by what the cart holds from 0x8000 to its
header's end (`ds_open_cart(digest, rom)`, `gamedata/nds/contents.toml` from `scripts/gen_nds_contents.py`; a new desktop port needs its row, and
`gen_data.py` says so). No hack has a listed cart's content (`ds-dumps`). **Which languages it reads**: every
port the app has (`gen_data.py` takes all of `NdsPortsGen.kt` and the French / German configs; until 1.7.3 beta 4 only the German ones, while the website
said "supported" for Spanish White), but German Platinum, whose cart isn't here. A new one: `gen_data.py`, `gen_nds_contents.py`, `gen_data.py` again,
`support/platforms.toml`'s `carts`, then `ds-ports-test <ROMs> <captures>` (the US save loaded in it with nds_dump, two frames in a row: the party is
decrypted on every other one). Japanese and Korean carts number their text banks their own way. Three helpers keep a table of their own per cart, easy to miss on a new port: EXP SHARE
(`EXP_GEN4_CARTS`), CATCH (`gen_ds_catch_code.py`) and the task queue's black screen fix (`TASK_QUEUE_GAMES`).

**DS RESOLUTION** (SCREEN group on both screens, `Prefs.dsResolution`, ORIGINAL default / 2x-8x, NEW tag; GitHub discussion #241):
melonDS's OpenGL renderer ported to OpenGL ES in our patch (`MELONDS_GLES`; ES 3.2 or 3.0 + draw_buffers_indexed) on an EGL
context of the emu thread (`nds/pk_nds_gl.cpp`), frames to EmulatorView through a SurfaceTexture (`gpuFrames`), our compositor
(melonDS's maths + EXPAND's margins by a CPU plan, `PkNdsWidePlan`), 1x copies of both screens read back a frame late. EXPAND
there is one polygon list of the whole view drawn in one pass (`submitGpu`, no slices): no seams, far cheaper. ORIGINAL keeps
the software renderer, pixel for pixel. Check GPU changes headless with nds_dump's `NDS_DUMP_GL` build (ANGLE; `gpu N`,
`gpushot`) and compare `ffmode 0` / `ffmode 3` runs; shaders compile as GLSL ES 3.00 in WebGL2 too. docs/DEVELOPMENT.md's
"DS RESOLUTION".

**Origin HeartGold (2026-11-02, the user's request)**: v4.0.3 + English patch 1.0.0-rc8, an hg-engine rebuild over the
*Japanese* HeartGold (header IPKJ rev 0, so `OriginHeartGold.matches` checks a code word first; app, native and website alike).
It runs as `GameKind.HEARTGOLD` with `originHeartGold` set (`GEN4_ORIGIN_HEARTGOLD`, `pk_nds_field.cpp` / `pk_nds_call.cpp`'s
`ORIGIN_HEARTGOLD`, callSet 7) and its own tables read from the cart (`NdsArt.readOrigin`: 1440 species / forms, 920 moves,
Fairy = 9, its type chart, icons, its DEX's pages): never bundled. Its battle engine is its own: the BATTLE tab reads its
battle objects (`Gen4ManagedBattle`); BATTLE BUTTONS press its commands and moves (HeartGold's places; the waiting panel's handler at
manager +0x234 -> +0x57C, never its id), the touch screen floats in for the rest (`battleManagerPtr`).
Its party records (the save's too) keep their pre-battle HP until the battle ends: HP, status and level during one come from
those objects (`withManagedBattle`). HP comes from the second set (manager +0x150, the one the game's party screen shows),
status and level from the first.
Each trainer has a group of battle objects of its own (player +0x60, foe +0x7C, computer partner +0x98, second foe trainer +0xB4) and the
Pokémon out leads its group, so a double's second Pokémon is the partner's or second trainer's first when that group has any.
No GUIDE. Fixtures `origin_heartgold(_battle, _trainer)`; docs/DEVELOPMENT.md's "Origin HeartGold".
Its battle's touch words, each of which has misled a read: the input handler (controller +0x10) stays set for ~18 frames after a
pick while a panel that asks nothing runs (`quietPanelFns`), but the party after a faint runs under a *different* handler with that
same quiet panel still set, so check both. The panel object's +0x508 is the last message's first argument, not a question: a double
leaves it set for good. The touch menu's work (static 0x02255B94) is the one to ask: +0x3D0 which panel it shows (4 a YES / NO),
+0x1B1 set once it takes a tap (the game's own hit test 0x0221400C checks it first). A panel is reported up to 40 frames before
that and drops taps meanwhile, so `NdsBattleTaps.takesTaps` waits for it.

**Heartfelt Gold v1.0.15 (2026-11-16)**: hg-engine over the *US* HeartGold (`HeartfeltGold.matches`: ARM9 / overlay table sizes),
the US RAM and battle system, so the native side (EXPAND, FLY, PC, WILD, battle buttons) runs it as HeartGold unchanged. Its species ids are
the Dex numbers to ARCEUS, then Dex + 50 (`HeartfeltGold.speciesOf` / `nationalOf`, `Gen4DexTables.speciesOf` / `dexOf`): anything keyed by
Dex number goes through them. Its Pokédex's seen bits sit at +0x400 (`dexSeenOff`), its icons' palettes in `/a/0/2/8` member 9. docs/DEVELOPMENT.md.

**HG Reloaded v0.9.6.4 (2026-12-17)**: its sibling (`hgReloaded`, `GEN4_HG_RELOADED`), with **the same ARM9 size**: ask `HgReloaded.matches` (the
"HGRL" mark) before anything that knows Heartfelt by size. Its forms are species ids of their own (1076+, `formSpecies`). Retail code can be
there and never run (its text printer), or be changed the way a helper would change it (its TMs): try a helper in the game before turning it on.

**Renegade Platinum v1.3.0 (2026-11-06)**: Drayano's hack, US Platinum rev 1 edited in place (header, RAM, save and ARM9 retail's,
but the shiny odds' word), so it runs as `GameKind.PLATINUM` everywhere the header decides (native side included).
`RenegadePlatinum.matches` (overlay 16's pointer to its moved type chart, cart 0x221060) sets `renegadePlatinum` (ActiveTables, by
the Poller): its types (Fairy = 9), moves, chart, TMs, icon palettes and wild rates are read from the cart (`NdsArt.readRenegade`,
never bundled), names from its text as every DS cart's, its art under `nds/renegade/`; no GUIDE (`Guide.kt`). Its Classic patch
differs only in `pl_personal.narc` and matches the same check. Fixtures `renegade_platinum(_battle)`; docs/DEVELOPMENT.md's
"Renegade Platinum". Following Platinum's Fairy Type build rides the same path (its chart packed in overlay 16,
`RenegadePlatinum.packedChart`) but keeps Platinum's GUIDE: `renegadePlatinum` alone doesn't mean Renegade's world (`platinumWorld`).

**Platinum Kaizo and Platinum Reforged (2026-12-22)**: a DS cart's code isn't always its header's. `dsCartCode` (Kotlin) and
`pk_nds_cart_code` (C) turn JAK7 (Kaizo, retail's code edited in place) into CPUE and Reforged's rebuild under a CPUE header into
CPUZ: a new place that reads 4 bytes at 0x0C gets both wrong. Kaizo's bag isn't proven (a patched map check), its EXP code is by
`DsRetailCode.SAME_CODE`. Reforged is Platinum's field with **Black 2's battle engine** (`Gen4Config.gen5Battle`): anything that asks
"Gen 4 battle?" by the cart's code must ask `gen5Battle` first. An unknown game code got an 8 KB save chip from melonDS and
BananaDS: both patches give `POKEMON ...` carts 512 KB. docs/DEVELOPMENT.md.

**Blaze Black 2 / Volt White 2 Redux v1.4.1 (2026-11-12)**: the same path on Black 2 / White 2 (`Black2Redux`, `black2Redux`,
`GEN5_*2_REDUX`, `NdsArt.readRedux`, art under `nds/redux/`, eight builds: + Classic / EVless / Classic EVless). Told apart by
battle overlay 167's load address in the overlay table (cart 0xA02E4); its chart opens that overlay (Fairy = Gen 5's 17, which
`gen5Type` maps to 9 for every Gen 5 read). Retail saves load in them. No GUIDE. docs/DEVELOPMENT.md's "Blaze Black 2 Redux".

**Boundless Black 2 v1.0 / v1.0.8 / v1.0.9 (2026-11-29 / 12-01 / 12-06)**: Black 2 edited in place under its own game code **IMWE** (`BoundlessBlack2`, `boundlessBlack2`,
`GEN5_BLACK2_BOUNDLESS`, `NdsArt.readBoundless`, art under `nds/boundless/`), on Black 2's reader and native table (`pk_nds_boundless_black2`:
the header's title, ARM9 offset and size). **Its code is on no per-cart list on purpose** (`DsBag`, `DsHmFree`, `ExpShare`...):
add it to one only after trying that feature headless (WILD ENCOUNTERS and FLY were, 2026-11-29; the `gen5Qol` builds' bag, TRADE EVOS, POKéMON CENTER, TMs and party / move order go by `DsWildRates.boundlessFeatures`, each tried on all four). Flags past 3,064 live in RAM banks of
its own (`Build.flagBanks`: Johto's arrivals). **Every build moves its added code under the same header**: a `BoundlessBlack2.Build`
each (told by its ARM9's CRC32, `buildOf`; offsets and RAM buffers its own, `gen5BoundlessConfig`); a new build gets its own row, never v1.0's offsets (and its header's ARM9 size and offset can change: v1.0.9's size 0x902A4, v1.1.0's offset 0x1D176000, `Build.arm9Size` / `arm9Offset`, the native check takes each). **A build with no row is looked up in the cart** (`BoundlessFinder`, from 1.7.2: every table found once and agreeing, else not supported; PC / FLY off unless the code they call is Black 2's, `Build.calls`); `scripts/boundless_kit.py` is the same search in Python, writing a kit for 1.7.1 (`--play` runs it headless): change the two together. 1,085 species ids (the added ones 710+, National
650 .. 1025 by its table: `speciesOf` / `nationalOf`), tables in the code it added (offsets in `BoundlessBlack2`); its regional forms evolve by evolution records of their own (`BoundlessBlack2.evolutions`; retail's forms have none, and method 43 there is a level at dusk), its DEX keeps the added
species' bits in a buffer of its own (`Gen5ExtraDex`, bit = species id), its Town Map is one 512-wide map (Unova + Johto, places and FLY's towns read
from the cart at start, marks on bits of their own: `markFlags`); its machines past TM95 are its own (`BoundlessBlack2.Machine`: owned as a bit each at `Build.ownedMachines`, never in the save's TM pocket, fitting by the cart's `/a/0/2/5` "TML1" rows; each build's count its own, the Definitive Edition over v1.0.9's table moved too); no GUIDE; a 1 MB save melonDS picks by itself (never force Black 2's size); the
patch needs the clean Black 2 dump (CRC32 D4427FD1), the `[b]` one builds a game that crashes at its first battle. Its own code fills the ITCM to 0x01FFFDA0,
under `pk_nds_call`'s hook: the core puts the cart's bytes back after every job (`pk_nds_call_keep_itcm`, `BoundlessBlack2.ITCM_KEEP_*`, 12 KB
from 0x01FFC000; left written over, its battle BAG / POKéMON hung; the Gen 5 bag job's arguments sit at 0x01FFEF00 there, `PK_NDS_ITEM5_ARGS_KEPT`), so a job writing past 0x01FFF000 needs that range widened first. docs/DEVELOPMENT.md's "Boundless Black 2".
**Its forms have species ids of their own** (2026-12-21): an Alolan Pokémon's `species` is its form's personal record (650 .. 709, 1086 on),
from the record's form bits (`Gen5Config.formSpecies`, in PARTY, BATTLE and BOXES), so its picture, types, stats and moves are the form's. Code that
compares species or goes to a DEX page asks `baseSpeciesOf` / `nationalOf` first.
**So do the other Gen 4 / 5 games' forms** (`DsForms`, 2026-12-21: retail and every hack numbered as retail): the id is worked out,
`form shl 11 or species` (over every species id of every game, `DsForms.speciesOf` is the way back with no cart read), **not the record's
number**: in Black / White the first form's record is 650, the egg icon's id. `NdsArt.readForms` reads them from the running cart at start
(`DsForms.data`), null for the hacks that number forms among their species (Boundless, HG Reloaded, Heartfelt Gold, Origin HeartGold: their own
`formSpecies`). A form with no personal record of its own (letters, cloaks, seasons, Arceus's types) shows as its species. A form gets a row in
the DEX file (its own moves, stats and types: `Gen4Dex.ofSpecies`) but no page, number or evolutions, so counts stay the species'. In Gen 5 a form's front picture
has its icon's number (not two later, as only the icon palettes of Black 2 are). Art
written before this lacks the forms' pictures: the stamp's " forms" rebuilds it once. The save editor still works out a form's stats
by its species.

**Boundless Black 2 on the computers and handhelds (2026-12-21, 1.7.2)**: `DsGame::Boundless` in the shared C DS code (`linux/dsperate/boundless.cpp`,
read from the cart once per load by `ds_companion_cart`, null for every other game). The builds are one table for both: `gamedata/nds/boundless.toml`
-> `BoundlessBuildsGen.kt` and `pk_nds_boundless_gen.h` (`scripts/gen_boundless.py`), so a new build is a row there, plus its SHA-1 in `BoundlessBlack2`.
On: HUD, HOME, PARTY, BAG, BATTLE (the hack's names, types, Fairy at portable type 18, chart, icons), NUZLOCKE, HUNT, WILD; since 1.7.3 DEX, MAP, the
machines past TM95 and, on the melonDS core, FLY. `dexSeen` / `dexCaught` go by species id (as every game's do), its lists by `ds_national_order`; the DEX
has no AREA (its wild tables were never read). The Town Map is 512 wide, so a canvas under 528 draws the half its cursor is in (`DsMapViewport::half`,
`left`) and a tap goes through `ds_map_cell_at`, never the bare viewport. Its places, zones and arrival bits come from the cart: ask `ds_map_points` /
`ds_map_mark_bit`, not `sequelMapPoints`. FLY was flown to New Bark Town in v1.0.9 and v1.1.0 in the melonDS core (someone has to know Fly: NO HMS NEEDED
isn't offered, the cart is IMWE). **Off on purpose**: BOXES (`ds_read_boxes` / `ds_box_move*` refuse it: they write the live save and were never tried on
it), GUIDE, EXP SHARE (its own code does that), PC and FLY on the DSperate core, which doesn't put the hack's ITCM code back after a job as the melonDS core
does. Forms read as the app's do (`DsBoundless.forms`, ids and all:
compare species with `ds_base_species`; the battle strip's own view keeps the plain species). Not there yet: a build with no row (the app's `BoundlessFinder`).
Test: `ds-boundless-test`; the captures are in the main checkout's `test-fixtures`, not the private one.

**DS LAYOUT (one screen held sideways, 2026-11-01; SETTINGS > SCREEN on both screens, `Prefs.dsLayout`, NEW tag)**: ONE SCREEN
(default) / SIDE BY SIDE / LARGE + SMALL / PICTURE IN PICTURE / STACKED, picked from drawn miniatures (`DsLayoutPicker`); the
stage places the screens (`GameStageLayout.dsArrange`, `DsLayouts.arrange`, edge to edge) over the game's own picture (`DsShots`:
PixelCopy about once a second - the overworld kept for menus, else the newest blurred; the user's rule: never black bars, nor a
plain colour). ONE SCREEN / PIP float the touch screen in over the dimmed game (`DsTouchWindow`, the user's modal idea) when the game
wants it: `PK_NDS_FIELD_TOUCH` from `pk_nds_field.cpp`'s touch rules (HG/SS: the X menu's task, menu screens, a battle's
bag / party / prompts; Platinum, 2026-11-01: its battle's are HG's, its X menu / party / options are top-screen pages,
`topOnly` -> `PK_NDS_FIELD_TOP_ONLY`, the game alone; Black / White: `GEN5_TOUCH`, the X menu's GMEVENT function up the
event's parents, touch-only apps by overlay, the battle's btlv_scd / btlv_input bytes - docs/ROM_FEATURES.md notes 26 / 27; Black 2 /
White 2 the same, their own offsets and overlays, 2026-11-02), or by hand (the HUD's TOUCH, the TOUCH SCREEN hotkey: L2; DS LAYOUT's, R2, steps the layouts - the user's pick: the triggers are
theirs only in a DS game on one screen, SPEED CYCLE / FF HOLD's elsewhere, `Action.dsOnly` / `Hotkeys.dsActive`). Games without rules
(`DsLayout.followed`: German HG/SS) get ONE SCREEN as PIP (`DsLayout.forGame`). The party's, the Pokédex's first and the options' pages float alone over the overworld
(`PK_NDS_FIELD_TOUCH_ONLY`, the user's call); the Dowsing Machine, walked with, makes ONE SCREEN PIP while it's on
(`PK_NDS_FIELD_TOUCH_BESIDE`, `DsLayout.shown`; HG/SS's touch mode 4, Gen 5's field_subscreen.c kind 6 at the field map's +0x24, headless in all four); other menu screens show both side by side (`dsMenuScreen`); a tap on the dim closes
/ presses B; outside the field and battles EXPAND gives way to the 4:3 (`dsWideScene`). A battle (HG/SS, Platinum, Black / White and their sequels) stays wide: a strip
over the text box's rows, the game's message at its far left (SoulSilver's: its gold line silver-blue), the game's four buttons at its right (the user's call:
`DsBattleMenu`, red corners in a white rim, pulsing; the D-pad its own; moves one line a card), pressing the game's touch buttons with the stylus (`NdsBattleTaps`,
its `Layout` per game; `readGen4BattleInput` / `readGen5BattleInput`). Each game's look on HG's layout (`DsLook`, sampled headless: Platinum's
bevelled buttons, cream move cards and red corners; Black / White's charcoal plates with coloured words - their round panel made a plain 2 x 2, the
user's call - teal message band and magenta round corners; Black 2 / White 2's `UNOVA2`: black plates rimmed in colour, a dark
blue band, white / pink / red rounded brackets). `gradle render -Ponly=ds-battle -PdsBattleShots=<dir of 256x192 battle frames>` draws them.
Fades (headless `trace`: HG fades by master brightness and blends, then both screens one colour for up to ~1.5 s):
both screens black (`PK_NDS_FIELD_DARK_TOP` / `_BOTTOM`, `EmulatorEngine.dsDark`) holds every DS flow and the first lit frame
decides at once; the window hides while the touch screen is blank (`dsTouchBlank`); a menu's way back to the field is covered by
the overworld's picture (the window view's cover); the battle's bag / party (`PK_NDS_FIELD_TOUCH_FADES`) float in only after
their fade (black, then 12 lit frames) and end at their first black (the battle redraws a Poké Ball for 5 frames at the bag's
step). The cover carries `DsLoader` (three dots; after 160 ms). **Menu transitions are held** (2026-11-09, players found DS loads long; `DsTransitionHold`, `EmulatorEngine.dsHold`,
one-screen DS stage only): from a menu flow's first faded frame (`pkNdsFade`: master brightness, read right after the
frame and before it's published) until the touch screen has been lit 12 frames with no fade, both screens keep their last
picture (`NdsBottomFrame.held`, the top's `holdFrame`), the window keeps its layout (the activity latches the flows), shaded
with the dots (`DsLoader(ball = false)`), the game at the speed asked for with its own sound (at FF's speed with its music while FF is on). It
used to run flat out with STEADY's DS copy playing once the top screen faded too (`DsTransitionHold.fast`, GitHub #1143): the game's song ran
ahead behind it and the music jumped on every menu (1.7.0, three reports), so 1x stays 1x (the user's call, 2026-12-08: slower loads over the jump);
drawing every 4th frame, keys and taps held back; the held picture then crossfades out. Never in a battle (its own rules).
`DsTransitionHoldTest` replays HeartGold's and Black 2's real traces (`resources/ds_transitions/`: Black 2's party keeps its
top screen one colour, so the touch screen decides). Without a hold, a window up when its touch screen goes black stays
with the dots in it (`DsTouchWindow(loading)`). Behind a window the game opened (not in a battle) the stage is frozen: one
full-size `DsShots.capture(full = true)` as the menus' first window opens on the field (also `field`, the two-screen pages' backdrop),
kept for every window until the game is back on the field with nothing up - the live stage jumped between EXPAND, a menu page's 4:3
and the two-screen layout under it (the user's report); a fresh copy on the way back from a two-screen page caught the stage half
resized (the game in a corner, black round it), so it's never retaken mid-session. HG closes its X menu after a screen left by touch
(start_menu.c's WaitApp: FieldSystem.menuInputState +0x10C TOUCH): floating, the screen's closing fade sets it to buttons
(`pk_nds_field_keep_start_menu`, `MgbaCore.pkNdsKeepStartMenu`), so the X menu comes back. The strip is drawn by the window's view (under its dim) and holds behind the bag / party; the game view holds the focus
while it's up (else Android eats the first D-pad press after a touch). Gen 4 / 5 party nicknames are read (block C).
The strip's moves are HG's move buttons redrawn (frame and colours sampled, thin top / bottom: ours are 21 DS px tall, the
game's 52) with `MoveVsFoe.label` in the corner; BACK is the battle bag's blue return button (0.72 as wide as tall); the message's text is a font pixel a
DS pixel (`dsTextMetrics`: both fonts' capitals are 9). **DS CPU BOOST** (SCREEN on both screens, `Prefs.dsCpuBoost` ON, NEW tag):
`ARM9ClockShift` 2 as melonDS's DSi mode, switched live (`pk_nds.cpp`'s `setArm9Shift`, states and STEADY's copy always at 1:
melonDS stores raw timestamps) - HG walking held a frame 3-4 refreshes every few steps (headless and on the RP6; the app's
`repeats` / `unshown` on the fps line were 0), steady 30 fps boosted; HG uses the cycles (work 3.8 -> 7.3 ms on the RP6).
**GBA SLOT** (`pk_nds_slot2.h`, every DS core on Android / iOS; rules in `saves`): the cart is put in after `pk_nds_init`, off between games. The DS games
read it by its header (language and game must match, `main_menu.c`'s DetectInsertedGBACart; migrating wants the National Pokedex too), so only retail
Gen 3 carts are offered. A cart with no save chip is an empty slot to them, so a game never saved on gets an erased one (`GbaSlotSave.chipOf`).
The field's cart number (Diamond Rev 5 0x021C491E: Sapphire 1, Ruby 2, Emerald 3, FireRed 4, LeafGreen 5) is set at CONTINUE, with the National Pokedex. The migration is six in one go, answered YES by touch (A is NO). Test with a ROM: `pk_nds_slot2_test ROM SAVE GBA_ROM GBA_SAVE`
(`PK_NDS_CORE`), `native-capture/dsp_dump`'s `dsp_slot2_test` for DSperate; `nds_dump` takes `NDS_GBA_ROM` / `NDS_GBA_SAVE`. On the computers
only the melonDS core has it (`pd_ds_core.cpp`'s `slot_*`, `PD_ENV_*_GBA_SLOT*` in `pd_env.h`); DSperate's libretro build doesn't.
LARGE + SMALL / PIP: the HUD's CORNERS go `DsCornerLayout` (buttons bottom left, party in two columns under the minimap,
three to a row above PIP's inset: `dsCorner` / `dsClearBottom`). Upright keeps the old dock (`DsTouchPane`). docs/DEVELOPMENT.md's "DS LAYOUT".

**Black (Gen 5, IRBO; 2026-10-27)**: no decomp, so every address is from headless captures of the player's save (heap blocks
carry their source file's name); `Gen5Reader.kt` (the live save image, the GameSystem's live zone, the battle's main module),
`pk_nds_field.cpp`'s `BLACK_US` (scene by the running proc's overlay, field map, event; WILD ENCOUNTERS on the zone's
encounter table), tables / GUIDE from the cart (`scripts/gen_gen5_tables.py`, `gen_gen5_guide.py`, `Gen5World`: seasons by
month), art and DEX pages by `NdsArt` (`Gen5Text`, `Gen5Lz`). MAP = the key item's Town Map (`NdsArt.townMapBlack` from a/0/8/5,
`blackTownMap`: places are points from a/0/8/6, an 8 px grid snaps to them; `townMapZonesBlack` = a zone's place, a house's
by its parent zone). PC / FLY: `pk_nds_call.cpp`'s `Gen5Fns` - the hook takes the GameSystem's field event check's place
for a frame (traced with nds_dump's `watch`), FLY's destinations are the towns' places (`Gen5Field.kt`). Its battles are all 3D, so EXPAND draws them as the overworld
(`pk_nds_battle_3d`), not with Gen 4's BG3 battle carry. Its companion look - and Platinum's, HG / SS's DEX - is the game's own
screens' (`BlackPartyPalette` with cut corners, `DsBackdrops.kt`'s patterns; the party's columns stay level, not lowered
on the right like the games' - the user's call). docs/DEVELOPMENT.md's "Black".

**White (IRAO; 2026-10-29)**: `GameKind.WHITE`, `isGen5` with Black: Black's code with its overlays and statics 0x20 higher
(`WHITE_US`, pk_nds_call's `WHITE`, `GEN5_WHITE`), Black's tables, art and hand-written guide (the cart's files are the same
but 5); its own Town Map places (White Forest for Black City: `Gen5TownMapWhite.kt`), DEX text (`NdsArt.WHITE_DEX`), wild
sets and NEXT BOSS (IRIS, N's RESHIRAM: `GuideGen5WhiteGen.kt`). White loads Black's save: the `white*` fixtures are it.
docs/DEVELOPMENT.md's "White".

**Black 2 / White 2 (IREO / IRDO; 2026-10-30)**: `GameKind.BLACK2` / `.WHITE2` (`isBw2`, in `isGen5`): Black's engine rebuilt -
its structs, every static moved (`GEN5_BLACK2`, `BLACK2_US`, pk_nds_call's `BLACK2`; field overlay 36, battle 167), a 0x26000
save image with moved blocks (event work 0x1FF00, money 0x21100, Pokédex 0x21400, Repel 0x2192D); White 2 is Black 2's code
0x40 higher and shares its tables, art and DEX (8 of 318 files differ). Black's species and moves; their own places, zones,
12 added key items, item icons, Town Map (`/a/0/8/4` art, `/a/0/8/5` places, arrival flags from 2469: `GEN5_BW2_FIRST_ARRIVAL`)
and red Pokédex: `gen_gen5_tables.py` with all four carts, `Gen5TablesBlack2.kt`, `NdsArt.BLACK2_*`. Fixtures `black2*`,
`white2` (the player's own saves). docs/DEVELOPMENT.md's "Black 2 / White 2".

**SHINY ODDS on the DS** (2026-11-14, `ShinyOdds.DsTarget` / `DsRoller`, docs/ROM_FEATURES.md's note 54): the foe rewritten in the
battle's setup in the frames before the battle copies the parties - Gen 4: the field's child app is the battle's (`Gen4Battle.battleTemplate`'s
init word) with its data NULL (two frames: its init does nothing, Battle_Main's first step only makes a heap), `setup->parties[1]`, wild
types only; Gen 5: the running proc is the battle overlay's with its work NULL (~14 frames), `BATTLE_SETUP_PARAM` competitor 0, party
+0x28. Personality made shiny keeping nature / low byte / Gen 5's bits 16 and 31 (`shinyPersonality(keepBits)`), blocks re-shuffled
(`gen4WithPersonality`). Only `ShinyOdds.DS_VERIFIED` carts (code + revision), each proven headless by a live harness driving nds_dump
frame by frame (new games for Platinum / HG / SS: a field script gives a Pokémon and starts a wild battle). `DsShinyOddsTest` over the
`*_shiny_window` fixtures.

**Gen 5 jobs and a zone's own event check** (`pk_nds_call.cpp`'s `gen5CheckOk`): a job stands in for the GameSystem's event
check (+0x10) for one frame. Some zones put a wrapper there that calls the field's own check (Black 2's `0x02181CB1` on Village
Bridge's outside, zone 255), so a job that only took `Gen5Fns.eventCheck` refused PC, FLY and the rest there (Boundless Black 2
Definitive, 1.7.2-beta.6; retail the same). The wrapper is told by its code (its BL at +0x14 lands on the field's check), and every
job puts back the check it found, never `eventCheck` by default. Headless: `action 3 0 255` (FLY's job to a zone with no FLY spot
lands in the trees, fine for this), then `action 1`.

**DS WILD ENCOUNTERS' hold** (`pk_nds_field.cpp`, Gen 4 `holding`, Gen 5 `holding5`): rates the game writes into the held table
are taken as the ones to put back (it loaded the zone's table again). A hold that began on a frame when the table still read 0
(a zone's id comes in before its table) otherwise put zeros back at ON, and only the cart's rates (`pk_nds_field_set_rates`)
could heal it: a hack whose tables aren't known stayed without wild Pokemon on that map. `pk_nds_field_test`'s
`testWildRatesLoadedDuringTheHoldGoBack` (it builds without melonDS: the test, `pk_nds_field.cpp`, `pk_nds_call.cpp`).

**Pokémon Conquest (VPYT rev 0 / 1, VPYP, VPYJ; 2026-12-19)**: `GameKind.CONQUEST` (`isConquest`), a strategy game with a state of its own
(`Telemetry.conquest`, `ConquestReader.kt`) and its own screens; docs/DEVELOPMENT.md's "Pokémon Conquest". **It's played on the DS's lower screen**: on Android the
cores swap the two (`pk_nds_main_first`, `pk_nds_main_screen.h`), so "top" / "bottom" in DS code mean main / other there (`romPlaysLower`);
a new DS feature that assumes the top screen is the world checks it. Its ids start at 0: the shared tables take id + 1. A settings
row that can't act in it goes in `SharedSetting.NOT_IN_CONQUEST`.

**HeartGold's X menu and scripts' questions on two screens (2026-12-23)**: the companion makes way from the menu or question
opening until the field is free again. `PK_NDS_FIELD_OVERWORLD_TOUCH` (Task_StartMenu anywhere in the field's task chain, so HG / SS / Origin and the hacks on
their code; or `fieldScriptMenu`: a YES / NO, a menu, a Mart's list, the bank) starts it, never a plain text box; `DsBottomBattle.overworldHoldsTouchScreen` latches it, since the menu's screens are child processes that don't
read the task. `PK_NDS_FIELD_TOUCH` alone can't: other games set it, and a menu's screens do.
