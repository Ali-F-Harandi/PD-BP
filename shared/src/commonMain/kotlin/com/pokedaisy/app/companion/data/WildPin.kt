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
        ROCK_SMASH(2, 5, listOf("ROCK SMASH")),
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
    ) {
        /** The primary slot array (first of [slotSets]; the only one on single-set games). */
        val slots: Slots get() = slotSets.first()
        val method: Method get() = slots.method

        /** The blocks that put it in: each active table's slots rewritten, guarded by its file bytes' CRC32. */
        val blocks: List<RomBlock> = slotSets.map { s ->
            RomBlock(s.addr.toInt(), crc(s.bytes), blockBytes(species, minLevel, maxLevel, s.slotCount))
        }

        /** The primary block (first of [blocks]; the only one on single-set games). */
        val block: RomBlock get() = blocks.first()

        fun onMap(group: Int, num: Int): Boolean = group == this.group && num == this.num

        /** mgba_dump's `romblocks` lines (headless checks of exactly what the app puts in). */
        fun toText(): String = blocks.joinToString("") { b ->
            "block ${hex8(b.addr)} ${hex8(b.crc)} " +
                b.data.joinToString("") { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') } + "\n"
        }
    }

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

    /** The games so far: retail English FireRed rev 1, LeafGreen rev 0 / 1, Emerald and Ruby / Sapphire rev 1 / 2, Royal
     * Sapphire (retail Sapphire's code, its own moved table), Monomyth v1.0 / v1.1 (vanilla's 20-byte wild headers and 12
     * land slots), and `pokeemerald-expansion` ROMs with standard multi-time-of-day tables
     * (`wildSets > 1`, `wildLayout == null`, `wildHeaders != 0`), by their GUIDE tables (the Poller drops them where
     * the ROM doesn't match). */
    fun offered(t: GuideTables?): Boolean = t != null && t.wildLayout == null && t.wildHeaders != 0L && (
        t.wildSets > 1 ||
            t === GUIDE_TABLES_FIRERED_REV1 || t === GUIDE_TABLES_LEAFGREEN_REV0 || t === GUIDE_TABLES_LEAFGREEN_REV1 ||
            t === GUIDE_TABLES_EMERALD || t === GUIDE_TABLES_MONOMYTH || t === GUIDE_TABLES_MONOMYTH_V1_1 ||
            t === GUIDE_TABLES_RUBY || t === GUIDE_TABLES_SAPPHIRE || t === GUIDE_TABLES_ROYAL_SAPPHIRE
        )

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
