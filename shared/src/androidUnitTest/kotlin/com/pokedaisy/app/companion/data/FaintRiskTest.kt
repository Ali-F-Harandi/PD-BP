package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** battle INFO's two KO marks: "KO" when even the lowest damage roll faints the foe, "KO?" when only a high one does. */
class FaintRiskTest {
    private fun mon(types: List<String>, stats: List<Int>, hp: Int, maxHp: Int) =
        MonView(1, "X", 34, hp, maxHp, "", types, null, battleStats = stats)

    @Test
    fun `a KO on a high roll only is KO?`() {
        val prior = activeGame
        try {
            activeGame = GameKind.EMERALD
            // Lv34, Sp. Atk 99, a 90-power Psychic move with the same-type bonus into Sp. Def 48:
            // ((15 * 90 * 99 / 48) / 50 + 2) = 57, x1.5 = 85 at the highest roll, 72 at the lowest.
            val you = mon(listOf("Psychic"), listOf(56, 55, 85, 99, 91), hp = 109, maxHp = 109)
            val mv = MoveView("P", "Psychic", 10, 90, vs = listOf(MoveVsFoe("F", "1x", 100)))
            val foe = mon(listOf("Water"), listOf(35, 40, 71, 33, 48), hp = 74, maxHp = 74)

            val maybe = damageRange(you, foe, mv)!!
            assertTrue(maybe.mayKnockOut)
            assertFalse(maybe.knocksOut)
            assertEquals("KO?", maybe.label)

            val sure = damageRange(you, foe.copy(hp = 50), mv)!!
            assertTrue(sure.knocksOut)
            assertFalse(sure.mayKnockOut)
            assertEquals("KO", sure.label)

            val healthy = damageRange(you, foe.copy(hp = 100, maxHp = 100), mv)!!
            assertFalse(healthy.knocksOut)
            assertFalse(healthy.mayKnockOut)
            assertEquals("72-85%", healthy.label)
        } finally {
            activeGame = prior
        }
    }
}
