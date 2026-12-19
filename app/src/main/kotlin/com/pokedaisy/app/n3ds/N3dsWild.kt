package com.pokedaisy.app.n3ds

/**
 * WILD ENCOUNTERS OFF in the 3DS games, with no code touched.
 *
 * On every step the field's code grows the chance of a wild battle by a row of a small table in its module's data, picked by
 * the ground: u8 growth, u8 steps between two growths, u8 most, u8 free steps (X / Y and Omega Ruby / Alpha Sapphire have two
 * bytes more a row). A chance of 0 never rolls. So
 * with each row's steps and most at 0 the very step that would roll makes the chance 0 first, also right after the game starts
 * it over at 1 (new ground, another map, a battle). The zone's own rates don't do: Omega Ruby's grass goes straight to its row.
 * (Read in each game's code, 2026-12-16: Omega Ruby's check at 0x77E2C0 and growth at 0x402770; X, Sun and Ultra Sun have
 * the same two routines.) Fishing goes by the zone's own rate, not this table.
 *
 * The module is loaded again and again with its own bytes, so [change] is asked for the whole while; it answers only for
 * bytes that are the table's, as the cart has them or as left here (a state saved with it OFF).
 */
object N3dsWild {
    private fun rows(hex: String) = hex.split(' ').filter { it.isNotEmpty() }.joinToString("").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private val XY = rows("03010d02010c 03010d02020d 03010d02030e 03010d02020d 060125010808 021207080610 02030d030909 020a0b040b0b 010c07030505 020a0b041616 020a0b040707 021207080000")
    private val ORAS = rows("03010d02010a 03010d020248 03010d02040a 03010d02010a 03010d01080d 02120708050b 02030d03010a 020a0b040646 010c07030303 020a0b04010a 020a0b04070c 021207080047")

    private val SM = rows("02030d04 02010d04 020d071e 020c070c 02140787 020c0708 020c0708 02090d04 020a075a")
    private val USUM = rows("02030d08 02050d0c 020d071e 020c070c 02140787 020c0708 020c0708 02090d08 020a075a")

    /** Where a game's table is (the module's place in the game's heap, the same on every visit of every dump read). */
    class Table(val address: Int, val bytes: ByteArray, val row: Int) {
        val off: ByteArray = bytes.copyOf().also { for (r in it.indices step row) { it[r + 1] = 0; it[r + 2] = 0 } }
    }

    private val X_Y = Table(0x081337D0, XY, 6)
    private val OR_AS = Table(0x0813708C, ORAS, 6)
    private val SUN_MOON = Table(0x080D5328, SM, 4)
    private val ULTRA = Table(0x080D9944, USUM, 4)

    fun tableFor(c: Gen6Reader.Config?): Table? = when (c) {
        Gen6Reader.POKEMON_X_USA, Gen6Reader.POKEMON_X_LEGACY -> X_Y
        Gen6Reader.POKEMON_ORAS_USA -> OR_AS
        Gen6Reader.POKEMON_SM_USA -> SUN_MOON
        Gen6Reader.POKEMON_USUM -> ULTRA
        else -> null
    }

    /** How far around [Table.address] [find] looks: a hack's module can sit a few pages away. */
    const val WINDOW = 0x10000

    /** The table's place in [bytes] (memory from [start] on), as the cart has it or turned off; null = not there. */
    fun find(t: Table, start: Int, bytes: ByteArray): Int? {
        for (i in 0..bytes.size - t.bytes.size step 2) {
            if (bytes[i] != t.bytes[0] || bytes[i + 3] != t.bytes[3]) continue
            if (matches(bytes, i, t.bytes) || matches(bytes, i, t.off)) return start + i
        }
        return null
    }

    private fun matches(b: ByteArray, at: Int, want: ByteArray) = want.indices.all { b[at + it] == want[it] }

    /** What to write over [now] (the table's bytes in memory) for encounters [on]; null = nothing, or not the table. */
    fun change(t: Table, now: ByteArray, on: Boolean): ByteArray? {
        val want = if (on) t.bytes else t.off
        val other = if (on) t.off else t.bytes
        return want.takeIf { now.contentEquals(other) }
    }
}
