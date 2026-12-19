@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.RomPatchFiles
import com.pokedaisy.app.XdeltaPatch
import com.pokedaisy.app.companion.ui.RomPatchFlow
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.free
import kotlinx.cinterop.get
import kotlinx.cinterop.invoke
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use
import platform.Foundation.NSTemporaryDirectory
import platform.posix.RTLD_LAZY
import platform.posix.dlopen
import platform.posix.dlsym

/**
 * iOS patch dispatch for [RomPatchFlow]: inspects the picked file's header to route `.xdelta` patches through
 * [XdeltaPatch] + [RomPatchFiles] (with Apple `libcompression` LZMA/XZ secondary decoding) and `.bps` patches through
 * the standard BPS flow.
 */
internal object IosRomPatches {
    fun start(
        flow: RomPatchFlow,
        picked: Path,
        games: () -> List<String>,
        outputDir: Path,
        labelOf: (String) -> String,
    ) {
        val fileName = picked.name
        val head = readHead(picked)
        if (XdeltaPatch.looksLikeXdelta(head)) {
            flow.startOther { xdelta(stageXdelta(picked), fileName, games, outputDir, labelOf) }
        } else {
            flow.start(fileName) { FileSystem.SYSTEM.source(picked) }
        }
    }

    private fun readHead(path: Path): ByteArray = runCatching {
        FileSystem.SYSTEM.openReadOnly(path).use { handle ->
            val buf = ByteArray(4)
            val n = handle.read(0L, buf, 0, 4)
            if (n <= 0) ByteArray(0) else buf.copyOf(n)
        }
    }.getOrDefault(ByteArray(0))

    /** Copies the picker's temporary file into our own cache so it stays readable while matching & applying. */
    private fun stageXdelta(picked: Path): Path {
        val files = FileSystem.SYSTEM
        val cacheDir = NSTemporaryDirectory().toPath() / "pokedaisy-patches"
        files.createDirectories(cacheDir)
        runCatching { files.list(cacheDir).forEach { runCatching { files.delete(it) } } }
        val copy = cacheDir / "patch.xdelta"
        val size = files.metadataOrNull(picked)?.size ?: -1L
        if (size > RomPatchFiles.XDELTA_MAX_BYTES) throw RomPatchFlow.Refused(RomPatchFlow.messageFor(XdeltaPatch.Reason.DAMAGED))
        files.source(picked).buffer().use { input ->
            files.sink(copy).buffer().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > RomPatchFiles.XDELTA_MAX_BYTES) {
                        runCatching { files.delete(copy) }
                        throw RomPatchFlow.Refused(RomPatchFlow.messageFor(XdeltaPatch.Reason.DAMAGED))
                    }
                    out.write(buf, 0, n)
                }
            }
        }
        return copy
    }

    private fun xdelta(
        copy: Path,
        fileName: String,
        games: () -> List<String>,
        outputDir: Path,
        labelOf: (String) -> String,
    ): RomPatchFlow.Other {
        val patch = try {
            XdeltaPatch.open(copy)
        } catch (error: XdeltaPatch.Error) {
            runCatching { FileSystem.SYSTEM.delete(copy) }
            throw RomPatchFlow.Refused(RomPatchFlow.messageFor(error.reason))
        }
        if (patch.secondary != 0 && !(patch.secondary == XdeltaPatch.SECONDARY_LZMA && IosXdeltaLzma.available)) {
            runCatching { FileSystem.SYSTEM.delete(copy) }
            throw RomPatchFlow.Refused(RomPatchFlow.messageFor(XdeltaPatch.Reason.UNSUPPORTED))
        }
        val info = RomPatchFlow.xdeltaInfo(fileName, patch)
        var match: RomPatchFiles.XdeltaMatch<Path>? = null
        return RomPatchFlow.Other(
            info,
            find = { progress ->
                val files = FileSystem.SYSTEM
                val candidates = games().map { it.toPath() }
                val found = RomPatchFiles.findXdeltaBase(
                    patch = patch,
                    candidates = candidates,
                    pathOf = { it },
                    nameWithoutExtOf = { it.name.substringBeforeLast('.') },
                    sizeOf = { files.metadataOrNull(it)?.size ?: -1L },
                    secondary = { IosXdeltaLzma.forPatch(patch) },
                    onProgress = progress,
                )
                match = found
                found.base?.let { base ->
                    val ext = base.name.substringAfterLast('.').lowercase()
                    val name = RomPatchFiles.outputName(fileName, ext)
                    RomPatchFlow.Plan(
                        base = base,
                        baseLabel = labelOf(base.toString()),
                        dir = outputDir,
                        name = name,
                        check = RomPatchFlow.xdeltaCheck(patch),
                    )
                }
            },
            write = { plan, progress ->
                try {
                    val result = RomPatchFiles.applyXdelta(
                        patch = patch,
                        base = plan.base,
                        dir = plan.dir,
                        name = plan.name,
                        secondary = IosXdeltaLzma.forPatch(patch),
                        onProgress = progress,
                    )
                    RomPatchFlow.Result(
                        result.path,
                        result.existed,
                        RomPatchFlow.Support.LISTED,
                        labelOf(result.path.toString()),
                    )
                } catch (error: XdeltaPatch.Error) {
                    throw RomPatchFlow.Refused(RomPatchFlow.messageFor(error.reason))
                } finally {
                    runCatching { FileSystem.SYSTEM.delete(copy) }
                }
            },
            notFound = {
                val found = match
                RomPatchFlow.xdeltaNotFound(
                    patch = patch,
                    closestLabel = found?.closest?.let { labelOf(it.toString()) },
                    closestBad = found?.closestBad ?: 0,
                )
            },
        )
    }
}

/**
 * xdelta3's LZMA (.xz) secondary compression on iOS via Apple's system `libcompression.dylib` (`COMPRESSION_LZMA`).
 * Keeps one streaming decoder per section kind (data, instructions, addresses) for a single pass over the windows.
 */
internal class IosXdeltaLzma : XdeltaPatch.Secondary, AutoCloseable {
    private val streams = arrayOfNulls<CPointer<ULongVar>>(3)

    /** A section's bytes the decoder hasn't taken yet: fed again ahead of the next window's (Android's XdeltaLzma.Feed). */
    private val leftover = arrayOfNulls<ByteArray>(3)

    private fun streamFor(section: Int): CPointer<ULongVar> {
        streams[section]?.let { return it }
        val api = compressionApi ?: throw XdeltaPatch.Error(XdeltaPatch.Reason.UNSUPPORTED)
        // compression_stream on 64-bit iOS: { uint8_t *dst_ptr; size_t dst_size; const uint8_t *src_ptr; size_t src_size; void *state; }
        val stream = nativeHeap.allocArray<ULongVar>(5)
        for (i in 0..4) stream[i] = 0UL
        val status = api.init(stream, COMPRESSION_STREAM_DECODE, COMPRESSION_LZMA)
        if (status != COMPRESSION_STATUS_OK) {
            nativeHeap.free(stream)
            throw XdeltaPatch.Error(XdeltaPatch.Reason.DAMAGED)
        }
        streams[section] = stream
        return stream
    }

    override fun unpack(section: Int, input: ByteArray, size: Int): ByteArray {
        if (size == 0) return ByteArray(0)
        val api = compressionApi ?: throw XdeltaPatch.Error(XdeltaPatch.Reason.UNSUPPORTED)
        val stream = streamFor(section)
        val data = leftover[section]?.let { it + input } ?: input
        leftover[section] = null
        val out = ByteArray(size)
        data.usePinned { inPin ->
            out.usePinned { outPin ->
                stream[0] = outPin.addressOf(0).rawValue.toLong().toULong()
                stream[1] = size.toULong()
                stream[2] = if (data.isEmpty()) 0UL else inPin.addressOf(0).rawValue.toLong().toULong()
                stream[3] = data.size.toULong()
                while (stream[1] > 0UL) {
                    val owed = stream[1]
                    val left = stream[3]
                    val status = api.process(stream, 0)
                    when (status) {
                        // With the input used up the decoder may still hold output: ask again, and give up only when a
                        // call moves nothing.
                        COMPRESSION_STATUS_OK -> if (stream[1] == owed && stream[3] == left) throw XdeltaPatch.Error(XdeltaPatch.Reason.DAMAGED)
                        COMPRESSION_STATUS_END -> break
                        else -> throw XdeltaPatch.Error(XdeltaPatch.Reason.DAMAGED)
                    }
                }
                if (stream[1] != 0UL) throw XdeltaPatch.Error(XdeltaPatch.Reason.DAMAGED)
                val unread = stream[3].toInt()
                if (unread > 0) leftover[section] = data.copyOfRange(data.size - unread, data.size)
                // The pointers into the pinned arrays go stale once this returns.
                stream[0] = 0UL; stream[2] = 0UL
            }
        }
        return out
    }

    override fun close() {
        val api = compressionApi
        for (i in streams.indices) {
            val stream = streams[i] ?: continue
            streams[i] = null
            api?.destroy?.invoke(stream)
            nativeHeap.free(stream)
        }
    }

    private class CompressionApi(
        val init: CPointer<CFunction<(COpaquePointer?, Int, Int) -> Int>>,
        val process: CPointer<CFunction<(COpaquePointer?, Int) -> Int>>,
        val destroy: CPointer<CFunction<(COpaquePointer?) -> Int>>,
    )

    companion object {
        private const val COMPRESSION_STREAM_DECODE = 1
        private const val COMPRESSION_LZMA = 0x306
        private const val COMPRESSION_STATUS_OK = 0
        private const val COMPRESSION_STATUS_END = 1

        private val compressionApi: CompressionApi? by lazy {
            val handle = dlopen("/usr/lib/libcompression.dylib", RTLD_LAZY) ?: return@lazy null
            val init = dlsym(handle, "compression_stream_init")
                ?.reinterpret<CFunction<(COpaquePointer?, Int, Int) -> Int>>() ?: return@lazy null
            val process = dlsym(handle, "compression_stream_process")
                ?.reinterpret<CFunction<(COpaquePointer?, Int) -> Int>>() ?: return@lazy null
            val destroy = dlsym(handle, "compression_stream_destroy")
                ?.reinterpret<CFunction<(COpaquePointer?) -> Int>>() ?: return@lazy null
            CompressionApi(init, process, destroy)
        }

        val available: Boolean get() = compressionApi != null

        fun forPatch(patch: XdeltaPatch): XdeltaPatch.Secondary? = when (patch.secondary) {
            0 -> null
            XdeltaPatch.SECONDARY_LZMA -> if (available) IosXdeltaLzma() else throw XdeltaPatch.Error(XdeltaPatch.Reason.UNSUPPORTED)
            else -> throw XdeltaPatch.Error(XdeltaPatch.Reason.UNSUPPORTED)
        }
    }
}
