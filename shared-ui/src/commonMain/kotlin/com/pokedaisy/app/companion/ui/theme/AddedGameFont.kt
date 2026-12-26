package com.pokedaisy.app.companion.ui.theme

import com.pokedaisy.app.companion.GameFont
import com.pokedaisy.app.companion.GameFonts

/** GAME FONT in a font from the player's own file (MY LOOK's, [CustomLook.fonts]), kept by the file's name. */
data class AddedGameFont(val font: CustomFont) : GameFont {
    override val id get() = GameFonts.ADDED + font.file.name
    override val label get() = font.label
}

/** What GAME FONT's pick-list draws [label] in: itself, where the app's own text can wear it. */
fun gameFontDrawnIn(label: String): FontChoice? =
    (AppFont.entries - AppFont.CUSTOM).firstOrNull { it.label == label } ?: CustomLook.fonts.firstOrNull { it.label == label }
