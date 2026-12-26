package com.pokedaisy.app.companion

/** What GAME FONT can be: one of ours ([DialogueFont]) or a font the player added
 * ([com.pokedaisy.app.companion.ui.theme.AddedGameFont]). Kept by [id]. */
interface GameFont {
    val id: String
    val label: String
}

/**
 * SETTINGS > GAME FONT: the letters on the game's screens. The host reads the line being said with
 * [com.pokedaisy.app.companion.data.DialogueReader] and draws it over the box, and finds every other text on the picture by the
 * game's own fonts ([com.pokedaisy.app.companion.data.ScreenText]). The fonts are FONT TYPE's smooth ones under its names (so the
 * pick-list draws each in itself) and a narrow one. Behind [FlaggedFeatures.accessibility].
 */
enum class DialogueFont(override val id: String, override val label: String) : GameFont {
    GAME("game", "GAME'S OWN"),
    MODERN("modern", "MODERN"),
    SMOOTH("smooth", "SMOOTH"),
    SMOOTH_BOLD("smooth_bold", "SMOOTH BOLD"),
    OPEN_DYSLEXIC("open_dyslexic", "OPENDYSLEXIC"),
    OPEN_DYSLEXIC_BOLD("open_dyslexic_bold", "OPENDYSLEXIC BOLD"),
    SYSTEM("system", "SYSTEM"),
    /** The device's condensed sans-serif: long lines at full size. */
    NARROW("narrow", "NARROW"),
}

object GameFonts {
    /** An added font's id starts with this; no font of ours has it in its id. */
    const val ADDED = "file:"

    /** The player's own fonts, from the look that keeps them ([com.pokedaisy.app.companion.ui.theme.CustomLook] sets it). */
    var added: () -> List<GameFont> = { emptyList() }

    /** The pick-list: ours, then the player's. */
    fun menu(): List<GameFont> = DialogueFont.entries + added()

    /** The font kept as [id]. An added one that's gone is SMOOTH: still easier to read than the game's, which is what was asked for. */
    fun of(id: String?): GameFont = when {
        id == null -> DialogueFont.GAME
        id.startsWith(ADDED) -> added().firstOrNull { it.id == id } ?: DialogueFont.SMOOTH
        else -> DialogueFont.entries.firstOrNull { it.id == id } ?: DialogueFont.GAME
    }

    fun labelled(label: String): GameFont = menu().firstOrNull { it.label == label } ?: DialogueFont.GAME
}
