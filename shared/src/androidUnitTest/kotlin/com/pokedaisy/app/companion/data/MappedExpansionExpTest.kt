package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MappedExpansionExpTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @After fun restoreGame() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `Crestfall Piplup shows total and remaining EXP`() {
        useProfile(GameKind.CRESTFALL, 393, "Piplup", 3)

        val progress = partyMonView(mon(393, level = 10, exp = 600)).exp

        assertEquals(ExpProgress(600, 560, 742), progress)
        assertEquals(142L, progress?.toNext)
    }

    @Test fun `Petalburg Dynasty Pikipek uses its mapped medium fast curve`() {
        useProfile(GameKind.PETALBURG_DYNASTY, 731, "Pikipek", 0)

        val progress = partyMonView(mon(731, level = 5, exp = 125)).exp

        assertEquals(ExpProgress(125, 125, 216), progress)
        assertEquals(91L, progress?.toNext)
    }

    @Test fun `mapped species without a verified rate leave EXP unknown`() {
        useProfile(GameKind.CRESTFALL, 393, "Piplup", 6)

        assertNull(partyMonView(mon(393, level = 10, exp = 600)).exp)
        // Unnamed slots in the mapped table contain zero by default.
        assertNull(partyMonView(mon(25, level = 5, exp = 125)).exp)
        assertNull(partyMonView(mon(731, level = 5, exp = 125)).exp)

        emeraldHack = null
        assertNull(partyMonView(mon(393, level = 10, exp = 600)).exp)
    }

    @Test fun `a mapped level 100 party mon has no remaining EXP`() {
        useProfile(GameKind.PETALBURG_DYNASTY, 731, "Pikipek", 0)

        val progress = partyMonView(mon(731, level = 100, exp = 1_000_000)).exp

        assertEquals(ExpProgress(1_000_000, 1_000_000, 1_000_000), progress)
        assertEquals(0L, progress?.toNext)
    }

    private fun useProfile(game: GameKind, species: Int, name: String, rate: Byte) {
        activeGame = game
        emeraldHack = HackText(
            species = mapOf(species to name),
            types = emptyMap(),
            moves = emptyMap(),
            items = emptyMap(),
            mapSecs = emptyMap(),
            growthRates = ByteArray(species + 1).also { it[species] = rate },
        )
    }

    private fun mon(species: Int, level: Int, exp: Long) = Mon(
        species, level, hp = 1, maxHp = 1, status = 0, moves = IntArray(4), pp = IntArray(4), exp = exp,
    )
}
