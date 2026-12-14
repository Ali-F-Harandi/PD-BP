package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Pokémon Heart and Soul Legends M9.16 and M9.17f (GameKind.HNS_LEGENDS): Heart and Soul's save booted in each (the
 * fixtures' READMEs). */
class HnsLegendsDecodeTest {
    @Test
    fun `party, bag, money and place`() = check("heart_and_soul_legends", NATIVE_HNS_LEGENDS)

    @Test
    fun `M9_17f`() = check("heart_and_soul_legends_m9_17f", NATIVE_HNS_LEGENDS_M9_17F)

    private fun check(fixture: String, cfg: NativeConfig) {
        activeGame = GameKind.HNS_LEGENDS
        val t = decodeNative(fixture, cfg)
        // The game's own party screen: SHIINOTIC Lv5, 21/21.
        assertEquals(listOf(Triple("SHIINOTIC", 5, 21)), t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals(21, t.party[0].hp)
        assertEquals(3000L, t.money)
        assertEquals("Cherrygrove City", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
        assert(t.items.isNotEmpty())
        t.items.forEach { assert(!itemName(it.itemId).startsWith("#")) { "item ${it.itemId}" } }
    }
}
