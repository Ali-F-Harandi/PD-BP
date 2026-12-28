# One and two screens, SWAP SCREENS, side panel, upright, foldables, touch controls, controllers, BACK

**SWAP SCREENS** (SETTINGS on either screen, SCREEN group, only with a second screen; `Prefs.swapScreens`): the game
on the second display and the companion on the main one, for a device whose main display is its bottom screen
(the Anbernic RG DS, by a user's report - no device to check it on yet, and no automatic rule until someone posts
its `dumpsys display`). The activity never moves: the two windows trade *contents* (`PokeDaisyActivity.syncPresentation`)
- the game's stage (`GameStageLayout`: game view, status bar, touch pad, HUD, side panel) goes into the Presentation
(`DualScreenPresentation` takes any content now) and a companion becomes the activity's content. A Presentation
can't go on the default display (WindowManager refuses TYPE_PRESENTATION there), which is why it's not the other way
round. The GLSurfaceView makes a new GL thread each time it's attached again, and a detached one's `queueEvent`
goes to the old, exited thread - so `EmulatorView` hands the frame buffer over under a lock, not through the queue.
The stage keeps its own ViewTree owners (set on itself), the Presentation's are on a frame around its content.
`Screens` finds the second screen (ui-preview shims it as the Thor's).
Every Compose view on the stage runs on `stageRecomposer` (the activity's own, set as the stage's `compositionContext`):
a ComposeView keeps the coroutine scope of the first window recomposer it met, the stage changes windows on every
HOME / sleep / lid close while swapped, and once that first one was cancelled every tap handler on the stage (HUD, touch
controls, BATTLE BUTTONS) started dead - the views swallowed touches and nothing happened. Never let a view that moves
between windows fall back to the window's recomposer. An app left on the second screen (Chrome on the Thor's bottom one, the user's report 2026-11-05) has the say over that screen's bars: `hide` from a Presentation, which can't take focus, does nothing, and the white gesture handle sits on the companion. The Presentation watches its insets (`watchBars`, nav bar still visible after 1.5 s = no swipe) and `SecondScreenHolder.coverApp` puts its window over the app, hiding the bars; `uncoverApp` in `onPause`. With the launcher there the bar reads hidden, so nothing opens. CLOSE COMPANION works swapped too: the activity itself moves to the
second display (`Screens.moveToDisplay`, the game its content, the main screen Android's; Android 10+ keeps both screens'
activities resumed); meanwhile the companion opens over the game there as on one screen (`companionOverGame`:
`syncSingleScreen(true)`, the side panel's tab / window, BACK opens it) and its SETTINGS shows OPEN COMPANION
(`CompanionSettings.companionClosed` / `openCompanion`), which moves the activity back. The new intent's pause / resume
around a move is skipped (`movePause`), so the game doesn't reload. The Thor's input dispatcher can drop the window's focus on a move (it
asks while the window's input info still names the old display, then never again: no buttons reached the game after OPEN
COMPANION), so `followDisplay` checks 600 ms later and flips FLAG_NOT_FOCUSABLE off and on to make it ask again (`refocus`). SETTINGS > COMPANION BUTTON (`Prefs.companionTab`, NEW
tag) hides that white edge tab (`SidePanel.openTabShown`) and the HUD's COMPANION (2026-11-15: `companionButtonShown`); BACK, the COMPANION hotkey and the QUICK MENU still open the companion. Over the
game there the companion fills the screen (`SidePanel.setFullScreen` -> `SidePanelHost(fullScreen)`: window keys, no frame),
whatever COMPANION VIEW says. The Thor's own controller focus mode decides where its pad goes: locked to the top screen
(`screen_focus_lock`), touching the bottom moves Android's focus but not the pad; the user's fix was its Auto-Lock mode.

**Before the player is in the game** (`GameStart.waiting`, CompanionScreen's WAITING pane: the game's empty party slots +
PRESS START): PARTY / BAG / MAP / CARD wait on a boot from the title (RESTART, a fresh launch) until `onField`, a battle or
`PLAY_POSITIONS` places walked (Too Many Types 2 fills its position in on the title); a resume from a state counts as
playing at once (`waitForPlay` / `nowPlaying` in PokeDaisyActivity). Android drops the first touch on the second screen after the game opens (an input reconfiguration
cancels it, system-side).

**SINGLE SCREEN** (SETTINGS > SCREEN on both screens, only with a second screen; `Prefs.singleScreen`, OFF, NEW tag; a player's
request to multitask without closing the app): `PokeDaisyActivity.secondScreen()` returns null while it's on, so `syncPresentation`
takes the one-screen path below (window / side panel, HUD, BATTLE BUTTONS, the user's rotation) and the second display is Android's.
`CompanionSettings.usesSecondScreen` (= hasSecondScreen && !singleScreen) gates SWAP SCREENS / the one-screen rows; CLOSE COMPANION
goes too. Flipped from the companion, the window opens at once (it would otherwise just vanish from the bottom screen).

**Single-screen devices** (`SidePanel.kt`, Compose pieces in `companion/ui/SidePanel.kt`; tested on the
Retroid Pocket 6, 1920x1080): with no second display (`syncPresentation` finds none, debug mirror off) and held
sideways, SETTINGS > COMPANION VIEW (`Prefs.companionWindow`, both screens, NEW tag) picks the **window** (default) or
the side panel. The window (`SidePanelHost(window = true)`): the companion framed in the middle at 88% of the height,
at least the Thor bottom screen's shape and wider on a wider screen (`companionWindowSize`: 0.78 of the screen's aspect,
up to 1.4:1 - the user asked for a wider one on the RP6), over a dim of the game, which keeps running (the user's call:
no pause); an X at its top right (beside it, else on its corner), small L / R keys at the tab bar's ends
(`LocalShoulderHints` -> `ShoulderHint`; the user's call over
a button legend), no lock tab. While it's open the game's buttons are the companion's: `PokeDaisyActivity.menuKeyTakes` maps each
key through the player's bindings (`GbaInput.buttonFor`) to a `MenuKey`; B = `onBack`, START closes, the rest go to
`CompanionKeys` (newest handler first, like `CompanionBack`; `CompanionScreen` steps tabs on L / R). Keys pressed in
it are withheld from the game until let go (`menuHeld`), held keys are released on open (`GbaInput.releaseAll`), hotkeys
only hear releases. **D-pad / A = Compose focus, as on the top screen**: what no handler takes, `SidePanelHost` passes to
`SidePanel.focusKey`, which sends the D-pad's own key event (A = DPAD_CENTER) to the panel's view after
`requestFocusFromTouch` (out of touch mode, also on open: else Android eats the first press to leave it). With nothing
focused (never make that view focusable in touch mode when it's a `ComposeView`: it wraps the view Compose draws in, takes the
focus for itself with Android's grey highlight over the whole companion, and every key is lost, 1.7.2-beta.5; the inner view's
own flag is set by `CompanionFocusHost`), `FocusStarts` puts it on the newest start first (`Modifier.focusStart`: GroupedRows' / OptionRows' cursor row;
`OptionOverlay` registers its current choice), so SETTINGS' cursor follows focus (`onFocused`) and only one row is white
(`OptionSelector` too). Pop-ups trap focus and give it back via the `OverlayStack` the window provides. Anything clickable
is a stop, so give a clickable a focused look (`gbaFocusRing`: tab chips, `PlatinumButton`, `OptionButton`; rows turn
white) or `focusProperties { canFocus = false }` (the title window's back arrow, the window's X, the L / R keys). Checked on the
API 32 emulator in landscape (`adb shell input keyevent KEYCODE_DPAD_DOWN / BUTTON_A / BUTTON_L1`; `uiautomator dump`
finds the focused node; game keys need `sendevent` holds on `qwerty2`, `input keyevent` is shorter than a frame).
PARTY: `PartyGrid` moves its selected slot (the game's own cursor art) to the focused one and starts on it (slots have
no ripple: its focus layer greyed the art). ITEMS: a focused row selects its item (the bag's ▶ + description), A on the
selected row sends focus to USE / GIVE (`actionFocus`; a tap still closes it), the first row is the start. In the window BATTLE
is INFO / SUGGESTIONS only (the user's call: `canUseControls` is false under `LocalCompanionWindow`; the player uses the
game's own menu); `FoeSlot`, folder tabs, SORT have rings. A battle pick (from the HUD's BATTLE BUTTONS) or FLY closes the
window (`PokeDaisyActivity.closeCompanionWindow`, in `battleInput` / `flyAction`). DEX rows turn white on focus, starting on
`DexUiState.lastOpened`. The HUD keeps its COMPANION button while the window is up (`SidePanel.windowMode`).
MAP: the map itself is a stop (the tab's start, `RegionMap` ringed): the D-pad moves its tile cursor (`cursorTile`, through
`onTap`, so the label names each place), and off its edge on the buttons' side (top / right; bottom-row maps bottom / left)
`focusProperties` send it to them, and they send LEFT / DOWN (UP on a bottom row) back - inside the map's own box neither finds the
other. GUIDE: the page cursor follows focus (OptionRows `onFocused`), entries are white on focus and every one is a stop (facts too:
else the D-pad can't scroll HERE). STATES: the thumbnail isn't a stop (LOAD is), SAVE of the current slot is the start. CARD: one
ringed stop, never disabled mid-flip (a disabled clickable drops the focus). Rows with nothing to tap that the D-pad should walk
use `Modifier.focusRow` (ACHIEVEMENTS, leaderboard entries); pages with nothing to tap that scroll use `Modifier.dpadScroll` (DEX INFO
/ AREA / MOVES, the summary's matchups): one stop, UP / DOWN scroll, focus moves on at the ends, no stop while it fits, its ring just
outside the edge (inside, it covered the rows' first letters).
The window (not the side panel: "way too small" there, the user's call) gets `LocalTextStep` -1 on a screen >= 2.5" tall (`COMPACT_TEXT_INCHES`, the short side by xdpi /
ydpi - the user's call, by height: the RP6 and the 4.5" RP Nova are both ~2.7"): text over 1x a font pixel smaller, never
below 1x, GBA pixels (paddings) unchanged; `WindowRp6ScreenshotTest` renders it at the RP6's 369 dpi.
Otherwise the side panel: a panel on the right of the game's screen. A BACK tap slides it in over the game; with it open
BACK is the companion's back, and with nothing left to go back from it closes the panel - unless it's locked.
The tab on its edge (`SidePanelHandle`: a padlock, `ShadowedPixelIcon`) locks it beside the game (the game's right margin,
which `GameStageLayout` honours; the touch pad moves to the game's side whenever the panel is open) and
unlocks it; two more tabs for touch (`SidePanelOpenTab` on the screen's right edge, bottom, while closed;
`SidePanelCloseTab` outside the panel's bottom-left corner, which closes it even locked) go see-through
(`LOCKED_TAB_ALPHA`) while locked; dragging the lock tab sideways resizes it (`DragFrame`, screen coordinates - the tab moves with the
finger), snapping when the game is within 48 px of a whole-number scale. Default width half the screen: the
game at exactly 4x on 1080p; also checked at 3:2 (810 px panel, all fits) and 4:3 (640 px, a few names
truncate). The panel draws the companion at `sidePanelDensity` - the Thor's own 2.625-equivalent where it's
big enough, else enough to give it 500 dp of width (half a 1080p screen: ~1.9, where the pixel font steps
down to 2 screen px per font px and nothing truncates). ui-preview: `-PcompanionW=960 -PcompanionH=1080`.
Prefs: `sidePanelDocked` (a locked panel comes back with the game), `sidePanelWidth`. The game is a
SurfaceView: the window's hole over it is measured from where views were at the last layout, so the slide
re-requests the transparent region every frame (`punchThrough`) - without it the panel and tab stayed
hidden over the game.

**Phones upright** (`PortraitPanel.kt`, Compose pieces + the sizing math `PortraitLayout` in
`companion/ui/PortraitPanel.kt`): one screen held portrait puts the game across the top (`GameStageLayout.topAligned`,
the game's own shape whatever ASPECT says) and the companion docked along the bottom, always open, at
`sidePanelDensity`. Its height is `Prefs.portraitCompanionRatio` (height / width, default the Thor bottom
screen's 1080/1240, so it keeps its shape across phones; from `MIN_RATIO` 0.6 to everything under the game):
drag the grip on its top edge (`PortraitGrip`, the shared `DragFrame`, snaps to the default / largest) or tap
it to step small / default / full. The touch pad takes the gap between them when it fits (`padInGap`), else
lies over the game. `PokeDaisyActivity.syncSingleScreen` picks SidePanel or PortraitPanel by orientation and
again on rotation (`onConfigurationChanged`); the manifest no longer locks landscape - `syncOrientation`
locks it with a second screen (or the debug mirror) and follows the user's rotation (`SCREEN_ORIENTATION_USER`)
without one. Paparazzi: `PortraitScreenshotTest` (Pixel 6, 1080x2400); ui-preview's `*-phone` shots are the
Library at that size.

**FOLD LAYOUT** (SCREEN group on both screens, `Prefs.foldLayout` ON, shown once the device has reported a hinge -
`Prefs.foldSeen`; NEW tag; 2026-11-02, players' requests): Jetpack WindowManager's FoldingFeature (`androidx.window` +
`window-java`'s callback adapter: PokeDaisyActivity is a plain Activity) -> `FoldPosture` (companion/FoldPosture.kt, pure,
`FoldPostureTest`: half open or a separating hinge, in the stage's coordinates, not within 25% of an edge). TABLETOP (hinge
across) = `PortraitPanel.hinge`: the game and touch controls above the hinge, the companion (a DS game's touch screen) below,
no grip, whichever way the phone is held - the user's call: companion on the bottom, like the Thor; BOOK (hinge down) =
`SidePanel.book`: the right page locked from the hinge, no tabs, BACK only the companion's. `syncSingleScreen` picks them;
`foldRelayout` re-places the hinge when the stage resizes. Not tried on a foldable or its emulator yet.
TABLETOP CONTROLS > BOTTOM SIDES on Android keeps the companion placed above the touch controls (`GameScreen`'s
`tabletopPanelUnderControls` is iOS's): the controls are an AndroidView, and Compose hands a touch only to the topmost view it
lands in, so a miss the controls let go never reached the companion under them (GitLab #20, 1.7.2 beta 1 to 6).

**TOUCH CONTROLS** (was TOUCH PAD; SETTINGS > CONTROLS on both screens, a page with a preview; `TouchControlsStyle` in
`companion/TouchControlsSettings.kt`, `Prefs.touchControlsStyle`, NEW tag): one geometry for the game, the preview and the
editor (`companion/ui/TouchGeometry.kt`: sizes in dp, presets SIDES default / CLASSIC / COMPACT, SIDES falling back to
CLASSIC where the bars beside a 3:2 game are too narrow - 16:9, upright; the player's CUSTOM layout per orientation as
edge-anchored `TouchPlace`s), drawn in Compose in the HUD's GLASS pixel look (`companion/ui/TouchControls.kt`; the game's
`TouchControlsView` only hosts it). EDIT LAYOUT runs over the game (`PokeDaisyActivity.openTouchEditor`, the real stage:
`measuredTouchStage`) or, in the top-screen Settings, over a stand-in built by `simulateTouchStage`. Extras (FF tap / hold,
QUICK MENU, TURBO A / B through `GbaInput.setTouchBits(gba, turbo)`, SAVE / LOAD STATE) go through the hotkeys' handler.
`TouchGeometryTest` checks every preset x size x screen for overlaps and off-area buttons: rerun it after touching the
presets. AUTO counts only a gamepad source with an A button as a controller (`isGamepad`): some phones list a built-in
joystick-source device, which hid the controls. Upright, POSITION (TOP / MIDDLE / BOTTOM, presets only) moves the
whole block within its room (`shiftTo`), and the page repeats DISPLAY OPTIONS' COMPANION (AT BOTTOM / UNDER GAME); the
upright preview shows only the screen's part around the controls. EXPAND upright fills everything above the companion, so
there UNDER GAME = the controls' own strip along the bottom (`PortraitLayout.arrange(padStrip)`, `TouchGeometry.naturalHeight`,
set by `syncTouchControls`), and COMPANION / POSITION grey out with a reason where they'd do nothing (`uprightCompanionRow`). ui-preview `touch-*` / `settings-touch*` shots.
LOOK (GLASS / SOLID / OUTLINE / CONSOLE) and COLORS (`TouchColors`, ARGB + optional A / B / X / Y accents) are drawn through
`PadPaint` (TouchControls.kt); MIRRORED / RAISED are transforms of SIDES / CLASSIC (`TouchGeometry.mirrored` / `raised`). **SKINS**
(NEW tag `TOUCH_SKINS`): Delta's `.deltaskin` (zip: info.json + PDF / PNG) read by our own parser (`companion/DeltaSkin.kt`: the
representation closest in shape, `SkinFit`: sideways the whole picture with the game moved into its screen through
`GameStageLayout.skinGame`; upright only the part under its screen, from its topmost button, in the controls' area), imported on the
top screen only (`DeltaSkinStore`, files/skins/<identifier>/: entry names checked, size / count capped), pictures decoded by
`SkinImages.decode` (the app's `SkinBitmaps`: PdfRenderer / BitmapFactory; ui-preview's PNG-only `DemoSkin`). GBA and GBC skins
only (a GBC skin for Game Boy games); DS skins are refused for now. **No third-party skin is ever bundled, linked or shown in our
shots** (the overlays' rule): ui-preview's demo skin is drawn in code. `DeltaSkinTest`.

**External controllers** (8BitDo, GameSir, ...): `configChanges` includes `keyboard` (many controller modes
register as a keyboard, and connecting one recreated the activity mid-game); diagonal D-pad keycodes press
both bits; joystick motion is taken in `dispatchGenericMotionEvent` before a focused ComposeView in the same
window sees it; a real button used for the game hides the AUTO touch pad even when the device doesn't report
itself as a gamepad (`physicalPadUsed`, reset when a device goes); an unbound BUTTON_MODE (HOME / guide) is a
BACK tap (`companionBackTap`); connect / disconnect show a HUD notice. Not tried on real controllers yet.
Analog L2 / R2 (Retroid's triggers send no keys) are the BUTTON_L2 / R2 keys past half way (`triggerKey`): hotkeys first
(their switch and bindings), then the game's controls, and the top-screen rebind capture takes them too. They used to be
hard-wired to FF / slow-mo holds, which ignored HOTKEYS OFF and any rebinding (issue #54).

**No L3 / R3** (`Hotkeys.noStickClicks`, found by PokeDaisyApp at start: the Retroid Pocket Classic by name - its driver lists
stick buttons it doesn't have - else a gamepad without them): QUICK MENU on Y and COMPANION on X by default (an old file's L3 QUICK
MENU moves too), START 2 / SELECT 2 lose X / Y (`GbaControls`' `x_y_to_hotkeys` mark); a DS game keeps its X / Y (`Hotkeys.dsOwnKeys`:
a hotkey made only of them is off there). The companion window's X sits at the end of its top bar, as tall as it, where the window
has no room beside it (`WithTopBarClose`, `LocalTopBarClose`). The HUD stays up through a map's name sign while FREE FLIGHT flies
(`GameSession.observeField(flying)`).

**Device BACK**: a BACK tap (from either screen - the Presentation forwards every key to
`PokeDaisyActivity`) is the companion's back; a hold still leaves the game. Anything that
opens over / inside a tab registers `CompanionBackHandler` (`companion/ui/CompanionBack.kt`,
newest wins, like androidx's `BackHandler`, which the Presentation / Paparazzi / ui-preview
can't host). `OptionOverlay`, `SummaryFrame` and `OptionTitleWindow(onBack)` already do, so
selectors, confirms and summary panes get it for free; a new sub-page or overlay built another
way needs its own. ui-preview's `*-back-*` shots press it (`-Ponly=back`).

**Issue #31 (STATUS BAR over a portrait game crashed)**: `PortraitPanel` sized itself in `onResume`, measuring the bar's
ComposeView before it had a window ("Cannot locate windowRecomposer") - `gameHeightFor` counts an unattached bar as 0
now. The relayout that follows resized the GLSurfaceView twice before its first frame, and GLSurfaceView keeps only the
latest `surfaceRedrawNeededAsync` callback, so the window never reported drawn and Android 12's splash stayed over the
game: `EmulatorView` runs every pending one with the next frame.

**Button marks** (`ui/PadHints.kt`, 2026-12-20): where a physical button does something on a screen it's marked, only while a controller is attached
(`PadHints.shown`, kept by `PokeDaisyApp.watchControllers`): `OptionButton(padKey = "L")`, `PadKey` beside a row it steps (the quick views; not SETTINGS' tabs, the user's call).
A new L / R / X / Y shortcut on a page gets its mark. ui-preview `-Ppad=true`. A menu or pop-up that opens uses `menuIn` / `rememberMenuIn` (GbaMenu.kt).

**A game always starts on the main display** (`Screens.mainDisplayLaunch`: `setLaunchDisplayId(DEFAULT_DISPLAY)` +
NEW_TASK, from the library and `LaunchActivity`): opened on the bottom screen, the game once ran there with the
companion over it and nothing on top. Checked on the API 32 emulator with an overlay display
(`settings put global overlay_display_devices 1280x960/240`, `am start --display 2`, `input -d 2 tap`; a pushed ROM
needs `restorecon -R /data/media/0/Android/data/<pkg>` or the app can't read it).

**The app itself opens on both screens** whichever one its icon was tapped on: a library on the second display
(`Screens.reopenOnMainDisplay`, from `LibraryActivity.onCreate` / `onResume`) reopens its own intent as a fresh task on
the main display (NEW_TASK + MULTIPLE_TASK) and removes the old task, guarded by `MOVED_TO_MAIN_DISPLAY_AT` (5 s) so a
move Android ignores can't loop; a running game whose task was brought to the second screen asks for its task back on
the main display (`Screens.bringToMainDisplay` from `PokeDaisyActivity.onResume`, once per 5 s, no restart). The
launcher never puts its Presentation on the activity's own display (`syncLauncher` needs `isOnMainDisplay`). Not yet
tried on a device: the overlay-display emulator above can (`am start --display 2 -n com.pokedaisy.app/.LibraryActivity`).

**DS cores: a press a menu took is the menu's until it's let go (2026-12-21)**: closing the quick menu, the companion or the HUD's cursor used to hide
one frame of the press, and the game read the rest as a press of its own (A on a tile talked to whoever stood in front). `DsMenuKeys` (`linux/libretro-ds/layout.h`,
both DS cores): only a button pressed while the menu was up is held back, so a direction held since before it walks on. Taps on the melonDS core go by
`tapTaken` / `overlay_tap_held()`, which `update_touch` has to ask before it gives a point on the touch panel to the game (it skips `overlay_pointer`
there). The 3DS overlay has its own (`keysTaken`). Test: `ds-layout-test`.

## WEB COMPANION on Android (`WebCompanion.kt`, `WebCompanionServer.kt`)

The page has a companion of its own: a Presentation on a private virtual display (1024x768), read back as JPEGs, up only while a page asks for
pictures. `Screens.second` must keep skipping private displays, or the game's companion would move onto it. The rows (`WebCompanionRows.kt`, both
screens' SETTINGS) read `WebCompanionControl`; the address arrives a moment after the tap, so it's a key of the companion SETTINGS' `pageRows`.
- The page sends its presses one at a time (`post()` in `linux/web.c`): a press and its release sent together arrived the other way round and the tap was lost.
- A button press lasts 70 ms at least (a click can fall between two of the game's frames), and a finger lifted away from its last place moves there first
  (else a quick drag is a tap).
- `AppToast` crashes over a game (its root has no lifecycle owner): `showHud` there. The port's rules: `project-rules`.

**iPhone sideways: the picture to the screen's edges** (Discord, 2026-12-25: black bars round the game, none on Android): the iOS host keeps
the whole stage in the safe area (`safeDrawingPadding`), and only the game's picture runs past it (`GameScreen(bleed)`,
`GameScreenFrames.bled`): `frames.game` is the picture, `frames.overlay` the box the HUD and pop-ups are laid out in, so a rect for
`gameOverlay` goes through `IosGameScreen.overGame()`. The stage isn't clipped then: a dim over the game is a `bleedingScrim`, and what
slides off the right edge goes `LocalScrimBleed` further. No bleed upright, with a touch skin, in a DS layout with both screens up or under
CUSTOMIZE; CAMERA NOTCH AVOID takes the sides off it.
