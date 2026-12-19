package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * NATIVE_EMERALD_ROGUE_VANILLA (Emerald Rogue v2.2.1-Vanilla) on headless captures of a new game played in it (the
 * `emerald_rogue_vanilla` fixtures' READMEs): its own ids are retail Emerald's species and moves, its items its own.
 */
class EmeraldRogueVanillaDecodeTest {
    private val cfg = NATIVE_EMERALD_ROGUE_VANILLA

    @Before fun setUp() {
        activeGame = GameKind.EMERALD_ROGUE
        rogueVanilla = true
    }

    @After fun tearDown() {
        activeGame = GameKind.FIRERED
        rogueVanilla = false
    }

    @Test
    fun `party, bag, money and place match the game's own screens`() {
        val t = decodeNative("emerald_rogue_vanilla", cfg)
        // The game's party menu: PIKACHU Lv10 27/27, TREECKO Lv7 23/23 (its count byte reads 6, the four empty slots skipped).
        assertEquals(listOf(25 to 10, 277 to 7), t.party.map { it.species to it.level })
        assertEquals(listOf(27 to 27, 23 to 23), t.party.map { it.hp to it.maxHp })
        assertEquals(listOf("PIKACHU", "TREECKO"), t.party.map { speciesName(it.species) })
        // The bag's POKé BALLS pocket: 10 Poke Balls and 6 Rogue Balls (item 13, Rogue's own).
        assertEquals(listOf(Item(4, 10, POCKET_POKE_BALLS), Item(13, 6, POCKET_POKE_BALLS)), t.items)
        assertEquals("ROGUE BALL", itemName(13))
        assertEquals("POTION", itemName(14))
        assertEquals(0L, t.money)
        assertEquals(0, t.regionMapSectionId) // the hub
        assertEquals(2 to 2, t.mapGroup to t.mapNum)
        assertEquals("The Pokémon HuA", t.mapSecName) // SaveBlock2.pokemonHubName, as the game stores it
    }

    @Test
    fun `a wild battle at the action menu`() {
        val t = decodeNative("emerald_rogue_vanilla_battle", cfg)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]!!
        assertEquals(25 to 10, me.species to me.level)
        assertEquals(27 to 27, me.hp to me.maxHp)
        assertEquals(13 to 13, me.type1 to me.type2) // Electric
        assertEquals(listOf(45, 84, 39, 86), me.moves.toList()) // GROWL, THUNDERSHOCK, TAIL WHIP, THUNDER WAVE
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]!!
        assertEquals(286 to 8, foe.species to foe.level) // POOCHYENA, scaled from 7 by the game
        assertEquals(25 to 25, foe.hp to foe.maxHp)
        assertEquals(listOf(33, 336), foe.moves.filter { it != 0 }) // TACKLE, HOWL
        assertEquals("POOCHYENA", speciesName(foe.species))
    }

    @Test
    fun `its tables - retail's ids and chart, its own moves and items`() {
        assertEquals(MoveInfo("THUNDERSHOCK", 13, 40), activeMoveData[84])
        assertEquals(MoveInfo("AIR SLASH", 2, 75), activeMoveData[355])
        assertEquals("LINK CABLE", itemName(377))
        assertEquals("Adventure", activeMapSecData[1]?.name)
        assertEquals(200, typeMultiplierPct(13, 11, 11)) // Electric on Water
        assertEquals(50, typeMultiplierPct(7, 8, 8)) // Gen 3: Steel still resists Ghost
    }

    @Test
    fun `money is the save's, encrypted with its key`() {
        // The same save after the game's own addmoney 12345 (run headless): SaveBlock1 +0x4A8 ^ SaveBlock2 +0x4C.
        val t = decodeNative("emerald_rogue_vanilla_money", cfg)
        assertEquals(12345L, t.money)
    }

    @Test
    fun `map shape and the dex follow the ROM`() {
        val rom = RomFileReader.load(File(File(RomFileReader.FIRERED_REV1_PATH).parentFile, "Pokemon Emerald Rogue (v2.2.1-Vanilla).gba").path)
        assumeTrue("no Rogue Vanilla ROM on this machine", rom != null)
        val ram = FixtureMemoryReader.load("emerald_rogue_vanilla")
        val both = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) =
                if (addr >= 0x08000000L) rom!!.readCoreMemory(addr, size) else ram.readCoreMemory(addr, size)
        }
        assertTrue(readMapShape(both, cfg.mapHeader) != null)
        assertTrue(pokedexMatchesRom(both, POKEDEX_EMERALD_ROGUE_VANILLA))
    }
}
