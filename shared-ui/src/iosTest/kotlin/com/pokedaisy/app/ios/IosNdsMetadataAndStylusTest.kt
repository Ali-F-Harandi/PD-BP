package com.pokedaisy.app.ios

import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.KeyCapture
import com.pokedaisy.app.companion.TouchButton
import com.pokedaisy.app.companion.TouchControlsStyle
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.RomCategory
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.ui.TouchGeometry
import com.pokedaisy.app.companion.ui.TouchHitModel
import com.pokedaisy.app.companion.ui.TouchHits
import com.pokedaisy.app.companion.ui.TouchInput
import com.pokedaisy.app.companion.ui.TouchPressTracker
import com.pokedaisy.app.companion.ui.TouchPressed
import com.pokedaisy.app.companion.ui.touchHits
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosNdsMetadataAndStylusTest {
    private fun syntheticNdsHeader(title: String = "POKEMON PL", code: String = "CPUE", revision: Int = 1): ByteArray {
        val bytes = ByteArray(0x200)
        title.encodeToByteArray().copyInto(bytes, 0x00)
        code.encodeToByteArray().copyInto(bytes, 0x0C)
        bytes[0x1E] = revision.toByte()
        bytes[0x15C] = 0x56.toByte()
        bytes[0x15D] = 0xCF.toByte()
        return bytes
    }

    private fun syntheticGbHeader(): ByteArray {
        val bytes = ByteArray(0x200)
        byteArrayOf(0xCE.toByte(), 0xED.toByte(), 0x66, 0x66).copyInto(bytes, 0x104)
        "POKEMON YELLOW".encodeToByteArray().copyInto(bytes, 0x134)
        return bytes
    }

    @Test
    fun ndsCategoryAndPlatformClassificationNeverTreatNdsAsGameBoy() {
        assertEquals(RomCategory.NDS, iosRomCategory("/Documents/roms/Pokemon Platinum.nds"))
        assertEquals(RomCategory.NDS, iosRomCategory("/Documents/roms/HEARTGOLD.NDS"))
        assertEquals(RomCategory.GBA, iosRomCategory("/Documents/roms/Emerald.gba"))
        assertEquals(RomCategory.GB, iosRomCategory("/Documents/roms/Yellow.gb"))
        assertEquals(RomCategory.GBC, iosRomCategory("/Documents/roms/Crystal.gbc"))

        val tmp = NSTemporaryDirectory().trimEnd('/').toPath()
        val ndsPath = tmp / "test-detect-platinum.nds"
        val gbPath = tmp / "test-detect-yellow.gb"
        val gbaPath = tmp / "test-detect-emerald.gba"
        try {
            FileSystem.SYSTEM.write(ndsPath) { write(syntheticNdsHeader()) }
            FileSystem.SYSTEM.write(gbPath) { write(syntheticGbHeader()) }
            FileSystem.SYSTEM.write(gbaPath) { write(ByteArray(0x200)) }

            assertEquals(IosRomPlatform.NDS, detectIosRomPlatform(ndsPath))
            assertEquals(IosRomPlatform.GB, detectIosRomPlatform(gbPath))
            assertEquals(IosRomPlatform.GBA, detectIosRomPlatform(gbaPath))

            val reader = RomIdentityReader.forPath(ndsPath)
            assertTrue(reader.isNds())
            assertFalse(reader.isGameBoy())
            assertEquals("POKEMON PL", reader.ndsHeaderTitle())
            assertEquals("CPUE", reader.ndsGameCode())
            assertEquals(1, reader.ndsRevision())
            assertEquals("CPUE" to 1, reader.header(nds = true))
        } finally {
            FileSystem.SYSTEM.delete(ndsPath, mustExist = false)
            FileSystem.SYSTEM.delete(gbPath, mustExist = false)
            FileSystem.SYSTEM.delete(gbaPath, mustExist = false)
        }
    }

    @Test
    fun iosGameInfoReadsNdsHeaderCodeRevisionAndBaseGame() {
        val tmp = NSTemporaryDirectory().trimEnd('/').toPath()
        val ndsPath = tmp / "test-info-platinum.nds"
        try {
            FileSystem.SYSTEM.write(ndsPath) { write(syntheticNdsHeader("POKEMON PL", "CPUE", 1)) }
            val info = readIosGameInfo(ndsPath.toString(), "Platinum", recent = 1)
            val gameRows = info.sections[0].rows.toMap()
            val romRows = info.sections[1].rows.toMap()
            assertEquals("Platinum", gameRows["NAME"])
            assertEquals("Pokémon Platinum", gameRows["GAME"])
            assertEquals("POKEMON PL", romRows["HEADER TITLE"])
            assertEquals("CPUE", romRows["GAME CODE"])
            assertEquals("1", romRows["REVISION"])
        } finally {
            FileSystem.SYSTEM.delete(ndsPath, mustExist = false)
        }
    }

    @Test
    fun stylusCoordinateMappingHandlesExactFitPillarboxLetterboxAndStretch() {
        // Exact 2x 4:3 box (512x384): corners and center map accurately, outside returns null.
        assertEquals(0 to 0, mapStylusToDs(0f, 0f, 512f, 384f))
        assertEquals(128 to 96, mapStylusToDs(256f, 192f, 512f, 384f))
        assertEquals(255 to 191, mapStylusToDs(511.9f, 383.9f, 512f, 384f))
        assertNull(mapStylusToDs(-0.1f, 10f, 512f, 384f))
        assertNull(mapStylusToDs(512f, 10f, 512f, 384f))
        assertNull(mapStylusToDs(10f, 384f, 512f, 384f))

        // Pillarboxed wide container (800x384): picture sits at x=[144, 656).
        val wideRect = dsBottomRect(800f, 384f)
        assertEquals(144f, wideRect.left)
        assertEquals(656f, wideRect.right)
        assertNull(mapStylusToDs(143.9f, 100f, 800f, 384f))
        assertEquals(0 to 0, mapStylusToDs(144f, 0f, 800f, 384f))
        assertEquals(255 to 191, mapStylusToDs(655.9f, 383.9f, 800f, 384f))
        assertNull(mapStylusToDs(656f, 100f, 800f, 384f))

        // Letterboxed tall container (512x600): top-aligned vs vertically centered.
        assertEquals(0 to 0, mapStylusToDs(0f, 0f, 512f, 600f, centerVertically = false))
        assertNull(mapStylusToDs(100f, 384f, 512f, 600f, centerVertically = false))
        assertNull(mapStylusToDs(100f, 107.9f, 512f, 600f, centerVertically = true))
        assertEquals(0 to 0, mapStylusToDs(0f, 108f, 512f, 600f, centerVertically = true))
        assertEquals(255 to 191, mapStylusToDs(511.9f, 491.9f, 512f, 600f, centerVertically = true))
        assertNull(mapStylusToDs(100f, 492f, 512f, 600f, centerVertically = true))

        // Stretched container fills all pixels.
        assertEquals(0 to 0, mapStylusToDs(0f, 0f, 800f, 600f, stretch = true))
        assertEquals(128 to 96, mapStylusToDs(400f, 300f, 800f, 600f, stretch = true))
        assertEquals(255 to 191, mapStylusToDs(799.9f, 599.9f, 800f, 600f, stretch = true))
    }

    @Test
    fun companionSettingsAndSkinsConfigureDsGroupRewindAndFfMusicModes() {
        val librarySettings = IosCompanionSettings(
            romPath = null, romCode = null, game = null,
            onClose = {}, onRestart = {}, onDisableResume = { true },
            onEditTouch = {}, readTouchStage = { null }, nds = false,
        )
        assertNull(librarySettings.buttonGroup)
        assertTrue(librarySettings.rewindSupported)

        val dsSettings = IosCompanionSettings(
            romPath = "/Documents/roms/Platinum.nds", romCode = "CPUE",
            game = com.pokedaisy.app.game.GameViewController("/Documents/roms/Platinum.nds", null),
            onClose = {}, onRestart = {}, onDisableResume = { true },
            onEditTouch = {}, readTouchStage = { null }, nds = true,
        )
        assertEquals(GbaControls.Group.DS, dsSettings.buttonGroup)
        assertFalse(dsSettings.rewindSupported)
        assertTrue(FfMusicMode.STEADY in dsSettings.ffMusicModes)
        assertTrue(FfMusicMode.SPED_UP in dsSettings.ffMusicModes)
        assertTrue(FfMusicMode.OFF in dsSettings.ffMusicModes)
        assertNull(IosTouchSkins.selected(gameBoy = false, ds = true))
    }

    @Test
    fun dsSteadyMusicLifecycleHandlesSettleSyncFadeHoldAndFailure() {
        var bgm = 101
        var bgmState = 0x1001
        var startResult = true
        var starts = 0
        var stops = 0
        var fades = 0
        var clears = 0
        val backend = object : DsSteadyMusicBackend {
            override fun bgm(): Int = bgm
            override fun bgmState(): Int = bgmState
            override fun start(): Boolean { starts++; return startResult }
            override fun fadeOut(frames: Int) { fades++ }
            override fun stop() { stops++ }
        }
        val music = DsSteadyMusic(backend = backend, onClearBuffer = { clears++ }, log = {})

        // Not active when FF is off and not held fast.
        music.step(FfMusicMode.STEADY, wantsFf = false, dsHeldFast = false)
        assertFalse(music.playing)
        assertEquals(0, starts)

        // Warm-up / settle: waits SETTLE_FRAMES before starting the secondary copy.
        repeat(DsSteadyMusic.SETTLE_FRAMES) {
            music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
            assertFalse(music.playing)
        }
        music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
        assertTrue(music.playing)
        assertEquals(1, starts)
        assertEquals(1, clears)

        // BGM fading to 0 triggers fadeOut.
        bgm = 0
        music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
        assertEquals(1, fades)
        assertTrue(music.playing)

        // New BGM ID triggers a fresh copy after settle.
        bgm = 202
        bgmState = 0x2002
        repeat(DsSteadyMusic.SETTLE_FRAMES + 1) {
            music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
        }
        assertEquals(2, starts)
        assertTrue(music.playing)

        // Turning FF off stops the music copy and clears buffered audio.
        music.step(FfMusicMode.STEADY, wantsFf = false, dsHeldFast = false)
        assertFalse(music.playing)
        assertEquals(1, stops)

        // Flat-out hold music works even when FF is off.
        repeat(DsSteadyMusic.SETTLE_FRAMES + 1) {
            music.step(FfMusicMode.SPED_UP, wantsFf = false, dsHeldFast = true)
        }
        assertTrue(music.holdMusic)
        assertTrue(music.playing)
        assertEquals(3, starts)

        // Invalidate on emu thread (e.g. state load / undo-load with the SAME song & settle state):
        // stops the running copy and forces a fresh copy from the restored game.
        val stopsBeforeLoad = stops
        val startsBeforeLoad = starts
        music.invalidateOnEmuThread()
        assertFalse(music.playing)
        assertFalse(music.holdMusic)
        assertEquals(stopsBeforeLoad + 1, stops)
        repeat(DsSteadyMusic.SETTLE_FRAMES + 1) {
            music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
        }
        assertTrue(music.playing)
        assertEquals(startsBeforeLoad + 1, starts)

        // Cross-thread requestReset() does not mutate emu-thread state until consumed on the next step().
        music.requestReset()
        assertTrue(music.playing)
        music.step(FfMusicMode.STEADY, wantsFf = false, dsHeldFast = false)
        assertFalse(music.playing)

        // Failure fallback: if start() returns false, ok becomes false and it never retries.
        startResult = false
        repeat(DsSteadyMusic.SETTLE_FRAMES + 2) {
            music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
        }
        assertFalse(music.playing)
        assertFalse(music.ok)
        val startsAtFailure = starts
        repeat(10) {
            music.step(FfMusicMode.STEADY, wantsFf = true, dsHeldFast = false)
        }
        assertEquals(startsAtFailure, starts)
    }

    @Test
    fun stylusHandlerReleasesOnCoroutineCancellation() = runBlocking {
        val events = mutableListOf<Triple<Boolean, Int, Int>>()
        val pressed = CompletableDeferred<Unit>()
        val job = launch {
            trackNdsStylus({ down, x, y -> events += Triple(down, x, y) }) { tracker ->
                tracker.onEvent(
                    pointers = listOf(StylusPointer(1L, 256f, 192f, pressed = true, previousPressed = false, consumed = false)),
                    viewW = 512f, viewH = 384f, stretch = false, centerVertically = false, enabled = true,
                ) { down, x, y -> events += Triple(down, x, y) }
                pressed.complete(Unit)
                awaitCancellation()
            }
        }
        pressed.await()
        assertEquals(listOf(Triple(true, 128, 96)), events)
        job.cancel()
        job.join()
        assertEquals(listOf(Triple(true, 128, 96), Triple(false, 0, 0)), events)
    }

    @Test
    fun stylusRequiresFreshUnconsumedDownInsidePictureAndIgnoresHeldFingerAfterModalClose() {
        val tracker = NdsStylusTracker()
        val events = mutableListOf<Triple<Boolean, Int, Int>>()
        val onTouch: (Boolean, Int, Int) -> Unit = { down, x, y -> events += Triple(down, x, y) }

        // Fresh down inside 4:3 picture (pillarboxed in 800x384 -> x in [144, 656)).
        assertEquals(
            10L,
            tracker.onEvent(
                listOf(StylusPointer(10L, 400f, 192f, pressed = true, previousPressed = false, consumed = false)),
                viewW = 800f, viewH = 384f, stretch = false, centerVertically = false, enabled = true, onTouch = onTouch,
            ),
        )
        assertEquals(Triple(true, 128, 96), events.last())

        // Modal opens while finger 10 is still held -> stylus lifts immediately.
        assertNull(
            tracker.onEvent(
                listOf(StylusPointer(10L, 400f, 192f, pressed = true, previousPressed = true, consumed = false)),
                viewW = 800f, viewH = 384f, stretch = false, centerVertically = false, enabled = false, onTouch = onTouch,
            ),
        )
        assertEquals(Triple(false, 0, 0), events.last())
        assertFalse(tracker.stylusDown)

        // Modal closes while finger 10 is STILL held (previousPressed = true) -> must NOT reactivate stylus.
        val countBeforeReenable = events.size
        assertNull(
            tracker.onEvent(
                listOf(StylusPointer(10L, 420f, 192f, pressed = true, previousPressed = true, consumed = false)),
                viewW = 800f, viewH = 384f, stretch = false, centerVertically = false, enabled = true, onTouch = onTouch,
            ),
        )
        assertEquals(countBeforeReenable, events.size)
        assertFalse(tracker.stylusDown)

        // Fresh down in the black margin outside the picture, then dragged inside -> must NOT activate stylus.
        assertNull(
            tracker.onEvent(
                listOf(StylusPointer(11L, 50f, 192f, pressed = true, previousPressed = false, consumed = false)),
                viewW = 800f, viewH = 384f, stretch = false, centerVertically = false, enabled = true, onTouch = onTouch,
            ),
        )
        assertNull(
            tracker.onEvent(
                listOf(StylusPointer(11L, 400f, 192f, pressed = true, previousPressed = true, consumed = false)),
                viewW = 800f, viewH = 384f, stretch = false, centerVertically = false, enabled = true, onTouch = onTouch,
            ),
        )
        assertEquals(countBeforeReenable, events.size)

        // Finger lifts and performs a fresh unconsumed down inside the rendered picture -> activates stylus again.
        assertEquals(
            12L,
            tracker.onEvent(
                listOf(StylusPointer(12L, 400f, 192f, pressed = true, previousPressed = false, consumed = false)),
                viewW = 800f, viewH = 384f, stretch = false, centerVertically = false, enabled = true, onTouch = onTouch,
            ),
        )
        assertEquals(Triple(true, 128, 96), events.last())
        assertTrue(tracker.stylusDown)
    }

    @Test
    fun bindingCapturePopupDisablesStylusInput() {
        val game = com.pokedaisy.app.game.GameViewController("/Documents/roms/Platinum.nds", null)
        val touch = IosTouchControls({ game }, { null })
        val screen = IosGameScreen(game, touch, gameBoy = false, nds = true)
        assertTrue(screen.stylusEnabled)

        game.keyCapture.start(KeyCapture.Request("DS X", chord = false, onDone = {}))
        assertFalse(screen.stylusEnabled)

        game.keyCapture.cancel()
        assertTrue(screen.stylusEnabled)
    }

    @Test
    fun simultaneousStylusAndTouchXYButtonsWorkInEitherOrder() {
        val w = 1024f
        val h = 768f
        val placed = TouchGeometry.place(
            TouchControlsStyle(), w = w, h = h, dp = 2f, portrait = false,
            gameAspect = 4f / 3f, gameBoy = false, ds = true,
        )
        val xBtn = assertNotNull(placed.item(TouchButton.X))
        val yBtn = assertNotNull(placed.item(TouchButton.Y))
        val model = TouchHitModel(placed, fit = null, eightWay = true)
        var latestKeys = 0
        val pressTracker = TouchPressTracker(TouchPressed()).apply {
            xyKeys = false
            input = TouchInput(onKeys = { gba, _ -> latestKeys = gba })
        }
        val capturedButtonIds = mutableSetOf<Long>()
        val stylus = NdsStylusTracker()
        val stylusEvents = mutableListOf<Triple<Boolean, Int, Int>>()

        fun dispatch(raw: List<StylusPointer>) {
            // Mirrors TouchControls(passMisses = true) above NdsBottomScreen.
            val xs = FloatArray(10)
            val ys = FloatArray(10)
            val sx = FloatArray(1)
            val sy = FloatArray(1)
            var n = 0
            val afterOverlay = raw.map { p ->
                var consumed = p.consumed
                if (p.pressed && !p.previousPressed) {
                    sx[0] = p.x; sy[0] = p.y
                    val hit = touchHits(model, sx, sy, 1)
                    if (hit.held != 0 || hit.dpad != 0 || hit.skin != 0L) {
                        capturedButtonIds += p.id
                        consumed = true
                        xs[n] = p.x; ys[n] = p.y; n++
                    }
                } else if (p.id in capturedButtonIds) {
                    consumed = true
                    if (p.pressed) { xs[n] = p.x; ys[n] = p.y; n++ } else capturedButtonIds -= p.id
                }
                p.copy(consumed = consumed)
            }
            pressTracker.update(TouchPressTracker.SOURCE_DRAWN, if (n == 0) TouchHits.NONE else touchHits(model, xs, ys, n))
            stylus.onEvent(
                pointers = afterOverlay,
                viewW = w, viewH = h, stretch = false, centerVertically = true, enabled = true,
                onTouch = { down, x, y -> stylusEvents += Triple(down, x, y) },
            )
        }

        // Order A: Hold X button with finger 1, then press stylus in the center with finger 2.
        dispatch(listOf(StylusPointer(1L, xBtn.cx, xBtn.cy, pressed = true, previousPressed = false, consumed = false)))
        assertEquals(CoreKey.X, latestKeys)
        assertFalse(stylus.stylusDown)

        dispatch(listOf(
            StylusPointer(1L, xBtn.cx, xBtn.cy, pressed = true, previousPressed = true, consumed = false),
            StylusPointer(2L, w / 2f, h / 2f, pressed = true, previousPressed = false, consumed = false),
        ))
        assertEquals(CoreKey.X, latestKeys)
        assertTrue(stylus.stylusDown)
        assertEquals(Triple(true, 128, 96), stylusEvents.last())

        // Lift finger 1 (X) while keeping stylus finger 2 down, then press Y with finger 3 (Order B: stylus first).
        dispatch(listOf(
            StylusPointer(1L, xBtn.cx, xBtn.cy, pressed = false, previousPressed = true, consumed = false),
            StylusPointer(2L, w / 2f, h / 2f, pressed = true, previousPressed = true, consumed = false),
        ))
        assertEquals(0, latestKeys)
        assertTrue(stylus.stylusDown)

        dispatch(listOf(
            StylusPointer(2L, w / 2f, h / 2f, pressed = true, previousPressed = true, consumed = false),
            StylusPointer(3L, yBtn.cx, yBtn.cy, pressed = true, previousPressed = false, consumed = false),
        ))
        assertEquals(CoreKey.Y, latestKeys)
        assertTrue(stylus.stylusDown)

        // Release both.
        dispatch(listOf(
            StylusPointer(2L, w / 2f, h / 2f, pressed = false, previousPressed = true, consumed = false),
            StylusPointer(3L, yBtn.cx, yBtn.cy, pressed = false, previousPressed = true, consumed = false),
        ))
        assertEquals(0, latestKeys)
        assertFalse(stylus.stylusDown)
        assertEquals(Triple(false, 0, 0), stylusEvents.last())
    }

    @Test
    fun dsQuarterSpeedPrefClampsToHalfSpeedAndExcludedFromChoices() {
        val romPath = "/Documents/roms/TestQuarterSpeedClamp.nds"
        val key = "game_speed:$romPath"
        val defaults = NSUserDefaults.standardUserDefaults
        try {
            defaults.setFloat(0.25f, key)
            val game = com.pokedaisy.app.game.GameViewController(romPath, null)
            val dsSettings = IosCompanionSettings(
                romPath = romPath, romCode = "CPUE", game = game,
                onClose = {}, onRestart = {}, onDisableResume = { true },
                onEditTouch = {}, readTouchStage = { null }, nds = true,
            )
            assertFalse(0.25f in dsSettings.gameSpeeds)
            assertTrue(0.5f in dsSettings.gameSpeeds)
            assertEquals(0.5f, dsSettings.gameSpeed)
            assertEquals(0.5, game.speed)

            dsSettings.setGameSpeed(0.25f)
            assertEquals(0.5f, dsSettings.gameSpeed)
            assertEquals(0.5, game.speed)

            // GBA still offers 0.25x.
            val gbaSettings = IosCompanionSettings(
                romPath = "/Documents/roms/TestQuarterSpeedClamp.gba", romCode = "BPEE", game = null,
                onClose = {}, onRestart = {}, onDisableResume = { true },
                onEditTouch = {}, readTouchStage = { null }, nds = false,
            )
            assertTrue(0.25f in gbaSettings.gameSpeeds)
        } finally {
            defaults.removeObjectForKey(key)
        }
    }
}
