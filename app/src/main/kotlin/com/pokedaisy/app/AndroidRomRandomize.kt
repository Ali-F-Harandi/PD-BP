package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.data.DsRandomizer
import com.pokedaisy.app.companion.data.GbRandomizer
import com.pokedaisy.app.companion.data.RomRandomizer
import com.pokedaisy.app.companion.ui.RomRandomizeFlow
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Android's side of TOOLS > RANDOMIZE ([RomRandomizeFlow]): the carts it takes looked for among every ROM the library
 * knows ([RomFolder.allRomFiles]), and the new file written beside the player's other games of its kind
 * ([RomPatcher.outputDir]). The player's ROM is only ever read: the result goes to a new, unused name through a `.part`
 * file renamed into place, so nothing (a ROM, a save named after one) is ever written over.
 */
object AndroidRomRandomize {
    /** [prefs]: the host's, asked for when first used (the activity's is set up in its onCreate). */
    fun flow(context: Context, prefs: () -> Prefs, onAdded: (File) -> Unit): RomRandomizeFlow {
        val importedDir by lazy { File(context.getExternalFilesDir(null), "roms") }
        return RomRandomizeFlow(
            find = { progress -> find(context, prefs(), progress) },
            make = { b, opts, seed, progress -> make(context, prefs(), importedDir, b, opts, seed, progress) },
            lastOptions = { prefs().randomizeLast },
            saveLastOptions = { prefs().randomizeLast = it },
            onAdded = { onAdded(File(it.path)) },
        )
    }

    /** The player's own retail carts the tool takes, in the library or a ROMs folder. Blocking. */
    private fun find(context: Context, prefs: Prefs, progress: (Float) -> Unit): List<RomRandomizeFlow.Base> {
        val all = RomFolder.allRomFiles(context, prefs)
        val files = all.filter { f ->
            runCatching { RomArchive.romSize(f) }.getOrDefault(-1L) in 0x800000L..0x1000000L &&
                RomArchive.readAt(f, 0xAC, 0x11)?.let { h ->
                    val code = String(h, 0, 4, Charsets.US_ASCII)
                    val rev = h[0x10].toInt() and 0xFF
                    RomRandomizer.GAMES.any { it.code == code && it.rev == rev }
                } == true
        }
        // DS carts by their header, then (a plain .nds) their files; a zipped one is checked once it's unpacked (make).
        val carts = all.filter { f ->
            val nds = if (RomArchive.isArchive(f)) RomArchive.romEntry(f)?.extension == "nds" else f.extension.equals("nds", ignoreCase = true)
            nds && RomArchive.readAt(f, 0xC, 0x13)?.let { h ->
                val code = String(h, 0, 4, Charsets.US_ASCII)
                val rev = h[0x12].toInt() and 0xFF
                DsRandomizer.GAMES.any { it.code == code && it.rev == rev }
            } == true
        }
        // Game Boy carts (2 MB at most, zipped ones too): read whole.
        val gbCarts = all.filter { f -> runCatching { RomIdentity.isGameBoy(f) && RomArchive.romSize(f) <= 0x200000 }.getOrDefault(false) }
        val total = (files.size + carts.size + gbCarts.size).coerceAtLeast(1)
        var done = 0
        val found = ArrayList<RomRandomizeFlow.Base>()
        fun label(f: File) = GameTitles.label(context, prefs, f)
        for (f in carts) {
            val game = if (RomArchive.isArchive(f)) {
                // Unpacking 512 MB to look would be slow: by the header here, the files when it's made.
                RomArchive.readAt(f, 0xC, 0x13)?.let { h ->
                    val code = String(h, 0, 4, Charsets.US_ASCII)
                    DsRandomizer.GAMES.firstOrNull { it.code == code && it.rev == (h[0x12].toInt() and 0xFF) }
                }?.takeIf { !GameTitles.isRandomized(context, f) }
            } else {
                DsRandomizer.gameOf(f.toOkioPath(), retail = true)
            }
            if (game != null) found += RomRandomizeFlow.Base(f.absolutePath, label(f), game.title, ds = true)
            progress(++done / total.toFloat())
        }
        for (f in gbCarts) {
            val bytes = runCatching { RomArchive.open(f).use { it.readBytes() } }.getOrNull()
            val game = bytes?.let { b -> GbRandomizer.GAMES.firstOrNull { GbRandomizer.sha1(b) == it.retailSha1 } }
            if (game != null) found += RomRandomizeFlow.Base(f.absolutePath, label(f), game.title, gb = true)
            progress(++done / total.toFloat())
        }
        for (f in files) {
            val bytes = runCatching { RomArchive.open(f).use { it.readBytes() } }.getOrNull()
            // Only the player's own carts: copies already randomized (by this tool or another) are left out.
            val game = bytes?.let { b -> runCatching { RomRandomizer.gameOf(b)?.takeIf { RomRandomizer.sha1(b) == it.retailSha1 } }.getOrNull() }
            if (game != null) found += RomRandomizeFlow.Base(f.absolutePath, label(f), game.title)
            progress(++done / total.toFloat())
        }
        return found
    }

    /** RANDOMIZE: the new file, its library bookkeeping done. Blocking. */
    private fun make(
        context: Context, prefs: Prefs, importedDir: File, b: RomRandomizeFlow.Base, opts: RomRandomizer.Options, seed: Long,
        progress: (Float) -> Unit,
    ): RomRandomizeFlow.Made {
        val source = File(b.id)
        val file = when {
            b.ds -> makeDs(prefs, importedDir, source, b, opts, seed, progress)
            b.gb -> {
                val bytes = RomArchive.open(source).use { it.readBytes() }
                val out = GbRandomizer.randomize(bytes, opts, seed) ?: throw RomRandomizeFlow.NotTheCart()
                val platform = RomPatcher.platformOf(out)
                val ext = RomPatcher.extensionFor(source, platform)
                val dir = RomPatcher.outputDir(platform, source, prefs.romsFolders, importedDir)
                write(out, dir, RomUris.sanitizeFileName(RomRandomizeFlow.outputName(b.game, seed, ext)))
            }
            else -> {
                val bytes = RomArchive.open(source).use { it.readBytes() }
                val out = RomRandomizer.randomize(bytes, opts, seed) ?: throw RomRandomizeFlow.NotTheCart()
                val dir = RomPatcher.outputDir(RomPatcher.Platform.GBA, source, prefs.romsFolders, importedDir)
                write(out, dir, RomUris.sanitizeFileName(RomRandomizeFlow.outputName(b.game, seed, "gba")))
            }
        }
        RomAdded.record(context, listOf(file), initial = false)
        prefs.madeRoms = prefs.madeRoms + file.absolutePath
        if (file.absoluteFile.parentFile == importedDir.absoluteFile) RomFolder.checkImported(context) else RomFolder.scan(context, prefs)
        GameTitles.identify(context, listOf(file))
        return RomRandomizeFlow.Made(file.absolutePath, file.name, file.parent.orEmpty(), GameTitles.label(context, prefs, file))
    }

    /** A DS cart: copied, then its shuffled files written in place ([DsRandomizer]). */
    private fun makeDs(
        prefs: Prefs, importedDir: File, source: File, b: RomRandomizeFlow.Base, opts: RomRandomizer.Options, seed: Long,
        progress: (Float) -> Unit,
    ): File {
        val dir = RomPatcher.outputDir(RomPatcher.Platform.NDS, source, prefs.romsFolders, importedDir)
        dir.mkdirs()
        val out = unusedName(dir, RomUris.sanitizeFileName(RomRandomizeFlow.outputName(b.game, seed, "nds")))
        val tmp = File(dir, ".${out.name}.part")
        tmp.delete()
        try {
            val ok = if (RomArchive.isArchive(source)) {
                // Unpacked straight into the new file, then shuffled where it is.
                RomArchive.extract(source, tmp) ?: error("couldn't unpack ${source.name}")
                progress(0.9f)
                DsRandomizer.randomizeInPlace(tmp.toOkioPath(), opts, seed)
            } else {
                DsRandomizer.randomize(source.toOkioPath(), tmp.toOkioPath(), opts, seed, progress)
            }
            if (!ok) throw RomRandomizeFlow.NotTheCart()
            if (out.exists() || !tmp.renameTo(out)) throw java.io.IOException("couldn't name ${out.name}")
        } finally {
            tmp.delete()
        }
        return out
    }

    /** [name] in [dir], or "name (2)" and on: never a file that's there already. */
    private fun unusedName(dir: File, name: String): File {
        val stem = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.')
        var out = File(dir, name)
        var n = 2
        while (out.exists()) { out = File(dir, "$stem ($n).$ext"); n++ }
        return out
    }

    /** [bytes] as a new file in [dir]: the same game made before (same bytes) is kept, anything else gets a new name. */
    private fun write(bytes: ByteArray, dir: File, name: String): File {
        dir.mkdirs()
        val stem = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.')
        var out = File(dir, name)
        var n = 2
        while (out.exists()) {
            if (out.length() == bytes.size.toLong() && out.readBytes().contentEquals(bytes)) return out
            out = File(dir, "$stem ($n).$ext")
            n++
        }
        val tmp = File(dir, ".${out.name}.part")
        try {
            tmp.writeBytes(bytes)
            if (out.exists() || !tmp.renameTo(out)) throw java.io.IOException("couldn't name ${out.name}")
        } finally {
            tmp.delete()
        }
        return out
    }
}
