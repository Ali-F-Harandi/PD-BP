package android.view

/** PixelCopy as the library's launch cover calls it: the preview's window is never a picture, so it reports an error. */
object PixelCopy {
    const val SUCCESS = 0
    const val ERROR_SOURCE_INVALID = 4
    fun request(
        @Suppress("UNUSED_PARAMETER") window: androidx.activity.PreviewWindow,
        @Suppress("UNUSED_PARAMETER") dest: android.graphics.Bitmap,
        listener: (Int) -> Unit,
        @Suppress("UNUSED_PARAMETER") handler: android.os.Handler,
    ) = listener(ERROR_SOURCE_INVALID)
}
