package com.pokedaisy.app.cloud

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.pokedaisy.app.RomUris
import java.io.File

/** SAVE TO DOWNLOADS (a cloud save's version as a file, for another emulator or a PC): Android's Downloads folder. */
object CloudFiles {
    /** [bytes] as [name] in Downloads; the name it got, or null when it couldn't be written. */
    fun toDownloads(context: Context, name: String, bytes: ByteArray): String? = runCatching {
        val safe = RomUris.sanitizeFileName(name)
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safe)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            safe
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            var f = File(dir, safe)
            var n = 2
            while (f.exists()) { f = File(dir, "${safe.substringBeforeLast('.')} ($n).${safe.substringAfterLast('.')}"); n++ }
            f.writeBytes(bytes)
            f.name
        }
    }.getOrNull()
}
