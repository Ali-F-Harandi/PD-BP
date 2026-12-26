# Battle pane, automated input, one-press picks, BATTLE BUTTONS, HIDE BATTLE MENU, BATTLE STYLE

**No empty BATTLE tab**: the tab (and the jump to it) needs `SnapshotView.showsBattle` - in a
battle *and* something read (a battler, the foe's party or the battle input state). A game whose
battle memory isn't mapped stays on its tabs instead of showing a blank INFO page. Seaglass's battle
block is Lazarus's layout (its gBattleStruct pointer 8 bytes earlier); its map is its own redrawn
Hoenn tiles (`SGL_REGION_GFX`) on Emerald's tilemap - Emerald's tiles aren't in its ROM, so without
a retail Emerald scanned it had no picture.

**Battle POKéMON pane + automated input** (`BattleControlsScreen.PartyPicker`, `BattleInputController`):
on FireRed rev 1 / Emerald (`switchAddrsFor`in`PokeDaisyActivity`; gPartyMenu
FR `0x0203B0A0`/ EM`0x0203CEC8`, slotId at +9) and the hacks listed there (Unbound since
2026-10-13: FireRed's addresses under CFRU's two-column grid, `grid = true` like Amethyst - DOWN from slot 0 lands on 2;
SoulGold's config entry, checked headless the same day - both with the lead copied into slots 2-3, A + SHIFT
on slot 2 put 2 into gBattlerPartyIndexes[0]; SoulGold's shape is its OPTIONS > PARTY MENU, read at every step: CUSTOM a list
of six with no CANCEL row, HGSS / BW a two-column grid - `partyMenuStyleOff`, SaveBlock1 +0x348C, `SwitchAddrs.gridOption`;
steered as a list on HGSS it bounced between two slots, GitHub #316), POKéMON opens the PARTY tab's own slots
(`PartyGrid`, shared with `PartyScreen`; taps leave the sound to the game, as above) - the game's cursor and a BEST tag on
`recommendedSwitch`= SUGGESTIONS' top pick with BATTLE HINTS on, else the cursor on the battler (tagged OUT), and a
"Choose a POKéMON." window with CANCEL below, full height (no ball strips or INFO / SUGGESTIONS over it); it also replaces the game's party screen whenever that's open (after a faint). A tap runs`switchTo(personality)`:
POKéMON on the action menu, then a closed loop on the game's memory - `OpenPartyMenuInBattle` really reorders
gPlayerParty to battle order while the menu is open, so the mon is found there by personality and DOWN is pressed
until slotId matches (Emerald drops presses for ~35 frames after the menu opens, so it re-reads after each), A,
A on SHIFT. While a switch runs the top screen keeps its last frame (`BattleInputController.holdFrame`->`EmulatorView.holdFrame`skips the texture upload), so the game's fade to black and its party menu never show;
let go 12 frames after the switch ends (WaitForMonSelection only returns once the battle has faded back in).
Verified headless on both games (scripted wild battle via CreateScriptedWildMon +
StartScriptedWildBattle). **The Game Boy games' switch** (Yellow in all five languages, Crystal, Crystal Clear, Prism;
2026-10-14) is the same pane over `SwitchAddrs(gb = …)` (`companion/data/GbPartySwitch.kt`, from
`TelemetrySampler.gbPartySwitch`): no gPartyMenu and no personality, so a party read's `personality` there is
`gbMonKey` (species, OT ID, DVs) and the switch looks the slot up by it each step; the party isn't reordered in battle.
The menus (pret/pokeyellow, pret/pokecrystal): Yellow's party list is HandleMenuInput (wTopMenuItemY 1 / X 0,
wCurrentMenuItem = slot, wraps, no CANCEL), Crystal's a _2DMenu from (1, 0) with a CANCEL row (`GB_PARTY_CANCEL`); A on a
slot opens SWITCH / STATS / CANCEL (top-left (12, 12) in both, SWITCH first every time), except after a faint
(`partyMenuType` 2 / `partyMenuAction` 2: A sends the slot out). A menu counts only while its ▶ is filled (a pick turns
it hollow at once), so the readers report PARTY_OPEN for the list and the SWITCH menu (an item's "use on which?" party
menu is left out by its type) and `driveGbSwitchLocked` re-presses whatever the menu dropped: Yellow drops presses for
Delay3 after drawing a cursor, Crystal's SWITCH menu for up to ~30 frames, and **Prism's party menu reads keys every other frame**,
so every switch press is held 2 frames and released 2 (`pressGbLocked`: one-frame A's re-pressed 12 frames apart all hit
the same parity and never took). Its battle menus read every frame (one-frame RIGHT / DOWN / A / B took at all 8 frame
offsets, headless), so FIGHT, moves and RUN keep one-frame presses. A mon that's gone, fainted or out is refused before any press; after SWITCH the list
coming back means the game said no (Crystal's "can't be recalled") and the switch stops. The frame is held 20 frames past
the pick (white, then the battle: ~8 frames Yellow, ~14 Crystal). Checked by driving the real controller and readers
against mgba_dump's running game frame by frame (`GbLiveGame` over its stdin, mgba_dump's `gbwram`; `BrownLiveControlsTest`, opt-in POKEDAISY_GB_LIVE=1): every case in
docs/ROM_FEATURES.md's note 5; fixtures `yellow_battle_party` / `_switch_menu` / `_faint`, `crystal_battle_party` /
`_switch_menu` / `_faint` (`GbPartySwitchTest`), the simulated menus in `BattleInputControllerGbTest`. RUN presses A to close "Got away safely!" (every 30 frames until the battle ends or the
action menu returns), each only on a battle state read that same frame (`BattleInputController.stateNow`): A says YES to
Unbound's (CFRU's) "Are you sure you want to run away?" (a shiny foe, or flag 0x16C6) - B said NO, and RUN did nothing - but
an A that met the action menu back between two polls would run again. With no fresh read it's B, as before. Against a
shiny foe (`runAsksFirst`, from the battlers' shiny read) RUN presses nothing after the pick: the user wants Unbound's question
answered by the player on the game's own YES / NO (flag 0x16C6's case isn't readable: its flags sit past the ones read). All synthetic presses go through`GbaInput.setScript(bits, exclusive)`: the player's own
keys are ignored while a sequence runs (they used to share `touchBits`, which also wiped the touch pad's presses) -
only while presses play or a closed loop steers (`exclusiveLocked`), never during the passive target-confirm /
pending-move watches: those once held the lock through the whole turn, so a level-up or "learn a move?" message
waiting on A left the player stuck. Watches expire after 300 frames; a 1200-frame watchdog cancels any lockout.
`BattleInputControllerTest`simulates the party menu.

**A personality is not one Pokémon**: a Ninjask and the Shedinja left behind as it evolved share it, and so do clones (Emerald,
2026-12-22: SWITCH sent in the other, both read OUT / BEST). `switchTo` takes the party place too and keeps that slot's 80-byte box
record at the tap, to find it again in the menu's battle order; `isOut` / `canSendIn` take the party and go by species, level and HP
among twins; `statsFor` the same. The C cores: `slot_of` and the DS driver's `switchTo`. NUZLOCKE keeps an entry each, by personality and
species (`entryOf`, C `mon_for`): the twin gets its own when both stand in one party, so an evolution alone stays one entry. In save files
(the editor's lowest level, cloud trades' `holds`) it's `SaveMon.sameAs`: personality, trainer and whether it's a Shedinja, never the species
itself, which an evolution (a trade's too) changes. Cloud trades went by personality alone until 2026-12-22, and TAKE IT BACK lost a
Shedinja whose Ninjask was still in the save.

**Faster picks (GitHub #33)**: FIGHT / BAG / RUN / a move used to walk blind - LEFT, UP, then RIGHT / DOWN, A, 20 frames
after each direction (Unbound's move screen drops presses during its cursor fade): 46-90 frames a tap. Where the menus'
cursors are known (`NativeConfig.actionCursor` / `moveCursor`: gActionSelectionCursor / gMoveSelectionCursor, a cell per
battler; FireRed rev 1, retail / European Emerald; zeroed on JA Emerald; retail English FireRed rev 0 / LeafGreen get them from
`*_retail` configs, picked on a retail hash only) a pick is a closed loop
(`drivePickLocked`): read the cursor, press only toward the cell (a dropped press is pressed again), A once there - the move
already highlighted is one press. Since 2026-10-13 a pick **writes** the cell into the cursor (`BattleInputController.writer`, MgbaCore.pkWriteBytes,
read back) and presses A once: the game reads the cursor on A and draws it from there the next time the menu opens (headless on
FireRed: BAG -> FIGHT, move 0 -> THUNDERBOLT, PP spent, no stray arrows next turn) - one game select sound instead of one per
step (the user heard three clicks a move). A write that doesn't take walks as before. Headless on both retail games: presses land back to back and A on the next frame. The
Poller hands them out only for a retail hash / other-language retail / a hash-matched hack (`knownCursorAddrs`,
`ramVerified`) - never a BEST EFFORT match or an unrecognised same-size hack on a retail config, where a wrong byte holding
the wanted cell would confirm the wrong choice; a cursor out of 0..3 or that won't move falls back to the blind walk. **Hacks
get the one-press picks only with their cursor addresses on the config** (the rest walk blind, 46-90 frames a tap - the
"taps take a while on hacks" report): Unbound keeps FireRed's (`NATIVE_UNBOUND`, CFRU's EWRAM), SoulGold's are 0x02001E50 /
0x02001E54 in every build, Kaizo inherits retail Emerald's - each checked headless (RIGHT / DOWN walk the byte 0 -> 1 -> 3, a
written 2 + A opens the party menu, a written move cell + A spends that move's PP: `unbound_battle`'s README has the recipe).
Batch 2 (2026-10-13, same checks, fixtures `radical_red_battle` / `gaia_battle` added): Radical Red and Gaia keep FireRed's,
Glazed retail Emerald's, Lazarus's sit +0x10 / +0x14 past its gBattleStruct pointer (0x0200083C / 0x02000840). The other CFRU
hacks very likely share FireRed's and the expansion hacks need a dump diff each; add them the same way. Party menus seen so
far: CFRU's two-column grid on Unbound / Radical Red / Amethyst / Odyssey / Sword and Shield, FireRed's own list on Gaia
(DOWN 0 -> 1), a list on Glazed / Seaglass / TMT2 / Heart and Soul, a grid on Lazarus, SoulGold's by its option. Batch 3 (same day):
Odyssey, Amethyst, Sword and Shield keep FireRed's cursors; Seaglass's are Lazarus's layout 8 bytes earlier (0x02000834 /
0x02000838); TMT2's 0x02000414 / 0x02000418 (dump diff). **Heart and Soul** had no battle input at all: its controller
funcs (0x03002F54) and the action / move / bag / party handlers came from diffing dumps of one Route 29 battle (no
scripted battle there yet: its gScriptCmdTable at 0x08500DE0 is referenced only from a pointer table at 0x08500C94, not
from any Thumb pool, so ScriptContext_SetupScript wasn't found - pace the grass, RTC-seeded, it took one try each time);
cursors 0x020003A4 / 0x020003A8, gPartyMenu 0x020341FC (slotId +9, a list); no target handler and no
gBattlerPartyIndexes (five candidate words after a switch, none confirmed). Batch 4 (same day, the same checks, every
build with a `*_battle` fixture pinned in `BattleCursorTest`): Orange Islands / Ultra Violet keep FireRed's; Recharged
Yellow (all four), Super Mariomon (all five), Quetzal (EN / ES), Imperium and R.O.W.E. have theirs +0x10 / +0x14 past their
gBattleStruct pointer (the expansion / gcc order held everywhere but TMT2 and the CFRU-moved Celia); **Celia** had no
battle input either: handlers / cursors / gPartyMenu / gBattlerPartyIndexes from dump diffs of a scripted battle (its
ScriptContext_SetupScript, 0x0807676D, found by matching rev 0's code with pool loads and calls masked - the same trick
should find Heart and Soul's once its code shape is known). Party menus: lists on Orange Islands / Ultra Violet / Recharged
Yellow / Quetzal / Celia, grids on Mariomon / Imperium / R.O.W.E. (as their entries said). Only Emerald Rogue is left out
(touch battle input off by design) and the QoL builds (no fixed addresses). SETTINGS > ONE-TAP MOVES
(`Prefs.oneTapMoves`, off; COMPANION group, under BATTLE HINTS) puts the moves on the action menu where FIGHT is
(`MoveCard(compact)`: name sized to fit beside PP) - a tap is FIGHT + the move in one sequence; ui-preview `*-battle-onetap`.

**Switches run flat out**: the party menu fades in for ~50 frames (presses dropped, headless on both games), then the
cursor moves every 3 frames, SHIFT takes A 6 frames (FireRed) / 2 (Emerald) after the mon's. So no fixed settle any more -
NAVIGATE presses at once and re-presses what the fade drops (bounded by MENU_TIMEOUT_FRAMES), goes the shorter way round the
list (UP wraps 0 -> CANCEL 7 -> 5), 3 frames between reads, 8 before SHIFT - and while the frame is held (`holdFrame`) the
engine runs uncapped and muted (`effectiveSpeed`, `wantPaused`), sampling the battle state every frame so it stops as the
battle fades back in rather than 66 ms (dozens of turbo frames) later.

**BATTLE BUTTONS** (`companion/ui/BattleButtons.kt`, SETTINGS on either screen - one screen only; `Prefs.battleButtons` ON, NEW
tag): one screen held sideways, a single battle whose input state has been read (`battleRead`: NONE all battle = no touch input),
FIGHT / POKéMON / RUN at the top of the room right of the GBA's own picture - `EmulatorView.onCoreRect` (EXPAND's middle 3:2 at
the view's height, which `onGameRect` leaves null) - in the HUD's ComposeView. They're the companion's battle buttons
(`PlatinumButton`, a thicker `outline`; FIGHT carries the battler's party icon at 3x), the user's call over the HUD's looks. Hidden
with no room (< 40 GBA px: STRETCH, a docked side panel); 64-76 px wide - at least 64 even past a 16:9 screen's ~22 px margin, into
the picture's top-right corner (only background there in a battle). FIGHT / POKéMON open lists down the right side over the dimmed game,
no window behind them (`BattleLists.kt`, the user's call after a modern game's move list): `BattleMoveList` = a row per move in the move
cards' look (pale card, type-coloured frame) sized in the HUD's GBA pixels - name + PP, type + PWR, the SUPER 2x verdict - and
`BattlePartyList` = FireRed's party list rows drawn from `partyPaletteFor` (ball + icon, name, Lv / status + BEST / OUT, HP bar +
numbers; the cursor = the selected colours), each over a blue CANCEL. `BattleList` draws a list at the largest whole GBA pixel that fits the height under the buttons'
top and 55% of the width (its own `Density`, like the HUD's SIZE; the user asked for more of the screen), and the lists' rows and
FIGHT / POKéMON / RUN run `EDGE` (13) GBA pixels past the screen's right edge - no right border, corners or bevel band: tabs out of
the side (the user's call). Party rows: a Poké Ball the row's height poking out of the slot's left edge, the icon at the same
sprite pixel over it with the game's two poses (ICON_FRAME_TICKS by HP) and the cursor's bob. The buttons slide off right
(`slide`, 260 ms) while a list is open, the game's party / bag is up (PARTY_OPEN / BAG_OPEN) or there's no battle, and the lists
slide in from the right over a fading dim (`movesIn` / `partyIn`; snapped in Paparazzi). The buttons are out while one is open (`BattleButtonsWindow`,
`BattleList`; the side panel's edge tab steps aside meanwhile);
RUN = `selectAction(3)`, wild battles only. `FittedGbaText` narrows a label's letters (3 tall, 3 / 2 / 1.5 / 1 wide) before it
shrinks - measure both ways, layoutlib's measurer ignores scaleX. `BattleButtonsScreenshotTest` (+ 1:1 close-ups, a 20:9 phone).

**HIDE BATTLE MENU** (SCREEN group on both screens, two screens only, `Prefs.hideBattleMenu` ON, NEW tag; players' request,
2026-11-14): the GBA battle's FIGHT / BAG and move menus left off the game's screen while the companion's battle buttons pick.
`pk_wide.c`'s `menuHideBegin` / `menuHideEnd` swap BG0's tilemap cells at line 0 and put them back after line 159 (the follower's
way: the game, VRAM and states never see it): the prompt layout (BG0VOFS 160) / move layout (320) redrawn as the message box's
frame round the prompt, a two-screens sign at its right like HeartGold's (the user's pick over a bobbing arrow): two flat 18 x 11
screens with corners rounded over two pixels (three made them pills, the user's call), softened toward the box as if seen through:
the outline the palette's colour nearest half the ink, half the paper, the step's notches smoothed inside and out (the user's call:
lighter in-between pixels) by palette entries no tile on screen uses this frame (`menuFreeEntries`), set to the mixes in the renderer
only and put back after line 159 (`menuPalIdx`; palette RAM never changes), the companion's
screen lit in the frame's hue nearest the paper (FireRed's darker gold, Emerald's dusty red), the same margin from the box's right, top and bottom edges (measured in the frame's tiles; Emerald's border spans two cells,
so the cells under it are copied into the borrowed message-window tiles first). Debug builds log why a hidden menu had no sign
(`pkBattleMenuSignWhy`; mgba_dump `battlemenuinfo`). Found by
shape, no per-game address; gBattleTypeFlags keeps doubles' and the Safari Zone's menus. Gate: `battleMenuHideSupported` (BPR /
BPG / BPE running as FireRed / Emerald with battle input and known action / move cursors), the companion showing on the other screen.
The sign lights the bottom screen (SWAP SCREENS is for putting the game on top). Ruby / Sapphire left out: their cursor is drawn apart. mgba_dump
`battlemenu`; every covered game swept headless 2026-11-15 (ROM_FEATURES' note: Recharged Emerald's band box has no right edge,
Ghost Grey's text no shadow colour). The player's buttons follow the companion (the user's call, after a Thor try: the D-pad moved the unseen 2 x 2): on the
hidden action menu (`pkBattleMenuHidden` 160) the D-pad is taken (`battleSteerTakes` / `steerMotion`) and moves gActionSelectionCursor
round the companion's layout, FIGHT over BAG / RUN / POKéMON (`HiddenMenuSteer`, written on the next frame, the companion's click);
A / B stay the game's. `BattleInput.menuOnCompanion`: the buttons light the game's cursor from the start (both BATTLE STYLEs) and
FIGHT / POKéMON press the game's own, so the game is always on the menu shown; the moves' 2 x 2 is the game's own D-pad.

**BATTLE STYLE** (companion SETTINGS > COMPANION, `Prefs.battleStyle`, GEN 4 default / GEN 5, NEW tag; asked once on the Library,
`BattleStyleIntro`): GEN 5 (`BattleControlsGen5.kt`) is Black / White's battle touch screen redrawn - colours sampled and shapes measured
off headless frames of the player's Black (nds_dump, the Battle Subway's first battle: command menu, moves, party), never their art (its
ball sprites are ours). Lengths are the game's pixels over the tab (`G5`: 256 x 176, placed by width / height, sized by the smaller scale,
every edge stepped in whole screen pixels of one game pixel, `rowsPath`); the lens / field, discs (`DISC`) and plates (`PLATE`) are profile
tables from the frames. Edge to edge: CompanionScreen eases its margin away and docks the tab bar on `Gen5Dock` while the controls are up.
D-pad focus is the game's key cursor (magenta corner brackets). Look at it with `gradle render -Ponly=battle-gen5` beside the game's frames.
One screen's BATTLE BUTTONS follow it too (2026-11-16, players who picked GEN 4 on one screen saw no change): `BattleButtons(style)` ->
`Gen5ActionButton` / `Gen5MoveRow` / `Gen5PartyRow` / `Gen5ListCancel` (end of BattleControlsGen5.kt: the same faces, rims and labels, a
game pixel = the HUD's GBA pixel, laid out as the GEN 4 buttons and lists). `BattleButtonsScreenshotTest`'s `gen5*` renders them.

**iOS DS battle strip and the buttons** (`IosGameScreen.DsBattleCaptureSync`): the strip takes the D-pad only while
`syncDsBattleCapture` says so, and some of what it checks (`uiPaused`, `keyCapture`, `dsStageOn`) isn't Compose state. It is
asked again every 250 ms while the strip is up without the buttons; before, a strip that came up during a pause kept its
cursor still until a modal opened and closed (HeartGold, ONE SCREEN, 1.7.2 betas).
