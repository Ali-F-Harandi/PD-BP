package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The party menu's PKRS (Discord: an Emerald player's Pokérus never showed): GetMonAilment's order, as [MonView.partyAilment]. */
class PokerusTest {
    private fun mon(hp: Int = 20, status: String = "", pokerus: Int = 0) =
        MonView(species = 1, name = "A", level = 5, hp = hp, maxHp = 20, status = status, types = emptyList(), iconAsset = null, pokerus = pokerus)

    @Test
    fun `PKRS while its days count, under a status and fainting`() {
        assertEquals("", mon().partyAilment)
        assertEquals("PKRS", mon(pokerus = 0x12).partyAilment) // strain 1, 2 days left
        assertEquals("", mon(pokerus = 0x10).partyAilment) // cured: the game's party menu shows nothing
        assertEquals("PSN", mon(status = "PSN", pokerus = 0x12).partyAilment)
        assertEquals("FNT", mon(hp = 0, pokerus = 0x12).partyAilment)
    }
}
