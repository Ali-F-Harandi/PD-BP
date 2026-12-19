package com.pokedaisy.app.n3ds

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What each item does, from the cart's own item records (one file an item, 36 bytes, eight archives after the moves' in
 * every game: X `a/2/2/0`, Omega Ruby `a/1/9/7`, Sun `a/0/1/9`), so a hack's changes and Sun's smaller heals are the
 * game's, never a list of ours. The bytes: +8 a u16 with the bag pocket in bits 7 to 10, +0xA the field's use (0 = none),
 * +0xE its second nibble set on what never runs out (the flutes), +0x10 the statuses it cures (sleep 1, poison 2, burn
 * 4, freeze 8, paralysis 0x10, confusion 0x20), +0x11 1 = a revive (other bits: Rare Candy, stones, Sacred Ash), +0x14
 * PP Up / Max, +0x15 / +0x16 flags (1 PP of one move, 2 of every move, 4 HP, the rest EVs and friendship), +0x1D the HP
 * (255 all, 254 half, 253 a quarter), +0x1E the PP (127 all). Read off the five carts' tables side by side, 2026-12-15.
 */
object Gen6Items {
    class Item(
        /** The cart's pocket: [ITEMS], [MEDICINE], TMs 2, [BERRIES], key items 4, past that Z-Crystals and the like. */
        val pocket: Int,
        val cures: Int = 0,
        val revives: Boolean = false,
        val hp: Int = 0,
        val pp: Int = 0,
        val everyMove: Boolean = false,
        /** USE works from the companion: HP, a revive, a status or PP, and nothing else (no EVs, friendship, level). */
        val usable: Boolean = false,
    ) {
        val picksMove: Boolean get() = usable && pp != 0 && !everyMove
    }

    const val ITEMS = 0
    const val MEDICINE = 1
    const val BERRIES = 3

    const val SLEEP = 0x01
    const val POISON = 0x02
    const val BURN = 0x04
    const val FREEZE = 0x08
    const val PARALYSIS = 0x10
    /** The statuses that last outside a battle. */
    private const val LASTING = 0x1F

    const val HP_ALL = 255
    const val HP_HALF = 254
    const val HP_QUARTER = 253
    const val PP_ALL = 127

    private const val RECORD = 36

    fun parse(f: ByteArray): Item {
        if (f.size < RECORD) return Item(-1)
        fun u8(o: Int) = f[o].toInt() and 0xFF
        val pocket = (ByteBuffer.wrap(f).order(ByteOrder.LITTLE_ENDIAN).getShort(8).toInt() ushr 7) and 15
        if (pocket != MEDICINE && pocket != BERRIES) return Item(pocket)
        val cures = u8(0x10) and LASTING
        val revives = u8(0x11) == 1
        val one = u8(0x15) and 1 != 0
        val every = u8(0x15) and 2 != 0
        val hp = if (revives || u8(0x15) and 4 != 0) u8(0x1D) else 0
        val pp = if (one || every) u8(0x1E) else 0
        // Anything past those (a stat's EVs, friendship, PP Up, a level) is the game's own screen's to do.
        val plain = u8(0x11) in 0..1 && u8(0x12) == 0 && u8(0x13) == 0 && u8(0x14) and 0xF0 == 0 && u8(0x15) and 0xF8 == 0 && u8(0x16) == 0 &&
            (0x1F..0x21).all { u8(it) == 0 }
        val usable = u8(0xA) != 0 && u8(0xE) and 0xF0 == 0 && plain && (cures != 0 || revives || hp != 0 || pp != 0)
        return Item(pocket, cures, revives, hp, pp, every, usable)
    }

    private val cache = HashMap<String, List<Item>>()

    fun load(cart: File, layout: N3dsLayout): List<Item>? = synchronized(cache) {
        val key = "${cart.absolutePath}:${cart.length()}"
        cache[key] ?: runCatching {
            RomFs(cart).use { fs -> fs.read(layout.itemPath)?.let { Gen6Text.garcFiles(it) }?.map(::parse) }
                // The same shape everywhere: the first medicine heals 20 and nothing else.
                ?.takeIf { it.size > 700 && it[17].let { i -> i.usable && i.hp == 20 && i.cures == 0 } }
        }.getOrNull()?.also { cache[key] = it }
    }
}
