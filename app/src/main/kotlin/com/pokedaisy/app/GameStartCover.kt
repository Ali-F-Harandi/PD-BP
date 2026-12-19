package com.pokedaisy.app

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.io.File

/**
 * A game being started (or switched, or closed) covers the game's screen with its name and a spinner until its first
 * frames are drawn (the user's call, 2026-11-29: a game's start froze the app with nothing moving). Plain views on
 * purpose: the platform's indeterminate spinner animates on the render thread, so it keeps turning while the UI thread
 * is busy loading the game, which a Compose cover can't.
 */
class GameStartCover(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private var view: FrameLayout? = null
    private var label: TextView? = null
    private var spinner: ProgressBar? = null
    private var shownAt = 0L
    private var firstFrames = -1L
    private var frames: () -> Long = { 0L }

    /** The game's art behind the name ([LoadingArt]), and the shade over it. */
    private var picture: ImageView? = null
    private var shade: View? = null
    private var hasArt = false
    private var artRom: File? = null

    /** Puts [rom]'s art behind the cover: at once when the library has just shown it, else faded in as it's read. */
    private fun art(rom: File) {
        if (artRom == rom) return
        artRom = rom
        picture?.setImageDrawable(null)
        val kept = LoadingArt.kept(rom)
        hasArt = kept != null || LoadingArt.file(activity, rom) != null
        picture?.animate()?.cancel()
        if (kept != null) { picture?.setImageBitmap(kept); picture?.alpha = 1f; return }
        if (!hasArt) return
        kotlin.concurrent.thread(name = "pokedaisy-loading-art", isDaemon = true) {
            val read = LoadingArt.read(activity, rom) ?: return@thread
            handler.post {
                if (artRom != rom || !showing) return@post
                picture?.alpha = 0f
                picture?.setImageBitmap(read)
                picture?.animate()?.alpha(1f)?.setDuration(FADE_MS)?.start()
            }
        }
    }

    /** Shows the cover with [name] (null: no name line), [rom]'s art behind it where it has one (null: what it had); it goes once [frameCount] has risen [FRAMES] past where it was
     * when first polled, or after [TIMEOUT_MS] at the most. */
    fun show(name: String?, rom: File? = null, frameCount: () -> Long) {
        val v = view ?: build().also { view = it }
        rom?.let { art(it) }
        paint()
        label?.text = name.orEmpty()
        label?.visibility = if (name.isNullOrBlank()) View.GONE else View.VISIBLE
        v.animate().cancel()
        v.alpha = 1f
        v.visibility = View.VISIBLE
        v.bringToFront()
        frames = frameCount
        firstFrames = -1L
        shownAt = SystemClock.uptimeMillis()
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, POLL_MS)
    }

    /** Takes the cover away now (a game that failed to start, the activity leaving). */
    fun hide(fade: Boolean = true) {
        handler.removeCallbacks(poll)
        val v = view ?: return
        if (v.visibility != View.VISIBLE) return
        if (fade) v.animate().alpha(0f).setDuration(FADE_MS).withEndAction { gone(v) }.start()
        else gone(v)
    }

    private fun gone(v: View) {
        v.visibility = View.GONE
        // Megabytes the game can use.
        picture?.setImageDrawable(null)
        artRom = null
        hasArt = false
        LoadingArt.drop()
    }

    val showing: Boolean get() = view?.visibility == View.VISIBLE

    /** The THEME's colours, read at each show (a theme or DARK MODE picked since): its page, its buttons' colour for the
     * spinner, the text that reads on that page (the user's call, 2026-12-03). */
    private fun paint() {
        // A game started straight from a frontend (or a fresh process) shows this before AppTheme has loaded THEME, DARK
        // MODE and VIEW: load them here (the same calls AppTheme makes; the stored settings, so loading twice is harmless).
        runCatching { com.pokedaisy.app.companion.ui.theme.loadTheme() }
        runCatching { com.pokedaisy.app.companion.ui.theme.DarkMode.load() }
        runCatching { com.pokedaisy.app.companion.ui.theme.AppViews.load() }
        val uiMode = activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        com.pokedaisy.app.companion.ui.theme.DarkMode.systemDark = uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
        picture?.visibility = if (hasArt) View.VISIBLE else View.GONE
        shade?.visibility = if (hasArt) View.VISIBLE else View.GONE
        label?.setShadowLayer(if (hasArt) 6f * activity.resources.displayMetrics.density else 0f, 0f, 0f, Color.argb(0xC0, 0, 0, 0))
        if (hasArt) {
            // Over the game's art, whatever the THEME: dark while it's being read, white on it.
            view?.setBackgroundColor(Color.rgb(0x10, 0x13, 0x18))
            spinner?.indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
            label?.setTextColor(Color.WHITE)
            return
        }
        val c = runCatching { com.pokedaisy.app.companion.ui.LoadingCoverColors.of() }.getOrNull() ?: return
        view?.setBackgroundColor(Color.argb(0xF0, Color.red(c.page), Color.green(c.page), Color.blue(c.page)))
        spinner?.indeterminateTintList = ColorStateList.valueOf(c.accent)
        label?.setTextColor(c.text)
    }

    private val poll = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val f = runCatching { frames() }.getOrDefault(0L)
            if (firstFrames < 0 || f < firstFrames) firstFrames = f
            val running = f - firstFrames >= FRAMES && now - shownAt >= MIN_MS
            if (running || now - shownAt >= TIMEOUT_MS) hide() else handler.postDelayed(this, POLL_MS)
        }
    }

    private fun build(): FrameLayout {
        val density = activity.resources.displayMetrics.density
        val cover = FrameLayout(activity).apply {
            setBackgroundColor(Color.argb(0xF0, 0x0E, 0x12, 0x1C))
            isClickable = true // taps don't reach the game meanwhile
            isFocusable = false
        }
        val fill = { FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        picture = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }.also { cover.addView(it, fill()) }
        // [com.pokedaisy.app.companion.ui.GameLoadingCover]'s shade, so the library's cover runs on into this one.
        shade = View(activity).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                com.pokedaisy.app.companion.ui.LOADING_ART_SHADE.map { Color.argb((it * 255).toInt(), 0, 0, 0) }.toIntArray())
        }.also { cover.addView(it, fill()) }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val spinner = ProgressBar(activity, null, android.R.attr.progressBarStyleLarge).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(Color.rgb(0x6F, 0x9B, 0xFF))
        }
        this.spinner = spinner
        column.addView(spinner, LinearLayout.LayoutParams((56 * density).toInt(), (56 * density).toInt()))
        label = TextView(activity).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding((24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt(), 0)
        }
        column.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        cover.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        (activity.window.decorView as ViewGroup).addView(cover, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return cover
    }

    private companion object {
        const val POLL_MS = 120L
        /** Frames the game must draw before the cover goes (past the first, which may be a blank one). */
        const val FRAMES = 12L
        const val MIN_MS = 350L
        const val FADE_MS = 220L
        const val TIMEOUT_MS = 30_000L
    }
}
