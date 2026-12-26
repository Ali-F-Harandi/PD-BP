package com.pokedaisy.app.companion.data

import okio.Path

/**
 * The Gen 3 balls as the battle throws them, rebuilt from the player's ROM for the games with no item icons (Ruby,
 * Sapphire and the hacks on them, Royal Sapphire's): the HUD's ball counts drew every kind as the same red and
 * white ball there. The ball sprite sheets' table (gBallSpriteSheets: 12 x {LZ77 tiles, u16 size 384, u16 tag
 * 55000 + i}) is followed by its palettes' (gBallSpritePalettes: 12 x {LZ77 palette, u16 tag 55000 + i}), found by
 * that shape anywhere in the ROM; frame 0 of each sheet (16x16, the closed ball) is written as `balls3/<item>.png`.
 */
object Gen3BallArt {
    const val DIR = "balls3"

    /** The sheets' order (POKE, GREAT, SAFARI, ULTRA, MASTER, NET, DIVE, NEST, REPEAT, TIMER, LUXURY, PREMIER) as item ids. */
    private val ITEM_OF_SHEET = intArrayOf(4, 3, 5, 2, 1, 6, 7, 8, 9, 10, 11, 12)

    private const val TAG = 55000
    private const val SHEET_SIZE = 384

    /** Every file [extractTo] can write. */
    val OUTPUTS: List<String> = ITEM_OF_SHEET.sorted().map { path(it) }

    private fun path(itemId: Int) = "$DIR/$itemId.png"

    /** The picture of ball [itemId] where the running game has no item icons of its own, else null. */
    fun ballAsset(itemId: Int): String? =
        if (activeItemSpriteDir == null && !activeGame.isGameBoyGame && !activeGame.isDsGame && !activeGame.isPmd && !activeGame.isConquest && itemId in 1..12) path(itemId)
        else null

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    /** The table's offset in [rom], else -1. */
    fun findTable(rom: ByteArray): Int {
        var o = 0
        val end = rom.size - 12 * 16
        while (o < end) {
            if (u16(rom, o + 6) == TAG && u16(rom, o + 4) == SHEET_SIZE && fits(rom, o)) return o
            o += 4
        }
        return -1
    }

    private fun fits(rom: ByteArray, t: Int): Boolean = (0 until 12).all { i ->
        val sheet = Gfx.u32(rom, t + 8 * i)
        val pal = Gfx.u32(rom, t + 96 + 8 * i)
        u16(rom, t + 8 * i + 4) == SHEET_SIZE && u16(rom, t + 8 * i + 6) == TAG + i &&
            u16(rom, t + 96 + 8 * i + 4) == TAG + i && lzAt(rom, sheet) && lzAt(rom, pal)
    }

    private fun lzAt(rom: ByteArray, ptr: Long): Boolean {
        if (!Gfx.inRom(ptr)) return false
        val o = (ptr - 0x08000000L).toInt()
        return o + 4 < rom.size && rom[o].toInt() and 0xFF == 0x10
    }

    private fun lz(rom: ByteArray, ptr: Long): ByteArray? = runCatching {
        val o = (ptr - 0x08000000L).toInt()
        Gfx.lz77(rom.copyOfRange(o, minOf(rom.size, o + 0x1000)))
    }.getOrNull()

    /** The 12 balls' pictures in [rom] by item id (empty if it has no such table). */
    fun images(rom: ByteArray): Map<Int, RomArt.Image> {
        val t = findTable(rom)
        if (t < 0) return emptyMap()
        return (0 until 12).mapNotNull { i ->
            val tiles = lz(rom, Gfx.u32(rom, t + 8 * i)) ?: return@mapNotNull null
            val pal = lz(rom, Gfx.u32(rom, t + 96 + 8 * i)) ?: return@mapNotNull null
            if (tiles.size < 128 || pal.size < 32) return@mapNotNull null
            ITEM_OF_SHEET[i] to Gfx.decode4bpp(tiles, 0, pal, 0, 2, 2)
        }.toMap()
    }

    /** Writes the balls [dir] doesn't have yet; returns their paths. */
    fun extractTo(rom: ByteArray, dir: Path): List<String> {
        if (OUTPUTS.all { (dir / it).isFile }) return emptyList()
        return images(rom).mapNotNull { (id, img) ->
            val p = path(id)
            if ((dir / p).isFile) null else { (dir / p).writeAtomically(img.png()); p }
        }
    }
}
