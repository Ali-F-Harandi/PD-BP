package com.pokedaisy.app

/** Takes [activity]'s content out of touch mode, so a Compose focus request made now takes (FocusJump: a D-pad press
 * after a tap). ui-preview has its own no-op. */
fun leaveTouchMode(activity: androidx.activity.ComponentActivity) {
    activity.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0)?.requestFocusFromTouch()
}

/** Runs [act] once Android has left touch mode and focused something, each time [wanted] holds as it leaves. Not while a
 * text field is being typed in: a real keyboard's first letter ends touch mode too, and the field must keep the rest. */
fun onTouchModeLeft(activity: androidx.activity.ComponentActivity, wanted: () -> Boolean, act: () -> Unit) {
    val root = activity.window.decorView
    root.viewTreeObserver.addOnTouchModeChangeListener { touch ->
        if (!touch && wanted() && activity.currentFocus?.onCheckIsTextEditor() != true) root.post { act() }
    }
}
