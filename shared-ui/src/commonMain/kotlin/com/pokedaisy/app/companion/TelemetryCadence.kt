package com.pokedaisy.app.companion

/**
 * When the companion reads the running game, the same on Android and iOS: a full sample once a second (four times a
 * second in a battle: HP and PP follow the game within ~1/4 s; a battle state change gets one at once anyway, through
 * `battle.changed`) and a battle state check every 66 ms.
 *
 * Driven by wall-clock milliseconds ([nowMs]), never game frames, so fast-forward doesn't multiply the reads.
 * Callers keep it on one thread (both hosts call it from the emulator loop).
 */
class TelemetryCadence {
    private var lastSampleMs = UNSET
    private var lastBattlePollMs = UNSET

    /** How long between two full samples. */
    fun sampleIntervalMs(inBattle: Boolean): Long = if (inBattle) SAMPLE_IN_BATTLE_MS else SAMPLE_MS

    /** Whether a full sample is due at [nowMs]; if so the schedule moves on. */
    fun shouldSample(nowMs: Long, inBattle: Boolean): Boolean = due(nowMs, lastSampleMs, sampleIntervalMs(inBattle))
        .also { if (it) lastSampleMs = nowMs }

    /**
     * Whether a battle state check is due at [nowMs]; if so the schedule moves on. Every frame while [holdFrame] (a
     * switch running flat out behind the held picture): at that speed a 66 ms gap is dozens of game frames, and the
     * turbo would run on into the battle.
     */
    fun shouldPollBattle(nowMs: Long, holdFrame: Boolean): Boolean =
        (holdFrame || due(nowMs, lastBattlePollMs, BATTLE_POLL_MS)).also { if (it) lastBattlePollMs = nowMs }

    /** The next sample and battle check come at once. */
    fun reset() {
        lastSampleMs = UNSET
        lastBattlePollMs = UNSET
    }

    /** A clock that went back (a new game's clock, a host's reset) counts as due rather than stalling. */
    private fun due(nowMs: Long, last: Long, interval: Long): Boolean =
        last == UNSET || nowMs < last || nowMs - last >= interval

    companion object {
        const val SAMPLE_MS = 1000L
        const val SAMPLE_IN_BATTLE_MS = 250L
        const val BATTLE_POLL_MS = 66L

        private const val UNSET = Long.MIN_VALUE
    }
}
