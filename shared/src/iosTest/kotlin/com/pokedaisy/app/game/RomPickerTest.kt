package com.pokedaisy.app.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RomPickerTest {
    @Test
    fun aGameKeepsItsSaveInSaves() {
        val rom = "${RomPicker.romsDir}/Pokemon Emerald (USA).gba"
        assertTrue(RomPicker.romsDir.endsWith("/roms"))
        val save = RomPicker.savePathFor(rom)
        assertEquals("Pokemon Emerald (USA).sav", save.substringAfterLast('/'))
        assertTrue(save.substringBeforeLast('/').endsWith("/saves"))
    }

    @Test
    fun pickerIncludesNdsExtensionAndSavePath() {
        assertTrue("nds" in RomPicker.EXTENSIONS)
        assertTrue("gba" in RomPicker.EXTENSIONS)
        assertTrue("gb" in RomPicker.EXTENSIONS)
        assertTrue("gbc" in RomPicker.EXTENSIONS)
        val nds = "${RomPicker.romsDir}/Pokemon Platinum (USA).nds"
        val save = RomPicker.savePathFor(nds)
        assertEquals("Pokemon Platinum (USA).sav", save.substringAfterLast('/'))
        assertTrue(save.substringBeforeLast('/').endsWith("/saves"))
    }

    @Test
    fun aGameOpenedFromFilesNeverReplacesAnother() {
        val fs = okio.FileSystem.SYSTEM
        val base = okio.FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "opened-${kotlin.random.Random.nextInt(1_000_000)}"
        val dir = base / "roms"
        val away = base / "away"
        fun write(at: okio.Path, text: String) = fs.write(at) { writeUtf8(text) }
        try {
            fs.createDirectories(dir)
            fs.createDirectories(away)
            write(away / "Game (1.0).gba", "one")
            val first = RomPicker.copyOpened("$away/Game (1.0).gba", "$dir")
            assertEquals("$dir/Game (1.0).gba", first)
            assertTrue(fs.exists(away / "Game (1.0).gba"))
            assertEquals(first, RomPicker.copyOpened("$away/Game (1.0).gba", "$dir"))      // the same file again
            assertEquals(first, RomPicker.copyOpened("$dir/Game (1.0).gba", "$dir"))       // from the library's own folder
            write(away / "Game (1.0).gba", "two")
            assertEquals("$dir/Game (1.0) (2).gba", RomPicker.copyOpened("$away/Game (1.0).gba", "$dir"))
            assertEquals("one", fs.read(dir / "Game (1.0).gba") { readUtf8() })
        } finally {
            fs.deleteRecursively(base)
        }
    }
}
