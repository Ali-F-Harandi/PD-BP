package com.pokedaisy.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ComposeView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.view.Gravity
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import java.nio.ByteBuffer
import java.nio.LongBuffer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A DS game's bottom (touch) screen on the bottom display, where the companion goes for a GBA game: the DS's own
 * picture and its stylus from this screen's touches. The companion goes on the game's screen instead, as on a
 * one-screen device (PokeDaisyActivity.syncPresentation). The frame is copied between frames on the emu thread
 * ([NdsBottomFrame.publish]), like the top screen's ([EmulatorView.publishFrame]).
 */
object NdsBottomFrame {
    const val W = 256
    const val H = 192

    private val lock = Any()
    private val pixels: ByteBuffer = ByteBuffer.allocateDirect(W * H * 4)
    private val pixelWords: LongBuffer = pixels.duplicate().asLongBuffer()
    /** The core's bottom-screen buffer while a DS core runs ([bind] / [unbind]). */
    private var source: ByteBuffer? = null
    private var sourceWords: LongBuffer? = null
    /** The frame in [pixels] is the one the views last drew (or were told to draw): set again only by a frame that differs. */
    private var fresh = false
    private val views = CopyOnWriteArrayList<NdsTouchScreenView>()

    /** Emu thread, once the DS core is up. */
    fun bind(buffer: ByteBuffer?) = synchronized(lock) {
        source = buffer
        sourceWords = buffer?.duplicate()?.asLongBuffer()
        fresh = false
        held = false
    }

    /** Emu thread, before the core frees its buffer. */
    fun unbind() = synchronized(lock) { source = null; sourceWords = null; fresh = false; held = false }

    /** DS LAYOUT's transition hold (EmulatorEngine.dsHold): the last frame stays, new ones aren't taken, and taps don't
     * reach the game (it's behind the held picture). Emu thread. */
    @Volatile var held = false

    /** Emu thread, after each frame the screen shows. A frame like the last one changes nothing: no copy, no redraw (the
     * touch screen is still most of the time, and redrawing it every frame kept the UI thread and the RenderThread busy, a
     * quarter of a core on a Galaxy S9). */
    fun publish() {
        if (held) return
        synchronized(lock) {
            val src = source ?: return
            if (fresh && sameAsShown()) return
            fresh = true
            src.rewind()
            pixels.clear()
            pixels.put(src)
            blank = isOneColour()
        }
        for (v in views) v.postInvalidateOnAnimation()
    }

    // ~24,600 words: a few hundredths of a millisecond, against a copy, an upload and a draw on two threads.
    private fun sameAsShown(): Boolean {
        val a = sourceWords ?: return false
        val b = pixelWords
        for (i in 0 until b.capacity()) if (a.get(i) != b.get(i)) return false
        return true
    }

    /** The last frame is one colour (a fade, an evolution's blank touch screen): nothing there to touch. */
    @Volatile var blank = false
        private set

    // A 16 x 12 grid of the frame's pixels all alike.
    private fun isOneColour(): Boolean {
        val first = pixels.getInt(0)
        for (gy in 0 until 12) for (gx in 0 until 16) {
            val x = gx * W / 16 + W / 32
            val y = gy * H / 12 + H / 24
            if (pixels.getInt((y * W + x) * 4) != first) return false
        }
        return true
    }

    /** A copy of the frame shown now (the held one while [held]). */
    fun snapshot(): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { copyInto(it) }

    internal fun copyInto(bitmap: Bitmap) = synchronized(lock) {
        pixels.rewind()
        bitmap.copyPixelsFromBuffer(pixels)
    }

    internal fun attach(v: NdsTouchScreenView) = views.add(v)
    internal fun detach(v: NdsTouchScreenView) = views.remove(v)

    /** The bottom display's content for a DS game: its touch screen, on black. */
    fun content(context: Context): View = FrameLayout(context).apply {
        setBackgroundColor(Color.BLACK)
        addView(NdsTouchScreenView(context), FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }
}

/**
 * The bottom display for a DS game on two screens: the DS touch screen, or the companion in its place (the player's
 * pick, Prefs.dsBottomCompanion). One button switches them, in the same place for both: centred in the bar the touch
 * screen's 4:3 leaves under it (COMPANION, or GAME SCREEN back), the companion taking the touch screen's area above it.
 * BACK with nothing left to go back from also returns to the touch screen (PokeDaisyActivity.companionBackTap).
 * DS TOUCH SCREEN > FILL ([fill], Prefs.dsTouchFill): the touch screen stretched over the whole display, the companion
 * too, and the switch a small see-through tab on the right edge halfway down - DS touch screens keep their buttons in
 * the corners and along the bottom, and a tab running off the edge is the side panel's way of opening the companion.
 * COMPANION BUTTON off ([switchShown], Prefs.companionTab) hides the switch, bar and tab alike: the touch screen then has
 * the display, and the COMPANION hotkey / BACK still switch.
 */
@SuppressLint("ViewConstructor")
class NdsBottomHost(
    context: Context,
    companion: () -> View,
    showCompanion: Boolean,
    /** The player switched: true = the companion now. */
    private val onSwitch: (Boolean) -> Unit,
    fill: Boolean = false,
    /** SETTINGS > COMPANION BUTTON: the switch shown at all. */
    switchShown: Boolean = true,
    /** A 3DS game's touch screen (its own SurfaceView, drawn by Azahar at its 4:3) in place of the DS picture. It stays
     * laid out while the companion shows (moved off the display): its surface going away would leave Azahar drawing into
     * a window that's gone. */
    private val screen: View? = null,
    /** The finger let go in the game when the touch screen goes away. */
    private val releaseTouch: () -> Unit = { MgbaCore.pkNdsTouch(false, 0, 0) },
) : FrameLayout(context) {
    private val touchView = NdsTouchScreenView(context).takeIf { screen == null }
    private val touch = FrameLayout(context).apply {
        setBackgroundColor(Color.BLACK)
        addView(screen ?: touchView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.TOP))
    }
    private val companionView = companion()
    private var label by mutableStateOf(showCompanion)
    private var tabbed by mutableStateOf(fill)
    private var switchOn by mutableStateOf(switchShown)
    private val button = CompanionColors.track(ComposeView(context)).apply {
        setContent {
            if (!switchOn) {
                // COMPANION BUTTON off: nothing (the view is GONE too).
            } else if (tabbed) {
                // See-through, so the touch screen's own picture under it still shows.
                Box(Modifier.alpha(TAB_ALPHA)) { com.pokedaisy.app.companion.ui.DsScreenSwitchTab(label) { show(!showingCompanion) } }
            } else {
                val m = rememberGbaTextMetrics()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    OptionButton(if (label) tr("GAME SCREEN") else tr("COMPANION"), m, onClick = { show(!showingCompanion) })
                }
            }
        }
    }
    var showingCompanion = showCompanion
        private set

    /** DS TOUCH SCREEN > FILL: the touch screen and the companion over the whole display, the switch a tab. */
    var fill = fill
        set(v) {
            if (field == v) return
            field = v
            tabbed = v
            touchView?.stretch = v
            relayout(width, height)
        }

    /** SETTINGS > COMPANION BUTTON: off, no switch and no bar for it. */
    var switchShown = switchShown
        set(v) {
            if (field == v) return
            field = v
            switchOn = v
            button.visibility = if (v) VISIBLE else GONE
            relayout(width, height)
        }

    init {
        setBackgroundColor(Color.BLACK)
        touchView?.stretch = fill
        addView(touch, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(companionView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.TOP))
        addView(button, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        button.visibility = if (switchShown) VISIBLE else GONE
        apply(showCompanion)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        relayout(w, h)
    }

    private fun relayout(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        post {
            // A 3DS touch screen is drawn centred in its surface: the surface keeps to the picture's area, above the bar.
            screen?.layoutParams = (screen?.layoutParams as? LayoutParams)?.apply {
                height = if (fill) LayoutParams.MATCH_PARENT
                else minOf(h, (minOf(w.toFloat() / NdsBottomFrame.W, h.toFloat() / NdsBottomFrame.H) * NdsBottomFrame.H).toInt())
            }
            if (fill) {
                touch.layoutParams = (touch.layoutParams as LayoutParams).apply { height = LayoutParams.MATCH_PARENT }
                companionView.layoutParams = (companionView.layoutParams as LayoutParams).apply { height = LayoutParams.MATCH_PARENT }
                button.layoutParams = (button.layoutParams as LayoutParams).apply {
                    width = LayoutParams.WRAP_CONTENT
                    height = LayoutParams.WRAP_CONTENT
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                }
            } else {
                // The touch screen's height at its own 4:3 (NdsTouchScreenView), the button's bar the rest; a display with
                // no room under it (a 4:3 one: the Retroid Pocket Duo's) keeps a bar of a button's height, the touch screen
                // shrunk to fit above it like the companion - the button sat over its bottom row of buttons there.
                val screenH = minOf(h, (minOf(w.toFloat() / NdsBottomFrame.W, h.toFloat() / NdsBottomFrame.H) * NdsBottomFrame.H).toInt())
                // With the switch hidden (COMPANION BUTTON off) there's no bar to keep: the touch screen as large as fits.
                val minBar = if (switchShown) (resources.displayMetrics.density * 56).toInt() else 0
                val bar = maxOf(h - screenH, minBar)
                touch.layoutParams = (touch.layoutParams as LayoutParams).apply { height = h - bar; gravity = Gravity.TOP }
                companionView.layoutParams = (companionView.layoutParams as LayoutParams).apply { height = h - bar }
                button.layoutParams = (button.layoutParams as LayoutParams).apply {
                    width = LayoutParams.MATCH_PARENT
                    height = bar
                    gravity = Gravity.BOTTOM
                }
            }
            requestLayout()
        }
    }

    private companion object {
        /** The tab over the touch screen: there, but not in the way. */
        const val TAB_ALPHA = 0.7f
    }

    /** Shows the companion ([on]) or the touch screen, and tells [onSwitch] when that's a change. */
    fun show(on: Boolean) {
        if (on == showingCompanion) return
        apply(on)
        onSwitch(on)
    }

    /** The same switch made by the app for a moment (a battle's bag / party up on the touch screen): the player's pick
     * ([onSwitch], Prefs.dsBottomCompanion) is left as it is. */
    fun showForNow(on: Boolean) {
        if (on != showingCompanion) apply(on)
    }

    private fun apply(on: Boolean) {
        showingCompanion = on
        label = on
        companionView.visibility = if (on) VISIBLE else GONE
        if (screen != null) {
            // Off the display rather than gone (see [screen]); the companion covers the rest.
            touch.translationX = if (on) (resources.displayMetrics.widthPixels * 2).toFloat() else 0f
        } else {
            touch.visibility = if (on) GONE else VISIBLE
        }
        // No stylus left down on a screen that's gone.
        if (on) releaseTouch()
    }
}

/** The DS's bottom screen, as large as fits at its own 4:3, top-centred ([stretch]: over the whole view); touches on it
 * are the stylus. */
class NdsTouchScreenView(context: Context) : View(context) {
    private val bitmap = Bitmap.createBitmap(NdsBottomFrame.W, NdsBottomFrame.H, Bitmap.Config.ARGB_8888)
    private val paint = Paint().apply { isFilterBitmap = false }
    private val dst = Rect()

    /** DS TOUCH SCREEN > FILL: the picture stretched over the view (taps follow it). */
    var stretch = false
        set(v) {
            if (field == v) return
            field = v
            place(width, height)
            invalidate()
        }

    init { CompanionColors.trackGame(this) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NdsBottomFrame.attach(this)
    }

    override fun onDetachedFromWindow() {
        NdsBottomFrame.detach(this)
        MgbaCore.pkNdsTouch(false, 0, 0)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = place(w, h)

    private fun place(w: Int, h: Int) {
        if (stretch) { dst.set(0, 0, w, h); return }
        val scale = minOf(w.toFloat() / NdsBottomFrame.W, h.toFloat() / NdsBottomFrame.H)
        val dw = (NdsBottomFrame.W * scale).toInt()
        val dh = (NdsBottomFrame.H * scale).toInt()
        val left = (w - dw) / 2
        dst.set(left, 0, left + dw, dh)
    }

    override fun onDraw(canvas: Canvas) {
        NdsBottomFrame.copyInto(bitmap)
        canvas.drawBitmap(bitmap, null, dst, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dst.isEmpty) return false
        // A held picture (DS LAYOUT's transition hold): the game behind it isn't what's shown.
        if (NdsBottomFrame.held) {
            MgbaCore.pkNdsTouch(false, 0, 0)
            return true
        }
        val x = ((event.x - dst.left) * NdsBottomFrame.W / dst.width()).toInt()
        val y = ((event.y - dst.top) * NdsBottomFrame.H / dst.height()).toInt()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val inside = x in 0 until NdsBottomFrame.W && y in 0 until NdsBottomFrame.H
                MgbaCore.pkNdsTouch(inside, x, y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> MgbaCore.pkNdsTouch(false, 0, 0)
        }
        return true
    }
}

/**
 * A DS game's touch screen on a one-screen device held upright (GitHub #244): delegates to the shared [DsTouchPane]
 * in `shared-ui` with Android's [NdsTouchScreenView]; [switchShown] = SETTINGS > COMPANION BUTTON.
 */
@Composable
fun DsTouchPane(showCompanion: Boolean, onSwitch: (Boolean) -> Unit, switchShown: Boolean = true, companion: @Composable () -> Unit) {
    val sideways = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    DsTouchPane(
        showCompanion = showCompanion,
        onSwitch = onSwitch,
        switchShown = switchShown,
        companion = companion,
        screen = { mod -> AndroidView({ NdsTouchScreenView(it) }, mod) },
        sideways = sideways,
        onReleaseTouch = { MgbaCore.pkNdsTouch(false, 0, 0) },
    )
}

/**
 * Two screens, a DS / 3DS game: while a battle's bag or party (the game's own screen, on its touch screen) is up, the
 * second display shows the touch screen instead of the companion, and the companion again once it closes (a Retroid
 * Duo report: Platinum / Black's party showed a BACK that did nothing, the game's screen hidden under it). It acts only
 * when that changes, so a switch the player makes while it's up stays, and it gives the companion back only if it took
 * it away.
 */
class DsBottomBattle {
    private var up = false
    private var tookIt = false

    /** [screenUp]: the game's bag / party is up now; [showingCompanion]: what the display shows. The companion's
     * new visibility for [NdsBottomHost.showForNow], or null to leave it. */
    fun next(screenUp: Boolean, showingCompanion: Boolean): Boolean? {
        if (screenUp == up) return null
        up = screenUp
        return when {
            screenUp && showingCompanion -> { tookIt = true; false }
            !screenUp && tookIt -> { tookIt = false; true.takeIf { !showingCompanion } }
            else -> null
        }
    }
}
