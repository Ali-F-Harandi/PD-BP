package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Pokémon Homestead v1.0.1: pokeemerald-expansion 1.16.3 (NATIVE_HOMESTEAD), its names read from the player's ROM
 * (HOMESTEAD_ROM_TEXT). A new game played headless (the fixtures' READMEs say what the game's own screens show). */
class HomesteadDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Homestead (v1.0.1).gba")
        assumeTrue("Pokemon Homestead (v1.0.1).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.HOMESTEAD
        emeraldHack = HOMESTEAD_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `the save - the party it starts with`() {
        val t = decodeNative("homestead", NATIVE_HOMESTEAD)
        // Its battle party screen: Pichu Lv3, Azurill, Tyrogue Lv4, Buneary Lv7.
        assertEquals(listOf("Pichu", "Azurill", "Tyrogue", "Buneary"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(3, 4, 7), listOf(t.party[0].level, t.party[2].level, t.party[3].level))
        assertEquals(15, t.party[0].maxHp)
        assertTrue(t.party.all { it.hp == it.maxHp })
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `the party screen fixture`() {
        val t = decodeNative("homestead_party", NATIVE_HOMESTEAD)
        assertEquals(listOf("Cyndaquil" to 12, "Pikachu" to 10, "Charizard" to 36, "Buneary" to 7), t.party.map { speciesName(it.species) to it.level })
        assertEquals(3000L, t.money)
        assertEquals("The Daycare", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle`() {
        val t = decodeNative("homestead_battle", NATIVE_HOMESTEAD)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Pichu", 3, 15), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(15, me.maxHp)
        assertEquals("Pidgey" to 5, speciesName(foe.species) to foe.level)
    }
}
