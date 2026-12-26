package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** HOME's shortcuts: what a new player, one on the old default and one with a pick of their own get. */
class HomeTabTest {
    private val store = PrefsCompanionSettingsTest.Store()
    private val prefs get() = Prefs(store)
    private val pc = HomeTab.idOf(QuickAction.PC)
    private val wild = HomeTab.idOf(QuickAction.WILD)
    private val ff = HomeTab.idOf(QuickAction.FF)

    @Test fun theDefaultStartsWithThePcWildEncountersAndFastForward() {
        assertEquals(listOf(pc, wild, ff), prefs.homeShortcuts.take(3))
        assertEquals(HomeTab.DEFAULT_SHORTCUTS, HomeTab.places(HomeTab.DEFAULT_SHORTCUTS).filter { it.isNotEmpty() })
    }

    @Test fun theOldDefaultSavedByAnOlderBuildIsTheNewOne() {
        assertEquals(HomeTab.DEFAULT_SHORTCUTS, HomeTab.savedShortcuts(listOf("BOXES", "NUZLOCKE", "ACHIEVEMENTS", "STATES", "CARD", "GUIDE"), current = false))
    }

    @Test fun aPlayersOwnPickStays() {
        val own = listOf("BOXES", "", "CARD", "", "", "GUIDE")
        assertEquals(own, HomeTab.savedShortcuts(own, current = false))
        assertEquals(List(6) { "" }, HomeTab.savedShortcuts(List(6) { "" }, current = false))
        // The old default picked by hand in this build is a pick too.
        assertEquals(HomeTab.OLD_DEFAULT_SHORTCUTS, HomeTab.savedShortcuts(HomeTab.OLD_DEFAULT_SHORTCUTS, current = true))
        prefs.homeShortcuts = HomeTab.OLD_DEFAULT_SHORTCUTS
        assertEquals(HomeTab.OLD_DEFAULT_SHORTCUTS, prefs.homeShortcuts)
    }

    @Test fun anActionAndATabBothFillAPlaceAndAnythingElseLeavesItEmpty() {
        val places = HomeTab.places(listOf(pc, "BOXES", "QUICK.SOMETHING_NEWER", "NO_SUCH_TAB", pc, HomeTab.ID))
        assertEquals(listOf(pc, "BOXES", "", "", "", "", "", ""), places)
        assertEquals(QuickAction.PC, HomeTab.actionOf(pc))
        assertNull(HomeTab.actionOf("QUICK.SOMETHING_NEWER"))
        assertNull(HomeTab.actionOf("BOXES"))
    }

    @Test fun onlyWhatTheGameHasIsDrawn() {
        val stored = listOf(pc, wild, "BOXES", "GUIDE")
        assertEquals(listOf(wild, "GUIDE"), HomeTab.shortcuts(stored, listOf("PARTY", "GUIDE")) { it == QuickAction.WILD })
        assertEquals(listOf("GUIDE"), HomeTab.shortcuts(stored, listOf("PARTY", "GUIDE")))
    }

    @Test fun everyQuickMenuActionCanBeAShortcut() {
        val shown = QuickAction.entries.filter { it.shown }
        assertEquals(shown.map(HomeTab::idOf), HomeTab.shortcutTargets.take(shown.size))
        for (a in QuickAction.entries) assertEquals(a, HomeTab.actionOf(HomeTab.idOf(a)))
    }
}
