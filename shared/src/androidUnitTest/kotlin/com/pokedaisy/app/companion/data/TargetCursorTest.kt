package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** The double battles' target cursor ([TargetCursor]): the decomps' gMultiUsePlayerCursor on the English carts, and found in
 * every retail cart whose config names its target handler. Skips a ROM that isn't here. */
class TargetCursorTest {
    private fun reader(rom: ByteArray): (Long, Int) -> ByteArray? = { addr, size ->
        val o = (addr - 0x08000000L).toInt()
        if (o < 0 || o + size > rom.size) null else rom.copyOfRange(o, o + size)
    }

    private fun header(rom: ByteArray) = String(rom, 0xAC, 4, Charsets.US_ASCII) to (rom[0xBC].toInt() and 0xFF)

    private fun configFor(code: String, rev: Int): NativeConfig? = when ("$code$rev") {
        "BPRE0" -> NATIVE_FIRERED_REV0
        "BPRE1" -> NATIVE_FIRERED_REV1
        "BPEE0" -> NATIVE_EMERALD_RETAIL
        else -> TelemetrySampler.otherRetailConfig(code, rev)
    }

    @Test
    fun theDecompsCursor() {
        for ((name, want) in listOf(
            "Pokemon - Emerald Version (USA, Europe).gba" to 0x03005D74L,
            "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba" to 0x03004FF4L,
            "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to 0x03004344L,
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.readBytes() ?: continue
            val (code, rev) = header(rom)
            val cfg = configFor(code, rev) ?: error("no config for $name")
            assertEquals(name, want, TargetCursor.find(cfg.handleInputChooseTarget, reader(rom)))
        }
    }

    /** Every retail cart here whose config has the handler: a cursor in IWRAM. */
    @Test
    fun foundInEveryRetailCart() {
        val dir = File(RETAIL_ROM_DIR).takeIf { it.isDirectory } ?: return
        var checked = 0
        // The German debug Ruby has its retail cart's header over code of its own: nothing found there, so doubles stay off.
        for (f in dir.listFiles().orEmpty().filter { it.extension == "gba" && "Debug" !in it.name && (it.name.startsWith("Pokemon - ") || it.name.startsWith("Pocket Monsters - ")) }) {
            val rom = f.readBytes()
            val (code, rev) = header(rom)
            val handler = configFor(code, rev)?.handleInputChooseTarget?.takeIf { it != 0L } ?: continue
            val at = TargetCursor.find(handler, reader(rom))
            assertNotNull(f.name, at)
            assert(at!! in 0x03000000L until 0x03008000L) { f.name }
            checked++
        }
        println("TargetCursorTest: $checked retail carts")
        if (File(dir, "Pokemon - Emerald Version (USA, Europe).gba").isFile) assert(checked > 1)
    }

    @Test
    fun noneWithoutAHandler() {
        assertNull(TargetCursor.find(0, { _, _ -> ByteArray(0) }))
        assertNull(TargetCursor.find(0x08001000L, { _, size -> ByteArray(size) }))
    }
}
