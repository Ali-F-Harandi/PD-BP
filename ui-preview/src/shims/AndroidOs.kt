package android.os

open class Bundle

object Environment {
    fun isExternalStorageManager() = true
    fun getExternalStorageDirectory() = java.io.File("/sdcard")
}

/** The preview's main thread is the test's: posted work runs at once, delayed work never (no clock to wait on). */
class Looper private constructor() {
    companion object {
        private val main = Looper()
        @JvmStatic fun getMainLooper(): Looper = main
        /** Every thread here is the main one (posted work runs at once anyway). */
        @JvmStatic fun myLooper(): Looper = main
    }
}

open class Handler(@Suppress("UNUSED_PARAMETER") looper: Looper) {
    fun post(r: Runnable): Boolean { r.run(); return true }
    fun postDelayed(@Suppress("UNUSED_PARAMETER") r: Runnable, @Suppress("UNUSED_PARAMETER") ms: Long): Boolean = true
    fun removeCallbacks(@Suppress("UNUSED_PARAMETER") r: Runnable) {}
}
