package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * An expansion game's move effects learned from its gMovesInfo ([ExpansionMoveEffects]), on Heart and Soul 2.0.6's ROM
 * (skips without it): every effect the battle numbers count, each found from the table alone.
 */
class ExpansionMoveEffectsTest {
    private val prior = activeGame

    @After fun tearDown() {
        activeGame = prior
        MoveSplit.use(null)
        ExpansionMoveEffects.use(null)
    }

    @Test fun `Heart and Soul's move effects`() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba")
        assumeTrue("no Heart and Soul 2.0.6 at $rom", rom.isFile)
        activeGame = GameKind.HEART_AND_SOUL
        val reader = RomFileReader.load(rom.path)!!
        val cfg = NATIVE_HEART_AND_SOUL
        MoveSplit.use(MoveSplit.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, moveDataHns)!!)
        val fx = ExpansionMoveEffects.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, MoveSplit.categories!!.size)
        assertNotNull(fx)
        // Nothing else picks up an effect by mistake: these are the whole lists.
        assertEquals(listOf(120, 153, 515, 730), fx!!.indices.filter { fx[it]?.selfFaint == true })
        assertEquals(listOf(12, 32, 90, 329), fx.indices.filter { fx[it]?.ohko == true })
        assertEquals(listOf(63, 307, 308, 338, 416, 439, 459, 665, 722, 723), fx.indices.filter { (fx[it]?.recharge ?: 0) > 0 })
        assertTrue(listOf(13, 19, 76, 91, 130, 143, 291, 340, 467, 566).all { (fx[it]?.charge ?: 0) == 1 })
        ExpansionMoveEffects.use(fx)
        fun e(id: Int) = moveEffect(MoveView("", "NORMAL", 10, 50, id = id))
        assertNull(e(33)); assertNull(e(1)); assertNull(e(85))                     // Tackle, Pound, Thunderbolt: plain
        assertTrue(e(120)!!.selfFaint); assertTrue(e(153)!!.selfFaint)            // Selfdestruct, Explosion
        assertEquals(FixedDamage.LEVEL, e(69)!!.fixed)                            // Seismic Toss
        assertEquals(20, e(49)!!.amount); assertEquals(40, e(82)!!.amount)        // SonicBoom, Dragon Rage
        assertEquals(FixedDamage.HALF_HP, e(162)!!.fixed)                         // Super Fang
        assertTrue(e(12)!!.ohko)                                                  // Guillotine
        assertEquals(5, e(31)!!.hitsMax); assertEquals(2, e(31)!!.hitsMin)        // Fury Attack
        assertEquals(2, e(24)!!.hitsMax); assertEquals(2, e(24)!!.hitsMin)        // Double Kick
        assertTrue(e(167)!!.tripleKick)                                           // Triple Kick
        assertEquals(1, e(76)!!.charge); assertEquals(1, e(19)!!.charge)          // Solar Beam, Fly
        assertEquals(1, e(63)!!.recharge)                                         // Hyper Beam
        assertEquals(listOf(3), e(315)!!.selfDrops); assertEquals(2, e(315)!!.selfDropBy)   // Overheat
        assertEquals(listOf(0, 1), e(276)!!.selfDrops)                            // Superpower
        assertEquals(listOf(1, 4), e(370)!!.selfDrops)                            // Close Combat
        assertEquals(4, e(36)!!.recoilDiv); assertEquals(3, e(38)!!.recoilDiv)    // Take Down, Double-Edge
        assertEquals(2, e(457)!!.recoilDiv)                                       // Head Smash
        assertTrue(e(202)!!.drains)                                               // Giga Drain
        assertTrue(e(2)!!.highCrit)                                               // Karate Chop
        assertTrue(e(480)!!.alwaysCrit)                                           // Storm Throw
        assertEquals(PowerRule.GYRO_BALL, e(360)!!.power)
        assertEquals(MoveCondition.NOT_HIT_FIRST, e(264)!!.condition)
        // The later games' rules: a move that faints its user doesn't halve the Defense any more.
        assertEquals(9, battleGeneration)
        // Explosion out-hits Tackle by far, but faints its user: never BEST, never the coach's plan.
        val vs = listOf(MoveVsFoe("F", "1x", 100))
        val explosion = MoveView("EXPLOSION", "Normal", 5, 250, vs = vs, id = 153)
        val tackle = MoveView("TACKLE", "Normal", 35, 40, vs = vs, id = 33)
        val pound = MoveView("POUND", "Normal", 35, 40, vs = vs, id = 1)
        fun mon(moves: List<MoveView>) =
            MonView(1, "X", 50, 60, 60, "", listOf("Normal"), null, moves = moves, battleStats = listOf(100, 100, 100, 100, 100))
        val you = mon(listOf(explosion, pound, tackle))
        val foe = mon(listOf(tackle))
        assertTrue(bestMoveIndex(you, foe) != 0)
        assertTrue(coachPlan(you, foe)!!.move != "EXPLOSION")
    }
}
