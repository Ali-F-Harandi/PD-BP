package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A retail Gen 3 double battle's target screen as boxes ([gen3TargetScreen], [gen3TargetBox], [gen3TargetBattler]). */
class Gen3TargetsTest {
    private val players = listOf(BATTLE_POS_PLAYER_LEFT, BATTLE_POS_PLAYER_RIGHT)
    private val foes = listOf(BATTLE_POS_OPPONENT_LEFT, BATTLE_POS_OPPONENT_RIGHT)

    @Test
    fun boxesAndBattlersAgree() {
        // The foes' first battler stands on the right, as the picker draws it.
        assertEquals(TARGET_FOE_RIGHT, gen3TargetBox(1, players, foes))
        assertEquals(TARGET_FOE_LEFT, gen3TargetBox(3, players, foes))
        assertEquals(TARGET_PLAYER_LEFT, gen3TargetBox(0, players, foes))
        assertEquals(TARGET_PLAYER_RIGHT, gen3TargetBox(2, players, foes))
        for (box in 0..3) assertEquals(box, gen3TargetBox(gen3TargetBattler(box, players, foes), players, foes))
        assertEquals(-1, gen3TargetBattler(9, players, foes))
    }

    @Test
    fun everyoneButTheOneChoosing() {
        assertEquals(TargetScreen(44, listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT, TARGET_PLAYER_RIGHT), false), gen3TargetScreen(44, 0, players, foes))
        assertEquals(TargetScreen(44, listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT, TARGET_PLAYER_LEFT), false), gen3TargetScreen(44, 2, players, foes))
        // A foe's battler never chooses on the player's screen.
        assertNull(gen3TargetScreen(44, 1, players, foes))
    }

    /** One foe on the field (the other's side never had a second): its box alone, where the picker draws it. */
    @Test
    fun aMissingBattlerHasNoBox() {
        val one = listOf(BATTLE_POS_OPPONENT_LEFT)
        assertEquals(TargetScreen(1, listOf(TARGET_FOE_RIGHT, TARGET_PLAYER_RIGHT), false), gen3TargetScreen(1, 0, players, one))
        assertEquals(-1, gen3TargetBattler(TARGET_FOE_LEFT, players, one))
    }

    /** A move that may also hit its user (target bit 2): retail's cursor visits every battler, the one choosing too. */
    @Test
    fun theUserTooOnRetail() {
        assertEquals(TargetScreen(102, listOf(0, 1, 2, 3), false),
            gen3TargetScreen(102, 0, players, foes, Gen3TargetRule.RETAIL, GEN3_MOVE_TARGET_USER_OR_SELECTED))
    }

    /** CFRU's own handler: an ordinary move as retail, a may-hit-the-user one only the player's own two (Rhythm, headless). */
    @Test
    fun cfruKeepsAUserMoveOnItsOwnSide() {
        assertEquals(TargetScreen(44, listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT, TARGET_PLAYER_RIGHT), false),
            gen3TargetScreen(44, 0, players, foes, Gen3TargetRule.CFRU, 0))
        assertEquals(TargetScreen(483, listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT), false),
            gen3TargetScreen(483, 2, players, foes, Gen3TargetRule.CFRU, GEN3_MOVE_TARGET_USER_OR_SELECTED))
    }
}
