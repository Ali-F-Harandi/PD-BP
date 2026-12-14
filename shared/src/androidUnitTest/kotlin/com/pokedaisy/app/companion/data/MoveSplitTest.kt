package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** An expansion game's move categories (MoveSplit) and its damage formula (DamageFormula.EXPANSION). */
class MoveSplitTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.HEART_AND_SOUL }
    @After fun tearDown() { activeGame = prior; MoveSplit.use(null) }

    /** gMovesInfo-shaped records: [stride] bytes each, the type:5 / category:2 / power:9 u16 at +0x0A. */
    private fun table(stride: Int, rows: Map<Int, Triple<Int, Int, Int>>): ByteArray {
        val out = ByteArray((rows.keys.max() + 1) * stride)
        for ((id, r) in rows) {
            val bits = r.first or (r.second shl 5) or (r.third shl 7)
            out[id * stride + 0x0A] = bits.toByte()
            out[id * stride + 0x0B] = (bits ushr 8).toByte()
        }
        return out
    }

    private fun reader(base: Long, bytes: ByteArray) = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val at = (addr - base).toInt()
            return ByteArray(size) { i -> bytes.getOrElse(at + i) { 0 } }
        }
    }

    // 60 moves: type = id % 18 + 1, power = id, category = id % 3.
    private val rows = (1..60).associateWith { Triple(it % 18 + 1, it % 3, it) }
    private val moves = rows.mapValues { (id, r) -> MoveInfo("M$id", r.first, r.third) }

    @Test
    fun `categories come from the move table when its types and powers agree`() {
        val base = 0x08700000L
        val cats = MoveSplit.read(reader(base, table(0x34, rows)), base, 0x34, moves)
        assertNotNull(cats)
        MoveSplit.use(cats)
        assertEquals(MoveKind.SPECIAL, MoveSplit.kind(1))
        assertEquals(MoveKind.STATUS, MoveSplit.kind(2))
        assertEquals(MoveKind.PHYSICAL, MoveSplit.kind(3))
        assertNull(MoveSplit.kind(999))
        assertEquals(DamageFormula.EXPANSION, MoveSplit.formula)
        // moveKind goes by the table, not by type: id 1's type would be physical in Gen 3.
        assertEquals(MoveKind.SPECIAL, moveKind(MoveView("M1", "Fighting", 10, 1, id = 1)))
    }

    @Test
    fun `an entry that disagrees with the move table has no category`() {
        val base = 0x08700000L
        // Move 4's record says power 99, the move table 4: the table still holds (59 of 60 agree), but move 4's
        // category isn't taken from a record that doesn't match it.
        val odd = rows + (4 to Triple(rows.getValue(4).first, 1, 99))
        val cats = MoveSplit.read(reader(base, table(0x34, odd)), base, 0x34, moves)
        assertNotNull(cats)
        MoveSplit.use(cats)
        assertNull(MoveSplit.kind(4))
        assertEquals(MoveKind.SPECIAL, MoveSplit.kind(1))
        // So no numbers for it: no guess at its kind.
        assertNull(moveKind(MoveView("M4", "Fighting", 10, 4, id = 4)))
    }

    @Test
    fun `a table at the wrong place is turned down`() {
        val base = 0x08700000L
        // A stride a byte off reads other fields: the types and powers don't agree.
        assertNull(MoveSplit.read(reader(base, table(0x34, rows)), base, 0x35, moves))
        // No table in the config.
        assertNull(MoveSplit.read(reader(base, table(0x34, rows)), 0L, 0x34, moves))
        // Too few moves to check.
        assertNull(MoveSplit.read(reader(base, table(0x34, rows)), base, 0x34, moves.filterKeys { it < 10 }))
        MoveSplit.use(null)
        assertEquals(DamageFormula.GEN3, MoveSplit.formula)
    }

    @Test
    fun `the expansion formula rolls before the bonuses and rounds half down`() {
        // Lv50, power 40 (Water: special by type in Gen 3), Sp. Atk 40 vs Sp. Def 50, no same-type bonus, 2x: base ((22 * 40 * 40 / 50) / 50) + 2 = 16.
        // Gen 3: 16 x 2 = 32, the roll last: 27..32. Expansion: the roll first (13..16), then 2x: 26..32.
        val you = MonView(1, "X", 50, 100, 100, "", listOf("Normal"), null, battleStats = listOf(40, 50, 50, 40, 50))
        val foe = MonView(2, "Y", 50, 27, 27, "", listOf("Fire"), null, battleStats = listOf(50, 50, 50, 50, 50))
        val mv = MoveView("W", "Water", 25, 40, vs = listOf(MoveVsFoe("Y", "2x", 200)), id = 55)
        activeGame = GameKind.FIRERED
        val gen3 = damageRange(you, foe, mv, DamageFormula.GEN3)!!
        val expansion = damageRange(you, foe, mv, DamageFormula.EXPANSION)!!
        // 27 HP: Gen 3's lowest roll takes it all, expansion's (26) doesn't.
        assertTrue(gen3.knocksOut)
        assertFalse(expansion.knocksOut)
        assertTrue(expansion.mayKnockOut)
        assertEquals("KO", gen3.label)
        assertEquals("KO?", expansion.label)
        // Same-type bonus, 0.5x: 16 x 85% = 13, x1.5 = 19.5 -> 19 (half down), x0.5 = 9.5 -> 9; Gen 3 gets 10.
        assertEquals(9L, expansionRoll(16, 85, stab = true, pct = 50))
        assertEquals(12L, expansionRoll(16, 100, stab = true, pct = 50))
        // Never under 1.
        assertEquals(1L, expansionRoll(2, 85, stab = false, pct = 25))
    }

    @Test
    fun `Heart and Soul's ROM has each move's category`() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba").takeIf { it.isFile } ?: return
        val reader = RomFileReader.load(rom.path)!!
        val cfg = NATIVE_HEART_AND_SOUL
        val cats = MoveSplit.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, moveDataHns)
        assertNotNull("Heart and Soul's gMovesInfo didn't check out", cats)
        MoveSplit.use(cats)
        // Tackle, Fire Punch, Earthquake physical; Ember, Surf, Psychic, Thunderbolt special; Growl status.
        listOf(33, 7, 89).forEach { assertEquals("move $it", MoveKind.PHYSICAL, MoveSplit.kind(it)) }
        listOf(52, 57, 94, 85).forEach { assertEquals("move $it", MoveKind.SPECIAL, MoveSplit.kind(it)) }
        assertEquals(MoveKind.STATUS, MoveSplit.kind(45))
    }
}
