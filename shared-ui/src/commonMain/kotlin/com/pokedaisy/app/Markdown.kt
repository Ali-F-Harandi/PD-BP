package com.pokedaisy.app

import com.pokedaisy.app.DocsApi.Block
import com.pokedaisy.app.DocsApi.Span

/**
 * The little Markdown a release's notes are written in, as the manual's own blocks ([DocsApi.Block]), for a window that
 * shows them in the app (UPDATE AVAILABLE). The manual itself comes parsed from the website. Anything it doesn't know stays
 * as text; pictures and HTML tags are left out.
 */
object Markdown {
    private val HEADING = Regex("^(#{1,6})\\s+(.+?)\\s*#*$")
    private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val ITEM = Regex("^(\\s*)(?:[-*+]|(\\d+)[.)])\\s+(.*)$")
    private val IMAGE = Regex("!\\[[^\\]]*]\\([^)]*\\)")
    private val TAG = Regex("</?[a-zA-Z][^>]*>|<!--.*?-->")

    /** One mark and what's in it, the first of these that starts where the text is. */
    private val MARKS = Regex(
        "`([^`]+)`|\\[([^\\]]+)]\\((\\S+?)(?:\\s+\"[^\"]*\")?\\)|<(https?://[^>\\s]+)>|\\*\\*(.+?)\\*\\*|__(.+?)__|" +
            "(?<![\\w*])\\*(?![\\s*])(.+?)(?<!\\s)\\*(?![\\w*])|(?<!\\w)_(?![\\s_])(.+?)(?<!\\s)_(?!\\w)",
    )

    fun blocks(text: String): List<Block> {
        val out = ArrayList<Block>()
        val paragraph = ArrayList<String>()
        // The list being read: its items' text, and whether it's a numbered one.
        val items = ArrayList<StringBuilder>()
        var ordered = false
        var start = 1
        fun endParagraph() {
            if (paragraph.isNotEmpty()) spans(paragraph.joinToString(" ")).takeIf { it.isNotEmpty() }?.let { out += Block.Paragraph(it) }
            paragraph.clear()
        }
        fun endList() {
            if (items.isNotEmpty()) out += Block.Bullets(ordered, start, items.map { listOf(Block.Paragraph(spans(it.toString()))) })
            items.clear()
        }
        for (raw in text.replace("\r\n", "\n").lines()) {
            val line = raw.replace(IMAGE, "").replace(TAG, "").trimEnd()
            val heading = HEADING.matchEntire(line.trim())
            val item = ITEM.matchEntire(line)
            when {
                line.isBlank() -> { endParagraph(); endList() }
                heading != null -> {
                    endParagraph(); endList()
                    val level = if (heading.groupValues[1].length <= 2) 2 else 3
                    out += Block.Heading(level, "", spans(heading.groupValues[2]).joinToString("") { it.text })
                }
                RULE.matches(line) -> { endParagraph(); endList(); out += Block.Rule }
                item != null -> {
                    endParagraph()
                    val number = item.groupValues[2].toIntOrNull()
                    if (items.isNotEmpty() && ordered != (number != null)) endList()
                    if (items.isEmpty()) { ordered = number != null; start = number ?: 1 }
                    items += StringBuilder(item.groupValues[3])
                }
                // A list item going on over the next line.
                items.isNotEmpty() -> items.last().append(' ').append(line.trim())
                else -> paragraph += line.trim().removePrefix("> ")
            }
        }
        endParagraph()
        endList()
        return out
    }

    /** [text]'s runs, its marks taken off. */
    fun spans(text: String, bold: Boolean = false, italic: Boolean = false, href: String? = null): List<Span> {
        val out = ArrayList<Span>()
        fun plain(s: String) { if (s.isNotEmpty()) out += Span(unescape(s), bold, italic, href = href) }
        var at = 0
        // An escaped mark (\*) isn't one: out of the way as a private character till the text goes out (unescape).
        val source = ESCAPE.replace(text) { (it.groupValues[1][0].code + HIDDEN).toChar().toString() }
        for (hit in MARKS.findAll(source)) {
            if (hit.range.first < at) continue
            plain(source.substring(at, hit.range.first))
            val g = hit.groupValues
            when {
                g[1].isNotEmpty() -> out += Span(shown(g[1], "\\"), bold, italic, code = true, href = href)
                g[2].isNotEmpty() -> out += spans(g[2], bold, italic, shown(g[3]))
                g[4].isNotEmpty() -> out += Span(shown(g[4]), bold, italic, href = shown(g[4]))
                g[5].isNotEmpty() || g[6].isNotEmpty() -> out += spans(g[5].ifEmpty { g[6] }, true, italic, href)
                else -> out += spans(g[7].ifEmpty { g[8] }, bold, true, href)
            }
            at = hit.range.last + 1
        }
        plain(source.substring(at))
        return out
    }

    private const val HIDDEN = 0xE000
    private val ESCAPE = Regex("\\\\([\\\\`*_{}\\[\\]()#+\\-.!<>|])")

    /** [s] with its hidden escaped characters back, [before] each (code keeps its backslash). */
    private fun shown(s: String, before: String = ""): String = buildString {
        for (c in s) if (c.code in HIDDEN until HIDDEN + 128) append(before).append((c.code - HIDDEN).toChar()) else append(c)
    }
    private fun unescape(s: String) = shown(s).replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
}
