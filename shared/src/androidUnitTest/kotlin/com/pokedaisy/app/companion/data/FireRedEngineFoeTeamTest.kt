package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * gEnemyParty (the battle INFO's FOE TEAM, the foes' IVs) in the games on FireRed 1.0's RAM that had no address for it: FireRed
 * rev 1's 0x0202402C, the foe battler's species and level in each battle fixture (a website report: Gaia's trainer battles showed
 * an empty FOE TEAM). And Gaia's own moves, which read "Move#N" in battle past FireRed's 354.
 */
class FireRedEngineFoeTeamTest {
    @Test fun `the foe's party is read where the foe battler came from`() {
        listOf(
            "gaia_battle" to NATIVE_GAIA_V3_2, "odyssey_battle" to NATIVE_ODYSSEY, "oops_all_eevees_battle" to NATIVE_OOPS_ALL_EEVEES,
            "radical_red_battle" to NATIVE_RADICAL_RED_V4_1, "rhythm_battle" to NATIVE_RHYTHM, "rhythm_v1_6_0_battle" to NATIVE_RHYTHM_V1_6_0,
            "rhythm_v1_7_1_battle" to NATIVE_RHYTHM_V1_7_1,
            "firered_randomized_rev0_battle" to NATIVE_FIRERED_REV0_RETAIL,
        ).forEach { (fixture, cfg) ->
            val t = readNativeTelemetry(FixtureMemoryReader.load(fixture), cfg)
            val foe = t.battleMons[1]
            assertEquals(fixture, listOf(foe.species to foe.level), t.battleFoes.map { it.species to it.level })
        }
    }

    /**
     * Radical Red's "... is about to send in X. Will you switch?": the trainer's pick in gBattleStruct -> monToSwitchIntoId
     * (a player saw it: the companion only showed the next foe after the switch). No trainer capture of it exists, so its
     * wild battle is made one: the TRAINER flag in gBattleTypeFlags, a second foe in gEnemyParty and slot 1 picked.
     */
    @Test fun `Radical Red reads the trainer's next foe before the switch`() {
        val fixture = FixtureMemoryReader.load("radical_red_battle")
        val cfg = NATIVE_RADICAL_RED_V4_1
        val stride = cfg.monStride.toLong()
        val firstFoe = fixture.readCoreMemory(cfg.enemyParty, cfg.monStride)
        val bs = u32le(fixture.readCoreMemory(cfg.battleStructPtr, 4), 0)
        val pick = bs + cfg.monToSwitchIntoOff + 1 // the foe's battler, opponent left
        val trainer = object : MemoryReader by fixture {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                val b = fixture.readCoreMemory(addr, size)
                fun put(at: Long, bytes: ByteArray) = bytes.forEachIndexed { i, v ->
                    val o = at + i - addr
                    if (o in 0 until size) b[o.toInt()] = v
                }
                put(cfg.battleTypeFlags, byteArrayOf((fixture.readCoreMemory(cfg.battleTypeFlags, 1)[0].toInt() or 0x08).toByte()))
                put(cfg.enemyParty + stride, firstFoe)
                put(pick, byteArrayOf(1))
                return b
            }
        }
        val t = readNativeTelemetry(trainer, cfg)
        assertEquals(2, t.enemyParty.size)
        assertEquals(0, t.enemyActive)
        assertEquals(1, t.enemyNext)
        // No pick yet (the capture's own 06): nothing announced.
        assertEquals(6, fixture.readCoreMemory(pick, 1)[0].toInt())
    }

    /**
     * A double's second Pokémon choosing: the party mon the first one is going to switch to is read (monToSwitchIntoId[0]),
     * as the game refuses it for the second. No capture of such a turn exists, so the same wild battle is made one.
     */
    @Test fun `a double's first switch pick is read while the second one chooses`() {
        val fixture = FixtureMemoryReader.load("radical_red_battle")
        val cfg = NATIVE_RADICAL_RED_V4_1
        val bs = u32le(fixture.readCoreMemory(cfg.battleStructPtr, 4), 0)
        fun pick(double: Boolean, chooser: Int, picked: Int): Int {
            val menu = cfg.handleInputChooseAction or 1L
            val double4 = object : MemoryReader by fixture {
                override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                    val b = fixture.readCoreMemory(addr, size)
                    fun put(at: Long, bytes: ByteArray) = bytes.forEachIndexed { i, v ->
                        val o = at + i - addr
                        if (o in 0 until size) b[o.toInt()] = v
                    }
                    if (double) put(cfg.battleTypeFlags, byteArrayOf((fixture.readCoreMemory(cfg.battleTypeFlags, 1)[0].toInt() or 1).toByte()))
                    put(cfg.battlerControllerFuncs, ByteArray(16))
                    put(cfg.battlerControllerFuncs + chooser * 4L, ByteArray(4) { (menu shr (8 * it)).toByte() })
                    put(bs + cfg.monToSwitchIntoOff, byteArrayOf(picked.toByte()))
                    return b
                }
            }
            val t = readNativeTelemetry(double4, cfg)
            assertEquals(chooser, t.battleActiveBattler)
            return t.battleSwitchPick
        }
        assertEquals(0, pick(double = true, chooser = 2, picked = 0))
        assertEquals(-1, pick(double = true, chooser = 2, picked = 6))   // the first one isn't switching
        assertEquals(-1, pick(double = true, chooser = 0, picked = 0))   // its own turn to choose: nothing picked yet
        assertEquals(-1, pick(double = false, chooser = 0, picked = 0))
    }

    @Test fun `Gaia names its moves past FireRed's`() {
        activeGame = GameKind.GAIA
        assertEquals("Roost", lookupMove(355).name)
        assertEquals("Icicle Crash", lookupMove(510).name)
        assertEquals("Pound", lookupMove(1).name)
    }
}
