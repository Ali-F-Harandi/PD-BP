package com.pokedaisy.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What a device remembers per account survives a restart: each game's baseline, its tags and the first sync's OK. */
class SyncStateTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun stateIsRememberedAcrossARestart() {
        val file = File(tmp.newFolder("s"), "state.json")
        val key = "k".repeat(40)
        SyncState(file).apply {
            confirmed = true
            update(key) { it.copy(base = Baseline(3, "a".repeat(40)), syncedAt = 5, conflict = true) }
        }
        val again = SyncState(file)
        assertTrue(again.confirmed)
        assertEquals(Baseline(3, "a".repeat(40)), again[key].base)
        assertEquals(5L, again[key].syncedAt)
        assertTrue(again[key].conflict)
        assertNull(again["b".repeat(40)].base)
    }
}
