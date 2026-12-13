package com.pokedaisy.app.companion.data

import okio.Path

/**
 * Pokemon Battle Revolution's Pokemon faces (Wii; docs/plans/battle-revolution.md, "Pokemon icons"): the round portraits
 * its party screen and battle passes show, rebuilt from the player's own disc into rom-art - never bundled - as the
 * companion's party icons ([activeMonSpriteDir] while [battleRevolution] runs).
 *
 * Where they are (read off the US disc, 2026-11-25): `menu_face.fsys`, an FSYS archive (Genius Sonority's, as in
 * Colosseum / XD) of LZSS-packed textures, each 8-bit colour-indexed in GX's 8 x 4 tiles with a 256-colour RGB5A3
 * palette: 48 x 96 (the face on top, its shiny colours under it) or 96 x 96 (two frames of a blink side by side). Which
 * file is which species: `common.fsys`'s file 0x1D9D, a table of 16-byte records per species from BULBASAUR on (then the
 * forms), each the male face's file id, a picture's, the female face's and its picture's (the type byte 0x0C after each).
 */
object PbrArt {
    /** Under rom-art: `<species>.png` (48 x 48) and `shiny/<species>.png`; the female faces under [FEMALE] the same way
     * (the male face again where the game draws them alike). */
    const val FACES = "wii/pbr/faces"
    const val FEMALE = "female"

    /** The two archives [extract] reads off the disc, and the table's file. */
    const val FACE_ARCHIVE = "menu_face.fsys"
    const val TABLE_ARCHIVE = "common.fsys"
    const val TABLE_FILE = 0x1D9D

    /** A face's side, in pixels. */
    const val FACE = 48

    /** Bump when what [extract] writes changes (the marker beside the faces). */
    private const val VERSION = 2
    private const val MARKER = "$FACES/.done"

    /** The disc's faces are in [dir] already (this [VERSION]). */
    fun extracted(dir: Path): Boolean = runCatching {
        (dir / MARKER).readText().trim() == "v$VERSION"
    }.getOrDefault(false)

    /** Writes every species' face (1..493) from the two archives' bytes into [dir]; false when they don't read. */
    fun extract(faceArchive: ByteArray, tableArchive: ByteArray, dir: Path): Boolean {
        val table = Fsys.files(tableArchive)[TABLE_FILE] ?: return false
        val faces = Fsys.files(faceArchive)
        val ids = faceIds(table)
        val femaleIds = faceIds(table, female = true)
        if (ids.size < SPECIES) return false
        var wrote = 0
        for (species in 1..SPECIES) {
            for ((sub, id) in listOf("" to ids[species - 1], "$FEMALE/" to (femaleIds.getOrNull(species - 1) ?: ids[species - 1]))) {
                val tex = faces[id] ?: continue
                val img = GxTexture.decode(tex) ?: continue
                write(dir, "$FACES/$sub$species.png", img.crop(0, 0, FACE, FACE).png())
                if (img.height >= 2 * FACE) write(dir, "$FACES/${sub}shiny/$species.png", img.crop(0, FACE, FACE, FACE).png())
                if (sub.isEmpty()) wrote++
            }
        }
        if (wrote < SPECIES) return false
        write(dir, MARKER, "v$VERSION".encodeToByteArray())
        return true
    }

    private const val SPECIES = 493

    /** The species table's male faces (or [female] ones, a record's third word), in order (BULBASAUR first): its
     * header's count at 0, records from the offset at 8. */
    internal fun faceIds(table: ByteArray, female: Boolean = false): List<Int> {
        if (table.size < 0x10) return emptyList()
        val count = u32(table, 0).toInt()
        val start = u32(table, 8).toInt()
        val at = if (female) 8 else 0
        return (0 until count).map { start + it * 16 }.takeWhile { it + 16 <= table.size }.map { u16(table, it + at) }
    }

    private fun write(dir: Path, path: String, bytes: ByteArray) {
        (dir / path).writeAtomically(bytes)
    }

    private fun RomArt.Image.crop(x: Int, y: Int, w: Int, h: Int): RomArt.Image {
        val out = RomArt.Image(w, h)
        for (row in 0 until h) for (col in 0 until w) {
            val sx = x + col
            val sy = y + row
            if (sx < width && sy < height) out.argb[row * w + col] = argb[sy * width + sx]
        }
        return out
    }
}

/** Genius Sonority's FSYS archives (Colosseum, XD, Battle Revolution): files by their id, unpacked. */
internal object Fsys {
    /** Every file of [archive] by id; an archive that isn't one gives none. */
    fun files(archive: ByteArray): Map<Int, ByteArray> {
        if (archive.size < 0x60 || archive.decodeToString(0, 4) != "FSYS") return emptyMap()
        val count = u32(archive, 0x0C).toInt()
        val table = u32(archive, 0x40).toInt()
        val out = HashMap<Int, ByteArray>()
        for (k in 0 until count) {
            val at = table + 4 * k
            if (at + 4 > archive.size) break
            val e = u32(archive, at).toInt()
            if (e + 0x18 > archive.size) continue
            val id = u16(archive, e)
            val off = u32(archive, e + 4).toInt()
            val size = u32(archive, e + 8).toInt()
            val packed = (u32(archive, e + 0x0C) and 0x80000000L) != 0L
            val body = if (packed && off + 0x10 <= archive.size && archive.decodeToString(off, off + 4) == "LZSS") {
                val csize = u32(archive, e + 0x14).toInt()
                Lzss.unpack(archive, off + 0x10, minOf(archive.size, off + 0x10 + csize), size)
            } else if (off + size <= archive.size) archive.copyOfRange(off, off + size) else continue
            out[id] = body
        }
        return out
    }
}

/** Okumura's LZSS (4 KB window, 3-18 bytes a copy, flags LSB first, 1 = a literal), as Genius Sonority packs. */
internal object Lzss {
    fun unpack(src: ByteArray, from: Int, to: Int, size: Int): ByteArray {
        val window = ByteArray(4096)
        var r = 4096 - 18
        val out = ByteArray(size)
        var n = 0
        var i = from
        var flags = 0
        while (n < size && i < to) {
            flags = flags ushr 1
            if (flags and 0x100 == 0) flags = (src[i++].toInt() and 0xFF) or 0xFF00
            if (i >= to) break
            if (flags and 1 != 0) {
                val c = src[i++]
                out[n++] = c
                window[r] = c
                r = (r + 1) and 4095
            } else {
                if (i + 1 >= to) break
                val a = src[i++].toInt() and 0xFF
                val b = src[i++].toInt() and 0xFF
                val pos = a or ((b and 0xF0) shl 4)
                val len = (b and 0x0F) + 3
                for (k in 0 until len) {
                    if (n >= size) break
                    val c = window[(pos + k) and 4095]
                    out[n++] = c
                    window[r] = c
                    r = (r + 1) and 4095
                }
            }
        }
        return out
    }
}

/** The GX textures Battle Revolution's menus use: 8-bit indexed (8 x 4 tiles) with a 256-colour RGB5A3 palette. */
internal object GxTexture {
    /** Width, height at 0 / 2; the pixels' offset at 0x28, the palette's at 0x48. Null when it isn't that kind. */
    fun decode(tex: ByteArray): RomArt.Image? {
        if (tex.size < 0x80) return null
        val w = u16(tex, 0)
        val h = u16(tex, 2)
        val data = u32(tex, 0x28).toInt()
        val pal = u32(tex, 0x48).toInt()
        if (w == 0 || h == 0 || data + w * h > tex.size || pal + 512 > tex.size) return null
        val colors = IntArray(256) { rgb5a3(u16(tex, pal + 2 * it)) }
        val img = RomArt.Image(w, h)
        var i = data
        for (ty in 0 until h step 4) for (tx in 0 until w step 8) for (y in 0 until 4) for (x in 0 until 8) {
            val px = tx + x
            val py = ty + y
            if (px < w && py < h) img.argb[py * w + px] = colors[tex[i].toInt() and 0xFF]
            i++
        }
        return img
    }

    /** A colour as ARGB: top bit set = RGB555 opaque, else 3 bits of alpha over RGB444. */
    fun rgb5a3(v: Int): Int {
        if (v and 0x8000 != 0) {
            val r = (v shr 10) and 31
            val g = (v shr 5) and 31
            val b = v and 31
            return (0xFF shl 24) or ((r * 255 / 31) shl 16) or ((g * 255 / 31) shl 8) or (b * 255 / 31)
        }
        val a = (v shr 12) and 7
        val r = (v shr 8) and 15
        val g = (v shr 4) and 15
        val b = v and 15
        return ((a * 255 / 7) shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
    }
}

private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
private fun u32(b: ByteArray, o: Int): Long = (u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong()
