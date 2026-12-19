package com.pokedaisy.app.companion

/**
 * SETTINGS > COMPANION BUTTON: which of the buttons that open the companion show. [topShown] covers the one-screen white
 * edge tab and the HUD's COMPANION; [switchShown] covers a DS / 3DS game's COMPANION / GAME SCREEN switch under its touch
 * screen (the second display, or the one-screen pane). BACK, the COMPANION hotkey and the QUICK MENU open it whatever this says.
 */
enum class CompanionButton(val id: Int, val label: String) {
    ON(0, "ON"),
    BOTTOM_SCREEN_ONLY(1, "BOTTOM SCREEN ONLY"),
    OFF(2, "OFF");

    val topShown: Boolean get() = this == ON
    val switchShown: Boolean get() = this != OFF

    companion object {
        fun of(id: Int): CompanionButton = entries.firstOrNull { it.id == id } ?: ON
    }
}
