package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * ASK FOR SUPPORT: the website's game request form (pokedaisy.com/feedback), its fields filled through the
 * URL's #hash like the website's ROM check does (RomCheck.astro's formLink) - the file's name, game code,
 * size and SHA-1. Only those, and a hash never reaches the server: the page posts it to GitHub's Game
 * requests discussions when the player sends it (or links there for a GitHub account).
 */
object RomSupportRequestUrl {
    private const val FORM = "https://pokedaisy.com/feedback/"

    /** Builds the pre-filled feedback URL from already-extracted ROM identity fields. */
    fun build(
        name: String,
        gameCode: String?,
        revision: Int?,
        isGameBoy: Boolean,
        size: Long,
        sha1: String?,
    ): String {
        val code = gameCode?.takeIf { c -> c.all { it in 'A'..'Z' || it in '0'..'9' } }
        val fields = linkedMapOf(
            "game" to name,
            "game_code" to when {
                isGameBoy -> "Game Boy"
                code != null -> "$code (rev ${revision ?: 0})"
                else -> ""
            },
            "size" to size.toString(),
            "sha1" to (sha1 ?: ""),
        )
        return FORM + "#" + fields.entries.joinToString("&") { (k, v) -> "$k=${percentEncode(v)}" }
    }

    /** Reads [rom]'s header, size and SHA-1 (blocking: call off the UI thread). */
    fun forPath(rom: Path, sha1: String? = null): String {
        val reader = RomIdentityReader.forPath(rom)
        val isGb = reader.isGameBoy()
        val isNds = reader.isNds()
        val header = if (isGb) null else reader.header(nds = isNds)
        val size = runCatching { FileSystem.SYSTEM.metadataOrNull(rom)?.size }.getOrNull() ?: 0L
        val baseName = rom.name.substringBeforeLast('.')
        return build(
            name = baseName,
            gameCode = header?.first,
            revision = header?.second,
            isGameBoy = isGb,
            size = size,
            sha1 = sha1 ?: reader.sha1(),
        )
    }

    private fun percentEncode(s: String): String {
        val bytes = s.encodeToByteArray()
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code || c in '0'.code..'9'.code ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '*'.code
            ) {
                out.append(c.toChar())
            } else {
                out.append('%')
                out.append(HEX[c ushr 4])
                out.append(HEX[c and 0xF])
            }
        }
        return out.toString()
    }

    private const val HEX = "0123456789ABCDEF"
}
