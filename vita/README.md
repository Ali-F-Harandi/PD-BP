# PokeDaisy for the PS Vita (early test build)

A homebrew port of PokeDaisy to the PS Vita: GBA, Game Boy and Game Boy Color games on mGBA, with the companion on
the Vita's one screen the way the Android app has it on a one-screen device: the library is one page, a game fills the
screen, and the companion opens over it - a WINDOW over the dimmed game (the default) or a SIDE PANEL beside it
(SETTINGS > SCREEN > COMPANION VIEW). Behind everything the theme's animated background (the app's DaisyBackdrop;
SETTINGS > LOOK > BACKGROUND turns it off).

It reuses the 3DS port's portable C (the companion in `3ds/core/`, the running game in `3ds/host/`, the field features in
`linux/` and the app's shared `pk_*.c` in `shared/src/commonMain/cpp/`) without changing any of it: the few shared files
the one-screen mode needs changed are copies here, in `core/` (the library: `pd_library*.c`) and `host/` (the running
game: `pd_session.c` / `.h`), built in place of the originals, with the Vita's additions declared in
`core/pd_one_screen.h`. The shared headers stay as they are, so everything else in `3ds/` is built unchanged. When
upstream changes one of the copied files, the change has to be brought over by hand (diff the copy against its
original). The rest of this folder is the Vita's own side: the
screen (`video.c`, and `backdrop.c` with its colours and motifs in `themes_gen.c`, made by `tools/gen_themes.py` from
the app's Kotlin), the sound (`audio.c`), the buttons, touch screen and files (`main.c`), the log (`host.c`).

**Status: v0.14, a test build, on PokeDaisy's development branch after 1.7.1.** v0.13 leaves `3ds/` untouched (the
copies above); COMPANION VIEW, BACKGROUND and OVERLAY are now kept in `vita.ini` (an older `settings.ini`'s values are
moved over the first time), and in the companion they sit with CLICK SOUND after THEME.
v0.14 makes the save tools' writes safer (a failed backup stops a write; a trade's two saves are written both or
neither) and a game doesn't start when its save can't be backed up; the `.vpk` carries `licenses.txt`.
v0.12 was on PokeDaisy 1.7.1-beta.2. FireRed runs at full speed with clean sound on real
hardware; the one-screen layout, the OVERLAY frames, EXPAND and v0.11 (1.7.0) are confirmed there. v0.12 moves the port
onto 1.7.1-beta.2, which brings the companion's HOME tab and its MORE grid, the SETTINGS rail's LOOK group (DARK MODE,
THEME, and the Vita's BACKGROUND and OVERLAY; COMPANION VIEW is in SCREEN), and the rest of the release's shared
companion. CLICK SOUND is now the companion's own setting of that name (the desktop builds have it too).
v0.11 brought 1.7.0: the menus in French, German, Italian, Spanish and Portuguese (SETTINGS > APP > LANGUAGE; AUTO
follows the game's language, else the Vita's system language), 1.7.0's look for the windows, FF MUSIC (SPED-UP: the
game's sound under fast-forward, averaged to real time at a higher pitch, as on the 3DS; OFF mutes it), the NAVIGATOR
theme. v0.10 added transitions (library pages slide, menus fade, the companion's tabs slide and its pages zoom, as the
app's AnimatedContent), the game's own menu click (CLICK SOUND: its SE_SELECT rendered from the ROM the first time a game
is played, as the app does), wider frames, a MILES theme (the Vita's own: white with orange accents) and a CPU meter per
core (game / sound + EXPAND / renderer). Its whole flow also runs in the desktop harness below.

## Installing

1. A Vita (or PS TV) that already runs homebrew. PokeDaisy doesn't help with setting that up.
2. Copy `pokedaisy.vpk` to the Vita and install it the way you install other homebrew.
3. Put your games in `ux0:data/pokedaisy/roms/` (`.gba`, `.gb`, `.gbc`; your own dumps, none are included). The folder
   is made on the first start. A save sits beside its game as `<game>.sav`, in mGBA's format, so saves move between this
   and mGBA / RetroArch's mGBA core. Two games with one name (`Foo.gb` and `Foo.gba`) would share a save, so neither starts
   until one is renamed. If the memory card didn't take the game's last save, PokeDaisy says so as the game closes and
   keeps it as `roms/pokedaisy-backups/<game>-unsaved.sav`.

The companion supports the same games as the 3DS port (retail English FireRed / LeafGreen / Emerald / Ruby / Sapphire,
the other languages and hacks it lists, the Game Boy games); any other game plays without one.

## Controls

The companion and the library were written with the 3DS's names for the buttons (A, B, X, Y); the library's strip at the
bottom draws them as the Vita's.

| 3DS name | Vita | In a game |
| --- | --- | --- |
| A / B | Cross / Circle | the GBA's A / B (`positional=1` in vita.ini swaps them) |
| X | Triangle | opens the companion; while it's open its buttons are the companion's (D-pad and Cross its cursor, L / R its tabs, Circle back). The window closes on Triangle, START, or Circle with nothing left to go back from; the side panel gives the buttons back on those (Triangle takes them again) and closes on START |
| Y | Square | QUICK MENU (the left stick aims its ring; it has COMPANION too) |
| L / R, START, SELECT, D-pad | the same | the GBA's; the left stick is the D-pad too |
| ZL | right stick left | the companion's tab before |
| ZR | right stick right (held) | fast-forward (with its sound sped up, or off: SETTINGS > FF / SPEED > FF MUSIC) |

Touch: the companion where it's drawn; its X (and a tap on the dim around the window) closes it; on the game, the HUD's
parts (PC, BAG, WILD, COMPANION, the party, the minimap) and the QUICK MENU's tiles. In the library, Triangle shows INFO
(a game's save and party, a setting's words) over the page; on the save tools the right stick does. START in the
library closes the app.

## Files (`ux0:data/pokedaisy/`)

`roms/` (games and saves), `roms/pokedaisy-backups/` (each save copied before every start and state load, newest 10
per game), `states/`, `settings.ini` (the companion's settings), `vita.ini` (the button order,
`threaded_video`, `threaded_screen`, `native_mixer`, `sound_capture`), `log.txt` (and `log-prev.txt`: the run before). When
something goes wrong, `log.txt` is what to send.

## Building

With [VitaSDK](https://vitasdk.org) installed (`VITASDK` set):

```
git submodule update --init third_party/mgba third_party/libvita2d
cmake -S vita -B build-vita -DCMAKE_BUILD_TYPE=Release
cmake --build build-vita          # -> build-vita/pokedaisy.vpk
```

The `.vpk` carries `licenses.txt` (NOTICE and the full text of every licence the build includes; the list is
`PD_LICENSES` in `CMakeLists.txt`, its own texts in `licenses/`).

CI builds it the same way on a change to the port or the code it builds on, keeping `pokedaisy.vpk` and
`pokedaisy.elf` as the artifact: GitLab's `vita` job (`.gitlab-ci.yml`: dev, ci/*, tags), with VitaSDK pinned (vdpm's
v0.1.6 bootstrap script, checked by its SHA-256, and the 2026.08 release series).

`tools/gen_themes.py` rewrites `themes_gen.c` and `themes_looks_gen.c` from the app's Kotlin (`shared-ui/`) and
`3ds/core/pd_games_gen.c`; `--check` says when they're stale.

Without VitaSDK's prebuilt toolchain (only git reaching GitHub, no ARM GCC), `tools/clang-vitasdk/setup.sh <dir>`
builds an equivalent SDK from source around the machine's clang and lld; v0.1's VPK was built with it.

## The desktop harness

`desktop/` builds the port's own `main.c`, `video.c`, `audio.c` and `host.c` for a desktop over fakes of the Vita's
calls (`fake_vita.c`: vita2d drawn in software, the buttons and touch screen from a script, `shot` writes the 960x544
screen as a PNG). See the top of `fake_vita.c` for the script's commands; `PD_VITA_LANG=<SceSystemParamLang>` stands in
for the system language (2 French, 4 German ...). With a fixture ROM (the 3DS port's
`3ds/test/fixture_rom.c`, built with clang: `desktop/gba_crt0.s`, `desktop/gba.ld`, `desktop/gbafix.py`), the companion
shows the fixture's party.

## FREE FLIGHT on FireRed rev 0

The app flies English FireRed rev 0 (the most common FireRed) and Ruby / Sapphire rev 0, but the shared config
(`3ds/core/pd_configs_gen.h`) has no flight words for them yet, so the 3DS code offers no TAKE OFF there. The Vita fills
them in on its own side: `tools/gen_flight_ports.py` runs gamedata's generator in memory with those three ported records
naming the app's flight records (Ruby / Sapphire rev 0's own addresses read from the app's `FieldItemsPortsGen.kt`) and writes `host/pd_flight_ports_gen.h`; `host/pd_flight_ports.c` lays those words over
the game's config when it has none (the session copy's one call). The function CRCs still gate each game. Once
gamedata gives those configs their flight, it finds nothing to add and can go. `--check` says when the header is stale.

## Not there yet

- One GBA core: mGBA (the 3DS's armGBA and gpSP recompilers are ARM11 code). The library's X: CORE pick does nothing here.
- No DS games (the Android app's melonDS isn't in the 3DS port this builds on).
- The layouts are fixed: the side-by-side one puts both screens at 4/3 (a GBA game at exactly 2x).
- RetroAchievements, co-op and the app's online features aren't in the 3DS port either.
