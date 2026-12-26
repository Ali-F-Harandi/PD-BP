package com.pokedaisy.app

import com.pokedaisy.app.companion.data.LibraryView
import com.pokedaisy.app.companion.data.RomCategory
import com.pokedaisy.app.companion.ui.LibraryCover
import com.pokedaisy.app.companion.ui.menuIn
import com.pokedaisy.app.companion.ui.produceKeyedState
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionLine
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.PixelRoundedShape
import com.pokedaisy.app.companion.ui.drawLayeredFrame
import com.pokedaisy.app.companion.ui.drawPixelRoundRect
import com.pokedaisy.app.companion.ui.drawSoftPixelRect
import com.pokedaisy.app.companion.ui.gbaPixelPx
import com.pokedaisy.app.companion.ui.inPx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The dual-screen launcher ([LibraryActivity] with a second screen): the game list on one screen and
 * everything about the game it's on - ScreenScraper's media ([GameMedia]) and facts - on the other.
 * X swaps the screens, animated: both screens' contents slide toward each other and fade out, trade
 * places, and come in from that same edge, so they look like they passed between the screens.
 *
 * One [LauncherState] serves both windows (the activity's and the second screen's Presentation): it's
 * Compose state, so either window redraws when the other changes it. Every key goes to the activity
 * (the Presentation forwards them), which moves [selected] itself rather than through Compose focus,
 * so the D-pad works whichever screen the list is on.
 */
class LauncherState {
    var games by mutableStateOf<List<File>>(emptyList())
        private set
    /** The quick views' pills over the games (LibraryView: ALL, FAVORITES, RECENT, the consoles and HACKS held)... */
    var views by mutableStateOf<List<LibraryView>>(emptyList())
    /** ...the open one ([games] are its), and LEFT / RIGHT's step to the next while on them ([viewCursor]). */
    var view by mutableStateOf(LibraryView.ALL)
    var onPickView: (LibraryView) -> Unit = {}
    /** The cursor in the games... */
    var selected by mutableIntStateOf(0)
    /** ...or on the quick views' row: UP off the games' top row lands there, UP again in the header. */
    var viewCursor by mutableStateOf(false)
    /** Games per row as last laid out: 1 in the list view, the grid's columns in the grid view. */
    var columns by mutableIntStateOf(1)
    /** The cursor up in the header, on this button (-1 = in the list): UP off the list's top lands on the first. Where
     * it was in the list is kept, for DOWN. */
    var headerCursor by mutableIntStateOf(-1)
    /** The header's buttons, as laid out. */
    var headerCount = 0
    /** The cursor on the GAMES / TOOLS / SETTINGS rail, on this place (-1 = not there): LEFT off the left edge lands there. */
    var navCursor by mutableIntStateOf(-1)
    /** The cursor on TOOLS' cards (while TOOLS is open in the games' place), and their columns as laid out. */
    var toolCursor by mutableIntStateOf(0)
    var toolColumns = 1
    /** The list on the second screen, the media on the main one. */
    var swapped by mutableStateOf(false)
    /** 0 at rest; 1 = both screens' contents fully out, mid-swap. */
    var transition by mutableFloatStateOf(0f)
        private set
    private var swapping = false
    /** B's options for the selected game, while open. */
    var menu by mutableStateOf<LauncherMenu?>(null)
    /** The list's scroll, kept when it moves to the other screen. */
    var scrollIndex = 0
    var scrollOffset = 0
    /** Bumped when a game's media lands on the device (re-reads the media screen). */
    var mediaGeneration by mutableIntStateOf(0)

    /** The game the cursor is on, or was on before it went up to the quick views / header (the media screen keeps it). */
    val current: File? get() = games.getOrNull(selected)

    /** A new list, keeping the cursor on its game where it can (else on [prefer], else where it was). [fresh]: another
     * quick view - the cursor starts on its first game (the list scrolls to its top, LauncherList). */
    fun setGames(list: List<File>, prefer: String?, fresh: Boolean = false) {
        val keep = games.getOrNull(selected)?.absolutePath ?: prefer
        games = list
        if (fresh) {
            selected = 0
            return
        }
        selected = list.indexOfFirst { it.absolutePath == keep }.takeIf { it >= 0 } ?: selected.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    }

    /** UP / DOWN: a row (a grid row in the grid view); up off the games' top row onto the quick views, then the header. */
    fun moveRow(delta: Int) {
        if (headerCursor >= 0) {
            if (delta > 0) {
                headerCursor = -1
                viewCursor = views.isNotEmpty()
            }
            return
        }
        if (viewCursor) {
            if (delta < 0) headerCursor = 0
            if (delta < 0 || games.isNotEmpty()) viewCursor = false
            return
        }
        if (games.isEmpty()) {
            if (delta < 0) { if (views.isNotEmpty()) viewCursor = true else headerCursor = 0 }
            return
        }
        val next = selected + delta * columns
        when {
            next < 0 -> if (delta < 0) { if (views.isNotEmpty()) viewCursor = true else headerCursor = 0 }
            // Down into a last row that's short of this column: its last game.
            next > games.lastIndex -> if (selected / columns < games.lastIndex / columns) selected = games.lastIndex
            else -> selected = next
        }
    }

    /** LEFT / RIGHT: the next quick view while on them, along a grid row; in the list view, a page. */
    fun moveColumn(delta: Int) {
        when {
            headerCursor >= 0 -> headerCursor = (headerCursor + delta).coerceIn(0, (headerCount - 1).coerceAtLeast(0))
            viewCursor -> stepView(delta)
            columns > 1 -> if (games.isNotEmpty()) selected = (selected + delta).coerceIn(0, games.lastIndex)
            else -> page(delta)
        }
    }

    /** L / R: the quick view before / after the open one, wherever the cursor is. */
    fun stepView(delta: Int) { views.getOrNull(views.indexOf(view) + delta)?.let(onPickView) }

    /** L2 / R2: [PAGE] rows at a time. */
    fun page(delta: Int) {
        if (games.isEmpty() || headerCursor >= 0 || viewCursor) return
        selected = (selected + delta * PAGE * columns).coerceIn(0, games.lastIndex)
    }

    /** A tap: the cursor onto [rom]. */
    fun select(rom: File) {
        headerCursor = -1
        viewCursor = false
        navCursor = -1
        games.indexOfFirst { it.absolutePath == rom.absolutePath }.takeIf { it >= 0 }?.let { selected = it }
    }

    /** Whether the cursor is on [rom]. */
    fun isCursor(rom: File): Boolean =
        headerCursor < 0 && !viewCursor && navCursor < 0 && games.getOrNull(selected)?.absolutePath == rom.absolutePath

    /** X: out (130 ms), trade screens, in (210 ms). Needs a frame clock: launch it from a composition's scope. */
    suspend fun swap(onSwapped: (Boolean) -> Unit) {
        if (swapping) return
        swapping = true
        try {
            animate(0f, 1f, animationSpec = tween(SWAP_OUT_MS, easing = FastOutLinearInEasing)) { v, _ -> transition = v }
            swapped = !swapped
            onSwapped(swapped)
            animate(1f, 0f, animationSpec = tween(SWAP_IN_MS, easing = LinearOutSlowInEasing)) { v, _ -> transition = v }
        } finally {
            transition = 0f
            swapping = false
        }
    }

    // ---- media, per game, off the UI thread and kept across visits ----------------

    private val cache = object : LinkedHashMap<String, LoadedMedia>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LoadedMedia>?) = size > MEDIA_CACHE
    }

    @Synchronized fun cached(key: String): LoadedMedia? = cache[key]
    @Synchronized fun remember(key: String, m: LoadedMedia) { cache[key] = m }
    /** Media may have changed on disk: each game's files are looked at again (a changed one reloads). */
    fun mediaChanged() { mediaGeneration++ }

    companion object {
        /** Rows a page (L2 / R2, and LEFT / RIGHT in the list view) moves. */
        const val PAGE = 6
        const val SWAP_OUT_MS = 130
        const val SWAP_IN_MS = 210
        /** Games whose decoded media are kept (a few MB each): going back and forth is instant. */
        private const val MEDIA_CACHE = 4
    }
}

/** A game's options (its library menu), opened with B; [cursor] moves with the D-pad. */
class LauncherMenu(val title: String, val items: List<Item>) {
    /** [opens]: it opens a window or a screen, and the menu comes back when that closes (B there returns here). */
    class Item(
        val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val danger: Boolean = false, val opens: Boolean = false,
        /** A PixelIcons bitmap drawn instead of [icon] (the favorite stars). */
        val pixel: List<String>? = null,
        val onClick: () -> Unit,
    )
    var cursor by mutableIntStateOf(0)
    /** Rows per column: all of them, or half when the list is drawn in two columns (it didn't fit). */
    var rows by mutableIntStateOf(items.size)

    /** UP / DOWN: the next row, wrapping round. */
    fun move(delta: Int) {
        cursor = (cursor + delta).mod(items.size)
    }

    /** LEFT / RIGHT: the same row in the other column (with two). */
    fun moveColumn(delta: Int) {
        if (rows >= items.size) return
        cursor = (cursor + delta * rows).coerceIn(0, items.lastIndex)
    }
}

/** What the media screen draws for a game: ScreenScraper's files (null where it has none) and facts. */
class LoadedMedia(
    val box: ImageBitmap?,
    val screenshot: ImageBitmap?,
    val title: ImageBitmap?,
    val wheel: ImageBitmap?,
    val fanart: ImageBitmap?,
    val cart: ImageBitmap?,
    /** The library cover, for a game ScreenScraper has no box art for. */
    val cover: ImageBitmap?,
    val video: File?,
    val info: GameMedia.Info?,
) {
    companion object {
        /** Blocking: decodes [rom]'s media files, each scaled down (by halves) to about [maxSide] px. [manualCover]: the
         * player picked the library cover themselves (REPLACE COVER), so it is the box art here too, over ScreenScraper's
         * (a hack matched by its base game kept that game's box on the media screen: Monomyth's Emerald). */
        fun load(root: File, rom: File, coverFile: File, manualCover: Boolean = false, maxSide: Int = 960): LoadedMedia {
            fun img(kind: GameMedia.Kind) = GameMedia.existing(root, rom, kind)?.let { decode(it, maxSide) }
            val cover = coverFile.takeIf { it.isFile && it.length() > 0 }?.let { decode(it, maxSide) }
            return LoadedMedia(
                box = cover.takeIf { manualCover } ?: img(GameMedia.Kind.BOX) ?: img(GameMedia.Kind.BOX_3D),
                screenshot = img(GameMedia.Kind.SCREENSHOT),
                title = img(GameMedia.Kind.TITLE),
                wheel = img(GameMedia.Kind.WHEEL),
                fanart = img(GameMedia.Kind.FANART),
                cart = img(GameMedia.Kind.CART),
                cover = cover,
                video = GameMedia.existing(root, rom, GameMedia.Kind.VIDEO),
                info = GameMedia.info(root, rom)?.takeIf { it.found },
            )
        }

        private fun decode(f: File, maxSide: Int): ImageBitmap? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 3 / 2) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }.getOrNull()
    }
}

/** The local facts the media screen adds to ScreenScraper's (or shows alone without them). */
/** [category]: the game's kind, for the list's own coloured cover in the box art's place when there's no art; [randomized]: its die. */
class LauncherFacts(
    val label: String, val lastPlayed: String?, val hasSave: Boolean, val signedIn: Boolean,
    val category: RomCategory? = null, val randomized: Boolean = false,
)

/**
 * A game's save as the media screen shows it ([SaveCard]): read from the save file by the library (SaveGlances), not
 * from the game, so it's what the game will load. [badges] / [dexCaught] null where the game's aren't read.
 */
class SaveGlance(
    val trainer: String, val trainerId: Int, val playTime: String?, val money: Long?,
    val badges: Pair<Int, Int>?, val dexCaught: Int?,
    val party: List<GlanceMon>,
    /** The tools that open this save, in the card's order. */
    val tools: List<SaveTool>,
)

/** A party Pokémon on the card: its icon sheet (two 32 x 32 frames, the first drawn; null: none read), level, egg. */
class GlanceMon(val icon: ImageBitmap?, val level: Int, val egg: Boolean)

/** The save tools a game's save opens in (SaveEditorActivity), as the card's buttons and SAVE TOOLS' list name them. */
enum class SaveTool(val label: String) {
    EDITOR("SAVE EDITOR"), TRADE("TRADE SAVES"), COLLECTION("COLLECTION"), PAL_PARK("PAL PARK"), POKE_TRANSFER("POKé TRANSFER"),
}

/**
 * The swap's motion on one screen: out toward the other screen (down on the main one - the top
 * screen - up on the second), faded and slightly shrunk; in from that same edge.
 */
fun Modifier.launcherSwapMotion(state: LauncherState, onMain: Boolean): Modifier = graphicsLayer {
    val t = state.transition
    translationY = (if (onMain) 1f else -1f) * t * size.height * 0.3f
    alpha = 1f - t
    val s = 1f - 0.05f * t
    scaleX = s
    scaleY = s
}

/**
 * The media screen: the game's fanart (or screenshot) behind everything, its logo on top, box art,
 * the screenshot (the video, once the game has been on for a moment) and its facts, and its story.
 * [video] plays a video file in a frame (the Android host's; null = screenshots only).
 */
@Composable
fun LauncherMediaPane(
    state: LauncherState,
    mediaRoot: File,
    coverFor: (File) -> File,
    factsFor: (File) -> LauncherFacts,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    video: (@Composable (File, Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
    /** The game's save card (blocking: read off the main thread; null = no save it can read). */
    glanceFor: (File) -> SaveGlance? = { null },
    /** A card's tool button. */
    onTool: (File, SaveTool) -> Unit = { _, _ -> },
    /** The player picked this game's cover themselves (it then stands in for ScreenScraper's box art). */
    manualCover: (File) -> Boolean = { false },
    /** No games in the library at all (rather than none in the open view): the page says how to add some. */
    noGames: Boolean = false,
    /** PLAY. */
    onPlay: (File) -> Unit = {},
) {
    val rom = state.current
    Box(modifier.fillMaxSize().background(OptionColors.imageWell)) {
        Crossfade(targetState = rom, animationSpec = tween(180), label = "launcher-media") { game ->
            if (game == null) {
                NoGamePage(noGames, m, small)
                return@Crossfade
            }
            val generation = state.mediaGeneration
            // Keyed on the files' times: a fetch that landed reloads, a mere revisit is a cache hit.
            val key = remember(game, generation) {
                "${game.absolutePath}#${GameMedia.dir(mediaRoot, game).lastModified()}#${coverFor(game).lastModified()}#${manualCover(game)}"
            }
            val media by produceKeyedState(state.cached(key), key) {
                if (value == null) {
                    value = withContext(Dispatchers.IO) {
                        LoadedMedia.load(mediaRoot, game, coverFor(game), manualCover(game)).also { state.remember(key, it) }
                    }
                }
            }
            // Asked each time: the card's facts land on their own (its kind and name, once the file has been looked at).
            val facts = factsFor(game)
            // The save, read again whenever the media is (a game just played wrote it).
            var glanceRead by remember(game) { mutableStateOf(false) }
            val glance by androidx.compose.runtime.produceState<SaveGlance?>(null, game, generation) {
                value = withContext(Dispatchers.IO) { runCatching { glanceFor(game) }.getOrNull() }
                glanceRead = true
            }
            MediaPage(media, facts, m, small, video, glance, reading = facts.hasSave && !glanceRead, onPlay = { onPlay(game) }) { onTool(game, it) }
        }
    }
}

/** No game under the cursor: what this screen is for, and with an empty library how to fill it (the bare backdrop read as a
 * broken screen: the user's report on the Duo Lite, 2026-12-20). */
@Composable
private fun NoGamePage(noGames: Boolean, m: GbaTextMetrics, small: GbaTextMetrics) {
    Box(Modifier.fillMaxSize()) {
        AppBackdrop(logos = true)
        Box(Modifier.fillMaxSize().padding(edgeBelow()).padding(16.dp), contentAlignment = Alignment.Center) {
            OptionListWindow(m, Modifier.widthIn(max = 360.dp)) {
                // The linked folders being looked through: that, as on the list's own screen.
                if (noGames && com.pokedaisy.app.companion.ui.LooksForGames(m, small)) return@OptionListWindow
                Column(
                    Modifier.padding(horizontal = m.u * 8, vertical = m.u * 6),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(m.u * 5),
                ) {
                    com.pokedaisy.app.companion.ui.AppLogo(Modifier.size(64.dp))
                    GbaText(tr(if (noGames) "NO GAMES YET" else "NO GAME PICKED"), OptionColors.value, OptionColors.valueShadow, m)
                    GbaText(
                        tr(if (noGames) "Tap + on the other screen to add your games. The one you pick shows here." else "The game you pick on the other screen shows here."),
                        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE, align = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** The room Android's bar takes along the screen's bottom ([com.pokedaisy.app.companion.ui.LocalEdgeInsets]). */
@Composable
private fun edgeBelow() = com.pokedaisy.app.companion.ui.LocalEdgeInsets.current

/**
 * A game's page: its name on a band along the screen's top, as the list's own header (its logo over the fanart when it has one), then
 * what there is. With media or a save: the cover beside its facts and PLAY, over the save's card or the screenshot and the story.
 * With neither: the cover in the middle, two facts and PLAY ([Poster]) - empty windows filled the page before (the user, 2026-12-20).
 */
@Composable
private fun MediaPage(
    media: LoadedMedia?,
    facts: LauncherFacts,
    large: GbaTextMetrics,
    small: GbaTextMetrics,
    video: (@Composable (File, Modifier) -> Unit)?,
    glance: SaveGlance? = null,
    /** The save is still being read: its card's place is kept. */
    reading: Boolean = false,
    onPlay: () -> Unit = {},
    onTool: (SaveTool) -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        // The backdrop: fanart (painted art, smoothed) or the screenshot (pixel art, kept sharp), darkened.
        val back = media?.fanart ?: media?.screenshot
        if (back != null) {
            Image(
                back, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                filterQuality = if (media?.fanart != null) FilterQuality.Low else FilterQuality.None,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x66000000), Color(0xB3000000), Color(0xE6000000))),
                ),
            )
        } else {
            AppBackdrop()
        }
        Column(Modifier.fillMaxSize()) {
            val wheel = media?.wheel
            if (wheel == null) com.pokedaisy.app.companion.ui.LibraryHeaderBar(facts.label, large, logo = false)
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(edgeBelow()).padding(12.dp)) {
                val h = maxHeight
                val w = maxWidth
                // A small screen (the RG DS's 640 x 480): everything at the small size, or the facts don't fit.
                val m = if (h < large.lineHeight * 12) small else large
                val wide = w / h >= 1.6f
                val gap = m.u * 5
                val save = glance != null || reading
                val pictured = media != null && (media.screenshot != null || media.title != null || (media.video != null && video != null))
                val told = media?.info != null
                // Its files still being looked at (a moment): the page with nothing yet, not the one for a game without any.
                if (media == null) return@BoxWithConstraints
                if (!save && !pictured && !told) {
                    Poster(media, facts, m, small, onPlay, Modifier.fillMaxSize())
                    return@BoxWithConstraints
                }
                val logo: @Composable () -> Unit = {
                    if (wheel != null) Image(
                        wheel, facts.label, Modifier.fillMaxWidth().height((h * 0.16f).coerceAtMost(120.dp)),
                        contentScale = ContentScale.Fit, filterQuality = FilterQuality.Low,
                    )
                }
                // The facts with PLAY under them: the save's own first, then ScreenScraper's as far as they fit.
                val side: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(gap)) {
                        FactsWindow(media?.info, facts, glance, m, small, Modifier.fillMaxWidth().weight(1f))
                        PlayButton(m, onPlay, Modifier.fillMaxWidth())
                    }
                }
                val below: @Composable (Modifier) -> Unit = { mod ->
                    if (glance != null) SaveCard(glance, m, small, onTool, mod)
                    else if (reading) OptionListWindow(m, mod) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            GbaText(tr("Reading the save…"), OptionColors.muted, OptionColors.mutedShadow, small)
                        }
                    }
                    else Row(mod, horizontalArrangement = Arrangement.spacedBy(gap)) {
                        if (pictured && !wide) Screen(media, m, video, Modifier.fillMaxHeight())
                        Story(media?.info, facts, m, small, Modifier.weight(1f).fillMaxHeight())
                    }
                }
                if (wide) {
                    // A wide screen (the top one): the cover down the left, the rest beside it.
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap * 2), verticalAlignment = Alignment.CenterVertically) {
                        BoxArt(media, facts, m, Modifier.widthIn(max = w * 0.36f))
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                            logo()
                            Row(Modifier.fillMaxWidth().weight(if (save) 0.5f else 0.6f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                if (pictured) Screen(media, m, video, Modifier.weight(1f).fillMaxHeight())
                                side(Modifier.weight(1f).fillMaxHeight())
                            }
                            below(Modifier.fillMaxWidth().weight(if (save) 0.5f else 0.4f))
                        }
                    }
                } else {
                    // Squarer (the Thor's bottom screen): the cover beside the facts, then the save or the screen and the story.
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        logo()
                        Row(Modifier.fillMaxWidth().weight(if (save) 0.5f else 0.56f), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                            BoxArt(media, facts, m, Modifier.widthIn(max = w * 0.45f))
                            side(Modifier.weight(1f).fillMaxHeight())
                        }
                        below(Modifier.fillMaxWidth().weight(if (save) 0.5f else 0.44f))
                    }
                }
            }
        }
    }
}

/** A game with no media and no save to show: its cover in the middle, when it was played and its save, PLAY. */
@Composable
private fun Poster(media: LoadedMedia?, facts: LauncherFacts, m: GbaTextMetrics, small: GbaTextMetrics, onPlay: () -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val column = minOf(maxWidth, 320.dp)
        // The cover takes what the rest leaves, up to half the page; the hint gives way to it on a small screen.
        val tall = maxHeight
        val hint = ScreenScraperClient.enabled && tall >= m.lineHeight * 13
        Column(
            Modifier.width(column).fillMaxHeight().align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(m.u * 7, Alignment.CenterVertically),
        ) {
            Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) { BoxArt(media, facts, m, Modifier.heightIn(max = tall * 0.5f)) }
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(vertical = m.u * 3)) {
                    Stat(tr("LAST PLAYED"), facts.lastPlayed ?: tr("NEVER"), small, Modifier.weight(1f))
                    Stat(tr("SAVE"), tr(if (facts.hasSave) "YES" else "NONE"), small, Modifier.weight(1f))
                }
            }
            PlayButton(m, onPlay, Modifier.fillMaxWidth())
            if (hint) GbaText(
                tr(if (!facts.signedIn) "Sign in to ScreenScraper in SETTINGS for this game's box art, screenshots, video and story." else "ScreenScraper has nothing for this game yet."),
                OptionColors.onBackdrop, OptionColors.onBackdropShadow, small, maxLines = 3, align = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** The page's buttons are for taps: the D-pad is the list's ([LauncherState]), and a focus ring here was a second cursor. */
private fun Modifier.tapOnly() = focusProperties { canFocus = false }

/** Opens the game, as A or a tap in the list does. */
@Composable
private fun PlayButton(m: GbaTextMetrics, onPlay: () -> Unit, modifier: Modifier) =
    com.pokedaisy.app.companion.ui.OptionButton(tr("PLAY"), m, onPlay, modifier.tapOnly(), emphasis = true, padKey = "A")

/** A fact as a small label over its value, centred: a few of them share a row. */
@Composable
private fun Stat(label: String, value: String, small: GbaTextMetrics, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        GbaText(label, OptionColors.muted, OptionColors.mutedShadow, small)
        GbaText(value, OptionColors.value, OptionColors.valueShadow, small)
    }
}

/** Box art (or the library cover), whole, in a frame, as tall as it may be; without either the cover the list shows ([LibraryCover]). */
@Composable
private fun BoxArt(media: LoadedMedia?, facts: LauncherFacts, m: GbaTextMetrics, modifier: Modifier) {
    val art = media?.box ?: media?.cover ?: media?.cart
    if (art != null) Image(
        art, null,
        modifier.aspectRatio(art.width.toFloat() / art.height.coerceAtLeast(1), matchHeightConstraintsFirst = true).framed(m),
        contentScale = ContentScale.Fit,
        filterQuality = if (art.width <= 256) FilterQuality.None else FilterQuality.Low,
    )
    else LibraryCover(null, facts.category, m, modifier.aspectRatio(1f, matchHeightConstraintsFirst = true), facts.randomized)
}

/** The screenshot (GBA 3:2), the video in its place once a game has been on screen for a moment. */
@Composable
private fun Screen(media: LoadedMedia?, m: GbaTextMetrics, video: (@Composable (File, Modifier) -> Unit)?, modifier: Modifier) {
    val shot = media?.screenshot ?: media?.title
    val clip = media?.video?.takeIf { video != null }
    var playing by remember(clip) { mutableStateOf(false) }
    if (clip != null) {
        LaunchedEffect(clip) {
            delay(VIDEO_DELAY_MS)
            playing = true
        }
    }
    if (shot == null && clip == null) return
    Box(modifier, contentAlignment = Alignment.Center) {
      Box(Modifier.aspectRatio(1.5f).framed(m).background(Color.Black)) {
        if (shot != null) {
            Image(shot, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
        }
        if (clip != null && playing) video!!(clip, Modifier.fillMaxSize())
      }
    }
}

/** A game on screen this long starts its video, so scrolling past games doesn't start each one. */
private const val VIDEO_DELAY_MS = 1200L

/** RELEASED / DEVELOPER / PUBLISHER / GENRE / PLAYERS / RATING, then LAST PLAYED and SAVE; with a save it can read ([glance]) its
 * own facts and LAST PLAYED come first. What doesn't fit is left out from the end. */
@Composable
private fun FactsWindow(info: GameMedia.Info?, facts: LauncherFacts, glance: SaveGlance?, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    val rows = buildList {
        val played = tk("LAST PLAYED") to (facts.lastPlayed ?: tr("NEVER"))
        glance?.let { addAll(it.facts()); add(played) }
        info?.released?.let { add(tk("RELEASED") to it) }
        info?.developer?.let { add(tk("DEVELOPER") to it) }
        info?.publisher?.let { add(tk("PUBLISHER") to it) }
        info?.genre?.let { add(tk("GENRE") to it) }
        info?.players?.let { add(tk("PLAYERS") to it) }
        info?.rating?.let { r -> add(tk("RATING") to (r.toIntOrNull()?.let { "$it / 20" } ?: r)) }
        if (glance == null) {
            add(played)
            add(tk("SAVE") to tr(if (facts.hasSave) "YES" else "NONE"))
        }
    }
    OptionListWindow(m, modifier) {
        WholeRows(Modifier.fillMaxSize().padding(horizontal = m.u * 4, vertical = m.u * 2)) {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = small.u), verticalAlignment = Alignment.CenterVertically) {
                    GbaText(tr(label), OptionColors.muted, OptionColors.mutedShadow, small, Modifier.weight(0.46f))
                    GbaText(value, OptionColors.value, OptionColors.valueShadow, small, Modifier.weight(0.54f))
                }
            }
        }
    }
}

/** PLAY TIME / BADGES / POKéDEX / MONEY, those the save has (the last go first where they don't all fit). */
private fun SaveGlance.facts(): List<Pair<String, String>> = buildList {
    playTime?.let { add(tk("PLAY TIME") to it) }
    badges?.let { (won, of) -> add(tk("BADGES") to "$won / $of") }
    dexCaught?.let { add(tk("POKéDEX") to com.pokedaisy.app.companion.i18n.groupedNumber(it)) }
    money?.let { add(tk("MONEY") to "₽" + com.pokedaisy.app.companion.i18n.groupedNumber(it)) }
}

/**
 * The save's card: the trainer and ID, the party in one row (icons over their levels) as large as fits, and a button per save tool
 * (a tap opens it on this save; on the keys, B's SAVE TOOLS). Its play time and the rest are in the window above ([FactsWindow]).
 */
@Composable
private fun SaveCard(glance: SaveGlance, m: GbaTextMetrics, small: GbaTextMetrics, onTool: (SaveTool) -> Unit, modifier: Modifier) {
    val u = m.u
    OptionListWindow(m, modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = u * 4, vertical = u * 3)) {
            val line = small.lineHeight
            val gap = u * 4
            // The tools give way to the party on a card too short for both (B's menu has them too).
            val toolsTall = line + u * 12
            val shown = glance.tools.isNotEmpty() && maxHeight - m.lineHeight - toolsTall - gap * 2 >= u * 16 + line
            // What's left for the party once the title and the tools have theirs.
            val mons = maxHeight - m.lineHeight - (if (shown) toolsTall + gap else 0.dp) - gap
            // Whole multiples of the icons' 32 pixels would jump too far on a small card: whole GBA pixels do.
            val icon = u * ((minOf(mons - line, maxWidth / 6) / u).toInt().coerceIn(12, 40))
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GbaText(glance.trainer, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                    GbaText(tr("ID No.") + " " + glance.trainerId.toString().padStart(5, '0'), OptionColors.muted, OptionColors.mutedShadow, small)
                }
                Row(Modifier.fillMaxWidth()) {
                    glance.party.take(6).forEach { mon -> GlanceIcon(mon, small, icon, Modifier.weight(1f)) }
                    repeat(6 - glance.party.size.coerceAtMost(6)) { Spacer(Modifier.weight(1f)) }
                }
                if (shown) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    glance.tools.forEach { tool ->
                        com.pokedaisy.app.companion.ui.OptionButton(tr(tool.label), small, { onTool(tool) }, Modifier.weight(1f).tapOnly())
                    }
                }
            }
        }
    }
}

/** A party Pokémon on the save card: its icon's first frame, its level under it (an egg: none). */
@Composable
private fun GlanceIcon(mon: GlanceMon, small: GbaTextMetrics, side: Dp, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(side).drawBehind {
            val icon = mon.icon ?: return@drawBehind
            drawImage(
                icon, srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                srcSize = androidx.compose.ui.unit.IntSize(minOf(32, icon.width), minOf(32, icon.height)),
                dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None,
            )
        })
        GbaText(if (mon.egg) " " else tr("Lv{0}", mon.level), OptionColors.muted, OptionColors.mutedShadow, small)
    }
}

/** A column of the rows that fit whole, centred: a row with no room left is dropped (from the end: the library's own facts) rather than cut in half. */
@Composable
private fun WholeRows(modifier: Modifier, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val placeables = measurables.map { it.measure(loose) }
        val max = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE
        var used = 0
        val shown = placeables.takeWhile { p -> (used + p.height <= max).also { if (it) used += p.height } }
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else used
        layout(constraints.maxWidth, height) {
            var y = (height - used) / 2
            shown.forEach { it.place(0, y); y += it.height }
        }
    }
}

/** The game's story; without ScreenScraper, how to get it (nothing while ScreenScraper is off: FeatureFlags). */
@Composable
private fun Story(info: GameMedia.Info?, facts: LauncherFacts, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    val text = info?.synopsis
        ?: if (!ScreenScraperClient.enabled) return
        else if (!facts.signedIn) tr("Sign in to ScreenScraper in SETTINGS for this game's box art, screenshots, video and story.")
        else if (info == null) tr("ScreenScraper has nothing for this game yet.")
        else return
    OptionListWindow(m, modifier) {
        AutoScroll(Modifier.fillMaxSize().padding(horizontal = m.u * 4, vertical = m.u * 3)) {
            GbaText(text, OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE)
        }
    }
}

/**
 * [content] at its full height, clipped to this box; when it's taller, it scrolls down slowly and
 * back (a pause at each end), like a launcher's description. An infinite transition, not a delay loop
 * (the preview's test clock never idles on one).
 */
@Composable
private fun AutoScroll(modifier: Modifier, content: @Composable () -> Unit) {
    var overflow by remember { mutableIntStateOf(0) }
    val moves = !com.pokedaisy.app.companion.ReduceMotion.on
    val fraction = if (overflow > 0 && moves) {
        val t = rememberInfiniteTransition(label = "story-scroll")
        val cycle = (STORY_PAUSE_MS * 2 + overflow * STORY_MS_PER_PX).toInt()
        t.animateFloat(
            0f, 1f,
            infiniteRepeatable(
                keyframes {
                    durationMillis = cycle
                    0f at STORY_PAUSE_MS.toInt()
                    1f at cycle - STORY_PAUSE_MS.toInt()
                },
                RepeatMode.Reverse,
            ),
            label = "story-scroll-fraction",
        ).value
    } else {
        0f
    }
    Box(
        modifier
            // While it scrolls, the cut edges fade out (a line cut in half looked like a glitch).
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (overflow > 0) {
                    val fade = 24.dp.toPx().coerceAtMost(size.height / 4)
                    // Only the edge with more text past it: the first line stays whole at the top.
                    if (fraction > 0f) drawRect(Brush.verticalGradient(0f to Color.Transparent, fade / size.height to Color.Black), blendMode = BlendMode.DstIn)
                    if (fraction < 1f) drawRect(Brush.verticalGradient(1f - fade / size.height to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
            }
            .clipToBounds().layout { measurable, constraints ->
            val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            val h = if (constraints.hasBoundedHeight) constraints.maxHeight else p.height
            overflow = (p.height - h).coerceAtLeast(0)
            layout(p.width, h) { p.place(0, -(overflow * fraction).toInt()) }
        },
    ) { content() }
}

private const val STORY_PAUSE_MS = 3000L
/** Scroll speed: about 25 px a second at the Thor's density. */
private const val STORY_MS_PER_PX = 40L

/** The library's image frame (dark outer line, lilac inner), at a 3u pixel corner. */
private fun Modifier.framed(m: GbaTextMetrics): Modifier {
    val u = m.u
    return this.clip(PixelRoundedShape(u * 3)).drawWithContent {
        drawContent()
        val px = u.toPx()
        drawLayeredFrame(listOf(OptionColors.frameDark to px, OptionColors.frameLight to px), radius = 3 * px)
    }
}

/**
 * B's options for the selected game, over the list's screen: the OPTION pick-list, its cursor the
 * white row (moved by the D-pad, A picks, B closes) - taps work too. As wide as its longest entry
 * (each with the classic menu's icon), over a light scrim: the list stays readable behind it.
 */
@Composable
fun LauncherMenuOverlay(menu: LauncherMenu, m: GbaTextMetrics, onDismiss: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Two columns (down the first, then the second) when one runs past the screen's height.
        val chrome = m.rowHeight * 2 + m.u * 20 + 32.dp + edgeBelow().calculateBottomPadding()
        // A little room in each entry: taller rows, the words a step smaller (the user's call).
        val rowHeight = m.rowHeight * 1.25f
        val om = com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(1f)
        val rows = if (rowHeight * menu.items.size + chrome <= maxHeight) menu.items.size else (menu.items.size + 1) / 2
        LaunchedEffect(rows) { menu.rows = rows }
        val noRipple = remember { MutableInteractionSource() }
        val shown = com.pokedaisy.app.companion.ui.rememberMenuIn()
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
                .drawBehind { drawRect(MENU_SCRIM, alpha = shown.value) }
                .clickable(interactionSource = noRipple, indication = null, onClick = onDismiss)
                .padding(edgeBelow()).padding(16.dp),
        ) {
            Column(
                Modifier.menuIn(shown).width(IntrinsicSize.Max).widthIn(min = 360.dp).clickable(interactionSource = noRipple, indication = null, onClick = {}),
            ) {
                OptionTitleWindow(menu.title, m, Modifier.fillMaxWidth())
                Spacer(Modifier.height(m.u * 4))
                OptionListWindow(m, Modifier.fillMaxWidth()) {
                    // The columns share the window's width: its title or its smallest width can be wider than they are.
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        menu.items.chunked(rows).forEachIndexed { c, column ->
                            Column(Modifier.weight(1f)) {
                                column.forEachIndexed { r, item ->
                                    val i = c * rows + r
                                    OptionLine(
                                        item.label, null, selected = i == menu.cursor, om,
                                        height = rowHeight,
                                        labelWeight = 1f,
                                        divider = r < column.lastIndex, stripe = r % 2 == 1,
                                        labelIcon = if (item.pixel != null || item.icon != null) {
                                            {
                                                val tint = if (item.danger) OptionColors.value else OptionColors.label
                                                val px = item.pixel
                                                if (px != null) com.pokedaisy.app.companion.ui.PixelIcon(px, tint, Modifier.fillMaxSize())
                                                else Icon(item.icon!!, null, Modifier.fillMaxSize(), tint = tint)
                                            }
                                        } else null,
                                    ) {
                                        onDismiss()
                                        item.onClick()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The menu's scrim: the list dimmed, still readable (the OPTION overlays' near-black hid the whole screen). */
private val MENU_SCRIM = Color(0x73000000)

/** One button of the legend: the face button's letter and what it does here. */
class LegendEntry(val button: String, val label: String, val onClick: () -> Unit)

/**
 * The floating legend, bottom right of the list's screen: A / B / X / Y and what each does. Each entry
 * is a button too, for touch. A stepped glow and a drop shadow lift it off the rows scrolling under it.
 */
@Composable
fun ButtonLegend(entries: List<LegendEntry>, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val u = m.u
    Row(
        modifier
            .wrapContentSize()
            .drawBehind {
                val px = u.toPx()
                // The glow: rings a GBA pixel apart, fading out (whole pixels and pixel corners, like the frame).
                for (i in LEGEND_GLOW downTo 1) {
                    val grow = i * px
                    drawPixelRoundRect(
                        Color.Black.copy(alpha = 0.07f), Offset(-grow, -grow), Size(size.width + 2 * grow, size.height + 2 * grow),
                        radius = 3 * px + grow, step = px,
                    )
                }
                // The drop shadow: the window's own shape, 2 pixels down.
                drawPixelRoundRect(Color.Black.copy(alpha = 0.25f), Offset(0f, 2 * px), size, radius = 3 * px, step = px)
            }
            .clip(PixelRoundedShape(u * 3))
            .background(OptionColors.titleFill.copy(alpha = 0.94f))
            .drawWithContent {
                drawContent()
                val px = u.toPx()
                drawLayeredFrame(OptionColors.titleLayers.inPx(px), radius = 3 * px)
            }
            .padding(horizontal = u * 5, vertical = u * 3),
        horizontalArrangement = Arrangement.spacedBy(u * 6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val noRipple = remember { MutableInteractionSource() }
        entries.forEach { e ->
            Row(
                Modifier.clickable(interactionSource = noRipple, indication = null, onClick = e.onClick),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FaceButton(e.button, m, m.lineHeight + u * 2)
                Spacer(Modifier.width(u * 3))
                GbaText(e.label, OptionColors.label, OptionColors.labelShadow, m)
            }
        }
    }
}

/** The legend's glow, in GBA pixels past its frame. */
private const val LEGEND_GLOW = 4

/** A round face button with its letter, in the colours it has on most pads' legends. */
@Composable
private fun FaceButton(letter: String, m: GbaTextMetrics, size: Dp) {
    val fill = when (letter) {
        "A" -> Color(0xFFD83A3A)
        "B" -> Color(0xFFE8B020)
        "X" -> Color(0xFF3A6AD8)
        "Y" -> Color(0xFF30A050)
        else -> OptionColors.muted
    }
    Box(
        // A dark edge and a light rim along the top, as the companion's other round buttons and the desktop's legend.
        Modifier.size(size).drawBehind {
            val px = gbaPixelPx()
            val d = this.size.height
            drawSoftPixelRect(lerp(fill, Color.Black, 0.4f), radius = d / 2, step = px)
            drawSoftPixelRect(lerp(fill, Color.White, 0.35f), Offset(px, px), Size(d - 2 * px, d - 2 * px), d / 2 - px, px)
            drawSoftPixelRect(fill, Offset(px, 2 * px), Size(d - 2 * px, d - 3 * px), d / 2 - 1.5f * px, px)
        },
        contentAlignment = Alignment.Center,
    ) {
        GbaText(letter, Color.White, Color(0x80000000), m)
    }
}
