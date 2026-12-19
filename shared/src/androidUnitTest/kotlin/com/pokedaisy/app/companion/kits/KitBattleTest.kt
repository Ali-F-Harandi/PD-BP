package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.EmulatorCore
import com.pokedaisy.app.companion.data.FixtureMemoryReader
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.NATIVE_CELIA
import com.pokedaisy.app.companion.data.NATIVE_EMERALD_RETAIL
import com.pokedaisy.app.companion.data.NATIVE_EMERALD_ROGUE
import com.pokedaisy.app.companion.data.NATIVE_SOULGOLD
import com.pokedaisy.app.companion.data.NATIVE_TMT2
import com.pokedaisy.app.companion.data.NATIVE_UNBOUND
import com.pokedaisy.app.companion.data.NativeConfig
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomFileReader
import com.pokedaisy.app.companion.data.ShinyOdds
import com.pokedaisy.app.companion.data.TelemetrySampler
import com.pokedaisy.app.companion.data.readNativeTelemetry
import com.pokedaisy.app.companion.data.resetNativeBagCache
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * A kit's battle part (since 1.7.2): its `[battle]` table, the cursors it names used only when the ROM's code bears them
 * out ([KitProof.cursors]), and SHINY ODDS at its own `shinyBelow`. The ROM ones are skipped without the ROM.
 */
class KitBattleTest {
    private val core = EmulatorCore.current

    @After fun tearDown() {
        EmulatorCore.current = core
        GameKitRegistry.enabled = false
        GameKitRegistry.kits = emptyList()
        GameKitRegistry.active = null
        resetNativeBagCache()
    }

    private fun text(base: String, config: String = "", rest: String = "", engine: String = "emerald") = """
        |format = 1
        |[kit]
        |id = 'test.battle'
        |name = 'Test'
        |author = 'Test'
        |version = 1
        |[game]
        |title = 'Test'
        |engine = '$engine'
        |crc32 = '00000001'
        |[config]
        |base = '$base'
        |$config
        |$rest
    """.trimMargin()

    private fun kit(base: String, config: String = "", rest: String = "", engine: String = "emerald") =
        GameKits.read(text(base, config, rest, engine), official = false)

    private fun refused(config: String = "", rest: String = ""): String =
        try { kit("emerald", config, rest); fail("taken"); "" } catch (e: KitError) { e.message.orEmpty() }

    @Test
    fun theTableReads() {
        assertNull(kit("emerald").battle)
        assertEquals(KitBattle(partyGrid = true, plainMons = false), kit("emerald", rest = "[battle]\npartyGrid = true\nplainMons = false").battle)
        assertTrue(refused(rest = "[battle]\ngrid = true").contains("isn't something [battle] has"))
        assertTrue(refused(rest = "[battle]\npartyGrid = 1").contains("true or false"))
        assertTrue(refused(config = "shinyBelow = 4").contains("shinyBelow"))
        assertEquals(16, kit("emerald", config = "shinyBelow = 16").config!!.shinyBelow)
    }

    /** How a kit's Pokemon are written by SHINY ODDS: its [battle], else as the game it reads as. */
    @Test
    fun shinyOddsTakesTheKitsRecords() {
        val cfru = kit("gaia_v3_2", engine = "firered")
        assertTrue(KitProof.plainMons(cfru) && !KitProof.nationalSpecies(cfru))
        val newer = kit("tmt2")
        assertTrue(!KitProof.plainMons(newer) && KitProof.nationalSpecies(newer))
        assertTrue(KitProof.plainMons(kit("emerald", rest = "[battle]\nplainMons = true")))
        assertFalse(KitProof.nationalSpecies(kit("tmt2", rest = "[battle]\nnationalSpecies = false")))
        val t = ShinyOdds.targetFor(kit("emerald", config = "shinyBelow = 16\nenemyParty = 0x02024744").config)!!
        assertEquals(16 to false, t.shinyBelow to t.plaintext)
    }

    /** A kit's `partyMenu` counts as its own only where it sets it, in [config] or a build's. */
    @Test
    fun anInheritedPartyMenuIsntTheKits() {
        assertFalse(kit("emerald").namesPartyMenu)
        assertTrue(kit("emerald", config = "partyMenu = 0x0203CEC8").namesPartyMenu)
        val inBuild = kit("emerald", rest = "[build.b]\ncrc32 = '00000002'\n[build.b.config]\npartyMenu = 0x0203D000")
        assertFalse(inBuild.namesPartyMenu)
        assertTrue(inBuild.builds.single().namesPartyMenu)
    }


    @Test
    fun theRomBearsItsOwnCursorsOut() {
        val games = listOf(
            "Pokemon - Emerald Version (USA, Europe).gba" to NATIVE_EMERALD_RETAIL, "Pokemon Unbound (v2.1.1.1).gba" to NATIVE_UNBOUND,
            "Pokemon SoulGold (v1.1.4).gba" to NATIVE_SOULGOLD, "Pokemon Too Many Types 2 (v1.5.2).gba" to NATIVE_TMT2,
            "Pokemon Celia's Stupid Romhack (v1.1.4).gba" to NATIVE_CELIA,
            "Pokemon Emerald Rogue (v2.2.1-EX).gba" to NATIVE_EMERALD_ROGUE.copy(actionCursor = 0x0201C84CL, moveCursor = 0x0201C850L),
        )
        var read = 0
        for ((name, cfg) in games) {
            val f = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val r = RomFileReader(f.readBytes())
            read++
            fun ok(c: NativeConfig) = KitProof.cursors(r, f.length(), c)
            assertTrue(name, ok(cfg))
            // A word off either way, swapped, or another game's.
            assertFalse("$name +4", ok(cfg.copy(actionCursor = cfg.actionCursor + 4, moveCursor = cfg.moveCursor + 4)))
            assertFalse("$name -4", ok(cfg.copy(actionCursor = cfg.actionCursor - 4, moveCursor = cfg.moveCursor - 4)))
            assertFalse("$name swapped", ok(cfg.copy(actionCursor = cfg.moveCursor, moveCursor = cfg.actionCursor)))
            for ((other, o) in games) if (o.actionCursor != cfg.actionCursor)
                assertFalse("$name with $other's", ok(cfg.copy(actionCursor = o.actionCursor, moveCursor = o.moveCursor)))
            assertFalse("$name without", ok(cfg.copy(actionCursor = 0L, moveCursor = 0L)))
        }
        assumeTrue("none of the ROMs is here", read > 0)
    }

    /** Emerald Rogue, whose own config has no battle cursors, read through a kit that names them (a player's kit, 2026-12-12). */
    @Test
    fun aKitsCursorsReachTheBattleButtons() {
        val file = File(RETAIL_ROM_DIR + "Pokemon Emerald Rogue (v2.2.1-EX).gba")
        assumeTrue("the ROM isn't here", file.isFile)
        val bytes = file.readBytes()
        val bus = RomFileReader(bytes).withRam(FixtureMemoryReader.load("emerald_rogue_battle"))
        EmulatorCore.current = object : EmulatorCore {
            override fun readBytes(addr: Long, len: Int) = bus.readCoreMemory(addr, len)
            override fun readInto(addr: Long, dst: ByteArray): Boolean { bus.readCoreMemory(addr, dst.size).copyInto(dst); return true }
            override fun romCode() = String(bytes, 0xAC, 4, Charsets.US_ASCII)
            override fun romSize() = bytes.size.toLong()
            override fun platform() = EmulatorCore.PLATFORM_GBA
            override fun romRead(off: Long, len: Int): ByteArray? = null
        }
        fun sampled(config: String): TelemetrySampler {
            GameKitRegistry.enabled = true
            GameKitRegistry.romCrc = "00000001"
            GameKitRegistry.kits = listOf(kit("emerald_rogue", config))
            return TelemetrySampler().also { it.sample(bus) }
        }
        val named = sampled("actionCursor = 0x0201C84C\nmoveCursor = 0x0201C850")
        assertEquals(GameKind.EMERALD_ROGUE, named.readsKit?.kind)
        assertEquals(0x0201C84CL to 0x0201C850L, named.knownCursorAddrs)
        assertNull(sampled("actionCursor = 0x0201C850\nmoveCursor = 0x0201C854").knownCursorAddrs)
        val plain = sampled("")
        assertNull(plain.knownCursorAddrs)
        assertNull(plain.knownShinyTarget)
        GameKitRegistry.romCrc = null
    }

    /** Celia's battle records (a player's report, 2026-12-14): abilities a byte on, the stat stages too. */
    @Test
    fun celiasBattlersRead() {
        val before = com.pokedaisy.app.companion.data.activeGame
        com.pokedaisy.app.companion.data.activeGame = GameKind.CELIA
        try {
            resetNativeBagCache()
            val t = readNativeTelemetry(FixtureMemoryReader.load("celia_battle"), NATIVE_CELIA)
            val mine = t.battleMons[0]
            val foe = t.battleMons[1]
            assertEquals(listOf(4, 18, 18), listOf(mine.level, mine.hp, mine.maxHp))
            assertEquals(listOf(40, 35), mine.pp.take(2))
            assertEquals(listOf(5, 22, 22), listOf(foe.level, foe.hp, foe.maxHp))
            assertEquals(67 to 140, mine.ability to foe.ability)
            assertTrue((mine.statStages!!.toList() + foe.statStages!!.toList()).all { it == 6 })
        } finally { com.pokedaisy.app.companion.data.activeGame = before }
    }
}
