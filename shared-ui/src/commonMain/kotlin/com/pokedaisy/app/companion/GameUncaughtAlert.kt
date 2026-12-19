package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.UncaughtAlert
import com.pokedaisy.app.companion.data.battleMenuUp
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** One loaded game's UNCAUGHT ALERT ([UncaughtAlert]): its switch and its battle latch, shared by the settings and sample threads. */
class GameUncaughtAlert(private val prefs: Prefs) {
    data class Alert(val name: String) {
        fun message() = tr("Not caught yet: {0}!", name)
    }

    private val lock = SynchronizedObject()
    private var enabled = prefs.uncaughtAlert
    private var alert = UncaughtAlert()

    val on: Boolean get() = synchronized(lock) { enabled }

    fun start() = synchronized(lock) {
        enabled = prefs.uncaughtAlert
        alert = UncaughtAlert()
    }

    fun set(on: Boolean) = synchronized(lock) {
        if (on == enabled) return@synchronized
        prefs.uncaughtAlert = on
        enabled = on
        alert = UncaughtAlert()
    }

    fun observe(snapshot: SnapshotView): Alert? = synchronized(lock) {
        if (!enabled || !snapshot.connected) return@synchronized null
        alert.sample(snapshot.inBattle, snapshot.isTrainerBattle, snapshot.battleOpponent, UncaughtAlert.caughtOf(snapshot), battleMenuUp(snapshot), UncaughtAlert.dexOf(snapshot))
            ?.let { Alert(it.shownName) }
    }

    companion object {
        const val NOTICE_MILLIS = 6000L

        /** The game's Pokédex flags are read: the alert can tell a caught foe from one that isn't. */
        fun reads(snap: SnapshotView): Boolean = UncaughtAlert.caughtOf(snap) != null
    }
}
