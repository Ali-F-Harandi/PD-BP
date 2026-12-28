package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.FileHandle
import okio.Path

/**
 * AREA maps (AreaMap.kt) on the DS games: the map the player is on, drawn from the cart's own movement grid (what blocks a
 * step, what is grass, water, a ledge) in plain colours of ours. The games' maps are 3D models, so this is a plan of the
 * place and not its picture. Read from the player's file, nothing bundled and no address kept: a hack with maps of its own
 * shows them.
 *
 * Gen 4 (pret's pokeplatinum / pokeheartgold / pokediamond): the map headers (24 bytes each, in the ARM9; found by their
 * shape, [findHeaders]) name a matrix, a zone event file and a place. A matrix is u8 width, height, has headers, has
 * heights, name length, the name, then per 32 x 32 block a header (u16), a height (u8) and a land file (u16, FFFF none). A
 * land file is four section sizes, HeartGold's own block (0x1234, its length), then 32 x 32 u16: the low byte the tile's
 * behaviour, bit 15 blocked. The events: background (20 bytes), objects (32), warps (12: x, z, header, warp), triggers.
 *
 * Gen 5 (no decomp, read off the carts): zones are a/0/1/2's 48-byte rows (matrix +4, events +0x16, place +0x1A), a matrix
 * is u32 has zones, u16 width, height, then u32 land files and u32 zones. A land file's second section is u16 width,
 * height and 8 bytes a tile, the last two words its behaviour and flags: 1 blocked, 4 wild Pokémon, 0x10 water, 0x20 grass.
 * A "GC" file has a second such grid (what passes over or under), an "RD" one three layers a tile, and an "NG" one none:
 * Castelia City's piers and the like, where the player walks along rails. Those have no AREA map.
 */
object DsAreaMap {
    /** A tile's side in the picture, half the GBA's ([AreaMap.Floor.tilePx]): a DS route is up to 192 tiles long. */
    const val TILE = 8
    private const val BLOCK = 32
    /** How far an outdoor map shows what it joins, in tiles. */
    private const val BAND = 8
    /** Larger than any real map (HeartGold's largest is 25 blocks): the Underground's 225 aren't one place. */
    private const val MAX_BLOCKS = 40
    private const val MAX_MAPS = 64
    private const val SCREEN_W = 16
    private const val SCREEN_H = 12
    private const val HEADER = 24

    /** What a tile is, as the picture shows it. */
    enum class Kind { VOID, WALL, FLOOR, GRASS, TALL_GRASS, WATER, WATERFALL, SHALLOW, SAND, SNOW, ICE, MUD, SOIL, TREE, CLIMB, BRIDGE, FURNITURE, LEDGE_E, LEDGE_W, LEDGE_N, LEDGE_S }

    /** A member archive (NARC) of the cart, its members read one at a time. */
    private class Archive(f: FileHandle, header: ByteArray, path: String) {
        private val starts: LongArray
        private val ends: LongArray
        val size get() = starts.size

        init {
            val (at, end) = requireNotNull(NdsArt.fileRange({ off, len -> f.readFully(off, len) }, header, path)) { "no $path" }
            require(end - at > 0x20) { "empty $path" }
            val head = f.readFully(at, 0x1C)
            require(u32(head, 0) == 0x4352414EL) { "$path is not a NARC" }
            val fat = u16(head, 0x0C)
            val n = u16(head, fat + 8)
            val table = f.readFully(at + fat + 12, n * 8)
            val names = at + fat + u32(head, fat + 4)
            val base = names + u32(f.readFully(names + 4, 4), 0) + 8
            starts = LongArray(n) { base + u32(table, it * 8) }
            ends = LongArray(n) { base + u32(table, it * 8 + 4) }
        }

        fun member(f: FileHandle, i: Int, from: Int = 0, len: Int = Int.MAX_VALUE): ByteArray? {
            if (i !in starts.indices) return null
            val at = starts[i] + from
            val n = minOf(ends[i] - at, len.toLong())
            return if (n <= 0 || n > (1 shl 22)) null else f.readFully(at, n.toInt())
        }
    }

    internal class Zone(val id: Int, val matrix: Int, val events: Int, val place: Int)

    internal class Matrix(val w: Int, val h: Int, val lands: IntArray, val zones: IntArray?)

    /** A cart's map tables. */
    class Tables internal constructor(internal val rom: Path, internal val gen5: Boolean, internal val hgss: Boolean) {
        internal var zones: List<Zone> = emptyList()
        internal lateinit var read: Reader
    }

    internal class Reader(val matrix: (Int) -> ByteArray?, val events: (Int) -> ByteArray?, val land: (Int) -> ByteArray?, val matrices: Int, val eventFiles: Int)

    /** One of a map's doors: where it stands and the map behind it. */
    internal class Warp(val x: Int, val y: Int, val w: Int, val h: Int, val to: Int)

    @Volatile private var rom: Path? = null
    @Volatile private var known: Pair<Path, Tables?>? = null

    /** The running DS cart's file, null = no DS game (or one the companion leaves alone). */
    fun start(path: Path?) {
        rom = path
        known = null
    }

    /** The running cart's tables, or null (no DS game, or its files don't read). Off the UI thread. */
    fun tables(): Tables? {
        val path = rom ?: return null
        known?.let { (p, t) -> if (p == path) return t }
        return tablesFor(path).also { known = path to it }
    }

    /** [path]'s tables, whatever runs. */
    fun tablesFor(path: Path): Tables? = runCatching {
        withRomFile(path) { f ->
            val header = f.readFully(0, 0x200)
            // Boundless Black 2 has a code of its own, over Black 2's files.
            val boundless = header.decodeToString(0x0C, 0x10) == BoundlessBlack2.CODE
            val family = if (boundless) "IR" else header.decodeToString(0x0C, 0x0E)
            val gen5 = family == "IR"
            val sequel = boundless || header[0x0E].toInt().toChar() !in "BA"
            val hgss = family == "IP"
            val paths = when (family) {
                "AD", "AP" -> listOf("/fielddata/mapmatrix/map_matrix.narc", "/fielddata/eventdata/zone_event_release.narc", "/fielddata/land_data/land_data_release.narc")
                "CP" -> listOf("/fielddata/mapmatrix/map_matrix.narc", "/fielddata/eventdata/zone_event.narc", "/fielddata/land_data/land_data.narc")
                "IP" -> listOf("/a/0/4/1", "/a/0/3/2", "/a/0/6/5")
                // Black and White, else their sequels.
                "IR" -> listOf("/a/0/0/9", if (sequel) "/a/1/2/6" else "/a/1/2/5", "/a/0/0/8")
                else -> return@withRomFile null
            }
            val (matrices, events, lands) = paths.map { Archive(f, header, it) }
            val t = Tables(path, gen5, hgss)
            t.read = Reader(
                { i -> withRomFile(path) { matrices.member(it, i) } }, { i -> withRomFile(path) { events.member(it, i) } },
                { i -> withRomFile(path) { land(it, lands, i, gen5, hgss) } }, matrices.size, events.size,
            )
            t.zones = if (gen5) gen5Zones(f, header, sequel, boundless) else gen4Zones(f, header, t)
            t.takeIf { it.zones.size > 200 }
        }
    }.getOrNull()

    /** The movement part of land file [i]: only that is read, not the model beside it. */
    private fun land(f: FileHandle, lands: Archive, i: Int, gen5: Boolean, hgss: Boolean): ByteArray? {
        if (!gen5) {
            val head = lands.member(f, i, 0, 0x14) ?: return null
            val at = 0x10 + if (hgss) 4 + u16(head, 0x12) else 0
            return lands.member(f, i, at, BLOCK * BLOCK * 2)?.takeIf { it.size == BLOCK * BLOCK * 2 }
        }
        val head = lands.member(f, i, 0, 0x18)?.takeIf { it.size >= 0x10 } ?: return null
        val at = u32(head, 8).toInt()
        val per = when (head.decodeToString(0, 2)) { "WB" -> 8; "GC" -> 8; "RD" -> 24; else -> return null }
        val size = 4 + BLOCK * BLOCK * per
        val grid = lands.member(f, i, at, size)?.takeIf { it.size == size && u16(it, 0) == BLOCK && u16(it, 2) == BLOCK } ?: return null
        val over = if (head.decodeToString(0, 2) == "GC") lands.member(f, i, u32(head, 12).toInt(), size)?.takeIf { it.size == size } else null
        // Down to {behaviour, flags} a tile; a tile that only the upper grid lets through is the upper one's.
        val out = ByteArray(BLOCK * BLOCK * 4)
        for (n in 0 until BLOCK * BLOCK) {
            val o = 4 + n * per + per - 4
            val from = if (over != null && u16(grid, o + 2) and 1 != 0 && u16(over, o + 2) and 1 == 0) over else grid
            from.copyInto(out, n * 4, o, o + 4)
        }
        return out
    }

    private fun gen5Zones(f: FileHandle, header: ByteArray, sequel: Boolean, boundless: Boolean): List<Zone> {
        val z = Archive(f, header, "/a/0/1/2").member(f, 0) ?: return emptyList()
        return List(z.size / 48) { i ->
            Zone(i, u16(z, i * 48 + 4), if (sequel) u16(z, i * 48 + 0x16) else i, u16(z, i * 48 + 0x1A) and if (boundless) 0x1FF else 0xFF)
        }
    }

    private fun gen4Zones(f: FileHandle, header: ByteArray, t: Tables): List<Zone> {
        val arm9 = Gen5Lz.arm9(f, header)?.bytes ?: return emptyList()
        val matrixAt = if (t.hgss) 4 else 2
        val (at, n) = findHeaders(arm9, matrixAt, t.read.matrices, t.read.eventFiles) ?: return emptyList()
        return List(n) { i ->
            val o = at + i * HEADER
            Zone(i, u16(arm9, o + matrixAt), u16(arm9, o + 0x10), u8(arm9, o + 0x12))
        }
    }

    /**
     * The map headers in [a]: the longest run of rows whose matrix and event file exist, from its first pair of equal rows
     * on (EVERYWHERE and NOTHING, the same but for their last word; what stands before them can read as rows too). At the
     * same place as the decomps' symbol in Diamond, Platinum and HeartGold, and in every language and hack without one.
     */
    internal fun findHeaders(a: ByteArray, matrixAt: Int, matrices: Int, events: Int): Pair<Int, Int>? {
        fun ok(o: Int) = o + HEADER <= a.size && u16(a, o + matrixAt) < matrices && u16(a, o + 0x10) < events
        var best = -1
        var bestN = 0
        for (phase in 0 until HEADER step 4) {
            var o = phase
            while (o + HEADER <= a.size) {
                val start = o
                while (ok(o)) o += HEADER
                val n = (o - start) / HEADER
                // Zeros read as rows as well: a real table has different ones.
                if (n > bestN && n < 2000 && (0 until n).any { u16(a, start + it * HEADER + 0x10) > events / 2 }) { best = start; bestN = n }
                o += HEADER
            }
        }
        if (bestN < 200) return null
        val skip = (0 until 32).firstOrNull { i ->
            val o = best + i * HEADER
            u16(a, o + matrixAt) == 0 && (0 until 0x10).all { a[o + it] == a[o + HEADER + it] }
        } ?: return null
        return best + skip * HEADER to bestN - skip
    }

    internal fun matrix(t: Tables, i: Int): Matrix? = runCatching {
        val d = t.read.matrix(i) ?: return null
        if (t.gen5) {
            val w = u16(d, 4)
            val h = u16(d, 6)
            val n = w * h
            Matrix(w, h, IntArray(n) { u32(d, 8 + it * 4).toInt() }, if (u32(d, 0) != 0L) IntArray(n) { u32(d, 8 + (n + it) * 4).toInt() } else null)
        } else {
            val w = u8(d, 0)
            val h = u8(d, 1)
            val n = w * h
            var o = 5 + u8(d, 4)
            val zones = if (u8(d, 2) != 0) IntArray(n) { u16(d, o + it * 2) }.also { o += n * 2 } else null
            if (u8(d, 3) != 0) o += n
            Matrix(w, h, IntArray(n) { u16(d, o + it * 2).let { l -> if (l == 0xFFFF) -1 else l } }, zones)
        }
    }.getOrNull()

    /** The doors, stairs and ways out of zone [z]. */
    internal fun warps(t: Tables, z: Zone): List<Warp> = runCatching {
        val e = t.read.events(z.events) ?: return emptyList()
        if (t.gen5) {
            val at = 8 + u8(e, 4) * 0x14 + u8(e, 5) * 0x24
            List(u8(e, 6)) { i ->
                val o = at + i * 0x14
                Warp(s16(e, o + 8) shr 4, s16(e, o + 12) shr 4, u16(e, o + 14).coerceIn(1, 8), u16(e, o + 16).coerceIn(1, 8), u16(e, o))
            }
        } else {
            var o = 4 + u32(e, 0).toInt() * 20
            o += 4 + u32(e, o).toInt() * 32
            List(u32(e, o).toInt()) { i -> (o + 4 + i * 12).let { Warp(u16(e, it), u16(e, it + 2), 1, 1, u16(e, it + 4)) } }
        }
    }.getOrDefault(emptyList())

    /** A zone's own blocks in its matrix (left, top, width, height), and whether it's one of several zones on it: the
     * overworld, where a town and the routes round it are one ground. */
    private class Ground(val zone: Zone, val m: Matrix, val left: Int, val top: Int, val w: Int, val h: Int, val shared: Boolean)

    private fun ground(t: Tables, id: Int): Ground? {
        val z = t.zones.getOrNull(id) ?: return null
        val m = matrix(t, z.matrix) ?: return null
        if (m.w <= 0 || m.h <= 0) return null
        val zones = m.zones
        val shared = zones != null && zones.any { it != zones[0] }
        if (!shared) return Ground(z, m, 0, 0, m.w, m.h, false).takeIf { m.w * m.h <= MAX_BLOCKS }
        val mine = m.lands.indices.filter { zones!![it] == id && m.lands[it] >= 0 }
        if (mine.isEmpty()) return null
        val l = mine.minOf { it % m.w }
        val r = mine.maxOf { it % m.w }
        val top = mine.minOf { it / m.w }
        val b = mine.maxOf { it / m.w }
        return Ground(z, m, l, top, r - l + 1, b - top + 1, true).takeIf { it.w * it.h <= MAX_BLOCKS }
    }

    /** What a map's picture covers, in its matrix's tiles, and the tiles themselves ([own]: the map's, not a neighbour's). */
    private class Plan(val left: Int, val top: Int, val w: Int, val h: Int, val kinds: Array<Kind>, val own: BooleanArray)

    private fun plan(t: Tables, g: Ground): Plan? {
        val m = g.m
        val band = if (g.shared) BAND else 0
        val left = maxOf(0, g.left * BLOCK - band)
        val top = maxOf(0, g.top * BLOCK - band)
        val right = minOf(m.w * BLOCK, (g.left + g.w) * BLOCK + band)
        val bottom = minOf(m.h * BLOCK, (g.top + g.h) * BLOCK + band)
        val w = right - left
        val h = bottom - top
        val kinds = Array(w * h) { Kind.VOID }
        val own = BooleanArray(w * h)
        var any = false
        for (by in top / BLOCK..(bottom - 1) / BLOCK) for (bx in left / BLOCK..(right - 1) / BLOCK) {
            val cell = by * m.w + bx
            val grid = m.lands[cell].takeIf { it >= 0 }?.let { t.read.land(it) } ?: continue
            val mine = !g.shared || m.zones!![cell] == g.zone.id
            any = any || mine
            for (y in maxOf(top, by * BLOCK) until minOf(bottom, (by + 1) * BLOCK)) for (x in maxOf(left, bx * BLOCK) until minOf(right, (bx + 1) * BLOCK)) {
                val i = (y - top) * w + x - left
                kinds[i] = kind(t, grid, (y - by * BLOCK) * BLOCK + x - bx * BLOCK)
                own[i] = mine
            }
        }
        if (!any) return null
        val whole = Plan(left, top, w, h, kinds, own)
        return if (g.shared) whole else crop(inside(whole, warps(t, g.zone)))
    }

    /** An indoor map without the rest of its block, which the games leave walkable outside the walls (most of HeartGold's
     * rooms): plain floor that runs to the edge with no door on it or beside it. The map as it is when that's all there is. */
    private fun inside(p: Plan, doors: List<Warp>): Plan {
        val doorAt = BooleanArray(p.w * p.h)
        for (d in doors) for (y in d.y - p.top - 1..d.y - p.top + d.h) for (x in d.x - p.left - 1..d.x - p.left + d.w) {
            if (x in 0 until p.w && y in 0 until p.h) doorAt[y * p.w + x] = true
        }
        fun open(i: Int) = p.kinds[i] != Kind.VOID && p.kinds[i] != Kind.WALL
        val seen = BooleanArray(p.w * p.h)
        val kinds = p.kinds.copyOf()
        var kept = false
        for (s in kinds.indices) {
            if (seen[s] || !open(s)) continue
            val part = mutableListOf(s)
            seen[s] = true
            var plain = true
            var edge = false
            var door = false
            var at = 0
            while (at < part.size) {
                val i = part[at++]
                val x = i % p.w
                val y = i / p.w
                plain = plain && p.kinds[i] == Kind.FLOOR
                edge = edge || x == 0 || y == 0 || x == p.w - 1 || y == p.h - 1
                door = door || doorAt[i]
                fun to(n: Int) { if (!seen[n] && open(n)) { seen[n] = true; part += n } }
                if (x > 0) to(i - 1)
                if (x < p.w - 1) to(i + 1)
                if (y > 0) to(i - p.w)
                if (y < p.h - 1) to(i + p.w)
            }
            if (plain && edge && !door) part.forEach { kinds[it] = Kind.VOID } else kept = true
        }
        return if (kept) Plan(p.left, p.top, p.w, p.h, kinds, p.own) else p
    }

    /** An indoor map down to the part with something in it and the walls round that: a house is a corner of its block. */
    private fun crop(p: Plan): Plan? {
        var l = p.w; var t = p.h; var r = -1; var b = -1
        for (y in 0 until p.h) for (x in 0 until p.w) {
            val k = p.kinds[y * p.w + x]
            if (k == Kind.VOID || k == Kind.WALL) continue
            l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y)
        }
        if (r < 0) return null
        l = maxOf(0, l - 1); t = maxOf(0, t - 2); r = minOf(p.w - 1, r + 1); b = minOf(p.h - 1, b + 1)
        val w = r - l + 1
        val h = b - t + 1
        fun from(i: Int) = (t + i / w) * p.w + l + i % w
        return Plan(p.left + l, p.top + t, w, h, Array(w * h) { p.kinds[from(it)] }, BooleanArray(w * h) { p.own[from(it)] })
    }

    /** Tile [n] of a block's [grid] ([Reader.land]). */
    private fun kind(t: Tables, grid: ByteArray, n: Int): Kind =
        if (t.gen5) gen5Kind(u16(grid, n * 4), u16(grid, n * 4 + 2))
        else u16(grid, n * 2).let { gen4Kind(it and 0xFF, it and 0x8000 != 0, t.hgss) }

    /** pret's TILE_BEHAVIOR_* (the three pairs number them alike; HeartGold's 6 is a tree to HEADBUTT, unused before). */
    internal fun gen4Kind(b: Int, blocked: Boolean, hgss: Boolean): Kind = when (b) {
        0x10, 0x11, 0x15 -> Kind.WATER
        0x13 -> Kind.WATERFALL
        0x38, 0x5D -> Kind.LEDGE_E
        0x39, 0x5C -> Kind.LEDGE_W
        0x3A, 0x5A -> Kind.LEDGE_N
        0x3B, 0x5B -> Kind.LEDGE_S
        0x4B, 0x4C -> Kind.CLIMB
        0x06 -> if (hgss) Kind.TREE else if (blocked) Kind.WALL else Kind.FLOOR
        0x80, 0x83, 0x85, 0x86, 0x88, 0x8E, 0x8F, in 0xE0..0xEC -> if (blocked) Kind.FURNITURE else Kind.FLOOR
        0xA0 -> Kind.SOIL
        else -> if (blocked) Kind.WALL else when (b) {
            0x02 -> Kind.GRASS
            0x03 -> Kind.TALL_GRASS
            0x16, 0x17, 0x1D -> Kind.SHALLOW
            0x20 -> Kind.ICE
            0x21 -> Kind.SAND
            in 0x70..0x7D -> Kind.BRIDGE
            in 0xA1..0xA3, 0xA8, 0xA9 -> Kind.SNOW
            in 0xA4..0xA7 -> Kind.MUD
            else -> Kind.FLOOR
        }
    }

    internal fun gen5Kind(b: Int, flags: Int): Kind = when {
        b == 0x72 -> Kind.LEDGE_E
        b == 0x73 -> Kind.LEDGE_W
        b == 0x74 -> Kind.LEDGE_N
        b == 0x75 -> Kind.LEDGE_S
        flags and 0x10 != 0 -> if (flags and 1 != 0) Kind.WATERFALL else if (b == 23) Kind.SHALLOW else Kind.WATER
        flags and 1 != 0 -> Kind.WALL
        flags and 0x20 != 0 -> if (b == 0x06) Kind.TALL_GRASS else Kind.GRASS
        // The desert, the beaches and the buried castle (2 and 30, on the same flags, are bare earth in towns and by the road).
        flags and 0x88 == 0x88 && (b == 11 || b == 25 || b == 35) -> Kind.SAND
        else -> Kind.FLOOR
    }

    /** The area [here] is in: outdoors the map alone, else the maps its doors lead to that share its place. */
    fun area(t: Tables, here: AreaMap.MapId): AreaMap.Area? {
        val start = ground(t, here.num) ?: return null
        val p = plan(t, start) ?: return null
        if (start.shared) return AreaMap.Area(here, start.zone.place, listOf(floor(here, p, "")), outdoor = true)
        val plans = linkedMapOf(here.num to p)
        val seen = mutableSetOf(here.num)
        val queue = ArrayDeque(listOf(start.zone))
        while (queue.isNotEmpty() && plans.size < MAX_MAPS) for (w in warps(t, queue.removeFirst())) {
            if (!seen.add(w.to) || t.zones.getOrNull(w.to)?.place != start.zone.place) continue
            val g = ground(t, w.to)?.takeIf { !it.shared } ?: continue
            plans[w.to] = plan(t, g) ?: continue
            queue += g.zone
        }
        // No floor numbers in the cart: the maps in its own order, numbered (AreaMap.floors does the same without them).
        val floors = plans.keys.sorted().mapIndexed { i, id -> floor(AreaMap.MapId(0, id), plans.getValue(id), "${i + 1}") }
        return AreaMap.Area(here, start.zone.place, floors)
    }

    private fun floor(id: AreaMap.MapId, p: Plan, label: String) =
        AreaMap.Floor(id, p.w, p.h, null, label, SCREEN_W, SCREEN_H, -p.left, -p.top, TILE)

    /** Map [id]'s picture, [TILE] pixels a tile. */
    fun render(t: Tables, id: AreaMap.MapId): RomArt.Image? = runCatching {
        val g = ground(t, id.num) ?: return null
        val p = plan(t, g) ?: return null
        val img = RomArt.Image(p.w * TILE, p.h * TILE)
        val paint = DsAreaPaint(p.w, p.h, p.kinds, outdoor = g.shared)
        for (y in 0 until p.h) for (x in 0 until p.w) paint.tile(img, x, y, dim = !p.own[y * p.w + x])
        for (w in warps(t, g.zone)) for (y in w.y until w.y + w.h) for (x in w.x until w.x + w.w) {
            if (paint.reachable(x - p.left, y - p.top)) paint.door(img, x - p.left, y - p.top)
        }
        img
    }.getOrNull()

    /** The item balls and hidden items of map [id], named by the GUIDE's own list ([balls], [hidden]: flag to item): an object or a
     * background event of the map whose flag is on it. */
    fun markers(t: Tables, id: AreaMap.MapId, balls: Map<Int, Int>, hidden: Map<Int, Int>): List<AreaMarkers.Marker> = runCatching {
        val z = t.zones.getOrNull(id.num) ?: return emptyList()
        val e = t.read.events(z.events) ?: return emptyList()
        val out = mutableListOf<AreaMarkers.Marker>()
        val signs = if (t.gen5) u8(e, 4) else u32(e, 0).toInt()
        val signsAt = if (t.gen5) 8 else 4
        val peopleAt = signsAt + signs * 20 + if (t.gen5) 0 else 4
        val people = if (t.gen5) u8(e, 5) else u32(e, peopleAt - 4).toInt()
        val size = if (t.gen5) 0x24 else 32
        for (i in 0 until people) {
            val o = peopleAt + i * size
            if (u16(e, o + 10) !in BALL_SCRIPTS) continue
            val flag = u16(e, o + 8)
            val x = if (t.gen5) o + 0x1C else o + 0x18
            balls[flag]?.let { out += AreaMarkers.Marker(AreaMarkers.Kind.BALL, u16(e, x), u16(e, x + 2), it, flag) }
        }
        // (Gen 5 keeps its hidden items in code, not in the map's events.)
        if (!t.gen5) for (i in 0 until signs) {
            val o = signsAt + i * 20
            val n = u16(e, o) - HIDDEN_SCRIPTS
            if (n !in 0 until 1000) continue
            val flag = (if (t.hgss) HIDDEN_FLAGS_HGSS else HIDDEN_FLAGS) + n
            hidden[flag]?.let { out += AreaMarkers.Marker(AreaMarkers.Kind.HIDDEN, u32(e, o + 4).toInt(), u32(e, o + 8).toInt(), it, flag) }
        }
        out
    }.getOrDefault(emptyList())

    /** Each place's map: its outdoor one (the largest), else its largest. */
    fun places(t: Tables): Map<Int, AreaMap.MapId> {
        val grounds = t.zones.mapNotNull { ground(t, it.id) }.filter { g -> g.shared || g.m.lands.any { it >= 0 } }
        return grounds.groupBy { it.zone.place }.mapValues { (_, its) ->
            its.maxWith(compareBy<Ground>({ it.shared }, { it.w * it.h }).thenByDescending { it.zone.id }).zone.id.let { AreaMap.MapId(0, it) }
        }
    }

    private val BALL_SCRIPTS = 7000..7999
    private const val HIDDEN_SCRIPTS = 8000
    private const val HIDDEN_FLAGS = 730
    private const val HIDDEN_FLAGS_HGSS = 800

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)
    private fun s16(b: ByteArray, o: Int) = u16(b, o).toShort().toInt()
    private fun u32(b: ByteArray, o: Int): Long = u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16)
}
