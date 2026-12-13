package com.pokedaisy.app.achievements

import com.pokedaisy.app.companion.RaProxy
import android.content.Context
import androidx.compose.runtime.mutableStateOf

/**
 * Desktop stand-in for the app's achievements/RaOfflineProxy.kt (it asks another Android app's provider): installed and
 * chosen, its proxy running offline with three unlocks waiting, so both screens' rows show as a player using it sees
 * them. A tap flips it, as the real one does.
 */
object RaOfflineProxy {
    const val AUTHORITY = "com.raofflineproxy.config"
    private val running = RaProxy.Status("127.0.0.1:8080", online = false, pending = 3)
    val choice = mutableStateOf<RaProxy.Choice?>(RaProxy.Choice(chosen = true, status = running))
    fun watch(context: Context) {}
    fun refresh(context: Context) {}
    fun set(context: Context, on: Boolean) { choice.value = RaProxy.Choice(on, running) }
    fun shouldAsk(context: Context): Boolean = false
    fun applyForSession(context: Context) {}
    fun lookup(context: Context): String? = null
}
