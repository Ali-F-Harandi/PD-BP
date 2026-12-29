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

**The left stick** is the D-pad too in the menus and in every game but a 3DS one, where it's the Circle Pad alone (`pd_stick.h`, `game_held`): Ultra Sun
calls a ride with the D-pad, so walking called one at every step (Discord, a Steam Deck). The arrow keys still do both there: a keyboard has no stick.

**FF's frames a picture** (`pd_ff.h`, `test_ff.c`): the FF SPEED asked for, whether or not it fits one refresh, by the last
frame's cost (`emuMs`); MAX is what fits. Only a frame that fills a refresh alone (a DS game on the Switch) gets no second one.
Don't cap FF SPEED at what fits: with vsync (every Linux build at 60 Hz) two 9 ms frames take two refreshes, so 1x again
(1.7.2-beta.2 to beta.6: FF did nothing on an RG34XXSP, and was slower than GAME SPEED 2x on a Steam Deck).

**The DS touch panel's ring** (`PD_ENV_SET_TOUCH_PANEL`): the host rings a panel in white only when `active` is 1 (a panel over
the game: ONE SCREEN's floating one, PICTURE IN PICTURE). The DS core sends 2 for one beside the top screen (SIDE BY SIDE, STACKED,
LARGE + SMALL, the game's two-screen pages such as the bag): there the ring covered the top screen's edge.

**Game list CHEATS** (`library.c`): `cheatCursor` runs from -1 (ALL CHEATS) to `cheats_rows() - 1`; a DS game with a cart
code ends with IMPORT FILE, which reads a usrcheat.dat
through `usrcheat.h` (header only, the app's `UsrCheat.kt` in C; `linux-usrcheat-test`) and adds the codes OFF. A save
writes back only the entries it read, so `CHEAT_MAX` (256) must stay above what the app's own files hold.

**A tap in a DS layout, without a window** (the desktop melonDS core, `windows/ds-core`, builds on a Mac too): `POCKET_MOUSE="900:1104:445:c" PD_DS_TOUCH=1
POCKET_WINDOW=1280x720 POCKET_DS_CORE=melon POCKET_NO_VSYNC=1` with SDL's dummy drivers prints where the game's touch screen got the click, in seconds. A layout that
puts the touch screen over EXPAND's wide picture goes in `wide_touch_rect`: the stylus, the pointer and the HUD's own clicks all ask it.

**`ds-settings` (`linux/libretro-ds/test/settings.cpp`) only runs here**: CI has no RAM fixtures and skips it, so it went stale from
2026-11-29 to 2026-12-27 without anyone noticing. Run it after a change to the DS companion's settings, their pages or `pd_style.c`'s RETRO
colours. A row on the QUALITY OF LIFE or BATTLE page isn't in `order`: the test reaches it with `open_row` / `go_to_row`, never `ui.setting=`.

## The game list's folders, waits and pickers

- `host.ini` repeats `rom_dir=`, `rom_file=` and `also_look_in=` lines. An empty `rom_dir=` is DATA/roms, which stays in
  the list when the first folder is added. A file from 1.7.1 (one `rom_dir=`) reads as before.
- ALSO LOOK IN is Android's rule: the save folder's own copy wins, then a game's SAVE FOLDER, then these folders in order
  (`shared_save_path`, called only when there's no save of our own). Nothing new is ever put there. Cloud sync has to use
  the same path (`game_of` in cloud_host.c), or it downloads a second save that then wins.
- SAVE STATES reaches the cores through `PD_ENV_GET_STATES_DIR`; a core in another frontend keeps `states` beside the saves.
- Anything slow goes through `busy_run` (main.c; `host->run` in library.c): a job on a thread, a bar over the list as it
  last was. A job reads and writes files and memory only: no canvas, text, `say` or SDL window. A nested job just runs.
- `pick_any` opens the computer's file window, or `browse_modal` (browse.c) after a controller was last used and where
  there's none. New pickers go through it, never a browser of their own.
- A SETTINGS row with more than two choices opens a pick-list (`setting_choices`, `lib_choices` for the host's rows).
- MODERN's Japanese, Korean and Chinese are cut from Noto Sans CJK to the letters the menus have: after new CJK text run
  `gen_font_cjk.py`, `gen_tr.py`, then `linux/modern/gen_cjk_fonts.py`, or the letter falls back to a pixel one.

## The 3DS app's helpers in the desktop's GB / GBA cores

- `libretro/pd_libretro.c` builds twice: mGBA (Game Boy) and, with `PD_ARMGBA`, armGBA (GBA). A Game Boy-only helper has an
  empty stub on the armGBA side.
- Game Boy helpers are `3ds/core/pd_gb_patches.c`'s, shared with the 3DS, put in between two frames when a setting changes
  (`gb_options_sync`). EXP SHARE is the patch plus the participants byte written each frame. EXP SHARE's MODERN and LEVEL CAP
  aren't in the C code for the Game Boy.
- `pd_lr_write_memory` says no to an address it doesn't know, silently: a Game Boy write is C000-CFFF as it is or a tagged
  D000 bank. EXP SHARE did nothing in Crystal until C000 was let through, so check a new write by reading it back.
- SPEED ON SCREEN is drawn by the host (`PD_ENV_SET_SPEED_CHIP`), the only one who knows the speed. Every core sends its row.
- HIDE BATTLE MENU needs `dualOn`. `hideBattleMenuWaits` is the same game with one screen: the row says NEEDS TWO SCREENS.
  Settings files from before it worked hold `hidebattlemenu=0`, and are left alone.
- INFINITE HP fills the battler's HP in memory; the game's own HP box keeps the old number until it next redraws.
- Mac pacing: at 60 Hz the loop follows the screen's refresh, and `pd_pacing_waits` (`linux/pd_ff.h`) moves it to the timer when
  turns take over a refresh while the core has time to spare (3DS games at 40% on an M1, 1.7.2). `POCKET_PERF=1` says which one paces.
- Testing: `POCKET_NO_VSYNC=1` runs about ten times faster. Crystal's battles follow the clock, so the same keys don't play
  out the same twice.

**DISCORD STATUS** (`discord.c`, 2026-12-22): only the game's name goes out, never its place or a file's name; the manual
promises it. `library_status_name` is the one gate (a known game, a retail title, the player's RENAME; a DS cart that is
retail by its header alone doesn't count). The id in `discord.h` is an application of its own, apart from the
Discord bot's: renaming or deleting it changes or ends the status in every build out there. A socket file can outlive
Discord, so a refused connect is normal.

## ADD TO STEAM (`steam.c`), and what any shortcut must carry

- Steam reads `userdata/<account>/config/shortcuts.vdf` when it starts and writes it from memory when it closes: writing it while Steam runs
  loses the entry (and Game Mode is Steam, so there it can only say why not). It's asked twice, the second time right before the rename.
- The file is spliced, never rebuilt: every byte that isn't our entry stays. One that doesn't read to its end is refused, and Steam's file is
  copied into `DATA/steam-backups` first (ten kept). `linux-steam-test` cuts a file at every length and changes it midway.
- **A shortcut says `--data <the whole path>`**: without it the data folder is where the program was started, so ADD TO DESKTOP's entries (until
  1.7.3) opened a game on new, empty saves in the home folder. `test_steam.py` starts what the shortcut says from another folder.
- An entry is ours by PokeDaisy's own file name, the data folder and the game in its launch options, so a newer version's file updates it
  in place. Two games with one title need two numbers (`appid`): the artwork in `config/grid` goes by it.
- Not on a Mac (never tried with Steam there). `POKEDAISY_STEAM_DIR` names a Steam folder: tests always set it, this Mac has a real one.

## A game file opened from a file manager (`open_file.c`, `open_ask` in `main.c`)

- `--open FILE` (what OPEN GAME FILES registers) and SDL's drop event (Finder's double click, a file dropped on the window) both end in
  `openAsked`; only the game list starts it. A bare path stays what frontends and Steam use: that game alone, then the program ends.
- **One PokeDaisy a data folder**: two could play one game, and the last closed would write its save over the other's. `DATA/pokedaisy.lock`
  is held for the whole run, and a second `--open` leaves its path in `DATA/open-game.txt` and ends. Only `--open` starts hand over.
- The question over a running game opens the host menu's page by itself: `menu` was never set up then, so the frame that answers must put
  `menuOpen` back (it crashed or hung). `test_open_file.py` answers it every way.
- OPEN GAME FILES never takes a file type from another program: Windows gets a default only where there's none, Linux only a desktop entry.

**LINK PLAY on the computers** (a `.gba2` pair file, armGBA's own linked consoles; Android's is `helpers`): only the games, `linkOnly` in
`libretro/pd_libretro.c`. The companion, HUD and EXPAND know one console, so `haveGame` stays false, armGBA's picture goes to the frontend
as it is and each port reads its own buttons. Until 2026-12-27 the picture was blank (the capture holds 256x160) and ports 1 to 3 read 0. What a later
change would trip on: each game runs and draws on a thread of its own, so nothing global in the draw hook (`pd_agba_view.c` `line()`) before
the "not the view's machine" check, and armGBA's interpreter tables are filled with one do-nothing instruction before the threads run
(about 1 start in 30 crashed without it). The core hides armGBA's link options, so the host answers the layout by name in `GET_VARIABLE`:
two games side by side in a window wider than 3:2, else stacked (`linkSide`, `panel_follow`), told again only when that changes, so a layout picked with
R2 stays (armGBA's own button for it, reached only once FAST FORWARD isn't on R2, its default).
`libretro/test/link_play_test.c`, in `scripts/ci/libretro.sh`.
