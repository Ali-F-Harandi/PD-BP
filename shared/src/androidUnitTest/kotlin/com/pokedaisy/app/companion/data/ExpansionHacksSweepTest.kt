package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MoveSplit's categories and ExpansionMoveEffects' effects on the other newer-engine hacks' ROMs (each skips without its
 * file): Emerald Imperium (expansion 1.10: its recoil a field of its own, Beat Up sharing 2-5 hits' number), SoulGold
 * v1.2.1, Ceruleum (Mind Blown sharing Explosion's Damp bit) and RecordKeepers.
 */
class ExpansionHacksSweepTest {
    private val prior = activeGame
    @After fun tearDown() { activeGame = prior; MoveSplit.use(null); ExpansionMoveEffects.use(null) }

    private fun effects(file: String, kind: GameKind, cfg: NativeConfig): Array<MoveEffect?>? {
        val rom = File(RETAIL_ROM_DIR + file).takeIf { it.isFile } ?: return null
        activeGame = kind
        val reader = RomFileReader.load(rom.path)!!
        val cats = MoveSplit.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData)
        assertNotNull("$file: gMovesInfo didn't check out", cats)
        MoveSplit.use(cats)
        listOf(33, 89, 44).forEach { assertEquals("$file move $it", MoveKind.PHYSICAL, MoveSplit.kind(it)) }
        listOf(52, 57, 94, 247).forEach { assertEquals("$file move $it", MoveKind.SPECIAL, MoveSplit.kind(it)) }
        assertEquals(MoveKind.STATUS, MoveSplit.kind(45))
        val fx = ExpansionMoveEffects.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, cats!!.size)
        assertNotNull("$file: no effects learned", fx)
        return fx
    }

    private fun Array<MoveEffect?>.ids(p: (MoveEffect) -> Boolean) = indices.filter { this[it]?.let(p) == true }

    /** What every one of these builds has the same: self-faint, one-hit KOs, 2-5 hits, recoil, the fixed ones. */
    private fun common(file: String, fx: Array<MoveEffect?>, ohko: List<Int> = listOf(12, 32, 90, 329)) {
        assertEquals(file, listOf(120, 153, 515, 730), fx.ids { it.selfFaint })
        assertEquals(file, ohko, fx.ids { it.ohko })
        val twoToFive = listOf(3, 4, 31, 42, 131, 140, 154, 198, 292, 331, 333, 350, 541)
        assertTrue("$file 2-5 hits: ${fx.ids { it.hitsMax == 5 }}", fx.ids { it.hitsMin == 2 && it.hitsMax == 5 }.containsAll(twoToFive))
        assertEquals(file, 4, fx[36]!!.recoilDiv); assertEquals(3, fx[38]!!.recoilDiv); assertEquals(2, fx[457]!!.recoilDiv)
        assertEquals(3, fx[394]!!.recoilDiv)                                              // Flare Blitz
        assertEquals(FixedDamage.LEVEL, fx[69]!!.fixed); assertEquals(20, fx[49]!!.amount); assertEquals(FixedDamage.HALF_HP, fx[162]!!.fixed)
        assertEquals(2, fx[24]!!.hitsMax); assertEquals(2, fx[24]!!.hitsMin)          // Double Kick
        assertTrue(fx[202]!!.drains); assertTrue(fx[480]!!.alwaysCrit); assertEquals(1, fx[63]!!.recharge)
        assertEquals(1, fx[76]!!.charge); assertEquals(listOf(1, 4), fx[370]!!.selfDrops)
        assertTrue(fx[673]?.selfFaint != true)                                          // Mind Blown costs HP, never faints
    }

    @Test fun `Emerald Imperium`() {
        val fx = effects("Pokemon Emerald Imperium (v1.3.1).gba", GameKind.IMPERIUM, NATIVE_IMPERIUM) ?: return
        common("Imperium", fx)
        assertTrue(fx[251]?.hitsMax != 5)                                               // Beat Up isn't 2-5 hits
    }

    @Test fun `SoulGold v1_2_1`() {
        val fx = effects("Pokemon SoulGold (v1.2.1).gba", GameKind.SOULGOLD, NATIVE_SOULGOLD_V1_2_1) ?: return
        // Its one-hit KO moves are plain 150-power hits in its table (an additional effect of their own on top), so
        // they're worked out as the hits the table says.
        common("SoulGold", fx, ohko = emptyList())
    }

    @Test fun `Ceruleum`() {
        val fx = effects("Pokemon Ceruleum (v1.1.1) (Alt 1).gba", GameKind.CERULEUM, NATIVE_CERULEUM_ALT) ?: return
        common("Ceruleum", fx)
    }

    @Test fun `RecordKeepers`() {
        val fx = effects("Pokemon RecordKeepers (v1.2.1).gba", GameKind.RECORDKEEPERS, NATIVE_RECORDKEEPERS) ?: return
        common("RecordKeepers", fx)
    }
}
