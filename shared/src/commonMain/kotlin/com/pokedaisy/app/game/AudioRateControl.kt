package com.pokedaisy.app.game

/**
 * The core's output sample rate while [FramePacer] locks 1x to the display: a frame's sound lasts one of the display's
 * frames ([frameHz], 60.0 on a 60 / 120 Hz screen, not the game's 59.73), nudged by up to [MAX_NUDGE] towards
 * [targetFrames] waiting in the device's queue (dynamic rate control, as Android's EmulatorEngine), so the queue
 * neither runs dry nor grows into latency as the clocks drift.
 */
object AudioRateControl {
    const val MAX_NUDGE = 0.005

    fun rate(sampleRate: Double, gameFps: Double, frameHz: Double, queuedFrames: Int, targetFrames: Int): Double {
        require(sampleRate > 0.0 && gameFps > 0.0 && frameHz > 0.0 && targetFrames > 0)
        val error = (1.0 - queuedFrames.toDouble() / targetFrames).coerceIn(-1.0, 1.0)
        return sampleRate * gameFps / frameHz * (1.0 + MAX_NUDGE * error)
    }
}
