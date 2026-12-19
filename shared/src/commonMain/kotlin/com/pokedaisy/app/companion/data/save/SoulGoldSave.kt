package com.pokedaisy.app.companion.data.save

/**
 * SoulGold's save (v1.1.4 / v1.2): vanilla's sectors and chunks, but its own records, mapped with the game's own GetMonData /
 * SetMonData called headless (docs/plans/save-editor-hacks.md's SoulGold part):
 * - A 76-byte box record: personality, OT id, a 12-letter nickname (0x08), language + hidden nature (0x14), flags (0x15),
 *   OT name (0x16), markings (0x1D), HP lost + the shiny flag (0x1E); Growth (0x20: species:11, held item:10 + ball:6,
 *   experience, two bytes of its own, PP Ups 0x2A, friendship 0x2B), Attacks (0x2C: move 4's bits 12-13 the ability number),
 *   EVs (0x38), Misc (0x44: Pokérus, met location, origins with the OT's gender at bit 11, the IV word); no ribbons, no
 *   checksum, unencrypted. A party record (96) adds status, level, mail, HP and stats after it.
 * - The PC block: 15 boxes of those from + 4, names + 0x859C, wallpapers + 0x8623, more data to + 0x87B8.
 * - The party: 6 records at SaveBlock1 + 0x238.
 *
 * The editor works on pokeemerald-expansion's packed record ([Gen3Rules.packedRecords], unencrypted: [Gen3Rules.plainRecords]):
 * [toVirtual] moves each field to where that record keeps it (the 11th letter above the experience, the 12th beside the ball,
 * the ability number in the ribbons word with SoulGold's two unknown Growth bytes), the party appended after SaveBlock1 as
 * 100-byte records, the PC as vanilla's with 15 boxes. [toReal] puts every byte back.
 */
object SoulGoldSave {
    /** The first of each pair of sectors a slot has past the slots (+ 0 for slot 0, + 1 for slot 1): 0x900 and 0x52C bytes of
     * other saved data, each stamped with its slot's counter (the game's own sector writer, 0x0822F92A in v1.1.4). */
    val SLOT_SECTORS = listOf(28, 30)
    const val BOXES = 15
    private const val SLOTS = Gen3SaveData.BOX_SLOTS
    const val RECORD = 76
    const val PARTY_RECORD = 96
    const val PARTY = 0x238
    const val REAL_SB1 = 4 * Gen3SaveFile.DATA
    const val REAL_STORAGE = 0x87B8
    private const val NAMES = 0x859C
    private const val WALLPAPERS = 0x8623
    const val VIRTUAL_PARTY = REAL_SB1
    const val VIRTUAL_SB1 = REAL_SB1 + 6 * Gen3SaveData.PARTY_MON_SIZE
    val VIRTUAL_STORAGE = Gen3SaveData.boxNamesOff(BOXES) + BOXES * Gen3SaveData.BOX_NAME_SIZE + BOXES

    /** SoulGold's real blocks as the editor's: SaveBlock1 with a 100-byte party after it, vanilla's PC with 15 boxes. */
    fun toVirtual(sb1: ByteArray, storage: ByteArray): Pair<ByteArray, ByteArray> {
        val v1 = sb1.copyOf(VIRTUAL_SB1)
        for (i in 0 until 6) {
            val party = partyToVirtual(sb1, PARTY + i * PARTY_RECORD)
            party.copyInto(v1, VIRTUAL_PARTY + i * Gen3SaveData.PARTY_MON_SIZE)
        }
        val vs = ByteArray(VIRTUAL_STORAGE)
        storage.copyInto(vs, 0, 0, 4)
        for (n in 0 until BOXES * SLOTS) boxToVirtual(storage, 4 + n * RECORD).copyInto(vs, 4 + n * Gen3BoxMon.SIZE)
        val names = Gen3SaveData.boxNamesOff(BOXES)
        storage.copyInto(vs, names, NAMES, NAMES + BOXES * Gen3SaveData.BOX_NAME_SIZE)
        storage.copyInto(vs, names + BOXES * Gen3SaveData.BOX_NAME_SIZE, WALLPAPERS, WALLPAPERS + BOXES)
        return v1 to vs
    }

    /** The editor's blocks back in SoulGold's shape; [oldStorage] keeps the PC block's bytes past the wallpapers. */
    fun toReal(v1: ByteArray, vs: ByteArray, oldStorage: ByteArray): Pair<ByteArray, ByteArray> {
        val sb1 = v1.copyOf(REAL_SB1)
        for (i in 0 until 6) partyToReal(v1, VIRTUAL_PARTY + i * Gen3SaveData.PARTY_MON_SIZE).copyInto(sb1, PARTY + i * PARTY_RECORD)
        val storage = oldStorage.copyOf()
        vs.copyInto(storage, 0, 0, 4)
        for (n in 0 until BOXES * SLOTS) boxToReal(vs, 4 + n * Gen3BoxMon.SIZE).copyInto(storage, 4 + n * RECORD)
        val names = Gen3SaveData.boxNamesOff(BOXES)
        vs.copyInto(storage, NAMES, names, names + BOXES * Gen3SaveData.BOX_NAME_SIZE)
        vs.copyInto(storage, WALLPAPERS, names + BOXES * Gen3SaveData.BOX_NAME_SIZE, names + BOXES * Gen3SaveData.BOX_NAME_SIZE + BOXES)
        return sb1 to storage
    }

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF

    fun boxToVirtual(s: ByteArray, o: Int): ByteArray {
        val v = ByteArray(Gen3BoxMon.SIZE)
        if ((0 until RECORD).all { s[o + it].toInt() == 0 }) return v
        s.copyInto(v, 0, o, o + 0x12)                      // personality, OT id, the first 10 letters
        v[0x12] = s[o + 0x14]; v[0x13] = s[o + 0x15]
        s.copyInto(v, 0x14, o + 0x16, o + 0x1E)            // OT name, markings
        s.copyInto(v, 0x1E, o + 0x1E, o + 0x20)            // HP lost, shiny flag
        val item = u16(s, o + 0x22)
        putU16(v, 0x20, u16(s, o + 0x20))
        putU16(v, 0x22, item and 0x3FF)
        putU32(v, 0x24, (u32(s, o + 0x24) and 0x1FFFFFL) or (u8(s, o + 0x12).toLong() shl 21))
        v[0x28] = s[o + 0x2A]; v[0x29] = s[o + 0x2B]
        putU16(v, 0x2A, (item ushr 10) or (u8(s, o + 0x13) shl 6))
        s.copyInto(v, 0x2C, o + 0x2C, o + 0x44)            // moves, PP, EVs, contest stats
        val ability = (u16(s, o + 0x32) ushr 12) and 3
        putU16(v, 0x32, u16(s, o + 0x32) and 0x3000.inv())
        v[0x44] = s[o + 0x44]; v[0x45] = s[o + 0x45]
        val origins = u16(s, o + 0x46)
        putU16(v, 0x46, (origins and 0x7FF) or (((origins ushr 11) and 1) shl 15) or (((origins ushr 12) and 0xF) shl 11))
        putU32(v, 0x48, u32(s, o + 0x48))
        putU32(v, 0x4C, (ability.toLong() shl 29) or u8(s, o + 0x28).toLong() or (u8(s, o + 0x29).toLong() shl 8))
        return v
    }

    fun boxToReal(v: ByteArray, o: Int): ByteArray {
        val s = ByteArray(RECORD)
        if ((0 until Gen3BoxMon.SIZE).all { v[o + it].toInt() == 0 }) return s
        v.copyInto(s, 0, o, o + 0x12)
        // The 11th / 12th letters: none past a name that ended sooner.
        val ended = (0 until 10).any { v[o + 8 + it].toInt() and 0xFF == 0xFF }
        val l11 = ((u32(v, o + 0x24) ushr 21) and 0xFF).toInt().let { if (ended) 0xFF else it }
        val l12 = ((u16(v, o + 0x2A) ushr 6) and 0xFF).let { if (ended || l11 == 0xFF) 0xFF else it }
        s[0x12] = l11.toByte(); s[0x13] = l12.toByte()
        s[0x14] = v[o + 0x12]; s[0x15] = v[o + 0x13]
        v.copyInto(s, 0x16, o + 0x14, o + 0x1C)
        v.copyInto(s, 0x1E, o + 0x1E, o + 0x20)
        putU16(s, 0x20, u16(v, o + 0x20))
        putU16(s, 0x22, (u16(v, o + 0x22) and 0x3FF) or ((u16(v, o + 0x2A) and 0x3F) shl 10))
        putU32(s, 0x24, u32(v, o + 0x24) and 0x1FFFFFL)
        val ribbons = u32(v, o + 0x4C)
        s[0x28] = (ribbons and 0xFF).toByte(); s[0x29] = ((ribbons ushr 8) and 0xFF).toByte()
        s[0x2A] = v[o + 0x28]; s[0x2B] = v[o + 0x29]
        v.copyInto(s, 0x2C, o + 0x2C, o + 0x44)
        putU16(s, 0x32, (u16(v, o + 0x32) and 0x3000.inv()) or (((ribbons ushr 29) and 3L).toInt() shl 12))
        s[0x44] = v[o + 0x44]; s[0x45] = v[o + 0x45]
        val origins = u16(v, o + 0x46)
        putU16(s, 0x46, (origins and 0x7FF) or (((origins ushr 15) and 1) shl 11) or (((origins ushr 11) and 0xF) shl 12))
        putU32(s, 0x48, u32(v, o + 0x48))
        return s
    }

    private fun partyToVirtual(sb1: ByteArray, o: Int): ByteArray {
        val v = ByteArray(Gen3SaveData.PARTY_MON_SIZE)
        boxToVirtual(sb1, o).copyInto(v)
        sb1.copyInto(v, Gen3BoxMon.SIZE, o + RECORD, o + PARTY_RECORD)
        return v
    }

    private fun partyToReal(v1: ByteArray, o: Int): ByteArray {
        val s = ByteArray(PARTY_RECORD)
        boxToReal(v1, o).copyInto(s)
        v1.copyInto(s, RECORD, o + Gen3BoxMon.SIZE, o + Gen3SaveData.PARTY_MON_SIZE)
        return s
    }
}
