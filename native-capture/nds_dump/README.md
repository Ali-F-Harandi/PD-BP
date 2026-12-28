# nds_dump: headless melonDS for DS fixtures

`mgba_dump`'s twin for the DS games (see docs/DEVELOPMENT.md's "Nintendo DS"). It links
melonDS's core library from `third_party/melonds` (our patch applied at configure time) and the app's own DS sources
(`app/src/main/cpp/nds/`: the field read, the function caller, EXPAND, the STEADY music copy), so what it checks is the
code the app runs. No Android, no Docker: it builds on the Mac with CMake and zlib.

```bash
git submodule update --init third_party/melonds
cmake -S native-capture/nds_dump -B native-capture/nds_dump/build
cmake --build native-capture/nds_dump/build -j
native-capture/nds_dump/build/nds_dump ROM.nds SAVE.sav [--jit] < script.txt
```

It boots with melonDS's FreeBIOS and generated firmware (no BIOS or firmware files), reads `SAVE.sav` if it exists and
**writes every save the game makes back to it**: always give it a copy, never the player's save. `--jit` runs the app's
JIT settings (fast memory on, which melonDS turns off on macOS: test it on a device); without it, the interpreter. `NDS_BIOS_DIR=<folder>` boots with the real BIOS from that folder
(`bios7.bin`, `bios9.bin`) instead, to rule FreeBIOS in or out.

### The GPU renderer (DS RESOLUTION)

Built with `-DNDS_DUMP_GL=ON`, it also runs the app's GPU path (`nds/pk_nds_gl.cpp`: melonDS's OpenGL ES renderer, EXPAND's
one-picture list, our compositor) through ANGLE: point `ANGLE_DIR` at a folder holding `libEGL.dylib` and `libGLESv2.dylib`
(Chromium's, e.g. copied from an app that bundles them: their install names are `./lib*.dylib`, so run with
`DYLD_LIBRARY_PATH` set to that folder) and `GLES_INCLUDE` at copies of the NDK sysroot's `EGL`, `GLES2`, `GLES3` and
`KHR` header folders. ANGLE on Metal gives ES 3.0 with OES_draw_buffers_indexed, which is all the port needs.

```bash
cmake -S native-capture/nds_dump -B build-gl -DNDS_DUMP_GL=ON -DANGLE_DIR=<angle> -DGLES_INCLUDE=<headers>
cmake --build build-gl -j
DYLD_LIBRARY_PATH=<angle> build-gl/nds_dump ROM.nds SAVE.sav --jit < script.txt
```

`NDS_GBA_ROM=<game.gba>` and `NDS_GBA_SAVE=<file.sav>` put a GBA game in Slot 2. The GBA save is written like the DS one: give it a copy.

## Script commands

One per line from stdin; `#` starts a comment. Numbers take `0x` hex. Keys are `A B SELECT START RIGHT LEFT UP DOWN R L
X Y`, joined with commas (`A,UP`), or `NONE`.

| Command | What it does |
| --- | --- |
| `wait N` | Runs N frames with the held keys. |
| `keys K` | Holds K from now on (`keys NONE` lets go). |
| `press K` | K for one frame, then one frame without. |
| `hold K N` | K for N frames, then one without. |
| `touch X Y [N]` | The stylus at (X, Y) on the bottom screen for N frames (default 2), then up. |
| `shot FILE` | Both screens, top over bottom, as a 256x384 PNG. |
| `shots PREFIX EVERY COUNT` | COUNT shots EVERY frames apart, `PREFIX_0000.png` ... |
| `dump DIR` | `mainram.bin` (4 MB at 0x02000000), `swram.bin`, `dtcm.bin`, `itcm.bin` into DIR. |
| `savestate FILE` / `loadstate FILE` | A melonDS state. |
| `savefile FILE` | The cart's save memory as it is now. |
| `peek8/16/32 ADDR`, `poke8/16/32 ADDR V` | The ARM9's bus. |
| `ards W W ...` | One Action Replay DS cheat (hex words, two a line) in melonDS's AREngine, replacing the ones before, as CHEATS does (`pk_nds_set_cheats`); `ards` alone takes it out. |
| `fieldinfo` | The field read (`pk_nds_field_state`) and the pointers behind it (Black, White and their sequels: the GameSystem's proc, its overlay, field map and event, engine A's BG tiles, the battle adapter's command). |
| `trace N` | N frames, each one's field bits as the app gets them (the screens' own included: `pk_nds_field_screen_bits`), master brightness, DISPCNT and BG3's tiles. |
| `battlemenu N` | The battle controller's command (`pk_nds_battle_command`) each frame for N frames, as it changes. |
| `smooth 1/0` | DS 60 FPS (`pk_nds_smooth.cpp`): the in-between scenes on or off. `shots PREFIX 1 N` then shows them every other frame while walking. |
| `zoom3d PERCENT` | BATTLE ZOOM (`GPU3D::PkZoom`): the 3D's clip x / y scaled by 100 / PERCENT from now on (100 = the game's own; the app only does it in a Gen 5 battle, eased). |
| `smoothcounts` | What DS 60 FPS did since the last time asked: scenes, in-between ones shown, and why the rest weren't. |
| `wide MX [MY]` | EXPAND with MX DS pixels left and right, MY above and below (0 = off). |
| `look DX DY` | From here on the window moves DX, DY DS pixels a frame before each frame, as the look-around moves it (`look 0 0` leaves it where it is); `ffmode` records that window. |
| `wideshot FILE`, `wideshots PREFIX EVERY COUNT` | The last wide frame(s) as PNG. |
| `foreignprops 1/0` | HeartGold / SoulSilver and Platinum under `wide`: a loaded map chunk of another area keeps its props hidden for each frame, as the app does (`pk_nds_field_foreign_props`; 1, the default) or draws them as the game would (0). |
| `widecheck [N]` | N frames, each checked where the slices overlap the game's own frame (must be 0 differing). |
| `widecount` | Polygons in each slice this frame. |
| `bgdump BG FILE` | Engine A's text BG whole, as the hardware reads it (clear = magenta). |
| `skipdraw N` | Fast-forward's frame skip: N = 1 skips drawing, as the app does on a frame nobody sees. |
| `threaded 1/0` | The 3D renderer on its own thread (on by default, as the app runs it) or on the emulation thread. A run with `ffmode` must give the same frames either way; a `3D: dropped ... stale line ...` line means a render was started that no frame waited for (it raced fast-forward on the Thor until 2026-11-09). |
| `ffmode G PREFIX` / `ffmode off` | From here on, the app's fast-forward pattern at G frames a refresh (EmulatorEngine's `pkNdsSetDraw`; 0 = every frame drawn), each frame drawn written as `PREFIX_<frame>.png` (and `_wide.png` with `wide` on). Run one script with `ffmode 0` and `ffmode 3` in two processes and compare the files frame by frame: they must be equal. |
| `ffgroup G` | Changes ffmode's G mid-run, as the app does when its frames a refresh change (SMART's 1x, FF off, the refresh pacing). |
| `ffguard 1/0` | `pk_nds_run_frame`'s guard on (default) / off: a frame whose 3D the one before skipped isn't drawn. Off shows the flash it prevents. |
| `musicon N` | STEADY's copy begun now and N of its frames run after each game frame, as the app runs it (0 stops it). |
| `bench N` | N frames flat out, then ms a frame. |
| `gpu N` | (`NDS_DUMP_GL` builds) DS RESOLUTION at N: the GPU renderer, or `gpu 1` back to the software one. `shot` then writes its 1x copies (a drawn frame late), `ffmode` the composed window. |
| `gpushot FILE` | (`NDS_DUMP_GL` builds) The GPU path's last window at its scale: the screen, or with `wide` on EXPAND's whole view. |
| `call FN [A0..A3]` | The game's function FN (Thumb: odd) from the field's main loop next frame; prints r0. |
| `callnow FN [A0..A3]` | FN (Thumb: odd) run on the ARM9 right away, from wherever the frame left it: for games `pk_nds_call` has no hook for (Mystery Dungeon). Registers and pipeline saved (System mode for the call, IRQs left on: cart reads need them), LR a `b .` trap in the hook's spare ITCM (0x01FFDFF0, put back after); frames until it returns (at most 60); prints r0. Not with `--jit`. |
| `action N [A0..A3]` | One of `pk_nds_call`'s jobs (1 = PC, 2 = FLY's checks, 3 = FLY, 4 = the bag on a Pokémon, 5 = TRADE EVOLUTIONS on Platinum / HG / SS: `5 MODE|SLOT<<8 0 PERSONALITY COUNT`, 0 = each slot's target, 1 = evolve; the Gen 5 games' FLY takes the party slot and the zone) and its results. |
| `hmfree 0\|1` | NO HMS NEEDED's hooks in (1) or out from the next frame (Platinum / HG / SS, `pk_nds_call_hm_free_frame`). |
| `itemfx HEAL HEALDIV REVIVE STATUS PP PPALL` | Gen 5's USE effect for the next `action 4` (the bag on a Pokémon: `DsBag.kt` sets it in the app). |
| `script FILE` / `scriptgo FILE` | A field script (the game's bytecode) run as the PC job runs its own; `scriptgo` returns once it has started. |
| `itcm32 ADDR V` | A word into the hook's spare ITCM (an argument a call points at). |
| `itcmkeep FILE ADDR` | A hack's own ITCM bytes from ADDR (the whole FILE), put back after every job and over a loaded state as the app does (`pk_nds_call_keep_itcm`: Boundless Black 2's); `itcmkeep - 0` forgets them. |
| `kitarm9 SIZE OFFSET` | A Boundless Black 2 build the native check has no row for, by its header's ARM9 size and offset, as the app hands over one from a kit or read off the cart (`pk_nds_field_set_kit_arm9`); `kitarm9 0 0` forgets it. |
| `watch LO HI [r\|w\|rw] [N]`, `watch off` | The game's own reads / writes of main RAM in [LO, HI) (at most N, default 20), each with the ARM9's PC, LR, r0-r5 and SP; `WATCH_STACK=N` in the environment adds N stack words (the callers' return addresses). The interpreter only: run without `--jit`. How Black's PC and FLY were traced. |
| `expshare MODE MASK` | EXP SHARE from now on as the app runs it (`pk_nds_exp_share_tick`, after every frame): MODE 0 off / 1 SPLIT / 2 FULL EXP, MASK the party slots (Gen 4's US carts). |
| `levelcap N` | LEVEL CAP from now on as the app runs it (`pk_nds_level_cap_tick`, after every frame): N 1..99, 0 = none; a line each time the cap goes into the battle's code or comes out (Platinum, HG / SS, Black / White / Black 2 / White 2, the US carts). |
| `alwayscatch 1/0` | ALWAYS CATCH from now on as the app runs it (`pk_nds_always_catch_tick`, after every frame): every ball thrown at a wild Pokémon catches it; a line each time the patch goes into the battle's code or comes out (Platinum, HeartGold / SoulSilver, Black / White / Black 2 / White 2, the US carts). |
| `lowhpquiet 1/0` | LOW HP BEEP off from now on as the app runs it (`pk_nds_low_hp_quiet_tick`, after every frame): no low-HP sound in a battle; a line each time the patch goes into the battle's code or comes out (Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2). |
| `easyfishing 1/0` | EASY FISHING from now on as the app runs it (`pk_nds_easy_fishing_tick`, after every frame): every cast gets a bite where something can be fished; a line each time the patch goes into the field's code or comes out (Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2). |
| `pen X Y` / `pen up` | The stylus put down at (X, Y) and left there for the commands after it, or lifted (`touch` is a tap). |
| `fieldpoisonquiet 1/0` | FIELD POISON off from now on as the app runs it (`pk_nds_field_poison_quiet_tick`, after every frame): a poisoned party loses no HP walking; a line each time the patch goes into the field's code or comes out (Platinum US rev 1, HeartGold / SoulSilver US). |
| `taskqueue 0/1` | Gen 4's task queue fix (`pk_nds_task_queue_tick`), on from the start as in the app; `0` before the game's code is up runs the game as it is. A line when it goes in. |
| `wildpin FILE` / `wildpin off` | WILD PIN as the app hands it over (`WildPin.Pin.toNative`): FILE holds `zone first species min max` then, on a Gen 5 cart, the cart's slot words (`species \| min << 16 \| max << 24`), or on a Gen 4 cart `map -1 species min max` then `offset \| width << 16 \| check << 24`, `orig`, `value` triples over the map's loaded table; prints `wildpin: state N` as it goes in (2), ends at a wild battle (3) or is refused (4) |
| `wildoff 1/0`, `battles` | WILD ENCOUNTERS OFF / back on, and the battles started since. |
| `music SECONDS FILE.wav` | STEADY's copy (`pk_nds_music`) begun from the game as it is, run alone; its audio, its cost a frame and the longest stall (`MUSIC_DEBUG=1` prints the ARM7 / IPC state and the sounding channels). |
| `steady G FILE.wav` / `steady off` | From here on, the app's STEADY as EmulatorEngine runs it at G game frames a refresh (a copy for each song once its player settles, taken again when it changes; `STEADY_DEBUG=1` prints the copy's state), its audio written at `steady off`; `steady 0` records the game's own audio instead. Run a script both ways and compare. |
| `dump7 ADDR LEN FILE` | LEN bytes of the ARM7's bus from ADDR (its WRAM and code). |
| `livewav SECONDS FILE.wav` | The game's own audio over that many frames. |
| `frame`, `echo TEXT` | The frame count; a line to stdout. |

## Fixtures

`test-fixtures/resources/fixtures/platinum`, `platinum_battle`, `heartgold`, the `black*` and the `white*` ones (Black 2's and White 2's too) were made with it; each `README.txt` says
from which ROM, save and boot sequence. Their `mainram.bin` keeps only the ranges the readers use (zeros elsewhere), so
the files stay small in git.
