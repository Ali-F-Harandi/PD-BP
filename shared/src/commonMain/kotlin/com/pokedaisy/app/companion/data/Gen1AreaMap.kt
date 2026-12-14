package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * AREA maps (AreaMap.kt) on Red, Blue and Yellow, in every language, and Japanese Green: a cave or building drawn whole
 * from the cart, with its other floors, the way [Gen2AreaMap] does it for Gold / Silver / Crystal. Read from the ROM
 * itself ([Gen1Dex.rom]), the colours the game's own palettes (SuperPalettes: Red / Blue's Super Game Boy ones, Yellow's
 * Color ones), so nothing is bundled.
 *
 * pret's pokered / pokeyellow: MapHeaderPointers + MapHeaderBanks (where pk_wide_gb.c's GB_ROMS have them) -> a map
 * header (+0 tileset, +1 height, +2 width in 32 x 32 blocks, +3 the blocks, +9 the connection flags, 11 bytes a
 * connection, then the objects: a border block, the warp count, warps of {y, x, warp, map}; map 0xFF is "outside", the
 * last map), all in the map's bank. A tileset is 12 bytes (bank, blocks of 16 tile ids, uncompressed graphics,
 * collision, ...), the table found in bank 3 by its shape.
 *
 * Gen 1 has no landmark byte: the town map's entries stand in (InternalMapEntries: indoor maps by id range, each with
 * its town map cell and name, found through LoadTownMapEntry's code). An area is the indoor maps joined by warps that
 * share that name or their tileset (Silph Co.'s 1F is in Saffron's range, its floors aren't). Floors are the maps' own
 * names, by map id ([FLOORS]: the same ids in every Gen 1 cart), else numbered in the maps' order. Sizes and the screen
 * are in steps (10 x 9; a block is 2 x 2), the picture 16 pixels a step.
 *
 * The palette is SetPal_Overworld's: a cave (the CAVERN tileset, Cerulean Cave, Bruno's room) PAL_CAVE, Pokémon Tower
 * (CEMETERY) PAL_GREYMON, Lorelei's room PAL_ROUTE, anything else the town it's in (the game's wLastMap: here the town
 * whose town map name or cell the place has; a route's gate PAL_ROUTE).
 */
object Gen1AreaMap {
    class Tables internal constructor(
        val rom: ByteArray, val headerPtrs: Int, val headerBanks: Int, val tilesets: Int, val tilesetCount: Int,
        val externalEntries: Int, val internalEntries: Int, val entryBank: Int, val palettes: Int,
    ) {
        internal var graph: Map<Int, Info>? = null
    }

    private class Layout(val headerPtrs: Int, val headerBanks: Int)

    /** pk_wide_gb.c's GB_ROMS rows: Yellow (every language) 0x3F:41F2 / 0x3F:43E4, Red / Blue (every language) 0x01AE /
     * 0x03:423D, Green 0x1BCB / 0x03:4883. */
    private fun layoutFor(kind: GameKind): Layout? = when (kind) {
        GameKind.YELLOW -> Layout(off(0x3F, 0x41F2), off(0x3F, 0x43E4))
        // Shin Pokémon Red: its bank 0 a byte shorter before the table.
        GameKind.RED, GameKind.BLUE -> Layout(if (gen1Shin) 0x01AD else 0x01AE, off(0x03, 0x423D))
        GameKind.GREEN_JP -> Layout(0x1BCB, off(0x03, 0x4883))
        else -> null
    }

    @Volatile private var cachedFor: ByteArray? = null
    @Volatile private var cachedKind: GameKind? = null
    @Volatile private var cached: Tables? = null

    /** The running cart's tables, or null (another game, no ROM, or ones that don't read). */
    fun tables(): Tables? {
        val rom = Gen1Dex.rom ?: return null
        val kind = activeGame
        if (cachedFor === rom && cachedKind == kind) return cached
        val t = layoutFor(kind)?.let { tablesOf(rom, it) }
        cached = t
        cachedKind = kind
        cachedFor = rom
        return t
    }

    fun romChanged() {
        cachedFor = null
        cached = null
    }

    /** [rom]'s tables as a [kind] cart; tests. */
    fun tablesFor(rom: ByteArray, kind: GameKind): Tables? = layoutFor(kind)?.let { tablesOf(rom, it) }

    private fun tablesOf(rom: ByteArray, l: Layout): Tables? = runCatching {
        val (ts, tsN) = findTilesets(rom) ?: return null
        val (ext, int, bank) = findTownMapEntries(rom) ?: return null
        val pal = findPalettes(rom, bank) ?: -1
        val t = Tables(rom, l.headerPtrs, l.headerBanks, ts, tsN, ext, int, bank, pal)
        // Pallet Town: the overworld tileset, 10 x 9 blocks, in every Gen 1 cart.
        val pallet = info(t, 0) ?: return null
        if (pallet.tileset != 0 || pallet.width != 10 || pallet.height != 9) return null
        t
    }.getOrNull()

    /** The Tilesets table: the longest run of 12-byte records in bank 3 that read as tilesets (a bank, the blocks and
     * graphics in it, a collision list, an animation 0-3). Red / Blue 24 at 0x03:47BE, Yellow 25 at 0x03:4558. */
    private fun findTilesets(rom: ByteArray): Pair<Int, Int>? {
        fun ok(o: Int): Boolean {
            if (o + 12 > rom.size) return false
            val b = u8(rom, o)
            return b in 1 until 0x40 && u16(rom, o + 1) in 0x4000 until 0x8000 && u16(rom, o + 3) in 0x4000 until 0x8000 &&
                u16(rom, o + 5) < 0x8000 && u8(rom, o + 11) <= 3
        }
        var best = -1
        var bestN = 0
        val start = 3 * 0x4000
        var o = start
        while (o < start + 0x4000) {
            var n = 0
            while (ok(o + 12 * n)) n++
            if (n > bestN) { best = o; bestN = n }
            o += if (n > 0) 12 * n else 1
        }
        return if (bestN >= 20) best to bestN else null
    }

    /** LoadTownMapEntry: `cp FIRST_INDOOR_MAP; jr c; ld bc, 4; ld hl, InternalMapEntries; ... ld hl, ExternalMapEntries`
     * (the same code in every cart); the tables sit in its bank. */
    private fun findTownMapEntries(rom: ByteArray): Triple<Int, Int, Int>? {
        val head = byteArrayOf(0xFE.toByte(), 0x25, 0x38)
        val mid = byteArrayOf(0x01, 0x04, 0x00, 0x21)
        var o = 0
        while (o + 22 < rom.size) {
            if (rom[o] == head[0] && rom[o + 1] == head[1] && rom[o + 2] == head[2] &&
                (0 until 4).all { rom[o + 4 + it] == mid[it] } && u8(rom, o + 19) == 0x21
            ) {
                val bank = o / 0x4000
                val int = u16(rom, o + 8)
                val ext = u16(rom, o + 20)
                if (bank > 0 && int in 0x4000 until 0x8000 && ext in 0x4000 until 0x8000) return Triple(off(bank, ext), off(bank, int), bank)
            }
            o++
        }
        return null
    }

    /** SuperPalettes in the town map's bank (0x1C): the longest run of 4-colour palettes that all start with the same
     * white (Red / Blue 37 at 0x1C:6660, Yellow 40 at 0x1C:6AF9). */
    private fun findPalettes(rom: ByteArray, bank: Int): Int? {
        fun light(c: Int) = (c and 31) >= 24 && ((c shr 5) and 31) >= 24 && ((c shr 10) and 31) >= 24
        var best = -1
        var bestN = 0
        val start = bank * 0x4000
        var o = start
        while (o < start + 0x4000 - 8) {
            val white = u16(rom, o)
            var n = 0
            if (light(white)) while (o + 8 * n + 8 <= start + 0x4000 && u16(rom, o + 8 * n) == white) n++
            if (n > bestN) { best = o; bestN = n }
            o += if (n > 1) 8 * n else 1
        }
        return if (bestN > PAL_CAVE) best else null
    }

    internal class Info(
        val id: Int, val tileset: Int, val width: Int, val height: Int, val blocks: Int, val warps: List<Int>,
        val name: Int, val cell: Int, val connections: List<Connection> = emptyList(),
    )

    /** A map connection: the [edge] (0 north, 1 south, 2 west, 3 east), the map and its offset along that edge in blocks. */
    internal class Connection(val edge: Int, val map: Int, val offset: Int)

    private fun info(t: Tables, id: Int): Info? = runCatching {
        if (id !in 0 until NUM_MAPS) return null
        val rom = t.rom
        val bank = u8(rom, t.headerBanks + id)
        val ptr = u16(rom, t.headerPtrs + 2 * id)
        if (bank !in 1 until 0x80 || ptr !in 0x4000 until 0x8000) return null
        val h = off(bank, ptr)
        val ts = u8(rom, h)
        val height = u8(rom, h + 1)
        val width = u8(rom, h + 2)
        if (ts >= t.tilesetCount || width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) return null
        val blocks = off(bank, u16(rom, h + 3))
        if (blocks + width * height > rom.size) return null
        // The connections, north, south, west, east as their flags (bits 3 to 0) say: 11 bytes each, the map at +0, the
        // game's y / x scroll at +7 / +8 (a north / south one's x and a west / east one's y are -2 x the offset).
        val flags = u8(rom, h + 9) and 0x0F
        val connections = ArrayList<Connection>()
        var c = h + 10
        for (edge in 0 until 4) if (flags and (8 shr edge) != 0) {
            val scroll = rom[c + if (edge < 2) 8 else 7].toInt()
            connections += Connection(edge, u8(rom, c), -scroll / 2)
            c += 11
        }
        val ev = off(bank, u16(rom, c)) + 1
        val n = u8(rom, ev)
        val warps = if (n > MAX_WARPS) emptyList() else (0 until n).map { u8(rom, ev + 1 + 4 * it + 3) }.filter { it != LAST_MAP }
        val (cell, name) = entry(t, id)
        Info(id, ts and 0x7F, width, height, blocks, warps, name, cell, connections)
    }.getOrNull()

    /** The town map's entry for map [id]: its cell (y << 4 | x) and name pointer. */
    private fun entry(t: Tables, id: Int): Pair<Int, Int> {
        val rom = t.rom
        if (id < FIRST_INDOOR_MAP) {
            val e = t.externalEntries + 3 * id
            return u8(rom, e) to u16(rom, e + 1)
        }
        var e = t.internalEntries
        while (e + 4 <= rom.size && u8(rom, e) != 0xFF) {
            if (id < u8(rom, e)) return u8(rom, e + 1) to u16(rom, e + 2)
            e += 4
        }
        return -1 to -1
    }

    /** Every indoor map and its warps, read once (the warps go both ways here: a ladder's other end may lead "outside"). */
    private fun graph(t: Tables): Map<Int, Info> {
        t.graph?.let { return it }
        val g = (FIRST_INDOOR_MAP until NUM_MAPS).mapNotNull { info(t, it) }.associateBy { it.id }
        t.graph = g
        return g
    }

    /** The area around map [num] ([AreaMap.MapId]'s group is 0 on Gen 1): a town or a route alone ([outdoor]), a cave
     * or a building with its floors. Null in a shop or where the map can't be read. */
    fun area(t: Tables, here: AreaMap.MapId): AreaMap.Area? {
        if (here.group != 0 || here.num in DEPT_STORE) return null
        if (here.num < FIRST_INDOOR_MAP) return outdoor(t, here)
        val g = graph(t)
        val start = g[here.num] ?: return null
        val links = HashMap<Int, MutableSet<Int>>()
        for (m in g.values) for (w in m.warps) {
            val o = g[w] ?: continue
            if (o.id == m.id || !(o.name == m.name || o.tileset == m.tileset)) continue
            links.getOrPut(m.id) { HashSet() } += o.id
            links.getOrPut(o.id) { HashSet() } += m.id
        }
        val found = LinkedHashMap<Int, Info>()
        val queue = ArrayDeque<Int>().apply { add(start.id) }
        while (queue.isNotEmpty() && found.size < MAX_MAPS) {
            val id = queue.removeFirst()
            if (id in found) continue
            found[id] = g[id] ?: continue
            for (n in links[id].orEmpty()) if (n !in found) queue += n
        }
        val maps = found.values.map {
            AreaMap.MapInfo(AreaMap.MapId(0, it.id), 0, 0, it.width * 2, it.height * 2, start.name, 0, FLOORS[it.id], emptyList())
        }
        return AreaMap.Area(here, start.name, AreaMap.floors(maps, here, SCREEN_W, SCREEN_H))
    }

    /** A town or route: one floor, the map with a screen of each map it joins round it ([AreaMap.stitch]). */
    private fun outdoor(t: Tables, here: AreaMap.MapId): AreaMap.Area? {
        val m = info(t, here.num) ?: return null
        val b = AreaMap.stitchBounds(m.width, m.height, neighbours(t, m, null), BAND_X, BAND_Y)
        val floor = AreaMap.Floor(here, b.width * 2, b.height * 2, null, "", SCREEN_W, SCREEN_H, -b.left * 2, -b.top * 2)
        return AreaMap.Area(here, m.name, listOf(floor), outdoor = true)
    }

    /** [m]'s neighbours as [AreaMap.Piece]s, drawn with [colors] ([m]'s: the game colours the screen by the map the
     * player is on); null = sizes only. */
    private fun neighbours(t: Tables, m: Info, colors: IntArray?): List<AreaMap.Piece> = m.connections.mapNotNull { c ->
        val n = info(t, c.map)?.takeIf { it.id != m.id } ?: return@mapNotNull null
        val (x, y) = AreaMap.connectionPlace(c.edge, m.width, m.height, n.width, n.height, c.offset)
        val draw = colors?.let { blocks(t, n, it) }
        AreaMap.Piece(n.width, n.height, x, y) { bx, by -> draw?.invoke(bx, by) }
    }

    /** Map [id] drawn whole, a step 16 x 16 pixels (a block 32 x 32), in the palette the game gives it; a town or route
     * with a screen of the maps it joins round it. */
    fun render(t: Tables, id: AreaMap.MapId): RomArt.Image? = runCatching {
        if (id.group != 0) return null
        val m = info(t, id.num) ?: return null
        val colors = palette(t, m)
        val middle = blocks(t, m, colors)
        if (id.num < FIRST_INDOOR_MAP) {
            val ns = neighbours(t, m, colors)
            val b = AreaMap.stitchBounds(m.width, m.height, ns, BAND_X, BAND_Y)
            return AreaMap.stitch(AreaMap.Piece(m.width, m.height, 0, 0, middle), ns, b, 32)
        }
        val img = RomArt.Image(m.width * 32, m.height * 32)
        for (by in 0 until m.height) for (bx in 0 until m.width) {
            val px = middle(bx, by)
            for (y in 0 until 32) px.copyInto(img.argb, (by * 32 + y) * img.width + bx * 32, y * 32, y * 32 + 32)
        }
        img
    }.getOrNull()

    /** [m]'s block at (bx, by): 32 x 32 pixels in [colors]. */
    private fun blocks(t: Tables, m: Info, colors: IntArray): (Int, Int) -> IntArray {
        val rom = t.rom
        val ts = t.tilesets + 12 * m.tileset
        val bank = u8(rom, ts)
        val meta = off(bank, u16(rom, ts + 1))
        val gfx = off(bank, u16(rom, ts + 3))
        val cache = HashMap<Int, IntArray>()
        fun block(b: Int): IntArray = cache.getOrPut(b) {
            val px = IntArray(32 * 32)
            for (ty in 0 until 4) for (tx in 0 until 4) {
                val tile = u8(rom, meta + b * 16 + ty * 4 + tx)
                if (tile >= 0x60 || gfx + tile * 16 + 16 > rom.size) continue   // the font: left see-through
                for (y in 0 until 8) {
                    val lo = u8(rom, gfx + tile * 16 + 2 * y)
                    val hi = u8(rom, gfx + tile * 16 + 2 * y + 1)
                    for (x in 0 until 8) {
                        val c = ((lo shr (7 - x)) and 1) or (((hi shr (7 - x)) and 1) shl 1)
                        px[(ty * 8 + y) * 32 + tx * 8 + x] = colors[c]
                    }
                }
            }
            px
        }
        return { bx, by -> block(u8(rom, m.blocks + by * m.width + bx)) }
    }

    /** SetPal_Overworld's palette for [m] (see the class), as four ARGB colours; grey shades without the table. */
    private fun palette(t: Tables, m: Info): IntArray {
        if (t.palettes < 0) return intArrayOf(0xFFF8F8F8.toInt(), 0xFFA8A8A8.toInt(), 0xFF585858.toInt(), 0xFF101010.toInt())
        val id = when {
            m.tileset == CEMETERY -> PAL_GREYMON
            m.tileset == CAVERN || m.id in CERULEAN_CAVE || m.id == BRUNOS_ROOM -> PAL_CAVE
            m.id == LORELEIS_ROOM -> PAL_ROUTE
            else -> townOf(t, m)?.let { it + 1 } ?: PAL_ROUTE
        }
        val o = t.palettes + 8 * id
        return IntArray(4) {
            val c = u16(t.rom, o + 2 * it)
            fun ch(v: Int) = (v shl 3) or (v shr 2)
            (0xFF shl 24) or (ch(c and 31) shl 16) or (ch((c shr 5) and 31) shl 8) or ch((c shr 10) and 31)
        }
    }

    /** The town [m] is in: the town whose town map name it has, else (a dungeon of its own: Rocket HQ, the mansion, the
     * ship) the one on its cell; null for a route's (a gate). */
    private fun townOf(t: Tables, m: Info): Int? {
        val outdoor = (0 until FIRST_INDOOR_MAP).map { entry(t, it) }
        outdoor.indexOfFirst { it.second == m.name }.takeIf { it >= 0 }?.let { return it.takeIf { it < NUM_CITY_MAPS } }
        return (0 until NUM_CITY_MAPS).firstOrNull { outdoor[it].first == m.cell }
    }

    /** The floors' names by map id (pret's map constants, the same in every Gen 1 cart): 1 = 1F, -1 = B1F. Maps not
     * here (an elevator, a ship's cabin) are numbered in the area's order, or have no chip next to named floors. */
    private val FLOORS: Map<Int, Int> = mapOf(
        0x34 to 1, 0x35 to 2,                                       // Pewter Museum
        0x3B to 1, 0x3C to -1, 0x3D to -2,                          // Mt. Moon
        0x52 to 1, 0xE8 to -1,                                      // Rock Tunnel
        0x5F to 1, 0x60 to 2, 0x61 to 3, 0x62 to -1,                // S.S. Anne
        0x6C to 1, 0xC2 to 2, 0xC6 to 3,                            // Victory Road
        0x80 to 1, 0x81 to 2, 0x82 to 3, 0x83 to AreaMap.ROOF,      // Celadon Mansion
        0x8E to 1, 0x8F to 2, 0x90 to 3, 0x91 to 4, 0x92 to 5, 0x93 to 6, 0x94 to 7,   // Pokémon Tower
        0xC0 to 1, 0x9F to -1, 0xA0 to -2, 0xA1 to -3, 0xA2 to -4,  // Seafoam Islands
        0xA5 to 1, 0xD6 to 2, 0xD7 to 3, 0xD8 to -1,                // Pokémon Mansion
        0xAF to 1, 0xB0 to 2,                                       // Copycat's house
        0xC7 to -1, 0xC8 to -2, 0xC9 to -3, 0xCA to -4,             // Rocket Hideout
        0xB5 to 1, 0xCF to 2, 0xD0 to 3, 0xD1 to 4, 0xD2 to 5, 0xD3 to 6, 0xD4 to 7, 0xD5 to 8,
        0xE9 to 9, 0xEA to 10, 0xEB to 11,                          // Silph Co.
        0xE4 to 1, 0xE2 to 2, 0xE3 to -1,                           // Cerulean Cave
    )

    private fun off(bank: Int, addr: Int) = if (addr < 0x4000) addr else bank * 0x4000 + (addr - 0x4000)
    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)

    private const val NUM_MAPS = 0xF8
    private const val FIRST_INDOOR_MAP = 0x25
    private const val NUM_CITY_MAPS = 0x0B
    private const val LAST_MAP = 0xFF
    private const val CEMETERY = 0x0F
    private const val CAVERN = 0x11
    private val CERULEAN_CAVE = 0xE2..0xE4
    /** Celadon Mart and its elevator: two screens wide, but a shop (shops keep the region map, as in every game). */
    private val DEPT_STORE = setOf(0x7A, 0x7B, 0x7C, 0x7D, 0x7E, 0x7F, 0x88)
    private const val LORELEIS_ROOM = 0xF5
    private const val BRUNOS_ROOM = 0xF6
    private const val PAL_ROUTE = 0x00
    private const val PAL_GREYMON = 0x19
    private const val PAL_CAVE = 0x23
    /** The Game Boy's screen in steps. */
    private const val SCREEN_W = 10
    private const val SCREEN_H = 9
    /** Route 17 / Route 23 are 72 blocks long. */
    private const val MAX_SIDE = 96
    /** How far a town's or route's picture shows the maps it joins: a screen (10 x 9 steps) in blocks. */
    private const val BAND_X = 5
    private const val BAND_Y = 5
    private const val MAX_WARPS = 32
    private const val MAX_MAPS = 64
}
