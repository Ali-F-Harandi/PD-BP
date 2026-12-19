package com.pokedaisy.app.wii

/** Stand-in for the player's Wii keys (WiiKeys.kt): none in the preview, and none can be added. */
object WiiKeys {
    const val SIZE = 0x400
    enum class Problem { NOT_KEYS_BIN, NOT_RETAIL }
    fun present(context: android.content.Context): Boolean = false
    fun install(context: android.content.Context, bytes: ByteArray): Problem? = Problem.NOT_KEYS_BIN
}
