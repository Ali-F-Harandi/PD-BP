package com.pokedaisy.app

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Where the screens' slow reads go (a ROM hashed or its tables read, a save parsed, a folder listed): one thread at
 * [Thread.MIN_PRIORITY] for small reads and one for whole ROMs, each a job at a time, so the UI thread never waits on a
 * file and two whole ROMs are never read at once.
 * The library froze for 5 s once, hashing ROM hacks while drawing its tiles (an ANR on the Thor, 2026-11-30); debug builds
 * log any such wait ([UiStallWatch]).
 *
 * From a click: [run] (the answer back on the UI thread). From a screen: [rememberOffMain] (a [Loaded] that starts
 * [Loaded.Loading]: show [com.pokedaisy.app.companion.ui.LoadingDots] meanwhile).
 */
object UiWork {
    private fun lane(name: String) = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, name).apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }

    /** Small reads a tap waits on (a folder listed, a picture decoded): never queued behind a [heavy] one. */
    private val quick = lane("pokedaisy-ui-work")
    /** Whole-ROM reads (a hash, a hack's tables), one at a time. */
    private val heavy = lane("pokedaisy-ui-work-rom")
    private val main = Handler(Looper.getMainLooper())

    /** The lanes for coroutines (`withContext(UiWork.dispatcher(heavy))`). */
    private val quickDispatcher = quick.asCoroutineDispatcher()
    private val heavyDispatcher = heavy.asCoroutineDispatcher()
    fun dispatcher(heavy: Boolean = false) = if (heavy) heavyDispatcher else quickDispatcher

    /** [work] on a worker ([heavy]: it reads a whole ROM), then [done] with its result (or failure) on the UI thread. */
    fun <T> run(work: () -> T, heavy: Boolean = false, done: (Result<T>) -> Unit) {
        (if (heavy) this.heavy else quick).execute {
            val result = runCatching(work)
            main.post { done(result) }
        }
    }
}

/** A value read off the UI thread: [Loading] until it's there. */
sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Ready<T>(val value: T) : Loaded<T>

    /** The value, or null while loading. */
    val valueOrNull: T? get() = (this as? Ready<T>)?.value
}

/**
 * [work] run on a [UiWork] lane ([heavy]: it reads a whole ROM) whenever [keys] change, the screen redrawn with its result. A failure reads as [fallback]
 * (the screens' reads all have a "nothing here" answer). A change of [keys] starts over at [Loaded.Loading].
 */
@Composable
fun <T> rememberOffMain(vararg keys: Any?, fallback: T, heavy: Boolean = false, work: () -> T): State<Loaded<T>> =
    produceState<Loaded<T>>(Loaded.Loading, *keys) {
        value = Loaded.Ready(withContext(UiWork.dispatcher(heavy)) { runCatching(work).getOrDefault(fallback) })
    }
