package com.pokedaisy.app.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** What connection the device has now, for MOBILE DATA (ROMs wait for Wi-Fi unless the player said EVERYTHING). */
object CloudNet {
    enum class Kind { NONE, METERED, UNMETERED }

    fun kind(context: Context): Kind {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return Kind.UNMETERED
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return Kind.NONE) ?: return Kind.NONE
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return Kind.NONE
        return if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) Kind.UNMETERED else Kind.METERED
    }
}
