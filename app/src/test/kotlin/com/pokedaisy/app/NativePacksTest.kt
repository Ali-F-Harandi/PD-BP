package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

/** A downloaded core that a start died loading is checked again before the next one runs it. */
class NativePacksTest {
    @get:Rule val tmp = TemporaryFolder()

    private val good = ByteArray(300_000) { (it * 31).toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(good).joinToString("") { "%02x".format(it) }

    private fun pack(bytes: ByteArray) = File(tmp.root, "core.so").apply { writeBytes(bytes) }
    private fun died(file: File) = File(file.path + ".loading").createNewFile()

    @Test fun aWholeCoreLoadsAndLeavesNoMark() {
        val f = pack(good)
        assertTrue(NativePacks.whole(f, f.length(), hash))
        assertEquals("loaded", NativePacks.loading(f) { assertTrue(File(f.path + ".loading").exists()); "loaded" })
        assertFalse(File(f.path + ".loading").exists())
    }

    @Test fun aDamagedCoreGoesAfterTheStartItEnded() {
        val f = pack(good.copyOf().also { it.fill(0, 100_000, 104_096) })
        died(f)
        assertFalse(NativePacks.whole(f, good.size.toLong(), hash))
        assertFalse(f.exists()) // the library asks for the download again
        assertFalse(File(f.path + ".loading").exists())
    }

    @Test fun aWholeCoreIsKeptAfterAStartThatEndedForAnotherReason() {
        val f = pack(good)
        died(f)
        assertTrue(NativePacks.whole(f, f.length(), hash))
        assertTrue(f.exists())
    }

    @Test fun aCoreThatRefusesToLoadKeepsItsMark() {
        val f = pack(good)
        runCatching { NativePacks.loading(f) { throw UnsatisfiedLinkError("no") } }
        assertTrue(File(f.path + ".loading").exists()) // so its hash is checked before the next try
    }
}
