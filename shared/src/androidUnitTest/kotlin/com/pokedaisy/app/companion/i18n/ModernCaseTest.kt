package com.pokedaisy.app.companion.i18n

import org.junit.Assert.assertEquals
import org.junit.Test

/** VIEW MODERN's sentence case ([ModernCase]): labels written in capitals read as sentences, short forms and names kept. */
class ModernCaseTest {
    private fun en(s: String) = ModernCase.of(s, AppLanguage.EN)

    @Test fun labelsReadAsSentences() {
        assertEquals("Create a theme", en("CREATE A THEME"))
        assertEquals("Shown", en("SHOWN"))
        assertEquals("Search settings (e.g. key bindings)", en("SEARCH SETTINGS (e.g. KEY BINDINGS)"))
        assertEquals("Settings for", en("SETTINGS FOR"))
    }

    @Test fun shortFormsAndButtonsKeepTheirCapitals() {
        assertEquals("FF speed", en("FF SPEED"))
        assertEquals("HUD", en("HUD"))
        assertEquals("3DS games", en("3DS GAMES"))
        assertEquals("Turbo A", en("TURBO A"))
        assertEquals("Turbo B", en("TURBO B"))
        assertEquals("Pick a game", en("PICK A GAME"))
        assertEquals("L / R", en("L / R"))
        assertEquals("EXP share", en("EXP SHARE"))
        assertEquals("Foe IVs", en("FOE IVS"))
        assertEquals("Reusable TMs", en("REUSABLE TMS"))
        assertEquals("Português (BR)", en("PORTUGUÊS (BR)"))
    }

    @Test fun namesKeepTheirSpelling() {
        assertEquals("Pokédex", en("POKéDEX"))
        assertEquals("RetroAchievements", en("RETROACHIEVEMENTS"))
        assertEquals("Pick keys.bin", en("PICK KEYS.BIN"))
        assertEquals("Plays as", en("PLAYS AS"))
        assertEquals("FireRed", en("FIRERED"))
    }

    @Test fun aGamesNamesGetACapitalEachWord() {
        assertEquals("Pallet Town", en("PALLET TOWN"))
        assertEquals("Route 22", en("ROUTE 22"))
        assertEquals("Charmander", en("CHARMANDER"))
        assertEquals("S.S. Anne", en("S.S. ANNE"))
        assertEquals("Pidgey is", en("PIDGEY IS"))
    }

    @Test fun someoneElsesWordsAreLeftAlone() {
        assertEquals("Pokemon Unbound", en("Pokemon Unbound"))
        assertEquals("The grey line under each setting", en("The grey line under each setting"))
        assertEquals("2×", en("2×"))
    }

    @Test fun germanKeepsItsNounsCapitalised() {
        assertEquals("Zurück zum Spiel", ModernCase.of("ZURÜCK ZUM SPIEL", AppLanguage.DE))
        assertEquals("ゲーム", ModernCase.of("ゲーム", AppLanguage.JA))
    }

    @org.junit.Test fun namesKeepSmallWordsSmall() {
        org.junit.Assert.assertEquals("Pokémon Heart and Soul", ModernCase.of("POKéMON HEART AND SOUL", AppLanguage.EN))
        org.junit.Assert.assertEquals("Ruins of Alph", ModernCase.of("RUINS OF ALPH", AppLanguage.EN))
    }
}
