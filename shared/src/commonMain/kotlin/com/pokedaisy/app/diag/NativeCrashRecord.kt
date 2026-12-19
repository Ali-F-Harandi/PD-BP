package com.pokedaisy.app.diag

/**
 * What a bug report says about a native crash: Android 12 and newer keep the record of one (a "tombstone", AOSP's
 * system/core/debuggerd/proto/tombstone.proto) and hand it to the app at its next start. Only the signal, the abort
 * message and the crashed thread's stack (library, offset in it, function, build id) are read. The record's registers,
 * memory, maps, open files and logs are skipped: they can hold the game's memory and the player's folders.
 */
object NativeCrashRecord {
    /** The crash in a few lines, or null when [record] isn't one (cut short, another format). */
    fun summary(record: ByteArray): String? = runCatching {
        var pid = 0L; var tid = 0L; var signal = ""; var abort = ""
        val causes = ArrayList<String>()
        val threads = HashMap<Long, Pair<String, List<String>>>()
        Fields(record).forEach { f ->
            when (f.number) {
                5 -> pid = f.value
                6 -> tid = f.value
                10 -> signal = signal(f.bytes)
                14 -> abort = f.text
                15 -> Fields(f.bytes).forEach { if (it.number == 1) causes += it.text }
                16 -> {
                    var id = 0L
                    Fields(f.bytes).forEach { e -> if (e.number == 1) id = e.value else if (e.number == 2) threads[id] = thread(e.bytes) }
                }
            }
        }
        val crashed = threads[tid] ?: return null
        buildList {
            add("$signal, thread ${crashed.first.ifEmpty { "?" }}${if (tid == pid) " (main)" else ""}")
            if (abort.isNotBlank()) add("abort: ${abort.trim().take(MAX_TEXT)}")
            causes.take(2).forEach { add("cause: ${it.take(MAX_TEXT)}") }
            addAll(crashed.second)
        }.joinToString("\n") { "  $it" }
    }.getOrNull()

    private fun signal(b: ByteArray): String {
        var number = 0L; var name = ""; var code = ""; var hasAddress = false; var address = 0L
        Fields(b).forEach { f ->
            when (f.number) { 1 -> number = f.value; 2 -> name = f.text; 4 -> code = f.text; 8 -> hasAddress = f.value != 0L; 9 -> address = f.value }
        }
        return "signal $number ($name${if (code.isEmpty()) "" else ", $code"})" + if (hasAddress) " at 0x${address.toULong().toString(16)}" else ""
    }

    private fun thread(b: ByteArray): Pair<String, List<String>> {
        var name = ""
        val frames = ArrayList<String>()
        Fields(b).forEach { f -> if (f.number == 2) name = f.text else if (f.number == 4 && frames.size < MAX_FRAMES) frames += frame(frames.size, f.bytes) }
        return name to frames
    }

    private fun frame(n: Int, b: ByteArray): String {
        var at = 0L; var fn = ""; var off = 0L; var file = ""; var build = ""
        Fields(b).forEach { f -> when (f.number) { 1 -> at = f.value; 4 -> fn = f.text; 5 -> off = f.value; 6 -> file = f.text; 8 -> build = f.text } }
        // The library's own name: the folder it's in holds the install's random id.
        return "#${n.toString().padStart(2, '0')} ${at.toULong().toString(16).padStart(8, '0')} ${file.substringAfterLast('/')}" +
            (if (fn.isEmpty()) "" else " (${fn.take(MAX_TEXT)}+$off)") + if (build.isEmpty()) "" else " $build"
    }

    private class Field(val number: Int, val value: Long, val bytes: ByteArray) { val text get() = bytes.decodeToString() }

    /** A protobuf message's fields, in order. */
    private class Fields(private val b: ByteArray) {
        private var at = 0

        private fun varint(): Long {
            var v = 0L; var shift = 0
            while (true) {
                val x = b[at++].toInt()
                v = v or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) return v
                shift += 7
                require(shift < 64)
            }
        }

        fun forEach(each: (Field) -> Unit) {
            while (at < b.size) {
                val tag = varint()
                val number = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> each(Field(number, varint(), NONE))
                    1 -> at += 8
                    2 -> {
                        val len = varint()
                        require(len in 0..(b.size - at).toLong())
                        each(Field(number, 0, b.copyOfRange(at, at + len.toInt())))
                        at += len.toInt()
                    }
                    5 -> at += 4
                    else -> error("wire type ${tag and 7}")
                }
            }
        }
    }

    private val NONE = ByteArray(0)
    private const val MAX_FRAMES = 32
    private const val MAX_TEXT = 200
}
