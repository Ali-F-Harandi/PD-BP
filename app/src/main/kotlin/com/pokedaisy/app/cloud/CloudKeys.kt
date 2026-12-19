package com.pokedaisy.app.cloud

import android.content.Context
import com.pokedaisy.app.RomIdentity
import java.io.File

/**
 * A ROM's cloud key: the SHA-1 of its bytes (the ROM inside, for an archive), so the same game meets its cloud save
 * whatever the file is called, wherever it sits, zipped or not. Reading a DS cart whole takes seconds, so the answer is
 * kept by path + size + modified time in `filesDir/cloud-keys.tsv`, like [com.pokedaisy.app.RomCrcs]. Off the UI thread.
 */
object CloudKeys {
    private class Entry(val size: Long, val modified: Long, val sha1: String)

    private var entries: HashMap<String, Entry>? = null
    private lateinit var file: File

    @Synchronized
    private fun all(context: Context): HashMap<String, Entry> = entries ?: HashMap<String, Entry>().also { m ->
        file = File(context.applicationContext.filesDir, "cloud-keys.tsv")
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size == 4) m[p[0]] = Entry(p[1].toLong(), p[2].toLong(), p[3])
            }
        }
        entries = m
    }

    /** [rom]'s key if known without reading it. */
    @Synchronized
    fun cached(context: Context, rom: File): String? =
        all(context)[rom.absolutePath]?.takeIf { it.size == rom.length() && it.modified == rom.lastModified() }?.sha1

    /** [rom]'s key, hashing it when it isn't known. Blocking. */
    fun of(context: Context, rom: File): String? {
        cached(context, rom)?.let { return it }
        val sha1 = RomIdentity.sha1(rom)?.lowercase() ?: return null
        synchronized(this) {
            all(context)[rom.absolutePath] = Entry(rom.length(), rom.lastModified(), sha1)
            runCatching { file.appendText("${rom.absolutePath}\t${rom.length()}\t${rom.lastModified()}\t$sha1\n") }
        }
        return sha1
    }
}
