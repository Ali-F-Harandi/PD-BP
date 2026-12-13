package com.pokedaisy.app.companion.data.save

/**
 * Complete Fire Red Upgrade's save (Unbound, Radical Red), as its src/save.c and src/pokemon_storage_system.c write it and
 * as two saves made in the games headless show it (every place below compared with the game's RAM byte for byte):
 *
 * - Sectors as FireRed's, but each chunk 0xFF0 bytes: SaveBlock2 (0xF24) in id 0, SaveBlock1 (0x3D68) in ids 1-4, the
 *   PC (0x83D0) in ids 5-13; the checksum over each chunk's own size; the footer where FireRed's is.
 * - The "parasite" (RAM 0x0203B174, 0xEC4 bytes, no checksum) in the tails of ids 0, 4 and 13, after their chunks.
 * - Sectors 30 and 31 (RAM 0x0203C038, 0xFF0 each, no footer): outside both slots, written over on every save.
 * - The PC: 25 boxes of 58-byte CompressedPokemon (plaintext; no PP, contest stats or ribbons): boxes 1-19 in the PC
 *   block, 20-22 in sectors 30 / 31 (+0xB0C), 23-24 in SaveBlock1 (+0x1F08), 25 in SaveBlock2 (+0xB0). Box names at the
 *   PC block's + 0x8344 (boxes 15-25 counting back from + 0x833B), wallpapers at + 0x83C2 (15-25 at + 0x8128).
 * - The bag in the parasite (Items, + 0x9AC) and sectors 30 / 31 (Key Items + 0x1F0, Balls + 0x31C, TMs + 0x3E4, Berries
 *   + 0x5E4); the Pokédex's bits in SaveBlock1 (+ 0x310 seen, then caught); the encryption key is 0.
 *
 * The editor works on the shape it knows ([toVirtual]): the PC as vanilla's storage with 25 boxes of 80-byte records
 * (CreateBoxMonFromCompressedMon's: the PP worked out from the moves and PP Ups), SaveBlock1 with the parasite and sectors
 * 30 / 31 after it. [toReal] packs it back (CreateCompressedMonFromBoxMon's: PP, contest stats and ribbons dropped, as
 * the game drops them).
 */
object CfruSave {
    const val SB2 = 0xF24
    const val SB1 = 0x3D68
    const val STORAGE = 0x83D0
    const val CHUNK = 0xFF0
    const val PARASITE = 0xEC4
    const val EXTRA = 2 * CHUNK
    /** The sector tails the parasite fills, in order: (sector id, offset, length). */
    val TAILS = listOf(Triple(0, SB2, 0xCC), Triple(4, SB1 - 3 * CHUNK, 0x258), Triple(13, STORAGE - 8 * CHUNK, 0xBA0))
    const val EXTRA_SECTOR = 30

    const val BOXES = 25
    const val RECORD = 58
    private const val SLOTS = Gen3SaveData.BOX_SLOTS

    /** Where the parasite and sectors 30 / 31 sit in the editor's SaveBlock1. */
    const val PARASITE_AT = SB1
    const val EXTRA_AT = SB1 + PARASITE
    const val VIRTUAL_SB1 = SB1 + PARASITE + EXTRA
    val VIRTUAL_STORAGE = Gen3SaveData.boxNamesOff(BOXES) + BOXES * Gen3SaveData.BOX_NAME_SIZE + BOXES

    private enum class Region { STORAGE, EXTRA, SB1, SB2 }
    private class Place(val region: Region, val off: Int)

    private fun recordPlace(box: Int, slot: Int): Place = when {
        box < 19 -> Place(Region.STORAGE, 4 + (box * SLOTS + slot) * RECORD)
        box < 22 -> Place(Region.EXTRA, 0xB0C + ((box - 19) * SLOTS + slot) * RECORD)
        box < 24 -> Place(Region.SB1, 0x1F08 + ((box - 22) * SLOTS + slot) * RECORD)
        else -> Place(Region.SB2, 0xB0 + slot * RECORD)
    }
    private fun nameOff(box: Int) = if (box < 14) 0x8344 + box * 9 else 0x8344 - (box - 13) * 9
    private fun wallpaperOff(box: Int) = if (box < 14) 0x83C2 + box else 0x8128 + (box - 14)

    class Real(val sb2: ByteArray, val sb1: ByteArray, val storage: ByteArray, val parasite: ByteArray, val extra: ByteArray)
    class Virtual(val sb2: ByteArray, val sb1: ByteArray, val storage: ByteArray)

    /** A [lite] save (Gaia's): CFRU's chunks and parasite, but no sectors 30 / 31 and vanilla's PC as it is. */
    fun toVirtual(r: Real, rules: Gen3Rules, lite: Boolean): Virtual =
        if (lite) Virtual(r.sb2.copyOf(), r.sb1 + r.parasite, r.storage.copyOf()) else toVirtual(r, rules)

    fun toReal(v: Virtual, old: Real, rules: Gen3Rules, lite: Boolean): Real =
        if (lite) Real(v.sb2.copyOf(), v.sb1.copyOfRange(0, SB1), v.storage.copyOf(), v.sb1.copyOfRange(PARASITE_AT, PARASITE_AT + PARASITE), ByteArray(0))
        else toReal(v, old, rules)

    fun toVirtual(r: Real, rules: Gen3Rules): Virtual {
        fun region(p: Place) = when (p.region) { Region.STORAGE -> r.storage; Region.EXTRA -> r.extra; Region.SB1 -> r.sb1; Region.SB2 -> r.sb2 }
        val storage = ByteArray(VIRTUAL_STORAGE)
        r.storage.copyInto(storage, 0, 0, 4)
        for (box in 0 until BOXES) for (slot in 0 until SLOTS) {
            val p = recordPlace(box, slot)
            Gen3BoxMon.fromCompressed(region(p), p.off, rules).copyInto(storage, Gen3SaveData.recordOff(BoxSlot(box, slot)))
            r.storage.copyInto(storage, Gen3SaveData.boxNamesOff(BOXES) + box * 9, nameOff(box), nameOff(box) + 9)
            storage[Gen3SaveData.boxNamesOff(BOXES) + BOXES * 9 + box] = r.storage[wallpaperOff(box)]
        }
        // The boxes kept in SaveBlock2 / SaveBlock1 / sectors 30 and 31 are the PC's: blanked in the editor's blocks (the
        // PC above holds them), so a Pokémon moved into one leaves those blocks as they were.
        val sb2 = r.sb2.copyOf()
        val sb1 = r.sb1 + r.parasite + r.extra
        for (box in 19 until BOXES) {
            val p = recordPlace(box, 0)
            val n = SLOTS * RECORD
            when (p.region) {
                Region.EXTRA -> sb1.fill(0, EXTRA_AT + p.off, EXTRA_AT + p.off + n)
                Region.SB1 -> sb1.fill(0, p.off, p.off + n)
                Region.SB2 -> sb2.fill(0, p.off, p.off + n)
                Region.STORAGE -> {}
            }
        }
        return Virtual(sb2, sb1, storage)
    }

    /** The editor's blocks back in CFRU's places; [old] gives everything the editor doesn't hold (the PC block's other
     * bytes). Throws on a record that can't be packed. */
    fun toReal(v: Virtual, old: Real, rules: Gen3Rules): Real {
        val sb2 = v.sb2.copyOf()
        val sb1 = v.sb1.copyOfRange(0, SB1)
        val parasite = v.sb1.copyOfRange(PARASITE_AT, PARASITE_AT + PARASITE)
        val extra = v.sb1.copyOfRange(EXTRA_AT, EXTRA_AT + EXTRA)
        val storage = old.storage.copyOf()
        v.storage.copyInto(storage, 0, 0, 4)
        fun region(p: Place) = when (p.region) { Region.STORAGE -> storage; Region.EXTRA -> extra; Region.SB1 -> sb1; Region.SB2 -> sb2 }
        for (box in 0 until BOXES) for (slot in 0 until SLOTS) {
            val p = recordPlace(box, slot)
            val at = Gen3SaveData.recordOff(BoxSlot(box, slot))
            Gen3BoxMon.toCompressed(v.storage.copyOfRange(at, at + Gen3BoxMon.SIZE), rules).copyInto(region(p), p.off)
            v.storage.copyInto(storage, nameOff(box), Gen3SaveData.boxNamesOff(BOXES) + box * 9, Gen3SaveData.boxNamesOff(BOXES) + box * 9 + 9)
            storage[wallpaperOff(box)] = v.storage[Gen3SaveData.boxNamesOff(BOXES) + BOXES * 9 + box]
        }
        return Real(sb2, sb1, storage, parasite, extra)
    }
}
