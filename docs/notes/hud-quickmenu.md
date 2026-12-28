# STATUS BAR, HUD, QUICK MENU

**STATUS BAR** (SETTINGS on either screen, `Prefs.statusBar`, off by default, live-toggled): a
white title-window strip on top of the game, exactly as wide as it (`GameStatusBar`, laid out by
`GameStageLayout`, which shrinks the game to 3:2 under it and moves the HUD down) - the ROM's
Library name, map section, money, clock (system 12/24h) and battery. Money is
SaveBlock1.money ^ SaveBlock2.encryptionKey via `NativeConfig.moneyOff` (FireRed family `0x290`,
Emerald family / R/S `0x490`, Heart and Soul `0x494`, Emerald Rogue `0x4A8` (its party mons are 104
bytes), -1 = unknown); values over 999,999 are dropped.
`MoneyTest` pins every fixture.

**HUD** (SETTINGS > HUD on either screen - the code calls it FieldHud; a page: `fieldHudRows`, shared; `Prefs.fieldHud` ON default, also with a
second screen - the user's call; `Prefs.fieldHudStyle`): a Legends-Arceus-style HUD over the overworld (`companion/ui/FieldHud.kt`) -
party icons with HP bar / status chip (no Lv; the tags get a row of their own over the icons only while someone has one) (a tap opens `MonDetailScreen` over the game), a region-map minimap (a tap opens `MapScreen`
with FLY), the bag's Poké Balls, BAG (a compact grid with USE through `ItemUse`, PP items left to the BAG tab), PC (left of BAG, `ItemUse.openPc`, where the BAG tab has it; a corner ↗ `PixelIcons.inGame` = opens the game's own screen; a "not now" pops up as an `ItemNotice`; the companion window closes on its own once the PC is up) and WILD (`hudWild`
over `GuideRomSource.encounters`, like GUIDE > HERE). LAYOUT CORNERS (default; its minimap top-right - FireRed / Emerald slide a new area's name in top-left) / CORNERS 2 (its right side swapped: minimap bottom-right, balls and buttons top-right, BAG / WILD open from the top) / RAILS (columns beside the middle 3:2) / DOCK, LOOK
GLASS (default, see-through dark) / WINDOW (OPTION windows), every window shaped like the battle HP box (`hudPanel`: its shadow `HUD_SHADOW` down-right; buttons inside panels and the quick menu's tiles `hudButtonFace`, the picked one `HUD_SELECTED` orange - the user's pick of five looks, 2026-11-09), SIZE SMALL / NORMAL / LARGE = the GBA pixel one whole screen pixel down /
up (a `Density` of `k * 16 / 20` under the HUD; its panels stay at the companion's size), then every size drawn 12.5% bigger (`HUD_SCALE`,
`hudScale`: 3 -> 3.375 on the RP6, liked over 3.5; laid out shrunk, drawn scaled from the top left - the user's call, a whole pixel
up was too big, so its pixels aren't whole screen pixels), each part hideable (`FieldHudPart`). A picture too narrow for CORNERS' party row beside its balls + buttons
(`HudFit`, measured in the same layout pass; a docked side panel's 960 px game) gets `CompactLayout` whatever LAYOUT says: no
party or minimap, the balls over the buttons + a MAP button right of WILD, all bottom left and left-aligned (the user's call), and
SETTINGS > HUD > LAYOUT is greyed out saying the screen is too small (`FieldHudFit.tight`, Compose state). DOCK whose bar is wider than
the picture falls back to CORNERS. The
game is **never paused** under its panels (the user's call). Shown only while `EmulatorEngine.onField` (GBA, on the field screen positively - `FfMenuWatch.onField`, the learned field callback2, so a new game's naming screen doesn't pass for field; a Game Boy game: pk_wide_gb.c's scene says FIELD - with EXPAND off the engine keeps it configured with nothing drawn, `gbSceneGame` / `pk_wide_probe`, Yellow and Crystal - no battle /
region map / held frame, and at EXPAND `pkWideScene` FIELD; FADE holds; on after 20 field frames, off at once) and the snapshot has a
game out of battle; off on a phone held upright (to do later). Without EXPAND every layout but RAILS keeps to the game's picture (`EmulatorView.onGameRect` -> `FieldHud(frame)`; RAILS take the room beside it), and a layout of the player's goes where they drag it: `HudPlace` 0..1 = on the picture (what layouts had before 1.7.3, so nothing to migrate), -1..0 and 1..2 = a share of the bar, -1 / 2 the screen's edge (`HudSpan`; kept as a share of the bar, not the screen, so a part at the edge stays there in a Game Boy game, a GBA one and at EXPAND). `CustomHudLayout`: in a side bar narrower than the block it stands upright (RAILS' pieces), decided when let go (`HudEditor.dragging`: swapping it under the finger would drop the drag); a place in a bar over a touch button or the DS touch screen (`avoid`, `dsTouch`) falls back to the picture's edge, since the HUD is above both and would take their taps. With the STATUS BAR over the game the HUD's box is only the picture (`GameViewportView.overlayBounds`), so there are no bars to go to. A picture too narrow for CORNERS (a Game Boy game's with PC and COMPANION on is) doesn't make a layout of the player's compact by itself: only where its party covers another part (`FieldHudFit.ownTight`), and EDIT LAYOUT is always open - it was greyed out in the very games people asked this for. ui-preview's `hud-drag-bars*` drag for real and check the places. The ComposeView sits over the game view (`GameStageLayout.overGame`)
above the touch pad (untouched areas fall through) and keeps clear of the pad's rows (`TouchControlsView.clearTop` / `clearBottom`);
An open, unlocked side panel closes on a tap on the game or the HUD and lets the tap through (a HUD item opens right after; `SidePanel.catchOutside`, not with the touch pad up). One screen: while it shows and the side panel is closed, the panel's open tab is a COMPANION button beside BAG / WILD (`SidePanel.closed` / `tabInHud`; the edge tab steps aside), and the side panel's views go above the HUD (`SidePanel(under = fieldHud)`). BACK (or a tap on the dim around a panel) closes its panels first (`hudBack`); the balls open the BAG on POKé BALLS. On GLASS the summary is `MonDetailScreen` under `LocalOptionLook` = `HudGlassLook`: **`OptionLook`** (GbaMenu.kt) is a scoped palette over `OptionColors` (`Live` forwards to it) that the summary screens and `OptionListWindow` read through `optionLook` - capture it before a draw lambda. Title windows' back arrow and the Library's favorite stars are pixel art (`PixelIcons.arrowBack`, `star` / `starOutline`), no Material icons. `FieldHudScreenshotTest` (+ `FieldHudCloseUpScreenshotTest`, 1:1 crops) renders it over a
real EXPAND frame when `app/build/field-hud/{fr,em}.png` exist (mgba_dump `wideon 22` + `wideshot` on the player's own ROM and save,
never committed), else a drawn stand-in.

**QUICK MENU** (`companion/ui/QuickMenu.kt`, `QuickAction` / `QuickMenuStyle` in `companion/QuickMenuSettings.kt`; the QUICK MENU hotkey, L3 by
default - the user's pick, which took L3 from SLOT PREV, migrated only where unchanged; SETTINGS > QUICK MENU on both screens: STYLE and the
actions, `Prefs.quickMenuActions` stored as the ones switched off so a new action shows by itself, NEW tag): PC / FLY / REPEL / BIKE / ROD /
WILD / SAVE STATE / LOAD STATE / FF / TURBO A (`GbaInput.turboLatch`: holding A mashes it till tapped again; NEW tag `QUICK_TURBO`) / COMPANION as tiles over the game in the HUD's view (`QuickMenuState`), the HUD and BATTLE BUTTONS faded
to 0.25 meanwhile and its open panel closed (`FieldHud(closePanels)`, bumped on open): a press opens it for the D-pad / stick + A (B / the button closes); no hold-and-release (tried, dropped - the user's
call: a slip on letting go ran actions nobody meant).
Every tile is the largest one's size (`UniformTiles`, a SubcomposeLayout: measured loose, then all at the max). STYLE RING (default; a tap flips
it - an AUTO that followed a left stick was tried and dropped, the user's call) or GRID (rows evened out, 9 = 5 + 4); RING = the tiles round a circle, first at the top, clockwise, each the same gap from the last (`ringPlaces`: rectangles at equal angles meet corner to corner closer than side to side, so it walks the gap tile by tile and bisects the radius until the loop closes; an oval when too tall), the highlighted one's name (+ why it's dimmed) in the middle; LABELS (`Prefs.quickMenuLabels`, ON) = names under the icons, OFF = icons alone (a bigger icon, more padding) (the user wanted both; round tiles were tried and turned down);
the left stick aims (`QuickMenuState.aim`, angle -> tile; each new tile a CLOCK_TICK haptic, `onAimMove` - the user asked for
it, the one haptic outside the library's long press), the hat still steps. Its keys come from `PokeDaisyActivity.quickMenuTakes` /
`quickMotion` (withheld from the game like the companion window's, `menuHeld`). Offered only where the game can (`QuickActions.offered`),
dimmed with a reason when not now (`quickBlocked`). FLY becomes its destination list in the menu (not a Compose-focus page, so it works with
a controller on both devices); REPEL too when the bag holds more than one kind (`REPEL_KINDS`: id + steps, 100 / 200 / 250), one kind is
used at once, and it's dimmed while one works (the steps left, below). BIKE / ROD use the game's SELECT register (`KeyItems`): the item
into `SaveBlock1.registeredItem` (= `moneyOff` + 6 in every retail layout: 0x296 / 0x496), SELECT pressed 2 frames through
`GbaInput.setPress` (not setScript: BattleInputController rewrites that every frame), the player's own registration put back 20 frames
later - no per-game function table; FIRERED / EMERALD kinds with a retail money offset only (`keyItemsWork`). SoulGold (GitHub #242) has no single register: SELECT opens a wheel of four registered key items
(SaveBlock1 +0x3484: up, right, down, left), so BIKE / ROD write the item into its DOWN slot, press SELECT, then DOWN 8 frames
later, and put the slot back (`KeyItems.selectWheel`); its REPEL uses its own ids 114..116 and its Lure bit (`FieldItemFns.repelItems`
/ `repelLureBit`, `scripts/find_field_items_soulgold.py`). Using a bike while riding
gets off in every Gen 3 game (GetOnOffBike), so BIKE reads GET OFF while `EmulatorEngine.riding` (pkFieldState's AVATAR + BIKE). A stick still tilted when it closes stays away from the game until centred
(`quickStickHold`: on the ring the stick aims, so A came while tilted and the bike rode off - and FireRed drops SELECT at full bike
speed, GetPlayerSpeed() == FASTEST); `pressSelect` presses again only where taking it shows for sure (riding flips, or the field
controls stay locked - getting on / off locks and frees them within a frame, and a blind retry toggled the bike 20 times). WILD
flips WILD ENCOUNTERS to OFF and back to the value before (`Prefs.wildEncountersBeforeOff`), offered where that row works. The game's
config reaches it through `activeNativeConfig` (the Poller's setter). The manual can't name the Repel (docs.test.js bans it): the tile
keeps the game's word, the manual says "the keep-away spray".

**HUD REPEL STEPS** (`FieldHudPart.REPEL`, NEW tag): VAR_REPEL_STEP_COUNT read from the snapshot's `SaveProgress` (`ItemUse.repelVar` =
the field items' `repelVar`: FireRed 0x4020, Emerald / R/S 0x4021, so only games whose bag can USE a Repel) in its own window by the balls
(`RepelSteps`: over them, under them in CORNERS 2, narrow in RAILS, unframed in DOCK's bar; the user picked it from four mock-ups): the
icon, the count (1.25x, gold for the last 20) + "steps", and a bar draining green / yellow / red against the steps the kind started
from (`repelFull`: the smallest of 100 / 200 / 250 covering the first count seen). The game doesn't keep which kind is working, so
it's the plain Repel's icon.

**QUICK MENU: ring limit, no room, HUD** (2026-12-24, the user's calls): the ring takes `RING_MAX` (12) of the actions on offer; past that `ringActions` leaves out `RING_LEAVES_OUT` first (what a hotkey or the game's own menu does as well), in its order.
The grid takes them all, and its UP / DOWN go to the row above / below (they stepped like LEFT / RIGHT). The menu measures its room when it opens
(`QuickMenuRoom`, kept in `Prefs.quickMenuRoom`, one with labels and one without), and STYLE is greyed on GRID with the reason where the ring wouldn't fit: the settings
page can't measure the game's screen itself, so before the menu's first opening it still offers RING. HUD (`QuickAction.HUD`) flips `fieldHud`; PC games don't offer it.

**FADE WHILE WALKING** (2026-12-24, the user's call, off by default): `HudFade` (ui/HudFade.kt) fades the HUD to 35% once the player has walked 1.5 s, and only a tap on the screen or the
HUD brings it back (standing still doesn't), whole for 4 s at least. Steps are the snapshot's place changing (about once a second); a 3DS game's come from a held direction on the
field (`N3dsSession.headed`), as not every one's place is read. Taps come from the hosts (`dispatchTouchEvent`, iOS `hudFadeTaps`), which must leave out the touch controls'
buttons: the D-pad would wake it at each step. WINGS in its bars never fades, nor does the HUD with a panel open. The C hosts' HUD hasn't got it.

**SAVE GAME** (`QuickAction.SAVE_GAME`, 2026-12-25; GameSave.kt + `GameSaveAction`, and `linux/game_save.c` for the C hosts: keep the two in step): the game's own save.
GBA: the `SaveGame` special through Pc.kt's script. It's 33 past the PC's special in gSpecials in the originals and most hacks, 20 to 40 in the rest, so it's found by its
code's shape and must be there exactly once. The app presses A (5 frames of 8: single-frame presses were missed on Emerald) **only while the script holds the field**: one press
past the unlock talks to whoever stands in front, which saved a second time in Ruby. The lock is read as RAM, never by calling the game, as the flash write is under way then.
**Ruby / Sapphire's "different game file" question starts on YES**, so whose save it is gets checked before anything starts (`gen3SaveIsOf`, `same_trainer`); no save at all is
refused too. Traps in that check: hacks have their own signatures (Unbound, GS Chronicles, SoulGold 1.2.1), 14 to 28 sections, a top bit in the section number (Platinum
Emerald), two copies of one count (Journey) and a packed SaveBlock2 (Monomyth); and a cart can hold another player's leftovers past the two slots that pass for a whole save (a
Ruby one did), so the two slots of 14 are read first. The Safari Zone is its flag (from pokedexFlag), as a hack's maps aren't the originals'.
Game Boy: SaveGameData called from the overworld loop, silent, so the app says it saved. Gen 1's is searched in bank 0x1C, wPlayerID is wCurMap - 5, its copy in the save A605
plus what the hack added before it (Yellow Legacy). Gen 2's addresses are per game; Crystal Legacy has two saves in the bank, and only the second marks the game as saved.
Each hack was tried headless on a copy of a save, then rebooted. The C hosts have it only where their config knows the PC. The save file is backed up once per game session, not
each time, or saving often would push the older backups out. A state save, load or rewind cancels it (`cancelFieldActions`) and lets go of A.