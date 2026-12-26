package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.GameLastBall.Refusal
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.ItemView
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.POCKET_POKE_BALLS
import com.pokedaisy.app.companion.data.SnapshotView
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GameLastBallTest {
    private fun ball(id: Int, amount: Int) = ItemView(id, "Ball", amount, null, pocket = POCKET_POKE_BALLS)

    @Test
    fun remembersAnActualThrowAndIgnoresBagChangesAcrossAStateLoad() {
        val prefs = Prefs(PrefsCompanionSettingsTest.Store())
        val initial = SnapshotView(connected = true, inBattle = true, items = listOf(ball(3, 2), ball(4, 4)))
        val runtime = GameLastBall(prefs, { initial }, { 0 }, {}, { _, _, _ -> error("No verified throw") })
        try {
            runtime.start("test.gba".toPath(), "emerald")
            runtime.observe(initial, null)
            assertNull(prefs.lastBallFor("emerald"))

            val afterThrow = initial.copy(items = listOf(ball(3, 1), ball(4, 4)))
            runtime.observe(afterThrow, null)
            assertEquals(3, prefs.lastBallFor("emerald"))

            runtime.resetSample()
            runtime.observe(afterThrow.copy(items = listOf(ball(3, 1), ball(4, 2))), null)
            assertEquals(3, prefs.lastBallFor("emerald"))
            assertNull(runtime.current)
            runtime.throwBall()

            runtime.start("other.gba".toPath(), "firered")
            assertNull(prefs.lastBallFor("firered"))
        } finally {
            runtime.close()
        }
    }

    /** The THROW BALL hotkey comes at any moment: it throws only from the action menu, and says why it can't. */
    @Test
    fun theHotkeyThrowsOnlyWhenTheBattleWaitsAndSaysWhyNot() {
        val prefs = Prefs(PrefsCompanionSettingsTest.Store())
        val mon = MonView(1, "MON", 5, 20, 20, "", listOf("Normal"), null)
        val battle = SnapshotView(connected = true, inBattle = true, party = listOf(mon), battleOpponent = listOf(mon),
            items = listOf(ball(3, 2)), battleInputState = BATTLE_INPUT_ACTION_SELECT)
        var now = battle
        val thrown = ArrayList<Int>()
        val runtime = GameLastBall(prefs, { now }, { 0 }, {}, { _, _, _ -> error("A DS game's throw is tapped") })
        fun press(view: SnapshotView, busy: Boolean = false): Refusal? {
            now = view
            runtime.observe(view, null)
            return runtime.press(busy)
        }
        try {
            // No throw found in the game (a Game Boy one, a hack of its own).
            runtime.start("test.gba".toPath(), "a")
            assertEquals(Refusal.UNMAPPED, press(battle))

            var ready = true
            runtime.thrower = object : GameLastBall.Thrower {
                override fun ready(item: ItemView) = ready
                override fun throwIt(item: ItemView) { thrown += item.itemId }
            }
            runtime.start("test.nds".toPath(), "b")
            assertEquals(Refusal.NOT_WILD, press(battle.copy(inBattle = false)))
            assertEquals(Refusal.NOT_WILD, press(battle.copy(enemyParty = listOf(mon))))
            assertEquals(Refusal.NOT_NOW, press(battle.copy(battleInputState = BATTLE_INPUT_BUSY)))
            assertEquals(Refusal.NOT_NOW, press(battle.copy(battleInputState = BATTLE_INPUT_MOVE_SELECT)))
            assertEquals(Refusal.NO_BALL, press(battle.copy(items = emptyList())))
            assertEquals(Refusal.NOT_HERE, press(battle.copy(battleOpponent = listOf(mon, mon))))
            assertEquals(Refusal.NOT_HERE, press(battle.copy(party = List(6) { mon })), "boxes not read: not called full")
            // A pick on its way: a second press does nothing, and says nothing.
            assertNull(press(battle, busy = true))
            ready = false
            assertEquals(Refusal.NOT_HERE, press(battle))
            assertEquals(emptyList(), thrown)

            ready = true
            assertNull(press(battle))
            assertEquals(listOf(3), thrown)

            runtime.set(false)
            assertEquals(Refusal.OFF, press(battle))
            assertEquals(listOf(3), thrown)
        } finally {
            runtime.close()
        }
    }
}
