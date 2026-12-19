package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.AppFont
import com.pokedaisy.app.companion.ui.theme.AppFontSize
import com.pokedaisy.app.companion.ui.theme.AppFonts
import com.pokedaisy.app.companion.ui.theme.AppView
import com.pokedaisy.app.companion.ui.theme.AppViews
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.companion.ui.theme.DarkMode
import com.pokedaisy.app.companion.ui.theme.DarkModeSetting
import com.pokedaisy.app.companion.ui.theme.MenuBarSize
import com.pokedaisy.app.companion.ui.theme.TabBarPlace
import com.pokedaisy.app.companion.ui.theme.ThemeStore
import com.pokedaisy.app.companion.ui.theme.themeById
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** CUSTOMIZE: picks go on and are saved, BEFORE shows a step as it was and gives the picks back, UNDO ALL puts everything back. */
class CustomizeWizardTest {
    /** A store that keeps everything, like the app's Prefs. */
    private class Store : ThemeStore {
        override var appTheme = 8
        override var themeBeforeSeasonal = 8
        override var darkMode = 0
        override var appFont = AppFont.DEFAULT.ordinal
        override var fontSize = AppFontSize.DEFAULT.ordinal
        override var fontSizePercent = 100
        override var tabBarPlace = 0
        override var tabBarCompact = false
        override var tabIcons = false
        override var tabIconsPlain = false
        override var appFontRetro = AppFont.DEFAULT.ordinal
        override var appView = AppView.DEFAULT.ordinal
        override var menuBarSize = 0
    }

    private var was: ThemeStore? = null
    private lateinit var look: LookSnapshot

    @BeforeTest fun setUp() {
        was = ThemeStore.current
        look = LookSnapshot.take()
        ThemeStore.current = Store()
        // Every test starts from the defaults.
        LookSnapshot(AppView.RETRO, 8, 8, DarkModeSetting.OFF, AppFont.DEFAULT, null, AppFont.DEFAULT.ordinal, AppFontSize.MEDIUM, 100,
            TabBarPlace.BOTTOM, tabCompact = false, tabIcons = false, tabPlain = false, gameColors = true).restore()
    }

    @AfterTest fun tearDown() {
        look.restore()
        ThemeStore.current = was
    }

    private fun pick(step: WizardStep, question: String, label: String, wizard: CustomizeWizard) =
        wizard.pick(WizardChoices.of(step, wizard).single { it.title == question }.choices.single { it.label == label })

    @Test fun everyStepButDoneAsksSomethingWithOneChoiceOn() {
        for (step in WizardStep.entries) {
            val questions = WizardChoices.of(step)
            if (step == WizardStep.DONE) { assertTrue(questions.isEmpty()); continue }
            assertTrue(questions.isNotEmpty(), "$step asks nothing")
            for (q in questions.filter { !it.multi }) assertEquals(1, q.choices.count { it.isOn }, "$step / ${q.title}: one choice on")
        }
    }

    @Test fun picksGoOnAndAreSaved() {
        val w = CustomizeWizard()
        pick(WizardStep.VIEW, "VIEW", "MODERN", w)
        pick(WizardStep.COLORS, "DARK MODE", "ON", w)
        pick(WizardStep.TAB_BAR, "POSITION", "LEFT", w)
        pick(WizardStep.TAB_BAR, "SHOW AS", "PLAIN ICONS", w)
        assertEquals(AppView.MODERN, AppViews.setting)
        assertEquals(AppFont.MODERN, AppFonts.setting, "MODERN puts its font on, as the VIEW row does")
        assertTrue(DarkMode.setting == DarkModeSetting.ON)
        assertEquals(TabBarPlace.LEFT, CustomLook.tabBarPlace)
        assertTrue(CustomLook.tabIcons && CustomLook.tabIconsPlain)
        val store = ThemeStore.current!!
        assertEquals(AppView.MODERN.ordinal, store.appView)
        assertEquals(DarkModeSetting.ON.ordinal, store.darkMode)
        assertEquals(TabBarPlace.LEFT.ordinal, store.tabBarPlace)
        assertTrue(store.tabIconsPlain)
    }

    @Test fun beforeShowsTheStepAsItWasAndGivesThePicksBack() {
        val w = CustomizeWizard()
        w.goTo(WizardStep.entries.indexOf(WizardStep.TAB_BAR))
        pick(WizardStep.TAB_BAR, "POSITION", "TOP", w)
        pick(WizardStep.TAB_BAR, "SIZE", "COMPACT", w)
        // A setting of another step stays as picked.
        DarkMode.set(DarkModeSetting.ON)
        w.toggleBefore()
        assertTrue(w.before)
        assertEquals(TabBarPlace.BOTTOM, CustomLook.tabBarPlace)
        assertFalse(CustomLook.tabBarCompact)
        assertEquals(DarkModeSetting.ON, DarkMode.setting)
        w.toggleBefore()
        assertFalse(w.before)
        assertEquals(TabBarPlace.TOP, CustomLook.tabBarPlace)
        assertTrue(CustomLook.tabBarCompact)
        // Moving on with BEFORE up puts the picks back first.
        w.toggleBefore()
        w.next()
        assertFalse(w.before)
        assertEquals(TabBarPlace.TOP, CustomLook.tabBarPlace)
    }

    @Test fun doneListsWhatChangedAndUndoAllPutsItBack() {
        val w = CustomizeWizard()
        assertTrue(w.changes().isEmpty())
        val ocean = WizardChoices.of(WizardStep.COLORS).first().choices.first { it.label != themeById(8).label }
        w.pick(ocean)
        pick(WizardStep.TEXT, "FONT SIZE", "LARGE", w)
        pick(WizardStep.IN_GAME, "IN GAME", "MY THEME", w)
        val changes = w.changes()
        assertEquals(listOf("THEME", "IN GAME", "FONT SIZE"), changes.map { it.label })
        assertEquals(LookChange("FONT SIZE", "MEDIUM", "LARGE"), changes.last())
        w.undoAll()
        assertTrue(w.changes().isEmpty())
        assertEquals(8, AppColors.chosen.id)
        assertEquals(AppFontSize.MEDIUM, AppFonts.size)
        assertTrue(CompanionSkins.enabled)
        assertEquals(8, ThemeStore.current!!.appTheme)
    }

    /** A store over a map, for the settings the wizard keeps in the app's prefs. */
    private class MapStore : com.pokedaisy.app.companion.PreferenceStore {
        private val values = mutableMapOf<String, Any?>()
        override fun contains(key: String) = values.containsKey(key)
        override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun write(values: Map<String, Any?>) {
            for ((key, value) in values) if (value == null) this.values.remove(key) else this.values[key] = value
        }
    }

    @Test fun prefsStepsWriteThePrefsAndUndoAllPutsThemBack() {
        val prefs = com.pokedaisy.app.Prefs(MapStore())
        val w = CustomizeWizard(prefs = prefs)
        pick(WizardStep.BATTLE, "BATTLE STYLE", "GEN 5", w)
        pick(WizardStep.HOME, "CARDS", "MAP", w)
        pick(WizardStep.LIBRARY, "LIBRARY VIEW", "GRID", w)
        assertEquals(com.pokedaisy.app.companion.BattleStyle.GEN5.id, prefs.battleStyle)
        assertEquals(listOf("PARTY", "TRAINER"), prefs.homeCards, "MAP's tile hides it")
        assertEquals(com.pokedaisy.app.companion.LibraryLayout.GRID.ordinal, prefs.libraryViewMode)
        assertEquals(listOf("HOME TAB", "BATTLE STYLE", "LIBRARY VIEW"), w.changes().map { it.label })
        w.undoAll()
        assertEquals(com.pokedaisy.app.companion.BattleStyle.GEN4.id, prefs.battleStyle)
        assertEquals(com.pokedaisy.app.companion.HomeTab.DEFAULT_CARDS, prefs.homeCards)
        assertTrue(w.changes().isEmpty())
    }

    @Test fun menuBarSizeNormalKeepsTheNamesOnAShortScreen() {
        val w = CustomizeWizard()
        assertEquals(MenuBarSize.AUTO, CustomLook.menuBarSize)
        assertTrue(MenuBarSize.AUTO.compact(short = true))
        assertFalse(MenuBarSize.AUTO.compact(short = false))
        pick(WizardStep.LIBRARY, "MENU BAR SIZE", "NORMAL", w)
        assertEquals(MenuBarSize.NORMAL.ordinal, ThemeStore.current!!.menuBarSize)
        assertFalse(CustomLook.menuBarSize.compact(short = true), "a phone held sideways keeps the names")
        assertTrue(MenuBarSize.COMPACT.compact(short = false))
        w.undoAll()
        assertEquals(MenuBarSize.AUTO, CustomLook.menuBarSize)
    }

    @Test fun anOldCompactMenuBarStaysCompact() {
        val flag = com.pokedaisy.app.companion.FlaggedFeatures.modernLook
        com.pokedaisy.app.companion.FlaggedFeatures.modernLook = true
        try {
            val store = MapStore()
            store.write(mapOf("menu_bar_compact" to true))
            val prefs = com.pokedaisy.app.Prefs(store)
            assertEquals(MenuBarSize.COMPACT.ordinal, prefs.menuBarSize)
            prefs.menuBarSize = MenuBarSize.NORMAL.ordinal
            assertEquals(MenuBarSize.NORMAL.ordinal, prefs.menuBarSize)
            assertEquals(MenuBarSize.AUTO.ordinal, com.pokedaisy.app.Prefs(MapStore()).menuBarSize)
        } finally {
            com.pokedaisy.app.companion.FlaggedFeatures.modernLook = flag
        }
    }

    @Test fun homeShortcutsTakeTheFirstEmptyPlaceAndGiveItBack() {
        val prefs = com.pokedaisy.app.Prefs(MapStore())
        prefs.homeShortcuts = listOf("BOXES", "", "CARD", "", "", "GUIDE")
        val w = CustomizeWizard(prefs = prefs)
        pick(WizardStep.HOME, "SHORTCUTS", "MAP", w)
        assertEquals(listOf("BOXES", "MAP", "CARD", "", "", "GUIDE", "", ""), prefs.homeShortcuts)
        pick(WizardStep.HOME, "SHORTCUTS", "BOXES", w)
        assertEquals(listOf("", "MAP", "CARD", "", "", "GUIDE", "", ""), prefs.homeShortcuts)
        w.undoAll()
        assertEquals(listOf("BOXES", "", "CARD", "", "", "GUIDE", "", ""), prefs.homeShortcuts)
    }

    @Test fun inAGameTheLibrarysOwnStepsAreLeftOut() {
        val steps = WizardStep.forPlace(inGame = true)
        assertFalse(WizardStep.LIBRARY in steps)
        val w = CustomizeWizard(steps, inGame = true)
        assertEquals(listOf("COMPANION BACKGROUND"), WizardChoices.of(WizardStep.PICTURES, w).map { it.title })
    }

    @Test fun stepsMoveWithinTheirEnds() {
        val w = CustomizeWizard()
        w.back()
        assertEquals(0, w.index)
        repeat(20) { w.next() }
        assertTrue(w.last)
        assertEquals(WizardStep.DONE, w.step)
    }
}
