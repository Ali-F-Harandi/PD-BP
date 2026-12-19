package com.pokedaisy.app

import android.content.Context

/** The app's AppToast: its message window is shot on its own (render/AppMessageShots.kt), so here a show is a no-op. */
object AppToast {
    const val SHORT_MS = 2000L
    const val LONG_MS = 3500L

    @Suppress("UNUSED_PARAMETER")
    fun show(context: Context, text: CharSequence, long: Boolean = false) {}
}
