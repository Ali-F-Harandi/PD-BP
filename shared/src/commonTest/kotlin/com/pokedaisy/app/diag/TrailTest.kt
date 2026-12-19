package com.pokedaisy.app.diag

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrailTest {
    private val lines = mutableListOf<String>()
    private var clock = 0L
    private val sink = Trail.sink
    private val now = Trail.now

    @BeforeTest fun start() {
        Trail.reset(); Trail.on = true; Trail.sink = { lines += it }; Trail.now = { clock }
    }

    @AfterTest fun stop() { Trail.on = false; Trail.sink = sink; Trail.now = now; Trail.reset() }

    @Test fun offMakesNoText() {
        Trail.on = false
        var made = false
        Trail.note { made = true; "x" }
        Trail.hidden(IllegalStateException("x"))
        assertEquals(false, made)
        assertTrue(lines.isEmpty())
    }

    @Test fun theSameLineOnceInARow() {
        repeat(3) { Trail.note { "companion: tab MAP" } }
        Trail.note { "companion: tab BAG" }
        Trail.note { "companion: tab MAP" }
        assertEquals(listOf("companion: tab MAP", "companion: tab BAG", "companion: tab MAP"), lines)
    }

    @Test fun aRunawayLoopIsCappedAndSaysSo() {
        repeat(500) { Trail.note { "line $it" } }
        assertEquals(Trail.MAX_PER_SECOND, lines.size)
        clock = 1_000
        Trail.note { "after" }
        assertEquals("(${500 - Trail.MAX_PER_SECOND} lines left out) after", lines.last())
    }

    @Test fun aHiddenErrorOnceAMinuteWithItsCount() {
        repeat(5) { clock += 1_000; Trail.hidden(IllegalStateException("no file")) }
        assertEquals(1, lines.size)
        assertTrue(lines[0].startsWith("caught IllegalStateException: no file"), lines[0])
        clock += Trail.ERROR_REPEAT_SECONDS * 1_000L
        Trail.hidden(IllegalStateException("no file"))
        assertTrue("(and 4 more since)" in lines[1], lines[1])
        Trail.hidden(CancellationException("closed"))
        assertEquals(2, lines.size)
    }

    @Test fun aWebAddressKeepsNoQuery() {
        assertEquals("failed https://x.fr/api2/jeu.php?... (404) twice",
            Trail.clean("failed https://x.fr/api2/jeu.php?ssid=me&sspassword=secret (404)\ntwice"))
    }
}
