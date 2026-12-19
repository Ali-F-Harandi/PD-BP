package com.pokedaisy.app

import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * `RomArchive` and `RomIdentity`'s caches: invalidation (path+length+lastModified), defensive copy aliasing,
 *   short files, boundary offsets, renamed `.gba` zips, and concurrent Cp437 zip access.
 */
class RomArchiveRegressionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // -------------------------------------------------------------------------
    // 2. RomArchive & RomIdentity cache invalidation, aliasing, and edge probes
    // -------------------------------------------------------------------------

    private fun makeRom(code: String, title: String, rev: Int, size: Int = 4096): ByteArray =
        Random(code.hashCode()).nextBytes(size).also { b ->
            if (size >= 0xC0) {
                title.padEnd(12, '\u0000').take(12).toByteArray().copyInto(b, 0xA0)
                code.take(4).toByteArray().copyInto(b, 0xAC)
                b[0xB2] = 0x96.toByte()
                b[0xBC] = rev.toByte()
            }
        }

    private fun writeZip(file: File, entryName: String, bytes: ByteArray, charset: Charset = Charsets.UTF_8) {
        ZipOutputStream(file.outputStream(), charset).use { z ->
            z.putNextEntry(ZipEntry(entryName))
            z.write(bytes)
            z.closeEntry()
        }
    }

    private fun writeSevenZ(file: File, entryName: String, bytes: ByteArray) {
        if (file.exists()) file.delete()
        SevenZOutputFile(file).use { z ->
            val tmpEntry = tmp.newFile()
            tmpEntry.writeBytes(bytes)
            z.putArchiveEntry(z.createArchiveEntry(tmpEntry, entryName))
            z.write(bytes)
            z.closeArchiveEntry()
        }
    }

    @Test
    fun `cache invalidation on file replacement with same-length different-mtime and different-length same-mtime`() {
        val rom1 = makeRom("BPRE", "FIRE RED 1", 1, 2048)
        val rom2SameLen = makeRom("BPEE", "EMERALD 2", 2, 2048)
        val rom3DiffLen = makeRom("AXVE", "RUBY 3", 3, 4096)

        // Plain file replacement
        val plain = File(tmp.root, "same_path_plain.gba")
        val t1 = 1_700_000_000_000L
        val t2 = 1_700_000_010_000L
        plain.writeBytes(rom1)
        assertTrue(plain.setLastModified(t1))
        assertEquals("BPRE", RomIdentity.gameCode(plain))
        assertEquals(1, RomIdentity.revision(plain))

        // Same length, different mtime
        plain.writeBytes(rom2SameLen)
        assertTrue(plain.setLastModified(t2))
        assertEquals("BPEE", RomIdentity.gameCode(plain))
        assertEquals(2, RomIdentity.revision(plain))

        // Different length, same mtime (t2)
        plain.writeBytes(rom3DiffLen)
        assertTrue(plain.setLastModified(t2))
        assertEquals("AXVE", RomIdentity.gameCode(plain))
        assertEquals(3, RomIdentity.revision(plain))

        // Zip file replacement at same path
        val zipFile = File(tmp.root, "same_path.zip")
        writeZip(zipFile, "First.gba", rom1)
        assertTrue(zipFile.setLastModified(t1))
        assertEquals("First.gba", RomArchive.romEntry(zipFile)?.name)
        assertEquals("BPRE", RomIdentity.gameCode(zipFile))
        assertEquals(listOf("First", "same_path"), RomArchive.saveNames(zipFile))

        writeZip(zipFile, "SecondLongerName.gba", rom3DiffLen)
        assertTrue(zipFile.setLastModified(t2))
        assertEquals("SecondLongerName.gba", RomArchive.romEntry(zipFile)?.name)
        assertEquals(4096L, RomArchive.romSize(zipFile))
        assertEquals("AXVE", RomIdentity.gameCode(zipFile))
        assertEquals(listOf("SecondLongerName", "same_path"), RomArchive.saveNames(zipFile))

        // 7z file replacement at same path
        val szFile = File(tmp.root, "same_path.7z")
        writeSevenZ(szFile, "SzOne.gba", rom1)
        assertTrue(szFile.setLastModified(t1))
        assertEquals("BPRE", RomIdentity.gameCode(szFile))
        writeSevenZ(szFile, "SzTwo.gba", rom3DiffLen)
        assertTrue(szFile.setLastModified(t2))
        assertEquals("SzTwo.gba", RomArchive.romEntry(szFile)?.name)
        assertEquals("AXVE", RomIdentity.gameCode(szFile))
    }

    @Test
    fun `head512 cache returns defensive copies immune to caller mutation`() {
        val rom = makeRom("BPRE", "POKEMON FIRE", 1, 2048)
        val file = File(tmp.root, "defensive.gba").apply { writeBytes(rom) }

        val headCopy = RomArchive.readAt(file, 0, 512)!!
        assertEquals(512, headCopy.size)
        // Corrupt the returned buffer
        headCopy.fill(0x00)

        val codeSlice = RomArchive.readAt(file, 0xAC, 4)!!
        assertEquals("BPRE", String(codeSlice))
        codeSlice.fill('X'.code.toByte())

        assertEquals("BPRE", RomIdentity.gameCode(file))
        assertEquals("POKEMON FIRE", RomIdentity.headerTitle(file))
        assertEquals(1, RomIdentity.revision(file))
        assertArrayEquals(rom.copyOf(512), RomArchive.readAt(file, 0, 512))
    }

    @Test
    fun `RomArchive readAt handles short files, negative offsets, OOB, and zero len`() {
        val f0 = File(tmp.root, "empty.gba").apply { writeBytes(ByteArray(0)) }
        assertNull(RomArchive.readAt(f0, -1, 4))
        assertNull(RomArchive.readAt(f0, 0, -1))
        assertArrayEquals(ByteArray(0), RomArchive.readAt(f0, 0, 0))
        assertArrayEquals(ByteArray(0), RomArchive.readAt(f0, 0, 1)) // at the end: empty, as the file read gives
        assertNull(RomArchive.readAt(f0, 1, 0))
        assertNull(RomIdentity.gameCode(f0))
        assertFalse(RomIdentity.looksLikeRom(f0))

        val f1 = File(tmp.root, "one.gba").apply { writeBytes(byteArrayOf(0x5A)) }
        assertArrayEquals(byteArrayOf(0x5A), RomArchive.readAt(f1, 0, 1))
        assertArrayEquals(byteArrayOf(0x5A), RomArchive.readAt(f1, 0, 512))
        assertArrayEquals(ByteArray(0), RomArchive.readAt(f1, 1, 1))
        assertArrayEquals(ByteArray(0), RomArchive.readAt(f1, 1, 0))

        val f100 = File(tmp.root, "hundred.gba").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        assertArrayEquals(ByteArray(10) { (90 + it).toByte() }, RomArchive.readAt(f100, 90, 20))
        assertArrayEquals(ByteArray(0), RomArchive.readAt(f100, 100, 10))
        assertNull(RomArchive.readAt(f100, 101, 10))
        assertArrayEquals(ByteArray(100) { it.toByte() }, RomArchive.readAt(f100, 0, 1024))
    }

    @Test
    fun `renamed gba zip sniff and extract works after format==null check`() {
        val rom = makeRom("BPEE", "EMERALD", 0, 4096)
        val renamed = File(tmp.root, "renamed_zip.gba")
        writeZip(renamed, "Emerald.gba", rom)

        assertNull(RomArchive.formatOf(renamed))
        assertNull(RomArchive.romEntry(renamed)) // format == null
        val sniffed = RomArchive.sniff(renamed)
        assertEquals(RomArchive.Format.ZIP, sniffed)
        assertEquals("Emerald.gba", RomArchive.romEntry(renamed, sniffed)?.name)
        val out = File(tmp.root, "extracted.gba")
        assertNotNull(RomArchive.extract(renamed, out, sniffed))
        assertArrayEquals(rom, out.readBytes())
    }

    @Test
    fun `headCache and entryCache handle eviction past 256 and 512 entries cleanly`() {
        val dir = tmp.newFolder("evict")
        for (i in 0 until 270) {
            val rom = makeRom("BPR${('A' + (i % 26))}", "ROM$i", i and 0xFF, 512)
            val f = File(dir, "rom_$i.gba").apply { writeBytes(rom) }
            assertEquals("BPR${('A' + (i % 26))}", RomIdentity.gameCode(f))
        }
        // Re-check earliest file after eviction
        val first = File(dir, "rom_0.gba")
        assertEquals("BPRA", RomIdentity.gameCode(first))
    }

    @Test
    fun `Cp437 zip concurrent access stress across entry, readAt, open, and saveNames`() {
        val rom = makeRom("BPRE", "POKEMON FIRE", 1, 4096)
        val cp437 = Charset.forName("Cp437")
        val archive = File(tmp.root, "Pokémon Cp437 Stress.zip")
        writeZip(archive, "Pokémon FireRed.gba", rom, cp437)

        val threads = 6
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        val tasks = (0 until threads).map {
            pool.submit {
                try {
                    start.await()
                    repeat(50) {
                        assertEquals("Pokémon FireRed.gba", RomArchive.romEntry(archive)?.name)
                        assertEquals("BPRE", RomIdentity.gameCode(archive))
                        assertEquals(listOf("Pokémon FireRed", "Pokémon Cp437 Stress"), RomArchive.saveNames(archive))
                        assertArrayEquals(rom.copyOf(512), RomArchive.readAt(archive, 0, 512))
                        assertArrayEquals(rom.copyOfRange(512, 576), RomArchive.readAt(archive, 512, 64))
                        assertArrayEquals(rom, RomArchive.open(archive).use { it.readBytes() })
                    }
                } catch (e: Throwable) {
                    failure.compareAndSet(null, e)
                }
            }
        }
        start.countDown()
        tasks.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
        failure.get()?.let { throw AssertionError("Concurrent Cp437 zip failure", it) }
    }
}
