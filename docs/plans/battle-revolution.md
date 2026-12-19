# Pokemon Battle Revolution in the app: plan (2026-11-25)

The first Wii game. Working notes for the branch; they move into docs/DEVELOPMENT.md (and the manual) once it ships.

## Decisions

- **No console keys in anything we hand out** (the user's call, 2026-11-28, replacing 2026-11-25's "keys and all"):
  Dolphin's IOS carries the Wii common key and SD key in its source (`Source/Core/Core/IOS/IOSC.cpp`), and shipping
  them is the same risk the 3DS games' "no keys" rule (Azahar's key blob) avoids. `wii/src/main/cpp/hook.cmake` refuses
  to build while they're there; `pokedaisy.wiiLocalKeys=true` lets a debug build that stays on this machine through
  (never a release: `wii/build.gradle.kts`), and `scripts/check_dolphin_patch.py` keeps both guards in place.
  **Keys out (2026-11-29):** our patch leaves out every built-in key under `POKEDAISY` (the retail, development and
  Korean common keys, the SD key, the default console's key pair; `PK_WII_NO_BUILTIN_KEYS` in IOSC.cpp), and
  IOSC::LoadEntries takes the common and Korean keys from the player's own `keys.bin` (BootMii's NAND backup) too. The
  patch is made with `diff -U0` and applied with `--unidiff-zero`, so it holds no key bytes, not even as context
  (`check_dolphin_patch.py` refuses context or a removed IOSC.cpp line). The app asks for the file before a Wii disc
  starts (`WiiKeys.kt`: 1 KB, the common key told by its SHA-256, kept at `<user>/Wii/keys.bin`; `WiiKeysWindow`). The
  SD key isn't in a keys.bin: Dolphin's SD save export stays off. A test keys.bin made from Dolphin's old defaults lives
  only in a session's scratchpad, never in the repo. The headless `native-capture/wii_dump`
  is a tool for this Mac only and is never packaged.
- Dolphin at tag **2609b** (2026-11-07, the newest stable).

## What we have

- The disc: `~/Downloads/Game ROMs & Emulation/wii/Pokemon Battle Revolution (USA).rvz` (unpacked from the
  torrentzipped `~/Downloads/Pokemon Battle Revolution (USA).zip`): Dolphin's compressed format, zstd 19, 128 KiB
  chunks, 1,044,785,632 bytes. Game id **RPBE01**, title id 0001000052504245, NTSC-U, revision 0. `dolphin-tool
  verify`: no problems, CRC32 3bb40b20, SHA-1 dbb81d960549f82514c5669de460c345bed76a65 (an "NKIT v1" mark in the
  file's header area: it went through NKit before RVZ; it plays all the same).
- A save: none existed, so one was made headless (name PAW, play time 0:04, a Rental Pass):
  `~/Downloads/Game ROMs & Emulation/wii/saves/RPBE01/` (`GeniusPbr/PbrSaveData`, 3,670,016 bytes, + `banner.bin`).
- **pret/pokerevo**: a decompilation of the **PAL** release (builds `main.dol`, `pbr_pal.sha1`), mostly asm, last
  pushed 2024-10. Useful for symbol names and struct shapes; the USA build's addresses get mapped from it by code
  matching (our `port_*` way), then checked live.
- PKHeX reads / writes PBR saves (`SAV4BR`: its own encryption, big-endian PK4 records). Its rules are the reference
  for the save tools, as they were for POKE TRANSFER.
- Controls (Nintendo's listing): Wii Remote only, pointer or **held sideways** (D-pad, 1, 2). No Classic / GameCube
  controller. The DS link (Diamond / Pearl as the controller, Pokemon sent over) can't be emulated.

## How it would be built (the 3DS games' path)

- **Core: Dolphin** (`third_party/dolphin`, GPL-2.0-or-later, fine under our GPLv3), its core libraries only (Core,
  DiscIO, VideoCommon + Vulkan / OGL ES, AudioCommon, InputCommon), linked into a module of our own (`wii/`, like
  `n3ds/`) with our own JNI front end (`pk_wii`), not Dolphin's Android app: the companion needs the emulated memory
  (MEM1 24 MB at 0x80000000, MEM2 64 MB at 0x90000000) directly. Qt, updater, analytics, NetPlay, Discord, the Wii
  network services off. Our changes as one patch (`third_party/patches/dolphin-pokedaisy.patch` + a check script,
  melonDS's / Azahar's way).
- **Behind `FeatureFlags.wii`** (off; `-Ppokedaisy.wii=true`), no NEW tag / manual / website until it ships.
- **Headless first**: `native-capture/wii_dump` on the Mac from the same sources (Metal, no window): boot, the Wii
  Remote's buttons and pointer, frames, shots, `mem1` / `mem2` dumps, states. All RAM mapping happens there.
- **Library**: `.rvz` / `.iso` / `.wbfs` / `.wia` / `.gcz` by their disc header (game id + Wii magic), played in place,
  never copied (`LaunchActivity`'s copy cap stays). Zips: the 3DS games' offer to unpack once.
- **Save**: Dolphin's NAND under our files, one per game (`title/00010000/52504245/data/`), copied to
  `pokedaisy-backups/` before every start; states never carry or overwrite it; LOAD SAVE takes a Dolphin data folder or
  a `data.bin`.
- **Screens**: PBR is 16:9 (SYSCONF's widescreen on). Two screens: the game on top (the Thor's 1920x1080 is 16:9), the
  companion below. One screen: the companion window, as for GBA games.
- **Input**: the device's buttons as a sideways Wii Remote (D-pad turned, A = 2, B = 1, START = +, SELECT = -) through
  Dolphin's input overrider (the API its Android touch pad uses; `wii_dump` drives the same one). **The game starts in
  pointer mode** and its first-run lesson needs the pointer (found headless): the app needs one too, a tap on the game
  screen aiming it (and the right stick), at least until the player picks sideways controls in its OPTIONS (Wii Remote
  Control Type A / Type B / Sideways).

## What the companion gives it

PBR is battles only: no field, map, bag or guide. So:

1. **BATTLE**: INFO / SUGGESTIONS / FOE TEAM from its battle structures (Gen 4 rules, DP's chart), the battlers'
   abilities / items / stats as on the DS.
2. **BATTLE BUTTONS / one-tap moves**: FIGHT, the moves and the switch picked from the companion by writing PBR's
   menu cursors (the GBA way), so the Wii Remote's menus never need the pointer.
3. **PARTY**: the battle pass in use, with summaries.
4. **Save tools** (TOOLS): PBR's save in the SAVE EDITOR (passes, boxes), and **SEND TO BATTLE REVOLUTION**: Pokemon
   from a Diamond / Pearl save into PBR's boxes by the game's own rules (PKHeX's as the check). This stands in for the
   DS link, the only way a player gets their own team into the game; without it there are only the rental passes.

## Milestone 1: done (2026-11-25)

Dolphin builds headless on the Mac in our tree with no change to it (`native-capture/wii_dump/hook.cmake` adds our target
to Dolphin's own build), `wii_dump` boots the disc (~5 ms a frame on Metal), and a new game was played to its first save,
which loads on a clean NAND. Findings:

- Dolphin needs its `Data/Sys` (game settings): without it `GameSettings/RPB.ini`'s texture cache setting isn't applied
  and PBR's text loses letters. The app must ship Sys (or at least RPB's settings) the same way.
- The game's text tables are UTF-16BE in MEM2 (0x91B0_0000 on), a help for finding screens; the Wii Remote's status
  ring at 0x80520420 (stride 0x60) shows the buttons the game read.
- Dolphin's own PBR fix (`RPBE01.ini`: two words patched at 0x80244A94, a bug of the game's) comes with Sys.

## Milestone 2: battle memory (2026-11-25)

PBR runs Diamond / Pearl's battle engine: the disc carries DP's battle script archives (`arcDat/*_seq_rev.narc`)
and the structures are pokeplatinum's, big-endian. Everything hangs off one static word (main.dol's `.bss` is
0x8044AA80-0x8062B2B0, so static addresses hold across boots); checked in two battles, the second from a fresh boot
with another team. `native-capture/wii_dump/read_battle.py` is the reference reader; fixtures `pbr_battle`,
`pbr_battle_asleep`, `pbr_battle_switch` (cut by `cut_fixture.py`: 48 KB each, no game code).

| Where | What |
| --- | --- |
| `0x80628890` | `BattleSystem*`, 0 outside a battle |
| system +0x30 | `BattleContext*` |
| context +0x0000 | u8 selection state: 1 the action menu, 3 the move menu, 0x0D the turn playing |
| context +0x219C | u8 party slot of each battler [4] (Platinum's `selectedPartySlot`) |
| context +0x2D40 | `BattleMon[4]`, 0xC0 each, Platinum's layout: species, 5 stats, moves, IVs, 8 stat stages (6 = none), weight, types, ability, PP, level, name, HP s32 / max u32 (+0x4C / +0x50), personality +0x68, status +0x6C, held item +0x78 |
| system +0x68 | `Party*[4]`, one per side: s32 capacity, s32 count, six 0xA4 records (live: HP and PP follow the battle) |
| party record | Gen 4's Pokemon, big-endian, the four blocks in their shuffled order (by personality) but not encrypted; level +0x8C, HP / max +0x8E / +0x90 |
| `0x80626E9B` | u8 the focused button + 1: FIGHT 1, POKEMON 2, GIVE IN 3; a move 1-4; party slots by id, the back button 0x1E |
| `0x80626EAC` | u8 the last menu opened: 0 action, 5 moves, 0x1E party (stays through the turn) |

Also found: a pre-battle copy of the picked teams at `0x8044DF8C` (18 pointers to 0xDC records; not updated in
battle), a per-battler display table in the battle heap (moves, PP, HP: 0x30 apart), the Wii Remote status ring at
`0x80520420`.

Steering: writing the focus byte (or the other copies of the cursor) changes neither the highlight nor what A picks,
so the companion's picks walk the D-pad in a closed loop on the focus byte (the GBA hacks' blind-walk fallback, made
exact by the read). The D-pad works in pointer mode too. Checked: from the action menu A (FIGHT, focus 1),
RIGHT (focus 2), A used RHYHORN's Horn Attack (PP 25 -> 24) and the next turn's menu came back.

Not yet: doubles (sides 2 / 3, battlers 2 / 3, the target screen), the party screen's slot ids past the first, a
"waiting for the player" flag that also covers the party screen, BattleMon past +0x7C (move effects, volatile status).

## Milestone 3: in the app (started 2026-11-25)

Built: the `wii` module (`-Ppokedaisy.wii=true`, `FeatureFlags.wii`, Android 10+, arm64). Gradle configures Dolphin's
own top-level CMakeLists with `wii/src/main/cpp/hook.cmake` as `CMAKE_PROJECT_INCLUDE` (the patch, `POKEDAISY`, our
target), so libpk_wii.so (12 MB stripped, ~4.7 MB in the APK) is Dolphin's core plus `pk_wii_jni.cpp`; Dolphin's Sys
(less its themes and title lists) rides along as `assets/dolphin/Sys`. `third_party/patches/dolphin-pokedaisy.patch`
(`scripts/check_dolphin_patch.py` in `make check`): under POKEDAISY no `JNI_OnLoad` looking up Dolphin's Java classes,
no Android controller backend (the input overrider stays), and two headers that NDK 28's libc++ needs whole (Dolphin's
own build is on NDK 30). Sound: Dolphin's "No Audio Output" backend, the app pulls its mixer into an AudioTrack.

App side: `wii/WiiNative` (init, probe, surface, run, buttons, pointer, speed, states, memory, audio), `WiiDisc` (the
game id from an ISO / WBFS / RVZ / WIA header, no native code; `WiiDiscTest`), `WiiFiles` (the NAND in the app's
external files, Sys copied out once a build, a save backup before every start: newest 10 distinct), `WiiGameActivity`
(its own screen for now, like the PC games' first version: the device's buttons as the Wii Remote, upright, L1 / R1
turns it sideways; a finger aims the pointer and lifting it presses A; the right stick moves it; BACK closes). The
library lists Wii discs (`RomCategory.WII`, a WII view) and starts them there.

First run (2026-11-25, the API 32 arm64 emulator, GLES through the host): the disc boots in WiiGameActivity, the title
screen and the attract battle draw at 16:9, a tap aims the pointer and presses A. Two of Dolphin's Android start-up
steps reach for its own Java classes and are skipped in `pk_wii`: `GCAdapter::Init` (UICommon::InitControllers' other
steps are called one by one) and the analytics' device query (`AndroidSetGetValFunc` answers empty).

Not yet: a real device (the Thor), its speed and sound; FF / states / the second screen; frontend launches
(LaunchActivity); the companion (milestone 4).

## Milestone 4: the companion (started 2026-11-25)

`PbrReader` (shared, `PbrReaderTest` over the three fixtures) reads the battle into the DS games' `Telemetry`: both
battlers (Platinum's BattleMon, big-endian), both live parties (the foe's as the FOE TEAM), the selection state as the
battle input (1 action, 3 moves, else busy). PBR runs as PLATINUM for the names, moves and items, with
`battleRevolution` set (ActiveTables): the companion shows PARTY and, in a battle, BATTLE, and no gear. WiiGameActivity
samples every 500 ms and puts `CompanionScreen` on a second screen (checked on the emulator with an overlay display:
PARTY, empty before a battle).

Found on the emulator: buttons reach the game (a tap's 80 ms of A takes the title once it's up; `input keyevent` is
too short, ~1 frame), 60 fps through SwiftShader; the pointer lands near the finger, not under it (a tap at 0.30, -0.67
of the picture drew it at about 0.23, -0.75): the finger's place needs Dolphin's IR mapping undone. A Dolphin state
from wii_dump (Mac) didn't load in the app (no message in the log: Dolphin says why on screen only); debug builds take
`--es state <file>` to try one.

First battle in the app (2026-11-25, the emulator, a second screen as an overlay display): played to Main Street
Colosseum with the save, the companion turned to BATTLE by itself at the action menu: IVYSAUR vs Zackary's FARFETCH'D,
the moves' verdicts (Magical Leaf resisted, Cut neutral), the foe's weaknesses / resistances / immunities, its nature,
held item and stats, the FOE TEAM strip. The reader sees nothing during the send-out intro (the root is set by the first
menu).

The pointer: Dolphin's default reach (10 cm offset, 25 / 20 degrees) left the top fifth of the picture past an aim of 1,
so the hub's top row lost the pointer and the game backed out of the menu it was opening. Both front ends now set the
Wii Remote's Point group to no offset and 40 / 32 degrees after the boot (`SetPointerReach`): an aim of about 0.85 covers
the picture. WiiGameActivity inverts the fit (x 1.17, y 1.24, +0.06), so the pointer lands under the finger, and a tap's
A waits until the pointer has rested 200 ms (the game moves its highlight first). Debug builds take exact presses from
`am broadcast -a com.pokedaisy.app.debug.WII_INPUT --ei bits B --ei ms N [--ef x X --ef y Y]` (or `--es save <file>` /
`--es load <file>`: a state of the running game) and log each sample.

The emulator draws through SwiftShader (60 fps): the colosseum map and a Pokemon's summary come out black there, the
game runs on under them.

**The game's look** (2026-11-25, the user's call: the companion's UI in the game's own style). Sampled headless off
PBR's menus (wii_dump shots): dark glass you see the scene through, a grey rim, a white gloss band across a button's
top, white rounded letters edged in black, an orange (#C96400) frame on the focused button, menu screens on a deep blue
that lightens to cyan in the middle with two glowing rings. `CompanionSkins.BATTLE_REVOLUTION` (smooth, Nunito
ExtraBold, its colours in light and dark) carries it to every window while `battleRevolution` runs as PLATINUM;
`PbrLook.kt` draws what a skin can't: `PbrBackdrop` (rings, no logo: the game's art), `drawPbrGlass` (also
`PlatinumButton`'s face in PBR), `PbrBattleControls` (the game's action menu: "What will X do?" band, FIGHT over
POKéMON / GIVE IN; FIGHT opens the four move cards with name, type tag, PP and the verdict, and the B card) and
`PbrPartyScreen` (the game's party screen: the icon in a round frame with the level under it, name and gender, a red HP
box and the bright green bar, the right column lower). ui-preview: `gradle render -Pgame=PLATINUM -PpbrFixture=true
-Ponly=pbr-` (the `pbr_battle*` fixtures through PbrReader).

**Steering** (`wii/PbrBattleInput.kt`, the companion's buttons): the closed loop on the focus byte, the pointer taken
off the screen first. Checked on the emulator from a state saved in the app (`--es save`; it loads, unlike the Mac
state): a move card's tap used FIGHT then Dragon Rage (FARFETCH'D 112 -> 72, Dragon Rage's 40), POKéMON opened the game's
party screen. Two things the game does: the move menu drops presses while it opens (the loop just presses again), and
left alone a few seconds it turns its camera and hides the menu, so the next press only brings the menu back - an A
that leaves the game on the same menu with the cursor on the button is pressed again after 1.5 s (safe: A can only pick
that button). The game's cursor shows as the orange frame on the companion's buttons ([BattleInput.menuCursor], polled
every 100 ms). POKéMON and GIVE IN press the game's own (its party screen and its "give in?" question).

**Pokemon icons** (`PbrArt`, shared): the game's own round faces, read off the player's disc the first time it starts
(`WiiNative.readDiscFile`: Dolphin's DiscIO, so RVZ / WIA / ISO alike) into rom-art's `wii/pbr/faces/<species>.png` and
`shiny/`, never bundled; `activeMonSpriteDir` points there while `battleRevolution` runs. Where: `menu_face.fsys`, an FSYS
archive (Colosseum / XD's: an entry table, LZSS-packed files) of GX textures, 8-bit indexed in 8 x 4 tiles with a
256-colour RGB5A3 palette, 48 x 96 (the face over its shiny colours) or 96 x 96 (a blink's two frames side by side);
`common.fsys` file 0x1D9D maps species to faces (16-byte records from BULBASAUR: male face, a picture, female face, its
picture; forms after 493). `PbrArtTest` (hand-built data; `POKEDAISY_PBR_FILES` = a folder with the two archives for the
real ones). Checked on the emulator: 493 faces and 493 shiny written from the RVZ, shown in PARTY, INFO and the foe strip.

The party records' gender is the DS's bitfield byte packed from the top bit by the Wii's compiler: bits 6-5 (0 male,
1 female, 2 none) at block B +0x18. Found when DRAGONAIR showed male (the game: female); `PbrReaderTest` pins it.

**Switching from the companion** (2026-11-25): POKéMON opens the companion's cards (the game's party screen's look:
OUT, BEST, fainted dimmed, the B card); a card steers POKéMON, the Pokemon's place, A, then SHIFT. The game's party
screen (headless, from `sw.sav`): selection state 9 (`SELECTING_PARTY`, the companion's PARTY_OPEN: its cards show over
the game's own screen too) about 40 frames after A, the last-menu byte 0x1E on the list; places 1-6 in two columns (the
right one lower), the B card 0x1E; a place's A opens its sub-menu (the last-menu byte 0, SHIFT 1 / SUMMARY 2 / CHECK
MOVES 3 in a row, SHIFT focused), B back to the list. The list is in battle order: place k shows party record
`partyOrder[0][k]` (context +0x312C, Platinum's field after `recycleItem`; after RHYHORN came in: 1 0 2), so a Pokemon's
place is read, never assumed. Checked on the emulator: WARTORTLE picked from the companion came in. The game runs slower
through its menus on a weak device, so the steering's waits count the game's frames (`WiiNative.frames`), not time.

**One screen** (2026-11-25): with no second screen the companion is the PC games' window over the game
(`PcCompanionWindow`): the tab on the right edge, BACK a tap opens it / steps back / closes it and held closes the game
(with a second screen: the companion's back, twice closes the game), the device's buttons the window's while it's up
(B back, START closes, L / R the tabs), CLOSE GAME on the dim. The game runs on under it. In the window the BATTLE tab
is INFO / SUGGESTIONS (the game's own menu is right there, as for a GBA game). Checked on the emulator with no overlay
display: open, PARTY by R, closed by B.

**Resume and FF** (2026-11-25): RESUME GAMES for Wii games. Leaving (CLOSE GAME, BACK held, BACK twice with a second
screen) writes Dolphin's state to `wii/states/<game id>/resume.sav` first (Dolphin writes a temp file and renames it:
the activity waits for the file, then finishes), and the app going to the background writes one too (onStop). Beside it
`resume.sav.save`, the NAND save folder's SHA-1 (WiiFiles' backup digest, "none" before a first save): a start loads
the state only while the save still matches, else it's set aside as `resume.replaced.sav` and the game boots from its
save (a state holds the game's unsaved progress; loaded over a newer save, the next in-game save would wipe that).
Not over the boot (the first 600 frames). Checked on the emulator: CLOSE GAME wrote it (57 MB), the next start opened in
the battle, a changed digest set it aside. R2 held (a key, or the analog trigger past half way) runs the game at 300%:
not tried yet (the emulator can't hold a trigger).

Female faces (same day): PbrArt writes each species' female face (the table's third word) under `female/`, the male
face again where the game draws them alike, and `monIconAsset` picks it for a female Pokemon while `battleRevolution`
runs (a battler by its party record's gender, matched by personality). `PbrArtTest`: PIKACHU's apart, BULBASAUR's the
same.

**After a faint** (headless, same day): the game opens the same party screen without its B card, but the selection
state stays the turn's (0x0D), and the last-menu byte reads 0x1E as it does after backing out of the list. What tells:
0x804FE3D4, 1 while the party list is up (POKéMON's or a faint's), 0 on the action / move menus and through a turn
(found by diffing dumps of the four; not set in a faint's sub-menu). `PbrReader` reads it as PARTY_OPEN, so the
companion's cards show; the steering takes the same path (place, A, SHIFT) and, after a faint, waits for the chosen
Pokemon to be out instead of a menu to close. Headless: PIDGEOT sent in after RHYHORN fainted. Fixture
`pbr_battle_faint` (`cut_fixture.py` now keeps the flag's 0x40 bytes). Not tried in the app (the emulator's faint
needs many blind turns).

Not yet: a real device; save state slots.

## Milestones

1. Spike (Mac, headless): Dolphin builds inside our tree; `wii_dump` boots the disc to the title; a new game saved. Done.
2. Mapping: battle state (both sides' battlers, HP, moves, PP, the foe's six), the menu and its cursors, from
   dump diffs (the PAL decomp names only the engine and the SDK); fixtures `pbr_battle*`. Done for singles.
3. In the app behind the flag: the `wii/` module for arm64, play, saves + backups, states, FF, both screen layouts,
   the input map. On the Thor (an RP6 check for heat).
4. Companion: BATTLE, then the buttons, then PARTY.
5. Save tools: the PBR save editor, then SEND TO BATTLE REVOLUTION.
6. When the flag goes: manual page, NEW tags, ROM_FEATURES row, README / website, NOTICE + LICENSES (Dolphin).

## Open

- APK size (Dolphin's libraries: likely 15-25 MB; measure), and whether the module should be a separate download.
- Which devices: arm64 with Vulkan or GLES 3.2; weak ones (Galaxy Tab A, Retroid Pocket Classic) left out.
- The same core plays Colosseum / XD (GameCube; TeamOrre/xd-decomp exists): worth keeping the module game-agnostic.
- PBR's online mode is gone; left out.
