package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.GuideRomSource
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.WildPin
import com.pokedaisy.app.companion.data.wildSetOf
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Shared WILD PIN lifecycle controller used by both Android and iOS:
 * - Reads map encounter slots off the UI thread and installs the pin through [GamePlayerLook.selectPin]
 * - Clears the pin automatically when its wild battle begins (holding achievements paused until the battle ends)
 * - Unpins automatically when the player leaves the pinned map
 */
class GameWildPin(
    private val snapshot: () -> SnapshotView,
    private val selectPin: (WildPin.Pin?) -> Unit,
    private val clearPin: (WildPin.Pin) -> Boolean,
    private val currentPin: () -> WildPin.Pin?,
    private val coop: () -> Boolean,
    private val deliver: (() -> Unit) -> Unit,
    private val onAchievementsActive: (Boolean) -> Unit = {},
    private val readSlots: (
        tables: com.pokedaisy.app.companion.data.GuideTables,
        method: WildPin.Method,
        group: Int,
        num: Int,
        set: Int,
    ) -> WildPin.Slots? = GuideRomSource::pinSlots,
    ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val requestGen = atomic(0L)
    private var pinWasBattling = false
    private var pinInstalled = false
    private var pinBattleHold = false
    private var attachedHost: WildPins.Host? = null

    fun createHost(): WildPins.Host = WildPins.Host(::pin, ::unpin, coop).also { attachedHost = it }

    fun pin(method: WildPin.Method, species: Int) {
        val snap = snapshot()
        val t = snap.guideTables ?: return
        if (!WildPin.offered(t)) return
        if (WildPin.blocked(Nuzlocke.on, snap.inBattle, coop = coop()) != null) return
        val group = snap.mapGroup
        val num = snap.mapNum
        val set = t.wildSetOf(group, num, snap.progress)
        val gen = requestGen.incrementAndGet()
        scope.launch {
            val pin = runCatching {
                readSlots(t, method, group, num, set)?.let { WildPin.pin(species, group, num, set, it) }
            }.getOrNull()
            if (pin == null) {
                Logs.i("wild pin: species $species isn't in $group.$num's $method slots")
                return@launch
            }
            deliver {
                if (requestGen.value != gen) return@deliver
                val now = snapshot()
                if (WildPin.blocked(Nuzlocke.on, now.inBattle, coop = coop()) != null) return@deliver
                if (!pin.onMap(now.mapGroup, now.mapNum)) return@deliver
                WildPins.setPinned(pin)
                selectPin(pin)
            }
        }
    }

    fun unpin() {
        requestGen.incrementAndGet()
        WildPins.setPinned(null)
        selectPin(null)
    }

    /** Called on the emulator thread from [GamePlayerLook]'s `onPinResult`. */
    fun onPinResult(requested: WildPin.Pin?, installed: Boolean) {
        pinInstalled = installed
        syncAchievements()
        if (requested != null && !installed) notifyEnded(requested)
    }

    /** Called on the emulator thread once per advancing GBA frame. */
    fun onFrame(battling: Boolean, readBattleTypeFlags: () -> Int?) {
        val pin = currentPin()
        if (pin != null && WildPin.endsNow(pinWasBattling, battling, readBattleTypeFlags)) {
            Logs.i("wild pin: its battle started, the map's slots go back")
            pinBattleHold = true
            if (clearPin(pin)) notifyEnded(pin)
        }
        if (pinBattleHold && pinWasBattling && !battling) {
            pinBattleHold = false
            syncAchievements()
        }
        pinWasBattling = battling
    }

    /** Called after each companion sample; drops the pin if the player moved to a different map. */
    fun observeSnapshot(snap: SnapshotView) {
        WildPins.pinned?.let { p ->
            if (snap.connected && !p.onMap(snap.mapGroup, snap.mapNum)) deliver { unpin() }
        }
        deliver { WildPins.observe(snap) }
    }

    /** Resets emulator-thread battle/install tracking across core restarts or state loads. */
    fun resetCoreState() {
        requestGen.incrementAndGet()
        pinInstalled = false
        pinBattleHold = false
        pinWasBattling = false
        syncAchievements()
    }

    fun close() {
        requestGen.incrementAndGet()
        scope.cancel()
        if (attachedHost != null && WildPins.host === attachedHost) {
            WildPins.host = null
        }
        attachedHost = null
        WildPins.setPinned(null)
        resetCoreState()
    }

    private fun notifyEnded(pin: WildPin.Pin) {
        deliver {
            if (WildPins.pinned === pin) WildPins.setPinned(null)
        }
    }

    private fun syncAchievements() {
        runCatching { onAchievementsActive(pinInstalled || pinBattleHold) }
    }
}
