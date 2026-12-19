package androidx.activity

import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract

/** onCreate() runs normally; its setContent {} lands in [androidx.activity.compose.Captured]. */
open class ComponentActivity : Context() {
    open fun onWindowFocusChanged(hasFocus: Boolean) {}
    companion object { const val RESULT_OK = -1 }
    val intent: Intent = Intent()
    val contentResolver = android.content.ContentResolver()
    val packageManager = android.content.pm.PackageManager()
    /** No views here: nothing ever has the focus (SettingsActivity's tap focus check). */
    val window = PreviewWindow()
    val mainLooper: android.os.Looper = android.os.Looper.getMainLooper()
    val isFinishing = false
    open fun onCreate(savedInstanceState: android.os.Bundle?) {}
    open fun onSaveInstanceState(outState: android.os.Bundle) {}
    open fun onResume() {}
    open fun onPause() {}
    open fun onStart() {}
    open fun onStop() {}
    open fun onDestroy() {}
    open fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean = false
    open fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean = false
    open fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean = false
    open fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean = false
    fun finish() {}
    fun finishAffinity() {}
    fun setResult(code: Int, data: Intent?) {}
    fun overridePendingTransition(enter: Int, exit: Int) {}
    fun startActivity(i: Intent) {}
    fun startActivity(i: Intent, options: android.os.Bundle?) {}
    fun requestPermissions(p: Array<String>, code: Int) {}
    fun runOnUiThread(r: () -> Unit) = r()
    override fun getSystemService(n: String): Any? = android.content.ClipboardManager()
    fun <I, O> registerForActivityResult(c: ActivityResultContract<I, O>, cb: (O) -> Unit): ActivityResultLauncher<I> =
        ActivityResultLauncher()
}

/** The activity's window as far as the app asks it: its focused view, never one here. */
class PreviewWindow {
    val currentFocus: PreviewFocusedView? = null
    /** A plain view, not a ViewGroup: the library's launch cover (holdLookThen) then starts the game without a picture. */
    val decorView = android.view.View()
}
class PreviewFocusedView { fun hasFocus(): Boolean = false }
