package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.BuiltInCheats.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

/** CHEATS > BUILT IN over a fake memory laid out as retail FireRed rev 1's config says. */
class BuiltInCheatsTest {
    private val cfg = NATIVE_FIRERED_REV1
    private val mem = HashMap<Long, Byte>()
    private fun read(a: Long, n: Int) = ByteArray(n) { mem[a + it] ?: 0 }
    private fun write(a: Long, b: ByteArray): Boolean { b.forEachIndexed { i, v -> mem[a + i] = v }; return true }
    private fun u16(a: Long) = (read(a, 2)[0].toInt() and 0xFF) or ((read(a, 2)[1].toInt() and 0xFF) shl 8)
    private fun u32(a: Long) = read(a, 4).let { b -> (0 until 4).sumOf { (b[it].toLong() and 0xFF) shl (8 * it) } }
    private fun put16(a: Long, v: Int) = write(a, byteArrayOf(v.toByte(), (v shr 8).toByte()))
    private fun put32(a: Long, v: Long) = write(a, ByteArray(4) { (v shr (8 * it)).toByte() })

    @Test
    fun `HP back to full, PP kept for the Pokémon that came out, money at the most`() {
        val l = cfg.battleMonLayout
        val mon = cfg.battleMons
        put16(mon + l.species, 4)                 // CHARMANDER
        put16(mon + l.moves, 10)                  // SCRATCH
        write(mon + l.pp, byteArrayOf(35, 25, 0, 0))
        put16(mon + l.maxHp, 39); put16(mon + l.hp, 39)
        val s = BuiltInCheats.Session()
        val all = Kind.entries.toSet()
        fun step(battle: Boolean = true) = s.step(cfg, all, battle, ::read, ::write)
        step()
        put16(mon + l.hp, 12); write(mon + l.pp, byteArrayOf(34, 25, 0, 0))
        step()
        assertEquals(39, u16(mon + l.hp))
        assertEquals(35, read(mon + l.pp, 1)[0].toInt())
        // Another Pokémon switched in: its own PP is what's kept, never the last one's.
        put16(mon + l.species, 7); write(mon + l.pp, byteArrayOf(10, 0, 0, 0))
        step()
        assertEquals(10, read(mon + l.pp, 1)[0].toInt())
        // A fainted one is left at 0.
        put16(mon + l.hp, 0); step()
        assertEquals(0, u16(mon + l.hp))
        // MAX MONEY: SaveBlock1 / 2 behind their pointers, the money XORed with the key.
        put32(cfg.saveBlock1Ptr, 0x0202552CL); put32(cfg.saveBlock2Ptr, 0x02024588L)
        put32(0x02024588L + cfg.encryptionKeyOff, 0x12345678L)
        step(battle = false)
        assertEquals(cfg.maxMoney, u32(0x0202552CL + cfg.moneyOff) xor 0x12345678L)
        assertEquals(listOf(Kind.INFINITE_HP, Kind.INFINITE_PP, Kind.MAX_MONEY), BuiltInCheats.supported(cfg))
    }
}

/** CHEATS > BUILT IN on a Gen 5 DS game: a fake memory laid out as Black 2's battle and save image say. */
class BuiltInCheatsGen5Test {
    private val cfg = GEN5_BLACK2
    private val b = cfg.battle!!
    private val mem = HashMap<Long, Byte>()
    private fun read(a: Long, n: Int) = ByteArray(n) { mem[a + it] ?: 0 }
    private fun write(a: Long, v: ByteArray): Boolean { v.forEachIndexed { i, x -> mem[a + i] = x }; return true }
    private fun u16(a: Long) = (read(a, 2)[0].toInt() and 0xFF) or ((read(a, 2)[1].toInt() and 0xFF) shl 8)
    private fun u32(a: Long) = read(a, 4).let { x -> (0 until 4).sumOf { (x[it].toLong() and 0xFF) shl (8 * it) } }
    private fun put16(a: Long, v: Int) = write(a, byteArrayOf(v.toByte(), (v shr 8).toByte()))
    private fun put32(a: Long, v: Long) = write(a, ByteArray(4) { (v shr (8 * it)).toByte() })

    // As in a headless Black 2 battle (2026-12-13): GameSystem -> proc system -> the battle's proc -> its main module.
    private val gs = 0x0223B280L; private val ps = 0x0223B2E4L; private val proc = 0x02246B28L
    private val main = 0x022572A0L; private val param = 0x02250000L
    private val copyA = 0x0225B1E4L; private val copyB = 0x0225C0E0L

    private fun battle(on: Boolean) {
        put32(b.gameSystemPtr, if (on) gs else 0)
        put32(gs + b.offProcSys, ps); put32(ps + b.offCurrentProc, proc)
        put32(proc + b.offProcOverlay, b.battleOverlay.toLong())
        put32(proc + b.offProcParam, param); put32(proc + b.offProcWork, main)
        put32(param + b.offRule, 0)
        put32(main + b.offParties, copyA); put32(main + b.offParties2 + 4, copyB)   // the second copy in another place
        for (c in longArrayOf(copyA, copyB)) {
            put16(c + 0x0C, 500); put16(c + 0x0E, 356); put16(c + 0x10, 356); mem[c + GEN5_POKE_ID] = 0
            put16(c + 0x104, 394); mem[c + 0x106] = 15
            put16(c + 0x10A, 394); mem[c + 0x10C] = 15   // the half the move panel shows
        }
    }

    @Test
    fun `a double battle's second one too, its shown PP included, and not a move it mimics`() {
        val s = BuiltInCheats.Session()
        battle(true)
        put32(param + b.offRule, 1)
        val second = longArrayOf(copyA + 0x224, copyB + 0x224)
        for ((i, list) in longArrayOf(main + b.offParties + 4, main + b.offParties2 + 8).withIndex()) {
            val c = second[i]
            put32(list, c)
            put16(c + 0x0C, 35); put16(c + 0x0E, 39); put16(c + 0x10, 39); mem[c + GEN5_POKE_ID] = 1
            put16(c + 0x104, 47); mem[c + 0x106] = 15; put16(c + 0x10A, 47); mem[c + 0x10C] = 15
            put16(c + 0x112, 102); mem[c + 0x114] = 10; put16(c + 0x118, 102); mem[c + 0x11A] = 10
        }
        fun step() = s.stepGen5(cfg, setOf(Kind.INFINITE_PP), ::read, ::write)
        step()
        for (c in second) {
            mem[c + 0x106] = 14; mem[c + 0x10C] = 14
            put16(c + 0x118, 200); mem[c + 0x11A] = 4   // the shown half is the copied move, with a PP of its own
            mem[c + 0x114] = 9
        }
        step()
        for (c in second) {
            assertEquals(15, read(c + 0x106, 1)[0].toInt())
            assertEquals(15, read(c + 0x10C, 1)[0].toInt())
            assertEquals(10, read(c + 0x114, 1)[0].toInt())
            assertEquals(4, read(c + 0x11A, 1)[0].toInt())
        }
    }

    @Test
    fun `both battle copies back to full HP and their PP, money held at the most`() {
        val s = BuiltInCheats.Session()
        val all = Kind.entries.toSet()
        fun step() = s.stepGen5(cfg, all, ::read, ::write)
        battle(true)
        step()
        for (c in longArrayOf(copyA, copyB)) { put16(c + 0x10, 300); mem[c + 0x106] = 14; mem[c + 0x10C] = 14 }
        step()
        for (c in longArrayOf(copyA, copyB)) {
            assertEquals(356, u16(c + 0x10))
            assertEquals(15, read(c + 0x106, 1)[0].toInt())
            assertEquals(15, read(c + 0x10C, 1)[0].toInt())
        }
        // Fainted stays fainted.
        put16(copyA + 0x10, 0); step()
        assertEquals(0, u16(copyA + 0x10))
        // Out of the battle nothing of it is touched; money: the save image's u32 at 9,999,999.
        battle(false)
        put16(copyA + 0x10, 100)
        val sc = 0x02200000L; val bs = 0x02200100L; val img = 0x02210000L
        put32(cfg.saveControlPtr, sc); put32(sc + cfg.offBackupSystem, bs); put32(bs + cfg.offImage, img)
        put32(img + cfg.moneyOff, 1234)
        step()
        assertEquals(100, u16(copyA + 0x10))
        assertEquals(9_999_999L, u32(img + cfg.moneyOff))
        assertEquals(0, step())
        assertEquals(Kind.entries.toList(), BuiltInCheats.supportedDs("IREO", 0, hackHeader = false))
        assertEquals(emptyList<Kind>(), BuiltInCheats.supportedDs("IREO", 0, hackHeader = true))
        assertEquals(emptyList<Kind>(), BuiltInCheats.supportedDs("CPUF", 0, hackHeader = false))
    }
}

/** CHEATS > BUILT IN on a Gen 4 DS game: a fake memory laid out as Platinum's battle and save say, with real (encrypted)
 * party records. */
class BuiltInCheatsGen4Test {
    private val cfg = GEN4_PLATINUM_US
    private val b = cfg.battle!!
    private val mem = HashMap<Long, Byte>()
    private fun read(a: Long, n: Int) = ByteArray(n) { mem[a + it] ?: 0 }
    private fun write(a: Long, v: ByteArray): Boolean { v.forEachIndexed { i, x -> mem[a + i] = x }; return true }
    private fun u16(a: Long) = (read(a, 2)[0].toInt() and 0xFF) or ((read(a, 2)[1].toInt() and 0xFF) shl 8)
    private fun u32(a: Long) = read(a, 4).let { x -> (0 until 4).sumOf { (x[it].toLong() and 0xFF) shl (8 * it) } }
    private fun put16(a: Long, v: Int) = write(a, byteArrayOf(v.toByte(), (v shr 8).toByte()))
    private fun put32(a: Long, v: Long) = write(a, ByteArray(4) { (v shr (8 * it)).toByte() })

    // As in a headless Platinum wild battle (2026-12-13): sFieldSystem -> its process manager -> the battle's app -> the
    // BattleSystem, whose BattleContext holds the BattleMons and whose parties[0] the player's battle party.
    private val fs = 0x0229F978L; private val pm = 0x0229FA64L; private val child = 0x022A6498L
    private val bs = 0x022BF998L; private val ctx = 0x022C2A14L; private val party = 0x022C9A40L

    /** The games' LCG stream over [b] (one u16 a step), as Gen4Reader's gen4Crypt. */
    private fun crypt(b: ByteArray, seed: Long): ByteArray {
        var s = seed and 0xFFFFFFFFL
        val out = ByteArray(b.size)
        for (i in b.indices step 2) {
            s = (s * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL
            val w = ((b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)) xor (s ushr 16).toInt()
            out[i] = w.toByte(); out[i + 1] = (w shr 8).toByte()
        }
        return out
    }

    /** A 236-byte record, encrypted: personality 0 (blocks in ABCD order), [species], [moves] with [pp], [hp] of [maxHp]. */
    private fun record(personality: Long, species: Int, moves: IntArray, pp: IntArray, hp: Int, maxHp: Int): ByteArray {
        val blocks = ByteArray(0x80)
        blocks[0] = species.toByte(); blocks[1] = (species shr 8).toByte()
        for (k in 0 until 4) { blocks[32 + 2 * k] = moves[k].toByte(); blocks[33 + 2 * k] = (moves[k] shr 8).toByte(); blocks[40 + k] = pp[k].toByte() }
        var sum = 0
        for (i in 0 until 0x80 step 2) sum += (blocks[i].toInt() and 0xFF) or ((blocks[i + 1].toInt() and 0xFF) shl 8)
        sum = sum and 0xFFFF
        val fields = ByteArray(0x64)
        fields[4] = 50; fields[6] = hp.toByte(); fields[7] = (hp shr 8).toByte(); fields[8] = maxHp.toByte(); fields[9] = (maxHp shr 8).toByte()
        val out = ByteArray(GEN4_MON_SIZE)
        for (i in 0 until 4) out[i] = (personality shr (8 * i)).toByte()
        out[6] = sum.toByte(); out[7] = (sum shr 8).toByte()
        crypt(blocks, sum.toLong()).copyInto(out, 8)
        crypt(fields, personality).copyInto(out, 0x88)
        return out
    }

    private fun battleMon(battler: Int, personality: Long, species: Int, moves: IntArray, pp: IntArray, hp: Int, maxHp: Int) {
        val a = ctx + b.offBattleMons + battler.toLong() * b.battleMonSize
        put16(a, species)
        for (k in 0 until 4) { put16(a + 0x0C + 2 * k, moves[k]); mem[a + 0x2C + k] = pp[k].toByte() }
        put32(a + 0x4C, hp.toLong()); put32(a + 0x50, maxHp.toLong()); put32(a + 0x68, personality)
    }

    private fun battle(on: Boolean) {
        put32(b.fieldSystemPtr, if (on) fs else 0)
        put32(fs, pm); put32(pm + b.offChild, child)
        put32(b.battleTemplate, 0x021D0D81); put32(child, 0x021D0D81)
        put32(child + b.offAppData, bs)
        put32(bs + b.offBattleCtx, ctx); put32(bs + b.offParties, party)
        put32(party + 4, 2)
    }

    private val movesA = intArrayOf(53, 307, 347, 410)
    private val movesB = intArrayOf(332, 370, 19, 432)

    @Test
    fun `both battlers, their BattleMons and battle party records back to full HP and their PP, money held at the most`() {
        val s = BuiltInCheats.Session()
        val all = Kind.entries.toSet()
        fun step() = s.stepGen4(cfg, all, ::read, ::write)
        battle(true)
        val pA = 0x8FC00570L; val pB = 0x12340678L   // both with the blocks in ABCD order
        write(party + 8, record(pA, 392, movesA, intArrayOf(15, 5, 20, 30), 210, 210))
        write(party + 8 + GEN4_MON_SIZE, record(pB, 398, movesB, intArrayOf(20, 5, 15, 15), 217, 217))
        battleMon(0, pA, 392, movesA, intArrayOf(15, 5, 20, 30), 210, 210)
        battleMon(2, pB, 398, movesB, intArrayOf(20, 5, 15, 15), 217, 217)
        step()   // their PP as they came out
        // A turn: both hit and a move each used, in the BattleMons and (BattleMon_CopyToParty) the records.
        battleMon(0, pA, 392, movesA, intArrayOf(15, 5, 19, 30), 81, 210)
        battleMon(2, pB, 398, movesB, intArrayOf(20, 5, 15, 14), 125, 217)
        write(party + 8, record(pA, 392, movesA, intArrayOf(15, 5, 19, 30), 81, 210))
        write(party + 8 + GEN4_MON_SIZE, record(pB, 398, movesB, intArrayOf(20, 5, 15, 14), 125, 217))
        step()
        for ((battler, want) in listOf(0 to (210 to listOf(15, 5, 20, 30)), 2 to (217 to listOf(20, 5, 15, 15)))) {
            val a = ctx + b.offBattleMons + battler.toLong() * b.battleMonSize
            assertEquals(want.first.toLong(), u32(a + 0x4C))
            assertEquals(want.second, (0 until 4).map { read(a + 0x2C + it, 1)[0].toInt() })
        }
        val recA = decodeGen4PartyMon(read(party + 8, GEN4_MON_SIZE), 0)!!
        val recB = decodeGen4PartyMon(read(party + 8 + GEN4_MON_SIZE, GEN4_MON_SIZE), 0)!!
        assertEquals(210, recA.hp); assertEquals(listOf(15, 5, 20, 30), recA.pp.toList())
        assertEquals(217, recB.hp); assertEquals(listOf(20, 5, 15, 15), recB.pp.toList())
        // Fainted stays fainted.
        put32(ctx + b.offBattleMons + 0x4C, 0); step()
        assertEquals(0L, u32(ctx + b.offBattleMons + 0x4C))
        // A battler that isn't in the player's party (a multi battle's partner) is left alone.
        battleMon(2, 0x0BADF00DL, 398, movesB, intArrayOf(20, 5, 15, 15), 50, 217); step()
        assertEquals(50L, u32(ctx + b.offBattleMons + 2L * b.battleMonSize + 0x4C))
        // Out of the battle nothing of it is touched; money: TrainerInfo's u32 at 999,999.
        battle(false)
        put32(ctx + b.offBattleMons + 0x4C, 100)
        val save = 0x0227E19CL
        put32(cfg.saveDataPtr, save)
        val money = save + cfg.bodyOff + cfg.trainerOff + 0x14
        put32(money, 99)
        step()
        assertEquals(100L, u32(ctx + b.offBattleMons + 0x4C))
        assertEquals(999_999L, u32(money))
        assertEquals(0, step())
        assertEquals(Kind.entries.toList(), BuiltInCheats.supportedDs("CPUE", 1, hackHeader = false))
        assertEquals(Kind.entries.toList(), BuiltInCheats.supportedDs("IPKE", 0, hackHeader = false))
        assertEquals(Kind.entries.toList(), BuiltInCheats.supportedDs("IPGE", 0, hackHeader = false))
        assertEquals(emptyList<Kind>(), BuiltInCheats.supportedDs("IPKE", 0, hackHeader = true))
        for ((code, rev) in DsBag.SAME_CODE_BUILDS) assertEquals(Kind.entries.toList(), BuiltInCheats.supportedDs(code, rev, hackHeader = false))
        assertEquals(emptyList<Kind>(), BuiltInCheats.supportedDs("IPGI", 0, hackHeader = false))
        // Boundless Black 2: on the builds Black 2's helpers were tried on, not by its header alone.
        for (b in BoundlessBlack2.BUILDS) {
            val want = if (BoundlessBlack2.gen5QolProven(b)) Kind.entries.toList() else emptyList()
            assertEquals(b.version, want, BuiltInCheats.supportedDs(BoundlessBlack2.CODE, 0, hackHeader = true, boundless = b))
        }
        assertEquals(emptyList<Kind>(), BuiltInCheats.supportedDs(BoundlessBlack2.CODE, 0, hackHeader = false))
    }
}
