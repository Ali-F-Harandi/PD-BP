# CUSTOMIZE: a wizard for 1.7.0's look settings: plan

Status: phases 1-3 built (2026-11-28; see "Phases 2 and 3 as built" at the end). Phase 1: Settings > LOOK > CUSTOMIZE on the top screen, steps VIEW, COLORS, IN A GAME, TEXT, TAB BAR
and ALL SET, the invented companion, two screens and both one-screen layouts (`CustomizeActivity`, `CustomizeScreen.kt`,
`CustomizeWizard.kt`, `InventedCompanion.kt`; ui-preview `customize-*`). The user's answers to the plan's questions are under
"Decisions" at the end. What phase 1 changed from the plan below is under "Built differently". For 1.7.0. The user's idea: one guided walk through everything 1.7.0 added to how the
app looks (VIEW, THEME, FONT, MY LOOK, the tab bar, HOME, BATTLE STYLE, the library's views...), so a player doesn't have to find
fifteen rows spread over LOOK, COMPANION, SCREENS and their sub-pages.

## The idea in one line

A wizard of a few steps, each one question with big picked-from-pictures choices, every choice applied **live** to a **preview**
beside it: on a two-screen device the wizard on the top screen and the companion on the bottom one; on one screen the two split the
screen, with ways to look closer (below). From the library the preview is a companion over an **invented save**; in a game it's the
**real companion** over the player's own game.

## What it walks through

Every step is a screen of its own: a title, one line saying what it changes, the choices as tiles (each drawn in the look it gives,
like THEME's swatches and FONT TYPE's names in their own font), and NEXT / BACK. A step whose settings can't apply here is left out
(not greyed): flagged rows while their flag is off (`flaggedRows`' lists), and the library steps (9, APP BACKGROUND) in a game.

| # | Step | Settings (the stores they already write) | Preview shows | Notes |
|---|---|---|---|---|
| 1 | VIEW | VIEW RETRO / MODERN (`AppViews.set`, wears its font) | companion PARTY | the big one first: everything after is seen in it |
| 2 | COLOURS | THEME (`pickTheme`, seasonal ones in their dates, MY LOOK's themes), DARK MODE (OFF / ON / AUTO) | PARTY, then the open tab | tiles = `themeSwatch`; a CREATE A THEME tile opens the editor (top screen only) and comes back |
| 3 | IN A GAME | LOOK > IN GAME: GAME COLORS / MY THEME (`Prefs.gameLook`) | in a game: the real one. From the library: the companion in a few games' colours (chips: FIRERED / EMERALD / HEARTGOLD / BLACK), `CompanionSkins.gameHue` of each | explains why THEME doesn't show in a game on GAME COLORS (`themeInGameOff`) |
| 4 | TEXT | FONT TYPE (built-in + MY LOOK's fonts, `FontChoice`), FONT SIZE (S / M / L, MORE SIZES slider) | SETTINGS tab (lots of text) | a size the companion can't fit is shown cut in the preview, not hidden |
| 5 | PICTURES | APP BACKGROUND (from the library only), COMPANION BACKGROUND (`LookBackground`, still or moving) | PARTY with the backdrop | ADD A PICTURE opens the picker (see "Files") |
| 6 | TAB BAR | which tabs (`Prefs.companionTabs`, five + MORE), POSITION (`TabBarPlace`), SIZE COMPACT, SHOW AS ICONS / PLAIN ICONS | the bar, spotlit | tabs picked by tapping tiles in order, like TAB BAR's page |
| 7 | HOME | HOME TAB's cards and shortcuts (`Prefs.homeCards` / `homeShortcuts`) | HOME | `HomeLayouts` drops a card that doesn't fit: the step says "shows on a bigger screen", as SETTINGS > HOME TAB does |
| 8 | BATTLE | BATTLE STYLE GEN 4 / GEN 5 (`Prefs.battleStyle`) | the BATTLE tab over an invented battle | takes the place of `BattleStyleIntro` |
| 9 | LIBRARY | LIBRARY VIEW (LIST / GRID / CARTRIDGES / CAROUSEL / SPOTLIGHT), MENU BAR place + MENU BAR SIZE | the top screen itself (the wizard steps aside to a strip while this step is open) | from the library only |
| 10 | DONE | a list of what changed, each with its old value; KEEP / UNDO ALL; SAVE AS A THEME (makes a `ThemeDraft` of the colours / font / pictures picked) | the companion's HOME | |

Left out on purpose (the user's call, 2026-11-28: the look only; each still one tap away in SETTINGS, the DONE page links them): the
game screen's settings (HUD LAYOUT / LOOK / SIZE and its EDIT LAYOUT, SIDE BARS, TOUCH CONTROLS' layouts / looks / skins), QUICK MENU
STYLE, DESCRIPTIONS / GROUP TABS, the theme editor's fields, PLAYER LOOK & co. (MAKEOVER is per game and needs the player's other ROMs).

Every step has **KEEP AS IT IS** as its first tile (the current value, outlined), so NEXT through the whole wizard changes nothing.

## Where it runs

### Two screens, from the library or Settings

- Top screen: the wizard, full screen, on the app's own backdrop (it wears every pick too: VIEW, THEME, FONT change the wizard
  itself, so the top screen previews the library-side look for free).
- Bottom screen: the preview in a `DualScreenPresentation` (it takes any content), never focusable: keys go through the activity as
  the dual-screen launcher's do (`LibraryActivity.dispatchKeyEvent`). The launcher's own Presentation is dismissed while the
  wizard is up and comes back after (`syncLauncher`).
- SWAP SCREENS: the wizard goes where the library is and the preview on the other screen, whichever that is (`Screens.swapped`).

### Two screens, in a game

- The wizard over the game on the game's screen, in the stage's over-game layer (`GameStageLayout.overGame`, where `HudEditor` and
  the touch editor already sit). The game pauses while it's up (the user's call: the wizard covers it; unlike the companion window,
  which leaves the game in view and never pauses it). It resumes when the wizard closes.
- The preview is **the companion itself** on the other screen: picks go through the companion's own settings object
  (`CompanionSettings`), so it redraws exactly as when the row is changed in its SETTINGS. The companion is driven to the step's tab
  (a new `CompanionScreen(previewTab = ...)` that follows the step, and gives the player's tab back at the end).
- With CLOSE COMPANION on: the wizard opens the companion back first, and closes it again at the end.

### One screen (the hard case)

The preview can't be the whole other screen, so it's split, and three things make a change easy to see at that size:

1. **The split**: sideways, the wizard's list on the left (~40%) and the preview on the right, drawn at the side panel's density
   (`sidePanelDensity`: at least 500 dp of companion, whole GBA pixels so the pixel font stays sharp). Upright (a phone), the preview
   on top in the companion's own shape (the Thor bottom screen's 1080/1240, `PortraitLayout`) and the wizard under it. A
   foldable on its hinge: preview on one half, wizard on the other (`FoldPosture`).
2. **The spotlight**: each step names the part of the preview it changes (`WizardFocus`: TAB_BAR, BACKDROP, TEXT, HOME_CARDS,
   BATTLE_BUTTONS, WHOLE). For the parts smaller than the preview, the preview zooms on it by a whole factor (2x on the tab bar, the
   SETTINGS rows at 1:1 for FONT SIZE) and a frame pulses round it once after each pick, then eases back out after ~1.5 s. Measured
   from the real layout (the part reports its bounds through a `Modifier.wizardTarget(TAB_BAR)`), never from guessed coordinates.
3. **Before / after**: a held BEFORE button (or holding Y) shows the preview with the value the step started from; let go and it's
   back. A tap on the preview (or X) opens it **full screen** (the wizard hides, a small bar at the bottom: the step's title, the
   choice's name, ◀ ▶ to step through the choices right there, B / tap to go back). That's the "is it really what I want" look at
   the real size.

In a game on one screen the preview is the live companion drawn in that split (a second `CompanionScreen` over the same live
snapshot, `TelemetryStore`), over the dimmed, paused game; the companion window and side panel close while it's open.

### Small screens

The RG DS (640x480, a short companion) and a phone's smallest companion get the same steps; the tiles go to two rows of three and the
split gives the preview its minimum height first. `CustomizeLayoutTest` checks every companion size like `HomeLayoutTest` does.

## The preview

### From the library: an invented save

No ROM, no fixture, no real names or art (the project's rule): an `InventedCompanion` (shared-ui, commonMain) builds a `SnapshotView`
in code.

- **Creatures**: the website's ten (`website/src/lib/creatures.js`: EMBERPUP, GALEFINCH, VOLTMOUSE, ...). Their icon sheets are
  already made by `npm run docs-art` into `docs/manual/art/creatures/*.png` (committed); a Sync task copies them and the invented
  region map (`docs/manual/art/regionmap.png`) into `assets/preview/`, like `assets/pc_preload/` from `linux/pc_games`. Our own
  drawings, so bundling them is fine; NOTICE needs nothing new.
- **The save**: a party of six (one fainted, one poisoned, one holding an item, an egg), a small bag of invented items (DAISY BALL,
  SODA SPRAY, ... `Invented`'s names, moved from ui-preview into shared-ui so docs shots and the wizard share them), money, a place on
  the invented map (DAISY TOWN), a trainer for HOME's TRAINER card, an invented battle for BATTLE (EMBERPUP vs CRAGMAW).
- **Which game it reads as**: the PC fan games' kind, `GameKind.ESSENTIALS`, whose names, types, moves and icons all come with the
  snapshot (`isPcGame` in ActiveTables), with a tiny type table like `PcCompanionSample`'s. It's set as `activeGame` only while the
  preview is up and nothing runs (the library), and put back after. To check in phase 1: every tab the preview shows draws with no
  ROM tables (no species name looked up by id from a real game's table). If one doesn't, a `LocalInventedNames` the lookups read
  first, rather than a new `GameKind` (which every `when` over it would have to learn).
- **Tabs it shows**: HOME, PARTY (+ a summary), BAG, MAP, BATTLE, SETTINGS (its rows inert: a tap does nothing, it's there for FONT
  and TAB BAR). Not DEX, GUIDE, CARD, BOXES, STATES (they need ROM data or would name real things).
- The same snapshot replaces ui-preview's disguised fixture for the docs' companion shots later (not needed for this).

### In a game: the real one

The live companion with the player's game, sprites and colours. GAME COLORS vs MY THEME then shows for real on step 3.

## Changing and undoing

- **Live**: a pick is written at once through the same setters the rows use, so both screens (and the HUD) follow by themselves:
  VIEW, THEME, FONT, DARK MODE, backgrounds, bars are Compose state behind `ThemeStore`; tab bar / HOME / BATTLE STYLE through
  `Prefs` + the companion's revision.
- **Undo**: on start the wizard takes a `LookSnapshot`: every `ThemeStore` field plus the `Prefs` keys its steps write (game look,
  companion tabs, home cards / shortcuts, battle style, library view mode). UNDO ALL (DONE page), CANCEL (BACK on the first step, or
  the X with "Leave without keeping your changes?") puts it back. Leaving any other way (HOME, the app killed) keeps what was picked:
  each pick is already saved, as in SETTINGS.
- Settings are global (none of these are in `PerGameSettings.KEYS`), so a wizard run in a game changes every game's look; the
  first step says so in its line.
- **Files**: ADD A PICTURE / ADD A FONT / CREATE A THEME are the top screen's (pickers, keyboard). From the library they open the
  same screens as MY LOOK (`Screen.MY_LOOK` / `THEME_EDIT`) and return to the step. In a game they're offered on the top screen's
  wizard too (the game is paused already). On one screen in a game: the pictures already added only, with "Add more in
  the library's Settings > MY LOOK".

## Controls

D-pad / stick move between tiles, A picks (and applies), B goes back a step, L / R = BACK / NEXT, Y = hold BEFORE, X = full-screen
preview, START = DONE. Touch: tap a tile, swipe the preview for the next choice. The tiles take Compose focus on the top screen
(`gbaFocusRing`), the launcher's way (`keyDrivenFocus`) on the library's Presentation. No haptics (the click sound only).

## Entry points

- Settings (top screen) > LOOK: **CUSTOMIZE** first in the group, NEW tag `CUSTOMIZE` (`NewFeatures.CUSTOMIZE`).
- Companion SETTINGS > LOOK: the same row (it opens the wizard on the game's screen; on one screen, the split over the game).
- The 1.7.0 update's one-time ask on the Library (the user's call): "1.7.0 lets you make PokeDaisy your own. TRY IT / LATER / NO
  THANKS", **replacing** `AppViewIntro` and `BattleStyleIntro` (their questions are steps 1 and 8; both go, with their prefs'
  asked flags read as the new ask's), in AppViewIntro's place in the one-time windows' order. LATER asks again on the next library
  open, once.
- First-time setup's last step ("MAKE IT YOURS", skippable like every step), so a new player sees it once.
- Not a TIP card: the tips are for features found in play (FeatureTips' rules).

## How it's built

| Piece | Where | What |
|---|---|---|
| `CustomizeWizard` | shared-ui `companion/customize/` | pure: the steps (`WizardStep`: id, title, line, focus, choices), which apply (flags, game, screens), the order, `LookSnapshot` take / restore. `CustomizeWizardTest` |
| `CustomizeTarget` | same | the interface the steps write through: `AppCustomizeTarget` (library / Settings: `Prefs` + `ThemeStore`) and the game's, over `CompanionSettings` (so the live companion redraws as from its SETTINGS) |
| `CustomizeWizardScreen` | shared-ui `companion/ui/` | the wizard's UI from the menus' pieces (`OptionTitleWindow`, `PanelHeader`, tiles over `OptionListWindow`), RETRO and MODERN (`modernView`) |
| `CustomizePreview` | shared-ui `companion/ui/` | `CompanionScreen` over a snapshot + `previewTab` + spotlight / zoom (`WizardFocus`, `Modifier.wizardTarget`), BEFORE, full screen |
| `InventedCompanion` | shared-ui `companion/data/` | the invented `SnapshotView`, `Invented`'s names (moved from ui-preview) |
| `CustomizeHost` | app | where it opens: two-screen (Presentation), split (one screen, `CustomizeSplit` like `SidePanel` / `PortraitPanel`), over the game (`overGame`); pickers; pausing |
| Hosts | `LibraryActivity`, `SettingsActivity`, `PokeDaisyActivity` | the row, the one-time ask, keys (`dispatchKeyEvent` first, like `keyCapture`), Presentation swaps |

The wizard never builds its own copy of a setting's logic: each choice calls what the row calls (`AppViews.set`, `pickTheme`,
`AppFonts.set`, `CustomLook.*`, `Prefs.companionTabs = ...` + `changed()`), and a step's tiles come from the same option lists the
rows open (`APP_THEMES` / `availableThemes`, `AppFont.entries` + MY LOOK's fonts, `TabBarPlace.entries`, ...), so a new theme or
font shows in the wizard by itself.

## The repo's rules for it

- NEW tag `CUSTOMIZE` on both screens' rows, its id in `NewFeatures.ALL`.
- Manual: a "Customize" section in `docs/manual/screen.md` (the steps in plain words, the one-screen split, BEFORE, UNDO ALL) and
  `CUSTOMIZE`'s words in `SETTING_KEYWORDS` ("wizard customise personalise make it yours look setup theme"), in backticks on the page.
- Every string through `tr()` with its eight translations (a new `TrCustomize.kt`); tiles sized for the longest (`LocalizedScreenshotTest`).
- Behind `FeatureFlags.modernLook` (most steps are its settings): off, no CUSTOMIZE row, no ask.
- Looking at it: ui-preview shots `customize-*` (each step, two screens and both one-screen splits, RETRO / MODERN, dark, the RG DS's
  640x480, the full-screen preview), a `CustomizeWizardScreenshotTest` for the companion-side preview, docs shots for the manual
  (`DocsShots.kt`).
- Weak devices: the preview is one more full companion on screen; under LIGHT COMPANION the spotlight doesn't animate (a frame, no
  pulse, no zoom ease) and a moving background stays on its first frame.

## Phases

1. **The wizard on the top screen, from the library**: steps 1-4, 6, 10; the invented companion; two screens and both one-screen
   splits; BEFORE and the full-screen preview; UNDO ALL; the Settings row. The ESSENTIALS check above.
2. **In a game**: the live companion as the preview, over-game host, pause, the companion's SETTINGS row, `previewTab`.
3. **The rest**: steps 5, 7, 8, 9 (pictures and their files, HOME, BATTLE, LIBRARY), SAVE AS A THEME, the one-time ask (replacing
   the two intros), setup's step, the manual's shots.

## Built differently (phase 1)

- **No KEEP AS IT IS tile**: the tile that's on now is framed and its button red; NEXT keeps it. One tile less to read past.
- **SEE BEFORE is a toggle**, not a hold (SEE BEFORE / SEE AFTER, Y on a controller): it works the same by touch and by keys, and
  any pick or step puts the picks back first.
- **IN A GAME from the library** shows the two choices as pictures (a few games' hues; your theme's swatch) with a line saying the
  companion wears your theme outside a game. The preview can't show game colours without a game: their colours reach every window
  through process-wide state, so the wizard itself would wear them too.
- **TAB BAR** is POSITION, SIZE and SHOW AS; which tabs are on the bar stays on TAB BAR's page (phase 3, with HOME).
- **The lean (zoom)** only happens when the spotlit part is well smaller than the preview (a whole factor up to 2x): the tab bar
  runs the companion's whole width or height, so on TAB BAR the spotlight is the blinking frame alone.
- **The preview reads as a PC fan game** as planned (`GameKind.ESSENTIALS`, its own type table): HOME, PARTY with the summary and BAG
  draw with no ROM tables. MAP has no picture yet (phase 3: the docs' invented region map).
- **Small screens**: under 600 dp wide the wizard gets 56% of a side-by-side split, under 640 dp its buttons go to two rows, and under
  360 dp tall (the RG DS on one screen) one row in the smaller letters, FULL VIEW a tap on the preview.

## After phase 1 (the user's calls, 2026-11-28)

- **A new install starts on MODERN** (its font with it); a player updating keeps the view they had. Decided once at app start by
  `FirstLook` (first install = last update), so even the first screen is in the right view.
- **The one-time ask is in** (`CustomizeIntro`, the Library's first one-time window): TRY IT / LATER (asks once more on the next
  start, then without LATER) / NO THANKS, to players updating only. It replaced `AppViewIntro`. `BattleStyleIntro` stays until the
  BATTLE step is in the wizard (phase 3); then it goes too.

## Decisions (the user's, 2026-11-28)

1. **Scope**: the look only. The game screen's settings (HUD, SIDE BARS, touch controls) stay out; the DONE page links them.
2. **In a game**: the game pauses while the wizard is up, and resumes when it closes.
3. **The one-time ask**: one CUSTOMIZE ask for players updating to 1.7.0 (and the last step of first-time setup) replaces
   `AppViewIntro` and `BattleStyleIntro`.
4. **Library steps in a game**: left out (LIBRARY VIEW, MENU BAR, APP BACKGROUND). In a game the wizard changes the companion's look.

## Phases 2 and 3 as built (2026-11-28)

- **In a game** (phase 2): the companion SETTINGS' LOOK > CUSTOMIZE (`CompanionSettings.customize`). `PokeDaisyActivity.openCustomize`
  adds `CustomizeHost` to the activity's own window (focusable wherever the stage is: keys and Compose focus work), the game held
  by `EmulatorEngine.pausedByMenu` (co-op's hold: no frame, no sound; saves / suspend / sleep / stop still served). With the companion
  on the other screen (two screens, not swapped, not a DS / 3DS game) that companion draws the preview over the live game
  (`CustomizeLive`) and comes back on SETTINGS' CUSTOMIZE row after; otherwise the split (swapped, one screen, CLOSE COMPANION).
  The game's buttons as bound (`customizeTakes`); leaving the game (pause) closes it with the picks kept. `previewTab` follows the
  step through `CustomizePreview` as from the library.
- **The rest** (phase 3): PICTURES (COMPANION BACKGROUND, + APP BACKGROUND from the library; ADD A PICTURE opens the picture picker (2026-11-29: MY LOOK alone confused the user),
  `CustomizeActivity.addPicture`; in a game a line points to MY LOOK), HOME (its cards, tiles that each toggle: `WizardQuestion.multi`),
  BATTLE (BATTLE STYLE, the preview is `BattleStylePreview` since there's no battle), LIBRARY (from the library only: LIBRARY VIEW,
  MENU BAR, MENU BAR SIZE, seen once CUSTOMIZE closes). Settings kept in Prefs go through `CustomizeWizard.prefs` (+ `rev` for
  Compose) and `LookSnapshot`'s new fields; the preview's HOME / battle style read the wizard (`PreviewSettings`). ALL SET's SAVE AS A
  THEME (`ThemeFiles.create` + the added font and pictures, not worn). First-time setup's last step MAKE IT YOURS (`SetupState.Step.LOOK`).
  With `modernLook` on, the Library's BATTLE STYLE ask is gone (CUSTOMIZE's BATTLE step and setup's step ask instead; iOS keeps it).
- **TAB BAR's tabs** (later the same night): ON THE BAR, a tile per tab (`WizardArt.Tab`, the bar's own icons) that each go on (at the
  end) or off, five at most (`MAX_BAR_TABS`), the preview's bar following (`PreviewSettings.companionTabs`).
- **MAP**: the docs' invented island (Daisy Isle, docs-art.mjs) is the invented save's Town Map, through the PC fan games' path
  (`PcTownMap`, its picture in `InventedArtGen.kt`): its towns and routes named by us, DAISY TOWN where the save stands.
- **HOME's shortcuts**: a second question on HOME, a tile per tab taking the first empty of the six places, or giving it back.
- **Not done**: a foldable's split
  (`FoldPosture`) and a device run of the in-game host (the
  Mac's disk was too full for a native build that night). The manual's shots are in (`DocsShots`: customize-wizard / -preview /
  -one-screen, setup-look, companion-theme-navigator).

