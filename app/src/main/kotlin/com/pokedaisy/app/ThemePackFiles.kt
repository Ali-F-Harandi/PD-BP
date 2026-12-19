package com.pokedaisy.app

import android.content.Context
import android.net.Uri
import com.pokedaisy.app.companion.ui.theme.LookLimits
import com.pokedaisy.app.companion.ui.theme.ThemePack
import com.pokedaisy.app.companion.ui.theme.ThemePackZip
import java.io.OutputStream

/**
 * A theme as a file on Android: delegates zip/JSON reading, picture normalization, and zip export to the shared
 * [ThemePackZip], using Android's [LookPictures] for Uri reads and bitmap scaling.
 */
object ThemePackFiles {
    /** [uri]'s files by name: a zip's entries, or a JSON file as [ThemePack.THEME_FILE]. */
    fun read(context: Context, uri: Uri): Map<String, ByteArray> =
        ThemePackZip.readBytes(LookPictures.read(context, uri, LookLimits.PACK_BYTES, "theme"))

    /** A pack's still pictures scaled to the screen like a picked one ([LookPictures.fromBytes]); moving ones and the rest as they are. */
    fun prepare(context: Context, files: Map<String, ByteArray>): Map<String, ByteArray> =
        ThemePackZip.prepare(files) { LookPictures.fromBytes(context, it).bytes }

    fun isZip(b: ByteArray): Boolean = ThemePackZip.isZip(b)

    fun unzip(raw: ByteArray): Map<String, ByteArray> = ThemePackZip.unzip(raw)

    /** EXPORT: [files] as a zip, written to [to]. */
    fun write(files: Map<String, ByteArray>, to: OutputStream) {
        to.write(ThemePackZip.zip(files))
    }
}
