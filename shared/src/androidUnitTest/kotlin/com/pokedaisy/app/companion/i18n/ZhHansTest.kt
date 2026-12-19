package com.pokedaisy.app.companion.i18n

import androidx.compose.ui.text.intl.Locale
import com.pokedaisy.app.companion.data.DexEntry
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.itemNames
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.data.moveData
import com.pokedaisy.app.companion.data.readsAsText
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.speciesNames
import com.pokedaisy.app.companion.data.typeLabel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Chinese game names (kc4401cn's tables, [GameNamesZh]): looked up by the game's English names on a Chinese screen
 * only, every other language keeping the ROM's own.
 */
class ZhHansTest {
    private var game = GameKind.FIRERED

    @Before fun chinese() {
        game = activeGame
        activeGame = GameKind.FIRERED
        L10n.apply("ZH", null)
    }

    @After fun reset() {
        activeGame = game
        L10n.apply("EN", null)
    }

    /** A translated ROM's own character set decodes as Latin-1 leftovers and U+FFFD, never as text. */
    @Test fun junkIsNotText() {
        assertFalse("IoÉ↑Ès".readsAsText())
        assertFalse("?????".readsAsText())
        assertFalse("��".readsAsText())
        assertFalse("".readsAsText())
        assertTrue("Marill".readsAsText())
        assertTrue("小丸".readsAsText())
    }

    /** The companion's names on FireRed: the official Chinese ones, found by the game's English names. */
    @Test fun theOfficialNames() {
        assertEquals("妙蛙种子", speciesName(1))
        assertEquals("皮卡丘", speciesName(25))
        // Gen 3's internal ids: Hoenn from 277, the unused 252..276 have nothing.
        assertEquals("木守宫", speciesName(277))
        assertEquals("基拉祈", speciesName(409))
        assertEquals("大葱鸭", speciesName(83))
        assertEquals("伤药", itemName(13))
        assertEquals("招式学习器01", itemName(289))
        // Items the fork's list left out, seen in English on a device: a held EXP. SHARE, the bag's X DEFEND.
        assertEquals("学习装置", itemName(182))
        assertEquals("防御强化", itemName(76))
        assertEquals("自行车", itemName(360))
        assertEquals("GOGO护目镜", itemName(279))
        assertEquals("拍击", lookupMove(1).name)
        assertEquals("击掌奇袭", lookupMove(252).name)
        assertEquals("火", typeLabel("FIRE"))
        assertEquals("恶臭", GameNamesZh.ability("STENCH"))
        // Gen 3's numbering where the ROM's text doesn't read: 77 is AIR LOCK there (PokeAPI's 76).
        assertEquals("气闸", GameNamesZh.ability("IoÉ↑Ès", 77))
        assertNull(GameNamesZh.species("NOT A NAME"))
    }

    /** Places by their name, and the official wording for a numbered road or sea route. */
    @Test fun placesAndRoads() {
        assertEquals("真新镇", GameNamesZh.place("PALLET TOWN"))
        assertEquals("10号道路", GameNamesZh.place("ROUTE 10"))
        assertEquals("102号道路", GameNamesZh.place("ROUTE 102"))
        assertEquals("105号水路", GameNamesZh.place("ROUTE 105"))
        assertNull(GameNamesZh.place("NOWHERE"))
    }

    /** The dex's category: the genus for a species these tables know, the ROM's own where its species is another. */
    @Test fun theCategory() {
        fun entry(national: Int, species: Int, category: String) = DexEntry(
            national, species, category, 7, 69, "", 0, 0, emptyList(), emptyList(), catchRate = 45, genderRatio = 31,
            eggGroups = emptyList(),
        )
        assertEquals("种子宝可梦", entry(1, 1, "SEED").categoryShown())
        // A hack whose dex number 1 is a species of its own keeps its own words...
        assertEquals("SPROUT", entry(1, 999, "SPROUT").categoryShown())
        // ... unless they don't read.
        assertEquals("种子宝可梦", entry(1, 999, "IoÉ↑Ès").categoryShown())
    }

    /** A nickname that is only the species' English name was never given: the Chinese species name shows instead. */
    @Test fun speciesNicknames() {
        fun mon(nick: String) = MonView(species = 25, name = speciesName(25), level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null, nickname = nick)
        assertEquals("皮卡丘", mon("PIKACHU").shownName)
        assertFalse(mon("PIKACHU").renamed)
        assertEquals("SPARKY", mon("SPARKY").shownName)
        assertTrue(mon("SPARKY").renamed)
    }

    /** Every table's ids are the app's own (its English tables), so a name always meets its own id. */
    @Test fun idsMatchTheEnglishTables() {
        for (id in GameNamesZh.species.keys) assertTrue("species $id", speciesNames[id] != null)
        for (id in GameNamesZh.items.keys) assertTrue("item $id", itemNames[id] != null)
        for (id in GameNamesZh.moves.keys) assertTrue("move $id", moveData[id] != null)
        assertTrue((252..276).none { it in GameNamesZh.species })
    }

    /**
     * The official Chinese names use half-width digits and letters ("10号道路", "PP提升剂"). PokeAPI's zh-hans has them
     * full-width; the official games don't, so neither do we, nor the GUIDE's Chinese text.
     */
    @Test fun noFullWidthDigitsOrLetters() {
        val fullWidth = { c: Char -> c.code in 0xFF10..0xFF19 || c.code in 0xFF21..0xFF3A || c.code in 0xFF41..0xFF5A }
        fun check(what: String, names: Collection<String>) = names.forEach { name ->
            assertFalse("$what: full-width in '$name'", name.any(fullWidth))
            assertFalse("$what: blank", name.isBlank())
        }
        check("species", GameNamesZh.species.values)
        check("items", GameNamesZh.items.values)
        check("moves", GameNamesZh.moves.values)
        check("types", GameNamesZh.types.values)
        check("places", GameNamesZh.places.values)
        check("abilities", GameNamesZh.abilities.values)
        check("genera", GameNamesZh.genera.values)
        check("guide", guideTranslations.values.mapNotNull { it.zh })
    }

    /** English and French screens show the ROM's own names, exactly as before (FireRed prints them in capitals). */
    @Test fun nothingOnOtherLanguages() {
        for (language in listOf("EN", "FR")) {
            L10n.apply(language, null)
            assertEquals("BULBASAUR", speciesName(1))
            assertEquals("POTION", itemName(13))
            assertEquals("POUND", lookupMove(1).name)
            assertNull(GameNamesZh.place("PALLET TOWN"))
            assertNull(GameNamesZh.ability("STENCH"))
            val pika = MonView(species = 25, name = speciesName(25), level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null, nickname = "PIKACHU")
            assertEquals("PIKACHU", pika.shownName)
        }
        assertEquals("FIRE", typeLabel("FIRE"))
    }

    /** Chinese is a language of its own: the device's picks it, and a ROM never does. */
    @Test fun chineseIsALanguage() {
        assertEquals(AppLanguage.ZH, AppLanguage.ofLocale(Locale("zh-CN")))
        assertEquals(AppLanguage.ZH, AppLanguage.ofCode("ZH"))
    }
}
