# The Linux / Windows / Mac host and the libretro cores (linux/)

## Linux port (`linux/`)

`pokedaisy-linux` (`linux/main.c`) is an SDL2 **libretro frontend** for Linux desktops and handhelds (Steam Deck,
TrimUI, PortMaster): it links no emulator and loads the core for the ROM from beside itself - `pokedaisy_gba_libretro.so`
(`.gba`, armGBA, `libretro/armgba/`) or `pokedaisy_gbc_libretro.so` (`.gb` / `.gbc`, mGBA, `libretro/`; `POCKET_CORE_DIR` to
move them) - so the companion, HUD, quick menu, FLY / PC / REPEL / BIKE, WILD ENCOUNTERS and EXPAND are the cores' own and
never drift from them (the old host carried its own copy of each and fell behind; replaced 2026-11-10). The shared C
those cores build - `linux/hud.c`, `quick_menu.c`, `fly.c`, `field_items.c`, `wild.c`, `3ds/core/` (the 3DS port's companion,
so a companion change for 3DS shows in the cores too) - stays in `linux/`. The host tells the core the screen (its
`pokedaisy_panel` option, any `WxH`; the core picks its canvas: the companion, the DS core's too, at the largest whole scale that
leaves it 320x240, like Android's ~240-270 font pixels a screen; 341x256 for the DS without a panel) and shows the frame at a whole scale, and owns what a frontend
owns: input (keyboard, SDL controllers with hotplug and mappings from `DATA/gamecontrollerdb.txt` / `SDL_GAMECONTROLLERCONFIG`,
the TrimUI raw fallback, the HOTKEYS page's buttons, the touch screen / mouse as RETRO_DEVICE_POINTER), sound
(resampled to keep ~60 ms queued), pacing (the screen at 58-62 Hz, else a timer), the battery save (`DATA/saves/<rom>.sav`,
written back when it changes, backed up before a game opens: newest 10 distinct), states (`DATA/states/<rom>.ss`, armGBA's
`.armgba.ss`), fast-forward (sound sped up), rewind (deltas from the newest state in a byte budget, a state every few frames so a 20 MB DS state stays under ~1 ms a frame), the LCD mask and the game
list, with a host menu on START+SELECT / Guide / Escape (`DATA/host.ini`; its HOTKEYS page: FF / rewind / state buttons, `hk_*`). It answers the core's GET_THROTTLE_STATE so EXPAND
stays sharp in FF. When the host answers `PD_ENV_SET_PLAYBACK` (it does), the core draws the app's full companion
SETTINGS page (`host.fullSettings`, the rail) and its FF speed, volume, mute and REWIND rows set the host's own
(`host.ini`); a launcher that owns playback keeps the short list. `linux-host-test` (`test_host.py`, with `-DPOCKET_TEST_CORES=<dir>`) runs the real binary headless on the
diagnostic ROMs over both cores. `package.py --core` ships the cores beside the binary (`--portmaster`: the PortMaster layout).
CI (`.github/workflows/linux.yml`): x86_64 on Ubuntu 22.04 (glibc <= 2.35: SteamOS), AArch64 host + mGBA core on the TrimUI
toolchain (GCC 8.3), the armGBA core on Ubuntu 22.04's cross GCC (8.3 can't build it), every aarch64 core failing CI if it needs a
glibc past 2.33 (the Brick; `libretro/armgba/glibc_compat.*` pins armGBA's to 2.17). The DS experiment hook (`pd_ds_run`) is kept.

**DS on Linux** (opt-in, `-DPOCKET_DSPERATE=ON`; Keegan's, 2026-10-28; `linux/dsperate/README.md`): `.nds` games on the
DSperate core (`third_party/dsperate`, unmodified), its own event loop (`frontend.cpp`), a read-only Platinum USA rev 1
companion (`companion.cpp`, Gen4Reader.kt's rules), the shared quick menu and party HUD. It builds the app's
`pk_nds_field.cpp` as is - keep that file RAM-only (melonDS reads go in `pk_nds_field_gpu.cpp`). `data_gen.h` is scraped
from the Kotlin (Gen4Reader / Gen4TablesPlatinum / Gen4TownMapPlatinum / NdsArt / Gen4Dex ...) by `gen_data.py`: after
changing those, run it (`--check` fails in `.github/workflows/linux-ds-experiment.yml`). DSperate states carry the save;
loading one keeps the battery save in memory (`load_state_keeping_save`), like the GBA host.

**FF's frames a picture** (`pd_ff.h`, `test_ff.c`): the FF SPEED asked for, whether or not it fits one refresh, by the last
frame's cost (`emuMs`); MAX is what fits. Only a frame that fills a refresh alone (a DS game on the Switch) gets no second one.
Don't cap FF SPEED at what fits: with vsync (every Linux build at 60 Hz) two 9 ms frames take two refreshes, so 1x again
(1.7.2-beta.2 to beta.6: FF did nothing on an RG34XXSP, and was slower than GAME SPEED 2x on a Steam Deck).

**The DS touch panel's ring** (`PD_ENV_SET_TOUCH_PANEL`): the host rings a panel in white only when `active` is 1 (a panel over
the game: ONE SCREEN's floating one, PICTURE IN PICTURE). The DS core sends 2 for one beside the top screen (SIDE BY SIDE, STACKED,
LARGE + SMALL, the game's two-screen pages such as the bag): there the ring covered the top screen's edge.
