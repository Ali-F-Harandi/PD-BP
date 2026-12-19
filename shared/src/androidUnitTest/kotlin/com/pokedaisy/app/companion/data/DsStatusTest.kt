package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A DS party Pokémon's status: Gen 5's number shown as what it is, and a status no Pokémon has turned away. */
class DsStatusTest {
    @Test fun aGen5ParalysisIsNotSleep() {
        assertEquals("PAR", statusLabel(gen5StatusBits(1)))
        assertEquals("SLP", statusLabel(gen5StatusBits(2)))
        assertEquals("FRZ", statusLabel(gen5StatusBits(3)))
        assertEquals("BRN", statusLabel(gen5StatusBits(4)))
        assertEquals("PSN", statusLabel(gen5StatusBits(5)))
        assertEquals("TOX", statusLabel(gen5StatusBits(6)))
        assertEquals("", statusLabel(gen5StatusBits(0)))
    }

    @Test fun aStatusNoPokemonHasIsABadRead() {
        for (ok in listOf(0L, 1L, 7L, 0x08L, 0x10L, 0x20L, 0x40L, 0x80L)) assertTrue(dsStatusValid(ok, gen5 = false), "$ok")
        for (bad in listOf(0x48L, 0x0FL, 0x100L, 0xA3_0000L)) assertFalse(dsStatusValid(bad, gen5 = false), "$bad")
        assertTrue(dsStatusValid(6, gen5 = true))
        assertFalse(dsStatusValid(0x40, gen5 = true))
    }
}
