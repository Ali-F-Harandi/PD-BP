package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** SETTINGS > WEB COMPANION's side of the app (the companion in a browser on the same network), set by the Android app;
 * null [host] = no game running, so there's no companion to show. */
object WebCompanionControl {
    interface Host {
        fun turn(on: Boolean)
        /** Copies [address], saying so. */
        fun copyAddress()
    }

    /** This app has the feature: the rows show (Android). */
    var supported by mutableStateOf(false)
    var host by mutableStateOf<Host?>(null)
    /** "http://192.168.1.20:8422/k7mq3xpd/" while it's on. */
    var address by mutableStateOf<String?>(null)
}
