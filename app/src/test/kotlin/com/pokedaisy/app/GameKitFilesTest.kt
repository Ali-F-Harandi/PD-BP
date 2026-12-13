package com.pokedaisy.app

import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.KitKeys
import com.pokedaisy.app.companion.kits.KitPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A .pdkit unzipped the way the app keeps one (GameKitFiles.unzip): flat, capped, nothing else. */
class GameKitFilesTest {
    private val testKey = KitKeys.Key(7, "6c0100211a5568a00c9003244f68aa6cfc9a51c3a6a75f4465266fee83ea0a71")

    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { bos ->
        ZipOutputStream(bos).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    private fun refused(raw: ByteArray) {
        try { GameKitFiles.unzip(raw); fail("unzipped") } catch (_: KitError) {}
    }

    @Test
    fun anOfficialPdkitReads() {
        val raw = javaClass.getResourceAsStream("/kits/official.test-odyssey-1.pdkit")!!.readBytes()
        val files = GameKitFiles.unzip(raw)
        assertEquals(setOf("kit.toml", "manifest.toml", "signature"), files.keys)
        val kit = KitPackage.read(files, "1.7.0", listOf(testKey))
        assertTrue(kit.official)
        assertEquals("official.test-odyssey", kit.info.id)
    }

    @Test
    fun badPackagesAreRefused() {
        refused("not a zip".toByteArray())
        refused(zip("../kit.toml" to ByteArray(1)))
        refused(zip("dir/kit.toml" to ByteArray(1)))
        refused(zip("evil.so" to ByteArray(1)))
        refused(zip(*(1..20).map { "p$it.png" to ByteArray(1) }.toTypedArray()))
        // A zip bomb stops at the cap: 8 MB of zeros packs into a few KB.
        refused(zip("kit.toml" to ByteArray(8 * 1024 * 1024)))
        refused(ByteArray(3 * 1024 * 1024).also { it[0] = 0x50; it[1] = 0x4B; it[2] = 3; it[3] = 4 })
    }
}
