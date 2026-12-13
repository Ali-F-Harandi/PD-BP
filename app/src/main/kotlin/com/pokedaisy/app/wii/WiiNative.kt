package com.pokedaisy.app.wii

import android.util.Log
import android.view.Surface
import com.pokedaisy.app.FeatureFlags

/**
 * The Wii core (Dolphin) through libpk_wii.so (wii/src/main/cpp/pk_wii_jni.cpp), which the wii module builds only with
 * the wii flag (docs/plans/battle-revolution.md). Every use checks [available] first: without the flag the library
 * isn't in the APK at all.
 */
object WiiNative {
    /** Whether the library is built in and loaded. */
    val available: Boolean by lazy {
        FeatureFlags.wii() && runCatching { System.loadLibrary("pk_wii") }
            .onFailure { Log.w("pokedaisy/wii", "libpk_wii didn't load", it) }.isSuccess
    }

    /** What [probeDisc] read off a disc: its game id (RPBE01), platform ([PLATFORM_WII] / [PLATFORM_GAMECUBE]), name. */
    data class Probe(val gameId: String, val platform: Int, val title: String)

    const val PLATFORM_GAMECUBE = 0
    const val PLATFORM_WII = 2

    /** The disc at [path], read without booting it; null when Dolphin can't read it, or no core. */
    fun probeDisc(path: String): Probe? {
        if (!available) return null
        val parts = probe(path)?.split('\t') ?: return null
        return Probe(
            gameId = parts.getOrNull(0) ?: return null,
            platform = parts.getOrNull(1)?.toIntOrNull() ?: return null,
            title = parts.getOrNull(2).orEmpty(),
        )
    }

    /**
     * The Wii Remote's buttons for [setButtons], its own D-pad (held upright: up toward the pointer end). Held sideways
     * the game turns it; [WiiControls] does the turning for the app's keys.
     */
    object Button {
        const val A = 1 shl 0
        const val B = 1 shl 1
        const val ONE = 1 shl 2
        const val TWO = 1 shl 3
        const val PLUS = 1 shl 4
        const val MINUS = 1 shl 5
        const val HOME = 1 shl 6
        const val UP = 1 shl 7
        const val DOWN = 1 shl 8
        const val LEFT = 1 shl 9
        const val RIGHT = 1 shl 10
    }

    @JvmStatic private external fun probe(path: String): String?

    /** A file of the disc's game partition by its path ("menu_face.fsys"), read whole; null when it isn't there or is
     * past [maxBytes]. Works without a running game (its own volume). */
    @JvmStatic external fun readDiscFile(disc: String, file: String, maxBytes: Int): ByteArray?

    /** Once per process, before anything else: Dolphin's user folder (NAND, states) and its Sys folder ([WiiFiles]);
     * [debugLog] sends Dolphin's own log (warnings and up) to logcat. */
    @JvmStatic external fun init(userDir: String, sysDir: String, debugLog: Boolean): Boolean
    /** The surface Dolphin draws into; null when it goes away (the game pauses until one comes back). */
    @JvmStatic external fun setSurface(surface: Surface?)
    /** Boots the disc and runs it on the calling thread until [stop]: 0 after a stop, 1 when it didn't boot. */
    @JvmStatic external fun run(path: String): Int
    @JvmStatic external fun stop()
    @JvmStatic external fun setPaused(paused: Boolean)
    /** [Button] bits held now. */
    @JvmStatic external fun setButtons(bits: Int)
    /** The pointer, -1..1 each way (0, 0 the middle, y up); [on] false takes it off the screen. */
    @JvmStatic external fun setPointer(x: Float, y: Float, on: Boolean)
    /** Percent of real time; 0 = flat out. */
    @JvmStatic external fun setSpeed(percent: Int)
    /** Queued to the game's thread: the state is written / loaded a moment later. */
    @JvmStatic external fun saveState(path: String)
    @JvmStatic external fun loadState(path: String)
    /** VI fields run. */
    @JvmStatic external fun frames(): Long
    /** The game's memory: [ranges] as (address, length) pairs (MEM1 0x80000000, MEM2 0x90000000), copied one after
     * another while it runs; null without a game. */
    @JvmStatic external fun readMemory(ranges: IntArray): ByteArray?
    /** Up to `out.size / 2` stereo frames of the game's sound at [sampleRate]; the frames written. */
    @JvmStatic external fun audio(out: ShortArray): Int
    @JvmStatic external fun sampleRate(): Int
}
