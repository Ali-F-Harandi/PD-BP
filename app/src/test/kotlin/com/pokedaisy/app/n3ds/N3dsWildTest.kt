package com.pokedaisy.app.n3ds

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class N3dsWildTest {
    private val tables = listOf(Gen6Reader.POKEMON_X_USA, Gen6Reader.POKEMON_ORAS_USA, Gen6Reader.POKEMON_SM_USA, Gen6Reader.POKEMON_USUM).map { N3dsWild.tableFor(it)!! }

    /** Only each row's steps and most go to 0; ON puts the cart's bytes back. */
    @Test fun offAndBack() = tables.forEach { t ->
        assertEquals(if (t.row == 6) 72 else 36, t.bytes.size)
        for (i in t.bytes.indices) assertEquals(if (i % t.row == 1 || i % t.row == 2) 0 else t.bytes[i].toInt(), t.off[i].toInt())
        assertArrayEquals(t.off, N3dsWild.change(t, t.bytes, on = false))
        assertArrayEquals(t.bytes, N3dsWild.change(t, t.off, on = true))
        assertNull(N3dsWild.change(t, t.bytes, on = true))
        assertNull(N3dsWild.change(t, t.off, on = false))
        // Anything else in its place (another module loaded there) is left alone.
        val other = t.bytes.copyOf().also { it[0] = 9 }
        assertNull(N3dsWild.change(t, other, on = false))
        assertNull(N3dsWild.change(t, other, on = true))
    }

    @Test fun foundAFewPagesAway() = tables.forEach { t ->
        for (b in listOf(t.bytes, t.off)) {
            val mem = ByteArray(0x4000).also { b.copyInto(it, 0x1010) }
            assertEquals(0x08101010, N3dsWild.find(t, 0x08100000, mem))
        }
        assertNull(N3dsWild.find(t, 0, ByteArray(0x4000)))
    }

    @Test fun onlyWhereItWasRead() {
        assertNotNull(N3dsWild.tableFor(Gen6Reader.POKEMON_X_LEGACY))
        assertNull(N3dsWild.tableFor(null))
    }
}
