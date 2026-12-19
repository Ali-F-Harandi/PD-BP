package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Non-skipping deterministic synthetic-RAM unit tests (independent of test-fixtures/resources)
 * covering PC box caching/decoding, Pokedex flag state/caching, Gen 3 substruct decryption across
 * all 24 PID % 24 orders, type chart lookups/first-wins parity, moveKey normalization, and dexHoldings.
 */
class SyntheticTelemetryCorrectnessTest {

    /** In-memory GBA EWRAM + IWRAM + optional ROM regions implementing [MemoryReader]. */
    private class SyntheticMemoryReader(
        val ewram: ByteArray = ByteArray(0x40000),
        val iwram: ByteArray = ByteArray(0x8000),
        val rom: ByteArray = ByteArray(0x2000000),
        var failStorageReads: Boolean = false,
        var failRangeStart: Long = 0L,
        var failRangeEnd: Long = 0L,
    ) : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            if (failStorageReads && addr in failRangeStart until failRangeEnd) {
                throw TelemetryDecodeException("simulated readCoreMemory failure @ 0x${addr.toString(16)}")
            }
            return when (addr) {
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
                in 0x08000000L until 0x0A000000L -> {
                    val off = (addr - 0x08000000L).toInt()
                    if (off + size > rom.size) throw TelemetryDecodeException("rom OOB")
                    rom.copyOfRange(off, off + size)
                }
                else -> throw TelemetryDecodeException("unmapped 0x${addr.toString(16)}")
            }
        }

        override fun readInto(addr: Long, dst: ByteArray): Boolean {
            if (failStorageReads && addr in failRangeStart until failRangeEnd) return false
            return super.readInto(addr, dst)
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
                in 0x08000000L until 0x0A000000L -> src.copyInto(rom, (addr - 0x08000000L).toInt())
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

    /** Builds a 100-byte encrypted Gen 3 party/box struct using the exact GAEM order and checksum. */
    private fun buildEncryptedGen3Mon(
        personality: Long,
        otId: Long,
        species: Int,
        heldItem: Int = 0,
        exp: Long = 1000L,
        moves: IntArray = intArrayOf(33, 45, 0, 0),
        pp: IntArray = intArrayOf(35, 40, 0, 0),
        evs: IntArray = intArrayOf(1, 2, 3, 4, 5, 6),
        ivs: IntArray = intArrayOf(10, 11, 12, 13, 14, 15),
        isEgg: Boolean = false,
        abilityNum: Int = 0,
        pokerus: Int = 0,
        nicknameBytes: ByteArray = Gen3Text.encode("PIKA")!!,
        level: Int = 10,
        hp: Int = 30,
        maxHp: Int = 30,
        stats: IntArray = intArrayOf(30, 20, 15, 25, 18, 16),
    ): ByteArray {
        val raw = ByteArray(MON_STRUCT_SIZE)
        putU32(raw, 0x00, personality)
        putU32(raw, 0x04, otId)
        for (i in 0 until 10) {
            raw[0x08 + i] = if (i < nicknameBytes.size) nicknameBytes[i] else 0xFF.toByte()
        }
        raw[0x12] = 0x02 // English
        raw[0x13] = (0x02 or (if (isEgg) 0x04 else 0)).toByte()

        val logical = Array(4) { ByteArray(12) }
        // 0 = Growth
        putU16(logical[0], 0, species)
        putU16(logical[0], 2, heldItem)
        putU32(logical[0], 4, exp)
        // 1 = Attacks
        for (i in 0 until 4) {
            putU16(logical[1], i * 2, moves[i])
            logical[1][8 + i] = pp[i].toByte()
        }
        // 2 = EVs
        for (i in 0 until 6) logical[2][i] = evs[i].toByte()
        // 3 = Misc
        logical[3][0] = pokerus.toByte()
        var ivWord = 0L
        for (i in 0 until 6) ivWord = ivWord or ((ivs[i].toLong() and 0x1F) shl (5 * i))
        if (isEgg) ivWord = ivWord or (1L shl 30)
        if (abilityNum != 0) ivWord = ivWord or (1L shl 31)
        putU32(logical[3], 4, ivWord)

        val order = gen3SubstructOrder[(personality % 24).toInt()]
        val plain = ByteArray(48)
        for (slot in 0 until 4) {
            logical[order[slot]].copyInto(plain, slot * 12)
        }
        var sum = 0
        for (i in 0 until 24) {
            val w = (plain[i * 2].toInt() and 0xFF) or ((plain[i * 2 + 1].toInt() and 0xFF) shl 8)
            sum = (sum + w) and 0xFFFF
        }
        if (sum == 0) sum = 1 // avoid 0 checksum rejection if all zero
        putU16(raw, 28, sum)

        val key = personality xor otId
        for (i in 0 until 12) {
            val w = getU32(plain, i * 4) xor key
            putU32(raw, 0x20 + i * 4, w)
        }

        // Party tail
        raw[0x54] = level.toByte()
        putU16(raw, 0x56, hp)
        putU16(raw, 0x58, maxHp)
        for (i in 0 until 5) putU16(raw, 0x5A + i * 2, stats[i + 1])
        return raw
    }

    /** Builds a 58-byte CFRU CompressedPokemon box record. */
    private fun buildCfruBoxMon(
        personality: Long,
        otId: Long,
        species: Int,
        heldItem: Int = 0,
        exp: Long = 1000L,
        moves: IntArray = intArrayOf(33, 28, 0, 0),
        bonuses: Int = 0,
        evs: IntArray = intArrayOf(0, 0, 0, 0, 0, 0),
        ivWord: Long = 0L,
    ): ByteArray {
        val raw = ByteArray(58)
        putU32(raw, 0x00, personality)
        putU32(raw, 0x04, otId)
        val nick = Gen3Text.encode("GIBLE")!!
        for (i in 0 until 10) raw[0x08 + i] = if (i < nick.size) nick[i] else 0xFF.toByte()
        raw[0x12] = 0x02
        raw[0x13] = 0x02
        putU16(raw, 0x1C, species)
        putU16(raw, 0x1E, heldItem)
        putU32(raw, 0x20, exp)
        raw[0x24] = bonuses.toByte()
        var packedMoves = 0L
        for (i in 0 until 4) packedMoves = packedMoves or ((moves[i].toLong() and 0x3FF) shl (10 * i))
        for (i in 0 until 5) raw[0x27 + i] = ((packedMoves ushr (8 * i)) and 0xFF).toByte()
        for (i in 0 until 6) raw[0x2C + i] = evs[i].toByte()
        putU32(raw, 0x36, ivWord)
        return raw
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

    @Test
    fun `readPcBoxes vanilla hit, repeat cache hit, modified miss, and failed readInto returns null`() {
        val cfg = NATIVE_FIRERED_REV1.copy(pokemonStoragePtr = NATIVE_FIRERED_REV1.saveBlock2Ptr + 4)
        val storageAddr = 0x02029314L
        val ram = SyntheticMemoryReader(
            failRangeStart = storageAddr,
            failRangeEnd = storageAddr + VANILLA_PC_STORAGE.size,
        )
        ram.writeU32(cfg.pokemonStoragePtr, storageAddr)
        ram.writeU32(storageAddr, 2L) // currentBox = 2

        val box1Mon = buildEncryptedGen3Mon(
            personality = 0x12345678L,
            otId = 0xAABBCCDDL,
            species = 25,
            heldItem = 13,
            exp = 1000L,
            moves = intArrayOf(84, 98, 0, 0),
            pp = intArrayOf(30, 30, 0, 0),
        )
        // Put Pikachu at Box 1 slot 0, and Bulbasaur at Box 14 slot 29
        ram.writeBytes(storageAddr + 4, box1Mon.copyOf(BOX_MON_SIZE))
        val box14Mon = buildEncryptedGen3Mon(
            personality = 0x00000011L,
            otId = 0x00001234L,
            species = 1,
            exp = 500L,
            moves = intArrayOf(33, 45, 0, 0),
        )
        val lastSlotOff = 4 + (13 * PC_BOX_SLOTS + 29) * BOX_MON_SIZE
        ram.writeBytes(storageAddr + lastSlotOff, box14Mon.copyOf(BOX_MON_SIZE))

        val namesBase = storageAddr + 4 + PC_BOXES * PC_BOX_SLOTS * BOX_MON_SIZE
        for (b in 0 until PC_BOXES) {
            val enc = Gen3Text.encode("BOX${b + 1}")!!
            val nameBuf = ByteArray(9) { 0xFF.toByte() }
            enc.copyInto(nameBuf)
            ram.writeBytes(namesBase + b * 9L, nameBuf)
            ram.writeU8(namesBase + PC_BOXES * 9L + b, b % 4)
        }

        // 1. Initial read (cache miss -> decodes)
        val first = readPcBoxes(ram, cfg)
        assertNotNull(first)
        first!!
        assertEquals(2, first.currentBox)
        assertEquals(PC_BOXES, first.boxes.size)
        assertEquals("BOX1", first.boxes[0].name)
        assertEquals("BOX14", first.boxes[13].name)
        assertEquals(25, first.boxes[0].mons[0]?.species)
        assertEquals(13, first.boxes[0].mons[0]?.heldItem)
        assertEquals(1, first.boxes[13].mons[29]?.species)
        assertNull(first.boxes[0].mons[1])

        // 2. Unchanged repeat (cache hit -> exact same object identity)
        val repeat = readPcBoxes(ram, cfg)
        assertSame("unchanged storage must return cached PcBoxes instance", first, repeat)

        // 3. Modified box miss -> new PcBoxes instance reflecting the edit
        val box2Mon = buildEncryptedGen3Mon(
            personality = 0x0F0F0F05L,
            otId = 0x11223344L,
            species = 6,
            exp = 125000L,
            moves = intArrayOf(53, 19, 0, 0),
        )
        ram.writeBytes(storageAddr + 4 + PC_BOX_SLOTS * BOX_MON_SIZE, box2Mon.copyOf(BOX_MON_SIZE))
        val modified = readPcBoxes(ram, cfg)
        assertNotNull(modified)
        assertTrue("modified storage must produce new PcBoxes instance", first !== modified)
        assertEquals(6, modified!!.boxes[1].mons[0]?.species)

        // 4. Failed readInto returns null (must not return stale cached PcBoxes)
        ram.failStorageReads = true
        assertNull("failed readInto must return null", readPcBoxes(ram, cfg))

        // 5. Recovery after transient failure
        ram.failStorageReads = false
        val recovered = readPcBoxes(ram, cfg)
        assertNotNull(recovered)
        assertEquals(6, recovered!!.boxes[1].mons[0]?.species)
    }

    @Test
    fun `readPcBoxes CFRU extra boxes hit, unchanged repeat, extra box miss, and failed extra read`() {
        activeGame = GameKind.UNBOUND
        val cfg = NATIVE_UNBOUND_WITH_DEX
        val cfru = cfg.pcStorage.cfru!!
        val ram = SyntheticMemoryReader()
        ram.writeU32(cfg.pokemonStoragePtr, cfru.storage)
        ram.writeU32(cfru.storage, 0L)

        // Populate ROM expTables & gBattleMoves so CFRU reads cleanly without missing-ROM noise
        for (r in 0 until 6) {
            for (lvl in 0..100) {
                ram.writeU32(cfru.expTables + r * 256L * 4 + lvl * 4L, (lvl * lvl * lvl).toLong())
            }
        }
        ram.writeU8(cfru.movesTable + 12L * 33 + 4, 35) // Tackle PP
        ram.writeU8(cfru.movesTable + 12L * 28 + 4, 15) // Sand Attack PP

        val mon1 = buildCfruBoxMon(personality = 0x42EA0623L, otId = 0x11112222L, species = 496, moves = intArrayOf(33, 28, 0, 0))
        val mon25 = buildCfruBoxMon(personality = 0x11223344L, otId = 0x55667788L, species = 445, moves = intArrayOf(33, 0, 0, 0))
        // Box 1 slot 0 (in-place) and Box 25 slot 0 (extraBoxes[5])
        ram.writeBytes(cfru.storage + 4, mon1)
        ram.writeBytes(cfru.extraBoxes[5], mon25)

        val namesBase = cfru.storage + 0x8344L
        for (b in 0 until CFRU_PC_BOXES) {
            val label = if (b == 24) "Preset" else "Box${b + 1}"
            val enc = Gen3Text.encode(label)!!
            val buf = ByteArray(9) { 0xFF.toByte() }
            enc.copyInto(buf)
            val addr = if (b < 14) namesBase + b * 9L else namesBase - (b - 14 + 1) * 9L
            ram.writeBytes(addr, buf)
        }

        val first = readPcBoxes(ram, cfg)
        assertNotNull(first)
        first!!
        assertEquals(CFRU_PC_BOXES, first.boxes.size)
        assertEquals("Preset", first.boxes[24].name)
        assertEquals(496, first.boxes[0].mons[0]?.species)
        assertEquals(445, first.boxes[24].mons[0]?.species)
        assertEquals(listOf(35, 15, 0, 0), first.boxes[0].mons[0]?.pp?.toList())

        val repeat = readPcBoxes(ram, cfg)
        assertSame("unchanged CFRU storage must return cached PcBoxes", first, repeat)

        // Modify an extra box (box 25 = extraBoxes[5])
        val mon25Updated = buildCfruBoxMon(personality = 0x99887766L, otId = 0x55667788L, species = 444, moves = intArrayOf(33, 0, 0, 0))
        ram.writeBytes(cfru.extraBoxes[5], mon25Updated)
        val updated = readPcBoxes(ram, cfg)
        assertNotNull(updated)
        assertTrue("modified extra box must invalidate cache", first !== updated)
        assertEquals(444, updated!!.boxes[24].mons[0]?.species)

        // Failing read on extraBox[5] returns null
        ram.failRangeStart = cfru.extraBoxes[5]
        ram.failRangeEnd = cfru.extraBoxes[5] + 30 * 58
        ram.failStorageReads = true
        assertNull("failed extra box readInto must return null", readPcBoxes(ram, cfg))
    }

    @Test
    fun `readPokedexState seen, caught, anti-cheat copies, national flag, edits, and cache reset`() {
        val cfg = NATIVE_FIRERED_REV1
        val t = cfg.pokedex!!
        val sb1 = 0x02025000L
        val sb2 = 0x02020000L
        val ram = SyntheticMemoryReader()
        ram.writeU32(cfg.saveBlock1Ptr, sb1)
        ram.writeU32(cfg.saveBlock2Ptr, sb2)

        fun setBit(base: Long, dexNum: Int) {
            val i = dexNum - 1
            val addr = base + (i / 8)
            val prev = ram.readCoreMemory(addr, 1)[0].toInt() and 0xFF
            ram.writeU8(addr, prev or (1 shl (i % 8)))
        }

        // Species 1 (Bulbasaur): seen in sb2 + both copies, caught in sb2
        setBit(sb2 + t.flags.seen, 1)
        setBit(sb2 + t.flags.caught, 1)
        t.flags.seenCopies.forEach { setBit(sb1 + it, 1) }

        // Species 4 (Charmander): seen in sb2 + both copies, NOT caught
        setBit(sb2 + t.flags.seen, 4)
        t.flags.seenCopies.forEach { setBit(sb1 + it, 4) }

        // Species 7 (Squirtle): set in sb2 seen/caught, but missing from 2nd anti-cheat copy -> must NOT count
        setBit(sb2 + t.flags.seen, 7)
        setBit(sb2 + t.flags.caught, 7)
        setBit(sb1 + t.flags.seenCopies[0], 7)

        // National dex locked initially
        ram.writeU8(sb2 + t.sb2DexOff + t.nationalMagicOff, 0x00)

        val state1 = readPokedexState(ram, cfg, t)
        assertNotNull(state1)
        state1!!
        assertEquals(setOf(1, 4), state1.seen)
        assertEquals(setOf(1), state1.caught)
        assertFalse(state1.national)

        // Unchanged repeat
        val stateRepeat = readPokedexState(ram, cfg, t)
        assertEquals(state1, stateRepeat)

        // Modify seen copy #2 for Squirtle + unlock National Dex
        setBit(sb1 + t.flags.seenCopies[1], 7)
        ram.writeU8(sb2 + t.sb2DexOff + t.nationalMagicOff, t.nationalMagic)
        val state2 = readPokedexState(ram, cfg, t)!!
        assertNotEquals(state1, state2)
        assertEquals(setOf(1, 4, 7), state2.seen)
        assertEquals(setOf(1, 7), state2.caught)
        assertTrue(state2.national)

        // Invalidation via PokedexSource.romChanged() and resetNativeBagCache()
        PokedexSource.romChanged()
        val afterRomChanged = readPokedexState(ram, cfg, t)!!
        assertEquals(state2, afterRomChanged)

        resetNativeBagCache()
        val afterReset = readPokedexState(ram, cfg, t)!!
        assertEquals(state2, afterReset)

        // Switching tables (e.g. Emerald's POKEDEX_EMERALD with different nationalMagic) updates output
        val emCfg = NATIVE_EMERALD_RETAIL
        val emT = emCfg.pokedex!!
        ram.writeU32(emCfg.saveBlock1Ptr, sb1)
        ram.writeU32(emCfg.saveBlock2Ptr, sb2)
        ram.writeU8(sb2 + emT.sb2DexOff + emT.nationalMagicOff, emT.nationalMagic)
        emT.flags.seenCopies.forEach { setBit(sb1 + it, 1) }
        val emState = readPokedexState(ram, emCfg, emT)!!
        assertTrue(emState.national)
        assertTrue(1 in emState.seen)
    }

    @Test
    fun `decryptGen3Substructs handles all 24 PID mod 24 substruct permutations and rejects bad checksum`() {
        val otId = 0xCAFEBABEL
        val moves = intArrayOf(33, 85, 98, 129)
        val pp = intArrayOf(35, 15, 30, 20)
        val evs = intArrayOf(12, 24, 36, 48, 60, 72)
        val ivs = intArrayOf(31, 30, 29, 28, 27, 26)
        val base = { _: Int -> intArrayOf(50, 55, 45, 65, 60, 50) }

        for (p in 0 until 24) {
            val pid = 24L * 0x100000L + p
            assertEquals(p, (pid % 24).toInt())
            val raw = buildEncryptedGen3Mon(
                personality = pid,
                otId = otId,
                species = 133 + p,
                heldItem = 50 + p,
                exp = 5000L + p * 100L,
                moves = moves,
                pp = pp,
                evs = evs,
                ivs = ivs,
                isEgg = (p % 2 == 1),
                abilityNum = p and 1,
                pokerus = 0x12 + p,
            )

            val box = decodeBoxMon(raw, 0, baseStats = base)
            assertNotNull("PID % 24 == $p must decrypt in decodeBoxMon", box)
            box!!
            assertEquals(133 + p, box.species)
            assertEquals(50 + p, box.heldItem)
            assertEquals(5000L + p * 100L, box.exp)
            assertEquals(moves.toList(), box.moves.toList())
            assertEquals(pp.toList(), box.pp.toList())
            val boxStats = box.stats!!
            assertEquals(evs.toList(), boxStats.evs)
            assertEquals(ivs.toList(), boxStats.ivs)
            assertEquals(p and 1, boxStats.abilityNum)

            val party = decodePartyMon(raw, 0)
            assertNotNull("PID % 24 == $p must decrypt in decodePartyMon", party)
            party!!
            assertEquals(133 + p, party.species)
            assertEquals(50 + p, party.heldItem)
            assertEquals(moves.toList(), party.moves.toList())
            assertEquals(pp.toList(), party.pp.toList())
            val partyStats = party.stats!!
            assertEquals(evs.toList(), partyStats.evs)
            assertEquals(ivs.toList(), partyStats.ivs)
            assertEquals(0x12 + p, party.pokerus)
        }

        // Bad checksum must be rejected
        val corrupt = buildEncryptedGen3Mon(personality = 7L, otId = otId, species = 25)
        corrupt[0x25] = (corrupt[0x25].toInt() xor 0x01).toByte()
        assertNull(decodeBoxMon(corrupt, 0))
        assertNull(decodePartyMon(corrupt, 0))

        // Zero checksum must be rejected
        val zeroCsum = buildEncryptedGen3Mon(personality = 7L, otId = otId, species = 25)
        zeroCsum[28] = 0
        zeroCsum[29] = 0
        assertNull(decodeBoxMon(zeroCsum, 0))
    }

    @Test
    fun `typeMatchups and typeIdOf preserve first-wins parity and update when activeTypeNames changes`() {
        // 1. FireRed Fire/Flying (Charizard: 10, 2)
        activeGame = GameKind.FIRERED
        assertEquals(10, typeIdOf("Fire"))
        assertEquals(10, activeTypeIdByName()["Fire"])
        assertEquals(TYPE_NONE, typeIdOf("NonExistent"))
        val charizard = typeMatchups(10, 2)
        assertEquals(400, charizard.weaknesses.first { it.type == "Rock" }.pct)
        assertEquals(200, charizard.weaknesses.first { it.type == "Water" }.pct)
        assertEquals(200, charizard.weaknesses.first { it.type == "Electric" }.pct)
        assertEquals(25, charizard.resistances.first { it.type == "Grass" }.pct)
        assertEquals(0, charizard.immunities.first { it.type == "Ground" }.pct)

        // 2. PureRGB has duplicate "GROUND" at id 4 and id 10; typeIdOf must be first-wins (4),
        // and typeMatchups must list "GROUND" only once.
        activeGame = GameKind.PURE_RED
        assertEquals(4, typeIdOf("GROUND"))
        // SUGGESTIONS' map keeps the last id for the shared name, as it always did.
        assertEquals(10, activeTypeIdByName()["GROUND"])
        val elecMatchups = typeMatchups(23, TYPE_NONE)
        assertEquals(1, (elecMatchups.weaknesses + elecMatchups.resistances + elecMatchups.immunities).count { it.type == "GROUND" })

        // 3. Changing activeTypeNames dynamically via PcGameTypes (with duplicate "Ground")
        activeGame = GameKind.ESSENTIALS
        PcGameTypes.names = linkedMapOf(0 to "Normal", 4 to "Ground", 10 to "Ground", 11 to "Fire")
        PcGameTypes.chart = mapOf(11 * 100 + 4 to 200, 11 * 100 + 10 to 50)
        assertEquals(4, typeIdOf("Ground"))
        assertEquals(11, typeIdOf("Fire"))
        assertEquals(11, activeTypeIdByName()["Fire"])
        val groundMatchups = typeMatchups(4, TYPE_NONE)
        assertEquals(200, groundMatchups.weaknesses.single { it.type == "Fire" }.pct)

        // Reassign PcGameTypes.names to verify cache invalidation on table swap
        PcGameTypes.names = linkedMapOf(0 to "Normal", 7 to "Ground", 11 to "Fire")
        PcGameTypes.chart = mapOf(11 * 100 + 7 to 50)
        assertEquals(7, typeIdOf("Ground"))
        assertEquals(7, activeTypeIdByName()["Ground"])
        val updatedMatchups = typeMatchups(7, TYPE_NONE)
        assertEquals(50, updatedMatchups.resistances.single { it.type == "Fire" }.pct)
    }

    @Test
    fun `moveKey strips accents, punctuation, spaces, and non-ASCII deterministically`() {
        assertEquals("TACKLE", moveKey("Tackle"))
        assertEquals("FREEZEDRY", moveKey("Freeze-Dry"))
        assertEquals("DANSEEVEIL", moveKey("Danse Éveil"))
        assertEquals("LIOFLIZACION", moveKey("Lioflización"))
        assertEquals("DANZADESP", moveKey("DANZA DESP."))
        assertEquals("UTURN", moveKey("U-turn 123!"))
        assertEquals("", moveKey(""))
        assertEquals("", moveKey("たいあたり"))
        assertEquals("AOUNCAAAAAEEEIIIIOOOOOUUUUYY", moveKey("ÄöÜñçÀÁÂÃÅÈÊËÌÍÎÏÒÓÔÕÖÙÚÛÜÝÿ"))
    }

    @Test
    fun `dexHoldings prioritizes party over boxes, first box, and skips eggs`() {
        fun mon(species: Int, isEgg: Boolean = false) = MonView(
            species = species,
            name = "M$species",
            level = 10,
            hp = 20,
            maxHp = 20,
            status = "",
            types = listOf("Normal"),
            iconAsset = null,
            isEgg = isEgg,
        )

        val party = listOf(mon(25), mon(175, isEgg = true))
        val emptyBox = BoxView("BOX1", 0, List(30) { null })
        val box2 = BoxView("BOX2", 1, List(30) { idx ->
            when (idx) {
                0 -> mon(25) // also in party -> DEX_IN_PARTY must win
                1 -> mon(1)  // first seen in box 2
                2 -> mon(150, isEgg = true) // egg -> ignored
                else -> null
            }
        })
        val box3 = BoxView("BOX3", 2, List(30) { idx ->
            when (idx) {
                0 -> mon(1) // duplicate in later box -> box 2 must win
                1 -> mon(4) // first seen in box 3
                else -> null
            }
        })
        val boxes = BoxesView(0, listOf(emptyBox, box2, box3))

        val holdings = dexHoldings(party, boxes)!!
        assertEquals(DEX_IN_PARTY, holdings[25])
        assertEquals(2, holdings[1])
        assertEquals(3, holdings[4])
        assertNull("eggs in party must not be held", holdings[175])
        assertNull("eggs in boxes must not be held", holdings[150])

        // Fallback boxSpecies path and null when neither is present
        val fallback = dexHoldings(listOf(mon(25)), null, listOf(emptyList(), listOf(1, 25), listOf(1, 4)))!!
        assertEquals(DEX_IN_PARTY, fallback[25])
        assertEquals(2, fallback[1])
        assertEquals(3, fallback[4])
        assertNull(dexHoldings(party, null, null))
    }
}
