package com.pokedaisy.app.wii

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WiiDiscTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A disc header ([id], the Wii magic at 0x18) at [at] in a file whose first bytes are [magic]. */
    private fun disc(name: String, id: String, magic: String = "", at: Int = 0, wii: Boolean = true): File {
        val b = ByteArray(0x400)
        magic.toByteArray(Charsets.ISO_8859_1).copyInto(b, 0)
        id.toByteArray().copyInto(b, at)
        if (wii) byteArrayOf(0x5D, 0x1C, 0x9E.toByte(), 0xA3.toByte()).copyInto(b, at + 0x18)
        return tmp.newFile(name).apply { writeBytes(b) }
    }

    @Test fun readsTheGameIdInEachFormat() {
        assertEquals("RPBE01", WiiDisc.gameId(disc("a.rvz", "RPBE01", "RVZ\u0001", 0x58)))
        assertEquals("RPBE01", WiiDisc.gameId(disc("b.wia", "RPBE01", "WIA\u0001", 0x58)))
        assertEquals("RPBE01", WiiDisc.gameId(disc("c.wbfs", "RPBE01", "WBFS", 0x200)))
        assertEquals("RPBE01", WiiDisc.gameId(disc("d.iso", "RPBE01")))
    }

    @Test fun turnsAwayWhatIsntAWiiDisc() {
        // A GameCube disc (no Wii magic) and a file that only has the extension.
        assertNull(WiiDisc.gameId(disc("gc.iso", "GXXE01", wii = false)))
        assertFalse(WiiDisc.isDisc(tmp.newFile("empty.iso")))
        assertFalse(WiiDisc.isDisc(disc("game.bin", "RPBE01")))
    }

    @Test fun supportsOnlyKnownDiscs() {
        assertTrue(WiiDisc.supported(disc("pbr.rvz", "RPBE01", "RVZ\u0001", 0x58)))
        assertFalse(WiiDisc.supported(disc("other.rvz", "RMCE01", "RVZ\u0001", 0x58)))
    }

    /** The real disc, where it sits beside the GBA folder (skipped elsewhere). */
    @Test fun readsTheRealDisc() {
        val f = File(File(RETAIL_ROM_DIR).parentFile, "wii/Pokemon Battle Revolution (USA).rvz")
        assumeTrue(f.isFile)
        assertEquals(WiiDisc.BATTLE_REVOLUTION_USA, WiiDisc.gameId(f))
    }
}
