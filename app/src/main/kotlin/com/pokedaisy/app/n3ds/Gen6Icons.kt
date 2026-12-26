package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.Gen5Lz
import com.pokedaisy.app.companion.data.RomArt
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pokemon X / Y's party icons, rebuilt from the player's own cart (never bundled): RomFS `a/0/9/3`, a GARC of 945
 * LZ11-compressed icons. Each one: u16 ?, u16 colour count, that many RGBA5551 colours (bit 0 the alpha), then the
 * pixels in 8 x 8 tiles of Morton (Z) order over a 64 x 32 texture - 4 bits each, high nibble first, or a byte each
 * when there are more than 16 colours (8 of them: Pidgeot's...); the icon is its top-left 40 x 30. Written into
 * rom-art as `<index>.png` under [DIR], each a 40 x 80 sheet (the party slots' two square frames, the icon in both).
 * Which icon a Pokemon has is [Gen6IconTable]'s.
 */
object Gen6Icons {
    const val DIR = "n3ds/pokemonx/icons"
    private const val VERSION = 1
    private const val W = 40
    private const val H = 30

    /** [index]'s icon as a party-slot sheet's asset path. */
    fun asset(index: Int): String = "$DIR/$index.png"

    /** Writes [cart]'s icons into [dir] once (a marker keeps the cart's size and [VERSION]); true when it wrote them.
     * Each game into its own folder ([N3dsLayout.artDir]): X and Y share theirs. */
    fun extractTo(cart: File, dir: File, layout: N3dsLayout = N3dsLayout.XY): Boolean {
        val marker = File(dir, "${layout.artDir}/icons-built")
        val stamp = "v$VERSION ${cart.length()}"
        if (marker.isFile && runCatching { marker.readText() }.getOrNull() == stamp) return false
        val files = RomFs(cart).use { fs -> fs.read(layout.iconPath) }?.let { Gen6Text.garcFiles(it) } ?: return false
        var wrote = 0
        files.forEachIndexed { i, f ->
            val img = (if (layout.iconsGen7) decode7(f) else decode(f)) ?: return@forEachIndexed
            write(dir, layout.iconAsset(i), sheet(img).png())
            wrote++
        }
        if (wrote == 0) return false
        marker.parentFile?.mkdirs()
        marker.writeText(stamp)
        return true
    }

    /** Writes [cart]'s item pictures into [dir] once, each under its own number in the archive ([N3dsLayout.itemIconAsset]);
     * true when it wrote them. */
    fun extractItemsTo(cart: File, dir: File, layout: N3dsLayout): Boolean {
        val path = layout.itemIconPath ?: return false
        val marker = File(dir, "${layout.artDir}/items-built")
        val stamp = "v$VERSION ${cart.length()}"
        if (marker.isFile && runCatching { marker.readText() }.getOrNull() == stamp) return false
        val files = RomFs(cart).use { fs -> fs.read(path) }?.let { Gen6Text.garcFiles(it) } ?: return false
        var wrote = 0
        files.forEachIndexed { i, f ->
            val img = (if (layout.iconsGen7) decodeItem7(f) else decodeItem(f)) ?: return@forEachIndexed
            write(dir, layout.itemIconAsset(i), img.png())
            wrote++
        }
        if (wrote == 0) return false
        marker.parentFile?.mkdirs()
        marker.writeText(stamp)
        return true
    }

    /** How many pictures [N3dsLayout.itemIconPath] holds (what [Gen6Code] checks its table against); 0 = none. */
    fun itemIconCount(cart: File, layout: N3dsLayout): Int =
        layout.itemIconPath?.let { p -> runCatching { RomFs(cart).use { it.read(p) }?.let { Gen6Text.garcFiles(it).size } }.getOrNull() } ?: 0

    /**
     * An item's picture: the species icons' file (a palette, then indices in 8 x 8 Morton tiles) at the size its CLIM
     * footer gives (30 x 30 in a texture of the next powers of two); null when it isn't one.
     */
    fun decodeItem(file: ByteArray): RomArt.Image? {
        val d = if (file.isNotEmpty() && file[0].toInt() == 0x11) Gen5Lz.decompress(file) ?: return null else file
        val foot = d.size - 0x28
        if (foot < 8 || String(d, foot, 4, Charsets.US_ASCII) != "CLIM") return null
        val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        val w = b.getShort(foot + 0x1C).toInt() and 0xFFFF
        val h = b.getShort(foot + 0x1E).toInt() and 0xFFFF
        if (w !in 8..128 || h !in 8..128) return null
        val n = b.getShort(2).toInt() and 0xFFFF
        if (n == 0 || n > 256 || d.size < 4 + 2 * n) return null
        val wide = n > 16
        val pal = IntArray(n) { i ->
            val v = b.getShort(4 + 2 * i).toInt() and 0xFFFF
            if (v and 1 == 0) 0 else (0xFF shl 24) or (c5(v shr 11) shl 16) or (c5(v shr 6) shl 8) or c5(v shr 1)
        }
        fun pow2(v: Int): Int { var p = 8; while (p < v) p *= 2; return p }
        val across = pow2(w) / 8
        val down = pow2(h) / 8
        val base = 4 + 2 * n
        val img = RomArt.Image(w, h)
        for (t in 0 until across * down) {
            val tx = (t % across) * 8
            val ty = (t / across) * 8
            for (i in 0 until 64) {
                val k = if (wide) base + t * 64 + i else base + t * 32 + i / 2
                val byte = if (k < d.size) d[k].toInt() and 0xFF else 0
                val idx = if (wide) byte else if (i and 1 == 1) byte and 0xF else byte shr 4
                val x = tx + ((i and 1) or ((i shr 1) and 2) or ((i shr 2) and 4))
                val y = ty + (((i shr 1) and 1) or ((i shr 2) and 2) or ((i shr 3) and 4))
                if (x < w && y < h && idx < n) img.argb[y * w + x] = pal[idx]
            }
        }
        return img
    }

    /**
     * Sun / Moon's item picture: a BFLIM like their species icons ([decode7]), 32 x 32 RGBA5551 in 8 x 8 Morton tiles,
     * stored turned the same way: picture(x, y) = stored[row x][column 31 - y].
     */
    fun decodeItem7(file: ByteArray): RomArt.Image? {
        val d = if (file.isNotEmpty() && file[0].toInt() == 0x11) Gen5Lz.decompress(file) ?: return null else file
        val foot = d.size - 0x28
        val side = 32
        if (foot < side * side * 2 || String(d, foot, 4, Charsets.US_ASCII) != "FLIM") return null
        val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        fun stored(y: Int, x: Int): Int {
            val t = (y / 8) * (side / 8) + x / 8
            val ix = x % 8
            val iy = y % 8
            var i = 0
            for (bit in 0 until 3) i = i or (((ix shr bit) and 1) shl (2 * bit)) or (((iy shr bit) and 1) shl (2 * bit + 1))
            val v = b.getShort((t * 64 + i) * 2).toInt() and 0xFFFF
            return if (v and 1 == 0) 0 else (0xFF shl 24) or (c5(v shr 11) shl 16) or (c5(v shr 6) shl 8) or c5(v shr 1)
        }
        val img = RomArt.Image(side, side)
        for (y in 0 until side) for (x in 0 until side) img.argb[y * side + x] = stored(x, side - 1 - y)
        return img
    }

    /** One icon file (compressed or not) as 40 x 30 ARGB; null when it isn't one. */
    fun decode(file: ByteArray): RomArt.Image? {
        val d = if (file.isNotEmpty() && file[0].toInt() == 0x11) Gen5Lz.decompress(file) ?: return null else file
        if (d.size < 4) return null
        val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        val n = b.getShort(2).toInt() and 0xFFFF
        if (n == 0 || n > 256 || d.size < 4 + 2 * n) return null
        val wide = n > 16
        val pal = IntArray(n) { i ->
            val v = b.getShort(4 + 2 * i).toInt() and 0xFFFF
            if (v and 1 == 0) 0
            else (0xFF shl 24) or (c5(v shr 11) shl 16) or (c5(v shr 6) shl 8) or c5(v shr 1)
        }
        val base = 4 + 2 * n
        val img = RomArt.Image(W, H)
        for (t in 0 until 32) {
            val tx = (t % 8) * 8
            val ty = (t / 8) * 8
            for (i in 0 until 64) {
                val k = if (wide) base + t * 64 + i else base + t * 32 + i / 2
                val byte = if (k < d.size) d[k].toInt() and 0xFF else 0
                val idx = if (wide) byte else if (i and 1 == 1) byte and 0xF else byte shr 4
                val x = tx + ((i and 1) or ((i shr 1) and 2) or ((i shr 2) and 4))
                val y = ty + (((i shr 1) and 1) or ((i shr 2) and 2) or ((i shr 3) and 4))
                if (x < W && y < H && idx < n) img.argb[y * W + x] = pal[idx]
            }
        }
        return img
    }

    /**
     * Sun / Moon's icon file (compressed or not): a BFLIM, 4096 bytes of RGBA5551 (bit 0 the alpha) then a 0x28-byte
     * footer ("FLIM"; 64 x 32, swizzle 4: stored turned, 32 wide x 64 tall in 8 x 8 Morton tiles). The icon (40 x 30) is
     * icon(x, y) = stored[row x + 12][column 30 - y]: pixel for pixel Gen 6's (Bulbasaur, 0 of 251 pixels apart).
     */
    fun decode7(file: ByteArray): RomArt.Image? {
        val d = if (file.isNotEmpty() && file[0].toInt() == 0x11) Gen5Lz.decompress(file) ?: return null else file
        val foot = d.size - 0x28
        if (foot < 0x1000 || String(d, foot, 4, Charsets.US_ASCII) != "FLIM") return null
        val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        val sw = 32
        // stored[y][x] for the 32 x 64 texture, from its Morton tiles (4 across, 8 down)
        fun stored(y: Int, x: Int): Int {
            val t = (y / 8) * (sw / 8) + x / 8
            val ix = x % 8
            val iy = y % 8
            var i = 0
            for (bit in 0 until 3) {
                i = i or (((ix shr bit) and 1) shl (2 * bit)) or (((iy shr bit) and 1) shl (2 * bit + 1))
            }
            val v = b.getShort((t * 64 + i) * 2).toInt() and 0xFFFF
            return if (v and 1 == 0) 0 else (0xFF shl 24) or (c5(v shr 11) shl 16) or (c5(v shr 6) shl 8) or c5(v shr 1)
        }
        val img = RomArt.Image(W, H)
        for (y in 0 until H) for (x in 0 until W) img.argb[y * W + x] = stored(x + 12, 30 - y)
        return img
    }

    private fun c5(v: Int) = (v and 31) * 255 / 31

    /** The party slots' sheet: two square frames, the icon at the bottom of each (as a GBA icon stands). */
    internal fun sheet(icon: RomArt.Image): RomArt.Image {
        val out = RomArt.Image(W, W * 2)
        for (frame in 0 until 2) for (y in 0 until H) {
            System.arraycopy(icon.argb, y * W, out.argb, (frame * W + (W - H) + y) * W, W)
        }
        return out
    }

    private fun write(dir: File, path: String, bytes: ByteArray) {
        val out = File(dir, path)
        out.parentFile?.mkdirs()
        val tmp = File(out.path + ".tmp")
        tmp.writeBytes(bytes)
        tmp.renameTo(out)
    }
}
