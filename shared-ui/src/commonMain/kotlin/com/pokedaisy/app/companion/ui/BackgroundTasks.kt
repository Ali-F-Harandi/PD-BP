package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.composed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

/**
 * Long jobs that go on whatever page is open (CLOUD SYNC's library sync, ScreenScraper's media and the covers), so the
 * app's pages can float their progress at the bottom ([BackgroundTasksOver]) and the player knows something is running.
 * Process-wide Compose state: change it on the UI thread (the jobs post there, as they already do for their own state).
 */
object BackgroundTasks {
    /** The covers / ScreenScraper pass ([com.pokedaisy.app.CoverSync]). */
    const val COVERS = "covers"
    /** CLOUD SYNC bringing the library's games in step. */
    const val CLOUD = "cloud"
    /** The library looking through the linked folders, then naming what it found. */
    const val GAMES = "games"
    /** The library's own covers for new games (Settings' run is [COVERS]). */
    const val NEW_COVERS = "new-covers"

    /** A job shorter than this never shows: a quick library sync doesn't flash a window. */
    const val SHOW_AFTER_MS = 1200L
    /** How long a shown job's result stays before the window goes. */
    const val RESULT_MS = 3500L

    /** [quiet]: nobody asked for it (the library looking for new games as it opens), so no floating window; a page may still
     * draw it ([LooksForGames] on an empty library). */
    class Task(val id: String, title: String, val quiet: Boolean = false) {
        internal val started = TimeSource.Monotonic.markNow()
        var title by mutableStateOf(title)
        /** What it's on now (a game's name), or null. */
        var detail by mutableStateOf<String?>(null)
        var done by mutableIntStateOf(0)
        /** 0: not known (no bar, no count). */
        var total by mutableIntStateOf(0)
        /** Set when it ended: the line shown for [RESULT_MS]. */
        var result by mutableStateOf<String?>(null)
            internal set
        var failed by mutableStateOf(false)
            internal set
        /** The X: no window for this run (it keeps going). */
        var hidden by mutableStateOf(false)
        /** Past [SHOW_AFTER_MS] while running: its window has shown (so its result shows too). */
        internal var surfaced by mutableStateOf(false)
        /** Pages drawing this job's progress themselves right now ([ShowsTaskInline]): no floating window meanwhile. */
        internal var inline by mutableIntStateOf(0)

        val running get() = result == null

        fun progress(done: Int, total: Int, detail: String? = this.detail) {
            this.done = done
            this.total = total
            this.detail = detail
        }
    }

    val tasks = mutableStateListOf<Task>()

    /** A new run of [id] (a finished one of the same id goes). */
    fun start(id: String, title: String, quiet: Boolean = false): Task = Task(id, title, quiet).also(::show)

    /** [start] for a [Task] made off the main thread; this runs on it. */
    fun show(task: Task) {
        // One job following another under the same id takes its window over, rather than closing it for a moment.
        if (tasks.any { it.id == task.id && it.surfaced && !it.hidden }) task.surfaced = true
        tasks.removeAll { it.id == task.id }
        tasks += task
    }

    fun running(id: String): Boolean = tasks.any { it.id == id && it.running }

    /** [task] ended with [result]: shown a moment if its window was up, else gone at once. */
    fun finish(task: Task, result: String, failed: Boolean = false) {
        task.result = result
        task.failed = failed
        if (!task.surfaced || task.hidden || task.quiet || task.inline > 0) tasks.remove(task)
    }

    fun dismiss(task: Task) {
        if (task.running) task.hidden = true else tasks.remove(task)
    }

    /** ui-preview / tests: nothing running. */
    fun clear() = tasks.clear()
}

/** A page's bar along its bottom (the library's upright GAMES / TOOLS / SETTINGS) says how tall it is: the windows float above it. */
private val LocalTaskClearance = staticCompositionLocalOf<MutableState<Dp>?> { null }

/** On a bar along the bottom of a page: [BackgroundTasksOver]'s windows keep above it. */
fun Modifier.clearsBackgroundTasks(): Modifier = composed {
    val clearance = LocalTaskClearance.current ?: return@composed this
    val density = LocalDensity.current
    DisposableEffect(clearance) { onDispose { clearance.value = 0.dp } }
    onSizeChanged { clearance.value = with(density) { it.height.toDp() } }
}

/**
 * The app's own pages (library, Settings, the save editor, CUSTOMIZE: never over a game) with the running jobs floating
 * at the bottom, over every page, so leaving the page that started one doesn't hide it.
 */
@Composable
fun BackgroundTasksOver(content: @Composable () -> Unit) {
    val clearance = remember { mutableStateOf(0.dp) }
    CompositionLocalProvider(LocalTaskClearance provides clearance) {
        Box(Modifier.fillMaxSize()) {
            content()
            BackgroundTaskWindow(Modifier.align(Alignment.BottomCenter).padding(bottom = clearance.value))
        }
    }
}

/** While this is composed, the floating window leaves job [id] to the page (its own progress panel shows it). */
@Composable
fun ShowsTaskInline(id: String) {
    val task = BackgroundTasks.tasks.lastOrNull { it.id == id } ?: return
    DisposableEffect(task) {
        task.inline++
        onDispose { task.inline-- }
    }
}

/** One small window for every job shown: each one's title, count and bar (its result once it ended), then the note. */
@Composable
fun BackgroundTaskWindow(modifier: Modifier = Modifier) {
    val tasks = BackgroundTasks.tasks.toList()
    // Timers for every job, shown or not: surfacing after SHOW_AFTER_MS, going after RESULT_MS.
    tasks.forEach { t ->
        LaunchedEffect(t) {
            val left = BackgroundTasks.SHOW_AFTER_MS - t.started.elapsedNow().inWholeMilliseconds
            if (left > 0) delay(left)
            if (t.running) t.surfaced = true
        }
        LaunchedEffect(t, t.result) {
            if (t.result != null) {
                delay(BackgroundTasks.RESULT_MS)
                BackgroundTasks.tasks.remove(t)
            }
        }
    }
    val shown = tasks.filter { it.surfaced && !it.hidden && !it.quiet && it.inline == 0 }
    if (shown.isEmpty()) return
    // The denser secondary text: a status line, not a page.
    val m = rememberGbaTextMetrics(1f)
    val small = subtitleMetrics(m)
    Box(modifier.padding(horizontal = 12.dp, vertical = 10.dp).widthIn(max = 420.dp).fillMaxWidth()) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                shown.forEachIndexed { i, t ->
                    if (i > 0) Spacer(Modifier.height(m.u * 4))
                    TaskLines(t, m, small)
                }
                // Nothing waits on these.
                if (shown.any { it.running }) {
                    Spacer(Modifier.height(m.u * 3))
                    GbaText(
                        tr("You can keep using the app: this goes on in the background."),
                        OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 2,
                    )
                }
            }
        }
    }
}

/** The library's empty page while the linked folders are looked through ([BackgroundTasks.GAMES]): the job's lines in the page's own
 * window, at once. False when nothing is looking: the page says what it has to say. */
@Composable
fun LooksForGames(m: GbaTextMetrics, small: GbaTextMetrics): Boolean {
    val task = BackgroundTasks.tasks.lastOrNull { it.id == BackgroundTasks.GAMES && it.running } ?: return false
    ShowsTaskInline(BackgroundTasks.GAMES)
    Column(Modifier.padding(m.u * 4)) { TaskLines(task, m, small, closes = false) }
    return true
}

/** One job: its title and count, what it's on, the bar; its result once it ended. */
@Composable
private fun TaskLines(t: BackgroundTasks.Task, m: GbaTextMetrics, small: GbaTextMetrics, closes: Boolean = true) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GbaText(t.title, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
            if (t.running && t.total > 0) {
                GbaText("${t.done} / ${t.total}", OptionColors.value, OptionColors.valueShadow, m)
            }
            if (closes) Box(
                Modifier
                    .padding(start = m.u * 4)
                    .focusProperties { canFocus = false }
                    .clickable { BackgroundTasks.dismiss(t) }
                    .padding(m.u * 2),
            ) {
                ShadowedPixelIcon(PixelIcons.close, OptionColors.label, OptionColors.labelShadow, m)
            }
        }
        val line = t.result ?: t.detail
        if (line != null) {
            GbaText(
                line,
                if (t.failed) OptionColors.value else OptionColors.label,
                if (t.failed) OptionColors.valueShadow else OptionColors.labelShadow,
                small, maxLines = 2,
            )
        }
        if (t.running && t.total > 0) {
            Spacer(Modifier.height(m.u * 2))
            SetupProgressBar(t.done.toFloat() / t.total, m)
        }
    }
}
