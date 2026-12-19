package com.pokedaisy.app.cloud

import com.pokedaisy.app.Prefs
import java.util.concurrent.ConcurrentHashMap

/**
 * A game's NUZLOCKE run and SHINY HUNT log for the website (cloud.pokedaisy.com's NUZLOCKE and HUNTS tabs, read-only):
 * the same text the app keeps in Prefs ([com.pokedaisy.app.companion.data.NuzlockeRun.encode], [com.pokedaisy.app.companion.data.HuntLog.encode]),
 * sent beside the save by [Cloud.afterPlay] when it changed, as users/{uid}/gameLogs/{gameKey}. A run is sent only while
 * the tracker is on; with neither, the document goes. The cloud repo's `src/lib/cloud/logs.js` reads both: keep the formats in step.
 */
object CloudLogs {
    /** The most of each log sent (the server's rules cap a field at 65,536): whole lines, from the top. */
    const val MAX_CHARS = 60_000

    class Logs(val nuzlocke: String?, val hunts: String?) {
        val empty: Boolean get() = nuzlocke == null && hunts == null
        val fingerprint: String get() = "${nuzlocke?.hashCode()}:${nuzlocke?.length}|${hunts?.hashCode()}:${hunts?.length}"
    }

    /** What was last sent, by game: a log goes up once per change. */
    private val sent = ConcurrentHashMap<String, String>()

    /** The logs of the ROM keyed [romKey] (its CRC32 as Prefs keeps them). */
    fun of(prefs: Prefs, romKey: String): Logs {
        if (romKey.isEmpty()) return Logs(null, null)
        val run = if (prefs.nuzlockeFor(romKey)) prefs.nuzlockeRunFor(romKey)?.let(::trim) else null
        // A log with its "v1" line alone holds no hunt.
        val hunts = prefs.huntsFor(romKey)?.takeIf { it.lineSequence().drop(1).any(String::isNotBlank) }?.let(::trim)
        return Logs(run, hunts)
    }

    /** [text] cut to [MAX_CHARS] at a line's end. */
    internal fun trim(text: String): String {
        if (text.length <= MAX_CHARS) return text
        val cut = text.lastIndexOf('\n', MAX_CHARS)
        return if (cut > 0) text.substring(0, cut) else text.substring(0, MAX_CHARS)
    }

    /** Worker thread ([Cloud.afterPlay]): [logs] for [gameKey] when they changed. Throws on a refusal. */
    fun send(api: CloudApi, gameKey: String, logs: Logs) {
        val print = logs.fingerprint
        if (sent[gameKey] == print) return
        api.setGameLogs(gameKey, logs.nuzlocke, logs.hunts)
        sent[gameKey] = print
    }

    /** Forget what was sent (tests). */
    internal fun forget() = sent.clear()
}
