package com.pokedaisy.app.companion.data

/** One part of an original game's data: [size] bytes at [offset] with this CRC32. */
class RetailPart(val offset: Int, val size: Int, val crc: Long)

/** An original game ([code], [rev]) by its own data ([RETAIL_COPIES], from `scripts/gen_retail_copies.py`). */
class RetailCopy(val code: String, val rev: Int, val parts: List<RetailPart>)

/**
 * Copies of the original games as collections ship them, however they were repacked: saving patched, an intro added, the
 * music moved to the ROM's empty space. Their trainers and wild encounters are the original's, which every hack changes.
 * Only for what the library calls a game (its cover, the HACKS view): how one is read in game goes by [RetailDumps].
 */
object RetailCopies {
    /** Whether a ROM of this [code] / [rev] holds the original game's data; [readAt] gives bytes of the file. */
    fun matches(code: String?, rev: Int?, readAt: (offset: Long, len: Int) -> ByteArray?): Boolean {
        val copy = RETAIL_COPIES.firstOrNull { it.code == code && it.rev == rev } ?: return false
        return copy.parts.all { p -> readAt(p.offset.toLong(), p.size)?.let { it.size == p.size && crc32(it) == p.crc } == true }
    }

    /** A Game Boy cart with one of the main games' names in its header ([title], its first letters): only an unknown one of
     * those is a hack. Anything else (a spin-off, another maker's game) is just a Game Boy game. */
    fun isGameBoyMainGame(title: String): Boolean = GB_MAIN.any { title.startsWith(it) }

    private val GB_MAIN = listOf("POKEMON ", "POKEMON_", "PM_")
}
