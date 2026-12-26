package com.pokedaisy.app

import com.pokedaisy.app.companion.GameBattleInput
import com.pokedaisy.app.companion.TelemetryStore
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.FixtureMemoryReader
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.NATIVE_EMERALD_RETAIL
import com.pokedaisy.app.companion.data.TARGET_FOE_LEFT
import com.pokedaisy.app.companion.data.TARGET_FOE_RIGHT
import com.pokedaisy.app.companion.data.TARGET_PLAYER_LEFT
import com.pokedaisy.app.companion.data.TARGET_PLAYER_RIGHT
import com.pokedaisy.app.companion.data.TargetScreen
import com.pokedaisy.app.companion.data.buildSnapshotView
import com.pokedaisy.app.companion.data.readNativeBattleInputFast
import com.pokedaisy.app.companion.data.readNativeTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A GBA double battle's target screen through the double battles' interface ([GameBattleInput.doubles], [GameBattleInput.targetScreen],
 * [GameBattleInput.selectTarget]) on real retail Emerald RAM: TATE&LIZA's double (fixtures `emerald_double_battle`, the first
 * one's action menu, and `emerald_double_target`, the second one's target screen for its second move; boot scripts in
 * native-capture/boot/). The target cursor is gMultiUsePlayerCursor (0x03005D74: TargetCursorTest finds it in the ROM's code).
 * Headless the same day, from the target screen: RIGHT, RIGHT (the cursor 1 -> 0 -> 3) and A took the foe on the left (battler 3),
 * which fainted while battler 1 kept its HP.
 */
class EmeraldDoubleTargetTest {
    private val cfg = NATIVE_EMERALD_RETAIL

    @Test
    fun theFieldIsReadAsADoubleBattle() {
        val ram = FixtureMemoryReader.load("emerald_double_battle")
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, cfg))
        val s = buildSnapshotView(readNativeTelemetry(ram, cfg))
        assertTrue(s.isDoubleBattle)
        assertEquals(listOf(0, 2), s.battlePlayerIds)
        assertEquals(listOf(1, 3), s.battleOpponentIds)
        assertEquals(2, s.battlePlayer.size)
        // Each move graded against both foes: the move card's two chips.
        assertTrue(s.battlePlayer.all { me -> me.moves.filter { it.power > 0 }.all { it.vs.size == 2 } })
    }

    @Test
    fun theSecondOnesTargetScreenThroughTheInterface() {
        val ram = FixtureMemoryReader.load("emerald_double_target")
        assertEquals(2 to BATTLE_INPUT_TARGET_SELECT, readNativeBattleInputFast(ram, cfg))
        assertEquals(1, ram.readCoreMemory(TARGET, 1)[0].toInt())
        val s = buildSnapshotView(readNativeTelemetry(ram, cfg))
        val telemetry = TelemetryStore().apply { showCached(s.copy(game = GameKind.EMERALD, battleActiveBattler = 2)) }
        var bits = 0
        val battle = GameBattleInput(telemetry, "BPEE", 0, ScriptInput { b, _ -> bits = b }, ram)
        battle.controller.cursorAddrs = BattleInputController.CursorAddrs(cfg.actionCursor, cfg.moveCursor, target = TARGET)
        battle.controller.doubles = true
        assertTrue(battle.doubles)
        battle.controller.onState(2, BATTLE_INPUT_TARGET_SELECT)
        battle.keys(0, pollNow = false)
        // Battler 2's move in its cell (gMoveSelectionCursor[2] = 1), and every box but its own lit, one to pick.
        val cell = ram.readCoreMemory(cfg.moveCursor + 2, 1)[0].toInt()
        assertEquals(1, cell)
        assertEquals(TargetScreen(s.battlePlayer[1].moves[cell].id, listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT, TARGET_PLAYER_LEFT), false),
            battle.targetScreen)
        // The left foe's box is battler 3: the cursor (on 1) is stepped with RIGHT first.
        battle.selectTarget(TARGET_FOE_LEFT)
        battle.keys(0, pollNow = false)
        assertEquals(CoreKey.RIGHT, bits)
        battle.cancel()
        // The right foe's box is battler 1, where the cursor is: A at once.
        battle.selectTarget(TARGET_FOE_RIGHT)
        battle.keys(0, pollNow = false)
        assertEquals(CoreKey.A, bits)
        battle.cancel()
        // Its own box is no target.
        battle.selectTarget(TARGET_PLAYER_RIGHT)
        battle.keys(0, pollNow = false)
        assertEquals(0, bits)
        assertFalse(battle.busy)
    }

    @Test
    fun noTargetScreenWithoutTheCursor() {
        val ram = FixtureMemoryReader.load("emerald_double_target")
        val telemetry = TelemetryStore().apply { showCached(buildSnapshotView(readNativeTelemetry(ram, cfg))) }
        val battle = GameBattleInput(telemetry, "BPEE", 0, reader = ram)
        battle.controller.cursorAddrs = BattleInputController.CursorAddrs(cfg.actionCursor, cfg.moveCursor)
        battle.controller.onState(2, BATTLE_INPUT_TARGET_SELECT)
        assertFalse(battle.doubles)
        assertNull(battle.targetScreen)
    }

    private companion object {
        const val TARGET = 0x03005D74L
    }
}
