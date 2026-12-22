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

    /**
     * Origin HeartGold's PlayerProfile keeps Johto's badges at +0x1C (its ARM9's PlayerProfile_SetBadgeFlag), where
     * HeartGold has its version byte. The same bytes in both saves: HeartGold counts +0x1A, Origin +0x1C, both +0x1F.
     */
    @Test
    fun originKeepsJohtosBadgesTwoBytesLater() {
        fun withBadges(bytes: ByteArray, l: Gen4Layout): ByteArray {
            for (half in 0..1) {
                val t = half * 0x40000 + l.trainer
                bytes[t + 0x1A] = 0x22                 // HeartGold: two badges; Origin: not its badges
                bytes[t + 0x1C] = 0x07                 // HeartGold: the version; Origin: ZEPHYR, HIVE, PLAIN (3)
                bytes[t + 0x1F] = 0x01                 // Kanto's BOULDER in both
                SyntheticGen4.footer(bytes, half * 0x40000, l.generalSize, 7L + half, 0)
            }
            return bytes
        }
        fun badges(bytes: ByteArray, l: Gen4Layout): Pair<Int, Int> {
            val file = (Gen4SaveFile.parse(bytes) as Gen4SaveFile.Parsed.Ok).save
            assertEquals(l, file.layout)
            return Gen4SaveEditor(file, SyntheticGen4.demoGame(l)).badges
        }
        assertEquals(3 to 16, badges(withBadges(SyntheticGen4.save(), Gen4Layout.HGSS), Gen4Layout.HGSS))
        val origin = ByteArray(Gen4SaveFile.SIZE).also {
            for (half in 0..1) SyntheticGen4.footer(it, half * 0x40000 + Gen4Layout.ORIGIN.pcOff, Gen4Layout.ORIGIN.pcSize, 7L + half, 1)
        }
        assertEquals(4 to 16, badges(withBadges(origin, Gen4Layout.ORIGIN), Gen4Layout.ORIGIN))
    }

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
