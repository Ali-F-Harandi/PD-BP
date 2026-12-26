package com.pokedaisy.app.companion.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import okio.Path.Companion.toOkioPath

/**
 * The DS DEX's forms: a species' page lists the cart's own form rows that have a front picture ([Gen4Dex.formsOf]), and a
 * form's page is its own row ([PokedexSource.entry] with a form). Pages and pictures are written here as NdsArt writes them.
 */
class DsDexFormsTest {
    private val priorDir = NdsArt.dir
    private val dir = kotlin.io.path.createTempDirectory("ds-dex-forms").toFile()

    @AfterTest fun restore() {
        NdsArt.dir = priorDir
        dir.deleteRecursively()
    }

    /** One NdsArt line: [id], its types (Gen 5's ids) and HP; the rest the same for all. */
    private fun line(id: Int, type1: Int, type2: Int, hp: Int) =
        listOf("$id", "Test Pokémon", "Text", "10", "100", "$hp", "50", "50", "50", "50", "50", "$type1", "$type2",
            "45", "127", "1", "1", "Ability", "").joinToString("\t")

    @Test fun `a DS species lists its forms with a picture, and a form opens its own row`() {
        val t = GEN5_DEX_BLACK
        val rotom = 479
        val heat = DsForms.idOf(rotom, 1)
        val wash = DsForms.idOf(rotom, 2)
        // No picture: a form row the art has nothing to show for stays off the strip.
        val noPicture = DsForms.idOf(rotom, 3)
        val pages = File(dir, t.pages).apply { parentFile.mkdirs() }
        pages.writeText(listOf(line(rotom, 13, 8, 50), line(heat, 13, 10, 51), line(wash, 13, 11, 52), line(noPicture, 13, 2, 53)).joinToString("\n"))
        File(dir, t.fronts).mkdirs()
        for (id in listOf(rotom, heat, wash)) File(dir, "${t.fronts}/$id.png").writeBytes(byteArrayOf(0))
        NdsArt.dir = dir.toOkioPath()

        assertEquals(listOf(heat, wash), Gen4Dex.formsOf(t, rotom))
        assertEquals(listOf(rotom, heat, wash), PokedexSource.formsOf(POKEDEX_BLACK, rotom).species)
        // A form's page: its own types and stats under the species' number.
        val page = PokedexSource.entry(POKEDEX_BLACK, rotom, heat)
        assertEquals(heat, page?.species)
        assertEquals(rotom, page?.national)
        assertEquals(51, page?.baseStats?.first())
        // The species itself, an id of another number and one with no row: the number's own page.
        assertEquals(rotom, PokedexSource.entry(POKEDEX_BLACK, rotom, rotom)?.species)
        assertEquals(rotom, PokedexSource.entry(POKEDEX_BLACK, rotom, DsForms.idOf(386, 1))?.species)
        assertEquals(rotom, PokedexSource.entry(POKEDEX_BLACK, rotom, DsForms.idOf(rotom, 9))?.species)
        // A number with no forms: no strip.
        assertEquals(emptyList(), Gen4Dex.formsOf(t, 1))
        assertNull(Gen4Dex.formsOf(t, 1).firstOrNull())
    }
}
