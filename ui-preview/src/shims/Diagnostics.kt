package com.pokedaisy.app

// Desktop stand-in for the app's Diagnostics.kt (no logcat or session logs here): the lines a screen notes for the bug
// report's log go nowhere.
object Diagnostics {
    const val TAG = "pokedaisy/diag"

    @Suppress("UNUSED_PARAMETER")
    fun note(priority: Int, tag: String, line: String) {}
}
