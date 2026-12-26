package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.data.save.VaultBook
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Where the Vault lives on Android: in a folder of its own inside the saves folder the player picked, which outlives an
 * uninstall, else among the app's own files, which doesn't. Once made it stays there ([Prefs.vaultDir]) whatever the saves
 * folder becomes. Blocking: off the UI thread.
 */
object VaultStore {
    /** The Vault's own folder inside one the player picked. */
    const val FOLDER = "pokedaisy-vault"

    /** The folder the Vault is in, or would be made in. */
    fun dir(context: Context, prefs: Prefs): File =
        choose(prefs.vaultDir, prefs.savesDirOverride, AppStorage.root(context)) { files(it).exists }

    /** [known], else a place that already has one (after a reinstall), else the first that suits. */
    internal fun choose(known: String?, saves: String?, app: File, has: (File) -> Boolean): File {
        if (!known.isNullOrBlank()) return File(known)
        val places = listOfNotNull(saves?.takeIf { it.isNotBlank() }?.let { File(it, FOLDER) }, File(app, "vault"))
        return places.firstOrNull(has) ?: places.first()
    }

    /** The Vault's folder among the app's own files. */
    fun own(context: Context): File = File(AppStorage.root(context), "vault")

    /** An uninstall takes the Vault with it: the screen says so and offers a folder. */
    fun goesWithTheApp(context: Context, prefs: Prefs): Boolean =
        dir(context, prefs).absoluteFile.startsWith(AppStorage.root(context).absoluteFile)

    fun files(dir: File) = VaultFiles(dir.canonicalFile.toOkioPath(), SaveFileEdits::sync)

    /** The Vault as it is, to look at: nothing made, mended or copied. Null when there's none yet or it can't be read. */
    fun peek(context: Context, prefs: Prefs = Prefs(context)): VaultBook? = runCatching {
        val file = files(dir(context, prefs)).file.toFile()
        if (!file.isFile || file.length() > VaultBook.MAX_BYTES) null else (VaultBook.parse(file.readBytes()) as? VaultBook.Parsed.Ok)?.book
    }.getOrNull()

    /** The Vault as it is, an interrupted change finished or undone first. */
    fun open(context: Context, prefs: Prefs = Prefs(context)): Pair<VaultFiles, VaultFiles.Opened>? {
        if (!SaveFileEdits.recover(context)) return null
        val dir = dir(context, prefs)
        val files = files(dir)
        val opened = files.open(known = prefs.vaultDir != null)
        if (opened is VaultFiles.Opened.Ready && prefs.vaultDir == null) prefs.vaultDir = dir.absolutePath
        return files to opened
    }
}
