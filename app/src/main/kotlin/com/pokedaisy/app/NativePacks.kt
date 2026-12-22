package com.pokedaisy.app

import android.content.Context
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Native code the APK leaves out to stay small, downloaded the first time a game needs it (the user's call for 1.7.0):
 *  - [N3DS]: the 3DS core (libpk_n3ds.so, Azahar). It must match this build exactly, so a release build carries the
 *    file's name, size and SHA-256 in `assets/native-packs/n3ds.properties` (app/build.gradle.kts writes it from the
 *    library it leaves out) and the file sits beside the release's other files (dl.pokedaisy.com/<tag>/). A build that
 *    keeps the library in the APK (debug) has no such asset and loads it as before.
 *  - [N3DS_RF]: the second 3DS core (libpk_n3ds_rf.so, Azahar RF, 3DS CORE), packed the same way beside it
 *    (`assets/native-packs/n3ds-rf.properties`), downloaded the first time a game starts on it.
 *  - [PC_CORE]: the PC fan games' core (mkxp-z's libretro core, scripts/build_pc_core.sh): the same file across app
 *    versions until the core changes, so its name, size and hash are written here.
 * A download is a gzip, unpacked as it arrives, its SHA-256 checked before the file takes its place; nothing that
 * doesn't match is ever loaded. A start that never got past loading one has its hash checked again ([loading]). Files live in the app's private storage (`files/packs/`), where code may be loaded from.
 */
object NativePacks {
    private const val TAG = "pokedaisy/packs"

    /** One downloadable file: [url] is its gzip, [sha256] / [size] the unpacked file's. */
    class Pack(val id: String, val fileName: String, val url: String, val sha256: String, val size: Long, val gzipSize: Long)

    const val N3DS = "n3ds"
    const val N3DS_RF = "n3ds-rf"
    const val PC_CORE = "pc-core"

    /** The PC core's hosted build (scripts/build_pc_core.sh; replace all four together when the core is rebuilt). */
    private const val PC_CORE_FILE = "mkxp-z_libretro_android.so"
    // Hosted with 1.7.0 beta 2's files (dist/pc-core/ on the release Mac, staged into website/release-files/v1.7.0-beta.2/);
    // later releases keep pointing here until the core changes.
    private const val PC_CORE_URL = "https://pokedaisy.com/dl/v1.7.0-beta.2/mkxp-z_libretro_android.so.gz"
    private const val PC_CORE_SHA256 = "1b27cb701998ba9bb57756213aa9a09e962f1e72e47b6f7e243deaf04f276141"
    private const val PC_CORE_SIZE = 46478584L
    private const val PC_CORE_GZIP_SIZE = 20060609L

    /** The pack [id] this build downloads, or null when it needs none (the code is in the APK, or none is hosted). */
    fun pack(context: Context, id: String): Pack? = when (id) {
        N3DS, N3DS_RF -> runCatching {
            val p = java.util.Properties()
            context.assets.open("native-packs/$id.properties").use { p.load(it) }
            Pack(id, p.getProperty("file"), p.getProperty("url"), p.getProperty("sha256"),
                p.getProperty("size").toLong(), p.getProperty("gzipSize").toLong())
        }.getOrNull()
        PC_CORE -> if (PC_CORE_URL.isEmpty()) null
            else Pack(PC_CORE, PC_CORE_FILE, PC_CORE_URL, PC_CORE_SHA256, PC_CORE_SIZE, PC_CORE_GZIP_SIZE)
        else -> null
    }

    private fun dir(context: Context, pack: Pack) = File(context.filesDir, "packs/${pack.id}")

    /** Where [pack] is kept: its hash in the name, so a new build's file never meets an old one. */
    fun file(context: Context, pack: Pack) = File(dir(context, pack), "${pack.sha256.take(16)}-${pack.fileName}")

    /** [pack] is downloaded and whole (its hash was checked as it came in; the size is checked again here, and its hash
     * after a start that ended while it loaded: [loading]). */
    fun ready(context: Context, pack: Pack): Boolean {
        val file = file(context, pack)
        val here = file.exists()
        return whole(file, pack.size, pack.sha256).also {
            if (here && !it) Log.w(TAG, "${file.name} isn't whole: to be downloaded again")
        }
    }

    private fun mark(file: File) = File(file.path + ".loading")

    /**
     * [ready]'s check. A file with its size right can still hold blank pages (the phone lost power, or ran out of
     * space, after the download), and running one is an illegal instruction at every start (Crashlytics, a Galaxy S22+
     * on 1.7.2 beta 3). Such a file is deleted, so the library offers the download again.
     */
    internal fun whole(file: File, size: Long, sha256: String): Boolean {
        if (!file.isFile || file.length() != size) return false
        if (!mark(file).exists()) return true
        val good = runCatching { sha256(file) == sha256 }.getOrDefault(false)
        if (!good) file.delete()
        mark(file).delete()
        return good
    }

    /** Runs [load] on [file] with a mark beside it: one still there at the next start says this one died in it. */
    fun <T> loading(file: File, load: () -> T): T {
        runCatching { mark(file).createNewFile() }
        return load().also { mark(file).delete() }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** A download that didn't end in a usable file, in words for the window (English: the caller translates). */
    class Failed(val reason: String) : Exception(reason)

    /**
     * Downloads [pack] (blocking: off the UI thread), [onProgress] 0..1 by the gzip's bytes. Throws [Failed] with a
     * reason; on success the file is in place and older builds' files of the same pack are deleted.
     */
    fun download(context: Context, pack: Pack, onProgress: (Float) -> Unit) {
        val dest = file(context, pack)
        if (ready(context, pack)) return
        dest.parentFile?.mkdirs()
        val tmp = File(dest.path + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = (URL(pack.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "PokeDaisy/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (conn.responseCode != 200) throw Failed("The download isn't there yet. Try again later.")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: pack.gzipSize
            var read = 0L
            val counting = object : java.io.FilterInputStream(conn.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { n ->
                    if (n > 0) { read += n; onProgress((read.toFloat() / total).coerceIn(0f, 1f)) }
                }
            }
            var written = 0L
            GZIPInputStream(counting, 64 * 1024).use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        written += n
                        if (written > pack.size) throw Failed("The download is bigger than it should be.")
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                    out.fd.sync() // on the storage before it takes its name, or a power cut leaves it blank
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (written != pack.size || hash != pack.sha256) throw Failed("The download didn't check out. Try again.")
            if (!tmp.renameTo(dest)) throw Failed("Couldn't save the download.")
            dir(context, pack).listFiles()?.filter { it != dest }?.forEach { it.delete() }
            Log.i(TAG, "${pack.id}: ${pack.fileName} ready (${pack.size} bytes)")
        } catch (e: Failed) {
            tmp.delete(); throw e
        } catch (e: java.io.IOException) {
            tmp.delete()
            Log.w(TAG, "${pack.id}: download failed", e)
            throw Failed("The download stopped. Check the connection and try again.")
        } finally {
            conn.disconnect()
        }
    }
}
