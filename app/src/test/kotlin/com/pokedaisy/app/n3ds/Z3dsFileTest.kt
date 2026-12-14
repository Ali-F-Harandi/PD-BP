package com.pokedaisy.app.n3ds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * [Z3dsFile]'s container header and [N3dsCart] over it. The zstd decode itself is libpokedaisy's (pk_zstd_jni.c), which a
 * plain JVM test can't load: here a `.zcci` reads as no cart, never as a wrong one.
 */
class Z3dsFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun container(magic: String = "NCSD", version: Int = 1, headerSize: Int = 0x20, metadata: Int = 9): ByteArray =
        ByteBuffer.allocate(0x20 + metadata + 16).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("Z3DS".toByteArray()); put(magic.toByteArray()); put(version.toByte()); put(0)
            putShort(headerSize.toShort()); putInt(metadata); putLong(16); putLong(3_000_000_000L)
        }.array()

    @Test fun readsTheContainersHeader() {
        val h = Z3dsFile.header(container())!!
        assertEquals("NCSD", h.underlyingMagic)
        assertEquals(0x20L + 9, h.dataAt)
        assertEquals(3_000_000_000L, h.uncompressedSize)
    }

    @Test fun refusesWhatIsntOne() {
        assertNull(Z3dsFile.header(container(version = 2)))
        assertNull(Z3dsFile.header(container(headerSize = 0x10)))
        assertNull(Z3dsFile.header(ByteArray(0x20)))
        assertNull(Z3dsFile.header(ByteArray(8)))
    }

    @Test fun aZcciIsACartExtensionButNotOneToPatch() {
        assertTrue("zcci" in N3dsCart.EXTENSIONS)
        assertTrue(N3dsCart.compressed(tmp.newFile("x.zcci")))
        assertFalse(N3dsCart.compressed(tmp.newFile("x.3ds")))
    }

    @Test fun withoutTheDecoderAZcciIsNoCart() {
        val f = tmp.newFile("Pokemon X.zcci").apply { writeBytes(container()) }
        assertEquals("NCSD", Z3dsFile.header(f)?.underlyingMagic)
        assertNull(N3dsCart.header(f))
        assertFalse(N3dsCart.supported(f))
    }

    @Test fun anotherFormatInsideIsNoCart() {
        // Azahar's .zcxi / .z3dsx: an NCCH or a 3DSX inside, never a cart.
        val f = tmp.newFile("y.zcci").apply { writeBytes(container(magic = "NCCH")) }
        assertNull(N3dsCart.header(f))
    }
}
