package com.pokedaisy.app.diag

import com.pokedaisy.app.companion.data.crc32
import com.pokedaisy.app.companion.data.delete
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.mkdirs
import okio.Buffer
import okio.BufferedSink
import okio.Deflater
import okio.DeflaterSink
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/**
 * Pure-Kotlin / Okio ZIP writer for [BugReport] archives, shared across Android and iOS.
 *
 * Writes standard ZIP 2.0 entries with UTF-8 filenames, CRC-32, and raw DEFLATE compression (falling back to STORED
 * when compression does not shrink the entry, e.g. PNG screenshots).
 */
object BugReportZip {
    private const val MIN_LOG_BUDGET = 256L * 1024L
    private const val LOCAL_FILE_HEADER_SIG = 0x04034B50
    private const val CENTRAL_DIR_HEADER_SIG = 0x02014B50
    private const val END_OF_CENTRAL_DIR_SIG = 0x06054B50
    private const val FLAG_UTF8 = 0x0800
    private const val METHOD_STORED = 0
    private const val METHOD_DEFLATED = 8

    /**
     * Builds a bug report zip in [outDir] named `pokedaisy-report-<stamp>.zip`, shrinking the log byte budget until
     * the archive fits within [BugReport.MAX_UPLOAD_BYTES].
     */
    fun build(
        outDir: Path,
        stamp: String,
        sessions: List<Path>,
        redactor: LogRedactor,
        screenshots: List<Pair<String, ByteArray>> = emptyList(),
        makeContent: (List<String>) -> BugReportContent,
    ): Pair<Path, BugReportContent> {
        outDir.mkdirs()
        outDir.listFiles().forEach { it.delete() }
        var budget = BugReport.MAX_LOG_BYTES.toLong()
        while (true) {
            val logs = BugReportLogs.select(sessions, budget)
            val content = makeContent(logs.map { it.first })
            val file = outDir / "pokedaisy-report-$stamp.zip"
            write(file, content, logs, redactor, screenshots)
            if (file.length <= BugReport.MAX_UPLOAD_BYTES || budget < MIN_LOG_BUDGET) {
                return file to content
            }
            file.delete()
            budget /= 2
        }
    }

    /** Writes `report.txt`, `report.json`, redacted [logs], and [screenshots] to [outFile]. */
    fun write(
        outFile: Path,
        content: BugReportContent,
        logs: List<Pair<String, Path>>,
        redactor: LogRedactor,
        screenshots: List<Pair<String, ByteArray>> = emptyList(),
    ) {
        outFile.parent?.mkdirs()
        FileSystem.SYSTEM.sink(outFile).buffer().use { sink ->
            val writer = Writer(sink)
            writer.add("report.txt", content.text().encodeToByteArray(), compress = true)
            writer.add("report.json", content.json().encodeToByteArray(), compress = true)
            for ((name, path) in logs) {
                val redacted = runCatching {
                    FileSystem.SYSTEM.read(path) {
                        val sb = StringBuilder()
                        while (true) {
                            val line = readUtf8Line() ?: break
                            sb.append(redactor.line(line)).append('\n')
                        }
                        sb.toString().encodeToByteArray()
                    }
                }.getOrDefault(ByteArray(0))
                writer.add(name, redacted, compress = true)
            }
            for ((name, png) in screenshots) {
                writer.add("screenshots/$name.png", png, compress = false)
            }
            writer.finish()
        }
    }

    private class CentralEntry(
        val nameBytes: ByteArray,
        val method: Int,
        val crc: Long,
        val compressedSize: Int,
        val uncompressedSize: Int,
        val localOffset: Long,
    )

    private class Writer(private val sink: BufferedSink) {
        private val entries = mutableListOf<CentralEntry>()
        private var offset = 0L

        fun add(name: String, raw: ByteArray, compress: Boolean) {
            val nameBytes = name.encodeToByteArray()
            val crc = crc32(raw)
            val deflated = if (compress && raw.isNotEmpty()) rawDeflate(raw) else null
            val useDeflate = deflated != null && deflated.size < raw.size
            val payload = if (useDeflate) deflated!! else raw
            val method = if (useDeflate) METHOD_DEFLATED else METHOD_STORED

            val localOffset = offset
            sink.writeIntLe(LOCAL_FILE_HEADER_SIG)
            sink.writeShortLe(20) // version needed: 2.0
            sink.writeShortLe(FLAG_UTF8)
            sink.writeShortLe(method)
            sink.writeShortLe(0) // mod time
            sink.writeShortLe(0) // mod date
            sink.writeIntLe(crc.toInt())
            sink.writeIntLe(payload.size)
            sink.writeIntLe(raw.size)
            sink.writeShortLe(nameBytes.size)
            sink.writeShortLe(0) // extra length
            sink.write(nameBytes)
            sink.write(payload)
            offset += 30L + nameBytes.size + payload.size

            entries += CentralEntry(
                nameBytes = nameBytes,
                method = method,
                crc = crc,
                compressedSize = payload.size,
                uncompressedSize = raw.size,
                localOffset = localOffset,
            )
        }

        fun finish() {
            val centralStart = offset
            for (e in entries) {
                sink.writeIntLe(CENTRAL_DIR_HEADER_SIG)
                sink.writeShortLe(20) // version made by
                sink.writeShortLe(20) // version needed
                sink.writeShortLe(FLAG_UTF8)
                sink.writeShortLe(e.method)
                sink.writeShortLe(0) // mod time
                sink.writeShortLe(0) // mod date
                sink.writeIntLe(e.crc.toInt())
                sink.writeIntLe(e.compressedSize)
                sink.writeIntLe(e.uncompressedSize)
                sink.writeShortLe(e.nameBytes.size)
                sink.writeShortLe(0) // extra length
                sink.writeShortLe(0) // comment length
                sink.writeShortLe(0) // disk number
                sink.writeShortLe(0) // internal attrs
                sink.writeIntLe(0) // external attrs
                sink.writeIntLe(e.localOffset.toInt())
                sink.write(e.nameBytes)
                offset += 46L + e.nameBytes.size
            }
            val centralSize = offset - centralStart
            sink.writeIntLe(END_OF_CENTRAL_DIR_SIG)
            sink.writeShortLe(0) // disk number
            sink.writeShortLe(0) // central dir disk
            sink.writeShortLe(entries.size)
            sink.writeShortLe(entries.size)
            sink.writeIntLe(centralSize.toInt())
            sink.writeIntLe(centralStart.toInt())
            sink.writeShortLe(0) // comment length
            sink.flush()
        }
    }

    /**
     * Produces a raw RFC 1951 DEFLATE stream from [raw] using Okio's zlib [DeflaterSink] (stripping the 2-byte zlib
     * header and 4-byte Adler-32 trailer).
     */
    private fun rawDeflate(raw: ByteArray): ByteArray? {
        val z = Buffer()
        DeflaterSink(z, Deflater()).use { it.write(Buffer().write(raw), raw.size.toLong()) }
        val zlibBytes = z.readByteArray()
        if (zlibBytes.size < 6) return null
        return zlibBytes.copyOfRange(2, zlibBytes.size - 4)
    }
}
