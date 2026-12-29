@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.pokedaisy.app.game

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject

/**
 * Adds games from Files (the iPad's own storage, iCloud Drive, a USB drive...): the system's document picker for
 * .gba, .gb, .gbc and .nds files, each picked file copied into the app's `Documents/roms/` (in Files too, once the app's
 * Info.plist shares its documents), where a game plays from and keeps its save beside it in `Documents/saves/` ([savePathFor]). A file of the
 * same name is replaced. [pick] presents it over [from] and hands back the copies' paths (none if cancelled).
 */
object RomPicker {
    /** The ROM files the picker offers. */
    val EXTENSIONS = listOf("gba", "gb", "gbc", "nds")

    private var delegate: NSObject? = null

    fun pick(from: UIViewController, onPicked: (List<String>) -> Unit) {
        val types = EXTENSIONS.mapNotNull { UTType.typeWithFilenameExtension(it, conformingToType = UTTypeData) }
        present(from, types, multiple = true) { urls -> onPicked(urls.mapNotNull(::keep)) }
    }

    /** A copied data file from Files; read it during [onPicked]. Cancelled = null. */
    fun pickSave(from: UIViewController, onPicked: (String?) -> Unit) {
        pickData(from, onPicked)
    }

    /** A copied data file, also used for cheat imports; read it during [onPicked]. Cancelled = null. */
    fun pickData(from: UIViewController, onPicked: (String?) -> Unit): Boolean {
        return present(from, listOf(UTTypeData), multiple = false) { urls -> onPicked(urls.firstOrNull()?.path) }
    }

    /** A copied image file from Files (e.g. custom cover art); read it during [onPicked]. Cancelled = null. */
    fun pickImage(from: UIViewController, onPicked: (String?) -> Unit): Boolean {
        return present(from, listOf(UTTypeImage), multiple = false) { urls -> onPicked(urls.firstOrNull()?.path) }
    }

    /** Exports [sourcePath] through the system document picker (e.g. settings JSON backup). */
    fun exportFile(from: UIViewController, sourcePath: String, onDone: (Boolean) -> Unit): Boolean {
        if (delegate != null) return false
        val url = NSURL.fileURLWithPath(sourcePath)
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
        val d = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                delegate = null
                onDone(true)
            }
            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                delegate = null
                onDone(false)
            }
        }
        delegate = d
        picker.delegate = d
        return try {
            from.presentViewController(picker, animated = true, completion = null)
            true
        } catch (_: Throwable) {
            delegate = null
            false
        }
    }

    private fun present(from: UIViewController, types: List<UTType>, multiple: Boolean, onPicked: (List<NSURL>) -> Unit): Boolean {
        if (delegate != null) return false
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        picker.allowsMultipleSelection = multiple
        val d = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                delegate = null
                onPicked(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
            }
            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                delegate = null
                onPicked(emptyList())
            }
        }
        delegate = d
        picker.delegate = d
        return try {
            from.presentViewController(picker, animated = true, completion = null)
            true
        } catch (error: Throwable) {
            delegate = null
            false
        }
    }

    /** The app's folder of games. */
    val romsDir: String get() = documents("roms")

    /** Editable game-button and hotkey files, using the same format as Android. */
    val bindingsDir: String get() = documents("bindings")

    /** State files, visible in Files alongside battery saves. */
    val statesDir: String get() = documents("states")

    val savesDir: String get() = documents("saves")

    /** Where the game at [romPath] keeps its battery save: `Documents/saves/<name>.sav`. */
    fun savePathFor(romPath: String): String {
        val name = romPath.substringAfterLast('/').substringBeforeLast('.')
        return "$savesDir/$name.sav"
    }

    /** Moves the picker's copy at [url] into [romsDir]; its path there, or null if it couldn't. */
    private fun keep(url: NSURL): String? {
        val name = url.lastPathComponent ?: return null
        if (name.substringAfterLast('.', "").lowercase() !in EXTENSIONS) return null
        val fm = NSFileManager.defaultManager
        val dest = "$romsDir/$name"
        fm.removeItemAtPath(dest, error = null)
        val src = url.path ?: return null
        return if (fm.moveItemAtPath(src, toPath = dest, error = null) || fm.copyItemAtPath(src, toPath = dest, error = null)) {
            dest
        } else {
            null
        }
    }

    /**
     * A game file opened with PokeDaisy (a tap in Files, another app's share): its path in [romsDir], copied there unless
     * it's in it. The player's own file stays where it is, and a different game of the same name keeps its place: the new
     * one gets a number, so it doesn't play on the other's save. Null for a file that isn't a game, or can't be read.
     * Off the main thread: a file in iCloud is downloaded first.
     */
    fun keepOpened(url: NSURL): String? {
        if ((url.lastPathComponent ?: return null).substringAfterLast('.', "").lowercase() !in EXTENSIONS) return null
        val scoped = url.startAccessingSecurityScopedResource()
        var kept: String? = null
        try {
            NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(url, options = 0u, error = null) { at ->
                kept = at?.path?.let { copyOpened(it, romsDir) }
            }
        } finally {
            if (scoped) url.stopAccessingSecurityScopedResource()
        }
        // A share leaves its copy in Documents/Inbox: it's in the library now.
        url.path?.takeIf { kept != null && real(it).startsWith(real(documents("Inbox")) + "/") }
            ?.let { NSFileManager.defaultManager.removeItemAtPath(it, error = null) }
        return kept
    }

    /** iOS names one folder both /var/... and /private/var/... */
    private fun real(path: String): String = NSURL.fileURLWithPath(path).URLByResolvingSymlinksInPath?.path ?: path

    internal fun copyOpened(src: String, dir: String): String? {
        if (real(src).startsWith(real(dir) + "/")) return dir + real(src).removePrefix(real(dir))
        val fm = NSFileManager.defaultManager
        val name = src.substringAfterLast('/')
        val ext = name.substringAfterLast('.')
        for (n in 1..99) {
            val dest = if (n == 1) "$dir/$name" else "$dir/${name.substringBeforeLast('.')} ($n).$ext"
            if (fm.fileExistsAtPath(dest)) {
                if (fm.contentsEqualAtPath(src, andPath = dest)) return dest
                continue
            }
            return if (fm.copyItemAtPath(src, toPath = dest, error = null)) dest else null.also { fm.removeItemAtPath(dest, error = null) }
        }
        return null
    }

    /** `Documents/<sub>`, made if it isn't there. */
    private fun documents(sub: String): String {
        val fm = NSFileManager.defaultManager
        val docs = (fm.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).firstOrNull() as? NSURL)?.path
            ?: error("no Documents folder")
        val dir = "$docs/$sub"
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return dir
    }
}
