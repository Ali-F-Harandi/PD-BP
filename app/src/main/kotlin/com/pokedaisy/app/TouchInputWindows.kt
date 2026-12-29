package com.pokedaisy.app

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Process
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.util.DisplayMetrics
import android.view.WindowManager
import com.pokedaisy.app.companion.ui.TouchGeometry
import com.pokedaisy.app.companion.ui.TouchHitModel
import com.pokedaisy.app.companion.ui.TouchHits
import com.pokedaisy.app.companion.ui.TouchPressTracker
import com.pokedaisy.app.companion.ui.startsOnStick
import com.pokedaisy.app.companion.ui.touchHits
import com.pokedaisy.app.companion.ui.excludeTouchRegions
import androidx.compose.ui.unit.IntRect
import kotlin.math.roundToInt

/**
 * The touch controls' fingers, read off the UI thread. Android hands a touch to the thread of the window it lands in,
 * and the UI thread also draws the companion: a tab switch held it 150-850 ms on a weak tablet (Galaxy Tab A, 2026-11-08),
 * and every press on the pad waited behind it while the game ran on. So the buttons' touch areas are small windows of
 * their own, see-through and never drawn, added from [thread]: their fingers go through the same hit test as the drawn
 * pad's ([touchHits]) straight into [tracker] - the game's buttons at once, the drawn pad's pressed look whenever the UI
 * thread gets to it.
 *
 * One window per button ([reaches]), no bigger than what a touch there would press: what's around them stays the HUD's
 * or the game's. A thumb between A and B still presses both: every window's fingers go through the one hit test in the
 * controls' own pixels, so a finger in A's window that is also in B's reach presses B too. (Nearby buttons used to share
 * one window, the box round them all: its empty corners took the taps of the HUD's buttons there, START with A / B / X / Y
 * reaching over the HUD's COMPANION on a phone held sideways - a Discord report, 1.7.0-beta.3.) The
 * windows sit over everything in the activity's window, so they let every touch through ([on] false) while anything
 * is open over the game ([TouchControlsView.inputAllowed]: a HUD panel, the QUICK MENU, the companion window...); the
 * drawn pad then takes the fingers itself, as it always did. Anything that goes wrong here (a window refused) leaves it
 * that way.
 *
 * Never on Samsung's Android ([supported]): after a configuration change (a rotation, dark mode, a controller
 * connecting) it updates every window of the activity from the UI thread, its sub-windows too
 * (ActivityThread.handleActivityConfigurationChanged -> WindowManagerGlobal.getRootViews(token) -> updateConfiguration,
 * read from an S9's framework.jar; stock Android updates the activity's own window alone), and a window only takes calls
 * on the thread that added it: 1.5.0 crashed on rotations on Galaxies (a player's report and Crashlytics, 2026-11-10: S26
 * on Android 17, S9 on Android 10; turning an S9 a few times in a game does it). Resources that nothing updates
 * ([FrozenContext]) make that call do nothing, which turned the crash from every rotation into about one in fifty; the
 * rest is the window's own update forcing one through on its thread at the same moment, which nothing here can rule out
 * (Samsung also runs that loop where the activity hears of no change, and Android refuses a sub-window of a sub-window,
 * which would have kept these out of it). So on Samsung the drawn pad takes the fingers, as before 1.5.0. Elsewhere the
 * frozen resources stay, in case another maker's Android does the same without the race.
 */
class TouchInputWindows(private val anchor: View, private val tracker: TouchPressTracker) {
    private val thread = HandlerThread("pokedaisy-touch", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    // Window-manager ownership follows the anchor's display, not the Activity that originally made it (SWAP).
    private var wm = anchor.context.getSystemService(WindowManager::class.java)
    private var displayContext = anchor.context
    private var sentDisplay = -1

    /** The windows' views' context: the activity's with resources of its own, frozen as they were when last set, so an
     * update of the activity's configuration never reads as a change to these windows (see the class doc). */
    private var padContext: Context = FrozenContext.of(anchor.context)

    // UI thread: what [sync] last handed over.
    private val loc = IntArray(2)
    private var sentToken: IBinder? = null
    private var sentRects: List<Rect> = emptyList()
    private var sentX = 0
    private var sentY = 0
    private var sentW = 0
    private var sentH = 0
    private var sentAllowed = false
    private var sentShown = false
    private var sentOn = false
    private var sentModel: TouchHitModel? = null
    private var sentReservedRaw: List<IntRect> = emptyList()
    private var sentExcluded: List<IntRect> = emptyList()
    private var released = false

    // [thread] only from here down.
    private val pads = ArrayList<Pad>()
    /** Windows no button wants just now, letting every touch through: the next button to need one takes it ([place]). */
    private val spares = ArrayList<Pad>()
    private val dropSpares = Runnable { spares.forEach(::remove); spares.clear() }
    private var token: IBinder? = null
    private var model: TouchHitModel? = null
    private var on = false
    private var rects: List<Rect> = emptyList()
    private var context: Context = padContext
    private var atX = 0
    private var atY = 0
    private var stale = false   // a window with a finger in it is still where its button was
    private val xs = FloatArray(MAX_FINGERS)
    private val ys = FloatArray(MAX_FINGERS)
    private val onStick = BooleanArray(MAX_FINGERS)

    /** One window: its place in the controls' own pixels ([rect]) and the fingers on it now (the controls' pixels). */
    private inner class Pad(context: Context, val rect: Rect) : View(context) {
        val fx = FloatArray(MAX_FINGERS)
        val fy = FloatArray(MAX_FINGERS)
        /** Which of them went down on the circle pad: it's theirs until they lift ([touchHits]). */
        val stick = BooleanArray(MAX_FINGERS)
        private var stickIds = 0 // a bit per pointer id (0-31)
        var n = 0
        /** A finger is down in it (from its first to its last): it keeps its place until then ([matchPads]). */
        var busy = false

        init { setWillNotDraw(true) }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            n = 0
            val action = e.actionMasked
            // Debug builds: how long a press waited before it reached us (the UI thread's waits shouldn't show here).
            if (BuildConfig.DEBUG && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)) {
                Log.d("pokedaisy/touch", "press after ${android.os.SystemClock.uptimeMillis() - e.eventTime} ms")
            }
            if (action == MotionEvent.ACTION_DOWN) { stickIds = 0; busy = true }
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                val i = e.actionIndex
                val bit = 1 shl e.getPointerId(i)
                val taken = model?.let { startsOnStick(it, e.getX(i) + rect.left, e.getY(i) + rect.top) } == true
                stickIds = if (taken) stickIds or bit else stickIds and bit.inv()
            }
            if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
                val lifted = if (action == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
                for (i in 0 until e.pointerCount) {
                    if (i == lifted || n == MAX_FINGERS) continue
                    fx[n] = e.getX(i) + rect.left
                    fy[n] = e.getY(i) + rect.top
                    stick[n] = stickIds and (1 shl e.getPointerId(i)) != 0
                    n++
                }
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) busy = false
            fingersChanged()
            // The buttons moved under this finger: its window goes where it's wanted now.
            if (!busy && stale) handler.post { if (stale) place() }
            return true
        }
    }

    /** UI thread: the windows for [model] (null: none), letting touches through unless [allowed]. Cheap when nothing changed. */
    fun sync(model: TouchHitModel?, allowed: Boolean, reservedInWindow: List<IntRect> = emptyList()) {
        if (released) return
        val token = if (anchor.isAttachedToWindow) anchor.windowToken else null
        val display = anchor.display?.takeIf { it.isValid }
        val displayChanged = (display?.displayId ?: -1) != sentDisplay
        if (displayChanged) {
            sentDisplay = display?.displayId ?: -1
            displayContext = display?.let(anchor.context::createDisplayContext) ?: anchor.context
            padContext = FrozenContext.of(displayContext)
        }
        if (token != null) anchor.getLocationInWindow(loc) else { loc[0] = 0; loc[1] = 0 }
        val w = anchor.width
        val h = anchor.height
        val shown = anchor.isShown
        // Fast-path: nothing affecting window placement or visibility changed since the last pre-draw.
        if (!displayChanged && token == sentToken && loc[0] == sentX && loc[1] == sentY &&
            w == sentW && h == sentH && allowed == sentAllowed && shown == sentShown &&
            model === sentModel && reservedInWindow == sentReservedRaw
        ) return
        sentW = w; sentH = h; sentAllowed = allowed; sentShown = shown; sentReservedRaw = reservedInWindow
        val reserved = if (reservedInWindow.isEmpty()) emptyList() else reservedInWindow.map {
            IntRect(it.left - loc[0], it.top - loc[1], it.right - loc[0], it.bottom - loc[1])
        }
        val excluded = if (model?.excluded.isNullOrEmpty()) reserved else model!!.excluded + reserved
        val raw = if (token != null && model != null) reaches(model, w, h) else emptyList()
        val rects = (if (excluded.isEmpty()) raw else excludeTouchRegions(raw, excluded)).map { Rect(it.left, it.top, it.right, it.bottom) }
        val on = allowed && token != null && rects.isNotEmpty() && shown
        if (!displayChanged && token == sentToken && rects == sentRects && loc[0] == sentX && loc[1] == sentY && on == sentOn && model === sentModel && excluded == sentExcluded) return
        sentToken = token; sentRects = rects; sentX = loc[0]; sentY = loc[1]; sentOn = on; sentModel = model
        sentExcluded = excluded
        val hitModel = model?.let { if (excluded.isEmpty()) it else TouchHitModel(it.placed, it.fit, it.eightWay, excluded) }
        val x = loc[0]
        val y = loc[1]
        // Capture both for this handoff: a rapid detach/reattach must not combine an old manager with a new context.
        val manager = displayContext.getSystemService(WindowManager::class.java)
        val context = padContext
        handler.post { apply(token, hitModel, rects, x, y, on, manager, context) }
    }

    /**
     * UI thread, from the activity's onPause: every window gone, and waited for (at most [DROP_WAIT_MS]). Xiaomi's Android
     * 12 stops each of the activity's windows on its own thread while it holds the window manager's lock
     * (WindowManagerGlobal.setStoppedState -> Handler.runWithScissors): a window this thread was still removing then waited
     * for that lock, and the UI thread for this thread, until "PokeDaisy isn't responding" (PD-W3H3ED, a Mi 10T Pro
     * leaving a game). With the removal over before onStop, there's nothing to wait for. The next [sync] adds them again.
     */
    fun dropAndWait() {
        if (released) return
        sync(null, false)
        val done = java.util.concurrent.CountDownLatch(1)
        handler.post { removeAll(); done.countDown() }
        runCatching { done.await(DROP_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    /** UI thread: every window gone, the thread ended (the activity's going). */
    fun release() {
        if (released) return
        released = true
        handler.post {
            removeAll()
            thread.quitSafely()
        }
    }

    /** UI thread, from the activity's onConfigurationChanged: windows added from now on start from the new
     * configuration, frozen in turn; the ones up keep theirs (see the class doc). */
    fun configurationChanged() {
        if (!released) padContext = FrozenContext.of(displayContext)
    }

    /** A context whose resources are its own and never updated: a copy of [base]'s, configuration and all. */
    private class FrozenContext(base: Context) : ContextWrapper(base) {
        @Suppress("DEPRECATION") // The one way to resources that ResourcesManager doesn't keep up to date.
        private val frozen = Resources(
            base.resources.assets,
            DisplayMetrics().apply { setTo(base.resources.displayMetrics) },
            Configuration(base.resources.configuration),
        )

        override fun getResources(): Resources = frozen

        companion object {
            fun of(c: Context): Context = runCatching { FrozenContext(c) }.getOrDefault(c)
        }
    }

    private fun apply(token: IBinder?, model: TouchHitModel?, rects: List<Rect>, x: Int, y: Int, on: Boolean,
                      manager: WindowManager, context: Context) {
        this.model = model
        this.rects = rects
        this.context = context
        val moved = x != atX || y != atY || on != this.on
        atX = x; atY = y
        if (manager !== wm || token != this.token) {
            removeAll()
            wm = manager
            this.token = token
        }
        val wasOn = this.on
        this.on = on
        place(moved)
        // Letting go of the game's buttons when the drawn pad takes over (a finger still down was ours).
        if (wasOn && !on) { pads.forEach { it.n = 0 }; tracker.update(TouchPressTracker.SOURCE_WINDOWS, TouchHits.NONE) }
    }

    /**
     * The windows where [rects] wants them. The ones the controls have are moved, and only the difference added or removed:
     * every window added hands the system new binders, and remaking them all whenever a reach moved (a DS battle's strip,
     * every few frames) passed Android 15's limit, which ends the app (a bug report, 1.7.1-beta.4: Black 2 on a Xiaomi closed
     * twice mid-battle, "EXCESSIVE BINDER OBJECTS: Too many Binders sent to SYSTEM"). A window with a finger in it stays put
     * until the finger lifts ([matchPads], [stale]). One no button wants (the HUD or a menu over the controls) waits
     * [SPARE_MS] for the next that does: removed and added again each time, a session went through 11 a minute, each with a
     * graphics surface of its own, and a realme's system stopped handing buffers back to any of the app's windows after
     * some hundreds (PD-XSBLWV, 1.7.2: the picture and the touch stood still, twice). [moved]: the controls themselves moved, or their windows turned on / off.
     */
    private fun place(moved: Boolean = false) {
        val token = token ?: return
        val match = matchPads(pads.map { it.rect }, pads.map { it.busy }, rects)
        stale = match.waiting
        val had = pads.toList()
        for ((i, pad) in had.withIndex()) {
            val to = match.to[i]
            when {
                to == MATCH_REMOVE -> {
                    pads -= pad
                    pad.n = 0
                    spares += pad
                    runCatching { wm.updateViewLayout(pad, params(pad.rect, token, atX, atY, on = false)) }
                    handler.removeCallbacks(dropSpares)
                    handler.postDelayed(dropSpares, SPARE_MS)
                }
                to >= 0 && pad.rect != rects[to] -> {
                    pad.rect.set(rects[to])
                    runCatching { wm.updateViewLayout(pad, params(pad.rect, token, atX, atY, on)) }
                }
                moved -> runCatching { wm.updateViewLayout(pad, params(pad.rect, token, atX, atY, on)) }
            }
        }
        for (r in match.add) if (!reuse(rects[r], token)) add(Pad(context, Rect(rects[r])), token, atX, atY, on)
    }

    /** A spare window put at [rect]; false when there's none, or the system won't move it (it's removed then). */
    private fun reuse(rect: Rect, token: IBinder): Boolean {
        val pad = spares.removeLastOrNull() ?: return false
        pad.rect.set(rect)
        val moved = runCatching { wm.updateViewLayout(pad, params(pad.rect, token, atX, atY, on)) }.isSuccess
        if (moved) pads += pad else remove(pad)
        return moved
    }

    private fun remove(pad: Pad) { runCatching { wm.removeViewImmediate(pad) } }

    private fun add(pad: Pad, token: IBinder, x: Int, y: Int, on: Boolean) {
        runCatching { wm.addView(pad, params(pad.rect, token, x, y, on)) }
            .onSuccess { pads += pad }
            .onFailure { Log.w("pokedaisy", "touch input window refused: the drawn pad keeps the fingers", it) }
    }

    private fun removeAll() {
        handler.removeCallbacks(dropSpares)
        dropSpares.run()
        pads.forEach(::remove)
        pads.clear()
        tracker.update(TouchPressTracker.SOURCE_WINDOWS, TouchHits.NONE)
    }

    private fun params(r: Rect, token: IBinder, x: Int, y: Int, on: Boolean) = WindowManager.LayoutParams(
        r.width(), r.height(), WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
            (if (on) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        this.x = x + r.left
        this.y = y + r.top
        this.token = token
        title = "PokeDaisy touch"
        windowAnimations = 0
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    /** A pad's fingers changed: every window's fingers through the hit test, into [tracker]. */
    private fun fingersChanged() {
        val m = model ?: return
        if (!on) return
        var n = 0
        for (pad in pads) for (i in 0 until pad.n) if (n < MAX_FINGERS) {
            xs[n] = pad.fx[i]; ys[n] = pad.fy[i]; onStick[n] = pad.stick[i]; n++
        }
        tracker.update(TouchPressTracker.SOURCE_WINDOWS, touchHits(m, xs, ys, n, onStick))
    }

    companion object {
        private const val MAX_FINGERS = 10
        const val MATCH_KEEP = -1
        const val MATCH_REMOVE = -2

        /** What [matchPads] found: per window the place it goes to, [MATCH_KEEP] (a finger holds it where it is) or
         * [MATCH_REMOVE]; the places needing a window of their own ([add]); whether a held window waits to move. */
        class Match(val to: IntArray, val add: List<Int>, val waiting: Boolean)

        /**
         * Which window goes to which of [want]'s places. A window already at one stays, finger or not. One with a finger in
         * it never moves: matched by their order in the list, every window after the one the HUD covered or uncovered became
         * the next button, and a finger held there counted from the old window's corner to the new one's - a press on a button
         * nobody touched (FireRed's HELP, L or R, opening by itself as a battle started; 1.7.1). Windows with no finger take
         * the places left.
         */
        fun <T> matchPads(have: List<T>, busy: List<Boolean>, want: List<T>): Match {
            val to = IntArray(have.size) { MATCH_REMOVE }
            val taken = BooleanArray(want.size)
            for (i in have.indices) {
                val w = want.indices.firstOrNull { !taken[it] && want[it] == have[i] } ?: continue
                to[i] = w
                taken[w] = true
            }
            var waiting = false
            for (i in have.indices) if (to[i] == MATCH_REMOVE && busy[i]) { to[i] = MATCH_KEEP; waiting = true }
            val left = ArrayDeque(want.indices.filter { !taken[it] })
            for (i in have.indices) if (to[i] == MATCH_REMOVE) to[i] = left.removeFirstOrNull() ?: break
            return Match(to, left.toList(), waiting)
        }

        /** How long a window nothing wants waits for a button to need one. */
        const val SPARE_MS = 30_000L

        /** How long [dropAndWait] waits for the windows to go. */
        const val DROP_WAIT_MS = 500L

        /** Whether this device can have them: not on Samsung's Android (see the class doc). */
        val supported: Boolean = !Build.MANUFACTURER.equals("samsung", ignoreCase = true)

        /** Each button's reach (what [touchHits] would press there) in a [w]x[h] area, one box per button, clipped to the
         * area. Never one box round several buttons: its empty corners would take the taps of what's under them. */
        fun reaches(model: TouchHitModel, w: Int, h: Int): List<IntRect> {
            val p = model.placed
            val slop = 10 * p.dp
            val reach = ArrayList<IntRect>()
            val fit = model.fit
            if (fit != null) {
                for (it in fit.items) reach += IntRect(it.touch.left.toInt(), it.touch.top.toInt(), it.touch.right.roundToInt(), it.touch.bottom.roundToInt())
            } else for (item in p.items) {
                val (rx, ry) = when (item.shape) {
                    TouchGeometry.Shape.CROSS -> item.w / 2 * 1.4f to item.w / 2 * 1.4f
                    TouchGeometry.Shape.STICK -> item.w / 2 * TouchGeometry.STICK_REACH to item.w / 2 * TouchGeometry.STICK_REACH
                    TouchGeometry.Shape.ROUND -> (item.w / 2 * 1.25f + slop * 0.25f).let { it to it }
                    TouchGeometry.Shape.PILL -> item.w / 2 + slop to item.h / 2 + slop
                }
                reach += IntRect((item.cx - rx).toInt(), (item.cy - ry).toInt(), (item.cx + rx).roundToInt(), (item.cy + ry).roundToInt())
            }
            return reach.mapNotNull { r ->
                IntRect(maxOf(r.left, 0), maxOf(r.top, 0), minOf(r.right, w), minOf(r.bottom, h)).takeIf { it.width > 0 && it.height > 0 }
            }.distinct().sortedWith(compareBy({ it.top }, { it.left }))
        }
    }
}

/** The native host's geometry bridge; shared hit testing and input-window clipping consume the result. */
internal fun View.touchExclusionInWindow(): IntRect? {
    if (!isAttachedToWindow || !isShown || width <= 0 || height <= 0) return null
    val at = IntArray(2)
    getLocationInWindow(at)
    return IntRect(at[0], at[1], at[0] + width, at[1] + height)
}
