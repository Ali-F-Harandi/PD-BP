package com.pokedaisy.app.companion.coop.speed

import com.pokedaisy.app.companion.coop.CoopLink
import com.pokedaisy.app.companion.coop.CoopMessage
import com.pokedaisy.app.companion.coop.CoopState
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the shared-speed prompts show. Speeds are x100 (100 = 1x). */
data class CoopSpeedUi(
    val shared: Int = 100,
    /** The FAST FORWARD TOGETHER pick-list is open. */
    val picking: Boolean = false,
    /** The partner wants this speed: YES / NO. */
    val asked: Int? = null,
    /** We asked for this speed and wait for the partner's answer. */
    val waitingFor: Int? = null,
    val notice: SpeedNotice? = null,
)

/** Why our request came to nothing. */
enum class SpeedNotice { DECLINED, NO_ANSWER }

interface CoopSpeedActions {
    fun openPicker()
    fun closePicker()
    fun request(speed: Int)
    fun accept()
    fun decline()
    fun clearNotice()
}

/**
 * The speed two linked players share: one asks, the other says YES / NO, both run what was agreed.
 *
 * Threads, like [com.pokedaisy.app.CoopLock]: [onMessage] may come from any thread (it only queues), the actions come from
 * the UI thread (they only queue too), and every change happens in [onFrame] on the emu thread, once a loop turn. [ui] is
 * published at the end of each [onFrame]; [engineSpeed] and [partnerSlowed] are what the engine reads.
 *
 * Rules: one request at a time, either side's; it waits [TIMEOUT_MS] for an answer, then counts as NO for both. Two requests
 * crossing: the side with the smaller peer key keeps its own, the other drops its own and is asked. Each change of the shared
 * speed (and each connect) sends a STATE, so does each wait or ask that ends with no change, and one goes out every
 * [STATE_REPEAT_MS] while nothing waits; a STATE that differs while nothing waits settles both on the lower speed. A dropped
 * link ends it all: the shared speed goes back to 1x (and [engineSpeed] to null, solo rules) except during a joined battle,
 * which holds 1x.
 */
class CoopSpeed(
    private val link: CoopLink,
    private val ownKey: String,
    private val partnerKey: String,
    private val clock: () -> Long,
    /** A joined battle is still running (its drop wait included): no solo speed until it ends. */
    private val battleBusy: () -> Boolean,
) : CoopSpeedActions {
    private sealed interface Action {
        object OpenPicker : Action
        object ClosePicker : Action
        data class Request(val speed: Int) : Action
        object Accept : Action
        object Decline : Action
        object ClearNotice : Action
    }

    private val lock = SynchronizedObject()
    private val queueLock = SynchronizedObject()
    private val inbox = ArrayDeque<CoopMessage>()
    private val actions = ArrayDeque<Action>()
    private val _ui = MutableStateFlow(CoopSpeedUi())
    val ui: StateFlow<CoopSpeedUi> = _ui.asStateFlow()

    /** What the engine runs: the shared speed while linked; 1x while a joined battle outlives the link; null = solo rules. */
    @Volatile var engineSpeed: Float? = null
        private set

    /** The partner's SMART is slowing their game (refreshed within [PARTNER_SLOWED_STALE_MS]). */
    @Volatile var partnerSlowed: Boolean = false
        private set

    @Volatile private var closed = false
    private var connected = false
    private var shared = 100
    private var picking = false
    private var notice: SpeedNotice? = null

    private var nextId = 0
    private var waitingFor: Int? = null
    private var waitingId = 0
    private var waitingSince = 0L

    private var asked: Int? = null
    private var askedId = 0
    private var askedSince = 0L

    private var stateSentAt = 0L

    private var slowedSent = false
    private var slowedSentAt = 0L
    private var partnerSlowedOn = false
    private var partnerSlowedAt = 0L

    fun onMessage(m: CoopMessage) {
        if (!closed && m.type in 0x0400..0x04FF) synchronized(queueLock) { inbox.addLast(m) }
    }

    override fun openPicker() = post(Action.OpenPicker)
    override fun closePicker() = post(Action.ClosePicker)
    override fun request(speed: Int) = post(Action.Request(speed))
    override fun accept() = post(Action.Accept)
    override fun decline() = post(Action.Decline)
    override fun clearNotice() = post(Action.ClearNotice)

    private fun post(a: Action) { if (!closed) synchronized(queueLock) { actions.addLast(a) } }

    private fun nextMessage(): CoopMessage? = synchronized(queueLock) { inbox.removeFirstOrNull() }
    private fun nextAction(): Action? = synchronized(queueLock) { actions.removeFirstOrNull() }

    /** Emu thread, once a loop turn. [localSlowed]: our own SMART is slowing our game now. */
    fun onFrame(localSlowed: Boolean): Unit = synchronized(lock) {
        if (closed) return
        val now = clock()
        val isConnected = link.state.value is CoopState.Connected
        if (!isConnected) {
            if (connected) dropped()
            synchronized(queueLock) { inbox.clear() }
        } else if (!connected) {
            sendState(now)
            slowedSent = false
        }
        connected = isConnected

        if (connected) {
            // Before the inbox: an answer that came after the 10 s is too late, even in the frame that times it out.
            if (waitingFor != null && now - waitingSince > TIMEOUT_MS) {
                waitingFor = null
                notice = SpeedNotice.NO_ANSWER
                sendState(now)
            }
            if (asked != null && now - askedSince > TIMEOUT_MS) { asked = null; sendState(now) }
            while (true) {
                val m = nextMessage() ?: break
                CoopSpeedWire.decode(m.type, m.payload)?.let { handle(it, now) }
            }
        }
        while (true) apply(nextAction() ?: break, now)

        if (connected) {
            // A STATE now and then, so two sides that missed one another's settle even when nothing else is said.
            if (waitingFor == null && asked == null && now - stateSentAt >= STATE_REPEAT_MS) sendState(now)
            if (localSlowed != slowedSent || (localSlowed && now - slowedSentAt >= SLOWED_REPEAT_MS)) {
                send(SpeedMsg.Slowed(localSlowed))
                slowedSent = localSlowed
                slowedSentAt = now
            }
        }
        partnerSlowed = connected && partnerSlowedOn && now - partnerSlowedAt <= PARTNER_SLOWED_STALE_MS
        engineSpeed = when {
            connected -> shared / 100f
            battleBusy() -> 1f
            else -> null
        }
        publish()
    }

    private fun dropped() {
        waitingFor = null
        asked = null
        picking = false
        shared = 100
        partnerSlowedOn = false
    }

    private fun handle(m: SpeedMsg, now: Long) {
        when (m) {
            is SpeedMsg.Request -> {
                if (waitingFor != null) {
                    if (ownKey < partnerKey) return   // ours wins: theirs is dropped on their side
                    waitingFor = null                 // theirs wins: ours goes, no notice
                    sendState(now)
                }
                asked = m.speed
                askedId = m.id
                askedSince = now
                picking = false
            }
            is SpeedMsg.Answer -> {
                val want = waitingFor ?: return
                if (m.id != waitingId) return
                waitingFor = null
                if (m.accepted) settle(want, now) else { notice = SpeedNotice.DECLINED; sendState(now) }
            }
            is SpeedMsg.Slowed -> {
                partnerSlowedOn = m.on
                partnerSlowedAt = now
            }
            is SpeedMsg.State -> {
                if (waitingFor != null || asked != null || m.speed == shared) return
                // The lower wins on both sides: we take theirs, or tell them ours, and the next STATE matches.
                if (m.speed < shared) settle(m.speed, now) else sendState(now)
            }
        }
    }

    private fun apply(a: Action, now: Long) {
        when (a) {
            Action.OpenPicker -> if (connected && waitingFor == null && asked == null) picking = true
            Action.ClosePicker -> picking = false
            is Action.Request -> {
                if (!connected || waitingFor != null || asked != null || a.speed !in CoopSpeedWire.SPEEDS) return
                picking = false
                if (a.speed == shared) return
                nextId = (nextId + 1) and 0xFF
                waitingId = nextId
                waitingFor = a.speed
                waitingSince = now
                notice = null
                send(SpeedMsg.Request(waitingId, a.speed))
            }
            Action.Accept -> {
                val speed = asked ?: return
                asked = null
                send(SpeedMsg.Answer(askedId, true))
                settle(speed, now)
            }
            Action.Decline -> {
                if (asked == null) return
                asked = null
                send(SpeedMsg.Answer(askedId, false))
                sendState(now)
            }
            Action.ClearNotice -> notice = null
        }
    }

    /** The shared speed is now [speed]: the partner hears it (also when it didn't change, which ends a wait just the same). */
    private fun settle(speed: Int, now: Long) {
        shared = speed
        sendState(now)
    }

    private fun sendState(now: Long) {
        send(SpeedMsg.State(shared))
        stateSentAt = now
    }

    private fun send(m: SpeedMsg) {
        val (type, payload) = CoopSpeedWire.encode(m)
        link.send(type, payload)
    }

    private fun publish() {
        _ui.value = CoopSpeedUi(shared = shared, picking = picking, asked = asked, waitingFor = waitingFor, notice = notice)
    }

    /** The co-op side is going away: solo rules from now on (idempotent). */
    fun close(): Unit = synchronized(lock) {
        closed = true
        synchronized(queueLock) { inbox.clear(); actions.clear() }
        engineSpeed = null
        partnerSlowed = false
        _ui.value = CoopSpeedUi()
    }

    companion object {
        const val TIMEOUT_MS = 10_000L
        const val SLOWED_REPEAT_MS = 1_000L
        /** While nothing waits, our STATE goes out at least this often. */
        const val STATE_REPEAT_MS = 5_000L
        /** A SLOWED(on) not repeated for this long counts as off (the partner's repeats every [SLOWED_REPEAT_MS] stopped). */
        const val PARTNER_SLOWED_STALE_MS = 3_000L
    }
}
