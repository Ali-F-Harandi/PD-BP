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
        assertEquals("OpenDyslexic bold", en("OPENDYSLEXIC BOLD"))
        assertEquals("Pick keys.bin", en("PICK KEYS.BIN"))
        assertEquals("Plays as", en("PLAYS AS"))
        assertEquals("FireRed", en("FIRERED"))
    }

    @Test fun aBugReportsCodeStaysAsItIs() {
        assertEquals("PD-7KQXMX", en("PD-7KQXMX"))
        assertEquals("Copied PD-7KQ3MX", en("Copied PD-7KQ3MX"))
        assertEquals("PD-7KQXMX", ModernCase.of("PD-7KQXMX", AppLanguage.DE))
    }

    @Test fun aGamesNamesGetACapitalEachWord() {
        assertEquals("Pallet Town", en("PALLET TOWN"))
        assertEquals("Route 22", en("ROUTE 22"))
        assertEquals("Charmander", en("CHARMANDER"))
        assertEquals("S.S. Anne", en("S.S. ANNE"))
        assertEquals("Pidgey is", en("PIDGEY IS"))
    }

    @Test fun tagsWithAMultiplierReadAlike() {
        for (t in listOf("WATER 2x" to "Water 2x", "ROCK 2x" to "Rock 2x", "ICE ½x" to "Ice ½x", "BUG ¼x" to "Bug ¼x", "FIRE ½x" to "Fire ½x")) assertEquals(t.second, en(t.first))
        assertEquals("Sp. Atk", en("SP. ATK"))
        assertEquals("KO first", en("KO FIRST"))
        assertEquals("PAR", en("PAR"))
    }

    @Test fun someoneElsesWordsAreLeftAlone() {
        assertEquals("Pokemon Unbound", en("Pokemon Unbound"))
        assertEquals("The grey line under each setting", en("The grey line under each setting"))
        assertEquals("2×", en("2×"))
    }

    @Test fun aSettingsPathInASentenceReadsAsItsLabels() {
        assertEquals("You can change this later in Settings > Folders.", en("You can change this later in SETTINGS > FOLDERS."))
        assertEquals("Export one any time in Settings > Settings file.", en("Export one any time in SETTINGS > SETTINGS FILE."))
        assertEquals("Add to Steam", en("ADD TO STEAM"))
        assertEquals("Sign in any time in Settings > ScreenScraper.", en("Sign in any time in SETTINGS > SCREENSCRAPER."))
        assertEquals("Turn on the HUD in Settings > HUD", en("Turn on the HUD in SETTINGS > HUD"))
        assertEquals("Puoi cambiarlo più tardi in Opzioni > Cartelle.", ModernCase.of("Puoi cambiarlo più tardi in OPZIONI > CARTELLE.", AppLanguage.IT))
    }

    @Test fun germanKeepsItsNounsCapitalised() {
        assertEquals("Zurück zum Spiel", ModernCase.of("ZURÜCK ZUM SPIEL", AppLanguage.DE))
        assertEquals("ゲーム", ModernCase.of("ゲーム", AppLanguage.JA))
    }

    @Test fun eachPartOfAHyphenatedNameGetsACapital() {
        fun de(s: String) = ModernCase.of(s, AppLanguage.DE)
        assertEquals("Top-Äther", de("TOP-ÄTHER"))
        assertEquals("Top-Genesung", de("TOP-GENESUNG"))
        assertEquals("X-Angriff", de("X-ANGRIFF"))
        assertEquals("KP-Plus", de("KP-PLUS"))
        assertEquals("AP-Plus", de("AP-PLUS"))
        assertEquals("EP-Teiler", de("EP-TEILER"))
        assertEquals("?-Öffner", de("?-ÖFFNER"))
        assertEquals("L.-Schlüssel", de("L.-SCHLÜSSEL"))
        assertEquals("K1-Schlüssel", de("K1-SCHLÜSSEL"))
        assertEquals("Pokémon-Haus", de("POKéMON-HAUS"))
        assertEquals("3DS-Daten", de("3DS-DATEN"))
        assertEquals("Item-Pop-ups", de("ITEM-POP-UPS"))
        assertEquals("ROM-SHA-1", de("ROM-SHA-1"))
        assertEquals("Ho-Oh", en("HO-OH"))
        assertEquals("Will-O-Wisp", en("WILL-O-WISP"))
        assertEquals("Wi-Fi", en("WI-FI"))
        assertEquals("Auto-run", en("AUTO-RUN"))
        assertEquals("Bourg-en-Vol", ModernCase.of("BOURG-EN-VOL", AppLanguage.FR))
        // A preposition inside a label stays small: battle INFO's "Schwach gegen".
        assertEquals("Schwach gegen", de("SCHWACH GEGEN"))
    }

    @org.junit.Test fun namesKeepSmallWordsSmall() {
        org.junit.Assert.assertEquals("Pokémon Heart and Soul", ModernCase.of("POKéMON HEART AND SOUL", AppLanguage.EN))
        org.junit.Assert.assertEquals("Ruins of Alph", ModernCase.of("RUINS OF ALPH", AppLanguage.EN))
    }

    @Test
    fun aPluralsEndingInBracketsStaysSmall() {
        assertEquals("5 state(s) · 1.9 MB", ModernCase.of("5 STATE(S) · 1.9 MB", AppLanguage.EN))
        assertEquals("2 game(s)", ModernCase.of("2 GAME(S)", AppLanguage.EN))
    }
}
