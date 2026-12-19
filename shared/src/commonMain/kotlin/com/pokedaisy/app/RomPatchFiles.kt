package com.pokedaisy.app

import com.pokedaisy.app.companion.data.Crc32
import com.pokedaisy.app.companion.data.romCrc32
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import okio.Source
import okio.buffer
import okio.use

/** The same checksum lookup and safe output file for the library's patch flows. */
object RomPatchFiles {
    /** Base ROMs a patch is often for, by CRC32 (checked on the player's own dumps): the name "not found" gives. */
    val KNOWN_BASES: Map<Long, String> = mapOf(
        0xDD88761CL to "Pokémon FireRed (USA)",
        0x84EE4776L to "Pokémon FireRed (USA, Europe) (Rev 1)",
        0xD69C96CCL to "Pokémon LeafGreen (USA)",
        0xDAFFECECL to "Pokémon LeafGreen (USA, Europe) (Rev 1)",
        0x1F1C08FBL to "Pokémon Emerald (USA, Europe)",
        0x61641576L to "Pokémon Ruby (USA, Europe) (Rev 1)",
        0xAEAC73E6L to "Pokémon Ruby (USA, Europe) (Rev 2)",
        0xBAFEDAE5L to "Pokémon Sapphire (USA, Europe) (Rev 1)",
        0x9CC4410EL to "Pokémon Sapphire (USA, Europe) (Rev 2)",
        0x9F7FDD53L to "Pokémon Red (USA, Europe)",
        0xD6DA8A1AL to "Pokémon Blue (USA, Europe)",
        0x7D527D62L to "Pokémon Yellow (USA, Europe)",
        0xEE6F5188L to "Pokémon Crystal (USA)",
        0x3358E30AL to "Pokémon Crystal (USA, Europe) (Rev 1)",
        0xBB6DD80CL to "Pokémon Crystal (Australia)",
        0x6BDE3C3EL to "Pokémon Gold (USA, Europe)",
        0x8AD48636L to "Pokémon Silver (USA, Europe)",
    )

    private val outputLock = SynchronizedObject()

    fun <T> findBase(candidates: List<T>, size: Long, crc: Long, sizeOf: (T) -> Long,
                     crcOf: (T) -> Long, cached: (T) -> Boolean = { false },
                     onProgress: (Float) -> Unit = {}): T? {
        val sized = candidates.filter { runCatching { sizeOf(it) }.getOrNull() == size }.sortedBy { !cached(it) }
        sized.forEachIndexed { index, candidate ->
            val checksum = runCatching { crcOf(candidate) }.getOrNull()
            onProgress((index + 1f) / sized.size)
            if (checksum == crc) return candidate
        }
        return null
    }

    /** The patched ROM's file name: the patch's, trimmed ("patched" when nothing is left), never a hidden file. */
    fun outputName(patchName: String, extension: String): String {
        val base = patchName.substringBeforeLast('.').replace('/', '_').replace('\u0000', '_').trim()
        return "${base.ifEmpty { "patched" }}.$extension"
    }

    /** The patch in [source], its first bytes checked before the rest is read: picking the 128 MB ROM itself instead of its
     * patch read the whole of it, and ran the app out of memory (Crashlytics, 1.7.0). */
    fun readPatch(source: Source): ByteArray = source.use {
        val bytes = Buffer()
        while (bytes.size < 4) if (it.read(bytes, 4 - bytes.size) == -1L) break
        if (!BpsPatch.looksLikeBps(bytes.snapshot().toByteArray())) throw BpsPatch.Error(BpsPatch.Reason.NOT_BPS)
        while (bytes.size <= BpsPatch.MAX_BYTES) {
            val count = it.read(bytes, minOf(65536, BpsPatch.MAX_BYTES + 1 - bytes.size))
            if (count == -1L) return bytes.readByteArray()
        }
        throw BpsPatch.Error(BpsPatch.Reason.TOO_BIG)
    }

    data class Result(val path: Path, val existed: Boolean)

    fun apply(patch: BpsPatch, dir: Path, name: String, readBase: () -> Source, onProgress: (Float) -> Unit = {}): Result {
        if (patch.sourceSize > BpsPatch.MAX_BYTES - patch.targetSize) throw BpsPatch.Error(BpsPatch.Reason.TOO_BIG)
        onProgress(0f)
        val source = readBase().buffer().use {
            if (!it.request(patch.sourceSize)) throw BpsPatch.Error(BpsPatch.Reason.WRONG_SOURCE)
            val bytes = it.readByteArray(patch.sourceSize)
            if (!it.exhausted()) throw BpsPatch.Error(BpsPatch.Reason.WRONG_SOURCE)
            bytes
        }
        onProgress(0.1f)
        val target = patch.apply(source) { onProgress(0.1f + it * 0.8f) }
        return synchronized(outputLock) { publish(dir, name, target, patch.targetCrc, onProgress) }
    }

    private fun publish(dir: Path, name: String, bytes: ByteArray, checksum: Long, progress: (Float) -> Unit): Result {
        val files = FileSystem.SYSTEM
        files.createDirectories(dir)
        val extension = name.substringAfterLast('.')
        val stem = name.substringBeforeLast('.')
        var out = dir / name
        var next = 2
        while (files.exists(out)) {
            if (files.metadataOrNull(out)?.size == bytes.size.toLong() && runCatching { romCrc32(out) }.getOrNull() == checksum) {
                progress(1f)
                return Result(out, existed = true)
            }
            out = dir / "$stem (${next++}).$extension"
        }
        val temporary = dir / ".${out.name}.part"
        try {
            files.sink(temporary).buffer().use { sink ->
                var position = 0
                while (position < bytes.size) {
                    val count = minOf(1 shl 20, bytes.size - position)
                    sink.write(bytes, position, count)
                    position += count
                    progress(0.9f + 0.1f * position / bytes.size)
                }
            }
            files.atomicMove(temporary, out)
        } finally {
            runCatching { files.delete(temporary) }
        }
        progress(1f)
        return Result(out, existed = false)
    }

    /** A DS hack's xdelta patch runs to tens of MB; past this it isn't one. */
    const val XDELTA_MAX_BYTES = 512L shl 20
    private const val XDELTA_PROBE_WINDOWS = 4

    /** What [findXdeltaBase] found: the ROM every block rebuilds from, or the closest one and how far off it is. */
    class XdeltaMatch<T>(val base: T?, val closest: T?, val closestBad: Int)

    /**
     * The ROM [patch] was made from, among [candidates]. Each candidate that's big enough (and has a readable file path
     * from [pathOf]) is tried: a few windows first, then all of them for the ones that look right, the patch's own name
     * for its base first. A patch without checksums can't prove anything: null.
     */
    fun <T> findXdeltaBase(
        patch: XdeltaPatch,
        candidates: List<T>,
        pathOf: (T) -> Path?,
        nameWithoutExtOf: (T) -> String,
        sizeOf: (T) -> Long,
        secondary: () -> XdeltaPatch.Secondary? = { null },
        onProgress: (Float) -> Unit = {},
    ): XdeltaMatch<T> {
        if (!patch.checked) return XdeltaMatch(null, null, 0)
        val wanted = patch.sourceName?.substringBeforeLast('.')?.lowercase()
        val sized = candidates
            .mapNotNull { candidate ->
                val path = pathOf(candidate) ?: return@mapNotNull null
                val size = runCatching { sizeOf(candidate) }.getOrDefault(-1L)
                if (size < patch.sourceExtent) null else candidate to path
            }
            .sortedBy { (candidate, _) -> nameWithoutExtOf(candidate).lowercase() != wanted }
        val probe = minOf(XDELTA_PROBE_WINDOWS, patch.windows.size)
        var closest: T? = null
        var closestBad = Int.MAX_VALUE
        sized.forEachIndexed { index, (candidate, romPath) ->
            val from = index.toFloat() / sized.size
            val quick = runCatching {
                val sec = secondary()
                try {
                    patch.verify(romPath, probe, sec).size
                } finally {
                    (sec as? AutoCloseable)?.close()
                }
            }.getOrDefault(probe)
            if (quick * 2 <= probe) {
                val bad = runCatching {
                    val sec = secondary()
                    try {
                        patch.verify(romPath, secondary = sec) { onProgress(from + it / sized.size) }.size
                    } finally {
                        (sec as? AutoCloseable)?.close()
                    }
                }.getOrDefault(patch.windows.size)
                if (bad == 0) return XdeltaMatch(candidate, null, 0)
                if (bad < closestBad) { closest = candidate; closestBad = bad }
            }
            onProgress((index + 1f) / sized.size)
        }
        return XdeltaMatch(null, closest, if (closest == null) 0 else closestBad)
    }

    /**
     * [patch] applied to [base], written to [dir] as [name] like [apply]: a `.part` file first, every block checked as
     * it's written, the same ROM already there kept. Throws [XdeltaPatch.Error] or an IO error with nothing left.
     */
    fun applyXdelta(
        patch: XdeltaPatch,
        base: Path,
        dir: Path,
        name: String,
        secondary: XdeltaPatch.Secondary? = null,
        onProgress: (Float) -> Unit = {},
    ): Result {
        val files = FileSystem.SYSTEM
        files.createDirectories(dir)
        val temporary = dir / ".$name.part"
        try {
            val crc = Crc32()
            files.sink(temporary).buffer().use { out ->
                patch.apply(base, secondary, onProgress = { onProgress(it * 0.98f) }) { chunk ->
                    crc.update(chunk)
                    out.write(chunk)
                }
            }
            val writtenSize = files.metadata(temporary).size ?: -1L
            return synchronized(outputLock) {
                val stem = name.substringBeforeLast('.')
                val extension = name.substringAfterLast('.')
                var out = dir / name
                var next = 2
                while (files.exists(out)) {
                    if (files.metadataOrNull(out)?.size == writtenSize && runCatching { romCrc32(out) }.getOrNull() == crc.value) {
                        onProgress(1f)
                        return@synchronized Result(out, existed = true)
                    }
                    out = dir / "$stem (${next++}).$extension"
                }
                files.atomicMove(temporary, out)
                onProgress(1f)
                Result(out, existed = false)
            }
        } finally {
            (secondary as? AutoCloseable)?.close()
            runCatching { files.delete(temporary) }
        }
    }
}
