package com.pokedaisy.app

import android.content.Context

/** Previews fetch nothing: the official kits' list is never read (OfficialKitSync on Android). */
object OfficialKitSync {
    fun syncIfDue(context: Context, onChanged: () -> Unit) {}
}
