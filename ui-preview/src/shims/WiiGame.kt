package com.pokedaisy.app.wii

/** Stand-in for the Wii game screen (behind FeatureFlags.wii, off in the preview): the library names it. */
class WiiGameActivity : androidx.activity.ComponentActivity() {
    companion object {
        const val EXTRA_DISC = "disc"
    }
}

