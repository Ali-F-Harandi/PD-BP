package com.pokedaisy.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** [file] (a picture of [GameMedia]'s) about [maxSide] px a side at most, or null. Blocking. */
internal fun decodeMedia(file: File, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

/**
 * A game's ScreenScraper art behind its loading screens (the library's [com.pokedaisy.app.companion.ui.GameLoadingCover],
 * then the game's own [GameStartCover]): the fanart, else a screenshot, as the library's SPOTLIGHT shows it. The last
 * one read stays in memory, so the game's cover has it at once when the library has just shown it.
 */
object LoadingArt {
    private const val MAX_SIDE = 1280
    @Volatile private var last: Pair<String, Bitmap>? = null

    fun file(context: Context, rom: File): File? = runCatching {
        val root = GameMedia.root(context)
        GameMedia.existing(root, rom, GameMedia.Kind.FANART) ?: GameMedia.existing(root, rom, GameMedia.Kind.SCREENSHOT)
    }.getOrNull()

    /** [rom]'s art if it's the one in memory. */
    fun kept(rom: File): Bitmap? = last?.takeIf { it.first == rom.name }?.second

    /** Blocking: [rom]'s art read and kept, or null when it has none. */
    fun read(context: Context, rom: File): Bitmap? = kept(rom) ?: file(context, rom)?.let { decodeMedia(it, MAX_SIDE) }?.also { last = rom.name to it }

    /** The game is up: nothing needs it in memory any more. */
    fun drop() { last = null }
}
