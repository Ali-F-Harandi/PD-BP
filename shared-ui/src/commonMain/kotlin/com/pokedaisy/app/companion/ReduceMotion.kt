package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.i18n.tk

/** SETTINGS > REDUCE MOTION; [id] is what Prefs keeps. */
enum class ReduceMotionMode(val id: Int, val label: String) {
    AUTO(0, tk("AUTO")), ON(1, tk("ON")), OFF(2, tk("OFF"));

    fun next() = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/**
 * The app holds still: nothing slides, grows, drifts or bounces on either screen, and FLY goes straight there whatever FLY
 * STYLE says. AUTO (the default) follows the device's own switch ([system]: Android's Remove animations). It changes
 * nothing in the game's own picture. Fades stay: they move nothing. New motion asks [still], which LIGHT COMPANION (a slow
 * device) turns on too.
 */
object ReduceMotion {
    var mode by mutableStateOf(ReduceMotionMode.AUTO)

    /** The device asks for less motion; set by the host at start and whenever a screen comes back. */
    var system by mutableStateOf(false)

    val on: Boolean get() = FlaggedFeatures.accessibility && when (mode) {
        ReduceMotionMode.ON -> true
        ReduceMotionMode.OFF -> false
        ReduceMotionMode.AUTO -> system
    }

    /** Where a change of [mode] is kept (SharedStartup: Prefs.reduceMotion). */
    var onChange: ((ReduceMotionMode) -> Unit)? = null

    fun set(m: ReduceMotionMode) {
        mode = m
        onChange?.invoke(m)
    }

    /** No motion now, for either reason. */
    val still: Boolean get() = on || LightCompanion.on
}
