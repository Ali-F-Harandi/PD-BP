package com.pokedaisy.app.companion.data

/**
 * A pokeemerald-expansion hack nobody mapped, read without a config of its own (docs/DEVELOPMENT.md's "Expansion hacks
 * read by themselves"). Everything comes from the game itself:
 *  - its tables from the ROM ([describe]): the RHHEXP block's version and counts, the Game Freak header's gSpeciesInfo /
 *    gItemsInfo / gMovesInfo, each record's size from the names it holds (BULBASAUR then IVYSAUR, POUND then KARATE
 *    CHOP, two Balls), the region map's section names by their table's shape. Names are read from the ROM as the game
 *    starts ([Rom.text], [MappedExpansionText]), never carried;
 *  - its RAM globals from its own code ([EngineSites]);
 *  - what a build chooses freely, from the running game ([settle]): where SaveBlock2 keeps the key the bag and the money
 *    are hidden with, how many bag pockets there are, which of the known BattlePokemon sizes fits a battle.
 *
 * It reads expansion 1.10 and later with name pointers in gItemsInfo; older shapes (Lazarus's 1.9, inline item names)
 * return null and stay with BEST EFFORT. What it gives: PARTY, BAG, the place's name, sprites, item text and the battle's
 * Pokémon. No DEX, GUIDE, map picture, battle buttons or bag USE: those need addresses nothing finds yet.
 */
object ExpansionAuto {
    /** What the ROM says of itself. */
    class Rom(
        val version: String, val size: Long,
        val speciesInfo: Long, val speciesCount: Int, val speciesStride: Int, val speciesNameOff: Int,
        val moves: Long, val moveCount: Int, val moveStride: Int,
        val items: Long, val itemCount: Int, val itemStride: Int,
        val sections: Long, val sectionCount: Int,
        val monIconPalettes: Long, val playerGenderOff: Long,
        /** SaveBlock1's money, right after the party the header places; and how far that sits past Emerald's (a build
         * with fields of its own in front: the player's position moves with it). */
        val moneyOff: Long, val saveBlock1PosOff: Long,
    ) {
        val major get() = version.substringBefore('.').toIntOrNull() ?: 0
        val minor get() = version.split('.').getOrNull(1)?.toIntOrNull() ?: 0

        /** Its names and data, read from the ROM. */
        internal fun text() = MappedExpansionText(
            speciesBase = speciesInfo, speciesCount = speciesCount, movesBase = moves, moveStride = moveStride, moveCount = moveCount,
            itemsBase = items, itemCount = itemCount, sectionsBase = sections, speciesStride = speciesStride,
            speciesNameOffset = speciesNameOff, itemStride = itemStride, sectionCount = sectionCount, romSize = size,
        )

        override fun toString() = "expansion $version: species ${speciesInfo.toString(16)}+${speciesStride.toString(16)}*$speciesCount " +
            "moves ${moves.toString(16)}+${moveStride.toString(16)}*$moveCount items ${items.toString(16)}+${itemStride.toString(16)}*$itemCount " +
            "sections ${sections.toString(16)}*$sectionCount"
    }

    private const val ROM = 0x08000000L
    // The Game Freak header (0x100) and the fields read from it.
    private const val GF_ICON_PALETTES = 0x140
    private const val GF_PARTY_COUNT = 0x190
    private const val GF_PARTY = 0x194
    private const val GF_PLAYER_GENDER = 0x1A4
    /** Emerald's offsetof(SaveBlock1, playerParty). */
    private const val EMERALD_PARTY = 0x238L
    private const val GF_SPECIES_INFO = 0x1BC
    private const val GF_ITEMS = 0x1C8
    private const val GF_MOVES = 0x1CC
    // gSpeciesInfo's fields this reads past the name (the same from 1.10 to 1.17).
    private const val SPECIES_ICON = 0x68
    private const val SPECIES_ICON_PAL = 0x8A
    // gItemsInfo with name pointers: description +0x0C, name +0x14, icon +0x24, its palette +0x28.
    private const val ITEM_NAME = 0x14
    private const val ITEM_ICON = 0x24

    /** Latin letters in the Western games' bytes (the running game's language doesn't come into it). */
    private fun letters(s: String) = ByteArray(s.length) { (if (s[it].isUpperCase()) 0xBB + (s[it] - 'A') else 0xD5 + (s[it] - 'a')).toByte() }
    private val BULBASAUR = letters("Bulbasaur")
    private val IVYSAUR = letters("Ivysaur")

    /** [reader]'s ROM of [size] bytes as an expansion game's, or null when it isn't one this reads. */
    /** Why the last [describe] gave nothing (the check that failed, for the log). */
    var why: String? = null
        private set
    private fun no(step: Int): Rom? { why = "check $step"; return null }

    fun describe(reader: MemoryReader, size: Long): Rom? = runCatching {
        fun inRom(p: Long, len: Int = 4) = p >= ROM && p + len <= ROM + size
        val head = reader.readCoreMemory(ROM, 0x400)
        val at = (0..0x400 - 24).firstOrNull { o -> RHHEXP.indices.all { head[o + it] == RHHEXP[it] } } ?: return no(1)
        val version = "${head[at + 6].toInt() and 0xFF}.${head[at + 7].toInt() and 0xFF}.${head[at + 8].toInt() and 0xFF}"
        val moveCount = u16le(head, at + 10)
        val speciesCount = u16le(head, at + 12)
        val itemCount = u16le(head, at + 20)
        val speciesInfo = u32le(head, GF_SPECIES_INFO)
        val items = u32le(head, GF_ITEMS)
        val moves = u32le(head, GF_MOVES)
        val iconPalettes = u32le(head, GF_ICON_PALETTES)
        val gender = u32le(head, GF_PLAYER_GENDER)
        // A Pokémon's record keeps its species and moves in 11 bits and its item in 10: a game past those isn't this shape.
        if (speciesCount !in 387..2047 || moveCount !in 355..2047 || itemCount !in 300..1023 || gender !in 8L..0x40L) return no(2)
        val party = u32le(head, GF_PARTY)
        if (party != u32le(head, GF_PARTY_COUNT) + 4 || party !in EMERALD_PARTY..EMERALD_PARTY + 0x100) return no(16)
        if (!inRom(speciesInfo, 0x400) || !inRom(items, 0x400) || !inRom(moves, 0x400) || !inRom(iconPalettes, 48)) return no(3)
        fun text(p: Long): String? {
            if (!inRom(p, 1)) return null
            val b = reader.readCoreMemory(p, minOf(40L, ROM + size - p).toInt())
            if (0xFF.toByte() !in b) return null
            return Gen3Text.decode(b).trim().takeIf { it.isNotEmpty() && Gen3Text.UNKNOWN !in it }
        }

        // gSpeciesInfo: species 1 and 2's names, one record apart.
        val sp = reader.readCoreMemory(speciesInfo, 0x400)
        val first = indexOf(sp, BULBASAUR) ?: return no(6)
        val second = indexOf(sp, IVYSAUR, first + 1) ?: return no(7)
        val speciesStride = second - first
        val nameOff = first - speciesStride
        if (speciesStride !in 0x80..0x180 || speciesStride % 4 != 0 || nameOff < 0 || nameOff >= speciesStride) return no(8)
        if (!inRom(speciesInfo, speciesCount * speciesStride) || speciesStride <= SPECIES_ICON_PAL) return no(9)
        // ... and its icon where this reads it: tiles in the ROM, one of the six shared palettes.
        if (!inRom(u32le(sp, speciesStride + SPECIES_ICON), 512) || (sp[speciesStride + SPECIES_ICON_PAL].toInt() and 0x07) > 5) return no(10)

        // gMovesInfo: a name pointer first; moves 1 and 2 are the base game's.
        val mv = reader.readCoreMemory(moves, 0x100)
        val moveStride = (0x20..0x60 step 4).firstOrNull { s ->
            text(u32le(mv, s)).equals("Pound", ignoreCase = true) && text(u32le(mv, 2 * s)).equals("Karate Chop", ignoreCase = true)
        } ?: return no(11)
        if (!inRom(moves, moveCount * moveStride)) return no(12)

        // gItemsInfo: a name pointer at +0x14; the first items are Balls.
        val its = reader.readCoreMemory(items, 0x200)
        val itemStride = (0x28..0x60 step 4).firstOrNull { s ->
            (1..4).all { k -> text(u32le(its, s * k + ITEM_NAME))?.contains("Ball", ignoreCase = true) == true } &&
                inRom(u32le(its, s + ITEM_ICON), 8)
        } ?: return no(13)
        if (!inRom(items, itemCount * itemStride)) return no(14)

        val (sections, sectionCount) = sections(reader, size, ::text) ?: return no(15)
        Rom(version, size, speciesInfo, speciesCount, speciesStride, nameOff, moves, moveCount, moveStride, items, itemCount, itemStride,
            sections, sectionCount, iconPalettes, gender, moneyOff = party + PARTY_SIZE * MON_STRUCT_SIZE, saveBlock1PosOff = party - EMERALD_PARTY)
    }.getOrElse { why = it.toString(); null }

    private val RHHEXP = "RHHEXP".encodeToByteArray()

    /**
     * Whether a ROM file is one the app will read by itself, for the library's tag before the game is ever started:
     * [readAt] its bytes at an offset (only the header is asked for), [all] the whole file, read once and only when the
     * header carries the expansion's block. The same answer [describe] and [config] give the running game.
     */
    fun reads(size: Long, readAt: (Long, Int) -> ByteArray?, all: () -> ByteArray?): Boolean = runCatching {
        if (size !in 0x400L..0x2000000L) return false
        val head = readAt(0L, 0x400)?.takeIf { it.size == 0x400 } ?: return false
        if ((0..0x400 - 24).none { o -> RHHEXP.indices.all { head[o + it] == RHHEXP[it] } }) return false
        val bytes = all() ?: return false
        val reader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                val from = (addr - ROM).coerceIn(0L, bytes.size.toLong()).toInt()
                return bytes.copyOfRange(from, minOf(bytes.size, from + size)).copyOf(size)
            }
        }
        val rom = describe(reader, bytes.size.toLong()) ?: return false
        val globals = EngineSites.find(bytes.size.toLong()) { off, len -> reader.readCoreMemory(ROM + off, len) }.mapValues { it.value.address }
        config(rom, globals) != null
    }.getOrDefault(false)

    private fun indexOf(hay: ByteArray, needle: ByteArray, from: Int = 0): Int? {
        outer@ for (i in from..hay.size - needle.size - 1) {
            for (k in needle.indices) if (hay[i + k] != needle[k]) continue@outer
            if (hay[i + needle.size] == 0xFF.toByte()) return i
        }
        return null
    }

    /**
     * gRegionMapEntries, by its shape: the ROM's longest run of `{ u8 x, y, width, height; const u8 *name }` records
     * (150 at least: Hoenn's has 213; every place at least one tile wide and tall, which the menus' lists of
     * `{ 0, name }` aren't) nearly all of whose names are text. The address and how many.
     */
    private fun sections(reader: MemoryReader, size: Long, text: (Long) -> String?): Pair<Long, Int>? {
        val block = 1 shl 18
        var best: Pair<Long, Int>? = null
        var runStart = -1L
        var run = 0
        var next = 0L          // the offset the run goes on at
        fun close() {
            if (run >= MIN_SECTIONS && run > (best?.second ?: 0)) {
                val start = runStart
                val n = minOf(run, MAX_SECTIONS)
                val table = reader.readCoreMemory(ROM + start, n * 8)
                val named = (0 until n).count { text(u32le(table, it * 8 + 4)) != null }
                if (named * 10 >= n * 9) best = (ROM + start) to n
            }
            run = 0
            runStart = -1
        }
        var off = 0L
        val end = size and 3L.inv()
        while (off < end) {
            val len = minOf(block.toLong(), end - off).toInt()
            val b = reader.readCoreMemory(ROM + off, len)
            var i = 0
            // A run goes on across blocks at [next]; anything else is looked at every 4 bytes.
            while (i + 8 <= len) {
                val at = off + i
                if (run > 0 && at < next) { i += 4; continue }
                val entry = (b[i + 7].toInt() == 0x08 || b[i + 7].toInt() == 0x09) && (b[i].toInt() and 0xFF) < 64 &&
                    (b[i + 1].toInt() and 0xFF) < 64 && (b[i + 2].toInt() and 0xFF) in 1..31 && (b[i + 3].toInt() and 0xFF) in 1..31
                if (entry) {
                    if (run == 0) runStart = at
                    run++
                    next = at + 8
                    i += 8
                } else {
                    if (run > 0) close()
                    i += 4
                }
            }
            // The block's last record may straddle it: step back so the next block starts on it.
            off += if (i < len && len == block) i.toLong() else len.toLong()
            if (len < block) break
        }
        if (run > 0) close()
        return best
    }

    private const val MIN_SECTIONS = 150
    private const val MAX_SECTIONS = 512

    /** The key offsets the mapped builds use, tried first ([settle]). */
    private val KEY_OFFSETS = listOf(0xAC, 0xB0, 0xB4, 0x44)

    /**
     * The config [rom] is read with, its globals where [globals] ([EngineSites]) found them; null when one it can't do
     * without is missing. The save key's place, the pocket count and the battle layout are the likeliest for the
     * version until [settle] has looked at the running game.
     */
    fun config(rom: Rom, globals: Map<String, Long>): NativeConfig? {
        fun at(name: String): Long = globals[name] ?: 0L
        // gBagPockets is the one the code names least reliably: [settle] finds it in RAM by its shape when it's missing.
        val core = listOf("playerParty", "playerPartyCount", "saveBlock1Ptr", "saveBlock2Ptr", "gMain", "mapHeader", "objectEvents",
            "battleMons", "battlerPositions", "battlersCount", "battleTypeFlags")
        if (core.any { at(it) == 0L }) return null
        return NativeConfig(
            playerParty = at("playerParty"), playerPartyCount = at("playerPartyCount"), battleMons = at("battleMons"),
            battlerPositions = at("battlerPositions"), battlersCount = at("battlersCount"), battleTypeFlags = at("battleTypeFlags"),
            gMain = at("gMain"), saveBlock1Ptr = at("saveBlock1Ptr"), saveBlock2Ptr = at("saveBlock2Ptr"),
            objectEvents = at("objectEvents"), mapHeader = at("mapHeader"), bagPockets = at("bagPockets"),
            // No bag or money until [settle] knows the key they're hidden with.
            bagPocketCount = 0, bagPocketOrder = EMERALD_BAG_POCKET_ORDER, encryptionKeyOff = 0xACL, moneyOff = -1L,
            saveBlock1PosOff = rom.saveBlock1PosOff,
            playerGenderOff = rom.playerGenderOff,
            enemyParty = at("enemyParty"), battlerPartyIndexes = at("battlerPartyIndexes"),
            battleMonLayout = battleLayouts(rom).first(),
            partyMonLayout = if (rom.major > 1 || rom.minor >= 17) EXPANSION_LONG_NAME_PARTY_MON else VANILLA_PARTY_MON,
            speciesMask = 0x7FF, moveMask = 0x7FF, ppMask = 0x7F, heldItemMask = 0x3FF,
            eggSpecies = rom.speciesCount,
            monIconTable = rom.speciesInfo + SPECIES_ICON, monIconStride = rom.speciesStride,
            monIconPaletteIndices = rom.speciesInfo + SPECIES_ICON_PAL, monPalIdxStride = rom.speciesStride, monPalIdxMask = 0x07,
            monIconPaletteTable = rom.monIconPalettes,
            itemIconTable = rom.items + ITEM_ICON, itemIconStride = rom.itemStride, itemPalCompressed = false,
            itemDescs = ItemDescTable(rom.items + ITEM_NAME, rom.itemStride, -8, count = rom.itemCount),
        )
    }

    /** The BattlePokemon layouts the mapped expansion builds have, the version's own first. */
    private fun battleLayouts(rom: Rom): List<BattleMonLayout> {
        val all = listOf(GEN3_EVOLVED_BATTLE_MON, WISHES_BATTLE_MON, TEAM_ROCKET_V3_BATTLE_MON, RECORDKEEPERS_BATTLE_MON, EXPANSION_BATTLE_MON)
        val own = when {
            rom.major > 1 || rom.minor >= 16 -> GEN3_EVOLVED_BATTLE_MON
            rom.minor == 15 -> WISHES_BATTLE_MON
            rom.minor >= 13 -> TEAM_ROCKET_V3_BATTLE_MON
            else -> EXPANSION_BATTLE_MON
        }
        return listOf(own) + (all - own)
    }

    /** What [settle] found: [cfg] to read with from now on, whether the bag and money are readable yet ([keyed]) and whether a battle was on. */
    class Settled(val cfg: NativeConfig, val keyed: Boolean, val battleSeen: Boolean)

    /**
     * [cfg] fitted to the running game (reads only): the bag and the money made readable ([keyBag]), and in a battle the
     * BattlePokemon size at which the second battler is a Pokémon too. Call it until [Settled.keyed], and once in a battle.
     */
    fun settle(reader: MemoryReader, rom: Rom, cfg: NativeConfig): Settled {
        var c = cfg
        val sb1 = u32le(reader.readCoreMemory(c.saveBlock1Ptr, 4), 0)
        val sb2 = u32le(reader.readCoreMemory(c.saveBlock2Ptr, 4), 0)
        if (!isEwram(sb1) || !isEwram(sb2)) return Settled(c, keyed = false, battleSeen = false)

        // The bag and the money show once the key hiding them is known, never before (a wrong key is wrong numbers).
        if (c.bagPocketCount == 0) keyBag(reader, rom, c, sb1, sb2)?.let { c = it }
        val keyed = c.bagPocketCount > 0

        // A battle: the layout whose second battler (the foe, one record on) is a Pokémon of this game.
        val battlers = reader.readCoreMemory(c.battlersCount, 1)[0].toInt() and 0xFF
        val inBattle = battlers in 2..4 && (reader.readCoreMemory(c.gMain + c.inBattleOff, 1)[0].toInt() and 2) != 0
        if (inBattle) {
            battleLayouts(rom).firstOrNull { l ->
                val b = reader.readCoreMemory(c.battleMons + l.size, l.size)
                val species = u16le(b, l.species) and l.speciesMask
                val hp = u16le(b, l.hp)
                species in 1 until rom.speciesCount && (b[l.level].toInt() and 0xFF) in 1..100 && u16le(b, l.maxHp) in 1..999 && hp <= u16le(b, l.maxHp)
            }?.let { c = c.copy(battleMonLayout = it) }
        }
        return Settled(c, keyed, inBattle)
    }

    /**
     * [c] with its bag and money readable, or null while the running game doesn't say how: gBagPockets (the code's, else
     * found by its shape), its pockets counted, and the key SaveBlock2 hides the quantities and the money with. The key
     * is the u32 that makes the money at most 999,999 and every held quantity 1 to 999: looked for where the mapped
     * builds keep it, then nowhere at all (a build that doesn't hide them: both already plausible), then anywhere in
     * SaveBlock2's first 0x200 bytes when every place that fits holds the same value. A real key is a random 32 bits, so
     * one with an empty upper half isn't taken for one. Nothing is settled from an empty bag and no money.
     */
    private fun keyBag(reader: MemoryReader, rom: Rom, c: NativeConfig, sb1: Long, sb2: Long): NativeConfig? {
        val table = c.bagPockets.takeIf { it != 0L } ?: findBagPockets(reader, sb1, 8) ?: findBagPockets(reader, sb1, 12) ?: return null
        val pockets = reader.readCoreMemory(table, MAX_POCKETS * 12)
        // The newer records, read 8 bytes apart, stop after the first.
        val stride = if (countPockets(pockets, 0, 8, sb1) < 5 && countPockets(pockets, 0, 12, sb1) >= 5) 12 else 8
        val count = countPockets(pockets, 0, stride, sb1)
        if (count == 0) return null
        val slots = ArrayList<Int>()
        for (p in 0 until count) {
            val cap = minOf(capacity(pockets, p * stride, p, stride), 64)
            val b = reader.readCoreMemory(u32le(pockets, p * stride), cap * 4)
            // Up to the first empty slot: the games keep a pocket packed, and a retail save loaded in a hack whose pocket
            // is longer leaves junk past its last item.
            for (i in 0 until cap) { if (u16le(b, i * 4) == 0) break; slots += u16le(b, i * 4 + 2) }
        }
        val money = u32le(reader.readCoreMemory(sb1 + rom.moneyOff, 4), 0)
        val block2 = reader.readCoreMemory(sb2, KEY_SEARCH)
        fun fits(key: Long) = (money xor key) <= 999_999L && slots.all { (it xor (key.toInt() and 0xFFFF)) in 1..999 }
        fun isKey(off: Int) = u32le(block2, off).let { (it ushr 16) != 0L && fits(it) }
        val keyOff: Long = KEY_OFFSETS.firstOrNull { isKey(it) }?.toLong()
            ?: (-1L).takeIf { fits(0) && (slots.isNotEmpty() || money != 0L) }
            ?: (0 until KEY_SEARCH - 3 step 4).filter { isKey(it) }.takeIf { all -> all.isNotEmpty() && all.all { u32le(block2, it) == u32le(block2, all[0]) } }?.first()?.toLong()
            ?: return null
        return c.copy(
            bagPockets = table, bagPocketCount = count, bagPocketStride = stride,
            // Past Emerald's five, a build's own pockets: under ITEMS until their kinds are known.
            bagPocketOrder = if (count == 5) EMERALD_BAG_POCKET_ORDER else List(count) { EMERALD_BAG_POCKET_ORDER.getOrElse(it) { POCKET_ITEMS } },
            encryptionKeyOff = keyOff, moneyOff = rom.moneyOff,
        )
    }

    /**
     * A pocket's record in gBagPockets: `{ ItemSlot *, u8 capacity }` 8 bytes apart, its slots in SaveBlock1; or from
     * expansion 1.18 12 bytes apart, with a second pointer in between, the first one's capacity as a u16 at +8 and at +10
     * both's together in the low 10 bits, the pocket's own number above; 1.18's first builds have that u16 at +4 of the
     * 8-byte record. A pocket can sit outside SaveBlock1 there (the TMs), so the numbers in order are what tells the table.
     */
    private fun isPocket(b: ByteArray, at: Int, index: Int, stride: Int, sb1: Long): Boolean {
        val slots = u32le(b, at)
        if (stride == 12 && (u16le(b, at + 10) ushr 10 != index || slots % 4 != 0L || !isEwram(slots))) return false
        val anywhere = index > 0 && (stride == 12 || numbered(b, at, index) && slots % 4 == 0L && isEwram(slots))
        return (slots in sb1 until sb1 + SAVE_BLOCK1_SPAN || anywhere) && capacity(b, at, index, stride) >= 1
    }

    /** An 8-byte record with its pocket's number over the capacity (the older ones' u8 has nothing there). */
    private fun numbered(b: ByteArray, at: Int, index: Int): Boolean = u16le(b, at + 4) ushr 10 == index

    private fun capacity(b: ByteArray, at: Int, index: Int, stride: Int): Int = when {
        stride != 8 -> u16le(b, at + 8) and 0x3FF
        numbered(b, at, index) -> u16le(b, at + 4) and 0x3FF
        else -> b[at + 4].toInt() and 0xFF
    }

    private fun countPockets(b: ByteArray, at: Int, stride: Int, sb1: Long): Int =
        (0 until MAX_POCKETS).takeWhile { at + (it + 1) * stride <= b.size && isPocket(b, at + it * stride, it, stride, sb1) }.size

    /**
     * gBagPockets in EWRAM, by its shape: five or more records in a row ([stride] bytes apart), the older ones' slots side
     * by side in SaveBlock1 without overlapping (the bag is one struct; the pockets' order in it isn't the table's).
     */
    private fun findBagPockets(reader: MemoryReader, sb1: Long, stride: Int): Long? {
        val ram = reader.readCoreMemory(0x02000000L, 0x40000)
        var at = 0
        while (at + 5 * stride <= ram.size) {
            val n = if (isPocket(ram, at, 0, stride, sb1)) countPockets(ram, at, stride, sb1) else 0
            if (n >= 5) {
                if (stride == 12 || (0 until n).all { numbered(ram, at + it * 8, it) }) return 0x02000000L + at
                val spans = (0 until n).map { u32le(ram, at + it * 8) to capacity(ram, at + it * 8, it, 8) * 4L }.sortedBy { it.first }
                val apart = spans.zipWithNext().all { (a, b) -> b.first >= a.first + a.second }
                if (apart && spans.last().first + spans.last().second - spans.first().first <= 0x1000) return 0x02000000L + at
            }
            at += 4
        }
        return null
    }

    private const val SAVE_BLOCK1_SPAN = 0x4000L
    private const val MAX_POCKETS = 10
    private const val KEY_SEARCH = 0x200

    private fun isEwram(p: Long) = p in 0x02000000L until 0x02040000L
}
