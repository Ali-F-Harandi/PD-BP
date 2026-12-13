package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * Shared Firestore payload formatting and on-disk queue for BEST EFFORT match sharing.
 * Platforms supply only the HTTP POST transport and background scheduling.
 */
object BestEffortShareQueue {
    private const val PROJECT = "pokedaisy"
    private const val COLLECTION = "bestEffortReports"
    const val ENDPOINT = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents/$COLLECTION"
    private const val QUEUE_FILE = "best-effort-share-queue.jsonl"
    private val fileLock = SynchronizedObject()
    private val flushLock = SynchronizedObject()

    /** The Firestore document [BestEffortReport.shareFields] become. Every value is checked first (hex, digits, A-Z ids), so nothing else fits in. */
    fun body(r: BestEffortReport, appVersion: String): String? {
        if (!r.sha1.matches(Regex("[0-9a-f]{40}")) || !r.gameCode.matches(Regex("[A-Z0-9]{4}")) ||
            !r.matchedAs.matches(Regex("[A-Z0-9_]{1,40}")) || !appVersion.matches(Regex("[0-9A-Za-z.\\-]{1,20}")) ||
            r.size !in 1..(64L shl 20) || r.revision !in 0..255
        ) return null
        val off = r.off.joinToString(",") { """{"stringValue":"${it.name}"}""" }
        return """{"fields":{""" +
            """"sha1":{"stringValue":"${r.sha1}"},""" +
            """"size":{"integerValue":"${r.size}"},""" +
            """"gameCode":{"stringValue":"${r.gameCode}"},""" +
            """"revision":{"integerValue":"${r.revision}"},""" +
            """"matchedAs":{"stringValue":"${r.matchedAs}"},""" +
            """"full":{"booleanValue":${r.full}},""" +
            """"off":{"arrayValue":{${if (off.isEmpty()) "" else """"values":[$off]"""}}},""" +
            """"appVersion":{"stringValue":"$appVersion"}""" +
            "}}"
    }

    fun queueFile(filesDir: Path): Path = filesDir / QUEUE_FILE

    fun hasQueued(filesDir: Path): Boolean = synchronized(fileLock) { queueFile(filesDir).isFile }

    /** Appends [r]'s serialized Firestore document to the queue file. Returns false if [r] fails validation. */
    fun enqueue(filesDir: Path, r: BestEffortReport, appVersion: String): Boolean {
        val json = body(r, appVersion) ?: return false
        synchronized(fileLock) {
            val f = queueFile(filesDir)
            val existing = if (f.isFile) runCatching { f.readText() }.getOrNull().orEmpty() else ""
            val next = if (existing.isEmpty() || existing.endsWith('\n')) "$existing$json\n" else "$existing\n$json\n"
            f.writeTextAtomically(next)
        }
        return true
    }

    /**
     * Drains queued records through [post], which returns null when done (2xx or permanent 4xx) or an error message
     * to keep the record queued. Serializes concurrent flushes and preserves records enqueued during network I/O.
     */
    fun flush(filesDir: Path, post: (String) -> String?) = synchronized(flushLock) {
        val f = queueFile(filesDir)
        val lines = synchronized(fileLock) {
            if (!f.isFile) return@synchronized emptyList()
            val read = readQueueLines(f)
            if (read.isEmpty()) f.delete()
            read
        }
        if (lines.isEmpty()) return@synchronized
        val failed = lines.filter { json -> post(json) != null }
        synchronized(fileLock) {
            val current = if (f.isFile) readQueueLines(f) else emptyList()
            val tail = if (current.size >= lines.size && current.subList(0, lines.size) == lines) {
                current.subList(lines.size, current.size)
            } else {
                val remainingFailed = failed.toMutableList()
                val removed = lines.toMutableList()
                for (item in remainingFailed) removed.remove(item)
                val kept = current.toMutableList()
                for (sent in removed) kept.remove(sent)
                kept
            }
            val next = if (current.size >= lines.size && current.subList(0, lines.size) == lines) {
                failed + tail
            } else {
                tail
            }
            if (next.isEmpty()) f.delete() else f.writeTextAtomically(next.joinToString("") { "$it\n" })
        }
    }

    private fun readQueueLines(f: Path): List<String> =
        runCatching { f.readText() }.getOrNull().orEmpty().lineSequence().filter { it.isNotBlank() }.toList()
}
