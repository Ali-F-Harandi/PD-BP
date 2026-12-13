package com.pokedaisy.app.wii

import java.io.File
import java.io.RandomAccessFile

/**
 * A Wii disc image, read from its header alone, without the native library (docs/plans/battle-revolution.md): whether
 * it is one and its game id. Never hashed or copied: discs are gigabytes, played in place.
 */
object WiiDisc {
    /** The file extensions a Wii disc image goes by (Dolphin's RVZ / WIA, a plain ISO, WBFS). */
    val EXTENSIONS = setOf("rvz", "wia", "iso", "wbfs")

    /** Pokemon Battle Revolution (USA). */
    const val BATTLE_REVOLUTION_USA = "RPBE01"

    /** The discs the app plays so far and their library names. */
    val TITLES = mapOf(BATTLE_REVOLUTION_USA to "Pokémon Battle Revolution")

    val SUPPORTED: Set<String> get() = TITLES.keys

    /** The Wii disc magic at 0x18 of the disc header. */
    private const val WII_MAGIC = 0x5D1C9EA3

    fun isDisc(f: File): Boolean = f.extension.lowercase() in EXTENSIONS && gameId(f) != null

    fun supported(f: File): Boolean = gameId(f) in SUPPORTED

    /**
     * The disc's game id (6 ASCII characters) when it's a Wii disc. The disc header (game id at 0, the Wii magic at
     * 0x18) is where each format keeps it: an ISO at 0, a WBFS after its 0x200-byte header, RVZ / WIA (magic "RVZ\u0001"
     * / "WIA\u0001") in the copy of it their disc struct holds at 0x58.
     */
    fun gameId(f: File): String? = runCatching {
        RandomAccessFile(f, "r").use { raf ->
            val head = ByteArray(0x80)
            raf.readFully(head, 0, 4)
            val magic = String(head, 0, 4, Charsets.ISO_8859_1)
            val at = when {
                magic == "RVZ\u0001" || magic == "WIA\u0001" -> 0x58L
                magic == "WBFS" -> 0x200L
                else -> 0L
            }
            raf.seek(at)
            raf.readFully(head)
            val wii = be32(head, 0x18) == WII_MAGIC
            val id = String(head, 0, 6, Charsets.US_ASCII)
            id.takeIf { wii && it.all { c -> c.isLetterOrDigit() } }
        }
    }.getOrNull()

    private fun be32(b: ByteArray, at: Int): Int = (0 until 4).fold(0) { v, i -> v shl 8 or (b[at + i].toInt() and 0xFF) }
}
