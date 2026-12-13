package com.pokedaisy.app.companion.kits

/**
 * A kit's EXPAND and field reads (its `[wide]` table, docs/plans/game-kits.md): a built-in row ([baseCrc], a ROM the
 * app's EXPAND tables have) with some of its **addresses** moved. Only addresses: the engine's other values (metatile
 * sizes, masks, var numbers) stay the base row's, since the C sizes buffers by them; every address goes through
 * pk_wide.c's bounds-checked reads (`mem`), so a wrong one reads nothing, never outside the game's memory. Each must be
 * 0 (none) or inside EWRAM, IWRAM or the ROM.
 */
data class KitWide(val baseCrc: Int, val overrides: Map<Int, Int>) {
    fun merge(base: IntArray): IntArray = base.copyOf().also { row -> overrides.forEach { (i, v) -> if (i < row.size) row[i] = v } }

    companion object {
        /** pk_wide.h's PK_WIDE_* row, in its order: the address fields a kit may move by name, null for the others
         * (`KitWideTest` checks this against the header). */
        val FIELDS: List<String?> = listOf(
            "vmap", "map_header", "map_groups", "save_block1_ptr", "camera_offset", "object_events", "sprites",
            "coord_offset", "coord_offset_y", "sprite_order", "gmain", "controls_locked", "obj_gfx_info", "obj_palettes",
            "obj_facing", "sprite_pal_tags", "elevation_prio", null, null, null, null, null, null, "obj_gfx_tables", null,
            null, null, null, null, null, null, null, null, "transition_ptr", "quest_log", "expanded_flags",
        )

        fun addressOk(v: Long): Boolean = v == 0L || v in 0x02000000L..0x0203FFFFL || v in 0x03000000L..0x03007FFFL ||
            v in 0x08000000L..0x09FFFFFFL

        internal fun read(t: KitTomlTable): KitWide {
            fun fail(k: String, what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `wide.$k` $what")
            val base = (t.entries["base"] as? KitValue.Str)?.value?.lowercase()
                ?.takeIf { Regex("[0-9a-f]{8}").matches(it) } ?: fail("base", "is the CRC32 of a game EXPAND knows (8 hex digits)")
            val out = LinkedHashMap<Int, Int>()
            for ((k, v) in t.entries) {
                if (k == "base") continue
                val i = FIELDS.indexOf(k).takeIf { it >= 0 } ?: fail(k, "isn't an address EXPAND has")
                val n = (v as? KitValue.Num)?.value ?: fail(k, "should be an address")
                if (!addressOk(n)) fail(k, "isn't in the GBA's RAM or ROM")
                out[i] = n.toInt()
            }
            return KitWide(base.toLong(16).toInt(), out)
        }
    }
}
