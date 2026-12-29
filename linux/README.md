# PokeDaisy Linux

`pokedaisy-linux` is an SDL2 frontend for the PokeDaisy libretro cores. It links no emulator: it loads the core for
the ROM from its own folder. It uses `pokedaisy_gba_libretro.so` for `.gba` (armGBA, `libretro/armgba/`),
`pokedaisy_gbc_libretro.so` for `.gb` / `.gbc` (mGBA, `libretro/`), or `pokedaisy_ds_libretro.so` for `.nds`
(DSperate, `linux/libretro-ds/`), and shows what the core draws. A package can put a second DS core beside it,
`pokedaisy_ds_melonds_libretro.so` (`package.py --core`): the host's `DS CORE` row then picks between the two. The release packages have
both (`linux/ds-core/`, the app's melonDS engine with EXPAND): aarch64 starts on the plain one, a new x86_64 setup on melonDS, and an
x86_64 one from before it was in the package stays on DSperate, since neither core reads the other's save states. So the companion,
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
# The releases' plain DS core (DSperate); linux/ds-core builds their second one, the app's melonDS engine with EXPAND.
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
The game list's TOOLS (SAVE EDITOR, TRADE SAVES, PAL PARK, POKé TRANSFER) and a game's IMPORT SAVE write saves only
with no game open, only over a save that is still what they read (else they ask you to open it again), each backed up
into the same pokedaisy-backups folder first (no backup, no write), and two saves that go together (a trade) are both
written or neither.
States are DATA/states/ROM.ss on the GB/GBC and DS cores and ROM.armgba.ss on the armGBA core: the two can't read each
other's. A DS game played on the second DS core keeps ROM.melon.ss instead, since neither DS core reads the other's. The companion's STATES tab (the shared UI, on the GB and GBA cores) reads slot 0 from that file and slots 1-9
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

## Two screens

`dual_detect()` in `main.c` looks for a second screen: a known two-screen handheld (its device tree / DMI name), or a
handheld start (`POCKET_FULLSCREEN`, KMSDRM) with two displays of one size, uses it at once; a desktop's second monitor
waits for SINGLE SCREEN to be turned off (`single_screen` is in `host.ini` only once picked). The second window's title
is "PokeDaisy Secondary": ROCKNIX's sway sends a window named that way to the lower panel. The core draws the companion
on a canvas of its own (`PD_ENV_DUAL_SCREEN`, `PD_ENV_SET_SECOND_SCREEN` in `pd_env.h`); its size is `pd_second_canvas()`.
Under KMSDRM a finger names no window, so `touch_is_second()` tells the panels' touch devices apart by their place in
`/sys`. The log lists the displays found.

On a device's own two screens under a window manager (Desktop Mode on the Thor) both windows start fullscreen until the player
picks FULLSCREEN themselves (`fullscreen_picked` in `host.ini`): Wayland lets no program place an ordinary window, and KWin opens
both on the same screen, while a fullscreen window names its screen. F11 makes the second window again for the same reason.
Tried with `kwin_wayland --virtual --output-count 2`.

- `POCKET_SECOND_SCREEN=below|right`: one window across both panels, the game in the first half (BananaOS's SDL on the
  RG DS; its launcher looks for this name in the binary before it trusts a build with both screens, so keep it).
- `POCKET_DUAL_SCREEN=1|0`, `POCKET_SECOND_DISPLAY=0|1`, `POCKET_SECOND_TOUCH=<part of the /sys path>`: overrides.
- Tests: `POCKET_SECOND_WINDOW=WxH`, `--shot2 FILE` (the second screen), `POCKET_MOUSE2="TICK:X:Y:c"` (its pixels; `p` goes down and stays, nothing moves, `r` lets go, `u` / `d` turn the wheel),
  `POCKET_FINGER="TICK:X:Y"` (thousandths of the touch screen). `linux-dual-screen-test` (`test_dual_screen.py`) runs the
  library and a GB, GBA and DS diagnostic on two windows and on one split window.

ArmadaOS's Game Mode (gamescope, on the AYN Thor and others) shows one window on one panel and lends the other as a DRM
lease. `second_panel.c` asks for it, draws the second screen's picture on it and reads its touch screen, with no library;
refused, the host stays on one screen. Its log lines start with "Second panel:". How and why:
`docs/plans/desktop-parity.md`'s "The lower panel in ArmadaOS's Game Mode".

- `POCKET_SECOND_TURN=0|90|180|270` turns the picture (and the touches) when the kernel's "panel orientation" is wrong;
  `POCKET_SECOND_TOUCH` also takes a device file or a part of the device's name there; `POCKET_DUAL_SCREEN=0` never asks.
- `linux-second-panel-test` (`test_second_panel.py`) runs the program against a stand-in gamescope and a stand-in kernel
  (`test_panel_shim.c`, preloaded).
- It needs the kernel's DRM headers to build (`linux-libc-dev`; on Debian `libdrm-dev`). Without them CMake warns and the
  program has no panel support; `scripts/ci/linux_aarch64.sh` fails then.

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

`POCKET_MOUSE="TICK:X:Y:c"` clicks in window pixels (`:r` a right press, let go at the next entry: in place it's a click). Never point `--data` at your real saves.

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
The package carries the port's art for the firmware's game list (`cover.png` at 640x480, `screenshot.png`, PortMaster's
`gameinfo.xml` and `port.json`): PokeDaisy's own flower, page and font, never a game's art. `linux/portmaster/make_art.py`
draws the cover; the screenshot is the game list (the library) over made-up games with no covers, taken
headless with `POCKET_WINDOW=640x480` and `--shot` (no real game's name or art).

The package follows PortMaster's packaging rules (portmaster.games/contribute/porting/packaging/ and PortMaster-New's
`AGENTS.md`): its wiki README is `linux/portmaster/README.md` (`pokedaisy/README.md` in the package, `pokedaisy.md` once PortMaster's build installs it), every license
sits flat in `pokedaisy/licenses/` as `LICENSE.<component>.txt`, and `PokeDaisy.sh` keeps to PortMaster's usual launcher
(`pm_platform_helper`, `pm_finish`, the binary's run bit set again at start), and the binaries ship without debug info
(`package.py` runs `llvm-strip --strip-debug`, or `$STRIP`). PortMaster's Discord bot checks a package with `/checkport`
(pmcheck): its notes ask for a one-line comment on every launcher line PortMaster's template doesn't have. Their hard rules want one legitimate way to
get the games named (the README and port.json say: dump your own cartridge), and send ports for actively marketed brands
to Multiverse, so PokeDaisy goes to `PortsMaster-MV/PortMaster-MV-New` (beside their other Pokemon ports), which keeps
ports the same way as PortMaster-New. `--portmaster-source` writes the port the way those repositories keep it, for a
pull request there: a `pokedaisy/` folder holding `port.json`, `README.md`, `gameinfo.xml`, the pictures and
`PokeDaisy.sh` (not executable, their convention) beside the port's own `pokedaisy/` folder, no zip. Copy it to
`ports/pokedaisy/` in a checkout and run their `python3 tools/build_release.py --do-check` (it needs
`releases/manifest.json`, `ports.json` and `ports_status.json` from that repository's latest release). They review a pull
request only once the port has been tested in a post of its own in their Discord's #testing-threads (the wiki still says
#testing-n-dev) on AmberELEC, dArkOS, muOS, ROCKNIX (Libmali and Panfrost) and Knulli, and the pull request's checklist
asks for a device at each of 480x320, 640x480, 720x720 and a larger screen (1280x720 or so).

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
# The second DS core: the same melonDS engine, for the host's DS CORE row (real EXPAND). C++20, so a newer GCC than the
# TrimUI SDK's 8.3, and its zlib built for aarch64 here: the cross sysroot has none.
cmake -S third_party/zlib -B build/zlib-arm -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=aarch64 \
  -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
  -DCMAKE_INSTALL_PREFIX=$PWD/build/zlib-arm/prefix
cmake --build build/zlib-arm -j2 && cmake --install build/zlib-arm
cmake -S linux/ds-core -B build/ds-melon-arm -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc -DCMAKE_CXX_COMPILER=aarch64-linux-gnu-g++ \
  -DZLIB_LIBRARY_RELEASE=$PWD/build/zlib-arm/prefix/lib/libz.a -DZLIB_INCLUDE_DIR=$PWD/build/zlib-arm/prefix/include \
  "-DCMAKE_MODULE_LINKER_FLAGS=-static-libstdc++ -static-libgcc"
cmake --build build/ds-melon-arm --target pokedaisy_ds_libretro
cp build/ds-melon-arm/pokedaisy_ds_libretro.so build/ds-melon-arm/pokedaisy_ds_melonds_libretro.so
python3 linux/package.py linux/build-arm/pokedaisy-linux /new/package-output --ds-engine dsperate \
  --core build/gba-arm/pokedaisy_gba_libretro.so --core build/gbc-arm/pokedaisy_gbc_libretro.so --core build/ds-arm/pokedaisy_ds_libretro.so \
  --core build/ds-melon-arm/pokedaisy_ds_melonds_libretro.so
```

The aarch64 cores target glibc 2.33 (the Brick) and newer; the armGBA one on any aarch64 glibc from 2.17
(`libretro/armgba/glibc_compat.*`). CI fails an aarch64 core that needs more than 2.33. A melonDS DS core built for
aarch64 (a package of your own) can't be: glibc 2.34 folded libpthread into libc, so on a firmware with an older one the
host opens the game on DSperate and says so. The x86_64 program and its cores need glibc 2.35. Both packages' plain
DS core is DSperate, with `linux/ds-core`'s melonDS beside it.

The package uses firmware-provided SDL2 and C libraries, with no replacement
system libraries or root operations. The optional launch.sh sets fullscreen
and the explicit raw TrimUI fallback, passes quoted ROM arguments, and keeps
a bounded log. Put the extracted package in a separately named NextUI Tools
pak if your firmware supports that launcher convention. Direct command-line
launch works without NextUI; the binary never invokes firmware power helpers.

On the Brick (Cortex-A53) the packaged cores run FireRed at 4.2 ms a frame (armGBA) and 7.3 ms (mGBA). The
executable has run under QEMU with SDL's offscreen driver. Physical TrimUI testing still needs to check
controls, readable display, audio, in-game saves, state load, exit and firmware power behavior there.

## Game kits

`.pdkit` files in `DATA/kits/` (the host makes the folder; RetroArch: `pokedaisy/kits/` in the system or saves folder) are
read by the GBA cores as a game starts: `kit_files.c` opens the zip with the app's caps, `3ds/core/pd_kit.c` reads its
`kit.toml`, `kit_setup` in `libretro/pd_libretro.c` puts it over the game. GBA kits only; what's left out is in
`docs/plans/game-kits.md`. Tests: `kit-files` (ctest) and `make -C 3ds test-kit ROM_DIR=<dir> SAN=1`.

## Cloud sync

The app's CLOUD SYNC (docs/DEVELOPMENT.md's "Cloud sync") on this host and on Windows: `cloud.c` is the app's cloud
client (CloudAuth, FirebaseCloudApi, CloudSync, SyncState) ported to C over the same REST calls, `cloud_plan.c` its rule
(SyncPlanner, SaveFacts; `linux-cloud-test` runs SyncPlannerTest's cases), `cloud_http.c` the requests (Linux: the
system's `curl`, the URL, headers and any text body on its stdin, never its command line; Windows: WinHTTP) and
`cloud_host.c` the worker thread and the pages. Off by default, like the app's `FeatureFlags.cloudSync`: build with
`-DPOCKET_CLOUD=ON` and the project's keys (`-DPOCKET_CLOUD_API_KEY=... -DPOCKET_CLOUD_PROJECT=... -DPOCKET_CLOUD_BUCKET=...`,
build secrets, never committed); without them there is no CLOUD SYNC row. Sign-in is USE A CODE only (approved on
pokedaisy.com/link or another device's ADD A DEVICE); the device registers as platform `linux` / `windows`. The session
is DATA/cloud/session (mode 0600; DPAPI-encrypted on Windows), each account's baselines DATA/cloud/<uid>/state.json, ROM
keys (the ROM's SHA-1, the one inside a .zip) DATA/cloud/keys.tsv. A save is written only after `save_backup`'s copy in
the saves folder's pokedaisy-backups. Not synced: `--save FILE`, GameCube memory cards, PC games and the opt-in
DSperate build's `.nds` loop (its own event loop). As a game closes, its RetroAchievements (`ra.c`'s `pd_ra_game_set`,
while the set is still loaded) go up beside its save when they changed (`cloud_put_achievements`, the app's
CloudAchievements).

`pokedaisy-cloud-cli DATA link|status|confirm|sync|keep-local|keep-cloud|lease|hold|drop|heads|signout|achievements` drives the same
client from a shell. The private cloud repo's end-to-end test runs it against the Firebase emulators
(`PD_CLOUD_CLI=<path> npm run test:e2e`: sign-in by code, upload, download, conflicts both ways, the lease); the `POCKET_CLOUD_*`
environment variables (API key, project, bucket, and each service's base URL) point it there.

## ScreenScraper

`screenscraper.c` is the app's `ScreenScraperClient.kt` in C: the requests' addresses and what the answers mean, with no
network or files of its own; `library.c`'s worker thread makes them one at a time through `curl`, the address (it
carries both logins) in a config file only the user can read. The player's account is `DATA/screenscraper.txt` (0600,
the password not as typed: `secret_file.c`, DPAPI on Windows, elsewhere a key in `~/.config/pokedaisy/`),
facts and boxes `DATA/media/`. Every request needs the app's own developer login, a build secret: `screenscraper.cmake`
takes it from `SCREENSCRAPER_DEV_ID` / `SCREENSCRAPER_DEV_PASSWORD`, else `local.properties`, else the release Mac's
`build-secrets.properties`; without one there is no SCREENSCRAPER row. A build in a container has to be given the two
variables. `linux-screenscraper-test` checks the reading, `test_screenscraper.py` the host against a stand-in API
(`POCKET_SS_URL`).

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

A package that carries both DS cores shows `DS CORE` in a DS game's menu (`DSPERATE` or `MELONDS`): the choice is kept
in `host.ini` (`ds_core=`) and the next DS game opens on it. Save states don't cross cores (melonDS's are
`DATA/states/ROM.melon.ss`), and where the melonDS core can't load, the game opens on DSperate with a notice.

The older opt-in DSperate experiment is still available with `-DPOCKET_DSPERATE=ON`. See
[dsperate/README.md](dsperate/README.md) for that backend's build and save paths.
