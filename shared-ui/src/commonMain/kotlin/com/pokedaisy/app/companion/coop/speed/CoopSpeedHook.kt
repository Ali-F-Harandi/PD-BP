package com.pokedaisy.app.companion.coop.speed

import com.pokedaisy.app.companion.coop.CoopLink
import com.pokedaisy.app.companion.coop.CoopPair
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * FAST FORWARD TOGETHER's side of a game run's speed ([com.pokedaisy.app.companion.GameRuntime.coopSpeed]), the same on every
 * host: the running [CoopSpeed] (null = no co-op link), the speed both games run at ([shared], null = the player's own rules)
 * and the rules the engine's requested / SMART speeds go through. [step] runs once a loop turn on the emu thread.
 */
class CoopSpeedHook {
    /** The co-op shared speed of the running game, set by [CoopSpeedRunner]; null = no co-op link. */
    @Volatile var speed: CoopSpeed? = null
    /** The speed both linked games run at ([CoopSpeed.engineSpeed], read each loop turn); null = the player's own rules. */
    @Volatile var shared: Float? = null
        private set

    /**
     * Once a loop turn (also while a hold runs no frame): tells [speed] whether our SMART slows us, then takes its speed.
     * True = a shared speed just ended (link dropped, co-op closed): the host puts the player back on their own rules at 1x.
     */
    fun step(smartMode: Boolean, requested: Float, localSmartSlows: Boolean): Boolean {
        val cs = speed
        cs?.onFrame(SharedSpeedRules.localSlowedToSend(smartMode, requested, localSmartSlows))
        val was = shared
        shared = cs?.engineSpeed
        return was != null && shared == null
    }

    /** The speed asked for: the shared one while there is one, else the player's own ([solo]). */
    fun requested(solo: Float): Float = SharedSpeedRules.requested(shared, solo)

    /** Under a shared speed: whether the engine holds 1x now (ours or the partner's SMART); null = no shared speed, the host's own rule. */
    fun slowed(requested: Float, smartMode: Boolean, localSmartSlows: Boolean): Boolean? =
        shared?.let { SharedSpeedRules.slowed(it, requested, smartMode, localSmartSlows, speed?.partnerSlowed == true) }
}

/**
 * The co-op shared speed of a running game, for every host: [start] makes the [CoopSpeed] once the game's pairing is adopted
 * (beside the story lock) and feeds it the link's messages on [scope]; [stop] lets it go, its close run by the host's emu thread.
 * [takes] is the one gate in front of every speed control.
 */
class CoopSpeedRunner(private val scope: CoroutineScope) {
    private val _speed = MutableStateFlow<CoopSpeed?>(null)
    val speed: StateFlow<CoopSpeed?> = _speed.asStateFlow()
    private var receive: Job? = null

    /** The game run's hook the engine reads (set once both exist, in either order). */
    var hook: CoopSpeedHook? = null
        set(value) {
            if (field !== value) field?.speed = null
            field = value
            value?.speed = _speed.value
        }

    fun start(link: CoopLink, pair: CoopPair, clock: () -> Long, battleBusy: () -> Boolean) {
        stop { it() }
        val s = CoopSpeed(link, pair.ownSave.key, pair.partner.save.key, clock, battleBusy)
        _speed.value = s
        hook?.speed = s
        receive = scope.launch { link.messages.collect(s::onMessage) }
    }

    /** No co-op speed any more; [closeOn] runs the close (the host's emu thread). The engine ends the shared speed on its next turn. */
    fun stop(closeOn: (() -> Unit) -> Unit) {
        receive?.cancel()
        receive = null
        val s = _speed.value ?: return
        _speed.value = null
        hook?.speed = null
        closeOn { s.close() }
    }

    /**
     * A speed control while a co-op shared speed rules (connected, or a joined battle's drop wait): true = taken, the engine left
     * alone. A press opens FAST FORWARD TOGETHER's pick-list through [open] while [connected]; a release, or any press during the
     * drop wait, does nothing. False = solo, the control works as always (a paired player whose partner is offline included).
     */
    fun takes(control: SpeedControl, pressed: Boolean, connected: Boolean, open: (CoopSpeed) -> Unit): Boolean {
        if (hook?.shared == null) return false
        val s = _speed.value
        if (s != null && connected && SpeedControlRoute.opensPicker(control, pressed, linked = true)) open(s)
        return true
    }
}
