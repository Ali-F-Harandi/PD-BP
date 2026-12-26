package com.pokedaisy.app.companion.data

import okio.buffer
import okio.*

/** Header and fingerprint rules shared by raw files and Android's archive reader. Reads never require a core. */
class RomIdentityReader(
    private val readAtSource: (Long, Int) -> ByteArray?,
    private val openSource: () -> Source,
) {
    /** Where the host keeps a file's SHA-1 ([sha1]): handed the hashing, it answers without it when it has that file's. */
    var keptSha1: (hash: () -> String?) -> String? = { it() }
    private fun readAt(at: Long, count: Int) = runCatching { readAtSource(at, count) }.getOrNull()
    private fun code(at: Long) = readAt(at, 4)?.takeIf { it.size == 4 }?.let(::asciiString)
    fun gameCode(): String? = code(0xAC)
    /** The DS header's game code, as the app reads the cart by it ([dsCartCode]). */
    fun ndsGameCode(): String? = code(0x0C)?.let { own -> readAt(0, 0x30)?.takeIf { it.size == 0x30 }?.let { dsCartCode(it, ::readAt) } ?: own }
    fun revision(): Int? = readAt(0xBC, 1)?.firstOrNull()?.toInt()?.and(0xFF)
    fun ndsRevision(): Int? = readAt(0x1E, 1)?.firstOrNull()?.toInt()?.and(0xFF)
    /** A Platinum cart whose save the SAVE EDITOR reads ([NdsArt.platinumSave]). */
    fun ndsPlatinumSave(): Boolean = ndsGameCode()?.takeIf { it.startsWith("CPU") }
        ?.let { NdsArt.platinumSave(it, ndsRevision() ?: -1, ::readAt) } == true
    fun header(nds: Boolean = false): Pair<String, Int>? {
        val bytes = readAt(if (nds) 0x0C else 0xAC, if (nds) 0x13 else 0x11) ?: return null
        val rev = if (nds) 0x12 else 0x10
        if (bytes.size <= rev) return null
        return (if (nds) ndsGameCode() ?: return null else asciiString(bytes, 0, 4)) to (bytes[rev].toInt() and 0xFF)
    }
    fun isGameBoy(): Boolean = readAt(0x104, 4)?.contentEquals(GB_LOGO_START) == true
    fun isGameBoyColor(): Boolean = readAt(0x143, 1)?.firstOrNull()?.toInt()?.and(0xFF) == 0xC0
    fun isNds(): Boolean = readAt(0x15C, 2)?.let {
        it.size == 2 && it[0] == 0x56.toByte() && it[1] == 0xCF.toByte()
    } == true
    /**
     * A DS cart dumped with its secure area still encrypted (No-Intro's usual DS sets): the cores boot with FreeBIOS,
     * which has no key to decrypt it, so the game never starts (a white screen). A decrypted secure area starts with
     * 0xE7FFDEFF twice, as ndstool and every hack's patcher leave it. Only a cart whose ARM9 code sits in the secure
     * area (0x4000 .. 0x7FFF) has one.
     */
    fun ndsSecureAreaEncrypted(): Boolean {
        if (!isNds()) return false
        val h = readAt(0x20, 4)?.takeIf { it.size == 4 } ?: return false
        val arm9 = (h[0].toLong() and 0xFF) or ((h[1].toLong() and 0xFF) shl 8) or
            ((h[2].toLong() and 0xFF) shl 16) or ((h[3].toLong() and 0xFF) shl 24)
        if (arm9 !in 0x4000L until 0x8000L) return false
        val s = readAt(arm9, 8)?.takeIf { it.size == 8 } ?: return false
        return !s.contentEquals(DECRYPTED_SECURE_AREA)
    }
    /**
     * A DS dump cut shorter than the game it holds: the header's used ROM size (0x80) runs past the file's end, so the
     * game stops on a black screen once it reads there (a 256 MB White 2 "apfix" file, 293 MB used, in-app report
     * PD-XSDC33, 2026-12-05). A trimmed dump ends exactly at that size, so it passes.
     */
    fun ndsCutShort(): Boolean {
        if (!isNds()) return false
        val h = readAt(0x80, 4)?.takeIf { it.size == 4 } ?: return false
        val used = (h[0].toLong() and 0xFF) or ((h[1].toLong() and 0xFF) shl 8) or
            ((h[2].toLong() and 0xFF) shl 16) or ((h[3].toLong() and 0xFF) shl 24)
        if (used <= 0x4000) return false
        return readAt(used - 1, 1)?.size != 1
    }
    fun looksLikeRom(): Boolean = readAt(0xB2, 1)?.firstOrNull() == 0x96.toByte() ||
        (TelemetrySampler.GAME_BOY_SUPPORT && isGameBoy()) || (TelemetrySampler.NDS_SUPPORT && isNds())
    fun headerTitle(): String? = cartridgeTitle(0xA0)
    fun ndsTitle(): String? = cartridgeTitle(0x00)
    private fun cartridgeTitle(at: Long): String? = readAt(at, 12)?.takeIf { it.size == 12 }?.let {
        asciiString(it).trimEnd('\u0000', ' ').takeIf { title -> title.all { c -> c in ' '..'~' } }
    }
    fun ndsHeaderTitle(): String? = readAt(0x00, 12)?.takeIf { it.size == 12 }?.let {
        asciiString(it).substringBefore('\u0000').trimEnd().takeIf { title ->
            title.isNotEmpty() && title.all { c -> c in ' '..'~' }
        }
    }
    fun gameBoyRevision(): Int? = readAt(0x14C, 1)?.firstOrNull()?.toInt()?.and(0xFF)
    fun gameBoyTitle(): String? = readAt(0x134, 16)?.let { bytes ->
        // In a Color header the last byte is the mode flag rather than part of the title.
        val size = if (bytes.size == 16 && bytes[15].toInt() and 0x80 != 0) 15 else bytes.size
        asciiString(bytes, 0, size).substringBefore('\u0000').trimEnd().takeIf { title ->
            title.isNotEmpty() && title.all { it in ' '..'~' }
        }
    }
    fun sha1(): String? = keptSha1 { digest { HashingSource.sha1(it) } }
    /** The whole file (a hack's save rules are read from it once: [com.pokedaisy.app.companion.data.save.Gen3SaveReader]). */
    fun readAll(): ByteArray? = runCatching { openSource().buffer().use { it.readByteArray() } }.getOrNull()
    fun md5(): String? = digest { HashingSource.md5(it) }
    fun raHash(): String? = if (isNds()) ndsRaHash() else md5()
    fun raConsole(): Int = when {
        isNds() -> 18
        isGameBoy() -> if (isGameBoyColor()) 6 else 4
        else -> 5
    }

    /** rcheevos' DS hash: header + ARM9 + ARM7 + zero-padded icon/title block, after any SuperCard header. */
    fun ndsRaHash(): String? = runCatching {
        fun read(at: Long, count: Int) = readAt(at, count)?.copyOf(count) ?: ByteArray(count)
        var base = 0L
        var h = (readAt(0, 512) ?: return@runCatching null).copyOf(512)
        fun u8(i: Int) = h[i].toInt() and 0xFF
        if (u8(0) == 0x2E && u8(1) == 0 && u8(2) == 0 && u8(3) == 0xEA &&
            u8(0xB0) == 0x44 && u8(0xB1) == 0x46 && u8(0xB2) == 0x96 && u8(0xB3) == 0) {
            base = 512; h = read(base, 512)
        }
        fun u32(i: Int): Long = u8(i).toLong() or (u8(i + 1).toLong() shl 8) or
            (u8(i + 2).toLong() shl 16) or (u8(i + 3).toLong() shl 24)
        val arm9Size = u32(0x2C); val arm7Size = u32(0x3C)
        if (arm9Size + arm7Size > 16L shl 20) return@runCatching null
        val hash = HashingSink.md5(blackholeSink())
        hash.buffer().use { sink ->
            sink.write(h, 0, 0x160)
            sink.write(read(base + u32(0x20), arm9Size.toInt()))
            sink.write(read(base + u32(0x30), arm7Size.toInt()))
            sink.write(read(base + u32(0x68), 0xA00))
            sink.flush(); hash.hash.hex()
        }
    }.getOrNull()

    private fun digest(hashing: (Source) -> HashingSource): String? = runCatching {
        hashing(openSource()).use { source ->
            val buffer = Buffer()
            while (source.read(buffer, 1L shl 16) != -1L) buffer.clear()
            source.hash.hex()
        }
    }.getOrNull()

    companion object {
        private val GB_LOGO_START = byteArrayOf(0xCE.toByte(), 0xED.toByte(), 0x66, 0x66)
        /** 0xE7FFDEFF twice, little-endian: a decrypted secure area's first 8 bytes ([ndsSecureAreaEncrypted]). */
        private val DECRYPTED_SECURE_AREA = byteArrayOf(
            0xFF.toByte(), 0xDE.toByte(), 0xFF.toByte(), 0xE7.toByte(), 0xFF.toByte(), 0xDE.toByte(), 0xFF.toByte(), 0xE7.toByte())
        fun forPath(path: Path): RomIdentityReader = RomIdentityReader(
            readAtSource = { at, count -> FileSystem.SYSTEM.openReadOnly(path).use { file -> file.readUpTo(at, count) } },
            openSource = { FileSystem.SYSTEM.source(path) })
    }
}
