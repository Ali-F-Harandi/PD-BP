package com.pokedaisy.app.companion.i18n

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** A status tag's letters ([statusTag]): the German games' in German, the app's own elsewhere. */
class StatusTagTest {
    private val labels = listOf("FNT", "PSN", "TOX", "PAR", "SLP", "BRN", "FRZ")

    @After fun reset() = L10n.apply("EN", null)

    @Test fun germanReadsAsTheGermanGames() {
        L10n.apply("DE", null)
        assertEquals(listOf("BSG", "GIF", "GIF", "PAR", "SLF", "BRT", "GFR"), labels.map(::statusTag))
        // VIEW MODERN draws a tag in capitals too.
        assertEquals(listOf("BSG", "GIF", "GIF", "PAR", "SLF", "BRT", "GFR"), labels.map { ModernCase.of(statusTag(it)) })
    }

    @Test fun everywhereElseAsItWas() {
        for (code in listOf("EN", "FR", "JA")) {
            L10n.apply(code, null)
            assertEquals(labels, labels.map(::statusTag))
        }
        L10n.apply("DE", null)
        assertEquals(listOf("PKRS", ""), listOf("PKRS", "").map(::statusTag))
    }
}
