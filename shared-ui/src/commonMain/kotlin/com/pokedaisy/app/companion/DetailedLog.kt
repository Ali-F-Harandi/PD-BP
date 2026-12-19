package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.diag.Trail

/**
 * SETTINGS > DETAILED LOG, on both screens ([Trail] has what it writes): on by itself in a beta and a debug build, off in a
 * full version, until the player picks. Compose state, so both screens' rows follow.
 */
object DetailedLog {
    var on by mutableStateOf(false)
        private set
    private var save: (Boolean) -> Unit = {}

    /** At app start; [beta] = this build is a beta, a release candidate or a debug build. */
    fun load(prefs: Prefs, beta: Boolean) {
        save = prefs::setDetailedLog
        on = prefs.detailedLog(beta)
        Trail.on = on
    }

    fun set(value: Boolean) {
        if (value == on) return
        on = value
        save(value)
        // The turn itself is the last line before it goes quiet, the first once it's on.
        if (value) Trail.on = true
        Trail.write("detailed log ${if (value) "on" else "off"}")
        Trail.on = value
    }
}
