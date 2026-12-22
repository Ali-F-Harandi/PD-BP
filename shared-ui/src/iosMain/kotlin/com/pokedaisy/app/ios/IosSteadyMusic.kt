@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.FfMusicCache
import com.pokedaisy.app.MusicRenderHost
import com.pokedaisy.app.RenderedGameSound
import com.pokedaisy.app.SongRenderer
import com.pokedaisy.app.SteadyMusic
import com.pokedaisy.app.SteadyMusicSource
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.data.InProcessReader
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.core.openSoundRenderCore
import com.pokedaisy.app.game.GameViewController
import com.pokedaisy.app.game.steadyClockMillis
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDomainMask
import kotlin.concurrent.Volatile

/** Native DS STEADY music hooks (`pk_nds_music.h`), injectable for simulator unit tests. Emu thread only. */
internal interface DsSteadyMusicBackend {
    fun bgm(): Int
    fun bgmState(): Int
    fun start(): Boolean
    fun fadeOut(frames: Int)
    fun stop()
}

internal object PkApiDsSteadyMusicBackend : DsSteadyMusicBackend {
    override fun bgm(): Int = PkApiCore.ndsBgm
    override fun bgmState(): Int = PkApiCore.ndsBgmState
    override fun start(): Boolean = PkApiCore.ndsMusicStart()
    override fun fadeOut(frames: Int) = PkApiCore.ndsMusicFadeOut(frames)
    override fun stop() = PkApiCore.ndsMusicStop()
}

/**
 * DS STEADY FF music state machine (parity with Android `EmulatorEngine.musicStep`):
 * manages the secondary ARM7-only melonDS copy, BGM ID / settle sync, fade-outs,
 * flat-out menu hold music, and failure fallback to SPED-UP. Emu thread only.
 */
internal class DsSteadyMusic(
    private val backend: DsSteadyMusicBackend = PkApiDsSteadyMusicBackend,
    private val onClearBuffer: () -> Unit = {},
    private val log: (String) -> Unit = Logs::i,
) {
    var playing: Boolean = false
        private set
    var ok: Boolean = true
        private set
    var holdMusic: Boolean = false
        private set

    private var bgm: Int = -1
    private var wait: Int = -1
    private var state: Int = -1
    private var stateSeen: Int = -1
    private var stateFrames: Int = 0
    private val resetPending = atomic(false)

    fun step(mode: FfMusicMode, wantsFf: Boolean, dsHeldFast: Boolean) {
        if (resetPending.compareAndSet(true, false)) invalidateOnEmuThread()
        holdMusic = dsHeldFast && !wantsFf
        val dsBgm = if (ok && (mode == FfMusicMode.STEADY && wantsFf || holdMusic)) backend.bgm() else -1
        if (dsBgm >= 0) {
            val bgmState = backend.bgmState()
            if (bgmState != stateSeen) {
                stateSeen = bgmState
                stateFrames = 0
            } else {
                stateFrames++
            }
            val settled = bgmState >= 0 && stateFrames >= SETTLE_FRAMES
            if (!playing && wait < 0) {
                wait = SETTLE_FRAMES
            } else if (playing && dsBgm != bgm) {
                if (dsBgm == 0) backend.fadeOut(FADE_FRAMES) else wait = 0
            } else if (playing && wait < 0 && settled && bgmState != state) {
                if ((bgmState and 0xFFFF) == 0) backend.fadeOut(FADE_FRAMES)
                else wait = SETTLE_FRAMES
                state = bgmState
            }
            bgm = dsBgm
            if (wait >= 0 && ++wait > SETTLE_FRAMES && (settled || wait > MAX_WAIT_FRAMES)) {
                wait = -1
                state = bgmState
                onClearBuffer()
                playing = backend.start()
                if (playing) {
                    log("FF music: DS copy playing song $dsBgm")
                } else {
                    ok = false
                    log("FF music: the DS music copy didn't start; SPED-UP for this run")
                }
            }
        } else {
            if (playing) {
                backend.stop()
                onClearBuffer()
            }
            playing = false
            bgm = -1
            wait = -1
            state = -1
            stateSeen = -1
            stateFrames = 0
        }
    }

    /** Safe to call from any thread (e.g. Main close); consumed on the emu thread before the next [step]. */
    fun requestReset() {
        resetPending.value = true
        onClearBuffer()
    }

    /** Emu thread only (state load, undo-load, teardown): stops any running copy and clears song/settle tracking. */
    fun invalidateOnEmuThread() {
        resetPending.value = false
        if (playing) backend.stop()
        playing = false
        holdMusic = false
        bgm = -1
        wait = -1
        state = -1
        stateSeen = -1
        stateFrames = 0
        onClearBuffer()
    }

    companion object {
        const val SETTLE_FRAMES = 4
        const val MAX_WAIT_FRAMES = 300
        const val FADE_FRAMES = 30
    }
}

/** Retires the worker with its game and supplies iOS storage and the native player's song observations. */
internal class IosSteadyMusic(
    private val game: GameViewController, private val rom: Path, private val crc: String, private val gba: Boolean,
    private val click: RenderedGameSound, private val nds: Boolean = false,
) {
    private class Active(val owner: SteadyMusic, val worker: SongRenderer, val source: SteadyMusicSource)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lock = SynchronizedObject()
    private val initialized = atomic(false)
    private val dsMusic = if (nds) DsSteadyMusic(onClearBuffer = game::clearDsMusic) else null
    @Volatile private var active: Active? = null
    @Volatile private var closed = false
    private val needsClick = gba && !click.hasOwn
    private var pauseStarted: Long? = null

    /** Emulator thread, after each frame. */
    fun frame(mode: FfMusicMode, wantsFf: Boolean, clickOn: Boolean, dsHeldFast: Boolean = false) {
        if (closed) return
        val ds = dsMusic
        if (ds != null) {
            ds.step(mode, wantsFf, dsHeldFast)
            game.dsSteadyMusic = ds.playing
            game.dsHoldMusic = ds.holdMusic
            game.dsMusicOk = ds.ok
            return
        }
        val steady = mode == FfMusicMode.STEADY
        if ((steady || clickOn && needsClick) && initialized.compareAndSet(false, true)) {
            scope.launch {
                val prepared = withContext(Dispatchers.IO) {
                    runCatching { prepare(steady) }.onFailure { Logs.i("FF music: ${it.message}") }.getOrNull()
                }
                if (prepared == null) return@launch
                val started = synchronized(lock) {
                    if (closed) false else {
                        prepared.worker.start()
                        active = prepared
                        true
                    }
                }
                if (!started) prepared.worker.stop()
            }
        }
        val pipe = active ?: return
        val key = if (steady) pipe.source.current(InProcessReader) else null
        val playhead = if (key != null) pipe.source.playhead(InProcessReader) else null
        synchronized(lock) {
            if (closed || active !== pipe) return
            pipe.owner.observe(key, steady, wantsFf, pipe.worker::request, pipe.worker::willRender, playhead)
            game.steadyClip = pipe.owner.clip
            game.steadyAwaiting = pipe.owner.awaitingClip
        }
    }

    /** Main thread, on app resign/become-active. */
    fun pause(paused: Boolean) {
        synchronized(lock) {
            if (closed) return
            val now = steadyClockMillis()
            if (paused) pauseStarted = now else {
                pauseStarted?.let { active?.owner?.holdFor(now - it) }
                pauseStarted = null
            }
        }
    }

    /** Emu thread only (state load / teardown): stops any running DS music copy so a fresh one starts. */
    fun invalidateDsOnEmuThread() {
        val ds = dsMusic ?: return
        ds.invalidateOnEmuThread()
        game.dsSteadyMusic = false
        game.dsHoldMusic = false
    }

    /** Main thread, on game close. */
    fun close() {
        closed = true
        scope.cancel()
        val pipe = synchronized(lock) {
            val current = active
            active = null
            pauseStarted = null
            current
        }
        pipe?.worker?.stop()
        dsMusic?.requestReset()
        game.steadyClip = null
        game.steadyAwaiting = false
        game.dsSteadyMusic = false
        game.dsHoldMusic = false
        game.dsMusicOk = true
    }

    private fun prepare(prefetch: Boolean): Active? {
        val source = SteadyMusicSource.forCartridge(gba) { RomIdentityReader.forPath(rom).sha1() } ?: return null
        val caches = (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String ?: NSTemporaryDirectory()).toPath()
        val cache = FfMusicCache(caches / "PokeDaisy", crc, gameBoy = !gba,
            freeBytes = {
                val metadata = NSFileManager.defaultManager.attributesOfFileSystemForPath(caches.toString(), error = null)
                (metadata?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue ?: 0L
            }, log = Logs::i)
        val host = MusicRenderHost(::openSoundRenderCore, report = { message, error ->
            Logs.i(if (error == null) message else "$message: ${error.message}")
        })
        val worker = source.renderer(rom, crc, cache, host, click = click, prefetch = prefetch)
        return Active(SteadyMusic(cache, ::steadyClockMillis), worker, source)
    }
}
