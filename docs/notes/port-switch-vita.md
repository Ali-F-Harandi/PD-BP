# Switch and PS Vita ports

## Switch homebrew (`switch/`, a preview from the next first beta; docs/plans/switch-port.md)

`pokedaisy.nro` (2026-11-30, the user's call: careful): the Linux host built with devkitA64 + libnx, its cores linked
in as one object each (`libretro/core_object.cmake`: only the entry points global, renamed `pd_gbc_retro_*` /
`pd_ds_retro_*`, plus the C++ library's instantiations; `linux/static_dl.h` stands in for `dlfcn.h`; `POCKET_STATIC_CORES`
/ `POCKET_STATIC_DS` / `POCKET_STATIC_DS_FALLBACK` build the same on Linux, which is how it's tested): mGBA for `.gb` /
`.gbc` / `.gba`, the app's melonDS DS engine for `.nds` with melonDS's ARM64 recompiler on libnx's code memory
(`switch/melonds/`: our ARMJIT_Global.cpp and checked copies of two melonDS files, the submodule untouched; fast memory's
misses through libnx's exception handler) plus the same engine without the recompiler (`pd_dsi_retro_*`): a start after one
that didn't get going (`DATA/ds-recompiler-starting`) steps down, fast memory off for that version (`ds-fastmem-off`), then
the build without the recompiler once (`pd_switch_ds_mode`), and L held takes that build; the main thread (emulation, drawing) on core 1 and melonDS's 3D thread
on core 2 (libnx puts a thread made without a core on core 0: `pd_switch_spread_cores`, `pk_nds_platform.cpp`); the clock service's boost while a DS game
runs (`switch_boost`, put back after docking), one folder `sdmc:/switch/pokedaisy/`, no network. On the console newlib's
`localtime()` is UTC (`switch_host.c` sets `TZ` from the console's zone), devkitPro's SDL sends the touch screen as finger
events only, and text is typed on the system keyboard (`pd_switch_keyboard`), never SDL's text input. **Its legal rules (the plan's list) are firm**: never Nintendo's keys, firmware,
system files or any decryption; `.nro` only, never an `.nsp` / forwarder; never a modding guide, link or exploit name
anywhere (site, manual, posts); players warned about bans and the user agreement; **no Switch emulator for testing or
CI** (they need `prod.keys`): headless Linux, then players' own consoles; our own name and icon, no Nintendo branding.
Public since 2026-11-30 (the user's call): `docs/manual/switch.md`, `legal.md`'s "The Nintendo Switch version", the site's
NINTENDO SWITCH card (`downloads.js`, a drawing of our own: `handheld`) and README; CI's `switch` job runs on tags and
`stage_files.sh` puts `pokedaisy.nro` in the release. Everything said about it keeps to the legal rules above. The `.nro`
is one file, so the game list's SETTINGS > LICENSES carries NOTICE and every licence's text inside it
(`linux/licenses.cmake`, devkitPro's libraries' texts in `switch/licenses/`): a library added to its link adds its text
there and its line to NOTICE.

**DS speed on the Switch** (a player's log, 2026-12-18, 1785 MHz): about 57 fps at `ORIGINAL` (core 16 ms) and 37 at `2x`
(core 25 ms), 0.7 ms of it in present, so the time is the DS core's. `pk_nds_gl_frame` draws the 1x copy and the last
frame's window (`Ahead`) before it reads either, one wait for the GPU a frame where there were two; a window at another
place is drawn when it's asked for. The log's `perf: DS RESOLUTION` line says where a frame's time went. melonDS's core
is built at `-O3` on the Switch. Neither has been timed on a console yet.

**DSperate on the Switch** (`POCKET_STATIC_DS_DSPERATE`, `pd_dsp_retro_*`): the host menu's `DS CORE`, melonDS the
default; its line in `host.ini` is `switch_ds_core` because every install already says `ds_core=dsperate`, and its states
end in `.dsperate.ss`. A start that doesn't get going leaves the same marker (`dsperate` in it) and puts `DS CORE` back.
Its ARM64 recompiler runs from the kind of code memory melonDS's does (`switch/dsperate/code_memory.cpp`): read and run at
one address, written at another, so `dsperate_switch.py` makes checked copies of the files that write code, takes x18 (a
register a system may keep for itself) out of its use, and leaves its fast memory out (that needs a mapping the console doesn't give).
No code memory: it interprets. A cart DSperate doesn't list (a hack or homebrew with a code of its own) has the save chip its save file
is the size of, and DSperate looks for a `.srm` only: `retro_load_game` hands it the host's `.sav`, or the chip came up blank and was
written over the player's save. A save the core gives no memory for is never written (`saveUnread`, on every core). **Its test runs on a PC**: `switch/dsperate/test` builds the recompiler for the PC, runs the
ARM64 code it makes one instruction at a time (`a64_run.cpp`, written from the instruction set, not from DSperate's
emitter), with the running address read-only and x18 filled with rubbish at each call, and compares pictures, sound and
memory with the interpreter's; give it a cart to test real games. `DS_JIT_STRICT=1` must match exactly; without it the
sound may come a little earlier or later, by DSperate's design. On a player's console
(2026-12-22, a heavy ROM hack, the CPU at 1785 MHz) it held 60 fps for almost 7 minutes, the core at 7.0 ms a frame on
average (4.1 to 10.0 over 5 s); melonDS took about 15 there. Its first run stopped where DSperate read the counter
`cntvct_el0`: the copies read `cntpct_el0`, as libnx does (a PC can't show this, so another use of the first stops the
build). Not timed yet at the console's own clock. A `test-runs.txt` with one run `env POCKET_DS_CORE=melon` and one
`env POCKET_DS_CORE=dsperate` times both.

**UPRIGHT SCREEN** (`hostSet.upright`, host.ini `upright=0|1|2`: off, left side up, right side up) is for a grip that
stands the console on its side: `upright_apply` (from `events()`, between two frames) turns `SPLIT_BELOW` on with
`splitTurn`, so both halves (720x640) are drawn as on a device whose two panels are one tall window, and only `split_draw`,
`split_fit` and `screen_at` know about the turn. Only in handheld mode (`pd_switch_handheld`): docked it's the usual
picture. While split, the fingers go through `finger_event`, not the Switch's own block. `POCKET_UPRIGHT=1` offers it on
the other hosts: `test_dual_screen.py` compares it with the untouched tall split picture, pixel for pixel.

## PS Vita port (`vita/`)

A homebrew `.vpk` (`vita/README.md`) on the 3DS port's portable C (`3ds/core`, `3ds/host`, `linux/*.c`,
`shared/src/commonMain/cpp/pk_*.c`), mGBA only, drawn with libvita2d (submodule). **It changes nothing under `3ds/`:**
the six shared files it needs changed are copies in `vita/core/` (`pd_library*.c`) and `vita/host/` (`pd_session.c/.h`),
built instead of the originals; no shared header is changed, the Vita's additions are in `vita/core/pd_one_screen.h`.
A change to one of those six originals is synced into its copy by hand (`diff 3ds/core/X vita/core/X`), then
`python3 scripts/check_vita_copies.py --synced`: `make gen-check` / CI fail until it is. Its own
settings rows are frontend rows (`pd_host_info.front*`), kept in `ux0:data/pokedaisy/vita.ini`. Check UI changes in
`vita/desktop/` (`pd_vita_sim`: the port over fake Sony / vita2d calls, scripted input, PNG shots). CI: the `vita` job
(`scripts/ci/vita.sh`, VitaSDK pinned there; `make vita`). Public from 1.7.2-beta.2 as an early preview (the user's call, 2026-12-17):
`docs/manual/vita.md`, `legal.md`'s "The PS Vita version", the site's PS VITA card; everything said about it keeps to the Switch
section's legal rules (no modding guide, link or exploit name anywhere, no Sony keys, firmware or art).
