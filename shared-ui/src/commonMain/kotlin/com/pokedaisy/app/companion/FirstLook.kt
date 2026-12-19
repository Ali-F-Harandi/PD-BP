package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs

/**
 * The look a player starts 1.7.0 on, decided once at app start (PokeDaisyApp, before any screen reads the look):
 * - a **new install** starts on VIEW MODERN, its font with it (the user's call, 2026-11-28); no one-time look windows;
 * - a player **updating** keeps the view they had (RETRO: there was no other) and is asked once on the Library to try
 *   CUSTOMIZE (`CustomizeIntro`), which took the place of VIEW's own pick (`AppViewIntro`).
 * Behind [FlaggedFeatures.modernLook]: while it's off nothing is decided, so it runs when the batch ships.
 */
object FirstLook {
    /** [Prefs.customizeAsk]: the ask is due; put off once (LATER: due on the next start, without LATER); answered. */
    const val ASK_DUE = 0
    const val ASK_LATER = 1
    const val ASK_DONE = 2

    // AppView.MODERN's and AppFont.MODERN's stored numbers (this file doesn't see the screens' code; FirstLookTest checks them).
    internal const val VIEW_MODERN = 1
    internal const val FONT_MODERN = 5

    /** [freshInstall]: the app was never installed here before (its first install is its last update). */
    fun settle(prefs: Prefs, freshInstall: Boolean) {
        if (!FlaggedFeatures.modernLook || prefs.lookSettled) return
        if (freshInstall) {
            // What AppViews.set(MODERN) writes: the view, its font, and the font RETRO goes back to.
            prefs.appFontRetro = prefs.appFont
            prefs.appFont = FONT_MODERN
            prefs.appView = VIEW_MODERN
            prefs.customizeAsk = ASK_DONE
        } else {
            prefs.customizeAsk = ASK_DUE
        }
        // VIEW's own pick isn't asked any more: a new install is on MODERN, an update gets CUSTOMIZE's ask.
        prefs.appViewAsked = true
        prefs.lookSettled = true
    }

    /** The Library asks about CUSTOMIZE now ([Prefs.customizeAsk] due or put off). */
    fun askDue(prefs: Prefs): Boolean = FlaggedFeatures.modernLook && prefs.customizeAsk != ASK_DONE
}
