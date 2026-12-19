package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.use

/*
 * The files the data code keeps under filesDir (ROM art, caches, small stores), through okio (Kotlin
 * Multiplatform) instead of java.io.File, which the iPad build doesn't have. Named as java.io.File's, so a
 * converted call site reads the same: `File(dir, "x")` is `dir / "x"`.
 */

/** Whether a regular file is there. */
val Path.isFile: Boolean get() = FileSystem.SYSTEM.metadataOrNull(this)?.isRegularFile == true

/** Whether a directory is there. */
val Path.isDirectory: Boolean get() = FileSystem.SYSTEM.metadataOrNull(this)?.isDirectory == true

/** The modification time in ms, 0 when unknown, as File.lastModified(). */
val Path.lastModified: Long get() = FileSystem.SYSTEM.metadataOrNull(this)?.lastModifiedAtMillis ?: 0L

/** The size in bytes, 0 when it isn't there, as File.length(). */
val Path.length: Long get() = FileSystem.SYSTEM.metadataOrNull(this)?.size ?: 0L

/** The whole file, into an array of its own size: a source's readByteArray gathers it in segments first and copies
 * them out after, two 32 MB copies of a ROM at once (a 128 MB phone ran out on one, a bug report on 1.7.1-beta). */
fun Path.readBytes(): ByteArray = FileSystem.SYSTEM.openReadOnly(this).use { f ->
    val size = f.size()
    if (size > Int.MAX_VALUE) throw okio.IOException("$this is too big to read whole: $size bytes")
    f.readUpTo(0L, size.toInt())
}

fun Path.readText(): String = FileSystem.SYSTEM.read(this) { readUtf8() }

/** The lines without their ends, as File.readLines() (no empty last line after a final newline). */
fun Path.readLines(): List<String> = FileSystem.SYSTEM.read(this) { generateSequence { readUtf8Line() }.toList() }

/** Creates the directory and its parents, as File.mkdirs(): true when it's there afterwards, false (never a throw)
 * when it can't be made. okio's createDirectories throws there, and 1.6.2 crashed opening every game on an RG Rotate
 * whose `Android/data/<app>` folder Android hadn't made (getExternalFilesDir hands the path back anyway): the states'
 * folder threw in StateFiles' init, where File.mkdirs had only said false. A write into it still throws as before. */
fun Path.mkdirs(): Boolean = try {
    FileSystem.SYSTEM.createDirectories(this)
    true
} catch (_: okio.IOException) {
    false
}

/** Writes [bytes] here, creating the parent directories. */
fun Path.writeBytes(bytes: ByteArray) {
    parent?.mkdirs()
    FileSystem.SYSTEM.write(this) { write(bytes) }
}

fun Path.writeText(text: String) {
    parent?.mkdirs()
    FileSystem.SYSTEM.write(this) { writeUtf8(text) }
}

fun Path.writeTextAtomically(text: String) = writeAtomically(text.encodeToByteArray())

/** Writes [bytes] to a `.tmp` beside it, then moves that into place: a reader never sees half a file. */
fun Path.writeAtomically(bytes: ByteArray) {
    val tmp = resolveSibling("$name.tmp")
    tmp.writeBytes(bytes)
    tmp.moveTo(this)
}

/** Moves this file over [to] in one step, as File.renameTo did (but throwing where that returned false). */
fun Path.moveTo(to: Path) = FileSystem.SYSTEM.atomicMove(this, to)

/** Copies this file over [to], creating its parent directories. */
fun Path.copyTo(to: Path) {
    to.parent?.mkdirs()
    FileSystem.SYSTEM.copy(this, to)
}

/** The directory's entries, empty when it isn't one (File.listFiles(), never null). */
fun Path.listFiles(): List<Path> = FileSystem.SYSTEM.listOrNull(this).orEmpty()

/** Deletes a file or an empty directory, as File.delete(): true if it went, false (never a throw) when it was gone or
 * stayed - okio's delete throws there, and these deletes run where java.io.File's never could (the emu thread's
 * resume, the UI thread). */
fun Path.delete(): Boolean = try {
    FileSystem.SYSTEM.delete(this, mustExist = true)
    true
} catch (_: okio.IOException) {
    false
}

/** Deletes it and everything under it; quiet when it's gone. */
fun Path.deleteRecursively() = FileSystem.SYSTEM.deleteRecursively(this, mustExist = false)

private fun Path.resolveSibling(name: String): Path = parent?.div(name) ?: name.toPath()
