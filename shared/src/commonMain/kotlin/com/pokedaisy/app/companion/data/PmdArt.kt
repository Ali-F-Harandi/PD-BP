package com.pokedaisy.app.companion.data

import okio.Path

/**
 * Mystery Dungeon's own art, rebuilt from the player's cart (nothing bundled): the portraits ("kao" faces, 40x40) the
 * companion's TEAM shows, as the game shows them beside its text boxes.
 *
 * Red Rescue Team keeps them in its "monster" file archive (pret/pmd-red's gMonsterFileArchive: a `pksdir0` header,
 * a count and a table of {name, data} pointers): `kaoNNN` by species id, each a SIRO block pointing at a table of
 * {palette, picture} per emotion (the first is the plain face). A palette is 16 {r, g, b, 0x80}; a picture is AT4PX-
 * compressed 4bpp tiles, 5 x 5 of them (pret's decompress_at.c, ported in [decompressAt]). Only the species the story
 * gives a face (73 in Red) have one; the others get the companion's own drawing.
 */
object PmdArt {
    /** Bump when what [extractTo] writes changes (ROMs scanned before get scanned again). */
    private const val VERSION = 1
    const val PORTRAIT_SIZE = 40

    /** The art path of [species]' portrait (the running game's ids), under RomArt's dir. */
    fun portraitPath(species: Int) = when (activeGame) {
        GameKind.PMD_SKY -> skyPortraitPath("pmd/sky", species)
        GameKind.PMD_TIME, GameKind.PMD_DARKNESS -> skyPortraitPath("pmd/td", species)
        else -> "pmd/red/kao/$species.png"
    }

    private fun skyPortraitPath(dir: String, species: Int) = "$dir/kao/$species.png"

    /** Where an Explorers cart's portraits go, by its header's game code; null for any other cart. */
    fun explorersDir(code: String?): String? = when (code) {
        PmdSky.GAME_CODE -> "pmd/sky"
        // Time and Darkness, US and European, carry the same kaomado.kao byte for byte: one folder.
        in PmdTd.CODES -> "pmd/td"
        else -> null
    }

    /**
     * Explorers of Sky's faces (and Time / Darkness', the same file), from its FONT/kaomado.kao: 160 bytes an entity (40
     * emotions' offsets, the first the plain face; 0 or negative = none), each face 16 {r, g, b} then the same AT4PX tiles
     * as Red's. Female forms (600 on) have their own entries.
     */
    fun prefetchSky(filesDir: Path, rom: Path) {
        background("pokedaisy-pmd-sky-art") {
            runCatching {
                val wrote = extractSkyTo(rom, RomArt.dir(filesDir))
                if (wrote.isNotEmpty()) RomArt.announce()
            }.onFailure { Logs.w("PmdArt: Sky's portraits failed", it) }
            runCatching { loadItemText(RomArt.dir(filesDir), rom) }.onFailure { Logs.w("PmdArt: item text failed", it) }
        }
    }

    /** Writes [rom]'s portraits into [dir] if it's Explorers of Sky / Time / Darkness (US; once per [VERSION]); returns the paths written. */
    fun extractSkyTo(rom: Path, dir: Path): List<String> = withRomFile(rom) { f ->
        val header = f.readFully(0, 0x200)
        val base = explorersDir(ascii(header, 0x0C, 4)) ?: return@withRomFile emptyList()
        val marker = dir / "$base/scanned-v$VERSION"
        if (marker.isFile) return@withRomFile emptyList()
        val kao = NdsArt.file(f, header, "FONT/kaomado.kao") ?: return@withRomFile emptyList()
        val wrote = ArrayList<String>()
        for ((species, img) in skyPortraits(kao)) {
            val path = skyPortraitPath(base, species)
            (dir / path).writeAtomically(img.png())
            wrote += path
        }
        if (wrote.isNotEmpty()) marker.writeText(wrote.size.toString())
        wrote
    }

    /** Every entity's plain face in a kaomado.kao, by its id. */
    fun skyPortraits(kao: ByteArray): Map<Int, RomArt.Image> {
        val out = LinkedHashMap<Int, RomArt.Image>()
        for (species in 1 until kao.size / 160) {
            val at = u32(kao, species * 160).toInt()
            if (at <= 0 || at + 48 >= kao.size) continue
            val colors = IntArray(16) { k ->
                val o = at + 3 * k
                (0xFF shl 24) or ((kao[o].toInt() and 0xFF) shl 16) or ((kao[o + 1].toInt() and 0xFF) shl 8) or (kao[o + 2].toInt() and 0xFF)
            }
            val px = runCatching { decompressAt(kao, at + 48) }.getOrNull() ?: continue
            if (px.size >= 800) out[species] = tiles(px, colors)
        }
        return out
    }

    /** Rebuilds the portraits in the background when [rom] is Red Rescue Team and they aren't cached yet. */
    fun prefetch(filesDir: Path, rom: Path) {
        background("pokedaisy-pmd-art") {
            runCatching {
                val bytes = readRomFile(rom)
                val wrote = extractTo(bytes, RomArt.dir(filesDir))
                if (wrote.isNotEmpty()) RomArt.announce()
                loadItemText(RomArt.dir(filesDir), rom, redRom = bytes)
            }.onFailure { Logs.w("PmdArt: failed", it) }
        }
    }

    // ---- Item descriptions ----

    /** The running cart's item descriptions (its own words, cached by [loadItemText]), and which cart's they are. */
    @kotlin.concurrent.Volatile
    private var itemText: Pair<String, Map<Int, String>>? = null

    /** [item]'s description in the running game, one line ("" until its cart has been read, or for an item without one). */
    fun itemDescription(item: Int): String {
        val (dir, text) = itemText ?: return ""
        val running = when (activeGame) {
            GameKind.PMD_RED -> "pmd/red"
            GameKind.PMD_SKY -> "pmd/sky"
            GameKind.PMD_TIME, GameKind.PMD_DARKNESS -> "pmd/td"
            else -> return ""
        }
        return if (dir == running) text[item].orEmpty() else ""
    }

    /**
     * Reads [rom]'s item descriptions into memory: from `<dir>/items.txt` (one `id<TAB>text` a line), else from the cart -
     * Red's `itempara` file ([redItemText]), an Explorers cart's MESSAGE/text_e.str ([explorersItemText]) - written there
     * first. The games' prose, so never bundled: like the portraits, rebuilt from the player's own cart.
     */
    fun loadItemText(dir: Path, rom: Path, redRom: ByteArray? = null) {
        val base = if (redRom != null) "pmd/red" else withRomFile(rom) { f -> explorersDir(ascii(f.readFully(0, 0x200), 0x0C, 4)) } ?: return
        val cache = dir / "$base/items.txt"
        val text = if (cache.isFile) {
            cache.readText().lineSequence().mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else line.substring(0, tab).toIntOrNull()?.let { it to line.substring(tab + 1) }
            }.toMap()
        } else {
            val read = if (redRom != null) redItemText(redRom) else withRomFile(rom) { f ->
                NdsArt.file(f, f.readFully(0, 0x200), "MESSAGE/text_e.str")?.let { explorersItemText(it) }.orEmpty()
            }
            if (read.isNotEmpty()) cache.writeTextAtomically(read.entries.joinToString("\n") { "${it.key}\t${it.value}" })
            read
        }
        if (text.isNotEmpty()) itemText = base to text
    }

    /**
     * Red Rescue Team's descriptions: its system archive's `itempara` (pret/pmd-red's gItemParametersData: 0x20-byte
     * ItemDataEntry, the description's pointer at +0x10), in the game's codes: `#n` a line break, `#cX` / `#CX` a colour,
     * `#r` / `#R` back to white, `~XX` a character by its code. The European cart (five languages) leaves those pointers
     * empty and keeps each language's in a table of its own: the English one is the table whose first pointer is item 0's
     * "No information available." ([englishDescriptionTable]).
     */
    fun redItemText(rom: ByteArray): Map<Int, String> {
        val file = archiveFile(rom, "itempara") ?: return emptyMap()
        if (ascii(rom, file, 4) != "SIRO") return emptyMap()
        val table = (u32(rom, file + 4) - ROM).toInt()
        val english = if (u32(rom, table + 0x20 + 0x10) == 0L) englishDescriptionTable(rom) ?: return emptyMap() else -1
        val out = LinkedHashMap<Int, String>()
        // As many as Red has items (pmd-red's NUMBER_OF_ITEM_IDS: what itemNamesPmdRed holds).
        for (id in 0..itemNamesPmdRed.keys.max()) {
            val at = if (english >= 0) u32(rom, english + 4 * id) - ROM else {
                val e = table + 0x20 * id
                if (u32(rom, e) - ROM !in 0 until rom.size) break
                u32(rom, e + 0x10) - ROM
            }
            if (at !in 0 until rom.size) continue
            val raw = StringBuilder()
            var i = at.toInt()
            while (i < rom.size && rom[i].toInt() != 0 && raw.length < 600) raw.append((rom[i++].toInt() and 0xFF).toChar())
            val text = raw.toString()
                .replace(Regex("#[cC]."), "").replace(Regex("#[rR]"), "").replace("#n", " ")
                .replace(Regex("~([0-9a-fA-F]{2})")) { cp1252(it.groupValues[1].toInt(16)).toString() }
            out[id] = tidy(text)
        }
        return out
    }

    /** Where the European Red's English descriptions' pointer table starts: the pointer to its "No information available." */
    private fun englishDescriptionTable(rom: ByteArray): Int? {
        val text = indexOf(rom, "No information available.".encodeToByteArray(), 0).takeIf { it >= 0 } ?: return null
        val word = ROM + text
        for (o in 0 until rom.size - 8 step 4) {
            // The first of a run of text pointers: the next one (item 1's) points into the ROM too.
            if (u32(rom, o) == word && u32(rom, o + 4) - ROM in 0 until rom.size) return o
        }
        return null
    }

    /**
     * An Explorers cart's descriptions (Sky, Time, Darkness: MESSAGE/text_e.str, a u32 offset per string): the long ones,
     * one per item in item order, start at the "No information available." after the item names ("Stick" - 1, as many as
     * there are up to the moves' "Iron Tail"). Its tags go: `[CS:X]..[CR]` colours, `[M:..]` icons, `[LS:n]word[LE]` a glossary
     * link (the word kept), `[K]` a wait.
     */
    fun explorersItemText(str: ByteArray): Map<Int, String> {
        val n = (u32(str, 0) / 4).toInt()
        if (n <= 0 || n > 100_000) return emptyMap()
        fun at(i: Int): String {
            val start = u32(str, 4 * i).toInt()
            val sb = StringBuilder()
            var k = start
            while (k in str.indices && str[k].toInt() != 0) sb.append((str[k++].toInt() and 0xFF).toChar())
            return sb.toString()
        }
        val strings = (0 until n).map { at(it) }
        val names = strings.indexOf("Stick") - 1
        val count = strings.indexOf("Iron Tail") - 1 - names
        if (names < 0 || count <= 0) return emptyMap()
        val start = (names + count until n).firstOrNull { untag(strings[it]) == "No information available." } ?: return emptyMap()
        if (start + count > n) return emptyMap()
        return (0 until count).associateWith { tidy(untag(strings[start + it])) }.filterValues { it.isNotEmpty() }
    }

    private fun untag(s: String) = s.replace(Regex("\\[[^\\]]*\\]"), "")
        .replace(Regex("~([0-9a-fA-F]{2})")) { cp1252(it.groupValues[1].toInt(16)).toString() }

    /** One line: the game's breaks become spaces. */
    private fun tidy(s: String) = s.replace('\n', ' ').replace(Regex(" {2,}"), " ").trim()

    /** A `~XX` character: ASCII, the curly quotes as straight ones, the rest Latin-1. */
    private fun cp1252(c: Int): Char = when (c) {
        0x91, 0x92 -> '\''
        0x93, 0x94 -> '"'
        else -> c.toChar()
    }

    /** A file of [rom]'s `pksdir0` archives by name: its offset in [rom]. */
    private fun archiveFile(rom: ByteArray, name: String): Int? {
        val magic = byteArrayOf(0x70, 0x6B, 0x73, 0x64, 0x69, 0x72, 0x30, 0)
        var i = 0
        while (true) {
            i = indexOf(rom, magic, i)
            if (i < 0) return null
            val count = u32(rom, i + 8)
            val entries = u32(rom, i + 12) - ROM
            if (count in 1..4999 && entries in 0..(rom.size - count * 8L)) {
                for (k in 0 until count.toInt()) {
                    if (cString(rom, u32(rom, entries.toInt() + 8 * k) - ROM) != name) continue
                    val data = u32(rom, entries.toInt() + 8 * k + 4) - ROM
                    if (data in 0 until rom.size) return data.toInt()
                }
            }
            i += magic.size
        }
    }

    /** Writes [rom]'s portraits into [dir] if it's Red Rescue Team (once per [VERSION]); returns the paths written. */
    fun extractTo(rom: ByteArray, dir: Path): List<String> {
        // The US cart or the European one (the same 73 faces, the same archive).
        if (rom.size < 0xB0 || ascii(rom, 0xAC, 4).let { it != PmdRed.GAME_CODE && it != PmdRed.EU_CODE }) return emptyList()
        val marker = dir / "pmd/red/scanned-v$VERSION"
        if (marker.isFile) return emptyList()
        val wrote = ArrayList<String>()
        for ((species, img) in portraits(rom)) {
            val path = portraitPath(species)
            (dir / path).writeAtomically(img.png())
            wrote += path
        }
        if (wrote.isNotEmpty()) marker.writeText(wrote.size.toString())
        return wrote
    }

    /** Every species' plain portrait in [rom], by species id. */
    fun portraits(rom: ByteArray): Map<Int, RomArt.Image> {
        val files = monsterArchive(rom) ?: return emptyMap()
        val out = LinkedHashMap<Int, RomArt.Image>()
        for ((name, at) in files) {
            if (!name.startsWith("kao")) continue
            val species = name.removePrefix("kao").toIntOrNull() ?: continue
            runCatching { portrait(rom, at) }.getOrNull()?.let { out[species] = it }
        }
        return out
    }

    /** The file archive holding the `kao` files: name -> file offset in [rom]. */
    internal fun monsterArchive(rom: ByteArray): Map<String, Int>? {
        val magic = byteArrayOf(0x70, 0x6B, 0x73, 0x64, 0x69, 0x72, 0x30, 0)   // "pksdir0\0"
        var i = 0
        while (true) {
            i = indexOf(rom, magic, i)
            if (i < 0) return null
            val count = u32(rom, i + 8)
            val entries = u32(rom, i + 12) - ROM
            if (count in 1..4999 && entries in 0..(rom.size - count * 8L)) {
                val files = HashMap<String, Int>()
                for (k in 0 until count.toInt()) {
                    val name = cString(rom, u32(rom, entries.toInt() + 8 * k) - ROM) ?: continue
                    val data = u32(rom, entries.toInt() + 8 * k + 4) - ROM
                    if (data in 0 until rom.size) files[name] = data.toInt()
                }
                if (files.keys.any { it.startsWith("kao") }) return files
            }
            i += magic.size
        }
    }

    /** A SIRO block's first portrait (the plain face) as a 40x40 image; null when it has none. */
    private fun portrait(rom: ByteArray, at: Int): RomArt.Image? {
        if (ascii(rom, at, 4) != "SIRO") return null
        val table = (u32(rom, at + 4) - ROM).toInt()
        val pal = u32(rom, table) - ROM
        val gfx = u32(rom, table + 4) - ROM
        if (pal !in 0 until rom.size || gfx !in 0 until rom.size) return null
        val colors = IntArray(16) { k ->
            val o = pal.toInt() + 4 * k
            (0xFF shl 24) or ((rom[o].toInt() and 0xFF) shl 16) or ((rom[o + 1].toInt() and 0xFF) shl 8) or (rom[o + 2].toInt() and 0xFF)
        }
        val px = decompressAt(rom, gfx.toInt()) ?: return null
        if (px.size < 800) return null
        return tiles(px, colors)
    }

    /** 5 x 5 4bpp tiles (low nibble the left pixel) in [colors]: a 40x40 portrait. */
    private fun tiles(px: ByteArray, colors: IntArray): RomArt.Image {
        val img = RomArt.Image(PORTRAIT_SIZE, PORTRAIT_SIZE)
        for (t in 0 until 25) {
            val tx = t % 5
            val ty = t / 5
            for (y in 0 until 8) for (x in 0 until 8) {
                val b = px[t * 32 + y * 4 + x / 2].toInt() and 0xFF
                val v = if (x and 1 == 1) b shr 4 else b and 0xF
                img.argb[(ty * 8 + y) * PORTRAIT_SIZE + tx * 8 + x] = colors[v]
            }
        }
        return img
    }

    /**
     * pret/pmd-red's DecompressAT (decompress_at.c): an AT4PX / AT3PX block at [at] in [src]. Each flag byte's bits pick,
     * high bit first, a literal byte or a command; nine of the commands (by the header's own numbers) write two bytes of
     * nibble patterns, the rest copy [command] bytes from up to 4 KB back.
     */
    fun decompressAt(src: ByteArray, at: Int): ByteArray? {
        fun b(i: Int) = src[at + i].toInt() and 0xFF
        val tag = ascii(src, at, 4)
        val start = when (tag) { "AT4P" -> 0x12; "AT3P" -> 0x10; else -> return null }
        val length = b(5) or (b(6) shl 8)
        if (b(4) == 'N'.code) return ByteArray(length) { src[at + 7 + it] }
        val flags = IntArray(9) { b(7 + it) + 3 }
        val out = ArrayList<Byte>(1024)
        var cur = start
        var bit = 8
        var current = 0
        while (cur < length) {
            if (bit == 8) { current = b(cur++); bit = 0 }
            if (current and 0x80 == 0) {
                var command = (b(cur) shr 4) + 3
                for (n in 0 until 9) if (command == flags[n]) command = 0x1F - n
                val c = b(cur) and 0xF
                val pattern = when (command) {
                    0x1F -> intArrayOf(c, c, c, c)
                    0x1E -> intArrayOf(c, c + 1, c + 1, c + 1)
                    0x1D -> intArrayOf(c, c - 1, c, c)
                    0x1C -> intArrayOf(c, c, c - 1, c)
                    0x1B -> intArrayOf(c, c, c, c - 1)
                    0x1A -> intArrayOf(c, c - 1, c - 1, c - 1)
                    0x19 -> intArrayOf(c, c + 1, c, c)
                    0x18 -> intArrayOf(c, c, c + 1, c)
                    0x17 -> intArrayOf(c, c, c, c + 1)
                    else -> null
                }
                if (pattern != null) {
                    out += (((pattern[0] and 0xF) shl 4) or (pattern[1] and 0xF)).toByte()
                    out += (((pattern[2] and 0xF) shl 4) or (pattern[3] and 0xF)).toByte()
                    cur++
                } else {
                    var from = ((b(cur) and 0xF) shl 8) + b(cur + 1) + out.size - 0x1000
                    cur += 2
                    repeat(command) {
                        if (from !in out.indices) return null
                        out += out[from++]
                    }
                }
            } else out += src[at + cur++]
            bit++
            current = current shl 1
        }
        return out.toByteArray()
    }

    private const val ROM = 0x08000000L

    private fun ascii(b: ByteArray, at: Int, len: Int): String =
        if (at < 0 || at + len > b.size) "" else buildString { for (i in 0 until len) append((b[at + i].toInt() and 0xFF).toChar()) }

    private fun u32(b: ByteArray, o: Int): Long =
        if (o < 0 || o + 4 > b.size) -1L
        else (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun cString(b: ByteArray, at: Long): String? {
        if (at !in 0 until b.size) return null
        val sb = StringBuilder()
        for (i in 0 until 32) {
            val o = (at + i).toInt()
            if (o >= b.size) return null
            val c = b[o].toInt() and 0xFF
            if (c == 0) return sb.toString().ifEmpty { null }
            sb.append(c.toChar())
        }
        return null
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray, from: Int): Int {
        outer@ for (i in from..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
