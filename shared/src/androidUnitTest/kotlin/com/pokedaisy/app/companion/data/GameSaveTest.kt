package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SAVE GAME's code in the real carts: every Western GBA one, and Red / Blue / Yellow's SaveGameData. */
class GameSaveTest {
    private val kind = activeGame
    private val code = romGameCode
    @After fun back() { activeGame = kind; romGameCode = code }

    @Test
    fun `every retail GBA cart but the Japanese has its save where it's looked for`() {
        var seen = 0
        // A debug build's code sits elsewhere: it has none, which is right.
        for (f in retailRomFiles().filter { "Debug" !in it.name }) {
            val rom = RomFileReader.load(f.path) ?: continue
            val game = rom.readCoreMemory(0x080000ACL, 4).decodeToString()
            if (game.take(3) !in setOf("AXV", "AXP", "BPE", "BPR", "BPG")) continue
            val fns = fieldItemsFor(game, rom.readCoreMemory(0x080000BCL, 1)[0].toInt()) ?: continue
            activeGame = if (game.startsWith("BPR") || game.startsWith("BPG")) GameKind.FIRERED else GameKind.EMERALD
            romGameCode = game
            assertEquals(f.name, game[3] != 'J', gen3GameSave(game, fns, rom::readCoreMemory) != null)
            seen++
        }
        println("GameSaveTest: $seen GBA carts")
    }

    /** Every hack whose PC the app can open: its save special by its shape, once. Printed: what has none. */
    @Test
    fun `the hacks' save special is found by its shape`() {
        val hacks = listOf(
            Triple("Pokemon Unbound (v2.1.1.1).gba", GameKind.UNBOUND, "BPRE"), Triple("Pokemon Radical Red (v4.1).gba", GameKind.RADICAL_RED, "BPRE"),
            Triple("Pokemon Odyssey (v4.1.1).gba", GameKind.ODYSSEY, "BPRE"), Triple("Pokemon Gaia (v3.2).gba", GameKind.GAIA, "BPRE"),
            Triple("Pokemon GS Chronicles (v2.7.6).gba", GameKind.GS_CHRONICLES, "BPRE"), Triple("Pokemon Orange Islands.gba", GameKind.ORANGE_ISLANDS, "BPRE"),
            Triple("Pokemon Glazed (v9.2.0).gba", GameKind.GLAZED, "BPEE"), Triple("Pokemon Heart and Soul (v2.0.6).gba", GameKind.HEART_AND_SOUL, "BPEE"),
            Triple("Pokemon SoulGold (v1.2.1).gba", GameKind.SOULGOLD, "BPEE"), Triple("Pokemon SoulGold (v1.1.4).gba", GameKind.SOULGOLD, "BPEE"),
            Triple("Pokemon Emerald Imperium (v1.3.1).gba", GameKind.IMPERIUM, "BPEE"), Triple("Pokemon Lazarus (v2.0).gba", GameKind.LAZARUS, "BPEE"),
            Triple("Pokemon Dreamstone Mysteries.gba", GameKind.DREAMSTONE, "BPEE"), Triple("Pokemon Emerald Seaglass (v3.0).gba", GameKind.EMERALD_SEAGLASS, "BPEE"),
            Triple("Pokemon R.O.W.E. (v2.1.9.1 Experimental).gba", GameKind.ROWE, "BPEE"), Triple("Pokemon Quetzal (Alpha 9.0) (English).gba", GameKind.QUETZAL, "BPEE"),
            Triple("Pokemon Quetzal (Alpha 9v1) (Spanish).gba", GameKind.QUETZAL, "BPEE"), Triple("Super Mariomon (v1.5.1 Anniversary).gba", GameKind.MARIOMON, "BPEE"),
            Triple("Super Mariomon (v1.5.2 Anniversary).gba", GameKind.MARIOMON, "BPEE"),
        )
        var seen = 0
        for ((name, kind, code) in hacks) {
            val rom = RomFileReader.load(RETAIL_ROM_DIR + name) ?: continue
            activeGame = kind; romGameCode = code
            assertEquals(name, 1, fieldItemsCandidatesForGame(kind, code, 0).count { gen3GameSave(code, it, rom::readCoreMemory) != null })
            seen++
        }
        println("GameSaveTest: $seen hacks")
    }

    @Test
    fun `the Game Boy games' SaveGameData is found, the hacks' too`() {
        val games = listOf(
            Triple("Pokemon - Red Version (USA", GB_FIELD_RED_BLUE, 0x7848), Triple("Pokemon - Blue Version (USA", GB_FIELD_RED_BLUE, 0x7848),
            Triple("Pokemon - Yellow Version", GB_FIELD_YELLOW, 0x7B91), Triple("Pokemon - Crystal Version (USA", GbField.Crystal, 0x4B85),
            Triple("Pokemon - Gold Version (USA", GbField.Gold, 0x4C23), Triple("Pokemon - Silver Version (USA", GbField.Silver, 0x4C23),
            Triple("Pokemon Brown", GB_FIELD_BROWN, 0x7848), Triple("Pokemon Yellow Legacy", GB_FIELD_YELLOW_LEGACY, 0x7B06),
            Triple("Pokemon Red Gen II Graphics", GB_FIELD_RED_BLUE, 0x7841),
            Triple("Pokemon PureRed (v2.7.6)", GB_FIELD_PURE_RGB, 0x78B5), Triple("Pokemon PureBlue (v2.7.6)", GB_FIELD_PURE_RGB, 0x78B5),
            Triple("Pokemon PureGreen (v2.7.6)", GB_FIELD_PURE_RGB, 0x78B5), Triple("Pokemon PureRed (v2.7.8)", GB_FIELD_PURE_RGB_V278, 0x78BC),
            Triple("Pokemon PureBlue (v2.7.8)", GB_FIELD_PURE_RGB_V278, 0x78BC), Triple("Pokemon PureGreen (v2.7.8)", GB_FIELD_PURE_RGB_V278, 0x78BC),
            Triple("Pokemon Crystal Legacy (v1.3.1)", GbField.CrystalLegacy, 0x4A7A),
            Triple("Pokemon Ambrosia", GbField.Ambrosia, 0x4BB1),
        )
        val carts = File(RETAIL_ROM_DIR).resolveSibling("gbc").listFiles().orEmpty().filter { it.isFile }
        var seen = 0
        for ((name, field, at) in games) for (f in carts.filter { it.name.startsWith(name) }) {
            val bytes = f.readBytes()
            val rom = { off: Long, len: Int -> bytes.copyOfRange(off.toInt(), off.toInt() + len) }
            val save = field.gameSave!!
            assertTrue(f.name, field.codeMatches(rom) && save.matches(rom))
            assertEquals(f.name, at, if (save is Gen1GameSave) save.saveGameData(rom) else (save as Gen2GameSave).saveGameData)
            seen++
        }
        assertEquals(null, GB_FIELD_GREEN_LANDAR.gameSave)   // the Japanese cart saves its own way
        println("GameSaveTest: $seen Game Boy carts")
    }

    @Test
    fun `every European Game Boy cart has a save of its own`() {
        for (f in listOf(GB_FIELD_YELLOW_DE, GB_FIELD_YELLOW_FR, GB_FIELD_YELLOW_IT, GB_FIELD_YELLOW_ES, GB_FIELD_RED_BLUE_DE, GB_FIELD_RED_BLUE_FR,
            GB_FIELD_RED_IT, GB_FIELD_BLUE_IT, GB_FIELD_RED_BLUE_ES, GbField.CrystalDe, GbField.CrystalFr, GbField.CrystalIt, GbField.CrystalEs,
            GbField.GoldDe, GbField.SilverDe, GbField.GoldFr, GbField.SilverFr, GbField.GoldIt, GbField.SilverIt, GbField.GoldEs, GbField.SilverEs))
            assertTrue(f.gameSave != null)
    }

    @Test
    fun `no save where the games' START menu has none`() {
        assertTrue(gen3NoSaveMap(true, 1, 63) && gen3NoSaveMap(true, 0, 4) && gen3NoSaveMap(false, 26, 0) && gen3NoSaveMap(false, 25, 24))
        assertTrue(!gen3NoSaveMap(true, 3, 0) && !gen3NoSaveMap(false, 0, 9) && !gen3NoSaveMap(false, 25, 28))
    }
}
