# This machine, headless captures, tests, renders, cross-platform checks

## Local setup on this machine

- `local.mk` (untracked, see `local.mk.example`): `DECOMPS` →
  `~/Projects/tests/my-rom-hacks/build`, `MON_ICONS` → that repo's
  `tools/telemetry-viewer/assets/pokemon`. `make` exports both; outside make, export them
  yourself for `python3 scripts/gen_*.py` or `gradle render`.
- `local.properties` (untracked): Android `sdk.dir`.
- `third_party/mgba`: git submodule at mGBA `0.10.5`; `third_party/rcheevos`: at `v12.5.0`
  (`make submodules` fetches them and `third_party/melonds`).
- ROMs/saves for headless captures: `scripts/host_roms.conf`. On-device paths:
  `scripts/roms.conf` (`/sdcard/Android/data/com.pokedaisy.app/files/...`).
- The ROMs the tests read (`RETAIL_ROM_DIR`, `-DromDir` / `POKEDAISY_ROM_DIR` to move it) sit in
  `~/Downloads/Game ROMs & Emulation/`: `gba/` (the default dir, every language's GBA carts and the hacks, since 2026-11-07;
  others are found relative to it: `retailRomFiles` picks the retail ones by name), `gbc/` and `nds/`. Retail
  keeps its No-Intro name; a hack is `Pokemon <Title> (v<version>) (<variant>).<ext>` (Polished Crystal's
  `Pokemon Polished Crystal (v3.2.3) (Faithful).gbc`). Nothing loose in `~/Downloads`. A test, host_roms.conf line or
  fixture README naming a ROM uses these names; renaming a file means grepping for the old one (many tests skip
  quietly when their ROM isn't found, so a stale name only shows as a test that did nothing).
- The package / applicationId was renamed twice: `com.pokedaisey.PokeDaiseyApp` →
  `com.pokedaisey.app` → `com.pokedaisy.app` (2026-10-07, fixing the "Daisey" misspelling
  everywhere, prefs file and `LaunchActivity` component included; the GitHub repo became
  `lidor30/pokedaisy`, which GitHub redirects from the old name). Each is a new app to
  Android: an old install's data (`roms/`, `saves/`, states, prefs) sits under the old
  id's `Android/data/` folder and doesn't carry over by itself.

## Headless captures

`native-capture/mgba_dump` (see its README) runs in the `pokedaisy-capture` Docker image
(`native-capture/Dockerfile`; the capture scripts build it on first use, or run
`make capture-image`). The image's `ENTRYPOINT` is `/bin/bash`, so always run
`docker run <image> -c "<full command>"`. Bare args make bash treat the command as a
script and fail with a misleading `cannot execute binary file`. Never reuse a `.ss`
savestate against a rebuilt ROM (stored code pointers go stale). Boot from a `.srm`
instead. To get a battle without walking to grass: poke a tiny script
(`setwildbattle` / `dowildbattle` / `end` bytes) into free EWRAM and `call` the game's
`ScriptContext_SetupScript` with its address - find that function through the
literal-pool words pointing at `gScriptCmdTable` (Lazarus: `0x0820B2B0`, see the
`lazarus_battle` fixture's README; newer expansion's `setwildbattle` takes
species2/level2/item2 too, and zero padding is harmless since 0x00 is `nop`).

## Testing: what each command covers

When to run which is CLAUDE.md's "Testing: by stage" (the user's rule, 2026-12-21; before it, the whole quick suite ran at the end
of every change). The user runs several agents at once, and the full suites about once a day.

- **`make test-quick T='*MoneyTest'`** (~5 s warm after a small change): the named tests, in the module that has them (`scripts/test_module.py`), without
  `gen-check`. Several at once with `./gradlew :shared:testDebugUnitTest -Pquick --tests '*Foo*' --tests '*Bar*'` (`:app:` for the
  app's). `BestEffortTest` runs by name too: do that when detection or `BestEffort` changed.
- **`make gen-check`** (~50 s, 40 of them the Vita flight ports'): every generator's `--check` but gen_gamedata's.
- **`:app:` tests build the 3DS cores' natives** in a worktree that has none yet: about 6 GB in `n3ds/` and `n3dsrf/` (`.cxx`, `build`),
  which filled the disk on 2026-12-22. `-Ppokedaisy.n3dsRf=false` skips the second core; a test that needs no native code doesn't need
  them, and they can be deleted after.
- **`make test-quick`** (~1.5 min when little changed, ~3 after a change in `shared/`): `gen-check`, and every module's unit tests with `-Pquick` (`scripts/quick_suite.py`, below). It drops the Paparazzi renders
  (`*ScreenshotTest`: they assert nothing and were 86% of the full run's ~10 min) and `BestEffortTest` (26 whole ROMs, ~45 s), and runs
  the forks side by side. Fixture decodes, ROM-backed tests and guards still run. companion/data and companion/i18n are compiled and
  tested by `shared/`, docs/DEVELOPMENT.md's "The shared module".
- **Full runs** (`make test`, `make check`, `make test-roms`, a plain `testDebugUnitTest` with no `-Pquick`, every Paparazzi class at
  once, the whole ui-preview suites): ask the user first. CI runs all of them on `ci/*` branches and tags.
- **Looking at a changed screen is not a full run**: one Paparazzi class (`--tests '*PortraitScreenshotTest'`) or one ui-preview render
  (`gradle render -Ponly=settings-home`, ~25 s warm) is fine without asking.

### Why the loop is fast (2026-12-24)

By then a one-line change and one named test took ~2.5 minutes, and the whole suite 5 to 8. What was slow, and what must stay:

- **Kotlin compiled all of `shared/` again (~100 s) for any change in a common file**: a guard for a Kotlin bug (KT-62686), in
  every multiplatform module. `build.gradle.kts` turns it off (`enableUnsafeOptimizationsForMultiplatform`) for `-Pquick --tests` and
  `-Pfast`, never on CI. Kotlin calls that unsafe, so the first build without them compiles those modules whole again
  (`fastCompileRound`): what a merge or a release tests never comes from a fast compile. An odd compile error or a stale result in
  a fast build: run it once without them.
- **`--tests '*MoneyTest'` started a JVM for every class** (24 s) to find one. `build.gradle.kts` turns a pattern with a leading star
  into the classes it names; one that only matches method names is left alone, and slow.
- **A JVM per test class** (~700 starts) is now only for CI and full runs. In quick runs classes share JVMs, so a test must set every
  global it leans on in its `@Before` (`activeGame`, `emeraldHack`, `randomizedRetail`, ...; `resetNativeBagCache()`).
  `quick_suite.py` runs a failed class again in a JVM of its own and names the ones that only pass alone: fix those.
- **15 slow classes were two thirds of the testing time**, nearly all reading whole ROMs. `quick_suite.py` leaves one out while the
  code it uses (its classes and the ones those use; all of `data/save` for the save tests) and the ROM folders' list are as
  when it last passed on this machine (`pokedaisy-slow-tests.json` in the git folder, shared by the worktrees). A change further
  away can slip past it, so every beta and release runs them all: `make test-quick SLOW=1`, or a full run.
- **File watching is off** (`org.gradle.vfs.watch`): macOS' file events came late under load, and a named test passed on the code
  from before the edit. Keep it off; it made no build slower.
- **Idle Gradle and Kotlin processes** held 15 GB for 3 hours each: 15 minutes now (`gradle.properties`).

## UI work

**Look at every UI change before calling it done** — render it and read the PNG, don't
reason about Compose layout blind. Two ways, same screens:

1. **Paparazzi** (needs the Android SDK + Google Maven, i.e. the user's Mac):
   `./gradlew :app:recordPaparazziDebug --tests '*CompanionScreenshotTest'` (the class for the screen you
   changed; all of them at once is a full run: ask first),
   then Read the PNGs in `app/src/test/snapshots/images/` (gitignored — a viewing tool,
   not a regression gate). Tests live in
   `app/src/test/kotlin/.../companion/ui/CompanionScreenshotTest.kt`: one per companion
   tab (via `CompanionScreen(initialTab = …)` — Paparazzi can't tap the tab bar) plus the
   shared `OptionSelector`/`OptionConfirm`, at the Thor bottom screen's 1240x1080 (landscape); `DuoLiteCompanionScreenshotTest`
re-runs them at the Retroid Pocket Duo Lite's 1280x960 (4:3: ~120 px less height - the summary moves its types beside the
icon, STATES flattens its thumbnails, both only when the full layout doesn't fit); `RgDsCompanionScreenshotTest` at the RG DS's
640x480 - a **short companion** (`isShortCompanion`: under 316 GBA pixels tall - the Thor's companion over a DS game's
COMPANION / GAME SCREEN bar is 310, where battle INFO cut its lines, the Duo Lite's 320 isn't; the pixel font can't go below 2 screen px a GBA
pixel, so there its text was as large for the screen as on a GBA): `LocalTextStep` -1, `LocalShortCompanion` (smaller
`NavButtonSize` / `SETTINGS_CHIP_WIDTH`, one-line summary moves, the DEX's HT over WT); ui-preview: `-PcompanionW=640
-PcompanionH=480 -PcompanionDensity=1.5`;
   `WideCompanionScreenshotTest` re-runs all of them at the top screen's 1920x1080 (where SWAP SCREENS puts
   the companion; density 2.0, the closest bucket layoutlib has). Wide-screen rules so far: `PartyGrid` goes
   to 3 columns past 2.0:1 (1.6 caught the Duo Lite's 4:3 grid, ~1.56-1.75) (a measuring `Layout` - BoxWithConstraints composed the slots late and FireRed's
   icons missed the frame), and the MAP never stretches (2026-11-20, the user's call):
   it keeps its shape, as big as fits, centred, buttons with it. Add a
   test when adding a screen. Paparazzi is on **1.3.5** (Kotlin 2.4.21, Compose BOM
   2025.03.01 = Compose 1.7.8) — the last release on compileSdk 34's layoutlib; 2.x, Compose 1.8+ and a Kotlin past
   2.4 need compileSdk 35+ and a newer AGP first (Kotlin 2.4's lowest AGP is our 8.5.2). Library/Settings (top screen)
   are private composables inside their Activities, so Paparazzi can't reach them; use
   the preview harness below for those.

2. **`ui-preview/`** (Maven Central only — works in cloud sessions
   where `dl.google.com` is blocked, which also blocks AGP, so the real app can't even
   compile there). A Compose **Desktop** project that compiles the real app sources
   (`companion/**`, `LibraryActivity`, `SettingsActivity`, …) against small hand-written
   Android shims and renders PNGs of every companion tab _and_ the top-screen
   Library/Settings, including tapped states (selectors, confirms, sub-pages):
   `cd ui-preview && gradle render` → `build/shots/*.png`
   (`-Ponly=settings` filters by name, `-Pgame=EMERALD` switches game; render only what you changed,
   a render of everything needs the user's OK). It's also the
   only compile check available in such sessions, so run it (with `-Ponly`) after any UI edit there. See
   its README for the shims and quirks (CMP 1.5's libraries under the app's Kotlin 2.4.21 and its Compose compiler, `Icons.AutoMirrored`
   rewritten to `Icons.Filled`, a stale incremental cache once faked "Unresolved
   reference" errors — delete `build/kotlin` if errors look impossible).

## Cross-platform changes (Android, iOS, ui-preview, CI)

When changing shared code, moving native C/C++ files, or adding `shared-ui` sources:

- **Verify Android, `ui-preview`, and `shared` together**: compile `:ui-preview:compileKotlin` and run the touched tests in both modules by name (the whole quick suite runs once, at the merge). If a new `shared-ui` file uses companion UI pieces or Ktor, add it to `previewScreenSources` in `ui-preview/build.gradle.kts` so `ui-preview`'s `:data` module still compiles.

- **Update all moved-file references**: grep `.gitlab-ci.yml` and `app/src/test` (e.g. `DsCoreCallsTest.kt`) whenever native files move between `app/` and `shared/`.

- **Gate OS-specific optimizations**: keep iOS-only memory/OS tricks (such as ROM `mmap` in `pk_nds.cpp`) restricted to iOS. On Android, ROMs often live on SD cards behind FUSE, where `mmap` causes emu-thread page faults and `SIGBUS` on card removal or file rewrite.

- **Keep shared runtime features platform-neutral**: do not gate shared features like Nuzlocke (`GameRuntime.kt`) on platform-specific flags that another host never sets.

- **Test CMake patch scripts on dirty checkouts**: changes to `third_party/patches/*.cmake` or split patches must apply cleanly on both a fresh checkout and an existing checkout that already had the previous patch applied.

- **No contributor home paths in tests**: read ROMs from the repo's ROM folder convention, never hardcoded `/Users/...` paths, and add all 8 translations in `Tr*.kt` for any new `tr()` UI strings.

## 3DS headless: any place and any weather in Omega Ruby / Alpha Sapphire

- A save edited to start outdoors hangs on a black screen. Start by a Pokemon Center's door and send its exit elsewhere
  instead: an Azahar LayeredFS mod (`load/mods/<title id>/romfs/a/0/1/3`, the zone data) with the exit's warp changed.
- A zone's weather is the low 5 bits of the u16 at 0x1E of its record in the same file (2 rain, 3 fog, 4 ash, 5 sandstorm).
  A finished save has no ash on Route 113; Mt. Chimney always does.
