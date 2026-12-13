package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path
import okio.SYSTEM
import okio.Source
import okio.use

/**
 * Shared companion-support classification for GB, GBC, GBA, and DS ROMs.
 * Mirrors Android's `CompanionSupport` rules so both platforms badge ROMs identically
 * (`FULL`, `PARTIAL`, `UNSUPPORTED`, `BLOCKED`) without duplicating detection logic.
 * Blocking (may hash the ROM) — always call off the UI thread.
 */
object RomSupportClassifier {
    enum class Status { FULL, PARTIAL, UNSUPPORTED, BLOCKED }

    private val PMD_DS_CODES = setOf(PmdSky.GAME_CODE) + PmdTd.CODES

    /** Classify a raw ROM file on disk. */
    fun classify(path: Path): Status {
        val size = FileSystem.SYSTEM.metadataOrNull(path)?.size ?: return Status.UNSUPPORTED
        val reader = RomIdentityReader.forPath(path)
        return classify(
            reader = reader,
            size = size,
            readAt = { off, len ->
                runCatching {
                    FileSystem.SYSTEM.openReadOnly(path).use { it.readUpTo(off, len) }
                }.getOrNull()
            },
            openSource = { FileSystem.SYSTEM.source(path) },
        )
    }

    /** Classify a ROM given its [reader], byte [size], random-access [readAt], and [openSource]. */
    fun classify(
        reader: RomIdentityReader,
        size: Long,
        readAt: (Long, Int) -> ByteArray?,
        openSource: () -> Source,
    ): Status {
        if (listed(reader, size) != null) return Status.BLOCKED
        if (isSupported(reader, size, readAt, openSource)) return Status.FULL
        if (blocked(reader) != null) return Status.UNSUPPORTED
        val code = reader.gameCode()
        if (code == null || !BestEffort.canTry(code)) return Status.UNSUPPORTED
        val entry = BestEffortStore.load(reader.sha1()) ?: return Status.UNSUPPORTED
        return if (entry.full) Status.FULL else Status.PARTIAL
    }

    fun isSupported(
        reader: RomIdentityReader,
        size: Long,
        readAt: (Long, Int) -> ByteArray?,
        openSource: () -> Source,
    ): Boolean {
        if (reader.isGameBoy()) {
            return TelemetrySampler.GAME_BOY_SUPPORT && reader.sha1() in TelemetrySampler.SUPPORTED_GB_SHA1S
        }
        if (reader.isNds()) {
            val code = reader.ndsGameCode()
            val rev = reader.ndsRevision()
            return TelemetrySampler.ndsSupported(code, rev) ||
                (PmdRed.enabled && code in PMD_DS_CODES && rev == 0) ||
                (TelemetrySampler.NDS_SUPPORT && code == OriginHeartGold.CODE && OriginHeartGold.matches(readAt)) ||
                (TelemetrySampler.NDS_SUPPORT && code == BoundlessBlack2.CODE && BoundlessBlack2.matches(readAt))
        }
        val code = reader.gameCode() ?: return false
        if (code in TelemetrySampler.OTHER_RETAIL_CODES) {
            return size <= 0x1000000L && TelemetrySampler.otherRetailConfig(code, reader.revision() ?: -1) != null
        }
        if (code in TelemetrySampler.HACK_GAME_CODES) {
            return reader.sha1().let { it in TelemetrySampler.SUPPORTED_HACK_SHA1S && BlockedGames.forSha1(it) == null }
        }
        if (code == PmdRed.GAME_CODE) return PmdRed.enabled && PmdRed.known(reader.sha1(), europe = false)
        if (code == PmdRed.EU_CODE) return PmdRed.enabled && PmdRed.known(reader.sha1(), europe = true)
        if (code != "BPRE" && code != "BPEE") return false
        val sha1 = reader.sha1()
        if (BlockedGames.forSha1(sha1) != null) return false
        if (sha1 in TelemetrySampler.SUPPORTED_HACK_SHA1S) return true
        if (size > 0x1000000L) return false
        val rev = reader.revision()
        return sha1 in TelemetrySampler.RETAIL_SHA1S ||
            RetailDumps.matchStream(code, rev, size, openSource) != null ||
            RandomizedRetail.matchStream(code, rev, size, openSource) != null
    }

    fun blocked(reader: RomIdentityReader): BlockedGame? {
        if (BlockedGames.ALL.isEmpty() || reader.isGameBoy() || reader.isNds()) return null
        reader.gameCode() ?: return null
        return BlockedGames.forSha1(reader.sha1())
    }

    fun listed(reader: RomIdentityReader, size: Long): BlockedGame? {
        if (!BlockedGames.mayList(size)) return null
        if (reader.isGameBoy() || reader.isNds()) return null
        return BlockedGames.listedSha1(reader.sha1())
    }
}
