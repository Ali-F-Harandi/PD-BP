package com.pokedaisy.app

import com.pokedaisy.app.DocsApi.Block
import com.pokedaisy.app.DocsApi.Span
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A release's notes in the UPDATE AVAILABLE window: no `**` or `##` left on screen. */
class MarkdownTest {
    private val notes = """
        PokeDaisy 9.9.9 is out ([guide](https://pokedaisy.com/docs/)).

        **Windows, 24 December:** get it again.

        ## New

        - QUICK MENU: a **bold** word and `code`,
          over two lines.
        - A SETTING_WITH_UNDERSCORES and 2 * 3 * 4 stay.

        ### Small
        1. One
        2. Two
        ---
        ![shot](https://example.com/a.png)
    """.trimIndent()

    @Test fun readsBlocks() {
        val b = Markdown.blocks(notes)
        assertEquals(
            listOf("Paragraph", "Paragraph", "Heading", "Bullets", "Heading", "Bullets", "Rule"),
            b.map { it::class.simpleName },
        )
        assertEquals(Block.Heading(2, "", "New"), b[2])
        assertEquals(3, (b[4] as Block.Heading).level)
        assertTrue((b[5] as Block.Bullets).ordered)
        assertEquals(listOf(Span("Windows, 24 December:", bold = true), Span(" get it again.")), (b[1] as Block.Paragraph).spans)
        assertEquals(Span("guide", href = "https://pokedaisy.com/docs/"), (b[0] as Block.Paragraph).spans[1])
        val first = ((b[3] as Block.Bullets).items[0].single() as Block.Paragraph).spans
        assertEquals("QUICK MENU: a bold word and code, over two lines.", first.joinToString("") { it.text })
        assertTrue(first.single { it.text == "code" }.code)
    }

    @Test fun leavesPlainTextAlone() {
        for (s in listOf("A SETTING_WITH_UNDERSCORES here", "2 * 3 * 4", "#5 is fixed", "a - b"))
            assertEquals(s, (Markdown.blocks(s).single() as Block.Paragraph).spans.joinToString("") { it.text })
        assertEquals("*kept*", Markdown.spans("\\*kept\\*").single().text)
    }
}
