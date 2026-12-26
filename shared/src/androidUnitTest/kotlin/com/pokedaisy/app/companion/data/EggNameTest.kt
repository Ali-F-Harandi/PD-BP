package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.L10n
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** An egg's name is in the app's language, in the letters the running game writes names in. */
class EggNameTest {
    private val game = activeGame

    @After fun reset() { L10n.apply("EN", null); activeGame = game }

    @Test fun englishKeepsWhatTheGamePrints() {
        L10n.apply("EN", null)
        assertEquals("Egg", eggName("Egg"))
        assertEquals("EGG", eggName("EGG"))
    }

    @Test fun otherLanguagesSayItTheirWay() {
        for ((lang, egg) in listOf("DE" to "Ei", "FR" to "Œuf", "IT" to "Uovo", "ES" to "Huevo", "JA" to "タマゴ")) {
            L10n.apply(lang, null)
            assertEquals(lang, egg, eggName("Egg"))
            assertEquals(lang, egg.uppercase(), eggName("EGG"))
        }
    }

    @Test fun thePartysEggHasIt() {
        val egg = Mon(175, 5, 20, 20, 0, IntArray(4), IntArray(4), isEgg = true)
        L10n.apply("DE", null)
        activeGame = GameKind.HEARTGOLD
        assertEquals("Ei", partyMonView(egg).shownName)
        // An English Emerald writes its names in capitals.
        activeGame = GameKind.EMERALD
        assertEquals("EI", partyMonView(egg).shownName)
        L10n.apply("EN", null)
        assertEquals("EGG", partyMonView(egg).shownName)
    }
}
