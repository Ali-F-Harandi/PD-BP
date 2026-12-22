package com.pokedaisy.app

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.FileSystem
import okio.Path
import okio.SYSTEM

class GameSoundFilesTest {
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pd-sounds-${Random.nextLong()}"
    private val rate = 48000

    /** A quarter second of a 1.5 kHz tone, like the menu click; with [burst], 2 ms of full-scale noise in it. */
    private fun click(burst: Boolean) = ShortArray(rate / 4 * 2) { i ->
        val frame = i / 2
        if (burst && frame in 5000 until 5096) (if (frame / 8 % 2 == 0) 14800 else -8000).toShort()
        else (sin(2 * PI * 1500 * frame / rate) * 5000).toInt().toShort()
    }

    @Test
    fun noisyRecordingsFromOlderVersionsGoOnce() {
        val sfx = root / "sfx"
        FileSystem.SYSTEM.createDirectories(sfx)
        writeWav(sfx / "RUBY-select.wav", click(burst = true), rate / 4 * 2, rate)
        writeWav(sfx / "EMERALD-select.wav", click(burst = false), rate / 4 * 2, rate)
        try {
            // A DS game borrows: never the noisy one, though Ruby was played last.
            assertEquals("EMERALD-select.wav", GameSoundFiles(root, "DSGAME", "select").available()?.name)
            assertFalse(GameSoundFiles(root, "RUBY", "select").hasOwn)   // so Ruby's is recorded again
            assertTrue(GameSoundFiles(root, "EMERALD", "select").hasOwn)
            // Once only: a hack whose own sounds are that rough keeps its new recording.
            writeWav(sfx / "ROUGH-select.wav", click(burst = true), rate / 4 * 2, rate)
            assertTrue(GameSoundFiles(root, "ROUGH", "select").hasOwn)
            assertNull(GameSoundFiles(root, "DSGAME", "fanfare").available())
        } finally {
            FileSystem.SYSTEM.deleteRecursively(root)
        }
    }
}
