package com.pokedaisy.app.companion.data

/**
 * The item balls and hidden items a map's events hold, read from the ROM ([AreaMapTables.itemBallScript],
 * [AreaMapTables.hiddenFlagBase], [AreaMapTables.hiddenIdWide], [AreaMapTables.hiddenPacked], [AreaMapTables.groundBalls]). A marker in the wrong
 * place is worse than none, so anything that doesn't read as one is skipped: a bad pointer or a cell outside the map. A
 * count past the caps ([AreaMap.MAX_OBJECTS], [AreaMap.MAX_BG_EVENTS]) is cut to them, so the events past the cap are not read.
 */
object AreaMarkers {
    enum class Kind { BALL, HIDDEN }

    /** A thing to pick up at ([x], [y]) of the map: [item] id, and the event [flag] the game sets once it's taken (0 = unknown). */
    data class Marker(val kind: Kind, val x: Int, val y: Int, val item: Int, val flag: Int)

    private const val OBJECT_SIZE = 24
    private const val BG_SIZE = 12
    private const val BG_HIDDEN_ITEM = 7
    private const val BG_LAST_SIGN = 4
    private const val CLASSIC_SCRIPT = 12
    private const val GROUND_SCRIPT = 40

    /** The balls then the hidden items of map [id], or an empty list when its events don't read as sane. */
    fun read(t: AreaMapTables, id: AreaMap.MapId, read: (Long, Int) -> ByteArray): List<Marker> = runCatching {
        val info = AreaMap.info(t, id, read) ?: return emptyList()
        val events = AreaMap.u32(read(info.header + 4, 4), 0)
        if (!AreaMap.inRom(events)) return emptyList()
        val eb = read(events, 0x14)
        val out = mutableListOf<Marker>()
        out += balls(t, info, read, eb)
        if (t.groundBalls) out += groundBalls(info, read, eb)
        out += hidden(t, info, read, eb)
        out
    }.getOrDefault(emptyList())

    /** Whether the save has taken [m]: its flag is set. A marker without a flag, or no save yet, is never taken. */
    fun collected(m: Marker, progress: SaveProgress?): Boolean = m.flag != 0 && progress?.flag(m.flag) == true

    /** Whether one of [markers] is still there by the save: it has a flag and the flag isn't set. No save yet, or only
     * markers without a flag (never greyed), is none: they'd hold a room on its AREA map for good. */
    fun anyLeft(markers: List<Marker>, progress: SaveProgress?): Boolean =
        progress != null && markers.any { it.flag != 0 && !progress.flag(it.flag) }

    /**
     * The marker nearest to the point ([tileX], [tileY]) within [radius] tiles, or null. The point is in tiles from the
     * map's corner (so tile (x, y) spans x..x+1 and its middle is x + 0.5); a marker sits in the middle of its tile.
     */
    fun hit(markers: List<Marker>, tileX: Float, tileY: Float, radius: Float = 0.75f): Marker? {
        var best: Marker? = null
        var bestD = radius * radius
        for (m in markers) {
            val dx = m.x + 0.5f - tileX
            val dy = m.y + 0.5f - tileY
            val d = dx * dx + dy * dy
            if (d <= bestD) { best = m; bestD = d }
        }
        return best
    }

    private fun balls(t: AreaMapTables, info: AreaMap.MapInfo, read: (Long, Int) -> ByteArray, eb: ByteArray): List<Marker> {
        val n = minOf(eb[0].toInt() and 0xFF, AreaMap.MAX_OBJECTS)
        val list = AreaMap.u32(eb, 4)
        if (n == 0 || !AreaMap.inRom(list)) return emptyList()
        val ob = runCatching { read(list, OBJECT_SIZE * n) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Marker>()
        for (i in 0 until n) {
            val o = i * OBJECT_SIZE
            val x = s16(ob, o + 4)
            val y = s16(ob, o + 6)
            if (x !in 0 until info.width || y !in 0 until info.height) continue
            val script = AreaMap.u32(ob, o + 0x10)
            val flag = u16(ob, o + 0x14)
            if (t.itemBallScript != 0L && script == t.itemBallScript) {
                // The shared ball script: the item sits in the trainer-range word. A berry tree shares a script too, but
                // has no flag.
                val item = u16(ob, o + 0xE)
                if (flag != 0 && item != 0) out += Marker(Kind.BALL, x, y, item, flag)
                continue
            }
            val item = classicItem(read, script) ?: continue
            out += Marker(Kind.BALL, x, y, item, flag)
        }
        return out
    }

    /** The item of a classic ball script (`setvar 0x8000 item; setvar 0x8001 qty; callstd 1`), or null for any other script. */
    private fun classicItem(read: (Long, Int) -> ByteArray, script: Long): Int? {
        if (!AreaMap.inRom(script)) return null
        val s = runCatching { read(script, CLASSIC_SCRIPT) }.getOrNull()?.takeIf { it.size >= CLASSIC_SCRIPT } ?: return null
        fun at(i: Int) = s[i].toInt() and 0xFF
        val ok = at(0) == 0x1A && at(1) == 0x00 && at(2) == 0x80 && at(5) == 0x1A && at(6) == 0x01 && at(7) == 0x80 &&
            at(10) == 0x09 && at(11) == 0x01
        return if (ok) u16(s, 3).takeIf { it != 0 } else null
    }

    /** The balls painted into the map: background events (signs, kinds 0-4) whose script gives an item once ([groundItem]). */
    private fun groundBalls(info: AreaMap.MapInfo, read: (Long, Int) -> ByteArray, eb: ByteArray): List<Marker> {
        val n = minOf(eb[3].toInt() and 0xFF, AreaMap.MAX_BG_EVENTS)
        val list = AreaMap.u32(eb, 0x10)
        if (n == 0 || !AreaMap.inRom(list)) return emptyList()
        val bb = runCatching { read(list, BG_SIZE * n) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Marker>()
        for (i in 0 until n) {
            val o = i * BG_SIZE
            if ((bb[o + 5].toInt() and 0xFF) > BG_LAST_SIGN) continue
            val x = s16(bb, o)
            val y = s16(bb, o + 2)
            if (x !in 0 until info.width || y !in 0 until info.height) continue
            val (item, flag) = groundItem(read, AreaMap.u32(bb, o + 8)) ?: continue
            out += Marker(Kind.BALL, x, y, item, flag)
        }
        return out
    }

    /**
     * The item and flag of a script that gives an item once, or null for any other: `lock`s, `checkflag flag; goto_if_eq`
     * (already taken), `setvar 0x8000 item; setvar 0x8001 qty; callstd 0 / 1`, a `compare var, 0; goto_if_eq` (no room) in some,
     * then `setflag` of that same flag.
     */
    private fun groundItem(read: (Long, Int) -> ByteArray, script: Long): Pair<Int, Int>? {
        if (!AreaMap.inRom(script)) return null
        val s = runCatching { read(script, GROUND_SCRIPT) }.getOrNull()?.takeIf { it.size >= GROUND_SCRIPT } ?: return null
        fun at(i: Int) = s[i].toInt() and 0xFF
        var p = 0
        while (p < 2 && (at(p) == 0x69 || at(p) == 0x6A || at(p) == 0x5A)) p++
        if (at(p) != 0x2B || at(p + 3) != 0x06 || at(p + 4) != 0x01) return null
        val flag = u16(s, p + 1)
        p += 9
        if (at(p) != 0x1A || u16(s, p + 1) != 0x8000 || at(p + 5) != 0x1A || u16(s, p + 6) != 0x8001) return null
        val item = u16(s, p + 3)
        p += 10
        if (at(p) != 0x09 || at(p + 1) > 1) return null
        p += 2
        if (at(p) == 0x21 && u16(s, p + 3) == 0 && at(p + 5) == 0x06 && at(p + 6) == 0x01) p += 11
        if (at(p) != 0x29 || u16(s, p + 1) != flag || flag == 0 || item == 0) return null
        return item to flag
    }

    private fun hidden(t: AreaMapTables, info: AreaMap.MapInfo, read: (Long, Int) -> ByteArray, eb: ByteArray): List<Marker> {
        val n = minOf(eb[3].toInt() and 0xFF, AreaMap.MAX_BG_EVENTS)
        val list = AreaMap.u32(eb, 0x10)
        if (n == 0 || !AreaMap.inRom(list)) return emptyList()
        val bb = runCatching { read(list, BG_SIZE * n) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Marker>()
        for (i in 0 until n) {
            val o = i * BG_SIZE
            if ((bb[o + 5].toInt() and 0xFF) != BG_HIDDEN_ITEM) continue
            val x = s16(bb, o)
            val y = s16(bb, o + 2)
            if (x !in 0 until info.width || y !in 0 until info.height) continue
            val word = AreaMap.u32(bb, o + 8)
            val item = (if (t.hiddenPacked) word and 0x7FF else word and 0xFFFF).toInt()
            if (item == 0) continue // a coin pile, not an item
            // A packed word always has a quantity: none, and it isn't packed that way after all.
            if (t.hiddenPacked && (word shr 24) and 0x7F == 0L) continue
            val id = when {
                t.hiddenPacked -> ((word shr 11) and 0x1FFF).toInt()
                t.hiddenIdWide -> u16(bb, o + 10)
                else -> bb[o + 10].toInt() and 0xFF
            }
            // The game's pickup code wraps the sum at 16 bits (Emerald-style: ((word >> 16) + base) & 0xFFFF).
            out += Marker(Kind.HIDDEN, x, y, item, if (t.hiddenFlagBase < 0) 0 else (t.hiddenFlagBase + id) and 0xFFFF)
        }
        return out
    }

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun s16(b: ByteArray, o: Int) = u16(b, o).toShort().toInt()
}
