package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.PlayerPosition
import com.pokedaisy.app.companion.data.activePositionReader

/**
 * The player's tile between two of the companion's samples (a full sample comes once a second: the AREA maps jumped
 * four tiles a step walking, more running or riding). The emu thread reads only the position every [POLL_MS] ([poll]:
 * a GBA game's SaveBlock1 pointer and 6 bytes, a Game Boy game's 4 WRAM bytes) and keeps it here as Compose state; the
 * AREA maps glide their player to it (ui/GlidingTile.kt's rememberGlidingTile), reading it while they draw, so only
 * their pictures redraw. GBA and Game Boy games; elsewhere (the DS games) [current] is null and the maps keep the
 * sample's tile.
 */
object LivePosition {
    /** The newest read; null with no game whose position is known. */
    var current by mutableStateOf<PlayerPosition?>(null)
        private set

    private var lastMs = Long.MIN_VALUE

    /**
     * Called by the host's emulator loop after a frame (on that thread: the read must not race a running frame). Reads
     * every [POLL_MS] (not at all while the companion runs light: the sample alone, as before) with the game's own
     * position reader ([activePositionReader]); a game without one clears it.
     */
    fun poll(nowMs: Long, reader: MemoryReader) {
        val read = activePositionReader
        if (read == null) {
            if (current != null) current = null
            return
        }
        // LIGHT COMPANION: no reads of its own, the maps follow the (throttled) sample as before.
        if (LightCompanion.on) {
            if (current != null) current = null
            lastMs = Long.MIN_VALUE
            return
        }
        if (lastMs != Long.MIN_VALUE && nowMs >= lastMs && nowMs - lastMs < POLL_MS) return
        lastMs = nowMs
        // Equal positions don't notify (structural equality): standing still redraws nothing.
        current = read(reader)
    }

    /** Back to nothing (a game closing). */
    fun clear() {
        activePositionReader = null
        lastMs = Long.MIN_VALUE
        current = null
    }

    /** Often enough that fast-forward on a bike still moves a few tiles between two reads, not a screen. */
    const val POLL_MS = 50L
}
