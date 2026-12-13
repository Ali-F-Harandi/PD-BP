package com.pokedaisy.app.cheats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A tiny cheat database made by hand in R4's layout: two games, a folder and a loose cheat. */
class UsrCheatTest {
    private class Out {
        val b = ArrayList<Byte>()
        fun u32(v: Long) { for (i in 0 until 4) b += (v shr (8 * i)).toByte() }
        fun str(s: String) { b += s.encodeToByteArray().toList(); b += 0 }
        fun pad() { while (b.size % 4 != 0) b += 0 }
        fun at(n: Int) { while (b.size < n) b += 0 }
    }

    private fun cheat(o: Out, name: String, words: List<Long>) {
        val start = o.b.size
        o.u32(0)                                   // the record's size, filled in below
        o.str(name); o.str(""); o.pad()
        o.u32(words.size.toLong()); words.forEach(o::u32)
        val size = (o.b.size - start) / 4 - 1
        for (i in 0 until 4) o.b[start + i] = (size shr (8 * i)).toByte()
    }

    private fun db(): ByteArray {
        val o = Out()
        o.str("R4 CheatCode"); o.at(0x100)
        o.b += "CPUE".encodeToByteArray().toList(); o.u32(0); o.u32(0x300); o.u32(0)
        o.b += "IPKE".encodeToByteArray().toList(); o.u32(0); o.u32(0x200); o.u32(0)
        o.at(0x200)
        o.str("HeartGold"); o.pad(); o.u32(3); repeat(8) { o.u32(0) }
        o.u32(0x10000001); o.str("Money"); o.str("a note"); o.pad()
        cheat(o, "Max", listOf(0x94000130, 0xFFFB0000, 0x00000001, 0x0098967F))
        cheat(o, "Walk through walls", listOf(0x521DCAD0, 0xE3530000))
        o.at(0x300)
        o.str("Platinum"); o.pad(); o.u32(1); repeat(8) { o.u32(0) }
        cheat(o, "Other", listOf(0x12345678, 0))
        return o.b.toByteArray()
    }

    @Test fun oneGamesCodesWithItsFolders() {
        val hg = UsrCheat.cheatsFor(db(), "IPKE")
        assertEquals(listOf("Money: Max", "Walk through walls"), hg.map { it.name })
        assertEquals(listOf("94000130 FFFB0000", "00000001 0098967F"), hg[0].lines)
        assertTrue(hg.none { it.enabled })
        assertEquals(listOf("Other"), UsrCheat.cheatsFor(db(), "CPUE").map { it.name })
        assertTrue(UsrCheat.cheatsFor(db(), "IRBO").isEmpty())
        assertTrue(UsrCheat.cheatsFor(ByteArray(64), "IPKE").isEmpty())
    }
}
