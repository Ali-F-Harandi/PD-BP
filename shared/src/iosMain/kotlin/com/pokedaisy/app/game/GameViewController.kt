@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.DsFieldStateTracker
import com.pokedaisy.app.DsFrameSkip
import com.pokedaisy.app.DsTransitionHold
import com.pokedaisy.app.NdsBattleTaps
import com.pokedaisy.app.SteadyMusicClip
import com.pokedaisy.app.WideCamera
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.data.DsInstantText
import com.pokedaisy.app.companion.data.DsReusableTms
import com.pokedaisy.app.companion.data.InProcessReader
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.RewindPolicy
import com.pokedaisy.app.core.PkApiCore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cValue
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSLog
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSThread
import platform.Metal.MTLClearColor
import platform.Metal.MTLLoadActionClear
import platform.Metal.MTLRenderPassDescriptor
import platform.Metal.MTLStoreActionStore
import platform.Metal.MTLPixelFormatBGRA8Unorm
import platform.Metal.MTLTextureDescriptor
import platform.Metal.MTLTextureProtocol
import platform.Metal.MTLTextureUsageShaderRead
import platform.MetalKit.MTKView
import platform.MetalKit.MTKViewDelegateProtocol
import platform.QuartzCore.CACurrentMediaTime
import platform.QuartzCore.CAMetalLayer
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile

/** Up to 5 s of frames for a save the game is writing (pk_api_finish_save); top level, as a Kotlin subclass of an
 * Objective-C class can't have a companion with fields. */
private const val FINISH_SAVE_FRAMES = 300

/** Per-tick uncapped fast-forward work budget on the background emulator thread (seconds). */
private const val UNCAPPED_FF_BUDGET_SECONDS = 0.012

/** Sentinel table id enabling Nintendo DS 3D EXPAND (`pk_nds_wide_enable`). */
const val NDS_WIDE_TABLES = 0xFFFFFFFFL

/** Reports emulator-thread frame work and new pictures submitted to Metal while diagnostics are visible. */
interface GamePerformanceObserver {
    fun frame(workNanos: Long)
    fun refresh(submittedPicture: Boolean)
}

/**
 * A running game for the iOS app: the game drawn with Metal ([GameRenderer]), heard ([GameAudio]) and played with
 * controllers, a keyboard or [touchKeys] ([GameInput]).
 *
 * Emulation runs on one dedicated background thread ([IosEmulatorLoop], matching Android's `EmulatorEngine` and
 * `pk_api.h`'s single-emu-thread ownership). A render thread of its own ([DisplayLinkThread]) signals the display's
 * vsync timestamps to the emulator thread, uploads any newly staged frame from [IosFrameBuffer] into Metal and
 * presents it into the view's layer, so nothing on main (Compose, layout) can hold a game frame back; main only polls
 * [GameInput] from a display link of its own ([MainDisplayLink]).
 */
class GameViewController(
    private val romPath: String,
    private val savePath: String?,
    private val onFailed: (() -> Unit)? = null,
) : UIViewController(nibName = null, bundle = null) {
    private val renderer = GameRenderer.create()
    private val queue = renderer?.device?.newCommandQueue()
    internal val frameBuffer = IosFrameBuffer()
    /** Double-buffered 256x192 RGBA bottom screen staged on the emulator thread for Compose [NdsBottomScreen]. */
    val ndsBottomBuffer = IosNdsBottomBuffer()
    private var ndsBottomTaken = UInt.MAX_VALUE   // the core's bottom change count when the buffer last took a frame
    /** True while the active native core is running a Nintendo DS cart (melonDS). */
    @Volatile var ndsActive: Boolean = false
        private set
    private val dsField = DsFieldStateTracker()
    /** DS LAYOUT field-state flows updated on the emulator thread (matching Android EmulatorEngine). */
    val dsTouchWanted: StateFlow<Boolean> = dsField.dsTouchWanted.asStateFlow()
    val dsMenuScreen: StateFlow<Boolean> = dsField.dsMenuScreen.asStateFlow()
    val dsMenuApp: StateFlow<Boolean> = dsField.dsMenuApp.asStateFlow()
    val dsTouchBeside: StateFlow<Boolean> = dsField.dsTouchBeside.asStateFlow()
    val dsWideScene: StateFlow<Boolean> = dsField.dsWideScene.asStateFlow()
    val dsDark: StateFlow<Boolean> = dsField.dsDark.asStateFlow()
    val dsTouchBlank: StateFlow<Boolean> = dsField.dsTouchBlank.asStateFlow()
    val dsHolding: StateFlow<Boolean> = dsField.dsHolding.asStateFlow()
    /** Latest DS field-state bitmask read from native `pk_nds_field_bits()`. */
    @Volatile var ndsFieldState: Int = 0
        private set
    /** True while [DsTransitionHold] is freezing both screens across a DS menu transition. */
    val dsHeld: Boolean get() = dsField.dsHeld
    /** True while a held transition has seen the top screen fade or go dark (run flat out & muted). */
    val dsHeldFast: Boolean get() = dsField.dsHeldFast
    /** Enables [DsTransitionHold] when landscape DS layout stage is active. */
    @Volatile var dsQuickLoads: Boolean = false
    /** Keeps floating X menu open after leaving a touch menu screen (`pk_nds_set_keep_start_menu`). */
    @Volatile var dsKeepStartMenu: Boolean = false
    /** When true, the DS battle command/move panel also floats in (BATTLE BUTTONS off or double battle). */
    @Volatile var dsBattleMenuFloats: Boolean = false
    private val ndsTouchLock = SynchronizedObject()
    /** Stylus-driven DS battle controls (shared [NdsBattleTaps]), ticked on the emulator thread before each frame. */
    val ndsTaps = NdsBattleTaps { down, x, y -> ndsTouch(down, x, y) }
    internal var ndsTouchSink: (down: Boolean, x: Int, y: Int) -> Unit = PkApiCore::ndsTouch
    /**
     * Serializes DS stylus calls across UI-thread touch input, [NdsBattleTaps], and emu-thread hold entry so
     * pen-down cannot race past hold-entry pen-up and is dropped whenever [dsHeld] is active.
     */
    fun ndsTouch(down: Boolean, x: Int, y: Int) {
        synchronized(ndsTouchLock) {
            if (down && dsField.dsHeld) return
            ndsTouchSink(down, x, y)
        }
    }
    /** Running DS header code (updates [NdsBattleTaps.layout] for Gen 4 vs Gen 5 panels and resets DS code patch cache). */
    var ndsGameCode: String = ""
        set(value) {
            field = value
            ndsTaps.layout = NdsBattleTaps.layoutFor(value)
            dsCodePatches.reset()
        }
    /** DS CPU BOOST (2x ARM9 clock, `PkApiCore.ndsCpuBoost`). */
    @Volatile var ndsCpuBoost: Boolean = true
    /** BATTLE ZOOM, percent (`PkApiCore.ndsBattleZoom`): 100 = the game's own view. */
    @Volatile var ndsBattleZoom: Int = 100
    /** DS RESOLUTION (1 = 1x software 3D, 2-8 = ANGLE Metal GPU 3D). */
    @Volatile var ndsScale: Int = 1
    /** Invoked on the emulator thread right after a frame confirms `PkApiCore.ndsScale <= 1` (software 3D active). */
    @Volatile var onDsSoftwareModeApplied: (() -> Unit)? = null
    /** DS WILD ENCOUNTERS OFF (`PkApiCore.ndsSetWildOff`). */
    @Volatile var dsWildOff: Boolean = false
    /** DS EXP SHARE mode (0 off, 1 SPLIT, 2 FULL EXP) and non-egg party mask (`PkApiCore.ndsExpShare`). */
    @Volatile var dsExpShareMode: Int = 0
    @Volatile var dsExpShareMask: Int = 0
    /** DS NO HMS NEEDED hooks (`PkApiCore.ndsHmFree`). */
    @Volatile var dsHmFree: Boolean = false
    /** The HMs the bag holds, for Gen 5's NO HMS NEEDED (`PkApiCore.ndsHmOwned`, as Android's): a field move needs its HM
     * in the bag there, else the hooks let a Pokemon use one the player hasn't been given yet. */
    @Volatile var dsHmOwned: Int = com.pokedaisy.app.companion.data.DsHmFree.ALL
    /** DS Gen 4 INSTANT TEXT & REUSABLE TMS (`DsInstantText` / `DsReusableTms` via `PkApiCore.ndsCodeWrite`). */
    internal val dsCodePatches = DsCodePatches()
    var dsInstantText: Boolean
        get() = dsCodePatches.instantText
        set(value) { dsCodePatches.instantText = value }
    var dsReusableTms: Boolean
        get() = dsCodePatches.reusableTms
        set(value) { dsCodePatches.reusableTms = value }
    /** Requests immediate DS code-patch reconciliation on the next emu-thread frame (e.g. after state load). */
    fun requestDsCodeSync() = dsCodePatches.requestSync(stateLoaded = true)

    internal var ndsWideEnableSink: (Boolean) -> Unit = PkApiCore::ndsWideEnable
    internal var ndsWideWindowSink: (Int, Int, Int, Int) -> Unit = PkApiCore::ndsWideWindow
    internal var ndsWideDrawSink: (IntArray, Int, Int, Int, Int) -> Boolean = PkApiCore::ndsWideDraw
    internal var ndsWideSceneSource: () -> Int = { PkApiCore.ndsWideScene }
    internal var ndsCpuBoostSink: (Boolean) -> Unit = PkApiCore::ndsCpuBoost
    internal var ndsBattleZoomSink: (Int) -> Unit = PkApiCore::ndsBattleZoom
    internal var ndsWildOffSink: (Boolean) -> Unit = PkApiCore::ndsSetWildOff
    internal var ndsExpShareSink: (Int, Int) -> Unit = PkApiCore::ndsExpShare
    internal var ndsHmFreeSink: (Boolean) -> Unit = PkApiCore::ndsHmFree
    internal var ndsHmOwnedSink: (Int) -> Unit = PkApiCore::ndsHmOwned
    internal var ndsCodeReadSource: (Long, Int) -> ByteArray = InProcessReader::readCoreMemory
    internal var ndsCodeWriteSink: (Long, ByteArray) -> Boolean = PkApiCore::ndsCodeWrite

    private var keepStartMenuApplied: Boolean? = null
    private var cpuBoostApplied: Boolean? = null
    private var battleZoomApplied: Int = -1
    private var ndsScaleApplied: Int = 1
    private var dsSoftwareModePending: Boolean = false
    private var wildOffApplied: Boolean? = null
    private var expShareModeApplied: Int = -1
    private var expShareMaskApplied: Int = -1
    private var hmFreeApplied: Boolean? = null
    private var hmOwnedApplied: Int? = null
    private var ndsPendingWindow: WideCamera.Window? = null
    private var ndsWidePixels: IntArray = IntArray(0)
    private val ndsGpuInfo = IntArray(6)
    private val iosurfaceTextures = LinkedHashMap<Long, MTLTextureProtocol>()

    /** Applies DS per-frame options (keep-start-menu, CPU boost, DS RESOLUTION, wild-off, EXP share, Instant Text / Reusable TMs). */
    internal fun syncDsOptionsOnEmuThread() {
        val keep = dsKeepStartMenu
        if (keep != keepStartMenuApplied) {
            PkApiCore.ndsKeepStartMenu(keep)
            keepStartMenuApplied = keep
        }
        val boost = ndsCpuBoost
        if (boost != cpuBoostApplied) {
            ndsCpuBoostSink(boost)
            cpuBoostApplied = boost
        }
        val battleZoom = ndsBattleZoom
        if (battleZoom != battleZoomApplied) {
            ndsBattleZoomSink(battleZoom)
            battleZoomApplied = battleZoom
        }
        val scale = ndsScale.coerceIn(1, 8)
        if (scale != ndsScaleApplied) {
            PkApiCore.ndsSetScale(scale)
            ndsScaleApplied = scale
            dsSoftwareModePending = scale <= 1
            if (scale <= 1) iosurfaceTextures.clear()
        }
        val wildOff = dsWildOff
        if (wildOff != wildOffApplied) {
            ndsWildOffSink(wildOff)
            wildOffApplied = wildOff
        }
        val mode = dsExpShareMode
        val mask = dsExpShareMask
        if (mode != expShareModeApplied || mask != expShareMaskApplied) {
            ndsExpShareSink(mode, mask)
            expShareModeApplied = mode
            expShareMaskApplied = mask
        }
        val hmFree = dsHmFree
        if (hmFree != hmFreeApplied) {
            ndsHmFreeSink(hmFree)
            hmFreeApplied = hmFree
        }
        // (The native mask outlives a game: the first frame of each sends this one's, ALL until its bag is read.)
        val owned = dsHmOwned
        if (owned != hmOwnedApplied) {
            ndsHmOwnedSink(owned)
            hmOwnedApplied = owned
        }
        dsCodePatches.tick(ndsCodeReadSource, ndsCodeWriteSink)
    }

    /** Applies one DS frame's transition-hold + field observation on the emulator thread (internal seam for unit tests). */
    internal fun stepDsFrameStateOnEmuThread(fade: Int, bits: Int) {
        ndsFieldState = bits
        var holdChangedTo: Boolean? = null
        synchronized(ndsTouchLock) {
            if (dsField.stepHold(fade, bits, dsQuickLoads)) {
                val held = dsField.dsHeld
                ndsBottomBuffer.held = held
                holdChangedTo = held
                // Lift pen atomically with dsHeld under ndsTouchLock so UI-thread stylus down cannot race past it.
                if (held) ndsTouchSink(false, 0, 0)
            }
        }
        holdChangedTo?.let { ndsTaps.setHeld(it) }
        dsField.observeField(bits, dsBattleMenuFloats)
    }

    internal fun tickNdsTapsOnEmuThread() {
        if (!dsField.dsHeld) ndsTaps.tick()
    }

    internal fun setNdsActiveForTest(on: Boolean) {
        ndsActive = on
        if (on) camera.ndsMode(true)
    }

    /** Production pre-frame EXPAND helper: reconciles camera & native EXPAND state and publishes the viewport window. */
    internal fun computeWideWindowOnEmuThread(
        cameraX: Float,
        cameraY: Float,
        walking: Boolean,
        nowNanos: Long? = null,
    ): WideCamera.Window? {
        applyPendingCameraOnEmuThread()
        reconcileWideOnEmuThread()
        val window = if (expanded && wideSupported) runCatching {
            camera.stickX = cameraX
            camera.stickY = cameraY
            camera.walking = walking
            val scene = if (ndsActive) ndsWideSceneSource() else PkApiCore.wideScene
            val inBattle = if (ndsActive) (PkApiCore.ndsFieldBits and GameField.BATTLE) != 0 else PkApiCore.wideInBattle
            val inMenu = if (ndsActive) (PkApiCore.ndsFieldBits and GameField.MENU) != 0 else PkApiCore.wideInMenu
            if (nowNanos != null) camera.frame(scene, nowNanos, inBattle, inMenu) else camera.frame(scene, inBattle = inBattle, inMenu = inMenu)
        }.getOrElse {
            // Keep this run on the ordinary picture; a settings refresh must not re-enable a failing camera.
            wideTables = 0
            expanded = false
            wideApplied = 0
            ndsPendingWindow = null
            if (ndsActive) {
                ndsWideEnableSink(false)
                ndsWideWindowSink(0, 0, 0, 0)
            } else {
                PkApiCore.configureWide(0)
            }
            notifyPictureChanged()
            null
        } else null
        if (ndsActive) {
            if (window != null) ndsWideWindowSink(window.x, window.y, window.w, window.h)
            else ndsWideWindowSink(0, 0, 0, 0)
        } else {
            if (window != null) PkApiCore.setWideView(window.x, window.y, window.w, window.h)
            else PkApiCore.setWideView(0, 0, 0, 0)
        }
        return window
    }

    /** Records the window of the most recently drawn DS frame (called right after `ndsFrameDrawn`). */
    internal fun recordDrawnDsWindowOnEmuThread(window: WideCamera.Window?) {
        ndsPendingWindow = if (expanded && wideApplied != 0L) window else null
    }

    private fun wrapIosurfaceTexture(surface: COpaquePointer, width: Int, height: Int): MTLTextureProtocol? {
        val dev = renderer?.device ?: return null
        val key = surface.rawValue.toLong()
        val cached = iosurfaceTextures.remove(key)
        if (cached != null && cached.width.toInt() == width && cached.height.toInt() == height) {
            iosurfaceTextures[key] = cached
            return cached
        }
        // A new size means DS RESOLUTION (or the wide window) changed: the native side's three slots are all new
        // IOSurfaces, so textures of another size only keep old surfaces alive. Dropping a cache entry is safe:
        // a frame-buffer slot or a command buffer still drawing it holds its own reference.
        iosurfaceTextures.values.removeAll { it.width.toInt() != width || it.height.toInt() != height }
        while (iosurfaceTextures.size >= IOSURFACE_CACHE_MAX) {
            val oldest = iosurfaceTextures.keys.firstOrNull() ?: break
            iosurfaceTextures.remove(oldest)
        }
        val desc = MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(
            MTLPixelFormatBGRA8Unorm, width.toULong(), height.toULong(), false,
        )
        desc.usage = MTLTextureUsageShaderRead
        val tex = dev.newTextureWithDescriptor(desc, surface.reinterpret(), 0u) ?: return null
        iosurfaceTextures[key] = tex
        return tex
    }

    /** Production DS frame-staging helper: stages ANGLE Metal IOSurface texture when active, else wide/1x CPU RGBA8888. */
    internal fun stageDsFrameOnEmuThread(publishFallback: () -> Boolean = ::publishNativeDsTopFrame): Boolean {
        val activeWindow = if (expanded && wideApplied != 0L) ndsPendingWindow else null
        var staged = false
        var gpuBackpressure = false
        if (PkApiCore.ndsScale > 1) {
            if (PkApiCore.ndsPresented) {
                val acquired = PkApiCore.ndsIosurfaceAcquire(ndsGpuInfo)
                val lw = ndsGpuInfo[2]
                val lh = ndsGpuInfo[3]
                val tw = ndsGpuInfo[4]
                val th = ndsGpuInfo[5]
                if (acquired != null) {
                    if (lw > 0 && lh > 0 && tw > 0 && th > 0) {
                        val tex = wrapIosurfaceTexture(acquired.surface, tw, th)
                        if (tex != null) {
                            val gpuWindow = if (activeWindow != null && activeWindow.w == lw && activeWindow.h == lh) activeWindow else null
                            staged = frameBuffer.publishExternalTexture(
                                tex, logicalW = lw, logicalH = lh, texelW = tw, texelH = th, window = gpuWindow,
                                waitEvent = acquired.sharedEvent, waitValue = acquired.signalValue,
                                onRelease = { PkApiCore.ndsIosurfaceRelease(acquired.token) },
                            )
                            if (staged) {
                                PkApiCore.video()?.let { px ->
                                    frameBuffer.recordCpuSnapshot(px, PkApiCore.videoWidth, PkApiCore.videoHeight)
                                }
                            } else {
                                PkApiCore.ndsIosurfaceRelease(acquired.token)
                            }
                        } else {
                            // Persistent Metal/IOSurface wrap failure: fall back to 1x software 3D.
                            PkApiCore.ndsIosurfaceRelease(acquired.token)
                            PkApiCore.ndsGpuDisable()
                            iosurfaceTextures.clear()
                            ndsScaleApplied = 1
                            dsSoftwareModePending = false
                        }
                    } else {
                        PkApiCore.ndsIosurfaceRelease(acquired.token)
                    }
                }
            } else {
                // Full-ring backpressure while GPU mode is healthy: preserve the last valid top GPU picture.
                gpuBackpressure = true
            }
        }
        if (!staged && !gpuBackpressure) {
            var stagedWide = false
            if (activeWindow != null && activeWindow.w > 0 && activeWindow.h > 0) {
                val need = activeWindow.w * activeWindow.h
                if (ndsWidePixels.size < need) ndsWidePixels = IntArray(need)
                if (ndsWideDrawSink(ndsWidePixels, activeWindow.x, activeWindow.y, activeWindow.w, activeWindow.h)) {
                    stagedWide = frameBuffer.publishCpuInts(
                        ndsWidePixels,
                        logicalW = activeWindow.w,
                        logicalH = activeWindow.h,
                        texelW = activeWindow.w,
                        texelH = activeWindow.h,
                        window = activeWindow,
                    )
                }
            }
            staged = if (stagedWide) true else publishFallback()
        }
        // The core counts the touch screen's changes: an unchanged count is the picture the buffer already has (unless it
        // was cleared since), so no copy and no hash.
        val bottomChanges = PkApiCore.ndsBottomChanges()
        if (bottomChanges != ndsBottomTaken || ndsBottomBuffer.publishedFrames == 0L) {
            val px = PkApiCore.ndsBottom()
            if (px != null && !ndsBottomBuffer.held) {
                ndsBottomBuffer.publish(px)
                ndsBottomTaken = bottomChanges
            }
        }
        return staged
    }

    private fun publishNativeDsTopFrame(): Boolean {
        val px = PkApiCore.video() ?: return false
        return frameBuffer.publishCpuFrame(
            px,
            logicalW = PkApiCore.videoWidth,
            logicalH = PkApiCore.videoHeight,
            texelW = PkApiCore.videoWidth,
            texelH = PkApiCore.videoHeight,
            window = null,
        )
    }

    internal fun publishDrawableSizeForTest(width: Int, height: Int) = publishDrawableSize(width, height)
    /** Main thread. A new callback gets the current value with the next draw. */
    var onGamePixel: ((Float) -> Unit)? = null
        set(value) {
            field = value
            lastGamePixel = Float.NaN
        }
    private val effectsScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var effectsJob: Job? = null
    var pictureEffects = PictureEffects()
        set(value) {
            if (field == value) return
            field = value
            effectsJob?.cancel()
            effectsJob = effectsScope.launch { renderer?.configureEffects(value) }
        }
    private val audio = GameAudio()
    private val input = GameInput()
    val keyCapture get() = input.capture
    /** Enables DS hardware key bindings (X/Y -> CoreKey.X / CoreKey.Y). Main thread. */
    var dsInput: Boolean
        get() = input.ds
        set(value) { input.ds = value }
    fun reloadBindings() = input.reloadBindings()
    fun releaseManualInput() = input.releaseManualInput()
    fun setPress(bits: Int) = input.setPress(bits)
    fun setHotkeys(model: com.pokedaisy.app.Hotkeys?) = input.setHotkeys(model)
    var onHotkey: (com.pokedaisy.app.Hotkeys.Event) -> Unit
        get() = input.onHotkey
        set(value) { input.onHotkey = value }

    /** Shared camera policy; this adapter only supplies native drawable/input/frame signals. */
    val camera = com.pokedaisy.app.WideCamera()
    // Packed (width << 32) | (height & 0xFFFFFFFFL), published on main and applied on the emu thread.
    private val pendingDrawableSize = atomic(0L)
    private val pendingCameraReset = atomic(false)
    @Volatile private var wideTables = 0L
    val wideSupported: Boolean get() = wideTables != 0L
    @Volatile var onPictureChanged: () -> Unit = {}
    @Volatile var expanded = false
        set(value) {
            if (field == value) return
            field = value
            requestCameraReset()
        }
    var stretch = false
        set(value) { field = value; renderer?.stretch = value }

    private fun requestCameraReset() {
        if (loop.isEmuThread) camera.reset() else pendingCameraReset.value = true
    }

    private fun publishDrawableSize(width: Int, height: Int) {
        pendingDrawableSize.value = (width.toLong() shl 32) or (height.toLong() and 0xFFFF_FFFFL)
    }

    private fun applyPendingCameraOnEmuThread() {
        val packed = pendingDrawableSize.value
        val w = (packed ushr 32).toInt()
        val h = packed.toInt()
        var reset = pendingCameraReset.getAndSet(false)
        if (camera.viewW != w || camera.viewH != h) {
            camera.viewW = w
            camera.viewH = h
            reset = true
        }
        if (reset) camera.reset()
    }

    // Emu-thread-only state.
    private val pacer = FramePacer(lockToRefresh = true)
    private val dsDraw = NdsDrawController()
    private var wideApplied = 0L
    private var rewindFramesEnabled = false
    private var rewindingApplied = false
    private var audioSpeed = -1.0
    private var appliedAudioRate = -1.0
    private var lastAudioFromDsMusic = false
    private var pictureWindow: com.pokedaisy.app.WideCamera.Window? = null
    @Volatile private var continueUncappedFf = false
    @Volatile private var lastVsyncWallTime = 0.0

    private val loop = IosEmulatorLoop(
        onStart = ::startCoreOnEmuThread,
        onStartFailed = ::handleStartFailure,
        onTick = ::runTickOnEmuThread,
        onResumed = ::handleResumedOnEmuThread,
        onStop = ::stopCoreOnEmuThread,
        shouldContinue = {
            continueUncappedFf && active && !uiPaused && !stateChanging &&
                (CACurrentMediaTime() - lastVsyncWallTime) < UNCAPPED_FF_VSYNC_LEASE_SECONDS
        },
    )

    /** Only the shared ROM verifier's table CRC (or [NDS_WIDE_TABLES] for DS) may enable EXPAND. Safe from emu or main thread. */
    fun setExpandedTables(crc: Long) {
        val next = when {
            crc == NDS_WIDE_TABLES -> NDS_WIDE_TABLES
            crc != 0L && PkApiCore.wideKnows(crc) -> crc
            else -> 0L
        }
        wideTables = next
        if (loop.isEmuThread) {
            if (ndsActive || next == NDS_WIDE_TABLES) {
                camera.ndsMode(true)
            } else {
                camera.ndsMode(false)
                camera.frameW = PkApiCore.videoWidth
                camera.frameH = PkApiCore.videoHeight
                camera.reset()
            }
            reconcileWideOnEmuThread()
        } else {
            if (ndsActive || next == NDS_WIDE_TABLES) camera.ndsMode(true)
            requestCameraReset()
            if (loop.isRunning) loop.post { reconcileWideOnEmuThread() }
        }
        notifyPictureChanged()
    }

    private fun notifyPictureChanged() {
        if (NSThread.isMainThread) onPictureChanged()
        else dispatch_async(dispatch_get_main_queue()) { onPictureChanged() }
    }

    private val observers = mutableListOf<NSObjectProtocol>()
    @Volatile private var active = false
    @Volatile private var stateChanging = false
    private var pauseParked = false
    /** True while [pause] holds a live park barrier on the emulator thread (false if [pause] timed out). */
    val isPauseParked: Boolean get() = pauseParked
    private var uiPauseParked = false
    @Volatile private var closed = false
    private val afterCoreStopFired = atomic(false)
    internal var parkTimeoutMs: Long = IosEmulatorLoop.DEFAULT_WAIT_MS
    internal var stopJoinTimeoutMs: Long = IosEmulatorLoop.DEFAULT_WAIT_MS
    internal val audioRingFreed: Boolean get() = audio.ring.isFreed
    private lateinit var gameView: MTKView

    /** The keys the app's on-screen controls hold ([PkApiCore.KEY_A] ...), main thread. */
    var touchKeys: Int
        get() = input.touchKeys
        set(value) {
            input.touchKeys = value
        }

    var touchTurbo: Int
        get() = input.touchTurbo
        set(value) { input.touchTurbo = value }

    var turboLatch: Int
        get() = input.turboLatch
        set(value) { input.turboLatch = value }

    @Volatile private var softResetFrames = 0

    /** Holds A + B + SELECT + START for a few frames so the game resets itself cleanly. */
    fun softReset() { softResetFrames = SOFT_RESET_FRAMES }

    /** SHINY HUNT: whether the game's own soft reset buttons wait (a shiny is out). Asked on the emulator thread. */
    @Volatile var resetHeld: () -> Boolean = { false }
    /** Those buttons were pressed and held back: once a press, emulator thread. */
    @Volatile var onResetHeld: () -> Unit = {}
    private var resetHeldSaid = false

    /** [keys] without START and SELECT while the game's own soft reset buttons are held over a shiny. */
    private fun withoutHeldReset(keys: Int): Int {
        val reset = if (ndsActive) DS_SOFT_RESET_KEYS else SOFT_RESET_KEYS
        if (keys and reset != reset) { resetHeldSaid = false; return keys }
        if (!resetHeld()) return keys
        if (!resetHeldSaid) { resetHeldSaid = true; onResetHeld() }
        return keys and (com.pokedaisy.app.companion.data.CoreKey.START or com.pokedaisy.app.companion.data.CoreKey.SELECT).inv()
    }

    /** The game was asked for a soft reset that would crash it ([BoundlessBlack2.softResetCrashes]), by SOFT RESET or its own
     * buttons: it's restarted from its save instead. Once a press, emulator thread. */
    @Volatile var onResetRestarts: () -> Unit = {}
    private var resetRestartSaid = true   // buttons still held from the press that restarted the game don't restart it again

    /** [keys] without START and SELECT where the game's own soft reset crashes it. */
    private fun withoutCrashingReset(keys: Int): Int {
        if (!ndsActive || keys and DS_SOFT_RESET_KEYS != DS_SOFT_RESET_KEYS ||
            !com.pokedaisy.app.companion.data.BoundlessBlack2.softResetCrashes) {
            if (keys and DS_SOFT_RESET_KEYS != DS_SOFT_RESET_KEYS) resetRestartSaid = false
            return keys
        }
        softResetFrames = 0
        if (!resetRestartSaid) { resetRestartSaid = true; onResetRestarts() }
        return keys and (com.pokedaisy.app.companion.data.CoreKey.START or com.pokedaisy.app.companion.data.CoreKey.SELECT).inv()
    }

    var touchButtonKeys: Set<Int>
        get() = input.touchButtonKeys
        set(value) { input.touchButtonKeys = value }

    /** A modal editor is open: foreground notifications must not start frames underneath it. */
    @Volatile var uiPaused: Boolean = false
        set(value) {
            if (field == value) return
            if (value) {
                revokeRewind()
                if (ndsActive) ndsTouch(false, 0, 0)
            }
            field = value
            input.editorCaptured(value)
            if (value && !uiPauseParked && loop.isRunning) {
                uiPauseParked = loop.park(parkTimeoutMs)
            } else if (!value && uiPauseParked) {
                uiPauseParked = false
                loop.unpark()
            }
        }

    /** A companion window owns manual input while emulation and scripted battle input continue. */
    var companionInputCaptured: Boolean
        get() = input.companionCaptured
        set(value) {
            if (value && !input.companionCaptured) revokeRewind()
            input.companionCaptured = value
        }
    var onCompanionButtons: (Int) -> Unit
        get() = input.onCompanionButtons
        set(value) { input.onCompanionButtons = value }
    var dsBattleMenuCaptured: Boolean
        get() = input.dsBattleMenuCaptured
        set(value) { input.dsBattleMenuCaptured = value }
    var onDsBattleButtons: (Int) -> Unit
        get() = input.onDsBattleButtons
        set(value) { input.onDsBattleButtons = value }
    val controllerButtons: Int get() = input.controllerKeys()
    var overlayMenuInputCaptured: Boolean
        get() = input.overlayMenuCaptured
        set(value) {
            if (value && !input.overlayMenuCaptured) revokeRewind()
            input.overlayMenuCaptured = value
        }
    var quickMenuInputCaptured: Boolean
        get() = input.quickMenuCaptured
        set(value) {
            if (value && !input.quickMenuCaptured) revokeRewind()
            input.quickMenuCaptured = value
        }
    var onCompanionAim: (Float, Float) -> Boolean
        get() = input.onCompanionAim
        set(value) { input.onCompanionAim = value }
    var keyboardInputCaptured: Boolean
        get() = input.keyboardCaptured
        set(value) {
            if (value && !input.keyboardCaptured) revokeRewind()
            input.keyboardCaptured = value
        }

    /** Per-game pace, or zero for unlimited FF (bounded work per display refresh). */
    @Volatile var speed: Double = 1.0
    @Volatile var volume: Float = 1f
    @Volatile var muted: Boolean = false
    @Volatile var steadyClip: SteadyMusicClip? = null
    @Volatile var steadyAwaiting = false
    @Volatile var dsSteadyMusic = false
    @Volatile var dsHoldMusic = false
    @Volatile var dsMusicOk = true
    @Volatile var onMusicPause: (Boolean) -> Unit = {}
    @Volatile var muteAudioAtSpeed: (Double) -> Boolean = { false }
    val audioSilent: Boolean get() = shouldMuteAudio(effectiveSpeed())

    fun clearDsMusic() = audio.clearDsMusic()

    private fun shouldMuteAudio(rate: Double): Boolean {
        if (rewinding || muted || volume == 0f) return true
        if (dsSteadyMusic) return false
        return rate == 0.0 || muteAudioAtSpeed(rate) || audio.hasSteadyMusic ||
            steadyAwaiting && rate > 1.0 || dsHoldMusic && !dsMusicOk
    }

    /** Keeps the rate that ran the frame muted on hold exit while muting immediately on uncapped hold entry. */
    internal fun shouldMuteFrameAudio(runRate: Double, postRate: Double = effectiveSpeed()): Boolean =
        shouldMuteAudio(runRate) || shouldMuteAudio(postRate) || quietPress()

    /** The same diff-ring capacity as Android; configuring it releases any current hold. */
    val rewindHold = RewindHold()
    val canRewind get() = loop.isRunning && active && !ndsActive && !uiPaused && !stateChanging &&
        !input.companionCaptured && !input.overlayMenuCaptured && !input.quickMenuCaptured &&
        !input.keyboardCaptured && !input.capture.active && rewindEnabled && rewindAllowed()

    fun applyRewindHold() = holdRewind(rewindHold.active)

    fun revokeRewind() {
        rewindHold.revoke()
        holdRewind(false)
    }

    @Volatile var rewindEnabled: Boolean = false
        set(value) {
            if (field == value) return
            revokeRewind()
            field = value
        }
    @Volatile private var rewinding = false

    /** Cancel queued battle/field commands on either transport edge. Runs on the emulator thread between frames. */
    @Volatile var beforeRewind: () -> Unit = {}
    @Volatile var rewindAllowed: () -> Boolean = { true }

    private fun updateRewindCapacityOnEmuThread() {
        val enabled = !ndsActive && rewindEnabled && rewindAllowed()
        if (enabled == rewindFramesEnabled) return
        if (!enabled) {
            rewindHold.revoke()
            rewinding = false
        }
        PkApiCore.setRewind(RewindPolicy.capacity(enabled, supported = !ndsActive))
        rewindFramesEnabled = enabled
    }

    private fun reconcileRewindOnEmuThread() {
        updateRewindCapacityOnEmuThread()
        val next = !ndsActive && rewinding && rewindFramesEnabled
        if (next == rewindingApplied) return
        rewindingApplied = next
        camera.reset()
        beforeRewind()
        PkApiCore.setRewinding(next)
        pacer.reset()
        audioSpeed = -1.0
    }

    private fun holdRewind(on: Boolean) {
        val next = on && !ndsActive && rewindEnabled && rewindAllowed()
        if (next == rewinding) return
        rewinding = next
        requestCameraReset()
        if (next) audio.liveMuted = true
    }

    /** Shared battle automation runs once per emulated frame, on every input source (emulator thread). */
    @Volatile var frameKeys: (Int) -> Int = { it }
    @Volatile var frameSpeed: () -> Double = { speed }
    /** Pre-SMART requested speed for DS transition holds (keeps SMART FF speed & audio instead of uncapped/muted). */
    @Volatile var requestedFrameSpeed: () -> Double = { frameSpeed() }
    @Volatile var beforeFrame: (GameSession.FrameWork) -> Unit = {}
    /** May replace input or hold the core while the display loop continues polling (emulator thread). */
    @Volatile var frameGate: ((Int) -> Int?)? = null
    @Volatile var afterFrame: () -> Unit = {}
    @Volatile var holdPicture: () -> Boolean = { false }
    @Volatile var quietPress: () -> Boolean = { false }
    @Volatile var performanceObserver: GamePerformanceObserver? = null
    val performanceSpeed: Float get() = effectiveSpeed().let { if (it == 0.0) Float.POSITIVE_INFINITY else it.toFloat() }

    /** Releases UI/touch controls on main before a state transaction parks the core. */
    @Volatile var beforeStateChange: () -> Unit = {}
    /** Releases core-owned scripted/field actions on the emulator thread at the start of a state transaction. */
    @Volatile var beforeStateTransaction: () -> Unit = {}
    /** Initial open only (emulator thread, before the core opens the ROM): what the native side must know first (a game
     * kit's DS cart), and the slow looks at the file that shouldn't hold the screen (its CRC32). */
    @Volatile var beforeCoreStart: () -> Unit = {}
    /** GBA SLOT: the GBA game in the DS's Slot 2 at the start (null = none), and the one in it (emulator thread). */
    @Volatile var gbaSlot: com.pokedaisy.app.companion.data.save.GbaSlotHost? = null
    private var gbaSlotIn: com.pokedaisy.app.companion.data.save.GbaSlotHost? = null
    private var gbaSlotTick = 0
    /** The DS game changed the GBA game's save, written or not (emulator thread, also as the game closes). */
    @Volatile var onGbaSlotStored: () -> Unit = {}
    /** Initial open only (emulator thread, before the first frame); foreground returns keep the paused core. */
    @Volatile var onCoreStarted: () -> Unit = {}
    /** Runs on the emulator thread right before [PkApiCore.finishSave] and [PkApiCore.stop]. */
    @Volatile var beforeCoreStop: () -> Unit = {}
    /** Runs once on the emulator thread right after [PkApiCore.stop] completes (never called if the core never started). */
    @Volatile var afterCoreStop: () -> Unit = {}
    /** Main thread, after pausing frames/audio while state transactions can still run on the parked emulator thread. */
    @Volatile var beforeSuspend: () -> Boolean = { true }
    @Volatile var onForeground: () -> Unit = {}

    /** Whether a game is opening or running in this controller. */
    val isRunning: Boolean get() = loop.isRunning

    /** True when the caller is executing on this controller's dedicated emulator thread. */
    val isEmuThread: Boolean get() = loop.isEmuThread

    /** Frame phase for effects attached to the native core callback. Held frames never reach afterFrame. */
    val completedFrameWork: GameSession.FrameWork get() = when {
        !loop.isRunning || !active || uiPaused || stateChanging -> GameSession.FrameWork.HELD
        rewinding -> GameSession.FrameWork.REWINDING
        else -> GameSession.FrameWork.ADVANCING
    }
    val playingForward: Boolean get() = completedFrameWork == GameSession.FrameWork.ADVANCING

    /** Queues work to run between frames on the dedicated emulator thread. */
    fun postToEmu(job: () -> Unit): Boolean = loop.post(job)

    /** Runs [block] synchronously on the emulator thread between frames (or inline if already on it). */
    fun <T> runOnEmu(timeoutMs: Long = IosEmulatorLoop.DEFAULT_WAIT_MS, block: () -> T): T? =
        loop.runSync(timeoutMs, block)

    /** Runs [job] on the emulator thread between frames (for CoopEmu); runs inline if no core is running. */
    fun runBetweenFrames(waitMs: Long, job: () -> Unit): Boolean {
        if (!loop.isRunning) {
            job()
            return true
        }
        return loop.runSync(waitMs) { job(); true } == true
    }

    /** Captures a PNG thumbnail on the emulator thread between frames (safe from main while paused or running). */
    fun captureThumbnail(): ByteArray? = if (loop.isRunning) loop.runSync { PkApiCore.stateThumbnail() } else null

    /** Thread-safe copy of the latest staged top/EXPAND RGBA8888 frame for `DsShotBackdrop` (no PixelCopy needed). */
    fun captureTopFrameSnapshot(): IosFrameBuffer.CpuFrameSnapshot? = frameBuffer.snapshotLatestCpuFrame()

    /** Publishes an external GPU texture (future ANGLE IOSurface 2x-8x seam) from the emulator thread. */
    internal fun publishExternalTexture(
        texture: platform.Metal.MTLTextureProtocol,
        logicalW: Int,
        logicalH: Int,
        texelW: Int = texture.width.toInt(),
        texelH: Int = texture.height.toInt(),
        window: com.pokedaisy.app.WideCamera.Window? = null,
    ): Boolean = frameBuffer.publishExternalTexture(texture, logicalW, logicalH, texelW, texelH, window)

    @Volatile internal var lastVsyncSeq: Long = 0L
        private set
    internal val stagedFrameCount: Long get() = frameBuffer.publishedFrames
    internal fun awaitStarted(timeoutMs: Long = IosEmulatorLoop.DEFAULT_WAIT_MS): Boolean = loop.awaitStarted(timeoutMs)
    internal fun awaitVsync(seq: Long = lastVsyncSeq, timeoutMs: Long = IosEmulatorLoop.DEFAULT_WAIT_MS): Boolean =
        loop.awaitVsync(seq, timeoutMs)
    internal fun awaitStopped(timeoutMs: Long = IosEmulatorLoop.DEFAULT_WAIT_MS): Boolean = loop.stopAndJoin(timeoutMs)

    // Kept by the controller: MTKView holds its delegate weakly. The view never draws by itself (paused): the game is
    // ticked and drawn by [renderThread]'s display link, input polled by [inputLink] on main. The delegate's draw is
    // the same two steps at once on the caller's thread, for the unit tests (which turn the display links off).
    private val drawer = object : NSObject(), MTKViewDelegateProtocol {
        override fun drawInMTKView(view: MTKView) {
            pollInputOnMain()
            sizeLayer(view.drawableSize)
            renderFrame(CACurrentMediaTime())
        }

        override fun mtkView(view: MTKView, drawableSizeWillChange: CValue<CGSize>) = sizeLayer(drawableSizeWillChange)
    }

    /**
     * Gives the view's layer its size in pixels. MTKView keeps the size to itself until its own `currentDrawable` is asked
     * for, which never happens here ([draw] takes the layer's drawables): the layer stayed at 0 x 0, had no drawable to
     * give, and every game was a white screen (1.7.2's betas). Main thread.
     */
    private fun sizeLayer(size: CValue<CGSize>) {
        val (w, h) = size.useContents { width to height }
        if (w < 1.0 || h < 1.0) return
        metalLayer?.let { layer ->
            if (layer.drawableSize.useContents { width != w || height != h }) layer.drawableSize = CGSizeMake(w, h)
        }
        publishDrawableSize(w.toInt(), h.toInt())
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        if (!this::gameView.isInitialized) return
        val known = gameView.drawableSize.useContents { width >= 1.0 && height >= 1.0 }
        if (known) return sizeLayer(gameView.drawableSize)
        // Not worked out by MTKView (yet): the view's own size in pixels.
        val scale = gameView.contentScaleFactor
        sizeLayer(gameView.bounds.useContents { CGSizeMake(size.width * scale, size.height * scale) })
    }

    /** Ticks the emulator and draws, off the main thread, on the display's own vsync timestamps. */
    private val renderThread: DisplayLinkThread? = if (gameDisplayLinks) DisplayLinkThread("pokedaisy-render") { renderFrame(it.timestamp) } else null
    private val inputLink: MainDisplayLink? = if (gameDisplayLinks) MainDisplayLink { pollInputOnMain() } else null
    /** One draw at a time (the render thread, or a test's draw on main) over the renderer and its Metal objects. */
    private val renderLock = SynchronizedObject()
    /** The view's layer, read by the render thread without touching the UIView. */
    @Volatile private var metalLayer: CAMetalLayer? = null
    @Volatile private var lastGamePixel = Float.NaN
    /** Reused every draw, under [renderLock]: clears to the game's backdrop colour, then keeps what's drawn. */
    private val renderPass = MTLRenderPassDescriptor.renderPassDescriptor().also {
        it.colorAttachments.objectAtIndexedSubscript(0u).apply {
            loadAction = MTLLoadActionClear
            storeAction = MTLStoreActionStore
            clearColor = cValue<MTLClearColor> {
                red = GameRenderer.CLEAR_RED
                green = GameRenderer.CLEAR_GREEN
                blue = GameRenderer.CLEAR_BLUE
                alpha = 1.0
            }
        }
    }

    /** Whether the game is being ticked and drawn (false while paused, in the background or closed). Main thread. */
    internal var displayRunning: Boolean = false
        private set(value) {
            field = value
            renderThread?.running = value
            inputLink?.running = value
        }

    override fun loadView() {
        val v = MTKView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), device = renderer?.device)
        v.paused = true
        v.enableSetNeedsDisplay = false
        v.clearColor = cValue<MTLClearColor> {
            red = GameRenderer.CLEAR_RED
            green = GameRenderer.CLEAR_GREEN
            blue = GameRenderer.CLEAR_BLUE
            alpha = 1.0
        }
        v.delegate = drawer
        metalLayer = v.layer as? CAMetalLayer
        if (metalLayer == null) NSLog("PokeDaisy: the game view has no Metal layer, the game won't show")
        gameView = v
        view = v
    }

    override fun viewDidLoad() {
        super.viewDidLoad()
        if (renderer == null) NSLog("PokeDaisy: no Metal device, the game won't show")
        active = true
        if (uiPaused && !uiPauseParked) {
            uiPauseParked = loop.park(parkTimeoutMs)
        }
        audio.start()
        renderThread?.start()
        // While a modal editor holds the game ([uiPaused]) the links keep running and each tick returns at once.
        displayRunning = true
        val center = NSNotificationCenter.defaultCenter
        observers += center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
            pause()
        }
        observers += center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
            resume()
        }
        loop.start()
    }

    /** GBA SLOT: a save the DS game changed goes to the GBA game's file, on this thread, so nothing stops the core or takes a
     * state between the two saves. */
    private fun storeGbaSlotOnEmuThread() {
        val slot = gbaSlotIn ?: return
        val chip = PkApiCore.ndsSlot2Save() ?: return
        slot.store(chip)
        runCatching { onGbaSlotStored() }
    }

    private fun startCoreOnEmuThread(): Boolean {
        beforeCoreStart()
        val slotCart = gbaSlot?.open()
        gbaSlotIn = gbaSlot.takeIf { slotCart != null }
        PkApiCore.ndsSetSlot2(slotCart?.rom, slotCart?.save)
        if (!PkApiCore.start(romPath, savePath)) {
            NSLog("PokeDaisy: the game didn't open: %s", romPath)
            return false
        }
        var setupSucceeded = false
        try {
            val isNds = PkApiCore.ndsActive
            ndsActive = isNds
            ndsFieldState = 0
            keepStartMenuApplied = null
            cpuBoostApplied = null
            wildOffApplied = null
            expShareModeApplied = -1
            expShareMaskApplied = -1
            ndsPendingWindow = null
            dsCodePatches.reset()
            synchronized(ndsTouchLock) { dsField.reset() }
            ndsTaps.setHeld(false)
            ndsTaps.cancel()
            ndsBottomBuffer.clear()
            if (isNds) {
                dispatch_async(dispatch_get_main_queue()) {
                    if (!closed) input.ds = true
                }
            }
            camera.ndsMode(isNds)
            if (!isNds) {
                camera.frameW = PkApiCore.videoWidth
                camera.frameH = PkApiCore.videoHeight
            }
            wideApplied = 0L
            rewindFramesEnabled = false
            rewindingApplied = false
            audioSpeed = -1.0
            pictureWindow = null
            pacer.fps = if (isNds) FramePacer.NDS_FPS else FramePacer.FPS
            pacer.reset()
            dsDraw.reset()
            applyPendingCameraOnEmuThread()
            updateRewindCapacityOnEmuThread()
            onCoreStarted()
            reconcileWideOnEmuThread()
            if (isNds) syncDsOptionsOnEmuThread()
            setupSucceeded = true
            return true
        } finally {
            if (!setupSucceeded) {
                val stopHook = beforeCoreStop
                if (closed) beforeCoreStop = {}
                runCatching { stopHook() }
                if (ndsActive) {
                    ndsTouch(false, 0, 0)
                    PkApiCore.ndsCheats(IntArray(0), IntArray(0))
                    ndsExpShareSink(0, 0)
                    ndsHmFreeSink(false)
                    ndsWildOffSink(false)
                    ndsWideEnableSink(false)
                    ndsWideWindowSink(0, 0, 0, 0)
                }
                synchronized(ndsTouchLock) { dsField.reset() }
                ndsTaps.setHeld(false)
                ndsTaps.cancel()
                ndsFieldState = 0
                keepStartMenuApplied = null
                cpuBoostApplied = null
                wildOffApplied = null
                expShareModeApplied = -1
                expShareMaskApplied = -1
                hmFreeApplied = null
                ndsPendingWindow = null
                dsCodePatches.reset()
                ndsBottomBuffer.clear()
                ndsActive = false
                runCatching { PkApiCore.stop() }
                wideApplied = 0L
                rewindFramesEnabled = false
                rewindingApplied = false
                pictureWindow = null
                dsDraw.reset()
                runAfterCoreStopOnce()
            }
        }
    }

    private fun runAfterCoreStopOnce() {
        if (!afterCoreStopFired.compareAndSet(false, true)) return
        val hook = afterCoreStop
        afterCoreStop = {}
        runCatching { hook() }
    }

    private fun handleStartFailure() {
        if (closed) {
            beforeCoreStop = {}
            afterCoreStop = {}
            audio.release()
        }
        dispatch_async(dispatch_get_main_queue()) {
            active = false
            displayRunning = false
            audio.stop()
            if (closed) audio.release() else onFailed?.invoke()
        }
    }

    private fun handleResumedOnEmuThread() {
        continueUncappedFf = false
        pacer.reset()
        dsDraw.reset()
        audioSpeed = -1.0
    }

    private fun stopCoreOnEmuThread() {
        val stopHook = beforeCoreStop
        if (closed) beforeCoreStop = {}
        runCatching { stopHook() }
        if (ndsActive) {
            ndsTouch(false, 0, 0)
            PkApiCore.ndsCheats(IntArray(0), IntArray(0))
            ndsExpShareSink(0, 0)
            ndsHmFreeSink(false)
            ndsWildOffSink(false)
            ndsWideEnableSink(false)
            ndsWideWindowSink(0, 0, 0, 0)
        }
        synchronized(ndsTouchLock) { dsField.reset() }
        ndsTaps.setHeld(false)
        ndsTaps.cancel()
        ndsFieldState = 0
        keepStartMenuApplied = null
        cpuBoostApplied = null
        ndsScaleApplied = 1
        dsSoftwareModePending = false
        wildOffApplied = null
        expShareModeApplied = -1
        expShareMaskApplied = -1
        hmFreeApplied = null
        ndsPendingWindow = null
        dsCodePatches.reset()
        frameBuffer.clearReady()
        ndsBottomBuffer.clear()
        PkApiCore.finishSave(FINISH_SAVE_FRAMES)
        storeGbaSlotOnEmuThread()
        PkApiCore.stop()
        iosurfaceTextures.clear()
        ndsActive = false
        wideApplied = 0L
        rewindFramesEnabled = false
        rewindingApplied = false
        pictureWindow = null
        dsDraw.reset()
        runAfterCoreStopOnce()
        if (closed) audio.release()
    }

    private fun reconcileWideOnEmuThread() {
        val wanted = if (expanded) wideTables else 0L
        if (wanted == wideApplied) return
        wideApplied = wanted
        camera.reset()
        pictureWindow = null
        ndsPendingWindow = null
        if (ndsActive) {
            ndsWideEnableSink(wanted != 0L)
            if (wanted == 0L) ndsWideWindowSink(0, 0, 0, 0)
        } else {
            PkApiCore.configureWide(wanted)
        }
    }

    /** Stops running (the app went to the background, or the shell asks); the game stays open on the parked emu thread. */
    fun pause(): Boolean {
        if (!loop.isRunning || !active) return true
        displayRunning = false
        input.capture.cancel()
        input.backgroundCaptured(true)
        if (ndsActive) ndsTouch(false, 0, 0)
        active = false
        revokeRewind()
        onMusicPause(true)
        if (!pauseParked) {
            pauseParked = loop.park(parkTimeoutMs)
        }
        audio.stop()
        return beforeSuspend()
    }

    /** Runs again after [pause]. */
    fun resume() {
        if (!loop.isRunning || uiPaused) return
        input.backgroundCaptured(false)
        onForeground()
        onMusicPause(false)
        active = true
        audio.start()
        if (pauseParked) {
            pauseParked = false
            loop.unpark()
        }
        if (this::gameView.isInitialized) displayRunning = true
    }

    /** Serializes [operation] on the emulator thread between frames; no frames or queued sound cross a state operation. */
    fun withState(operation: () -> Boolean): Boolean {
        if (!loop.isRunning) return false
        if (loop.isEmuThread) {
            return executeStateTransactionOnEmuThread(operation)
        }
        stateChanging = true
        var parked = false
        var stoppedAudio = false
        return try {
            beforeStateChange()
            input.clearTouch()
            parked = loop.park(parkTimeoutMs)
            if (!parked) return false
            audio.stop()
            stoppedAudio = true
            loop.runSync { executeStateTransactionOnEmuThread(operation) } ?: false
        } finally {
            try {
                stateChanging = false
                requestCameraReset()
                if (stoppedAudio && active && !uiPaused && loop.isRunning) audio.start()
            } finally {
                if (parked) loop.unpark()
            }
        }
    }

    private fun executeStateTransactionOnEmuThread(operation: () -> Boolean): Boolean {
        val previous = stateChanging
        stateChanging = true
        return try {
            beforeStateTransaction()
            synchronized(ndsTouchLock) {
                dsField.endHold()
                ndsBottomBuffer.held = false
            }
            ndsTaps.setHeld(false)
            ndsTaps.cancel()
            PkApiCore.setKeys(0)
            if (ndsActive) ndsTouch(false, 0, 0)
            val finished = PkApiCore.finishSave(600) < 600
            storeGbaSlotOnEmuThread()
            if (finished) operation() else false
        } finally {
            stateChanging = previous
            camera.reset()
            pacer.reset()
            dsDraw.reset()
            keepStartMenuApplied = null
            cpuBoostApplied = null
            wildOffApplied = null
            expShareModeApplied = -1
            expShareMaskApplied = -1
            ndsPendingWindow = null
            audioSpeed = -1.0
            pictureWindow = null
        }
    }

    /** Writes the game's save and closes it; the controller then shows nothing. */
    fun close() {
        if (closed) return
        closed = true
        displayRunning = false
        effectsScope.cancel()
        observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
        observers.clear()
        if (loop.isRunning) {
            pause()
        }
        audio.stop()
        val joined = loop.stopAndJoin(stopJoinTimeoutMs)
        if (joined) {
            audio.release()
            frameBuffer.clearReady()
        }
        // The render thread finishes its tick and ends before the renderer it draws with is cleared.
        if (renderThread?.close() == false) NSLog("PokeDaisy: the render thread didn't stop in time")
        inputLink?.close()
        synchronized(renderLock) {
            frameBuffer.clearPresented()
            renderer?.clearFrame()
        }
        synchronized(ndsTouchLock) { dsField.reset() }
        ndsTaps.setHeld(false)
        ndsTaps.cancel()
        ndsFieldState = 0
        keepStartMenuApplied = null
        ndsBottomBuffer.clear()
        pauseParked = false
        uiPauseParked = false
        active = false
        input.dsBattleMenuCaptured = false
        input.onDsBattleButtons = {}
        onGamePixel = null
        onPictureChanged = {}
        onHotkey = {}
        beforeRewind = {}
        beforeFrame = {}
        frameGate = null
        onForeground = {}
        rewindAllowed = { true }
        afterFrame = {}
        onMusicPause = {}
        steadyClip = null
        dsSteadyMusic = false
        dsHoldMusic = false
        dsMusicOk = true
        lastAudioFromDsMusic = false
        audio.clearDsMusic()
        performanceObserver = null
        beforeStateChange = {}
        beforeStateTransaction = {}
        beforeCoreStart = {}
        onCoreStarted = {}
        if (joined) {
            beforeCoreStop = {}
            afterCoreStop = {}
        }
        beforeSuspend = { true }
        onDsSoftwareModeApplied = null
    }

    /**
     * Main thread, once per display refresh: input polling (GameController and the key capture touch UIKit).
     * Capture stays responsive at low speeds, and FF batches avoid repeated GameController queries. A controller action
     * can close / restart the game or open the editor here. The emulator thread reads it through [GameInput.snapshot].
     */
    private fun pollInputOnMain() {
        if (!loop.isRunning || !active || uiPaused) return
        input.poll()
        if (!loop.isRunning || !active || uiPaused) return
        if (rewindHold.active && !canRewind) revokeRewind()
    }

    /**
     * The render thread (a test's draw: main), once per display refresh: vsync signaling, then the newest staged frame
     * uploaded and drawn into the view's layer (skipped when nothing changed). Never runs emulator frames or touches
     * `PkApiCore` directly, and never waits for the main thread. [vsyncTime] is the display link's own timestamp, so a
     * busy main thread can't skew [FramePacer].
     */
    private fun renderFrame(vsyncTime: Double): Unit = synchronized(renderLock) {
        if (!loop.isRunning || !active || uiPaused || closed) return@synchronized
        if (renderThread?.running == false) return@synchronized
        val layer = metalLayer
        var drawableW = 0.0
        var drawableH = 0.0
        layer?.drawableSize?.useContents {
            drawableW = width
            drawableH = height
        }
        if (drawableW > 0.0 && drawableH > 0.0) publishDrawableSize(drawableW.toInt(), drawableH.toInt())
        // The uncapped FF lease runs on the wall clock: the link's timestamp is the last vsync, already behind.
        lastVsyncWallTime = CACurrentMediaTime()
        lastVsyncSeq = loop.signalVsync(vsyncTime)
        val r = renderer
        val newPicture = r?.let { frameBuffer.presentInto(it) } == true
        val submitted = if (layer != null && r != null && (newPicture || r.needsDraw(drawableW, drawableH))) {
            draw(layer, r)
        } else {
            false
        }
        performanceObserver?.refresh(newPicture && submitted)
    }

    /** Hands a changed game pixel size to [onGamePixel] on main (it feeds Compose state). */
    private fun publishGamePixel(value: Float) {
        if (value == lastGamePixel) return
        lastGamePixel = value
        if (NSThread.isMainThread) {
            onGamePixel?.invoke(value)
        } else {
            dispatch_async(dispatch_get_main_queue()) { if (!closed) onGamePixel?.invoke(value) }
        }
    }

    /** Emulator thread: runs the frames due for one display refresh and stages the final completed frame. */
    private fun runTickOnEmuThread(now: Double, shouldYield: () -> Boolean) {
        if (!loop.isRunning || !active || uiPaused || shouldYield()) return
        applyPendingCameraOnEmuThread()
        reconcileRewindOnEmuThread()
        reconcileWideOnEmuThread()
        val rate = effectiveSpeed()
        if (rate != audioSpeed) {
            pacer.reset()
            // Fewer samples per emulated frame give pitched, sped-up sound at the device's fixed 48 kHz.
            // Uncapped FF (rate == 0.0) is muted, so keep 1x output instead of upsampling 4x into the ring.
            // melonDS's internal SPU ring holds 2048 stereo frames per frame, so cap DS slow-mo at 0.5x (96 kHz).
            val targetRate = when {
                rate == 0.0 -> PkApiCore.SAMPLE_RATE.toDouble()
                ndsActive -> PkApiCore.SAMPLE_RATE / rate.coerceAtLeast(MIN_DS_SPEED)
                else -> PkApiCore.SAMPLE_RATE / rate.coerceAtLeast(0.25)
            }
            PkApiCore.setAudioRate(targetRate)
            audioSpeed = rate
        }
        val frames = if (rate == 0.0) 64 else pacer.framesAt(now, rate)
        if (rate == 1.0) {
            // 1x runs a frame per display frame (FramePacer's lock): its sound is stretched to last exactly that long.
            val frameHz = pacer.lockedFrameHz
            val audioRate = if (frameHz > 0.0) {
                AudioRateControl.rate(PkApiCore.SAMPLE_RATE.toDouble(), pacer.fps, frameHz, audio.ring.available, AUDIO_TARGET_FRAMES)
            } else PkApiCore.SAMPLE_RATE.toDouble()
            if (audioRate != appliedAudioRate) {
                PkApiCore.setAudioRate(audioRate)
                appliedAudioRate = audioRate
            }
        } else appliedAudioRate = -1.0
        val tickStarted = CACurrentMediaTime()
        val performance = performanceObserver
        var ran = false
        var drewNdsFrame = false
        for (frame in 0 until frames) {
            if (shouldYield() || !active || uiPaused) break
            if (rate == 0.0 && ran && CACurrentMediaTime() - tickStarted >= UNCAPPED_FF_BUDGET_SECONDS) break
            reconcileRewindOnEmuThread()
            reconcileWideOnEmuThread()
            val workStarted = if (performance != null) CACurrentMediaTime() else 0.0
            val snapshot = input.snapshot()
            val gate = frameGate
            val held = if (gate == null) {
                beforeFrame(if (rewindingApplied) GameSession.FrameWork.REWINDING else GameSession.FrameWork.ADVANCING)
                input.keys()
            } else {
                val allowed = gate(input.keys())
                // Do not retain frames from a linked battle or a story-locked save in the rewind ring.
                updateRewindCapacityOnEmuThread()
                if (allowed == null) {
                    beforeFrame(GameSession.FrameWork.HELD)
                    break
                }
                beforeFrame(if (rewindingApplied) GameSession.FrameWork.REWINDING else GameSession.FrameWork.ADVANCING)
                allowed
            }
            if (shouldYield() || !active || uiPaused) break
            if (ndsActive) {
                tickNdsTapsOnEmuThread()
                syncDsOptionsOnEmuThread()
            }
            val suppressed = rewindingApplied || (ndsActive && dsField.dsHeld)
            val keys = if (suppressed) {
                0
            } else {
                val reset = if (softResetFrames > 0) { softResetFrames--; if (ndsActive) DS_SOFT_RESET_KEYS else SOFT_RESET_KEYS } else 0
                withoutCrashingReset(if (reset != 0) frameKeys(held) or reset else withoutHeldReset(frameKeys(held)))
            }
            if (shouldYield() || !active || uiPaused) break
            val window = computeWideWindowOnEmuThread(
                cameraX = snapshot.cameraX,
                cameraY = snapshot.cameraY,
                walking = held and 0xF0 != 0,
            )
            if (!ndsActive) {
                // Capped FF draws its final frame; uncapped FF always draws one even if its time budget expires early.
                PkApiCore.setWideDraw(frame == frames - 1 || rate == 0.0 && frame == 0)
            }
            val ndsPlan = if (ndsActive) {
                if (dsField.dsHeld) {
                    val n = dsField.hold.frames + 1
                    dsDraw.reset()
                    NdsDrawController.Plan(
                        draw = n % DsTransitionHold.DRAW_EVERY == 0,
                        drawNext = (n + 1) % DsTransitionHold.DRAW_EVERY == 0,
                        timed = false,
                    ).also { PkApiCore.ndsSetDraw(it.draw, it.drawNext) }
                } else {
                    dsDraw.plan(rate, frame, frames, drewNdsFrame).also {
                        PkApiCore.ndsSetDraw(it.draw, it.drawNext)
                    }
                }
            } else null
            PkApiCore.setKeys(keys)
            val coreStart = if (ndsPlan?.timed == true) CACurrentMediaTime() else 0.0
            PkApiCore.runFrame()
            if (gbaSlotIn != null && ++gbaSlotTick >= 30) {
                gbaSlotTick = 0
                storeGbaSlotOnEmuThread()
            }
            if (ndsActive && dsSoftwareModePending && PkApiCore.ndsScale <= 1) {
                dsSoftwareModePending = false
                if (ndsScale <= 1) onDsSoftwareModeApplied?.invoke()
            }
            val frameDrawn = ndsActive && PkApiCore.ndsFrameDrawn
            if (ndsActive) {
                stepDsFrameStateOnEmuThread(PkApiCore.ndsFade, PkApiCore.ndsFieldBits)
            }
            if (ndsPlan != null) {
                dsDraw.complete(ndsPlan, (coreStart * 1e9).toLong(), ((CACurrentMediaTime() - coreStart) * 1e9).toLong(), frameDrawn)
            }
            if (frameDrawn) {
                drewNdsFrame = true
                recordDrawnDsWindowOnEmuThread(window)
            }
            if (!ndsActive) {
                if (!PkApiCore.wideSkipped) pictureWindow = window.takeIf { PkApiCore.wideWidth > 0 }
                if (wideTables != 0L && PkApiCore.wideFault != 0) {
                    wideTables = 0; expanded = false; wideApplied = 0; pictureWindow = null; notifyPictureChanged()
                }
            }
            afterFrame()
            val postRate = effectiveSpeed()
            audio.volume = if (muted) 0f else volume
            audio.steadyClip(steadyClip.takeUnless { rewindingApplied })
            val dsMusicActive = dsSteadyMusic && !rewindingApplied && !muted && volume > 0f
            if (dsMusicActive != lastAudioFromDsMusic) {
                lastAudioFromDsMusic = dsMusicActive
                audio.ring.requestDiscard()
                if (!dsMusicActive) audio.clearDsMusic()
            }
            val mutedFrame = if (dsMusicActive) false else shouldMuteFrameAudio(rate, postRate)
            audio.liveMuted = mutedFrame
            if (dsMusicActive) {
                audio.push(discard = true)
                audio.pushDsMusic()
            } else {
                audio.push(discard = mutedFrame)
            }
            performance?.frame(((CACurrentMediaTime() - workStarted) * 1e9).toLong())
            ran = true
            // A menu may open on the first uncapped frame. Do not spend the remaining fast batch inside it.
            if (postRate != rate) break
        }
        if (ran && (!ndsActive || drewNdsFrame) && (rewindingApplied || (!holdPicture() && (!ndsActive || !dsField.dsHeld)))) {
            stageFrameOnEmuThread()
        }
        continueUncappedFf = ran && rate == 0.0 && effectiveSpeed() == 0.0 && !shouldYield() && active && !uiPaused && !stateChanging
    }

    private fun stageFrameOnEmuThread() {
        if (ndsActive) {
            stageDsFrameOnEmuThread()
            return
        }
        val activeWindow = if (expanded) pictureWindow?.takeIf {
            PkApiCore.wideWidth == it.w && PkApiCore.wideHeight == it.h
        } else null
        val px = (if (activeWindow != null) PkApiCore.wideVideo() else PkApiCore.video()) ?: return
        val w = activeWindow?.w ?: PkApiCore.videoWidth
        val h = activeWindow?.h ?: PkApiCore.videoHeight
        frameBuffer.publishCpuFrame(px, logicalW = w, logicalH = h, texelW = w, texelH = h, window = activeWindow)
    }

    internal fun effectiveSpeed(): Double {
        if (rewinding) return 1.0
        if (ndsActive && dsField.dsHeld) {
            // Match Android EmulatorEngine: use pre-SMART requested speed so SMART FF keeps its speed & music while held.
            // Never flat out at 1x: the game's song ran ahead behind the held pictures and the music jumped on every menu.
            val req = requestedFrameSpeed().takeIf { it.isFinite() && it in 0.0..64.0 } ?: 1.0
            return if (req == 0.0 || req > 1.0) req else req.coerceAtLeast(MIN_DS_SPEED)
        }
        val raw = frameSpeed().takeIf { it.isFinite() && it in 0.0..64.0 } ?: 1.0
        return if (ndsActive && raw > 0.0 && raw < MIN_DS_SPEED) MIN_DS_SPEED else raw
    }

    /** Draws in a row the layer had nothing to draw into; under [renderLock]. */
    private var missedDrawables = 0

    /** A game running with no picture shows nothing else in a bug report: one line once it's lasted a second. */
    private fun noteNoDrawable(layer: CAMetalLayer) {
        if (++missedDrawables != MISSED_DRAWABLES_LOGGED) return
        val size = layer.drawableSize.useContents { "${width.toInt()}x${height.toInt()}" }
        Logs.w("!! the game's picture can't be shown: no drawable $missedDrawables times in a row, layer $size, device ${layer.device != null}", tag = "pokedaisy/diag")
    }

    private fun draw(layer: CAMetalLayer, renderer: GameRenderer): Boolean {
        val buffer = queue?.commandBuffer() ?: return false
        val drawable = layer.nextDrawable()
        if (drawable == null) {
            noteNoDrawable(layer)
            return false
        }
        missedDrawables = 0
        // QuartzCore only forward-declares Metal's texture protocol; the object is the real one.
        val target = (drawable.texture as Any) as MTLTextureProtocol
        val width = target.width.toDouble()
        val height = target.height.toDouble()
        val pass = renderPass
        val attachment = pass.colorAttachments.objectAtIndexedSubscript(0u)
        attachment.texture = target
        val releaseDraw = renderer.retainExternalForDraw()
        renderer.encodeExternalWait(buffer)
        renderer.prepare(buffer, width, height)
        publishGamePixel(renderer.gamePixelHeight(width, height))
        val encoder = buffer.renderCommandEncoderWithDescriptor(pass)
        // The descriptor is kept for the next draw, but not the drawable's texture (it goes back to the layer's pool).
        attachment.texture = null
        if (encoder == null) {
            releaseDraw?.invoke()
            return false
        }
        renderer.encode(encoder, width, height)
        encoder.endEncoding()
        buffer.presentDrawable(drawable)
        if (releaseDraw != null) {
            buffer.addCompletedHandler { _ -> releaseDraw() }
        }
        buffer.commit()
        renderer.markInFlight(buffer)
        return true
    }
}

/** Draws in a row without a drawable before it's logged (a second at 60 Hz). */
private const val MISSED_DRAWABLES_LOGGED = 60

/** Minimum slow-motion speed for DS: melonDS's 2048-frame SPU buffer caps clean resampling at 96 kHz (0.5x). */
internal const val MIN_DS_SPEED = 0.5

/** Stereo frames the 1x sound keeps queued (~33 ms): two game frames' worth, over the device's 10 ms reads. */
private const val AUDIO_TARGET_FRAMES = 1600

/**
 * Decides DS frame-skip draw hints per frame and feeds native [PkApiCore.ndsFrameDrawn] timings back to [DsFrameSkip].
 * At 1x, [dsSkip] stays active across multi-frame catch-up batches (matching Android EmulatorEngine) instead of
 * resetting when a slow frame pushes [FramePacer] to request >= 2 catch-up frames.
 */
internal class NdsDrawController(val dsSkip: DsFrameSkip = DsFrameSkip()) {
    data class Plan(val draw: Boolean, val drawNext: Boolean, val timed: Boolean)

    fun plan(rate: Double, frame: Int, frames: Int, drewNdsFrame: Boolean): Plan {
        if (rate == 1.0) {
            val (draw, drawNext) = dsSkip.plan()
            return Plan(draw = draw, drawNext = drawNext, timed = true)
        }
        dsSkip.reset()
        return if (rate == 0.0) {
            Plan(draw = !drewNdsFrame, drawNext = false, timed = false)
        } else {
            val draw = frame == frames - 1
            val drawNext = frames == 1 || frame == frames - 2 || (rate < 2.0 && frame == frames - 1)
            Plan(draw = draw, drawNext = drawNext, timed = false)
        }
    }

    fun complete(plan: Plan, startNanos: Long, coreNanos: Long, actuallyDrawn: Boolean) {
        if (plan.timed) {
            dsSkip.frameDone(startNanos, coreNanos, actuallyDrawn)
        }
    }

    fun reset() = dsSkip.reset()
}

/**
 * Manages Gen 4 DS code patches ([DsInstantText] and [DsReusableTms]) on the emulator thread, matching Android
 * `EmulatorEngine.dsTextTick()` while also applying immediately on setting toggles and state loads.
 */
internal class DsCodePatches {
    @Volatile var instantText: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            requestSync(stateLoaded = false)
        }

    @Volatile var reusableTms: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            requestSync(stateLoaded = false)
        }

    private val syncDue = atomic(false)
    private val arm9Ready = atomic(false)
    private val reconcileLoadedState = atomic(false)
    @Volatile private var textFound: DsInstantText.Found? = null
    @Volatile private var tmsFound: DsReusableTms.Found? = null
    private var textTries = 0
    private var tmsTries = 0
    private var frames = 0

    fun requestSync(stateLoaded: Boolean) {
        if (stateLoaded) {
            arm9Ready.value = true
            reconcileLoadedState.value = true
        }
        syncDue.value = true
    }

    fun reset() {
        textFound = null
        tmsFound = null
        textTries = 0
        tmsTries = 0
        frames = 0
        arm9Ready.value = false
        reconcileLoadedState.value = false
        syncDue.value = false
    }

    fun tick(read: (Long, Int) -> ByteArray, write: (Long, ByteArray) -> Boolean) {
        frames++
        val forced = syncDue.getAndSet(false)
        val loaded = reconcileLoadedState.getAndSet(false)
        if (!forced && !loaded && frames % PERIOD_FRAMES != 0) return
        val canScan = arm9Ready.value || frames >= BOOT_SETTLE_FRAMES

        val tms = tmsFound ?: run {
            if (canScan && (loaded || (reusableTms && tmsTries < MAX_TRIES))) {
                if (reusableTms) tmsTries++
                DsReusableTms.find(read)?.also { tmsFound = it }
            } else null
        }
        if (tms != null) {
            runCatching { DsReusableTms.sync(tms, reusableTms, read, write) }
        }

        val text = textFound ?: run {
            if (canScan && (loaded || (instantText && textTries < MAX_TRIES))) {
                if (instantText) textTries++
                DsInstantText.find(read)?.also { textFound = it }
            } else null
        }
        if (text != null) {
            runCatching { DsInstantText.sync(text, instantText, read, write) }
        }
    }

    companion object {
        const val PERIOD_FRAMES = 30
        const val BOOT_SETTLE_FRAMES = 300
        const val MAX_TRIES = 20
    }
}

private const val IOSURFACE_CACHE_MAX = 4
private const val UNCAPPED_FF_VSYNC_LEASE_SECONDS = 0.05
private const val SOFT_RESET_FRAMES = 8
private const val SOFT_RESET_KEYS =
    com.pokedaisy.app.companion.data.CoreKey.A or
    com.pokedaisy.app.companion.data.CoreKey.B or
    com.pokedaisy.app.companion.data.CoreKey.SELECT or
    com.pokedaisy.app.companion.data.CoreKey.START
/** Gen 4 / 5's soft reset: L + R + SELECT + START. */
private const val DS_SOFT_RESET_KEYS =
    com.pokedaisy.app.companion.data.CoreKey.L or
    com.pokedaisy.app.companion.data.CoreKey.R or
    com.pokedaisy.app.companion.data.CoreKey.SELECT or
    com.pokedaisy.app.companion.data.CoreKey.START
