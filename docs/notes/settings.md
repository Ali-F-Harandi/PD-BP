# SETTINGS pages, groups, search, key capture, per-game settings, SETTINGS FILE

**Per-game settings** (companion SETTINGS > GAME > SETTINGS FOR: ALL GAMES / THIS GAME, NEW tag `GAME_SETTINGS`; 2026-11-23,
`docs/plans/per-game-settings.md`): a game's own value of a setting is `game.<crc>.<key>` beside the normal key; `GameSettingsStore`
(`companion/GameSettings.kt`) reads it first and writes there under THIS GAME (or once one exists). Only the game's activity sees them
(`PokeDaisyActivity : GameSettingsScope`, so every `Prefs(this)` there is scoped); the library and top-screen Settings never show or change
them (the user's call). A setting a game may keep its own value of goes in `PerGameSettings.KEYS` (its `SharedSetting` id and every pref
key it writes; its row needs that id); game volume stays global. Reset / a scope flip re-applies through `reapplyGameSettings`.

**SETTINGS FILE** (Settings > APP, setup's first step; `SettingsBackup.kt` / `SettingsFile.kt`): every pref and the controls / hotkeys /
cheat files in one JSON; sign-ins and keys never (`SECRET_KEYS`). **SAVE STATES folder** (FOLDERS > SAVE STATES, `Prefs.statesDirOverride`):
every states path goes through `SaveStates.root` / `SaveStates.of`, never `File(filesDir, "states")`.

**Settings search / subtitles / setup buttons**: top-screen Settings HOME has a search box (`filterRows`, SettingRows.kt):
a row matches on its label (English and translated), value, `subtitle` and its words in `SETTING_KEYWORDS` (by English
label, shared by both screens: "rebind", "keybinds", "turbo"... - give a new row its words). The companion's SETTINGS has
no search (the Presentation can't host a keyboard). `SettingRow.subtitle` / `OptionLine(subtitle)` draw a grey line
under the label (GAME BUTTONS: key bindings; each TWEAKS switch its own `Tweak.description`, on a wider label column). **Rebinding is always by pressing the keys,
never a list of key names** (the user's rule: a list confused players): `KeyCapture` (shared/src/commonMain/kotlin/com/pokedaisy/app/companion/KeyCapture.kt) + `KeyBindRow` /
`KeyCaptureBar` / `KeyCapturePopup` (companion/ui/KeyCaptureUi.kt), one per activity - top-screen Settings, first-time setup's
GAME BUTTONS step (`SetupState.capture`: rows rebind in place, never another screen) and the game, which runs the companion's
(`CompanionSettings.keyCapture`: the Presentation gets no keys, so `PokeDaisyActivity` takes every key / trigger first and shows
`KeyCapturePopup` over the game screen, `GameStageLayout.overGame`, letting go of the game's keys / FF holds / chord state). While
one waits every key is its (system keys aside): a hotkey takes a chord, a GBA button one key and never the D-pad; BACK cancels; a
key held when it began, or still held when it ends, keeps its release there. HOTKEYS and TURBO A / B can be unbound (CLEAR
while a row waits), and a chord another hotkey already has
exactly (same keys, any order - sharing only some keys is fine) asks KEY IN USE / MOVE first (`Hotkeys.clashes`, `takeFrom`);
clashes already in a file are left alone. `KeyCaptureTest`; ui-preview `*-capture` shots.

**SETTINGS layout**: the options come in titled groups in ONE scrolling column at the normal text size (a two-column,
denser try was too small to tap - the user's call), **ordered by how often they're changed** (the user's rule, 2026-10-15:
what you flip while playing first, set-once setup last, LANGUAGE just above HELP at the very end): companion = (GAME: PLAYS
AS) / FF / SPEED / GAMEPLAY (WILD ENCOUNTERS, AUTO-RUN, RUN INDOORS, CHEATS) / SCREEN / COMPANION / CONTROLS / APP (LANGUAGE,
HELP), ending in CLOSE GAME / RESTART GAME (under a `Separator`); the top-screen Settings uses the same `GroupedRows` /
`SettingRow` (`companion/ui/SettingRows.kt`). **Groups since 2026-12-24 (the user's call)**: 3 to 7 rows
each (`MIN_GROUP_ROWS`, `MAX_GROUP_ROWS`; `RegroupSettingsTest` holds the full lists to it): FF / SPEED, SOUND, GAMEPLAY, GAME SCREEN, ON THE GAME,
SCREENS, DS, LOOK, COMPANION, ACHIEVEMENTS, LIBRARY, CONTROLS, CO-OP, APP (MAKEOVER first). The rarer rows of a full group are on a page
(`SETTINGS_PAGES`: EXPAND OPTIONS, ROTATION AND FOLD, DS PERFORMANCE, TEXT OPTIONS, LOOK OPTIONS, MAP AND GUIDE, GAME LIST, APP OPTIONS, as BATTLE and
QUALITY OF LIFE were already), on both screens. A page of one row is that row, and a page that would leave its group under 3 stays open in the list; a
group under 3 joins another (`SETTINGS_SMALL_JOINS`) if it fits. Each screen builds its rows where it always did and `regroupSettings` places
them by `SETTINGS_GROUPS` (labels in order; an unlisted row stays in its old group, SCREEN's going to GAME SCREEN, ONLINE's to ACHIEVEMENTS). iOS
(`shownRows`) keeps its own ungrouped list. The top screen's search goes through the paged rows too (`searchRows`); BACK from a page opened from a page of rows
returns there (`from`). A new row: its label in `SETTINGS_GROUPS` (a full group: on one of its pages)
where its frequency puts it, the same on both screens. Groups can share a tab (`SETTINGS_TABS`: GAMEPLAY's covers GAME RULES and GAME
SCREEN, the user's call), each keeping its title in the list; BATTLE and QUALITY OF LIFE are pages (`SETTINGS_PAGES`, the companion's
`Page.BATTLE` / `Page.QOL`), their rows replaced on HOME by one row that opens them (QUALITY OF LIFE's says how many are on). Set-once rows of a busy group go on a sub-page whose row stays
in that group: FF / SPEED > SPEED OPTIONS (SCENE SPEEDS - companion only - FF MODE, FF MUSIC; `Page.SPEED` / `Screen.SPEED`) and
SCREEN > DISPLAY OPTIONS (STATUS BAR, SHADERS, OVERLAY, an upright phone's COMPANION; `Page.DISPLAY` / `Screen.DISPLAY`). SHADERS
opens from DISPLAY OPTIONS, so BACK returns there (`Page.parent`, SettingsActivity's `goBack`). A row that opens a page of its own (not a pick-list) sets
`SettingRow.opensPage`: a pixel chevron (`PixelIcons.chevronRight`) at its right end. Sub-pages and pick-lists get the title window's back arrow (`onBack`). The tabs not in the tab bar used to sit under the
list as a second row of chips (TOOLS); they're the MORE tab now.

**QUALITY OF LIFE** (companion GAMEPLAY, 2026-11-22, the user's call): WILD ENCOUNTERS, INSTANT TEXT, AUTO-RUN, RUN INDOORS, AUTO REFILL,
REUSABLE TMS, NO HMS NEEDED, EXP SHARE, LEVEL CAP, TRADE EVOS, WILD PIN, SHINY ODDS, SHINY ALERT, BOSS RETRY, LOW HP BEEP and FIELD POISON live on
`Page.QOL`: `homeRows` still builds them, `withQolPage` moves them off HOME (`QOL_ROWS`; the row counts those changed from the game's
own way, `QOL_UNUSED`). A new helper of that kind goes in `QOL_ROWS`. **D-pad after a tap** (`FocusJump`, SettingRows.kt): a focus
asked for in touch mode doesn't take, so a tap parks a target - `target` (a group tab's first row, a pick-list's choice: the press
lands there) or `from` (the last thing tapped, set by `soundClickable` / `menuClickable` / the library's cards: the press moves on
from it) - which SettingsActivity / LibraryActivity / `sendFocusKey` take on the next D-pad press, after `leaveTouchMode`. L / R step
the top-screen Settings' group tabs (`LocalGroupStep`). The launcher's pieces take no Compose focus (`LocalKeyDriven`).

**DESCRIPTIONS / GROUP TABS** (2026-11-15, the first two rows of HOME on both screens, NEW tag `SETTINGS_LOOK`; `SettingsLook` in SettingRows.kt, Compose state, `Prefs.settingsDescriptions` / `settingsTabs` loaded by PokeDaisyApp): `GroupedRows` drops rows' subtitles (a featured group's tagline stays) and its `GroupTabs`. ui-preview resets both before each shot.

**Settings round (2026-11-01, the user's calls)**: the top-screen Settings draws a step smaller (`LocalTextStep` -1 for the whole
activity); rows whose label says it all carry no subtitle; a row can be a slider (`SettingRow.slider` -> `SettingSlider` /
`GbaSlider`, LEFT / RIGHT step it) and GAME VOLUME's opens `OptionSliderPopup` on a tap (a bigger bar, - / +, DONE); the tools
are the library's TOOLS tab, not a Settings group (2026-11-03); NUZLOCKE sits under MORE in every game the tracker follows, a TURN ON page
while it's off (never a bar filler then); TRADE EVOLUTIONS' row reads TRADE EVOS (with NEW the long label left the badge a
dot); Monomyth's orange party backdrop gets a blue D-pad ring (`AppColors.focusRing`).
