package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path

/**
 * Pokemon Conquest's own pictures and words, rebuilt from the player's cart (nothing bundled): the Pokemon's icons, the
 * Warriors' faces, the Ransei map and each kingdom's picture, and what its items, moves, abilities and Warrior Skills say
 * they do. Written once under RomArt's folder; names aren't here (they come from the running game, ConquestReader.kt).
 *
 * The formats, worked out on the cart: an "STL" sheet is an index (count, longest, then {offset, length} pairs) beside its
 * data, each entry a 0x20-byte header (length, 0x77777777, width, height), 256 BGR555 colours and the pixels a byte each; a
 * ".G2DR" file is a pack ("LINK", count, scale, 0, {offset x scale, length}) of the DS's usual picture files.
 */
object ConquestArt {
    /** Bump when what [extractTo] writes changes. */
    private const val VERSION = 1

    const val DIR = "conquest"
    /** The Pokemon's icons, named by the companion's ids (the game's + 1). */
    const val ICONS = "$DIR/pokemon"

    /** A Warrior's face as the game's cards show it, 64 x 32 ([ConquestWarriorBase.sprite]). */
    fun face(sprite: Int) = "$DIR/warrior/$sprite.png"
    /** Its small square face, 32 x 32. */
    fun smallFace(sprite: Int) = "$DIR/warrior-s/$sprite.png"
    /** Kingdom [k]'s picture, 256 x 120. */
    fun kingdom(k: Int) = "$DIR/kingdom/$k.png"
    const val MAP = "$DIR/ransei.png"
    /** The Ransei picture's size; [KINGDOM_SPOTS] are on it. */
    const val MAP_W = 544
    const val MAP_H = 448

    /** Where each kingdom's castle stands on the Ransei picture (read off the game's own map, headless). */
    val KINGDOM_SPOTS: List<Pair<Int, Int>> = listOf(
        192 to 337, 208 to 296, 226 to 371, 141 to 246, 140 to 338, 318 to 84, 244 to 268, 457 to 250, 301 to 258, 384 to 187, 279 to 198, 165 to 198,
        392 to 257, 440 to 112, 409 to 72, 418 to 283, 374 to 127,
    )

    /** Rebuilds [rom]'s pictures and words in the background when it's a Conquest cart (once per [VERSION]). */
    fun prefetch(filesDir: Path, rom: Path) {
        background("pokedaisy-conquest-art") {
            runCatching {
                val dir = RomArt.dir(filesDir)
                if (extractTo(rom, dir)) RomArt.announce()
                loadText(rom, dir)
            }.onFailure { Logs.w("ConquestArt: failed", it) }
        }
    }

    /** True when [code] is one of the game's carts. */
    fun isCart(code: String?): Boolean = code in Conquest.CODES

    /** Writes the pictures into [dir]; true when it wrote them now. */
    fun extractTo(rom: Path, dir: Path): Boolean = withRomFile(rom) { f ->
        val header = f.readFully(0, 0x200)
        if (!isCart(header.decodeToString(0x0C, 0x10))) return@withRomFile false
        val marker = dir / "$DIR/scanned-v$VERSION"
        if (marker.isFile) return@withRomFile false
        fun file(path: String) = NdsArt.file(f, header, path)
        fun put(path: String, img: RomArt.Image) = (dir / path).writeAtomically(img.png())
        var wrote = 0
        fun sheet(base: String, to: (Int) -> String) {
            val index = file("${base}TexInfo.dat") ?: return
            val data = file("${base}Tex.dat") ?: return
            stl(index, data).forEachIndexed { i, img -> if (img != null) { put(to(i), img.top()); wrote++ } }
        }
        sheet("graphics/still/stl_pokemon_s/StlPokemonS") { "$ICONS/${it + 1}.png" }
        sheet("graphics/still/stl_busho_m/StlBushouM") { face(it) }
        sheet("graphics/still/stl_busho_s/StlBushouS") { smallFace(it) }
        file("graphics/strategy/03_01_BG_ransemap_01_lo.G2DR")?.let(::background)?.let { put(MAP, it); wrote++ }
        for (k in 0 until Conquest.KINGDOMS) {
            val n = k.toString().padStart(2, '0')
            file("graphics/strategy/kuniimage/03_00_parts_kuniimage_${n}_up_full.G2DR")?.let(::cell)?.let { put(kingdom(k), it); wrote++ }
        }
        if (wrote > 0) marker.writeText(wrote.toString())
        wrote > 0
    }

    private fun u8(b: ByteArray, o: Int) = if (o in b.indices) b[o].toInt() and 0xFF else 0
    private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)
    private fun s32(b: ByteArray, o: Int) = u16(b, o) or (u16(b, o + 2) shl 16)

    private fun color(c: Int): Int {
        fun up(v: Int) = (v and 31).let { (it shl 3) or (it shr 2) }
        return (0xFF shl 24) or (up(c) shl 16) or (up(c shr 5) shl 8) or up(c shr 10)
    }

    /** An STL sheet's pictures; null where an entry is empty. */
    /** Its small pictures sit at the top of a taller empty canvas: the part that's drawn, so a screen can centre it. */
    private fun RomArt.Image.top(): RomArt.Image {
        val h = if (width == 64) 30 else if (width == 32) 20 else height
        return if (h >= height) this else RomArt.Image(width, h, argb.copyOf(width * h))
    }

    internal fun stl(index: ByteArray, data: ByteArray): List<RomArt.Image?> = List(s32(index, 0)) { i ->
        val at = s32(index, 8 + 8 * i)
        val len = s32(index, 12 + 8 * i)
        val w = s32(data, at + 8)
        val h = s32(data, at + 12)
        if (len < 0x220 || w !in 1..256 || h !in 1..256 || at + 0x220 + w * h > data.size) return@List null
        val colors = IntArray(256) { if (it == 0) 0 else color(u16(data, at + 0x20 + 2 * it)) }
        RomArt.Image(w, h, IntArray(w * h) { colors[u8(data, at + 0x220 + it)] })
    }

    /** A pack's files, by their four-letter tag ("RGCN", "RLCN"...: the DS's files written backwards). */
    private fun pack(b: ByteArray): Map<String, ByteArray> {
        if (b.size < 16 || b.decodeToString(0, 4) != "LINK") return emptyMap()
        val scale = s32(b, 8)
        return (0 until s32(b, 4)).mapNotNull { i ->
            val at = s32(b, 16 + 8 * i) * scale
            val len = s32(b, 20 + 8 * i)
            if (len < 16 || at < 0 || at + len > b.size) null else b.copyOfRange(at, at + len).let { it.decodeToString(0, 4) to it }
        }.distinctBy { it.first }.toMap()
    }

    /** Where section [tag] starts in a DS picture file; -1 = none. */
    private fun section(b: ByteArray, tag: String): Int {
        var at = u16(b, 12)
        repeat(u16(b, 14)) {
            if (at + 8 > b.size) return -1
            if (b.decodeToString(at, at + 4) == tag) return at
            at += s32(b, at + 4)
        }
        return -1
    }

    private fun palette(b: ByteArray): IntArray {
        val at = section(b, "TTLP")
        if (at < 0) return IntArray(0)
        return IntArray((s32(b, at + 4) - 24) / 2) { color(u16(b, at + 24 + 2 * it)) }
    }

    /**
     * The Ransei map: 8bpp tiles in the order they're drawn (3,808 of them, past what its tilemap's 10-bit tile numbers
     * can name: the game streams them by place).
     */
    private fun background(g2dr: ByteArray): RomArt.Image? {
        val files = pack(g2dr)
        val colors = palette(files["RLCN"] ?: return null)
        val tiles = files["RGCN"] ?: return null
        val map = files["RCSN"] ?: return null
        val c = section(tiles, "RAHC").takeIf { it >= 0 } ?: return null
        val s = section(map, "NRCS").takeIf { it >= 0 } ?: return null
        val w = u16(map, s + 8)
        val h = u16(map, s + 10)
        if (w !in 8..1024 || h !in 8..1024) return null
        val img = RomArt.Image(w, h)
        for (y in 0 until h) for (x in 0 until w) {
            val tile = (y / 8) * (w / 8) + x / 8
            img.argb[y * w + x] = colors.getOrElse(u8(tiles, c + 0x20 + tile * 64 + (y % 8) * 8 + x % 8)) { 0 }
        }
        return img
    }

    /** Object sizes by shape, then size (the DS's OAM). */
    private val SIZES = arrayOf(
        intArrayOf(8, 8, 16, 16, 32, 32, 64, 64), intArrayOf(16, 8, 32, 8, 32, 16, 64, 32), intArrayOf(8, 16, 8, 32, 16, 32, 32, 64),
    )

    /** A parts pack's first cell, 8bpp tiles (a kingdom's picture: eight 64 x 64 objects and their like). */
    private fun cell(g2dr: ByteArray): RomArt.Image? {
        val files = pack(g2dr)
        val colors = palette(files["RLCN"] ?: return null)
        val tiles = files["RGCN"] ?: return null
        val cells = files["RECN"] ?: return null
        val c = section(tiles, "RAHC").takeIf { it >= 0 } ?: return null
        val e = section(cells, "KBEC").takeIf { it >= 0 } ?: return null
        if (s32(tiles, c + 12) != 4) return null   // 8bpp only
        val stride = if (u16(cells, e + 10) != 0) 16 else 8
        val unit = 32 shl s32(cells, e + 16).coerceIn(0, 3)
        val first = e + 8 + s32(cells, e + 12)
        val objects = first + u16(cells, e + 8) * stride + s32(cells, first + 4)
        class Obj(val x: Int, val y: Int, val w: Int, val h: Int, val tile: Int, val flipX: Boolean, val flipY: Boolean)
        val objs = List(u16(cells, first)) { i ->
            val a0 = u16(cells, objects + 6 * i)
            val a1 = u16(cells, objects + 6 * i + 2)
            val size = SIZES.getOrNull(a0 shr 14) ?: return null
            Obj(
                (a1 and 511).let { if (it > 255) it - 512 else it }, (a0 and 255).let { if (it > 127) it - 256 else it },
                size[(a1 shr 14) * 2], size[(a1 shr 14) * 2 + 1], u16(cells, objects + 6 * i + 4) and 1023, a1 and 0x1000 != 0, a1 and 0x2000 != 0,
            )
        }
        if (objs.isEmpty()) return null
        val left = objs.minOf { it.x }
        val top = objs.minOf { it.y }
        val img = RomArt.Image(objs.maxOf { it.x + it.w } - left, objs.maxOf { it.y + it.h } - top)
        for (o in objs.asReversed()) for (y in 0 until o.h) for (x in 0 until o.w) {
            val sx = if (o.flipX) o.w - 1 - x else x
            val sy = if (o.flipY) o.h - 1 - y else y
            val v = u8(tiles, c + 0x20 + o.tile * unit + ((sy / 8) * (o.w / 8) + sx / 8) * 64 + (sy % 8) * 8 + sx % 8)
            if (v != 0) img.argb[(o.y - top + y) * img.width + o.x - left + x] = colors.getOrElse(v) { 0 }
        }
        return img
    }

    // ---- The game's words ----

    /** One cart's descriptions, each in its table's order; empty lists on Japan's cart (its text uses kanji we don't read). */
    class Words(
        val items: List<String> = emptyList(), val moves: List<String> = emptyList(), val abilities: List<String> = emptyList(),
        val skills: List<String> = emptyList(), val episodes: List<String> = emptyList(), val episodeTexts: List<String> = emptyList(),
    )

    @Volatile
    var words: Words? = null
        private set

    fun itemDescription(id: Int): String = words?.items?.getOrNull(id).orEmpty()
    fun moveDescription(id: Int): String = words?.moves?.getOrNull(id).orEmpty()
    fun abilityDescription(id: Int): String = words?.abilities?.getOrNull(id).orEmpty()
    fun skillDescription(id: Int): String = words?.skills?.getOrNull(id).orEmpty()
    fun episodeName(id: Int): String = words?.episodes?.getOrNull(id).orEmpty()
    fun episodeText(id: Int): String = words?.episodeTexts?.getOrNull(id).orEmpty()

    private const val CACHE = "$DIR/words-v1-"
    private const val SEP = '\u001E'

    /** Reads [rom]'s words into [words], from its own cache in [dir] when there is one (and its link table, [Conquest.maxLinks]). */
    fun loadText(rom: Path, dir: Path) {
        val (code, read) = withRomFile(rom) { f ->
            val header = f.readFully(0, 0x200)
            val code = header.decodeToString(0x0C, 0x10)
            if (!isCart(code)) return@withRomFile null
            NdsArt.file(f, header, "data/BaseBushouMaxSyncTable.dat")?.takeIf(Conquest::looksLikeLinks)?.let { Conquest.maxLinks = it }
            val cache = dir / "$CACHE$code.txt"
            if (cache.isFile) parse(cache.readText())?.let { return@withRomFile code to it }
            code to readWords(code) { NdsArt.file(f, header, "data/MSG.DAT") }.also { cache.writeTextAtomically(format(it)) }
        } ?: return
        words = read
        Logs.i("ConquestArt: $code's words read (${read.items.size} items)")
    }

    private fun format(w: Words) = listOf(w.items, w.moves, w.abilities, w.skills, w.episodes, w.episodeTexts)
        .joinToString("\n") { l -> l.joinToString(SEP.toString()) }

    private fun parse(text: String): Words? {
        val l = text.split('\n').map { line -> if (line.isEmpty()) emptyList() else line.split(SEP) }
        return if (l.size == 6) Words(l[0], l[1], l[2], l[3], l[4], l[5]) else null
    }

    /**
     * MSG.DAT: {offset, size} pairs up to an empty one; each block XORed from its start with "MsgLinker Ver1.00", then a
     * count, that many offsets and the messages. The lists run on from one block into the next.
     */
    internal fun readWords(code: String, msg: () -> ByteArray?): Words {
        if (code == Conquest.JP_CODE) return Words()
        val b = msg() ?: return Words()
        val blocks = ArrayList<List<String>>()
        var i = 0
        while (i + 8 <= b.size && s32(b, i) != 0) {
            val at = s32(b, i)
            val size = s32(b, i + 4)
            i += 8
            // Only the first six blocks hold what the companion shows.
            if (blocks.size == 6) break
            if (at < 0 || at + size > b.size) return Words()
            blocks += messages(ByteArray(size) { k -> (b[at + k].toInt() xor KEY[k % KEY.length].code).toByte() })
        }
        fun run(block: Int, from: Int, count: Int): List<String> {
            val out = ArrayList<String>(count)
            var bl = block
            var at = from
            while (out.size < count && bl < blocks.size) {
                if (at >= blocks[bl].size) { bl++; at = 0; continue }
                out += blocks[bl][at++]
            }
            return out
        }
        return Words(
            items = run(3, 218, 126), moves = run(3, 32, 123), abilities = run(2, 171, 98), skills = run(3, 155, 63),
            episodes = run(5, 9, Conquest.EPISODES), episodeTexts = run(4, 221, Conquest.EPISODES),
        )
    }

    private const val KEY = "MsgLinker Ver1.00"

    private fun messages(b: ByteArray): List<String> {
        val n = s32(b, 0)
        if (n !in 1..2000) return emptyList()
        return List(n) { k ->
            val from = s32(b, 4 + 4 * k)
            plain(b, from, if (k + 1 < n) s32(b, 8 + 4 * k) else b.size)
        }
    }

    /** One message's words on a line, its codes left out: 01 x (the box), 05 x x (what follows it), 1B x [y] (colour, face, wait). */
    private fun plain(b: ByteArray, from: Int, to: Int): String {
        val text = ArrayList<Byte>(to - from)
        var i = from
        while (i < to) {
            when (val c = u8(b, i)) {
                0 -> break
                0x01 -> i += 2
                0x05 -> i += 3
                0x0A, 0x0D -> { text += ' '.code.toByte(); i++ }
                0x1B -> i += when (u8(b, i + 1).toChar()) { 'c', 'f', 's', 'w' -> 3; '@' -> 5; else -> 2 }
                else -> {
                    text += b[i]
                    i++
                    // A two-byte character goes whole.
                    if ((c in 0x81..0x9F || c in 0xE0..0xFC) && i < to) text += b[i++]
                }
            }
        }
        return conquestText(text.toByteArray(), 0, text.size, japanese = false).replace(Regex(" +"), " ")
    }
}
