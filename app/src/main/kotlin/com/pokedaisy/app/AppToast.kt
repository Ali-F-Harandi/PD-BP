package com.pokedaisy.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.ui.AppMessage

/**
 * The app's toast: a short message at the bottom of the screen drawn by [AppMessage] (the app's window, in FONT TYPE's font,
 * THEME and VIEW), where a system toast can only use the system font. One at a time per screen: a new one replaces the
 * last ("Refreshing library..." then its result).
 *
 * It's drawn in the screen's own window, so it goes away with the screen: a message shown just before a screen closes or
 * hands over to another app (a frontend launch's error, "Grant All files access, then...") stays a [Toast], and so does
 * one asked for with a [Context] that isn't an activity.
 */
object AppToast {
    const val SHORT_MS = 2000L
    const val LONG_MS = 3500L

    private val main = Handler(Looper.getMainLooper())

    fun show(context: Context, text: CharSequence, long: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { show(context, text, long) }
            return
        }
        val activity = context.activity()
        val content = activity?.takeUnless { it.isFinishing || it.isDestroyed }
            ?.findViewById<ViewGroup>(android.R.id.content)
        if (content == null) {
            Toast.makeText(context.applicationContext, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            return
        }
        hostIn(content).show(text.toString(), if (long) LONG_MS else SHORT_MS)
    }

    private fun Context.activity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    /** The screen's message view, added once on top of its content (again if the screen set new content since). */
    private fun hostIn(content: ViewGroup): Host {
        (content.getTag(R.id.app_toast_host) as? Host)?.takeIf { it.view.parent === content }?.let {
            it.view.bringToFront()
            return it
        }
        val host = Host(ComposeView(content.context))
        content.addView(host.view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ))
        content.setTag(R.id.app_toast_host, host)
        return host
    }

    /** Wraps its message, so the screen under it keeps every touch (no message: no size at all). */
    private class Host(val view: ComposeView) {
        val message = mutableStateOf<String?>(null)
        private val hide = Runnable { message.value = null }

        init {
            view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            view.isClickable = false
            view.isFocusable = false
            view.setContent {
                message.value?.let {
                    Box(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 48.dp)) { AppMessage(it) }
                }
            }
        }

        fun show(text: String, millis: Long) {
            message.value = text
            view.removeCallbacks(hide)
            view.postDelayed(hide, millis)
        }
    }
}
