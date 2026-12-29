package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** TRADE EVOLUTIONS' calls by game ([tradeEvoFor]): every retail FireRed / LeafGreen / Emerald, never a hack; and each
 * cart's table matches its own code (skips a ROM that isn't here). */
class TradeEvoPortsTest {
    /** The C hosts read rev 0's from a record of their own (computers and consoles said N/A for FireRed 1.0 without it). */
    @Test fun `FireRed rev 0's record is its port table's`() {
        assertEquals(TRADE_EVO_PORTS["BPRE0"], TRADE_EVO_FIRERED_REV0)
        assertEquals(TRADE_EVO_FIRERED_REV0, tradeEvoFor(GameKind.FIRERED, "BPRE", 0, hack = false))
    }

    @Test
    fun `every retail release, no hack`() {
        assertEquals(TRADE_EVO_FIRERED_REV1, tradeEvoFor(GameKind.FIRERED, "BPRE", 1, hack = false))
        assertNotNull(tradeEvoFor(GameKind.FIRERED, "BPRE", 0, hack = false))
        for (key in listOf("BPRD0", "BPRF0", "BPRI0", "BPRS0", "BPRJ0", "BPRJ1", "BPGD0", "BPGF0", "BPGI0", "BPGS0", "BPGJ0", "BPGJ1"))
            assertNotNull(key, tradeEvoFor(GameKind.FIRERED, key.dropLast(1), key.last() - '0', hack = false))
        for (key in listOf("BPED0", "BPEF0", "BPEI0", "BPES0", "BPEJ0"))
            assertNotNull(key, tradeEvoFor(GameKind.EMERALD, key.dropLast(1), 0, hack = false))
        assertNull(tradeEvoFor(GameKind.FIRERED, "BPRE", 0, hack = true))
        // FireRed under an Emerald header (Clover): no Emerald table for it.
        assertNull(tradeEvoFor(GameKind.FIRERED, "BPEE", 0, hack = false))
    }

    @Test
    fun `each table's code is its cart's`() {
        var n = 0
        retailRomFiles().forEach { rom ->
            val bytes = rom.readBytes()
            val code = String(bytes, 0xAC, 4, Charsets.ISO_8859_1)
            val rev = bytes[0xBC].toInt() and 0xFF
            val kind = when { code.startsWith("BPR") || code.startsWith("BPG") -> GameKind.FIRERED; code.startsWith("BPE") -> GameKind.EMERALD; else -> return@forEach }
            val evo = tradeEvoFor(kind, code, rev, hack = false) ?: return@forEach
            assertTrue("${rom.name} ($code$rev)", tradeEvoCodeMatches(evo) { a, len -> bytes.copyOfRange((a - 0x08000000L).toInt(), (a - 0x08000000L).toInt() + len) })
            n++
        }
        if (retailRomFiles().any()) assertTrue("only $n carts", n >= 20)
    }

    @Test
    fun `pokeemerald-expansion 6-arg GetEvolutionTargetSpecies uses call6 with CHECK_EVO and DO_EVO`() {
        assertEquals(TRADE_EVO_HEART_AND_SOUL, tradeEvoFor(GameKind.HEART_AND_SOUL, "BPEE", 0, hack = true))
        assertTrue(TRADE_EVO_HEART_AND_SOUL.expansionGetEvo)

        val party = FIELD_ITEMS_HEART_AND_SOUL.party!!.copy(codeCrcs = emptyList())
        val fns = FIELD_ITEMS_HEART_AND_SOUL.copy(codeCrcs = emptyList(), party = party)
        val evo = TRADE_EVO_HEART_AND_SOUL.copy(codeCrcs = emptyList())
        val monBytes = ByteArray(100) { (it + 1).toByte() }
        val call6Log = mutableListOf<List<Int>>()
        val call4Fns = mutableListOf<Long>()
        val g = object : GameCalls {
            override fun read(addr: Long, len: Int): ByteArray = when (addr) {
                party.partyCount -> byteArrayOf(1).copyOf(len)
                party.party -> monBytes.copyOf(len)
                else -> ByteArray(len)
            }
            override fun write(addr: Long, bytes: ByteArray): Boolean = true
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int): Long {
                call4Fns += fn
                return when (fn) {
                    fns.fieldControlsLocked -> 0L
                    party.getMonData -> if (a1 == 0) 0x12345678L else 0L
                    else -> 0L
                }
            }
            override fun call6(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int, a4: Int, a5: Int): Long {
                assertEquals(evo.getEvolutionTarget, fn)
                call6Log += listOf(a0, a1, a2, a3, a4, a5)
                return 65L // ALAKAZAM
            }
        }

        // Preview passes tradePartner=0, canStopEvo=0, evoState=CHECK_EVO (0).
        assertEquals(mapOf(0x12345678L to 65), tradeEvolveTargets(fns, evo, g))
        assertEquals(listOf(party.party.toInt(), 1, 0, 0, 0, 0), call6Log.single())
        assertTrue(evo.getEvolutionTarget !in call4Fns)

        // Evolve passes tradePartner=0, canStopEvo=0, evoState=DO_EVO (1).
        call6Log.clear()
        assertEquals(TradeEvoResult.EVOLVING, tradeEvolve(fns, evo, 0, 0x12345678L, busy = false, g))
        assertEquals(listOf(party.party.toInt(), 1, 0, 0, 0, 1), call6Log.single())
        assertTrue(evo.beginEvolutionScene in call4Fns)

        // A failed call6 (-1L) never produces a bogus 0xFFFF target.
        val failing = object : GameCalls by g {
            override fun call6(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int, a4: Int, a5: Int): Long = -1L
        }
        assertEquals(emptyMap<Long, Int>(), tradeEvolveTargets(fns, evo, failing))
        assertEquals(TradeEvoResult.NO_EVOLUTION, tradeEvolve(fns, evo, 0, 0x12345678L, busy = false, failing))
    }

    @Test
    fun `heart and soul release ROM matches trade evo code CRCs`() {
        val romPath = listOf(
            RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba",
        ).firstOrNull { File(it).isFile }
        assumeTrue("Heart and Soul v2.0.6 ROM not on this machine", romPath != null)
        val bytes = File(romPath!!).readBytes()
        assertTrue(tradeEvoCodeMatches(TRADE_EVO_HEART_AND_SOUL) { a, len ->
            bytes.copyOfRange((a - 0x08000000L).toInt(), (a - 0x08000000L).toInt() + len)
        })
    }
}
