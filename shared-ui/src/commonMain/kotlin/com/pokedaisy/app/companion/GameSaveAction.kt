package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.*
import com.pokedaisy.app.game.GameSession
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.atomic

/**
 * SAVE GAME (GameSave.kt): one save at a time, the save file backed up first, the game's own code run between frames, and
 * on the GBA its save window answered with A until the script lets the field go. Owned by [GameRuntime], which cancels it
 * before a state save, load, rewind or close: the A it holds is let go then, and an open save window is the player's.
 */
class GameSaveAction(
    private val session: GameSession,
    private val gba: () -> FieldItemSupport?,
    private val gameCode: () -> String?,
    private val config: () -> NativeConfig?,
    private val gameBoy: () -> GbField?,
    private val read: (Long, Int) -> ByteArray,
    private val rom: (Long, Int) -> ByteArray?,
    private val inBattle: () -> Boolean,
    private val host: Host,
) {
    interface Host {
        /** Off the UI thread: the save file backed up, then its bytes to [done]; null = no backup, so nothing is saved. */
        fun backUp(done: (ByteArray?) -> Unit)
        /** The keys held for the player (0 = none). */
        fun press(keys: Int)
        /** The game's own window is up: the companion's goes away. */
        fun handedOver()
        fun deliver(result: () -> Unit)
    }

    private val generation = atomic(0)
    private val running = atomic(false)
    private var pressing = false
    @Volatile private var gen3: Pair<FieldItemSupport, Gen3GameSave?>? = null
    @Volatile private var gb: Pair<GbField, Boolean>? = null

    private fun gen3(): Gen3GameSave? {
        val support = gba() ?: return null
        gen3?.let { (of, save) -> if (of === support) return save }
        return gen3GameSave(gameCode(), support.fns, read).also { gen3 = support to it }
    }

    private fun gameBoyField(): GbField? {
        val field = gameBoy() ?: return null
        val save = field.gameSave ?: return null
        gb?.let { (of, ok) -> if (of === field) return field.takeIf { ok } }
        val ok = runCatching { save.matches(rom) }.getOrDefault(false)
        gb = field to ok
        return field.takeIf { ok }
    }

    fun available(): Boolean = gameBoyField() != null || gen3() != null

    fun save(done: (GameSaveResult) -> Unit) {
        val field = gameBoyField()
        val save = if (field == null) gen3() else null
        if (field == null && save == null) return done(GameSaveResult.FAILED)
        if (inBattle()) return done(GameSaveResult.IN_BATTLE)
        if (!running.compareAndSet(false, true)) return done(GameSaveResult.NOT_NOW)
        val visit = generation.value
        fun finish(result: GameSaveResult) {
            if (generation.value != visit) return
            running.value = false
            host.deliver { if (generation.value == visit) done(result) }
        }
        host.backUp { file ->
            if (generation.value != visit) return@backUp
            if (file == null) return@backUp finish(GameSaveResult.NO_BACKUP)
            val battling = inBattle()
            session.requestField(battling) { calls, busy ->
                if (generation.value != visit) return@requestField
                // null: the GBA game's save window is coming up.
                val ended = runCatching {
                    val cfg = config()
                    when {
                        busy -> if (battling) GameSaveResult.IN_BATTLE else GameSaveResult.NOT_NOW
                        field != null -> field.saveGame(calls)
                        cfg == null -> GameSaveResult.FAILED
                        else -> save!!.start(cfg, file, calls)
                    }
                }.getOrElse { Logs.w("game save failed", it); GameSaveResult.FAILED }
                if (ended != null) return@requestField finish(ended)
                host.deliver { if (generation.value == visit) host.handedOver() }
                watch(save!!, calls, visit, 0, false, ::finish)
            }
        }
    }

    /** Every advancing frame: A pressed over and over while the script holds the field, and not once after it. */
    private fun watch(save: Gen3GameSave, calls: GameCalls, visit: Int, frame: Int, seen: Boolean, finish: (GameSaveResult) -> Unit) {
        session.postForward {
            if (generation.value != visit) return@postForward
            val locked = runCatching { save.locked(calls) }.getOrDefault(false)
            when {
                locked && frame < LIMIT -> {
                    press(frame >= FIRST_PRESS && frame % PRESS_EVERY < PRESS_HELD)
                    watch(save, calls, visit, frame + 1, true, finish)
                }
                locked -> { press(false); finish(GameSaveResult.FAILED) }
                // The script starts on the next pass of the game's own loop.
                !seen && frame < START_WAIT -> watch(save, calls, visit, frame + 1, false, finish)
                else -> {
                    press(false)
                    if (!seen) return@postForward finish(GameSaveResult.FAILED)
                    session.requestField(false) { g, _ ->
                        if (generation.value == visit) finish(
                            if (runCatching { save.saved(g) }.getOrDefault(false)) GameSaveResult.SHOWN else GameSaveResult.FAILED)
                    }
                }
            }
        }
    }

    private fun press(on: Boolean) {
        if (on == pressing) return
        pressing = on
        host.press(if (on) CoreKey.A else 0)
    }

    /** Between frames, before the core's state is replaced or the game closes. */
    fun cancel() {
        generation.incrementAndGet()
        press(false)
        running.value = false
    }

    private companion object {
        /** A for 5 frames of every 8: shorter presses are missed while the games print their text. */
        const val PRESS_EVERY = 8
        const val PRESS_HELD = 5
        const val FIRST_PRESS = 8
        const val START_WAIT = 30
        /** Half a minute of the game's time: a save takes about five seconds. */
        const val LIMIT = 1800
    }
}
