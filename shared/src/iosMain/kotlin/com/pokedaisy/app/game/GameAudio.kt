@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.SteadyMusicClip
import com.pokedaisy.app.core.PkApiCore
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ShortVar
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import platform.AVFAudio.*
import platform.Foundation.NSLog
import kotlin.concurrent.Volatile

/**
 * The game's sound on the device: AVAudioEngine pulls it from [ring] on its own thread, interleaved 16-bit stereo at
 * [PkApiCore.SAMPLE_RATE], which the emulator thread fills after each frame ([push]). Mixed with other apps' sound and
 * quiet with the silent switch, like any game.
 */
class GameAudio {
    /** About 85 ms: room for a few frames' sound while the display's refreshes and the game's frames drift. */
    val ring = AudioRing(4096)
    private val scratch = ShortArray(8192)
    private val dsMusicOut = ShortArray(4096)
    // Emu-thread owned partial-write cursor; cross-thread resets go through dsMusicResetPending.
    private var dsMusicPos = 0
    private var dsMusicLeft = 0
    private val dsMusicResetPending = atomic(false)
    private val lock = SynchronizedObject()
    private var released = false
    private var engine: AVAudioEngine? = null
    private var node: AVAudioSourceNode? = null
    private var liveMixer: AVAudioMixerNode? = null
    private var musicNode: AVAudioPlayerNode? = null
    @Volatile private var music: SteadyClipPlayback? = null
    @Volatile private var lastSteadyClip: SteadyMusicClip? = null

    val hasSteadyMusic: Boolean get() = music?.hasMusic == true

    fun steadyClip(clip: SteadyMusicClip?) {
        if (clip == lastSteadyClip) return
        // Read the player and remember the clip under the lock [stopLocked] clears both under, so a stop between them
        // can't leave a remembered clip that the next player never got (STEADY silent until the song changed).
        val player = synchronized(lock) {
            val player = music ?: return
            lastSteadyClip = clip
            player
        }
        player.select(clip)
    }

    @Volatile private var currentLiveMuted = false
    var liveMuted: Boolean
        get() = currentLiveMuted
        set(value) {
            if (currentLiveMuted == value) return
            synchronized(lock) {
                if (currentLiveMuted == value) return
                currentLiveMuted = value
                liveMixer?.outputVolume = if (value) 0f else 1f
            }
        }

    @Volatile private var currentVolume = 1f
    /** Game loudness under the device volume, including mute and quiet automated presses. */
    var volume: Float
        get() = currentVolume
        set(value) {
            val gain = value.coerceIn(0f, 1f)
            if (currentVolume == gain) return
            synchronized(lock) {
                if (currentVolume == gain) return
                currentVolume = gain
                engine?.mainMixerNode?.outputVolume = gain
            }
        }

    fun start() {
        synchronized(lock) {
            if (released || engine != null) return
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryAmbient, error = null)
            session.setPreferredSampleRate(PkApiCore.SAMPLE_RATE.toDouble(), error = null)
            session.setPreferredIOBufferDuration(0.01, error = null)
            session.setActive(true, error = null)

            val format = AVAudioFormat(
                commonFormat = AVAudioPCMFormatInt16,
                sampleRate = PkApiCore.SAMPLE_RATE.toDouble(),
                channels = 2u,
                interleaved = true,
            )
            val ring = ring
            // The device's thread: reads the ring only (nothing allocated, nothing waited on).
            val node = AVAudioSourceNode(format) { _, _, frameCount, data ->
                val buffers = data?.pointed
                if (buffers != null && buffers.mNumberBuffers > 0u) {
                    val out = buffers.mBuffers[0].mData?.reinterpret<ShortVar>()
                    if (out != null) ring.read(out, frameCount.toInt())
                }
                0
            }
            val engine = AVAudioEngine()
            val live = AVAudioMixerNode()
            val music = AVAudioPlayerNode()
            val musicFormat = AVAudioFormat(standardFormatWithSampleRate = PkApiCore.SAMPLE_RATE.toDouble(), channels = 2u)
            engine.attachNode(node)
            engine.attachNode(live)
            engine.attachNode(music)
            engine.connect(node, to = live, format = format)
            engine.connect(live, to = engine.mainMixerNode, format = null)
            engine.connect(music, to = engine.mainMixerNode, format = musicFormat)
            live.outputVolume = if (currentLiveMuted) 0f else 1f
            engine.mainMixerNode.outputVolume = currentVolume
            engine.prepare()
            if (!engine.startAndReturnError(null)) NSLog("PokeDaisy: the game's sound didn't start")
            this.engine = engine
            this.node = node
            liveMixer = live
            musicNode = music
            this.music = SteadyClipPlayback(music)
        }
    }

    /**
     * Drains the last frame's sound from the core (the emulator thread, after [PkApiCore.runFrame]) so the native FIFO
     * never backs up. When [discard] (defaults to [liveMuted]) is true, drained samples are dropped instead of written
     * into [ring] so unmuting on a later 1x frame cannot play queued muted/hold-frame PCM.
     */
    fun push(
        discard: Boolean = currentLiveMuted,
        drain: ((ShortArray) -> Int)? = null,
    ): Int {
        // With no [drain] given it's the core's FIFO, which a discard empties without copying the samples out.
        if (drain == null && discard) return PkApiCore.discardAudio()
        val n = if (drain == null) PkApiCore.audio(scratch) else drain(scratch)
        if (n > 0 && !discard) ring.write(scratch, n)
        return n
    }

    /**
     * Feeds [ring] from the DS STEADY music copy (emulator thread), keeping it topped up to 1x regardless of game
     * speed. A new copy frame runs only after the previous one's samples have all been written into [ring].
     */
    fun pushDsMusic(
        read: (ShortArray) -> Int = PkApiCore::ndsMusicRead,
        targetFrames: Int = ring.capacityFrames,
        maxRuns: Int = 4,
    ): Int {
        if (dsMusicResetPending.compareAndSet(true, false)) {
            dsMusicPos = 0
            dsMusicLeft = 0
        }
        var writtenTotal = 0
        var runs = 0
        while (ring.available < targetFrames) {
            if (dsMusicLeft == 0) {
                if (runs++ >= maxRuns) break
                dsMusicLeft = read(dsMusicOut).coerceAtLeast(0)
                dsMusicPos = 0
                if (dsMusicLeft == 0) break
            }
            val writtenFrames = ring.write(dsMusicOut, dsMusicLeft, offset = dsMusicPos)
            if (writtenFrames <= 0) break
            dsMusicPos += writtenFrames * 2
            dsMusicLeft -= writtenFrames * 2
            writtenTotal += writtenFrames
        }
        return writtenTotal
    }

    /**
     * Marks any buffered DS STEADY music samples for discard on the next emu-thread [pushDsMusic].
     * Safe to call from any thread (including Main during pause/close) without racing the emu thread.
     */
    fun clearDsMusic() {
        dsMusicResetPending.value = true
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        val engine = engine ?: return
        music?.close()
        music = null
        lastSteadyClip = null
        engine.stop()
        node?.let { engine.detachNode(it) }
        liveMixer?.let { engine.detachNode(it) }
        musicNode?.let { engine.detachNode(it) }
        this.engine = null
        node = null
        liveMixer = null
        musicNode = null
        ring.clear()
        clearDsMusic()
    }

    /** Stops the sound and frees the ring; the object is done with. Idempotent. */
    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            stopLocked()
            ring.free()
        }
    }
}
