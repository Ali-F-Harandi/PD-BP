package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The DS games' move effects for the battle's numbers: from the effect number (the original games' to 213, then Gen 4's and
 * Gen 5's own) and, on Gen 5, the record's hits and recoil / drain share; then read off the real Platinum and Black 2 carts
 * (skips without them: `-DromDir=`'s ../nds/).
 */
class DsMoveEffectsTest {
    private var dir: File? = null

    @After fun tearDown() {
        NdsArt.dir = null
        dir?.deleteRecursively()
        activeGame = GameKind.FIRERED
    }

    @Test fun `effect numbers`() {
        activeGame = GameKind.PLATINUM
        assertTrue(dsMoveEffect(7)!!.selfFaint)                                   // Selfdestruct, Explosion
        assertEquals(FixedDamage.LEVEL, dsMoveEffect(87)!!.fixed)                 // Seismic Toss
        assertEquals(3, dsMoveEffect(198)!!.recoilDiv)                            // Double-Edge, Brave Bird
        assertEquals(3, dsMoveEffect(253)!!.recoilDiv)                            // Flare Blitz
        assertEquals(2, dsMoveEffect(269)!!.recoilDiv)                            // Head Smash
        assertEquals(1, dsMoveEffect(256)!!.charge)                               // Dig
        assertEquals(listOf(1, 4), dsMoveEffect(229)!!.selfDrops)                 // Close Combat
        assertEquals(PowerRule.GYRO_BALL, dsMoveEffect(219)!!.power)
        assertTrue(dsMoveEffect(233)!!.unknownDamage)                             // Fling
        assertNull(dsMoveEffect(0))                                               // a plain hit
        // Gen 5: the record's own hits and recoil / drain.
        activeGame = GameKind.BLACK2
        val fury = dsMoveEffect(29, hits = 0x52)!!
        assertEquals(2, fury.hitsMin); assertEquals(5, fury.hitsMax)
        assertEquals(4, dsMoveEffect(48, drain = -25)!!.recoilDiv)                // Head Charge
        assertTrue(dsMoveEffect(3, drain = 50)!!.drains)                          // Giga Drain
        assertTrue(dsMoveEffect(320)!!.selfFaint)                                 // Final Gambit
        assertEquals(FixedDamage.USER_HP, dsMoveEffect(320)!!.fixed)
        assertTrue(dsMoveEffect(297)!!.targetAttack)                              // Foul Play
        assertTrue(dsMoveEffect(282)!!.hitsDefense)                               // Psyshock
        assertEquals(listOf(2, 1, 4), dsMoveEffect(334)!!.selfDrops)              // V-create
    }

    @Test fun `power the DS battle decides`() {
        activeGame = GameKind.BLACK2
        val me = mon(hp = 100, speed = 50)
        val slow = mon(hp = 40, speed = 200, status = "SLP")
        assertEquals(101, ruledPower(PowerRule.GYRO_BALL, 1, 1, me, slow, true))      // 25 x 200 / 50 + 1
        assertEquals(130, ruledPower(PowerRule.BRINE, 65, 1, me, slow, true))
        assertEquals(120, ruledPower(PowerRule.WAKE_UP_SLAP, 60, 1, me, slow, true))
        assertEquals(48, ruledPower(PowerRule.WRING_OUT, 1, 1, me, slow, true))       // 120 x 40 / 100, Gen 5
        assertEquals(40, ruledPower(PowerRule.ELECTRO_BALL, 1, 1, me, slow, true))    // the user's slower
        assertEquals(150, ruledPower(PowerRule.ELECTRO_BALL, 1, 1, slow, me, true))   // four times as fast
        assertEquals(120, ruledPower(PowerRule.ECHOED_VOICE, 40, 3, me, slow, true))
        assertEquals(60, ruledPower(PowerRule.STORED_POWER, 20, 1, me.copy(statStages = listOf(1, 1, 0, 0, 0)), slow, true))
        assertEquals(0, ruledPower(PowerRule.GYRO_BALL, 1, 1, me.copy(battleStats = null), slow, true))
    }

    @Test fun `Final Gambit deals the user's HP and faints it`() {
        activeGame = GameKind.BLACK2
        val fx = dsMoveEffect(320)!!
        val d = useDamage(mon(hp = 73, speed = 50), mon(hp = 200, speed = 50), MoveView("FINAL GAMBIT", "FIGHTING", 1, 5, id = 515), fx)!!
        assertEquals(73, d.min); assertEquals(73, d.max)
    }

    @Test fun `Platinum's cart`() {
        val rom = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon - Platinum Version (USA) (Rev 1).nds")
        assumeTrue("no Platinum ROM at $rom", rom.isFile)
        activeGame = GameKind.PLATINUM
        extract(rom)
        assertTrue(DsMoveStats.load())
        assertTrue(fx(120)!!.selfFaint)                                // Selfdestruct
        assertEquals(3, fx(394)!!.recoilDiv)                           // Flare Blitz
        assertEquals(2, fx(457)!!.recoilDiv)                           // Head Smash
        assertEquals(listOf(1, 4), fx(370)!!.selfDrops)                // Close Combat
        assertEquals(PowerRule.GYRO_BALL, fx(360)!!.power)
        assertEquals(1, fx(467)!!.charge)                              // Shadow Force
        assertEquals(2, fx(24)!!.hitsMax)                              // Double Kick
        assertNull(fx(33))                                             // Tackle: a plain hit
        assertTrue(fx(374)!!.unknownDamage)                            // Fling
    }

    @Test fun `Black 2's cart`() {
        val rom = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds")
        assumeTrue("no Black 2 ROM at $rom", rom.isFile)
        activeGame = GameKind.BLACK2
        extract(rom)
        assertTrue(DsMoveStats.load())
        assertTrue(fx(515)!!.selfFaint)                                // Final Gambit
        assertEquals(4, fx(543)!!.recoilDiv)                           // Head Charge
        assertTrue(fx(409)!!.drains)                                   // Drain Punch
        assertEquals(2, fx(530)!!.hitsMin)                             // Dual Chop
        assertEquals(5, fx(31)!!.hitsMax)                              // Fury Attack
        assertTrue(fx(480)!!.alwaysCrit)                               // Storm Throw
        assertTrue(fx(492)!!.targetAttack)                             // Foul Play
        assertEquals(1, fx(553)!!.charge)                              // Freeze Shock
        assertEquals(listOf(2, 1, 4), fx(557)!!.selfDrops)             // V-create
        assertNull(fx(33))
    }

    private fun fx(id: Int): MoveEffect? = moveEffect(MoveView("", "NORMAL", 50, 10, id = id))

    private fun extract(rom: File) {
        dir = kotlin.io.path.createTempDirectory("nds-art").toFile().also {
            assertTrue(NdsArt.extractTo(rom.toOkioPath(), it.toOkioPath()))
            NdsArt.dir = it.toOkioPath()
        }
    }

    private fun mon(hp: Int, speed: Int, status: String = "") = MonView(
        species = 1, name = "", level = 50, hp = hp, maxHp = 100, status = status, types = listOf("NORMAL"), iconAsset = null,
        battleStats = listOf(100, 100, speed, 100, 100),
    )
}
