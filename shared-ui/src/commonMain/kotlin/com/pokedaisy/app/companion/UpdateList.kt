package com.pokedaisy.app.companion

/**
 * The site's short list of each platform's newest file (`website/src/lib/updates.js`): a line per platform and channel,
 * `<stable|beta> <platform> <version> <size> <file>`. The iPhone app and the C builds (`3ds/core/pd_update.c`) read it;
 * Android reads the full releases list (`AppUpdater`). Every one of them orders versions the same way.
 */
object UpdateList {
    const val URL = "https://pokedaisy.com/api/releases/v1/updates.txt"

    /** The newest version for [platform] in [list] that's newer than [current], or null. Betas count only with [betas]. */
    fun newest(list: String, platform: String, current: String, betas: Boolean): String? =
        list.lineSequence()
            .map { it.trim().split(' ') }
            .filter { it.size == 5 && it[1] == platform && (it[0] == "stable" || (it[0] == "beta" && betas)) }
            .map { it[2] }
            .filter { VERSION.matches(it) }
            .maxWithOrNull(::compareVersions)
            ?.takeIf { compareVersions(it, current) > 0 }

    // It goes into a link: nothing but a version.
    private val VERSION = Regex("[0-9]+(\\.[0-9]+){1,3}(-[0-9A-Za-z.]{1,20})?")

    /**
     * Semantic-version order: `1.0.0-beta.1` < `1.0.0-beta.2` < `1.0.0-rc.1` < `1.0.0`
     * < `1.0.1`. Numeric pre-release parts compare as numbers, the rest as text; a
     * missing part counts as 0 (`1.0` == `1.0.0`). Build metadata (`+…`) is ignored.
     */
    fun compareVersions(a: String, b: String): Int {
        fun split(v: String): Pair<List<Int>, List<String>> {
            val clean = v.trim().removePrefix("v").substringBefore('+')
            val core = clean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val pre = if ('-' in clean) clean.substringAfter('-').split('.') else emptyList()
            return core to pre
        }
        val (ca, pa) = split(a)
        val (cb, pb) = split(b)
        for (i in 0 until maxOf(ca.size, cb.size)) {
            val d = ca.getOrElse(i) { 0 }.compareTo(cb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        // A release outranks any pre-release of the same version.
        if (pa.isEmpty() || pb.isEmpty()) return pb.size.coerceAtMost(1) - pa.size.coerceAtMost(1)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i) ?: return -1
            val y = pb.getOrNull(i) ?: return 1
            val xn = x.toIntOrNull()
            val yn = y.toIntOrNull()
            val d = when {
                xn != null && yn != null -> xn.compareTo(yn)
                xn != null -> -1
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (d != 0) return d
        }
        return 0
    }
}
