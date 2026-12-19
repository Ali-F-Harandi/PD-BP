package com.pokedaisy.app.n3ds

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * AUTO REFILL on a 3DS game: another keep-away spray put on top of the one working, as the game's memory has it (the DS
 * games' way: plain writes, no game call). The count at [Gen6Reader.SaveBlocks.repel] goes up by the spray's steps (in
 * the game's units) and the bag's entry for it down by one, or out with the pocket's later entries moved up when it was
 * the last. Sun headless, 2026-12-15: using a Max Repel took one from its Items entry (a u32: the id in 10 bits, the
 * count in the next 10) and set the count to 500.
 */
object N3dsRepelRefill {
    /** The bytes to write: [count] at the counter, [pocketBytes] at the pocket's entry [pocketFrom] (a byte offset). */
    class Plan(val count: ByteArray, val pocketFrom: Int, val pocketBytes: ByteArray)

    /**
     * [raw] is the counter's u16 and then the Items pocket's [capacity] entries ([gen7]: Sun / Moon's u32s, else a u16 id
     * and a u16 count each). [add] is the spray's steps in the counter's units. Null when nothing is working, the bag has
     * none of [item], or more than [atMost] is left (another one went on since it was asked for). The count stops at [max]
     * ([Gen6Reader.SaveBlocks.repelMax]), and only its own bytes are written.
     */
    fun plan(raw: ByteArray, capacity: Int, gen7: Boolean, item: Int, add: Int, atMost: Int = 0xFFFF, max: Int = 0xFFFF): Plan? {
        if (raw.size < 2 + capacity * 4) return null
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val now = b.getShort(0).toInt() and max
        val next = minOf(now + add, max)
        if (now == 0 || now > atMost || add <= 0 || next <= now) return null
        fun idOf(v: Int) = if (gen7) v and 0x3FF else v and 0xFFFF
        fun countOf(v: Int) = if (gen7) (v ushr 10) and 0x3FF else (v ushr 16) and 0xFFFF
        var used = 0
        var at = -1
        for (i in 0 until capacity) {
            val v = b.getInt(2 + i * 4)
            if (idOf(v) == 0) break
            used = i + 1
            if (at < 0 && idOf(v) == item) at = i
        }
        if (at < 0) return null
        val entry = b.getInt(2 + at * 4)
        val left = countOf(entry) - 1
        if (left < 0) return null
        val entries = if (left > 0) {
            listOf(if (gen7) (entry and (0x3FF shl 10).inv()) or (left shl 10) else (entry and 0xFFFF) or (left shl 16))
        } else {
            // The last one: the entries after it move up a place and the last place goes empty, as the game's bag keeps it.
            (at + 1 until used).map { b.getInt(2 + it * 4) } + 0
        }
        val bytes = ByteBuffer.allocate(entries.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        entries.forEach { bytes.putInt(it) }
        val count = ByteArray(if (max > 0xFF) 2 else 1) { (next ushr (8 * it)).toByte() }
        return Plan(count, at * 4, bytes.array())
    }
}
