package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * A DS party record that stops adding up while the game holds it still (the game shows it as a Bad Egg), written to the
 * diagnostic log once per slot and personality with the time since the last party SWITCH ([DsPartyOrder.swap]), so a bug
 * report tells whether the swap wrote it bad or the game did later (PD-8T2968: a Bad Egg after a SWITCH in Boundless Black
 * 2's Definitive Edition, with nothing in the log to go on). The Gen 4 / Gen 5 readers call [sample] for each slot they read
 * the same twice.
 */
object DsPartyWatch {
    /** Samples in a row a slot must fail before it's written: the game can hold a record half rewritten for a moment. */
    internal const val BAD_SAMPLES = 5

    private val badRuns = IntArray(PARTY_SIZE)
    private val written = LongArray(PARTY_SIZE) { -1L }
    @Volatile private var lastSwap: TimeMark? = null

    /** A party SWITCH just wrote the records (the emu thread). */
    fun swapped() {
        lastSwap = TimeSource.Monotonic.markNow()
    }

    /** [slot]'s record at [off] in [raw] ([size] bytes), [ok] when the reader decoded it. The sample thread. */
    fun sample(slot: Int, raw: ByteArray, off: Int, size: Int, ok: Boolean, gen5: Boolean) {
        if (slot !in 0 until PARTY_SIZE || off + size > raw.size) return
        if (ok) {
            badRuns[slot] = 0
            return
        }
        val personality = u32le(raw, off)
        if (personality == 0L || ++badRuns[slot] != BAD_SAMPLES || written[slot] == personality) return
        written[slot] = personality
        val swap = lastSwap?.elapsedNow()?.inWholeSeconds?.let { "$it s after the last party SWITCH" } ?: "no party SWITCH this run"
        Logs.w("DS party: slot $slot doesn't read ($activeGame, $swap): ${DsCenter.describe(raw.copyOfRange(off, off + size), gen5)}",
            tag = DsPartyOrder.DIAG_TAG)
    }
}
