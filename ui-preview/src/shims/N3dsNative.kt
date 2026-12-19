package com.pokedaisy.app.n3ds

/** Stand-in for the 3DS core's download check (N3dsNative.kt): the preview never runs a 3DS game. */
object N3dsNative {
    fun missingPack(context: android.content.Context): com.pokedaisy.app.NativePacks.Pack? = null
    fun adrenoGpu(): Boolean = false
}
