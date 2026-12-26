# Desktop feature parity with Android (Linux, Windows, Steam Deck, PortMaster, Switch) (plan, 2026-12-13)

Android is the reference. This plan lists what a player on the desktop host (`linux/`: Linux PCs, the Steam Deck, the
Linux handhelds and PortMaster, Windows; and the Switch's `.nro`, the same host built with libnx) can't do that they can
on Android, ordered by what players complain about first. It's the **feature** side; the look and layout of the screens
the desktop already has is [linux-ui-parity.md](linux-ui-parity.md), and the crash reports
[desktop-bug-reports.md](desktop-bug-reports.md). The Switch's own build steps stay in [switch-port.md](switch-port.md).

The desktop UI stays in the C engine shared with the 3DS (`3ds/core/pd_ui*.c`, the DS core's
`linux/libretro-ds/companion_ui.cpp`): the decision in linux-ui-parity.md. A feature that's Kotlin on Android (most of
them) is ported to C there, kept in step the way `3ds/core` already is with `Gen3Mon.kt` (a "keep in sync" note on both
sides), or generated from the Kotlin / gamedata like `pd_configs_gen.h`.

## What players say (2026-12-13)

- **"The Windows/Linux version is too bland"** (Discord #beta-feedback, 27 messages from 2026-11-29): no QoL, no
  RetroAchievements, covers can't be changed, the single screen didn't work on Windows, Gen 4 on the Deck clunky (the HUD
  far too big, no EXPAND or upscaling for DS). 1.7.1 beta 1 brought most of that. On 1.7.1 beta 4 (2026-12-12, Windows,
  Platinum) what's still missing: battle buttons beside the text box, the bag and menus as a pop-up over the game rather
  than swapping the whole screen, the same for the touch screen / Poketch, rain and snow only inside the 4:3, no way to
  set the DS's resolution.
- **No second screen on Linux**: Armada Linux on the Thor, "a deal breaker" for DS games (GitLab #14, a Discord thread).
- **The Switch preview runs badly** (three reports on 1.7.1 beta 2 / 3): choppy sound and a low frame rate in GB, GBC and
  DS games; Boundless Black 2 v1.0.9 isn't listed in the game list.
- **Smaller ones**: no in-app update on the Deck (players download each build by hand); "keyboard only" on Windows and the
  Steam Controller not working on its own; Windows wanted a ROM folder (since there: `ROMS FOLDER`); 1.7.0 beta 1 flagged
  by Defender (zlib1.dll, gone since 049edb8be); players ask whether release notes will say what changed for desktop.
- **Open GitLab issues on the desktop**: #6, #7, #8, #13 (Windows DS core, >60 Hz stutter, the companion at 1024x768),
  #11, #12 (the HUD at 4:3 and after the save screen), #14 (dual screen), #16 (macOS).

## Already there (don't redo)

So nobody ports what exists: the GB / GBA companion has PARTY, BAG, MAP, GUIDE, DEX, BATTLE (INFO, SUGGESTIONS, FOE
DETAILS, ONE-TAP MOVES), CARD, STATES, BOXES, NUZLOCKE, ACHIEVEMENTS and HOME; HUD, QUICK MENU, EXPAND with ZOOM and the
four AUTO ZOOM rows, FREE FLIGHT and FLY ON, PC anywhere, the GBA QoL rows (WILD ENCOUNTERS, INSTANT TEXT, AUTO-RUN, RUN
INDOORS, AUTO REFILL, REUSABLE TMS, NO HMS NEEDED, EXP SHARE, LEVEL CAP, TRADE EVOS, SHINY ALERT, BOSS RETRY, HEAL THE PARTY,
LOW HP BEEP, FIELD POISON, LAST BALL, SHINY ODDS, ALWAYS CATCH, EASY FISHING: `support/features.toml` now), REWIND, cheats, RetroAchievements (`linux/ra.c`), bug reports, cloud sync (`POCKET_CLOUD`,
off as on Android), TOOLS (SAVE EDITOR and TRADE SAVES for GBA saves, PATCH A ROM, COLLECTION, PAL PARK, POKé TRANSFER,
LINK PLAY), SDL controllers with gamecontrollerdb. The DS core has its own companion with SWAP SCREENS, SINGLE SCREEN,
DS RESOLUTION, COMPANION VIEW, the battle strip (both cores), and the QoL rows that are its own (WILD ENCOUNTERS,
AUTO REFILL, EXP SHARE, INSTANT TEXT, REUSABLE TMS, BOSS RETRY, LOW HP BEEP, SHINY ALERT).

## Phases

Each item names Android's code, where it goes on the desktop, and how to check it. A player-facing item also updates
docs/manual's linux.md / windows-install.md / switch.md, which list the desktop's `N/A` rows today.

### 1. What players are asking for now

- [x] **The DS QoL rows on the melonDS desktop core** (`windows/ds-core`: Windows, the Switch, the aarch64 packages'
      second DS core). NO HMS NEEDED, LEVEL CAP, TRADE EVOS, SHINY ODDS, FIELD POISON, CHEATS, FLY STYLE and RUN INDOORS
      said `N/A` on both desktop DS cores. Android runs them on melonDS through the same engine this core links
      (`pk_nds.cpp`, `pk_nds_call.cpp`, `pk_nds_field.cpp`); DSperate has none of them in the app either.
  - [x] NO HMS NEEDED (2026-12-13): `pk_ndsm_set_hm_free` / `pk_nds_set_hm_owned` each frame on DsHmFree's carts
        (`hm_free_supported`, retail dumps only: the app's hack proofs, `DsRetailCode`, aren't ported), FLY from the
        companion with anyone while it's on.
  - [x] LEVEL CAP (2026-12-13): `ds_level_cap` (guide_view.cpp) = LevelCap.next over the desktop's NEXT BOSS teams,
        `pk_ndsm_set_level_cap` each frame on the six carts the engine patches; the row says `LV n` as the app's.
        Checked against `LevelCapTest`'s DS saves.
  - [x] TRADE EVOS (2026-12-13): the engine's CHECK while the summary is up on a free field, `START EVOLVE` in the
        summary's footer (DEPOSIT's place) running START; DsTradeEvo.CARTS (retail dumps only). No confirm step yet.
  - [x] CHEATS (2026-12-13): the game list's `<saves>/pokedaisy/cheats/<CRC32>.cheats` parsed as DsCheats.words, into
        `pk_ndsm_set_cheats` while the row is on; PD_ENV_SET_CHEATS_ACTIVE for RetroAchievements. A probe code checked
        writing RAM on Platinum.
  - [x] SHINY ODDS (2026-12-13): `linux/libretro-ds/shiny_odds.cpp` = ShinyOdds.DsRoller, the app's pick-list, on
        DS_VERIFIED's carts; `ds-shiny-odds` runs it on the app's three `*_shiny_window` dumps. The host idles
        RetroAchievements on PD_ENV_SET_SHINY_ODDS_ACTIVE.
  - [x] FIELD POISON, FLY STYLE, RUN INDOORS: GBA-only in the app as well (`N/A` on a DS game there), so `N/A` on
        the desktop DS cores is parity. Nothing to port.
- [x] **The battle strip on melonDS**: the DSperate core's strip (`battle_strip.cpp`) on the melonDS core too
      (`pd_ds_overlay.cpp`'s `overlay_strip_*`, drawn by `pd_ds_core.cpp`'s compose over the top screen's lower rows,
      handed to a host that draws `PD_ENV_SET_TOUCH_PANEL`, else into the canvas; its picks are taps on the game's touch
      screen). Checked headless on HeartGold with the player's save (a wild battle started by a field script, FIGHT and a
      move picked from the pad, on ONE SCREEN and on EXPAND). `DS CORE`'s value no longer goes by `hasBattleStrip`
      (`isMelonds`).
- [x] **DS menus as pop-ups over the game** (beta 4 report; 2026-12-15 on the melonDS core: `pd_ds_core.cpp`'s
      `update_held`, the DSperate core's fieldFrame / fieldMenuFlow rules: the free field's picture, EXPAND's canvas
      too, held from X to the page and back, one-screen pages floating over it, two-screen pages side by side over it,
      R2 floating the touch screen on ONE SCREEN / PIP. Checked headless: Platinum's X menu, bag and Poketch, HeartGold's
      Pokedex, with and without EXPAND). Android's ONE SCREEN layout floats the touch screen over the
      dimmed game when the game wants it (`DsTouchWindow`, `PK_NDS_FIELD_TOUCH` / `_TOUCH_ONLY` / `_TOP_ONLY` from
      `pk_nds_field.cpp`), and the strip's battle buttons sit beside the text box (`DsBattleMenu`). The desktop swaps
      the whole screen. The field read already gives the flags: draw the float in the DS core's frame.
- [x] **Weather past the 4:3 on DS EXPAND** (rain and snow stop at the DS's edges on melonDS; 2026-12-15): the DS wide
      renderer (`pk_nds_wide.cpp`, shared, so Android's DS EXPAND gets it too) carries the field's weather sprites into the
      margins as the GBA's does (`setupWeather`: the sprites over the 3D, six or more across three of the screen's four
      columns, tiled as the screen repeats; never in a battle, `pk_nds_wide_in_battle`). The blizzard's BG sheet was
      already carried. Checked headless on HeartGold's Route 33 (rain), the margins with and without it.
- [ ] **DS RESOLUTION on Windows**: the row was always `N/A` there: the Windows build never defined `PK_NDS_GL`. Defined since
      2026-12-15 (`windows/ds-core/pk_nds_gl_desktop.cpp`, shared with the Mac, where 2x to 4x were seen headless). Left: try
      it on a Windows PC, and say why in the row's grey line when the renderer can't start.
- [x] **The DS and 3DS games' parity batch of December 2026** (docs/plans/3ds-ds-parity.md; 2026-12-15), on one screen: the DS
      cores' DS 60 FPS, BATTLE ZOOM, layouts sized as Android's and the start language; the whole 3DS companion
      (docs/plans/macos-port.md's "The 3DS companion"). Left on DS: damage ranges and double battles in the strip, LEARN's
      verdicts, the POKéMON switch and LAST BALL's throw (Android's second-screen battle controls), STEADY music.
- [x] **The companion on a second screen** (GitLab #14; linux-ui-parity.md's phase 6 moved here; 2026-12-17, from Gustavo
      Campos Padua's branch): a second window on the second display, or one window split over both panels (BananaOS), a DS
      game's touch screen there, SWAP SCREENS / SINGLE SCREEN, the game list's second page. `linux/README.md`'s "Two
      screens". Checked headless, and under Sway with two outputs and ROCKNIX's window rule.
  - [ ] Try it on devices: the RG DS Plus (BananaOS, PortMaster), the RG DS on ROCKNIX, the Thor on ArmadaOS.
  - [x] ArmadaOS's Game Mode: gamescope keeps the lower panel to itself, so the host asks it for a DRM lease
        (`linux/second_panel.c`, 2026-12-17). Checked against a stand-in gamescope and kernel only, not on a device.
        The design is under [the lower panel in ArmadaOS's Game Mode](#the-lower-panel-in-armadaoss-game-mode).
  - [ ] Try that on a Thor with ArmadaOS (the two players of GitLab #14).
  - [x] ArmadaOS's Desktop Mode (Plasma on Wayland): both windows opened on the upper screen (a player's Thor, 1.7.2-beta.2);
        they start fullscreen now, each on its own. Checked under KWin with two virtual screens, not on a Thor.
  - [ ] Show the companion as a window of ArmadaOS's lower session instead, which its developers prefer to a lease (same
        section, "The other way").
  - [x] HIDE BATTLE MENU while the companion is on the second screen (2026-12-22): FireRed, LeafGreen and Emerald's engine
        (`menu_hide_*` in `pd_libretro.c`), played headless on Emerald with one window across both screens. Gen 2 as on
        Android isn't there yet, nor is a try on a real pair of screens.
- [ ] **Switch speed and sound** (switch-port.md's step 9): ask the three reporters for a `test-runs.txt` run
      (switch.md) and read their `test-results`; GB / GBC too, which run on mGBA's GB core and shouldn't be slow, so
      look at pacing and the audio queue first.
  - [x] Why Boundless Black 2 v1.0.9 isn't listed (2026-12-13): the firmware's own folders (`POCKET_ROM_DIRS`, PortMaster)
        list a `.nds` only by a retail code's first letters, and every Boundless build is `IMWE`: `pokemon_rom` takes that
        code whole now. The Switch's own folder didn't list it either (2026-12-15): its path, `sdmc:/switch/...`, was split at
        its colon with `POCKET_ROM_DIRS`' separator and read as a firmware's folder, so no folder in it was opened either.
- [ ] **A new version notice.** The version to compare is in since 2026-12-16 (`linux/pd_version.h` is the app's
      versionName, written by `make bump`). The game list checks `/api/releases/v1/releases.json` (the same JSON as
      `AppUpdater.RELEASES_API`) once a day, betas only with a BETA UPDATES row, and says a version is out with its file
      for this build; OPEN opens the download page. Installing it is a later step (Windows can't replace a running exe;
      the Deck's folder can be). Not on the Switch, which never goes online.
- [ ] **Controllers**: the "keyboard only on Windows" and the Steam Controller reports: ask which controller, then check
      SDL's mapping and the hint for Steam's virtual pad (`SDL_HINT_GAMECONTROLLER_IGNORE_DEVICES`).
- [x] **Release notes**: a "Desktop" part in each release's notes, so players don't have to try each build to see what
      reached them (2026-12-13: docs/RELEASING.md's release steps and the release skill's notes section ask for it).

### 2. Android's GBA features the desktop lacks

(2026-12-13: the GBA rows below were built and run headless on the mGBA build of `libretro/pd_libretro.c`, the core the
Switch runs GBA games on. The armGBA build, which Linux and Windows run them on, can't load a game on a Mac (its
recompiler), so it was run on Linux the same day: Ubuntu 22.04 arm64 in a Lima VM on the Mac (`limactl`, vmType vz;
Docker wouldn't start), the three cores and the host built there, the host's whole ctest with the cores passing
(`linux-host-test` included), then each row below run through `libretro/test/pd_lr_host.c` on armGBA with the players'
saves (armGBA's boot takes ~850 frames longer to reach the title's menu, so the scripted presses move with it). Windows: all three cores
cross-built on the Mac with Homebrew's `mingw-w64` (a CMake toolchain file naming `x86_64-w64-mingw32-gcc`, the armGBA
core with `-DARMGBA_JIT=OFF` as CI builds it, the DS core over the repo's zlib built the same way) and every changed host
file compiled as Windows code with the build's `-include windows/include/pd_win_compat.h`; the host itself wasn't linked
(no MinGW SDL2 here) or run.)

All Kotlin on Android, none in `3ds/core` / `linux` today. In order of how many games they reach and how much they're
asked for:

- [x] **GAME CLOCK / SEASON** (new in 1.7.1): small, and on every GBA game with a clock.
  - [x] The DS games on the melonDS core (2026-12-13): the rows per game in the DS shell, `game_clock_offset` (GameClock.offsetSeconds)
        into `pk_ndsm_set_clock_offset`, applied as it changes.
  - [x] The mGBA core (2026-12-13): Gold / Silver / Crystal everywhere, the GBA games where mGBA runs them (the Switch): the
        shared SETTINGS row (`SETTING_GAME_CLOCK`, `host.gameClockSupported`), kept per game in `pokedaisy/clock-<sha1>`, mGBA's
        `RTC_WALLCLOCK_OFFSET` (checked: NIGHT reads 23:xx on Emerald and Crystal).
  - [x] armGBA (the desktop's GBA games, 2026-12-13): its libretro layer sets the cartridge clock itself every frame
        (`libretro/clock.c`: the device's time plus its CLOCK OFFSET option, which wins over `gpio.clock`'s hook, so the
        hook did nothing), so GAME CLOCK answers that option (`armgba_clock_days` 0, `armgba_clock_hours` the offset in
        whole hours) and raises an option update when it changes. Checked on Linux: Emerald's clock latched at 07:17 on
        MORNING, 13:18 on DAY, 23:18 on NIGHT, the device's 10:17 with it off.
- [x] **SCENE SPEEDS** (2026-12-13): the GBA / Game Boy core works out the scene the app's way (`PlaybackPolicy.scene`:
      the party / bag in a battle or a menu screen, the battle, a text box, surfing, biking) and hands the speed to the host
      (`PD_ENV_SET_SCENE_SPEED`), which paces it in place of GAME SPEED while FF is off; GAME SPEED itself shows and works for
      those games too now (the core used to send it as 0, which also put the DS core's back to 1x). Checked headless: the
      START menu in Emerald sends TEXT's 2x and closing it puts GAME SPEED back. MENU needs EXPAND's menu read (a game it
      supports), and counts only once the player has walked the field (the title isn't a menu, as in the app): Emerald's
      Pokedex sends MENU's speed at a 16:9 panel, its title nothing; the same on armGBA on Linux. The melonDS DS core the same way from its field bits (MENU, BATTLE, TEXT, SURF, BIKE), its rows on SPEED
      OPTIONS; DSperate keeps them N/A.
- [x] **UNDO TURN, QUICK HATCH, WILD PIN, BATTLE COACH, MAP ITEMS, MAP OPENS ON**: each a small port of its Kotlin
      (`QuickHatch.kt`, `WildPin.kt`, ...) to the C companion.
  - [x] QUICK HATCH (2026-12-13), GBA core: the shared row and the summary's HATCH (`PD_ACTION_QUICK_HATCH`), `quick_hatch`
        (hatchSoon's calls through the config's `partyFns`). English FireRed / LeafGreen / Emerald (`game.retail`) and English
        Ruby / Sapphire (the static gSaveBlock1): checked headless on Emerald, Sapphire rev 1 and FireRed rev 1 with the
        players' saves, the lead made an Egg, HATCH, one step, "Huh?", the scene, IS_EGG 0. The other languages' carts by
        their known hash and No-Intro name (German Emerald checked the same way; Legacy, Recharged, Glazed stay off).
        Kaizo too (its own entry's name; checked the same way). The same five hatch on armGBA on Linux. English Heart and
        Soul v2.0.6 too (by its hash: MON_DATA_IS_EGG 54, its u32 counter at 0x386C set to 255), hatched headless with the
        player's save (the lead made an Egg, HATCH, one step, "Huh?", the scene, IS_EGG 0). Royal Sapphire: the desktop
        doesn't know v1.7's hash yet and its ROM isn't on the Mac.
  - [x] UNDO TURN (2026-12-13), GBA core: the app's GameBattleUndo in `pd_libretro.c` (a ring of three in-memory states,
        `undo_tick` / `undo_turn`), the shared row in QUALITY OF LIFE (`SETTING_UNDO_TURN`, `undoturn` in settings.ini; `OFF IN A
        NUZLOCKE RUN`), its purple square in the INFO / SUGGESTIONS bar, on the GEN 4 controls' corner and the GEN 5 plate (the
        GBA games have the battle buttons since BATTLE COACH). Read every frame, a menu's way to the next
        (FIGHT's move list) passes through BUSY for ~30 frames, so a turn has gone by only after UNDO_SETTLE (90) frames out
        of the menus. Any other load (the host's slots, a rewind step) empties the ring in `retro_unserialize`. Checked
        headless on Emerald: three DISABLE turns, UNDO twice, its PP 18 -> 19 -> 20 and the HP back, a tap on the square.
  - [x] WILD PIN (2026-12-13), GBA core: the PINs on GUIDE > HERE (`pin_button` in pd_ui_guide.c; A on a seen row with the
        D-pad), the shared row in QUALITY OF LIFE (`SETTING_WILD_PIN`, `wildpin`, ON by default), `wild_pin_*` in
        `pd_libretro.c`: the map's slot array for the method (`pd_wild_pin_addr`: vanilla's one-set headers) written over in
        the running ROM, every slot the species at its own lowest and highest level there; it ends on the frame a wild battle
        starts (a trainer's keeps it), on another map, on UNPIN, WILD PIN OFF or a NUZLOCKE run. The companion reads the
        game's slots meanwhile (`game.shadow` in `pd_rom_at`: HERE's odds stay the game's). Achievements idle while one is
        in and through its battle (PD_ENV_SET_SHINY_ODDS_ACTIVE). English FireRed rev 1, LeafGreen, Emerald, Ruby /
        Sapphire rev 1 / 2 and randomized FireRed / Emerald, as the app (Royal Sapphire, Monomyth, Modern Emerald and the
        expansion's time-of-day sets not yet). Checked headless on Emerald's Route 114: SEVIPER (9%) pinned, the first
        encounter SEVIPER Lv16, the slots back on that frame, PINs greyed in the battle and back after it. No HUD WILD yet.
  - [x] BATTLE COACH (2026-12-13), GBA core: the GBA games got the BATTLE tab's buttons first (the shared battle input,
        `pd_binput`, as the 3DS has it: `battleInputOn` in `pd_libretro.c`, a pick writing the menu cursor through
        `pd_lr_write_memory`). The numbers are `3ds/core/pd_battle_numbers.c` (the app's OneTapNumbers / DamageCalc /
        coachPlan in C, Gen 3's rules, checked in `host_display_test` against the app's hand-worked cases), drawn by
        `pd_ui_coach.c`: the advice line in your balls' place, the foe card over the moves (one line on a short pane), each
        move's KO FIRST / SAFE / MAY FAINT / FAINTS, the better switch-in's icon on ONE-TAP's POKéMON; GEN 5's bands and
        plates too. SPOILERS on HIDE keeps the foe's moves and Speed out. The row (`SETTING_BATTLE_COACH`, `battlecoach`,
        OFF) where the original games' move effects are known (`pd_move_effect_name`, from `gen_save_tables.py`). Checked
        headless on Emerald's Route 114: a wild battle, the line and the card (Speeds 16 vs 82), PSYCHIC picked from the
        companion and the foe knocked out as the coach said, in GEN 4 and GEN 5 with ONE-TAP MOVES on and off.
  - [x] BOSS RETRY, LEVEL CAP, HEAL THE PARTY (2026-12-13), GBA core: three QUALITY OF LIFE rows the shared page drew as
        `N/A`. BOSS RETRY is the app's GameBattleRetry in `pd_libretro.c` (`boss_tick`: a trainer battle's start kept in
        memory, a battle ending with the party fainted opens the companion on `PD_OVERLAY_CONFIRM_RETRY`, the app's card's
        words; RETRY loads it back, UNDO LOAD can take that back; any other load drops it, UNDO TURN's keeps it). LEVEL CAP is
        LevelCap.kt's getexp checks (`pd_qol_level_cap_find`, from EXP SHARE's getexp) and its `next` (`pd_level_cap` in
        `pd_guide.c`: the League as one run), rewritten every 120 frames as the cap moves, the row showing `LV n`. HEAL THE
        PARTY is the quick menu's HEAL (PokemonCenter.kt's script at 0x0203FFD8, HealPlayerParty proven at gSpecials' entry
        0: `heal_supported` in `linux/field_items.c`), ON by default as the app's tile. Checked headless on Emerald: a
        trainer battle lost (a CodeBreaker code fainting the party, `pd_lr_host`'s new `-c`), the question, RETRY back in the
        battle at full HP; caps 42 (Emerald, six badges) and 63 (FireRed, the champion), a Lv50 lead getting no EXP with the
        cap on and 322 with it off; HEAL from 5/81 to full. Not the gcc hacks' own caps (Heart and Soul's challenge cap,
        Modern Emerald's) or the summary's CENTER.
  - [x] LAST BALL (2026-12-13), GBA core: the app's GameLastBall / throwBall in `pd_libretro.c` (`ball_tick`,
        `ball_throw`): `pd_qol_ball_find` (BattleBall.find's agbcc shape, from the config's CompleteWhenChoseItem and
        controller funcs), BAG picked through the battle input, the controller caught at OpenBagAndChooseItem, RemoveBagItem,
        gSpecialVar_ItemId, CompleteWhenChoseItem and the fade turned round. The button over the move places' left corner
        and first in ONE-TAP's row (`last_ball_button` in pd_ui_battle_controls.c, GEN 4 only as in the app); the last ball
        learned from a count dropping, kept in `lastball-<sha1>`; a full party throws only with a box that has room (read
        once a battle). Checked headless on Emerald: a Great Ball thrown from the button, the game's throw and shakes, no
        bag screen. Not BattleBall's gcc shape (the expansion hacks).
  - [x] SHINY ODDS (2026-12-13), GBA core: `3ds/core/pd_shiny_odds.c` = ShinyOdds.Target / Roller / shinyPersonality
        (foes only), on the games whose hash gives a shiny check (`pd_shiny_gen.c` now carries PLAINTEXT_SHA1S /
        NATIONAL_SHA1S too); the shared row is the app's pick-list (`shinyodds`, an index into `pd_shiny_odds` in `pd_shiny_odds.c`, as the DS cores' `ds_shinyodds`: new choices go at the
        end, `1 IN 1` since 2026-12-21);
        achievements idle through PD_ENV_SET_SHINY_ODDS_ACTIVE, shared with WILD PIN (`ra_idle_say`). Checked headless on
        Emerald (a scratch build at 1 in 1: the wild foe in its shiny colours, its record valid) and 3000 made personalities
        (shiny, nature / gender / ability / UNOWN's letter / WURMPLE's branch kept). Its starters and gifts (GiftWatch, the
        same day) on the retail carts: `pd_shiny_gifts`, the field from EXPAND's scene (FIELD / TEXT / OVERLAY), forgotten on
        a state load or after the setting was off; `make -C 3ds test-shiny-odds` (CI's Linux job) runs every rule over a
        memory of its own, and Emerald's boot at 1 in 1 touched only the wild foe, not the party the save loaded.
  - [x] ALWAYS CATCH and EASY FISHING (2026-12-13), GBA core: AlwaysCatch.kt / EasyFishing.kt's finders in
        `3ds/host/pd_rom_options.c`, the patches applied with the other options; ALWAYS CATCH out during a Nuzlocke run
        (`catch_tick`) and achievements idle while it's in (`ra_idle_say`, with WILD PIN and SHINY ODDS). Found where the
        app finds them (retail in every language, Glazed, Modern Emerald's catch; not the CFRU hacks' catch). ALWAYS CATCH
        played headless on Emerald: the Great Ball that broke free with it off caught the foe with it on. EASY FISHING not
        played (no save at a fishing spot).
  - [x] MAP OPENS ON and MAP ITEMS (2026-12-15), the GBA cores: the AREA map itself first, `3ds/core/pd_area_map.c`
        (AreaMap.kt / AreaMarkers.kt in C: the area's floors and their labels, a floor drawn from the ROM, its item balls
        and hidden items), its tables `pd_area_maps_gen.c` from `gamedata/gen3/area_maps.toml` by `3ds/tools/gen_area_maps.py`
        (keyed by the ROM's CRC32, `host.romCrc`, offered where `host.areaMapSupported`). The MAP tab's AREA map pane in
        `pd_ui_map.c` (the place and floor in a bar with ME / REGION MAP / ZOOM, the floor chips, the head, the markers, a
        click naming one) and the region map's AREA MAP; MAP OPENS ON (pick-list) and MAP ITEMS rows in COMPANION
        (`mapopens` / `mapitems`). `make -C 3ds test-area-map` checks the app's AreaMapTest cases on FireRed rev 1, Emerald
        and Unbound; seen headless on Emerald's Route 114 (fitted, ZOOM, a ball named, REGION MAP / AREA MAP). Left: pinch / drag zoom (the button's two sizes only), the 3DS port (its memory). The Game Boy games (2026-12-15): `3ds/core/pd_area_gb.c` ports Gen1AreaMap / Gen2AreaMap (Red, Blue, Yellow in every language, Gold, Silver, Crystal: floors by warps / landmark, the cart's blocks in the game's palettes, Gen 2's live wBGPals1 on the snapshot, `gbBgPals`), behind `pd_area_tables_for`'s Game Boy row; `make -C 3ds test-area-gb` checks the app's Gen1AreaMapTest / Gen2AreaMapTest cases; seen headless on Crystal's Route 29. A Game Boy town or route has five blocks of each map it joins round it, 60% as bright, the rest see-through (AreaMap.stitch; the floor's `originX` / `originY` place the head, the markers and the HUD's minimap), the same sizes as the app's on all five carts. The region map's tile cursor (`pd_focus.inc`) stays off an AREA map (`pd_ui_map_area_shown`): it was drawn on a meaningless spot there. The HUD's minimap the
        same day: `pd_ui_area_minimap` hands `hud_state.area` the player's floor a quarter size (`pd_area_shrink`) with
        MAP ITEMS' dots where the MAP tab shows the AREA map (seen on Route 114 with MAP OPENS ON at AREA MAP). A picked
        place's AREA map too (`pd_area_place_map`, AreaMap.placeMap: every header read once per ROM; the region map's AREA
        MAP on a pick, REGION MAP / BACK back; seen on Fortree City).
- [x] **EXPAND MENUS, SIDE BARS**: `pk_wide.c` already does EXPAND MENUS' drawing (`drawMenuRegion`); the host only needs
      the row. SIDE BARS: BLACK / a picture beside the game.
  - [x] EXPAND MENUS (2026-12-13): the shared SETTINGS row (`SETTING_EXPAND_MENUS`, `host.expandMenusSupported`, `expandmenus`
        in settings.ini) under ASPECT / AUTO ZOOM IN while EXPAND is on, the GBA core's `pk_wide_menu_bars`. Seen on Emerald's
        Pokedex in the test host at a 16:9 panel (`-o pokedaisy_panel=1280x720 -o pokedaisy_aspect=expand`): black bars
        off, its back layer to the edges on; the same on armGBA on Linux.
  - [x] SIDE BARS (2026-12-13): the shared SETTINGS row (`SETTING_SIDE_BARS`, `host.sideBarsSupported`, `sidebars` in
        settings.ini) DEFAULT / BLACK / MY PICTURES, pictures `look/bar-left.png` / `bar-right.png` in the cores' pokedaisy
        folder (`linux/side_bars.c`: cropped to fill each side, one picture serves both). The GBA core fills the margins it
        draws itself (a Game Boy game, EXPAND's view narrower than the canvas) and tells the host (`PD_ENV_SET_SIDE_BARS`),
        which fills the window round the frame; both DS cores' `ds_compose` take BLACK and MY PICTURES in place of the blur.
        Seen on Emerald's intro in pokedaisy-linux at 1280x720 and Yellow in the test host; `ds-layout-test` checks the DS fill.
- [x] **HUNT tab** (`HuntLog`, `HuntCounter`): the count from the samples and state loads; the HUD's count.
  - [x] The tab (2026-12-13): `3ds/core/pd_hunt.c` (the log in the app's HuntLog text, `<pokedaisy dir>/hunts-<sha1>`, and
        HuntCounter with the soft reset by gMain's frame counter), the tab `pd_ui_hunt.c` (`PD_TAB_HUNT` under MORE, a filler
        on the bar while a hunt is going: the counter, OPTIONS, the picks, EARLIER HUNTS). The GBA / Game Boy Color core keeps
        it per game (`host.huntSupported`, not Gen 1), samples it every second (shinies read where SHINY ALERT works),
        counts `retro_unserialize` / `retro_reset` as a RESETS try and refuses both while a shiny is out (SHINY ALERT's
        notice leaves it to the hunt's). `host_display_test`'s SHINY HUNT; a seeded RESETS hunt opened from MORE, its +
        counted and written back, headless on Emerald (mGBA). The tab ids moved to 140+ (`HIT_TAB`): 100 + a twelfth tab
        ran into HIT_FF / MORE's TAB BAR / the scroll bar.
  - [x] The HUD's count (2026-12-13): `HUD_HUNT` in `linux/hud.c` (FieldHud's HuntCount: the target's icon or the sparkles,
        the count, `{0}% BY NOW` where the HUD isn't mini) by REPEL STEPS in every layout, a line in WINGS' QUICK BAG
        (`pd_wings_info.huntCount`), `PD_HUD_HUNT` on the HUD page only where the host keeps hunts (`ui_hud_parts`). Its
        tap is the app's: + on a BY HAND hunt, else the HUNT tab. No separate +1 hotkey (the app has none): the HUD
        cursor reaches it. Seen headless on Emerald (CORNERS, hidden, the tap opening the tab).
  - [x] The DS cores (2026-12-13): `DsCompanionUi`'s hunt_tick / hunt_going / hunt_state_loaded over
        `<pokedaisy-ds>/hunts-<game>` (HeartGold and SoulSilver apart), fed a second at a time by both DS cores from the
        save and battle reads, loads and resets held over a shiny; the shared tab names and draws the DS species through
        `pd_species_name_hook` / `pd_mon_icon_hook` (National Dex ids, the cart's icons). Seen on HeartGold's HUD in the
        melonDS core; `ds-settings-test` checks the tab and the file. Also fixed: the HUNT tab's target icon read its
        buffer 64 wide.
- [x] **SPOILERS** (`Spoilers.kt`): the one check every screen asks. `3ds/core/pd_spoilers.c` (the check, the host's file
        `<pokedaisy dir>/spoilers-<sha1>`), the question `pd_ui_spoilers.c`; the desktop GBA / Game Boy core keeps it per game
        (`host.spoilersSupported`) and feeds every sample. HIDE: the DEX's seen marks + what the companion read + what was
        shown, an unseen entry shut with SHOW IT, EVOLVE's unseen ???, MOVES' moves ahead ??? (A shows one), the summary's
        A NEW MOVE, NEXT BOSS's next one + STILL AHEAD, HERE's wild / gift / trade names until opened, the foe's facts and
        moves and unsent POKéMON, FREE FLIGHT over seen maps only. Checked headless on Emerald (mGBA) and in
        host_display_test. Not here: the HUD's WILD names (the desktop HUD shows a count), the early-save question over the
        game (it waits for the companion), the 3DS port (no host keeps it: UNANSWERED).
- [x] **MISSIONS tab** (`Missions.kt`, `MissionLogs.read`, `ThumbEval`; 2026-12-13): `3ds/core/pd_missions.c` (the reader, the
      ROM's words, ThumbEval for Unbound's story line) and `pd_ui_missions.c` (the tab), the tables a `missions` part of the
      3DS target's configs (`gamedata/targets/3ds.toml`; pd_config's mission* fields sit before FLY's, which pd_game.c's
      overlay copies over). Unbound (EN / FR / IT / ES), Lazarus, Odyssey, Mariomon 1.2.1 / 1.2.2 / 1.3 / 1.5.1 / 1.5.2, read
      by the GBA core while the tab is open. `make -C 3ds test-missions` checks it against MissionsTest /
      QuestMenuMissionsTest's saves and answers. Mariomon 1.4.2 too (2026-12-15: its own config at last; the desktop had
      read that file with 1.5.1's as "unverified", whose RAM isn't its). Rhythm 1.4.0 / 1.6.0 too, the same day: configs of
      their own (FireRed rev 0's RAM, CFRU's types, their names; no DEX or GUIDE tables, as in the app), checked by
      `test-missions` on both saves. The filter is a pick-list as the app's (2026-12-15, `PD_OVERLAY_PICK_MISSION_FILTER`).
      ThumbEval is the big part; the tables are gamedata already.
- [x] **STEADY FF music** (`FfMusicRenderer`, `FfMusicKey`, `M4aSongs`, `M4aLoop`): `libretro/pd_ffmusic.c` in the mGBA
      core (a private mGBA session of the ROM on a thread: M4aSongs' signatures, `pk_call` m4aSongNumStart after parking,
      M4aLoopWatch / M4aLoopSplice), `pd_ffmusic_common.c` (the live key, the clip files: `pokedaisy/ffmusic/<crc>/
      song_<header>.pdfm`, raw s16) in both GBA cores; the armGBA core `dlopen`s the mGBA core beside it for the recorder.
      FF MUSIC is a STEADY / SPED-UP / OFF pick-list where the host answers `PD_ENV_SET_AUDIO_REALTIME` (the SDL host: every
      sample kept while the core sends the clip). Songs recorded only once FF has run in the game; silent through FF while
      a clip is coming, SPED-UP for a song that never gets one. `ffmusic_test ROM DIR ID...` records songs headless,
      `pd_lr_host` with `PD_FF` / `PD_LR_REALTIME` / `PD_LR_AUDIO` the live side. Left: no background pass over every song,
      no size budget or compression (the app's FLAC / `FfMusicBudget`), not on the
      Switch; the armGBA side checked by its build only (armGBA doesn't load games on a Mac).
      Game Boy songs (2026-12-15): Gen1Music / Gen1MusicRenderer / Gen1LoopWatch in `pd_ffmusic.c` (`pd_ffm_open_gb`,
      `record_gb`: the same carts by SHA-1, the parked main loop, PlayMusic called, cut where the channels' state comes
      round), keys `0x0F000000 | bank << 8 | id`. Crystal rev 1's ROUTE 29 recorded headless with the app's 62.3 s loop.
- [ ] **MAKEOVER** (PLAYER LOOK, RIVAL LOOK, TEXT LOOK, FOLLOWER, DAY AND NIGHT, RIDE ON): the drawing is in `pk_wide.c`
      already (follower, ride, palette tint); the patches are built in Kotlin (`PlayerLook.kt`, `TextLook.kt`, `RideOn.kt`)
      from the player's own ROMs. Port the builders or run them once and keep the blocks; never a downloaded sprite pack.
  - [x] DAY AND NIGHT (2026-12-15), the mGBA core (the Switch's GBA games, and the Mac's test host): `day_night_tick` in
        `pd_libretro.c` = DayNight.kt's keys and GameRuntime.stepTint's ease (4 of 256 a frame, outdoors by the snapshot's
        map type, on the field by the wide scene: FIELD / TEXT / FADE), drawn by `pk_tint_set` (pk_wide.c's
        `tintPalettes`, the renderer's palette copy). The shared row first in MAKEOVER (`SETTING_DAY_NIGHT`, `daynight`, OFF,
        a per-game key); not for Unbound / Heart and Soul / Elite Redux. Seen headless on Emerald's Route 114 at night (the
        map blue, the HUD its own). armGBA too (2026-12-15): its view (`pd_agba_view.c`) now takes pk_wide.c's palette
        writes into palette RAM for the frame, the game's colours kept and put back after line 159 (one the game wrote
        meanwhile stays the game's), and shows pk_wide.c a copy of the game's own colours, so EXPAND's margins tint as
        before; seen headless on Route 114 at night. Left: the DS cores (the app has none for them either).
  - [x] FOLLOWER (2026-12-15), the mGBA core: `3ds/core/pd_mon_art.c` = MonArt.kt's four readers (Heart and Soul,
        R.O.W.E., Recharged Yellow, Seaglass), kept in the app's layout under `<pokedaisy>/look/mon/<TAG>.bin` (one file a source, 2026-12-21); `make -C 3ds
        test-mon-art` keeps the app's counts (381 / 379 / 386 / 386). The core keeps the running game's (a source) and the
        GBA ROMs beside it on a thread at load (`follow_scan`, once per file in `look/scanned.txt`, until all four are
        there), the lead's sprite through `pk_follower_set` / `pk_follower_show` (GameFollower.step's field: not surfing,
        no battle or menu). The row in MAKEOVER, N/A until a source is kept; not in the sources themselves or SoulGold.
        Seen headless: Emerald beside Seaglass, ABRA following on Route 114. armGBA too (2026-12-15, the view's palette
        above; Linux, the Steam Deck and Windows): seen behind Red on Route 114 at night. The whole
        ROMs folder too (2026-12-15): the host answers `PD_ENV_GET_ROMS_DIR` and `follow_scan_dir` goes four folders
        down after the game's own (FOLLOWER's, PLAYER LOOK's and TEXT LOOK's sources); seen headless with Seaglass two
        folders away from Emerald (`pd_lr_host`'s `PD_LR_ROMS_DIR`).
  - [x] PLAYER LOOK and RIVAL LOOK (2026-12-15), the mGBA core: `3ds/core/pd_player_look.c` = PlayerLook.kt + LookArt
        (every hero kept under `<pokedaisy>/look/<hero>/` in the app's layout from the running ROM and the ROMs beside it
        in `follow_scan`; the scan, `wear`, the sheets matched across engines, the tail's literal LZ77 pictures, `settle`
        / `settleBoth`), the fingerprints from the app's by `3ds/tools/gen_player_look.py`. One appearance patch in the core
        (`ride_tick`): the look, the rival's, RIDE ON's rider over the worn bike sheets (`pd_ride_sheet`), all or none, the
        loaded palettes swapped (`pk_cheats_repalette`; again after a state load, not a rewind step) and the sprite set up
        on the field (`pk_look_refresh`). The MAP's head follows (`pd_map_head_worn`). Rows `playerlook` (a pick-list of
        the kept heroes, OFF first) and `rivallook` (on), per-game keys. `make -C 3ds test-player-look APP=<app/build/
        player-look>`: 274 patches over the retail carts and the four hacks, 260 the app's byte for byte (palettes as
        sets). Seen headless: Red in Emerald on Route 114, on the motorcycle, the minimap's head his. Walking as a party
        Pokémon too (`pd_look_build_mon` = buildMon over FOLLOWER's kept records, `pd_mon_art_record`; `playerlook` =
        100 + its number, offered while it's in the party): the test's 42 as the app's byte for byte, Kadabra seen
        walking Route 114. The pick-list goes to two columns when one doesn't fit (`pick_list`, LANGUAGE's 13 too). On
        armGBA too (2026-12-15): its blocks go straight into armGBA's ROM with the recompiler told (`agba_block` /
        `agba_unblock_range` in pd_libretro.c), the palettes swapped by `pd_agba_repalette`, the ROMs' scan on its thread
        there too (joined before the ROM is freed: `retro_unload_game` used to free it first). Seen in an arm64 Linux
        container: Red on Route 114 in Emerald. Windows too (2026-12-15): the scan on a Win32 thread (`follow_thread_start`),
        the three look files' `mkdir` and DAY AND NIGHT's `localtime_r` made Windows' (the mGBA core didn't compile for
        Windows with them); checked by MinGW's compiler only. Left: the picker's walking tiles.
  - [x] TEXT LOOK (2026-12-15), the mGBA core: `3ds/core/pd_text_look.c` = TextLook.kt + TextArt (each game's box,
        palette, font and widths kept under `<pokedaisy>/look/text/<style>/` from the running ROM and the ROMs beside it,
        `follow_scan` reading each file once for both; the box cut into the other game's slots, Emerald's frame code put
        in its last 2 KB, every copy of the font: `pd_romart_find_every`), its data from the app's Kotlin by
        `3ds/tools/gen_text_look.py`. Blocks through `pk_cheats_block` (`text_look_tick`); the row (`textlook`, OFF / the
        other game's name) once the other look is kept, on the carts RIDE ON dresses. `make -C 3ds test-text-look`
        = PlayerLookTest.textLooks; with `OUT=` its patches were the app's byte for byte (Emerald with FireRed's, FireRed
        and LeafGreen with Emerald's). Seen headless: Emerald's SELECT message in FireRed's box, on armGBA too (the same blocks, PLAYER LOOK's above).
  - [x] RIDE ON (2026-12-15), the mGBA core: `3ds/core/pd_ride.c` = RideOn.kt (the rider into the hero's bike sheets,
        found by PlayerLook's fingerprints, `pd_romart_find_at`; the vehicle's sprite for `pk_ride_set`), the data from the
        app's generated Kotlin by `3ds/tools/gen_ride.py` (`pd_ride_gen.c`: the two vehicles, the sheets' fingerprints, the
        carts the app dresses). The core patches the sheets in as blocks (`pk_cheats_block`) for the save's hero and shows
        the ride on the field (`ride_tick`, GameRide.step). The row in MAKEOVER (`rideon`, a per-game key). `make -C 3ds
        test-ride`: RideOnTest's checks on English FireRed, LeafGreen, Emerald, Ruby and Sapphire. Seen headless on
        Emerald's Route 114 (the Mach bike as the motorcycle and the scooter). Left: armGBA. Its view takes the palette
        writes now (FOLLOWER runs there), but the ride wasn't seen there: `pd_lr_host` couldn't steer the quick menu to
        BIKE. Turn `host.rideSupported` on for it once it's been ridden.
  - [x] FOLLOWER on the Game Boy games (2026-12-15): `pk_gb_follow.c` in the mGBA core (so Linux, Windows, the Mac and
        the Switch), its colours through `gbf_native` under the core's 16-bit renderer; the lead's icon in both poses from
        the cart (`pd_gb_icon_frames`), drawn into the frame before EXPAND reads it, the path dropped on a state load.
        Seen headless on Crystal rev 1 (the lead a step behind on Route 29).
- [ ] **LEVEL UP ALL** (Monomyth only) last.

### 3. Games the desktop doesn't recognise

- [x] **Hack builds the app reads** (2026-12-15), each a config of its own from gamedata (the app's records ported where
      they were still Kotlin) and the app's names: Amethyst 1.4.3 (its PC table and own area data; NEXT BOSS read from its
      ROM by `pd_guide_test`), Elite Redux 2.65.5.2b (gen_gamedata.py reads the app's `base + mapOf(` tables), Unbound's
      two ZA Megas builds (their moved icon tables, the added forms' icons by palette index, the forms kept out of the
      Pokédex's list), Team Rocket Edition 2026 v3.0.9 / v3.1 (its region maps not drawn yet), Pisces, Platinum Emerald,
      Heart and Soul Legends M9.17f, Super Dark Worship, Azoth, Clover and Elysium Parts A / B. Each seen in `pd_preview` on
      its fixtures (party, bag or battle) and booted in the mGBA core. Journey, Homestead and Crestfall need no config: the
      expansion reader (`pd_expansion_auto.c`) reads them. Still unknown to `pd_rom_ids_test`: the QoL rebuilds of FireRed and
      Emerald (no fixed addresses) and Crystal Legacy 1.2 / 1.2.2 (not in the app either).
- [x] **The hacks that needed reading code** (2026-12-20): Crystal Advance Redux, FireRed & LeafGreen+, Rhythm 1.7.1, Light
      Platinum+ (both releases: they read as plain Ruby before, with Ruby's names and places), Modern Emerald
      (`pd_modern_emerald.c`: its types, chart, base stats and shiny odds follow the running save's settings, the app's
      ModernEmerald.kt), Epsilon Emerald 1.0.0 and 1.0.3 to 1.0.6 (`packedBag`: 6-byte entries, a bit a TM; a palette pointer a
      species for its icons). `make -C 3ds test-hack-reads` reads each, and Ambrosia 3.2.0 / 3.2.1, over its own ROM and the app's
      fixtures: party, bag, money, place, types, icons, item texts and a battle as the app's decode tests have them. No
      region map drawn for Crystal Advance Redux, Modern Emerald and Epsilon Emerald (the place's name only, as in the app);
      no GUIDE for any of them here. Their rows in `pd_games_gen.c` came with `gen_games.py --add`, which lays a few ROMs'
      export into the table there is.
- [x] **The Game Boy hacks the app reads** (2026-12-16): Brown 6.1.2 / 6.0.1 (`pd_gb_brown`, its dex of 252 with rules of
      its own: `pd_gb_own_dex`), Shin Red / Blue, the Gen II Graphics builds of Red and Yellow and PureGreen, on Red's, Yellow's
      and PureRed's RAM with their own names, pages and art. `make -C 3ds gb-check` holds every page and picture of each
      against the app's. Their rows in `pd_games_gen.c` were added alone from a fresh export: the German Gold, Silver and
      Crystal carts its other rows came from weren't there to export again.
- [x] **Ambrosia 3.2.0 / 3.2.1 / 3.2.2** (2026-12-20, a player's report on an Old 3DS: NOT SUPPORTED): `pd_gb_ambrosia`, its own names, moves,
      types, chart and places, its followers as party icons, the 2 x 3 party grid in battle (`partyGrid`, `gb_grid_key`), PC, FLY
      and WILD (`gb_field.c`'s `cr_addrs`, a Crystal engine's addresses per game now). Played in `pd_sim` on every version's
      saves: a move, two switches, RUN, the PC, FLY. Crystal Legacy's party icons came with it (two banks, a palette each:
      they were drawn from the wrong bank). One new ROM's row: `gen_games.py --add <export of that ROM>`.
- [x] **English Gold and Silver's GUIDE** (2026-12-16): HERE, NEXT BOSS and the gifts and items from GuideGoldSilverGen.kt
      (`tools/gen_guide.py`), every wild list as the app's (`gb-check`), the save's side on both fixtures (`test-gbguide`).
- [x] **WHICH GAME IS THIS? / PLAYS AS, the picker** (2026-12-13), GBA core: an unknown build of a Gen 3 game (a big
      BPRE / BPEE / AXVE hack, a retail-sized one with an unknown hash, a port past 16 MB, Ultra Violet's PUV code) offers
      `BestEffort.candidates`' configs by the same ids (`pd_game.c`'s CANDIDATES, Ghost Grey left out: keep the two in
      step); LIKELY = its party reads through the config (`pd_party_fits`, the app's Fit.party; the app's is by the ROM's
      names). The pick is kept by SHA-1 in `game-picks.ini` beside settings.ini (`NONE` for NONE OF THESE) and read
      before anything is set up from the config, so a start with a pick gets FLY / USE / battle input (each checks its
      code); a pick made while playing reads at once and the rest follows from the next start. The picked config's
      known build gives its look but no field items or PC moves (`twin_entry`'s rule). Headless: an Emerald with one byte
      changed asked, Emerald LIKELY, the pick read the party at once and again from a new start.
- [x] **BEST EFFORT's automatic match** (2026-12-13), GBA core: `3ds/core/pd_best_effort.c` ports `BestEffort.kt`'s
      romText / evaluate / Verdict, `RomNames` (one pass, every name keyed loosely) and `RomNameTables` (inline and pointer
      tables located by their own names), with the parts' checks (DEX: `pd_dex_rom_check`, GUIDE, item text, icons). The
      names come from the C tables, so two differences: retail's are the games' spellings, so own names in the ROM rank
      before shown names (Ash Gray over FireRed rev 0); Unbound's translations carry its English names, so they're never
      SURE (same names: the first config wins the tie). `make -C 3ds test-best-effort ROMS=...` runs the app test's 47
      games (each SURE of its own, and nothing but its sibling with its own configs gone); about 0.1 to 0.2 s a ROM at load.
      Headless: the one-byte-changed Emerald read as Emerald by itself once in game, kept as `auto:EMERALD`.
- [x] **WRONG GAME?** (2026-12-13), GBA core: the player's pick is judged as the app's Poller does once a party reads
      (SURE of the same game, or nothing SURE and its party reads with what it shows, holds it: `ok:<id>` in
      game-picks.ini, never judged again); else `PD_OVERLAY_WRONG_GAME` (`pd_ui_picker.c`: KEEP, BACK or a tap beside it
      keeps it; PICK AGAIN opens the picker) with the SURE game named, shown again until answered. A pick of another game
      than the one running is judged at the next start. Headless: Lazarus picked for the changed Emerald asks and names
      Emerald, Emerald picked holds.
- [x] **The guess before a party** (2026-12-13), GBA core: `pd_be_verdict.guess` (the app's `Verdict.guess`: no party,
      and every config whose names and map table hold is one game's) reads the ROM as it for this run only, never written
      down, its battle flag ignored while no party reads; a party confirms it (the SURE build kept as `auto:<id>`) or drops
      it (the SURE game instead, else the picker), as do ten minutes with none (then no guess again that run: the app's
      would guess again). Judged against the game as detected (`pickBase`), not the config running. The picker puts the
      LIKELY ones first (the app goes by the ranking, which with no party can put a big hack first). ROM test: 21 of the 47
      get a guess with no party, each their own game; FireRed none. Headless: the changed Emerald guessed at the title,
      confirmed by the save's party; left on the title, the picker after ten minutes.
- [x] **The moved builds** (2026-12-14), GBA core: `pd_engine_sites.c` (`EngineSites.find` and `movedTo`) finds the
      ROM's RAM globals from its own code, by the app's fingerprints (`pd_engine_sites_gen.h`, written from
      `EngineSitesGen.kt` by `3ds/tools/gen_engine_sites.py`, in `make gen-check`; ~10 ms for 32 MB). Each candidate whose
      globals the ROM moved is evaluated through a copy moved onto them (`pd_be_fit.moved`, `pd_be_moved`), with the
      app's rules: SURE only as its own game (`ownGame`: 0.95 of its names in the ROM, 0.85 of the ROM's its own), ranked
      after the ones read as they are, never beating one read as it is, no guess unless its own game. Whatever uses a
      candidate (the match, the guess, a pick, a saved pick) takes its moved copy; the globals aren't stored, the ROM's
      code is read again at each start. ROM test: the app's EngineSitesTest (Homestead to the byte) and MovedBuildTest
      (SoulGold v1.2.1 / v1.2 through each other, Mariomon v1.3 through v1.5.1, not SURE), and each of them with only its
      own config missing (SURE of its own game). Headless: SoulGold v1.2.1 with a byte changed, kept as
      `auto:SOULGOLD_V1_2`, reads its party through the moved copy.
- [x] **BEST EFFORT, the rest**: the self-read expansion hacks (2026-12-15, `3ds/core/pd_expansion_auto.c`:
      ExpansionAuto.kt and MappedExpansionText.kt in C). The GBA cores use it at load when nothing else reads the game (no
      config, no kept pick: `xauto_setup` after `pick_setup`) and settle it on each sample (`pd_xauto_settle`: the bag /
      money key, the battle's record size); its names are read from the ROM into a text of its own, the types Wishes'
      (expansion's numbering). Two config fields came with it: `moneyUnknown` (no money until the key is known) and
      `heldItemMask` (expansion's 10 bits). `make -C 3ds test-expansion-auto`: Wishes and Generation 3 Evolved read
      the same party, bag, money and place as their own configs on their fixtures, Homestead / Crestfall / Journey's
      tables, retail / Lazarus / Imperium / RecordKeepers left alone. Seen headless on Homestead v1.0.1 with its save
      (PARTY and BAG); 1.17's 12-letter nicknames (`longNicknames`, the growth substruct's spare bits). Left: the 3DS
      port (the desktop game list tags no game by support, so no PARTIALLY SUPPORTED there).
- [ ] **Game kits** (`.pdkit`, docs/manual/game-kits.md): the kit's config read by the C side, its signature checked
      the same way. Gives new hacks to the desktop without a release.
- [ ] **DS ROM hacks and Diamond / Pearl** play without the companion on the desktop (linux.md); Android has Renegade
      Platinum, the Redux pair, Boundless Black 2 and more. Follows from the DS core sharing Android's tables (`NdsArt`'s
      cart reads are Kotlin today).

### 4. Library, saves and app

- [x] **Covers on Windows** (2026-12-13): `curl_run` starts Windows' own `System32\\curl.exe` (as the bug report already
      did) with CreateProcessW, arguments quoted by the C runtime's rules (tested alone), the key in a file in the
      user's temp folder. Compiles as Windows code (MinGW, `-Wall` clean); not run on Windows yet: check a hack's cover
      arrives with a key in `steamgriddb-key.txt`.
- [x] **A game's menu**: RESTORE BACKUP (the save's copies in `pokedaisy-backups`, newest first, put back through
      IMPORT SAVE's write, which backs up the save it replaces), RENAME (`name` lines in library.txt, typed like SEARCH,
      the Switch's keyboard), REPLACE COVER (a PNG through the host's file dialog, `covers/<file>.own.png`, first on the
      next start; this session's copy is the UI thread's own `ownPx`, so it never races the cover worker). LOAD SAVE is
      IMPORT SAVE. The menu goes to two columns on a short screen (Android's way).
- [x] **SAVE FOLDER** (2026-12-15; a game's own saves folder, Android's `Prefs.romSaveDir`): the one lookup is in
      `pd_save_path_named` itself (pd_fs.h: `<saves>/pokedaisy/save-folders.txt`, "<name its saves go by><tab><folder>"),
      so the game's run, the library's tools, cloud sync, zips and the Windows DS core all follow it. The game menu's
      row opens the host's folder browser (`FOLDER_GAME_SAVES`): USE THIS FOLDER copies the save over when the folder
      has none (never moves it), DEFAULT undoes it; a game whose folder is gone doesn't open. Backups stay in the saves
      folder's `pokedaisy-backups`. `linux-io-test`'s test_save_folder.
- [x] **The save editor for DS saves** (Gen 4 / 5, 2026-12-15): `3ds/core/pd_ds_save.c` already reads and writes them for PAL PARK and
      POKé TRANSFER; the editor's pages and TRADE between DS saves are the rest (`Gen4Save.kt`, `Gen5SaveEditor`).
  - [x] POKéMON and TRAINER (2026-12-15): SAVE EDITOR lists the DS games where the host hands their saves over
        (`pd_library_host.dsSaves`: Linux, Windows, the Switch; not the 3DS, whose DS saves are TWiLight Menu++'s).
        `pd_library_saves.c` hands a DS side to `pd_library_saves_ds.c` (the box view, the dialogs and the buttons are the
        GBA editor's): the party and the boxes, a Pokémon moved by the PC's rules (`pd_ds_deposit_at`, `pd_ds_live_swap` /
        `_withdraw` with the cart's base stats through `pd_ds_cart.h`, `pd_ds_party_swap`), RELEASE, UNDO ALL, the money,
        written by `pd_ds_build`. Names and icons from the cart (`pd_ds_cart.h`: pd_ds_art behind a handle, as
        `pd_save_ds.h` and `pd_ds_save.h` share struct names). `make -C 3ds test-ds-tools`' editor_moves; the library
        preview's `dsed-*` shots (`PD_DS_ROM`, `PD_DSED_SAVE`, `PD_DSED_OUT`). An edited HeartGold save booted in nds_dump,
        its party read by the game, saved in game on top and read back with every change; an edited Black save booted
        with its party. BAG the same day: a stack's count by Gen4Save / Gen5SaveEditor's rules (`pd_ds_bag_*`: 999, a
        Gen 4 TM 99, key items, HMs and Gen 5's TMs stay; 0 takes a stack out and the rest move up). BOX's RENAME / SORT
        too (`pd_ds_rename_box` through Gen4Text's charmap read backwards, `pd_ds_sort_box` by pd_save_sort_box's rules).
        TRAINER's POKéDEX the same night: the caught count and REGISTER (`pd_ds_register_owned`: the party and the
        boxes through `pd_ds_register_caught`, Gen4Save.registerOwned), the seen count on the top screen. BAG's ADD
        ITEM too (`pd_ds_bag_add`, Gen4Save / Gen5SaveEditor.addItem; the pocket of each item from the cart:
        `pd_ds_cart_item_pocket`, HeartGold's item data through `pd_ds_items_gen.c`'s records and Platinum's table, both
        from SaveGen4ItemsGen.kt by `3ds/tools/gen_ds_items.py`, Gen 5's /a/0/2/4). An edited HeartGold save booted.
        ALL SEEN / ALL CAUGHT too (`pd_ds_mark_all_dex`, Gen4Save / Gen5SaveEditor.markAllDex: the usual gender, the
        first form; the cart gives the gender ratios and the regional list, `pd_ds_cart_gender_ratio` /
        `pd_ds_cart_regional`). An edited HeartGold save's own Pokédex read SEEN 493, OBTAINED 493 in nds_dump.
        A Pokémon's page too (Y): LEVEL (from the level the file had: `level_as_read` over `ed.orig`), FRIENDSHIP, IVs
        and EVs (`pd_ds_set_*`: the record encoded again, a party Pokémon's level and stats from the cart's base stats and
        growth, its HP moved by as much as its most, Gen4Save.writePartyMon). An edited HeartGold save booted.
        NATURE too (`pd_ds_set_nature`: Gen 5's own byte; Gen 4 a new personality keeping the gender by the cart's
        ratio, the shine, the ability's slot, Wurmple's and Unown's, the record's block order and the party fields'
        encryption following it).
        ITEM too (`pd_ds_set_held_item`, Gen4Save.setHeldItem: one out of its pocket, the old one back into its own,
        the bag put back when a step can't be made; the pockets by the cart's filing).
        NICKNAME too (`pd_ds_set_nickname`: its own trainer's only, the nicknamed bit by the cart's species name).
        MOVES too (`pd_ds_cart_learnable`: the cart's level-up moves to its level, its machines by the personal record's
        bits, and the same for what it evolved from; Smeargle any move; `pd_ds_set_moves` keeps a known move's PP and PP
        Ups, a new one gets the cart's PP). Checked on HeartGold and Black.
        GENDER / SHINY / ABILITY too (`pd_ds_reroll`: one personality search, Gen 5's parity kept, the gender bits and
        the ability byte following it; the abilities and their names from the cart).
        TRADE between DS saves too (2026-12-15): `pd_ds_trade` (Gen4Trade / Gen5Trade.send / swap: a Bad Egg, the
        Spiky-eared Pichu, Mail into the PC and the last Pokémon that can fight refused; each received one registered as
        it came and as it evolved; a party slot's stats worked out unless it came from a party unchanged), the receiving
        cart's trade evolutions (`pd_ds_cart_trade_evolution`: methods 5 / 6, Gen 5's 7 with its partner; an Everstone
        stops it), its items and Diamond / Pearl's forms checked (`lib_dsed_trade_check`). The DS editor holds a save per
        side (`lib_dsed_use`). A traded HeartGold save booted with what it received in its party. TRADE AND BACK too
        (`lib_dsed_trade_back`: every check first, out to the other PC's first free place and straight back, a party one
        stepping back to its place). MISSING too (`lib_dsed_missing_list` / `_add`: the other DS saves of
        its generation read one at a time into the second side, `pd_missing_offer` the GBA rules for the best way).
- [x] **Japanese, Korean, Chinese menus** (2026-12-15): `PD_LANG_JA` / `KO` / `ZH` after PT, gen_tr.py's optional
      columns (an entry without one shows the English), their letters drawn from the app's PixelMplusJP / GalmuriKO /
      PixelCJK by `3ds/tools/gen_font_cjk.py` into one table a language (`pd_font_cjk_gen.c`: only the letters the menus'
      translations use, about 1,250), the language on screen's table looked in first (kanji and hanzi share
      codepoints). AUTO: the game's letter (J / K / C), a Chinese system's over an English game (the app's
      overEnglishGames); the SDL host now answers GET_LANGUAGE from the system's (Windows' UI language, the locale
      elsewhere), as both DS cores ask it. The 3DS gets them too (its console language). Checked on Emerald in the
      test host in all three; the companion's tab bar and SETTINGS in Korean.
- [x] **SETTINGS FILE, per-game settings (SETTINGS FOR), first-time setup**.
  - [x] Per-game settings (2026-12-15), the GBA / Game Boy cores: `pd_settings_save_game` & co. (pd_settings.c, line by
        line over settings.ini's own writing, so the two never disagree): `<pdDir>/games/<CRC32>.ini` holds only the keys
        the game has its own value of (`pd_settings_per_game_key`: PerGameSettings' settings by this file's names) and
        `thisgame=1` for SETTINGS FOR; loaded over settings.ini at the game's start. SETTINGS FOR (flips in place) and
        RESET THIS GAME first in GAME; THIS GAME lists only those rows (`GAME_ROWS`), a game's own value marked with a
        diamond (no subtitles here). `make -C 3ds test-settings-game` (in CI's Linux job).
  - [x] The DS cores (2026-12-15): `DsCompanionUi` keeps `<pokedaisy-ds>/games/<cart SHA-1>.ini` the same way, its own
        keys a game can keep (`dsGameKeys`: DS LAYOUT, DS RESOLUTION, DS CPU BOOST, EXP SHARE, SHINY ODDS, AUTO-RUN,
        FLIGHT AREA, BATTLE BUTTONS) beside pd_settings' through `pd_settings_extra_game_keys`; the whole file split by
        `pd_settings_store_game`, read back through `pd_settings_merge_game`. SETTINGS FOR / RESET THIS GAME first in GAME,
        THIS GAME listing only `row_key`'s rows, the diamond on host-owned option rows (`pd_option_row.marked`).
        `ds-settings` covers it (a change kept for one cart, another cart's every-game value, the reset). SETTINGS FILE
        and first-time setup below.
  - [x] SETTINGS FILE (2026-12-15), the game list's SETTINGS > APP: `linux/settings_file.c` bundles host.ini,
        library.txt / library-titles.txt, both cores' settings.ini, the games' own .ini files and the cheat files into
        DATA/pokedaisy-settings-<date>.txt (text, each line after a `|`); IMPORT lists those files, keeps the settings it
        replaces as pokedaisy-settings-backup.txt (BEFORE THE LAST IMPORT), writes only the listed paths (host.ini keeps
        the device's window and any folder it doesn't have), drops a game's own settings the file hasn't got, then the
        host starts again (`lib_settings_imported`: execv, `_execv` on Windows, the Switch's relaunch; the log's pipe
        handed back first, `pd_bug_before_exec`). Not the app's JSON: the keys differ. `linux-settings-file-test`; tried
        in the host headless (EXPORT, IMPORT, the restart).
  - [x] First-time setup (2026-12-15): the game list opens a card a step on a new install (no library.txt yet; `setup=1`
        in it after DONE) and from SETTINGS > RUN SETUP: IMPORT SETTINGS FILE (when DATA holds one), ROMS FOLDER and
        GAME SAVES (the host's own folder browser, by its row's label), CONTROLLER / KEYBOARD (the host's pages), THEME and
        DARK MODE. The host tests set POCKET_NO_SETUP (like POCKET_NO_SEASONAL). Tried headless from a fresh DATA.
- [x] **ScreenScraper** (2026-12-15, `linux/screenscraper.c`, the app's `ScreenScraperClient.kt` in C): the sign-in in SETTINGS,
      box art first for covers, facts and the story in INFO. One request at a time from the library's worker; the request's
      address (it carries both logins) only ever goes through curl's 0600 config file. The developer login comes from the
      environment or `local.properties` into `<build>/ss/ss_login.h`; without one the row isn't there. Not the app's
      screenshots, logos and videos. `linux-screenscraper-test`, `linux/test_screenscraper.py` (a stand-in API).
- [x] **The game list on a computer** (2026-12-15, the user's list): the system's folder / file window (`linux/pick.c`), the
      tools as pages inside the window, SETTINGS' groups as tabs, the wheel scrolls without moving the cursor, one
      interface size from the screen (INTERFACE SIZE), WEB COMPANION's two rows, CRASH REPORTS (ASK / ALWAYS / OFF), the
      drawn cursor in the text's colour, round buttons and pills with soft pixel corners (`pd_soft_rect`; the app's
      `drawSoftPixelRect`).
- [x] **The DS games' last gaps** (2026-12-15), both DS cores unless said:
  - [x] Damage ranges, BEST and the coach's plan in INFO, double battles too, and the strip in doubles
        (`linux/dsperate/battle_moves.cpp`: the cart's move data, `BattleNumbers.kt`'s rules through `pd_battle_numbers.c`);
        LEARN's swap advice.
  - [x] The BATTLE tab's picks: moves, BAG, RUN, POKeMON, the last ball (`linux/libretro-ds/battle_taps.cpp`, after
        `NdsBattleTaps.kt`). Seen on HeartGold (melonDS); Black, Platinum and DSperate by `battle_strip`'s tests only.
  - [x] STEADY music (`windows/ds-core/pd_ds_steady.h`, melonDS only: a second console from the game's state, its ARM9
        stopped). Heard through one HeartGold battle.
- [x] **HUD > HEAL** (the GBA core: two presses, HEAL THE PARTY's script), **GUIDE HINTS**, **HERE's NOT CAUGHT**
      (2026-12-15): `pd_settings` keys `hudheal`, `noguidehints`, `wilduncaught`.
- [x] **DISCORD STATUS** (2026-12-15, Windows, Mac and Linux; no Android twin): `linux/discord.c` talks to Discord's program over
      its local socket / pipe; off by default, the game's library name only (never its place or a file's name), "PokeDaisy" alone
      for one it doesn't know or a blocked one. Application id in `linux/discord.h` since 2026-12-22, tried with Discord itself on
      a Mac. `linux/test_discord.py` runs the host against a stand-in. Windows' pipe: not tried.
- [x] The status bar is back over GBA / Game Boy games (its call was lost in a merge), and a picture without EXPAND is no longer
      cut at the bottom under it. Retail 3DS games lost their HACK tag.
- [x] The mouse on the HUD (2026-12-15): under the status bar the host draws the HUD in the room left while the picture runs
      past the window's bottom, so clicks landed off it; `PD_ENV_GET_HUD_POINTER` gives the cores the press on the HUD's own
      place. DSperate's HUD and quick menu take clicks too, the balls open their own pocket. A right click (not a drag, the
      melonDS core's look around) opens the host menu. FF MUSIC is in the game list's SETTINGS; the recorder no longer
      writes mGBA's log into the app's, and FF's switch to the clip and back no longer steps the sound (`sound_out`).
- [x] The HUD at the window's own pixels (2026-12-15): `PD_ENV_GET_HUD_ROOM` tells a core how many window pixels its box has,
      `hud_fit_window` (`linux/hud.c`) picks the whole number of pixels and the app's full parts or the compact ones nearest the
      app's share of the height, and `pd_hud.px` has the host draw it unscaled. All four cores (armGBA, mGBA, melonDS, DSperate:
      `linux/dsperate/hud_window.h`) and the 3DS one's sheet. A frontend without the call keeps the mini HUD. EXPAND's margins
      took the boot's white after a state load: `pd_agba_view.c` compares palette RAM at each frame's first line.
- [ ] **RANDOMIZE**: the TOOLS card isn't here yet. `RomRandomizer.kt`, `GbRandomizer.kt`, `DsRandomizer.kt` and the wizard are
      about 4,800 lines to port to C: a piece of work of its own.

### 5. The Switch

Everything above, except what needs the network: the Switch build never goes online (switch-port.md), so
RetroAchievements, cloud, covers, the update notice and bug report uploads stay off there unless that call changes.
Instead:

- [ ] **Bug reports to the SD card**: the same zip, written to `DATA/logs/report.zip` with a line saying where it is,
      so a player can attach it (desktop-bug-reports.md's no-curl fallback). 2026-12-13: Linux / Windows already keep the
      zip there when curl is missing or the send fails, and both notices now say where; the manual says so. The Switch
      still stubs `bug_report.h` whole (`PD_SWITCH`): its log tee and crash handlers need a libnx build to try.
- [ ] armGBA for GBA (switch-port.md: mGBA for now) if step 9 shows GBA is slow.

## Not in this plan

Wii and PC fan games (the desktop has GameCube through Dolphin's core; Wii and PC games are off on Android
too), co-op and cloud's default (off on Android), Android hardware rows (FOLD LAYOUT, TABLETOP CONTROLS, DS CPU BOOST's
DSi clock is melonDS's and could come later), RAOfflineProxy (an Android app), the 3DS homebrew and iOS (their own docs:
3ds/README.md, iosApp/README.md), macOS (GitLab #16: a build of the same host, a plan of its own).

## The lower panel in ArmadaOS's Game Mode

Read in ArmadaOS's own source (github.com/armada-os `armada` and `armada-packages`) in December 2026. Nothing here has
run on a device of ours.

**What ArmadaOS does.** Game Mode is gamescope on the upper panel. It shows one window on one panel, so the host's second
window never reaches the lower one. At its start gamescope is told the lower connector and its touch screen
(`--lease-connector`, `--ignore-touch-device`): it sets that connector, one CRTC and one plane aside as a DRM lease and
hands it to one program at a time, in two ways:

1. The Wayland protocol `wp_drm_lease_device_v1`, on the main gamescope's socket (`GAMESCOPE_WAYLAND_DISPLAY`).
2. A Unix socket of its own (`/tmp/gamescope-lease.sock`), which its second gamescope uses.

A second gamescope runs on the lower panel all through Game Mode (images from October 2026): Plasma Mobile when Bottom
Screen is on in Armada Control, else the panel off. It steps aside while a program holds the lease from 1 and comes back
when that program's connection closes, so a crash gives the panel back as well. It refuses while its own screen is
animating (armada#1131), so one refusal doesn't mean no.

Touches: gamescope drops the lower touch screen's. Whoever has the panel reads `/dev/input/event*` itself. The device is
named `bottom_touchscreen` on every two-screen device ArmadaOS has (Thor, Thor Lite, Pocket DS, Retroid Pocket Duo, Duo
Lite Plus), the player's account may read it, and it reports in the panel's own coordinates, before any turning.

**What the host does** (`linux/second_panel.c`, its own file; `main.c` calls six functions):

- *Asking.* `dual_detect()` asks once, only where `GAMESCOPE_WAYLAND_DISPLAY` is set, whether gamescope lends a built-in
  connector (DSI, eDP, LVDS, DPI: a TV or a headset on offer is somebody else's). The Steam Deck's gamescope offers none
  and nothing changes there. The lease is asked for when the second screen opens, for up to 1.5 s, then every 3 s from
  the frame loop, six times in all. SINGLE SCREEN gives the panel back.
- *No libraries.* The few Wayland messages are written by hand and the kernel's mode setting calls are made directly, so
  the program needs neither libwayland nor libdrm, not even with `dlopen`. A toolchain without the kernel's headers
  builds it without the panel.
- *The picture.* The second screen is drawn by SDL's software renderer into memory, turned to the panel's way ("panel
  orientation": the Thor's lower panel lies on its side) and copied into one of two plain buffers, flipped in step with
  the panel. Nothing in the game's loop waits for it: a picture that comes while a flip is under way waits for the next
  frame. With SWAP SCREENS the game itself is drawn this way, slower than on the GPU.
- *Touches* go into the same path as the second window's. The newest finger wins, because the Thor's driver can keep a
  finger that has gone.
- *Going wrong.* Refused, taken back or a call that fails: one screen, with the companion over the game, and the game goes
  on. A panel that can't be drawn to for a while (sleep) is set up again with its mode, once a second.
- *Overrides*: `POCKET_DUAL_SCREEN=0` never asks, `POCKET_SECOND_TURN=0|90|180|270`, `POCKET_SECOND_TOUCH=<device file, or
  part of its name or /sys path>`.

**What it can't do**: Steam's Night Mode doesn't reach a leased panel (armada#844, #1042), and neither does Steam turning
the screens off when nobody plays.

**The other way.** The lower session is a gamescope too (`gamescope-secondary` in `XDG_RUNTIME_DIR`), and a window opened
there shows on the lower panel with its touches, rotation and Night Mode done by the system. ArmadaOS's developers say
apps should do that and that the lease is meant for VR (armada#1042). The host would need a second video connection:
SDL2 has one per process, so either a small helper process that shows a shared picture and sends touches back, or a Wayland
client of our own. It also only works on images since October 2026 and while that session runs. The lease came first
because other emulators already use it on real Thors; if players report trouble with it, this is the next step, and the
helper could take over `second_panel.h` as it is.

**How it's tested.** `linux-second-panel-test` (`test_second_panel.py`) plays gamescope on a Unix socket and preloads a
stand-in kernel (`test_panel_shim.c`) into the real program: the picture on the panel against the one drawn in all four
directions, touches, SWAP SCREENS, SINGLE SCREEN, a refusal, the panel taken back, the panel asleep, and a gamescope that
lends nothing.
