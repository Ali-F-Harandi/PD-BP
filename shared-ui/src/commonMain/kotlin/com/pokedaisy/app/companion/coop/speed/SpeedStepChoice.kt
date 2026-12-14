package com.pokedaisy.app.companion.coop.speed

import kotlin.concurrent.Volatile

/**
 * The engine's speed step (an index into its speed steps): the one [running] now and the player's own, [saved] per ROM.
 * They differ only after a co-op shared speed ends ([endShared]): the game goes back to 1x, but the player's saved GAME
 * SPEED stays what they picked. Written from any thread, read on the emu thread.
 */
class SpeedStepChoice {
    @Volatile var running = 0
        private set
    @Volatile var saved = 0
        private set

    /** The player's own pick (SPEED CYCLE, GAME SPEED) or a restored one: run it and save it. */
    fun pick(i: Int) {
        running = i
        saved = i
    }

    /** A shared speed ended: 1x now, the player's saved step untouched. */
    fun endShared() { running = 0 }
}
