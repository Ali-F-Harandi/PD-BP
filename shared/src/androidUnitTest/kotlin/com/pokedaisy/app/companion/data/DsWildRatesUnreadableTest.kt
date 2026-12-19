package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * A hack's cart its reader can't read leaves the game without wild rates, never ends it: the loader runs on the emulator
 * thread as the game starts (Crashlytics, 1.7.1-beta.3 / 4: NdsArt's "not a NARC" from Following Renegade Platinum closed
 * the app at every start). Skips without the cart.
 */
class DsWildRatesUnreadableTest {
    @get:Rule val tmp = TemporaryFolder()

    private val cart = File(File(RETAIL_ROM_DIR).parentFile.resolve("nds"), "Pokemon Following Renegade Platinum (v1.2.0).nds")

    @Test fun aRenegadeCartWhoseArchivesWontReadHasNoRates() {
        assumeTrue(cart.isFile)
        // Every NARC's magic broken: RenegadePlatinum.matches still holds (its ARM9 / overlay check), readRenegade throws.
        val bytes = cart.readBytes()
        var broken = 0
        var i = 0
        while (i + 4 <= bytes.size) {
            if (bytes[i] == 'N'.code.toByte() && bytes[i + 1] == 'A'.code.toByte() && bytes[i + 2] == 'R'.code.toByte() &&
                bytes[i + 3] == 'C'.code.toByte()
            ) { bytes[i] = 'X'.code.toByte(); broken++ }
            i += 4
        }
        assertTrue(broken > 0)
        val copy = tmp.newFile("renegade-broken.nds").apply { writeBytes(bytes) }.toOkioPath()
        assertTrue(RenegadePlatinum.matches(copy))
        assertTrue(runCatching { NdsArt.readRenegade(copy) }.isFailure)
        RenegadePlatinum.data = null
        val rates = DsWildRates.resolve(copy, RenegadePlatinum.CODE)
        assertEquals(0, rates?.size)
    }
}
