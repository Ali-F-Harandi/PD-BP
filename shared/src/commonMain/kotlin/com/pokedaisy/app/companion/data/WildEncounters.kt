package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * WILD ENCOUNTERS (SETTINGS > CONTROLS, GitHub #43): the game's own switch for random encounters,
 * `sWildEncountersDisabled` (Ruby / Sapphire: gWildEncountersDisabled) - StandardWildEncounter returns at once while
 * it's 1, so walking in grass, caves and water meets nothing, while fishing, Sweet Scent and scripted battles go on.
 * FireRed's quest log sets it for its replay; nothing else in the retail games touches it.
 *
 * Found in the ROM by StandardWildEncounter's code, no table per game: its first lines load the switch from a literal
 * pool, compare it with 1, then call GetCurrentMapWildMonHeaderId and load HEADER_NONE (0xFFFF). Two shapes, as
 * agbcc built FireRed / LeafGreen and Emerald / Ruby / Sapphire - every language, and the hacks that kept that code
 * (Glazed, Kaizo, Gaia, Odyssey, Orange Islands, Ultra Violet, Celia, ...). The CFRU hacks (Unbound, Radical Red,
 * Amethyst, ...) hook it with their own StandardWildEncounter, which still reads FireRed's switch at 0x020386DC: that
 * read is looked for too. The gcc builds (pokeemerald-expansion's SoulGold, Lazarus, ..., Recharged Yellow's
 * pokefirered) inline GetCurrentMapWildMonHeaderId and order the lines their own way, so they get a looser shape
 * ([gccRead]): the switch's byte loaded and compared with 1, a branch, a call, then 0xFFFF loaded - taken only when
 * every such spot in the ROM names the same switch. Emerald Rogue's isn't found.
 *
 * pk_wide.c's `wildRoll` sets it each frame the player is free on the field (in [EmulatorEngine.wildEncounters]% of
 * frames, so that share of the steps that would have met a Pokémon are let through).
 */
object WildEncounters {
    /**
     * A game with no switch byte (`NativeConfig.wildGate`: its StandardWildEncounter): while OFF the function's first
     * instructions become `movs r0, #0; bx lr`, so a step in grass, a cave or water starts nothing, as retail's switch
     * makes it return at once. A game-option patch ([GameOptionPatches], through the native ROM patch: the file's bytes
     * kept for the hashes), only where the ROM holds [EXPECT]; ON takes it out. Monomyth's StandardWildEncounter first
     * calls a gate of its own (a save bit: no encounter while it's clear), which Sweet Scent calls too: patching the gate
     * would have stopped Sweet Scent as well, so the patch goes on StandardWildEncounter. Fishing and scripted battles
     * never pass through either.
     */
    object Gate {
        /** Monomyth 1.0 / 1.1 / 1.2's StandardWildEncounter up to its gate's call (`push {r4-r7, lr}` ... `mov r8, r7`),
         * the same bytes in all three. */
        val EXPECT = byteArrayOf(
            0xF0.toByte(), 0xB5.toByte(), 0x4F, 0x46, 0x46, 0x46, 0xC0.toByte(), 0xB4.toByte(), 0x00, 0x04,
            0x06, 0x0C, 0xB1.toByte(), 0x46, 0x09, 0x04, 0x0F, 0x0C, 0xB8.toByte(), 0x46,
        )
        /** `movs r0, #0; bx lr`: FALSE, no encounter. */
        val RETURN_FALSE = byteArrayOf(0x00, 0x20, 0x70, 0x47)

        /** The patch for a StandardWildEncounter at bus address [addr]; null for 0 (none known). */
        fun patch(addr: Long): InstantText.Patch? =
            if (addr == 0L) null else InstantText.Patch(listOf(InstantText.Write(addr, EXPECT, RETURN_FALSE)))

        /**
         * StandardWildEncounter found in [rom] by what it does, for a game whose switch [WildEncounters.find] doesn't know
         * (Quetzal Alpha 9 asks a routine of its own instead, Platinum Emerald and Super Emerald inline or reorder the
         * lines); null = none, or more than one. Its lines: the map's wild header looked up (a `bl`), compared with
         * HEADER_NONE (0xFFFF), then gMapHeader.mapLayoutId (`ldrh rX, [rY, #0x12]`: the Battle Pike and Pyramid), in a
         * function that uses its second argument; and a caller that passes the last step's tile (`ldrh r1, [..]` just before
         * the `bl`) and tests the answer. SweetScentWildEncounter has the same lines but no arguments. On all 188 GBA ROMs
         * here it's one function or none, Monomyth's three at their configs' addresses.
         */
        fun find(rom: Path): InstantText.Patch? {
            val key = fileKey(rom)
            synchronized(lock) { if (key in gates) return gates[key] }
            val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrNull()
            synchronized(lock) { gates[key] = found }
            return found
        }

        fun find(rom: LittleEndianReader): InstantText.Patch? {
            val end = rom.limit() - 0x40
            val starts = LinkedHashSet<Int>()
            var o = 0x100
            while (o < end) {
                if (u16(rom, o) shr 11 == 0b01001 && pool(rom, o) == 0xFFFFL) standardWildEncounter(rom, o)?.let { starts += it }
                o += 2
            }
            if (starts.isEmpty()) return null
            val called = HashSet<Int>()
            o = 0x10
            while (o < end) {
                if (u16(rom, o) shr 11 == 0b11110) {
                    val to = call(rom, o)
                    if (to != null && to in starts && (1..4).any { u16(rom, o - 2 * it) and 0xF807 == 0x8801 } &&
                        (2..4).any { u16(rom, o + 2 * it) and 0xFFFE == 0x2800 }
                    ) called += to
                }
                o += 2
            }
            val at = called.singleOrNull() ?: return null
            return InstantText.Patch(listOf(InstantText.Write(0x08000000L + at, ByteArray(4) { rom.get(at + it) }, RETURN_FALSE)))
        }

        /** The start of the function whose HEADER_NONE is loaded at [o], if its lines are StandardWildEncounter's. */
        private fun standardWildEncounter(rom: LittleEndianReader, o: Int): Int? {
            if ((1..3).none { val h = u16(rom, o + 2 * it); h and 0xFFC0 == 0x4280 || h and 0xFF00 == 0x4500 }) return null
            if ((1..13).none { u16(rom, o + 2 * it) and 0xFFC0 == 0x8A40 }) return null
            if ((2..8).none { call(rom, o - 2 * it) != null }) return null
            // push {r4-r7, lr} (or {r4-r6, lr}).
            val start = (1..47).map { o - 2 * it }.firstOrNull { u16(rom, it).let { h -> h and 0xFFF0 == 0xB5F0 || h == 0xB570 } } ?: return null
            // r1, the last step's tile, kept: `lsls rX, r1, #16`, or a plain move.
            val keepsR1 = (1..21).any { val h = u16(rom, start + 2 * it) and 0xFFF8; h == 0x0408 || h == 0x1C08 || h == 0x0008 }
            return start.takeIf { keepsR1 }
        }

        private fun call(rom: LittleEndianReader, at: Int): Int? {
            val h1 = u16(rom, at)
            val h2 = u16(rom, at + 2)
            if (h1 shr 11 != 0b11110 || h2 shr 11 != 0b11111) return null
            val hi = ((h1 and 0x7FF) xor 0x400) - 0x400
            return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
        }

        private val gates = HashMap<String, InstantText.Patch?>()
    }

    /** Percent of wild encounters left: NORMAL (the game's), 75 / 50 / 25 %, OFF. */
    val STEPS = listOf(100, 75, 50, 25, 0)

    private const val FIRERED_SWITCH = 0x020386DCL

    // StandardWildEncounter's start; LDR = the switch (EWRAM), FFFF = a load of 0xFFFF, B / BL = any branch / call.
    private const val LDR = -1
    private const val FFFF = -2
    private const val B = -3
    private const val BL1 = -4
    private const val BL2 = -5
    private val FIRERED = intArrayOf(
        0xB5F0, 0x4647, 0xB480, 0x1C06, 0x0409, 0x0C0F, 0x46B8, LDR, 0x7800, 0x2801, 0xD100, B, BL1, BL2, 0x0400, 0x0C04, FFFF,
    )
    private val EMERALD = intArrayOf(
        0xB5F0, 0x464F, 0x4646, 0xB4C0, 0x0400, 0x0C06, 0x46B1, 0x0409, 0x0C0F, 0x46B8, LDR, 0x7800, 0x2801, 0xD100, B,
        BL1, BL2, 0x0400, 0x0C05, FFFF,
    )

    private val cache = HashMap<String, Long>()

    private val lock = SynchronizedObject()

    /** The switch's EWRAM address in [rom], or 0 if its code isn't one of the shapes above. Reads the file (a window at a time,
     * ~100 ms for 32 MB): call it off the UI thread; cached per file. */
    fun find(rom: Path): Long {
        val key = fileKey(rom)
        synchronized(lock) { cache[key]?.let { return it } }
        val found = runCatching {
            withRomFile(rom) { find(FileLittleEndian(it)) }
        }.getOrDefault(0L)
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): Long {
        val b = rom
        val size = b.limit()
        val bpre = size >= 0xB0 && asciiString(ByteArray(3) { b.get(0xAC + it) }) == "BPR"
        var cfru = false
        val gcc = HashSet<Long>()
        var o = 0
        while (o + 6 <= size) {
            // ldrb r0, [r0]; cmp r0, #1; bne: the switch read in both agbcc shapes.
            if (u16(b, o) == 0x7800 && u16(b, o + 2) == 0x2801 && u16(b, o + 4) == 0xD100) {
                matchAt(b, o - 2 * 8, FIRERED)?.let { return it }
                matchAt(b, o - 2 * 11, EMERALD)?.let { return it }
            }
            // CFRU's own (gcc): ldr rN, =0x020386DC; ldrb rN, [rN]; ...; cmp rN, #1.
            if (bpre && !cfru && u16(b, o) shr 11 == 0b01001 && pool(b, o) == FIRERED_SWITCH) cfru = cfruRead(b, o)
            if (gcc.size < 2 && u16(b, o) shr 11 == 0b01001) gccRead(b, o)?.let { gcc += it }
            o += 2
        }
        return when {
            cfru -> FIRERED_SWITCH
            gcc.size == 1 -> gcc.first()
            else -> 0L
        }
    }

    /**
     * The switch the code at ROM offset [o] reads, by any of [find]'s shapes starting there: agbcc's StandardWildEncounter,
     * or gcc's / CFRU's `ldr` of the switch. A game kit's place ([com.pokedaisy.app.companion.kits.KitFeatures]); 0 = none.
     */
    fun findAt(rom: LittleEndianReader, o: Int): Long {
        matchAt(rom, o, FIRERED)?.let { return it }
        matchAt(rom, o, EMERALD)?.let { return it }
        if (o < 0 || o + 2 * 28 > rom.limit() || u16(rom, o) shr 11 != 0b01001) return 0L
        gccRead(rom, o)?.let { return it }
        val p = pool(rom, o) ?: return 0L
        return if (p in 0x02000000L until 0x02040000L && cfruRead(rom, o)) p else 0L
    }

    /**
     * gcc's StandardWildEncounter at [o]: `ldr rA, =switch; ldrb rB, [rA]`, up to six lines of argument shuffling,
     * `cmp rB, #1` and its branch, the header lookup's call within the next eleven lines (Elite Redux 2.65.4.1b reads the
     * player's coordinates first: nine lines), 0xFFFF (HEADER_NONE) loaded within three after it and compared with the
     * result. The switch, or null.
     */
    private fun gccRead(b: LittleEndianReader, o: Int): Long? {
        val switch = pool(b, o) ?: return null
        if (switch !in 0x02000000L until 0x02040000L || o + 2 * 28 > b.limit()) return null
        val ra = (u16(b, o) shr 8) and 7
        val ld = u16(b, o + 2)
        if (ld and 0xFFC0 != 0x7800 || (ld shr 3) and 7 != ra) return null
        val rb = ld and 7
        val cmp = (2..8).firstOrNull { u16(b, o + 2 * it) == 0x2800 or (rb shl 8) or 1 } ?: return null
        if (u16(b, o + 2 * cmp + 2) shr 12 != 0xD) return null
        val bl = (cmp + 2..cmp + 12).firstOrNull { u16(b, o + 2 * it) shr 11 == 0b11110 && u16(b, o + 2 * it + 2) shr 11 == 0b11111 }
            ?: return null
        // ... and compared with the lookup's result right after (Monomyth has a function of this shape that passes
        // 0xFFFF on as an argument instead: its byte is no switch).
        val ffff = (bl + 2..bl + 4).firstOrNull { u16(b, o + 2 * it) shr 11 == 0b01001 && pool(b, o + 2 * it) == 0xFFFFL }
            ?: return null
        val cmp2 = (ffff + 1..ffff + 2).any { val h = u16(b, o + 2 * it); h and 0xFFC0 == 0x4280 || h and 0xFF00 == 0x4500 }
        return if (cmp2) switch else null
    }

    private fun cfruRead(b: LittleEndianReader, o: Int): Boolean {
        val r = (u16(b, o) shr 8) and 7
        if (o + 10 > b.limit()) return false
        val next = IntArray(4) { u16(b, o + 2 + 2 * it) }
        val ld = next.indexOfFirst { it and 0xFFC0 == 0x7800 && (it shr 3) and 7 == r }
        if (ld < 0) return false
        val d = next[ld] and 7
        return (ld + 1 until next.size).any { next[it] == 0x2800 or (d shl 8) or 1 }
    }

    private fun matchAt(b: LittleEndianReader, start: Int, shape: IntArray): Long? {
        if (start < 0 || start + 2 * shape.size > b.limit()) return null
        var switch = 0L
        for ((i, want) in shape.withIndex()) {
            val o = start + 2 * i
            val h = u16(b, o)
            when (want) {
                LDR -> {
                    if (h shr 8 != 0x48) return null
                    switch = pool(b, o) ?: return null
                    if (switch !in 0x02000000L until 0x02040000L) return null
                }
                FFFF -> if (h shr 8 != 0x48 || pool(b, o) != 0xFFFFL) return null
                B -> if (h shr 11 != 0b11100) return null
                BL1 -> if (h shr 11 != 0b11110) return null
                BL2 -> if (h shr 11 != 0b11111) return null
                else -> if (h != want) return null
            }
        }
        return switch
    }

    private fun u16(b: LittleEndianReader, o: Int) = b.getShort(o).toInt() and 0xFFFF

    /** The word an `ldr rX, [pc, #imm]` at [o] loads. */
    private fun pool(b: LittleEndianReader, o: Int): Long? {
        val at = ((o + 4) and 3.inv()) + (u16(b, o) and 0xFF) * 4
        return if (at + 4 <= b.limit()) b.getInt(at).toLong() and 0xFFFFFFFFL else null
    }
}
