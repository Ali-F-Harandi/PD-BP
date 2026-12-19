# PokeDaisy on a modified Nintendo Switch (homebrew)

Started 2026-11-30, the user's call: "let's be careful with it". The same day the user decided it ships as a preview:
`docs/manual/switch.md` (moved from the drafts), the `legal.md` lines below, the site's card, README, and the `.nro`
in every release from the next first beta on (step 8's beta).

## What it is

`pokedaisy.nro`: the Linux host (`linux/main.c`, an SDL2 libretro frontend) built with devkitPro's devkitA64 and libnx,
run from the Homebrew Menu. It plays Game Boy, Game Boy Color and Game Boy Advance ROMs with the companion, HUD, quick
menu, FLY / PC and EXPAND, and DS games on the app's own melonDS DS engine (EXPAND and the DS companion), exactly as
the Linux and Windows builds do, because those are the cores' own.

How it differs from Linux:

- **The cores are linked in, not loaded.** A `.nro` is one static program with no dynamic loader. Each core (mGBA's,
  `libretro/`, and the DS one, `linux/libretro-ds`) is built as one relocatable object (`libretro/core_object.cmake`:
  `ld -r` over its archives as its `.so` would link them, every global made local but its entry points and the C++
  standard library's instantiations, then the entry points renamed `pd_gbc_retro_*` / `pd_ds_retro_*`), the static
  twin of the `.so`'s version script: each keeps its emulator and its copy of `3ds/core` to itself, and the two
  cores' `retro_init` never meet. The DS core's C++ is built with `-fno-gnu-unique` (objcopy can't make GNU unique
  symbols local). `linux/static_dl.h` stands in for `dlfcn.h`: `dlopen` knows each linked core by its file name and
  `dlsym` looks the entry points up in a table (`linux/static_cores.c`).
- **mGBA plays `.gba` too.** armGBA's recompiler would need the Switch's code-memory calls (JIT), so `.gba` goes to
  the mGBA core, which runs GBA games already (mGBA is `pd_backend.h`'s default backend). GameCube / Wii and PC games
  are left out.
- **DS games on the app's melonDS DS engine, with melonDS's ARM64 recompiler** (2026-11-30, the user's call; it
  replaced a first try on DSperate's interpreter, which stays buildable: `POCKET_STATIC_DS_CORE=DSPERATE`). DSperate's
  recompiler keeps its code and its lookup tables in one read-write-execute block, which libnx doesn't give; melonDS's
  ARM64 recompiler writes its code through a second, writable view of it, the way Switch homebrew must. melonDS 1.1
  still carries Switch code for that, but it no longer builds; the Switch build fixes it without touching the submodule
  (`switch/melonds/`): its global code memory replaced (`ARMJIT_Global.cpp`: nothing to hand out, the compiler makes
  its own), two sources built from checked copies (`melonds_switch.py`: the code memory's size and header, every step
  of making it checked and a failure logged and stopped, the stale fault handler out). **Fast memory is off** on the
  Switch for now (`IsFastMemSupported` says no): melonDS's Switch way (the DS memory mapped into two 4 GB views, misses
  sent through libnx's exception handler) needs a console to try, step 8.
- **Two melonDS builds in the program.** With the recompiler compiled in, DS RAM always comes from the recompiler's
  memory code, so a Switch-specific failure there would take an interpreter of the same build down with it. The
  program carries melonDS a second time without the recompiler (`POCKET_STATIC_DS_FALLBACK`,
  `pokedaisy_ds_interp_libretro`, entry points `pd_dsi_retro_*`), nothing of the recompiler's memory code in it. A start
  with the recompiler leaves a marker (`DATA/ds-recompiler-starting`) that only a game that got going (10 s in) or ended
  normally takes away; found at the next start, that start goes on the build without it, once. Holding L while a DS
  game starts does the same.
- **The CPU boost while a DS game runs**: the processor at 1785 MHz (the speed the console itself boosts to while a
  game loads) and the memory at 1600 MHz (its docked speed), through the clock service (`clkrst`), one short session per
  change, closed at once; the speeds before are put back when the game ends and when the program leaves. Off with
  `switch_boost=0` in `DATA/host.ini`.
- Two stand-in headers answer what libnx's newlib lacks (`switch/include/`): `sys/mman.h` (an anonymous block from the
  heap; a file mapping refused, so a ROM is read into memory) and `dlfcn.h` (nothing loads: OpenGL's loader, unused),
  plus `sys/auxv.h` for the DSperate build; `linux/switch_host.c` gives libnx the `sysconf` it lacks.
- Two copies of one C++ engine in one program need each core's C++ groups (COMDAT) dissolved when its object is made
  (`ld -r --force-group-allocation`), else the final link keeps one core's copy of an inline function while the other's
  references point into its own, made local.
- Memory: a DS game's ROM sits in memory (Platinum / HeartGold 128 MB); started as an applet (~440 MB in all) is the
  tightest case to watch. The log says which way it was started and how much is in use.
- **One folder**: `sdmc:/switch/pokedaisy/` holds the `.nro` and `DATA/` (roms, saves, states, host.ini), as the
  Linux build keeps `DATA/` beside itself.
- **No network**, in this first version: no cover downloads (the Linux host runs `curl`), no web companion. It
  doesn't open a socket or start any of the console's network services.
- The screen is 1280x720 (handheld) or 1920x1080 (docked), the core told so through `pokedaisy_panel` as on Linux.

## Legal rules (keep them true)

Nintendo has gone after Switch emulators (Yuzu's $2.4M settlement in 2024; GitHub anti-circumvention notices against
Ryujinx, Citron, Eden, MeloNX in February 2026 and ~400 Suyu forks on 2026-08-17) because they decrypt Switch games
with Nintendo's keys, and after piracy tools (signature patches, modchips, piracy guides). Homebrew that plays other
systems' games (RetroArch's and mGBA's own Switch builds) hasn't been reported as a target. So PokeDaisy's Switch build must stay a plain
homebrew program:

1. **It never touches Nintendo's keys, firmware or anything encrypted.** No `prod.keys`, no title keys, no reading
   the console's NAND or system titles, no decryption of any kind. It plays GB / GBC / GBA ROM files only, never a
   Switch game (`.nsp`, `.xci`, `.nca` are not opened).
2. **`.nro` only, never an `.nsp`** (a forwarder or an installable title). Installing an NSP needs signature patches,
   which is what Nintendo calls a piracy tool. We don't make, link or describe one.
3. **We don't help anyone modify a console.** No guide, no link to a CFW / modding guide, no names of exploits,
   payload injectors or patch packs, on the site, the manual, Discord posts or release notes. The install page says
   to copy the `.nro` to `sdmc:/switch/` and open it from the Homebrew Menu, and that we don't explain how to set up
   a modified console.
4. **Players are warned**: a modified console can be banned from Nintendo's online services, and Nintendo's user
   agreement (since May 2025) lets it make a modified console unusable. Modifying one is the player's own choice and
   risk.
5. **No testing on Switch emulators.** Every Switch emulator wants `prod.keys`, and without a console of our own the
   only way to get them is a download, exactly what Nintendo pursues (and the user's rule: no console keys in
   anything we do). No Switch emulator in CI either. Testing: the shared code headless on Linux (the same static-core
   build, `POCKET_STATIC_CORES`), then players with their own modified consoles on a beta, or a console the user
   owns.
6. **Our own name and art only**: "PokeDaisy", the flower icon. No Nintendo logo, no Switch-style icon or branding;
   "for Nintendo Switch" only as plain words saying what it runs on (as the site says "Nintendo DS").
7. The usual ones still hold: no games, BIOS or art bundled or linked (`legal.md`); the code under GPL v3 on GitLab;
   the `.nro` hosted on pokedaisy.com like the other downloads.

`docs/manual/legal.md` has (since it shipped):

- Nintendo Switch in the trademark sentence.
- Under "No games included": "The Nintendo Switch build comes with no Switch firmware, keys or patches, and doesn't
  help you modify a console."
- DS games run on melonDS's built-in replacement BIOS and firmware unless the player puts their own dumps in the system
  folder, as on every other platform: no DS BIOS or firmware is bundled or linked.
- The services it uses, and only these: the code-memory calls of the DS recompiler (`svcMapProcessCodeMemory`,
  `svcSetProcessMemoryPermission`, `svcMapProcessMemory`: the program's own memory made executable, as every
  recompiler on the console does) and the clock service for the DS boost (the console's own boost speeds, put back).
  No network, keys, system files or accounts; checked on each build with `nm` (step 3).

## Steps

1. [x] This plan; the Switch draft page; CLAUDE.md's paragraph.
2. [x] `linux/static_dl.h` + `POCKET_STATIC_CORES` in `linux/CMakeLists.txt`: the Linux host with the mGBA core
   linked in, checked by `static-host` (`linux/test_static_host.py`) on the diagnostic ROMs, the same code path the
   Switch takes: no core file anywhere, the GB save written, a GBA game drawn by mGBA, a zipped game, a DS file turned
   away, and the core object's only defined globals `retro_*`.
3. [x] `switch/CMakeLists.txt`: `pokedaisy.nro` (2026-11-30: 13 MB, no warnings from our files) with its NACP (PokeDaisy /
   PokeDaisy / the app's versionName) and our icon (`switch/icon.jpg` from `switch/make_icon.py`). Its ELF links none
   of libnx's network, key, system-file or account services (checked with `nm`: no `socketInitialize`, `nifm*`, `spl*`,
   `es*`, `fsOpenBis*`, `setcal*`).
4. [x] The Switch host bits (`PD_SWITCH`): `DATA` beside the `.nro`, stderr into `DATA/host.log`, the whole screen,
   no web companion, no cover downloads (`library.c`'s `PD_CURL`), A/B swapped by default (devkitPro's SDL maps the
   Joy-Con by position: SDL's A is the button labelled B), every game in a fresh start of the program through the
   Homebrew Menu's loader (`pd_switch_relaunch`, as RetroArch does: the linked core's statics never carry over), and
   saves written through `pd_rename`'s Switch way (the old file steps aside as `.old` until the new one is in;
   `pd_rename_recover` brings it back after a power cut).
5. [x] CI: `switch` (the devkitA64 image pinned by digest) and `linux-static-core` (the test above), on `ci/*` and a web
   run (off `dev` since 2026-12-16, which has a quick suite); since it ships, also on a tag, its `.nro` staged into the release (`stage_files.sh`).
6. [x] DS (2026-11-30): first DSperate without its recompiler, then the app's melonDS engine with melonDS's ARM64
   recompiler and its build without one as the fallback (`POCKET_STATIC_DS_FALLBACK`), the start marker, L to choose
   the fallback, the CPU boost. Linux checks (the same three objects linked into one program): each keeps only its
   renamed entry points (and the C++ library's), the DS diagnostic cart's screen reaches the window on melonDS with its
   recompiler (x64's there) in two runs and on the fallback build, the GB / GBA cases as before; the fallback modes of
   the shared engine (`PK_NDS_INTERP`, `PK_NDS_NOFASTMEM`) pass the same test. The `.nro` is 20 MB.
7. [x] Console fixes before a beta (2026-11-30): the games' clocks in the console's time zone (newlib's `localtime()`
   gives UTC there: `switch_host.c` sets `TZ` from the time service's rule at each start), the touch screen read from
   SDL's finger events (devkitPro's SDL makes no mouse events of them), SEARCH typed on the console's own keyboard
   (`swkbd`; SDL's text input is known to bring the console down), the boost put back every 10 s when the system has
   changed the clocks (docking does), a one-time notice on the screen when started as an applet (less memory), the
   closing down watched once the save is on the card (5 s, then the program ends by itself: the sound's close has been
   known to never return), and a game's `host.log` kept as `host-previous.log` across the game list's restart.
8. [x] Testing on players' consoles, as there's no emulator to run (2026-12-06): the docked stylus cursor (the right
   stick over the touch screen, ZL the stylus: the DS core's `StylusCursor`, headless-tested with `POCKET_RSTICK`), and
   test runs from a file (`linux/test_runs.c`, the format in `test_runs.h`): `DATA/test-runs.txt` lists runs (a game,
   frames, pictures at chosen frames, `POCKET_KEYS` presses, `POCKET_RSTICK` pushes, variables like `PK_NDS_NOFASTMEM`);
   each start plays the next into `DATA/test-results/<run>/` (`log.txt`, `timing.csv` a frame, `summary.txt`,
   `shot-<frame>.png`), the `.nro` starts itself again for the next, a run that never ended is marked `CRASHED` in
   `progress.txt` and skipped, and the file becomes `test-runs-done.txt` at the end. The same code runs on Linux and
   Windows, which is how it's tested.
9. [ ] A beta for players with their own consoles; the FPS line and memory in applet mode vs a game's (title
   override) noted here, DS games' speed above all, and whether the recompiler's code memory works on hardware (the log
   says each step: `[jit] code memory`).
10. [x] Fast memory on the Switch (2026-12-06): melonDS's two 4 GB views of the DS memory (its own Switch mapping), and
   its misses through libnx's exception handler, written again for this melonDS (`melonds_switch.py`: melonDS's own
   was an older melonDS's; a member hands the plain handler a function that reaches the class's private parts). A fault
   that isn't fast memory's ends the program. The start marker has three steps now (`pd_switch_ds_mode`): a start with
   fast memory that didn't get going sends every later start of that version to the recompiler without it
   (`DATA/ds-fastmem-off` holds the version), one without it that didn't to the build without the recompiler, once.
   Not tried on a console: the beta's test runs compare `env PK_NDS_NOFASTMEM=1` with the default.
11. [x] The threads over the cores (2026-12-06): libnx gives a thread made without a core (SDL's sound thread, every
   pthread, so melonDS's 3D thread) the process's default core, 0, so everything took turns on one core while two sat
   idle. The main thread (emulation and drawing) moves itself to core 1 before SDL starts (`pd_switch_spread_cores`), the
   DS core's 3D thread to core 2 (`pk_nds_platform.cpp`'s `Thread_Create`), the sound stays on core 0. The emulation on a
   thread apart from the drawing was looked at and left: the drawing reads the core's own pixel buffers through the
   panel / HUD / companion messages and `video_refresh` uploads a texture, so it would need a hand-over that can only be
   checked on a console. `env POCKET_SWITCH_CORES=0` in a test run keeps everything on core 0, to compare; the log says
   each thread's core.

## What the build needed

- The core: EXPAND's fault guard uses POSIX signals libnx doesn't have, so it's left out (`PK_WIDE_NO_GUARD`, as the
  3DS port does), and mGBA's `vfs-fd.c` is added by hand (mGBA adds it only for Windows and Unix).
- Not tried on hardware yet. Things to watch in the beta: speed (mGBA, not armGBA: the 3DS port's `PK_WIDE_CACHE` may
  help EXPAND there; DS on melonDS's recompiler with fast memory), whether the SD card really refuses a rename onto a file (the fallback works either way), the
  Joy-Con layout in handheld vs a single Joy-Con, docking while a game runs, sleep, and the Homebrew Menu's loader
  restarting us with a ROM name that has spaces, the touch screen's taps (finger events), the clock's hour against the
  console's, SEARCH's keyboard in applet mode.
