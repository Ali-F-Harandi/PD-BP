package com.pokedaisy.app.diag

import com.pokedaisy.app.companion.data.Logs
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * The detailed log (SETTINGS > DETAILED LOG, on by itself in a beta): what led up to a bug, in the same log SEND A BUG
 * REPORT sends. Under [TAG]: the tabs, pages and windows opened, the messages shown over the game, the quick menu's and the
 * hotkeys' actions, the app coming and going, what the companion reads as it changes, and the errors the app catches and
 * carries on from ([hidden]). Never anything a frame: a line only when something happened.
 *
 * Off, [note] costs one field read and its text is never made.
 */
object Trail {
    const val TAG = "pokedaisy/trail"

    /** Lines kept a second at most: more than a person does, less than a loop gone wrong would write. */
    internal const val MAX_PER_SECOND = 30
    /** The same hidden error is written once in this many seconds, with how often it came meanwhile. */
    internal const val ERROR_REPEAT_SECONDS = 60
    private const val MAX_KINDS = 200
    private const val STACK_LINES = 4

    @Volatile var on = false

    /** Where the lines go (Android: Diagnostics.note, which firmware that drops info lines can't lose). */
    @Volatile var sink: (String) -> Unit = { Logs.i(it, tag = TAG) }

    private val lock = SynchronizedObject()
    internal var now: () -> Long = TimeSource.Monotonic.markNow().let { start -> { start.elapsedNow().inWholeMilliseconds } }

    private var last = ""
    private var second = -1L
    private var inSecond = 0
    private var dropped = 0
    private class Seen(var at: Long, var since: Int)
    private val errors = HashMap<String, Seen>()

    inline fun note(line: () -> String) { if (on) write(line()) }

    /** [line] unless it's the one just written again, or this second is full. */
    fun write(line: String) {
        val out = synchronized(lock) {
            if (line == last) return
            val s = now() / 1000
            if (s != second) { second = s; inSecond = 0 }
            if (inSecond >= MAX_PER_SECOND) { dropped++; return }
            inSecond++
            last = line
            if (dropped > 0) { val d = dropped; dropped = 0; "($d lines left out) $line" } else line
        }
        sink(out)
    }

    /**
     * An error the code caught and went on from ([runCatching] in the app's own packages: HiddenErrors.kt). Its kind, message
     * and the first lines of where; once a minute a kind. Never throws, and never slows the same error down by its stack.
     */
    fun hidden(error: Throwable) {
        if (!on || error is CancellationException) return
        try {
            val what = (error::class.simpleName ?: "error") + (error.message?.let { ": " + clean(it) } ?: "")
            val repeats = synchronized(lock) {
                val t = now()
                val seen = errors[what]
                if (seen != null && t - seen.at < ERROR_REPEAT_SECONDS.seconds.inWholeMilliseconds) { seen.since++; return }
                if (errors.size >= MAX_KINDS) errors.clear()
                errors[what] = Seen(t, 0)
                seen?.since ?: 0
            }
            write("caught $what" + (if (repeats > 0) " (and $repeats more since)" else "") + where(error))
        } catch (_: Throwable) {
        }
    }

    private fun where(error: Throwable): String {
        val lines = error.stackTraceToString().lineSequence().drop(1).map { it.trim() }.filter { it.isNotEmpty() }
        val ours = lines.filter { "com.pokedaisy" in it && "HiddenErrors" !in it }.take(STACK_LINES).toList()
        return (ours.ifEmpty { lines.take(STACK_LINES).toList() }).joinToString("") { " | " + it.removePrefix("at ") }
    }

    /** One line, and no web address's query: ScreenScraper's and RetroAchievements' carry the player's sign-in. */
    internal fun clean(message: String): String =
        QUERY.replace(message, "$1?...").replace('\n', ' ').replace('\r', ' ').take(300)

    private val QUERY = Regex("""(https?://[^\s?"']+)\?[^\s"']*""")

    /** Tests. */
    internal fun reset() = synchronized(lock) { last = ""; second = -1; inSecond = 0; dropped = 0; errors.clear() }
}
