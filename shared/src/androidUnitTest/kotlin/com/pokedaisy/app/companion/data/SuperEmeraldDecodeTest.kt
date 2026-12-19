package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Pokémon Super Emerald v1.8: pokeemerald-expansion 1.18.0 (NATIVE_SUPER_EMERALD), its names read from the player's ROM
 * (SUPER_EMERALD_ROM_TEXT). Retail Emerald's save loaded in it and saved in game (the fixtures' READMEs say what the game's own
 * screens show). */
class SuperEmeraldDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Super Emerald (v1.8).gba")
        assumeTrue("Pokemon Super Emerald (v1.8).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.SUPER_EMERALD
        emeraldHack = SUPER_EMERALD_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
        resetNativeBagCache()
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
        resetNativeBagCache()
    }

    @Test fun `the field - its party screen, money, place and bag`() {
        val t = decodeNative("super_emerald", NATIVE_SUPER_EMERALD)
        // Its party screen: KADABRA Lv36 81/81, MANECTRIC Lv36 108/108, TRAPINCH Lv27 65/65, BLAZIKEN Lv44 145/145, PELIPPER
        // Lv43 120/120, DOTS Lv11 30/30; retail Emerald's species ids read as the hack's own.
        assertEquals(listOf("Kadabra", "Solrock", "Cacturne", "Gardevoir", "Manectric", "Azurill"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(36, 36, 27, 44, 43, 11), t.party.map { it.level })
        assertEquals(listOf(81, 108, 65, 145, 120, 30), t.party.map { it.maxHp })
        assertTrue(t.party.all { it.hp == it.maxHp })
        assertFalse(t.inBattle)
        assertEquals("Route 114", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertEquals(185092L, t.money)
        // Its bag's ITEMS pocket, in the game's order: 12-byte gBagPockets records (bagPocketStride).
        val items = t.items.filter { it.pocket == POCKET_ITEMS }.take(8).map { emeraldHack?.items?.get(it.itemId) to it.quantity }
        assertEquals(listOf("Repeat Ball" to 2, "Friend Ball" to 4, "Moon Ball" to 3, "Dream Ball" to 4, "Genius Feather" to 1,
            "Swift Feather" to 1, "Ability Capsule" to 2, "Resist Feather" to 1), items)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle`() {
        val t = decodeNative("super_emerald_battle", NATIVE_SUPER_EMERALD)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Kadabra", 36, 81), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals("Pidgey" to 5, speciesName(foe.species) to foe.level)
    }
}
