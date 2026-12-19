# QUALITY OF LIFE on every platform (map, 2026-12-13)

Which of the Android app's helpers (companion SETTINGS > GAMEPLAY > QUALITY OF LIFE, `SETTINGS_PAGES` in
`SettingRows.kt`, plus the battle page's and the field's helpers) each other build has. Found by reading each host's code,
not by playing: a row a host wires but that was never tried is still "yes" here.

- **iOS**: `shared-ui/src/iosMain/.../IosCompanionSettings.kt` (the shared Compose settings; a row shows where the host
  overrides its `*Supported`).
- **Desktop GBA / GB**: `libretro/pd_libretro.c` over `3ds/core`'s shared settings page (`pd_ui_settings.c`: a row is `N/A`
  unless the core sets its `host.*Supported`). Linux, Windows, Steam Deck, PortMaster and the Switch all run it (armGBA or
  mGBA under it).
- **Desktop DS**: the DS companion (`linux/libretro-ds/companion_ui.cpp`) on DSperate (`pd_ds_libretro.cpp`) and melonDS
  (`windows/ds-core`, Windows / Switch / aarch64).
- **3DS homebrew**: `3ds/host/*.c` (only retail English FireRed / LeafGreen / Emerald and the Game Boy games).

"GBA only" = the app itself offers it only on GBA (or Game Boy) games, so a DS build without it is at parity.

| Helper | iOS | Desktop GBA / GB | Desktop DS | 3DS |
| --- | --- | --- | --- | --- |
| WILD ENCOUNTERS | yes | yes | yes | yes |
| INSTANT TEXT | yes | yes | yes (Gen 4; Gen 5 `N/A`) | yes |
| AUTO-RUN | yes | yes | yes | yes |
| RUN INDOORS | yes | yes | GBA only | yes |
| AUTO REFILL | yes | yes | yes | **no** |
| REUSABLE TMS | yes | yes | yes (Gen 4; Gen 5 `N/A`) | yes |
| NO HMS NEEDED | yes | yes | melonDS (DSperate none, as the app) | **no** |
| EXP SHARE | yes | yes | yes | **no** |
| LEVEL CAP | yes | yes (getexp's agbcc shape; not the gcc hacks' own caps yet) | melonDS | **no** |
| LEVEL UP ALL (Monomyth) | yes | **no** | GBA only | not a 3DS game |
| TRADE EVOS | yes | yes | melonDS | yes |
| QUICK HATCH | yes | yes | GBA only | **no** |
| WILD PIN | yes | yes (no PIN on the HUD's WILD; no Royal Sapphire, Monomyth) | GBA only | **no** |
| OTHER VERSION (HG / SS) | **no** | not a GBA helper | **no** (the app: melonDS only) | not a 3DS game |
| SHINY ODDS | yes | yes (foes, and the starter / gifts on retail) | melonDS | **no** |
| SHINY ALERT | yes | yes | yes | **no** |
| ALWAYS CATCH | yes | yes | GBA only | **no** |
| EASY FISHING | yes | yes | GBA only | **no** |
| BOSS RETRY | yes | yes | yes | **no** |
| UNDO TURN | yes | yes | **no** | **no** |
| LOW HP BEEP | yes | yes | yes | **no** |
| FIELD POISON | yes | yes | GBA only | **no** |
| GAME CLOCK / SEASON | **no** | yes | melonDS | **no** |
| LAST BALL (battle) | yes | yes (agbcc's shape; not the gcc hacks yet) | a warning at one ball left | **no** |
| BATTLE COACH (battle) | yes | yes | **no** | **no** |
| HIDE BATTLE MENU (two screens) | one screen | no second-screen companion yet | **no** | **no** (has two screens) |
| POKéMON CENTER (summary's CENTER, HEAL) | yes | HEAL (the quick menu's tile); not the summary's CENTER | GBA only | **no** |
| PC anywhere, FLY, quick menu's REPEL / BIKE / ROD | yes | yes | PC / FLY | yes |
| FREE FLIGHT, FLY STYLE, FLIGHT AREA | yes | yes | FLIGHT AREA | yes |
| SCENE SPEEDS | yes | yes | melonDS | yes |
| NUZLOCKE | yes | yes | yes | yes |
| SPOILERS | yes | yes | **no** | **no** |
| SHINY HUNT tab | yes | yes (and the HUD's count) | yes | **no** |
| MISSIONS tab | yes (shared code) | yes (Rhythm and Mariomon 1.4.2 aren't desktop games) | not a DS feature | not a 3DS game |

## What stands out

1. **The desktop GBA core's rows that said `N/A`**: LEVEL CAP, BOSS RETRY and HEAL THE PARTY work there since 2026-12-13
   (desktop-parity.md), LAST BALL and SHINY ODDS (foes, starters and gifts). Left: HIDE BATTLE MENU, which waits for a
   second-screen companion on the desktop.
2. **ALWAYS CATCH and EASY FISHING** (new in 1.7.1): in the desktop GBA core since 2026-12-13 (`pd_rom_options.c`'s
   `pd_always_catch_find` / `pd_easy_fishing_find`, the 3DS host's file too); the 3DS host could wire them the same way.
3. **The 3DS port** has the field rows and little else: AUTO REFILL, EXP SHARE, NO HMS NEEDED, LOW HP BEEP, FIELD POISON,
   SHINY ALERT, QUICK HATCH, WILD PIN, UNDO TURN, BATTLE COACH, SPOILERS and SHINY HUNT are all in `3ds/core` or `linux/`
   already and run in the desktop GBA core: the 3DS host needs the same wiring as `pd_libretro.c` (and HIDE BATTLE MENU
   fits it, with its two screens).
4. **The desktop DS companion**: UNDO TURN, BATTLE COACH (Gen 4 / 5 damage rules first) and SPOILERS; OTHER VERSION on the
   melonDS core.
5. **iOS**: GAME CLOCK / SEASON and OTHER VERSION aren't wired in `IosCompanionSettings`.
