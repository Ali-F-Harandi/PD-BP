# DS games on the 3DS port

The user's call (2026-12-06): both paths, the emulation spike first.

Today (`3ds/README.md`'s "DS games (experiment)") the 3DS port lists `.nds` games, shows a page read from the save
(PARTY / TRAINER / BOXES) and PLAY hands the cart to TWiLight Menu++, which runs it natively in DS mode. Native play
is full speed, but in DS mode the 3DS's ARM11 runs only the system's own TwlBg: nothing of ours can run beside the game,
so there is no live companion. Two parts:

- **A. Running DS games inside the app** (a live companion): a DS core on the New 3DS's ARM11.
- **B. The TWiLight path** (native speed): more of the companion from the save, and getting back to PokeDaisy.

## A. A DS core on the New 3DS

### What we'd run

DSperate (`third_party/dsperate`, GPL-3.0, already the Android app's second DS core and the Linux port's DS core): a
DraStic-style emulator with an interpreter on every host, recompilers to AArch64 and ARMv7, NEON 2D line kernels with
scalar references, and a software 3D rasteriser on worker threads. melonDS is out (`3ds/README.md`: far too slow without a
JIT here). The New 3DS's CPU is an ARM11 MPCore (ARMv6K) at 804 MHz with VFPv2: **no NEON, no Thumb-2, no
movw / movt / ubfx / bfi**. So the build starts from the interpreter and the reference kernels.

The machine: four cores (0 the app's, 1 the system's - borrowable up to 80%, 2 the app's on a New 3DS, 3 a 3dsx's on a
New 3DS), 2 MB of L2, ~124 MB for the app with a ~31 MB bss already (the port's statics). HeartGold is a 128 MB cart and
Black 2 a 512 MB one, so the ROM is read from the SD card by page, never loaded whole.

### Steps

- **A0. Spike (this round)**: the DSperate core built for the 3DS with devkitARM (`3ds/ds/dsperate.cmake`: interpreter,
  reference kernels, the software 3D; fixes into build copies, never the submodule, as the app's `dsperate.cmake` does;
  `dsperate_3ds.h` forced in for what newlib lacks; the cart read through a page cache from the SD card). Linked into the
  dev build only, behind `pdlink dsbench` (`ctr/dsbench_dev.c`: frames, warmup, cores, cart cache, profile, hash interval, ROM, save,
  state, key script): boot the game from the save, run N frames, report
  ms a frame split into the CPUs, 2D, 3D and sound, and the two screens as a shot. **Go / no-go**: where the frame goes on
  HeartGold's field and in a battle, Platinum's field, Black's field.
- **A1. ARMv6K recompiler**: DSperate's `a32` backend narrowed to ARMv6K (literal pools for movw / movt, shifts for
  ubfx / bfi, ARM-state helpers), its code in the RWX heap block gpSP's patch already uses (`MEMOP_PROT`), cache flushes
  through `svcFlushProcessDataCache` / `svcInvalidateProcessInstructionCache`. Checked as DSperate checks its backends:
  `test_jit`-style trials against the interpreter, frame hashes of replay scenes.
- **A2. 3D**: the rasteriser's workers on cores 2 and 3 (1 if needed); if that isn't enough, a PICA200 path.
- **A3. In the app**: a DS session beside the GBA / Game Boy ones (`host/pd_session.c`, `emu/pd_dispatch.c`), saves and
  states by the port's rules (backup before start, states never carry the save over the file), sound through ndsp at
  32728 Hz resampled. Screens: the DS top screen on the 3DS top screen, the DS touch screen on the touch screen (its
  stylus is the DS's), the companion a toggle over the touch screen (as the app's one-screen window) with a button and a
  hotkey; library PLAY offers IN APP and IN TWILIGHT (full speed).
- **A4. Live companion**: the app's `pk_nds_field.cpp` (RAM only, built unchanged, as the Linux host builds it) and the
  3DS core's DS readers fed from the running game's RAM instead of the save file.

**A0's numbers (2026-12-06, New 3DS, the dev build, HeartGold's field walking from a state, 480 frames, the
interpreter, one core):** 225 ms a frame, **4.4 FPS** (p50 216, p90 274, worst 297 ms); every frame hash equal to the
desktop build's (`3ds/ds/pd_dsbench_host`), so the console emulates it right. Where a frame goes (DSperate's profile):
the ARM9 interpreter 67% (~130 ms), the 3D spans 20% (~38 ms), the ARM7 6% (~12 ms), the 2D engines 4%, the rest small.
The same run on the desktop (Apple silicon in Linux, interpreter): 4.6 ms. The core needs ~70 MB on the console (16 MB
the two page tables, 21 MB timing tables, 4 MB main RAM: `dsperate.cmake` keeps it at the DS's 4 MB, the DSi's 16 never),
the big buffers in the GBA's ROM buffer while it runs (`3ds/ds/pd_ds_maps.c`). Getting it to run took: the 2D line
worker inline on one core (a spin-wait on the 3DS never hands the core to a thread of another priority: the first frame
hung), the main RAM cut, and the buffers lent.

**Go / no-go: no-go for full speed.** 4.4 FPS is under the rule of thumb below. A recompiler at the usual 5-10x on both
CPUs would leave ~15-30 ms of CPU, plus ~38 ms of 3D that would have to be split over cores 2 and 3, plus the 2D: a
ceiling around 30-40 FPS on the field and lower in 3D-heavy battles, after A1 and A2, both large jobs. Part A stops at
the spike for now (the dev build keeps `dsbench` for whoever picks it up); part B goes on.

Every step ships only once measured on the console. If A0 says the CPU side can't get near 60 even with a recompiler
(rule of thumb: the interpreter at under ~8 FPS on the field), part A stops at the spike and the numbers go here.

## B. The TWiLight path

- **B1. More of the save**: BAG (pockets, counts, the cart's item names), POKéDEX (seen / caught, the regional and
  national counts), where the game was saved (the save's map id named from the cart), on the DS page and the library's
  top screen. The reader is `core/pd_save_ds.c` (the app's `Gen4Save.kt` / `Gen5Save.kt`), the names `core/pd_ds_art.c`.
  **Done (2026-12-06)**: BAG (the game's pockets, ◀ ▶ / L R, item names from the cart) and DEX (the National list, a ball
  for caught, a ring for seen, unseen names hidden; the top screen the entry's icon and the counts), checked on the
  player's HeartGold, SoulSilver, Black, Black 2 and White 2 saves (`test-ds-save`: pocket ids and counts in range, the
  party caught, the bits matching the counts). Where the game was saved (2026-12-08): the save's Location (Gen 4: the map
  header at Gen4Reader.kt's `locationOff`; Gen 5: the zone at 0x19500 + 4) named by the cart's place-name bank through the
  app's map -> place tables (`tools/gen_ds_icon_pals.py` writes them into `core/pd_ds_art_tables.h`): PLACE on the top
  screens (the DS page's and the library's, which now also shows the Pokédex's caught count) and "Saved in" on PLAY.
  Checked on every English cart with its save and on the French / Spanish ones (their own place names).
- **B2. Back to PokeDaisy**: what TWiLight Menu++ / nds-bootstrap can do on exit (its "return to" settings), so a play
  session ends back in the library with the save read again. **What they do (2026-12-08, nds-bootstrap's docs)**: the
  in-game menu (L + Down + SELECT) has Quit Game, which since nds-bootstrap 2.16.0 goes to the 3DS HOME Menu unless
  `sd:/_nds/nds-bootstrap/srFrontendId.bin` names a DS-side frontend (TWiLight Menu++, akmenu-next); nothing documented
  returns a DS-mode session to a 3DS application. So the trip back is HOME, then PokeDaisy: PLAY keeps the game's
  library key in `sdmc:/pokedaisy/twl_return.txt` across the jump (`twl_remember`), and the next start opens that game's
  page with its save read again (`twl_take_return`, `pd_library_open_page`), once.

## Testing

- Host tests (`make -C 3ds test-ds-*`) on real saves and carts by env (`PD_DS_SAVE`, `PD_DS_ROM`), skipping without them.
- The spike's numbers from the console (`pdlink dsbench`), each run's log kept with the build it came from.
- A desktop build of the same DSperate wrapper (`3ds/ds/`) for the frame hashes, so a console run can be compared with
  the host's frames.
