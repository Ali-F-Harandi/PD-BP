package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.i18n.tk

/**
 * SETTINGS > ROTATION (com.pokedaisy.app.Prefs.gameRotation, 1.7.2): which way a game turns on a device with one screen.
 * AUTO follows the device (its own rotation lock too); SIDEWAYS and UPRIGHT keep the game that way whatever the device
 * says (either side up). Two screens always keep the game sideways, so there's no row there. [id] is what Prefs keeps;
 * [label] stays English, the rows translate it.
 */
enum class GameRotation(val id: Int, val label: String) {
    AUTO(0, tk("AUTO")),
    SIDEWAYS(1, tk("SIDEWAYS")),
    UPRIGHT(2, tk("UPRIGHT"));

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: AUTO
    }
}
