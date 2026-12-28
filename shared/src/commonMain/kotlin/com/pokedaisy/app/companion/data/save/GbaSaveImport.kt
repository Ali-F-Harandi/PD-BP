package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.TelemetrySampler

/**
 * Another emulator's save file for a GBA game, made into the plain one the cores read: what LOAD SAVE writes.
 * The computers' IMPORT SAVE does the same in C (3ds/core/pd_save_import.c, which has the file shapes and the why): keep
 * them in step, GbaSaveImportTest runs both over the same saves.
 *
 * The save memory is the same everywhere, the file around it isn't (a header before it, a clock or a checksum behind it, or
 * half of it missing), so it's found by the signature the game itself ends every 4 KB sector with.
 */
object GbaSaveImport {
    /** [bytes]: the plain save. [half]: the file ended before the game's other slot, so a newer save may have been there. */
    class Save(val bytes: ByteArray, val half: Boolean = false)

    const val FLASH = 0x20000
    private const val SECTORS = FLASH / Gen3SaveFile.SECTOR
    /** Of a slot's 14 sectors, how many say a slot is there where the ROM's own layout isn't known: some hacks write 12 or 13. */
    private const val SLOT_ENOUGH = 10
    private const val CLOCK = 16

    private val SIGNATURES = setOf(Gen3SaveFile.SIGNATURE, Gen3SaveFormat.UNBOUND.signature, Gen3SaveFormat.GS_CHRONICLES.signature)

    /** [file] for [rom], or null when it isn't a save of that game. A game of another console: the file as it is. */
    fun forRom(rom: RomIdentityReader, file: ByteArray): Save? {
        if (rom.isGameBoy() || rom.isNds()) return Save(file)
        val code = rom.gameCode().orEmpty()
        // The hash is a whole-ROM read, and only the five games' codes ask for it.
        return read(file, code, retail = signsItsSaves(code) && rom.sha1() in TelemetrySampler.RETAIL_SHA1S)
    }

    /** [code]: the ROM header's. [retail]: known as one of the original games, so its save has to read as theirs. */
    fun read(file: ByteArray, code: String, retail: Boolean): Save? {
        val (start, count) = memoryStart(file)
        if (if (count > 0) neverSigns(code) else retail && signsItsSaves(code)) return null
        if (count == 0) return unsigned(file)
        val have = file.size - start
        if (have < FLASH / 2) return null
        // More signed sectors past the flash: a dump of several saves, and nothing says which one is meant.
        for (at in start + FLASH..file.size - Gen3SaveFile.SECTOR step Gen3SaveFile.SECTOR) if (signedAt(file, at)) return null
        val took = if (have >= FLASH) FLASH else have / Gen3SaveFile.SECTOR * Gen3SaveFile.SECTOR
        val out = ByteArray(FLASH) { 0xFF.toByte() } // erased flash, where the file has none
        file.copyInto(out, 0, start, start + took)
        val format = if (retail) Gen3SaveFormat.forGameCode(code) else null
        // A hack's own file as this app and mGBA write it goes in as it always has, whatever its save looks like.
        val plain = start == 0 && (file.size == FLASH || file.size == FLASH + CLOCK)
        if (if (format != null) !readsAs(out, format) else !slotThere(out) && (retail || !plain)) return null
        return Save(if (plain) file else out, half = took < Gen3SaveFile.MIN_SIZE)
    }

    private fun signedAt(b: ByteArray, sector: Int) =
        sector + Gen3SaveFile.SECTOR <= b.size && u32(b, sector + Gen3SaveFile.SIGNATURE_OFF) in SIGNATURES

    /** Where the save memory starts and how many of its sectors are signed: the header before it is shorter than a sector, so
     * any signature's place says how long it is. The most signed wins (the same four bytes can be anywhere by chance). */
    private fun memoryStart(b: ByteArray): Pair<Int, Int> {
        val counts = IntArray(Gen3SaveFile.SECTOR)
        for (at in 0 until minOf(b.size - Gen3SaveFile.SECTOR + 1, FLASH)) {
            val sign = at + Gen3SaveFile.SIGNATURE_OFF
            // The first byte before the word: this runs at each of the memory's bytes.
            if (b[sign] in FIRST_BYTES && u32(b, sign) in SIGNATURES) counts[at % Gen3SaveFile.SECTOR]++
        }
        val best = counts.indices.maxBy { counts[it] }
        return (if (counts[best] == 0) 0 else best) to counts[best]
    }

    private val FIRST_BYTES = SIGNATURES.map { it.toByte() }.toSet()

    /** A slot whose sectors carry [SLOT_ENOUGH] different ids. */
    private fun slotThere(flash: ByteArray) = (0..1).any { slot ->
        (0 until Gen3SaveFile.SECTORS_PER_SLOT).map { (slot * Gen3SaveFile.SECTORS_PER_SLOT + it) * Gen3SaveFile.SECTOR }
            .filter { signedAt(flash, it) }.map { u16(flash, it + Gen3SaveFile.ID_OFF) }
            .filter { it < Gen3SaveFile.SECTORS_PER_SLOT }.distinct().size >= SLOT_ENOUGH
    }

    private fun readsAs(flash: ByteArray, format: Gen3SaveFormat): Boolean {
        val save = (Gen3SaveFile.parse(flash, format) as? Gen3SaveFile.Parsed.Ok)?.save ?: return false
        return kindIs(save) && pokemonRead(Gen3SaveData(save))
    }

    /** The three kinds' saves pass each other's checksums, so what only one of them writes tells them apart (the C has more):
     * the word at 0xAC, what is past Ruby / Sapphire's shorter block, and Emerald's money under its key. */
    private fun kindIs(save: Gen3SaveFile): Boolean {
        val sector = (save.slot * Gen3SaveFile.SECTORS_PER_SLOT + save.rotation) * Gen3SaveFile.SECTOR
        val word = u32(save.raw, sector + 0xAC)
        val money = u32(save.saveBlock1, save.format.moneyOff)
        val past = (0x890 until 0xF2C).any { save.raw[sector + it] != 0.toByte() }
        return when (save.format) {
            Gen3SaveFormat.FIRERED_LEAFGREEN -> word == 1L
            Gen3SaveFormat.RUBY_SAPPHIRE -> word != 1L && !past && money <= MAX_MONEY
            else -> word != 1L && money xor word <= MAX_MONEY && (past || money > MAX_MONEY)
        }
    }

    private const val MAX_MONEY = 999_999L

    /** Whether the party and the PC read as an original game's. Milder than [Gen3SaveData.mismatch], which guards edits: a
     * player's own Bad Egg is no reason to turn the save away, a hack's layout (noise everywhere) is. */
    private fun pokemonRead(data: Gen3SaveData): Boolean {
        fun good(m: Gen3BoxMon) = m.checksumOk && m.species in 1..data.rules.eggSpecies
        if (data.partyCount > Gen3SaveData.PARTY_SIZE) return false
        if (data.partyCount > 0 && data.party.none { good(it.mon) }) return false
        val stored = data.boxes.flatMap { it.mons }.filter { !it.isEmpty }
        return stored.size < 4 || stored.count(::good) * 2 >= stored.size
    }

    /** The five games' engine, a hack's under their codes too: their saves are signed. */
    private fun signsItsSaves(code: String) = code.take(3) in setOf("AXV", "AXP", "BPE", "BPR", "BPG")

    /** Mystery Dungeon and Pinball, whose saves never are. */
    private fun neverSigns(code: String) = code.take(3) in setOf("B24", "BPP")

    /** A save with no signature (another kind of game, a hack with one of its own): nothing in it says whose it is, so only a
     * whole save memory passes, by its size, with a clock behind it at most. */
    private fun unsigned(file: ByteArray): Save? {
        val size = listOf(0x200, 0x2000, 0x8000, 0x10000, FLASH)
            .firstOrNull { file.size == it || file.size == it + CLOCK || (it >= 0x8000 && file.size == it + 48) } ?: return null
        if ((1 until size).all { file[it] == file[0] }) return null // blank
        return Save(if (file.size == size + CLOCK) file else file.copyOf(size))
    }
}
