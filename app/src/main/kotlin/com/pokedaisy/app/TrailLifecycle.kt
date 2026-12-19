package com.pokedaisy.app

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Bundle
import com.pokedaisy.app.diag.Trail

/** The detailed log's lines for the app's screens coming, going and turning ([Trail]): which one, on which display. */
object TrailLifecycle : Application.ActivityLifecycleCallbacks, ComponentCallbacks2 {
    private fun line(a: Activity, what: String) = Trail.note {
        val c = a.resources.configuration
        val display = if (android.os.Build.VERSION.SDK_INT >= 30) runCatching { a.display?.displayId }.getOrNull() else null
        val turn = if (c.orientation == Configuration.ORIENTATION_PORTRAIT) "upright" else "sideways"
        "${a.javaClass.simpleName} $what (display ${display ?: "?"}, ${c.screenWidthDp}x${c.screenHeightDp} dp $turn)"
    }

    override fun onActivityCreated(a: Activity, state: Bundle?) = line(a, if (state == null) "created" else "created again")
    override fun onActivityResumed(a: Activity) = line(a, "resumed")
    override fun onActivityPaused(a: Activity) = line(a, "paused")
    override fun onActivityDestroyed(a: Activity) = line(a, if (a.isFinishing) "closed" else "destroyed")
    override fun onActivityStarted(a: Activity) = Unit
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit

    // Android asking the app for memory back: often the last thing before it ends the app.
    override fun onTrimMemory(level: Int) = Trail.note { "low memory (level $level)" }
    @Deprecated("Deprecated in Java")
    override fun onLowMemory() = Trail.note { "the device is out of memory" }
    override fun onConfigurationChanged(newConfig: Configuration) = Unit
}
