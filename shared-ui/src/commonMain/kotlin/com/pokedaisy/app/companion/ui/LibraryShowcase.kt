package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.LibraryLayout
import com.pokedaisy.app.companion.data.RomCategory
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.drawCropped
import com.pokedaisy.app.companion.ui.theme.drawWhole
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** One of a game's pictures: [image], null while it's still being read ([loading]) or when there is none. */
class ShowcaseArt(val image: ImageBitmap?, val loading: Boolean) {
    companion object { val NONE = ShowcaseArt(null, false) }
}

/**
 * What an immersive library view ([LibraryLayout.immersive]) shows of a host's game [T]: its card facts ([game]), the
 * console it's for ([shape]: a cartridge's shape) and what it is ([kind]: a hack too, the picture while it has no cover), its cover and art (loaded by the host, null meanwhile: [backdrop] =
 * ScreenScraper's fanart / screenshot where there's one, [logo] its wheel), a line or two of facts, PLAY and its menu.
 */
class LibraryShowcase<T>(
    val game: (T) -> LibraryGame,
    val shape: (T) -> RomCategory?,
    val cover: @Composable (T) -> ImageBitmap?,
    val backdrop: @Composable (T) -> ShowcaseArt = { ShowcaseArt.NONE },
    val logo: @Composable (T) -> ShowcaseArt = { ShowcaseArt.NONE },
    /** ScreenScraper's picture of the game's own cartridge: CARTRIDGES shows it in place of our drawn one. */
    val cart: @Composable (T) -> ShowcaseArt = { ShowcaseArt.NONE },
    val facts: (T) -> List<String> = { emptyList() },
    val play: (T) -> Unit,
    /** The game's menu (the list's ⋮), anchored where it's called: open, and how to close it. */
    val menu: @Composable (T, Boolean, () -> Unit) -> Unit,
    val kind: (T) -> RomCategory? = shape,
)

/**
 * The immersive library views (the user's call, 2026-11-23: more animated, like other frontends): CARTRIDGES, CAROUSEL
 * and SPOTLIGHT. One game is in front ([selected]: a tap or the D-pad's focus moves it, a tap on it plays, a long press
 * opens its menu); the row scrolls so it's in the middle. Dragged, the game nearest the middle comes to the front as it
 * passes, and the row stops on one, never between two (the user's call, 2026-12-20). UP from the row goes to the header ([headerUp]).
 */
@Composable
fun <T> LibraryShowcaseView(
    games: List<T>, layout: LibraryLayout, showcase: LibraryShowcase<T>, key: (T) -> String,
    m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier, headerUp: () -> FocusRequester? = { null },
    /** How far above the view (px) its art reaches: behind the pills, up to the header band. */
    artAbove: () -> Float = { 0f },
    /** Its [LibraryFocus.games] is put on the game in front: where D-pad DOWN from the pills lands. */
    focus: LibraryFocus = remember { LibraryFocus() },
) {
    if (games.isEmpty()) return
    // The game in front, kept by its key while the list changes (a sort, a new cover).
    var selectedKey by remember { mutableStateOf(key(games.first())) }
    val selected = games.indexOfFirst { key(it) == selectedKey }.takeIf { it >= 0 } ?: 0
    val select = { i: Int -> selectedKey = key(games[i.coerceIn(0, games.lastIndex)]) }
    val list = rememberLazyListState(selected)
    val nav = remember { ShowcaseNav() }
    nav.front = focus.games
    nav.last = games.lastIndex
    nav.headerUp = headerUp
    GamesFocus(focus, layout) { top -> if (top) { nav.touched = false; select(0); list.scrollToItem(0) } }
    // A tap or the D-pad's focus on a card; a drag picks through [FollowDrag].
    val pick = { i: Int -> nav.touched = false; select(i) }
    FollowDrag(list, nav, select)
    // The next games' art read ahead, so it's there as they come to the front.
    for (i in intArrayOf(selected - 1, selected + 1)) games.getOrNull(i)?.let { g ->
        androidx.compose.runtime.key(key(g)) { showcase.backdrop(g); showcase.logo(g) }
    }
    when (layout) {
        LibraryLayout.CARTRIDGES -> CartridgeRack(games, selected, pick, showcase, key, list, m, small, modifier, nav, artAbove)
        LibraryLayout.CAROUSEL -> CoverCarousel(games, selected, pick, showcase, key, list, m, small, modifier, nav, artAbove)
        else -> Spotlight(games, selected, pick, showcase, key, list, m, small, modifier, nav, artAbove)
    }
}

/**
 * The D-pad in an immersive view (the user's call, 2026-12-10): the arrows move between the games only, never off the
 * row onto the pills, the tabs or PLAY; B (or BACK) goes up to the pills ([headerUp]); the pills' DOWN comes back to the
 * game in front ([front], set by the library), not whichever cover is nearest. A plays the one in front, Y opens its menu.
 */
private class ShowcaseNav {
    var last = 0
    var headerUp: () -> FocusRequester? = { null }
    /** On the game in front. */
    var front = FocusRequester()
    /** The row was last moved by a finger: what's in the middle is in front, rather than the other way round. */
    var touched = false
}

/** How far (px) item [index]'s middle is right of the row's; null off screen. */
private fun LazyListState.offCentre(index: Int): Float? {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
    return item.offset + item.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f
}

/** The item nearest the row's middle. */
private fun LazyListState.nearest(): Int? = layoutInfo.visibleItemsInfo.minByOrNull { abs(offCentre(it.index) ?: Float.MAX_VALUE) }?.index

/** While a finger moves the row (and as it glides on after), the game nearest the middle is the one in front. */
@Composable
private fun FollowDrag(list: LazyListState, nav: ShowcaseNav, select: (Int) -> Unit) {
    val now by rememberUpdatedState(select)
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) nav.touched = true } }
    LaunchedEffect(list) { snapshotFlow { list.nearest() }.collect { i -> if (i != null && nav.touched) now(i) } }
}

/** Keeps item [selected] in the middle of the row: glides there when it's picked, and back there should the row come to
 * rest off it (a cartridge's picture landed and its slot changed width). */
@Composable
private fun CenterOn(list: LazyListState, selected: Int, nav: ShowcaseNav) {
    LaunchedEffect(list, selected) {
        if (!nav.touched) {
            if (list.layoutInfo.viewportSize.width <= 0) list.scrollToItem(selected)
            else {
                if (list.offCentre(selected) == null) list.animateScrollToItem(selected)
                list.offCentre(selected)?.let { list.animateScrollBy(it) }
            }
        }
        snapshotFlow { if (list.isScrollInProgress) null else list.offCentre(selected) }.collect { off ->
            if (off == null || abs(off) < 1.5f || (if (off > 0) !list.canScrollForward else !list.canScrollBackward)) return@collect
            // Cancelled by a finger taking the row: that's its own scroll, followed again once it rests.
            try { list.animateScrollBy(off) } catch (e: kotlinx.coroutines.CancellationException) { if (!currentCoroutineContext().isActive) throw e }
        }
    }
}

/** A card of the row: focus (the D-pad) selects it, a tap selects it or plays it when it's in front, a long press opens its menu. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun <T> Modifier.showcaseCard(
    index: Int, selected: Boolean, game: T, showcase: LibraryShowcase<T>, select: (Int) -> Unit, openMenu: () -> Unit,
    nav: ShowcaseNav, play: () -> Unit = { showcase.play(game) },
): Modifier {
    val source = remember { MutableInteractionSource() }
    // B / BACK acts when it's let go, where it was pressed: on the way down the focus would already be on a pill, and
    // its release would reach Android as BACK and leave the library.
    var backDown by remember { mutableStateOf(false) }
    return this
        .then(if (selected) Modifier.focusRequester(nav.front) else Modifier)
        .focusProperties {
            up = FocusRequester.Cancel
            down = FocusRequester.Cancel
            if (index == 0) left = FocusRequester.Cancel
            if (index == nav.last) right = FocusRequester.Cancel
        }
        .onKeyEvent { e ->
            when (e.key) {
                Key.Back, Key.ButtonB, Key.Escape -> {
                    if (e.type == KeyEventType.KeyDown) backDown = true
                    else if (e.type == KeyEventType.KeyUp && backDown) {
                        backDown = false
                        nav.headerUp()?.let { runCatching { it.requestFocus() } }
                    }
                    true
                }
                Key.ButtonY, Key.Menu -> { if (e.type == KeyEventType.KeyUp) openMenu(); true }
                else -> false
            }
        }
        .onFocusChanged { if (it.isFocused && !selected) select(index) }
        .combinedClickable(source, indication = null, onLongClick = openMenu) { if (selected) play() else select(index) }
}

// ---- CARTRIDGES ---------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> CartridgeRack(
    games: List<T>, selected: Int, select: (Int) -> Unit, showcase: LibraryShowcase<T>, key: (T) -> String,
    list: LazyListState, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, nav: ShowcaseNav,
    artAbove: () -> Float,
) {
    BoxWithConstraints(modifier.fillMaxSize().clipAbove(artAbove)) {
        val d = LocalDensity.current
        val fullW = maxWidth
        // A slot's width and the cartridges' height from the room: two or three slots across, the rack in the lower two
        // thirds (larger twice: the user's calls, 2026-11-29 and 2026-12-17). Upright: not quite two across.
        val slotW = minOf(fullW / if (maxHeight > fullW) 1.6f else 2.3f, maxHeight * 0.8f)
        val cartH = minOf(slotW * 0.82f, maxHeight * 0.5f)
        // A slot: the cart risen out of it at its tallest, and the socket.
        val rackH = cartH * 1.36f
        // Each slot as wide as its own cartridge and a little room: a Game Boy cart's or a DS card's had half of it empty at
        // the widest one's width (the user's call, 2026-12-20: closer together).
        val gutter = slotW * 0.022f
        fun cartOf(g: T, picture: ImageBitmap?) = with(d) { cartSize(showcase.shape(g), slotW.toPx() * 0.92f, cartH.toPx(), picture) }
        @Composable fun slotOf(g: T): androidx.compose.ui.unit.Dp {
            val size = cartOf(g, showcase.cart(g).image)
            return with(d) { size.width.toDp() } + gutter * 2
        }
        val below = LocalEdgeBelow.current
        CenterOn(list, selected, nav)
        // Behind the rack: the game in front's art, as SPOTLIGHT shows it, darker under the name.
        ShowcaseBackdrop(showcase, games[selected], blurred = false, drift = true, Modifier.reachAbove(artAbove))
        Canvas(Modifier.reachAbove(artAbove)) { drawRect(Color.Black.copy(alpha = 0.4f)) }
        Column(Modifier.fillMaxSize()) {
            // The game in front: its name and facts over the rack.
            ShowcaseTitle(showcase, games[selected], m, small, Modifier.weight(1f).fillMaxWidth().padding(horizontal = libraryMargin), center = true, light = true)
            Box(Modifier.fillMaxWidth().height(rackH)) {
                // The rack's body behind the sockets: one long dark shelf.
                Canvas(Modifier.fillMaxWidth().height(rackH * SOCKET_SHARE).align(Alignment.BottomCenter)) {
                    drawRack(this, modernView)
                    // Standing on the screen's edge, behind Android's bar too.
                    if (below > 0.dp) drawRect(RACK_FOOT, Offset(0f, size.height), Size(size.width, below.toPx()))
                }
                LazyRow(
                    // A cartridge ends at its slot's foot, though the view goes on under it.
                    state = list, modifier = Modifier.fillMaxSize().drawWithContent { clipRect(top = -size.height) { this@drawWithContent.drawContent() } },
                    // Half the room beside the first and the last, so those reach the middle too.
                    contentPadding = PaddingValues(start = (fullW - slotOf(games.first())) / 2, end = (fullW - slotOf(games.last())) / 2),
                    flingBehavior = rememberSnapFlingBehavior(list),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    itemsIndexed(games, key = { _, g -> key(g) }) { i, g ->
                        var menu by remember { mutableStateOf(false) }
                        var inserting by remember { mutableStateOf(false) }
                        val scope = rememberCoroutineScope()
                        val front = i == selected
                        // Out of its socket when it's in front; pushed in (and played) by a tap on it.
                        val lift by animateFloatAsState(if (inserting) -0.12f else if (front) 0.34f else 0f, tween(if (inserting) 160 else 260), label = "cart-lift")
                        val cover = showcase.cover(g)
                        // A picture of the real cartridge where the player's ScreenScraper has one, else our drawing.
                        val real = showcase.cart(g)
                        val shape = showcase.shape(g)
                        val category = showcase.kind(g)
                        val cart = cartOf(g, real.image)
                        val slot = with(d) { cart.width.toDp() } + gutter * 2
                        Box(
                            Modifier.width(slot).height(rackH)
                                .showcaseCard(i, front, g, showcase, select, { menu = true }, nav, play = {
                                    inserting = true
                                    scope.launch { kotlinx.coroutines.delay(200); inserting = false; showcase.play(g) }
                                }),
                        ) {
                            // The cart's box in this slot (px): a share of it inside the socket, less when it's in front.
                            val boxW = with(d) { slot.toPx() }
                            val boxH = with(d) { rackH.toPx() }
                            val socketH = boxH * SOCKET_SHARE
                            val inset = 0.42f - lift
                            val cartRect = Rect(
                                (boxW - cart.width) / 2f, boxH - socketH - cart.height * (1f - inset),
                                (boxW + cart.width) / 2f, boxH - socketH + cart.height * inset,
                            )
                            val lip = with(d) { gutter.toPx() } * 0.35f
                            val socket = Rect(lip, boxH - socketH, boxW - lip, boxH)
                            val label = labelRect(shape, cartRect)
                            Canvas(Modifier.fillMaxSize()) {
                                drawSocket(this, socket, back = true, modern = modernView)
                                if (front) drawCartShadow(this, cartRect)
                                if (real.image != null) drawCartPicture(real.image, cartRect, dim = !front)
                                else if (!real.loading) drawCartShell(this, shape, cartRect, modernView)
                            }
                            // The label: the game's cover, or its console's tile while it has none.
                            if (real.image == null && !real.loading) Box(
                                Modifier.offset { IntOffset(label.left.roundToInt(), label.top.roundToInt()) }
                                    .size(with(d) { label.width.toDp() }, with(d) { label.height.toDp() })
                                    .background(Color(0xFFE8E8EE)),
                                contentAlignment = Alignment.Center,
                            ) {
                                // The whole cover, never cut to the label's shape.
                                if (cover != null) Canvas(Modifier.fillMaxSize()) { drawWhole(cover) }
                                else if (category != null) CategoryArt(category, Modifier.fillMaxSize(0.8f))
                            }
                            Canvas(Modifier.fillMaxSize()) {
                                if (real.image == null && !real.loading) {
                                    drawLabelShine(this, label)
                                    if (!front) drawCartShell(this, shape, cartRect, modernView, shadeOnly = true)
                                }
                                drawSocket(this, socket, back = false, modern = modernView)
                            }
                            showcase.menu(g, menu) { menu = false }
                        }
                    }
                }
            }
        }
    }
}

/** A cartridge's outline for [shape] ([RomCategory]: the console it goes in) fitting [maxW] x [maxH], its own proportions
 * ([picture]'s where there is one). */
private fun cartSize(shape: RomCategory?, maxW: Float, maxH: Float, picture: ImageBitmap? = null): Size {
    val aspect = if (picture != null) (picture.width.toFloat() / picture.height).coerceIn(0.5f, 2.2f) else when (shape) {
        RomCategory.GB, RomCategory.GBC -> 0.88f
        RomCategory.NDS, RomCategory.N3DS -> 1.06f
        else -> 1.63f   // GBA and its hacks
    }
    val h = minOf(maxH, maxW / aspect)
    return Size(h * aspect, h)
}

/** [image], a cartridge's own picture, filling [at]; [dim]: not the one in front, shaded where the picture has pixels. */
private fun DrawScope.drawCartPicture(image: ImageBitmap, at: Rect, dim: Boolean) {
    drawImage(image, dstOffset = IntOffset(at.left.roundToInt(), at.top.roundToInt()),
        dstSize = IntSize(at.width.roundToInt(), at.height.roundToInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
        colorFilter = if (dim) androidx.compose.ui.graphics.ColorFilter.tint(Color.Black.copy(alpha = 0.3f), androidx.compose.ui.graphics.BlendMode.SrcAtop) else null)
}

/** The share of a rack slot's height its socket takes. */
private const val SOCKET_SHARE = 0.24f

/** A cartridge's colours: its shell, a light edge, a dark one (each console's kind of shell, never its maker's art or marks). */
private fun cartColors(shape: RomCategory?) = when (shape) {
    RomCategory.GB -> Triple(Color(0xFFB8B8C0), Color(0xFFD8D8E0), Color(0xFF8C8C96))
    RomCategory.GBC -> Triple(Color(0xFF4A4060), Color(0xFF6E6488), Color(0xFF2C2640))
    RomCategory.NDS, RomCategory.N3DS -> Triple(Color(0xFF3A3A42), Color(0xFF5A5A64), Color(0xFF222228))
    else -> Triple(Color(0xFF5E5E6A), Color(0xFF80808C), Color(0xFF3C3C46))
}

private fun isGameBoyCart(shape: RomCategory?) = shape == RomCategory.GB || shape == RomCategory.GBC

/** The cart's outline: a Game Boy cart's cut top right corner, a GBA / DS card's bevelled top corners. */
private fun cartPath(shape: RomCategory?, at: Rect, modern: Boolean) = Path().apply {
    val h = at.height; val w = at.width
    val r = if (modern) h * 0.07f else 0f
    if (isGameBoyCart(shape)) {
        val cut = w * 0.12f
        moveTo(at.left, at.top + r); lineTo(at.left, at.bottom - r); quadraticBezierTo(at.left, at.bottom, at.left + r, at.bottom)
        lineTo(at.right - r, at.bottom); quadraticBezierTo(at.right, at.bottom, at.right, at.bottom - r)
        lineTo(at.right, at.top + cut); lineTo(at.right - cut, at.top); lineTo(at.left + r, at.top)
        quadraticBezierTo(at.left, at.top, at.left, at.top + r); close()
    } else {
        val bevel = h * 0.08f
        moveTo(at.left, at.top + bevel); lineTo(at.left, at.bottom - r); quadraticBezierTo(at.left, at.bottom, at.left + r, at.bottom)
        lineTo(at.right - r, at.bottom); quadraticBezierTo(at.right, at.bottom, at.right, at.bottom - r)
        lineTo(at.right, at.top + bevel); lineTo(at.right - bevel, at.top); lineTo(at.left + bevel, at.top); close()
    }
}

/** Where a cart's label sits on it (the game's cover goes there). */
private fun labelRect(shape: RomCategory?, at: Rect): Rect {
    val w = at.width; val h = at.height
    return when {
        isGameBoyCart(shape) -> Rect(at.left + w * 0.11f, at.top + h * 0.12f, at.right - w * 0.11f, at.top + h * 0.7f)
        shape == RomCategory.NDS || shape == RomCategory.N3DS -> Rect(at.left + w * 0.1f, at.top + h * 0.24f, at.right - w * 0.1f, at.bottom - h * 0.08f)
        else -> Rect(at.left + w * 0.09f, at.top + h * 0.24f, at.right - w * 0.09f, at.bottom - h * 0.1f)
    }
}

/**
 * A cartridge of our own drawing: the shell in its console's kind of colour, moulded edges, grip ridges and the label's
 * recess (the label itself is drawn over it). [shadeOnly]: just the shade that sits over a cart not in front.
 */
private fun drawCartShell(s: DrawScope, shape: RomCategory?, at: Rect, modern: Boolean, shadeOnly: Boolean = false) = with(s) {
    val body = cartPath(shape, at, modern)
    if (shadeOnly) { drawPath(body, Color.Black.copy(alpha = 0.3f)); return@with }
    val (shell, light, dark) = cartColors(shape)
    val w = at.width; val h = at.height
    val px = maxOf(1f, h / 64f)
    drawPath(body, shell)
    drawPath(body, Brush.verticalGradient(listOf(light.copy(alpha = 0.55f), Color.Transparent, dark.copy(alpha = 0.5f)), at.top, at.bottom))
    drawPath(body, dark, style = Stroke(px * 1.5f))
    // Grip ridges: along the top on a GBA / DS card, along the bottom on a Game Boy cart.
    val ridgeTop = if (isGameBoyCart(shape)) at.bottom - h * 0.16f else at.top + h * 0.06f
    for (i in 0 until 3) {
        val y = ridgeTop + i * h * 0.035f
        drawLine(dark, Offset(at.left + w * 0.14f, y), Offset(at.right - w * 0.14f, y), px)
        drawLine(light.copy(alpha = 0.6f), Offset(at.left + w * 0.14f, y + px), Offset(at.right - w * 0.14f, y + px), px)
    }
    val label = labelRect(shape, at)
    drawRect(dark, label.topLeft - Offset(px * 1.5f, px * 1.5f), Size(label.width + 3 * px, label.height + 3 * px))
}

/** A shine across a label's top third. */
private fun drawLabelShine(s: DrawScope, label: Rect) = with(s) {
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent), label.top, label.top + label.height * 0.4f),
        label.topLeft, Size(label.width, label.height * 0.4f))
}

private fun drawCartShadow(s: DrawScope, at: Rect) = with(s) {
    drawOval(Color.Black.copy(alpha = 0.28f), Offset(at.left + at.width * 0.05f, at.bottom - at.height * 0.02f), Size(at.width * 0.9f, at.height * 0.12f))
}

/** A socket of the rack under a cartridge: its dark slot ([back]) and the lip in front that hides the cart's foot. */
private fun drawSocket(s: DrawScope, at: Rect, back: Boolean, modern: Boolean) = with(s) {
    val r = if (modern) at.height * 0.18f else 0f
    if (back) {
        drawRoundRect(Color(0xFF14161C), at.topLeft, at.size, androidx.compose.ui.geometry.CornerRadius(r, r))
        return@with
    }
    val lip = Rect(at.left, at.top + at.height * 0.08f, at.right, at.bottom)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A3E4A), Color(0xFF22252E)), lip.top, lip.bottom), lip.topLeft, lip.size,
        androidx.compose.ui.geometry.CornerRadius(r, r))
    drawLine(Color(0xFF5C6272), Offset(lip.left + r, lip.top), Offset(lip.right - r, lip.top), maxOf(1f, at.height / 24f))
}

/** [drawRack]'s colour at its bottom. */
private val RACK_FOOT = Color(0xFF15171D)

private fun drawRack(s: DrawScope, modern: Boolean) = with(s) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2A2D36), RACK_FOOT)))
    drawLine(Color(0xFF454A58), Offset(0f, 0f), Offset(size.width, 0f), maxOf(1f, size.height / 40f))
    if (!modern) for (x in 0 until size.width.toInt() step maxOf(8, (size.height / 3f).toInt())) {
        drawLine(Color(0x22FFFFFF), Offset(x.toFloat(), size.height * 0.55f), Offset(x.toFloat() + size.height * 0.1f, size.height * 0.55f), 1f)
    }
}

// ---- CAROUSEL -----------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> CoverCarousel(
    games: List<T>, selected: Int, select: (Int) -> Unit, showcase: LibraryShowcase<T>, key: (T) -> String,
    list: LazyListState, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, nav: ShowcaseNav,
    artAbove: () -> Float,
) {
    BoxWithConstraints(modifier.fillMaxSize().clipAbove(artAbove)) {
        val d = LocalDensity.current
        val fullW = maxWidth
        // A third of the width across, half of it upright (a phone's third left the cover small in a tall view).
        val coverW = minOf(maxHeight * 0.56f, fullW * if (maxHeight > fullW) 0.5f else 0.34f)
        val itemW = coverW * 0.78f
        val itemPx = with(d) { itemW.toPx() }
        CenterOn(list, selected, nav)
        // Behind: the game in front's art, soft and dim, crossfading as the front changes.
        ShowcaseBackdrop(showcase, games[selected], blurred = true, drift = false, Modifier.reachAbove(artAbove))
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(0.25f))
            LazyRow(
                state = list, modifier = Modifier.fillMaxWidth().height(coverW * 1.08f),
                // Each item is a whole cover wide (a narrower one cut a square cover's sides off), pulled over its
                // neighbours so they're [itemW] apart.
                contentPadding = PaddingValues(horizontal = (fullW - coverW) / 2), flingBehavior = rememberSnapFlingBehavior(list),
                horizontalArrangement = Arrangement.spacedBy(itemW - coverW),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(games, key = { _, g -> key(g) }) { i, g ->
                    var menu by remember { mutableStateOf(false) }
                    val cover = showcase.cover(g)
                    Box(
                        Modifier.size(coverW).zIndex(if (i == selected) 1f else 0f)
                            .graphicsLayer {
                                // How far from the middle, in covers: turned and shrunk the further it is, like a flip-through.
                                val info = list.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.index == i }
                                // Item offsets count from the row's content start (after its padding): the middle in those terms.
                                val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                val dist = if (item == null) 3f else ((item.offset + item.size / 2f) - mid) / itemPx
                                val ad = abs(dist).coerceAtMost(3f)
                                rotationY = (-dist * 38f).coerceIn(-62f, 62f)
                                val k = 1f - ad.coerceAtMost(2f) * 0.17f
                                scaleX = k; scaleY = k
                                alpha = 1f - ad * 0.18f
                                cameraDistance = 14f * density
                            }
                            .showcaseCard(i, i == selected, g, showcase, select, { menu = true }, nav),
                        contentAlignment = Alignment.Center,
                    ) {
                        ShowcaseCover(cover, showcase.kind(g), Modifier.fillMaxSize(), shadow = true)
                        showcase.menu(g, menu) { menu = false }
                    }
                }
            }
            Spacer(Modifier.height(m.u * 8))
            ShowcaseTitle(showcase, games[selected], m, small, Modifier.fillMaxWidth().padding(horizontal = libraryMargin), center = true, light = true)
            Spacer(Modifier.weight(0.4f))
        }
    }
}

// ---- SPOTLIGHT ----------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> Spotlight(
    games: List<T>, selected: Int, select: (Int) -> Unit, showcase: LibraryShowcase<T>, key: (T) -> String,
    list: LazyListState, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, nav: ShowcaseNav,
    artAbove: () -> Float,
) {
    BoxWithConstraints(modifier.fillMaxSize().clipAbove(artAbove)) {
        val fullW = maxWidth
        // As many covers across as R3 picked (LibrarySizes: 5, 6, 7, 4 on the Thor), the row's ends peeking half a cover.
        val gap = m.u * 6
        val across = com.pokedaisy.app.companion.LibrarySizes.across(fullW - libraryMargin * 2, LibraryLayout.SPOTLIGHT)
        val tile = minOf(maxHeight * 0.4f, (fullW - gap * across) / (across + 0.5f))
        CenterOn(list, selected, nav)
        val front = games[selected]
        // The game in front across the whole view, slowly drifting, darker toward the text.
        ShowcaseBackdrop(showcase, front, blurred = false, drift = true, Modifier.reachAbove(artAbove))
        Canvas(Modifier.reachAbove(artAbove)) {
            drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Black.copy(alpha = 0.15f)), 0f, size.width * 0.75f))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)), size.height * 0.45f, size.height))
        }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = libraryMargin), verticalArrangement = Arrangement.Center) {
                // The logo / name gives up height first (weight, not filled): a short screen, a tall logo or a larger FONT
                // SIZE once squeezed the facts and PLAY instead, PLAY cut in half (1080p, a ScreenScraper logo) or a bare
                // bar (720p).
                // While a logo is being read its room stays empty: the name in its place for a moment read as a flash.
                val logo = showcase.logo(front)
                if (logo.image != null || logo.loading) Canvas(Modifier.weight(1f, fill = false).width(fullW * 0.36f).heightIn(max = tile * 0.7f).fillMaxHeight()) { logo.image?.let { drawFitted(it) } }
                else ShowcaseTitle(showcase, front, rememberGbaTextMetrics(2f), small, Modifier.weight(1f, fill = false).fillMaxWidth(0.6f), center = false, light = true, factsBelow = false)
                Spacer(Modifier.height(m.u * 4))
                for (line in showcase.facts(front)) GbaText(line, Color.White, Color.Black.copy(alpha = 0.6f), small)
                Spacer(Modifier.height(m.u * 8))
                var menu by remember(selected) { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                    // Touch only: the D-pad stays on the games (A plays the one in front, Y opens its menu).
                    val touchOnly = Modifier.focusProperties { canFocus = false }
                    OptionButton(tr("PLAY"), m, onClick = { showcase.play(front) }, modifier = touchOnly, emphasis = true)
                    Box {
                        OptionButton(null, m, onClick = { menu = true }, modifier = touchOnly, icon = androidx.compose.material.icons.Icons.Filled.MoreVert, contentDescription = tr("ROM options"))
                        showcase.menu(front, menu) { menu = false }
                    }
                }
            }
            LazyRow(
                state = list, modifier = Modifier.fillMaxWidth().height(tile * 1.28f),
                contentPadding = PaddingValues(horizontal = (fullW - tile) / 2), flingBehavior = rememberSnapFlingBehavior(list),
                horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(games, key = { _, g -> key(g) }) { i, g ->
                    var menu by remember { mutableStateOf(false) }
                    val cover = showcase.cover(g)
                    val on = i == selected
                    val lift by animateFloatAsState(if (on) 1f else 0f, tween(220), label = "spot-lift")
                    Box(
                        // The one in front is told by its size alone, no ring (the user's call, 2026-12-17).
                        Modifier.size(tile).zIndex(if (on) 1f else 0f)
                            .graphicsLayer {
                                val k = 0.84f + 0.28f * lift
                                scaleX = k; scaleY = k
                                translationY = -lift * size.height * 0.05f
                                alpha = 0.7f + 0.3f * lift
                            }
                            .showcaseCard(i, on, g, showcase, select, { menu = true }, nav),
                    ) {
                        ShowcaseCover(cover, showcase.kind(g), Modifier.fillMaxSize())
                        showcase.menu(g, menu) { menu = false }
                    }
                }
            }
            Spacer(Modifier.height(m.u * 6))
        }
    }
}

/**
 * A game's cover in a frame of its own shape, as big as fits [modifier]'s room (a square cover square, a box's taller):
 * never cut. Its console's tile, square, while it has none. A drop [shadow].
 */
@Composable
private fun ShowcaseCover(cover: ImageBitmap?, kind: RomCategory?, modifier: Modifier, shadow: Boolean = false) {
    val ratio = cover?.let { it.width.toFloat() / it.height }?.coerceIn(0.4f, 2.5f) ?: 1f
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(ratio).drawBehind {
            if (shadow) drawRect(Color.Black.copy(alpha = 0.35f), Offset(size.width * 0.03f, size.height * 0.04f), size)
        }.background(Color(0xFFE8E8EE)).drawWithContent {
            drawContent()
            drawRect(Color.White.copy(alpha = 0.5f), style = Stroke(maxOf(1f, size.minDimension / 120f)))
        }, contentAlignment = Alignment.Center) {
            if (cover != null) Canvas(Modifier.fillMaxSize()) { drawWhole(cover) }
            else if (kind != null) CategoryArt(kind, Modifier.fillMaxSize(0.8f))
        }
    }
}

/** Clipped to the view, but [above] px higher, and down to the screen's edge: its art behind the pills and Android's bar. */
@Composable
private fun Modifier.clipAbove(above: () -> Float): Modifier {
    val below = LocalEdgeBelow.current
    return drawWithContent {
        clipRect(top = -above(), bottom = size.height + below.toPx()) { this@drawWithContent.drawContent() }
    }
}

/** The whole view, [above] px over it and on down to the screen's edge (the view's own room stays the same): the art behind the pills. */
@Composable
private fun Modifier.reachAbove(above: () -> Float): Modifier = reachAbove(above, LocalEdgeBelow.current)

private fun Modifier.reachAbove(above: () -> Float, below: androidx.compose.ui.unit.Dp) = layout { measurable, constraints ->
    val a = above().roundToInt()
    val h = constraints.maxHeight + a + below.roundToPx()
    val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = h, maxHeight = h))
    layout(constraints.maxWidth, constraints.maxHeight) { p.place(0, -a) }
}

/** [image] whole in the area, kept to its shape, at the left. */
private fun DrawScope.drawFitted(image: ImageBitmap) {
    val k = minOf(size.width / image.width, size.height / image.height)
    drawImage(image, dstOffset = IntOffset(0, ((size.height - image.height * k) / 2f).roundToInt()),
        dstSize = IntSize((image.width * k).roundToInt(), (image.height * k).roundToInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
}

/** A picture laid over the ones before it, fading in ([alpha]); null = the bare dark. */
private class ArtLayer(val image: ImageBitmap?, val alpha: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>)

/**
 * The art behind the game in front (its backdrop, else its cover); [drift]: a slow pan. A new game's art fades in over
 * the last one's, which stays whole under it until it's covered, and stays up while the new one is still being read: two
 * half-faded pictures let the page behind them through, a pale blink on every move (the user's report, 2026-12-17).
 */
@Composable
private fun <T> ShowcaseBackdrop(showcase: LibraryShowcase<T>, game: T, blurred: Boolean, drift: Boolean, modifier: Modifier) {
    if (PlainBackdrop(modifier)) return
    val own = showcase.backdrop(game)
    val cover = showcase.cover(game)
    val art = own.image ?: cover.takeIf { !own.loading }
    // 15 steps a second each way.
    val move = rememberLoopPhase(16000, 16 * 15, reverse = true, enabled = drift && !com.pokedaisy.app.companion.ReduceMotion.on).value
    val layers = remember { androidx.compose.runtime.mutableStateListOf<ArtLayer>() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(art, own.loading) {
        // Nothing yet: perhaps still being read (a cover has no "loading"), perhaps a game without any.
        if (art == null) { if (layers.isEmpty() || own.loading) return@LaunchedEffect; kotlinx.coroutines.delay(400) }
        if (layers.lastOrNull()?.image === art) return@LaunchedEffect
        val layer = ArtLayer(art, androidx.compose.animation.core.Animatable(if (layers.isEmpty()) 1f else 0f))
        layers += layer
        scope.launch {
            layer.alpha.animateTo(1f, tween(420))
            // Covered: the ones under it go.
            val at = layers.indexOf(layer)
            if (at > 0) layers.removeRange(0, at)
        }
    }
    // Under it all: near black, a little of the THEME at the top (all a game without any picture has).
    val dark = Color(0xFF101318)
    val bare = Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(OptionColors.style?.titleFill ?: dark, dark, 0.55f), dark))
    Box(modifier.background(bare)) {
        for (layer in layers) androidx.compose.runtime.key(layer) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = layer.alpha.value }.background(bare)) {
                val image = layer.image
                if (image != null) Canvas(
                    Modifier.fillMaxSize()
                        .then(if (blurred) Modifier.blur(18.dp) else Modifier)
                        .graphicsLayer {
                            val k = 1.06f + 0.06f * move
                            scaleX = k; scaleY = k
                            translationX = (move - 0.5f) * size.width * 0.04f
                        },
                ) {
                    drawCropped(image, scrim = if (blurred) 0.45f else 0.1f)
                }
            }
        }
    }
}

/** The game in front's name (narrowed to fit) and, under it ([factsBelow]), its facts. [light]: over art (white text). */
@Composable
private fun <T> ShowcaseTitle(
    showcase: LibraryShowcase<T>, game: T, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    center: Boolean, light: Boolean = false, factsBelow: Boolean = true,
) {
    val g = showcase.game(game)
    val ink = if (light) Color.White else OptionColors.onBackdrop
    val shade = if (light) Color.Black.copy(alpha = 0.6f) else OptionColors.onBackdropShadow
    Column(modifier, verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
        GbaText(g.label, ink, shade, m, maxLines = 2)
        if (factsBelow) for (line in showcase.facts(game)) GbaText(line, ink, shade, small, maxLines = 1)
    }
}

