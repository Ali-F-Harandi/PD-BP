package com.pokedaisy.app

import com.pokedaisy.app.companion.data.RomIdentityReader
import java.io.File
import okio.source

/** Android's archive-aware file adapter; all header/fingerprint rules live in the common reader. */
object RomIdentity {
    internal fun reader(rom: File) = RomIdentityReader(
        readAtSource = { at, count -> RomArchive.readAt(rom, at, count) },
        openSource = { RomArchive.open(rom).source() }).apply { keptSha1 = { hash -> keptSha1(rom, hash) } }

    /** A file's SHA-1, kept by path, size and time while the app runs: a scan asks it of one game up to three times (is it
     * supported, blocked, its name), and each was the whole file read again off a slow SD card. Never a failed read. */
    private fun keptSha1(rom: File, hash: () -> String?): String? {
        val key = "${rom.absolutePath}:${rom.length()}:${rom.lastModified()}"
        synchronized(sha1s) { sha1s[key]?.let { return it } }
        return hash()?.also { synchronized(sha1s) { sha1s[key] = it } }
    }
    private val sha1s = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > NDS_SEEN_MAX
    }
    fun gameCode(rom: File) = reader(rom).gameCode()
    fun isGameBoy(rom: File) = reader(rom).isGameBoy()
    fun isGameBoyColor(rom: File) = reader(rom).isGameBoyColor()
    /** Kept by path, size and time ([ndsSeen]): every library card asks it (through [SavesLocation.saveFor]), and for a
     * zipped or 7z game each answer opened the archive, a 7z building its decoder too. A header that can't be read (a slow
     * card, a file still being copied) goes by the file's name and isn't kept: it made a DS game a GBA one (PD-S4KNJR). */
    fun isNds(rom: File): Boolean {
        val key = "${rom.absolutePath}:${rom.length()}:${rom.lastModified()}"
        synchronized(ndsSeen) { ndsSeen[key]?.let { return it } }
        if (!headerReadable(rom)) return rom.extension.equals("nds", ignoreCase = true)
        val res = reader(rom).isNds()
        synchronized(ndsSeen) { ndsSeen[key] = res }
        return res
    }
    /** Whether [rom]'s header (to the DS logo's checksum, past every other console's) reads at all right now. */
    fun headerReadable(rom: File): Boolean = runCatching { RomArchive.readAt(rom, 0x15CL, 2) }.getOrNull()?.size == 2
    /** At most [NDS_SEEN_MAX] answers, the least recently asked going first. */
    private val ndsSeen = object : LinkedHashMap<String, Boolean>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > NDS_SEEN_MAX
    }
    private const val NDS_SEEN_MAX = 1024
    fun ndsGameCode(rom: File) = reader(rom).ndsGameCode()
    fun ndsRevision(rom: File) = reader(rom).ndsRevision()
    fun looksLikeRom(rom: File) = reader(rom).looksLikeRom()
    fun headerTitle(rom: File) = reader(rom).headerTitle()
    fun revision(rom: File) = reader(rom).revision()
    fun header(rom: File, nds: Boolean = false) = reader(rom).header(nds)
    fun sha1(rom: File) = reader(rom).sha1()
    fun md5(rom: File) = reader(rom).md5()
    fun raHash(rom: File) = reader(rom).raHash()
    fun raConsole(rom: File) = reader(rom).raConsole()
    fun ndsRaHash(rom: File) = reader(rom).ndsRaHash()
    fun ndsSecureAreaEncrypted(rom: File) = reader(rom).ndsSecureAreaEncrypted()
    fun ndsCutShort(rom: File) = reader(rom).ndsCutShort()
}
