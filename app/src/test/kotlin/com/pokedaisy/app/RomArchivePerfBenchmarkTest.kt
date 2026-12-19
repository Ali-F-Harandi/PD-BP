package com.pokedaisy.app

import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Method
import java.nio.charset.Charset
import java.nio.file.Files
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/**
 * Deterministic JVM microbenchmarks for RomArchive + RomIdentity. Opt-in: POKEDAISY_BENCH=1 (it only prints numbers).
 * Measures both wall-clock time (median & mean ms/op) and thread-allocated bytes via [ThreadMXBean],
 * asserting functional correctness on every benchmarked operation.
 */
class RomArchivePerfBenchmarkTest {

    private class ThreadAllocTracker {
        private val bean: Any
        private val getBytesMethod: Method

        init {
            val mgmt = Class.forName("java.lang.management.ManagementFactory")
            val rawBean = mgmt.getMethod("getThreadMXBean").invoke(null)!!
            val sunBeanClass = Class.forName("com.sun.management.ThreadMXBean")
            sunBeanClass.getMethod("setThreadAllocatedMemoryEnabled", Boolean::class.javaPrimitiveType).invoke(rawBean, true)
            bean = rawBean
            getBytesMethod = sunBeanClass.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        }

        fun currentThreadAllocatedBytes(): Long =
            (getBytesMethod.invoke(bean, Thread.currentThread().id) as Long).coerceAtLeast(0L)
    }

    private inline fun measureBenchmark(
        name: String,
        warmupRounds: Int,
        measuredRounds: Int,
        opsPerRound: Int,
        block: () -> Long,
    ) {
        val tracker = ThreadAllocTracker()
        var sink = 0L
        repeat(warmupRounds) {
            sink = sink xor block()
        }
        val roundNs = LongArray(measuredRounds)
        val roundAlloc = LongArray(measuredRounds)
        for (r in 0 until measuredRounds) {
            val a0 = tracker.currentThreadAllocatedBytes()
            val t0 = System.nanoTime()
            sink = sink xor block()
            val t1 = System.nanoTime()
            val a1 = tracker.currentThreadAllocatedBytes()
            roundNs[r] = t1 - t0
            roundAlloc[r] = (a1 - a0).coerceAtLeast(0L)
        }
        val sortedNs = roundNs.sorted()
        val sortedAlloc = roundAlloc.sorted()
        val medianMsPerOp = (sortedNs[measuredRounds / 2] / 1e6) / opsPerRound
        val meanMsPerOp = (roundNs.average() / 1e6) / opsPerRound
        val medianTotalMs = sortedNs[measuredRounds / 2] / 1e6
        val medianAllocPerOp = sortedAlloc[measuredRounds / 2].toDouble() / opsPerRound
        val meanAllocPerOp = roundAlloc.average() / opsPerRound
        println(
            String.format(
                Locale.US,
                "BENCHMARK_METRIC: name=%s rounds=%d ops_per_round=%d median_ms_per_op=%.6f mean_ms_per_op=%.6f median_total_ms=%.3f median_alloc_bytes_per_op=%.1f mean_alloc_bytes_per_op=%.1f sink=%d",
                name,
                measuredRounds,
                opsPerRound,
                medianMsPerOp,
                meanMsPerOp,
                medianTotalMs,
                medianAllocPerOp,
                meanAllocPerOp,
                sink,
            ),
        )
    }

    @Test
    fun benchmarkRomArchiveAndIdentityQueries() {
        assumeTrue(System.getenv("POKEDAISY_BENCH") == "1")
        val dir = Files.createTempDirectory("rom-archive-bench").toFile()
        try {
            val rom = Random(42).nextBytes(64 * 1024).also { b ->
                "POKEMON FIRE".toByteArray().copyInto(b, 0xA0)
                "BPRE".toByteArray().copyInto(b, 0xAC)
                b[0xB2] = 0x96.toByte()
                b[0xBC] = 1
            }

            val zipFile = File(dir, "FireRed.zip").apply {
                ZipOutputStream(outputStream()).use { z ->
                    z.putNextEntry(ZipEntry("readme.txt")); z.write("readme".toByteArray()); z.closeEntry()
                    z.putNextEntry(ZipEntry("roms/FireRed.gba")); z.write(rom); z.closeEntry()
                }
            }

            val sevenZFile = File(dir, "FireRed.7z").apply {
                val srcRom = File(dir, "src_FireRed.gba").apply { writeBytes(rom) }
                SevenZOutputFile(this).use { z ->
                    z.putArchiveEntry(z.createArchiveEntry(srcRom, "FireRed.gba"))
                    z.write(rom)
                    z.closeArchiveEntry()
                }
                srcRom.delete()
            }

            val cp437Zip = File(dir, "Pokémon FireRed.zip").apply {
                ZipOutputStream(outputStream(), Charset.forName("Cp437")).use { z ->
                    z.putNextEntry(ZipEntry("Pokémon FireRed.gba")); z.write(rom); z.closeEntry()
                }
            }

            val renamedZip = zipFile.copyTo(File(dir, "import-renamed.gba"))
            val extractOut = File(dir, "extracted.gba")

            val archives = listOf(zipFile, sevenZFile, cp437Zip)
            val opsPerRound = 10

            measureBenchmark(
                name = "rom_archive_header_queries",
                warmupRounds = 2,
                measuredRounds = 5,
                opsPerRound = opsPerRound,
            ) {
                var acc = 0L
                for (iter in 0 until opsPerRound) {
                    for (archive in archives) {
                        val entry = RomArchive.romEntry(archive)
                        assertNotNull(entry)
                        assertEquals(rom.size.toLong(), RomArchive.romSize(archive))
                        assertTrue(RomArchive.saveNames(archive).isNotEmpty())
                        assertTrue(RomIdentity.looksLikeRom(archive))
                        assertEquals("BPRE", RomIdentity.gameCode(archive))
                        assertEquals("POKEMON FIRE", RomIdentity.headerTitle(archive))
                        assertEquals(1, RomIdentity.revision(archive))
                        assertFalse(RomIdentity.isGameBoy(archive))
                        assertFalse(RomIdentity.isNds(archive))
                        acc += entry!!.size
                    }
                    // Also cover sniff + extract on a renamed .gba archive copy
                    val fmt = RomArchive.sniff(renamedZip)
                    assertEquals(RomArchive.Format.ZIP, fmt)
                    if (iter == 0) {
                        assertNotNull(RomArchive.extract(renamedZip, extractOut, fmt))
                        assertEquals(rom.size.toLong(), extractOut.length())
                    }
                }
                acc
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
