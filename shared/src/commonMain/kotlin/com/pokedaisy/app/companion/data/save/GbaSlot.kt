package com.pokedaisy.app.companion.data.save

/**
 * GBA SLOT: a GBA game in the DS's Slot 2 while a Gen 4 game runs. The DS game reads its header for the dual-slot Pokémon
 * and its save for MIGRATE FROM ... in its main menu, which takes six Pokémon out of it.
 *
 * The core never touches the GBA game's file: it gets the bytes and hands back what the DS game wrote, once its own save is
 * on the disk (`nds/pk_nds_slot2.h`). [GbaSlotSave] decides what of that may go into the file; the host writes it as any
 * closed game's edit (a backup, the file still as it was, read back).
 */
object GbaSlot {
    /** The DS carts that look at the slot: Diamond, Pearl, Platinum, HeartGold, SoulSilver, by the code's first three letters. */
    private val DS_GAMES = setOf("ADA", "APA", "CPU", "IPK", "IPG")

    fun looksInSlot(dsCode: String?): Boolean = dsCode != null && dsCode.length == 4 && dsCode.take(3) in DS_GAMES

    /** The DS games only see a GBA game in their own language (main_menu.c, DetectInsertedGBACart). */
    fun sameLanguage(dsCode: String, gbaCode: String): Boolean = language(dsCode) == language(gbaCode)

    /** A code's last letter, the European English carts' P / O as the American ones' E. */
    private fun language(code: String): Char? = code.getOrNull(3)?.let { if (it == 'P' || it == 'O') 'E' else it }
}

/** What a host does for the game in the slot. Both calls are the emu thread's. */
interface GbaSlotHost {
    class Cart(val rom: ByteArray, val save: ByteArray)

    /** The game's ROM and its save's chip ([GbaSlotSave.chipOf]), or null to leave the slot empty. */
    fun open(): Cart?

    /** The DS game changed the save to [chip]: into its file by the save rules, and what the player is told. */
    fun store(chip: ByteArray): Stored

    class Stored(val ok: Boolean, val notice: String)
}

/** The slot's save between its file ([file], as last read or written) and the chip the DS game sees. */
class GbaSlotSave(file: ByteArray, private val format: Gen3SaveFormat, private val rules: Gen3Rules = format.rules) {
    var file: ByteArray = file
        private set

    /** The file's chip, or null when it isn't a sound save of this game: the DS game gets an erased one ([chipOf]). */
    val chip: ByteArray? = if (file.size >= CHIP && sound(file)) file.copyOf(CHIP) else null

    /** The file with the chip as the DS game left it, what emulators keep after it (the clock) as it was; null when that isn't
     * a sound save, or there was none to begin with: the file stays as it is. */
    fun updated(now: ByteArray): ByteArray? {
        if (chip == null || now.size < CHIP) return null
        val out = file.copyOf()
        now.copyInto(out, 0, 0, CHIP)
        return out.takeIf(::sound)
    }

    /** [bytes] reached the file. */
    fun stored(bytes: ByteArray) { file = bytes }

    private fun sound(bytes: ByteArray): Boolean = when (val parsed = Gen3SaveFile.parse(bytes, format, rules)) {
        is Gen3SaveFile.Parsed.Ok -> Gen3SaveData(parsed.save).mismatch() == null
        is Gen3SaveFile.Parsed.Failed -> false
    }

    companion object {
        /** The Gen 3 carts' flash: 128 KB. */
        const val CHIP = 0x20000

        /** What the core gets: [save]'s chip, or an erased one, as in a cart never saved on. Never none: without a chip the DS
         * games take the slot for empty, the wild Pokémon that only need the game included (checked on Diamond). */
        fun chipOf(save: GbaSlotSave?): ByteArray = save?.chip ?: ByteArray(CHIP) { 0xFF.toByte() }
    }
}
