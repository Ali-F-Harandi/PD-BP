@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.XdeltaPatch
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.toKString
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use
import platform.posix.getenv

/** Verifies Apple Compression [IosXdeltaLzma] unpacks real xdelta3 multi-window `-S lzma` patches byte-for-byte. */
class IosXdeltaLzmaTest {
    private fun made(n: Int, seed: Int): ByteArray {
        var x = seed
        return ByteArray(n) {
            x = (x * 1103515245 + 12345) and 0x7fffffff
            (x shr 16).toByte()
        }
    }

    private fun fixtureDir(): Path? {
        val shaders = getenv("PK_SHADER_DIR")?.toKString() ?: return null
        // PK_SHADER_DIR is app/src/main/assets/shaders: up three to app/src.
        val dir = shaders.toPath().parent?.parent?.parent?.let { it / "test" / "resources" / "xdelta" } ?: return null
        return dir.takeIf { FileSystem.SYSTEM.exists(it / "lzma.xdelta") }
    }

    @Test
    fun unpacksXdelta3LzmaSectionsAcrossWindows() {
        val fixtures = fixtureDir() ?: return
        val fs = FileSystem.SYSTEM
        val tempDir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "ios-xdelta-${Random.nextLong().toULong().toString(16)}"
        fs.createDirectories(tempDir)
        try {
            val source = made(200_000, 1)
            val rom = tempDir / "src.bin"
            fs.sink(rom).buffer().use { it.write(source) }

            val patch = XdeltaPatch.open(fixtures / "lzma.xdelta")
            assertEquals(XdeltaPatch.SECONDARY_LZMA, patch.secondary)
            assertEquals(13, patch.windows.size)

            val out = Buffer()
            IosXdeltaLzma().use { secondary ->
                patch.apply(rom, secondary) { chunk -> out.write(chunk) }
            }
            val sha256 = out.readByteArray().toByteString().sha256().hex()
            assertEquals("24d3e81bb8124a64a22e5a6fea1752437e1355acf17637aea5c79c251c44c6fb", sha256)
            assertTrue(patch.checked)
        } finally {
            runCatching { fs.delete(tempDir / "src.bin") }
            runCatching { fs.delete(tempDir) }
        }
    }
}
