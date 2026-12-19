package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** EXPAND for PC fan games: the aspect the preload is given, and the preload as shipped (inert) and as written. */
class PcWideTest {
    private val preload = File("../linux/pc_games/pokedaisy_wide.rb").takeIf { it.isFile }
        ?: File("linux/pc_games/pokedaisy_wide.rb")

    @Test fun theAspect() {
        // The Thor's top screen, sideways: 16:9.
        assertEquals(16f / 9f, PcGames.wideAspectFor(true, 1920, 1080)!!, 0.0001f)
        // Either way round the numbers come in.
        assertEquals(16f / 9f, PcGames.wideAspectFor(true, 1080, 1920)!!, 0.0001f)
        // EXPAND off, or a screen no wider than the games' 4:3: the game's own picture.
        assertNull(PcGames.wideAspectFor(false, 1920, 1080))
        assertNull(PcGames.wideAspectFor(true, 1024, 768))
        assertNull(PcGames.wideAspectFor(true, 1240, 1080))
        assertNull(PcGames.wideAspectFor(true, 0, 0))
        // A tall phone: capped at 21:9.
        assertEquals(21f / 9f, PcGames.wideAspectFor(true, 2400, 1000)!!, 0.0001f)
    }

    @Test fun theShippedPreloadIsInert() {
        val src = preload.readText()
        // The Linux host builds every preload in and turns them all on: this one must do nothing as shipped.
        assertTrue(Regex("""(?m)^\s*ASPECT\s*=\s*nil\b""").containsMatchIn(src))
        assertTrue(src.contains("if PokeDaisyWide.on?"))
    }

    @Test fun theAspectIsWrittenIn() {
        val out = PcGames.wideScript(preload.readText(), 16f / 9f)
        assertTrue(out.contains("ASPECT = 1.7778"))
        assertTrue(!Regex("""(?m)^\s*ASPECT\s*=\s*nil\b""").containsMatchIn(out))
        // Only the constant: the rest of the script as shipped.
        assertEquals(preload.readText().length, out.length - "1.7778".length + "nil".length)
    }
}
