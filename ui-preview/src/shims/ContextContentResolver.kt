package com.pokedaisy.app

/** The app reads `context.contentResolver` (EXPORT SAVE): the data module's Context has none, so the app's own package gets
 * one here (an activity's member wins over it). The preview never writes through it. */
val android.content.Context.contentResolver: android.content.ContentResolver get() = android.content.ContentResolver()
