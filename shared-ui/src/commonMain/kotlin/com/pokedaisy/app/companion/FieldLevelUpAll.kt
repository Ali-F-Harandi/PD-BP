package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.FieldItemSupport
import com.pokedaisy.app.companion.data.LevelUpOffer
import com.pokedaisy.app.companion.data.LevelUpResult
import com.pokedaisy.app.companion.data.LevelUpRules
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.NativeConfig
import com.pokedaisy.app.companion.data.PlannedRaise
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeNativeConfig
import com.pokedaisy.app.companion.data.applyLevelUps
import com.pokedaisy.app.companion.data.buildLevelUpOffer
import com.pokedaisy.app.companion.data.levelUpFieldFree
import com.pokedaisy.app.companion.data.readRoster
import com.pokedaisy.app.game.GameSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Shared LEVEL UP ALL controller used by both Android and iOS: reads the live party roster on the emulator thread
 * when the field is free, computes level-up plans off-thread, and applies planned raises on the emulator thread.
 */
class FieldLevelUpAll(
    private val support: () -> FieldItemSupport?,
    private val session: () -> GameSession?,
    private val snapshot: () -> SnapshotView,
    private val onField: () -> Boolean,
    private val deliver: (() -> Unit) -> Unit,
    private val onApplied: () -> Unit = {},
    private val config: () -> NativeConfig? = { activeNativeConfig },
    computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + computeDispatcher)

    fun supported(): Boolean = config()?.levelUpAll != null && support() != null

    fun offer(done: (LevelUpOffer?) -> Unit) {
        val cfg = config()
        val tables = cfg?.levelUpAll
        val currentSupport = support()
        val currentSession = session()
        if (cfg == null || tables == null || currentSupport == null || currentSession == null || !onField()) {
            deliver { done(null) }
            return
        }
        val snap = snapshot()
        val progress = snap.progress
        currentSession.requestField(snap.inBattle) { calls, busy ->
            val roster = runCatching {
                if (levelUpFieldFree(currentSupport.fns, busy, calls)) readRoster(cfg, tables, calls) else null
            }.getOrNull()
            if (roster == null) {
                deliver { done(null) }
            } else {
                scope.launch {
                    val offer = runCatching { buildLevelUpOffer(roster, cfg, tables, progress) }
                        .onFailure { Logs.i("level up offer failed: $it") }
                        .getOrNull()
                    deliver { done(offer) }
                }
            }
        }
    }

    fun apply(planned: List<PlannedRaise>, rules: LevelUpRules, done: (LevelUpResult) -> Unit) {
        val cfg = config()
        val flags = cfg?.pokedex?.flags
        val currentSupport = support()
        val currentSession = session()
        if (cfg == null || flags == null || currentSupport == null || currentSession == null) {
            deliver { done(LevelUpResult.FAILED) }
            return
        }
        currentSession.requestField(snapshot().inBattle) { calls, busy ->
            val out = runCatching {
                if (!levelUpFieldFree(currentSupport.fns, busy, calls)) LevelUpResult.NOT_NOW
                else applyLevelUps(planned, rules, cfg, flags, calls)
            }.getOrElse {
                Logs.i("level up failed: $it")
                LevelUpResult.FAILED
            }
            Logs.i("level up all: $out, ${planned.size} Pokémon")
            if (out == LevelUpResult.DONE) onApplied()
            deliver { done(out) }
        }
    }

    fun close() {
        scope.cancel()
    }
}
