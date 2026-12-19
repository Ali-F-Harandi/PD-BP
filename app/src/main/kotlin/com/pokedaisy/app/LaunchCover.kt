package com.pokedaisy.app

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.view.PixelCopy
import android.view.ViewGroup
import android.widget.ImageView

/**
 * The library's own picture held over it while a game opens. The game turns the shared in-game colours on as it resumes
 * (OptionColors.inGame, GAME COLORS' hue), and the library, still on screen behind the opening game, redrew once in the
 * game's colours (the user's report, 2026-11-29). The picture is a PixelCopy of the window, so it's exactly what was shown;
 * with no picture the game starts all the same. [inFront]: the library is still the resumed activity.
 */
class LaunchCover(private val activity: Activity, private val inFront: () -> Boolean) {
    private var cover: ImageView? = null

    /** Lays the picture over the library, then runs [start] (a game's activity). */
    fun holdThen(start: () -> Unit) {
        val root = activity.window.decorView as? ViewGroup
        if (cover != null || root == null || root.width <= 0 || root.height <= 0) { start(); return }
        val shot = runCatching { Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888) }
            .getOrNull() ?: run { start(); return }
        var started = false
        fun go() { if (!started) { started = true; start() } }
        try {
            PixelCopy.request(activity.window, shot, { result ->
                if (result == PixelCopy.SUCCESS && !activity.isFinishing && cover == null) {
                    val view = ImageView(activity).apply {
                        setImageBitmap(shot)
                        scaleType = ImageView.ScaleType.FIT_XY
                        isClickable = true // nothing behind it takes a tap meanwhile
                    }
                    root.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    cover = view
                    // A game that didn't open (the library still in front): the live library back, not a stuck picture.
                    root.postDelayed({ if (inFront() && cover === view) drop() }, 3000)
                }
                go()
            }, Handler(activity.mainLooper))
        } catch (e: IllegalArgumentException) {
            go()
        }
    }

    /** Takes the picture away on the next frame (the library's onResume: its own colours are back by then). */
    fun dropSoon() {
        activity.window.decorView.post { drop() }
    }

    private fun drop() {
        cover?.let { (it.parent as? ViewGroup)?.removeView(it) }
        cover = null
    }
}
