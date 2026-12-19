package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The Game Boy games' evolutions ([GbLearnsets.evolutions], the DEX's EVOLVE) on the player's own carts (`gb/` and `gbc/`
 * beside the GBA ROM folder, found by the start of their No-Intro names; each skipped where it isn't here): every kind of
 * evolution the games have, checked against what the games do.
 */
class GbEvolutionsTest {
    private val root = File(RETAIL_ROM_DIR).parentFile

    private fun cart(prefix: String): ByteArray? = listOf("gb", "gbc").asSequence()
        .flatMap { root.resolve(it).listFiles().orEmpty().sortedBy { f -> f.name }.asSequence() }
        .firstOrNull { it.isFile && it.name.startsWith(prefix) }?.readBytes()

    private fun reqs(table: Map<Int, List<EvoLink>>, from: Int, to: Int) = table[from].orEmpty().firstOrNull { it.to == to }?.reqs

    @Test
    fun gen1() {
        val carts = listOf(
            "Pokemon - Yellow Version" to POKEDEX_YELLOW,
            "Pokemon - Red Version (USA, Europe)" to POKEDEX_RED,
            "Pokemon - Blue Version (USA, Europe)" to POKEDEX_BLUE,
        ).mapNotNull { (n, t) -> cart(n)?.let { Triple(n, t, it) } }
        assumeTrue(carts.isNotEmpty())
        for ((name, t, rom) in carts) {
            assertTrue(name, hasEvolutions(t))
            val e = GbLearnsets.evolutions(t, rom)!!
            // Levels (BULBASAUR 16, IVYSAUR 32), a stone (PIKACHU + THUNDER STONE, item 0x21), a trade (KADABRA).
            assertEquals(name, listOf(EvoReq.Level(16)), reqs(e, 1, 2))
            assertEquals(name, listOf(EvoReq.Level(32)), reqs(e, 2, 3))
            assertEquals(name, listOf(EvoReq.UseItem(0x21)), reqs(e, 25, 26))
            assertEquals(name, listOf(EvoReq.Trade), reqs(e, 64, 65))
            // EEVEE: WATER (0x22), THUNDER (0x21), FIRE (0x20) STONE; the starters' last stages and MEW don't evolve.
            assertEquals(name, mapOf(134 to 0x22, 135 to 0x21, 136 to 0x20),
                e[133]!!.associate { it.to to (it.reqs.single() as EvoReq.UseItem).item })
            assertNull(name, e[3])
            assertNull(name, e[151])
            // Every link inside the 151, none to itself.
            assertTrue(name, e.values.flatten().all { it.to in 1..151 && it.to != it.from })
            assertEquals(name, 72, e.values.sumOf { it.size })
        }
    }

    @Test
    fun gen2() {
        val carts = listOf(
            "Pokemon - Crystal Version (USA, Europe)" to POKEDEX_CRYSTAL,
            "Pokemon - Gold Version (USA, Europe)" to GEN2_GOLD.pokedex!!,
            "Pokemon - Silver Version (USA, Europe)" to GEN2_SILVER.pokedex!!,
        ).mapNotNull { (n, t) -> cart(n)?.let { Triple(n, t, it) } }
        assumeTrue(carts.isNotEmpty())
        for ((name, t, rom) in carts) {
            assertTrue(name, hasEvolutions(t))
            val e = GbLearnsets.evolutions(t, rom)!!
            assertEquals(name, listOf(EvoReq.Level(16)), reqs(e, 1, 2))
            // A stone (PIKACHU + THUNDERSTONE 0x17), a plain trade (KADABRA), a trade holding an item (ONIX + METAL COAT 0x8F,
            // SLOWPOKE + KING'S ROCK 0x52, beside its level 37).
            assertEquals(name, listOf(EvoReq.UseItem(0x17)), reqs(e, 25, 26))
            assertEquals(name, listOf(EvoReq.Trade), reqs(e, 64, 65))
            assertEquals(name, listOf(EvoReq.Trade, EvoReq.Hold(0x8F)), reqs(e, 95, 208))
            assertEquals(name, listOf(EvoReq.Level(37)), reqs(e, 79, 80))
            assertEquals(name, listOf(EvoReq.Trade, EvoReq.Hold(0x52)), reqs(e, 79, 199))
            // Friendship at any time (GOLBAT, PICHU), by day (EEVEE -> ESPEON) and by night (UMBREON).
            assertEquals(name, listOf(EvoReq.LevelUp, EvoReq.Friendship), reqs(e, 42, 169))
            assertEquals(name, listOf(EvoReq.LevelUp, EvoReq.Friendship), reqs(e, 172, 25))
            assertEquals(name, listOf(EvoReq.LevelUp, EvoReq.Friendship, EvoReq.Time(EvoTime.DAY)), reqs(e, 133, 196))
            assertEquals(name, listOf(EvoReq.LevelUp, EvoReq.Friendship, EvoReq.Time(EvoTime.NIGHT)), reqs(e, 133, 197))
            assertEquals(name, 5, e[133]!!.size)
            // TYROGUE at 20: HITMONLEE when ATTACK > DEFENSE, HITMONCHAN when lower, HITMONTOP when equal.
            assertEquals(name, listOf(EvoReq.Level(20), EvoReq.Stats(1)), reqs(e, 236, 106))
            assertEquals(name, listOf(EvoReq.Level(20), EvoReq.Stats(-1)), reqs(e, 236, 107))
            assertEquals(name, listOf(EvoReq.Level(20), EvoReq.Stats(0)), reqs(e, 236, 237))
            assertNull(name, e[251])
            assertTrue(name, e.values.flatten().all { it.to in 1..251 && it.to != it.from })
        }
    }

    @Test
    fun cartsWithoutTheTablesAreLeftOut() {
        // No EvosAttacksPointers mapped: Crystal Legacy, Crystal Clear, Polished Crystal, the other languages.
        assertFalse(hasEvolutions(POKEDEX_CRYSTAL_LEGACY))
        assertFalse(hasEvolutions(POKEDEX_CRYSTAL_DE))
        assertNull(GbLearnsets.evolutions(POKEDEX_CRYSTAL_LEGACY, ByteArray(0x200000)))
        // A cart whose table doesn't read as one (BULBASAUR -> IVYSAUR at 16) gets none.
        assertNull(GbLearnsets.evolutions(POKEDEX_CRYSTAL, ByteArray(0x200000)))
    }
}
