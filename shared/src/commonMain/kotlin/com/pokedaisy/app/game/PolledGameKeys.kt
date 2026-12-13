package com.pokedaisy.app.game

import com.pokedaisy.app.GbaInput
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.companion.KeyCapture

/** Converts polled canonical keys into events for the existing mapper and key capture. */
class PolledGameKeys(val capture: KeyCapture = KeyCapture()) {
    val input = GbaInput()
    private var previous = emptySet<Int>()
    private val suppressed = mutableSetOf<Int>()
    private val withdrawnForChord = mutableSetOf<Int>()
    private var epoch = 0
    private var hotkeys: Hotkeys? = null
    var onHotkey: (Hotkeys.Event) -> Unit = {}

    fun setHotkeys(model: Hotkeys?, held: Set<Int>) {
        quarantine(held)
        hotkeys = model
    }

    /** Touch or analog motion lets an unused START/SELECT chord prefix through, as on Android. */
    fun letThrough() {
        for (key in hotkeys?.letThrough().orEmpty()) input.onKey(key, true)
    }

    /** Ownership/rebinding can change entirely between polls. Held keys need a release before playing again. */
    fun quarantine(held: Set<Int>) {
        epoch++
        previous = held.toSet()
        suppressed += held
        withdrawnForChord.clear()
        input.releaseAll()
        for (event in hotkeys?.releaseAll().orEmpty()) onHotkey(event)
    }

    fun poll(held: Set<Int>, blocked: Boolean) {
        if (held == previous) return
        val before = previous
        previous = held.toSet()
        suppressed.retainAll(held)
        withdrawnForChord.retainAll(held)
        if (blocked || capture.active) {
            suppressed += held
            withdrawnForChord.clear()
        }
        val started = epoch
        // Releases first: a disconnected pad releases its keys; an alias held on another device stays pressed.
        for (key in before) {
            if (key in held) continue
            if (!capture.onKey(key, false)) {
                input.onKey(key, false)
                hotkeys?.gameKey(key, false, input) { if (epoch == started) onHotkey(it) }
            }
            if (epoch != started) return
        }
        val added = ArrayList<Int>()
        for (key in held) {
            if (key in before) continue
            if (!capture.onKey(key, true) && !blocked && key !in suppressed) {
                added += key
            }
            if (epoch != started) return
        }
        val hk = hotkeys
        if (added.isNotEmpty()) {
            if (hk == null) {
                for (key in added) input.onKey(key, true)
            } else {
                // Snapshot keys already forwarded before this poll's new presses so a prefix eagerly flushed mid-poll
                // (e.g. SELECT, B, A in one poll) is not treated as a previously-held game key to restore later.
                val forwardedBeforePoll = held.filterTo(HashSet()) { input.isKeyHeld(it) }
                // Resolve all newly-pressed keys through Hotkeys first so simultaneous chord keys (e.g. A before SELECT
                // in SELECT+A) never enter GbaInput before the completing key activates the chord.
                val activeBefore = hk.activeChordSnapshot()
                val pending = ArrayList<Int>()
                for (key in added) {
                    val taken = hk.gameKey(key, true, input) { if (epoch == started) onHotkey(it) }
                    if (epoch != started) return
                    if (!taken) pending += key
                }
                // Withdraw keys belonging to a chord that actually fired/activated in this poll; only keys already
                // forwarded before this poll are recorded for restoration once the chord ends.
                val activatedKeys = hk.newlyActivatedKeys(activeBefore)
                for (key in activatedKeys) {
                    if (input.isKeyHeld(key)) {
                        input.onKey(key, false)
                        if (key in forwardedBeforePoll) withdrawnForChord += key
                    }
                }
                var forwarded = false
                for (key in pending) {
                    if (key !in activatedKeys && !hk.isInActiveChord(key)) {
                        if (input.onKey(key, true)) forwarded = true
                    }
                }
                if (forwarded) {
                    for (key in hk.letThrough()) {
                        if (key !in activatedKeys && !hk.isInActiveChord(key)) input.onKey(key, true)
                    }
                }
            }
        }
        // Restore previously-forwarded keys that were temporarily withdrawn for an active chord once the chord ends.
        if (withdrawnForChord.isNotEmpty() && !blocked && !capture.active) {
            val iter = withdrawnForChord.iterator()
            while (iter.hasNext()) {
                val key = iter.next()
                if (key !in held || key in suppressed) {
                    iter.remove()
                } else if (hk == null || !hk.isInActiveChord(key)) {
                    iter.remove()
                    input.onKey(key, true)
                }
            }
        }
    }
}
