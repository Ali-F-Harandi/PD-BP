package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.DsAreaMap.Kind

/**
 * The drawing of a DS AREA map (DsAreaMap.kt): each tile [DsAreaMap.TILE] pixels square, in patterns and colours of ours.
 * Walls are drawn as blocks seen from the front, their face showing where the tile below is open.
 */
internal class DsAreaPaint(private val w: Int, private val h: Int, private val kinds: Array<Kind>, private val outdoor: Boolean) {
    private fun at(x: Int, y: Int): Kind = if (x in 0 until w && y in 0 until h) kinds[y * w + x] else Kind.VOID

    private fun solid(k: Kind) = k == Kind.WALL || k == Kind.VOID

    /** Tile ([x], [y]) into [img]; [dim]: a neighbouring map's, darker. */
    fun tile(img: RomArt.Image, x: Int, y: Int, dim: Boolean) {
        val k = at(x, y)
        val odd = (x * 7 + y * 13) and 3
        for (py in 0 until T) for (px in 0 until T) {
            val c = colour(k, x, y, px, py, odd)
            img.argb[(y * T + py) * img.width + x * T + px] = if (dim) AreaMap.dimmed(c) else c
        }
    }

    /** Whether the player can get to tile ([x], [y]) or stand beside it: the games park the doors they don't use in a corner. */
    fun reachable(x: Int, y: Int): Boolean = x in 0 until w && y in 0 until h &&
        (!solid(at(x, y)) || !solid(at(x, y + 1)) || !solid(at(x, y - 1)) || !solid(at(x + 1, y)) || !solid(at(x - 1, y)))

    /** A door, stairs or a way out: a mat over tile ([x], [y]). */
    fun door(img: RomArt.Image, x: Int, y: Int) {
        for (py in 1 until T - 1) for (px in 1 until T - 1) {
            val edge = py == 1 || py == T - 2 || px == 1 || px == T - 2
            img.argb[(y * T + py) * img.width + x * T + px] = if (edge) DOOR_EDGE else DOOR
        }
    }

    private fun colour(k: Kind, x: Int, y: Int, px: Int, py: Int, odd: Int): Int = when (k) {
        Kind.VOID -> VOID
        Kind.WALL -> wall(x, y, px, py)
        Kind.FLOOR -> floor(x, y, px, py)
        Kind.GRASS -> if (blade(px, py)) 0xFF2F8A3A.toInt() else 0xFF5DBB55.toInt()
        Kind.TALL_GRASS -> if (blade(px, py) || blade(px, py + 1)) 0xFF1E6A32.toInt() else 0xFF3F9A46.toInt()
        Kind.WATER -> if (py == 2 && px in 1..3 && odd == 0 || py == 6 && px in 4..6 && odd == 2) 0xFF8CC8F4.toInt() else 0xFF4A90D9.toInt()
        Kind.WATERFALL -> if (px % 3 == 0) 0xFFFFFFFF.toInt() else 0xFF8CC8F4.toInt()
        Kind.SHALLOW -> if (py == 4 && px in 2..5) 0xFFC8E8F8.toInt() else 0xFF90C8E8.toInt()
        Kind.SAND -> if (px == 2 + odd && py == 5 - odd) 0xFFD0B070.toInt() else 0xFFE8D090.toInt()
        Kind.SNOW -> if (px == 2 + odd && py == 5 - odd) 0xFFC0D4E8.toInt() else 0xFFF0F6FC.toInt()
        Kind.ICE -> if (px + py == 5 || px + py == 7) 0xFFFFFFFF.toInt() else 0xFFB8E4F4.toInt()
        Kind.MUD -> if (blade(px, py)) 0xFF6B5030.toInt() else 0xFF94784C.toInt()
        Kind.SOIL -> if (py % 3 == 0) 0xFF6E4A28.toInt() else 0xFF946838.toInt()
        Kind.TREE -> tree(px, py)
        Kind.CLIMB -> if ((px + py) % 4 == 0) 0xFF6E5638.toInt() else 0xFFA88858.toInt()
        Kind.BRIDGE -> if (py % 4 == 3) 0xFF8A6236.toInt() else 0xFFC89858.toInt()
        Kind.FURNITURE -> when {
            py == 0 || px == 0 || px == T - 1 -> 0xFF7A5230.toInt()
            py >= T - 2 -> 0xFF5E3E22.toInt()
            else -> 0xFFB07C48.toInt()
        }
        // The bar is the drop, on the side the player lands.
        Kind.LEDGE_S -> ledge(T - 1 - py) ?: floor(x, y, px, py)
        Kind.LEDGE_N -> ledge(py) ?: floor(x, y, px, py)
        Kind.LEDGE_E -> ledge(T - 1 - px) ?: floor(x, y, px, py)
        Kind.LEDGE_W -> ledge(px) ?: floor(x, y, px, py)
    }

    private fun ledge(depth: Int): Int? = when (depth) {
        0 -> 0xFF5A4428.toInt()
        1, 2 -> 0xFF94744A.toInt()
        else -> null
    }

    private fun floor(x: Int, y: Int, px: Int, py: Int): Int {
        val base = if (outdoor) 0xFFE4DCB4.toInt() else 0xFFE8E0D0.toInt()
        // A faint line round each tile, so distances can be counted.
        return if (px == T - 1 || py == T - 1) (if (outdoor) 0xFFD8CFA4.toInt() else 0xFFDCD3C0.toInt()) else base
    }

    /** What stands in the way (a tree, a house, a cliff: the grid doesn't say which). */
    private fun wall(x: Int, y: Int, px: Int, py: Int): Int {
        val face = if (outdoor) 0xFF4E6A58.toInt() else 0xFF6A5A54.toInt()
        val top = if (outdoor) 0xFF7E9C86.toInt() else 0xFF968478.toInt()
        val light = if (outdoor) 0xFF9CB8A2.toInt() else 0xFFB4A294.toInt()
        val deep = !outdoor && (-1..1).all { dy -> (-1..1).all { dx -> solid(at(x + dx, y + dy)) } }
        return when {
            deep -> VOID
            !solid(at(x, y + 1)) && py >= T - 3 -> face
            !solid(at(x, y - 1)) && py == 0 -> light
            !solid(at(x - 1, y)) && px == 0 -> light
            !solid(at(x + 1, y)) && px == T - 1 -> face
            else -> top
        }
    }

    private fun blade(px: Int, py: Int) = (py and 3 == 1 && px and 3 == 1) || (py and 3 == 2 && (px and 3 == 0 || px and 3 == 2))

    private fun tree(px: Int, py: Int): Int {
        val dx = px * 2 - (T - 1)
        val dy = py * 2 - (T - 1)
        val d = dx * dx + dy * dy
        return when {
            d > 58 -> 0xFF3E6A44.toInt()
            d > 34 -> 0xFF2E7A3E.toInt()
            else -> if (dx + dy < -2) 0xFF62B45E.toInt() else 0xFF469A4C.toInt()
        }
    }

    private companion object {
        const val T = DsAreaMap.TILE
        val VOID = 0xFF202028.toInt()
        val DOOR = 0xFFE86840.toInt()
        val DOOR_EDGE = 0xFF8C2C18.toInt()
    }
}
