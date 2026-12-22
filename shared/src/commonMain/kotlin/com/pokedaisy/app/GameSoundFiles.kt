package com.pokedaisy.app

import com.pokedaisy.app.companion.data.delete
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.lastModified
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.moveTo
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/** A sound rendered from this ROM. Carts with unfamiliar sound engines can use a clip already made on this device. */
class GameSoundFiles(filesDir: Path, romCrc: String, name: String) {
    private val dir = (filesDir / "sfx").apply { mkdirs() }
    private val suffix = "-$name.wav"
    private val own = dir / "$romCrc$suffix"

    val hasOwn: Boolean get() { dropNoisy(dir); return hasFile }
    private val hasFile get() = own.isFile && own.length > 0
    fun available(): Path? = own.takeIf { hasOwn }
        ?: dir.listFiles().filter { it.name.endsWith(suffix) && it.isFile && it.length > 0 }.maxByOrNull { it.lastModified }

    /** Strip silence from both ends. Returns false if the worker only captured silence. */
    fun write(pcm: ShortArray, len: Int, sampleRate: Int): Boolean {
        fun loud(frame: Int): Boolean =
            maxOf(kotlin.math.abs(pcm[frame * 2].toInt()), kotlin.math.abs(pcm[frame * 2 + 1].toInt())) > 8
        val frames = len / 2
        val first = (0 until frames).firstOrNull(::loud) ?: return false
        val last = (frames - 1 downTo first).first(::loud)
        writeWav(own, pcm, (last - first + 1) * 2, sampleRate, from = first * 2)
        return true
    }

    companion object {
        private const val CHECKED = ".noise-checked"
        /** Two samples in a row further apart than a menu sound's: the burst's steps are 7600 and up, a click's under 5000. */
        private const val BURST = 6200
        private val lock = SynchronizedObject()

        /**
         * Once per device: recordings made before 1.7.2 could hold a burst of noise (pk_call dropped an interrupt: every
         * Ruby / Sapphire one), which a DS game's companion then borrowed for each tap. Those go, and the game they're of
         * records them again the next time it's played.
         */
        private fun dropNoisy(dir: Path) = synchronized(lock) {
            val mark = dir / CHECKED
            if (mark.isFile) return@synchronized
            dir.listFiles().filter { it.name.endsWith(".wav") }.forEach { f ->
                if (runCatching { noisy(FileSystem.SYSTEM.read(f) { readByteArray() }) }.getOrDefault(false)) f.delete()
            }
            runCatching { FileSystem.SYSTEM.write(mark) { } }
        }

        /** Whether [wav] (as [writeWav] writes them: 44 bytes, then 16-bit stereo) holds the burst. */
        internal fun noisy(wav: ByteArray): Boolean {
            fun sample(i: Int) = (wav[i].toInt() and 0xFF) or (wav[i + 1].toInt() shl 8)
            for (i in HEADER + 4 until wav.size - 1 step 2)
                if (kotlin.math.abs(sample(i) - sample(i - 4)) > BURST) return true
            return false
        }

        private const val HEADER = 44
    }
}

/** Writes the interleaved 16-bit stereo WAV used for menu sounds and older game recordings. */
fun writeWav(file: Path, pcm: ShortArray, len: Int, sampleRate: Int, from: Int = 0) {
    val dir = checkNotNull(file.parent)
    val tmp = dir / "${file.name}.tmp"
    val dataBytes = len * 2
    try {
        FileSystem.SYSTEM.write(tmp) {
            writeUtf8("RIFF")
            writeIntLe(36 + dataBytes)
            writeUtf8("WAVEfmt ")
            writeIntLe(16)
            writeShortLe(1)
            writeShortLe(2)
            writeIntLe(sampleRate)
            writeIntLe(sampleRate * 4)
            writeShortLe(4)
            writeShortLe(16)
            writeUtf8("data")
            writeIntLe(dataBytes)
            for (i in from until from + len) writeShortLe(pcm[i].toInt())
        }
        tmp.moveTo(file)
    } finally {
        tmp.delete()
    }
}
