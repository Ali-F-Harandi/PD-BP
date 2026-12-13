package com.pokedaisy.app.companion

/**
 * The ask for support: the Library shows the support window ([com.pokedaisy.app.companion.ui.SupportWindow]) at a few
 * points of play ([ASK_HOURS]: a game running, not paused or asleep), closer together early and further apart as a player
 * stays (the user's call, 2026-12-03: reminders up to 1,000 hours, never annoying). REMIND ME LATER or a site picked asks
 * at the next point; NO THANKS skips one; I ALREADY SUPPORT ends it for good (a site picked doesn't: it seldom means a
 * tip). Two asks are never closer than [MIN_GAP] of play, however late a point was reached.
 */
object SupportAsk {
    const val HOUR = 60 * 60 * 1000L
    /** The hours of play the window asks at. */
    val ASK_HOURS = listOf(5, 20, 50, 100, 200, 350, 500, 750, 1000)
    const val FIRST_ASK = 5 * HOUR
    /** No two asks closer than this much play (a point reached late moves on to the one after). */
    const val MIN_GAP = 10 * HOUR
    /** A player who answered the one-time ask of 1.6 and 1.7's betas (NO THANKS, or a site): their next ask is at least
     * this much play away, so the update doesn't greet them with it. */
    const val AFTER_OLD_ANSWER = 20 * HOUR
    /** Past the last point: never due. */
    const val NEVER = Long.MAX_VALUE

    /** Where each tile goes: the same pages as the website's footer (website/src/lib/links.js); the names are the sites' own, not translated. */
    enum class Site(val label: String, val url: String, /** A tight tile's name (the RG DS). */ val shortLabel: String = label) {
        COFFEE("BUY ME A COFFEE", "https://buymeacoffee.com/lidor30g", "COFFEE"),
        PATREON("PATREON", "https://www.patreon.com/cw/pokedaisy"),
        KOFI("KO-FI", "https://ko-fi.com/pokedaisy"),
    }

    /** Whether the window is due: [played] has reached [askAt], never for a [supporter]. */
    fun due(played: Long, askAt: Long, supporter: Boolean): Boolean = !supporter && played >= askAt

    /** The first ask point at least [gap] of play after [played], [skip] points further on; [NEVER] past the last. */
    fun nextAt(played: Long, gap: Long = MIN_GAP, skip: Int = 0): Long =
        ASK_HOURS.map { it * HOUR }.filter { it >= played + gap }.getOrNull(skip) ?: NEVER

    /** REMIND ME LATER, BACK, a tap outside or a site picked: the next point. */
    fun remindAt(played: Long): Long = nextAt(played)

    /** NO THANKS: the point after the next. */
    fun noThanksAt(played: Long): Long = nextAt(played, skip = 1)

    /** A player who answered the old one-time ask: the next point [AFTER_OLD_ANSWER] of play away. */
    fun afterOldAnswer(played: Long): Long = nextAt(played, gap = AFTER_OLD_ANSWER)
}
