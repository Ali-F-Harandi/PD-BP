package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** battle INFO's damage ranges, worked out by hand with Gen 3's formula. */
class DamageRangeTest {
    private fun mon(level: Int, types: List<String>, stats: List<Int>, hp: Int = 100, maxHp: Int = 100, stages: List<Int>? = null) =
        MonView(1, "X", level, hp, maxHp, "", types, null, battleStats = stats, statStages = stages)

    @Test
    fun `Gen 3's formula, the same-type bonus, the matchup and the roll`() {
        activeGame = GameKind.FIRERED
        val you = mon(50, listOf("Water"), listOf(100, 100, 100, 120, 100))
        val foe = mon(50, listOf("Fire"), listOf(100, 100, 100, 100, 100), hp = 150, maxHp = 150)
        // Surf-like: power 95, Water (special in Gen 3), 2x on the foe.
        val mv = MoveView("A", "Water", 15, 95, vs = listOf(MoveVsFoe("F", "2x", 200)))
        // ((22 * 95 * 120 / 100) / 50 + 2) = 52; x1.5 = 78; x2 = 156 max, 132 min of 150 HP.
        val d = damageRange(you, foe, mv)!!
        assertEquals(88, d.minPct)
        assertEquals(104, d.maxPct)
        assertFalse(d.knocksOut)                           // 132 < 150
        assertTrue(damageRange(you, foe.copy(hp = 120), mv)!!.knocksOut)
        // +2 Sp. Atk doubles it (before the roll and rounding).
        assertTrue(damageRange(you.copy(statStages = listOf(0, 0, 0, 2, 0)), foe, mv)!!.minPct > 170)
    }

    @Test
    fun `nothing for status moves, a missing stat or an immune foe's zero`() {
        activeGame = GameKind.FIRERED
        val you = mon(50, listOf("Normal"), listOf(100, 100, 100, 100, 100))
        val foe = mon(50, listOf("Ghost"), listOf(100, 100, 100, 100, 100))
        assertNull(damageRange(you, foe, MoveView("G", "Normal", 30, 0, vs = listOf(MoveVsFoe("F", "1x", 100)))))
        assertNull(damageRange(you.copy(battleStats = null), foe, MoveView("T", "Normal", 35, 40, vs = listOf(MoveVsFoe("F", "1x", 100)))))
        assertEquals("0%", damageRange(you, foe, MoveView("T", "Normal", 35, 40, vs = listOf(MoveVsFoe("F", "0x", 0))))!!.label)
    }
}
