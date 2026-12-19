package com.pokedaisy.app.game

import com.pokedaisy.app.WideCamera
import com.pokedaisy.app.companion.data.DsInstantText
import com.pokedaisy.app.companion.data.DsReusableTms
import com.pokedaisy.app.core.PkApiCore
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * PR 5 iOS core-layer gameplay tests:
 * - DS 3D EXPAND wiring (`camera.ndsMode`, `ndsWideEnable`, `ndsWideWindow`, `ndsWideDraw`, `ndsWideScene`,
 *   ZOOM, AUTO ZOOM IN, LOOK AROUND, wide <-> 256x192 transitions without flicker/mismatch)
 * - Gen 4 `DsCodePatches` (Instant Text & Reusable TMs via `ndsCodeWrite` on boot, toggle, and state load)
 * - DS options sync (`ndsCpuBoost`, `dsWildOff`, `dsExpShareMode` + `dsExpShareMask`)
 */
class IosDsGameplayTest {
    // These tests draw by hand through the view's delegate, so no display link may tick the game meanwhile.
    init { gameDisplayLinks = false }

    @Test
    fun dsExpandWiresCameraEnableWindowDrawZoomLookAroundAndFallbackCleanly() {
        val gvc = GameViewController("/Documents/roms/HeartGold.nds", null)
        try {
            val enableLog = mutableListOf<Boolean>()
            val windowLog = mutableListOf<List<Int>>()
            var scene = WideCamera.SCENE_FIELD
            var drawOk = true
            var drawCalls = 0

            gvc.setNdsActiveForTest(true)
            gvc.ndsWideEnableSink = { enableLog += it }
            gvc.ndsWideWindowSink = { x, y, w, h -> windowLog += listOf(x, y, w, h) }
            gvc.ndsWideSceneSource = { scene }
            gvc.ndsWideDrawSink = { out, _, _, w, h ->
                drawCalls++
                if (!drawOk) false
                else {
                    for (i in 0 until w * h) out[i] = 0xFF336699.toInt()
                    true
                }
            }

            gvc.setExpandedTables(NDS_WIDE_TABLES)
            assertTrue(gvc.wideSupported)
            assertEquals(PkApiCore.NDS_WIDTH, gvc.camera.frameW)
            assertEquals(PkApiCore.NDS_HEIGHT, gvc.camera.frameH)

            gvc.publishDrawableSizeForTest(2360, 1640)
            gvc.expanded = true
            gvc.camera.zoomOnText = true
            gvc.camera.lookAround = true

            // Overworld 3D wide scene: enables native EXPAND, computes wide window (> 256 px), and draws via publishCpuInts.
            val fallback256 = ByteArray(PkApiCore.NDS_WIDTH * PkApiCore.NDS_HEIGHT * 4) { 0x44 }
            fun stageWithFallback(win: WideCamera.Window?): Boolean {
                gvc.recordDrawnDsWindowOnEmuThread(win)
                return gvc.stageDsFrameOnEmuThread {
                    gvc.frameBuffer.publishCpuBytes(
                        fallback256,
                        logicalW = PkApiCore.NDS_WIDTH,
                        logicalH = PkApiCore.NDS_HEIGHT,
                        texelW = PkApiCore.NDS_WIDTH,
                        texelH = PkApiCore.NDS_HEIGHT,
                        window = null,
                    )
                }
            }
            val t0 = 1_000_000_000L
            val fieldWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0),
            )
            assertEquals(listOf(true), enableLog)
            assertTrue(fieldWin.w > PkApiCore.NDS_WIDTH, "Expected wide window width > 256, got ${fieldWin.w}")
            assertEquals(listOf(fieldWin.x, fieldWin.y, fieldWin.w, fieldWin.h), windowLog.last())

            assertTrue(stageWithFallback(fieldWin))
            assertEquals(1, drawCalls)
            val wideSnap = assertNotNull(gvc.captureTopFrameSnapshot())
            assertEquals(fieldWin.w, wideSnap.width)
            assertEquals(fieldWin.h, wideSnap.height)
            // Little-endian RGBA word 0xFF336699 -> bytes [0x99, 0x66, 0x33, 0xFF].
            assertEquals(0x99.toByte(), wideSnap.pixels[0])
            assertEquals(0x66.toByte(), wideSnap.pixels[1])
            assertEquals(0x33.toByte(), wideSnap.pixels[2])

            // ZOOM step 1 zooms out to show more of the 3D field (larger width / smaller pixel scale) after tween finishes.
            gvc.camera.level = 1
            gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 500_000_000L)
            val zoomedWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 2_000_000_000L),
            )
            assertTrue(zoomedWin.w > fieldWin.w && zoomedWin.scale < fieldWin.scale, "Zoom level 1 should zoom out")

            // LOOK AROUND right-stick pan shifts the expanded window origin.
            val centerWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 2_100_000_000L),
            )
            val pannedWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 1f, cameraY = 0f, walking = false, nowNanos = t0 + 2_500_000_000L),
            )
            assertTrue(pannedWin.x > centerWin.x || pannedWin.offX != centerWin.offX, "LOOK AROUND stick should pan camera")

            // AUTO ZOOM IN on SCENE_TEXT pulls back in from zoom level 1 when zoomOnText=true, stays zoomed out when false.
            scene = WideCamera.SCENE_TEXT
            gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 3_000_000_000L)
            val textZoomWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 4_500_000_000L),
            )
            gvc.camera.zoomOnText = false
            // Return to field long enough to clear close-up and finish zoom-out, then enter SCENE_TEXT with zoomOnText=false.
            scene = WideCamera.SCENE_FIELD
            gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 5_000_000_000L)
            gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 7_000_000_000L)
            gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 8_500_000_000L)
            scene = WideCamera.SCENE_TEXT
            val textNoZoomWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 9_500_000_000L),
            )
            assertTrue(textZoomWin.scale > textNoZoomWin.scale, "zoomOnText=true should pull in closer on SCENE_TEXT")

            // Transition to SCENE_OFF (menu/battle): camera pulls back in to 1x fit; when native ndsWideDraw returns
            // false (non-3D/2D-only scene), staging cleanly falls back to 256x192 without mismatch or flicker.
            scene = WideCamera.SCENE_OFF
            gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 10_000_000_000L)
            val offWin = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 11_000_000_000L),
            )
            assertTrue(offWin.scale > textNoZoomWin.scale, "SCENE_OFF should pull camera in to 1x fit")
            drawOk = false
            assertTrue(stageWithFallback(offWin))
            val fallbackSnap = assertNotNull(gvc.captureTopFrameSnapshot())
            assertEquals(PkApiCore.NDS_WIDTH, fallbackSnap.width)
            assertEquals(PkApiCore.NDS_HEIGHT, fallbackSnap.height)
            assertEquals(0x44.toByte(), fallbackSnap.pixels[0])

            // Transition back to SCENE_FIELD with ndsWideDraw=true restores wide staging cleanly.
            scene = WideCamera.SCENE_FIELD
            drawOk = true
            val wideAgain = assertNotNull(
                gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 12_000_000_000L),
            )
            assertTrue(stageWithFallback(wideAgain))
            val wideAgainSnap = assertNotNull(gvc.captureTopFrameSnapshot())
            assertEquals(wideAgain.w, wideAgainSnap.width)
            assertEquals(wideAgain.h, wideAgainSnap.height)

            // Disabling EXPAND reconciles native ndsWideEnable(false) and zeroes window.
            gvc.expanded = false
            assertNull(gvc.computeWideWindowOnEmuThread(cameraX = 0f, cameraY = 0f, walking = false, nowNanos = t0 + 13_000_000_000L))
            assertEquals(listOf(true, false), enableLog)
            assertEquals(listOf(0, 0, 0, 0), windowLog.last())
        } finally {
            gvc.close()
        }
    }

    @Test
    fun frameBufferPublishCpuIntsAndRendererHandleWideAndOriginalTransitions() {
        val fb = IosFrameBuffer()
        val wideW = 384
        val wideH = 192
        val wideWords = IntArray(wideW * wideH) { idx ->
            if (idx == 0) 0xFF112233.toInt() else 0xFF445566.toInt()
        }
        val wideWindow = WideCamera.Window(-64, 0, wideW, wideH, 0f, 0f, 2f)
        assertTrue(fb.publishCpuInts(wideWords, logicalW = wideW, logicalH = wideH, window = wideWindow))
        assertFalse(fb.publishCpuInts(IntArray(10), logicalW = wideW, logicalH = wideH))

        var seenDims = Triple(0, 0, false)
        assertTrue(fb.consumeCpu { pixels, lw, lh, tw, th, win ->
            seenDims = Triple(lw, lh, win == wideWindow)
            assertEquals(wideW, tw)
            assertEquals(wideH, th)
            assertEquals(0x33.toByte(), pixels[0])
            assertEquals(0x22.toByte(), pixels[1])
            assertEquals(0x11.toByte(), pixels[2])
            true
        })
        assertEquals(Triple(wideW, wideH, true), seenDims)

        // Transition to 256x192 original frame without window.
        val normalBytes = ByteArray(256 * 192 * 4) { 0x7A }
        assertTrue(fb.publishCpuBytes(normalBytes, logicalW = 256, logicalH = 192, window = null))
        assertTrue(fb.consumeCpu { pixels, lw, lh, _, _, win ->
            assertEquals(256, lw)
            assertEquals(192, lh)
            assertNull(win)
            assertEquals(0x7A.toByte(), pixels[0])
            true
        })

        // If Metal is available in the simulator, verify GameRenderer accepts wide -> 256x192 -> wide uploads cleanly.
        val renderer = GameRenderer.create() ?: return
        assertTrue(fb.publishCpuInts(wideWords, logicalW = wideW, logicalH = wideH, window = wideWindow))
        assertTrue(fb.presentInto(renderer))
        assertEquals(wideW, renderer.logicalWidth)
        assertEquals(wideH, renderer.logicalHeight)

        assertTrue(fb.publishCpuBytes(normalBytes, logicalW = 256, logicalH = 192, window = null))
        assertTrue(fb.presentInto(renderer))
        assertEquals(256, renderer.logicalWidth)
        assertEquals(192, renderer.logicalHeight)
    }

    @Test
    fun dsCodePatchesHandlesBootSettleImmediateTogglesAndStateLoadResync() {
        val arm9Base = 0x02000000L
        val ram = ByteArray(0x100000)
        val itcm = mutableMapOf<Long, ByteArray>()

        // Plant a unique DsInstantText signature at offset 0x20000.
        val textOff = 0x20000
        val textSite = arm9Base + textOff + 2
        val renderTarget = arm9Base + 0x21000
        val copyTarget = arm9Base + 0x21400
        val textSig = byteArrayOf(
            0x20, 0x1C, 0, 0, 0, 0,
            0x00, 0x28, 0x04, 0xD0.toByte(),
            0x01, 0x28, 0x0E, 0xD0.toByte(),
            0x03, 0x28, 0x03, 0xD0.toByte(),
            0x10, 0xBD.toByte(), 0x60, 0x68,
        )
        textSig.copyInto(ram, textOff)
        DsInstantText.bl(textSite, renderTarget).copyInto(ram, textOff + 2)
        DsInstantText.bl(arm9Base + textOff + textSig.size, copyTarget).copyInto(ram, textOff + textSig.size)
        val originalTextBytes = ram.copyOfRange(textOff + 2, textOff + 6)

        // Plant a unique DsReusableTms signature at offset 0x82000.
        val tmsOff = 0x82000
        val tmsSite = arm9Base + tmsOff + 2
        DsInstantText.bl(arm9Base + tmsOff - 4, arm9Base + 0x83000).copyInto(ram, tmsOff - 4)
        val tmsSig = byteArrayOf(
            0x00, 0x28, 0x0A, 0xD1.toByte(),
            0x10, 0x48, 0x01, 0x22,
            0x04, 0x58, 0x0C, 0x23,
            0x40, 0x68, 0x00, 0x88.toByte(),
        )
        tmsSig.copyInto(ram, tmsOff)
        DsInstantText.bl(arm9Base + tmsOff + tmsSig.size, arm9Base + 0x83400).copyInto(ram, tmsOff + tmsSig.size)
        val originalTmsBytes = ram.copyOfRange(tmsOff + 2, tmsOff + 4)

        val read: (Long, Int) -> ByteArray = { addr, size ->
            if (addr >= arm9Base && addr + size <= arm9Base + ram.size) {
                ram.copyOfRange((addr - arm9Base).toInt(), (addr - arm9Base).toInt() + size)
            } else {
                ByteArray(size)
            }
        }
        val writes = mutableListOf<Long>()
        val write: (Long, ByteArray) -> Boolean = { addr, bytes ->
            writes += addr
            if (addr >= arm9Base && addr + bytes.size <= arm9Base + ram.size) {
                bytes.copyInto(ram, (addr - arm9Base).toInt())
                true
            } else if (addr == DsInstantText.ROUTINE) {
                itcm[addr] = bytes.copyOf()
                true
            } else false
        }

        val patches = DsCodePatches()
        patches.instantText = true
        patches.reusableTms = true

        // Before boot settle (299 frames), ARM9 scanning is deferred.
        repeat(DsCodePatches.BOOT_SETTLE_FRAMES - 1) { patches.tick(read, write) }
        assertTrue(writes.isEmpty(), "Should wait for boot settle before scanning ARM9")

        // Frame 300 scans and applies both patches via ndsCodeWrite.
        patches.tick(read, write)
        assertTrue(DsInstantText.ROUTINE in itcm, "Instant Text routine must be written to ITCM")
        assertTrue(textSite in writes)
        assertTrue(tmsSite in writes)
        assertFalse(ram.copyOfRange(textOff + 2, textOff + 6).contentEquals(originalTextBytes))
        assertFalse(ram.copyOfRange(tmsOff + 2, tmsOff + 4).contentEquals(originalTmsBytes))
        val patchedTextBytes = ram.copyOfRange(textOff + 2, textOff + 6)
        val patchedTmsBytes = ram.copyOfRange(tmsOff + 2, tmsOff + 4)

        // Toggling off restores original instructions immediately on the very next frame (no 30-frame wait).
        writes.clear()
        patches.instantText = false
        patches.reusableTms = false
        patches.tick(read, write)
        assertContentEquals(originalTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(originalTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))

        // Toggling back on re-applies immediately on the very next frame.
        writes.clear()
        patches.instantText = true
        patches.reusableTms = true
        patches.tick(read, write)
        assertContentEquals(patchedTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(patchedTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))

        // Simulating a state load (restores original RAM bytes before frame 300 on a fresh boot): requestSync(true) applies immediately.
        originalTextBytes.copyInto(ram, textOff + 2)
        originalTmsBytes.copyInto(ram, tmsOff + 2)
        val fresh = DsCodePatches()
        fresh.instantText = true
        fresh.reusableTms = true
        fresh.requestSync(stateLoaded = true)
        fresh.tick(read, write)
        assertContentEquals(patchedTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(patchedTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))
        assertNotEquals(originalTmsBytes.toList(), patchedTmsBytes.toList())
    }

    @Test
    fun dsCodePatchesRestoresAlreadyPatchedStateLoadedIntoFreshControllerWithSettingsOff() {
        val arm9Base = 0x02000000L
        val ram = ByteArray(0x100000)
        var itcmStub = ByteArray(0)

        val textOff = 0x20000
        val textSite = arm9Base + textOff + 2
        val renderTarget = arm9Base + 0x21000
        val copyTarget = arm9Base + 0x21400
        val textSig = byteArrayOf(
            0x20, 0x1C, 0, 0, 0, 0,
            0x00, 0x28, 0x04, 0xD0.toByte(),
            0x01, 0x28, 0x0E, 0xD0.toByte(),
            0x03, 0x28, 0x03, 0xD0.toByte(),
            0x10, 0xBD.toByte(), 0x60, 0x68,
        )
        textSig.copyInto(ram, textOff)
        DsInstantText.bl(textSite, renderTarget).copyInto(ram, textOff + 2)
        DsInstantText.bl(arm9Base + textOff + textSig.size, copyTarget).copyInto(ram, textOff + textSig.size)
        val originalTextBytes = ram.copyOfRange(textOff + 2, textOff + 6)

        // Use a negative 8-bit signed branch offset (-4 = 0xFC) to verify sign-extension of patched `b` (0xE7FC) -> `bne` (0xD1FC).
        val tmsOff = 0x82000
        DsInstantText.bl(arm9Base + tmsOff - 4, arm9Base + 0x83000).copyInto(ram, tmsOff - 4)
        val tmsSig = byteArrayOf(
            0x00, 0x28, 0xFC.toByte(), 0xD1.toByte(),
            0x10, 0x48, 0x01, 0x22,
            0x04, 0x58, 0x0C, 0x23,
            0x40, 0x68, 0x00, 0x88.toByte(),
        )
        tmsSig.copyInto(ram, tmsOff)
        DsInstantText.bl(arm9Base + tmsOff + tmsSig.size, arm9Base + 0x83400).copyInto(ram, tmsOff + tmsSig.size)
        val originalTmsBytes = ram.copyOfRange(tmsOff + 2, tmsOff + 4)

        val read: (Long, Int) -> ByteArray = { addr, size ->
            when {
                addr >= arm9Base && addr + size <= arm9Base + ram.size ->
                    ram.copyOfRange((addr - arm9Base).toInt(), (addr - arm9Base).toInt() + size)
                addr == DsInstantText.ROUTINE && itcmStub.size >= size ->
                    itcmStub.copyOfRange(0, size)
                else -> ByteArray(size)
            }
        }
        val write: (Long, ByteArray) -> Boolean = { addr, bytes ->
            when {
                addr >= arm9Base && addr + bytes.size <= arm9Base + ram.size -> {
                    bytes.copyInto(ram, (addr - arm9Base).toInt()); true
                }
                addr == DsInstantText.ROUTINE -> {
                    itcmStub = bytes.copyOf(); true
                }
                else -> false
            }
        }

        // 1) Patch RAM + ITCM in session A (simulating saving a state with both settings ON).
        val saver = DsCodePatches().apply {
            instantText = true
            reusableTms = true
            requestSync(stateLoaded = true)
        }
        saver.tick(read, write)
        val patchedTextBytes = ram.copyOfRange(textOff + 2, textOff + 6)
        val patchedTmsBytes = ram.copyOfRange(tmsOff + 2, tmsOff + 4)
        assertFalse(patchedTextBytes.contentEquals(originalTextBytes))
        assertFalse(patchedTmsBytes.contentEquals(originalTmsBytes))
        val savedRam = ram.copyOf()
        val savedItcm = itcmStub.copyOf()

        // 2) Load that patched state into a FRESH controller with BOTH settings OFF -> must immediately restore originals.
        val freshOff = DsCodePatches()
        freshOff.instantText = false
        freshOff.reusableTms = false
        freshOff.requestSync(stateLoaded = true)
        freshOff.tick(read, write)
        assertContentEquals(originalTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(originalTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))

        // Toggling back ON on the same controller re-applies both patches cleanly.
        freshOff.instantText = true
        freshOff.reusableTms = true
        freshOff.tick(read, write)
        assertContentEquals(patchedTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(patchedTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))

        // 3) Load the patched state into a FRESH controller with BOTH settings ON -> caches sites, then toggling OFF restores originals.
        savedRam.copyInto(ram)
        itcmStub = savedItcm.copyOf()
        val freshOn = DsCodePatches().apply {
            instantText = true
            reusableTms = true
            requestSync(stateLoaded = true)
        }
        freshOn.tick(read, write)
        assertContentEquals(patchedTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(patchedTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))
        freshOn.instantText = false
        freshOn.reusableTms = false
        freshOn.tick(read, write)
        assertContentEquals(originalTextBytes, ram.copyOfRange(textOff + 2, textOff + 6))
        assertContentEquals(originalTmsBytes, ram.copyOfRange(tmsOff + 2, tmsOff + 4))
    }

    @Test
    fun syncDsOptionsPushesBattleZoomOncePerChange() {
        val gvc = GameViewController("/Documents/roms/Black.nds", null)
        try {
            val zooms = mutableListOf<Int>()
            gvc.setNdsActiveForTest(true)
            gvc.ndsCpuBoostSink = {}
            gvc.ndsWildOffSink = {}
            gvc.ndsExpShareSink = { _, _ -> }
            gvc.ndsHmFreeSink = {}
            gvc.ndsHmOwnedSink = {}
            gvc.ndsCodeReadSource = { _, len -> ByteArray(len) }
            gvc.ndsCodeWriteSink = { _, _ -> true }
            gvc.ndsBattleZoomSink = { zooms += it }

            // The first frame sends the game's own view (a game before may have left a zoom on), then only changes.
            gvc.syncDsOptionsOnEmuThread()
            gvc.syncDsOptionsOnEmuThread()
            assertEquals(listOf(100), zooms)
            gvc.ndsBattleZoom = 150
            gvc.syncDsOptionsOnEmuThread()
            gvc.syncDsOptionsOnEmuThread()
            assertEquals(listOf(100, 150), zooms)
        } finally {
            gvc.close()
        }
    }

    @Test
    fun syncDsOptionsPushesCpuBoostWildOffAndExpShareWithDedup() {
        val gvc = GameViewController("/Documents/roms/Platinum.nds", null)
        try {
            val boosts = mutableListOf<Boolean>()
            val wilds = mutableListOf<Boolean>()
            val exps = mutableListOf<Pair<Int, Int>>()
            val hms = mutableListOf<Boolean>()
            val owned = mutableListOf<Int>()
            gvc.setNdsActiveForTest(true)
            gvc.ndsCpuBoostSink = { boosts += it }
            gvc.ndsWildOffSink = { wilds += it }
            gvc.ndsExpShareSink = { mode, mask -> exps += mode to mask }
            gvc.ndsHmFreeSink = { hms += it }
            gvc.ndsHmOwnedSink = { owned += it }
            gvc.ndsCodeReadSource = { _, len -> ByteArray(len) }
            gvc.ndsCodeWriteSink = { _, _ -> true }

            gvc.ndsCpuBoost = true
            gvc.dsWildOff = false
            gvc.dsExpShareMode = 1
            gvc.dsExpShareMask = 0x1F
            gvc.dsHmFree = true
            gvc.syncDsOptionsOnEmuThread()
            // Repeating with unchanged values must not spam native setters.
            gvc.syncDsOptionsOnEmuThread()
            assertEquals(listOf(true), boosts)
            assertEquals(listOf(false), wilds)
            assertEquals(listOf(1 to 0x1F), exps)
            assertEquals(listOf(true), hms)
            // The first frame sends the owned HMs too (all until the bag is read): a game before may have left fewer.
            assertEquals(listOf(com.pokedaisy.app.companion.data.DsHmFree.ALL), owned)

            gvc.ndsCpuBoost = false
            gvc.dsWildOff = true
            gvc.dsExpShareMode = 2
            gvc.dsExpShareMask = 0x3F
            gvc.dsHmFree = false
            gvc.dsHmOwned = 0b101
            gvc.syncDsOptionsOnEmuThread()
            assertEquals(listOf(true, false), boosts)
            assertEquals(listOf(false, true), wilds)
            assertEquals(listOf(1 to 0x1F, 2 to 0x3F), exps)
            assertEquals(listOf(true, false), hms)
            assertEquals(listOf(com.pokedaisy.app.companion.data.DsHmFree.ALL, 0b101), owned)
        } finally {
            gvc.close()
        }
    }
}
