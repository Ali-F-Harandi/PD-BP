package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.time.TimeSource

/**
 * A DEX entry asked for from outside the companion (the HUD's WILD: a tapped icon), which can be another composition on
 * another screen. [CompanionScreen] takes the request ([take]) and opens the DEX tab on it; the host shows the companion
 * when it isn't up. A request no companion took within [STALE] is dropped, so a companion opened later doesn't jump.
 */
object DexJump {
    class Request(val national: Int, val species: Int, val at: TimeSource.Monotonic.ValueTimeMark)

    var request by mutableStateOf<Request?>(null)
        private set

    /** [species]: the form to show of it ([DexUiState.form]). */
    fun open(national: Int, species: Int) {
        if (national > 0) request = Request(national, species, TimeSource.Monotonic.markNow())
    }

    /** [r] to open, once; null = too old. */
    fun take(r: Request): Request? {
        if (request === r) request = null
        return r.takeIf { r.at.elapsedNow() < STALE }
    }

    private val STALE = kotlin.time.Duration.parse("5s")
}
