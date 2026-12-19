package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.BattleStyle
import com.pokedaisy.app.companion.COMPANION_TABS
import com.pokedaisy.app.companion.DEFAULT_COMPANION_TABS
import com.pokedaisy.app.companion.MAX_BAR_TABS
import com.pokedaisy.app.companion.HomeCard
import com.pokedaisy.app.companion.HomeTab
import com.pokedaisy.app.companion.LibraryLayout
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.AppFont
import com.pokedaisy.app.companion.ui.theme.AppFontSize
import com.pokedaisy.app.companion.ui.theme.AppFonts
import com.pokedaisy.app.companion.ui.theme.AppView
import com.pokedaisy.app.companion.ui.theme.AppViews
import com.pokedaisy.app.companion.ui.theme.CustomFont
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.companion.ui.theme.DarkMode
import com.pokedaisy.app.companion.ui.theme.DarkModeSetting
import com.pokedaisy.app.companion.ui.theme.FontChoice
import com.pokedaisy.app.companion.ui.theme.LookBackground
import com.pokedaisy.app.companion.ui.theme.LookSlot
import com.pokedaisy.app.companion.ui.theme.ThemeFiles
import com.pokedaisy.app.companion.ui.theme.ThemeSpec
import com.pokedaisy.app.companion.ui.theme.MenuBarPlace
import com.pokedaisy.app.companion.ui.theme.MenuBarSize
import com.pokedaisy.app.companion.ui.theme.TabBarPlace
import com.pokedaisy.app.companion.ui.theme.ThemeStore
import com.pokedaisy.app.companion.ui.theme.availableThemes
import com.pokedaisy.app.companion.ui.theme.pickTheme
import com.pokedaisy.app.companion.ui.theme.themeById

/**
 * CUSTOMIZE (docs/plans/customize-wizard.md): 1.7.0's look settings one step at a time, each pick put on at once through the
 * setters the SETTINGS rows use, so both screens (and a preview companion) follow by themselves. The steps and their
 * choices are here; [CustomizeScreen] draws them, [CustomizePreview] the companion beside them, the app's
 * CustomizeActivity hosts both.
 */
enum class WizardStep(
    val title: String, val line: String, val previewTab: String, val focus: WizardFocus, val fields: Set<LookField>,
    /** Only from the library / Settings: what it changes is the top screen's, not the companion's (plan's decision 4). */
    val libraryOnly: Boolean = false,
) {
    VIEW(
        tk("VIEW"), tk("The whole app's look: pixel art, or smooth and round like the newer games."),
        "PARTY", WizardFocus.WHOLE, setOf(LookField.VIEW, LookField.FONT),
    ),
    COLORS(
        tk("COLORS"), tk("A theme colors the app and the companion. DARK MODE dims them for the night."),
        "PARTY", WizardFocus.WHOLE, setOf(LookField.THEME, LookField.DARK, LookField.FONT),
    ),
    IN_GAME(
        tk("IN A GAME"), tk("While you play: the companion in the game's own colors, or in your theme."),
        "PARTY", WizardFocus.WHOLE, setOf(LookField.GAME_COLORS),
    ),
    TEXT(
        tk("TEXT"), tk("The letters everywhere in the app: their font and their size."),
        "PARTY", WizardFocus.WHOLE, setOf(LookField.FONT, LookField.SIZE),
    ),
    PICTURES(
        tk("PICTURES"), tk("A picture of your own behind the companion, and behind the app's screens."),
        "PARTY", WizardFocus.WHOLE, setOf(LookField.BACKGROUND),
    ),
    TAB_BAR(
        tk("TAB BAR"), tk("The companion's tabs: where they sit, how big, names or icons, and which ones."),
        "HOME", WizardFocus.TAB_BAR, setOf(LookField.TAB_BAR),
    ),
    HOME(
        tk("HOME"), tk("The companion's first tab: which cards it shows, and the shortcuts under them."),
        "HOME", WizardFocus.WHOLE, setOf(LookField.HOME),
    ),
    BATTLE(
        tk("BATTLE"), tk("The look of the companion's battle screen. Both work the same way."),
        "BATTLE", WizardFocus.WHOLE, setOf(LookField.BATTLE),
    ),
    LIBRARY(
        tk("LIBRARY"), tk("How the library shows your games, and where its menu bar sits."),
        "HOME", WizardFocus.WHOLE, setOf(LookField.LIBRARY), libraryOnly = true,
    ),
    DONE(tk("ALL SET"), tk("Here's what you changed. KEEP IT, or put everything back."), "HOME", WizardFocus.WHOLE, emptySet());

    /** The preview's summary page for this step: a lot of text to see the font on. */
    val previewMon: Int? get() = if (this == TEXT) 0 else null

    companion object {
        /** The steps for a run from the library ([inGame] false) or over a game. */
        fun forPlace(inGame: Boolean): List<WizardStep> = entries.filter { !(inGame && it.libraryOnly) }
    }
}

/** The part of the preview a step changes: [WHOLE], or a part it's spotlit on ([CustomizePreview]). */
enum class WizardFocus { WHOLE, TAB_BAR }

/** Mystery Dungeon's own tabs: offered only where they're already on (no other game has them). */
private val PMD_ONLY_TABS = setOf("DUNGEON", "JOBS")

/** What a step changes, for [LookSnapshot.restore] (BEFORE, UNDO ALL) and the DONE page's list. */
enum class LookField { VIEW, THEME, DARK, FONT, SIZE, TAB_BAR, GAME_COLORS, BACKGROUND, HOME, BATTLE, LIBRARY }

/** One tile of a step: its [label] (an English table key, translated where drawn), whether it's what's on now, what a tap does. */
class WizardChoice(
    val label: String,
    val isOn: Boolean,
    /** A label drawn in its own letters (FONT TYPE). */
    val font: FontChoice? = null,
    /** What the tile draws above its label; null = the label alone. */
    val art: WizardArt? = null,
    /** A tile that does something (ADD A PICTURE) rather than set a value: never framed, never "on". */
    val action: Boolean = false,
    /** Can't be picked right now (ON THE BAR is full): drawn faded, and a tap shakes it and flashes its question's note
     * instead of picking. */
    val blocked: Boolean = false,
    val pick: () -> Unit,
)

/** A tile's picture. */
sealed interface WizardArt {
    data class View(val view: AppView) : WizardArt
    data class Theme(val label: String) : WizardArt
    data class Dark(val setting: DarkModeSetting) : WizardArt
    data class Font(val font: FontChoice) : WizardArt
    data class Size(val size: AppFontSize) : WizardArt
    data class TabPlace(val place: TabBarPlace) : WizardArt
    data class TabSize(val compact: Boolean) : WizardArt
    data class TabShow(val icons: Boolean, val plain: Boolean) : WizardArt
    data class InGame(val gameColors: Boolean) : WizardArt
    /** A tab's icon (TAB BAR's ON THE BAR), or a HOME shortcut's. */
    data class Tab(val id: String) : WizardArt
    data class Background(val choice: LookBackground, val companion: Boolean) : WizardArt
    data object AddPicture : WizardArt
    data class Home(val card: HomeCard) : WizardArt
    data class Battle(val style: BattleStyle) : WizardArt
    data class Library(val layout: LibraryLayout) : WizardArt
    data class MenuBar(val place: MenuBarPlace, val compact: Boolean) : WizardArt
}

/** A titled row of tiles in a step: THEME and DARK MODE in COLORS. [multi]: each tile on or off by itself (HOME's cards). */
class WizardQuestion(val title: String, val choices: List<WizardChoice>, val multi: Boolean = false, val note: String? = null)

/** The steps' questions and their choices, read fresh from the look as it is now (Compose state: a pick redraws them). */
object WizardChoices {
    /** [step]'s questions; [wizard] gives the settings kept in the app's prefs (HOME, BATTLE, LIBRARY) and where it runs. */
    fun of(step: WizardStep, wizard: CustomizeWizard? = null): List<WizardQuestion> = when (step) {
        WizardStep.VIEW -> listOf(
            WizardQuestion(tk("VIEW"), AppView.entries.map { v ->
                WizardChoice(v.label, AppViews.current == v, art = WizardArt.View(v)) { AppViews.set(v) }
            }),
        )
        WizardStep.COLORS -> listOf(
            WizardQuestion(tk("THEME"), availableThemes().map { t ->
                WizardChoice(t.label, AppColors.chosen.id == t.id, art = WizardArt.Theme(t.label)) { pickTheme(t) }
            }),
            WizardQuestion(tk("DARK MODE"), DarkModeSetting.entries.map { d ->
                WizardChoice(d.label, DarkMode.setting == d, art = WizardArt.Dark(d)) { DarkMode.set(d) }
            }),
        )
        WizardStep.IN_GAME -> listOf(
            WizardQuestion(tk("IN GAME"), listOf(true, false).map { on ->
                WizardChoice(if (on) tk("GAME COLORS") else tk("MY THEME"), CompanionSkins.enabled == on, art = WizardArt.InGame(on)) {
                    CompanionSkins.change(on)
                }
            }),
        )
        WizardStep.TEXT -> listOf(
            WizardQuestion(tk("FONT TYPE"), AppFonts.menu().map { f ->
                WizardChoice(f.label, AppFonts.currentLabel == f.label, font = f, art = WizardArt.Font(f)) { AppFonts.pick(f.label) }
            }),
            // MORE SIZES (a slider) stays on its row in SETTINGS; a player on it sees none of these lit until they pick one.
            WizardQuestion(tk("FONT SIZE"), listOf(AppFontSize.SMALL, AppFontSize.MEDIUM, AppFontSize.LARGE).map { s ->
                WizardChoice(s.label, AppFonts.size == s, art = WizardArt.Size(s)) { AppFonts.changeSize(s) }
            }),
        )
        WizardStep.TAB_BAR -> listOf(
            WizardQuestion(tk("POSITION"), TabBarPlace.entries.map { p ->
                WizardChoice(p.label, CustomLook.tabBarPlace == p, art = WizardArt.TabPlace(p)) { CustomLook.changeTabBar(place = p) }
            }),
            WizardQuestion(tk("SIZE"), listOf(false, true).map { compact ->
                WizardChoice(if (compact) tk("COMPACT") else tk("NORMAL"), CustomLook.tabBarCompact == compact, art = WizardArt.TabSize(compact)) {
                    CustomLook.changeTabBar(compact = compact)
                }
            }),
            WizardQuestion(tk("SHOW AS"), listOf(false to false, true to false, true to true).map { (icons, plain) ->
                val label = if (!icons) tk("NAMES") else if (plain) tk("PLAIN ICONS") else tk("ICONS")
                WizardChoice(label, CustomLook.tabIcons == icons && CustomLook.tabIconsPlain == plain, art = WizardArt.TabShow(icons, plain)) {
                    CustomLook.changeTabIcons(on = icons, plain = plain)
                }
            }),
            // Which tabs sit next to the gear (five at most; the rest are under MORE), shown in the order picked.
            wizard?.let { w ->
                val on = w.companionTabs
                val full = on.size >= MAX_BAR_TABS
                WizardQuestion(tk("ON THE BAR"), COMPANION_TABS.filter { it !in PMD_ONLY_TABS || it in on }.map { id ->
                    WizardChoice(companionTabLabel(id), id in on, art = WizardArt.Tab(id), blocked = full && id !in on) {
                        if (id in on) w.setCompanionTabs(on - id) else if (!full) w.setCompanionTabs(on + id)
                    }
                }, multi = true, note = tk("Five at most: hide one to show another. The rest are under MORE.").takeIf { full })
            },
        ).filterNotNull()
        WizardStep.PICTURES -> buildList {
            val add = wizard?.addPicture
            fun background(companion: Boolean): WizardQuestion {
                val now = if (companion) CustomLook.companionBackground else CustomLook.appBackground
                val options = buildList {
                    add(LookBackground.DEFAULT)
                    if (CustomLook.hasPicture(companion)) add(LookBackground.PICTURE)
                    if (companion && CustomLook.hasPicture(false)) add(LookBackground.SAME_AS_APP)
                }
                val tiles = options.map { b ->
                    WizardChoice(b.label, now == b, art = WizardArt.Background(b, companion)) { CustomLook.setBackground(companion, b) }
                } + listOfNotNull(add?.let { open ->
                    WizardChoice(tk("ADD A PICTURE"), false, art = WizardArt.AddPicture, action = true) { open(companion) }
                })
                return WizardQuestion(if (companion) tk("COMPANION BACKGROUND") else tk("APP BACKGROUND"), tiles,
                    note = tk("Add pictures in the library's Settings > MY LOOK.").takeIf { add == null })
            }
            add(background(companion = true))
            if (wizard?.inGame != true) add(background(companion = false))
        }
        WizardStep.HOME -> {
            val on = wizard?.homeCards ?: HomeTab.DEFAULT_CARDS
            listOfNotNull(
                WizardQuestion(tk("CARDS"), HomeCard.entries.map { c ->
                    WizardChoice(c.label, c.id in on, art = WizardArt.Home(c)) { wizard?.setHomeCards(HomeTab.toggle(on, c.id)) }
                }, multi = true),
                // The shortcuts under the cards: one turned on takes the first empty place.
                wizard?.let { w ->
                    val places = w.homeShortcuts
                    val full = places.none { it.isEmpty() }
                    WizardQuestion(tk("SHORTCUTS"), HomeTab.shortcutTargets.filter { it !in PMD_ONLY_TABS || it in places }.map { id ->
                        WizardChoice(HomeTab.actionOf(id)?.label ?: companionTabLabel(id), id in places, art = WizardArt.Tab(id)) {
                            val i = places.indexOf(id)
                            if (i >= 0) w.setHomeShortcuts(places.toMutableList().also { it[i] = "" })
                            else if (!full) w.setHomeShortcuts(places.toMutableList().also { it[it.indexOf("")] = id })
                        }
                    }, multi = true, note = tk("Eight at most: hide one to add another.").takeIf { full })
                },
            )
        }
        WizardStep.BATTLE -> {
            val now = wizard?.battleStyle ?: BattleStyle.GEN4
            listOf(WizardQuestion(tk("BATTLE STYLE"), BattleStyle.entries.map { b ->
                WizardChoice(b.label, now == b, art = WizardArt.Battle(b)) { wizard?.setBattleStyle(b) }
            }))
        }
        WizardStep.LIBRARY -> {
            val now = wizard?.libraryLayout ?: LibraryLayout.LIST
            listOf(
                WizardQuestion(tk("LIBRARY VIEW"), LibraryLayout.entries.map { l ->
                    WizardChoice(l.label, now == l, art = WizardArt.Library(l)) { wizard?.setLibraryLayout(l) }
                }),
                WizardQuestion(tk("MENU BAR"), MenuBarPlace.entries.map { p ->
                    WizardChoice(p.label, CustomLook.menuBarPlace == p, art = WizardArt.MenuBar(p, CustomLook.menuBarSize == MenuBarSize.COMPACT)) {
                        CustomLook.changeMenuBar(place = p)
                    }
                }),
                WizardQuestion(tk("MENU BAR SIZE"), MenuBarSize.entries.map { size ->
                    WizardChoice(tk(size.label), CustomLook.menuBarSize == size,
                        art = WizardArt.MenuBar(MenuBarPlace.LEFT, size == MenuBarSize.COMPACT)) { CustomLook.changeMenuBar(size = size) }
                }),
            )
        }
        WizardStep.DONE -> emptyList()
    }
}

/**
 * Every look setting the wizard can change, as it was ([take]): put back by [restore], field by field (BEFORE shows one step's
 * fields as they were, UNDO ALL all of them). Written through [ThemeStore] and the look's state objects, so it's saved too.
 */
data class LookSnapshot(
    val view: AppView,
    val themeId: Int,
    val themeBefore: Int,
    val dark: DarkModeSetting,
    val font: AppFont,
    val customFont: CustomFont?,
    val fontRetro: Int,
    val size: AppFontSize,
    val sizePercent: Int,
    val tabPlace: TabBarPlace,
    val tabCompact: Boolean,
    val tabIcons: Boolean,
    val tabPlain: Boolean,
    val gameColors: Boolean,
    val appBackground: LookBackground = LookBackground.DEFAULT,
    val companionBackground: LookBackground = LookBackground.DEFAULT,
    val menuPlace: MenuBarPlace = MenuBarPlace.AUTO,
    val menuSize: MenuBarSize = MenuBarSize.AUTO,
    /** Kept in the app's prefs ([CustomizeWizard.prefs]); null = not read (no prefs), left alone by [restore]. */
    val homeCards: List<String>? = null,
    val battleStyle: BattleStyle? = null,
    val libraryLayout: LibraryLayout? = null,
    val companionTabs: List<String>? = null,
    val homeShortcuts: List<String>? = null,
) {
    fun restore(fields: Set<LookField> = LookField.entries.toSet(), prefs: Prefs? = null) {
        val store = ThemeStore.current
        if (LookField.VIEW in fields) {
            store?.appView = view.ordinal
            AppViews.setting = view
        }
        if (LookField.THEME in fields) {
            store?.appTheme = themeId
            store?.themeBeforeSeasonal = themeBefore
            AppColors.applyTheme(themeById(themeId))
        }
        if (LookField.DARK in fields) DarkMode.set(dark)
        if (LookField.FONT in fields) {
            store?.appFontRetro = fontRetro
            val added = customFont?.takeIf { font == AppFont.CUSTOM && it in CustomLook.fonts }
            if (added != null) AppFonts.wear(added) else AppFonts.set(if (font == AppFont.CUSTOM) AppFont.DEFAULT else font)
        }
        if (LookField.SIZE in fields) {
            store?.fontSizePercent = sizePercent
            AppFonts.customPercent = sizePercent
            AppFonts.changeSize(size)
        }
        if (LookField.TAB_BAR in fields) {
            CustomLook.changeTabBar(tabPlace, tabCompact)
            CustomLook.changeTabIcons(tabIcons, tabPlain)
            companionTabs?.let { prefs?.companionTabs = it }
        }
        if (LookField.GAME_COLORS in fields && CompanionSkins.enabled != gameColors) CompanionSkins.change(gameColors)
        if (LookField.BACKGROUND in fields) {
            CustomLook.setBackground(false, appBackground)
            CustomLook.setBackground(true, companionBackground)
        }
        if (LookField.LIBRARY in fields) {
            CustomLook.changeMenuBar(menuPlace, menuSize)
            libraryLayout?.let { prefs?.libraryViewMode = it.ordinal }
        }
        if (LookField.HOME in fields) {
            homeCards?.let { prefs?.homeCards = it }
            homeShortcuts?.let { prefs?.homeShortcuts = it }
        }
        if (LookField.BATTLE in fields) battleStyle?.let { prefs?.battleStyle = it.id }
    }

    /** What's different in [now], as the DONE page lists it: a setting's label, its value here, its value there. */
    fun changes(now: LookSnapshot): List<LookChange> = buildList {
        fun add(label: String, was: String, is_: String) { if (was != is_) add(LookChange(label, was, is_)) }
        add(tk("VIEW"), view.label, now.view.label)
        add(tk("THEME"), themeById(themeId).label, themeById(now.themeId).label)
        add(tk("DARK MODE"), dark.label, now.dark.label)
        add(tk("IN GAME"), gameColorsLabel(gameColors), gameColorsLabel(now.gameColors))
        add(tk("FONT TYPE"), fontLabel(), now.fontLabel())
        add(tk("FONT SIZE"), sizeLabel(), now.sizeLabel())
        add(tk("TAB BAR"), tabPlace.label, now.tabPlace.label)
        add(tk("SIZE"), if (tabCompact) tk("COMPACT") else tk("NORMAL"), if (now.tabCompact) tk("COMPACT") else tk("NORMAL"))
        add(tk("SHOW AS"), showLabel(), now.showLabel())
        if (companionTabs != null && now.companionTabs != null)
            add(tk("ON THE BAR"), companionTabs.joinToString(", ") { shortcutName(it) }, now.companionTabs.joinToString(", ") { companionTabLabel(it) })
        add(tk("COMPANION BACKGROUND"), companionBackground.label, now.companionBackground.label)
        add(tk("APP BACKGROUND"), appBackground.label, now.appBackground.label)
        if (homeCards != null && now.homeCards != null) add(tk("HOME TAB"), cardsLabel(homeCards), cardsLabel(now.homeCards))
        if (homeShortcuts != null && now.homeShortcuts != null)
            add(tk("SHORTCUTS"), shortcutsLabel(homeShortcuts), shortcutsLabel(now.homeShortcuts))
        if (battleStyle != null && now.battleStyle != null) add(tk("BATTLE STYLE"), battleStyle.label, now.battleStyle.label)
        if (libraryLayout != null && now.libraryLayout != null) add(tk("LIBRARY VIEW"), libraryLayout.label, now.libraryLayout.label)
        add(tk("MENU BAR"), menuPlace.label, now.menuPlace.label)
        add(tk("MENU BAR SIZE"), tk(menuSize.label), tk(now.menuSize.label))
    }

    /** HOME's shortcuts for the DONE page: their names, or NONE. */
    private fun shortcutsLabel(places: List<String>) =
        HomeTab.places(places).filter { it.isNotEmpty() }.joinToString(", ") { companionTabLabel(it) }.ifEmpty { tk("NONE") }

    /** HOME's cards for the DONE page: their names, or NONE. */
    private fun cardsLabel(ids: List<String>) =
        HomeTab.cards(ids).joinToString(" + ") { it.label }.ifEmpty { tk("NONE") }

    private fun gameColorsLabel(on: Boolean) = if (on) tk("GAME COLORS") else tk("MY THEME")
    private fun fontLabel() = if (font == AppFont.CUSTOM) customFont?.label ?: AppFont.DEFAULT.label else font.label
    private fun sizeLabel() = if (size == AppFontSize.CUSTOM) "$sizePercent%" else size.label
    private fun showLabel() = if (!tabIcons) tk("NAMES") else if (tabPlain) tk("PLAIN ICONS") else tk("ICONS")

    companion object {
        fun take(prefs: Prefs? = null): LookSnapshot {
            val store = ThemeStore.current
            return LookSnapshot(
                view = AppViews.setting,
                themeId = AppColors.chosen.id,
                themeBefore = store?.themeBeforeSeasonal ?: AppColors.chosen.id,
                dark = DarkMode.setting,
                font = AppFonts.setting,
                customFont = AppFonts.custom,
                fontRetro = store?.appFontRetro ?: AppFont.DEFAULT.ordinal,
                size = AppFonts.size,
                sizePercent = AppFonts.customPercent,
                tabPlace = CustomLook.tabBarPlace,
                tabCompact = CustomLook.tabBarCompact,
                tabIcons = CustomLook.tabIcons,
                tabPlain = CustomLook.tabIconsPlain,
                gameColors = CompanionSkins.enabled,
                appBackground = CustomLook.appBackground,
                companionBackground = CustomLook.companionBackground,
                menuPlace = CustomLook.menuBarPlace,
                menuSize = CustomLook.menuBarSize,
                homeCards = prefs?.homeCards,
                battleStyle = prefs?.let { BattleStyle.of(it.battleStyle) },
                libraryLayout = prefs?.let { LibraryLayout.of(it.libraryViewMode) },
                companionTabs = prefs?.companionTabs,
                homeShortcuts = prefs?.let { HomeTab.places(it.homeShortcuts) },
            )
        }
    }
}

/** A line of the DONE page: [label] went from [was] to [now] (English keys, translated where drawn). */
data class LookChange(val label: String, val was: String, val now: String)

/**
 * One run of the wizard: where it is, the look it started from (UNDO ALL), BEFORE, the full-size preview. Compose state, for
 * the wizard's screen and the preview on the other screen alike.
 */
class CustomizeWizard(
    val steps: List<WizardStep> = WizardStep.entries,
    /** The app's prefs, for the settings kept there (HOME's cards, BATTLE STYLE, LIBRARY VIEW); null = those steps show
     * the defaults and change nothing (previews). */
    val prefs: Prefs? = null,
    /** Run over a game: the library's own settings (LIBRARY, APP BACKGROUND) are left out. */
    val inGame: Boolean = false,
) {
    /** The look when the wizard opened. */
    val start: LookSnapshot = LookSnapshot.take(prefs)

    /** Bumped on every write to [prefs] (which Compose can't watch): the tiles and the preview read it. */
    var rev by mutableIntStateOf(0)
        private set

    /** ADD A PICTURE: the host opens the device's picture picker for the companion's background ([companion]) or the app's,
     * and a picked picture becomes that background (null = this host can't: in a game, a preview). */
    var addPicture: ((companion: Boolean) -> Unit)? = null

    /** A change the host made outside [prefs] (a picture added): the tiles and the preview read it again. */
    fun changed() { rev++ }

    val homeCards: List<String> get() { rev; return prefs?.homeCards ?: HomeTab.DEFAULT_CARDS }
    val battleStyle: BattleStyle get() { rev; return prefs?.let { BattleStyle.of(it.battleStyle) } ?: BattleStyle.GEN4 }
    val libraryLayout: LibraryLayout get() { rev; return prefs?.let { LibraryLayout.of(it.libraryViewMode) } ?: LibraryLayout.LIST }

    fun setHomeCards(cards: List<String>) { prefs?.homeCards = cards; rev++ }
    fun setBattleStyle(style: BattleStyle) { prefs?.battleStyle = style.id; rev++ }
    fun setLibraryLayout(layout: LibraryLayout) { prefs?.libraryViewMode = layout.ordinal; rev++ }

    /** TAB BAR's ON THE BAR ([Prefs.companionTabs]); without prefs, the defaults. */
    val companionTabs: List<String> get() { rev; return prefs?.companionTabs ?: DEFAULT_COMPANION_TABS }
    fun setCompanionTabs(tabs: List<String>) { prefs?.companionTabs = tabs; rev++ }

    /** HOME's shortcut places ("" = empty), as [HomeTab.places] reads them. */
    val homeShortcuts: List<String> get() { rev; return HomeTab.places(prefs?.homeShortcuts ?: HomeTab.DEFAULT_SHORTCUTS) }
    fun setHomeShortcuts(places: List<String>) { prefs?.homeShortcuts = places; rev++ }

    /** SAVE AS A THEME can keep files here (MY LOOK's folder is set). */
    val canSaveTheme: Boolean get() = prefs != null && CustomLook.themesDir != null

    /**
     * SAVE AS A THEME (ALL SET): the colours worn now as a new theme of the player's, with the added font worn and the pictures
     * picked as its own ([ThemeFiles]); not worn, so nothing changes on screen. It's in THEME's list from now on.
     */
    fun saveAsTheme(): ThemeSpec {
        val spec = ThemeFiles.create(AppColors.chosen)
        AppFonts.custom?.takeIf { AppFonts.setting == AppFont.CUSTOM }?.let { ThemeFiles.setFont(spec.id, it) }
        if (CustomLook.appBackground == LookBackground.PICTURE) ThemeFiles.copyOwnPicture(spec.id, LookSlot.APP)
        if (CustomLook.companionBackground == LookBackground.PICTURE) ThemeFiles.copyOwnPicture(spec.id, LookSlot.COMPANION)
        return spec
    }

    var index by mutableIntStateOf(0)
        private set
    val step: WizardStep get() = steps[index]
    val first: Boolean get() = index == 0
    val last: Boolean get() = index == steps.lastIndex

    /** Bumped on every pick and step: the preview's spotlight blinks once. */
    var pulse by mutableIntStateOf(0)
        private set

    /** BEFORE is shown: [step]'s settings as they were when the wizard opened ([held]: as they are, to go back to). */
    var before by mutableStateOf(false)
        private set
    private var held: LookSnapshot? = null

    /** The preview fills the screen (one screen only: on two it's the other screen already). */
    var fullPreview by mutableStateOf(false)

    fun pick(choice: WizardChoice) {
        endBefore()
        choice.pick()
        pulse++
    }

    fun next() {
        endBefore()
        if (!last) { index++; pulse++ }
    }

    fun back() {
        endBefore()
        if (!first) { index--; pulse++ }
    }

    fun goTo(i: Int) {
        endBefore()
        index = i.coerceIn(0, steps.lastIndex)
        pulse++
    }

    /** BEFORE on / off: the step's settings as they were, then back to what's picked. */
    fun toggleBefore() {
        if (before) { endBefore(); return }
        if (step.fields.isEmpty()) return
        held = LookSnapshot.take(prefs)
        start.restore(step.fields, prefs)
        rev++
        before = true
    }

    private fun endBefore() {
        if (!before) return
        held?.restore(step.fields, prefs)
        held = null
        rev++
        before = false
    }

    /** What changed since the wizard opened (with BEFORE off). */
    fun changes(): List<LookChange> { rev; return start.changes(LookSnapshot.take(prefs)) }

    /** UNDO ALL: everything back as it was when the wizard opened. */
    fun undoAll() {
        endBefore()
        start.restore(prefs = prefs)
        rev++
        pulse++
    }

    /** Leaves with what's picked (BEFORE put away first). */
    fun keep() = endBefore()
}
