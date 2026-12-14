package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Test

/** The library's verdict (RomSupportClassifier, which CompanionSupport and the library tags read) takes Hasep by its
 * table as detect() does: a player's Hasep ROM was tagged NOT SUPPORTED while it played with its companion. */
class HasepLibraryTest {
    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()

    private val head: ByteArray by lazy { FixtureMemoryReader.bytes("hasep/rom_head.bin") }

    /** A 32 MB BPEE file (sparse) with [head] at its start: the fixture's head has no Nintendo header, so the game code
     * is written in. */
    private fun rom(head: ByteArray): java.io.File = tmp.newFile().also { f ->
        java.io.RandomAccessFile(f, "rw").use { r ->
            r.write(head.copyOf().also { "BPEE".encodeToByteArray().copyInto(it, 0xAC) })
            r.setLength(0x2000000L)
        }
    }

    private fun supported(f: java.io.File): Boolean {
        val path = f.toOkioPath()
        return RomSupportClassifier.isSupported(
            reader = RomIdentityReader.forPath(path),
            size = f.length(),
            readAt = { off, len -> FileSystem.SYSTEM.openReadOnly(path).use { it.readUpTo(off, len) } },
            openSource = { FileSystem.SYSTEM.source(path) },
        )
    }

    @Test
    fun `a Hasep ROM is supported in the library`() {
        assertEquals(true, supported(rom(head)))
    }

    @Test
    fun `the same size of BPEE hack without the table is not`() {
        assertEquals(false, supported(rom(ByteArray(head.size))))
    }
}
