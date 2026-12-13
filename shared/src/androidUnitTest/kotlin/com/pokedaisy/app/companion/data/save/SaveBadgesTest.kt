package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import java.io.File
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The badges the launcher's save card shows ([TrainerBagEditor.badges]), on saves of this machine (skipped elsewhere): a
 * Platinum save played headless to the player's room (none, and the trainer block's money and language where pret's
 * PlayerProfile puts them, so +0x1A is its badges), and the player's Black save, late in the game (all eight, the byte
 * after the money).
 */
class SaveBadgesTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")

    @Test
    fun platinumAtTheStartHasNone() {
        val rom = File(nds, "Pokemon - Platinum Version (USA) (Rev 1).nds")
        val sav = File(saves, "Pokemon - Platinum Version (USA) (Rev 1).sav")
        assumeTrue(rom.isFile && sav.isFile)
        val game = NdsArt.readSaveTables(rom.toOkioPath())!!
        val ed = Gen4SaveEditor((Gen4SaveFile.parse(sav.readBytes()) as Gen4SaveFile.Parsed.Ok).save, game)
        assertEquals(3000L, ed.money)
        assertEquals(0 to 8, ed.badges)
    }

    @Test
    fun blackLateInTheGameHasAllEight() {
        val rom = File(nds, "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds")
        val sav = File(saves, "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).sav")
        assumeTrue(rom.isFile && sav.isFile)
        val game = NdsArt.readGen5SaveTables(rom.toOkioPath())!!
        val ed = Gen5SaveEditor((Gen5SaveFile.parse(sav.readBytes()) as Gen5SaveFile.Parsed.Ok).save, game)
        assertEquals(8 to 8, ed.badges)
    }
}
