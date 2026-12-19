package com.pokedaisy.app.n3ds

import java.io.File
import java.io.RandomAccessFile

/**
 * A 3DS cart image (`.3ds` / `.cci`: NCSD; or `.cxi`, its game partition alone: an NCCH, as decryption tools write it),
 * read from its header alone: whether it is one, its title id and whether its contents are decrypted (only those play:
 * PokeDaisy never has the console's keys). A compressed one (`.zcci`, Azahar's Z3DS: [Z3dsFile]) the same, its header
 * decoded by libpokedaisy's zstd; a plain one needs no native code.
 */
object N3dsCart {
    /** The file extensions a 3DS cart image goes by, compressed ([Z3dsFile]) included. */
    val EXTENSIONS = setOf("3ds", "cci", "cxi") + Z3dsFile.EXTENSIONS

    /** Compressed (`.zcci`): Azahar plays it, but what rebuilds or reads a whole cart (PATCH A ROM) needs a plain one. */
    fun compressed(f: File): Boolean = f.extension.lowercase() in Z3dsFile.EXTENSIONS

    /** Pokemon X (USA, every language on the cart). */
    const val POKEMON_X_USA = 0x0004000000055D00L

    /** Pokemon Y (USA): X's code and memory, its own version's Pokemon (2026-11-15: every address X's, headless). */
    const val POKEMON_Y_USA = 0x0004000000055E00L

    /** Pokemon Omega Ruby / Alpha Sapphire (USA, Rev 2 carts): X's engine, their own addresses. */
    const val POKEMON_OR_USA = 0x000400000011C400L
    const val POKEMON_AS_USA = 0x000400000011C500L

    /** Pokemon Sun / Moon (USA): Gen 7. */
    const val POKEMON_SUN_USA = 0x0004000000164800L
    const val POKEMON_MOON_USA = 0x0004000000175E00L

    /** Pokemon Ultra Sun / Ultra Moon: one title id each for the US and Europe carts (CTR-P-A2AA / A2BA), every language
     * on both. Sun / Moon's engine at its own addresses (docs/3DS_GAMES_PLAN.md "Ultra Sun / Ultra Moon"). */
    const val POKEMON_ULTRA_SUN = 0x00040000001B5000L
    const val POKEMON_ULTRA_MOON = 0x00040000001B5100L

    /**
     * X Legacy / Y Legacy v1.0: hacks of X / Y built by PATCH A ROM ([XyLegacyPatch]) under title ids of their own,
     * so each keeps its own save. X's update 1.5 code with the hack's changes: their own addresses.
     */
    const val POKEMON_X_LEGACY = 0x000400000E4C3100L
    const val POKEMON_Y_LEGACY = 0x000400000E4C3200L

    /** The carts the app plays so far (docs/3DS_GAMES_PLAN.md) and the game each one is. */
    val KINDS = mapOf(
        POKEMON_X_USA to com.pokedaisy.app.companion.data.GameKind.POKEMON_X,
        POKEMON_Y_USA to com.pokedaisy.app.companion.data.GameKind.POKEMON_Y,
        POKEMON_X_LEGACY to com.pokedaisy.app.companion.data.GameKind.POKEMON_X,
        POKEMON_Y_LEGACY to com.pokedaisy.app.companion.data.GameKind.POKEMON_Y,
        POKEMON_OR_USA to com.pokedaisy.app.companion.data.GameKind.POKEMON_OMEGA_RUBY,
        POKEMON_AS_USA to com.pokedaisy.app.companion.data.GameKind.POKEMON_ALPHA_SAPPHIRE,
        POKEMON_SUN_USA to com.pokedaisy.app.companion.data.GameKind.POKEMON_SUN,
        POKEMON_MOON_USA to com.pokedaisy.app.companion.data.GameKind.POKEMON_MOON,
        POKEMON_ULTRA_SUN to com.pokedaisy.app.companion.data.GameKind.POKEMON_ULTRA_SUN,
        POKEMON_ULTRA_MOON to com.pokedaisy.app.companion.data.GameKind.POKEMON_ULTRA_MOON,
    )

    val SUPPORTED: Set<Long> get() = KINDS.keys

    /** The game a cart's title id is; X for one the app doesn't know (never reached: only [SUPPORTED] carts boot). */
    fun kindOf(titleId: Long) = KINDS[titleId] ?: com.pokedaisy.app.companion.data.GameKind.POKEMON_X

    class Header(val titleId: Long, val decrypted: Boolean)

    fun isCart(f: File): Boolean = f.extension.lowercase() in EXTENSIONS && header(f) != null

    /**
     * The NCSD header: "NCSD" at 0x100, the media (title) id at 0x108, the partition table at 0x120 (offset, size in
     * 0x200-byte units). Decrypted = the first partition's NCCH has the NoCrypto flag (flags[7] bit 2, NCCH +0x18F).
     * A `.cxi` is that NCCH from the file's start: "NCCH" at 0x100, the program (title) id at 0x118.
     */
    fun header(f: File): Header? = runCatching {
        if (compressed(f)) {
            if (Z3dsFile.header(f)?.underlyingMagic != "NCSD") return null
            val h = Z3dsFile.head(f, 0x200) ?: return null
            // The first partition is at 0x4000 on every real cart: one past 16 MB isn't decoded.
            return headerOf(h) { at -> if (at > MAX_COMPRESSED_NCCH) null else Z3dsFile.head(f, (at + 0x200).toInt())?.copyOfRange(at.toInt(), at.toInt() + 0x200) }
        }
        RandomAccessFile(f, "r").use { raf ->
            val h = ByteArray(0x200)
            raf.readFully(h)
            headerOf(h) { at ->
                ByteArray(0x200).also { raf.seek(at); raf.readFully(it) }
            }
        }
    }.getOrNull()

    /** [header] from the image's first 0x200 bytes, [ncchAt] reading the 0x200 at an offset (the first NCCH's header). */
    internal fun headerOf(h: ByteArray, ncchAt: (Long) -> ByteArray?): Header? {
        if (String(h, 0x100, 4, Charsets.US_ASCII) == "NCCH") return Header(le64(h, 0x118), decrypted = (h[0x18F].toInt() and 0x04) != 0)
        if (String(h, 0x100, 4, Charsets.US_ASCII) != "NCSD") return null
        val titleId = le64(h, 0x108)
        val part0 = le32(h, 0x120).toLong() and 0xFFFFFFFFL
        val ncch = ncchAt(part0 * 0x200) ?: return null
        if (String(ncch, 0x100, 4, Charsets.US_ASCII) != "NCCH") return null
        return Header(titleId, decrypted = (ncch[0x18F].toInt() and 0x04) != 0)
    }

    private const val MAX_COMPRESSED_NCCH = 16L * 1024 * 1024

    fun supported(f: File): Boolean = header(f)?.let { it.decrypted && it.titleId in SUPPORTED } == true

    private fun le32(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun le64(b: ByteArray, o: Int) = (le32(b, o).toLong() and 0xFFFFFFFFL) or (le32(b, o + 4).toLong() shl 32)
}
