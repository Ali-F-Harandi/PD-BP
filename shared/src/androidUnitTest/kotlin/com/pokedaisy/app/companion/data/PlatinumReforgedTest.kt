package com.pokedaisy.app.companion.data

import com.pokedaisy.app.GameTitleCatalog
import com.pokedaisy.app.NdsBattleTaps
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Platinum Reforged ([PlatinumReforged]): US Platinum rebuilt from source under retail's header, run as a port of Platinum with a
 * code of its own ([dsCartCode]), its battles on Black 2's engine ([Gen4Config.gen5Battle]). The platinum_reforged fixtures' READMEs
 * say what its screens showed.
 */
class PlatinumReforgedTest {
    private val nds = File(System.getProperty("user.home"), "Downloads/Game ROMs & Emulation/nds")
    private val rom = File(nds, "Pokemon Platinum Reforged (v0.7.4-beta).nds")
    private val port = DsPorts.of(PlatinumReforged.CODE, PlatinumReforged.REV)!!
    private val cfg = DsPorts.gen4Config(port)!!

    private fun read(fixture: String): Telemetry {
        activeGame = GameKind.PLATINUM
        romLanguage = 'E'
        romGameCode = PlatinumReforged.CODE
        return readGen4Telemetry(FixtureMemoryReader.load(fixture), cfg)
    }

    @After
    fun reset() {
        NdsArt.names = null
        romGameCode = ""
    }

    @Test
    fun `Platinum's save on its field`() {
        val t = read("platinum_reforged")
        assertFalse(t.inBattle)
        assertEquals(listOf(429 to 30, 35 to 12, 387 to 5), t.party.map { it.species to it.level })
        assertEquals("Twinleaf Town", t.mapSecName)
        assertEquals(BATTLE_INPUT_NONE, t.battleInputState)
    }

    @Test
    fun `a wild battle`() {
        val t = read("platinum_reforged_battle")
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        assertFalse(t.isDoubleBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(429 to 30, me.species to me.level)
        assertEquals(83 to 83, me.hp to me.maxHp)
        assertEquals(listOf(45, 149, 180, 310), me.moves.toList())
        assertEquals(listOf(40, 15, 10, 15), me.pp.toList())
        assertEquals(7 to 7, me.type1 to me.type2)
        assertEquals(22 to 5, foe.species to foe.level)
        assertEquals(0 to 2, foe.type1 to foe.type2)
        assertArrayEquals(IntArray(7) { 6 }, foe.statStages)
        assertEquals(1, t.battleFoes.size)
        assertEquals(22, t.battleFoes.single().species)
        assertTrue(t.enemyParty.isEmpty())
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `a trainer's six`() {
        val t = read("platinum_reforged_trainer")
        assertEquals(true, t.isTrainerBattle)
        assertEquals(listOf(442, 407, 468, 448, 350, 445), t.enemyParty.map { it.species })
        assertEquals(listOf(58, 58, 60, 60, 58, 62), t.enemyParty.map { it.level })
        assertEquals("Spiritomb", t.enemyParty[0].nickname)
        assertEquals(158, t.enemyParty[5].heldItem)
        assertEquals(0, t.enemyActive)
        // Ghost / Dark: Gen 5's type 16 is the app's 17.
        assertEquals(7 to 17, t.battleMons[BATTLE_POS_OPPONENT_LEFT].let { it.type1 to it.type2 })
        // POKéMON's places, by the battle's own party.
        val r = FixtureMemoryReader.load("platinum_reforged_trainer")
        assertNull(gen5SwitchSlot(r, PlatinumReforged.BATTLE, t.party[0].personality, 0))
        assertEquals(1, gen5SwitchSlot(r, PlatinumReforged.BATTLE, t.party[1].personality, 1))
        assertEquals(2, gen5SwitchSlot(r, PlatinumReforged.BATTLE, t.party[2].personality, 2))
    }

    @Test
    fun `a double's target screen`() {
        val t = read("platinum_reforged_double")
        assertTrue(t.isDoubleBattle)
        assertFalse(t.unmappedDouble)
        assertEquals(listOf(429, 417, 35, 417), t.battleMons.map { it.species })
        assertEquals(BATTLE_INPUT_TARGET_SELECT, t.battleInputState)
        val screen = readGen5TargetScreen(FixtureMemoryReader.load("platinum_reforged_double"), PlatinumReforged.BATTLE) { move, asking ->
            assertEquals(45 to 0, move to asking)
            gen4TargetBoxes(RANGE_ADJACENT_OPPONENTS, asking)
        }
        assertEquals(TargetScreen(45, listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT), true), screen)
    }

    @Test
    fun `retail Platinum's battle isn't read as Black 2's engine`() {
        val r = FixtureMemoryReader.load("platinum_battle")
        assertNull(gen5BattleProc(PlatinumReforged.BATTLE) { a -> u32le(r.readCoreMemory(a, 4), 0) })
    }

    @Test
    fun `the cart - its code and its names`() {
        assumeTrue("no Platinum Reforged ROM at $rom", rom.isFile)
        val path = rom.toOkioPath()
        val id = RomIdentityReader.forPath(path)
        assertEquals(PlatinumReforged.CODE, id.ndsGameCode())
        assertTrue(TelemetrySampler.ndsSupported(id.ndsGameCode(), id.ndsRevision()))
        assertEquals("Pokémon Platinum Reforged", GameTitleCatalog.BY_SHA1[PlatinumReforged.V0_7_4_BETA_SHA1])
        assertEquals(NdsBattleTaps.GEN5, NdsBattleTaps.layoutFor(PlatinumReforged.CODE))
        // None of the helpers that write at retail's addresses.
        assertEquals(emptySet<DsHelper>(), DsRetailCode.proven(path, id.ndsGameCode()!!, id.ndsRevision()))
        val names = NdsArt.readNames(path)!!
        assertEquals("Mismagius", names.species[429])
        assertEquals("Growl", names.moves[45])
        assertEquals("Master Ball", names.items[1])
        assertEquals("Linking Cord", names.items[113])                                // an item of its own on an unused id
        assertEquals("Levitate", names.abilities[26])
        assertEquals("Twinleaf Town", names.places[cfg.mapPlaceIds.getValue(411)])
    }

    @Test
    fun `its own save in the save editor`() {
        assumeTrue("no Platinum Reforged ROM at $rom", rom.isFile)
        val bytes = javaClass.classLoader!!.getResourceAsStream("fixtures/platinum_reforged/ingame.sav")?.use { it.readBytes() }
        assumeTrue("no platinum_reforged/ingame.sav", bytes != null)
        val hacks = com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled
        com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = true
        val game = try { NdsArt.readSaveTables(rom.toOkioPath())!! } finally { com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = hacks }
        val save = (com.pokedaisy.app.companion.data.save.Gen4SaveFile.parse(bytes!!) as com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Ok).save
        val data = com.pokedaisy.app.companion.data.save.Gen4SaveData(game, save.general, save.pc, save.layout)
        assertEquals(null, data.mismatch())
        assertEquals(listOf(429 to 30, 35 to 12, 387 to 5), data.partyMons.map { it.mon.species to it.level })
    }

    @Test
    fun `a cart's code - a hack's own, a rebuilt one's and an unknown rebuild's`() {
        fun header(code: String, rev: Int, arm9Size: Long) = ByteArray(0x30).also { h ->
            code.encodeToByteArray().copyInto(h, 0x0C)
            h[0x1E] = rev.toByte()
            for (i in 0..3) { h[0x20 + i] = (0x4000 shr (8 * i)).toByte(); h[0x2C + i] = (arm9Size shr (8 * i)).toByte() }
        }
        val retail = hexBytes("f8b5051c0e1c171c")
        val other = ByteArray(8)
        assertEquals("CPUE", dsCartCode(header("CPUE", 1, 0x1023F8)) { _, _ -> retail })
        assertEquals("CPUE", dsCartCode(header("JAK7", 1, 0x1023F8)) { _, _ -> retail })
        assertEquals(PlatinumReforged.CODE, dsCartCode(header("CPUE", 1, PlatinumReforged.ARM9_SIZE)) { _, _ -> other })
        assertEquals(UNKNOWN_PLATINUM, dsCartCode(header("CPUE", 1, 0x105F00)) { _, _ -> other })
        assertFalse(TelemetrySampler.ndsSupported(UNKNOWN_PLATINUM, 1))
        // Not read at all: the header's own code stands, and no other game is probed.
        assertEquals("CPUE", dsCartCode(header("CPUE", 1, 0x105F00)) { _, _ -> null })
        assertEquals("IPKE", dsCartCode(header("IPKE", 0, 0)) { _, _ -> throw AssertionError("probed") })
    }
}
