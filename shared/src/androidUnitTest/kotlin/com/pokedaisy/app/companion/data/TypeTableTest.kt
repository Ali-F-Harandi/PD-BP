package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The TYPES tab's charts ([TypeTable]): the official three as the games have them, and a game's own. */
class TypeTableTest {
    @After fun back() { activeGame = GameKind.FIRERED }

    private fun TypeTable.type(name: String) = types.first { it.name.equals(name, ignoreCase = true) }
    private fun List<TypeMatchup>.of() = associate { it.type.lowercase() to it.pct }

    @Test fun `a type of two, the hardest hits first`() {
        val t = TypeTable.of(StandardChart.GEN2)
        val m = t.against(t.type("Fire"), t.type("Flying"))
        assertEquals("rock", m.weaknesses.first().type.lowercase())
        assertEquals(mapOf("rock" to 400, "water" to 200, "electric" to 200), m.weaknesses.of())
        assertEquals(25, m.resistances.of()["grass"])
        assertEquals(mapOf("ground" to 0), m.immunities.of())
        // The same type twice is that type.
        assertEquals(t.against(t.type("Fire"), null).weaknesses, t.against(t.type("Fire"), t.type("Fire")).weaknesses)
    }

    @Test fun `the official charts by generation`() {
        val g1 = TypeTable.of(StandardChart.GEN1); val g2 = TypeTable.of(StandardChart.GEN2); val g6 = TypeTable.of(StandardChart.GEN6)
        assertEquals(listOf(15, 17, 18), listOf(g1, g2, g6).map { it.types.size })
        // Gen 1: Ghost does nothing to Psychic, Bug and Poison hit each other hard.
        assertEquals(0, g1.from(g1.type("Ghost")).immunities.of()["psychic"])
        assertEquals(200, g1.from(g1.type("Poison")).weaknesses.of()["bug"])
        // Steel resists Ghost and Dark until Gen 6, which has Fairy.
        assertEquals(50, g2.against(g2.type("Steel"), null).resistances.of()["dark"])
        val steel = g6.against(g6.type("Steel"), null)
        assertFalse("dark" in steel.resistances.of() || "ghost" in steel.resistances.of())
        assertEquals(mapOf("poison" to 200, "steel" to 200), g6.against(g6.type("Fairy"), null).weaknesses.of())
        assertEquals(mapOf("dragon" to 0), g6.against(g6.type("Fairy"), null).immunities.of())
        // Gen 6 whole: 51 super effective, 61 not very, 8 without effect.
        assertEquals(Triple(51, 61, 8), g6.types.map { g6.from(it) }.let { l ->
            Triple(l.sumOf { it.weaknesses.size }, l.sumOf { it.resistances.size }, l.sumOf { it.immunities.size })
        })
    }

    @Test fun `a game's own chart, and none for a ROM that isn't read`() {
        activeGame = GameKind.FIRERED
        val fr = TypeTable.ofGame(unsupported = false)!!
        assertTrue(fr.own)
        assertEquals(17, fr.types.size)
        assertNull(TypeTable.ofGame(unsupported = true))
        activeGame = GameKind.TMT2
        val tmt2 = TypeTable.ofGame(unsupported = false)!!
        assertEquals(typeNamesTmt2.size, tmt2.types.size)
        // As the battle tab counts it, its REVERSE type included.
        val rev = tmt2.types.first { it.id == TMT2_REVERSE_TYPE }
        for (t in tmt2.types) for (b in listOf(null, rev)) {
            val old = typeMatchups(t.id, b?.id ?: TYPE_NONE)
            val new = tmt2.against(t, b)
            assertEquals(old.weaknesses.toSet(), new.weaknesses.toSet())
            assertEquals(old.resistances.toSet(), new.resistances.toSet())
            assertEquals(old.immunities.toSet(), new.immunities.toSet())
        }
        // Yellow's chart has a BIRD no Pokémon is.
        activeGame = GameKind.YELLOW
        assertEquals(15, TypeTable.ofGame(unsupported = false)!!.types.size)
    }
}
