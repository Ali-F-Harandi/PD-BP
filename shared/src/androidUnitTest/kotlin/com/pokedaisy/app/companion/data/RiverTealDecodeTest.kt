package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import okio.Path.Companion.toPath

/**
 * NATIVE_RIVERTEAL: retail Emerald's RAM, RiverTeal's own names (RIVERTEAL_TEXT), trainers, wild table and region map.
 * The fixtures are a retail Emerald save booted in RiverTeal (it keeps retail's SaveBlocks) - see their READMEs. The
 * ROM checks are skipped where the ROM isn't on this machine.
 */
class RiverTealDecodeTest {
    @Before fun riverTeal() {
        activeGame = GameKind.EMERALD
        romGameCode = RIVERTEAL_TEXT
    }

    @After fun back() {
        romGameCode = ""
    }

    @Test
    fun `party, moves, bag and place decode, with RiverTeal's names`() {
        val t = decodeNative("riverteal", NATIVE_RIVERTEAL)
        assertEquals(listOf("SALAMENCE", "CROBAT", "WALREIN", "SOLROCK", "MAGNETON", "BRELOOM").map { it to 100 },
            t.party.map { activeSpeciesNames[it.species] to it.level })
        assertEquals(listOf("EARTHQUAKE", "DRAGON CLAW", "STEEL WING", "FLY"), t.party[0].moves.map { lookupMove(it).name })
        assertEquals(listOf("MAX ETHER" to 1, "SHOAL SHELL" to 4), t.items.take(2).map { activeItemNames[it.itemId] to it.quantity })
        assertEquals(26 to 14, t.mapGroup to t.mapNum)
        // RiverTeal's own words where it changed retail's: its items and towns, the DEOXYS forms in three spare slots.
        assertEquals("SHINY BALL", activeItemNames[52])
        assertEquals("MAPLEWOODS TOWN", lookupLocation(0).mapSecName.uppercase())
        assertEquals("DEOXYS (A)", activeSpeciesNames[275])
        assertPocketsInRange(t)
        assertFalse(t.inBattle)
    }

    @Test
    fun `a wild battle decodes`() {
        val t = readNativeTelemetry(FixtureMemoryReader.load("riverteal_battle"), NATIVE_RIVERTEAL)
        assertTrue(t.inBattle)
        assertEquals("SALAMENCE" to 100, activeSpeciesNames[t.battleMons[BATTLE_POS_PLAYER_LEFT].species] to t.battleMons[BATTLE_POS_PLAYER_LEFT].level)
        assertEquals("PIKACHU" to 5, activeSpeciesNames[t.battleMons[BATTLE_POS_OPPONENT_LEFT].species] to t.battleMons[BATTLE_POS_OPPONENT_LEFT].level)
    }

    @Test
    fun `its ROM - the tables, every boss team, its own wild table`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon RiverTeal (2026-12-07).gba")
        assumeTrue("RiverTeal's ROM isn't here", rom != null)
        PokedexSource.reader = rom!!
        val t = NATIVE_RIVERTEAL.guideTables!!
        assertTrue(guideTablesMatchRom(rom, t))
        assertTrue(pokedexMatchesRom(rom, NATIVE_RIVERTEAL.pokedex!!))
        val noProgress = SaveProgress(ByteArray(0x120), ByteArray(0x200))
        val bosses = gameGuide(t.guide)!!.bosses
        assertEquals(13, bosses.size)
        for (boss in bosses) for ((label, id) in boss.teams(noProgress)) {
            val team = GuideRomSource.party(t, id)
            assertTrue("${boss.title} $label", team != null && team.size in 1..6 && team.all { it.species in 1..411 && it.level in 1..100 })
        }
        // The champion's team is RiverTeal's own (GENESIS: six, led by a Lv57).
        assertEquals(6, GuideRomSource.party(t, 335)!!.size)
        val here = GuideRomSource.encounters(t, 0, 16)!!
        // Route 101's slot (0.16): its own grass table (EEVEE and SENTRET there).
        assertTrue(here.grass.any { activeSpeciesNames[it.species] == "EEVEE" })
        assertEquals(100, here.grass.sumOf { it.percent })
        assertNotEquals(GuideRomSource.encounters(GUIDE_TABLES_EMERALD, 0, 16)?.grass, here.grass)
        // WILD PIN: the land slots of its 0.16 as one block, every slot EEVEE (played headless with mgba_dump's romblocks).
        val pin = WildPin.pin(133, 0, 16, 0, GuideRomSource.pinSlots(t, WildPin.Method.LAND, 0, 16)!!)!!
        println("PINTEXT " + pin.toText().trim())
        assertTrue(WildPin.offered(t))
    }

    @Test
    fun `the helpers find retail's code in it`() {
        // Each played headless on the save (docs/ROM_FEATURES.md, note 136).
        val file = java.io.File(RETAIL_ROM_DIR + "Pokemon RiverTeal (2026-12-07).gba")
        assumeTrue(file.isFile)
        val p = file.path.toPath()
        val found = mapOf(
            "WILD" to (WildEncounters.find(p) == 0x02038C00L),
            "TEXT" to (InstantText.find(p) != null),
            "HM" to (HmFree.find(p) != null),
            "EXP" to (ExpShare.find(p) != null),
            "CAP" to (LevelCap.find(p) != null),
            "BEEP" to (QuietPatches.find(p)?.beep != null),
            "POISON" to (QuietPatches.find(p)?.poison != null),
            "CATCH" to (AlwaysCatch.find(p) != null),
            "BALL" to (BattleBall.find(p, NATIVE_EMERALD_RETAIL.completeWhenChoseItem, NATIVE_EMERALD_RETAIL.battlerControllerFuncs) != null),
            "TMS" to ReusableTms.alreadyReusable(p),
            "CHANCE" to (CatchChance.find(LittleEndianBytes(file.readBytes())) != null),
        )
        println("RIVERTEAL HELPERS $found")
        assertTrue("$found", found.values.all { it })
        // And the code patches are retail Emerald's, at its places, over its bytes.
        val retail = (RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").toPath()
        assumeTrue(java.io.File(retail.toString()).isFile)
        fun key(w: List<InstantText.Write>?) = w?.joinToString { "%08X:%s".format(it.addr, it.expect.joinToString("") { b -> "%02x".format(b) }) }
        val pairs = mapOf(
            "TEXT" to { r: okio.Path -> key(InstantText.find(r)?.writes) },
            "HM" to { r: okio.Path -> key(HmFree.find(r)?.writes) },
            "EXP" to { r: okio.Path -> key(ExpShare.find(r)?.full) },
            "CAP" to { r: okio.Path -> key(LevelCap.find(r)?.let { LevelCap.writes(it, 30) }) },
            "BEEP" to { r: okio.Path -> key(QuietPatches.find(r)?.beep?.writes) },
            "POISON" to { r: okio.Path -> key(QuietPatches.find(r)?.poison?.writes) },
            "CATCH" to { r: okio.Path -> key(AlwaysCatch.find(r)?.writes) },
        )
        for ((name, of) in pairs) assertEquals(name, of(retail), of(p))
        // POKéMON CENTER: retail's specials (HealPlayerParty, the relearner, the deleter, the nickname screen).
        val c = PokemonCenter.find(p)!!
        val r = PokemonCenter.find(retail)!!
        assertEquals(r.specials, c.specials)
        assertEquals(listOf(r.nickname, r.forget, r.relearn?.index), listOf(c.nickname, c.forget, c.relearn?.index))
        // CHEATS > BUILT IN: retail's battlers and money.
        assertEquals(BuiltInCheats.supported(NATIVE_EMERALD_RETAIL), BuiltInCheats.supported(NATIVE_RIVERTEAL))
    }

    @Test
    fun `RIDE ON - the motorcycle in its own bike sheets`() {
        // Written for mgba_dump's romblocks / rideset (build/riverteal-ride.*): ridden headless on the save.
        val file = java.io.File(RETAIL_ROM_DIR + "Pokemon RiverTeal (2026-12-07).gba")
        assumeTrue(file.isFile)
        val scan = PlayerLook.scan(file.readBytes())
        val patch = RideOn.withAppearance(scan, LookChar.BRENDAN, null, RideVehicle.MOTORCYCLE)!!
        assertTrue(patch.blocks.isNotEmpty())
        val sprite = patch.ride!!
        java.io.File("build").mkdirs()
        java.io.File("build/riverteal-ride.txt").writeText(patch.toText())
        java.io.File("build/riverteal-ride.bin").writeBytes(sprite.frames + sprite.pal)
        println("RIVERTEAL RIDE width ${sprite.width}")
    }
}
