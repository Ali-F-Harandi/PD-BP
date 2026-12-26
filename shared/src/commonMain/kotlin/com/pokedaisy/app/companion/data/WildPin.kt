package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.tk

/**
 * WILD PIN (a PIN on each GUIDE > HERE GRASS / CAVE, SURFING, ROCK SMASH and rod row and in the HUD's WILD; GAMEPLAY >
 * WILD PIN hides them): the next encounter of that [Method] on this map is the pinned species. The game still makes the
 * Pokémon (CreateWildMon: level from the slot's range, its own personality and IVs); only which slot it can roll changes.
 * While a pin is on, the method's slot array on this map ({u8 minLevel, u8 maxLevel, u16 species} each, the
 * WildPokemonInfo's `wildPokemon` array: 12 land, 5 water, 5 rock smash, 10 fishing) is put over the running ROM as one
 * block ([com.pokedaisy.app.MgbaCore.pkRomBlocks], like PLAYER LOOK's - the file is never written, the Poller and
 * RetroAchievements still read the file's bytes), every slot = the species at the lowest and highest level its own slots
 * of that method have. Fishing's 10 slots are the three rods' (old 0-1, good 2-4, super 5-9): all 10 go in, so any rod
 * catches it, at the levels its own rods' slots have. gEnemyParty is never touched.
 *
 * One pin at a time, one encounter: the pin ends when a wild battle starts (any method's) (gMain.inBattle rising with gBattleTypeFlags' TRAINER clear -
 * the foe is made by then), when the player is on another map, or on UNPIN; then the blocks go back in without it.
 * RetroAchievements idle while one is on and through the wild battle it ended at (EmulatorEngine's pinBattleHold).
 *
 * The games: retail English FireRed rev 1, LeafGreen rev 0 / 1, Emerald, Ruby / Sapphire rev 1 / 2 and Royal Sapphire
 * ([offered], by their GUIDE tables, which the
 * Poller keeps only where the ROM matches). A headless check puts [Pin.toText]'s line in a `romblocks`
 * file for mgba_dump.
 */
object WildPin {
    const val SLOT_BYTES = 4
    const val LAND_SLOTS = 12
    /** The land block's size (the largest of the four). */
    const val BLOCK_BYTES = LAND_SLOTS * SLOT_BYTES

    /** An encounter method: its pointer's place in the wild header ([index]: land, water, rock smash, fishing) and its
     * slot count. [sections] are HERE's / the HUD's headings (English keys) whose rows it pins. */
    enum class Method(val index: Int, val slots: Int, val sections: List<String>) {
        LAND(0, 12, listOf("GRASS / CAVE")),
        WATER(1, 5, listOf("SURFING")),
        ROCK_SMASH(2, 5, listOf("ROCK SMASH", MapEncounters.HEADBUTT_ROCK_SMASH)),
        FISHING(3, 10, listOf("OLD ROD", "GOOD ROD", "SUPER ROD"));

        val blockBytes: Int get() = slots * SLOT_BYTES

        companion object {
            /** The method a HERE / HUD heading's rows pin, or null (HEADBUTT, AT NIGHT ...: no PIN). */
            fun forSection(name: String): Method? = entries.firstOrNull { name in it.sections }
        }
    }

    /** gBattleTypeFlags' BATTLE_TYPE_TRAINER (every Gen 3 game). */
    private const val BATTLE_TYPE_TRAINER = 0x0008

    /** The reason PIN is greyed with the NUZLOCKE tracker on (one catch per area: a chosen encounter isn't one). */
    val NUZLOCKE_REASON = tk("OFF IN A NUZLOCKE RUN")
    /** The reason PIN is greyed in a battle (it waits for the field). */
    val BATTLE_REASON = tk("NOT IN A BATTLE")
    /** The reason PIN is greyed while co-op is on for this game (it changes the ROM, which co-op refuses like cheats). */
    val COOP_REASON = tk("OFF IN CO-OP")

    /** A map's slot array for [method] as the file has it: [addr] (0x08xxxxxx) and its [slotCount] slots' bytes
     * ([slotCount] defaults to [Method.slots], or fewer when a hack's table is shorter, e.g. TMT2's 11 land slots). */
    class Slots(val addr: Long, bytes: ByteArray, val method: Method = Method.LAND, val slotCount: Int = method.slots) {
        private val raw = bytes.copyOf()
        val bytes: ByteArray get() = raw.copyOf()
    }

    /** One block of ROM: [data] at [addr] (0x08xxxxxx), only where the file's bytes there have CRC32 [crc]. */
    class RomBlock(val addr: Int, val crc: Int, data: ByteArray) {
        private val raw = data.copyOf()
        val data: ByteArray get() = raw.copyOf()
        val size: Int get() = raw.size
    }

    /** A pin: [species] on map [group].[num] (its wild set [set]) for [slotSets]' method, every slot across all active
     * time-of-day tables ([slotSets]) at [minLevel]..[maxLevel]. Single-set games have one element in [slotSets] / [blocks]. */
    class Pin internal constructor(
        val species: Int, val group: Int, val num: Int, val set: Int,
        val slotSets: List<Slots>, val minLevel: Int, val maxLevel: Int,
        /** A Game Boy game's pin ([GbWildPin]): no GBA blocks then ([slotSets] empty). */
        val gb: GbWildPin.Plan? = null,
        val method: Method = slotSets.first().method,
        /** A Gen 5 DS game's pin ([dsPin]): no ROM blocks, the zone's encounter table in RAM instead. */
        val ds: DsSlots? = null,
        /** A Gen 4 DS game's pin ([gen4Pin]): the map's loaded table in RAM, value by value. */
        val dsWrites: Gen4Writes? = null,
    ) {
        /** The primary slot array (first of [slotSets]; the only one on single-set games; none on a DS or Game Boy pin). */
        val slots: Slots get() = slotSets.first()

        /** The blocks that put it in: each active table's slots rewritten, guarded by its file bytes' CRC32. */
        val blocks: List<RomBlock> = slotSets.map { s ->
            RomBlock(s.addr.toInt(), crc(s.bytes), blockBytes(species, minLevel, maxLevel, s.slotCount))
        }

        /** The primary block (first of [blocks]; the only one on single-set games). */
        val block: RomBlock get() = blocks.first()

        fun onMap(group: Int, num: Int): Boolean = group == this.group && num == this.num

        /** A DS pin as `pk_nds_set_wild_pin` takes it ([com.pokedaisy.app.MgbaCore.pkNdsWildPin]): zone, first slot,
         * species, levels, then the cart's slot words (Gen 5), or map, -1, species, levels, then the writes' triples
         * (Gen 4, `pk_nds_set_wild_pin_writes`); empty for a GBA pin. */
        fun toNative(): IntArray {
            dsWrites?.let { w -> return intArrayOf(w.map, -1, species, minLevel, maxLevel) + w.triples }
            val d = ds ?: return IntArray(0)
            return intArrayOf(d.zone, d.first, species, minLevel, maxLevel) + d.words
        }

        /** mgba_dump's `romblocks` lines (headless checks of exactly what the app puts in). */
        fun toText(): String = blocks.joinToString("") { b ->
            "block ${hex8(b.addr)} ${hex8(b.crc)} " +
                b.data.joinToString("") { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') } + "\n"
        }
    }

    /** A Gen 5 zone's slots for one way, as the cart has them: [first] = the first slot's place in the zone's encounter table
     * (56 slots after its 8 rate bytes), [words] = each slot's species | min << 16 | max << 24 (the species without a form). */
    class DsSlots(val zone: Int, val first: Int, words: IntArray) {
        private val raw = words.copyOf()
        val words: IntArray get() = raw.copyOf()
    }

    /** Gen 5's ways HERE pins, in the encounter table's order (grass 12 from 0, dark grass, rustling grass, surf 5 from 36,
     * rippling surf, fishing 5 from 46, rippling fishing): the way's index ([Gen5World.pinSlots]) and its first slot. */
    fun gen5Way(method: Method): Pair<Int, Int>? = when (method) {
        Method.LAND -> 0 to 0
        Method.WATER -> 3 to 36
        Method.FISHING -> 5 to 46
        Method.ROCK_SMASH -> null
    }

    /** [species] pinned in Gen 5 zone [zone] from [slots] ([gen5Way]'s), or null when they don't hold it. Its levels are its
     * own slots' range; the native side writes it over those slots in RAM while the field is free ([Pin.toNative]). */
    fun dsPin(species: Int, zone: Int, method: Method, slots: DsSlots): Pin? {
        val words = slots.words
        val count = gen5Way(method)?.let { if (method == Method.LAND) 12 else 5 } ?: return null
        if (species !in 1..0x7FF || words.size != count) return null
        val mine = words.filter { w -> w and 0x7FF == species && (w shr 16 and 0xFF) in 1..100 && (w ushr 24) in (w shr 16 and 0xFF)..100 }
        if (mine.isEmpty()) return null
        return Pin(
            species, 0, zone, 0, emptyList(), mine.minOf { it shr 16 and 0xFF }, mine.maxOf { it ushr 24 }, method = method, ds = slots,
        )
    }

    /** A Gen 4 map's pin as [Gen4World.pinWrites] works it out: map header [map], the pinned species' levels
     * [minLevel]..[maxLevel], and [triples] (offset | width << 16 | check << 24, the cart's value, the pin's) over the map's
     * loaded encounter table. */
    class Gen4Writes(val map: Int, val minLevel: Int, val maxLevel: Int, triples: IntArray) {
        private val raw = triples.copyOf()
        val triples: IntArray get() = raw.copyOf()
    }

    /** [species] pinned on Gen 4 map [writes]'s map for [method] ([Gen4World.pinWrites]), or null when the writes don't
     * hold a whole table's worth. The native side writes them over the loaded table in RAM while the field is free. */
    fun gen4Pin(species: Int, method: Method, writes: Gen4Writes): Pin? {
        val t = writes.triples
        if (species !in 1..0x3FF || t.isEmpty() || t.size % 3 != 0 || t.size / 3 > GEN4_MAX_WRITES) return null
        if (writes.minLevel !in 1..100 || writes.maxLevel !in writes.minLevel..100) return null
        return Pin(species, 0, writes.map, 0, emptyList(), writes.minLevel, writes.maxLevel, method = method, dsWrites = writes)
    }

    /** At most this many writes in a Gen 4 pin (pk_nds_field.cpp's PIN_WRITES). */
    const val GEN4_MAX_WRITES = 96

    /** The DS carts WILD PIN works in (code + revision): the English Black, White, Black 2 and White 2 (US / Europe),
     * Platinum (USA, rev 1), HeartGold and SoulSilver (USA), each played headless (the pinned species met in the map's
     * next wild battle, the cart's slots back after), and the builds with the same code and wild data ([DsBag.SAME_CODE_BUILDS]). On every DS core: it writes the game's data, not its code, through
     * the field read they all run. Not on a DS hack's header ([hack]). */
    val DS_CARTS = setOf("IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0, "CPUE" to 1, "IPKE" to 0, "IPGE" to 0) + DsBag.SAME_CODE_BUILDS

    /** The Gen 4 ones of [DS_CARTS] ([gen4Pin]; the rest are Gen 5's [dsPin]). */
    fun dsGen4(code: String): Boolean = code == "CPUE" || code == "IPKE" || code == "IPGE"

    fun dsOffered(code: String, rev: Int, hack: Boolean): Boolean = !hack && (code to rev) in DS_CARTS

    /** Whether slot [index] in [bytes] is a real encounter entry (non-zero species, 1 <= min <= max <= 100). */
    fun isValidSlot(bytes: ByteArray, index: Int): Boolean =
        index >= 0 && (index + 1) * SLOT_BYTES <= bytes.size && slot(bytes, index).valid

    /** The species' level range over its own slots in [bytes] (slots that can't be real are skipped, as HERE does), or
     * null when it has none. */
    fun levelRange(bytes: ByteArray, species: Int, method: Method = Method.LAND, slotCount: Int = method.slots): IntRange? {
        if (slotCount !in 1..method.slots || bytes.size != slotCount * SLOT_BYTES || species <= 0) return null
        val mine = (0 until slotCount).map { i -> slot(bytes, i) }.filter { it.valid && it.species == species }
        if (mine.isEmpty()) return null
        return mine.minOf { it.min }..mine.maxOf { it.max }
    }

    /** [count] slots (12 = land), each {min, max, species}. */
    fun blockBytes(species: Int, minLevel: Int, maxLevel: Int, count: Int = LAND_SLOTS): ByteArray {
        require(species in 1..0xFFFF && minLevel in 1..100 && maxLevel in minLevel..100) { "bad pin $species $minLevel-$maxLevel" }
        val out = ByteArray(count * SLOT_BYTES)
        for (i in 0 until count) {
            val o = i * SLOT_BYTES
            out[o] = minLevel.toByte()
            out[o + 1] = maxLevel.toByte()
            out[o + 2] = (species and 0xFF).toByte()
            out[o + 3] = (species shr 8).toByte()
        }
        return out
    }

    /** A Game Boy game's pin of [species] (its Dex number) by [method] on map [group].[num], put in by [plan]. */
    fun gbPin(species: Int, group: Int, num: Int, method: Method, plan: GbWildPin.Plan): Pin =
        Pin(species, group, num, 0, emptyList(), 0, 0, gb = plan, method = method)

    /** [species] pinned on map [group].[num] from its [slots] (one method's), or null when they don't hold it. */
    fun pin(species: Int, group: Int, num: Int, set: Int, slots: Slots): Pin? =
        pin(species, group, num, set, listOf(slots))

    /**
     * [species] pinned on map [group].[num] across all active encounter tables [slotSets] for one method (e.g. every
     * time-of-day set on `pokeemerald-expansion` ROMs), or null when none of them hold [species] or any table is invalid
     * / overlaps another. Identical ROM addresses are deduplicated so the overlay never sees duplicate ranges.
     */
    fun pin(species: Int, group: Int, num: Int, set: Int, slotSets: List<Slots>): Pin? {
        if (slotSets.isEmpty() || species <= 0) return null
        val method = slotSets.first().method
        val unique = ArrayList<Slots>(slotSets.size)
        val seen = HashSet<Long>(slotSets.size)
        for (s in slotSets) {
            val size = s.slotCount * SLOT_BYTES
            if (s.method != method || s.slotCount !in 1..method.slots || s.bytes.size != size || !romAddr(s.addr, size)) return null
            if (!seen.add(s.addr)) continue
            if (unique.any { u -> s.addr < u.addr + u.bytes.size && u.addr < s.addr + size }) return null
            unique += s
        }
        val ranges = unique.mapNotNull { levelRange(it.bytes, species, method, it.slotCount) }
        if (ranges.isEmpty()) return null
        return Pin(species, group, num, set, unique, ranges.minOf { it.first }, ranges.maxOf { it.last })
    }

    /** The games so far: retail English FireRed rev 0 / 1, LeafGreen rev 0 / 1, Emerald and Ruby / Sapphire rev 0 / 1 / 2, Royal
     * Sapphire (retail Sapphire's code, its own moved table), Light Platinum+'s later release (retail Ruby rev 0's code,
     * its own moved table of vanilla's shape: played headless), Phoenix Red v2.0 (retail FireRed rev 0's code, its own
     * moved table: played headless), Modern Emerald v3.6 (vanilla's headers, the one its ENCOUNTERS
     * var picks: [GuideTables.wildSetOf]), Monomyth v1.0 / v1.1 (vanilla's 20-byte wild headers and 12
     * land slots), FireRed Reignited (vanilla's headers in its own build: played headless), and `pokeemerald-expansion` ROMs with standard multi-time-of-day tables
     * (`wildSets > 1`, `wildLayout == null`, `wildHeaders != 0`), by their GUIDE tables (the Poller drops them where
     * the ROM doesn't match). */
    fun offered(t: GuideTables?): Boolean = t != null && t.wildLayout == null && t.wildHeaders != 0L && (
        t.wildSets > 1 ||
            t === GUIDE_TABLES_FIRERED_REV1 || t === GUIDE_TABLES_LEAFGREEN_REV0 || t === GUIDE_TABLES_LEAFGREEN_REV1 ||
            t === GUIDE_TABLES_EMERALD || t === GUIDE_TABLES_MONOMYTH || t === GUIDE_TABLES_MONOMYTH_V1_1 ||
            t === GUIDE_TABLES_RUBY || t === GUIDE_TABLES_SAPPHIRE || t === GUIDE_TABLES_ROYAL_SAPPHIRE ||
            t === GUIDE_TABLES_MODERN_EMERALD || t === GUIDE_TABLES_LIGHT_PLATINUM_B || t === GUIDE_TABLES_LIGHT_PLATINUM_ORIGINAL ||
            t === GUIDE_TABLES_FIRERED_REV0 || t === rev0Tables("AXVE0") || t === rev0Tables("AXPE0") || t === GUIDE_TABLES_PHOENIX_RED ||
            t === GUIDE_TABLES_FIRERED_REIGNITED || t === GUIDE_TABLES_RIVERTEAL
        )

    /** English Ruby / Sapphire rev 0's tables: their port configs' own (`port_axve0` / `port_axpe0`), by identity. */
    private fun rev0Tables(port: String): GuideTables? = RETAIL_PORTS[port]?.invoke()?.guideTables

    /** Why PIN can't be tapped now, or null: the NUZLOCKE tracker on, co-op on, or a battle up. An English key (tr() draws it). */
    fun blocked(nuzlocke: Boolean, inBattle: Boolean, coop: Boolean = false): String? = when {
        nuzlocke -> NUZLOCKE_REASON
        coop -> COOP_REASON
        inBattle -> BATTLE_REASON
        else -> null
    }

    /** Every block to put in at once ([com.pokedaisy.app.MgbaCore.pkRomBlocks] replaces whatever was in): PLAYER LOOK's
     * [look] blocks, then all of the pin's blocks. */
    fun withPin(look: List<RomBlock>, pin: Pin?): List<RomBlock> = if (pin == null) look else look + pin.blocks

    /** A battle just started with [battleTypeFlags] (null = not readable): whether it ends the pin - a wild one does, a
     * trainer's doesn't (the land slots played no part); one that can't be read ends it (a pin is one encounter). */
    fun endsOnBattle(battleTypeFlags: Int?): Boolean = battleTypeFlags == null || battleTypeFlags and BATTLE_TYPE_TRAINER == 0

    /** One frame's check (emu thread): the pin ends on the frame a battle starts ([wasBattling] false, [battling] true) and
     * [endsOnBattle] says it's a wild one; [flags] reads gBattleTypeFlags only then. */
    fun endsNow(wasBattling: Boolean, battling: Boolean, flags: () -> Int?): Boolean =
        !wasBattling && battling && endsOnBattle(runCatching(flags).getOrNull())

    private class Slot(val min: Int, val max: Int, val species: Int) {
        val valid get() = species != 0 && min in 1..100 && max in min..100
    }

    private fun slot(b: ByteArray, i: Int): Slot {
        val o = i * SLOT_BYTES
        return Slot(b[o].toInt() and 0xFF, b[o + 1].toInt() and 0xFF, (b[o + 2].toInt() and 0xFF) or ((b[o + 3].toInt() and 0xFF) shl 8))
    }

    private fun romAddr(addr: Long, size: Int) = addr in 0x08000000L..(0x0A000000L - size)

    private fun crc(b: ByteArray): Int = crc32(b).toInt()

    private fun hex8(v: Int): String = (v.toLong() and 0xFFFFFFFFL).toString(16).uppercase().padStart(8, '0')
}
