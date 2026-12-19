package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

class Gen5TextTest {
    @Test
    fun decodesCyrillicUtf16Characters() {
        assertEquals("Привет, Ёж!", Gen5Text.decode("Привет, Ёж!".map { it.code }.toIntArray() + 0xFFFF))
    }

    @Test
    fun decodesLineBreaksAndStopsAtEndMarker() {
        val codes = intArrayOf('Д'.code, 0xFFFE, 'Н'.code, 0xFFFF, '!'.code)
        assertEquals("Д\nН", Gen5Text.decode(codes))
    }

    @Test
    fun skipsControlCodeAndItsArguments() {
        val codes = intArrayOf('А'.code, 0xF000, 0x0001, 1, 0x1234, 'Б'.code, 0xFFFF)
        assertEquals("АБ", Gen5Text.decode(codes))
    }

    @Test
    fun decodesGenderSymbols() {
        val codes = intArrayOf(0x246D, 0x246E, 0xFFFF)
        assertEquals("♂♀", Gen5Text.decode(codes))
    }

    @Test
    fun linesMapsRussianBanksButLeavesEnglishTextAlone() {
        assertEquals(
            listOf(cart("Покемон Семечко")),
            Gen5Text.lines(messageFile("Ðoëå«oº Cå«åøëo"), russian = true),
        )
        assertEquals(listOf("Ðoëå«oº Cå«åøëo"), Gen5Text.lines(messageFile("Ðoëå«oº Cå«åøëo")))
        assertEquals(listOf("Seed Pokémon"), Gen5Text.lines(messageFile("Seed Pokémon")))
    }

    private fun messageFile(text: String): ByteArray {
        val codes = text.map { if (it == '\n') 0xFFFE else it.code } + 0xFFFF
        val lineOffset = 0x1C
        val file = ByteArray(lineOffset + codes.size * 2)
        fun put16(offset: Int, value: Int) {
            file[offset] = value.toByte()
            file[offset + 1] = (value ushr 8).toByte()
        }
        fun put32(offset: Int, value: Int) {
            put16(offset, value and 0xFFFF)
            put16(offset + 2, value ushr 16)
        }
        put16(2, 1)
        put32(0x0C, 0x10)
        put32(0x14, lineOffset - 0x10)
        put16(0x18, codes.size)
        put16(0x1A, 0)
        // An encrypted last word of zero makes the rolling XOR key 0xFFFF for this fixture.
        codes.forEachIndexed { index, code ->
            put16(lineOffset + index * 2, if (index == codes.lastIndex) 0 else code xor 0xFFFF)
        }
        return file
    }

    @Test
    fun decodesRussianPokemonCategory() {
        assertEquals(
            cart("Покемон Семечко"),
            Gen5Text.mapRussian("Ðoëå«oº Cå«åøëo"),
        )
    }

    @Test
    fun decodesRussianDexDescriptionAndSpecialLetters() {
        val encoded = "Îåëoóoñoå âñå«ş ðocªå ñoçäåºéş, oº\nñacóàó, ðoªôøaş ðéóaóåªýºüå âåúåcóâa\néè cå«åøëa ºa åão cðéºå."
        val expected = cart("Некоторое время после рождения, он\nрастёт, получая питательные вещества\nиз семечка на его спине.")
        assertEquals(expected, Gen5Text.mapRussian(encoded))
    }

    @Test
    fun decodesRussianAbilityAndSpeciesName() {
        assertEquals(
            cart("Пахучесть"),
            Gen5Text.mapRussian("Ðaöôøåcóý"),
        )
        assertEquals(cart("Боевая броня"), Gen5Text.mapRussian("Áoåâaş áñoîş"))
        assertEquals(cart("Подзарядка"), Gen5Text.mapRussian("Ðoäèañşäëa"))
        assertEquals(cart("Покебол"), Gen5Text.mapRussian("Ðoëåáoì"))
        assertEquals(cart("Затрещина"), Gen5Text.mapRussian("Èaóñåúéîa"))
        assertEquals(cart("Таинственная Зона"), Gen5Text.mapRussian("Óaéºcóâåººaş Èoºa"))
        assertEquals(
            cart("Бульбазавр"),
            Gen5Text.mapRussian("Áôìýáaèaâñ"),
        )
    }

    @Test
    fun mapsPartyNicknamesOnlyOnTheRussianCart() {
        assertEquals(cart("Бульбазавр"), Gen5Text.nickname("Áôìýáaèaâñ", russian = true))
        // Another cart's nicknames stay as typed, however many accented letters they have.
        assertEquals("Ñandú", Gen5Text.nickname("Ñandú", russian = false))
        assertEquals("Éléfànt", Gen5Text.nickname("Éléfànt", russian = false))
        assertEquals("Bulbasaur", Gen5Text.nickname("Bulbasaur", russian = false))
    }

    /** The cart's identity: Black's / White's code and its species list, read once (BULBASAUR is line 1). */
    @Test
    fun russianBlackIsToldByCodeAndSpeciesList() {
        val russian = listOf("----------", "Áôìýáaèaâñ", "Éâéñaçañ", "Ðéëaøô")
        assertTrue(Gen5Text.isRussianBlack("IRBO", russian))
        assertTrue(Gen5Text.isRussianBlack("IRAO", russian))
        // Not on a sequel's, the Japanese one's or another game's code.
        assertFalse(Gen5Text.isRussianBlack("IREO", russian))
        assertFalse(Gen5Text.isRussianBlack("IRBJ", russian))
        assertFalse(Gen5Text.isRussianBlack("IPKE", russian))
        // The European carts' species lists, accents and all, never match.
        assertFalse(Gen5Text.isRussianBlack("IRBO", listOf("----------", "Bulbasaur", "Ivysaur", "Flabébé")))
        assertFalse(Gen5Text.isRussianBlack("IRBF", listOf("----------", "Bulbizarre", "Herbizarre", "Pikachu", "Flabébé")))
        assertFalse(Gen5Text.isRussianBlack("IRBD", listOf("----------", "Bisasam", "Bisaknosp", "Glurak", "Lämmchen")))
        assertFalse(Gen5Text.isRussianBlack("IRBS", listOf("----------", "Bulbasaur", "Ñandú", "Árbol", "Mimiqui")))
        assertFalse(Gen5Text.isRussianBlack("IRBI", listOf("----------", "Bulbasaur", "Città", "Perché")))
        // Both marks are needed: Б first, П somewhere.
        assertFalse(Gen5Text.isRussianBlack("IRBO", listOf("----------", "Árbol", "Éléfànt")))
        assertFalse(Gen5Text.isRussianBlack("IRBO", listOf("----------", "Bulbasaur", "Ðoëå«oº")))
    }

    /** Plain Latin is never rewritten: the cart's look-alike А / С / О stay Latin, and so do English words. */
    @Test
    fun plainLatinStaysLatin() {
        assertEquals("FIGHTING", Gen5Text.mapRussian("FIGHTING"))
        assertEquals("HP PP TM01 Cool", Gen5Text.mapRussian("HP PP TM01 Cool"))
        assertFalse(Gen5Text.mapRussian("Ðoëå«oº Cå«åøëo").any { it in "АСОасо" })
    }

    /**
     * No real DS cart reads as the Russian Black: every `.nds` beside the GBA ROMs (`-DromDir=`'s ../nds/: Black and White
     * in English, French, German, Spanish, Italian, Japanese and Korean, the sequels, the Gen 4 carts and the hacks) keeps
     * its text as the cart has it. Skips without the folder.
     */
    @Test
    fun noOtherCartReadsAsTheRussianBlack() {
        val dir = File(File(RETAIL_ROM_DIR).parentFile, "nds")
        val carts = dir.listFiles { f -> f.name.endsWith(".nds") }.orEmpty().sortedBy { it.name }
        assumeTrue("no DS ROMs in $dir", carts.isNotEmpty())
        var gen5 = 0
        for (cart in carts) {
            val names = runCatching { NdsArt.readNames(cart.toOkioPath()) }.getOrNull() ?: continue
            assertFalse("${cart.name} read as the Russian Black", names.russian)
            if (names.gen5) gen5++
        }
        assertTrue("no Black / White cart was read", gen5 > 0)
    }

    /** A file whose section offset reads past 2 GB (a hack's, PD-TVGJHU) has no lines; it used to throw. */
    @Test
    fun sectionPastTheFileHasNoLines() {
        val file = ByteArray(0x20)
        file[2] = 3
        file[0x0C] = 0xAB.toByte(); file[0x0D] = 0xCD.toByte(); file[0x0E] = 0xCF.toByte(); file[0x0F] = 0xE2.toByte()
        assertEquals(emptyList<String>(), Gen5Text.lines(file))
    }

    /** [russian] as the cart spells it: its А / С / О (а / с / о) are the Latin letters that look the same. */
    private fun cart(russian: String) = russian.map { c -> "АСОасо".indexOf(c).let { if (it < 0) c else "ACOaco"[it] } }.joinToString("")
}
