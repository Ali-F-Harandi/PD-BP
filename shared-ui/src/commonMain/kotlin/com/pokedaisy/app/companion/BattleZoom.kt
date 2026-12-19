package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.i18n.tk

/**
 * BATTLE ZOOM (SETTINGS, DS and 3DS games): a battle's 3D drawn further back, so the Pokemon stand smaller and more of the
 * field shows, while the game's boxes, text and menus (2D) keep their size and place. DS: melonDS's view of the 3D
 * (GPU3D::PkZoom, set by nds/pk_nds.cpp in a battle that's all 3D: Black, White and their sequels); 3DS: the top screen's
 * 3D draws (Azahar, video_core/pk_wide.h) while the session reads a battle. Eased in and out over a quarter of a second.
 * docs/plans/3ds-expand-battle-zoom.md.
 */
object BattleZoom {
    /** The choices, in percent: 100 = OFF (the game's own view). */
    val STEPS = listOf(100, 125, 150)

    fun label(percent: Int): String = when {
        percent <= 100 -> tk("OFF")
        percent % 100 == 0 -> "${percent / 100}x"
        percent % 10 == 0 -> "${percent / 100}.${percent % 100 / 10}x"
        else -> "${percent / 100}.${(percent % 100).toString().padStart(2, '0')}x"
    }

    fun labels(): List<String> = STEPS.map(::label)

    /** [label]'s step back (OFF for anything else). */
    fun fromLabel(label: String): Int = STEPS.firstOrNull { label(it) == label } ?: 100
}
