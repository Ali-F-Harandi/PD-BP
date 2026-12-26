# Desktop UI parity with Android (Linux, Windows, Steam Deck, Linux handhelds)

The desktop build (the SDL host in `linux/`, built for Linux, Windows and PortMaster; the three libretro cores) draws its
companion, HUD and quick menu with the C code it shares with the 3DS (`3ds/core/pd_ui*.c`, `pd_style.c`,
`pd_settings.c`). Android is the reference: every screen a player sees there should look and work the same here, at
every screen size below. **Decision (2026-11-23, the user's): the desktop UI stays in that C engine** (one UI for
Windows, the Deck, the handhelds and the 3DS); Compose Desktop (`ui-preview`) was the alternative, left aside because it
can't run on the handhelds or the 3DS. The features the desktop lacks (not how its screens look) are in
[desktop-parity.md](desktop-parity.md).

## Screen sizes

Every change is looked at with `python3 3ds/tools/desktop_preview.py` (after `make -C 3ds build/pd_preview`): the
companion's shots at the size the host gives it in each window below (`PD_PREVIEW_WINDOW`), both fonts, and
`3ds/build/desktop-shots/index.html` showing each at its real share of the window. `--only 1280x800,1920x1080` for a few.

| Window | What | Companion today |
| --- | --- | --- |
| 640x480 | Handheld 4:3 | fills the screen, 320x240 at 2x |
| 720x720 | Square handheld | window 320x270 at 2x |
| 1024x768 | TrimUI Brick | window at 2x |
| 1280x720 | 720p handheld | window at 2x |
| 1280x800 | Steam Deck | window 336x270 at 2x |
| 1366x768 | Small laptop | window at 2x |
| 1920x1080 | Monitor, docked Deck | window at 4x |
| 2560x1440 | 1440p | window at 5x |
| 3840x2160 | 4K (physical pixels: the exe is DPI-aware) | window at 8x |
| 3440x1440 | Ultrawide | window at 5x |
| 960x600 | A small desktop window | window at 2x |
| 800x1280 | Portrait window | fills a 400x480 canvas at 2x (CANVAS_MAX_H 480 leaves the bottom empty) |

The 3DS's own 320x240 (`make -C 3ds preview`) must stay as it is: the code is shared.

## Phases and status

- [ ] **0. Foundation**
  - [x] The size matrix (`desktop_preview.py`, `PD_PREVIEW_WINDOW`, `PD_PREVIEW_FONT`)
  - [x] Windows: per-monitor DPI awareness (`windows/pokedaisy.manifest`)
  - [x] Desktop window: opens at a size for the monitor (largest whole multiple of 240x160 in 85% of it), remembers its
        size, place and maximized state (`host.ini` `window=`, `window_pos=`, `maximized=`), F11 / Alt+Enter and a
        FULLSCREEN row (SCREEN group, companion SETTINGS and the game list's) on desktops only (`windowedHost`)
  - [x] FONT TYPE: PIXEL SMALL (Android's default since 2026-11-18) / PIXEL in the GB / GBA cores' SETTINGS (SCREEN, under
        DARK MODE; `settings.ini` `fontpixel=`), the companion only (the HUD and quick menu keep Pixel Operator)
  - [x] FONT TYPE in the DS core (`linux/libretro-ds/companion_ui.cpp` keeps its own settings)
  - [x] FONT SIZE (2026-12-21): the letters at `settings.ini`'s `fontsize=` percent on a finer canvas (`pd_text_size_set`;
        a pixel font in whole screen pixels rounded toward 100%, the smooth ones any size through the lent `size` op), in
        the game list, its menu and the companion's window; the list is eight sizes (no slider: a pick-list holds eight)
  - [ ] Portrait windows: a canvas past 480 rows only stretches the layouts (tried 400x640, 2026-11-23: the moves turn
        into tall empty cells); they want the app's upright layout (the game on top, the companion docked under it)
- [ ] **1. Look** (SUMMARY MINT under `retroStylePalette`'s blues, as Android since 2026-11-22)
  - [x] The palette in C (`pd_style.c`'s `RETRO`, light and dark), moved to a THEME's hue (`rehue` = NightColors.kt's
        `rehued`), turned on by the desktop cores (`pd_style_enable`; the 3DS keeps the OPTION look, pixel for pixel)
  - [x] Header bands (`pd_header_box`: SETTINGS, POKéDEX, SAVE STATES, NUZLOCKE, pick-lists, FLY / PLACES, notices),
        the list window's frame, striped rows, full-width section bands (`pd_section_title`), tab chips and the settings
        rail as keys (`pd_chip_face`), buttons as keys (`ui_button`); title windows stay white as in the app
  - [x] The dex's sections and MORE's tiles as keys (the summary's STATS / INFO stay Platinum buttons, as in the app)
  - [x] The DS core's companion in the style, with FONT TYPE in its SETTINGS (SCREEN, under DARK MODE)
  - [x] Battle INFO and SUGGESTIONS in cells (`pd_cell`, `pd_cells`): your card and moves blue, the foe's card and
        matchups red under a heading cell, the side words as tags
  - [x] The game list in the style (the host turns it on): the header a band docked to the top and right edges with
        its buttons as keys, the rail and cards in the list window's frame, SETTINGS' section bands and striped rows,
        TOOLS' cards; the host's menu, HOTKEYS and KEYBOARD under a header band (`pd_menu`)
  - [x] The summary's moves in cells (GBA and DS summaries), FOE DETAILS' card and moves in red cells with the YOU tag
  - [x] FOE DETAILS' facts (ABILITY, stats) in a cell; the game list's menu (header + list), legend and notices
  - [x] SETTINGS: the group rail on the desktop's list, a LOOK group (DARK MODE, THEME, FONT TYPE)
  - [ ] Folder tabs on the window's side (`FolderTab`), the header joined to its list (`OptionTitleWindow(joined)`)
  - [ ] `PanelHeader` bands, `GameTag` tags (12 px, notched corners, #424242 shadow)
  - [ ] Themes move the whole palette (`themedStylePalette`, `rehued`), the focus ring in the theme's opposite colour
  - [x] GAME COLORS (LOOK > IN GAME, 2026-12-21): `settings.myThemeInGame`, the game's hue in the THEME's place while a
        game runs (`pd_look_apply`: `pd_game_look_hue` from the skins' HUDs, the DS cores' `pd_look_playing` /
        `pd_ds_look_hue`), THEME greyed meanwhile; the rows in the companion (both cores) and the game list, CUSTOMIZE's
        IN A GAME. MODERN's buttons take the core's own colours (`pd_modern_ops.colors`, PD_LOOK_VERSION 2).
  - [ ] The game skins' own corners and a 3DS game's colour (XyTint); dark mode's windows
  - [ ] MODERN (VIEW in the game list's SETTINGS > LOOK, 2026-12-20). How it works: `struct pd_canvas` has a scale `s`
        (layout in canvas units, pixels `w * s` a row; `pd_canvas_init_scaled`), and the host gives the game list, its
        top layer and its menu canvases the window's own pixels while VIEW is MODERN or FONT TYPE is smooth
        (`main.c`'s `fine_scale`); RETRO stays one pixel a unit. `3ds/core/pd_modern.h` holds two sets of hooks,
        NULL unless a host installs them (`pd_modern_install`; the 3DS never does): shapes (round boxes, frames, soft
        shadows, `ModernButtons.kt`'s buttons, triangles, MODERN's letter case) and smooth text. `linux/modern/` is the
        desktop's: `pd_modern_draw.c` (AA shapes, the page, the logo, the category covers, icons from
        `gen_icons.py`'s copy of `ModernIcons.kt`), `pd_modern_text.c` (stb_truetype over Nunito / Atkinson, built in by
        `modern.cmake`), `pd_modern_case.c` (`ModernCase.kt` in C). `pd_style.c` has MODERN's palettes. A new install
        starts on MODERN with DARK MODE AUTO (`system_theme.c`).
    - [x] Stage 1: the game list (rail, header, pills, covers, cards, menus, SETTINGS, TOOLS), the host's menu, setup
    - [x] Stage 2 (2026-12-20): the companion window in the cores (GB / GBA, both DS cores, the desktop 3DS core). The
          core asks the host for its drawing (`PD_ENV_GET_LOOK`, `linux/pd_look_lend.h`): the host lends its op tables
          and says the window's scale, the core draws the window at that many pixels a unit (at most 4) with the ops
          on only around that draw (`pd_modern_suspend`), and sends a bigger picture the host shows 1:1 (its unit from
          the asked size, so `struct pd_companion` is unchanged). The raw writers go through `pd_at` / `pd_put` /
          `pd_blit_units` / `pd_units_begin` (game art stays pixel, drawn per unit). The HUD, quick menu, the web
          panel and the other screen stay pixel. VIEW and the five FONT TYPEs are in the companion's LOOK group.
          Left: the Game Boy games' own MODERN look.
    - [x] The companion filling a small screen (2026-12-21): the same at the panel's pixels, the core's frame that
          many times larger within the maximum it told the frontend (a 640x480 handheld: 320x240 at 2), taps divided
          back; not while the web page reads the frame live (GB / GBA `fill_fine`, both DS cores).
    - [x] CUSTOMIZE (2026-12-21): the game list's SETTINGS > LOOK, on setup's pages (`customize_start`): VIEW, THEME +
          DARK MODE, TEXT (FONT TYPE + FONT SIZE), TAB BAR, PICTURES, BATTLE, ALL SET with the count and UNDO ALL
          (`czBefore`).
    - [x] MY LOOK's APP BACKGROUND (2026-12-21): a PNG behind the game list (`look_choose`, `DATA/look/app-background.png`,
          16 MB / 2048 a side as `LookLimits`).
    - [x] MY LOOK's COMPANION BACKGROUND (2026-12-21): `settings.companionBg` (DEFAULT / MY PICTURE / SAME AS APP), the
          cores ask the host for it at their canvas's pixels each draw (`PD_ENV_GET_BACKDROP`, `pd_look_backdrop_use` in
          `pd_look_lend.h`, `pd_ui_backdrop_hook`; the DS shell's own backdrop gives way the same), dimmed in DARK MODE.
    - [ ] Stage 3: COMPANION BACKGROUND's row in the companion's SETTINGS, themes made / added (CREATE A THEME, packs),
          its own fonts (a font reader made for untrusted files, not stb_truetype), CUSTOMIZE's HOME step (no HOME tab
          settings on the desktop yet) and a live companion preview, a moving page
- [ ] **2. Companion screens**: party (+ held item marker), summary + move page + LEARN, bag (favorites, sort, USE / GIVE /
      TAKE, TM learners), map (FLY, PLACES, region flip), guide, dex sections, battle INFO / SUGGESTIONS / FOE DETAILS,
      boxes (WITHDRAW / DEPOSIT, the move animation), card, states, nuzlocke, MORE's tile grid, HELP reader, achievements
      (rcheevos on desktop)
- [ ] **3. Settings** (done 2026-12-21: the QUALITY OF LIFE and BATTLE pages and SPEED / DISPLAY OPTIONS with chevrons
      in the GB / GBA companion (`pd_ui_settings.c`'s PAGES, desktop cores only: `hasCoreRows`), QUALITY OF LIFE and
      BATTLE in both DS cores (`SubQol` / `SubBattle`), `pd_option_row.opens`' chevron, GROUP TABS, the game list's
      SETTINGS search): `SETTINGS_GROUPS`' order, DESCRIPTIONS (no row carries one on the desktop yet), NEW tags, a
      page's title back arrow in the DS cores (B only there), translations of the host's rows
- [ ] **4. Library and tools** (done: the header band, SORT BY NAME / LAST PLAYED / DATE ADDED as a pick-list, the NEW
      tag, SEARCH in the header, INFO in a game's menu, a right click for a game's menu, the game list's and the host
      menu's text translated through `pd_tr` with LANGUAGE; 2026-12-21: REPLACE COVER's picker of SteamGridDB icons,
      `pick_open`; hidden games, RENAME and TOOLS' editor / trade / collection were in already): WHAT'S NEW (which notes:
      the app's are Android's), folders (done 2026-12-20: first-time setup as the app's pages: welcome with
      LANGUAGE / DARK MODE / IMPORT SETTINGS FILE, ROMS, SAVES, BUTTONS, GAME MEDIA, COVER ART, MAKE IT YOURS); TOOLS' SAVE EDITOR / TRADE / COLLECTION from the 3DS's
      C editor (`pd_library_saves.c`)
- [ ] **5. Desktop and Deck behaviour**
  - [x] The wheel scrolls the companion's list under the pointer (`pd_ui_wheel`); a right click opens a game's menu in
        the game list (`library_menu_at`); the companion window's X beside its corner (the host's `companion_close_key`)
  - [x] Text entry where it's needed so far (SEARCH: SDL text input, Steam's keyboard in Game Mode); the window
        no smaller than 320x240
  - [x] 2026-12-21: paste and an on-screen keyboard in every text box (`osk.c`), our own file browser for controllers
        (`browse.c`), pick-lists for SETTINGS rows, several ROMS FOLDERS + ROM files, ALSO LOOK IN, SAVE STATES' folder,
        the header's + (ADD GAMES) and REFRESH, progress bars with the work on a thread (`busy_run`), smooth CJK in MODERN
  - [ ] Hover, file pickers (Windows' own, the desktop portal / zenity on
        Linux), `%APPDATA%` or portable, Deck touch, button legends per controller
- [ ] **6.** The companion in a second window on a second monitor: moved to [desktop-parity.md](desktop-parity.md)'s
      phase 1 (GitLab #14: dual-screen handhelds on Linux)

## Found so far

- The desktop draws Pixel Operator everywhere; Android's companion is PIXEL SMALL by default.
- The companion's SETTINGS is the old OPTION look (white title window, grey list); only its rows are banded.
- Portrait: the menu canvas stops at 480 rows (`CANVAS_MAX_H`), so an 800x1280 window shows 400x480 at 2x with a third
  of the window empty.
- The host's rows (A/B BUTTONS, LCD FILTER ...) aren't translated (FULLSCREEN is, in `3ds/tools/tr_3ds.txt`).
- `make -C 3ds preview` and `test-scroll` failed on dev (2026-11-23): the script's tap on SAVE STATE (id 602) found no
  row since SETTINGS was regrouped (the row sits past the list's view). Fixed: the script scrolls to it first.
- `3ds/tools/parity_audit.py` covers the per-game data side of parity (which ROM has which tab / table); this plan is the
  UI side.
