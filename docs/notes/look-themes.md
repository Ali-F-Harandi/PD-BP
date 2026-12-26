# Looks: RETRO / MODERN, themes, MY LOOK, skins, DARK MODE, CUSTOMIZE, pixel corners

**Its colours are PokeDaisy's blues since 2026-11-22** (the user's call: `retroStylePalette`, #3D6FE0; `themedStylePalette` moves them
to a THEME's hue, `Color.rehued`; `uiStylePalette`'s SUMMARY MINT keeps the sampled teal for reference). Top-screen headers (library,
TOOLS, Settings, every tool: `LibraryHeaderBar`, `ToolHeader`) and Settings HOME's footer (`AppAboutBar`) are full-width bands on the
screen's edges; a panel's title inside a window is a band across its top (`PanelHeader`, `LocalWindowInset`). The library header drops
HELP and narrows its buttons when they'd cut POKEDAISY short (`compactActions`).

**VIEW: RETRO / MODERN** (2026-11-19, the user's call; SCREEN > VIEW on both screens, Android only, `AppViews` / `AppView` in
`theme/AppView.kt`, `Prefs.appView`, NEW tag `APP_VIEW`; a new install starts on MODERN and an update keeps RETRO, decided once at app start by `FirstLook` (the
user's call, 2026-11-28), which also makes the Library ask about CUSTOMIZE once after the update, `CustomizeIntro`, in VIEW's old pick's place): RETRO is everything below. MODERN (after X / Y and later games) is `UiStyle.MODERN`'s palette under
`CompanionSkins.MODERN`, everywhere (a 3DS game's own smooth skin still wins in game on GAME COLORS; in RETRO it gives way to the pixel menus in its colour, and on MY THEME its backdrop and party colours go too, `CompanionSkins.n3dsOwnLook`, 2026-11-29): smooth corners `radiusScale`d, hairline frames
(`frameScale` in `inPx`), soft drop shadows (`drawSoftShadow`), no text shadows, `AppFont.MODERN` (Nunito 500 / 600 / 800, OFL,
cut to Latin; put on with the view, RETRO's font kept in `Prefs.appFontRetro`), bold = the font's weight. Its own pieces where a screen
draws its own: `ModernLook.kt` (`modernView`, `ModernBackdrop` - its light page about 88% light in the theme's / game's hue, so white cards stand out: the user's call, 2026-12-17 -, `ModernPartySlot`, HP bar, status chip; the party after Sword / Shield's screen, 2026-11-20: `PartyGrid` in MODERN lays the six out as a column of pills on the accent's slanted band (a short companion or a narrow one: two columns of three, no stage, each pill's level beside its HP bar), `drawModernPartyWindow`, the cursor's pill dark with a chevron, and `ModernPartyStage` beside them - the cursor's front picture from `LocalPartyDex`, its types - past `MODERN_STAGE_ASPECT`; tags on a pill's top edge, `modernBadgeRoom`), `ModernIcons.kt` (`ModernGlyph`:
our own drawings, a glyph or a gradient tile; `forPixel` swaps `PixelIcon` / `ShadowedPixelIcon`'s one-colour drawings), the library's
pills, rail, header icons, covers (`CategoryArt`), tags (`GameTagBox`), `PlatinumButton` / `ButtonLabel`, the bag (`ModernBag`). The game's
own art stays (region map, card, icons). **MODERN's buttons** (`ModernButtons.kt`, 2026-12-17, the user's design over many rounds, after the 3DS games' capsules): a thin
white rim, a line in a darker shade of the button's own colour, the face, a slight shadow; the usual light button is a pale wash of the
accent with a pale line. `modernButton(base)` draws every one of them (`OptionButton`, `PlatinumButton`, SETTINGS' / GUIDE's / the bag's / the DEX's
tabs, the open tab), `modernBar` the tab bar; a 3DS game in its own look adds a pattern at 13% (`ModernButtons.Look`). Labels are Nunito Medium at 0.9
(`LocalButtonText`, `forButton()`; the weight made by `scripts/gen_nunito_medium.py`), words on a battle button 28 / 20 / 16 sp. Dark words on one: pass
`wash`, never a pale `fill` (faces are darkened for white letters). Battle Revolution keeps its glass (`modernButtons` false). Both views: the top screen's header is a band along the screen's top edge (`LibraryHeaderBar`,
`AppPageTitle(docked)`); every library list's games are cards apart, in both views (2026-11-29, the user's call: RETRO's one window of rows went; `LocalListSegment` is left for other lists). `ModernBackdrop`'s weave drifts on the app's own
pages (a layer that only moves; never in a game nor with LIGHT COMPANION), setup's steps change with `PageSlide` (AppPages.kt), its card is `modernCard`. A new screen
that draws its own look: check `modernView`. ui-preview `-Pview=MODERN`, `modern-icons`, `library-view-intro*`.

**The look settings apply everywhere** (2026-11-20, the user's call after VIEW IN GAME / COMPANION LOOK confused players): VIEW, THEME,
FONT and DARK MODE are the same on both screens, in a game or not; the only in-game difference is LOOK > IN GAME (`inGameRow`,
`CompanionSkins.enabled`, `Prefs.gameLook`): GAME COLORS = `CompanionSkins.gameSkin` (the running game's) gives `gameHue`, the
companion's colours in either view (RETRO: `themedStylePalette` at that hue, uncalmed; MODERN: `SkinColors.inTheme`), its HUD the
game's style (`gameHud`), a 3DS game its own smooth skin; MY THEME = the Library's look. A row that can't act right now says why in
its grey line (`fontSubtitle`, VIEW on a 3DS game) rather than doing nothing silently; THEME is greyed out in a game on GAME COLORS
(`themeInGameOff`): `AppColors.theme` is then the default (`AppColors.chosen` is the pick), so nothing of a theme reaches a game's
screens, and Unbound gets its colour from `GAME_HUES` (its own palette in RETRO). FONT TYPE (was FONT; its pick-list draws each name
in itself, `fontOption`) and FONT SIZE (`AppFontSize` SMALL / MEDIUM / LARGE, `Prefs.fontSize`, a factor in `rememberGbaTextMetrics`,
NEW tag `FONT_SIZE`); THEME's pick-list shows each theme's colours as a tiny window (`themeSwatch`: never upright stripes, which read as flags). FONT SIZE's MORE SIZES (`AppFontSize.CUSTOM`, `AppFonts.customPercent`, `Prefs.fontSizePercent`, NEW tag `MORE_FONT_SIZES`): a
slider 50% to 200% (`fontSizeSlider`), opened straight from the pick (both screens set `selector = null` *before* `onPick`, so an onPick can
open the next pop-up). **MY LOOK** (2026-11-21, the user's request; top-screen Settings > LOOK, `Screen.MY_LOOK`, NEW tag `MY_LOOK`;
`theme/CustomLook.kt`, files under `files/look/`): APP BACKGROUND / COMPANION BACKGROUND (`LookBackground`, a picture scaled by
`LookPictures` on Android, drawn by `PictureBackdrop` from `AppBackdrop` / `GameBackdrop`; the companion's SETTINGS gets COMPANION
BACKGROUND once a picture exists), themes from a JSON file (`CustomThemes.parse`: only `name` + `color` needed, the rest worked out;
ids from 1000, in `themeById` / `availableThemes`; the format is in docs/manual/screen.md) and TTF / OTF fonts (`CustomFont`, worn as
`AppFont.CUSTOM` + `AppFonts.custom`, sized by the file's OS/2 cap height, `FontFileInfo`). A label's font in a pick-list is a
`FontChoice` (an `AppFont` or a `CustomFont`). ui-preview: `withMyLook()`, `demoLookPicture()` (drawn in code: never a real photo or a
third-party font), `settings-my-look*`, `library-my-look*`, `$g-party-my-look`. **MY LOOK round two** (2026-11-23, the user's requests; NEW tags
`THEME_EDITOR`, `MOVING_BACKGROUNDS`, `SIDE_BARS`, `TAB_ICONS`, `HUD_EDITOR`, `TOUCH_LAYOUTS`, `LIBRARY_VIEWS`): themes made in the app (CREATE A
THEME, `Screen.THEME_EDIT` in SettingsActivity, `ThemeDraft` / `ThemeFiles` in `theme/ThemeFiles.kt`: `theme-<id>.json` + its pictures in
`theme-<id>/`, its font one of MY LOOK's fonts by `fontFile`), exported / added as a pack (`ThemePack`: a zip of `theme.json`, `font.ttf|otf`
and `LookSlot` files, nothing else; unzipped / written by the app's `ThemePackFiles`). Pictures are `LookSlot`s (APP, COMPANION, LEFT_BAR,
RIGHT_BAR), still or moving (GIF / WebP: `AnimatedPictures.host` = `AndroidAnimatedPictures`, AnimatedImageDrawable on Android 9+, drawn by
`LookPictureImage`; LIGHT COMPANION holds the companion's on its first frame). A worn theme's pictures show where the player's setting is
DEFAULT; picking a theme with a font wears it (`pickTheme` -> `wearThemeFont`). **Every added file goes through `LookLimits`** (the user's
rule: checked by its bytes, size-capped; `FontFileInfo.problem`, `PictureKind` / `PictureMotion`, the zip's caps in `ThemePackFiles.unzip`).
SIDE BARS (`SideBars`, `Prefs.sideBars`; GAME SCREEN on both screens): DEFAULT (theme's bar pictures, else the DS blur / black) / BLACK / MY
PICTURES, drawn by `SideBarsFill` in `sideBarsView` (behind the game in `GameViewportView`, `onContent` gives the game's rect) or inside
the DS backdrop (`dsBarsOwn`). TAB BAR > SHOW AS ICONS (`CustomLook.tabIcons`): `TabChip(id)` draws `TabIcons` / MODERN's `ModernTile`; PLAIN ICONS (`tabIconsPlain`, 2026-11-24) the same in the tab's one colour (`plainPalette`, `ModernIcon`). Several
custom layouts: touch (`TouchControlsStyle.customs` / `customIndex`, `TouchCustom`, prefs `touch_layouts`; EDIT LAYOUT on a preset makes a new
one, never writes over another) and HUD (`FieldHudStyle.customs` / `custom`, `HudCustom` places per `HudBlock` as shares of the room;
`HudEditor` over the game from the companion's HUD > EDIT LAYOUT, `CustomHudLayout`). LIBRARY VIEW (`LibraryLayout`, `Prefs.libraryViewMode`
by ordinal: LIST / GRID / CARTRIDGES / CAROUSEL / SPOTLIGHT; the header's view button opens its pick-list): the immersive three are
`LibraryShowcaseView` over the host's `LibraryShowcase` (cover, ScreenScraper's fanart / wheel, facts, menu); our own cartridge drawings,
never a console maker's art. Theme colours past the one (the user's call, 2026-11-23): TEXT COLOR (`ThemeSpec.text` / `textNight`,
`OptionColors.label` / `labelShadow` take it) and SECOND COLOR (`ThemeSpec.accentHue`: `themedStylePalette(accent)` gives the title / section
bands, buttons and tabs that hue, `withBands`). Bars (same day): the companion's TAB BAR > POSITION (`TabBarPlace`: BOTTOM / TOP / a side rail,
`sideRail` in CompanionScreen) and SIZE COMPACT (`LocalTabBarCompact`), the library's / Settings' MENU BAR (`MenuBarPlace`, `LibraryNav(far)`)
and MENU BAR SIZE COMPACT (icons alone); the dual-screen launcher keeps its rail where its keys reach it. **ScreenScraper is on for players** (2026-11-23: `featureFlag("screenScraper", default = true)`; its row's words
are back in `SETTING_KEYWORDS`, the manual has "Game media from ScreenScraper"). RETRO's SUMMARY MINT build wears MODERN's own blues (`retroStylePalette`,
the user's call: the same colours in both views; its list frame band 2 px) and **a THEME moves the whole
style to its hue** (`themedStylePalette`: `rehued` shifts the style's own colour family, SUMMARY MINT's greens / MODERN's blues, keeping
saturation and lightness; `themed` then leaves colours already in the theme's hue alone) - before, themes only tinted the greys and
changed little. Library pieces the launcher drives with its own cursor are `keyDrivenFocus()` (`LocalKeyDriven`): never two cursors.
A tab tap leaves its first row in `FocusJump`, taken by the next D-pad key (a focus request in touch mode does nothing; `leaveTouchMode`). A pop-up opened by a tap (`OptionOverlay`) leaves its current choice there the same way (LibraryActivity provides an `OverlayStack`
and takes it). Top-screen Settings: L / R step the group tabs (`GroupStep`, `LocalGroupStep`). A pick-list's current choice is
`OptionLine(marker)`, a drawn cursor at the row's end (never a typed ◀).
Money and counts are `groupedNumber` (the language's thousands mark). Logos are `AppLogo` (smooth in MODERN). Settings' footer is
`AppAboutBar`, docked full width. GAME PATHS (`LibraryPathMode`): the file's name under a game's only where two names match.
Quick views reorder by a long press and a drag (`QuickViewPills(onReorder)`, `Prefs.libraryViewOrder`, `LibraryPreferences.orderViews`).
Panels' titles are `PanelHeader` (a solid band filling an `OptionListWindow`'s top out to the frame as drawn and rounded with its fill,
`LocalWindowInset` = `WindowEdge`; keep it outside a scrolling column, whose clip cuts off what reaches over its top); box grids are
`BoxHeader` + round placeholders (`MonCell`), after the newer games'. Every tool's title is `ToolHeader` (the app's header band, full width, the
tool's icon). Greens and yellows are calmed when a theme moves a palette (`rehued`).

**The menus' look is SUMMARY MINT** (2026-11-12, the user's pick of eight looks tried; `theme/UiStyle.kt`, `UiStyles`,
`OptionColors.style`): the OPTION pieces below drawn over a `UiStylePalette` - Emerald's summary pages (sampled headless): a teal
header joined to a mint list window (`OptionTitleWindow(joined)`, `WindowGap`), green section bands (`StyledGroupTitle`), banded
rows, SETTINGS' / GUIDE's group tabs as folder tabs on the window's side (`FolderTab`), tab chips and `OptionButton`s as keys
(`KeyColors`, `drawKey`: an edge under them, the open tab pressed in), tighter margins. Data goes in blocks of connected cells
(`cell()` / `HeadCell` / `CellColors`, HG and Black's summary; 1.5 GBA px lines, the window round them with `margin`): battle INFO /
SUGGESTIONS, the summary's moves, the move page (`MoveDetailPage.kt`: a move tapped in the summary), each move a `MoveCell` (type
tag + name, then the verdict or category, PWR, PP). Unbound wears it in its own purple and gold (`unboundStylePalette`, from its
START menu) - the only per-game palette (the user's call). Drawn tags (`GameTag`) copy FireRed's type tags measured from the ROM
(12 GBA px tall, a 1 px notch per corner, the #424242 shadow), multipliers inside them. The BATTLE backdrop takes the style's
colours (`battleTones`). `UiStyle.CLASSIC` is the old OPTION look (Game Boy games always; ui-preview `-Pstyle=CLASSIC`). FONT
(SETTINGS > SCREEN on both screens, `AppFonts`, NEW tag): PIXEL SMALL (the default since 2026-11-18, the user's call: the Linux / 3DS
HUD's small font as `assets/fonts/PixelSmall.ttf`, written by `scripts/gen_small_font.py` from `3ds/tools/gen_font.py`'s SMALL_GLYPHS,
over Pixel Operator for what it lacks; stored ordinal 4 - `Prefs.appFont`'s default, so a player who picked PIXEL keeps it) / PIXEL /
SMOOTH / SMOOTH BOLD / SYSTEM, smooth ones at Pixel Operator's capital height. Every tag is a game tag (`GameTag` / `GameTagBox`:
notched corners, the #424242 shadow): `OptionBadge` (NEW, BETA, the library's NOT SUPPORTED / BLOCKED) at its row's GBA pixel. **Under it, the app's pieces are FireRed's OPTION screen** (`companion/ui/GbaMenu.kt`): white
title window, grey multi-line list window, `LABEL  VALUE` rows with grey labels / red
values and a white row as the cursor, white framed buttons, black-out overlays. Text is
`GbaText` sized by `GbaTextMetrics` (whole screen pixels per font pixel, so the pixel
font stays crisp; `rememberGbaTextMetrics(1f)` for denser secondary text). Companion
SETTINGS/STATES and the top-screen Library/Settings are all built from these pieces over
a backdrop (on the companion the game's party art, `GameBackdrop`, only behind the game's own screens - `GAME_ART_TABS`: PARTY, BAG,
BOXES, BATTLE, MAP, CARD, and a Game Boy / 3DS game's every tab - and the THEME's, `ThemeBackdrop`, behind the app's own: the user's call,
2026-11-24; `AppBackdrop` - the website's
`DaisyBackdrop` in the THEME's colours - on the top screen); ITEMS (`ItemsScreen.kt`) is the per-game bag screen in the
same idiom. PARTY uses the game's own slot (`GbaPartySlot`, generated `PartySlotStyle`s) where one exists; every other game gets a FireRed-like slot drawn from a `PartyPalette` (`PartyScreen.kt`, `partyPaletteFor`) — restyle a game by adding a palette there, like ITEMS' `BagPalette`. Rogue, Gaia, Lazarus, Seaglass and R.O.W.E. have palettes sampled from their party menus (headless: the save's first mon copied into slots 2-3, slot 3 at 0 HP, so normal / selected / fainted all show; `PartySlotColors.band` / per-state `text`, `PartyPalette.empty` cover flat and white-box slots); their bags have `BagPalette`s (TMT2's is `EmeraldBag`; Celia and Gaia match FireRed's). Their backdrop is FireRed's party backdrop recoloured (`backdropColors` in `theme/Theme.kt`: its 3 colours mapped to the game's), or plain stripes until a FireRed ROM has supplied the art. Multi-choice settings open an `OptionSelector` pick-list — never make a row
cycle through more than two values (exceptions, the user's call: SHADERS > FILTER, GRID and SMOOTHING, and HUD > LAYOUT, LOOK and SIZE
cycle on tap, so each look shows on the game at once; every TOUCH CONTROLS row, so each shows in its preview; and DARK MODE,
OFF / ON / AUTO). **THEME** (Settings > THEME on both screens, SCREEN group, NEW tag; `ThemeSpec` / `APP_THEMES` / `SEASONAL_THEMES` in
`theme/Theme.kt`, `Prefs.appTheme` by id; the user's redesign, 2026-11-01): a theme colours the app *and* the companion the way
DARK MODE does. `OptionColors`' window getters go through `tint()` (`Color.themed(hue, wash)`, `theme/NightColors.kt`: greys
and whites take the hue, colours with saturation over 0.5 - HP, field-move blue, types - keep theirs), values / group titles take
`ThemeSpec.value` (`valueNight` in dark), the top screen's `DaisyBackdrop` its `page` / `blobs` / `motif` (16x16 pixel art in
`ThemeMotifs.kt` floating where the logo does; a `darkPage` theme - HALLOWEEN, NEW YEAR - makes `onBackdrop` text white), and a
game's party backdrop in the companion a Multiply `gameWash` (`GameBackdrop`, `AppBackdrop`'s in-game stripes). NAVIGATOR (id 28, 2026-11-28, the user's ask: the Hoenn remakes' handheld map device, our own drawing) is the one theme with its own tab bar (`ThemeSpec.tabLook` = `TabLook.NAV`: `OptionColors.navKey` / `navTabs`, `drawNavKey` and `navDock` in CompanionScreen.kt) and deep bands (`themedStylePalette(deepBands)`: its accent's hue, dark, saturation kept over 0.5 so `tint()` leaves it alone). RAINBOW keeps
the default's windows and fills each tab chip (by its place in the bar) and `OptionButton` (the next of seven, in the order
they're first drawn) with a solid colour, white text; the open tab keeps its colour inside a white ring (`ThemeSpec.rainbow`,
`OptionColors.rainbow` / `RainbowColors`; STATES' buttons stay plain, `OptionButton(rainbow = false)`). Gen 1 / Gen 2's black-on-white windows and game art stay the game's.
POKEDAISY (`DAISY_THEME_ID` 8, the default, `hue` null) is the classic look, untinted. Ids 0-7 were the old game-named themes
(FireRed ... SoulSilver, which only changed the top screen's stripes): `Prefs.appTheme` reads them as 8 (the user's call: everyone
who picked one is on the new default) - never reuse 0-7. **Limited-time themes** (`SEASONAL_THEMES`, ids 40+, a `Season` each in
`theme/Seasons.kt`: LUNAR NEW YEAR / VALENTINE'S DAY / ST. PATRICK'S DAY / EASTER / HALLOWEEN / CHRISTMAS / NEW YEAR) are
offered only from a few days before their holiday to a few after (`availableThemes`, `ThemeClock.today`, which ui-preview moves);
CHRISTMAS runs to January 3 (the user's call, 2026-12-21; its window is the year it started in), so it overlaps NEW YEAR:
the desktop library keeps the last few windows it announced (`seasonalShown` in `linux/library.c`), or the two asked again each start.
Lunar New Year's dates are a table to 2035 (extend it then), Easter is computed. The Library announces one once per
window (`seasonalThemeToAnnounce`, `Prefs.seasonalThemesShown` keyed `id:windowStart`; `SeasonalThemeWindow`: TRY IT / NO THANKS,
after any update offer / WHAT'S NEW / support window). TRY IT or a pick remembers the theme before (`pickTheme`,
`Prefs.themeBeforeSeasonal`); `loadTheme` (AppTheme, Library resume) puts it back once the dates are over (`themeToWear`).
CHRISTMAS (2026-12-01, the user's calls: more Christmasy, light by day) is a snowy page (DARK MODE's night at night) with red bands (`accentHue`), more pictures
floating in turn (`ThemeSpec.moreMotifs`: tree, present, snowflake, ornament) and snow (`ThemeSpec.snow` -> `SnowFall`: pixel snowflake sprites made once with a soft shadow, in front of the
content through `SnowOver`, which the library / Settings / save editor / CUSTOMIZE / launcher wrap their content in: never in a game,
off with LIGHT COMPANION, no pointer input so taps go through; its own layer at 15 steps a second); `snow` also wears the logo as a
snowflake (`AppLogo` -> `SnowLogo.kt`: `SNOW_LOGO_ROWS` in `SNOW_LOGO_PALETTE`, the logo's reds made ice blue, the user's pick; `drawModernSnowLogo`). `ThemesTest`; ui-preview `-Ptheme=CHERRY` (any theme by English name) and `library-theme-*`, `library-seasonal-popup*`,
`settings-theme*` shots. A new theme: a `ThemeSpec` with a new id, its name's eight translations (TrSettings), the manual's
THEME section and SETTING_KEYWORDS' "THEME" words.

**RETRO's app pieces have small cut corners and one thin line** (2026-12-20, the user's call, after the Emerald 3DS port's menus: `cutBoxes`, `CutBoxes.kt`: `drawCutPanel` / `drawCutLine`,
`cutLineWidth`; a tab beside a list squares the list's corners on its side, `LocalTabsBeside`), where the game's own art or a per-game palette isn't drawn.
New screens should reuse these rather than
`GbaWindow`/`GbaButton` (the older cream-window look). Full-tab detail views (the Pokémon
summary, battle INFO / SUGGESTIONS) use `SummaryFrame` (`MonDetailScreen.kt`): one white
window split by `Separator`s over a row of square `PlatinumButton`s with Back bottom-right.

**Companion skins** (`companion/ui/CompanionSkin.kt`, 2026-11-15; Pokemon X first, the DS and some GBA games next): a game's
whole look for the companion, by its shared pieces - corners (`pixelCornersPath`: smooth instead of GBA-pixel steps), the font /
its size / its shadow (`pixelFontFamily`, `gbaTextStyle`, `GbaText`), button faces (`drawTwoTone`: a gradient) and `OptionColors`'
window / text colours (`SkinColors`). `CompanionSkins.forGame` picks one (`PIXEL` = the look above, every game's unless named),
only while a game is open (`OptionColors.inGame`). A new skin: its `CompanionSkin` (colours sampled off the game's menus), a line in
`forGame`, its bag palette, and a render of every tab; screens with the game's own art keep their per-game drawing.

**DS and GBA skins** (2026-11-16, NEW tag `GAME_LOOK`): `HEARTGOLD` (HG / SS), `PLATINUM`, `UNOVA` (B / W), `UNOVA2` (B2 / W2),
`FIRERED` (FR / LG), `EMERALD`, `RUBY_SAPPHIRE` (they run as EMERALD: told apart by `romHeaderCode`, the cart's header code the Poller
sets once), sampled headless off each game's menus (nds_dump / menu-shots); pixel corners, Pixel Operator and the GBA shadow kept.
`SkinColors.button*` = OptionButton's own face (HG's orange, Black's plates); `flatFaces` = one-colour buttons (FR / LG, Emerald, R / S, Platinum: HG's two tones clashed there); `darkToo = false` = a light skin gives way to the app's dark
windows in DARK MODE (`activeColors`). `CompanionSkin.hud` (`SkinHud`) is HUD > LOOK **GAME** (the new default; GLASS for a game without
one, `FieldHudLook.resolved`): drawn by WINDOW's paths with the skin's panels (`drawRingedBox`: rings round a see-through fill),
`hudSelected` its cursor colour. LOOK > IN GAME GAME COLORS / MY THEME, under THEME on both screens (`Prefs.gameLook`, `CompanionSkins.enabled`, `inGameRow`; it
replaced COMPANION LOOK and VIEW IN GAME): MY THEME turns them all off, X / Y included. **GAME COLORS keeps the app's own menus in the
game's colour** (2026-11-19 / 20, the user's calls: GAME looked like the old windows; FireRed is its HUD's gold, not its name's red):
`CompanionSkins.gameHue` = `hueOf(skin)`, the most chromatic colour of the skin's HUD, so companion and HUD always agree; the skin's
window colours and buttons give way, `tint()` / values / the focus ring follow it; the skin's corners and the HUD stay. The 3DS games' smooth skins are untouched. `GameSkinsScreenshotTest` / `GameSkinsHudScreenshotTest` render every one.

**SETTINGS' group tabs sit outside the card** (both screens, the user's call): `RailedWindow` leaves the window to the `GroupedRows` inside, which draws it round the list alone, the `TabRail` on the backdrop beside it.

**Buttons are HeartGold's two-tone (2026-11-05, the user's call)**: every companion button is a face in two colours with two soft lines between them (`drawTwoTone`, GbaText.kt): `PlatinumButton` (a thick dark outline, a thin white ring, `fill` over `frame`) and, through `drawLayeredBox(twoTone = true)`, `OptionButton`, the tab chips, SETTINGS' group chips, the DEX's sections, MORE's tiles and the bag's PC and sort; the quick menu's tiles (`quickTileFace`) add a thick outline. The BATTLE tab takes HeartGold's layout by proportion (`ActionButtons`' `ds`: a DS pixel from the pane's width, so a tall pane leaves room rather than stretching the buttons), `BattlePlaceholder`'s four move places behind FIGHT, and its move cards (`hgMovePanel`); RUN stays whole, not cut by the screen's edge as in the game.

**DARK MODE** (SETTINGS on either screen, SCREEN group; `Prefs.darkMode` OFF / ON / AUTO = the device's uiMode, the default since 2026-12-20, the user's call; setup's welcome page has the three too; ui-preview's AUTO is light: `DarkMode.systemOverride`;
`DarkMode` in `theme/DarkMode.kt`, Compose state, `override` for Paparazzi / ui-preview): every `OptionColors` getter has a
dark twin - the same window build (dark outer line, lighter inner band, lilac edge) in slate, light text with its GBA
shadow *between* text and window, a brighter red value; Gen 1's black-on-white turns white-on-black. Backdrops dim
towards `NIGHT` (`backdropScrim` 0.55, Gen 1 0.9): the game's party art under a scrim, the theme stripes lerped,
`DaisyBackdrop` its own night page (plum / amber / indigo glows). Game art stays the game's (party slots, map, card,
battle buttons); bags get `BagPalette.night()` (`theme/NightColors.kt`: each colour's hue kept, lightness remapped -
yellows lean amber, a dark cream read olive), Yellow's party slots `YellowPartyPaletteNight`, Gen 1 pictures a white card
(`spritePaper`: their paper is transparent). New colours: read `OptionColors` (or add a getter with both values), never a
bare white / black fill. Look at it: `gradle render -Pdark=true -Pout=build/shots-dark`, `DarkCompanionScreenshotTest`.

**1.7.0's UI batches** (`companion/FlaggedFeatures.kt`; `FeatureFlags.settingsPlus` / `modernLook`, **on by default since 2026-11-24**
(the user's call: they ship in 1.7.0 with the HOME tab, so new UI work is built and checked on them); `-Ppokedaisy.settingsPlus=false` /
`modernLook=false` builds without them, markers `settings-plus` / `modern-look`; ui-preview turns both on, `-PflagsOff=true` off):
`settingsPlus` = SETTINGS FILE, the SAVE STATES folder and page, per-game settings; `modernLook` = everything of the modern-look merge
(VIEW, MY LOOK, FONT SIZE, SIDE BARS, tab / menu bar places, kept HUD / touch layouts, library views and pill order, the regrouped
settings, ScreenScraper on). Off, their rows are left out (`ui/FlaggedRows.kt`'s `flaggedRows`, by label) and their prefs read as before
(`Prefs` getters); a new row of either goes in `flaggedRows`' lists. Their manual text is already in docs/manual (no release from dev
before 1.7.0). Dropping the flags altogether is a later clean-up.

**CUSTOMIZE** (2026-11-28, `docs/plans/customize-wizard.md`; top-screen Settings > LOOK, first; NEW tag `CUSTOMIZE`, behind `modernLook`):
1.7.0's look settings one step at a time (`CustomizeWizard.kt`: `WizardStep`s, `WizardChoices` built from the rows' own setters and
option lists, `LookSnapshot` for SEE BEFORE / UNDO ALL), drawn by `CustomizeScreen.kt` beside a preview (`CustomizePreview`: the real
`CompanionScreen` on the step's tab, its spotlit parts reporting where they are through `Modifier.wizardTarget`). Hosted by
`CustomizeActivity`: the preview on the second screen (`LauncherSecondScreen`), else side by side / stacked (`CustomizeLayout`). Outside a
game the preview is `InventedCompanion` (the website's creatures, icons from docs/manual/art by `scripts/gen_invented_art.py` ->
`InventedArtGen.kt`, read as `GameKind.ESSENTIALS`): never a game's names or art. In a game (phase 2) it's the companion SETTINGS' LOOK > CUSTOMIZE (`CompanionSettings.customize`): `PokeDaisyActivity.openCustomize` adds `CustomizeHost` to its own window (keys through `customizeTakes`), the game held by `EmulatorEngine.pausedByMenu`; with the companion on the other screen that companion draws the preview over the live game (`CustomizeLive`), else the split. Phase 3: PICTURES / HOME / BATTLE / LIBRARY (library only, `WizardStep.libraryOnly`) steps, the Prefs-kept ones through `CustomizeWizard.prefs`; ALL SET's SAVE AS A THEME; setup's MAKE IT YOURS step; with `modernLook` the Library's `BattleStyleIntro` is gone. A new look setting for 1.7.0 and later: a step or a
question in `WizardChoices`, its field in `LookSnapshot`. ui-preview `customize-*`, `library-customize-intro*`.

**Corners are pixel art, never smooth arcs**: use `PixelRoundedShape(r)` / `PixelPillShape`
(`companion/ui/PixelShapes.kt`) instead of `RoundedCornerShape`/`CircleShape`, and
`drawPixelRoundRect`/`drawPixelRoundFrame` instead of `drawRoundRect` — they step in
whole GBA pixels (`gbaPixelPx()`, the same unit as `GbaTextMetrics.px`). Icons are
pixel bitmaps too (`PixelIcons` + `PixelIcon`/`PixelArt`), not vector glyphs; Pixel
Operator has no ◀/▶, so draw cursors rather than typing them (the fallback font's
glyph is taller than a line). Names follow the game's own casing: `speciesName`/
`lookupMove`/`itemName` pass through `gameCase()`, which capitalises for FireRed/Emerald
(the shared tables are title-cased; ROM-extracted hack tables already carry their casing)
— don't `.uppercase()` names in the UI. The per-game look reads the `activeGame` global,
which Compose can't observe, so `CompanionScreen` is keyed on `SnapshotView.game`.

**Every pixel icon has a smooth twin** (2026-12-24, the user's ask; `PixelTwinsTest` fails on a new one without): one colour, a glyph in `ModernGlyph.PIXEL_TWINS`; several
colours (`PixelArt`), `ModernArt`: a glyph in its own colours, or a drawing in the pixel one's palette where the colours say something (a move's kind, the speaker's waves). All
by identity, so a bitmap built on the fly (`map { it.reversed() }`) needs a `val`. The glyphs in `ModernIcons.kt` are turned into C for the computers (`linux/modern/gen_icons.py`):
only the statements it knows (`path`, `circle`, `line`, `rrect`, `rotate`), then run it. Left as pixels on purpose: copies of a game's own UI (Gen 5 battle controls, HP letters) and logos.
