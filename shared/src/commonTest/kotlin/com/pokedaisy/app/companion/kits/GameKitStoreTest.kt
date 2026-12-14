package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.RomPatchFiles
import com.pokedaisy.app.XdeltaPatch
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import okio.buffer
import okio.use

class GameKitStoreTest {
    private fun tempDir(prefix: String): Path {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "$prefix-${Random.nextLong().toULong().toString(16)}"
        FileSystem.SYSTEM.createDirectories(dir)
        return dir
    }

    private fun deleteTree(path: Path) {
        val fs = FileSystem.SYSTEM
        if (!fs.exists(path)) return
        if (fs.metadataOrNull(path)?.isDirectory == true) {
            for (child in fs.list(path)) deleteTree(child)
        }
        runCatching { fs.delete(path) }
    }

    private val minimalKitToml = """
        format = 1

        [kit]
        id = 'tester.sample'
        name = 'Sample Kit'
        author = 'Tester'
        version = 1

        [game]
        title = 'Sample Game'
        engine = 'firered'
        sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'

        [config]
        base = 'firered_rev0'
    """.trimIndent().encodeToByteArray()

    @Test
    fun zipAndUnzipRoundTrip() {
        val raw = GameKitStore.zip(mapOf("kit.toml" to minimalKitToml))
        val unpacked = GameKitStore.unzip(raw)
        assertEquals(setOf("kit.toml"), unpacked.keys)
        assertTrue(minimalKitToml.contentEquals(unpacked.getValue("kit.toml")))
    }

    @Test
    fun badArchivesAreRejected() {
        assertFailsWith<KitError> { GameKitStore.unzip("not a zip".encodeToByteArray()) }
        assertFailsWith<KitError> { GameKitStore.unzip(GameKitStore.zip(mapOf("../kit.toml" to ByteArray(1)))) }
        assertFailsWith<KitError> { GameKitStore.unzip(GameKitStore.zip(mapOf("dir/kit.toml" to ByteArray(1)))) }
        assertFailsWith<KitError> { GameKitStore.unzip(GameKitStore.zip(mapOf("evil.so" to ByteArray(1)))) }
    }

    @Test
    fun addListToggleDeleteAndLoadRegistry() {
        val dir = tempDir("kit-store")
        try {
            val files = mapOf("kit.toml" to minimalKitToml)
            val added = GameKitStore.add(dir, files, emptySet(), "1.7.0")
            assertEquals("tester.sample", added.info.id)
            assertTrue(GameKitStore.looksLikeKit("anything.zip", dir / "tester.sample.pdkit"))

            val listed = GameKitStore.list(dir, emptySet(), "1.7.0")
            assertEquals(1, listed.size)
            assertEquals("tester.sample", listed.single().id)
            assertFalse(listed.single().off)

            GameKitStore.loadRegistry(enabled = true, dir = dir, offIds = emptySet(), appVersion = "1.7.0")
            assertTrue(GameKitRegistry.enabled)
            assertEquals(listOf("tester.sample"), GameKitRegistry.kits.map { it.info.id })

            GameKitStore.loadRegistry(enabled = true, dir = dir, offIds = setOf("tester.sample"), appVersion = "1.7.0")
            assertEquals(emptyList(), GameKitRegistry.kits)

            GameKitStore.delete(dir, "tester.sample")
            assertEquals(emptyList(), GameKitStore.list(dir, emptySet(), "1.7.0"))
        } finally {
            GameKitRegistry.enabled = false
            GameKitRegistry.kits = emptyList()
            deleteTree(dir)
        }
    }

    @Test
    fun crashGuardMarkerRoundTrip() {
        val dir = tempDir("kit-guard")
        try {
            assertNull(GameKitStore.takeSuspect(dir))
            GameKitStore.gameStarting(dir, "tester.sample")
            assertEquals("tester.sample", GameKitStore.takeSuspect(dir))
            assertNull(GameKitStore.takeSuspect(dir))

            GameKitStore.gameStarting(dir, "tester.sample")
            GameKitStore.gameSettled(dir)
            assertNull(GameKitStore.takeSuspect(dir))
        } finally {
            deleteTree(dir)
        }
    }

    @Test
    fun findAndApplySharedXdelta() {
        val dir = tempDir("xdelta-shared")
        try {
            val sourceBytes = ByteArray(64) { (it * 3 + 1).toByte() }
            val targetBytes = sourceBytes.copyOf().also { it[10] = 0x7F; it[11] = 0x55 }
            val rom = dir / "base.nds"
            val wrong = dir / "wrong.nds"
            val patchFile = dir / "hack.xdelta"
            val outDir = dir / "out"
            FileSystem.SYSTEM.sink(rom).buffer().use { it.write(sourceBytes) }
            FileSystem.SYSTEM.sink(wrong).buffer().use { it.write(ByteArray(64) { 0x22 }) }
            FileSystem.SYSTEM.sink(patchFile).buffer().use { it.write(makeSimpleXdelta(sourceBytes, targetBytes)) }

            val patch = XdeltaPatch.open(patchFile)
            assertTrue(patch.checked)
            val match = RomPatchFiles.findXdeltaBase(
                patch = patch,
                candidates = listOf(wrong, rom),
                pathOf = { it },
                nameWithoutExtOf = { it.name.substringBeforeLast('.') },
                sizeOf = { FileSystem.SYSTEM.metadataOrNull(it)?.size ?: -1L },
            )
            assertEquals(rom, match.base)

            val result = RomPatchFiles.applyXdelta(patch, rom, outDir, "hack.nds")
            assertFalse(result.existed)
            val written = FileSystem.SYSTEM.source(result.path).buffer().use { it.readByteArray() }
            assertTrue(targetBytes.contentEquals(written))

            // Applying again recognizes the identical existing file.
            val again = RomPatchFiles.applyXdelta(patch, rom, outDir, "hack.nds")
            assertTrue(again.existed)
            assertEquals(result.path, again.path)
        } finally {
            deleteTree(dir)
        }
    }

    /** Builds a minimal single-window RFC 3284 VCDIFF patch with Adler-32 checksum that copies [source] and adds [target]. */
    private fun makeSimpleXdelta(source: ByteArray, target: ByteArray): ByteArray {
        // Window copies first 10 bytes from source (COPY size=10, mode=0, addr=0), then ADD remaining bytes.
        val addBytes = target.copyOfRange(10, target.size)
        val inst = Buffer().apply {
            // Default table: code 19 = COPY(0, mode=0), then 25 = COPY(10, mode=0) -> wait:
            // Table indices: 0=RUN(0), 1..18=ADD(0..17), 19=COPY(0,0), 20..34=COPY(4..18, 0) -> COPY(10,0) = 19 + (10 - 3) = 26!
            writeByte(26) // COPY size=10, mode=0
            writeByte(1)  // ADD size=0 (size follows as varint)
            writeVarint(addBytes.size.toLong())
        }.readByteArray()
        val addr = Buffer().apply { writeVarint(0L) }.readByteArray()
        val adler = XdeltaPatch.adler32(target)

        val deltaBody = Buffer().apply {
            writeVarint(target.size.toLong())
            writeByte(0) // deltaIndicator = 0
            writeVarint(addBytes.size.toLong())
            writeVarint(inst.size.toLong())
            writeVarint(addr.size.toLong())
            writeInt(adler.toInt())
            write(addBytes)
            write(inst)
            write(addr)
        }.readByteArray()

        return Buffer().apply {
            writeByte(0xD6); writeByte(0xC3); writeByte(0xC4); writeByte(0x00)
            writeByte(0x00) // hdr indicator: no secondary, no custom table, no app header
            writeByte(0x05) // win indicator: VCD_SOURCE (1) | VCD_ADLER32 (4)
            writeVarint(source.size.toLong()) // source segment length
            writeVarint(0L)                   // source segment position
            writeVarint(deltaBody.size.toLong())
            write(deltaBody)
        }.readByteArray()
    }

    private fun Buffer.writeVarint(value: Long) {
        val parts = ArrayList<Int>()
        var v = value
        parts += (v and 0x7F).toInt()
        v = v ushr 7
        while (v > 0L) {
            parts += ((v and 0x7F).toInt() or 0x80)
            v = v ushr 7
        }
        for (i in parts.lastIndex downTo 0) writeByte(parts[i])
    }
}
