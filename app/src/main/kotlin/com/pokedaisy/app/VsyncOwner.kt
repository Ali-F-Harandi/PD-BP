package com.pokedaisy.app

/**
 * Which GL thread's ticks pace the game ([EmulatorEngine.onVsync]): the newest one to tick. The game view attached again
 * starts a GL thread before the old one has stopped, and on the Retroid Pocket Nova both ticked at once (Crashlytics,
 * 1.7.0 beta 1). Two threads' ticks counted as one screen's read as a screen refreshing twice as fast: [VsyncCheck]
 * struck and the timer paced 1x (a repeated frame every few seconds, for as long as the process lived), the measured
 * refresh and the frames' waits went wrong and late draws latched the game's frames as slow (a Reddit report,
 * 1.7.0: Heart and Soul on a Retroid Pocket Nova, smooth after a reinstall, choppy again 15 to 30 minutes in).
 *
 * A thread that has handed over never takes the ticks back: its view is on its way out.
 */
internal class VsyncOwner {
    private var owner: Thread? = null
    private val retired = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Thread, Boolean>())

    /** [IGNORED], [COUNTS] or [TOOK_OVER] (a thread ticking for the first time, once another had the ticks). */
    @Synchronized
    fun tick(thread: Thread): Int {
        val o = owner
        if (thread === o) return COUNTS
        if (thread in retired) return IGNORED
        owner = thread
        if (o == null) return COUNTS
        retired.add(o)
        return TOOK_OVER
    }

    companion object {
        const val IGNORED = 0
        const val COUNTS = 1
        const val TOOK_OVER = 2
    }
}
