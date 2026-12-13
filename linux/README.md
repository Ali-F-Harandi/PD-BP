# PokeDaisy Linux

`pokedaisy-linux` is an SDL2 frontend for the PokeDaisy libretro cores. It links no emulator: it loads the core for
the ROM from its own folder. It uses `pokedaisy_gba_libretro.so` for `.gba` (armGBA, `libretro/armgba/`),
`pokedaisy_gbc_libretro.so` for `.gb` / `.gbc` (mGBA, `libretro/`), or `pokedaisy_ds_libretro.so` for `.nds`
(DSperate, `linux/libretro-ds/`, in the releases; `linux/ds-core/` builds the app's melonDS engine with EXPAND instead,
on x86_64, for a build of your own), and shows what the core draws. So the companion,
the HUD, the quick menu (PC, FLY, TAKE OFF, FLASH, REPEL, BIKE, WILD ENCOUNTERS), EXPAND, ZOOM and every companion setting are the cores'
own, the same as on any other frontend, and a change to them reaches this executable with the next core build.

The host owns what a frontend owns: input, sound, pacing, the battery save and its backups, save states,
fast-forward, rewind, the LCD mask and the game list.

The step-by-step install guide for players is [INSTALL.md](INSTALL.md), in every language the app has: [日本語](INSTALL.ja.md),
[한국어](INSTALL.ko.md), [Français](INSTALL.fr.md), [Deutsch](INSTALL.de.md), [Italiano](INSTALL.it.md),
[Español](INSTALL.es.md), [Português (Brasil)](INSTALL.pt-br.md), [Português (Portugal)](INSTALL.pt.md). It's made from the
manual's `docs/manual/linux-install.md` and its translations (also on pokedaisy.com/docs/linux-install/) by
`website/scripts/install-guides.mjs`: edit the manual, then run that.

## Native build

Requires C11, CMake 3.18+, SDL2 development headers / library, libdl, Python 3 for tests. Put the cores beside the binary, or point `POCKET_CORE_DIR` at them.
On Ubuntu 22.04:

```
sudo apt-get install cmake build-essential libsdl2-dev zlib1g-dev python3
git submodule update --init third_party/mgba third_party/armgba third_party/zlib third_party/melonds
git submodule update --init --recursive third_party/dsperate-lr
cmake -S libretro -B build/gbc -DCMAKE_BUILD_TYPE=Release && cmake --build build/gbc --target pokedaisy_gbc_libretro
cmake -S libretro/armgba -B build/gba -DCMAKE_BUILD_TYPE=Release && cmake --build build/gba --target pokedaisy_gba_libretro
# The releases' DS core (DSperate); on x86_64, linux/ds-core builds the app's melonDS engine with EXPAND instead.
cmake -S linux/libretro-ds -B build/ds -DCMAKE_BUILD_TYPE=Release && cmake --build build/ds --target pokedaisy_ds_libretro
mkdir -p build/cores
cp build/gbc/pokedaisy_gbc_libretro.so build/gba/pokedaisy_gba_libretro.so build/ds/pokedaisy_ds_libretro.so build/cores/
cmake -S linux -B linux/build -DCMAKE_BUILD_TYPE=Release -DPOCKET_TEST_CORES=$PWD/build/cores
cmake --build linux/build -j2
ctest --test-dir linux/build --output-on-failure
POCKET_CORE_DIR=build/cores linux/build/pokedaisy-linux --data /your/test-directory /your/game.gba
```

Without a ROM argument, choose a `.gb`, `.gbc`, `.gba` or `.nds`, or a `.zip` with one inside, from DATA/roms and the folders `POCKET_ROM_DIRS` names
(colon-separated; the PortMaster launcher passes the firmware's `gba`, `gb`, `gbc` and `nds` folders where they exist, at the roms root or in its `ROMS` folder as on muOS). The host creates DATA/saves and
DATA/states. Before a game opens its battery save is backed up into DATA/saves/pokedaisy-backups (a new copy only
when it changed, the newest 10 kept; with `--save FILE`, DATA/backups); a save that can't be backed up keeps the game
closed. The save is DATA/saves/COMPLETE-ROM-FILENAME.sav, or, when there is none, a save named after the ROM
without its extension, the way other emulators make them (`pokeblack2.nds` reads `pokeblack2.sav`), or with SHARED SAVES
the firmware's emulators' (`shared_save.h`), the raw battery
save, read into the core when the game
opens and written back (to a temporary file, then renamed) within two seconds of the game changing it and on quit.
States are DATA/states/ROM.ss on the GB/GBC and DS cores and ROM.armgba.ss on the armGBA core: the two can't read each
other's. The companion's STATES tab (the shared UI, on the GB and GBA cores) reads slot 0 from that file and slots 1-9
from ROM[.armgba].N.ss beside it, and writes a 120x80 `<state>.thumb` picture from the game's own frame for each save from the tab;
UNDO SAVE and UNDO LOAD keep `<slot 0 state>.undosave` / `.undoload`, as the 3DS port does. The host's hotkeys and
menu use slot 0 only. The companion's settings are the core's, in DATA/saves/pokedaisy/settings.ini (an older DATA/settings.ini is
copied there once). The host's own are DATA/host.ini.

## Controls and display

Keyboard: arrows, Z=A, X=B, Enter=Start, Backspace=Select, Q/E=L/R, 1/2=L2/R2, Tab=X, F=Y, Space=fast-forward
(held), R=rewind (held), F2=save state, F4=load state, Escape=the host menu. The core's own controls work as on any
frontend: X opens the companion, L3 the quick menu (each can be rebound in the companion's SETTINGS; on a keyboard,
F, the Y key, still opens the quick menu). In the companion a mouse click presses the tab, gear, row or button under it,
and the wheel scrolls the list under the pointer (`pd_ui_touch` / `pd_ui_wheel`, fed by the core's pointer and mouse
devices).

START+SELECT (or the controller's Guide / Menu button, or Escape) opens the host menu over the game: RESUME, SAVE
STATE, LOAD STATE (both slot 0; the companion's STATES tab has ten slots), SETTINGS (the companion's full SETTINGS page,
where the host's own rows are, from PD_ENV_FRONT_ROWS), HOTKEYS, REWIND (keeps the last ~20 s
while on, in a 32 MB budget: `POCKET_REWIND_MB`), FF SPEED (MAX, or 2x to 8x), LCD FILTER, FULLSCREEN, A/B BUTTONS
(NORMAL / SWAPPED: devices disagree on which physical button SDL calls A; SWAPPED trades A with B and X with Y on
controllers) and QUIT (QUIT TO GAME LIST when the game came from the list).
Fast-forward is the FAST FORWARD hotkey's, while it is held. `POCKET_MENU_COMBO=off` reserves START+SELECT for PortMaster's exit without opening the host menu. The game pauses while it is open. A mouse click picks the row under it and the wheel moves the highlight, on the menu and its pages; the click is carried by the overlay's own 320x240 canvas (`overlay_point`, `pd_menu_touch_canvas`), so it follows the window's scale and letterbox.

Hold SELECT and press R2 to fast-forward, or L2 to rewind when enabled. A plain SELECT tap reaches the game
on release. In HOTKEYS you can rebind FAST FORWARD, REWIND, SAVE STATE and LOAD STATE (save and load start off).
Pick a row, then press a shoulder, stick click, X, Y or a reported paddle. B cancels and SELECT clears the action.
The MODIFIER row is shared by all cores. It accepts START and the same buttons as action bindings. Press SELECT
in that row to choose SELECT or toggle the modifier off. With the modifier off, hotkeys use single buttons.
Bindings are stored in DATA/host.ini. Fast-forward plays its sound sped up.

`F11` switches between fullscreen and the window, in a game or in the game list. The menu's `FULLSCREEN` row does the
same, and `KEYBOARD` can give it another key. The window goes back to the size it had; it fills the screen without
changing the display's mode, so the desktop's resolution and refresh rate stay as they are.

SDL GameController mappings take priority. The right face button acts as game A; the bottom button acts as game B.
A controller can be plugged in or pulled out while the game runs: the first one SDL has a mapping for is used, from
SDL's own database, `DATA/gamecontrollerdb.txt` (the community file's format) or `SDL_GAMECONTROLLERCONFIG` (which
PortMaster sets for the device it runs on). An unmapped device is named in the log with its GUID, to write it a
mapping. It is otherwise ignored unless you explicitly set `POCKET_RAW_TRIMUI=1`, which enables the TrimUI raw button
layout.

`POCKET_FULLSCREEN=1` uses SDL's current display mode. The host tells the core the screen's size (its
`pokedaisy_panel` option), so the core picks its canvas for that screen (EXPAND at the game's whole scale, each ZOOM
step one whole scale further out, the
companion at the largest whole scale keeping 320x240: 320x240 on 640x480, 426x240 on 1280x720, 341x256 on 1024x768,
480x270 on 1920x1080, the DS core's companion too), and the host shows the frame at the largest whole scale that
fits, centred. `POCKET_WINDOW=WxH` opens the window at a device's panel size instead (1280x800, 1280x720, 640x480,
720x720 ...), to try a layout on a desktop. The screen paces the game when it runs at 58-62 Hz and presents wait for
it, else a timer does; the sound is resampled a little faster or slower to keep up. Audio-device failure is logged
and leaves silent gameplay available; the device is reopened when it comes back. `POCKET_PERF=1` logs frame timings
every 5 s. `POCKET_KEYS="TICK:KEY[:HOLD],..."` presses keys by loop tick, for tests (`test_host.py`).

## Looking at the companion

`python3 3ds/tools/desktop_preview.py` (after `make -C 3ds build/pd_preview`) draws the companion from RAM fixtures at the
size the host gives it on twelve screens, from a 640x480 handheld through the Steam Deck to 4K and an ultrawide, both
fonts: `3ds/build/desktop-shots/index.html`. `docs/plans/linux-ui-parity.md` is the plan for matching the Android app.

On a Mac the host and the GB core build as above (cmake needs `-DCMAKE_POLICY_VERSION_MINIMUM=3.5`; on macOS the core
links without the ELF version script). The armGBA core doesn't load a ROM on Apple silicon, but the GB core is mGBA and
plays GBA games too: link `build/gbc/pokedaisy_gbc_libretro.dylib` into a folder as both `pokedaisy_gbc_libretro.so` and
`pokedaisy_gba_libretro.so`, then run the real game headless with a copy of a save and scripted keys (lower-case names):

```
SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy SDL_RENDER_DRIVER=software POCKET_WINDOW=1280x800 POCKET_CORE_DIR=<that folder> \
  POCKET_KEYS="700:start:6,900:start:6,1100:a:6,1300:a:6,1500:b:6,1900:b:6,2100:x:6" \
  linux/build/pokedaisy-linux --data <a scratch folder> --frames 2300 --shot shot.png <rom>
```

`POCKET_MOUSE="TICK:X:Y:c"` clicks in window pixels (`:r` a right click). Never point `--data` at your real saves.

## PortMaster (ROCKNIX, Knulli, muOS ...)

`python3 linux/package.py --portmaster <aarch64 binary> <out>` lays the build
out as a PortMaster port: `PokeDaisy.sh` (`linux/portmaster/`, PortMaster's usual
launcher: its `control.txt`, the device's controller mapping, `gptokeyb` for the
exit hotkey) beside a `pokedaisy/` folder with the binary, the cores (`--core`), licenses and empty
`roms/`, `saves/` and `states/` once it has run. Copy both into the firmware's
`ports` folder and your games into `pokedaisy/roms/`. It fills the screen and
uses the firmware's own SDL2. CTest's `portmaster-launcher` runs the launcher
against a stand-in PortMaster (native builds). The package has been played from the Ports menu of a ROCKNIX
handheld (GKD 350H): the firmware's ROM folders in the game list, the host menu on MENU, A/B BUTTONS.
The package carries the port's art for the firmware's game list (`cover.png`, `screenshot.png`, `marquee.png`, PortMaster's
`gameinfo.xml` and `port.json`): PokeDaisy's own flower, page and font, never a game's art. `linux/portmaster/make_art.py`
draws the cover and marquee; the screenshot is the game list (the library) over made-up games with no covers, taken
headless with `POCKET_WINDOW=640x480` and `--shot` (no real game's name or art).

### dArkOS / ArkOS without the device

`python3 linux/handheld/check.py --package pokedaisy-portmaster-aarch64.zip` runs a PortMaster package in arm64 Docker
stand-ins of the RK3326 / RK3566 firmwares' userland (native on Apple silicon): dArkOS (Debian 13, glibc 2.41) and the
old ArkOS (Ubuntu 19.10, glibc 2.30, SDL 2.0.10, the oldest SDL we meet). The package's own `PokeDaisy.sh` runs in their
layout (PortMaster in `/opt/system/Tools/PortMaster`, games in `/roms`), then the diagnostic ROMs play through the port's
binary. `--build` swaps in this checkout's host (built on Debian 11, glibc 2.31). `--rom <game> --save <a copy of its save>`
also counts the instructions of a real game's frame under valgrind (FireRed / Emerald from a save reach the field with the
default `--keys`) and scales them to an R36S (Cortex-A35, 1.3 / 1.5 GHz) from the Brick's measured frames. SDL's own count
is left out: a stand-in renders in software, a device's GPU scales the picture. What it can't show: the Mali / KMS
display, rotated panels, the real buttons, sleep.

The host needs nothing past SDL 2.0.10: a newer call is looked up at run time (`texture_nearest`), since 1.6.2 died on
ArkOS's SDL at a game's start (`SDL_SetTextureScaleMode`, 2.0.12). CTest's `sdl-2010-symbols` (`test_sdl_symbols.py`) fails a host that imports
anything SDL 2.0.10 doesn't export (`handheld/sdl-2.0.10-symbols.txt`). Counted on 2026-11-24 (FireRed from a save, Route 20,
EXPAND and the HUD at 640x480): armGBA 2.9 M instructions a frame (~7-8 ms on an R36S), FireRed on mGBA 10.3 M (~12 ms),
Crystal on mGBA 3.4 M (~4 ms); the companion page pauses the game and costs ~0.4 M.

## TrimUI cross-build and launcher

The checksum-pinned toolchain is AArch64 GCC 8.3 with the TrimUI SDK sysroot.
It is a build target, not an assertion of firmware/device compatibility.

```
python3 linux/setup_trimui_sdk.py /absolute/path/trimui-sdk
export NEXTUI_TOOLCHAIN=/absolute/path/trimui-sdk/cross/x86_64-aarch64-nextui-linux-gnu
cmake -S linux -B linux/build-arm -DCMAKE_TOOLCHAIN_FILE=trimui-toolchain.cmake -DCMAKE_BUILD_TYPE=Release
cmake --build linux/build-arm -j2
cmake -S libretro -B build/gbc-arm -DCMAKE_TOOLCHAIN_FILE=$PWD/linux/trimui-toolchain.cmake -DCMAKE_BUILD_TYPE=Release
cmake --build build/gbc-arm --target pokedaisy_gbc_libretro
# armGBA needs a newer GCC than the TrimUI toolchain's 8.3: Ubuntu 22.04's gcc-aarch64-linux-gnu, as CI does.
cmake -S libretro/armgba -B build/gba-arm -DCMAKE_TOOLCHAIN_FILE=$PWD/libretro/aarch64.cmake -DCMAKE_BUILD_TYPE=Release
cmake --build build/gba-arm --target pokedaisy_gba_libretro
cmake -S linux/libretro-ds -B build/ds-arm -DCMAKE_TOOLCHAIN_FILE=$PWD/linux/trimui-toolchain.cmake -DCMAKE_BUILD_TYPE=Release -DBUILD_TESTING=OFF
cmake --build build/ds-arm --target pokedaisy_ds_libretro
python3 linux/package.py linux/build-arm/pokedaisy-linux /new/package-output --ds-engine dsperate \
  --core build/gba-arm/pokedaisy_gba_libretro.so --core build/gbc-arm/pokedaisy_gbc_libretro.so --core build/ds-arm/pokedaisy_ds_libretro.so
```

The aarch64 cores target glibc 2.33 (the Brick) and newer; the armGBA one on any aarch64 glibc from 2.17
(`libretro/armgba/glibc_compat.*`). CI fails an aarch64 core that needs more than 2.33. The x86_64 program and its
cores need glibc 2.35. Both packages' DS core is DSperate (`linux/ds-core` is the x86_64 melonDS one, not shipped yet).

The package uses firmware-provided SDL2 and C libraries, with no replacement
system libraries or root operations. The optional launch.sh sets fullscreen
and the explicit raw TrimUI fallback, passes quoted ROM arguments, and keeps
a bounded log. Put the extracted package in a separately named NextUI Tools
pak if your firmware supports that launcher convention. Direct command-line
launch works without NextUI; the binary never invokes firmware power helpers.

On the Brick (Cortex-A53) the packaged cores run FireRed at 4.2 ms a frame (armGBA) and 7.3 ms (mGBA). The
executable has run under QEMU with SDL's offscreen driver. Physical TrimUI testing still needs to check
controls, readable display, audio, in-game saves, state load, exit and firmware power behavior there.

## Tests and CI artifacts

CTest runs the save-mapping and error-injection tests, the package and PortMaster launcher checks and, with
`POCKET_TEST_CORES` set, `linux-host-test`: the real binary, headless, on original GB / GBA / DS diagnostic programs
(`make_diagnostic.py` and `dsperate/make_diagnostic.py`). The GB one writes a battery-save marker, which has to reach DATA/saves and be
backed up on the next run. The GBA and DS diagnostics fill their screens red and green. The test launches DS from
the game list, saves a state, and checks that L2 opens the Companion. Unsupported ROM extensions are refused. The diagnostics contain no commercial ROM or game data. The companion, HUD, quick menu
and EXPAND are the cores' and are tested there (`libretro/test/`, `libretro/armgba/README.md`).

The workflow builds and tests x86_64 (Ubuntu 22.04, so the package needs glibc 2.35 at most) and AArch64 (the host
under QEMU). Neither package carries Dolphin's GameCube core (players add it; `linux/fetch-dolphin.sh`
fetches the pinned build for a package of your own: `package.py --core .../dolphin_libretro.so`). It uploads the packages with the cores, license notices and source revisions. No private ROM, save, capture or extracted artwork is included in commits or install artifacts.

GPL-3.0, preserving Lidor Itzhari's attribution. Existing dependency/font notices
are in NOTICE and the packaged licenses (mGBA, and armGBA and zlib for the GBA core). DS builds additionally use DSperate.

## Nintendo DS

The bundled DS core starts in its One Screen layout. L2 opens the Companion and R2 switches screens by default.
L3 opens Quick Menu (holding L2 still does). With SELECT as the host modifier, SELECT + Y toggles stylus mode and SELECT + D-pad/A
moves or taps the stylus. DS host actions can be rebound separately in HOTKEYS (SELECT + R2 / L2 by default; with
the modifier off they move to R3 / L3, since bare R2 / L2 belong to the core). Companion Settings → HUD opens the shared HUD
page (on or off, LOOK, SIZE and each part), as on the GB and GBA cores. MINIMAL HUD hides the party cards.

To bring over an existing DS battery save, copy its raw save data to `DATA/saves/<game>.nds.sav`, or to
`DATA/saves/<game>.sav` (a save named without the ROM extension is found too), or pass its path with `--save`.

The older opt-in DSperate experiment is still available with `-DPOCKET_DSPERATE=ON`. See
[dsperate/README.md](dsperate/README.md) for that backend's build and save paths.
