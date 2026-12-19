@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.core

import com.pokedaisy.app.companion.data.EmulatorCore
import com.pokedaisy.app.companion.data.InProcessReader
import com.pokedaisy.app.core.pkapi.PK_API_PLATFORM_NDS
import com.pokedaisy.app.core.pkapi.pk_api_ra_read_memory
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import okio.Path.Companion.toPath
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fwrite
import platform.posix.getenv
import platform.posix.setenv
import platform.posix.unlink
import platform.posix.unsetenv
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [PkApiCore] in the iPad simulator, on linux/make_diagnostic.py's ROMs (no commercial content), which
 * shared/build.gradle.kts writes and names in PK_DIAGNOSTIC_DIR: the data code reads the running game through it.
 */
class PkApiCoreTest {
    private val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString(), "PK_DIAGNOSTIC_DIR not set").trimEnd('/')

    @AfterTest
    fun close() = PkApiCore.stop()

    @Test
    fun soundRenderHandleDeliversPcmAndParksWithoutChangingThePlayer() {
        assertTrue(PkApiCore.start("$dir/diagnostic.gb", null))
        repeat(30) { PkApiCore.runFrame() }
        val playerBytes = PkApiCore.read(0xC000, 1)
        val render = openSoundRenderCore("$dir/diagnostic-sound.gb".toPath())
        try {
            assertEquals(PkApiCore.SAMPLE_RATE, render.sampleRate)
            val samples = ShortArray(4096)
            var audible = false
            repeat(30) {
                render.frame()
                val count = render.audio(samples)
                audible = audible || (0 until count).any { samples[it] != 0.toShort() }
            }
            assertTrue(audible)
            assertTrue(render.parkGb(0xC100))
            assertTrue(render.gbCall(0x310, 0x39, 0, 0xC100))
            assertContentEquals(byteArrayOf(0x39), render.readCoreMemory(0xC102, 1))
            assertContentEquals(playerBytes, PkApiCore.read(0xC000, 1))
        } finally {
            render.close()
        }
    }

    @Test
    fun appearanceBlocksAcceptTheSignedCrcAndRejectAMismatchedBatch() {
        val addresses = intArrayOf(0x080000A0, 0x080000A1)
        val lengths = intArrayOf(1, 1)
        val crcs = intArrayOf(0xB969BE79u.toInt(), 0)
        val bytes = byteArrayOf(0x11, 0x22)
        assertEquals(-1, PkApiCore.replaceLookBlocks(addresses, lengths, crcs, bytes))
        assertTrue(PkApiCore.start("$dir/diagnostic.gba", null))
        assertEquals(-1, PkApiCore.replaceLookBlocks(addresses, lengths, crcs, bytes))
        assertEquals(1, PkApiCore.replaceLookBlocks(
            addresses.copyOf(1), lengths.copyOf(1), crcs.copyOf(1), bytes.copyOf(1)))
        assertEquals(0, PkApiCore.replaceLookBlocks(intArrayOf(), intArrayOf(), intArrayOf(), byteArrayOf()))
        assertEquals(1, PkApiCore.replaceLookBlocks(
            addresses.copyOf(1), lengths.copyOf(1), crcs.copyOf(1), bytes.copyOf(1)))
        assertTrue(!PkApiCore.refreshLook(null))
        assertEquals(0, PkApiCore.repaletteLook(byteArrayOf(), ByteArray(32)))
    }

    @Test
    fun followerAssetsCannotEnableAnUnknownGameOrLeakAcrossCoreTeardown() {
        val frames = ByteArray(3072) { 0x11 }
        val palette = ByteArray(32) { 0xFF.toByte() }
        fun setAndClear() {
            PkApiCore.setFollower(frames, palette)
            PkApiCore.showFollower(true)
            PkApiCore.setFollower(frames.copyOf(3071), palette)
            PkApiCore.setFollower(frames, palette.copyOf(31))
            PkApiCore.setFollower(frames, null)
            PkApiCore.setFollower(null, palette)
            PkApiCore.setFollower(null, null)
            PkApiCore.showFollower(false)
        }
        setAndClear()
        for (cart in listOf("diagnostic.gb", "diagnostic.gba")) {
            assertTrue(PkApiCore.start("$dir/$cart", null))
            repeat(30) { PkApiCore.runFrame() }
            val before = assertNotNull(PkApiCore.stateThumbnail())
            PkApiCore.setFollower(frames, palette); PkApiCore.showFollower(true)
            repeat(10) { PkApiCore.runFrame() }
            assertContentEquals(before, PkApiCore.stateThumbnail())
            setAndClear(); PkApiCore.stop(); setAndClear()
        }
    }

    @Test
    fun flightTransportWithoutVerifiedConfigurationIsInertOnBothPlatforms() {
        fun idle() {
            PkApiCore.configureFlight(intArrayOf(1, 2, 3))
            assertEquals(0, PkApiCore.flightState)
            assertEquals(-1, PkApiCore.flightTakeOff())
            assertEquals(-3, PkApiCore.setFlightRoute(byteArrayOf(1, 4)))
            assertEquals(-3, PkApiCore.setFlightRoute(byteArrayOf()))
            assertEquals(-1, PkApiCore.flightRouteDone)
            assertTrue(!PkApiCore.flightAreaTurned)
            PkApiCore.setFlightArea(byteArrayOf(0))
            PkApiCore.setFlightArea(null)
            PkApiCore.flightLand()
            PkApiCore.configureFlight(null)
        }
        idle()
        for (cart in listOf("diagnostic.gb", "diagnostic.gba")) {
            assertTrue(PkApiCore.start("$dir/$cart", null))
            repeat(30) { PkApiCore.runFrame() }
            val frame = assertNotNull(PkApiCore.stateThumbnail())
            idle()
            repeat(3) { PkApiCore.runFrame() }
            assertContentEquals(frame, PkApiCore.stateThumbnail())
            PkApiCore.stop(); idle()
        }
    }

    @Test
    fun expandedRendererBridgeKeepsUnknownGamesOnTheirOriginalPicture() {
        assertTrue(PkApiCore.fieldKnows(0x1F1C08FB))
        assertTrue(!PkApiCore.fieldKnows(0))
        assertTrue(PkApiCore.wideKnows(0x1F1C08FB))
        assertTrue(!PkApiCore.wideKnows(0))
        assertTrue(!PkApiCore.configureWide(0x1F1C08FB))
        assertTrue(!PkApiCore.addWideDerived(1, 0x1F1C08FB, intArrayOf()))
        for (cart in listOf("diagnostic.gb", "diagnostic.gba")) {
            assertTrue(PkApiCore.start("$dir/$cart", null))
            val buffer = assertNotNull(PkApiCore.wideVideo())
            assertTrue(!PkApiCore.configureWide(0))
            PkApiCore.setWideView(-10, -10, Int.MAX_VALUE, Int.MAX_VALUE)
            PkApiCore.setWideDraw(false)
            repeat(3) {
                PkApiCore.runFrame()
                assertEquals(buffer, PkApiCore.wideVideo())
                assertEquals(0, PkApiCore.wideWidth); assertEquals(0, PkApiCore.wideHeight)
                assertTrue(!PkApiCore.wideSkipped); assertEquals(0, PkApiCore.wideFault)
                assertNotNull(PkApiCore.video())
            }
            PkApiCore.setWideView(0, 0, 0, 0); PkApiCore.setWideDraw(true)
            PkApiCore.stop()
            assertNull(PkApiCore.wideVideo()); assertEquals(0, PkApiCore.wideWidth)
            assertTrue(PkApiCore.wideWantsClose)
            assertEquals(com.pokedaisy.app.WideCamera.SCENE_OFF, PkApiCore.wideScene)
        }
    }

    @Test
    fun gameBoyRunsAndIsRead() {
        val save = "$dir/pk_api_ios.sav"
        unlink(save)
        assertTrue(PkApiCore.start("$dir/diagnostic.gb", save))
        assertSame(PkApiCore, EmulatorCore.current)
        assertEquals(EmulatorCore.PLATFORM_GB, PkApiCore.platform())
        assertEquals(160, PkApiCore.videoWidth)
        assertEquals(144, PkApiCore.videoHeight)
        assertEquals(32768L, PkApiCore.romSize())
        assertEquals("", PkApiCore.romCode())
        assertContentEquals("PD-TEST-GB".encodeToByteArray(), PkApiCore.romRead(0x134, 10))
        assertNull(PkApiCore.romRead(32768 - 4, 10))

        repeat(30) { PkApiCore.runFrame() }
        // The ROM adds one to WRAM 0xC000 each frame; read the way the companion's decoders read.
        val before = InProcessReader.readCoreMemory(0xC000, 1)[0]
        val samples = ShortArray(8192)
        var heard = false
        repeat(10) {
            PkApiCore.runFrame()
            val n = PkApiCore.audio(samples)
            assertTrue(n in 1000..4000, "$n samples a frame")
            if ((0 until n).any { samples[it] != 0.toShort() }) heard = true
        }
        val after = InProcessReader.readCoreMemory(0xC000, 1)[0]
        assertEquals(10, (after - before) and 0xFF)
        assertTrue(heard, "no sound from the tone")

        PkApiCore.finishSave(120)
        PkApiCore.stop()
        assertSame(EmulatorCore.None, EmulatorCore.current)
        assertEquals(-1, PkApiCore.platform())
        assertNull(PkApiCore.readBytes(0xC000, 1))
    }

    @Test
    fun gbaRunsAndIsRead() {
        assertTrue(PkApiCore.start("$dir/diagnostic.gba", null))
        assertEquals(EmulatorCore.PLATFORM_GBA, PkApiCore.platform())
        assertEquals("BPRE", PkApiCore.romCode())
        assertContentEquals("BPRE".encodeToByteArray(), PkApiCore.readBytes(0x080000AC, 4))
        assertNull(PkApiCore.romRead(0, 4))
        repeat(10) { PkApiCore.runFrame() }
        val px = assertNotNull(PkApiCore.video()).reinterpret<ByteVar>()
        assertEquals(240, PkApiCore.videoWidth)
        assertEquals(160, PkApiCore.videoHeight)
        // Mode 3 stripes: the first two pixels differ.
        assertNotEquals((0..2).map { px[it] }, (4..6).map { px[it] })
        val thumbnail = assertNotNull(com.pokedaisy.app.companion.data.RomArt.Image.decodePng(assertNotNull(PkApiCore.stateThumbnail())))
        assertEquals(160, thumbnail.width)
        assertTrue(thumbnail.argb.all { it ushr 24 == 255 }, "state thumbnails must be opaque")
        assertNotEquals(thumbnail.argb[0], thumbnail.argb[1])
    }

    @Test
    fun audioRatesSupportSlowMotionAndFastForwardOnBothCores() {
        val samples = ShortArray(16384)
        for (rom in listOf("diagnostic.gba", "diagnostic.gb")) {
            assertTrue(PkApiCore.start("$dir/$rom", null))
            // Let the Game Boy boot and enable its LCD/audio before timing full frames.
            repeat(60) { PkApiCore.runFrame() }
            for (speed in listOf(0.25, 1.0, 2.0, 10.0)) {
                PkApiCore.setAudioRate(PkApiCore.SAMPLE_RATE / speed)
                repeat(4) { PkApiCore.runFrame() }
                // The core mixes sound in blocks, so compare a half second rather than one frame's boundary.
                var count = 0
                repeat(30) {
                    PkApiCore.runFrame()
                    count += PkApiCore.audio(samples)
                }
                val expected = PkApiCore.SAMPLE_RATE / speed / com.pokedaisy.app.game.FramePacer.FPS * 2 * 30
                assertTrue(kotlin.math.abs(count - expected) < expected * 0.01 + 128,
                    "$rom at ${speed}x: $count samples, expected $expected")
            }
            PkApiCore.stop()
        }
    }

    @Test
    fun ndsAudioRatesMatchNdsFpsAtNormalAndFastForward() {
        val romPath = "$dir/diagnostic-audio.nds"
        writeBytes(romPath, retailCartProbeNds(size = 0x12080))
        val samples = ShortArray(16384)
        try {
            assertTrue(PkApiCore.start(romPath, null))
            repeat(6) { PkApiCore.runFrame() }
            for (speed in listOf(0.5, 1.0, 2.0, 4.0)) {
                PkApiCore.setAudioRate(PkApiCore.SAMPLE_RATE / speed)
                repeat(4) { PkApiCore.runFrame() }
                var count = 0
                repeat(30) {
                    PkApiCore.runFrame()
                    count += PkApiCore.audio(samples)
                }
                val expected = PkApiCore.SAMPLE_RATE / speed / com.pokedaisy.app.game.FramePacer.NDS_FPS * 2 * 30
                assertTrue(kotlin.math.abs(count - expected) < expected * 0.03 + 256,
                    "nds at ${speed}x: $count samples, expected $expected")
            }
        } finally {
            PkApiCore.stop()
            unlink(romPath)
        }
    }

    @Test
    fun extendedStateRestoresGameBoyMemoryThroughCinterop() {
        val state = "$dir/cinterop-state.ss"
        assertTrue(PkApiCore.start("$dir/diagnostic.gb", "$dir/cinterop-state.sav"))
        repeat(60) { PkApiCore.runFrame() }
        val before = assertNotNull(PkApiCore.readBytes(0xC000, 1))
        assertTrue(PkApiCore.saveState(state))
        assertEquals(1, PkApiCore.stateMatchesSave(state))
        repeat(7) { PkApiCore.runFrame() }
        assertTrue(PkApiCore.loadState(state))
        assertContentEquals(before, PkApiCore.readBytes(0xC000, 1))
        assertEquals(-1, PkApiCore.stateMatchesSave("$dir/missing-state"))
        kotlin.test.assertFalse(PkApiCore.loadState("$dir/missing-state"))
        unlink(state)
    }

    @Test
    fun rewindControlsCrossCinteropAndStateLoadsStartANewTimeline() {
        val state = "$dir/cinterop-rewind.ss"
        assertTrue(PkApiCore.start("$dir/diagnostic.gb", null))
        repeat(60) { PkApiCore.runFrame() }
        PkApiCore.setRewind(16)
        repeat(40) { PkApiCore.runFrame() }
        fun counter() = assertNotNull(PkApiCore.readBytes(0xC000, 1))[0].toInt() and 0xFF
        val before = counter()
        PkApiCore.setRewinding(true)
        repeat(4) { PkApiCore.runFrame() }
        assertTrue(counter() < before)
        PkApiCore.setRewinding(false)
        assertTrue(PkApiCore.saveState(state))
        val saved = counter()
        repeat(8) { PkApiCore.runFrame() }
        assertTrue(PkApiCore.loadState(state))
        PkApiCore.setRewinding(true); PkApiCore.runFrame()
        assertEquals(saved, counter()) // configured capacity retained, old history gone
        PkApiCore.setRewinding(false); PkApiCore.setRewind(0)
        PkApiCore.runFrame(); assertEquals((saved + 1) and 0xFF, counter())
        unlink(state)
    }

    @Test
    fun noGameReadsNothing() {
        PkApiCore.stop()
        assertNull(PkApiCore.readBytes(0x02000000, 4))
        assertNull(PkApiCore.romCode())
        assertEquals(0L, PkApiCore.romSize())
        assertNull(PkApiCore.video())
    }

    @Test
    fun cheatParserAndLiveReplacementCrossCinterop() {
        assertEquals("\n10", PkApiCore.checkCheat("32003000 005A\nnot-a-code", 0, ""))
        assertTrue(PkApiCore.start("$dir/diagnostic.gba", null))
        assertEquals(1, PkApiCore.applyCheats("!reset\n# diagnostic RAM\n32003000 005A\n"))
        repeat(4) { PkApiCore.runFrame() }
        assertEquals(0x5A, assertNotNull(PkApiCore.readBytes(0x02003000, 1))[0].toInt() and 0xFF)
        assertEquals(1, PkApiCore.applyCheats("!reset\n# replacement\n32003000 00A5\n"))
        PkApiCore.runFrame()
        assertEquals(0xA5, assertNotNull(PkApiCore.readBytes(0x02003000, 1))[0].toInt() and 0xFF)
        assertEquals(0, PkApiCore.applyCheats(""))
    }
    @Test
    fun fieldCallsUseTheSharedGameCallsInterface() {
        val calls: com.pokedaisy.app.companion.data.GameCalls = PkApiCore
        assertTrue(PkApiCore.start("$dir/diagnostic.gba", null))
        repeat(60) { PkApiCore.runFrame() }
        val sum = byteArrayOf(0x40, 0x18, 0x80.toByte(), 0x18, 0xC0.toByte(), 0x18, 0x70, 0x47)
        assertTrue(calls.write(0x03004000, sum))
        assertContentEquals(sum, calls.read(0x03004000, sum.size))
        assertTrue(PkApiCore.callSafe())
        assertEquals(10L, calls.call(0x03004001, 1, 2, 3, 4))
        assertTrue(calls.write(0x03004000, byteArrayOf(0, 0x20, 0xC0.toByte(), 0x43, 0x70, 0x47)))
        assertEquals(0xFFFFFFFFL, calls.call(0x03004001))
        kotlin.test.assertFalse(calls.write(0x03007FFF, byteArrayOf(1, 2)))
        kotlin.test.assertFalse(calls.write(0x100000000, byteArrayOf(1)))
        kotlin.test.assertFalse(calls.write(0x02000000, byteArrayOf()))
        kotlin.test.assertFalse(calls.gbCallAt(0x150, 0xC100, 1, 2, 3))
        PkApiCore.runFrame()
        assertTrue(PkApiCore.start("$dir/diagnostic.gb", null))
        repeat(60) { PkApiCore.runFrame() }
        kotlin.test.assertFalse(PkApiCore.callSafe())
        assertEquals(-1L, calls.call(0xC101))
        assertTrue(calls.write(0xC100, byteArrayOf(0x12, 0x34)))
        assertContentEquals(byteArrayOf(0x12, 0x34), calls.read(0xC100, 2))
        assertContentEquals("PD-TEST-GB".encodeToByteArray(), calls.rom(0x134, 10))
        // The diagnostic waits on LY in its main loop. Hook that actual CPU address, run a tiny RAM
        // routine, and return to the loop: the same GB call bridge the Gen 1 PC uses, without a retail ROM.
        val program = assertNotNull(calls.rom(0x150, 96))
        val wait = byteArrayOf(0xF0.toByte(), 0x44, 0xFE.toByte(), 0x90.toByte())
        val loop = (0..program.size - wait.size).first { at ->
            program.copyOfRange(at, at + wait.size).contentEquals(wait)
        } + 0x150
        val routine = byteArrayOf(0xEA.toByte(), 0x23, 0xC1.toByte(), // ld [c123],a
            0x78, 0xEA.toByte(), 0x24, 0xC1.toByte(), // ld a,b; ld [c124],a
            0x7C, 0xEA.toByte(), 0x25, 0xC1.toByte(), // ld a,h; ld [c125],a
            0x7D, 0xEA.toByte(), 0x26, 0xC1.toByte(), 0xC9.toByte()) // ld a,l; ld [c126],a; ret
        assertTrue(calls.write(0xC100, routine))
        assertTrue(calls.gbCallAt(loop, 0xC100, 0x5A, 0x6B, 0x1234))
        PkApiCore.runFrame()
        assertContentEquals(byteArrayOf(0x5A, 0x6B, 0x12, 0x34), calls.read(0xC123, 4))
        PkApiCore.stop()
        assertEquals(-1L, calls.call(0x03004001))
    }

    private fun writeBytes(path: String, bytes: ByteArray) {
        val f = assertNotNull(fopen(path, "wb"), "cannot create $path")
        try {
            if (bytes.isNotEmpty()) {
                bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), f) }
            }
        } finally {
            fclose(f)
        }
    }

    private fun readFileBytes(path: String, size: Int): ByteArray {
        val f = assertNotNull(fopen(path, "rb"), "cannot open $path")
        try {
            val out = ByteArray(size)
            val got = out.usePinned { fread(it.addressOf(0), 1u, size.toULong(), f) }
            assertEquals(size.toULong(), got)
            return out
        } finally {
            fclose(f)
        }
    }

    private fun putU32(dst: ByteArray, off: Int, v: Int) {
        dst[off] = (v and 0xFF).toByte()
        dst[off + 1] = ((v ushr 8) and 0xFF).toByte()
        dst[off + 2] = ((v ushr 16) and 0xFF).toByte()
        dst[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun getU32(src: ByteArray, off: Int): Int =
        (src[off].toInt() and 0xFF) or
            ((src[off + 1].toInt() and 0xFF) shl 8) or
            ((src[off + 2].toInt() and 0xFF) shl 16) or
            ((src[off + 3].toInt() and 0xFF) shl 24)

    /**
     * Logo-free synthetic retail NDS cart (non-power-of-two size, default 0x12080 -> logical 0x20000):
     * - Decrypted secure area marker at 0x4000 so SetCart triggers Key1 re-encryption (testing MAP_PRIVATE COW).
     * - ARM9 entry at 0x02000800 (ROM 0x4800) issues:
     *   1) Three 4-byte 0xB7 reads (in-bounds 0x11E00, logical padding 0x18000, mirrored 0x31E00) -> 0x02100100.
     *   2) A single 512-byte 0xB7 read at 0x12000 straddling physical EOF (0x12080) inside one 4 KB page -> 0x02100200.
     *   3) A single 512-byte 0xB7 transfer at 0x1FF00 wrapping across the logical ROM boundary (0x20000) -> 0x02100400.
     *   Then writes done sentinel 0x1337BEEF at 0x0210010C.
     */
    private fun retailCartProbeNds(size: Int = 0x12080): ByteArray {
        val rom = ByteArray(size)
        "PD DS TEST  ".encodeToByteArray().copyInto(rom, 0)
        "DSPT".encodeToByteArray().copyInto(rom, 0x0C)
        rom[0x1E] = 1 // ROMVersion
        putU32(rom, 0x20, 0x4000)      // ARM9 ROM offset (retail >= 0x4000)
        putU32(rom, 0x24, 0x02000800)  // ARM9 entry (right after 2 KB secure area)
        putU32(rom, 0x28, 0x02000000)  // ARM9 RAM address
        putU32(rom, 0x2C, 0xC00)       // ARM9 size (0x800 secure area + 0x400 code)
        putU32(rom, 0x30, 0x4C00)      // ARM7 ROM offset
        putU32(rom, 0x34, 0x03800000)  // ARM7 entry
        putU32(rom, 0x38, 0x03800000)  // ARM7 RAM address
        putU32(rom, 0x3C, 4)           // ARM7 size
        putU32(rom, 0x80, size)        // ROMSize
        putU32(rom, 0x84, 0x200)       // HeaderSize
        rom[0x15C] = 0x56.toByte()
        rom[0x15D] = 0xCF.toByte()

        // Decrypted secure area signature triggers SetCart in-memory Key1 re-encryption.
        putU32(rom, 0x4000, 0xE7FFDEFF.toInt())
        putU32(rom, 0x4010, 0x11223344)

        // Marker words for 0xB7 wrap (< 0x8000 redirects to 0x8000 + (addr & 0x1FF)), mirror, and EOF straddle.
        if (size >= 0x8100) {
            putU32(rom, 0x8000, 0xA1B2C3D4.toInt())
            putU32(rom, 0x80FC, 0xD4C3B2A1.toInt())
        }
        if (size >= 0x11E04) putU32(rom, 0x11E00, 0xCAFEBABE.toInt())
        if (size >= 0x12080) {
            putU32(rom, 0x12000, 0x11223344)
            putU32(rom, 0x1207C, 0x55667788)
        }

        // ARM9 machine code at ROM 0x4800 (loaded to 0x02000800).
        val words = mutableListOf<Int>()
        val literals = mutableListOf<Pair<Int, Int>>() // (word index, value)
        fun ldrLit(reg: Int, value: Int) {
            literals.add(words.size to value)
            words.add(0xE59F0000.toInt() or (reg shl 12))
        }
        fun cmdWord0(addr: Int): Int =
            0xB7 or (((addr ushr 24) and 0xFF) shl 8) or (((addr ushr 16) and 0xFF) shl 16) or (((addr ushr 8) and 0xFF) shl 24)
        fun cmdWord1(addr: Int): Int = addr and 0xFF

        ldrLit(4, 0x040001A0)          // r4 = REG_AUXSPICNT (ROMCTRL=+4, ROMCMD=+8/+12)
        ldrLit(5, 0x04100010)          // r5 = REG_ROMDATA
        ldrLit(6, 0x02100100)          // r6 = 4-byte probe result buffer
        ldrLit(7, 0xA7000000.toInt())  // r7 = ROMCTRL: start 4-byte transfer
        ldrLit(3, 0xA1000000.toInt())  // r3 = ROMCTRL: start 512-byte (0x200) transfer
        ldrLit(0, 0x00008000)          // enable slot 1 in ROM mode
        words.add(0xE1C400B0.toInt())  // strh r0, [r4]
        // Pre-fill padding result slots with 0xDEADBEEF to prove zero-fill actually overwrites them.
        ldrLit(0, 0xDEADBEEF.toInt())
        words.add(0xE5860004.toInt())  // str r0, [r6, #4]
        ldrLit(8, 0x02100200)
        words.add(0xE5880080.toInt())  // str r0, [r8, #0x80]
        words.add(0xE58801FC.toInt())  // str r0, [r8, #0x1FC]
        ldrLit(8, 0x02100400)
        words.add(0xE5880000.toInt())  // str r0, [r8, #0x00]
        words.add(0xE58800FC.toInt())  // str r0, [r8, #0xFC]

        val probes = listOf(0x00011E00 to 0, 0x00018000 to 4, 0x00031E00 to 8)
        for ((addr, outOff) in probes) {
            ldrLit(0, cmdWord0(addr))
            ldrLit(1, cmdWord1(addr))
            words.add(0xE5840008.toInt()) // str r0, [r4, #8]
            words.add(0xE584100C.toInt()) // str r1, [r4, #12]
            words.add(0xE5847004.toInt()) // str r7, [r4, #4]
            // waitData: ldr r2, [r4, #4]; tst r2, #0x00800000; beq waitData
            words.add(0xE5942004.toInt())
            words.add(0xE3120502.toInt()) // tst r2, #(2 << 22) == 0x00800000
            words.add(0x0AFFFFFC.toInt()) // beq waitData
            words.add(0xE5950000.toInt()) // ldr r0, [r5]
            words.add(0xE5860000.toInt() or outOff) // str r0, [r6, #outOff]
            // waitDone: ldr r2, [r4, #4]; tst r2, #0x80000000; bne waitDone
            words.add(0xE5942004.toInt())
            words.add(0xE3120102.toInt()) // tst r2, #(2 << 30) == 0x80000000
            words.add(0x1AFFFFFC.toInt()) // bne waitDone
        }

        // Two 512-byte (128-word) 0xB7 transfers: EOF straddle (0x12000) and logical-boundary wrap (0x1FF00).
        val blockProbes = listOf(0x00012000 to 0x02100200, 0x0001FF00 to 0x02100400)
        for ((addr, dstAddr) in blockProbes) {
            ldrLit(0, cmdWord0(addr))
            ldrLit(1, cmdWord1(addr))
            ldrLit(8, dstAddr)
            ldrLit(9, 128)                // 512 bytes / 4 = 128 words
            words.add(0xE5840008.toInt()) // str r0, [r4, #8]
            words.add(0xE584100C.toInt()) // str r1, [r4, #12]
            words.add(0xE5843004.toInt()) // str r3, [r4, #4] (0xA1000000)
            // wordLoop: waitData; ldr r0, [r5]; str r0, [r8], #4; subs r9, r9, #1; bne wordLoop
            words.add(0xE5942004.toInt()) // ldr r2, [r4, #4]
            words.add(0xE3120502.toInt()) // tst r2, #0x00800000
            words.add(0x0AFFFFFC.toInt()) // beq waitData
            words.add(0xE5950000.toInt()) // ldr r0, [r5]
            words.add(0xE4880004.toInt()) // str r0, [r8], #4
            words.add(0xE2599001.toInt()) // subs r9, r9, #1
            words.add(0x1AFFFFF8.toInt()) // bne wordLoop
            // waitDone
            words.add(0xE5942004.toInt())
            words.add(0xE3120102.toInt())
            words.add(0x1AFFFFFC.toInt())
        }

        ldrLit(0, 0x1337BEEF)
        words.add(0xE586000C.toInt()) // str r0, [r6, #12] (done sentinel)
        words.add(0xEAFFFFFE.toInt()) // b .

        for ((idx, value) in literals) {
            val delta = (words.size - idx) * 4 - 8
            words[idx] = words[idx] or delta
            words.add(value)
        }
        for (i in words.indices) putU32(rom, 0x4800 + i * 4, words[i])
        putU32(rom, 0x4C00, 0xEAFFFFFE.toInt()) // ARM7 b .
        return rom
    }

    @Test
    fun ndsRomDetectionAndInactiveDefaults() {
        assertEquals(2, PK_API_PLATFORM_NDS)
        assertEquals(EmulatorCore.PLATFORM_NDS, PK_API_PLATFORM_NDS)
        assertFalse(PkApiCore.ndsIsRom("$dir/does-not-exist.nds"))
        assertFalse(PkApiCore.ndsIsRom("$dir/diagnostic.gba"))
        assertFalse(PkApiCore.ndsIsRom("$dir/diagnostic.gb"))

        val shortFile = "$dir/short.nds"
        val badCrcFile = "$dir/badcrc.nds"
        val goodFile = "$dir/good.nds"
        try {
            writeBytes(shortFile, ByteArray(0x100))
            assertFalse(PkApiCore.ndsIsRom(shortFile))

            writeBytes(badCrcFile, ByteArray(0x200))
            assertFalse(PkApiCore.ndsIsRom(badCrcFile))

            val header = ByteArray(0x200)
            header[0x15C] = 0x56.toByte()
            header[0x15D] = 0xCF.toByte()
            writeBytes(goodFile, header)
            assertTrue(PkApiCore.ndsIsRom(goodFile))
        } finally {
            unlink(shortFile)
            unlink(badCrcFile)
            unlink(goodFile)
        }

        PkApiCore.stop()
        assertFalse(PkApiCore.ndsActive)
        assertFalse(PkApiCore.ndsRomIsMmap)
        assertEquals(-1, PkApiCore.ndsCore)
        assertNull(PkApiCore.ndsBottom())
        assertEquals(1, PkApiCore.ndsScale)
        assertTrue(PkApiCore.ndsGpuSupported in -1..1)
        assertFalse(PkApiCore.ndsPresented)
        assertNull(PkApiCore.ndsIosurfaceAcquire())
        assertFalse(PkApiCore.ndsFrameDrawn)
        assertEquals(0, PkApiCore.ndsFade)
        assertEquals(0, PkApiCore.ndsFieldBits)
        assertEquals(-1, PkApiCore.ndsRomRevision)
        assertEquals(-1, PkApiCore.ndsCheats(intArrayOf(), intArrayOf()))
        assertEquals(0, PkApiCore.ndsAction(1))
        assertEquals(-1, PkApiCore.ndsActionStatus(1))
        assertNull(PkApiCore.ndsActionResults(1))
        assertFalse(PkApiCore.ndsCodeWrite(0x02000000, byteArrayOf(1)))
    }

    private fun verifyRetailCartProbe(expectMmap: Boolean) {
        val romPath = "$dir/diagnostic-ios.nds"
        val romBytes = retailCartProbeNds(size = 0x12080)
        writeBytes(romPath, romBytes)
        try {
            assertTrue(PkApiCore.ndsIsRom(romPath))
            assertTrue(PkApiCore.start(romPath, null))
            assertSame(PkApiCore, EmulatorCore.current)
            assertEquals(PK_API_PLATFORM_NDS, PkApiCore.platform())
            assertEquals(EmulatorCore.PLATFORM_NDS, PkApiCore.platform())
            assertTrue(PkApiCore.ndsActive)
            assertEquals(
                expectMmap,
                PkApiCore.ndsRomIsMmap,
                if (expectMmap) "regular DS ROM file must use MAP_PRIVATE mmap backing"
                else "PK_NDS_DISABLE_MMAP=1 must force exact-sized heap ROM backing",
            )
            assertEquals(0, PkApiCore.ndsCore)
            assertEquals(PkApiCore.NDS_WIDTH, PkApiCore.videoWidth)
            assertEquals(PkApiCore.NDS_HEIGHT, PkApiCore.videoHeight)
            assertNotNull(PkApiCore.video())
            assertNotNull(PkApiCore.ndsBottom())
            assertEquals("DSPT", PkApiCore.romCode())
            assertEquals(1, PkApiCore.ndsRomRevision)
            assertEquals(0x12080L, PkApiCore.romSize())

            // Verify SetCart re-encrypted the secure area in memory (COW on mmap / private copy on heap) without touching disk.
            val memSecure = assertNotNull(PkApiCore.readBytes(0x08004000, 8))
            assertNotEquals(0xE7FFDEFF.toInt(), getU32(memSecure, 0))
            assertContentEquals(romBytes.copyOfRange(0x4000, 0x4800), readFileBytes(romPath, romBytes.size).copyOfRange(0x4000, 0x4800))

            // ANGLE Metal GPU path: -1 (not tried yet), 1 (Metal available), or 0 (headless simulator without Metal).
            assertTrue(PkApiCore.ndsGpuSupported in -1..1)
            PkApiCore.ndsSetScale(1)
            PkApiCore.ndsSetDraw(draw = true, drawNext = true)
            PkApiCore.ndsTouch(true, 128, 96)
            PkApiCore.setKeys(PkApiCore.KEY_X or PkApiCore.KEY_Y)
            PkApiCore.ndsCpuBoost(true)
            PkApiCore.ndsKeepStartMenu(true)
            PkApiCore.ndsSetWildOff(true)
            PkApiCore.ndsExpShare(1, 0x3F)
            assertEquals(0, PkApiCore.ndsCheats(intArrayOf(), intArrayOf()))

            // Enable EXPAND first so valid dimensions succeed before testing Kotlin overflow/viewport/capacity guards.
            PkApiCore.ndsWideEnable(true)
            PkApiCore.ndsWideWindow(0, 0, 256, 192)
            assertTrue(PkApiCore.ndsWideDraw(IntArray(4 * 4), 0, 0, 4, 4), "valid EXPAND viewport must pass guard")
            assertTrue(PkApiCore.ndsWideDraw(IntArray(256 * 192), 0, 0, 256, 192), "full EXPAND viewport must pass guard")
            assertFalse(PkApiCore.ndsWideDraw(IntArray(16), 0, 0, 65536, 65536))
            assertFalse(PkApiCore.ndsWideDraw(IntArray(801), 0, 0, 801, 1))
            assertFalse(PkApiCore.ndsWideDraw(IntArray(15), 0, 0, 4, 4))
            PkApiCore.ndsWideEnable(false)

            repeat(4) { PkApiCore.runFrame() }
            assertEquals(1, PkApiCore.ndsScale)
            assertTrue(PkApiCore.ndsFrameDrawn)
            assertEquals(0, PkApiCore.ndsFieldBits)

            // Verify ARM9 completed the 4-byte 0xB7 reads (in-bounds, logical zero-fill, power-of-2 mirror).
            val cartResults = assertNotNull(PkApiCore.readBytes(0x02100100, 16))
            assertEquals(0x1337BEEF, getU32(cartResults, 12), "ARM9 cart probe did not finish")
            assertEquals(0xCAFEBABE.toInt(), getU32(cartResults, 0), "in-bounds 0xB7 read mismatch")
            assertEquals(0x00000000, getU32(cartResults, 4), "logical padding 0xB7 read must zero-fill")
            assertEquals(0xCAFEBABE.toInt(), getU32(cartResults, 8), "mirrored 0xB7 read past pow2 boundary mismatch")

            // Verify single 512-byte 0xB7 read at 0x12000 straddling physical EOF (0x12080) inside one 4 KB page.
            val eofStraddle = assertNotNull(PkApiCore.readBytes(0x02100200, 0x200))
            assertEquals(0x11223344, getU32(eofStraddle, 0x00), "EOF-straddle start word mismatch")
            assertEquals(0x55667788, getU32(eofStraddle, 0x7C), "EOF-straddle last physical word mismatch")
            assertEquals(0x00000000, getU32(eofStraddle, 0x80), "EOF-straddle first padding word must zero-fill")
            assertEquals(0x00000000, getU32(eofStraddle, 0x1FC), "EOF-straddle tail padding word must zero-fill")

            // Verify ANGLE Metal GPU 3D at 2x, 3-slot IOSurface refcount + release, skipped-frame preservation,
            // MTLTexture wrap, and clean fallback to 1x software.
            val renderer = com.pokedaisy.app.game.GameRenderer.create()
            PkApiCore.ndsSetScale(2)
            repeat(2) { PkApiCore.runFrame() }
            if (renderer != null) {
                assertEquals(1, PkApiCore.ndsGpuSupported, "ANGLE Metal EGL init should succeed when Metal is available")
                assertEquals(2, PkApiCore.ndsScale)
                assertTrue(PkApiCore.ndsPresented, "GPU path should present into IOSurface")
                val info = IntArray(6)
                val held1 = assertNotNull(PkApiCore.ndsIosurfaceAcquire(info), "IOSurface must be available after GPU frame")
                assertEquals(256, info[2])
                assertEquals(192, info[3])
                assertEquals(512, info[4])
                assertEquals(384, info[5])
                // Hold slot 1 and render next frame: producer must pick a different free slot.
                PkApiCore.runFrame()
                val held2 = assertNotNull(PkApiCore.ndsIosurfaceAcquire(info))
                assertNotEquals(held1.token, held2.token, "Producer must not overwrite a held IOSurface slot")
                // When ANGLE exposes EGL_ANGLE_metal_shared_event_sync, consecutive frames share one MTLSharedEvent
                // with strictly increasing signal values (otherwise both are null / 0 via glFinish fallback).
                if (held1.sharedEvent != null) {
                    assertTrue(held1.signalValue > 0uL, "Shared event sync must carry a non-zero signal value")
                    assertNotNull(held2.sharedEvent, "Consecutive GPU frames must keep using shared event sync")
                    assertEquals(held1.sharedEvent, held2.sharedEvent, "Consecutive GPU frames must reuse one MTLSharedEvent")
                    assertEquals(
                        held1.signalValue + 1uL,
                        held2.signalValue,
                        "Shared event signal value must increment monotonically (${held1.signalValue} -> ${held2.signalValue})",
                    )
                } else {
                    assertEquals(0uL, held1.signalValue)
                    assertEquals(0uL, held2.signalValue)
                }
                // Hold slot 3 as well: all 3 slots busy -> full-ring backpressure drops GPU frame without disabling GPU.
                PkApiCore.runFrame()
                val held3 = assertNotNull(PkApiCore.ndsIosurfaceAcquire(info))
                PkApiCore.runFrame()
                assertFalse(PkApiCore.ndsPresented, "Full 3-slot ring must skip GPU presentation")
                assertEquals(2, PkApiCore.ndsScale, "Full-ring backpressure must keep GPU mode enabled")
                PkApiCore.ndsIosurfaceRelease(held3.token)
                // Releasing slot 3 allows the next frame to present again.
                PkApiCore.runFrame()
                assertTrue(PkApiCore.ndsPresented)
                // Trailing skipped frame must preserve the last drawn hi-res IOSurface.
                PkApiCore.ndsSetDraw(draw = false, drawNext = false)
                PkApiCore.runFrame()
                assertTrue(PkApiCore.ndsPresented, "Skipped frame must preserve last drawn GPU IOSurface")
                PkApiCore.ndsSetDraw(draw = true, drawNext = true)

                val desc = platform.Metal.MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(
                    platform.Metal.MTLPixelFormatBGRA8Unorm, info[4].toULong(), info[5].toULong(), false,
                )
                desc.usage = platform.Metal.MTLTextureUsageShaderRead
                val tex = assertNotNull(renderer.device.newTextureWithDescriptor(desc, held2.surface.reinterpret(), 0u))
                var released = false
                assertTrue(
                    renderer.setExternalTexture(
                        tex, logicalW = info[2], logicalH = info[3], texelW = info[4], texelH = info[5],
                        waitEvent = held2.sharedEvent, waitValue = held2.signalValue,
                    ) {
                        PkApiCore.ndsIosurfaceRelease(held2.token)
                        released = true
                    },
                )
                val drawToken = assertNotNull(renderer.retainExternalForDraw())
                assertEquals(held2.signalValue, renderer.externalSyncValue)
                if (held2.sharedEvent != null) {
                    // Verify Metal can wait on ANGLE's signaled shared event and complete cleanly without hanging.
                    val queue = assertNotNull(renderer.device.newCommandQueue())
                    val cmd = assertNotNull(queue.commandBuffer())
                    assertTrue(renderer.encodeExternalWait(cmd))
                    cmd.commit()
                    cmd.waitUntilCompleted()
                    assertEquals(platform.Metal.MTLCommandBufferStatusCompleted, cmd.status)
                }
                assertTrue(renderer.isHiRes)
                assertEquals(256, renderer.logicalWidth)
                assertEquals(192, renderer.logicalHeight)
                assertEquals(512, renderer.texelWidth)
                assertEquals(384, renderer.texelHeight)
                renderer.clearFrame()
                assertFalse(released, "Slot must remain retained until Metal command buffer completion")
                drawToken()
                assertTrue(released, "Slot must release once both renderer and command buffer finish")
                val staleToken = held1.token
                val savedEventAcrossStop = held1.sharedEvent
                val savedSignalAcrossStop = held1.signalValue
                PkApiCore.ndsIosurfaceRelease(held1.token)
                // Persistent disable latch must block re-enabling GPU until next game.
                PkApiCore.ndsGpuDisable()
                assertEquals(0, PkApiCore.ndsGpuSupported)
                assertEquals(1, PkApiCore.ndsScale)
                PkApiCore.ndsSetScale(2)
                PkApiCore.runFrame()
                assertEquals(1, PkApiCore.ndsScale, "ndsGpuDisable latch must block subsequent scale=2")
                assertEquals(0, PkApiCore.ndsGpuSupported)
                // Close and reopen: releasing a stale previous-session token must be a safe no-op, and any
                // Kotlin-retained MTLSharedEvent from before pk_nds_gl_end must remain valid (no use-after-free).
                PkApiCore.stop()
                if (savedEventAcrossStop != null) {
                    assertTrue(
                        savedEventAcrossStop.signaledValue >= savedSignalAcrossStop,
                        "Retained MTLSharedEvent must stay valid and signaled after pk_nds_gl_end",
                    )
                }
                assertTrue(PkApiCore.start(romPath, null))
                PkApiCore.ndsSetScale(2)
                PkApiCore.runFrame()
                val newHeld = assertNotNull(PkApiCore.ndsIosurfaceAcquire(info))
                assertNotEquals(staleToken ushr 4, newHeld.token ushr 4, "New session must bump IOSurface generation")
                PkApiCore.ndsIosurfaceRelease(staleToken)
                PkApiCore.ndsIosurfaceRelease(newHeld.token)
            } else {
                // Headless simulator without Metal: must fall back cleanly to 1x software 3D.
                assertEquals(0, PkApiCore.ndsGpuSupported)
                assertEquals(1, PkApiCore.ndsScale)
                assertFalse(PkApiCore.ndsPresented)
                assertNull(PkApiCore.ndsIosurfaceAcquire())
                PkApiCore.ndsGpuDisable()
                PkApiCore.ndsSetScale(2)
                PkApiCore.runFrame()
                assertEquals(1, PkApiCore.ndsScale)
                assertEquals(0, PkApiCore.ndsGpuSupported)
            }
            // Fallback to 1x software 3D.
            PkApiCore.ndsSetScale(1)
            PkApiCore.runFrame()
            assertEquals(1, PkApiCore.ndsScale)
            assertFalse(PkApiCore.ndsPresented)
            assertNull(PkApiCore.ndsIosurfaceAcquire())

            // Verify 512-byte 0xB7 transfer at 0x1FF00 wrapping across logical ROM boundary (0x20000 -> 0x00000 -> 0x8000).
            val logicalWrap = assertNotNull(PkApiCore.readBytes(0x02100400, 0x200))
            assertEquals(0x00000000, getU32(logicalWrap, 0x00), "logical-wrap padding head must zero-fill")
            assertEquals(0x00000000, getU32(logicalWrap, 0xFC), "logical-wrap padding end before 0x20000 must zero-fill")
            assertEquals(0xA1B2C3D4.toInt(), getU32(logicalWrap, 0x100), "logical-wrap post-0x20000 word 0 mismatch")
            assertEquals(0xD4C3B2A1.toInt(), getU32(logicalWrap, 0x1FC), "logical-wrap post-0x20000 word 63 mismatch")

            // Main RAM write/code-write/read + RetroAchievements NDS address space (Main RAM + DSi zero gap + DTCM).
            val probe = byteArrayOf(0x5A, 0xA5.toByte(), 0x33, 0xCC.toByte())
            assertTrue(PkApiCore.write(0x02100000, probe))
            assertContentEquals(probe, PkApiCore.readBytes(0x02100000, probe.size))
            val codePatch = byteArrayOf(0x00, 0x00, 0xA0.toByte(), 0xE1.toByte())
            assertTrue(PkApiCore.ndsCodeWrite(0x02100600, codePatch))
            assertContentEquals(codePatch, PkApiCore.readBytes(0x02100600, codePatch.size))

            val raRam = ByteArray(4)
            val raRamRead = raRam.usePinned {
                pk_api_ra_read_memory(0x100000u, it.addressOf(0).reinterpret(), 4u)
            }
            assertEquals(4u, raRamRead)
            assertContentEquals(probe, raRam)

            val raGap = ByteArray(4) { 0x77 }
            val raGapRead = raGap.usePinned {
                pk_api_ra_read_memory(0x400000u, it.addressOf(0).reinterpret(), 4u)
            }
            assertEquals(4u, raGapRead)
            assertContentEquals(ByteArray(4), raGap)

            val raDtcm = ByteArray(16)
            val raDtcmRead = raDtcm.usePinned {
                pk_api_ra_read_memory(0x1000000u, it.addressOf(0).reinterpret(), 16u)
            }
            assertEquals(16u, raDtcmRead)

            val raOobRead = raRam.usePinned {
                pk_api_ra_read_memory(0x1004000u, it.addressOf(0).reinterpret(), 4u)
            }
            assertEquals(0u, raOobRead)

            // Teardown cleanly releases the ROM buffer and leaves the file on disk untouched.
            PkApiCore.stop()
            assertFalse(PkApiCore.ndsActive)
            assertFalse(PkApiCore.ndsRomIsMmap)
            assertEquals(-1, PkApiCore.platform())
            assertNull(PkApiCore.ndsBottom())
            assertNull(PkApiCore.readBytes(0x02100000, 4))
            assertContentEquals(romBytes, readFileBytes(romPath, romBytes.size))
        } finally {
            PkApiCore.stop()
            unlink(romPath)
        }
    }

    @Test
    fun ndsCoreBootsMmapRomAndVerifiesCowMirroringZeroFillAndSoftwareSeam() {
        unsetenv("PK_NDS_DISABLE_MMAP")
        verifyRetailCartProbe(expectMmap = true)
    }

    @Test
    fun ndsCoreHeapFallbackVerifiesCowMirroringZeroFillAndBoundaries() {
        setenv("PK_NDS_DISABLE_MMAP", "1", 1)
        try {
            verifyRetailCartProbe(expectMmap = false)
        } finally {
            unsetenv("PK_NDS_DISABLE_MMAP")
        }
    }

    @Test
    fun ndsCoreRejectsTruncatedAndOverflowingHeaderSpans() {
        val badPath = "$dir/bad-bounds.nds"
        fun assertRejected(label: String, rom: ByteArray) {
            writeBytes(badPath, rom)
            assertTrue(PkApiCore.ndsIsRom(badPath), "$label should look like an NDS header")
            assertFalse(PkApiCore.start(badPath, null), "$label must be rejected by ParseROM")
            assertFalse(PkApiCore.ndsActive, "$label must leave NDS inactive")
        }
        try {
            // 1. ARM9 span extends past ROMLength.
            val arm9Oob = retailCartProbeNds(0x6000)
            putU32(arm9Oob, 0x20, 0x5800)
            putU32(arm9Oob, 0x2C, 0x1000)
            assertRejected("ARM9 out of bounds", arm9Oob)

            // 2. ARM9 offset + size overflows uint32.
            val arm9Overflow = retailCartProbeNds(0x6000)
            putU32(arm9Overflow, 0x20, 0xFFFFFF00.toInt())
            putU32(arm9Overflow, 0x2C, 0x00000200)
            assertRejected("ARM9 u32 overflow", arm9Overflow)

            // 3. ARM7 span extends past ROMLength.
            val arm7Oob = retailCartProbeNds(0x6000)
            putU32(arm7Oob, 0x30, 0x5F00)
            putU32(arm7Oob, 0x3C, 0x400)
            assertRejected("ARM7 out of bounds", arm7Oob)

            // 4. Secure area (0x4000..0x4800) truncated before 0x4800.
            val secTrunc = ByteArray(0x4400)
            "DSPT".encodeToByteArray().copyInto(secTrunc, 0x0C)
            putU32(secTrunc, 0x20, 0x4000)
            putU32(secTrunc, 0x2C, 0x100)
            putU32(secTrunc, 0x30, 0x4200)
            putU32(secTrunc, 0x3C, 4)
            secTrunc[0x15C] = 0x56.toByte()
            secTrunc[0x15D] = 0xCF.toByte()
            assertRejected("truncated secure area", secTrunc)

            // No DSi ARM9i / ARM7i span cases: melonDS runs in DS mode here, which never reads those binaries, and a trimmed
            // dump of a DSi-enhanced cart (Black 2 / White 2) names them past its end yet plays (Checksum() clamps them).

            // 5. Short DSi-flagged ROM (< 0x1000) with zero region mask must not bypass full DSi header bounds.
            val shortDsiZeroRegion = ByteArray(0x800)
            "DSPT".encodeToByteArray().copyInto(shortDsiZeroRegion, 0x0C)
            shortDsiZeroRegion[0x12] = 0x02 // UnitCode = DSi
            putU32(shortDsiZeroRegion, 0x20, 0x400)
            putU32(shortDsiZeroRegion, 0x2C, 0x100)
            putU32(shortDsiZeroRegion, 0x30, 0x500)
            putU32(shortDsiZeroRegion, 0x3C, 4)
            shortDsiZeroRegion[0x15C] = 0x56.toByte()
            shortDsiZeroRegion[0x15D] = 0xCF.toByte()
            assertRejected("short DSi region-zero header", shortDsiZeroRegion)
        } finally {
            PkApiCore.stop()
            unlink(badPath)
        }
    }

    @Test
    fun ndsActionReplayCheatsWriteMainRamAndClearCleanly() {
        assertEquals(1, PkApiCore.NDS_ACTION_PC)
        assertEquals(2, PkApiCore.NDS_ACTION_FLY_CHECK)
        assertEquals(3, PkApiCore.NDS_ACTION_FLY)

        val romPath = "$dir/diagnostic-ar.nds"
        val rom = retailCartProbeNds(size = 0x12080)
        // Enable ARM7 VBlank IRQ so melonDS's AREngine::RunCheats() executes on VBlank (just like retail DS games).
        // ARM7 code loaded to 0x03800000 (from ROM 0x4C00): install handler at [0x0380FFFC], enable DISPSTAT/IE/IME + CPSR IRQ.
        val arm7 = intArrayOf(
            0xE3A00301.toInt(), // 0x00: mov r0, #0x04000000
            0xE59F1034.toInt(), // 0x04: ldr r1, [pc, #0x34] -> 0x03800030 (handler)
            0xE59F2034.toInt(), // 0x08: ldr r2, [pc, #0x34] -> 0x0380FFFC (BIOS IRQ vector)
            0xE5821000.toInt(), // 0x0C: str r1, [r2]
            0xE3A01008.toInt(), // 0x10: mov r1, #8 (DISPSTAT VBlank IRQ enable)
            0xE1C010B4.toInt(), // 0x14: strh r1, [r0, #4]
            0xE3A01001.toInt(), // 0x18: mov r1, #1 (VBlank IE & IME)
            0xE5801210.toInt(), // 0x1C: str r1, [r0, #0x210] (IE)
            0xE5801208.toInt(), // 0x20: str r1, [r0, #0x208] (IME)
            0xE10F1000.toInt(), // 0x24: mrs r1, cpsr
            0xE3C11080.toInt(), // 0x28: bic r1, r1, #0x80 (clear I bit)
            0xE121F001.toInt(), // 0x2C: msr cpsr_c, r1 -> fallthrough? branch below!
            0xEAFFFFFE.toInt(), // 0x30: b .
            // IRQ handler at 0x03800034: ack IF at 0x04000214 and return to BIOS via bx lr.
            0xE3A00301.toInt(), // 0x34: mov r0, #0x04000000
            0xE5901214.toInt(), // 0x38: ldr r1, [r0, #0x214]
            0xE5801214.toInt(), // 0x3C: str r1, [r0, #0x214]
            0xE12FFF1E.toInt(), // 0x40: bx lr
            0x03800034.toInt(), // 0x44: literal handler addr (PC at 0x04 is 0x0C, 0x0C + 0x38 = 0x44)
            0x0380FFFC.toInt(), // 0x48: literal vector addr  (PC at 0x08 is 0x10, 0x10 + 0x38 = 0x48)
        )
        // Fix PC-relative offsets: at 0x04, PC=0x0C -> 0x44 - 0x0C = 0x38; at 0x08, PC=0x10 -> 0x48 - 0x10 = 0x38.
        arm7[1] = 0xE59F1038.toInt()
        arm7[2] = 0xE59F2038.toInt()
        putU32(rom, 0x3C, arm7.size * 4) // ARM7 size
        for (i in arm7.indices) putU32(rom, 0x4C00 + i * 4, arm7[i])

        writeBytes(romPath, rom)
        try {
            assertTrue(PkApiCore.start(romPath, null))
            repeat(2) { PkApiCore.runFrame() }

            // 32-bit Action Replay DS write: 02100800 12345678 -> writes 0x12345678 to Main RAM 0x02100800.
            assertEquals(1, PkApiCore.ndsCheats(intArrayOf(0x02100800, 0x12345678), intArrayOf(2)))
            repeat(3) { PkApiCore.runFrame() }
            val written = assertNotNull(PkApiCore.readBytes(0x02100800, 4))
            assertEquals(0x12345678, getU32(written, 0))

            // Clearing cheats stops further writes to Main RAM.
            assertEquals(0, PkApiCore.ndsCheats(intArrayOf(), intArrayOf()))
            assertTrue(PkApiCore.write(0x02100800, ByteArray(4)))
            repeat(3) { PkApiCore.runFrame() }
            val cleared = assertNotNull(PkApiCore.readBytes(0x02100800, 4))
            assertEquals(0, getU32(cleared, 0))
        } finally {
            PkApiCore.stop()
            unlink(romPath)
        }
    }

    @Test
    fun ndsItcmCodeWriteReadsBackThroughCoreAndRecoversPatchedInstantText() {
        val romPath = "$dir/diagnostic-itcm.nds"
        writeBytes(romPath, retailCartProbeNds(size = 0x12080))
        try {
            assertTrue(PkApiCore.start(romPath, null))
            repeat(2) { PkApiCore.runFrame() }

            // Plant a unique DsInstantText printer signature in real NDS Main RAM at 0x02020000.
            val siteBase = 0x02020000L
            val callSite = siteBase + 2
            val renderTarget = 0x02021000L
            val copyTarget = 0x02021400L
            val sig = byteArrayOf(
                0x20, 0x1C, 0, 0, 0, 0,
                0x00, 0x28, 0x04, 0xD0.toByte(),
                0x01, 0x28, 0x0E, 0xD0.toByte(),
                0x03, 0x28, 0x03, 0xD0.toByte(),
                0x10, 0xBD.toByte(), 0x60, 0x68,
            )
            val block = ByteArray(sig.size + 4)
            sig.copyInto(block, 0)
            com.pokedaisy.app.companion.data.DsInstantText.bl(callSite, renderTarget).copyInto(block, 2)
            com.pokedaisy.app.companion.data.DsInstantText.bl(siteBase + sig.size, copyTarget).copyInto(block, sig.size)
            val originalCall = block.copyOfRange(2, 6)
            assertTrue(PkApiCore.write(siteBase, block))

            // 1) Patch through the real core: writes ITCM routine at 0x01FFF000 and redirects callSite -> ROUTINE.
            val initial = assertNotNull(
                com.pokedaisy.app.companion.data.DsInstantText.find(InProcessReader::readCoreMemory),
                "DsInstantText.find must locate unpatched site in real NDS Main RAM",
            )
            assertEquals(callSite, initial.site)
            assertContentEquals(originalCall, initial.original)
            com.pokedaisy.app.companion.data.DsInstantText.sync(
                initial, on = true, InProcessReader::readCoreMemory, PkApiCore::ndsCodeWrite,
            )

            // 2) Verify PkApiCore.readBytes reads back the exact ITCM routine written via ndsCodeWrite.
            val itcmReadBack = assertNotNull(
                PkApiCore.readBytes(com.pokedaisy.app.companion.data.DsInstantText.ROUTINE, initial.routine.size),
            )
            assertContentEquals(initial.routine, itcmReadBack)
            assertContentEquals(initial.patched, assertNotNull(PkApiCore.readBytes(callSite, 4)))

            // 3) Fresh DsInstantText.find on the ALREADY-PATCHED core recovers the verified original bl RenderFont from ITCM.
            val recovered = assertNotNull(
                com.pokedaisy.app.companion.data.DsInstantText.find(InProcessReader::readCoreMemory),
                "DsInstantText.find must recover original RenderFont call from ARM9 ITCM via real core reader",
            )
            assertEquals(callSite, recovered.site)
            assertContentEquals(originalCall, recovered.original)

            // 4) Syncing OFF restores the original bl RenderFont in Main RAM.
            com.pokedaisy.app.companion.data.DsInstantText.sync(
                recovered, on = false, InProcessReader::readCoreMemory, PkApiCore::ndsCodeWrite,
            )
            assertContentEquals(originalCall, assertNotNull(PkApiCore.readBytes(callSite, 4)))

            // Safe to call ndsActionCancel on an active core and after stop.
            PkApiCore.ndsActionCancel()
        } finally {
            PkApiCore.stop()
            PkApiCore.ndsActionCancel()
            unlink(romPath)
        }
    }

    @Test
    fun ndsMusicBindingsAreSafeIdleAndRunSecondaryAudioInstance() {
        // Safe no-ops when no DS game is active.
        assertEquals(-1, PkApiCore.ndsBgm)
        assertEquals(-1, PkApiCore.ndsBgmState)
        assertFalse(PkApiCore.ndsMusicStart())
        val pcm = ShortArray(4096)
        assertEquals(0, PkApiCore.ndsMusicRead(pcm))
        PkApiCore.ndsMusicFadeOut(30)
        PkApiCore.ndsMusicStop()

        // Boot a minimal synthetic NDS ROM and verify the secondary ARM7-only music instance starts, produces
        // stereo frames, fades, stops, and tears down cleanly.
        val romPath = "$dir/test-nds-music.nds"
        val rom = ByteArray(0x4000)
        "POKEMON PL".encodeToByteArray().copyInto(rom, 0x00)
        "CPUE".encodeToByteArray().copyInto(rom, 0x0C)
        rom[0x15C] = 0x56.toByte()
        rom[0x15D] = 0xCF.toByte()
        val f = assertNotNull(fopen(romPath, "wb"))
        try {
            rom.usePinned { fwrite(it.addressOf(0), 1u, rom.size.toULong(), f) }
        } finally {
            fclose(f)
        }
        try {
            assertTrue(PkApiCore.start(romPath, null))
            assertTrue(PkApiCore.ndsActive)
            PkApiCore.runFrame()
            assertTrue(PkApiCore.ndsMusicStart(), "pk_nds_music_start should succeed on active NDS core")
            val samples = PkApiCore.ndsMusicRead(pcm)
            assertTrue(samples > 0 && samples % 2 == 0, "Expected interleaved stereo samples, got $samples")
            PkApiCore.ndsMusicFadeOut(30)
            assertTrue(PkApiCore.ndsMusicRead(pcm) >= 0)
            PkApiCore.ndsMusicStop()
            assertEquals(0, PkApiCore.ndsMusicRead(pcm))
        } finally {
            PkApiCore.stop()
            unlink(romPath)
        }
        assertEquals(-1, PkApiCore.ndsBgm)
        assertEquals(0, PkApiCore.ndsMusicRead(pcm))
    }
}
