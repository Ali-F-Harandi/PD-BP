package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Pokémon RougeRogue v1.0.2: pokeemerald-expansion 1.16.4 (NATIVE_ROUGEROGUE), its names read from the player's ROM
 * (ROUGEROGUE_ROM_TEXT). One run played headless (the fixtures' READMEs say what the game's own screens show). */
class RougeRogueDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon RougeRogue (v1.0.2).gba")
        assumeTrue("Pokemon RougeRogue (v1.0.2).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.ROUGEROGUE
        emeraldHack = ROUGEROGUE_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `the saved run - wave 5's trainer battle`() {
        val t = decodeNative("rougerogue_trainer", NATIVE_ROUGEROGUE)
        // Its battle screen and party: Phantump Lv8 27/27 (TACKLE 16/35 PP), Skwovet Lv6 16/25; the foe's Bidoof and Patrat, Lv7.
        assertEquals(listOf("Phantump" to 8, "Skwovet" to 6), t.party.map { speciesName(it.species) to it.level })
        assertEquals(listOf(27, 27, 16, 25), listOf(t.party[0].hp, t.party[0].maxHp, t.party[1].hp, t.party[1].maxHp))
        assertEquals("Tackle", emeraldHack?.moves?.get(t.party[0].moves[0])?.name)
        assertEquals("Astonish", emeraldHack?.moves?.get(t.party[0].moves[1])?.name)
        assertEquals(1000L, t.money)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Phantump", 8, 27), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals("Bidoof" to 7, speciesName(foe.species) to foe.level)
        assertEquals(listOf("Bidoof", "Patrat"), t.enemyParty.map { speciesName(it.species) })
        // Its bag holds the run's Poké Balls (bought between waves); the other rewards are held items.
        assertEquals(listOf(1 to 14), t.items.map { it.itemId to it.quantity })
        assertEquals("Poké Ball", emeraldHack?.items?.get(1))
    }

    @Test fun `wave 3's wild battle`() {
        val t = decodeNative("rougerogue_battle", NATIVE_ROUGEROGUE)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Phantump", 6, 22), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(Triple("Skwovet", 4, 14), Triple(speciesName(foe.species), foe.level, foe.hp))
        assertEquals(20, foe.maxHp)
        // Its battle bag's POKé BALLS pocket: Poké Ball × 10.
        assertEquals(listOf(1 to 10), t.items.map { it.itemId to it.quantity })
    }

    @Test fun `the reward screen after wave 3`() {
        val t = decodeNative("rougerogue", NATIVE_ROUGEROGUE)
        // The Skwovet just caught joins at Lv4 14/20; Phantump grew to Lv7.
        assertEquals(listOf("Phantump" to 7, "Skwovet" to 4), t.party.map { speciesName(it.species) to it.level })
        assertEquals(1000L, t.money)
        assertEquals(listOf(1 to 9), t.items.map { it.itemId to it.quantity }) // one thrown to catch it
        assertFalse(t.party.any { it.isEgg })
    }
}
