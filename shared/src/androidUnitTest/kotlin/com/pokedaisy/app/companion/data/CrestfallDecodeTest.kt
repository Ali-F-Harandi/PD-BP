package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Pokémon Crestfall 2.1.0: pokeemerald-expansion 1.17.2, 2.0.0 rebuilt (NATIVE_CRESTFALL_V2_1_0) and its names read from
 * the player's ROM (CRESTFALL_V2_1_0_ROM_TEXT). A new game played headless (the fixtures' READMEs say what the game's own
 * screens show). */
class CrestfallDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Crestfall (v2.1.0).gba")
        assumeTrue("Pokemon Crestfall (v2.1.0).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.CRESTFALL
        emeraldHack = CRESTFALL_V2_1_0_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `the save - party and place`() {
        val t = decodeNative("crestfall", NATIVE_CRESTFALL_V2_1_0)
        // The opening battle's Salamence, copied into the party on the field (the fixture's README).
        assertEquals(listOf(Triple("Salamence", 50, 156)), t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals(156, t.party[0].hp)
        // The place, as the game's own save window names it.
        assertEquals("MINSI CITY", emeraldHack?.mapSecs?.get(t.regionMapSectionId)?.uppercase())
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `the opening battle`() {
        val t = decodeNative("crestfall_battle", NATIVE_CRESTFALL_V2_1_0)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Salamence", 50, 156), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals("Gyarados" to 50, speciesName(foe.species) to foe.level)
        assertEquals("Gyarados", speciesName(t.enemyParty.first().species))
    }
}
