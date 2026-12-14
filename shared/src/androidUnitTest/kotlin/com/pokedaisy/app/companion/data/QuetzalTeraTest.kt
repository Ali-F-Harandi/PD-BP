package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Quetzal Alpha 9 v1's Terastallization ([teraTyped]): a battler whose party slot has terastallized takes its Tera type as
 * its only type. The cases are the ones Quetzal+'s developers found in mGBA states of the game (2026-12-04), on bytes made
 * up here at the config's addresses: a foe Tera Water, the foe sent in after it (its battler's marker still set, its slot
 * not), the player's Tera Steel, Stellar, and a Tera type that isn't set.
 */
class QuetzalTeraTest {
    private val cfg = NATIVE_QUETZAL_V1
    private val struct = 0x02010000L

    private class Ram : MemoryReader {
        val bytes = HashMap<Long, Byte>()
        fun put(addr: Long, vararg b: Int) = b.forEachIndexed { i, v -> bytes[addr + i] = v.toByte() }
        override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { bytes[addr + it] ?: 0 }
    }

    private fun mon(type1: Int, type2: Int, hp: Int = 50) = BattleMon(
        species = 1, level = 50, type1 = type1, type2 = type2, hp = hp, maxHp = 100, status1 = 0,
        moves = IntArray(4), pp = IntArray(4),
    )

    /** gBattleStruct, battler [battler] at party slot [slot], [side]'s Tera bitmap, the slot's Tera type (+ 1). */
    private fun ram(battler: Int, slot: Int, side: Int, mask: Int, encoded: Int) = Ram().apply {
        put(cfg.battleStructPtr, 0x00, 0x00, 0x01, 0x02)
        put(cfg.battlerPartyIndexes + 2L * battler, slot, 0)
        put(struct + cfg.teraMaskOff + side, mask)
        // The battler's own marker (gBattleStruct + 0x263 + battler): set, which mustn't count by itself.
        put(struct + 0x263 + battler, 1)
        val party = if (side == 0) cfg.playerParty else cfg.enemyParty
        put(party + slot.toLong() * cfg.monStride + cfg.teraTypeOff, encoded)
    }

    @Test fun aFoeThatTerastallizedTakesItsTeraType() {
        // A GROUND foe in slot 2, Tera Water (11, stored 12): the enemy side's bitmap 4.
        val got = teraTyped(ram(battler = 1, slot = 2, side = 1, mask = 4, encoded = 12), cfg, 1, BATTLE_POS_OPPONENT_LEFT, mon(4, 4))
        assertEquals(11, got.type1)
        assertEquals(11, got.type2)
    }

    @Test fun theFoeSentInAfterItKeepsItsOwnTypes() {
        // Slot 3 comes in: the bitmap still says slot 2, the battler's own marker is still set.
        val before = mon(4, 4)
        assertSame(before, teraTyped(ram(battler = 1, slot = 3, side = 1, mask = 4, encoded = 12), cfg, 1, BATTLE_POS_OPPONENT_LEFT, before))
    }

    @Test fun thePlayersTeraCounts() {
        // PSYCHIC (14) in slot 5, Tera Steel (8, stored 9): the player side's bitmap 32.
        val got = teraTyped(ram(battler = 0, slot = 5, side = 0, mask = 32, encoded = 9), cfg, 0, BATTLE_POS_PLAYER_LEFT, mon(14, 14))
        assertEquals(8, got.type1)
        assertEquals(8, got.type2)
    }

    @Test fun stellarAndAnUnsetTypeKeepTheBattlersTypes() {
        val before = mon(5, 11)
        assertSame(before, teraTyped(ram(1, 0, 1, 1, encoded = 20), cfg, 1, BATTLE_POS_OPPONENT_LEFT, before))
        assertSame(before, teraTyped(ram(1, 0, 1, 1, encoded = 10), cfg, 1, BATTLE_POS_OPPONENT_LEFT, before))
        assertSame(before, teraTyped(ram(1, 0, 1, 1, encoded = 0), cfg, 1, BATTLE_POS_OPPONENT_LEFT, before))
    }

    @Test fun aGameWithoutTeraIsLeftAlone() {
        val before = mon(4, 4)
        assertSame(before, teraTyped(ram(1, 2, 1, 4, 12), NATIVE_QUETZAL, 1, BATTLE_POS_OPPONENT_LEFT, before))
    }

    @Test fun aFaintedBattlerIsLeftAlone() {
        val before = mon(4, 4, hp = 0)
        assertSame(before, teraTyped(ram(1, 2, 1, 4, 12), cfg, 1, BATTLE_POS_OPPONENT_LEFT, before))
    }
}
