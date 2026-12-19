package com.pokedaisy.app.companion.data

import com.sun.management.ThreadMXBean
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.lang.management.ManagementFactory
import java.util.Locale

/**
 * Deterministic JVM microbenchmarks for Area A (telemetry polling, Gen3/type/move decoding, DexQuery).
 * Measures both wall-clock time (median & mean ms/op) and thread-allocated bytes via [ThreadMXBean],
 * asserting functional correctness on every benchmarked operation. Opt-in: POKEDAISY_BENCH=1 (it only prints numbers).
 */
class TelemetryPerfBenchmarkTest {

    private class RamMemoryReader(
        val ewram: ByteArray = ByteArray(0x40000),
        val iwram: ByteArray = ByteArray(0x8000),
    ) : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = when (addr) {
            in 0x02000000L until 0x02040000L -> {
                val off = (addr - 0x02000000L).toInt()
                if (off + size > ewram.size) throw TelemetryDecodeException("ewram OOB")
                ewram.copyOfRange(off, off + size)
            }
            in 0x03000000L until 0x03008000L -> {
                val off = (addr - 0x03000000L).toInt()
                if (off + size > iwram.size) throw TelemetryDecodeException("iwram OOB")
                iwram.copyOfRange(off, off + size)
            }
            else -> throw TelemetryDecodeException("rom unmapped 0x${addr.toString(16)}")
        }

        override fun readInto(addr: Long, dst: ByteArray): Boolean {
            when (addr) {
                in 0x02000000L until 0x02040000L -> {
                    val off = (addr - 0x02000000L).toInt()
                    if (off + dst.size > ewram.size) return false
                    ewram.copyInto(dst, 0, off, off + dst.size)
                    return true
                }
                in 0x03000000L until 0x03008000L -> {
                    val off = (addr - 0x03000000L).toInt()
                    if (off + dst.size > iwram.size) return false
                    iwram.copyInto(dst, 0, off, off + dst.size)
                    return true
                }
            }
            return false
        }

        fun writeU8(addr: Long, v: Int) = writeBytes(addr, byteArrayOf(v.toByte()))
        fun writeU16(addr: Long, v: Int) = writeBytes(addr, byteArrayOf((v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte()))
        fun writeU32(addr: Long, v: Long) = writeBytes(
            addr,
            byteArrayOf(
                (v and 0xFF).toByte(),
                ((v ushr 8) and 0xFF).toByte(),
                ((v ushr 16) and 0xFF).toByte(),
                ((v ushr 24) and 0xFF).toByte(),
            ),
        )

        fun writeBytes(addr: Long, src: ByteArray) {
            when (addr) {
                in 0x02000000L until 0x02040000L -> src.copyInto(ewram, (addr - 0x02000000L).toInt())
                in 0x03000000L until 0x03008000L -> src.copyInto(iwram, (addr - 0x03000000L).toInt())
                else -> error("unmapped write @ 0x${addr.toString(16)}")
            }
        }
    }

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

    private fun getU32(src: ByteArray, off: Int): Long =
        (src[off].toLong() and 0xFF) or
            ((src[off + 1].toLong() and 0xFF) shl 8) or
            ((src[off + 2].toLong() and 0xFF) shl 16) or
            ((src[off + 3].toLong() and 0xFF) shl 24)

    private fun buildEncryptedGen3Mon(
        personality: Long,
        otId: Long,
        species: Int,
        heldItem: Int = 13,
        exp: Long = 12500L,
        moves: IntArray = intArrayOf(33, 85, 98, 129),
        pp: IntArray = intArrayOf(35, 15, 30, 20),
        level: Int = 25,
    ): ByteArray {
        val raw = ByteArray(MON_STRUCT_SIZE)
        putU32(raw, 0x00, personality)
        putU32(raw, 0x04, otId)
        val nick = Gen3Text.encode("MON")!!
        for (i in 0 until 10) raw[0x08 + i] = if (i < nick.size) nick[i] else 0xFF.toByte()
        raw[0x12] = 0x02
        raw[0x13] = 0x02

        val logical = Array(4) { ByteArray(12) }
        putU16(logical[0], 0, species)
        putU16(logical[0], 2, heldItem)
        putU32(logical[0], 4, exp)
        for (i in 0 until 4) {
            putU16(logical[1], i * 2, moves[i])
            logical[1][8 + i] = pp[i].toByte()
        }
        for (i in 0 until 6) logical[2][i] = (i * 10).toByte()
        val ivWord = (15L) or (16L shl 5) or (17L shl 10) or (18L shl 15) or (19L shl 20) or (20L shl 25)
        putU32(logical[3], 4, ivWord)

        val order = gen3SubstructOrder[(personality % 24).toInt()]
        val plain = ByteArray(48)
        for (slot in 0 until 4) logical[order[slot]].copyInto(plain, slot * 12)
        var sum = 0
        for (i in 0 until 24) {
            sum = (sum + ((plain[i * 2].toInt() and 0xFF) or ((plain[i * 2 + 1].toInt() and 0xFF) shl 8))) and 0xFFFF
        }
        if (sum == 0) sum = 1
        putU16(raw, 28, sum)
        val key = personality xor otId
        for (i in 0 until 12) putU32(raw, 0x20 + i * 4, getU32(plain, i * 4) xor key)

        raw[0x54] = level.toByte()
        putU16(raw, 0x56, 75)
        putU16(raw, 0x58, 75)
        for (i in 0 until 5) putU16(raw, 0x5A + i * 2, 40 + i)
        return raw
    }

    private fun buildSyntheticFireRedRam(cfg: NativeConfig): RamMemoryReader {
        val ram = RamMemoryReader()
        val sb1 = 0x02025000L
        val sb2 = 0x02020000L
        val storageAddr = 0x02029314L
        ram.writeU32(cfg.saveBlock1Ptr, sb1)
        ram.writeU32(cfg.saveBlock2Ptr, sb2)
        ram.writeU32(cfg.pokemonStoragePtr, storageAddr)

        // Encryption key & money
        val encKey = 0x12345678L
        ram.writeU32(sb2 + cfg.encryptionKeyOff, encKey)
        ram.writeU32(sb1 + cfg.moneyOff, 50000L xor encKey)
        ram.writeU8(sb2 + cfg.playerGenderOff, 0)
        // Location & map header
        ram.writeU16(sb1 + cfg.saveBlock1PosOff, 10)
        ram.writeU16(sb1 + cfg.saveBlock1PosOff + 2, 12)
        ram.writeU8(sb1 + cfg.saveBlock1PosOff + 4, 3)
        ram.writeU8(sb1 + cfg.saveBlock1PosOff + 5, 0)
        ram.writeU32(cfg.mapHeader, 0x02036E00L)
        ram.writeU32(0x02036E00L, 24L)
        ram.writeU32(0x02036E04L, 20L)
        ram.writeU8(cfg.mapHeader + 0x14L, 1) // Pallet Town
        ram.writeU8(cfg.mapHeader + 0x17L, 1) // Town

        // Party: 6 mons
        ram.writeU8(cfg.playerPartyCount, 6)
        for (i in 0 until 6) {
            val mon = buildEncryptedGen3Mon(personality = 0x1000L + i, otId = 0xAABBCCDDL, species = 1 + i * 3)
            ram.writeBytes(cfg.playerParty + i * cfg.monStride, mon)
        }

        // Bag pocket 0: 5 items at 0x02039900
        val bagItemsAddr = 0x02039900L
        ram.writeU32(cfg.bagPockets, bagItemsAddr)
        ram.writeU8(cfg.bagPockets + 4, 20)
        for (i in 0 until 5) {
            ram.writeU16(bagItemsAddr + i * 4L, 1 + i)
            ram.writeU16(bagItemsAddr + i * 4L + 2, (5 + i) xor (encKey and 0xFFFF).toInt())
        }

        // Pokedex: 120 seen & 60 caught + National unlocked
        val t = cfg.pokedex!!
        for (dex in 1..120) {
            val idx = dex - 1
            val byteOff = idx / 8
            val mask = 1 shl (idx % 8)
            fun orByte(addr: Long) {
                val cur = ram.readCoreMemory(addr, 1)[0].toInt() and 0xFF
                ram.writeU8(addr, cur or mask)
            }
            orByte(sb2 + t.flags.seen + byteOff)
            t.flags.seenCopies.forEach { orByte(sb1 + it + byteOff) }
            if (dex <= 60) orByte(sb2 + t.flags.caught + byteOff)
        }
        ram.writeU8(sb2 + t.sb2DexOff + t.nationalMagicOff, t.nationalMagic)

        // PC Boxes: 420 slots across 14 boxes
        ram.writeU32(storageAddr, 0L)
        for (b in 0 until PC_BOXES) {
            for (s in 0 until PC_BOX_SLOTS) {
                val species = ((b * PC_BOX_SLOTS + s) % 151) + 1
                val boxMon = buildEncryptedGen3Mon(
                    personality = 0x2000L + b * 30 + s,
                    otId = 0x11223344L,
                    species = species,
                )
                ram.writeBytes(storageAddr + 4 + (b * PC_BOX_SLOTS + s) * BOX_MON_SIZE, boxMon.copyOf(BOX_MON_SIZE))
            }
            val enc = Gen3Text.encode("BOX${b + 1}")!!
            val nameBuf = ByteArray(9) { 0xFF.toByte() }
            enc.copyInto(nameBuf)
            val namesBase = storageAddr + 4 + PC_BOXES * PC_BOX_SLOTS * BOX_MON_SIZE
            ram.writeBytes(namesBase + b * 9L, nameBuf)
            ram.writeU8(namesBase + PC_BOXES * 9L + b, b % 4)
        }
        return ram
    }

    private fun threadMx(): ThreadMXBean {
        val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled = true
        return bean
    }

    private inline fun measureBenchmark(
        name: String,
        warmupRounds: Int,
        measuredRounds: Int,
        opsPerRound: Int,
        block: () -> Long,
    ) {
        val mx = threadMx()
        val tid = Thread.currentThread().id
        var sink = 0L
        repeat(warmupRounds) {
            sink = sink xor block()
        }
        val roundNs = LongArray(measuredRounds)
        val roundAlloc = LongArray(measuredRounds)
        for (r in 0 until measuredRounds) {
            val a0 = mx.getThreadAllocatedBytes(tid)
            val t0 = System.nanoTime()
            sink = sink xor block()
            val t1 = System.nanoTime()
            val a1 = mx.getThreadAllocatedBytes(tid)
            roundNs[r] = t1 - t0
            roundAlloc[r] = (a1 - a0).coerceAtLeast(0L)
        }
        val sortedNs = roundNs.sorted()
        val sortedAlloc = roundAlloc.sorted()
        val medianMsPerOp = (sortedNs[measuredRounds / 2] / 1e6) / opsPerRound
        val meanMsPerOp = (roundNs.average() / 1e6) / opsPerRound
        val medianTotalMs = sortedNs[measuredRounds / 2] / 1e6
        val medianAllocPerOp = sortedAlloc[measuredRounds / 2].toDouble() / opsPerRound
        val meanAllocPerOp = roundAlloc.average() / opsPerRound
        println(
            String.format(
                Locale.US,
                "BENCHMARK_METRIC: name=%s rounds=%d ops_per_round=%d median_ms_per_op=%.6f mean_ms_per_op=%.6f median_total_ms=%.3f median_alloc_bytes_per_op=%.1f mean_alloc_bytes_per_op=%.1f sink=%d",
                name,
                measuredRounds,
                opsPerRound,
                medianMsPerOp,
                meanMsPerOp,
                medianTotalMs,
                medianAllocPerOp,
                meanAllocPerOp,
                sink,
            ),
        )
    }

    @Before
    fun setUp() {
        assumeTrue(System.getenv("POKEDAISY_BENCH") == "1")
        activeGame = GameKind.FIRERED
        romLanguage = 'E'
        romGameCode = ""
        fireRedHack = null
        emeraldHack = null
        PokedexSource.reader = InProcessReader
        PokedexSource.romChanged()
        resetNativeBagCache()
    }

    @After
    fun tearDown() {
        activeGame = GameKind.FIRERED
        romLanguage = 'E'
        resetNativeBagCache()
        PokedexSource.romChanged()
    }

    @Test
    fun benchmarkUnchangedPcAndPokedexPoll() {
        val cfg = NATIVE_FIRERED_REV1.copy(pokemonStoragePtr = NATIVE_FIRERED_REV1.saveBlock2Ptr + 4)
        val ram = buildSyntheticFireRedRam(cfg)
        val dexTables = cfg.pokedex!!

        // Prime caches with initial read and validate correctness
        val initialBoxes = readPcBoxes(ram, cfg)!!
        val initialDex = readPokedexState(ram, cfg, dexTables)!!
        assertEquals(420, initialBoxes.boxes.sumOf { b -> b.mons.count { it != null } })
        assertEquals(120, initialDex.seen.size)
        assertEquals(60, initialDex.caught.size)
        assertTrue(initialDex.national)

        val opsPerRound = 200
        measureBenchmark(
            name = "unchanged_pc_pokedex_poll",
            warmupRounds = 3,
            measuredRounds = 7,
            opsPerRound = opsPerRound,
        ) {
            var acc = 0L
            for (i in 0 until opsPerRound) {
                val boxes = readPcBoxes(ram, cfg)!!
                val dex = readPokedexState(ram, cfg, dexTables)!!
                assertEquals(14, boxes.boxes.size)
                assertEquals(120, dex.seen.size)
                acc += boxes.currentBox + dex.caught.size
            }
            acc
        }

        // End-to-end readNativeTelemetry + buildSnapshotView on unchanged storage ticks
        var frame = 1L
        val fullOps = 100
        measureBenchmark(
            name = "unchanged_full_telemetry_snapshot",
            warmupRounds = 3,
            measuredRounds = 7,
            opsPerRound = fullOps,
        ) {
            var acc = 0L
            for (i in 0 until fullOps) {
                ram.writeU32(cfg.gMainVblankCtr, frame++)
                val t = readNativeTelemetry(ram, cfg)
                val sv = buildSnapshotView(t)
                assertEquals(6, sv.party.size)
                assertEquals(14, sv.pcBoxes!!.boxes.size)
                assertEquals(120, sv.pokedex!!.seen.size)
                acc += sv.frameCounter + sv.pcBoxes.boxes[0].count
            }
            acc
        }
    }

    @Test
    fun benchmarkGen3DecryptTypeMatchupsAndMoveKeyBatch() {
        val base = { _: Int -> intArrayOf(45, 49, 49, 45, 65, 65) }
        val boxMons = Array(420) { idx ->
            buildEncryptedGen3Mon(
                personality = 24L * 0x1000L + (idx % 24),
                otId = 0x13572468L,
                species = (idx % 151) + 1,
            ).copyOf(BOX_MON_SIZE)
        }
        val moveNames = arrayOf(
            "Tackle", "Freeze-Dry", "Danse Éveil", "Lioflización", "DANZA DESP.",
            "THUNDERBOLT", "Solar Beam", "U-turn", "Flamethrower", "Pokémon Blast!",
        )
        val typePairs = arrayOf(
            10 to 2, 11 to 4, 12 to 3, 13 to 2, 14 to 17, 15 to 16, 0 to 7, 8 to 15, 5 to 6, 1 to 8,
        )

        val batchesPerRound = 5
        measureBenchmark(
            name = "gen3_boxmon_type_move_batch",
            warmupRounds = 3,
            measuredRounds = 7,
            opsPerRound = batchesPerRound,
        ) {
            var acc = 0L
            for (b in 0 until batchesPerRound) {
                for (i in 0 until 420) {
                    val m = decodeBoxMon(boxMons[i], 0, baseStats = base)
                    assertNotNull(m)
                    val (t1, t2) = typePairs[i % typePairs.size]
                    val mu = typeMatchups(t1, t2)
                    val mk = moveKey(moveNames[i % moveNames.size])
                    assertTrue(mk.isNotEmpty())
                    acc += m!!.species + mu.weaknesses.size + mk.length
                }
            }
            acc
        }
    }

    @Test
    fun benchmarkDexQuery1000Names() {
        val prefixes = listOf(
            "Bulba", "Ivys", "Venu", "Char", "Squir", "Pika", "Flabé", "Poké", "Nidoran♀", "Nidoran♂",
            "Farfetch'd", "Mr. Mime", "Type: Null", "Jangmo-o", "Porygon", "Gardevoir", "Tyranitar", "Rayquaza", "Garchomp", "Lucario",
        )
        val names = List(1000) { idx ->
            val p = prefixes[idx % prefixes.size]
            if (idx % 5 == 0) "$p ${idx / 5} Élite" else "$p-$idx"
        }
        val ids = (0 until 1000).toList()
        val nameOf: (Int) -> String? = { ids -> names[ids] }
        val queries = listOf("PIKA", "FLABE", "NIDORAN", "POKE", "E", "")

        val batchesPerRound = 10
        measureBenchmark(
            name = "dex_query_1000",
            warmupRounds = 3,
            measuredRounds = 7,
            opsPerRound = batchesPerRound,
        ) {
            var acc = 0L
            for (b in 0 until batchesPerRound) {
                for (q in queries) {
                    val filtered = filterDexByName(ids, q, nameOf)
                    val nextKeys = dexNameNextKeys(names, q)
                    assertTrue(filtered.isNotEmpty())
                    if (q.isEmpty()) assertEquals(1000, filtered.size)
                    acc += filtered.size + nextKeys.size
                }
            }
            acc
        }
    }
}
