package com.pokedaisy.app.diag

/**
 * What a bug report says about an app Android found unresponsive: its record of one is a dump of every thread, a hundred
 * lines of memory statistics first. Kept: what the main thread was doing, the thread that held the lock it waited for, and
 * the game's own threads. Method names and lock states only, as Android writes them.
 */
object AnrRecord {
    /** The threads worth reading from [lines] (a trace file's), or null when it holds no main thread. */
    fun summary(lines: Sequence<String>): String? {
        val threads = ArrayList<List<String>>()
        var block: ArrayList<String>? = null
        for (line in lines) {
            if (line.startsWith("\"")) block = arrayListOf(line).also { threads += it }
            else if (line.isBlank()) block = null
            else block?.let { if (it.size < MAX_LINES) it += line }
        }
        val main = threads.firstOrNull { it[0].startsWith("\"main\"") } ?: return null
        val holder = main.firstNotNullOfOrNull { HELD_BY.find(it)?.groupValues?.get(1) }
        val held = threads.filter { it !== main && holder != null && TID.find(it[0])?.groupValues?.get(1) == holder }
        val ours = threads.filter { t -> t !== main && t !in held && OURS.any { t[0].startsWith("\"$it") } }.take(MAX_THREADS)
        return (listOf(main) + held + ours).joinToString("\n") { t -> t.filterNot { l -> NOISE.any { l.startsWith(it) } }.joinToString("\n") { "  ${it.take(MAX_TEXT)}" } }
    }

    private val HELD_BY = Regex("held by thread (\\d+)")
    private val TID = Regex(" tid=(\\d+)")
    private val OURS = listOf("pokedaisy", "GLThread", "n3ds", "emu")
    // The scheduler's numbers and stack addresses under each thread's name.
    private val NOISE = listOf("  | group=", "  | sysTid=", "  | schedstat=", "  | stack=", "  | held mutexes=")
    private const val MAX_LINES = 45
    private const val MAX_THREADS = 6
    private const val MAX_TEXT = 220
}
