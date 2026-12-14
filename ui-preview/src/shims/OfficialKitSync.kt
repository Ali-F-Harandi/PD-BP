package com.pokedaisy.app

import android.content.Context

/** Previews fetch nothing: the official kits' list is never read (OfficialKitSync on Android). */
object OfficialKitSync {
    fun syncIfDue(context: Context, onChanged: () -> Unit) {}
    fun fetch(url: String, max: Int): ByteArray = throw com.pokedaisy.app.companion.kits.KitError("previews are offline")
    fun getOne(context: Context, id: String): com.pokedaisy.app.companion.kits.GameKit =
        throw com.pokedaisy.app.companion.kits.KitError("previews are offline")
}
