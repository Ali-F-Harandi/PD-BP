package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Crystal's PC moves (Gen2BoxSwap.kt), and Gold / Silver's at the end: their code in both carts (skipped without them), and the calls on a stand-in game
 * that does what SendGetMonIntoFromBox / RemoveMonFromPartyOrBox do once the loop comes by again - the order, the
 * arguments, the checks and every refusal before a call.
 */
class Gen2BoxSwapTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "gbc")

    @Test
    fun `the calls' code is in the English and the German cart, each only its own`() {
        val en = File(dir, "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")
        val de = File(dir, "Pokemon - Kristall-Edition (Germany).gbc")
        // Each cart is checked on its own when it's here (a missing German cart once skipped the English check too).
        assumeTrue("no Crystal cart", en.isFile || de.isFile)
        fun Gen2BoxCalls.on(f: File) = f.readBytes().let { rom -> codeMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) } }
        // The party SWITCH's code is checked on its own (a miss there must leave the PC's moves on).
        fun Gen2BoxCalls.switchOn(f: File) = f.readBytes().let { rom -> switchMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) } }
        if (en.isFile) assertTrue(GEN2_BOX_CALLS_CRYSTAL.switchOn(en))
        if (de.isFile) assertTrue(GEN2_BOX_CALLS_CRYSTAL_DE.switchOn(de))
        if (en.isFile) {
            assertTrue(GEN2_BOX_CALLS_CRYSTAL.on(en))
            assertFalse(GEN2_BOX_CALLS_CRYSTAL_DE.on(en))
        }
        if (de.isFile) {
            assertTrue(GEN2_BOX_CALLS_CRYSTAL_DE.on(de))
            assertFalse(GEN2_BOX_CALLS_CRYSTAL.on(de))
        }
        assertTrue(GbField.Crystal.boxCalls === GEN2_BOX_CALLS_CRYSTAL && GbField.CrystalDe.boxCalls === GEN2_BOX_CALLS_CRYSTAL_DE)
    }

    @Test
    fun `French, Italian and Spanish Crystal's calls - each cart's code, only its own`() {
        val carts = listOf(
            "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc" to GEN2_BOX_CALLS_CRYSTAL,
            "Pokemon - Kristall-Edition (Germany).gbc" to GEN2_BOX_CALLS_CRYSTAL_DE,
            "Pokemon - Version Cristal (France).gbc" to GEN2_BOX_CALLS_CRYSTAL_FR,
            "Pokemon - Versione Cristallo (Italy).gbc" to GEN2_BOX_CALLS_CRYSTAL_IT,
            "Pokemon - Edicion Cristal (Spain).gbc" to GEN2_BOX_CALLS_CRYSTAL_ES,
        )
        val here = carts.filter { File(dir, it.first).isFile }
        assumeTrue("no French / Italian / Spanish Crystal cart", here.any { it.second !== GEN2_BOX_CALLS_CRYSTAL && it.second !== GEN2_BOX_CALLS_CRYSTAL_DE })
        for ((name, own) in here) {
            val rom = File(dir, name).readBytes()
            for ((_, calls) in carts) assertEquals(name, calls === own, calls.codeMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) })
            assertTrue(name, own.switchMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) })
        }
        assertTrue(GbField.CrystalFr.boxCalls === GEN2_BOX_CALLS_CRYSTAL_FR && GbField.CrystalIt.boxCalls === GEN2_BOX_CALLS_CRYSTAL_IT &&
            GbField.CrystalEs.boxCalls === GEN2_BOX_CALLS_CRYSTAL_ES)
    }

    private val cfg = GEN2_CRYSTAL
    private val calls = GEN2_BOX_CALLS_CRYSTAL

    /** WRAM bank 1 and the box: a party and a box of Pokémon told apart by species and OT ID. */
    private class Game(val cfg: Gen2Config, val calls: Gen2BoxCalls) : GameCalls {
        val wram = ByteArray(0x1000)
        val wram0 = ByteArray(0x1000)   // C000-CFFF (wLinkMode)
        val sram = ByteArray(0x450)
        val sramTop = ByteArray(0x10)   // A000-A00F: sCheckValue1, sPlayerData's ID
        val saved = mutableListOf<Int>()   // bank 5 calls, in order
        var pending: Int? = null
        val ran = mutableListOf<Pair<Int, Int>>()
        var onField = true
        /** The loop stops coming by after this many more calls (null: never). */
        var callsLeft: Int? = null

        init { (if (cfg === GEN2_GOLD) GbField.Gold else GbField.Crystal).standOnMap(this) }

        private fun at(addr: Long): Pair<ByteArray, Int> = when {
            addr >= cartRam(1, 0xA000) && (addr and 0xFFFF) < 0xA010 -> sramTop to (addr and 0xFFFF).toInt() - 0xA000
            addr >= cartRam(1, 0xA000) -> sram to (addr and 0xFFFF).toInt() - (calls.box and 0xFFFF).toInt()
            (addr and 0xFFFF) < 0xD000 -> wram0 to (addr and 0xFFFF).toInt() - 0xC000
            else -> wram to (addr and 0xFFFF).toInt() - 0xD000
        }
        operator fun get(addr: Long) = at(addr).let { (m, i) -> m[i].toInt() and 0xFF }
        operator fun set(addr: Long, v: Int) = at(addr).let { (m, i) -> m[i] = v.toByte() }
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        override fun read(addr: Long, len: Int) = ByteArray(len) { get(addr + it).toByte() }
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> set(addr + i, b.toInt()) }; return true }
        override fun rom(off: Long, len: Int): ByteArray? = null

        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int): Boolean {
            callsLeft?.let { if (it <= 0) onField = false else callsLeft = it - 1 }
            if (!onField) return false
            pending?.let { run(it) }
            assertEquals(calls.at, at)
            pending = null
            if (fn == 0x0008 && a == 5) saved += hl
            else if (fn == 0x0008 && a == 0x14) pending = SWITCH.also { assertEquals(calls.switchMons, hl) }
            else if (fn == 0x0008) pending = hl.also { assertEquals(3, a) }
            return true
        }

        val partyCount get() = this[cfg.partyCount]
        val boxCount get() = this[calls.box]
        fun partyMon(i: Int) = read(cfg.partyMons + i * 0x30, 0x30)
        fun boxMon(i: Int) = read(calls.box + 0x16 + i * 32, 32)

        // The game's two routines, on wCurPartyMon and wPokemonWithdrawDepositParameter; SwapMonAndMail on wSwitchMonTo / From.
        private fun run(fn: Int) {
            if (fn == SWITCH) {
                val to = this[calls.switchTo]
                val from = this[calls.switchFrom]
                ran += fn to to * 16 + from
                val sTo = this[cfg.partyCount + 1 + to]
                this[cfg.partyCount + 1 + to] = this[cfg.partyCount + 1 + from]
                this[cfg.partyCount + 1 + from] = sTo
                val mTo = partyMon(to)
                write(cfg.partyMons + to * 0x30, partyMon(from))
                write(cfg.partyMons + from * 0x30, mTo)
                return
            }
            val slot = this[calls.curPartyMon]
            val param = this[calls.withdrawDeposit]
            ran += fn to param
            if (fn == calls.send && param == 0) {          // box -> party's end
                val n = partyCount
                this[cfg.partyCount] = n + 1
                this[cfg.partyCount + 1 + n] = this[calls.curPartySpecies]
                this[cfg.partyCount + 2 + n] = 0xFF
                write(cfg.partyMons + n * 0x30, boxMon(slot) + ByteArray(16))
            } else if (fn == calls.send && param == 1) {   // party -> box's end
                val n = boxCount
                this[calls.box] = n + 1
                this[(calls.box + 1) + n] = this[calls.curPartySpecies]
                this[(calls.box + 2) + n] = 0xFF
                write(calls.box + 0x16 + n * 32, partyMon(slot).copyOf(32))
            } else if (fn == calls.remove && param == 1) { // out of the box
                val n = boxCount
                for (i in slot until n - 1) { this[(calls.box + 1) + i] = this[(calls.box + 2) + i]; write(calls.box + 0x16 + i * 32, boxMon(i + 1)) }
                this[calls.box + n] = 0xFF
                this[calls.box] = n - 1
            } else if (fn == calls.remove && param == 0) { // out of the party
                val n = partyCount
                for (i in slot until n - 1) { this[cfg.partyCount + 1 + i] = this[cfg.partyCount + 2 + i]; write(cfg.partyMons + i * 0x30, partyMon(i + 1)) }
                this[cfg.partyCount + n] = 0xFF
                this[cfg.partyCount] = n - 1
            }
        }

        fun mon(species: Int, ot: Int, hp: Int = 20, item: Int = 0) = ByteArray(0x30).also {
            it[0] = species.toByte(); it[1] = item.toByte(); it[6] = (ot shr 8).toByte(); it[7] = ot.toByte()
            it[0x22] = (hp shr 8).toByte(); it[0x23] = hp.toByte()
        }

        fun party(vararg mons: ByteArray) {
            this[cfg.partyCount] = mons.size
            mons.forEachIndexed { i, m -> this[cfg.partyCount + 1 + i] = m[0].toInt() and 0xFF; write(cfg.partyMons + i * 0x30, m) }
            this[cfg.partyCount + 1 + mons.size] = 0xFF
        }

        fun box(vararg mons: ByteArray) {
            this[calls.box] = mons.size
            mons.forEachIndexed { i, m -> this[(calls.box + 1) + i] = m[0].toInt() and 0xFF; write(calls.box + 0x16 + i * 32, m.copyOf(32)) }
            this[(calls.box + 1) + mons.size] = 0xFF
        }
    }

    private companion object { const val SWITCH = -1 }

    private fun Game.partySpecies() = (0 until partyCount).map { partyMon(it)[0].toInt() and 0xFF }
    private fun Game.boxSpecies() = (0 until boxCount).map { boxMon(it)[0].toInt() and 0xFF }

    @Test
    fun `WITHDRAW - copied into the party, then taken out of the box`() {
        val g = Game(cfg, calls)
        g.party(g.mon(152, 1))
        g.box(g.mon(16, 2), g.mon(19, 3))
        val key = gen2MonKey(g.boxMon(1), 0)
        assertEquals(BoxSwapResult.SWAPPED, calls.withdraw(g, cfg, 1, key))
        assertEquals(listOf(calls.send to 0, calls.remove to 1), g.ran)
        assertEquals(listOf(152, 19), g.partySpecies())
        assertEquals(listOf(16), g.boxSpecies())
    }

    @Test
    fun `DEPOSIT - copied into the box, then taken out of the party`() {
        val g = Game(cfg, calls)
        g.party(g.mon(152, 1), g.mon(25, 4))
        g.box(g.mon(16, 2))
        assertEquals(BoxSwapResult.SWAPPED, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))
        assertEquals(listOf(calls.send to 1, calls.remove to 0), g.ran)
        assertEquals(listOf(25), g.partySpecies())
        assertEquals(listOf(16, 152), g.boxSpecies())
    }

    @Test
    fun `SWAP - a full party's Pokémon into the box, then the box's out`() {
        val g = Game(cfg, calls)
        g.party(*Array(6) { g.mon(10 + it, it) })
        g.box(g.mon(16, 20), g.mon(19, 21))
        val r = calls.swap(g, cfg, 0, gen2MonKey(g.boxMon(0), 0), 2, gen2MonKey(g.partyMon(2), 0))
        assertEquals(BoxSwapResult.SWAPPED, r)
        assertEquals(listOf(10, 11, 13, 14, 15, 16), g.partySpecies())
        assertEquals(listOf(19, 12), g.boxSpecies())
    }

    @Test
    fun `refused before any call`() {
        val g = Game(cfg, calls)
        g.party(*Array(6) { g.mon(10 + it, it) })
        g.box(g.mon(16, 20))
        assertEquals(BoxSwapResult.PARTY_FULL, calls.withdraw(g, cfg, 0, gen2MonKey(g.boxMon(0), 0)))
        assertEquals(BoxSwapResult.CHANGED, calls.withdraw(g, cfg, 0, 12345L))
        assertEquals(BoxSwapResult.CHANGED, calls.withdraw(g, cfg, 1, gen2MonKey(g.boxMon(0), 0)))

        g.party(g.mon(152, 1, item = 0xB5), g.mon(25, 4))            // SURF_MAIL
        assertEquals(BoxSwapResult.HOLDS_MAIL, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))

        g.party(g.mon(152, 1), g.mon(25, 4, hp = 0))                  // the other one has fainted
        assertEquals(BoxSwapResult.LAST_MON, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))
        g.party(g.mon(152, 1))
        assertEquals(BoxSwapResult.LAST_MON, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))
        g.party(g.mon(152, 1), g.mon(0xFD, 4).also { it[0] = 25 })    // the other one is an egg
        g[cfg.partyCount + 2] = 0xFD
        assertEquals(BoxSwapResult.LAST_MON, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))

        g.party(g.mon(152, 1), g.mon(25, 4))
        g.box(*Array(20) { g.mon(16, 100 + it) })
        assertEquals(BoxSwapResult.BOX_FULL, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))
        assertEquals(emptyList<Pair<Int, Int>>(), g.ran)
    }

    @Test
    fun `party SWITCH - the game's SwapMonAndMail on the two slots, refused if the party changed`() {
        for ((c, k) in listOf(GEN2_CRYSTAL to GEN2_BOX_CALLS_CRYSTAL, GEN2_GOLD to GEN2_BOX_CALLS_GOLD)) {
            val g = Game(c, k)
            g.party(g.mon(152, 1), g.mon(25, 4), g.mon(16, 7))
            val key = { i: Int -> gen2MonKey(g.partyMon(i), 0) }
            val (k0, k2) = key(0) to key(2)
            assertEquals(PartySwapResult.FAILED, k.swapParty(g, c, 0, k2, 2, k0))      // not what the companion showed
            assertEquals(PartySwapResult.FAILED, k.swapParty(g, c, 0, k0, 3, 0L))      // past the party
            assertEquals(emptyList<Pair<Int, Int>>(), g.ran)
            assertEquals(PartySwapResult.SWAPPED, k.swapParty(g, c, 0, k0, 2, k2))
            assertEquals(listOf(SWITCH to 0 * 16 + 2), g.ran)
            assertEquals(listOf(16, 25, 152), g.partySpecies())
            assertEquals(listOf(16, 25, 152), (0 until 3).map { g[c.partyCount + 1 + it] })
            g.onField = false
            assertEquals(PartySwapResult.NOT_NOW, k.swapParty(g, c, 0, key(0), 1, key(1)))
            assertEquals(listOf(16, 25, 152), g.partySpecies())
        }
    }

    @Test
    fun `off the field the loop never comes by - NOT_NOW, nothing written`() {
        val g = Game(cfg, calls)
        g.party(g.mon(152, 1))
        g.box(g.mon(16, 2))
        g.onField = false
        assertEquals(BoxSwapResult.NOT_NOW, calls.withdraw(g, cfg, 0, gen2MonKey(g.boxMon(0), 0)))
        assertEquals(1, g.partyCount)
        assertEquals(1, g.boxCount)
    }

    @Test
    fun `CHANGE BOX - SaveBox, the new wCurBox, LoadBox, then the save, only on this player's save`() {
        val g = Game(cfg, calls)
        g[calls.curBox] = 2
        g[calls.saveCheck] = 99
        g[calls.playerId] = 0xEC; g[calls.playerId + 1] = 0x78
        g[calls.savedPlayerId] = 0xEC; g[calls.savedPlayerId + 1] = 0x77
        assertEquals(BoxChangeResult.OTHER_SAVE, calls.changeBox(g, 7))
        g[calls.saveCheck] = 0; g[calls.savedPlayerId + 1] = 0x78
        assertEquals(BoxChangeResult.OTHER_SAVE, calls.changeBox(g, 7))   // never saved
        g[calls.saveCheck] = 99
        assertEquals(BoxChangeResult.FAILED, calls.changeBox(g, 14))
        assertEquals(emptyList<Int>(), g.saved)
        assertEquals(BoxChangeResult.CHANGED, calls.changeBox(g, 7))
        assertEquals(listOf(calls.saveBox, calls.loadBox, calls.saveGame), g.saved)
        assertEquals(7, g[calls.curBox])
        g.onField = false
        assertEquals(BoxChangeResult.NOT_NOW, calls.changeBox(g, 3))
        assertEquals(7, g[calls.curBox])
    }

    @Test
    fun `SAVE GAME - the player's own save only, and SaveGameData alone`() {
        val g = Game(cfg, calls)
        g[calls.saveCheck] = 99
        g[calls.playerId] = 0xEC; g[calls.savedPlayerId] = 0xED
        assertEquals(GameSaveResult.OTHER_SAVE, GbField.Crystal.saveGame(g))
        g[calls.savedPlayerId] = 0xEC; g[calls.saveCheck] = 0
        assertEquals(GameSaveResult.OTHER_SAVE, GbField.Crystal.saveGame(g))   // never saved
        g[calls.saveCheck] = 99
        g[wramx(1, 0xD438)] = 1   // wScriptRunning
        assertEquals(GameSaveResult.NOT_NOW, GbField.Crystal.saveGame(g))
        g[wramx(1, 0xD438)] = 0
        assertEquals(emptyList<Int>(), g.saved)
        assertEquals(GameSaveResult.SAVED, GbField.Crystal.saveGame(g))
        assertEquals(listOf(calls.saveGame), g.saved)
        g.callsLeft = 1
        assertEquals(GameSaveResult.FAILED, GbField.Crystal.saveGame(g))   // the loop never came by again
    }

    @Test
    fun `CHANGE BOX stopped half way - wCurBox always names the box sBox holds`() {
        fun game() = Game(cfg, calls).also { g ->
            g[calls.curBox] = 2
            g[calls.saveCheck] = 99
            g[calls.playerId] = 0xEC; g[calls.playerId + 1] = 0x78
            g[calls.savedPlayerId] = 0xEC; g[calls.savedPlayerId + 1] = 0x78
        }
        // SaveBox and its settle ran, then the loop stopped: LoadBox never ran, so sBox is still box 2.
        game().let { g ->
            g.callsLeft = 2
            assertEquals(BoxChangeResult.FAILED, calls.changeBox(g, 7))
            assertEquals(listOf(calls.saveBox), g.saved)
            assertEquals(2, g[calls.curBox])
        }
        // LoadBox ran (sBox is box 7 now), then nothing more: loading box 2 back can't run either, so wCurBox stays 7.
        game().let { g ->
            g.callsLeft = 4
            assertEquals(BoxChangeResult.FAILED, calls.changeBox(g, 7))
            assertEquals(listOf(calls.saveBox, calls.loadBox), g.saved)
            assertEquals(7, g[calls.curBox])
        }
    }

    @Test
    fun `the PC's moves wait where the bag's PC would - not while a script runs`() {
        val g = Game(cfg, calls)
        g[wramx(1, 0xD438)] = 1   // wScriptRunning
        assertEquals(BoxSwapResult.NOT_NOW, GbField.Crystal.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED })
        g[wramx(1, 0xD438)] = 0
        assertEquals(BoxSwapResult.SWAPPED, GbField.Crystal.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED })
        g[cfg.battleMode] = 1
        assertEquals(BoxSwapResult.NOT_NOW, GbField.Crystal.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED })
        g[cfg.battleMode] = 0
        // The Bug-Catching Contest (wStatusFlags2 bit 2: the game hides all but the lead) and a link: no PC there.
        g[wramx(1, 0xD84D)] = 0x04
        assertEquals(BoxSwapResult.NOT_NOW, GbField.Crystal.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED })
        g[wramx(1, 0xD84D)] = 0x01   // another flag in the byte: no matter
        assertEquals(BoxSwapResult.SWAPPED, GbField.Crystal.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED })
        g[0xC2DCL] = 1
        assertEquals(BoxSwapResult.NOT_NOW, GbField.Crystal.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED })
    }

    private val gsDir get() = dir
    private val goldSilver = listOf(
        "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD,
        "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER,
        "Pokemon - Goldene Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD_DE,
        "Pokemon - Silberne Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER_DE,
        "Pokemon - Version Or (France) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD_FR,
        "Pokemon - Version Argent (France) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER_FR,
        "Pokemon - Versione Oro (Italy) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD_IT,
        "Pokemon - Versione Argento (Italy) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER_IT,
        "Pokemon - Edicion Oro (Spain) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD_ES,
        "Pokemon - Edicion Plata (Spain) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER_ES,
    )

    @Test
    fun `Gold and Silver's calls - each cart's code, only its own`() {
        val here = goldSilver.filter { File(gsDir, it.first).isFile }
        assumeTrue("no Gold / Silver cart", here.isNotEmpty())
        for ((name, own) in here) {
            val rom = File(gsDir, name).readBytes()
            for ((_, calls) in goldSilver) {
                val ok = calls.codeMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) }
                assertEquals("$name / ${calls.remove.toString(16)}", calls === own, ok)
            }
            assertTrue(name, own.switchMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) })
        }
        assertTrue(GbField.Gold.boxCalls === GEN2_BOX_CALLS_GOLD && GbField.Silver.boxCalls === GEN2_BOX_CALLS_SILVER)
        assertTrue(GbField.GoldDe.boxCalls === GEN2_BOX_CALLS_GOLD_DE && GbField.SilverDe.boxCalls === GEN2_BOX_CALLS_SILVER_DE)
    }

    @Test
    fun `Gold - WITHDRAW, DEPOSIT and CHANGE BOX at its own addresses`() {
        val cfg = GEN2_GOLD
        val calls = GEN2_BOX_CALLS_GOLD
        val g = Game(cfg, calls)
        g.party(g.mon(155, 1), g.mon(16, 4))
        g.box(g.mon(129, 2), g.mon(74, 3))
        assertEquals(BoxSwapResult.SWAPPED, calls.withdraw(g, cfg, 1, gen2MonKey(g.boxMon(1), 0)))
        assertEquals(listOf(155, 16, 74), g.partySpecies())
        assertEquals(BoxSwapResult.SWAPPED, calls.deposit(g, cfg, 0, gen2MonKey(g.partyMon(0), 0)))
        assertEquals(listOf(16, 74), g.partySpecies())
        assertEquals(listOf(129, 155), g.boxSpecies())
        assertEquals(listOf(calls.send to 0, calls.remove to 1, calls.send to 1, calls.remove to 0), g.ran)
        g[calls.curBox] = 0
        g[calls.saveCheck] = 99
        g[wramx(1, 0xD1A1)] = 0xD3; g[wramx(1, 0xD1A2)] = 0x48   // wPlayerID, the gold fixture's 54088
        g[cartRam(1, 0xA009)] = 0xD3; g[cartRam(1, 0xA00A)] = 0x48
        assertEquals(BoxChangeResult.CHANGED, calls.changeBox(g, 7))
        assertEquals(listOf(0x4DF6, 0x5065, 0x4C23), g.saved)
        assertEquals(7, g[wramx(1, 0xD8BC)])
    }

    @Test
    fun `Gold - the moves wait where its PC would - a script, a battle, the contest, a link`() {
        val g = Game(GEN2_GOLD, GEN2_BOX_CALLS_GOLD)
        fun move() = GbField.Gold.boxMove(g) { _, _ -> BoxSwapResult.SWAPPED }
        assertEquals(BoxSwapResult.SWAPPED, move())
        for (addr in listOf(wramx(1, 0xD15F), GEN2_GOLD.battleMode, wramx(1, 0xD042))) {
            g[addr] = 1
            assertEquals(BoxSwapResult.NOT_NOW, move())
            g[addr] = 0
        }
        g[wramx(1, 0xD572)] = 0x04   // wStatusFlags2: the Bug-Catching Contest
        assertEquals(BoxSwapResult.NOT_NOW, move())
    }

    @Test
    fun `the box to box move's code - in every Gold, Silver and Crystal cart, each only its own`() {
        val carts = listOf(
            "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc" to GEN2_BOX_CALLS_CRYSTAL,
            "Pokemon - Kristall-Edition (Germany).gbc" to GEN2_BOX_CALLS_CRYSTAL_DE,
            "Pokemon - Version Cristal (France).gbc" to GEN2_BOX_CALLS_CRYSTAL_FR,
            "Pokemon - Versione Cristallo (Italy).gbc" to GEN2_BOX_CALLS_CRYSTAL_IT,
            "Pokemon - Edicion Cristal (Spain).gbc" to GEN2_BOX_CALLS_CRYSTAL_ES,
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD,
            "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER,
            "Pokemon - Goldene Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_GOLD_DE,
            "Pokemon - Silberne Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to GEN2_BOX_CALLS_SILVER_DE,
            "Pokemon - Version Or (France) (SGB Enhanced).gbc" to GEN2_BOX_CALLS_GOLD_FR,
            "Pokemon - Version Argent (France) (SGB Enhanced).gbc" to GEN2_BOX_CALLS_SILVER_FR,
            "Pokemon - Versione Oro (Italy) (SGB Enhanced).gbc" to GEN2_BOX_CALLS_GOLD_IT,
            "Pokemon - Versione Argento (Italy) (SGB Enhanced).gbc" to GEN2_BOX_CALLS_SILVER_IT,
            "Pokemon - Edicion Oro (Spain) (SGB Enhanced).gbc" to GEN2_BOX_CALLS_GOLD_ES,
            "Pokemon - Edicion Plata (Spain) (SGB Enhanced).gbc" to GEN2_BOX_CALLS_SILVER_ES,
        )
        val here = carts.filter { File(dir, it.first).isFile }
        assumeTrue("no Gold / Silver / Crystal cart", here.isNotEmpty())
        for ((name, own) in here) {
            val rom = File(dir, name).readBytes()
            fun Gen2BoxCalls.on() = moveMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) }
            assertTrue(name, own.on())
            // Another language's calls never match (the same code in Gold and Silver of one language, and Italian / Spanish
            // Gold / Silver share the function's place but not its calls).
            for ((other, calls) in carts) if (calls.moveSignature != own.moveSignature) assertFalse("$name with $other", calls.on())
        }
    }

}
