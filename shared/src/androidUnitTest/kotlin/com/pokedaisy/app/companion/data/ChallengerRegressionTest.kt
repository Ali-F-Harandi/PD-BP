package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.stripAccents
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * Challenger Gate 2 regression suite for `shared/`:
 * - Multi-threaded stress & cache isolation (`readPcBoxes`, `readPokedexState`, `TypeChartUtil`, `DexQuery`).
 * - Reference-differential checks (`Gen3Mon.decryptGen3Substructs`, `moveKey`, `gameCase`, `foldDexName`).
 * - `MemoryReader.readInto` & `RamSnapshot.readInto` bounds and edge cases.
 */
class ChallengerRegressionTest {

    private class TestRamReader(
        val ewram: ByteArray = ByteArray(0x40000),
        val iwram: ByteArray = ByteArray(0x8000),
        val rom: ByteArray = ByteArray(0x2000000),
    ) : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = when (addr) {
            in 0x02000000L until 0x02040000L -> {
                val off = (addr - 0x02000000L).toInt()
                if (size < 0 || off + size > ewram.size) throw TelemetryDecodeException("ewram OOB")
                ewram.copyOfRange(off, off + size)
            }
            in 0x03000000L until 0x03008000L -> {
                val off = (addr - 0x03000000L).toInt()
                if (size < 0 || off + size > iwram.size) throw TelemetryDecodeException("iwram OOB")
                iwram.copyOfRange(off, off + size)
            }
            in 0x08000000L until 0x0A000000L -> {
                val off = (addr - 0x08000000L).toInt()
                if (size < 0 || off + size > rom.size) throw TelemetryDecodeException("rom OOB")
                rom.copyOfRange(off, off + size)
            }
            else -> throw TelemetryDecodeException("unmapped 0x${addr.toString(16)}")
        }

        fun writeU32(addr: Long, v: Long) {
            val b = byteArrayOf(
                (v and 0xFF).toByte(),
                ((v ushr 8) and 0xFF).toByte(),
                ((v ushr 16) and 0xFF).toByte(),
                ((v ushr 24) and 0xFF).toByte(),
            )
            writeBytes(addr, b)
        }

        fun writeBytes(addr: Long, src: ByteArray) {
            when (addr) {
                in 0x02000000L until 0x02040000L -> src.copyInto(ewram, (addr - 0x02000000L).toInt())
                in 0x03000000L until 0x03008000L -> src.copyInto(iwram, (addr - 0x03000000L).toInt())
                in 0x08000000L until 0x0A000000L -> src.copyInto(rom, (addr - 0x08000000L).toInt())
                else -> error("unmapped write 0x${addr.toString(16)}")
            }
        }
    }

    @Before
    fun setUp() {
        activeGame = GameKind.FIRERED
        romLanguage = 'E'
        romGameCode = ""
        fireRedHack = null
        emeraldHack = null
        PcGameTypes.names = emptyMap()
        PcGameTypes.chart = emptyMap()
        PokedexSource.reader = InProcessReader
        PokedexSource.romChanged()
        resetNativeBagCache()
    }

    @After
    fun tearDown() {
        setUp()
    }

    // -------------------------------------------------------------------------
    // 1. Differential: TypeChartUtil.moveKey, gameCase, DexQuery.foldDexName
    // -------------------------------------------------------------------------

    private fun refMoveKey(name: String): String {
        val accented = "ÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝàáâãäåçèéêëìíîïñòóôõöùúûüýÿĀāĂăĄąĆćĈĉĊċČčĎďĒēĔĕĖėĘęĚěĜĝĞğĠġĢģĤĥĨĩĪīĬĭĮįİĴĵĶķĹĺĻļĽľŃńŅņŇňŌōŎŏŐőŔŕŖŗŘřŚśŜŝŞşŠšŢţŤťŨũŪūŬŭŮůŰűŲųŴŵŶŷŸŹźŻżŽžƠơƯưǍǎǏǐǑǒǓǔǕǖǗǘǙǚǛǜǞǟǠǡǦǧǨǩǪǫǬǭǰǴǵǸǹǺǻȀȁȂȃȄȅȆȇȈȉȊȋȌȍȎȏȐȑȒȓȔȕȖȗȘșȚțȞȟȦȧȨȩȪȫȬȭȮȯȰȱȲȳ"
        val unaccented = "AAAAAACEEEEIIIINOOOOOUUUUYaaaaaaceeeeiiiinooooouuuuyyAaAaAaCcCcCcCcDdEeEeEeEeEeGgGgGgGgHhIiIiIiIiIJjKkLlLlLlNnNnNnOoOoOoRrRrRrSsSsSsSsTtTtUuUuUuUuUuUuWwYyYZzZzZzOoUuAaIiOoUuUuUuUuUuAaAaGgKkOoOojGgNnAaAaAaEeEeIiIiOoOoRrRrUuUuSsTtHhAaEeOoOoOoOoYy"
        return name.map { c -> accented.indexOf(c).let { if (it < 0) c else unaccented[it] } }
            .joinToString("")
            .uppercase()
            .filter { it in 'A'..'Z' }
    }

    private fun refFoldDexName(name: String): String = buildString(name.length) {
        for (c in name) {
            if (c.isWhitespace()) continue
            if (c.code in 0xAC00..0xD7A3) append(c) else append(stripAccents(c.toString()).uppercase())
        }
    }

    private fun refGameCase(name: String): String = when {
        localText != null -> name
        runningFireRedHack?.ownCase == true || runningEmeraldHack?.ownCase == true -> name
        activeGame == GameKind.FIRERED || activeGame == GameKind.EMERALD -> buildString(name.length) {
            for (c in name) append(if (c == 'é') c else c.uppercaseChar())
        }
        else -> name
    }

    @Test
    fun `moveKey differential check across all 65536 BMP chars and tricky strings`() {
        for (code in 0..0xFFFF) {
            val s = code.toChar().toString()
            assertEquals("moveKey mismatch at U+${code.toString(16)}", refMoveKey(s), moveKey(s))
        }
        val samples = listOf(
            "", "TACKLE", "Tackle", "Freeze-Dry", "Danse Éveil", "Lioflización",
            "DANZA DESP.", "U-turn 123!", "Weißer Wind ß ŉ İ", "ﬃ ligature",
            "たいあたり", "몸통박치기", "Poké-Ball! #1", "Mr. Mime's Psychic",
        )
        for (s in samples) {
            assertEquals("moveKey mismatch on '$s'", refMoveKey(s), moveKey(s))
        }
    }

    @Test
    fun `foldDexName differential check across all 65536 BMP chars and tricky strings`() {
        for (code in 0..0xFFFF) {
            val s = code.toChar().toString()
            assertEquals("foldDexName mismatch at U+${code.toString(16)}", refFoldDexName(s), foldDexName(s))
        }
        val samples = listOf(
            "", "BULBASAUR", "Poké Ball", "Nidoran♀", "Nidoran♂", "Mr. Mime",
            "Flabébé", "Type: Null", "Farfetch’d", "  Pikachu\t\n\u3000",
            "フシギダネ", "이상해씨", "가나다 라마바", "ÄöÜñçß İ ŉ",
        )
        for (s in samples) {
            assertEquals("foldDexName mismatch on '$s'", refFoldDexName(s), foldDexName(s))
        }
    }

    @Test
    fun `gameCase differential check across modes and tricky strings`() {
        val samples = listOf("", "CHARMANDER", "Poké Ball", "POKé BALL", "Flabébé", "Nidoran♀", "äöüß", "Éé")
        for (game in listOf(GameKind.FIRERED, GameKind.EMERALD, GameKind.UNBOUND, GameKind.PURE_RED)) {
            activeGame = game
            for (s in samples) {
                assertEquals("gameCase($game, '$s')", refGameCase(s), gameCase(s))
            }
        }
        activeGame = GameKind.FIRERED
        // With ownCase hack active (if available) or localText reset
        assertEquals("POKé BALL", gameCase("Poké Ball"))
    }

    // -------------------------------------------------------------------------
    // 2. Differential: Gen3Mon decryptGen3Substructs across random PIDs & edge cases
    // -------------------------------------------------------------------------

    private fun putU16(dst: ByteArray, off: Int, v: Int) {
        dst[off] = (v and 0xFF).toByte()
        dst[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun putU32(dst: ByteArray, off: Int, v: Long) {
        dst[off] = (v and 0xFF).toByte()
        dst[off + 1] = ((v ushr 8) and 0xFF).toByte()
        dst[off + 2] = ((v ushr 16) and 0xFF).toByte()
        dst[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun refDecryptGen3(raw: ByteArray, off: Int, monomyth: Boolean = false): DecodedRef? {
        val storedChecksum = (raw[off + 28].toInt() and 0xFF) or ((raw[off + 29].toInt() and 0xFF) shl 8)
        if (storedChecksum == 0) return null
        val personality = s32le(raw, off).toLong() and 0xFFFFFFFFL
        val otId = s32le(raw, off + 4).toLong() and 0xFFFFFFFFL
        val key = (if (monomyth) monomythKey(personality, otId) else personality xor otId).toInt()
        val plain = ByteArray(48)
        for (i in 0 until 12) {
            val w = s32le(raw, off + 0x20 + i * 4) xor key
            plain[i * 4] = w.toByte()
            plain[i * 4 + 1] = (w ushr 8).toByte()
            plain[i * 4 + 2] = (w ushr 16).toByte()
            plain[i * 4 + 3] = (w ushr 24).toByte()
        }
        var sum = 0
        for (i in 0 until 24) {
            sum = (sum + ((plain[i * 2].toInt() and 0xFF) or ((plain[i * 2 + 1].toInt() and 0xFF) shl 8))) and 0xFFFF
        }
        if (sum != storedChecksum) return null
        val order = gen3SubstructOrder[(personality % 24).toInt()]
        val logical = Array(4) { ByteArray(12) }
        for (slot in 0 until 4) {
            plain.copyInto(logical[order[slot]], 0, slot * 12, slot * 12 + 12)
        }
        fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        fun u32(b: ByteArray, o: Int) = s32le(b, o).toLong() and 0xFFFFFFFFL
        val g = logical[0]; val a = logical[1]; val e = logical[2]; val m = logical[3]
        return DecodedRef(
            species = u16(g, 0),
            heldItem = u16(g, 2),
            exp = u32(g, 4),
            moves = intArrayOf(u16(a, 0), u16(a, 2), u16(a, 4), u16(a, 6)),
            pp = intArrayOf(a[8].toInt() and 0xFF, a[9].toInt() and 0xFF, a[10].toInt() and 0xFF, a[11].toInt() and 0xFF),
            evs = List(6) { e[it].toInt() and 0xFF },
            ivWord = u32(m, 4),
            pokerus = m[0].toInt() and 0xFF,
        )
    }

    private class DecodedRef(
        val species: Int,
        val heldItem: Int,
        val exp: Long,
        val moves: IntArray,
        val pp: IntArray,
        val evs: List<Int>,
        val ivWord: Long,
        val pokerus: Int,
    )

    @Test
    fun `decryptGen3Substructs differential against byte-array reference across all 24 orders and edge values`() {
        val rng = Random(20261208)
        for (orderIdx in 0 until 24) {
            repeat(10) { iter ->
                // Pick high-bit PIDs too (unsigned 32-bit!)
                val hi = rng.nextLong(0L, 0x10000000L)
                val pid = ((hi - (hi % 24)) + orderIdx) and 0xFFFFFFFFL
                val otId = rng.nextLong(0L, 0x100000000L)
                val monomyth = (iter % 2 == 1)

                val raw = ByteArray(MON_STRUCT_SIZE + 8)
                val off = 4 // non-zero offset to catch any hardcoded 0 offset bugs
                putU32(raw, off + 0x00, pid)
                putU32(raw, off + 0x04, otId)
                Gen3Text.encode("TEST")!!.copyInto(raw, off + 0x08)
                raw[off + 0x12] = 0x02
                raw[off + 0x13] = 0x02

                val plain = ByteArray(48)
                rng.nextBytes(plain)
                // Edge cases on first 2 iterations per order
                if (iter == 0) {
                    // Max exp & max IVs (all 31, egg=1, ability=1)
                    val order = gen3SubstructOrder[(pid % 24).toInt()]
                    val gSlot = order.indexOf(0) * 12
                    val mSlot = order.indexOf(3) * 12
                    putU16(plain, gSlot, 250)
                    putU32(plain, gSlot + 4, 0xFFFFFFFFL)
                    putU32(plain, mSlot + 4, 0xFFFFFFFFL)
                } else if (iter == 1) {
                    val order = gen3SubstructOrder[(pid % 24).toInt()]
                    val gSlot = order.indexOf(0) * 12
                    val mSlot = order.indexOf(3) * 12
                    putU16(plain, gSlot, 1)
                    putU32(plain, gSlot + 4, 0L)
                    putU32(plain, mSlot + 4, 0L)
                } else {
                    val order = gen3SubstructOrder[(pid % 24).toInt()]
                    val gSlot = order.indexOf(0) * 12
                    putU16(plain, gSlot, rng.nextInt(1, 387))
                }

                var sum = 0
                for (i in 0 until 24) {
                    sum = (sum + ((plain[i * 2].toInt() and 0xFF) or ((plain[i * 2 + 1].toInt() and 0xFF) shl 8))) and 0xFFFF
                }
                if (sum == 0) continue
                putU16(raw, off + 28, sum)
                val key = if (monomyth) monomythKey(pid, otId) else (pid xor otId)
                for (i in 0 until 12) {
                    val w = (s32le(plain, i * 4).toLong() and 0xFFFFFFFFL) xor key
                    putU32(raw, off + 0x20 + i * 4, w)
                }
                raw[off + 0x54] = 50
                putU16(raw, off + 0x56, 120)
                putU16(raw, off + 0x58, 120)

                val ref = refDecryptGen3(raw, off, monomyth)!!
                val layout = if (monomyth) MONOMYTH_PARTY_MON else VANILLA_PARTY_MON
                val mon = decodePartyMon(raw, off, layout)
                assertNotNull("order=$orderIdx iter=$iter", mon)
                mon!!
                assertEquals(ref.species, mon.species)
                assertEquals(ref.heldItem, mon.heldItem)
                assertEquals(ref.exp, mon.exp)
                assertArrayEquals(ref.moves, mon.moves)
                assertArrayEquals(ref.pp, mon.pp)
                val stats = mon.stats!!
                assertEquals(ref.evs, stats.evs)
                val expectedIvs = List(6) { ((ref.ivWord ushr (5 * it)) and 0x1FL).toInt() }
                assertEquals(expectedIvs, stats.ivs)
                assertEquals(((ref.ivWord ushr 31) and 1L).toInt(), stats.abilityNum)
                assertEquals(ref.pokerus, mon.pokerus)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. MemoryReader.readInto & RamSnapshot bounds
    // -------------------------------------------------------------------------

    @Test
    fun `MemoryReader readInto handles boundary offsets, zero len, OOB, and exceptions`() {
        val ram = TestRamReader()
        for (i in 0 until 64) ram.ewram[i] = (i + 1).toByte()

        val dst = ByteArray(16) { -1 }
        assertFalse(ram.readInto(0x02000000L, dst, -1, 4))
        assertFalse(ram.readInto(0x02000000L, dst, 0, -1))
        assertFalse(ram.readInto(0x02000000L, dst, 12, 5))
        // Overflow check: dstOff + len wraps negative if not guarded
        assertFalse(ram.readInto(0x02000000L, dst, Int.MAX_VALUE, 1))
        assertFalse(InProcessReader.readInto(0x02000000L, dst, Int.MAX_VALUE, 1))

        // len == 0 returns true even at unmapped addr without mutating dst
        assertTrue(ram.readInto(0xDEADBEEFL, dst, 4, 0))
        assertTrue(dst.all { it == (-1).toByte() })

        // Slice read into dst[4 until 10]
        assertTrue(ram.readInto(0x02000010L, dst, 4, 6))
        for (i in 0 until 4) assertEquals((-1).toByte(), dst[i])
        for (i in 0 until 6) assertEquals((0x10 + i + 1).toByte(), dst[4 + i])
        for (i in 10 until 16) assertEquals((-1).toByte(), dst[i])

        // OOB read returns false (does not throw)
        assertFalse(ram.readInto(0x0203FFF0L, dst, 0, 32))
        assertFalse(ram.readInto(0x12345678L, dst, 0, 4))
    }

    @Test
    fun `RamSnapshot readInto handles EWRAM and IWRAM edges and ROM fallback safely`() {
        val fakeCore = object : EmulatorCore {
            override fun readBytes(addr: Long, len: Int): ByteArray? = when (addr) {
                in 0x02000000L until 0x02040000L -> {
                    val off = (addr - 0x02000000L).toInt()
                    if (off + len > 0x40000) null else ByteArray(len) { ((off + it) and 0xFF).toByte() }
                }
                in 0x03000000L until 0x03008000L -> {
                    val off = (addr - 0x03000000L).toInt()
                    if (off + len > 0x8000) null else ByteArray(len) { (((off + it) xor 0x5A) and 0xFF).toByte() }
                }
                else -> null
            }

            override fun readInto(addr: Long, dst: ByteArray): Boolean {
                val b = readBytes(addr, dst.size) ?: return false
                b.copyInto(dst)
                return true
            }
            override fun romCode(): String? = "BPRE"
            override fun romSize(): Long = 0L
            override fun platform(): Int = EmulatorCore.PLATFORM_GBA
            override fun romRead(off: Long, len: Int): ByteArray? = null
        }
        val prevCore = EmulatorCore.current
        EmulatorCore.current = fakeCore
        try {
            val snap = RamSnapshot.capture(RamSnapshot.Buffers(nds = false))!!
            val dst = ByteArray(16)
            assertFalse(snap.readInto(0x02000000L, dst, -1, 4))
            assertFalse(snap.readInto(0x02000000L, dst, 0, -1))
            assertFalse(snap.readInto(0x02000000L, dst, 10, 7))
            assertFalse(snap.readInto(0x02000000L, dst, Int.MAX_VALUE, 1))
            assertTrue(snap.readInto(0x02000000L, dst, 0, 0))

            // Exact end of EWRAM
            assertTrue(snap.readInto(0x0203FFF0L, dst, 0, 16))
            assertEquals(0xF0.toByte(), dst[0])
            assertEquals(0xFF.toByte(), dst[15])

            // Spanning past end of EWRAM -> falls back to fakeCore which returns null -> false
            assertFalse(snap.readInto(0x0203FFF8L, dst, 0, 16))

            // Exact end of IWRAM
            assertTrue(snap.readInto(0x03007FF8L, dst, 2, 8))
            assertEquals((0xF8 xor 0x5A).toByte(), dst[2])
        } finally {
            EmulatorCore.current = prevCore
        }
    }

    // -------------------------------------------------------------------------
    // 4. Concurrency stress on readPcBoxes, readPokedexState, TypeChartUtil, DexQuery
    // -------------------------------------------------------------------------

    @Test
    fun `concurrent readPcBoxes and readPokedexState stress without torn reads or stale cache`() {
        val cfg = NATIVE_FIRERED_REV1.copy(pokemonStoragePtr = NATIVE_FIRERED_REV1.saveBlock2Ptr + 4)
        val t = cfg.pokedex!!
        val storageAddr = 0x02029314L
        val sb1 = 0x02025000L
        val sb2 = 0x02020000L

        val ram1 = TestRamReader()
        ram1.writeU32(cfg.pokemonStoragePtr, storageAddr)
        ram1.writeU32(storageAddr, 1L)
        ram1.writeU32(cfg.saveBlock1Ptr, sb1)
        ram1.writeU32(cfg.saveBlock2Ptr, sb2)
        // Seen/caught Bulbasaur (1)
        ram1.ewram[(sb2 + t.flags.seen - 0x02000000L).toInt()] = 1
        ram1.ewram[(sb2 + t.flags.caught - 0x02000000L).toInt()] = 1
        t.flags.seenCopies.forEach { ram1.ewram[(sb1 + it - 0x02000000L).toInt()] = 1 }

        val threads = 6
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)

        val tasks = (0 until threads).map { tid ->
            pool.submit {
                try {
                    start.await()
                    repeat(150) { i ->
                        val boxes = readPcBoxes(ram1, cfg)
                        assertNotNull(boxes)
                        assertEquals(PC_BOXES, boxes!!.boxes.size)
                        val dex = readPokedexState(ram1, cfg, t)
                        assertNotNull(dex)
                        assertTrue(1 in dex!!.seen)
                        assertTrue(1 in dex.caught)
                        if (tid == 0 && i % 25 == 0) resetNativeBagCache()
                        if (tid == 1 && i % 30 == 0) PokedexSource.romChanged()
                    }
                } catch (e: Throwable) {
                    failure.compareAndSet(null, e)
                }
            }
        }
        start.countDown()
        tasks.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
        failure.get()?.let { throw AssertionError("Concurrency failure", it) }
    }

    @Test
    fun `readPcBoxes scratch buffer handles shrinking from CFRU 25 boxes to Vanilla 14 boxes`() {
        activeGame = GameKind.UNBOUND
        val cfruCfg = NATIVE_UNBOUND_WITH_DEX
        val cfru = cfruCfg.pcStorage.cfru!!
        val ram = TestRamReader()
        ram.writeU32(cfruCfg.pokemonStoragePtr, cfru.storage)
        ram.writeU32(cfru.storage, 0L)
        for (r in 0 until 6) {
            for (lvl in 0..100) ram.writeU32(cfru.expTables + r * 256L * 4 + lvl * 4L, (lvl * lvl * lvl).toLong())
        }
        val cfruBoxes = readPcBoxes(ram, cfruCfg)!!
        assertEquals(CFRU_PC_BOXES, cfruBoxes.boxes.size)

        // Now switch to smaller Vanilla storage without resetting scratch first
        activeGame = GameKind.FIRERED
        val vanCfg = NATIVE_FIRERED_REV1.copy(pokemonStoragePtr = NATIVE_FIRERED_REV1.saveBlock2Ptr + 4)
        val vanAddr = 0x02029314L
        ram.writeU32(vanCfg.pokemonStoragePtr, vanAddr)
        ram.writeU32(vanAddr, 3L)
        val vanBoxes = readPcBoxes(ram, vanCfg)!!
        assertEquals(PC_BOXES, vanBoxes.boxes.size)
        assertEquals(3, vanBoxes.currentBox)
    }

    @Test
    fun `concurrent TypeChartUtil and DexQuery stress during table swaps`() {
        val threads = 6
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        val names = listOf("Bulbasaur", "Poké Ball", "Flabébé", "Nidoran♀", "이상해씨", "フシギダネ", "Mr. Mime")

        val tasks = (0 until threads).map { tid ->
            pool.submit {
                try {
                    start.await()
                    repeat(300) { i ->
                        when (tid % 3) {
                            0 -> {
                                activeGame = if (i % 2 == 0) GameKind.FIRERED else GameKind.ESSENTIALS
                                PcGameTypes.names = if (i % 2 == 0) {
                                    linkedMapOf(0 to "Normal", 4 to "Ground", 10 to "Ground", 11 to "Fire")
                                } else {
                                    linkedMapOf(0 to "Normal", 7 to "Ground", 11 to "Fire")
                                }
                                PcGameTypes.chart = mapOf(11 * 100 + 4 to 200, 11 * 100 + 7 to 50)
                            }
                            1 -> {
                                val m = typeMatchups(10, 2)
                                assertNotNull(m.weaknesses)
                                val byName = activeTypeIdByName()
                                assertNotNull(byName)
                                assertEquals("FREEZEDRY", moveKey("Freeze-Dry"))
                                assertEquals("DANSEEVEIL", moveKey("Danse Éveil"))
                                gameCase("Poké Ball")
                            }
                            else -> {
                                assertEquals("FLABEBE", foldDexName("Flabébé"))
                                assertEquals("이상해씨", foldDexName("이상해씨"))
                                val keys = dexNameKeys(names)
                                assertTrue('A' in keys)
                                assertTrue('♀' in keys)
                                val next = dexNameNextKeys(names, "po")
                                assertTrue('K' in next)
                            }
                        }
                    }
                } catch (e: Throwable) {
                    failure.compareAndSet(null, e)
                }
            }
        }
        start.countDown()
        tasks.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
        failure.get()?.let { throw AssertionError("Concurrency failure", it) }
    }
}
