package com.pokedaisy.app.companion.data

import com.pokedaisy.app.diag.Trail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** This package's runCatching is the one that tells the detailed log (HiddenErrors.kt), not Kotlin's. */
class HiddenErrorsTest {
    @Test fun whatTheDataCodeSwallowsIsInTheLog() {
        val lines = mutableListOf<String>()
        val sink = Trail.sink
        Trail.sink = { lines += it }
        Trail.on = true
        try {
            assertEquals(7, runCatching<Int> { error("a table that wasn't there ${lines.size}") }.getOrDefault(7))
            assertEquals(3, runCatching { 3 }.getOrThrow())
        } finally {
            Trail.on = false
            Trail.sink = sink
        }
        assertEquals(1, lines.size)
        assertTrue("a table that wasn't there" in lines[0], lines[0])
    }
}
