package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.HuntMethod
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** SHINY HUNT's hold over a shiny: resets wait for as long as it's on screen, a state saved in front of it can be loaded. */
class ShinyHoldTest {
    private val prefs = Prefs(PrefsCompanionSettingsTest.Store())
    private val field = SnapshotView(connected = true, game = GameKind.HEARTGOLD)
    private val foe = MonView(species = 25, name = "PIKACHU", level = 5, hp = 10, maxHp = 10,
        status = "", types = emptyList(), iconAsset = null, shiny = true, personality = ++met)
    private val shiny = field.copy(inBattle = true, isTrainerBattle = false, battleOpponent = listOf(foe))
    private val later = 10 * ShinyHunts.HOLD_MILLIS

    @BeforeTest fun on() { FlaggedFeatures.shinyHunt = true }
    @AfterTest fun off() {
        ShinyHunts.close(ShinyHunts.preview(com.pokedaisy.app.companion.data.HuntLog()))
        FlaggedFeatures.shinyHunt = false
    }

    private fun found(): Int {
        val game = ShinyHunts.start(prefs, "heartgold")
        ShinyHunts.newHunt(HuntMethod.ENCOUNTERS, 0, "", 0)
        ShinyHunts.onSample(game, field, true, 1_000)
        assertTrue(ShinyHunts.onSample(game, shiny, true, 2_000)!!.shiny)
        return game
    }

    @Test fun bothWaitForAsLongAsTheBattleLasts() {
        val game = found()
        ShinyHunts.onSample(game, shiny, true, later)
        assertTrue(ShinyHunts.loadHeld(later)); assertTrue(ShinyHunts.resetHeld(later))
        ShinyHunts.onSample(game, field, true, later)
        assertFalse(ShinyHunts.loadHeld(later)); assertFalse(ShinyHunts.resetHeld(later))
    }

    @Test fun aStateLoadedOnTheShinyHoldsTheResetsOnly() {
        val game = found()
        ShinyHunts.stateLoaded(game)
        ShinyHunts.onSample(game, shiny, true, later)
        assertTrue(ShinyHunts.resetHeld(later)); assertFalse(ShinyHunts.loadHeld(later))
    }

    @Test fun theGameOpenedAgainOnTheShinyHoldsTheResets() {
        ShinyHunts.close(found())
        val game = ShinyHunts.start(prefs, "heartgold")
        assertFalse(ShinyHunts.resetHeld(later))
        ShinyHunts.onSample(game, shiny, true, later)
        assertTrue(ShinyHunts.resetHeld(later))
        ShinyHunts.onSample(game, shiny.copy(battleOpponent = listOf(foe.copy(species = 16, shiny = false))), true, later)
        assertFalse(ShinyHunts.resetHeld(later))
    }

    @Test fun aHuntPutOnHoldHoldsNothing() {
        val game = ShinyHunts.start(prefs, "heartgold")
        ShinyHunts.newHunt(HuntMethod.RESETS, 0, "", 0)
        ShinyHunts.hold(ShinyHunts.active!!)
        ShinyHunts.onSample(game, shiny, true, later)
        assertFalse(ShinyHunts.resetHeld(later))
    }

    private companion object {
        /** Each test's shiny is its own: the counter leaves out the one it met last (a battle's leftover foe). */
        var met = 0L
    }
}
