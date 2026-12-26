package com.pokedaisy.app.companion.data

import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Pokémon FireRed Reignited v2.19.5: Bruhcation's pokefireredlegacy, FireRed rev 0 rebuilt with agbcc (its tag builds the
 * release byte for byte), run as FIRERED with its own names, moves and growth rates (ActiveTables' fireRedHack,
 * FireRedReignitedGen.kt). Its fixtures are a retail FireRed save rewritten to its longer SaveBlock1
 * (scripts/convert_save_firered_reignited.py) and a scripted wild battle on it.
 */
class FireRedReignitedDecodeTest {
    @After fun tearDown() {
        fireRedHack = null
    }

    private fun use() {
        activeGame = GameKind.FIRERED
        fireRedHack = fireRedHackFor(NATIVE_FIRERED_REIGNITED)
    }

    @Test
    fun `a converted retail save - party, bag, money and map`() {
        use()
        val t = decodeNative("firered_reignited", NATIVE_FIRERED_REIGNITED)
        assertEquals(
            listOf(
                Triple("CHARIZARD", 87, 257), Triple("MEOWTH", 19, 46), Triple("VOLTORB", 14, 38),
                Triple("PIDGEOTTO", 19, 56), Triple("GYARADOS", 21, 73), Triple("RHYHORN", 25, 82),
            ),
            t.party.map { Triple(speciesName(it.species).uppercase(), it.level, it.maxHp) },
        )
        assertEquals(t.party.map { it.maxHp }, t.party.map { it.hp })
        assertEquals(listOf("FLAMETHROWER", "DRAGON CLAW", "BLAST BURN", "WING ATTACK"), t.party[0].moves.map { lookupMove(it).name.uppercase() })
        assertEquals(
            listOf("MOON STONE" to 2, "MAX ETHER" to 1, "FRESH WATER" to 1, "MAX REVIVE" to 1, "NUGGET" to 1),
            t.items.take(5).map { itemName(it.itemId).uppercase() to it.quantity },
        )
        assertTrue(t.items.any { itemName(it.itemId).uppercase() == "BICYCLE" })
        assertEquals(334498L, t.money)
        assertEquals("CINNABAR ISLAND", activeMapSecData[t.regionMapSectionId]?.name?.uppercase())
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle`() {
        use()
        val ram = FixtureMemoryReader.load("firered_reignited_battle")
        val t = decodeNative("firered_reignited_battle", NATIVE_FIRERED_REIGNITED)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("CHARIZARD" to 87, speciesName(me.species).uppercase() to me.level)
        assertEquals("PIDGEY" to 5, speciesName(foe.species).uppercase() to foe.level)
        assertEquals(listOf("FLAMETHROWER", "DRAGON CLAW", "BLAST BURN", "WING ATTACK"), me.moves.map { lookupMove(it).name.uppercase() })
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_FIRERED_REIGNITED))
    }

    /** The helpers that look for retail's agbcc code find it in the rebuild (each played or called headless: ROM_FEATURES'
     * note); POKéMON CENTER through its own HealPlayerParty, which leaves a Nuzlocke run's dead Pokemon fainted. */
    @Test
    fun `the helpers find their code`() {
        val f = File(RETAIL_ROM_DIR + ROM)
        assumeTrue("no FireRed Reignited ROM", f.isFile)
        val p = f.path.toPath()
        assertEquals(0x02038818L, WildEncounters.find(p))
        assertEquals(3, ReusableTms.find(p).size)
        assertFalse(ReusableTms.alreadyReusable(p))
        assertNotNull(InstantText.find(p))
        assertNotNull(HmFree.find(p))
        assertNotNull(ExpShare.find(p))
        assertNotNull(LevelCap.find(p))
        val quiet = QuietPatches.find(p)
        assertNotNull(quiet?.beep)
        assertNotNull(quiet?.poison)
        assertNotNull(AlwaysCatch.find(p))
        assertNotNull(BattleBall.find(p, 0x08030FE0L, 0x03005000L))
        val center = PokemonCenter.find(p)
        assertNotNull(center)
        assertEquals(0x0816E178L, center!!.specials)
        assertNotNull(center.relearn)
        assertNotNull(center.nickname)
        assertNotNull(center.forget)
        // Its Safari Ball's bonus is its own (25 for retail's 15) and its ball throw is built otherwise: no chance shown.
        assertNull(withRomFile(p) { CatchChance.find(FileLittleEndian(it)) })
        assertEquals(BuiltInCheats.Kind.entries.toList(), BuiltInCheats.supported(NATIVE_FIRERED_REIGNITED))
    }

    /** WILD PIN on its vanilla wild headers: Route 1's grass (3.19) pinned to RATTATA. Played headless with this block's
     * slots made species 1 (`romblocks`): the next wild Pokemon in Route 1's grass was it, at a slot's level. */
    @Test
    fun `a wild pin on Route 1`() {
        assertTrue(WildPin.offered(GUIDE_TABLES_FIRERED_REIGNITED))
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM)
        assumeTrue("no FireRed Reignited ROM", rom != null)
        PokedexSource.reader = rom!!
        val slots = GuideRomSource.pinSlots(GUIDE_TABLES_FIRERED_REIGNITED, WildPin.Method.LAND, 3, 19)!!
        val pin = WildPin.pin(19, 3, 19, 0, slots)!!
        println("PIN " + pin.toText())
        assertEquals(19, pin.species)
    }

    private companion object {
        const val ROM = "Pokemon FireRed Reignited (v2.19.5).gba"
    }
}
