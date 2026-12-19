package com.pokedaisy.app.wii

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** WiiKeys.check: only BootMii's 1 KB keys.bin with a retail Wii's common key (told by its hash) is taken. */
class WiiKeysTest {
    @Test fun refusesAFileOfAnotherSize() {
        assertEquals(WiiKeys.Problem.NOT_KEYS_BIN, WiiKeys.check(ByteArray(0)))
        assertEquals(WiiKeys.Problem.NOT_KEYS_BIN, WiiKeys.check(ByteArray(WiiKeys.SIZE - 1)))
        assertEquals(WiiKeys.Problem.NOT_KEYS_BIN, WiiKeys.check(ByteArray(WiiKeys.SIZE + 1)))
    }

    @Test fun refusesAKeysBinWithoutARetailCommonKey() {
        assertEquals(WiiKeys.Problem.NOT_RETAIL, WiiKeys.check(ByteArray(WiiKeys.SIZE)))
        assertEquals(WiiKeys.Problem.NOT_RETAIL, WiiKeys.check(ByteArray(WiiKeys.SIZE) { it.toByte() }))
    }

    /** A real keys.bin, never in the repository: `-Dpokedaisy.wiiKeys=<file>` (or POKEDAISY_WII_KEYS) to check one. */
    @Test fun takesARetailKeysBin() {
        val path = System.getProperty("pokedaisy.wiiKeys") ?: System.getenv("POKEDAISY_WII_KEYS")
        assumeTrue("no keys.bin given (pokedaisy.wiiKeys)", path != null && File(path).isFile)
        assertNull(WiiKeys.check(File(path!!).readBytes()))
    }
}
