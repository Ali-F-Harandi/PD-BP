package com.pokedaisy.app.companion.ui

import androidx.compose.ui.layout.onPlaced
import com.pokedaisy.app.companion.data.isDsGame
import com.pokedaisy.app.companion.SharedSetting

import androidx.compose.ui.graphics.drawscope.clipPath
import com.pokedaisy.app.companion.i18n.stripAccents
import androidx.compose.foundation.layout.Column
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import com.pokedaisy.app.companion.i18n.tk
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.pokedaisy.app.companion.i18n.tr

/**
 * One line of a settings list: [value] (red, in the value column) or null for a plain
 * command row; [header] = a group title. [badge] goes after the value ("BETA"),
 * [labelBadge] after the label ("BETA"); [enabled] false greys the row out.
 */
class SettingRow(
    val label: String, val value: String?, val badge: String? = null, val header: Boolean = false,
    val enabled: Boolean = true, val labelBadge: String? = null,
    val labelIcon: (@Composable () -> Unit)? = null,
    /** [labelIcon]'s size in GBA pixels, when it isn't a line high (the HUD's / QUICK MENU's 16-pixel icons): the row grows
     * to fit it. 0 = a line high. */
    val iconPixels: Int = 0,
    /** A line under the label saying what the row is for (English, translated where it's drawn). */
    val subtitle: String? = null,
    /** Hidden words Settings' search also matches (English, space-separated): the terms players use elsewhere. */
    val keywords: String = "",
    /** The row opens a page of its own (not a pick-list): a pixel chevron at its right end. */
    val opensPage: Boolean = false,
    /** A group title drawn to stand out ([featuredGroupTitle]). */
    val featured: Boolean = false,
    /** The value as a slider beside [value] (GAME VOLUME): touch or LEFT / RIGHT move it; a tap on the row's label does
     * [onClick] as usual. */
    val slider: SettingSlider? = null,
    /** More (or less) of the line for the label than the page's default: a long label beside a short value. */
    val labelWeight: Float? = null,
    /** A label longer than its line goes on under it, the row growing to fit: a cheat's name, which its file wrote. */
    val labelWraps: Boolean = false,
    val setting: SharedSetting? = null,
    val requiresGameSupport: Boolean = false,
    /** The [subtitle] stays with DESCRIPTIONS hidden: a row that can't be understood without it (MY LOOK's SIDE BARS). */
    val alwaysSubtitle: Boolean = false,
    /** The row can be dragged to another place among its own (a handle at its right end): TAB BAR's tabs, HOME TAB's cards. */
    val drag: RowDrag? = null,
    val onClick: () -> Unit,
) {
    /** The same row with another [subtitle] (SETTINGS FOR's "Set for this game only"). */
    fun withSubtitle(subtitle: String?) = SettingRow(label, value, badge, header, enabled, labelBadge, labelIcon, iconPixels,
        subtitle, keywords, opensPage, featured, slider, labelWeight, labelWraps, setting, requiresGameSupport, alwaysSubtitle, drag, onClick)
    /** The same row with another [labelBadge] (a host's own NEW date: CompanionSettings.rowBadge). */
    fun withLabelBadge(labelBadge: String?) = SettingRow(label, value, badge, header, enabled, labelBadge, labelIcon, iconPixels,
        subtitle, keywords, opensPage, featured, slider, labelWeight, labelWraps, setting, requiresGameSupport, alwaysSubtitle, drag, onClick)
}

/**
 * A [SettingRow] the player drags by its handle to another place among the rows of one list ([key] names the row, unique in
 * the page; [index] of [count] is its place there): [onMove] moves it one place, from -> to, and the page is built again.
 */
class RowDrag(val key: String, val index: Int, val count: Int, val onMove: (from: Int, to: Int) -> Unit)

/** A cheat's row: its name has the width [value] leaves, and more lines when it needs them. */
fun cheatRow(name: String, value: String, enabled: Boolean = true, onClick: () -> Unit) =
    SettingRow(name, value, enabled = enabled, labelWeight = 0.8f, labelWraps = true, onClick = onClick)

/** Why a picture setting is N/A where the device's graphics chip can't do it (no OpenGL ES 3). */
val NO_GPU = tk("This device's graphics can't run it")

/**
 * Settings' search: the rows whose label, value, subtitle or keywords hold every word of [query]
 * (in English or the language on screen, accents and case aside), each under its group's title.
 */
fun filterRows(rows: List<SettingRow>, query: String): List<SettingRow> {
    val words = fold(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return rows
    val out = mutableListOf<SettingRow>()
    var group: SettingRow? = null
    for (row in rows) {
        if (row.header) { group = row; continue }
        val text = fold(
            listOfNotNull(
                row.label, tr(row.label), row.value, row.value?.let { tr(it) }, row.subtitle, row.subtitle?.let { tr(it) },
                row.keywords, SETTING_KEYWORDS[row.label] ?: FLAGGED_SETTING_KEYWORDS[row.label],
            ).joinToString(" "),
        )
        if (words.all { it in text }) {
            if (group != null && out.lastOrNull { it.header } !== group) out += group
            out += row
        }
    }
    return out
}

/**
 * Search words for rows behind a feature flag (FeatureFlags), kept out of [SETTING_KEYWORDS] so the manual's check
 * (website/test/docs.test.js) doesn't ask for them while players can't see the row. Move a row's line there when its
 * flag goes and document it.
 */
val FLAGGED_SETTING_KEYWORDS: Map<String, String> = mapOf(
    // CO-OP (FeatureFlags.coop): moves to SETTING_KEYWORDS, with its manual page, when the flag goes.
    "LINK" to "co-op coop connection connected status partner online",
    "PAIR" to "co-op coop multiplayer multi player two player online friend partner link invite qr code join netplay play together",
    "PARTNERS" to "co-op coop paired friends unpair forget remove partner",
    "NEARBY RANGE" to "co-op coop range distance join co-op battle battle together how close steps",
    "RELAY" to "co-op coop server relay address url self hosted",
    "RELAY ONLY" to "co-op coop privacy hide ip address relay only",
    "PLAY TOGETHER ONLY" to "co-op coop lock together story wait partner both players new game only",
    // GAME FONT (FeatureFlags.accessibility): to SETTING_KEYWORDS with docs/manual-drafts/accessibility.md when the flag goes.
    "GAME FONT" to "dialogue dialog text box font letters talk talking conversation speech menu menus battle names numbers readable smooth custom in game font",
    "ACCESSIBILITY" to "accessible disability disabled low vision eyesight blind deaf hearing dyslexia kids easier bigger text voice contrast motion",
    "HIGH CONTRAST" to "black white readable low vision eyesight accessibility bold lines see clear",
    "TEXT SHADOWS" to "drop shadow letters font accessibility plain flat clean remove",
    "REDUCE MOTION" to "animations accessibility dizzy sick still slide bounce remove less movement",
    "TEXT COLORS" to "high contrast letters color colour black white yellow background box readable low vision eyesight accessibility my colors",
    "READ ALOUD" to "voice speak speech tts text to speech narrator talk conversation dialogue dialog hear listen kids blind low vision dyslexia accessibility",
    "VOICE" to "read aloud speak speech tts speed slow fast volume loud male female man woman character narrator accessibility",
    // CLOUD SYNC (FeatureFlags.cloudSync): to SETTING_KEYWORDS with docs/manual-drafts/cloud-sync.md when the flag goes.
    "CLOUD SYNC" to "cloud sync backup online saves another device phone google account login sign in drive friends trade settings retroachievements achievements trophies live view watch stream",
)

/**
 * Search words per row, by its English label (both screens' rows share them): what other emulators
 * and players call the same thing, and what's on the row's sub-page. English only - the label
 * itself is matched in the language on screen too.
 */
val SETTING_KEYWORDS: Map<String, String> = mapOf(
    "GAME KITS" to "kit kits pdkit add support unsupported game hack rom hack mod community file official",
    "MENU BAR" to "games tools settings rail nav navigation bar sidebar side bar position move left right top bottom",
    "MENU BAR SIZE" to "compact smaller icons only rail nav navigation",
    "ScreenScraper" to "scraper scraping media artwork art box art boxart covers screenshots logos wheel fanart videos synopsis",
    "SIDE BARS" to "black bars letterbox pillarbox blurred bars blur borders sides background beside the game",
    "SHOW AS" to "tab icons icons instead of names tab names",
    "NEW LAYOUT" to "several layouts multiple layouts another layout save layout custom",
    "DELETE LAYOUT" to "remove layout forget layout reset layout custom",
    "HELP" to "manual docs documentation guide how to faq instructions",
    "SEND A BUG REPORT" to "bug report log logs logcat diagnostics problem issue crash freeze white screen black screen send support code",
    "DETAILED LOG" to "detailed log logs verbose debug logging diagnostics bug report trail more beta",
    "DISCORD" to "discord server community chat support help contact report bug feedback ideas suggestions developers dev",
    "FF" to "fast forward turbo speed up",
    "DUAL-SCREEN LAUNCHER" to "frontend launcher two screens dual screen media game list swap",
    "FF SPEED" to "fast forward speed rate cap multiplier turbo",
    "FF MODE" to "smart fast forward menus battles normal",
    "FF MUSIC" to "fast forward audio sound music steady sped up mute",
    "FF SOUNDS" to "fast forward audio sound effects sfx cries attacks battle steady",
    "REWIND" to "rewind undo go back time",
    "TOUCH CONTROLS" to "touch controls on screen controls virtual gamepad overlay touch buttons layout edit move resize size scale opacity transparency see through haptic haptics vibration vibrate turbo dpad d-pad stick analog analogue joystick thumbstick circle pad slide pad 3ds fade hide phone look colors colours style theme skin skins deltaskin delta left handed lefty mirrored",
    "LOOK" to "style appearance glass solid outline console window touch controls buttons hud",
    "COLORS" to "touch controls buttons colours color theme dark light indigo glacier spice kiwi fuchsia retro primary",
    "GBA SKIN" to "touch controls skin skins deltaskin delta controller picture",
    "IMPORT SKIN" to "touch controls skin skins deltaskin delta add install controller picture",
    "GAME BUTTONS" to "key bindings keybinds keybinding controls remap remapping rebind mapping input controller gamepad buttons turbo start 2 select 2 x y ds nds game boy gba to companion d-pad dpad directions up down left right arrows 8bitdo micro keyboard mode",
    "HOTKEYS" to "shortcuts combos save state load state slot rewind fast forward key bindings restart close quit exit app companion open panel window",
    "QUICK MENU" to "radial ring wheel circle grid style labels names icons only shortcut actions pc fly flash dark cave light repel super max bike bicycle get off dismount rod fishing wild encounters save load state fast forward l3 thumb stick",
    "STATUS BAR" to "clock time battery money location top bar",
    "HIDE BATTLE MENU" to "hide battle menu buttons on screen fight bag pokemon run moves move list text box arrow dual screen two screens second screen bottom screen thor companion distracting clutter",
    "BATTLE BUTTONS" to "battle buttons moves fight switch run flee side touch single screen one screen expand widescreen",
    "HUD" to "field hud heads up display overlay party minimap mini map balls bag wild encounters overworld legends single screen fade while walking transparent see-through opacity auto hide",
    "ASPECT" to "stretch ratio fullscreen full screen size scale 3:2 wide widescreen 16:9 expand zoom",
    "ZOOM" to "expand wide zoom out see further map farther camera distance no right stick r3 touch",
    "AUTO ZOOM IN" to "expand wide zoom close-up closeup dialogue conversation sign menu text box pull in automatic",
    "AUTO ZOOM" to "auto zoom in expand wide close-up closeup dialogue conversation text signs sign text box start menu full menus party bag pokedex trainer card battle battles fight transition title screen other screens pull in keep zoom no expand original automatic",
    "EXPAND MENUS" to "expand wide menu menus bag pokedex trainer card black bars stripes edges glitch",
    "ROTATION" to "rotation rotate turn orientation portrait landscape upright sideways lock auto rotate screen direction vertical horizontal",
    "DS TOUCH SCREEN" to "bottom screen touch screen middle centre center centred top move position stretch fill full fullscreen bar black bar companion button game screen dual screen thor nintendo ds",
    "DS CORE" to "emulator core engine melonds dsperate bananads banana bananaos weak slow slower old cheap low end budget performance speed faster lag laggy stutter 32-bit 32bit armv7 tablet retroid pocket duo lite anbernic rg ds nintendo ds heartgold soulsilver platinum black white",
    "DS CPU BOOST" to "overclock cpu clock speed boost faster lag slowdown slow stutter stuttering smooth smoother frame rate fps 30fps 60fps choppy laggy nintendo ds heartgold soulsilver platinum black white",
    "DS 60 FPS" to "60fps 60 fps smooth smoother 3d frame rate framerate fps 30fps choppy stutter judder frame interpolation interpolate in-between motion overworld walking camera nintendo ds heartgold soulsilver platinum black white",
    "BATTLE ZOOM" to "battle zoom zoom out zoomed further back camera distance field of view fov wider view see more pokemon smaller battle camera 3d nintendo ds 3ds black white x y omega ruby alpha sapphire sun moon",
    "3DS CORE" to "emulator core engine azahar rf azahar-rf rfandango fork adreno snapdragon qualcomm turnip faster speed performance lag slow nintendo 3ds citra x y omega ruby alpha sapphire sun moon",
    "3DS RESOLUTION" to "internal resolution upscale upscaling scale scaling hd sharp sharper crisp blurry jaggies slow lag performance speed 2x 3x 4x 5x nintendo 3ds citra azahar x y omega ruby alpha sapphire sun moon",
    "DS RESOLUTION" to "internal resolution upscale upscaling scale scaling hd high definition sharp sharper crisp 3d render renderer gpu opengl 2x 4x 6x 8x jaggies jagged blurry nintendo ds platinum heartgold soulsilver",
    "TOUCH SCREEN BORDER" to "border frame outline edge line white remove hide no floating window picture in picture pip bottom second screen nintendo ds 3ds",
    "DS LAYOUT" to "screen layout screens dual screen two screens bottom screen touch screen touchscreen side by side stacked vertical hybrid picture in picture pip large small single screen one screen floating window popup nintendo ds heartgold soulsilver",
    "SHADERS" to "filter lcd crt scanlines grid gba colors color correction effects screen look smoothing xbr xbrz scalefx upscale hd edges unlit pixel transparency backlight",
    "IN GAME" to "skin skins theme style look game colors colours companion while playing heartgold soulsilver platinum black white firered leafgreen emerald ruby sapphire menus classic my theme",
    "LIGHT COMPANION" to "lag laggy slow slowdown stutter performance weak device low end battery buttons late input delay unresponsive animations smooth",
    "UNLIT SCREEN" to "pixel transparency transparent backlight backlit no backlight unlit reflective backing shadow drop shadow original gba screen white",
    "SMOOTHING" to "xbr xbrz scalefx upscale upscaler hd edges smooth anti alias filter",
    "OVERLAY" to "overlay overlays border borders bezel bezels frame skin retroarch background wallpaper decoration",
    "COMPANION" to "portrait phone bottom position layout",
    "COMPANION VIEW" to "single screen one screen window modal popup middle center side panel docked layout",
    "FOLD LAYOUT" to "foldable fold folding flip galaxy z fold pixel fold hinge tabletop flex mode book half open flat unfolded always dual screen two screens",
    "TABLETOP CONTROLS" to "foldable fold tabletop laptop touch controls buttons dpad bottom half sides hinge flex mode",
    "COMPANION BUTTON" to "companion tab arrow edge tab open button hide white corner bottom right",
    "SWAP SCREENS" to "dual screen display switch top bottom tv cast mirror mirroring smart view hdmi external",
    "SINGLE SCREEN" to "one screen single screen dual screen multitask multitasking second screen free other apps window modal popup",
    "SPEED OPTIONS" to "scene speeds battle speed text speed menu speed ff mode ff music fast forward smart steady",
    "DISPLAY OPTIONS" to "status bar shaders filter overlay border frame companion position portrait",
    "THEME" to "colors colours look background skin style themes cherry rainbow ocean mint lavender sunset forest lemon navigator nav orange holiday seasonal christmas halloween easter valentine lunar new year limited",
    "FPS / CPU" to "fps frame rate framerate cpu usage performance speed overlay counter 60",
    "CAMERA NOTCH" to "notch cutout punch hole camera island front camera covered hidden cut off safe area",
    "SPEED ON SCREEN" to "speed indicator multiplier fast forward ff turbo game speed chip corner overlay 2x 4x slow",
    "DARK MODE" to "dark night black theme light colors appearance auto system",
    "FONT TYPE" to "font text letters typeface readable reading pixel smooth bold system small legible modern",
    "FONT SIZE" to "font size text size bigger smaller larger small medium large zoom readable scale letters more sizes custom percent slider tiny huge",
    "CUSTOMIZE" to "customize customise personalize personalise wizard guide tour walkthrough make it yours look setup set up appearance style preview step by step",
    "MY LOOK" to "my look customize customise personalize custom theme themes json create theme make theme theme editor export share theme pack zip animated moving gif webp live wallpaper own font fonts ttf otf upload import background wallpaper picture photo image app background companion background",
    "COMPANION BACKGROUND" to "companion background wallpaper picture photo image custom my picture behind tabs",
    "VIEW" to "view look style modern retro smooth pixel design ui interface appearance new rounded",
    "RESUME GAMES" to "auto resume continue launch boot",
    "AUTO STATE" to "auto save state autosave periodic every minute crash battery snapshot resume",
    "LOOK FOR NEW GAMES" to "scan search rescan startup start launch open library roms folder automatic auto disable stop slow sd card refresh",
    "FOLDERS" to "roms folder folders multiple add link saves directory path location storage retroarch syncthing save states backup backups restore",
    "COVER ART" to "box art boxart covers steamgriddb images thumbnails api key",
    "HIDDEN GAMES" to "hide unhide library show",
    "CHEATS" to "gameshark action replay codebreaker codes",
    "RetroAchievements" to "achievements cheevos ra login account trophies",
    "LANGUAGE" to "language translation locale english japanese french german italian spanish portuguese português brazil brasil portugal idioma korean 한국어 언어 chinese 中文 简体中文 zh",
    "VERSION" to "update upgrade check release about",
    "BETA UPDATES" to "beta test testing tester pre-release prerelease release candidate rc early preview unstable update channel discord",
    "CRASH REPORTS" to "crash report bug crashlytics privacy diagnostics send",
    "LICENSES" to "license legal open source credits notices about",
    "RUN SETUP" to "setup onboarding wizard first time welcome",
    "SETTINGS FOR" to "per game this game only one game game specific own settings override profile all games",
    "RESET THIS GAME" to "per game reset game settings overrides back to all games",
    "SETTINGS FILE" to "export import backup restore transfer move new device phone reinstall settings file json copy",
    "SAVE STATES" to "states folder screenshots pictures thumbnails by game slots resume move sd card",
    "3DS DATA" to "3ds folder saves azahar citra sd card sdmc nand main file share move pkforge storage android data",
    "TAB BAR" to "tabs layout bar order",
    "HOME TAB" to "home dashboard overview shortcuts cards widgets start page edit customize pc wild encounters fast forward quick actions party rows",
    "BATTLE HINTS" to "suggestions recommendations best move tips",
    "GUIDE HINTS" to "guide hint answer answers spoiler reveal tap twice straight away show answer walkthrough",
    "MAP OPENS ON" to "area map region map town map cave map building map default start first",
    "MAP ITEMS" to "item ball hidden item marker area map dots spoiler",
    "ONE-TAP MOVES" to "one tap moves one-tap onetap fast moves quick moves battle cockpit skip fight",
    "HINTS ON GAME" to "effectiveness super effective verdict move list top screen game screen next to moves",
    "BATTLE COACH" to "coach advice plan who moves first speed threat damage turn result ko first switch foe card battle cockpit",
    "BATTLE STYLE" to "battle screen look theme gen 4 gen 5 platinum black white buttons design",
    "BATTLE INFO" to "hide battle info suggestions ratings effectiveness buttons only clean",
    "ACHIEVEMENT POPUPS" to "retroachievements cheevos achievements notifications notices popup unlock fanfare sound quiet hide",
    "RAOfflineProxy" to "retroachievements cheevos achievements offline proxy no internet no connection airplane plane wifi queue sync pending unlocks",
    "PROGRESS POPUPS" to "retroachievements cheevos achievements notifications notices popup progress counter quiet hide",
    "CHALLENGE ICONS" to "retroachievements cheevos achievements leaderboard tracker badge badges corner hide icons overlay",
    "BATTLE VIEW" to "battle tab default info buttons suggestions best picks first opens",
    "GAME NAMES" to "file name filename rom title library naming",
    "GAME PATHS" to "path folder file name filename duplicate same name location where show hide",
    "SUPPORTED ONLY" to "filter hide unsupported not supported compatible library",
    "LOOK AROUND" to "right stick freecam free camera look pan view",
    "FOE IVS" to "enemy opponent ivs stats",
    "SPOILERS" to "spoiler free no spoilers hide unseen blind first playthrough",
    "BATTLE FOCUS" to "battle info compact one page no scrolling layout enemy opponent ability held item",
    "CLICK SOUND" to "sound effects button click audio",
    "GAME VOLUME" to "volume sound audio loudness quieter louder level percent music sfx",
    "MUTE GAME" to "mute unmute silent silence quiet sound off audio volume hotkey",
    "TEXT CLICK" to "text dialogue dialog talking message next page button click beep sound sfx annoying noise mute silence",
    "AUDIO EFFECTS" to "equalizer equaliser eq jamesdsp james dsp viper sound audio bass speaker enhancer",
    "TWEAKS" to "animations bounce blink cursor jump to battle effects motion",
    "QUALITY OF LIFE" to "qol helpers convenience time savers instant text auto run refill",
    "BATTLE" to "battle info hints suggestions moves style focus",
    "SCENE SPEEDS" to "battle speed text speed instant text fast text menu speed overworld speed faster battles quality of life qol bike speed surf speed faster bike faster surfing",
    "AUTO-RUN" to "auto run autorun running shoes run sprint dash always run hold b",
    "RUN INDOORS" to "run inside buildings indoor running shoes houses",
    "RUNNING SHOES" to "running shoes run sprint dash hold b faster walking game boy red blue yellow gold silver crystal bike speed",
    "MAKEOVER" to "makeover look looks style customize customise appearance costume outfit skin dress up player rival",
    "FOLLOWER" to "follower following pokemon walking pokemon partner companion pet behind you lead heartgold soulsilver yellow pikachu",
    "DAY AND NIGHT" to "day and night daytime nighttime night time dusk dawn sunset evening clock time of day tint darker dark lighting dns",
    "TEXT LOOK" to "text look text box textbox dialogue dialog box message box window frame font letters typeface firered emerald",
    "RIVAL LOOK" to "rival look rival costume outfit skin sprite appearance dress up brendan may other hero opponent",
    "PLAYER LOOK" to "player look hero heroine character protagonist trainer costume outfit skin sprite appearance swap play as another game red leaf brendan may",
    "NUZLOCKE" to "nuzlocke challenge hardcore run tracker encounter first catch per route area death dead faint permadeath graveyard dupes clause",
    "LEVEL UP ALL" to "level up all raise train exp experience grind catch up party box boxes pc highest next boss cap evolve new moves",
    "TRADE EVOS" to "trade evolutions trading evolve evolves evolution evolutions traded link cable friend second game without trading held item",
    "INSTANT TEXT" to "instant text speed fast dialogue dialog words letters message box skip immediately faster",
    "RIDE ON" to "ride on bike bicycle motorcycle motorbike scooter vespa moped vehicle cycling replace bike look mach acro",
    "FLY ON" to "fly on vehicle balloon hot air balloon helicopter zeppelin airship blimp plane airplane aeroplane propeller ride mount bird flight free flight take off",
    "FLIGHT AREA" to "flight area where you've been where you have been anywhere visited seen places limit restrict progress story skip sequence break free flight take off fly over map achievements",
    "FLY STYLE" to "fly style scenic classic flight animation flying over map travel town cutscene bird fly to",
    "EXP SHARE" to "exp share experience all party team whole party level up faster grinding exp all split full bench modern",
    "AUTO REFILL" to "auto refill repel repels super max keep away spray wild encounters avoid use another run out wore off again automatic",
    "POKéMON PICTURES" to "pokemon pictures party pictures sprites front sprite icons party icons detailed pictures recognise recognize team images crystal gold silver red blue yellow",
    "ITEM POPUPS" to "item popup obtained got received pickup found item gain toast notice card notification bag new item",
    "LAST BALL" to "last ball throw ball catch quick ball button one tap poke ball pokeball great ultra repeat throw again catching capture",
    "BOSS RETRY" to "boss retry try again redo rematch lost loss black out blackout white out whiteout gym leader trainer battle restart undo",
    "UNDO TURN" to "undo turn take back rewind redo misclick mistake wrong move go back previous turn battle",
    "LOW HP BEEP" to "low hp beep beeping alarm sound health red annoying noise mute silence",
    "FIELD POISON" to "field poison overworld walking damage poisoned steps faint hurt outside battle",
    "ALWAYS CATCH" to "always catch never miss poke ball pokeball catch rate capture guaranteed sure catch break free",
    "GAME CLOCK" to "clock time day night morning rtc time of day evolution berries hour change time",
    "SET CLOCK" to "set clock time day weekday wrong day wrong time fix correct sync device real rtc retroarch week",
    "SEASON" to "season spring summer autumn fall winter month deerling sawsbuck",
    "EASY FISHING" to "fishing rod bite always bites nibble firered style fish easier hooked one round",
    "MIRAGE ISLAND" to "mirage island route 130 appear appears always there hidden island secret berry daily",
    "SKIP NICKNAMES" to "nickname nicknames name naming question ask skip auto no caught catch gift egg hatch",
    "DESCRIPTIONS" to "descriptions subtitles explanations help text grey line under setting compact clean shorter list",
    "GROUP TABS" to "group tabs side buttons rail categories left column sections hide tabs wider list",
    "LEVEL CAP" to "level cap max level limit hard mode harder overlevel over leveled gym leader boss ace stop exp",
    "NO HMS NEEDED" to "hm hms hidden machine machines free slave field moves cut surf strength rock smash waterfall dive fly flash without teaching badge only any pokemon",
    "QUICK HATCH" to "quick hatch egg eggs hatching hatch now instant fast faster breed breeding daycare day care steps walk",
    "REUSABLE TMS" to "reusable tm tms technical machine machines reuse infinite unlimited keep tm single use consumed used up teach moves",
    "UNCAUGHT ALERT" to "uncaught alert new pokemon not caught missing dex pokedex notify notification warn complete fill living dex catch them all",
    "SHINY ALERT" to "shiny alert hunt hunting counter encounters count chain notify notification warn sparkle stop fast forward found",
    "OTHER VERSION" to "other version exclusive exclusives heartgold soulsilver both versions wild encounters trade only missing",
    "WILD PIN" to "wild pin pinned unpin keep stays until unpinned one battle repeat every battle again gender nature ivs pick choose target hunt hunting rare slot next encounter guaranteed grass cave surf surfing water rock smash fishing fish rod here wild list chain",
    "SHINY HUNT" to "shiny hunt hunting counter tracker hud count encounters resets soft reset eggs odds phase",
    "SHINY ODDS" to "shiny shinies shiny odds shiny rate shiny hunting hunt shiny charm sparkle rare color colour chance",
    "TIPS" to "tips hints help popup pop up feature discovery introduce new features suggestions what can it do",
    "WEB COMPANION" to "web companion browser phone tablet laptop wifi wi-fi network address link url second screen remote",
    "COPY ITS ADDRESS" to "web companion browser copy address link url",
    "WILD ENCOUNTERS" to "wild encounters encounter rate random battles grass caves repel no encounters fewer battles",
)

private fun fold(s: String): String = stripAccents(s.lowercase())

/**
 * SETTINGS' groups on both screens, in order, each with its rows (by English label) in the order they show (the user's
 * call, 2026-11-19: SCREEN had the game's picture, the DS, what's over the game, the screens and the app's look in one,
 * ONLINE only RetroAchievements, GAMEPLAY twenty rows). Both screens build their rows where they always did and
 * [regroupSettings] places them by this, so a row lands in the same group on either. A row not listed stays in its old
 * group's new home ([SETTINGS_GROUP_MOVES]), at that group's end. Groups not here (MAKEOVER, CO-OP) keep their place
 * in this order's [SETTINGS_GROUP_ORDER].
 */
val SETTINGS_GROUPS: List<Pair<String, List<String>>> = listOf(
    "FF / SPEED" to listOf("FF", "FF SPEED", "GAME SPEED", "REWIND", "SPEED OPTIONS"),
    "SOUND" to listOf("GAME VOLUME", "MUTE GAME", "CLICK SOUND", "TEXT CLICK", "AUDIO EFFECTS"),
    "GAMEPLAY" to listOf(QOL_PAGE, "FLY STYLE", "FLIGHT AREA", "NUZLOCKE", "RESUME GAMES", "AUTO STATE", "CHEATS"),
    "GAME SCREEN" to listOf("ASPECT", "ZOOM", "SIDE BARS", EXPAND_PAGE, "DISPLAY OPTIONS", "FPS / CPU", "SPEED ON SCREEN"),
    "ON THE GAME" to listOf("HUD", "BATTLE BUTTONS", "HIDE BATTLE MENU", "GAME FONT", "TEXT COLORS", "READ ALOUD", "VOICE"),
    "SCREENS" to listOf("COMPANION VIEW", "COMPANION BUTTON", "SWAP SCREENS", "SINGLE SCREEN", "WEB COMPANION", "COPY ITS ADDRESS", FOLD_PAGE),
    "DS" to listOf("DS LAYOUT", "TOUCH SCREEN BORDER", "DS TOUCH SCREEN", "BATTLE ZOOM", DS_PAGE),
    "LOOK" to listOf("ACCESSIBILITY", "CUSTOMIZE", "VIEW", "THEME", "DARK MODE", TEXT_PAGE, LOOK_PAGE),
    "COMPANION" to listOf(BATTLE_PAGE, "SPOILERS", "TAB BAR", "HOME TAB", MAP_PAGE, "ITEM POPUPS", "TWEAKS"),
    "ACHIEVEMENTS" to listOf("RetroAchievements", "CHALLENGE ICONS", "ACHIEVEMENT POPUPS", "PROGRESS POPUPS", "RAOfflineProxy"),
    "LIBRARY" to listOf("FOLDERS", GAME_LIST_PAGE, "COVER ART", "ScreenScraper", "DUAL-SCREEN LAUNCHER", "CLOUD SYNC", "GAME KITS"),
    "CONTROLS" to emptyList(),
    "CO-OP" to emptyList(),
    "APP" to listOf("VERSION", "BETA UPDATES", APP_PAGE, "DISCORD", "SEND A BUG REPORT", "LANGUAGE", "HELP"),
)

/** The fewest and most rows a group shows (the user's call, 2026-12-24). More: the rarer ones go on a page
 * ([SETTINGS_PAGES]). Fewer, in a game or on a device without its rows: it joins the group in [SETTINGS_SMALL_JOINS]. */
const val MIN_GROUP_ROWS = 3
const val MAX_GROUP_ROWS = 7

/** Where a group with fewer than [MIN_GROUP_ROWS] rows goes: the first of these on the screen with room for it. */
private val SETTINGS_SMALL_JOINS = mapOf(
    "MAKEOVER" to listOf("GAMEPLAY", "LOOK"), "SOUND" to listOf("FF / SPEED"), "GAMEPLAY" to listOf("FF / SPEED"),
    "GAME SCREEN" to listOf("SCREENS", "ON THE GAME"), "ON THE GAME" to listOf("GAME SCREEN", "SCREENS"),
    "SCREENS" to listOf("GAME SCREEN", "ON THE GAME"), "DS" to listOf("SCREENS", "GAME SCREEN"),
    "ACHIEVEMENTS" to listOf("COMPANION"), "COMPANION" to listOf("ACHIEVEMENTS"), "LIBRARY" to listOf("APP"),
)

/** AUTO ZOOM's grey line, on both screens: it opens a page with a row for each kind of screen. */
const val AUTO_ZOOM_SAYS = "What text, menus and battles do with your zoom"

/** The pages a HOME row opens instead of rows of its own (the user's call, 2026-11-19), with their rows in order. */
const val BATTLE_PAGE = "BATTLE"
const val QOL_PAGE = "QUALITY OF LIFE"
const val EXPAND_PAGE = "EXPAND OPTIONS"
const val FOLD_PAGE = "ROTATION AND FOLD"
const val DS_PAGE = "DS PERFORMANCE"
const val TEXT_PAGE = "TEXT OPTIONS"
const val LOOK_PAGE = "LOOK OPTIONS"
const val MAP_PAGE = "MAP AND GUIDE"
const val GAME_LIST_PAGE = "GAME LIST"
const val APP_PAGE = "APP OPTIONS"
val SETTINGS_PAGES: Map<String, List<String>> = mapOf(
    BATTLE_PAGE to listOf(
        "BATTLE INFO", "BATTLE HINTS", "BATTLE VIEW", "BATTLE STYLE", "ONE-TAP MOVES", "BATTLE COACH", "HINTS ON GAME", "LAST BALL", "FOE IVS", "BATTLE FOCUS",
    ),
    // GAMEPLAY's helpers (the user's call, 2026-11-22: a page of their own, not a long run of switches on HOME). A new
    // helper of that kind goes here.
    QOL_PAGE to listOf(
        "WILD ENCOUNTERS", "INSTANT TEXT", "AUTO-RUN", "RUN INDOORS", "RUNNING SHOES", "AUTO REFILL", "REUSABLE TMS", "NO HMS NEEDED",
        "EXP SHARE", "LEVEL CAP", "LEVEL UP ALL", "TRADE EVOS", "QUICK HATCH", "WILD PIN", "OTHER VERSION", "SHINY ODDS", "SHINY ALERT", "UNCAUGHT ALERT", "ALWAYS CATCH", "EASY FISHING", "MIRAGE ISLAND", "SKIP NICKNAMES", "BOSS RETRY", "UNDO TURN", "LOW HP BEEP",
        "FIELD POISON", "GAME CLOCK", "SET CLOCK", "SEASON",
    ),
    // The rarer rows of a group that would pass MAX_GROUP_ROWS (2026-12-24).
    EXPAND_PAGE to listOf("AUTO ZOOM IN", "AUTO ZOOM", "EXPAND MENUS", "LOOK AROUND"),
    FOLD_PAGE to listOf("ROTATION", "FOLD LAYOUT", "TABLETOP CONTROLS"),
    DS_PAGE to listOf("DS RESOLUTION", "3DS RESOLUTION", "DS CPU BOOST", "DS 60 FPS", "DS CORE", "3DS CORE"),
    TEXT_PAGE to listOf("FONT TYPE", "FONT SIZE", "TEXT SHADOWS"),
    LOOK_PAGE to listOf(
        "MY LOOK", "IN GAME", "COMPANION BACKGROUND", "POKéMON PICTURES", "MENU BAR", "MENU BAR SIZE", "HIGH CONTRAST", "REDUCE MOTION", "DESCRIPTIONS", "GROUP TABS",
    ),
    MAP_PAGE to listOf("MAP OPENS ON", "MAP ITEMS", "GUIDE HINTS"),
    GAME_LIST_PAGE to listOf("GAME NAMES", "GAME PATHS", "SUPPORTED ONLY", "HIDDEN GAMES"),
    APP_PAGE to listOf("SETTINGS FILE", "RUN SETUP", "TIPS", "CRASH REPORTS", "DETAILED LOG", "LICENSES"),
)

/** The grey line under the row that opens a page. */
private val SETTINGS_PAGE_SAYS = mapOf(
    BATTLE_PAGE to "How the BATTLE tab helps you",
    QOL_PAGE to "Helpers that save you time",
    EXPAND_PAGE to "Zooming by itself, menus, looking around",
    FOLD_PAGE to "Turning the screen, and folding devices",
    DS_PAGE to "Resolution, frame rate and core",
    TEXT_PAGE to "The app's font, its size and its shadows",
    LOOK_PAGE to "Your own look, backgrounds, the menu bar",
    MAP_PAGE to "How the map opens, and the guide's hints",
    GAME_LIST_PAGE to "Names, paths and which games show",
    APP_PAGE to "Settings file, setup, reports, licenses",
)

/**
 * The group tabs: groups that share one (the user's call: GAMEPLAY and GAME SCREEN under GAMEPLAY), each group
 * keeping its own title in the list. A group not here is its own tab.
 */
val SETTINGS_TABS: Map<String, String> = mapOf(
    "GAME SCREEN" to "GAMEPLAY",
    "ON THE GAME" to "SCREENS", "DS" to "SCREENS",
    "ACHIEVEMENTS" to "COMPANION",
)

/** A QUALITY OF LIFE row's value with its helper not in use (the game's own way); anything else counts as on. The rest: OFF. */
val QOL_UNUSED = mapOf(
    "WILD ENCOUNTERS" to "ON", "LOW HP BEEP" to "ON", "FIELD POISON" to "ON", "SHINY ODDS" to "NORMAL",
    "GAME CLOCK" to "REAL", "SEASON" to "REAL",
)

/** QUALITY OF LIFE rows never counted as on: WILD PIN's switch only shows or hides the PINs (ON or OFF, the game plays its
 * own way); the game changes only while a pin is in, for one encounter, which isn't a helper left on. */
val QOL_UNCOUNTED = setOf("WILD PIN")

/** Whether [row] counts in QUALITY OF LIFE's "N ON": a helper in use, anything but its game's-own value ([QOL_UNUSED];
 * OFF for the rest), N/A and [QOL_UNCOUNTED] not counted. */
fun qolInUse(row: SettingRow): Boolean =
    row.enabled && row.value != null && row.value != tk("N/A") && row.label !in QOL_UNCOUNTED &&
        row.value != tk(QOL_UNUSED[row.label] ?: "OFF")

/** [rows]' rows on [page] ([SETTINGS_PAGES]), in the page's order. */
fun settingsPageRows(rows: List<SettingRow>, page: String): List<SettingRow> {
    val labels = SETTINGS_PAGES[page].orEmpty()
    return rows.filter { !it.header && it.label in labels }.sortedBy { labels.indexOf(it.label) }
}

/** Every group's place: [SETTINGS_GROUPS]' order, with MAKEOVER (the companion's featured group) first. */
val SETTINGS_GROUP_ORDER: List<String> = listOf("GAME", "MAKEOVER") + SETTINGS_GROUPS.map { it.first }

/** Where an old group's unlisted rows go. */
val SETTINGS_GROUP_MOVES = mapOf("SCREEN" to "GAME SCREEN", "ONLINE" to "ACHIEVEMENTS")

/**
 * [rows] (group titles and their rows, as a screen builds them) placed in [SETTINGS_GROUPS]: the rows before the first
 * title stay first unless they're listed, each group gets its listed rows in its order and then the others it took in,
 * empty groups are left out and small ones join another ([SETTINGS_SMALL_JOINS]). A group's own title row is kept where it
 * had one. With [openPage], a page's rows ([SETTINGS_PAGES]) leave the list for one row that opens them.
 */
fun regroupSettings(rows: List<SettingRow>, openPage: ((String) -> Unit)? = null): List<SettingRow> {
    val all = rows.filter { !it.header }.map { it.label }.toSet()
    val home = HashMap<String, String>()
    for ((group, labels) in SETTINGS_GROUPS) labels.forEach { home[it] = group }
    val pageGroup = SETTINGS_PAGES.keys.associateWith { home[it] ?: "GAMEPLAY" }
    val open = if (openPage == null) emptySet() else SETTINGS_PAGES.filter { (page, labels) ->
        val members = labels.count { it in all }
        // A page of one row is that row; and a page isn't worth it where it would leave its group too small.
        val group = SETTINGS_GROUPS.first { it.first == pageGroup[page] }.second
        val onHome = group.sumOf { l -> (SETTINGS_PAGES[l]?.count { it in all }?.coerceAtMost(1) ?: 0) + if (l in all) 1 else 0 }
        members > 0 && (page == QOL_PAGE || page == BATTLE_PAGE || members > 1 && onHome >= MIN_GROUP_ROWS)
    }.keys
    for ((page, labels) in SETTINGS_PAGES) if (page !in open) labels.forEach { home[it] = pageGroup.getValue(page) }
    val paged = open.associateWith { settingsPageRows(rows, it) }
    val inPages = paged.values.flatten().toSet()
    val openers = paged.map { (page, members) ->
        SettingRow(
            tk(page), if (page == QOL_PAGE) tr("{0} ON", members.count(::qolInUse)) else null, opensPage = true,
            labelBadge = members.firstNotNullOfOrNull { it.labelBadge?.takeIf { b -> b == tk("NEW") } },
            subtitle = SETTINGS_PAGE_SAYS[page],
        ) { openPage?.invoke(page) }
    }
    val lead = rows.takeWhile { !it.header }
    val titles = HashMap<String, SettingRow>()
    val placed = LinkedHashMap<String, MutableList<SettingRow>>()
    val out = mutableListOf<SettingRow>()
    var group: String? = null
    for (row in rows + openers) {
        if (row.header) { group = row.label; titles[row.label] = row; continue }
        if (row in inPages) continue
        val to = home[row.label] ?: group?.let { SETTINGS_GROUP_MOVES[it] ?: it }
        if (to == null) { if (row in lead) out += row; continue }
        placed.getOrPut(to) { mutableListOf() } += row
    }
    for ((small, into) in SETTINGS_SMALL_JOINS) {
        val members = placed[small] ?: continue
        if (members.size >= MIN_GROUP_ROWS) continue
        val there = into.firstNotNullOfOrNull { g -> placed[g]?.takeIf { it.size + members.size <= MAX_GROUP_ROWS } } ?: continue
        there += members
        placed.remove(small)
    }
    // A page's rows that stay in the list stand where its row would.
    val place = HashMap<String, Int>()
    for ((_, labels) in SETTINGS_GROUPS) {
        var n = 0
        for (l in labels) { place[l] = n++; SETTINGS_PAGES[l]?.forEach { place[it] = n++ } }
    }
    val order = SETTINGS_GROUP_ORDER + placed.keys.filter { it !in SETTINGS_GROUP_ORDER }
    for (name in order) {
        val members = placed[name]?.takeIf { it.isNotEmpty() } ?: continue
        val own = SETTINGS_GROUPS.firstOrNull { it.first == name }?.second.orEmpty()
        fun mine(r: SettingRow) = r.label in own || own.any { SETTINGS_PAGES[it]?.contains(r.label) == true }
        out += titles[name] ?: groupTitle(name)
        // Its own rows, then the ones it took in.
        out += members.sortedBy { r -> if (mine(r)) place[r.label] ?: 0 else Int.MAX_VALUE }
    }
    return out
}

/** A group's title row in [GroupedRows]. */
fun groupTitle(label: String, requiresGameSupport: Boolean = false) =
    SettingRow(label, null, header = true, requiresGameSupport = requiresGameSupport) {}

/** A group's title that stands out from the others (MAKEOVER, the user's call): a framed blue band with gold stars and
 * [tagline] under the title. */
fun featuredGroupTitle(label: String, tagline: String, requiresGameSupport: Boolean = false) =
    SettingRow(label, null, header = true, subtitle = tagline, featured = true, requiresGameSupport = requiresGameSupport) {}

/**
 * A settings list in groups, shared by both screens' SETTINGS: group titles (red, like
 * the bag's pocket names) over [OptionLine] rows, one column at the normal text size
 * (big touch targets), scrolling when it outgrows the window, then [footer]. [onClick]
 * gets the row's index in [rows]; [cursor] is the white row (-1: none). [scroll] is hoisted
 * by a list that sub-pages / pick-lists replace, so coming back keeps its place.
 */
@Composable
fun GroupedRows(
    rows: List<SettingRow>,
    m: GbaTextMetrics,
    cursor: Int,
    onClick: (Int) -> Unit,
    scroll: ScrollState = rememberScrollState(),
    /** The label column's share of a row (with its subtitle); TWEAKS' ON / OFF need little room. */
    labelWeight: Float = 0.58f,
    /** A row scrolled into view once, then [onRevealed] (SWAP SCREENS, after the swap rebuilt the page); -1 = none. */
    reveal: Int = -1,
    onRevealed: () -> Unit = {},
    /** Given to the first row (not a group title): where D-pad focus starts. */
    firstRowFocus: androidx.compose.ui.focus.FocusRequester? = null,
    /** Row i took the D-pad's focus: the cursor follows it, so only one row is white. */
    onFocused: ((Int) -> Unit)? = null,
    /** A column of the group titles on the left ([GroupTabs]) where the window is wide enough: a tap scrolls the list
     * to that group. For a long list (SETTINGS' home pages); it's still one list. */
    groupTabs: Boolean = false,
    /** [groupTabs]' list position, hoisted like [scroll] so a sub-page's BACK returns to the same rows (else its own). */
    lazy: androidx.compose.foundation.lazy.LazyListState? = null,
    footer: @Composable () -> Unit = {},
) {
    // A home page ([groupTabs]: SETTINGS' long lists) is lazy: only the rows on screen are composed. Composing all of them
    // (a hundred rows, each a few texts) held the UI thread ~385 ms each time the companion's SETTINGS tab opened on the
    // Retroid Pocket Classic (2026-11-22), whose firmware leaves every app interpreted.
    val ownLazy = androidx.compose.foundation.lazy.rememberLazyListState()
    val list = if (groupTabs && SettingsLook.lazyHome) lazy ?: ownLazy else null
    val groups = if (groupTabs && SettingsLook.tabs) rows.indices.filter { rows[it].header } else emptyList()
    // Inside [RailedWindow] the list draws the window itself, so the group tabs can stay out of it.
    val railed = LocalRailedWindow.current
    @Composable fun Card(tabs: Boolean = false, content: @Composable () -> Unit) {
        if (railed) androidx.compose.runtime.CompositionLocalProvider(LocalTabsBeside provides tabs) {
            OptionListWindow(m, Modifier.fillMaxSize(), content = content)
        } else content()
    }
    // Each row's focus, for a group tab's tap: the next D-pad press lands on the group's first row ([FocusJump]).
    val jump = remember(rows.size) { RowJump(rows.size) }
    if (groups.size < MIN_GROUP_TABS) {
        Card { GroupedRowsList(rows, m, cursor, onClick, scroll, list, labelWeight, reveal, onRevealed, firstRowFocus, onFocused, null, footer, jump) }
        return
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth < GROUP_TABS_MIN_WIDTH || maxWidth < maxHeight) {
            Card { GroupedRowsList(rows, m, cursor, onClick, scroll, list, labelWeight, reveal, onRevealed, firstRowFocus, onFocused, null, footer, jump) }
            return@BoxWithConstraints
        }
        // Each group title's top in the list (content pixels), as laid out.
        val tops = remember { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
        // The row the player last moved to (the D-pad's focus, the cursor): its group's tab lights, even while the
        // scroll still shows the group before at the top (DOWN from a group's last row onto the next group's first).
        var follow by remember { mutableStateOf(-1) }
        // The cursor it opened on doesn't count: the list may have been dragged away from it before.
        var opened by remember { mutableStateOf(false) }
        LaunchedEffect(cursor) {
            if (opened && cursor >= 0) follow = cursor
            opened = true
        }
        val focused: (Int) -> Unit = { i -> follow = i; onFocused?.invoke(i) }
        val railHeight = maxHeight
        // A tab tapped: its group's first row takes the cursor (the D-pad's focus), and the next D-pad press stays on it
        // rather than moving past it (the user's call: as a tab switch starts on the page's first item elsewhere).
        val jump = remember(rows.size) { RowJump(rows.size) }
        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
            GroupTabs(rows, groups, tops, scroll, list, follow, m, outside = railed, height = railHeight) { g ->
                // The group's first row takes the next D-pad press (the user's call: not GAMES, or wherever it was).
                val first = (g + 1 until rows.size).firstOrNull { !rows[it].header } ?: return@GroupTabs
                FocusJump.target = jump.requesters[first]
            }
            androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxSize()) {
                Card(tabs = true) { GroupedRowsList(rows, m, cursor, onClick, scroll, list, labelWeight, reveal, onRevealed, firstRowFocus, focused, tops.takeIf { list == null }, footer, jump) }
            }
        }
    }
}

/** [GroupedRows] is inside a [RailedWindow]. */
private val LocalRailedWindow = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * The window round a settings page. With [rail] it's left to the [GroupedRows] inside, which draws it round the list alone, the
 * group tabs on the page's backdrop beside it (the user's call: buttons, not part of the card); any other page, a plain
 * [OptionListWindow].
 */
@Composable
fun RailedWindow(m: GbaTextMetrics, modifier: Modifier, rail: Boolean, content: @Composable () -> Unit) {
    if (!rail) return OptionListWindow(m, modifier, content = content)
    androidx.compose.foundation.layout.Box(modifier) {
        androidx.compose.runtime.CompositionLocalProvider(LocalRailedWindow provides true, content = content)
    }
}

/** [GroupedRows]' tabs need this many groups, and a window this wide (and wider than tall). */
private const val MIN_GROUP_TABS = 3
private val GROUP_TABS_MIN_WIDTH = 400.dp

/**
 * [GroupedRows]' group tabs: the group titles down the window's left edge, the one the list is showing lit like a
 * selected tab; a tap scrolls the list to that group. Touch only (the D-pad walks the rows). The group of the row the
 * player last moved to ([follow]) or the tab last tapped stays lit until the list is dragged; then the group at the top
 * decides (at the list's very end, the last).
 */
@Composable
private fun GroupTabs(
    rows: List<SettingRow>,
    groups: List<Int>,
    tops: Map<Int, Int>,
    scroll: ScrollState,
    /** A lazy list's position: then the groups are found by item, not by [tops] / [scroll]. */
    lazy: androidx.compose.foundation.lazy.LazyListState?,
    follow: Int,
    m: GbaTextMetrics,
    /** Beside the window ([RailedWindow]), not in it. */
    outside: Boolean = false,
    /** The rail's height: beside the window, the tabs share it out. */
    height: androidx.compose.ui.unit.Dp? = null,
    /** A tab was picked (tapped, or L / R): its group title's index. */
    onPicked: (Int) -> Unit = {},
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var picked by remember { mutableStateOf(-1) }
    // A row moved to: its group, wherever the scroll left the group titles.
    LaunchedEffect(follow) { if (follow >= 0) groups.lastOrNull { it <= follow }?.let { picked = it } }
    // Dragging the list hands the choice back to the scroll.
    LaunchedEffect(scroll, lazy) {
        (lazy?.interactionSource ?: scroll.interactionSource).interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) picked = -1
        }
    }
    val slack = with(androidx.compose.ui.platform.LocalDensity.current) { (m.u * 4).roundToPx() }
    // The group whose title has reached the top (within [slack]); at the very end the last group is on screen whatever
    // reached the top. Derived, so scrolling within a group doesn't compose the rail again.
    val shown by remember(groups, lazy, slack) {
        androidx.compose.runtime.derivedStateOf {
            if (lazy != null) {
                val info = lazy.layoutInfo
                val first = lazy.firstVisibleItemIndex
                if (lazy.canScrollBackward && !lazy.canScrollForward) groups.last()
                else groups.lastOrNull { g -> g < first || info.visibleItemsInfo.any { it.index == g && it.offset - info.viewportStartOffset <= slack } }
                    ?: groups.first()
            } else {
                if (scroll.maxValue > 0 && scroll.value >= scroll.maxValue - 1) groups.last()
                else groups.lastOrNull { (tops[it] ?: Int.MAX_VALUE) <= scroll.value + slack } ?: groups.first()
            }
        }
    }
    val current = picked.takeIf { it >= 0 } ?: shown
    // Groups that share a tab ([SETTINGS_TABS]): the tab's name, and the first of its groups in a row.
    fun tabOf(g: Int) = rows[g].label.let { SETTINGS_TABS[it] ?: it }
    val tabs = groups.filterIndexed { i, g -> i == 0 || tabOf(groups[i - 1]) != tabOf(g) }
    val currentTab = tabs.lastOrNull { it <= current } ?: tabs.first()
    fun pick(i: Int) {
        val g = tabs[i]
        picked = g
        onPicked(g)
        if (lazy != null) {
            scope.launch { lazy.animateScrollToItem(g) }
            return
        }
        val top = tops[g] ?: return
        scope.launch { scroll.animateScrollTo(top.coerceAtMost(scroll.maxValue)) }
    }
    // L / R: the tab before / after the open one, as if tapped ([GroupStep]; the top-screen Settings hands them over).
    val stepNow by androidx.compose.runtime.rememberUpdatedState({ delta: Int ->
        val i = (tabs.indexOf(currentTab) + delta).coerceIn(0, tabs.lastIndex)
        if (i != tabs.indexOf(currentTab)) pick(i)
        true
    })
    val holder = LocalGroupStep.current
    if (holder != null) androidx.compose.runtime.DisposableEffect(holder) {
        val step: (Int) -> Boolean = { stepNow(it) }
        holder.step = step
        onDispose { if (holder.step === step) holder.step = null }
    }
    // The app's own Settings: a size up, for a finger on a handheld (the user's call on the Retroid Pocket 6, 2026-12-20).
    val large = outside && !OptionColors.inGame && !LocalShortScreen.current
    TabRail(tabs.map { tr(tabOf(it)) }, tabs.indexOf(currentTab), m, outside, height.takeIf { outside }, textScale = if (large) 1.25f else 1f) { pick(it) }
}

/**
 * Where the next D-pad press puts the focus: a tap (a group tab, a pick-list opened by touch) parks the row it should
 * land on here, since a focus asked for in touch mode doesn't take; the screen's key handler takes it, leaves touch mode
 * and focuses it, and that press is spent on it (SettingsActivity, LibraryActivity, the companion's window).
 */
object FocusJump {
    @kotlin.concurrent.Volatile var target: androidx.compose.ui.focus.FocusRequester? = null
    /** The thing last tapped ([soundClickable]): the next D-pad press moves on from it (the user's call, 2026-11-22: not
     * from wherever the D-pad left off before the taps). */
    @kotlin.concurrent.Volatile var from: androidx.compose.ui.focus.FocusRequester? = null
    fun take(): androidx.compose.ui.focus.FocusRequester? = target.also { target = null; if (it != null) from = null }
    fun takeFrom(): androidx.compose.ui.focus.FocusRequester? = from.also { from = null }
}

/** A focus for each of a [GroupedRows] list's rows ([FocusJump]). */
private class RowJump(size: Int) { val requesters = List(size) { androidx.compose.ui.focus.FocusRequester() } }

/** L / R's way to [GroupedRows]' group tabs: a screen that provides one ([LocalGroupStep]) calls [step] (-1 / +1). */
class GroupStep { var step: ((Int) -> Boolean)? = null }

/** The host's [GroupStep] (the top screen's Settings; none in the companion, whose L / R step its own tabs). */
val LocalGroupStep = androidx.compose.runtime.staticCompositionLocalOf<GroupStep?> { null }

/**
 * Tabs down a window's left edge, [selected] lit like the tab bar's chosen chip, a dashed rule between them and the page:
 * [GroupedRows]' group tabs, and pages split into panes (CO-OP's PAIR). [labels] are drawn as given (translated).
 */
@Composable
fun TabRail(
    labels: List<String>, selected: Int, m: GbaTextMetrics,
    /** Beside a window rather than in one: no rule, no room for a frame. */
    outside: Boolean = false,
    /** The height to fill (SETTINGS' rail beside its window, the user's call): the tabs stretch to share it out where they fit,
     * else they keep their own height and the rail scrolls. */
    fill: androidx.compose.ui.unit.Dp? = null,
    /** D-pad stops that pick their tab on focus (GUIDE's pages); SETTINGS' are touch only. */
    focusable: Boolean = false,
    /** The tabs' text size against a GBA pixel. */
    textScale: Float = 1f,
    onSelect: (Int) -> Unit,
) { KeepCaps {
    val small = rememberGbaTextMetrics(textScale)
    // A MENU STYLE: folder tabs on the window's left side, a little apart (the user's call, 2026-12-20), the open one running into the window (MODERN: its own
    // smooth folder tabs, square where they meet the window, a hair apart).
    val folder = outside && OptionColors.joined
    val buttons = modernButtons
    val gap = if (buttons) 5.dp else if (folder) (if (cutBoxes) m.u * 2 else 0.dp) else m.u * if (fill != null) 3 else 2
    // MODERN's tabs are buttons apart from the window, with room for the last one's shadow.
    val foot = if (buttons) 2.dp else 0.dp
    val tabMin = (fill?.let { ((it - foot - gap * (labels.size - 1)) / labels.size.coerceAtLeast(1)) } ?: 0.dp)
        // A size up ([textScale]): tall enough for a finger, the rail scrolling where they don't all fit.
        .let { if (buttons && outside && textScale > 1f) maxOf(it, 38.dp) else it }
        // Whole screen pixels, rounded down: rounded up, the tabs came out a pixel or two taller than the window together,
        // and the last one lost its bottom line. What's left over goes to the last.
        .let { with(androidx.compose.ui.platform.LocalDensity.current) { kotlin.math.floor(it.toPx()).toDp() } }
    val wholeGap = with(androidx.compose.ui.platform.LocalDensity.current) { gap.roundToPx().toDp() }
    val lastMin = if (fill == null || !folder) tabMin else maxOf(tabMin, fill - foot - (tabMin + wholeGap) * (labels.size - 1))
    // The open tab stays in sight where the rail scrolls: L2 / R2 and the list's own scrolling reach tabs past its end.
    val railScroll = rememberScrollState()
    var view by remember { mutableStateOf(0) }
    val spans = remember(labels.size) { arrayOfNulls<androidx.compose.ui.geometry.Rect>(labels.size) }
    val room = with(androidx.compose.ui.platform.LocalDensity.current) { (gap + foot).toPx() }
    LaunchedEffect(selected, railScroll.maxValue, view) {
        val tab = spans.getOrNull(selected) ?: return@LaunchedEffect
        if (view <= 0 || railScroll.maxValue == 0) return@LaunchedEffect
        // With a piece of the next tab, so it shows there is one.
        val top = tab.top - tab.height / 2 - room
        val bottom = tab.bottom + tab.height / 2 + room - view
        val to = if (railScroll.value > top) top else if (railScroll.value < bottom) bottom else return@LaunchedEffect
        railScroll.animateScrollTo(to.toInt().coerceIn(0, railScroll.maxValue))
    }
    androidx.compose.foundation.layout.Column(
        Modifier
            .then(if (folder) Modifier.zIndex(1f) else Modifier)
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .fillMaxHeight()
            .drawBehind {
                if (outside) return@drawBehind
                // A dashed rule between the tabs and the list, like the rows' dividers.
                val px = m.u.toPx()
                var y = 4 * px
                while (y < size.height - 4 * px) {
                    drawRect(OptionColors.divider, androidx.compose.ui.geometry.Offset(size.width - px, y), androidx.compose.ui.geometry.Size(px, 2 * px))
                    y += 4 * px
                }
            }
            .onSizeChanged { view = it.height }
            .then(if (outside) Modifier.fadedEnds(railScroll, vertical = true) else Modifier)
            .verticalScroll(railScroll)
            .then(
                if (buttons && outside) Modifier.padding(end = 8.dp, bottom = foot)
                else if (buttons) Modifier.padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                else if (folder) Modifier
                else if (outside) Modifier.padding(end = m.u * 4)
                else Modifier.padding(start = m.u * 4, end = m.u * 6, top = m.u * 4, bottom = m.u * 4),
            ),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(wholeGap),
    ) {
        labels.forEachIndexed { i, label ->
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().onPlaced { at ->
                val y = at.positionInParent().y
                spans[i] = androidx.compose.ui.geometry.Rect(0f, y, at.size.width.toFloat(), y + at.size.height)
            }) {
                if (buttons) ModernGroupTab(label, i == selected, small, tabMin, focusable) { onSelect(i) }
                else if (folder) FolderTab(label, i == selected, small, if (i == labels.lastIndex) lastMin else tabMin, focusable) { onSelect(i) }
                else GroupTab(label, i == selected, small, tabMin) { onSelect(i) }
            }
        }
    }
}}

/** Explanatory text in its own small window, above a page's list (top-screen Settings' pages). */
@Composable
fun PageHint(text: String, m: GbaTextMetrics, small: GbaTextMetrics) {
    OptionListWindow(m, Modifier.fillMaxWidth().padding(bottom = m.u * 4)) {
        GbaText(
            text, OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
            modifier = Modifier.padding(horizontal = m.u * 6, vertical = m.u * 2),
        )
    }
}

/**
 * [TabRail]'s tab under a MENU STYLE: the window's own frame layers round its left, top and bottom, open on the right. The
 * open one is the window's paper and runs over the window's left frame, so the two read as one; the others are the
 * style's section colour.
 */
@Composable
private fun FolderTab(
    label: String, selected: Boolean, m: GbaTextMetrics, minHeight: androidx.compose.ui.unit.Dp, focusable: Boolean, onClick: () -> Unit,
) { KeepCaps {
    val u = m.u
    val style = OptionColors.style ?: return@KeepCaps GroupTab(label, selected, m, minHeight, onClick)
    val layers = OptionColors.listLayers
    val frame = layers.sumOf { it.second }
    // The open tab solid in the header's colour (the user's call, 2026-11-19), the others the section bands' lighter one.
    val fill = if (selected) OptionColors.headerFill else if (OptionColors.contrast) OptionColors.listFill else androidx.compose.ui.graphics.lerp(OptionColors.listFill, OptionColors.tint(style.sectionFill), 0.35f)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused && !selected) onClick() }
    androidx.compose.foundation.layout.Box(
        contentAlignment = androidx.compose.ui.Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .drawBehind {
                val px = u.toPx()
                if (cutBoxes) { drawCutPanel(fill, px, openRight = true); return@drawBehind }
                val reach = if (selected) frame * px else 0f
                val radius = 3 * px
                // Run past the right edge (no right-hand frame), cut where the tab meets the window, or past its frame.
                clipRect(right = size.width + reach) {
                    var inset = 0f
                    var r = radius
                    val w = size.width + reach + radius + frame * px
                    for ((color, width) in layers) {
                        drawPixelRoundRect(color, androidx.compose.ui.geometry.Offset(inset, inset), androidx.compose.ui.geometry.Size(w - 2 * inset, size.height - 2 * inset), r.coerceAtLeast(0f), px)
                        inset += width * px
                        r -= width * px
                    }
                    drawPixelRoundRect(fill, androidx.compose.ui.geometry.Offset(inset, inset), androidx.compose.ui.geometry.Size(w - 2 * inset, size.height - 2 * inset), r.coerceAtLeast(0f), px)
                }
            }
            .focusProperties { canFocus = focusable }
            .soundClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = u * (frame + 4), end = u * 6, top = u * (frame + 1), bottom = u * (frame + 1)),
    ) {
        if (selected) GbaText(label, OptionColors.headerText, OptionColors.headerShadow, m, bold = gameBoldLabels())
        else GbaText(label, OptionColors.label, OptionColors.labelShadow, m, bold = gameBoldLabels())
    }
}}

/** VIEW MODERN's [TabRail] tab: a button beside the window, the open one solid, the others light. */
@Composable
private fun ModernGroupTab(
    label: String, selected: Boolean, m: GbaTextMetrics, minHeight: androidx.compose.ui.unit.Dp, focusable: Boolean, onClick: () -> Unit,
) {
    val u = m.u
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused && !selected && focusable) onClick() }
    val corner = 14.dp
    androidx.compose.foundation.layout.Box(
        contentAlignment = androidx.compose.ui.Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .gbaFocusRing(focused, androidx.compose.foundation.shape.RoundedCornerShape(corner))
            .drawBehind { modernButton(ModernButtons.accent.takeIf { selected }, corner = corner) }
            .focusProperties { canFocus = focusable }
            .soundClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 12.dp, end = 12.dp, top = u * 4, bottom = u * 4 + ModernButtons.lift),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalButtonText provides true) {
            GbaText(label, if (selected) Color.White else ModernButtons.text, Color.Transparent, m.forButton())
        }
    }
}

/** One of [TabRail]'s tabs: a tab chip's frame (white with a red label when [selected], like the tab bar's) at the list's
 * smaller text. */
@Composable
private fun GroupTab(
    label: String, selected: Boolean, m: GbaTextMetrics,
    /** At least this tall ([TabRail]'s fill): taller than its label needs where the rail has room. */
    minHeight: androidx.compose.ui.unit.Dp = 0.dp,
    onClick: () -> Unit,
) {
    val u = m.u
    androidx.compose.foundation.layout.Box(
        contentAlignment = androidx.compose.ui.Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .drawBehind {
                val px = u.toPx()
                drawLayeredBox(OptionColors.chipLayers.inPx(px), if (selected) OptionColors.tabSelectedFill else OptionColors.tabIdleFill, radius = 3 * px, twoTone = true)
            }
            .focusProperties { canFocus = false }
            .soundClickable(onClick = onClick)
            .padding(horizontal = u * 6, vertical = u * 4),
    ) {
        GbaText(
            label,
            if (selected) OptionColors.value else OptionColors.label,
            if (selected) OptionColors.valueShadow else OptionColors.labelShadow,
            m, bold = gameBoldLabels(),
        )
    }
}

@Composable
private fun GroupedRowsList(
    rows: List<SettingRow>,
    m: GbaTextMetrics,
    cursor: Int,
    onClick: (Int) -> Unit,
    scroll: ScrollState,
    /** Lazy, at this position ([GroupedRows]' home pages); null = a plain scrolling column (unless it's very long). */
    lazy: androidx.compose.foundation.lazy.LazyListState?,
    labelWeight: Float,
    reveal: Int,
    onRevealed: () -> Unit,
    firstRowFocus: androidx.compose.ui.focus.FocusRequester?,
    onFocused: ((Int) -> Unit)?,
    /** Each group title's top in the list, for [GroupTabs]. */
    tops: MutableMap<Int, Int>?,
    footer: @Composable () -> Unit,
    jump: RowJump? = null,
) {
    val firstRow = rows.indexOfFirst { !it.header }
    // A game font is set larger to match Pixel Operator's letters (Gen 1's 7px capitals): its line is taller for the same
    // letters, so the rows take the GBA games' height instead - the Game Boy games' SETTINGS were a third rows short.
    // Subtitles there are their own (smaller) line; the GBA games keep a full line for theirs.
    val gameScale = com.pokedaisy.app.companion.ui.theme.LocalGameTextScale.current
    val rowHeight = m.rowHeight * 1.2f / gameScale
    val subtitleLine = if (gameScale == 1f) m.lineHeight else subtitleMetrics(m).lineHeight + m.u * 2
    // DESCRIPTIONS hidden ([SettingsLook]): rows go without their grey line.
    val descriptions = SettingsLook.descriptions
    fun subtitleOf(row: SettingRow) = row.subtitle?.takeIf { descriptions || row.alwaysSubtitle }
    fun heightOf(row: SettingRow) = (if (subtitleOf(row) != null) rowHeight + subtitleLine else rowHeight + m.u * ONE_LINE_ROW_EXTRA)
        // A big icon: its size and a few pixels over and under it.
        .let { if (row.iconPixels > 0) maxOf(it, m.u * (row.iconPixels + 8)) else it }
    @Composable fun RowAt(i: Int, row: SettingRow) {
        if (row.header && row.featured) {
            val track = if (tops == null) Modifier else Modifier.onGloballyPositioned { tops[i] = it.positionInParent().y.toInt() }
            FeaturedTitle(row, m, top = if (i == 0) 1 else 6, modifier = track)
        } else if (row.header) {
            val track = if (tops == null) Modifier else Modifier.onGloballyPositioned { tops[i] = it.positionInParent().y.toInt() }
            GroupTitleLine(row.label, m, first = i == 0, modifier = track)
        } else DraggableRow(row.drag, m) { lift, handle -> OptionLine(
                row.label, row.value, selected = i == cursor, m,
                modifier = lift.then(if (i == reveal) Modifier.revealOnce(onRevealed) else Modifier)
                    .then(if (i == firstRow && firstRowFocus != null) Modifier.focusRequester(firstRowFocus) else Modifier)
                    // The companion's window: the D-pad starts on the cursor row.
                    .focusStart(i == cursor)
                    .then(if (jump != null && i < jump.requesters.size) Modifier.focusRequester(jump.requesters[i]) else Modifier),
                // A one-line row's letters sit low in their line (room above the capitals, none under): a little more
                // under them, so the space below matches the space above.
                height = heightOf(row),
                bottomPadding = if (subtitleOf(row) != null) 0.dp else m.u * ONE_LINE_ROW_EXTRA,
                divider = rows.getOrNull(i + 1)?.header == false, labelBadge = row.labelBadge, labelIcon = row.labelIcon,
                labelIconSize = if (row.iconPixels > 0) m.u * row.iconPixels else null,
                valueBadge = row.badge, enabled = row.enabled, subtitle = subtitleOf(row), labelWeight = row.labelWeight ?: labelWeight, labelWraps = row.labelWraps,
                chevron = row.opensPage, slider = row.slider, cursorArrow = true,
                // A menu style's bands: every other row of a group.
                stripe = (i - (rows.subList(0, i).indexOfLast { it.header } + 1)) % 2 == 1,
                onFocus = onFocused?.let { f -> { f(i) } },
                trailing = handle, trailingCells = if (handle != null) DRAG_HANDLE_CELLS else 0,
            ) { onClick(i) } }
    }
    // A list of hundreds (an imported cheat file: RetroArch's Platinum one has 2321) is composed only where it's on
    // screen: all of them at once held the UI thread for seconds, and the app stopped answering (GitHub #786). Its
    // scroll position isn't [scroll]'s, which only SETTINGS' home pages (far shorter) keep.
    if (lazy != null) {
        // The row to reveal may be off screen, so not composed yet: put it on screen, then its revealOnce scrolls its
        // neighbours in with it.
        LaunchedEffect(reveal) {
            if (reveal >= 0 && lazy.layoutInfo.visibleItemsInfo.none { it.index == reveal }) lazy.scrollToItem(reveal)
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = lazy) {
            items(rows.size) { i -> RowAt(i, rows[i]) }
            item { footer() }
        }
        return
    }
    if (rows.size > LAZY_ROWS && tops == null) {
        val long = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = cursor.coerceIn(0, rows.size - 1))
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = long) {
            items(rows.size) { i -> RowAt(i, rows[i]) }
            item { footer() }
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        // A draggable row keeps its own slot as it moves (its drag goes on in it), by its key.
        rows.forEachIndexed { i, row -> androidx.compose.runtime.key(row.drag?.key ?: i) { RowAt(i, row) } }
        footer()
    }
}

/** [PixelIcons.dragHandle]'s width in font pixels. */
private val DRAG_HANDLE_CELLS = PixelIcons.dragHandle.maxOf { it.length }

/**
 * A row with a [RowDrag]: [content] gets the modifier that lifts it while it's dragged and the handle for its right end.
 * Past half a row's height up or down it moves one place ([RowDrag.onMove]); the next move waits for the page built again.
 */
@Composable
private fun DraggableRow(drag: RowDrag?, m: GbaTextMetrics, content: @Composable (Modifier, (@Composable () -> Unit)?) -> Unit) {
    if (drag == null) return content(Modifier, null)
    val current by androidx.compose.runtime.rememberUpdatedState(drag)
    var offset by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var height by remember { mutableStateOf(1) }
    // The place asked for: no second move until the rows say it's there.
    val waiting = remember { intArrayOf(-1) }
    val cell = with(androidx.compose.ui.platform.LocalDensity.current) { m.fontPixel.toDp() }
    val handle: @Composable () -> Unit = {
        androidx.compose.foundation.layout.Box(
            Modifier.testTag("drag-${drag.key}").pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = true; offset = 0f; waiting[0] = -1 },
                    onDragEnd = { dragging = false; offset = 0f },
                    onDragCancel = { dragging = false; offset = 0f },
                ) { change, dy ->
                    change.consume()
                    offset += dy
                    val d = current
                    if (waiting[0] >= 0 && d.index != waiting[0]) return@detectVerticalDragGestures
                    waiting[0] = -1
                    val h = height.toFloat()
                    val to = when {
                        offset > h / 2 && d.index < d.count - 1 -> d.index + 1
                        offset < -h / 2 && d.index > 0 -> d.index - 1
                        else -> return@detectVerticalDragGestures
                    }
                    offset += if (to > d.index) -h else h
                    waiting[0] = to
                    d.onMove(d.index, to)
                }
            }.padding(start = m.u * 6, top = m.u * 3, bottom = m.u * 3),
        ) {
            ShadowedPixelIcon(PixelIcons.dragHandle, OptionColors.label, OptionColors.labelShadow, m, cell = cell)
        }
    }
    content(
        Modifier.onSizeChanged { height = it.height.coerceAtLeast(1) }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = offset },
        handle,
    )
}

/** Past this many rows a [GroupedRows] list is lazy. */
private const val LAZY_ROWS = 100

/** A group's title in a settings list ([groupTitle]'s look, for lists built row by row: GAME BUTTONS). [first] = the
 * list's top line, with less room above it. */
@Composable
fun GroupTitleLine(label: String, m: GbaTextMetrics, first: Boolean, modifier: Modifier = Modifier) {
    val band = OptionColors.groupTitleFill
    val style = OptionColors.style
    if (style != null) return StyledGroupTitle(label, m, first, style, modifier)
    if (band == null) {
        GbaText(
            tr(label), OptionColors.value, OptionColors.valueShadow, m,
            modifier = modifier.padding(start = m.u * 8, top = m.u * (if (first) 1 else 6), bottom = m.u),
        )
    } else {
        // Black text on white rows (Gen 1): the title is a black band, so it can't pass for a row.
        GbaText(
            tr(label), OptionColors.groupTitleText, OptionColors.groupTitleShadow, m,
            modifier = modifier
                .padding(start = m.u * 2, end = m.u * 2, top = m.u * (if (first) 1 else 6), bottom = m.u * 2)
                .fillMaxWidth()
                .drawBehind { drawPixelRoundRect(band, radius = m.u.toPx() * 2, step = m.u.toPx()) }
                .padding(horizontal = m.u * 6, vertical = m.u * 2),
        )
    }
}

/**
 * A group title in a [com.pokedaisy.app.companion.ui.theme.UiStyle] other than CLASSIC: SUMMARY / NOTEBOOK a tab sitting on
 * a rule across the list (the summary's TRAINER MEMO, the bag's pocket tab), DEVICE a band the list's width, CARD a pill.
 */
@Composable
internal fun StyledGroupTitle(
    label: String, m: GbaTextMetrics, first: Boolean, style: com.pokedaisy.app.companion.ui.theme.UiStylePalette, modifier: Modifier,
) { KeepCaps {
    val u = m.u
    val fill = OptionColors.tint(style.sectionFill)
    val small = rememberGbaTextMetrics(1f)
    if (modernView) {
        // A solid band of the accent, the list's width, as RETRO's is (the user's call, 2026-12-20: a pale one was too faint).
        val band = androidx.compose.ui.graphics.lerp(ModernButtons.accent, Color.Black, if (OptionColors.dark) 0.3f else 0f)
        GbaText(tr(label), Color.White, Color.Transparent, small, bold = true,
            modifier = modifier.padding(start = u * 2, end = u * 2, top = u * (if (first) 2 else 10), bottom = u * 3).fillMaxWidth()
                .drawBehind { drawRoundRect(band, cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx())) }
                .padding(horizontal = u * 6, vertical = u * 3))
        return@KeepCaps
    }
    val text = @Composable { mod: Modifier -> GbaText(tr(label), style.sectionText, style.sectionShadow, small, modifier = mod) }
    val top = u * (if (first) 1 else 6)
    // The summary pages' section band, the list's width.
    text(
        modifier.padding(start = u * 2, end = u * 2, top = top, bottom = u * 2).fillMaxWidth()
            .sectionBand(fill, u)
            .padding(horizontal = u * 6, vertical = u * 2),
    )
}}

/** GBA pixels added under a [GroupedRows] row without a subtitle. */
private const val ONE_LINE_ROW_EXTRA = 2

/** [featuredGroupTitle]'s band: the title between two gold stars, its tagline under it, in a field-move blue frame. */
@Composable
private fun FeaturedTitle(row: SettingRow, m: GbaTextMetrics, top: Int, modifier: Modifier = Modifier) {
    val u = m.u
    val small = subtitleMetrics(m)
    Column(
        modifier
            .padding(start = u * 2, end = u * 2, top = u * top, bottom = u * 2)
            .fillMaxWidth()
            .drawBehind {
                val px = u.toPx()
                drawLayeredBox(OptionColors.fieldMoveLayers.inPx(px), OptionColors.featureFill, radius = 3 * px)
            }
            .padding(horizontal = u * 8, vertical = u * 4),
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            ShadowedPixelIcon(PixelIcons.star, OptionColors.favorite, OptionColors.featureShadow, m)
            GbaText(
                tr(row.label), OptionColors.featureText, OptionColors.featureShadow, m,
                modifier = Modifier.padding(horizontal = u * 4),
            )
            ShadowedPixelIcon(PixelIcons.star, OptionColors.favorite, OptionColors.featureShadow, m)
        }
        row.subtitle?.let { GbaText(tr(it), OptionColors.label, OptionColors.labelShadow, small, modifier = Modifier.padding(top = u)) }
    }
}

/** Scrolls this row into view, a row's height of its neighbours with it, once it's laid out; then [done]. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.revealOnce(done: () -> Unit): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(size) {
        // A freshly composed page has no layout yet: bringIntoView then had nothing to scroll to.
        if (size == IntSize.Zero) return@LaunchedEffect
        val h = size.height.toFloat()
        requester.bringIntoView(Rect(0f, -h, size.width.toFloat(), 2 * h))
        done()
    }
    onSizeChanged { size = it }.bringIntoViewRequester(requester)
}

/**
 * How SETTINGS' lists look, on both screens (the two rows at the top of HOME, [settingsLookRows]): the grey description line
 * under a row ([descriptions]; a featured group's tagline stays) and the group tabs beside a long list ([tabs]). Compose
 * state, so a flip redraws both screens; [onChange] keeps them (the app sets it to Prefs at start).
 */
object SettingsLook {
    var descriptions by mutableStateOf(true)
    var tabs by mutableStateOf(true)

    /** SETTINGS' home lists are lazy ([GroupedRows]). ui-preview's shots turn it off: its harness can't scroll a lazy list
     * (its clock never idles for performScrollToNode), and they scroll to rows off screen. The rows look the same either way. */
    var lazyHome = true
    var onChange: ((descriptions: Boolean, tabs: Boolean) -> Unit)? = null

    fun set(descriptions: Boolean = this.descriptions, tabs: Boolean = this.tabs) {
        this.descriptions = descriptions
        this.tabs = tabs
        onChange?.invoke(descriptions, tabs)
    }
}

/** SETTINGS' first two rows, on both screens: DESCRIPTIONS and GROUP TABS ([SettingsLook]). [changed] redraws the page. */
fun settingsLookRows(changed: () -> Unit): List<SettingRow> {
    fun shown(on: Boolean) = if (on) tk("SHOWN") else tk("HIDDEN")
    return listOf(
        SettingRow(
            tk("DESCRIPTIONS"), shown(SettingsLook.descriptions),
            labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SETTINGS_LOOK),
            subtitle = "The grey line under each setting",
        ) { SettingsLook.set(descriptions = !SettingsLook.descriptions); changed() },
        SettingRow(
            tk("GROUP TABS"), shown(SettingsLook.tabs),
            labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SETTINGS_LOOK),
            subtitle = "The group buttons beside this list",
        ) { SettingsLook.set(tabs = !SettingsLook.tabs); changed() },
    )
}

/** The two rows' tag while a DS game runs: the AREA map came to those later. */
private fun dsAreaMapBadge(): String? = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_AREA_MAP)
    ?.takeIf { com.pokedaisy.app.companion.data.activeGame.isDsGame }

/** COMPANION > MAP OPENS ON, on both screens ([AreaMapChoice.mode]): a tap opens [pick], the screen's pick-list of
 *  [MapOpensOn]. */
fun mapOpensOnRow(pick: () -> Unit): SettingRow = SettingRow(
    tk("MAP OPENS ON"), AreaMapChoice.mode.label, subtitle = "The MAP tab's first map in caves, buildings and towns",
    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.MAP_OPENS_ON) ?: dsAreaMapBadge(),
) { pick() }

/** COMPANION > MAP ITEMS, on both screens ([AreaMapChoice.items]): ON shows the item balls and hidden items on the AREA map
 *  and the HUD's minimap; a tap flips it, then [changed] redraws the list. */
fun mapItemsRow(changed: () -> Unit): SettingRow = SettingRow(
    tk("MAP ITEMS"), if (AreaMapChoice.items) tk("ON") else tk("OFF"), subtitle = "Item balls and hidden items on the AREA map",
    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.MAP_ITEMS) ?: dsAreaMapBadge(),
) { AreaMapChoice.pickItems(!AreaMapChoice.items); changed() }

/** COMPANION > GUIDE HINTS, on both screens ([GuideHints]): OFF, a GUIDE entry's first tap shows its answer. */
fun guideHintsRow(changed: () -> Unit): SettingRow = SettingRow(
    tk("GUIDE HINTS"), if (GuideHints.on) tk("ON") else tk("OFF"), subtitle = "A hint first, the answer on the next tap",
    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GUIDE_HINTS),
) { GuideHints.set(!GuideHints.on); changed() }

/**
 * GUIDE HINTS (com.pokedaisy.app.Prefs.guideHints, 1.7.2, a player's ask): ON = hints first, a GUIDE entry's first tap its
 * hint and the next its answer (GuideUiState.tap); OFF = the first tap opens the answer (with the hint), the next closes it.
 * Compose state, loaded at start (SharedStartup) like [SettingsLook].
 */
object GuideHints {
    var on by mutableStateOf(true)
    var onChange: ((Boolean) -> Unit)? = null
    fun set(on: Boolean) {
        this.on = on
        onChange?.invoke(on)
    }
}

/** APP > TIPS, on both screens ([com.pokedaisy.app.companion.FeatureTips]): now and then a card about a feature the
 *  player hasn't found yet. */
fun tipsRow(on: Boolean, badge: String? = null, set: (Boolean) -> Unit): SettingRow = SettingRow(
    tk("TIPS"), if (on) tk("ON") else tk("OFF"), setting = SharedSetting.TIPS, subtitle = "Now and then, a feature you haven't tried yet",
    labelBadge = badge ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.TIPS),
) { set(!on) }

/**
 * SCREEN > VIEW on both screens ([com.pokedaisy.app.companion.ui.theme.AppViews]): RETRO / MODERN, flipped on a tap so the
 * whole app changes at once (both screens: Compose state), the font with it.
 */
fun viewRow(changed: () -> Unit): SettingRow {
    val views = com.pokedaisy.app.companion.ui.theme.AppViews
    // A 3DS game keeps its own smooth look whatever the view: say so where it's up.
    val ownLook = OptionColors.inGame && CompanionSkins.gameSkin.smooth
    return SettingRow(
        tk("VIEW"), views.current.label, setting = com.pokedaisy.app.companion.SharedSetting.VIEW,
        labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.APP_VIEW),
        subtitle = if (ownLook) "This game keeps its own look (IN GAME)" else "The pixel look, or a smooth modern one",
    ) {
        views.set(if (views.modern) com.pokedaisy.app.companion.ui.theme.AppView.RETRO else com.pokedaisy.app.companion.ui.theme.AppView.MODERN)
        changed()
    }
}

/**
 * LOOK > IN GAME on both screens ([CompanionSkins.enabled], Prefs.gameLook; the user's call, 2026-11-20: it replaced VIEW IN
 * GAME and COMPANION LOOK): GAME COLORS = while a game runs, the companion in its colours ([CompanionSkins.gameHue]) and the
 * HUD in its style, a 3DS game in its own look; MY THEME = the companion as the Library looks. VIEW, FONT and DARK MODE apply
 * either way. [changed] redraws the page.
 */
fun inGameRow(changed: () -> Unit): SettingRow = SettingRow(
    tk("IN GAME"), if (CompanionSkins.enabled) tk("GAME COLORS") else tk("MY THEME"), setting = com.pokedaisy.app.companion.SharedSetting.IN_GAME,
    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_LOOK),
    subtitle = "The game's colors while you play, or your theme",
) { CompanionSkins.change(!CompanionSkins.enabled); changed() }

/** THEME is off while a game runs on IN GAME's GAME COLORS ([com.pokedaisy.app.companion.ui.theme.AppColors.theme]): its row
 * greyed out there, saying why (the user's call: it changed little and confused). */
fun themeInGameOff(): Boolean = OptionColors.contrast || OptionColors.inGame && CompanionSkins.enabled

/** THEME's grey line: why it's greyed out in a game ([themeInGameOff]). */
fun themeSubtitle(): String? = if (OptionColors.contrast) "Off while HIGH CONTRAST is on" else if (themeInGameOff()) "Off while you play: IN GAME is on GAME COLORS" else null

/** FONT SIZE > MORE SIZES' value in its slider pop-up: "125%". */
fun fontSizeLabel(): String = "${com.pokedaisy.app.companion.ui.theme.AppFonts.customPercent}%"

/** FONT SIZE > MORE SIZES' slider (both screens): 50% - 200% of MEDIUM in steps of 5, the text resizing as it moves. */
fun fontSizeSlider(changed: () -> Unit = {}) = com.pokedaisy.app.companion.ui.theme.AppFontSize.let { f ->
    SettingSlider(com.pokedaisy.app.companion.ui.theme.AppFonts.customPercent, f.MIN_PERCENT..f.MAX_PERCENT, f.STEP_PERCENT) {
        com.pokedaisy.app.companion.ui.theme.AppFonts.changeCustomPercent(it)
        changed()
    }
}

/** FONT TYPE's pick-list: an option's [com.pokedaisy.app.companion.ui.theme.AppFont] by its label, so it's drawn in itself. */
fun fontOption(label: String): com.pokedaisy.app.companion.ui.theme.FontChoice? =
    com.pokedaisy.app.companion.ui.theme.AppFonts.menu().firstOrNull { it.label == label }

/** THEME's pick-list: a tiny window in the theme's colours before its name - its title band across the top (the windows' band),
 * the page's glow inside, two short lines of text in its value colour; RAINBOW's band, lines in three of its colours. A window
 * rather than stripes: three upright stripes in a circle read as a country's flag (the user's call, 2026-11-28). */
fun themeSwatch(label: String): (@androidx.compose.runtime.Composable () -> Unit)? {
    val spec = (com.pokedaisy.app.companion.ui.theme.APP_THEMES + com.pokedaisy.app.companion.ui.theme.SEASONAL_THEMES +
        com.pokedaisy.app.companion.ui.theme.CustomLook.themes)
        .firstOrNull { it.label == label } ?: return null
    val band: Color
    val page: Color
    val lines: List<Color>
    if (spec.rainbow) {
        band = Color(0xFFE83838)
        page = Color(0xFFF8F8F8)
        lines = listOf(Color(0xFF40B048), Color(0xFF3C88E0))
    } else {
        band = com.pokedaisy.app.companion.ui.theme.themedStylePalette(
            com.pokedaisy.app.companion.ui.theme.UiStyle.SUMMARY_MINT, false, spec.hue, accent = spec.accentHue,
            deepBands = spec.tabLook == com.pokedaisy.app.companion.ui.theme.TabLook.NAV,
        )?.titleFill ?: Color(0xFF3D6FE0)
        page = spec.blobs.firstOrNull() ?: spec.page
        lines = listOf(spec.value, spec.value)
    }
    return { ThemeWindowSwatch(band, page, lines) }
}

/** [themeSwatch]'s drawing: a square window, rounded (pixel-stepped in RETRO, where corners are pixel art). */
@androidx.compose.runtime.Composable
private fun ThemeWindowSwatch(band: Color, page: Color, lines: List<Color>) {
    val modern = modernView
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val d = size.minDimension
        val tl = androidx.compose.ui.geometry.Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val box = androidx.compose.ui.geometry.Size(d, d)
        val radius = d * 0.2f
        val window = if (modern) androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(tl, box), radius, radius))
        } else pixelRoundRectPath(box, radius, gbaPixelPx(), tl)
        fun at(x: Float, y: Float) = tl + androidx.compose.ui.geometry.Offset(d * x, d * y)
        fun sz(w: Float, h: Float) = androidx.compose.ui.geometry.Size(d * w, d * h)
        drawPath(window, page)
        clipPath(window) {
            drawRect(band, at(0f, 0f), sz(1f, 0.3f))
            // Two lines of "text", the second longer, like a label and its value.
            val widths = listOf(0.4f, 0.58f)
            widths.forEachIndexed { i, w ->
                val c = lines[i.coerceAtMost(lines.lastIndex)]
                if (modern) drawRoundRect(c, at(0.18f, 0.46f + i * 0.22f), sz(w, 0.12f),
                    androidx.compose.ui.geometry.CornerRadius(d * 0.06f))
                else drawRect(c, at(0.18f, 0.46f + i * 0.22f), sz(w, 0.12f))
            }
        }
        drawPath(window, Color(0x33000000), style = androidx.compose.ui.graphics.drawscope.Stroke(maxOf(1f, d / 18f)))
    }
}

/** A colour's disc before an option's name (EDIT THEME's ready colours), pixel-stepped in RETRO like [themeSwatch]'s. */
fun colorSwatch(color: Color): @androidx.compose.runtime.Composable () -> Unit = {
    val modern = modernView
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val d = size.minDimension
        val tl = androidx.compose.ui.geometry.Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val box = androidx.compose.ui.geometry.Size(d, d)
        val disc = if (modern) androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(tl, box)) }
        else pixelRoundRectPath(box, d / 2f, gbaPixelPx(), tl)
        drawPath(disc, color)
        drawPath(disc, Color(0x33000000), style = androidx.compose.ui.graphics.drawscope.Stroke(maxOf(1f, d / 18f)))
    }
}

/** FONT's grey line: a Game Boy game draws the pixel fonts in its own letters. */
fun fontSubtitle(): String =
    if (OptionColors.gen1 && com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel)
        "This game draws the pixel fonts in its own letters"
    else "Pixel letters or smooth ones"

/** DISPLAY OPTIONS > CAMERA NOTCH, on both screens (only where the screen has a camera cutout): IGNORE lets the game
 * run under the front camera, AVOID keeps it clear (black margins where the camera is). Flips on a tap. */
fun cameraNotchRow(avoid: Boolean, set: (Boolean) -> Unit): SettingRow = SettingRow(
    tk("CAMERA NOTCH"), if (avoid) tk("AVOID") else tk("IGNORE"), subtitle = "Keep the game clear of the front camera",
    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.CAMERA_NOTCH),
    setting = com.pokedaisy.app.companion.SharedSetting.CAMERA_NOTCH,
) { set(!avoid) }

/** SETTINGS > DETAILED LOG, under SEND A BUG REPORT on both screens ([com.pokedaisy.app.companion.DetailedLog]). */
fun detailedLogRow(): SettingRow {
    val log = com.pokedaisy.app.companion.DetailedLog
    return SettingRow(
        tk("DETAILED LOG"), if (log.on) tk("ON") else tk("OFF"), subtitle = "Notes more of what you do, for bug reports",
        labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DETAILED_LOG),
        setting = com.pokedaisy.app.companion.SharedSetting.DETAILED_LOG,
    ) { log.set(!log.on) }
}

/**
 * DISPLAY OPTIONS > LIGHT COMPANION, on both screens ([com.pokedaisy.app.companion.LightCompanion]): AUTO / ON / OFF
 * from a pick-list ([pick]: title, choices, the current one, what to do with the pick); AUTO's subtitle says what it
 * decided for this device.
 */
fun lightCompanionRow(pick: (String, List<String>, String, (String) -> Unit) -> Unit, set: (com.pokedaisy.app.companion.LightCompanionMode) -> Unit): SettingRow {
    val light = com.pokedaisy.app.companion.LightCompanion
    val modes = com.pokedaisy.app.companion.LightCompanionMode.entries
    val current = light.mode.label
    return SettingRow(
        tk("LIGHT COMPANION"), current,
        labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.LIGHT_COMPANION),
        subtitle = when {
            light.mode != com.pokedaisy.app.companion.LightCompanionMode.AUTO -> "For slow devices: fewer redraws, no animations"
            light.on -> "On: this device needs it"
            else -> "Off: this device keeps up"
        },
    ) { pick(tk("LIGHT COMPANION"), modes.map { it.label }, current) { l -> modes.firstOrNull { it.label == l }?.let(set) } }
}
