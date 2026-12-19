package com.pokedaisy.app.companion.kits

/**
 * The TOML a game kit is written in (docs/plans/game-kits.md): the same small part of TOML `gamedata/` uses
 * (scripts/gen_gamedata.py's reader), so a `[config.*]` table copied from there reads the same here. One `key = value`
 * a line, `[table.names]`, numbers (decimal, `0x` hex, `_`), `true` / `false`, 'literal' and "basic" strings, arrays
 * and inline tables on one line, `#` comments. Anything else, a key set twice, a table opened twice or a file past
 * [KitLimits]' caps is refused with the line it's on: a kit is read by these rules and no others.
 */
sealed interface KitValue {
    data class Num(val value: Long, val raw: String) : KitValue
    data class Bool(val value: Boolean) : KitValue
    data class Str(val value: String) : KitValue
    data class Arr(val items: List<KitValue>) : KitValue
    data class Inline(val entries: Map<String, KitValue>) : KitValue
}

/** One `[name]` table: its keys in file order, and the line each is on (for errors). */
class KitTomlTable(val name: String, val line: Int) {
    val entries = LinkedHashMap<String, KitValue>()
    val lines = HashMap<String, Int>()
}

/** A kit file read: its tables by name ("" = the keys before the first header). */
class KitTomlDoc(val tables: Map<String, KitTomlTable>) {
    fun table(name: String): KitTomlTable? = tables[name]
}

/** A kit that can't be used, and why, in words a player can read (with the line where it's one). */
class KitError(message: String) : Exception(message)

object KitToml {
    private val HEADER = Regex("""\[([A-Za-z0-9_.-]+)]""")
    private val KEY = Regex("""([A-Za-z0-9_-]+)\s*=""")
    private val NUM = Regex("""[+-]?(?:0x[0-9A-Fa-f_]+|[0-9][0-9_]*)""")

    fun parse(text: String): KitTomlDoc {
        if (text.length > KitLimits.TOML_CHARS) throw KitError("The kit's file is too big")
        val lines = text.split('\n')
        if (lines.size > KitLimits.TOML_LINES) throw KitError("The kit's file has too many lines")
        val tables = LinkedHashMap<String, KitTomlTable>()
        var current = KitTomlTable("", 0).also { tables[""] = it }
        for ((i, rawLine) in lines.withIndex()) {
            val n = i + 1
            val line = rawLine.trimEnd('\r').trim()
            if (line.length > KitLimits.LINE_CHARS) throw KitError("Line $n is too long")
            if (line.isEmpty() || line.startsWith("#")) continue
            HEADER.matchEntire(line)?.let { m ->
                val name = m.groupValues[1]
                if (name.split('.').any { it.isEmpty() }) throw KitError("Line $n: [$name] isn't a table name")
                if (name in tables) throw KitError("Line $n: [$name] is opened twice")
                if (tables.size >= KitLimits.TABLES) throw KitError("The kit has too many tables")
                current = KitTomlTable(name, n).also { tables[name] = it }
                return@let
            } ?: run {
                val k = KEY.matchAt(line, 0) ?: throw KitError("Line $n: can't read it (one `key = value` a line)")
                val key = k.groupValues[1]
                val r = Reader(line, k.range.last + 1, n)
                val value = r.value(0)
                r.skipWs()
                if (r.pos < line.length && line[r.pos] != '#') throw KitError("Line $n: something after the value")
                if (key in current.entries) throw KitError("Line $n: `$key` is set twice")
                if (current.entries.size >= KitLimits.KEYS_PER_TABLE) throw KitError("Line $n: too many keys in one table")
                current.entries[key] = value
                current.lines[key] = n
            }
        }
        return KitTomlDoc(tables)
    }

    private class Reader(val s: String, var pos: Int, val line: Int) {
        fun fail(what: String): Nothing = throw KitError("Line $line: $what")

        fun skipWs() {
            while (pos < s.length && (s[pos] == ' ' || s[pos] == '\t')) pos++
        }

        fun value(depth: Int): KitValue {
            if (depth > KitLimits.NESTING) fail("values nested too deep")
            skipWs()
            if (pos >= s.length) fail("a value is missing")
            val c = s[pos]
            return when {
                c == '[' -> array(depth)
                c == '{' -> inline(depth)
                c == '\'' -> {
                    val end = s.indexOf('\'', pos + 1)
                    if (end < 0) fail("a string isn't closed")
                    KitValue.Str(checked(s.substring(pos + 1, end))).also { pos = end + 1 }
                }
                c == '"' -> basic()
                s.startsWith("true", pos) && !wordAt(pos + 4) -> KitValue.Bool(true).also { pos += 4 }
                s.startsWith("false", pos) && !wordAt(pos + 5) -> KitValue.Bool(false).also { pos += 5 }
                else -> {
                    val m = NUM.matchAt(s, pos) ?: fail("can't read a value")
                    pos = m.range.last + 1
                    if (wordAt(pos)) fail("can't read a value")
                    val raw = m.value
                    val digits = raw.replace("_", "")
                    val neg = digits.startsWith("-")
                    val body = digits.trimStart('+', '-')
                    val v = (if (body.startsWith("0x")) body.substring(2).toLongOrNull(16) else body.toLongOrNull())
                        ?: fail("the number $raw is too big")
                    KitValue.Num(if (neg) -v else v, raw)
                }
            }
        }

        private fun wordAt(i: Int) = i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')

        private fun array(depth: Int): KitValue {
            pos++
            val items = ArrayList<KitValue>()
            while (true) {
                skipWs()
                if (pos >= s.length) fail("an array isn't closed")
                if (s[pos] == ']') { pos++; return KitValue.Arr(items) }
                items += value(depth + 1)
                if (items.size > KitLimits.LIST_ITEMS) fail("an array has too many items")
                skipWs()
                if (pos < s.length && s[pos] == ',') pos++
                else if (pos < s.length && s[pos] != ']') fail("expected , or ] in an array")
            }
        }

        private fun inline(depth: Int): KitValue {
            pos++
            val entries = LinkedHashMap<String, KitValue>()
            while (true) {
                skipWs()
                if (pos >= s.length) fail("an inline table isn't closed")
                if (s[pos] == '}') { pos++; return KitValue.Inline(entries) }
                val k = KEY.matchAt(s, pos) ?: fail("bad inline table")
                pos = k.range.last + 1
                val key = k.groupValues[1]
                if (key in entries) fail("`$key` is set twice")
                entries[key] = value(depth + 1)
                skipWs()
                if (pos < s.length && s[pos] == ',') pos++
                else if (pos < s.length && s[pos] != '}') fail("expected , or } in an inline table")
            }
        }

        private fun basic(): KitValue {
            pos++
            val out = StringBuilder()
            while (true) {
                if (pos >= s.length) fail("a string isn't closed")
                val c = s[pos++]
                when (c) {
                    '"' -> return KitValue.Str(checked(out.toString()))
                    '\\' -> {
                        if (pos >= s.length) fail("a string isn't closed")
                        when (val e = s[pos++]) {
                            '\\' -> out.append('\\')
                            '"' -> out.append('"')
                            'n' -> out.append('\n')
                            't' -> out.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) fail("a bad \\u escape")
                                val code = s.substring(pos, pos + 4).toIntOrNull(16) ?: fail("a bad \\u escape")
                                out.append(code.toChar())
                                pos += 4
                            }
                            else -> fail("the escape \\$e isn't allowed")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        /** No control or text-direction characters in a kit's strings (what an author's name could hide). */
        private fun checked(v: String): String {
            if (v.length > KitLimits.STRING_CHARS) fail("a string is too long")
            for (ch in v) {
                if (ch.isHiddenInAKit()) fail("a string holds a hidden character")
            }
            return v
        }
    }
}

/** A control or text-direction character: never in a kit's text. */
internal fun Char.isHiddenInAKit(): Boolean = code < 0x20 && this != '\t' || code == 0x7F || code in 0x80..0x9F || code in 0x200B..0x200F ||
    code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0xFEFF

/** What a kit may be, in all: the caps every reader goes by (the user's rule for added files: checked, size-capped). */
object KitLimits {
    /** A kit's .pdkit (zip) as picked, its files, what they unpack to. */
    const val PACKAGE_BYTES = 2 * 1024 * 1024
    const val PACKAGE_ENTRIES = 16
    const val UNPACKED_BYTES = 4 * 1024 * 1024
    /** Its kit.toml. */
    const val TOML_CHARS = 256 * 1024
    const val TOML_LINES = 6000
    const val LINE_CHARS = 4000
    const val TABLES = 400
    const val KEYS_PER_TABLE = 400
    const val NESTING = 4
    const val LIST_ITEMS = 4096
    const val STRING_CHARS = 512
    /** Its guide.txt ([KitGuideText]). */
    const val GUIDE_BYTES = 256 * 1024
    /** A name, author or title shown in the app. */
    const val LABEL_CHARS = 64
    /** One of the kit's own pictures (PNG). */
    const val PICTURE_BYTES = 256 * 1024
    const val PICTURE_SIDE = 512
    const val PICTURES = 8
}
