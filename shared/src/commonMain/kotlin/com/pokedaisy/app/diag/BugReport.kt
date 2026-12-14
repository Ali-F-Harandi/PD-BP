package com.pokedaisy.app.diag

import com.pokedaisy.app.companion.i18n.tk
import kotlin.io.encoding.Base64

/**
 * SEND A BUG REPORT's format (docs/plans/bug-reports.md, website/README.md's "Bug reports"): what a report says and how
 * it's sent. The zip it goes in is the platform's ([BugReportZip] on Android):
 *
 * - `report.txt`: [BugReportContent.text], what a person reads first;
 * - `report.json`: [BugReportContent.json], the same for scripts (scripts/bug_report.py);
 * - `logs/<session>.log`: the newest sessions' logs, redacted ([LogRedactor]);
 * - `screenshots/top.png`, `screenshots/bottom.png` when the player said yes.
 *
 * POSTed raw to [ENDPOINT] with [BugReportMeta.header] in [META_HEADER]; the answer is a [BugReportCode].
 */
object BugReport {
    // With the slash: the site adds one to every path (trailingSlash), and a redirect would turn the POST into a GET.
    const val ENDPOINT = "https://pokedaisy.com/api/bug-reports/v1/"
    const val META_HEADER = "X-PokeDaisy-Meta"
    /** The server refuses more (website/functions/bug-reports.js). */
    const val MAX_UPLOAD_BYTES = 2 * 1024 * 1024
    /** A report's logs before zipping: text squeezes ~10x, so this lands well under [MAX_UPLOAD_BYTES]. */
    const val MAX_LOG_BYTES = 6 * 1024 * 1024
    /** The player's own line about it. */
    const val MAX_NOTE_CHARS = 1000
}

/** What went wrong, the player's pick (the server's `kind`). */
enum class BugKind(val id: String, val label: String) {
    PICTURE("picture", tk("PICTURE")),
    SOUND("sound", tk("SOUND")),
    CONTROLS("controls", tk("CONTROLS")),
    CRASH("crash", tk("CRASH OR FREEZE")),
    SAVE("save", tk("SAVES")),
    OTHER("other", tk("SOMETHING ELSE"));

    companion object {
        fun of(id: String?): BugKind = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

/** A report's code: `PD-` and six of [ALPHABET] (no 0 / O, 1 / I look-alikes), made by the server. */
object BugReportCode {
    const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private val FORMAT = Regex("PD-[2-9A-HJ-NP-Z]{6}")

    fun isValid(code: String): Boolean = FORMAT.matches(code)

    /** A code as a person might type it (lower case, spaces, no dash): the code, or null. */
    fun normalize(text: String): String? {
        val raw = text.trim().uppercase().replace(" ", "").replace("-", "")
        val body = if (raw.startsWith("PD")) raw.drop(2) else raw
        return "PD-$body".takeIf(::isValid)
    }
}

/** The few fields the server keeps beside the file ([BugReport.META_HEADER]: base64url JSON, under 2 KB). */
data class BugReportMeta(
    val app: String,
    val build: Int,
    val platform: String,
    val device: String,
    val os: String,
    val game: String,
    val kind: BugKind,
    val core: String,
) {
    fun json(): String = Json.obj(
        "v" to 1, "app" to clip(app), "build" to build, "platform" to platform, "device" to clip(device), "os" to clip(os),
        "game" to clip(game), "kind" to kind.id, "core" to clip(core),
    )

    fun header(): String = Base64.UrlSafe.encode(json().encodeToByteArray()).trimEnd('=')

    private fun clip(s: String) = s.filter { it >= ' ' }.trim().take(80)
}

/**
 * Everything a report says besides its logs. [device], [game] and [settings] are ordered lists of name / value; [extras]
 * are more sections (the last watchdog lines, the last exits Android kept, pending reports...).
 */
data class BugReportContent(
    val app: String,
    val build: Int,
    val platform: String,
    val createdAt: String,
    val kind: BugKind,
    val note: String,
    val device: List<Pair<String, String>>,
    val game: List<Pair<String, String>>,
    val settings: List<Pair<String, String>>,
    val logs: List<String>,
    val extras: List<Pair<String, String>> = emptyList(),
) {
    /** report.txt: the first thing read. Plain lines, a section a title. */
    fun text(): String = buildString {
        appendLine("PokeDaisy bug report")
        appendLine("app: $app (build $build, $platform)")
        appendLine("made: $createdAt")
        appendLine("what: ${kind.id}")
        if (note.isNotBlank()) {
            appendLine()
            appendLine("== The player's words")
            appendLine(note.trim().take(BugReport.MAX_NOTE_CHARS))
        }
        section("Device", device)
        section("Game", game.ifEmpty { listOf("game" to "none open") })
        section("Settings", settings)
        for ((title, body) in extras) {
            appendLine()
            appendLine("== $title")
            appendLine(body.trimEnd())
        }
        appendLine()
        appendLine("== Logs")
        for (l in logs) appendLine(l)
    }

    /** report.json, for scripts/bug_report.py. */
    fun json(): String = Json.obj(
        "v" to 1, "app" to app, "build" to build, "platform" to platform, "createdAt" to createdAt, "kind" to kind.id,
        "note" to note.trim().take(BugReport.MAX_NOTE_CHARS),
        "device" to Json.Raw(Json.obj(*device.toTypedArray())),
        "game" to Json.Raw(Json.obj(*game.toTypedArray())),
        "settings" to Json.Raw(Json.obj(*settings.toTypedArray())),
        "logs" to Json.Raw(logs.joinToString(",", "[", "]") { Json.string(it) }),
        "extras" to Json.Raw(Json.obj(*extras.toTypedArray())),
    )

    private fun StringBuilder.section(title: String, rows: List<Pair<String, String>>) {
        if (rows.isEmpty()) return
        appendLine()
        appendLine("== $title")
        val w = rows.maxOf { it.first.length }.coerceAtMost(28)
        for ((k, v) in rows) appendLine(k.padEnd(w) + "  " + v)
    }

    companion object {
        /** Assembles a [BugReportContent] with all user/device/game/settings/extra fields redacted via [redactor]. */
        fun redacted(
            redactor: LogRedactor,
            app: String,
            build: Int,
            platform: String,
            createdAt: String,
            kind: BugKind,
            note: String,
            device: List<Pair<String, String>>,
            game: List<Pair<String, String>>,
            settings: List<Pair<String, String>>,
            logs: List<String>,
            extras: List<Pair<String, String>> = emptyList(),
        ): BugReportContent {
            val cleanRows: (List<Pair<String, String>>) -> List<Pair<String, String>> = { rows ->
                rows.map { (k, v) -> k to redactor.line(v) }
            }
            return BugReportContent(
                app = app,
                build = build,
                platform = platform,
                createdAt = createdAt,
                kind = kind,
                note = redactor.text(note.take(BugReport.MAX_NOTE_CHARS)),
                device = cleanRows(device),
                game = cleanRows(game),
                settings = cleanRows(settings),
                logs = logs,
                extras = extras.map { (title, body) -> title to redactor.text(body) },
            )
        }
    }
}

/** Just enough JSON for the report: objects of strings / numbers / booleans, and [Raw] for what's already JSON. */
internal object Json {
    class Raw(val text: String)

    fun obj(vararg fields: Pair<String, Any?>): String = fields.joinToString(",", "{", "}") { (k, v) -> string(k) + ":" + value(v) }

    fun value(v: Any?): String = when (v) {
        null -> "null"
        is Raw -> v.text
        is Boolean -> v.toString()
        is Int, is Long -> v.toString()
        is Float -> if (v.isFinite()) v.toString() else "null"
        is Double -> if (v.isFinite()) v.toString() else "null"
        else -> string(v.toString())
    }

    fun string(s: String): String = buildString(s.length + 2) {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u" + c.code.toString(16).padStart(4, '0')) else append(c)
        }
        append('"')
    }
}
