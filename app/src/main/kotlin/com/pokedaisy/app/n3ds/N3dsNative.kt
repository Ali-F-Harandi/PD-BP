package com.pokedaisy.app.n3ds

import android.util.Log
import android.view.Surface
import com.pokedaisy.app.FeatureFlags
import com.pokedaisy.app.NativePacks
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.N3dsCore

/**
 * The 3DS core (Azahar) through libpk_n3ds.so (n3ds/src/main/cpp/pk_n3ds_jni.cpp), which the n3ds module builds, or the
 * second core, Azahar RF, through libpk_n3ds_rf.so (the n3dsrf module: the same front end against the fork; 3DS CORE,
 * [N3dsCore]). A release build leaves both out of the APK and downloads the one a game needs on its first start
 * ([NativePacks.N3DS] / [NativePacks.N3DS_RF]); a debug build keeps them in. Every use checks [available] first.
 *
 * Both libraries can be loaded in one process, each with its own Azahar, but only one runs a game at a time. Neither
 * exports its JNI functions by name: [use] binds this object's natives to a core's library (its bindAzahar /
 * bindAzaharRf registers them), and the session calls it on its game thread once the game before has shut down.
 */
object N3dsNative {
    @Volatile private var appContext: android.content.Context? = null
    private val loaded = mutableSetOf<N3dsCore>()
    private val failed = mutableMapOf<N3dsCore, String?>()
    /** The core this object's natives go to now; null before the first [use]. */
    @Volatile var bound: N3dsCore? = null
        private set

    /** PokeDaisyApp's context, to find a downloaded library and the chosen core. */
    fun attach(context: android.content.Context) { appContext = context.applicationContext }

    /** A Snapdragon, so an Adreno GPU: the only GPU Azahar RF is made for (its README). */
    fun adrenoGpu(): Boolean {
        val soc = if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MANUFACTURER else ""
        return soc.equals("QTI", ignoreCase = true) || soc.equals("Qualcomm", ignoreCase = true) ||
            android.os.Build.HARDWARE.equals("qcom", ignoreCase = true)
    }

    /** The core the next 3DS game runs on: 3DS CORE where it can run, else Azahar. */
    fun chosen(context: android.content.Context): N3dsCore = Prefs(context).n3dsCore.runs()

    private fun packId(core: N3dsCore) = if (core == N3dsCore.AZAHAR_RF) NativePacks.N3DS_RF else NativePacks.N3DS
    private fun libName(core: N3dsCore) = if (core == N3dsCore.AZAHAR_RF) "pk_n3ds_rf" else "pk_n3ds"

    /** The download this build still needs before 3DS games run on the chosen core (its library isn't in the APK and
     * isn't here yet). */
    fun missingPack(context: android.content.Context, core: N3dsCore = chosen(context)): NativePacks.Pack? {
        if (!FeatureFlags.n3ds()) return null
        val pack = NativePacks.pack(context, packId(core)) ?: return null
        return pack.takeUnless { NativePacks.ready(context, it) }
    }

    /** Whether the chosen core's library is here and loaded (loaded once it is: after a download too). */
    val available: Boolean get() = appContext?.let { load(chosen(it)) } ?: load(N3dsCore.AZAHAR)

    @Synchronized private fun load(core: N3dsCore): Boolean {
        if (core in loaded) return true
        if (!FeatureFlags.n3ds() || (core == N3dsCore.AZAHAR_RF && !FeatureFlags.n3dsRf())) return false
        val ctx = appContext
        val pack = ctx?.let { NativePacks.pack(it, packId(core)) }
        val path = when {
            pack == null -> null // in the APK
            NativePacks.ready(ctx, pack) -> NativePacks.file(ctx, pack).absolutePath
            else -> return false // not downloaded yet
        }
        if (core in failed && failed[core] == path) return false
        val ok = runCatching { if (path == null) System.loadLibrary(libName(core)) else NativePacks.loading(java.io.File(path)) { System.load(path) } }
            .onFailure { failed[core] = path; Log.w("pokedaisy/n3ds", "lib${libName(core)} didn't load", it) }.isSuccess
        if (ok) loaded += core
        return ok
    }

    /**
     * Binds the natives to [core]'s library, loading it first; false when it can't (not downloaded, didn't load). Only
     * with no game running: the session calls it on its game thread after the game before has shut down.
     */
    @Synchronized fun use(core: N3dsCore): Boolean {
        if (bound == core) return true
        if (!load(core)) return false
        val ok = runCatching { if (core == N3dsCore.AZAHAR_RF) bindAzaharRf() else bindAzahar() }
            .onFailure { Log.w("pokedaisy/n3ds", "${core.label} didn't bind", it) }.getOrDefault(false)
        if (ok) {
            bound = core
            Log.i("pokedaisy/n3ds", "3DS core: ${core.label}")
        }
        return ok
    }

    @JvmStatic private external fun bindAzahar(): Boolean
    @JvmStatic private external fun bindAzaharRf(): Boolean

    /** What [probeCart] read off a cart. [status] is Azahar's Loader::ResultStatus: 0 read, 8 encrypted. */
    data class Probe(val status: Int, val programId: Long?, val title: String) {
        val encrypted: Boolean get() = status == STATUS_ENCRYPTED
    }

    /** The cart at [path], read without booting it; null when it isn't a 3DS file Azahar knows, or no core. */
    fun probeCart(path: String): Probe? {
        if (!available) return null
        if (bound == null && !use(appContext?.let(::chosen) ?: N3dsCore.AZAHAR)) return null
        val parts = probe(path)?.split('\t') ?: return null
        return Probe(
            status = parts.getOrNull(0)?.toIntOrNull() ?: return null,
            programId = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toULong(16)?.toLong(),
            title = parts.getOrNull(2).orEmpty(),
        )
    }

    const val STATUS_ENCRYPTED = 8

    /** [run]'s answer when the GPU driver lost the device mid-game (VK_ERROR_DEVICE_LOST): the game ended without a
     * resume state, the app still running (Azahar aborted the process there before 1.7.1-beta.3). */
    const val STATUS_DEVICE_LOST = 100

    /** The 3DS buttons' bits for [setButtons] (Azahar's Settings::NativeButton). */
    object Button {
        const val A = 1 shl 0
        const val B = 1 shl 1
        const val X = 1 shl 2
        const val Y = 1 shl 3
        const val UP = 1 shl 4
        const val DOWN = 1 shl 5
        const val LEFT = 1 shl 6
        const val RIGHT = 1 shl 7
        const val L = 1 shl 8
        const val R = 1 shl 9
        const val START = 1 shl 10
        const val SELECT = 1 shl 11
        const val ZL = 1 shl 14
        const val ZR = 1 shl 15
        const val HOME = 1 shl 16
    }

    /** [touch]'s actions. */
    const val TOUCH_DOWN = 0
    const val TOUCH_MOVE = 1
    const val TOUCH_UP = 2

    @JvmStatic private external fun probe(path: String): String?
    /** Once per process, before anything else: Azahar's user folder ([N3dsSaves.root]). */
    fun init(userDir: String): Boolean {
        N3dsAndroidUtils.root = userDir
        return init(userDir, N3dsAndroidUtils::class.java)
    }
    @JvmStatic private external fun init(userDir: String, utils: Class<*>): Boolean
    /** The main (0) or second (1) surface; null when it goes away. Two at boot = top screen + touch screen apart. */
    @JvmStatic external fun setSurface(which: Int, surface: Surface?)
    /** Boots the cart and runs it on the calling thread until [stop]; Azahar's Core::System::ResultStatus (0 = stopped).
     * [oneSurfaceLayout]: Azahar's Settings::LayoutOption for both screens on the main surface, used when there's no
     * second surface (with one, the top screen goes alone on the main surface). [useSecond]: the session booted with its
     * own second surface; false = the main one alone, whatever an earlier game's session left in the second slot. */
    @JvmStatic external fun run(path: String, oneSurfaceLayout: Int, useSecond: Boolean): Int
    @JvmStatic external fun stop()
    @JvmStatic external fun setPaused(paused: Boolean)
    @JvmStatic external fun setButtons(bits: Int)
    /** The circle pad, -1..1, up positive. */
    @JvmStatic external fun setStick(x: Float, y: Float)
    /** A touch on surface [which] at its pixels; [action] [TOUCH_DOWN] / [TOUCH_MOVE] / [TOUCH_UP]. */
    @JvmStatic external fun touch(which: Int, x: Int, y: Int, action: Int)
    /** Blocking until the game thread has taken / loaded it. */
    @JvmStatic external fun saveState(path: String): Boolean
    @JvmStatic external fun loadState(path: String): Boolean
    /** The 3D picture at [factor] x the 3DS's own resolution (0 = the window's size); from the next boot. */
    @JvmStatic external fun setResolution(factor: Int)
    /** EXPAND: the top screen widened to the main surface's shape while that surface shows it alone (the 3D drawn wider,
     * the 2D kept in the middle: Azahar's video_core/pk_wide.h); BATTLE ZOOM's [zoom] wanted now (1 = the game's own).
     * Any thread, before or during a game. */
    @JvmStatic external fun setWide(expand: Boolean, zoom: Float)
    /** How much wider than 5:3 the top screen is shown now (1 = not widened). */
    @JvmStatic external fun wideFactor(): Float
    /** Whether the next boot swaps in the game's texture pack ([N3dsTexturePack]). */
    @JvmStatic external fun setCustomTextures(on: Boolean)
        /** The game's memory: [ranges] as (address, length) pairs, copied one after another between two frames; null without
     * a game. Blocks for up to a frame: never on the UI thread. */
    @JvmStatic external fun readMemory(ranges: IntArray): ByteArray?
        /** Percent of real time; 0 = flat out. */
    @JvmStatic external fun setSpeed(percent: Int)
    /** The core's own volume slider in thousandths ([n3dsVolume]), 0 while muted. */
    @JvmStatic external fun setVolume(thousandths: Int)
    /** CHEATS: every cheat that's on, its lines joined by newlines (Azahar's engine reads them); empty = none. */
    @JvmStatic external fun setCheats(codes: Array<String>)
    @JvmStatic external fun frames(): Long
    @JvmStatic external fun gameFps(): Double
    /** The top screen of the next frame at [width] x [height], ARGB, top row first; null when there's no frame to take
     * (no game, paused, another one pending). Blocks up to a second: never on the UI thread. */
    @JvmStatic external fun screenshot(width: Int, height: Int, bottom: Boolean = false): IntArray?

    /** Debug builds only: [data] into the game's memory at [address] between two frames. */
    @JvmStatic external fun writeMemory(address: Int, data: ByteArray): Boolean
    /** The names of the modules (CROs) loaded after the static one whose header is at [root]: the game's screens (a
     * Pokemon X field is `DllField`, its party `DllPokeList`). Null without a game; blocks a frame at most. */
    @JvmStatic external fun modules(root: Int): String?
}

/**
 * What [N3dsNative.setVolume] takes for the amplitude [gain] (GameVolume's, already an audio taper): Azahar cubes its
 * slider (DspInterface::OutputCallback), so it gets the cube root. Sent as it was, a GAME VOLUME of 45 played at 0.8%.
 */
internal fun n3dsVolume(gain: Float): Int = Math.round(Math.cbrt(gain.coerceIn(0f, 1f).toDouble()) * 1000).toInt()
