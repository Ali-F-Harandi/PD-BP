package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import kotlin.test.Test
import kotlin.test.assertEquals

/** The party screen's BEST: in a single battle staying in can win; in a double the pick is from the bench. */
class RecommendedSwitchTest {
    private fun mon(name: String, power: Int, personality: Long, hp: Int = 30) =
        MonView(species = 1 + personality.toInt(), name = name, level = 30, hp = hp, maxHp = 30, status = "",
            types = listOf("NORMAL"), iconAsset = null, personality = personality,
            moves = listOf(MoveView("HIT", "NORMAL", pp = 10, power = power, id = 1)))

    private val strongOut = mon("STRONG", 120, 1)
    private val faintedOut = mon("FAINTED", 90, 2, hp = 0)
    private val weakBench = mon("WEAK", 40, 3)
    private val goodBench = mon("GOOD", 80, 4)
    private val party = listOf(strongOut, faintedOut, weakBench, goodBench)
    private val foe = mon("FOE", 50, 9)

    @Test
    fun aSingleBattleCanSayStayIn() {
        assertEquals("STRONG", recommendedSwitch(party, foe, listOf(strongOut))?.name)
    }

    @Test
    fun aDoubleBattlesPickIsNeverThePartnerOut() {
        // A faint's replacement: the partner that's out is the strongest, but it can't be sent in.
        assertEquals("GOOD", recommendedSwitch(party, foe, listOf(strongOut, faintedOut))?.name)
    }
}
