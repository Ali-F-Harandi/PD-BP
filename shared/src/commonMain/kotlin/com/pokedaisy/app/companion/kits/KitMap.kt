package com.pokedaisy.app.companion.kits

/**
 * A kit's `[map]` (docs/plans/game-kits.md, since 1.7.2): the game's own region map, drawn from the player's ROM when the
 * game starts (KitRegionMaps), never carried. This is `style = 'emerald'` ([KitScreensMap] is `'firered'`): Emerald's / Ruby's
 * region_map.c (an 8bpp affine screen, a 64-wide tilemap, the palette's colours from [firstColour] on), which the hacks
 * edited in place keep with their own art (Light Platinum's Zhery and Lauren). The places' boxes are the first four bytes
 * of each `[names]` map section ({x, y, w, h}, gRegionMapEntries), on the cursor grid's place on screen ([gridX],
 * [gridY]); the cursor grid ([grid], [gridWidth] x [gridHeight] section ids, [gridNone] where nothing is) names the tile a
 * player taps. Every address must be in the ROM, every size small.
 */
data class KitMap(
    val tiles: Long,
    val tilesPacking: Packing,
    val tilesSize: Int,
    val tilemap: Long,
    val tilemapPacking: Packing,
    val tilemapSize: Int,
    val palette: Long,
    val paletteColours: Int,
    val firstColour: Int,
    val grid: Long,
    val gridWidth: Int,
    val gridHeight: Int,
    val gridX: Int,
    val gridY: Int,
    val gridNone: Int,
) {
    /** How a picture's bytes are stored in the ROM: the BIOS's LZ77, the expansion's smol, or as they are ([NONE] takes a size). */
    enum class Packing { LZ77, SMOL, NONE }

    companion object {
        /** The largest picture or tilemap a kit's map may unpack to. */
        const val MAX_BYTES = 0x10000
        private val KEYS = setOf("style", "tiles", "tilesPacking", "tilesSize", "tilemap", "tilemapPacking", "tilemapSize",
            "palette", "paletteColours", "firstColour", "grid", "gridWidth", "gridHeight", "gridX", "gridY", "gridNone")

        internal fun read(t: KitTomlTable, path: String): KitMap {
            fun fail(k: String, what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` $what")
            // The style first: with another one, its keys would be named wrong instead.
            if ((t.entries["style"] as? KitValue.Str)?.value != "emerald") fail("style", "is 'emerald' or 'firered' (the maps a kit can draw)")
            t.entries.keys.firstOrNull { it !in KEYS }?.let { fail(it, "isn't something [map] has") }
            fun num(k: String): Long? = when (val v = t.entries[k]) {
                null -> null
                is KitValue.Num -> v.value
                else -> fail(k, "should be a number")
            }
            fun rom(k: String): Long = (num(k) ?: fail(k, "is needed")).also { if (it !in 0x08000000L..0x09FFFFFFL) fail(k, "isn't in the ROM") }
            fun size(k: String, def: Int, range: IntRange): Int =
                num(k)?.also { if (it !in range.first.toLong()..range.last.toLong()) fail(k, "is $range") }?.toInt() ?: def
            fun packing(k: String): Packing = when (val v = t.entries[k]) {
                null -> Packing.LZ77
                is KitValue.Str -> Packing.entries.firstOrNull { it.name.equals(v.value, ignoreCase = true) }
                    ?: fail(k, "is 'lz77', 'smol' or 'none'")
                else -> fail(k, "is 'lz77', 'smol' or 'none'")
            }
            val m = KitMap(
                tiles = rom("tiles"), tilesPacking = packing("tilesPacking"), tilesSize = size("tilesSize", 0, 0..MAX_BYTES),
                tilemap = rom("tilemap"), tilemapPacking = packing("tilemapPacking"), tilemapSize = size("tilemapSize", 0, 0..MAX_BYTES),
                palette = rom("palette"), paletteColours = size("paletteColours", 48, 1..256), firstColour = size("firstColour", 112, 0..255),
                grid = rom("grid"), gridWidth = size("gridWidth", 28, 1..64), gridHeight = size("gridHeight", 15, 1..64),
                gridX = size("gridX", 1, 0..30), gridY = size("gridY", 2, 0..20), gridNone = size("gridNone", 0xFF, 0..255),
            )
            if (m.tilesPacking == Packing.NONE && m.tilesSize == 0) fail("tilesSize", "is needed with tilesPacking = 'none'")
            if (m.tilemapPacking == Packing.NONE && m.tilemapSize == 0) fail("tilemapSize", "is needed with tilemapPacking = 'none'")
            if (m.firstColour + m.paletteColours > 256) fail("paletteColours", "goes past colour 255")
            return m
        }
    }
}

/**
 * A kit's `[map]` with `style = 'firered'` (since 1.7.2): FireRed's region_map.c screens - 30x20 text tilemaps over LZ77
 * tiles, one a region, sections named and boxed by tables - for a game that keeps the code but not where FireRed 1.0 has
 * it (a rebuild, or one on another revision; the hacks edited in place on FireRed 1.0 are read without a kit's help). The
 * same reader draws both ([com.pokedaisy.app.companion.data.RomRegionMap.Places], where each field is described).
 */
data class KitScreensMap(
    val tiles: Long, val palette: Long, val tilemaps: List<Long>, val names: Long, val corners: Long, val boxes: Long,
    val grids: List<Long>, val regions: Long?, val regionsStart: Int, val first: Int, val sections: Int, val gridNone: Int,
) {
    companion object {
        const val MAX_SCREENS = 8
        private val KEYS = setOf("style", "tiles", "palette", "tilemaps", "names", "corners", "boxes", "grids", "regions",
            "regionsStart", "first", "sections", "gridNone")

        fun isFireRed(t: KitTomlTable): Boolean = (t.entries["style"] as? KitValue.Str)?.value == "firered"

        internal fun read(t: KitTomlTable, path: String): KitScreensMap {
            fun fail(k: String, what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` $what")
            t.entries.keys.firstOrNull { it !in KEYS }?.let { fail(it, "isn't something a 'firered' [map] has") }
            fun rom(k: String, v: KitValue?): Long = ((v as? KitValue.Num)?.value ?: fail(k, if (v == null) "is needed" else "should be a number"))
                .also { if (it !in 0x08000000L..0x09FFFFFFL) fail(k, "isn't in the ROM") }
            fun roms(k: String): List<Long> = ((t.entries[k] ?: return emptyList()) as? KitValue.Arr ?: fail(k, "should be a list"))
                .items.map { rom(k, it) }.also { if (it.size !in 1..MAX_SCREENS) fail(k, "has 1 to $MAX_SCREENS addresses") }
            fun small(k: String, def: Int, range: IntRange): Int = when (val v = t.entries[k]) {
                null -> def
                is KitValue.Num -> v.value.also { if (it !in range.first.toLong()..range.last.toLong()) fail(k, "is $range") }.toInt()
                else -> fail(k, "should be a number")
            }
            val m = KitScreensMap(
                tiles = rom("tiles", t.entries["tiles"]), palette = rom("palette", t.entries["palette"]), tilemaps = roms("tilemaps"),
                names = rom("names", t.entries["names"]), corners = rom("corners", t.entries["corners"]), boxes = rom("boxes", t.entries["boxes"]),
                grids = roms("grids"), regions = t.entries["regions"]?.let { rom("regions", it) },
                regionsStart = small("regionsStart", 0x100, 0..0x100), first = small("first", 0x58, 0..255),
                sections = small("sections", 109, 1..256), gridNone = small("gridNone", 0xC5, 0..255),
            )
            if (m.tilemaps.isEmpty()) fail("tilemaps", "is needed")
            if (m.grids.isNotEmpty() && m.grids.size != m.tilemaps.size) fail("grids", "has one a tilemap (${m.tilemaps.size})")
            if (m.tilemaps.distinct().size > 1 && (m.regions == null || "regionsStart" !in t.entries)) fail("regions", "and regionsStart are needed with more than one screen")
            return m
        }
    }
}
