# Library, setup, folders, archives, patches, covers, ScreenScraper, launcher, frontends

**Updater loop** (same report: the bar filled, nothing installed): with "install unknown apps" off, the settings page
failing to open left only a toast and UPDATE downloading again; now the installer opens anyway (it asks itself), and an
APK already downloaded for the offered release is reused (`AppUpdateFlow.check` keeps it).

**Frontend launch (Cocoon / iiSU / ES-DE)**: `LaunchActivity` (exported, translucent, no intent
filter, `taskAffinity=""`) takes the ROM as intent data or a `rom`/`ROM`/`path`/`file`/`uri` extra,
plays a readable real path in place (`RomUris.originalPath`; needs All files access on 11+), else
copies it into `roms/` once (skipped while the bytes match), then starts `PokeDaisyActivity` with
`EXTRA_FROM_FRONTEND` - exit is then `finishAndRemoveTask()`, back to the frontend. A different ROM
arriving while a game is open is switched in `onNewIntent` via `loadRom()` (the activity is paused,
so the engine already stopped/suspended) + `TelemetryStore.reset()` (the sampler caches the
detected game). `LibraryActivity` forwards a non-VIEW launch carrying a ROM there. Setup table in
docs/DEVELOPMENT.md's "Launch from a frontend" section. Not yet tried from a real frontend.

**First-time setup + linked ROMs folders**: `SetupScreen.kt` (state + UI; `LibraryActivity` owns the
pickers and threads) shows over the library while `Prefs.setupDone` is false and the library is empty,
or after Settings' RUN SETUP (`Prefs.setupRequested`): ROMs folders → saves folder (offers folders that
already hold `.sav`/`.srm`: the ROMs folders, RetroArch's per volume - `SavesLocation.suggestions`) →
SteamGridDB key (the shared `CoverSync` runner, also behind Settings > Cover Art). Every step is
skippable. The library is `RomFolder.libraryRoms`: imported `files/roms/` plus the linked folders'
(`Prefs.romsFolders`, several since 2026-10-27 - players link `gba` / `gbc` / `nds` rather than a whole frontend tree,
slow to scan; the old one-folder `roms_folder` pref is read once; a folder inside a linked one is refused, one holding
linked ones replaces them: `RomFolder.coveredBy` / `withFolder`) supported ROMs, played in place (never copied), rescanned off the UI thread on
every library resume (an unreadable folder keeps its last games), with `CompanionSupport` verdicts cached by path+size+mtime in
`filesDir/rom-folder-scan.tsv`. Any game can be HIDDEN from its library menu (`Prefs.hiddenRoms`, by path;
name, cover and saves kept; Settings > HIDDEN GAMES shows them again); linked ROMs have no DELETE (the
player's own files). The library's + is a pick-list: ADD A ROM FILE / ADD A ROMS FOLDER / MANAGE ROMS FOLDERS (Settings
opened alone on FOLDERS > ROMS FOLDERS, `SCREEN_ROMS_FOLDERS`). Settings > FOLDERS is a hub of four pages: ROMS FOLDERS,
GAME SAVES, ALSO LOOK IN, SAVE STATES. Same-named imported ROMs win (covers/names are keyed by file name). Setup opened by
RUN SETUP has a BACK (bottom-left) that returns to Settings from the first step. Folder picks
need All files access first (`StorageAccess`); setup resumes the pick in `onResume` on return.

**A scan of the linked folders** (`RomFolder.scan`) goes by what there is to read: known files, then those a header settles (DS, 3DS, Wii), then the
rest by size; `onFile` names the file before it's read, and a file's SHA-1 is kept while the app runs (`RomIdentity`), so it's read once, not three times.

**Zipped ROMs** (`RomArchive.kt`, `.zip` via java.util.zip, `.7z` via commons-compress + xz): the linked
folder and `files/roms/` list archives as-is; `RomIdentity` / `SaveStates.crc32` / `CompanionSupport`
stream the ROM out of them (never unpacked for that), and only playing extracts one into
`cacheDir/rom-archives/` (`RomArchive.playable`, last 3 kept; `PokeDaisyActivity.romData` is what the
core and the ROM readers load, `rom` stays the archive). Saves and the default library name follow the ROM
*inside* (`RomArchive.saveNames` / `baseName`: RetroArch names a zipped game's save that way), falling back
to a save already under the archive's own name. Imports (+, frontend copies, VIEW) unpack instead, by
magic bytes (`RomArchive.sniff`). Library Refresh toasts what the scan found (`RomFolder.ScanResult`).
The bottom-screen Presentation hides the system bars (`DualScreenPresentation.goFullScreen`).

**PATCH A ROM** (2026-11-01; the library's + menu and Settings > LIBRARY, NEW tag; a `.bps` picked with ADD A ROM FILE or
opened with the app goes there too): `BpsPatch` (pure BPS decode, source / target / patch CRCs checked), `RomPatcher` (the base
ROM found by size + CRC32 among `RomFolder.allRomFiles` - imported, every linked file of any verdict, hidden ones - CRCs kept in
`filesDir/rom-crcs.tsv`; the result goes to a linked folder named for its kind (`gba` / `gb` / `gbc` / `nds`, or one right
inside a linked folder), else the base's folder if linked, else `roms/`, named after the patch, ` (2)` on a clash, the same
ROM kept), `RomPatchFlow` + `PatchWindow` (Looking / NotFound / Ready / Patching / Done / Failed; hosted by LibraryActivity and
SettingsActivity, PLAY only in the library). An UNSUPPORTED result in `roms/` is hidden (HIDDEN GAMES shows it). UPS / IPS
aren't read. **.xdelta** (2026-11-28, `XdeltaPatch`: VCDIFF read window by window from disk, xdelta3's LZMA sections by `XdeltaLzma`):
no source checksum in the format, so the base is the library ROM every window's Adler-32 comes out right with
(`RomPatcher.findXdeltaBase`; a patch without checksums is refused, the closest ROM named when none fits); through
`RomPatchFlow.startOther`, the door for any patch that isn't BPS. **X / Y Legacy** (a zip of patches, `XyLegacyPatch`) goes the
same way and builds a new `.3ds` under the hack's own title id (docs/3DS_GAMES_PLAN.md, with a 3DS game's TEXTURE PACK). `BpsPatchTest` (a hand-built patch with every action, and the player's `FireRed QoL.bps`); ui-preview
`library-patch-*`.

**Updates outside Android** (2026-12-26): every C build reads the site's short list (`website/src/lib/updates.js`,
`/api/releases/v1/updates.txt`; the 3DS a copy at `http://dl.pokedaisy.com/updates.txt`, plain http because its own TLS can't open
the site, uploaded by `website/scripts/updates-list.mjs` at the end of `publish.sh`). The list only offers. What's installed is
decided by the release's `pokedaisy-update.txt`, signed on the owner's machine (`scripts/sign_update.py`, Ed25519) and checked
against `3ds/core/pd_update_keys.h`: with an empty table no build installs, it shows the release's page. Core `3ds/core/pd_update*.c`,
computers `linux/update.c` (curl, a thread) + `linux/update_files.c` (the swap: every step can be cut by a power loss,
`test_update_files`), 3DS `3ds/ctr/update3ds.c`, iPhone `IosUpdates` (offer only). Traps: a build looks by itself only in a folder
with our `SOURCE.txt`; a port (`port.json`), an AppImage and the UWP app never install; on a Mac the whole `.app` is swapped under the
name it has; Windows can't delete a running program, so the leftovers go at the next start. **Switch and Vita have no check: their
legal pages promise they never go online.** A test's server: `POCKET_UPDATE_URL=http://127.0.0.1:<port>` with a build made with
`-DPD_UPDATE_TEST_KEYS`.

**Library menu: LOAD SAVE / INFO / HIDE**: LOAD SAVE (`GameSaves.load`) renames the current save to
`<rom>.backup-<yyyyMMdd-HHmmss>.<ext>` beside it and writes the picked file under the name the game reads,
then drops `SaveStates.freshBootFile` so the next start boots from the save instead of resuming (a resume
or manual state holds the old progress and would write it back).
A GBA game's picked file first goes through `GbaSaveImport` (Android, iPhone) or `pd_save_import.c` (the computers' and
Switch's IMPORT SAVE), which finds the save inside whatever another emulator put around it. **The two give the same answer and
the same bytes: change both**, then `GBA_IMPORT_OUT=DIR` with `GbaSaveImportRealTest` and `make -C 3ds test-save-import
SAVE_IMPORT_CASES=DIR` compare them. My Boy! publishes no format and we had no file from it, so nothing assumes one: the save is
found by the game's own sector signatures and checksums, up to 4 KB in, and anything after it is dropped. VisualBoyAdvance's
`.sav` is the plain memory; `.sps`, `.xps` and `.gsv` are its GameShark exports. Traps: Ruby and Sapphire's word at 0xAC isn't
always 0 (Battle Tower record), so they are told by the rest of sector 0; only the original games (by the ROM's hash, never by its
name) are held to their own kind, since a hack may have any layout; a hack with a signature of its own (Unbound, GS Chronicles) is
known by it; a 64 KB file is half a save (the wrong flash size) and loads with a warning if it holds a whole slot. INFO is `GameInfo` (quick pass, then a
second with CRC32/SHA1/companion check). **Releases + updater**: `versionName` is semver (`1.0.3`),
tags are `v<versionName>`, GitHub releases with the APK attached; `AppUpdater` picks the highest-versioned
release with an `.apk`, skipping drafts and pre-releases (publish a test build as a pre-release to keep it from users) and `AppUpdateFlow` downloads it into `cache/updates/` and opens the installer via the
`${applicationId}.updates` FileProvider. Release builds check on every library open, debug builds only from
Settings > VERSION. Release signing: untracked `keystore.properties` → `~/.android/pokedaisey-release.jks`
(alias `pokedaisey`: the key predates the rename, kept as is)
on this Mac (same key for every release, or updates won't install).

**Library GAMES / TOOLS / SETTINGS** (`companion/ui/LibraryTools.kt`, 2026-11-02; the players' pick in a Discord poll over a
TOOLS pill by the quick views): `LibraryNav` is a rail down the left of a wide library (its frame open at the screen's bottom) or a
bar along the bottom of an upright one; TOOLS (`LibraryActivity.toolsOpen`, BACK closes it) shows `ToolsPage`'s cards in the
games' place (`libraryTools()`: PATCH A ROM, LINK PLAY, SAVE EDITOR, TRADE SAVES - a new tool goes there and in the manual's "Games, tools and
settings"; never a Settings row: the TOOLS group left Settings on 2026-11-03, the user's call), a green dot on TOOLS while one is NEW; SETTINGS left the header for it. Docked to the
screen's edge (2026-11-03, the user's call: the frame only on the side facing the page; 16 px coloured `ToolIcons` at
NAV_ICON GBA pixels, not 9 px glyphs). TOOLS' header keeps only HELP. SETTINGS is a tab: SettingsActivity with `EXTRA_TAB`
(started with no animation, `settingsTab`) draws the same rail / bar at the library's text step (`LibraryLook`) and the
POKEDAISY header over HOME; its GAMES / TOOLS hand `EXTRA_SECTION` back and finish without a slide. The launcher's legend
floats over an upright bar. ui-preview `library-tools*`, `settings-tab*`, `launcher-portrait`.

**Library order + NEW** (`LibraryOrder.kt`): the header's sort button picks NAME / LAST PLAYED / DATE ADDED
(`Prefs.librarySort`, a `LibrarySort` id). LAST PLAYED reads `Prefs.romLastPlayed` (set by `pushRecentRom`, so frontend
launches count), older plays by their place in the recent list. DATE ADDED and the green NEW tag (24 h) come from
`RomAdded` (`filesDir/rom-added.tsv`): `listRoms()` dates every ROM the library lists for the first time - as `initial`
(dated, never NEW) while first-time setup runs or a newly linked folder's first scan lands (`linkingFolder`), and for
the whole library on the store's first write (an app update mustn't tag everything NEW). DELETE forgets the date.
`RomAddedTest`; ui-preview `library-new*`, `library-sort*`. Favorites (`Prefs.favoriteRoms`, by path; FAVORITE /
UNFAVORITE at the top of a game's menu - short: Material menus cap their width) come first whatever the order
(`sortLibrary`), a gold star (`OptionColors.favorite`) beside the title. A long press opens a game's menu in the list
as in the grid, with the device's long-press haptic (`longPressMenu` - the library's one haptic; the companion stays
click-sound only). The menu goes to two columns (down the first, then the second, DELETE last) when one wouldn't
fit the screen's height and two fit across it (`screenSize`, measured by the library screen). ui-preview
`library-favorites*`, `library-list-menu*`. The library's lists scroll out to the screen's edges (their 16 dp margin is
`contentPadding`; the RECENTLY PLAYED row bleeds past it, `bleedHorizontally`), so cards slide off the screen instead of
being cut at an inner box. D-pad focus (`gbaFocusRing`) is a ring flush inside the element's own outline (pass the frame's real corner radius: the
library cards 2u, OptionButton 3u - a rounder ring let the frame's corners show), layout untouched - a border +
padding shrank the focused item - in a bright orange (`AppColors.focusRing`, the user's call; it was cyan), under a THEME the colour opposite its hue (2026-11-19).
D-pad in the library: focusing a RECENTLY PLAYED tile brings the whole section (its title too) into view, and UP from
the games' top row (those tiles, else the first list row / grid row 0) goes to the header's leftmost button
(`toHeader`, a `focusProperties { up }` on those cards - the lazy list's top row had nowhere to go). ui-preview can't
check D-pad moves (desktop Compose doesn't move focus on arrow keys); the emulator can: `input keyevent KEYCODE_DPAD_UP`.

**Library names** (`GameTitles.kt`): a game shows as its own name ("Pokémon FireRed") - the player's
RENAME first, then the whole-file SHA1 looked up in `GameTitles.BY_SHA1` (retail from the pret
decomps' `*.sha1`, every supported hack), else the file name minus dump tags (`tidy`: "(USA, Europe)",
"(v1.3.1)", "1636 - ").
Hashing runs off the UI thread (library resume, folder scan, import, a frontend launch's status bar),
cached by path + size + mtime in `filesDir/rom-titles.tsv`; `GameTitles.label` only reads that cache.

**Library covers (SteamGridDB)**: `SteamGridDbGames.forRom` matches known hacks by SHA1, then
≤16 MB FireRed/Emerald ROMs by game code (so retail gets art). The
automatic pick is the preferred uploader's icon (`PREFERRED_AUTHOR_STEAM64`, the user's
choice) before the top-voted one; the long-press REPLACE COVER window (`CoverPicker.kt`)
lists every icon and can search other games. steamgriddb.com is unreachable from cloud
sessions — use `FakeCoverSource` in ui-preview to look at the picker.

**RetroAchievements box art** is the first source (`CoverArtSync.fetchOne`, the user's call: RA wherever it
has box art, then SteamGridDB for the games it knows): ROM MD5 -> `r=gameid` -> the Web API's
`API_GetGame.php` `ImageBoxArt` (square, e.g. FireRed's 320x320 `001918.png`), which needs the
player's own **Web API key** (`Prefs.raWebApiKey`, Settings > Cover Art - not the sign-in token; RA's
no-login calls only give the 96 px icon). It's the picker's first tile too. `Prefs.romCoverSource`
records which source an automatic cover came from, for INFO.

**ScreenScraper (game media, first for covers - the user's call)**: **merged but OFF** until the app has its developer
login (`FeatureFlags.screenScraper`: `-Ppokedaisy.screenScraper=true` / local.properties, or the device marker
`files/features/screenscraper`; read into `ScreenScraperClient.enabled` at process and library start). Off, no account
reads as signed in (`Prefs.screenScraperAccount` is null), so nothing is fetched, and the Settings row, setup's GAME MEDIA
step (`SetupState.steps`), the update popup (`screenScraperAsked` stays unset, so it still shows once it's on) and the
launcher's sign-in hint are hidden; its search words sit in `FLAGGED_SETTING_KEYWORDS`. Turning it on for players: flip the
build flag's default (or drop the flag), move that keyword line back into `SETTING_KEYWORDS`, and restore the manual /
README text the commit "ScreenScraper behind a feature flag" took out (`git show` it). `ScreenScraperClient` (API v2, `jeuInfos.php` by
CRC / MD5 / SHA-1 / size / file name, then `jeuRecherche.php` by the library name, then by the base game's title) with
two logins on every call: the app's developer account (`BuildConfig.SCREENSCRAPER_DEV_ID` / `_PASSWORD`, from untracked
`local.properties` `screenscraper.devId` / `devPassword` or the release workflow's secrets - never committed) and the
player's (`Prefs.screenScraperUser` / `Password`; the API has no token, so the password is kept, never logged - a media
URL carries it too). `GameMedia` keeps each ROM's set under `<external files>/media/<rom name>/` (box, box 3D,
screenshot, title, wheel, fanart, cartridge, video + `info.json`; regions by the header's language letter) and
`CoverArtSync.fetchOne` fetches it before anything else: its box art replaces an automatic RA / SteamGridDB cover, never a
manual one. One fetch at a time app-wide (free accounts get one thread); a pass stops asking after a fatal answer
(bad login, quota: `ScreenScraperPass.stopped`). Sign-in is shared (`ScreenScraperLogin` / `ScreenScraperUi.kt`):
Settings > ScreenScraper, setup's GAME MEDIA step and the update's one-time popup (`Prefs.screenScraperAsked`; setup
sets it). ScreenScraper answers most refusals as HTTP 200 + a French line (`parseAnswer` / `refusalCode`: "non trouvée"
skips the game, quota / closed / login stop the pass) and sometimes sends a trailing comma; a name search only takes a hit
whose name has the query's telling words (`nameMatches` - else a hack got its base game's box); Game Boy carts try GB then
GBC. **Check coverage of every supported game** with `cd ui-preview && SS_USER=… SS_PASSWORD=… SS_DEV_ID=… SS_DEV_PASSWORD=…
gradle sscheck` (by GameTitles' SHA-1s, then names; `build/sscheck/report.md` + `media/`), then `gradle render -Ponly=launcher
-PssMedia=build/sscheck/media` for the launcher on real media. Cloud sessions can't reach screenscraper.fr (the egress
policy refuses it): there `fakeMedia` draws stand-in media (never real art).

**Dual-screen launcher** (`LauncherScreen.kt` + `LauncherHost.kt`, `LibraryActivity`'s launcher section; Settings >
DUAL-SCREEN LAUNCHER, `Prefs.dualScreenLauncher`, on by default; the second screen's page reworked 2026-12-20, the user's call: the game's name on a docked band, the
cover beside the save's facts / ScreenScraper's and PLAY, the party in one row under them, `Poster` for a game with neither, `NoGamePage` for an empty
library; check it at 1280x960, 640x480 and with / without a save, `launcher-second*`): with a second screen the library is the game list on
one screen and the selected game's media on the other (`LauncherMediaPane`: two layouts by aspect, the story
auto-scrolls on an infinite transition, the video starts after 1.2 s on a TextureView) - **only with ScreenScraper on**:
while its flag is off there is no second-screen window (`syncLauncher` dismisses it), no SWAP (X, the legend) and
`launcherSwapped` is ignored - the list on the main screen alone. The list is the classic library's own
pieces (`RomRow` / `RomTile` / RECENTLY PLAYED with a `LauncherCard`: the launcher's cursor, a tap moves it there and plays at once, ⋮ /
long press = B's menu), list or grid (`gridView`, shared), the path under a row on the main display only.
`LauncherState` keeps the cursor on the strip (`recentCursor`) or in the games, by grid row (`columns`). One `LauncherState`
drives both windows; the second is a `DualScreenPresentation` (never focusable, it forwards keys), so **every key goes through
`LibraryActivity.dispatchKeyEvent`**, which moves `launcher.selected` itself - no Compose focus, the D-pad works
whichever screen holds the list. A = play, B = the game's menu (`LauncherMenuOverlay`, two columns when it doesn't fit),
X = swap (`LauncherState.swap`: out 130 ms toward the other screen, trade, in 210 ms - needs the main window's frame
clock), Y = Settings, the floating `ButtonLegend` bottom right of the list says so. The classic library's GAMES / TOOLS /
SETTINGS rail (`LibraryNav`, `ToolsPage`) is in the list too, driven by these keys (`LauncherState.navCursor` / `toolCursor`):
LEFT off the left edge onto it, TOOLS in the games' place, its header without the gear (the Thor never showed TOOLS before:
the rail was the classic library's alone, 2026-11-03). While a library window is open
(`libraryDialogOpen`) keys go to Compose as before; the windows (`LibraryDialogs`) always draw on the main screen.
ui-preview: `launcher-*` shots (`-Ponly=launcher`), `LauncherHost.kt` shimmed (`CapturedSecond`).

The app's only font is **Pixel Operator** (`assets/fonts/PixelOperator.ttf`, CC0,
`pixelFontFamily()`). Its caps are ~0.56em (Press Start 2P, which it replaced, was
~0.88em), so plain `Text` sizes are ~1.5x what the old font needed. Japanese glyphs fall
back, glyph by glyph, to `PixelMplusJP.ttf` (`PixelTypeface.kt`, Typeface.CustomFallbackBuilder,
Android 10+): PixelMplus10 (M+ FONT LICENSE) re-declared at Pixel Operator's 1600 upm by
`scripts/gen_jp_font.py`, so both share the 100-unit pixel, and cut to Japanese only - anything
else Pixel Operator lacks (½, ◀) still falls to the system font, as before. Hangul falls to `GalmuriKO.ttf` after it the same
way (Galmuri9, OFL, by `scripts/gen_ko_font.py`: its syllables are 9 pixels, Pixel Operator's caps' height), and Cyrillic
(Black's Russian translation) to `GalmuriCYR.ttf` (Galmuri9's U+0400-04FF by `scripts/gen_cyrillic_font.py`: its capitals are
Pixel Operator's 9 pixels, each glyph moved a pixel right to space like Pixel Operator; last in both chain orders). Hanzi fall to
`PixelCJK.ttf` (Fusion Pixel 12px zh_hans, OFL, on the same 100-unit pixel, cut to GB2312; kc4401cn's, 2026-12-03 - no
generator script in the repo yet): after Japanese and Korean, but first while the app is in Chinese (`chain()`: the same
hanzi is drawn differently in Japanese and Chinese), so `PixelTypeface.kt` keeps both orders.

**LOOK FOR NEW GAMES** (2026-12-24, the user's call; Settings > FOLDERS, on by default): off, coming back to the library doesn't scan (`Prefs.findNewGames`). A
scan nobody asked for is `quiet`: `BackgroundTasks` never shows its floating window, only the empty library's page draws it. Refresh, RESCAN and a newly linked folder show
progress as before, whatever the switch says. A list that can't stand (an app update reads ROMs anew, `RomFolder.owesScan`) is scanned even with it off, or games would be missing.

**TOOLS' order** is `TOOL_ORDER` (LibraryTools.kt) on every host: by how much players use and ask for each, the VAULT second (the user's call, 2026-12-24).
