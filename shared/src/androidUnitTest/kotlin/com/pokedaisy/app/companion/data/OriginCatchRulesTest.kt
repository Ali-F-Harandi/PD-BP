package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.pow

/**
 * Origin HeartGold's throw ([OriginCatchRules]) against the game's own answers, from headless runs of the cart in nds_dump:
 * the shake bar the capture routine left on the stack for a real Poke Ball throw (a wild PIDGEY Lv30 against a CYNDAQUIL
 * Lv12, no badges, then the foe's HP, condition and level poked into the objects the routine reads), its shake bar routine
 * and ball multiplier routine called directly.
 */
class OriginCatchRulesTest {
    private fun pidgey(hp: Int = 71, level: Int = 30, slot: Int = 0, turn: Int = 0) = CatchRead(
        0, Gen4CatchRules.REFUSED, species = 16, level = level, hp = hp, maxHp = 71, status1 = 0, type1 = 0, type2 = 2,
        catchRate = 255, turnCounter = turn, family = CatchFamily.ORIGIN, gender = 0, playerSpecies = 155, playerLevel = 12,
        playerGender = 0, baseSpeed = 51, weightHg = 1, statusSlot = slot, ability = 77, badges = 0,
    )

    private fun shake(read: CatchRead, ball: Int = CatchRules.POKE_BALL) =
        OriginCatchRules.shakeBar(OriginCatchRules.modifiedRate(ball, read, false)!!)

    @Test
    fun `the shake bar of a real throw`() {
        assertEquals(0x677B, shake(pidgey()))                      // full HP, the level penalty x0.8, the player below: x0.1
        assertEquals(0xA935, shake(pidgey(hp = 5, slot = 3)))      // a sleep / freeze slot: x2.5
        assertEquals(0x85F8, shake(pidgey(hp = 40, slot = 1)))     // the other slots: x1.5
        assertEquals(0xDAC5, shake(pidgey(level = 10)))            // Lv10: no penalty, (36 - 20) / 10, the player not below
    }

    @Test
    fun `the shake bar routine`() {
        val game = mapOf(
            1 to 0x0, 100 to 0x1952, 1000 to 0x2D08, 1229 to 0x2F6A, 4096 to 0x4010, 30000 to 0x6965, 100000 to 0x8E64,
            524288 to 0xD77D, 1044479 to 0x10000,
        )
        for ((a, b) in game) assertEquals("a = $a", b.toLong(), OriginCatchRules.shakeBar(a))
    }

    @Test
    fun `ball multipliers against the PIDGEY`() {
        val read = pidgey()
        val game = mapOf(
            1 to 0x1000, 2 to 0x2000, 3 to 0x1800, 4 to 0x1000, 6 to 0x1000, 7 to 0x1000, 8 to 0x1000, 9 to 0x1000,
            10 to 0x1000, 11 to 0x1000, 12 to 0x1000, 13 to 0x1000, 14 to 0x1000, 15 to 0x5000, 16 to 0x1000,
            492 to 0x1000, 493 to 0x1000, 494 to 0x1000, 495 to 0x1000, 496 to 0x1000, 497 to 0x1000,
        )
        for ((ball, m) in game) assertEquals("ball $ball", m, OriginCatchRules.ballMultiplier(ball, read, false))
    }

    @Test
    fun `the balls that move`() {
        val r = pidgey()
        assertEquals(0x3800, OriginCatchRules.ballMultiplier(6, r.copy(type2 = 11), false))        // Net, a Water type
        assertEquals((31 shl 12) / 10, OriginCatchRules.ballMultiplier(8, pidgey(level = 10), false))  // Nest at Lv10
        assertEquals(0x3800, OriginCatchRules.ballMultiplier(9, r, true))                           // Repeat, caught
        assertNull(OriginCatchRules.ballMultiplier(9, r, null))
        assertEquals(0x1000 + 3 * 0x4CD, OriginCatchRules.ballMultiplier(10, pidgey(turn = 3), false))
        assertEquals(0x4000, OriginCatchRules.ballMultiplier(10, pidgey(turn = 30), false))         // Timer's cap
        assertEquals(0x1000, OriginCatchRules.ballMultiplier(15, pidgey(turn = 1), false))          // Quick after turn one
        assertEquals(0x2000, OriginCatchRules.ballMultiplier(493, r.copy(playerLevel = 40), false))   // Level: below the player
        assertEquals(0x8000, OriginCatchRules.ballMultiplier(493, pidgey(level = 10).copy(playerLevel = 40), false))
        assertEquals(0x5000, OriginCatchRules.ballMultiplier(684, r.copy(species = 793), false))      // Beast at an Ultra Beast
        assertEquals(0x19A, OriginCatchRules.ballMultiplier(2, r.copy(species = 793), false))         // any other ball: x0.1
        assertEquals(0x19A, OriginCatchRules.ballMultiplier(684, r, false))
    }

    @Test
    fun `level penalty, critical capture and the chance`() {
        assertEquals(3277, OriginCatchRules.levelPenalty(30, 0))
        assertEquals(4096, OriginCatchRules.levelPenalty(30, 8))
        assertEquals(4096, OriginCatchRules.levelPenalty(25, 0))
        assertEquals(0, OriginCatchRules.criticalThreshold(100000, 30, true))
        // 100000 * 0.5 = 50000; / 6 = 8333; >> 12 = 2. The bag's charm doubles the multiplier.
        assertEquals(2, OriginCatchRules.criticalThreshold(100000, 31, false))
        assertEquals(4, OriginCatchRules.criticalThreshold(100000, 31, true))
        val p = 0x677B / 65536.0
        assertEquals(p.pow(4), OriginCatchRules.chance(CatchRules.POKE_BALL, pidgey(), false, 3, false)!!, 1e-12)
        assertNull(OriginCatchRules.chance(CatchRules.POKE_BALL, pidgey(), false, null, false))
        assertNull(OriginCatchRules.chance(CatchRules.SAFARI_BALL, pidgey(), false, 3, false))
    }

    @Test
    fun `a throw past 32 bits is no number`() {
        // A foe of 700 HP at full health, rate 255, a Level Ball at x8 (the foe a quarter of the player's level): the x8 step
        // leaves 32 bits, where the game's own answer isn't known.
        val big = pidgey(level = 10).copy(hp = 700, maxHp = 700, playerLevel = 40)
        assertEquals(0x8000, OriginCatchRules.ballMultiplier(493, big, false))
        assertNull(OriginCatchRules.modifiedRate(493, big, false))
        assertNull(OriginCatchRules.chance(493, big, false, 3, false))
        // 999 HP at 1: the rate times the HP term is already past 32 bits.
        assertNull(OriginCatchRules.modifiedRate(CatchRules.POKE_BALL, big.copy(hp = 1, maxHp = 999), false))
        // The same foe with a plain ball stays inside and gets its number.
        val a = OriginCatchRules.modifiedRate(CatchRules.POKE_BALL, big, false)!!
        assertEquals(true, a > 0)
    }
}
