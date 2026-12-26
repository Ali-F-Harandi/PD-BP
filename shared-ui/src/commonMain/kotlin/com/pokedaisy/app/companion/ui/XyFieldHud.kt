package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import com.pokedaisy.app.companion.ItemUse
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/*
 * The field HUD for a 3DS game (Pokemon X), in the game's own smooth look (XyParty's pills, XyBattleMenu's round silver
 * buttons) instead of the app's pixel HUD (the user's call, 2026-11-15). Sized in the top screen's pixels: [frame] is the
 * top screen's box in this view, 400 x 240 of them.
 */

/** Where the player is on the game's Town Map (the 3DS session reads it from the cart, Gen6TownMap): the picture's
 * rom-art path and size, and the place's middle and size in its pixels. */
data class XyMapSpot(val asset: String, val pin: String?, val mapW: Int, val mapH: Int, val x: Float, val y: Float, val w: Float, val h: Float)

/** The running 3DS game's [XyMapSpot] now, for HOME's MAP card (the 3DS session sets it with each sample; null = none). */
object XyMapNow {
    var spot by mutableStateOf<XyMapSpot?>(null)
    /** The map's named places (towns, routes, caves) in its pixels, for the MAP tab's taps; empty = none read. */
    var places by mutableStateOf<List<XyMapPlace>>(emptyList())
}

/** A place on the Town Map: its name in the game's words, its middle and size in the picture's pixels. */
data class XyMapPlace(val name: String, val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * The MAP tab on a 3DS game: the game's Town Map whole, in its own shape, as big as fits and centred, in the HUD's
 * frame; the player's pin on their place, its area lit, its name on the tab over the map. A tap on another place names
 * and lights that one ([XyMapNow.places]); a tap on open sea goes back to the player's.
 */
@Composable
fun XyMapTab(map: XyMapSpot, place: String, game: com.pokedaisy.app.companion.data.GameKind?, modifier: Modifier = Modifier) {
    val tint = XyTint.forHud(game)
    val picture = rememberXyArt(map.asset)
    val pin = rememberXyArt(map.pin)
    val places = XyMapNow.places
    var picked by remember(map.asset) { mutableStateOf<XyMapPlace?>(null) }
    // 0.35 .. 0.85 and back, on a timer like the HUD's map (no infinite transition: iOS redraws on every refresh for one).
    val wave by rememberLoopPhase(700, 10, reverse = true)
    val pulse = 0.35f + 0.5f * (0.5f - 0.5f * kotlin.math.cos(kotlin.math.PI.toFloat() * wave))
    var placesOpen by remember { mutableStateOf(false) }
    val buttons = rememberGbaTextMetrics(1f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    // PLACES (every town and route by name) and ME (back to the player's place), over the map.
    if (places.isNotEmpty()) Row(
        Modifier.fillMaxWidth().padding(bottom = buttons.u * 2), horizontalArrangement = Arrangement.spacedBy(buttons.u * 3, Alignment.End),
    ) {
        if (picked != null) OptionButton(tr("ME"), buttons, onClick = { picked = null }, emphasis = true)
        OptionButton(tr("PLACES"), buttons, onClick = { placesOpen = true })
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val fullW = with(density) { maxWidth.toPx() }
        val fullH = with(density) { maxHeight.toPx() }
        // A map pixel on screen: the frame, the name tab above it and a margin left out of the room.
        val k = minOf(fullW * 0.94f / (map.mapW + 8f), fullH * 0.9f / (map.mapH + 8f + 14f))
        if (k <= 0f) return@BoxWithConstraints
        val border = 4f * k
        val w = map.mapW * k + border * 2
        val h = map.mapH * k + border * 2
        fun dp(px: Float) = with(density) { px.toDp() }
        Box(Modifier.size(dp(w), dp(h))) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(places, k) {
                    detectTapGestures { at ->
                        val x = (at.x - border) / k
                        val y = (at.y - border) / k
                        // The place under the finger, a small one first; a finger's width of slack round each.
                        picked = places.filter {
                            kotlin.math.abs(x - it.x) <= maxOf(it.w, 10f) / 2 + 3f && kotlin.math.abs(y - it.y) <= maxOf(it.h, 10f) / 2 + 3f
                        }.minByOrNull { it.w * it.h }
                    }
                },
            ) {
                val r = CornerRadius(8f * k)
                drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(0f, 1.5f * k), size, r)
                drawRoundRect(tint.outline, cornerRadius = r)
                val rim = Rect(1.2f * k, 1.2f * k, size.width - 1.2f * k, size.height - 1.2f * k)
                drawRoundRect(Brush.verticalGradient(listOf(tint.rimTop, tint.rimBottom), rim.top, rim.bottom), rim.topLeft, rim.size, CornerRadius(7f * k))
                val inner = Rect(border, border, size.width - border, size.height - border)
                drawRect(Color(0xFF3C7FC0), inner.topLeft, inner.size)
                picture?.let {
                    drawImage(
                        it, dstOffset = IntOffset(inner.left.toInt(), inner.top.toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(inner.width.toInt(), inner.height.toInt()),
                    )
                }
                val lit = picked
                val lx = lit?.x ?: map.x
                val ly = lit?.y ?: map.y
                val aw = maxOf(lit?.w ?: map.w, 8f) * k
                val ah = maxOf(lit?.h ?: map.h, 8f) * k
                val c = Offset(inner.left + lx * k, inner.top + ly * k)
                drawRoundRect(
                    Color(0xFFFF8A1E).copy(alpha = pulse), Offset(c.x - aw / 2, c.y - ah / 2), Size(aw, ah), CornerRadius(minOf(aw, ah) / 2),
                    style = Stroke(1.6f * k),
                )
                val me = Offset(inner.left + map.x * k, inner.top + map.y * k)
                if (pin != null) {
                    val ps = 24f * k
                    drawImage(pin, dstOffset = IntOffset((me.x - ps / 2).toInt(), (me.y - ps * 0.92f).toInt()), dstSize = androidx.compose.ui.unit.IntSize(ps.toInt(), ps.toInt()))
                } else drawCircle(Color(0xFFE83030), 3f * k, me)
            }
            val name = picked?.name ?: place
            if (name.isNotEmpty()) Box(
                Modifier.offset { IntOffset((8f * k).toInt(), (-6f * k).toInt()) }.height(dp(13f * k)),
                contentAlignment = Alignment.CenterStart,
            ) {
                Canvas(Modifier.matchParentSize()) { drawXyTab(tint) }
                XyText(" $name ", 8f * k, Color.White, Color.Black, 0.7f * k, Modifier.padding(horizontal = dp(3f * k)))
            }
        }
    }
    }
    if (placesOpen) OptionOverlay(onDismiss = { placesOpen = false }) {
        val m = rememberGbaTextMetrics()
        OptionListWindow(m, Modifier.fillMaxWidth(0.7f).fillMaxHeight(0.85f)) {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
                val names = places.sortedBy { it.name }
                items(names.size) { i ->
                    val p = names[i]
                    Box(
                        Modifier.fillMaxWidth().height(m.rowHeight).soundClickable { picked = p; placesOpen = false }.padding(horizontal = m.u * 4),
                        contentAlignment = Alignment.CenterStart,
                    ) { GbaText(p.name, OptionColors.label, OptionColors.labelShadow, m) }
                }
            }
        }
    }
}

/** The Town Map round [map]'s place, filling its size: [across] map pixels wide, the place in the middle (moved in at the
 * map's edges), the pin on it. HOME's MAP card on a 3DS game. */
@Composable
fun XyMapWindow(map: XyMapSpot, modifier: Modifier = Modifier, across: Float = 140f) {
    val picture = rememberXyArt(map.asset)
    val pin = rememberXyArt(map.pin)
    Canvas(modifier) {
        val k = size.width / minOf(across, map.mapW.toFloat())
        val cw = size.width / k
        val ch = size.height / k
        val cx = (map.x - cw / 2).coerceIn(0f, (map.mapW - cw).coerceAtLeast(0f))
        val cy = (map.y - ch / 2).coerceIn(0f, (map.mapH - ch).coerceAtLeast(0f))
        drawRect(Color(0xFF3C7FC0))
        picture?.let {
            drawImage(
                it, srcOffset = IntOffset(cx.toInt(), cy.toInt()),
                srcSize = androidx.compose.ui.unit.IntSize(cw.toInt().coerceIn(1, map.mapW), ch.toInt().coerceIn(1, map.mapH)),
                dstOffset = IntOffset.Zero, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
            )
        }
        val c = Offset((map.x - cx) * k, (map.y - cy) * k)
        val ps = minOf(size.width, size.height) * 0.22f
        if (pin != null) {
            drawImage(
                pin, dstOffset = IntOffset((c.x - ps / 2).toInt(), (c.y - ps * 0.92f).toInt()),
                dstSize = androidx.compose.ui.unit.IntSize(ps.toInt(), ps.toInt()),
            )
        } else drawCircle(Color(0xFFE83030), ps * 0.2f, c)
    }
}

/** A wild Pokemon of the zone the player is in, ready to draw: the 3DS session builds these from the cart (Gen6Wild). */
data class XyWildRow(
    val method: String, val name: String, val iconAsset: String?, val minLevel: Int, val maxLevel: Int, val percent: Int,
    /** The species (the GUIDE's caught mark and its way into the DEX); 0 = not given. */
    val species: Int = 0,
)

private enum class XyPanel { SUMMARY, WILD, MAP }

private val WILD_BUTTON = XyAction(tk("WILD"), Color(0xFF8ED870), Color(0xFF3C9A30), Color(0xFF3FA034), Color(0xFF1C3814))
private val TOUCH_BUTTON = XyAction(tk("TOUCH"), Color(0xFFF6BE62), Color(0xFFE08A24), Color(0xFFE0922C), Color(0xFF4A2A0E))
private val COMPANION_BUTTON = XyAction(tk("COMPANION"), Color(0xFFE8E8E8), Color(0xFF9A9A9A), Color(0xFF8A8A8A), Color(0xFF2A2A2A))

@Composable
fun XyFieldHud(
    snapshot: SnapshotView,
    shown: Boolean,
    /** The top screen's box in this view (px); null = nothing to draw on. */
    frame: Rect?,
    modifier: Modifier = Modifier,
    wild: List<XyWildRow> = emptyList(),
    /** The Town Map and the player's place on it: the minimap (and its whole map); null = none. */
    map: XyMapSpot? = null,
    /** The game holds the player (its text box is up): the bottom row (party, buttons) and the minimap step away. */
    bottomHidden: Boolean = false,
    itemUse: ItemUse? = null,
    onTouchScreen: (() -> Unit)? = null,
    onOpenCompanion: (() -> Unit)? = null,
    onTap: () -> Unit = {},
    onPanel: (Boolean) -> Unit = {},
    /** Previews: open with WILD's or MAP's panel up. */
    openWild: Boolean = false,
    openMap: Boolean = false,
    /** HUD's parts the player keeps ([com.pokedaisy.app.companion.FieldHudStyle.shows]): PARTY, MINIMAP and WILD off leave
     * theirs out here too (a 1.7.0 report: Pokemon Y's minimap stayed with MINIMAP off). */
    shows: (com.pokedaisy.app.companion.FieldHudPart) -> Boolean = { true },
    /** The touch controls' buttons (px, in this view): the party, the buttons and the minimap step off them, as the GBA
     * HUD's corners do ([hudCornerPlaces]); they sat over A, B and Y on a phone. */
    avoid: List<Rect> = emptyList(),
    /** FADE WHILE WALKING; the 3DS session tells [HudFade] of the steps (not every game's place is read). */
    fade: Boolean = false,
) {
    var panel by remember { mutableStateOf(if (openWild) XyPanel.WILD else if (openMap) XyPanel.MAP else null) }
    var summary by remember { mutableIntStateOf(0) }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "xyHud")
    androidx.compose.runtime.LaunchedEffect(shown) { if (!shown && panel != null) { panel = null; onPanel(false) } }
    val walkAlpha = hudFadeAlpha(fade, hold = panel != null)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HudFade.reset() } }
    if (frame == null || alpha == 0f) return
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    // A top-screen pixel, never under what makes the buttons tappable on a small dense screen, and never so big that six
    // party cells and four buttons don't fit across the picture (a 4:3 screen's letterboxed 5:3, a small dense one).
    val p = minOf(maxOf(frame.height / 240f, with(density) { 2.2f * this.density }), frame.width / HUD_ROW_WIDTH)
    val margin = 5f * p
    // X's green, Y's red (XyTint).
    val tint = XyTint.forHud(snapshot.game)
    fun open(what: XyPanel?) { panel = what; onPanel(what != null); onTap() }
    Box(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha * walkAlpha.value }) {
        // The party: a pill per Pokemon, bottom left.
        // The bottom row steps away while the game holds the player (its text box is there): faded, not tappable.
        val bottom by animateFloatAsState(if (bottomHidden) 0f else 1f, tween(if (bottomHidden) 120 else 220), label = "xyHudBottom")
        // The party: one panel, a slot per Pokemon (its icon, HP under it, a status tag), bottom left.
        val party = if (shows(com.pokedaisy.app.companion.FieldHudPart.PARTY)) snapshot.party.take(6) else emptyList()
        // Slots narrower than the sprites (their frames have room round them), the panel see-through: the field shows.
        val slotW = 25f * p
        val slotH = 30f * p
        val pad = 2f * p
        val slotGap = 0.5f * p
        val steps = if (shows(com.pokedaisy.app.companion.FieldHudPart.REPEL)) snapshot.repelSteps ?: 0 else 0
        // The buttons: WILD, TOUCH, COMPANION (each where there's something for it; the minimap is MAP's).
        val buttons = listOfNotNull(
            if (wild.isNotEmpty() && shows(com.pokedaisy.app.companion.FieldHudPart.WILD)) WILD_BUTTON to { open(if (panel == XyPanel.WILD) null else XyPanel.WILD) } else null,
            onTouchScreen?.let { TOUCH_BUTTON to { onTap(); it() } },
            onOpenCompanion?.let { COMPANION_BUTTON to { onTap(); it() } },
        )
        val buttonSize = 25f * p
        val label = 6f * p
        val step = buttonSize + 7f * p
        val panelW = if (party.isEmpty()) 0f else pad * 2 + party.size * slotW + (party.size - 1) * slotGap
        val panelH = if (party.isEmpty()) 0f else pad * 2 + slotH
        // The parts in their corners, off the touch controls: the party with the steps over it bottom left, the buttons bottom
        // right, the minimap top right.
        val mapShown = map != null && shows(com.pokedaisy.app.companion.FieldHudPart.MAP)
        val stepsH = if (steps > 0) STEPS_HEIGHT * p + (if (party.isEmpty()) 0f else 3f * p) else 0f
        val places = remember(frame, p, party.size, steps > 0, buttons.size, mapShown, avoid) {
            hudCornerPlaces(
                listOf(
                    HudCornerItem(if (steps > 0) maxOf(panelW, STEPS_WIDTH * p) else panelW, panelH + stepsH, right = false, bottom = true),
                    HudCornerItem(buttons.size * step, if (buttons.isEmpty()) 0f else buttonSize + label, right = true, bottom = true),
                    HudCornerItem(if (mapShown) MINIMAP_WIDTH * p else 0f, if (mapShown) MINIMAP_HEIGHT * p else 0f, right = true, bottom = false),
                ),
                Rect(frame.left + margin, frame.top + margin, frame.right - margin, frame.bottom - margin), avoid, 3f * p,
            )
        }
        val (partyAt, buttonsAt, mapAt) = places
        if (party.isNotEmpty() && bottom > 0f) {
            Box(
                Modifier.offset { IntOffset(partyAt.left.toInt(), (partyAt.bottom - panelH).toInt()) }
                    .size(dp(panelW), dp(panelH)).graphicsLayer { this.alpha = bottom },
            ) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { this.alpha = PARTY_PANEL_ALPHA }) { drawXyCell(p, tint) }
                party.forEachIndexed { i, mon ->
                    val x = pad + i * (slotW + slotGap)
                    Box(
                        Modifier.offset { IntOffset(x.toInt(), pad.toInt()) }.size(dp(slotW), dp(slotH))
                            .clickable(remember { MutableInteractionSource() }, null, enabled = !bottomHidden) { summary = i; open(XyPanel.SUMMARY) },
                    ) {
                        // (The icon stands at the bottom of its square frame: lifted so its feet meet the HP bar.)
                        SpeciesIcon(
                            mon.iconAsset, size = dp(30f * p),
                            modifier = Modifier.offset { IntOffset(((slotW - 30f * p) / 2f).toInt(), (-7f * p).toInt()) },
                        )
                        if (!mon.isEgg) Canvas(Modifier.fillMaxSize()) {
                            drawXyMiniHp(Rect(2.5f * p, size.height - 4.5f * p, size.width - 2.5f * p, size.height - 1f * p), mon.hp, mon.maxHp)
                        }
                        val status = if (mon.hp == 0) "FNT" else mon.status
                        if (status.isNotEmpty() && !mon.isEgg) Box(Modifier.align(Alignment.TopEnd)) { XyStatusTag(status, 5f * p) }
                    }
                }
            }
        }
        // The keep-away spray's steps left, over the party (REPEL STEPS).
        // What a full one lasted, for the bar: the kind whose steps cover what's left, kept while it counts down.
        var full by remember { mutableIntStateOf(0) }
        if (steps <= 0) full = 0
        else if (steps > full) full = com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS.sortedBy { it.second }.firstOrNull { it.second >= steps }?.second ?: steps
        if (steps > 0 && bottom > 0f) {
            Box(
                Modifier.offset { IntOffset(partyAt.left.toInt(), partyAt.top.toInt()) }
                    .graphicsLayer { this.alpha = bottom },
            ) { XyRepelSteps(steps, full, p, tint) }
        }
        // The minimap, top right: the Town Map round the player's place, the pin on it; a tap opens the whole map.
        // It steps away with the bottom row while the game holds the player: X / Y's speech bubbles come up at the top
        // too, and it sat over their text (a 1.7.0 beta 1 report, X / Y Legacy).
        if (map != null && mapShown && bottom > 0f) Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = bottom }) {
            XyMinimap(map, mapAt.topLeft, p, tint) { if (!bottomHidden) open(if (panel == XyPanel.MAP) null else XyPanel.MAP) }
        }
        buttons.forEachIndexed { i, (a, click) ->
            // (Each label's column is a step wide: the last one's edge, not its button's, keeps the margin.)
            if (bottom > 0f) Column(
                Modifier.offset { IntOffset((buttonsAt.left + i * step).toInt(), buttonsAt.top.toInt()) }.width(dp(step))
                    .graphicsLayer { this.alpha = bottom }
                    .clickable(remember(a) { MutableInteractionSource() }, null, enabled = !bottomHidden, onClick = click),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(Modifier.size(dp(buttonSize))) {
                    val face = drawRoundButton(a, p, ring = 1.2f * p, silver = 1.8f * p)
                    drawXyGlyph(a, face, p)
                }
                XyText(tr(a.word), label, Color.White, Color(0xFF1E1E1E), 0.9f * p, Modifier.padding(top = dp(0.5f * p)))
            }
        }
        when (panel) {
            XyPanel.WILD -> XyWildPanel(wild, frame, p, margin + buttonSize + label + 4f * p, tint) { open(null) }
            XyPanel.MAP -> map?.let { XyMapPanel(it, snapshot.location?.mapSecName.orEmpty(), frame, p, margin + buttonSize + label + 4f * p, tint) { open(null) } }
            XyPanel.SUMMARY -> {
                val m = rememberGbaTextMetrics(1f)
                HudSummaryPanel(snapshot, summary, { summary = it }, m, itemUse, onClose = { open(null) })
            }
            null -> Unit
        }
    }
}

/** How wide (top-screen pixels) the bottom row needs: the margins, six party cells and their gaps, a gap, four buttons. */
private const val HUD_ROW_WIDTH = 5f + (4f + 6 * 25f + 5 * 0.5f) + 6f + 3 * 32f + 5f

/** [XyRepelSteps]' height, in top-screen pixels. */
private const val STEPS_HEIGHT = 18f
/** And its width with its icon, about (its count is 3 digits at most). */
private const val STEPS_WIDTH = 71f

/** The minimap's size, in top-screen pixels. */
private const val MINIMAP_WIDTH = 86f
private const val MINIMAP_HEIGHT = 54f

/** The steps left on the keep-away spray working: its icon from the cart, the count with "steps" (orange for the last 20)
 * and a bar draining as it runs out, in a wild row's pill. */
@Composable
private fun XyRepelSteps(steps: Int, full: Int, p: Float, tint: XyTint) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    val icon = rememberXyArt(com.pokedaisy.app.companion.data.spriteAsset("items", com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS.first().first))
    val color = if (steps <= 20) Color(0xFFD05010) else XyColors.name
    Row(
        Modifier.height(dp(STEPS_HEIGHT * p)).drawBehind { drawXyRowPill(p, tint) }.padding(start = dp(if (icon != null) 4f * p else 8f * p), end = dp(8f * p)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Canvas(Modifier.size(dp(15f * p))) { drawImage(it, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) }
            Spacer(Modifier.width(dp(2f * p)))
        }
        Column(Modifier.width(dp(42f * p)), verticalArrangement = Arrangement.spacedBy(dp(0.8f * p))) {
            XyText(tr("{0} steps", steps), 7f * p, color, Color.Transparent, 0f, weight = FontWeight.Medium)
            Canvas(Modifier.fillMaxWidth().height(dp(3.5f * p))) { drawXyMiniHp(Rect(Offset.Zero, size), steps, full) }
        }
    }
}

/** The party panel's background: see-through, the sprites over it solid. */
private const val PARTY_PANEL_ALPHA = 0.65f

/** The rom-art picture at [path] (the cart's, read once into rom-art), for drawing. */
@Composable
private fun rememberXyArt(path: String?): androidx.compose.ui.graphics.ImageBitmap? {
    val gen = rememberArtGeneration()
    return remember(path, gen) { path?.let { GameArt.get(it) } }
}

/** The minimap: a window on the Town Map round the player's place, in the HUD's frame (X's green, Y's red), the pin in the middle. */
@Composable
private fun XyMinimap(map: XyMapSpot, at: Offset, p: Float, tint: XyTint, onClick: () -> Unit) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    val picture = rememberXyArt(map.asset)
    val pin = rememberXyArt(map.pin)
    val w = MINIMAP_WIDTH * p
    val h = MINIMAP_HEIGHT * p
    val border = 2.6f * p
    Box(
        Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }.size(dp(w), dp(h))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = CornerRadius(7f * p)
            drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(0f, 1.2f * p), size, r)
            drawRoundRect(tint.outline, cornerRadius = r)
            val rim = Rect(0.8f * p, 0.8f * p, size.width - 0.8f * p, size.height - 0.8f * p)
            drawRoundRect(Brush.verticalGradient(listOf(tint.rimTop, tint.rimBottom), rim.top, rim.bottom), rim.topLeft, rim.size, CornerRadius(6.2f * p))
            val inner = Rect(border, border, size.width - border, size.height - border)
            // About a third of Kalos across, the place in the middle (moved in at the map's edges).
            val k = inner.width / 110f
            val cw = inner.width / k
            val ch = inner.height / k
            val cx = (map.x - cw / 2).coerceIn(0f, (map.mapW - cw).coerceAtLeast(0f))
            val cy = (map.y - ch / 2).coerceIn(0f, (map.mapH - ch).coerceAtLeast(0f))
            val clip = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(inner, CornerRadius(4.5f * p)))
            }
            clipPath(clip) {
                drawRect(Color(0xFF3C7FC0), inner.topLeft, inner.size)
                picture?.let {
                    drawImage(
                        it, srcOffset = androidx.compose.ui.unit.IntOffset(cx.toInt(), cy.toInt()),
                        srcSize = androidx.compose.ui.unit.IntSize(cw.toInt().coerceAtLeast(1), ch.toInt().coerceAtLeast(1)),
                        dstOffset = androidx.compose.ui.unit.IntOffset(inner.left.toInt(), inner.top.toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(inner.width.toInt(), inner.height.toInt()),
                    )
                }
                val c = Offset(inner.left + (map.x - cx) * k, inner.top + (map.y - cy) * k)
                if (pin != null) {
                    val ps = 15f * p
                    drawImage(
                        pin, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - ps / 2).toInt(), (c.y - ps * 0.92f).toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(ps.toInt(), ps.toInt()),
                    )
                } else drawCircle(Color(0xFFE83030), 2.5f * p, c)
            }
        }
    }
}

/** The game's Town Map in its green frame over the top screen, the place's name on a tab, the player's pin on the
 * place (its area lit). A tap anywhere closes it. */
@Composable
private fun XyMapPanel(map: XyMapSpot, place: String, frame: Rect, p: Float, bottomRoom: Float, tint: XyTint, onClose: () -> Unit) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    val picture = rememberXyArt(map.asset)
    val pin = rememberXyArt(map.pin)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onClose))
    // As large as fits over the top screen above the buttons, the picture's own shape.
    val border = 4f * p
    val roomH = frame.height - bottomRoom - 14f * p
    val k = minOf((frame.width - 40f * p) / map.mapW, (roomH - border * 2) / map.mapH)
    val w = map.mapW * k + border * 2
    val h = map.mapH * k + border * 2
    val left = frame.left + (frame.width - w) / 2f
    val top = frame.top + 10f * p
    // 0.35 .. 0.85 and back, 700 ms each way in 15 steps a second (eased like a tween).
    val wave by rememberLoopPhase(700, 10, reverse = true)
    val pulse = 0.35f + 0.5f * (0.5f - 0.5f * kotlin.math.cos(kotlin.math.PI.toFloat() * wave))
    Box(Modifier.offset { IntOffset(left.toInt(), top.toInt()) }.size(dp(w), dp(h))) {
        Canvas(Modifier.fillMaxSize()) {
            val r = CornerRadius(8f * p)
            drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(0f, 1.5f * p), size, r)
            drawRoundRect(tint.outline, cornerRadius = r)
            val rim = Rect(1.2f * p, 1.2f * p, size.width - 1.2f * p, size.height - 1.2f * p)
            drawRoundRect(Brush.verticalGradient(listOf(tint.rimTop, tint.rimBottom), rim.top, rim.bottom), rim.topLeft, rim.size, CornerRadius(7f * p))
            val inner = Rect(border, border, size.width - border, size.height - border)
            picture?.let {
                drawImage(
                    it, dstOffset = androidx.compose.ui.unit.IntOffset(inner.left.toInt(), inner.top.toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(inner.width.toInt(), inner.height.toInt()),
                )
            }
            // The place's area, lit and pulsing.
            val aw = maxOf(map.w, 8f) * k
            val ah = maxOf(map.h, 8f) * k
            val c = Offset(inner.left + map.x * k, inner.top + map.y * k)
            drawRoundRect(
                Color(0xFFFF8A1E).copy(alpha = pulse), Offset(c.x - aw / 2, c.y - ah / 2), Size(aw, ah), CornerRadius(minOf(aw, ah) / 2),
                style = Stroke(1.6f * p),
            )
            // The player's pin, its tip on the place (the game's own; a red dot without it).
            if (pin != null) {
                val ps = 24f * k * 1.4f
                drawImage(
                    pin, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - ps / 2).toInt(), (c.y - ps * 0.92f).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(ps.toInt(), ps.toInt()),
                )
            } else drawCircle(Color(0xFFE83030), 3f * p, c)
        }
        if (place.isNotEmpty()) Box(
            Modifier.offset { IntOffset((8f * p).toInt(), (-5f * p).toInt()) }.height(dp(11f * p)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(Modifier.matchParentSize()) { drawXyTab(tint) }
            XyText(" $place ", 7f * p, Color.White, Color.Black, 0.7f * p, Modifier.padding(horizontal = dp(3f * p)))
        }
    }
}

/** The zone's wild Pokemon: a panel on the right over the buttons, a green tab per way of meeting them, a pill per
 * Pokemon (icon, name, levels, chance). A tap outside closes it. */
@Composable
private fun XyWildPanel(rows: List<XyWildRow>, frame: Rect, p: Float, bottomRoom: Float, tint: XyTint, onClose: () -> Unit) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onClose))
    val w = 150f * p
    val top = frame.top + 8f * p
    val h = (frame.bottom - bottomRoom - top).coerceAtLeast(60f * p)
    Box(
        Modifier.offset { IntOffset((frame.right - 6f * p - w).toInt(), top.toInt()) }.size(dp(w), dp(h))
            .clickable(remember { MutableInteractionSource() }, null) {}
            .drawBehind {
                val r = CornerRadius(10f * p)
                drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(0f, 1.5f * p), this.size, r)
                drawRoundRect(tint.outline, cornerRadius = r)
                val i = Rect(1.2f * p, 1.2f * p, this.size.width - 1.2f * p, this.size.height - 1.2f * p)
                drawRoundRect(Brush.verticalGradient(listOf(tint.backTop, tint.backBottom), i.top, i.bottom), i.topLeft, i.size, CornerRadius(9f * p))
            },
    ) {
        Column(
            Modifier.fillMaxSize().padding(dp(5f * p)).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dp(2.5f * p)),
        ) {
            val marks = XyDexNow.rows.associateBy { it.species }
            rows.groupBy { it.method }.forEach { (method, list) ->
                Box(Modifier.height(dp(10f * p)).padding(start = dp(4f * p)), contentAlignment = Alignment.CenterStart) {
                    Canvas(Modifier.matchParentSize()) { drawXyTab(tint) }
                    XyText(" ${tr(method)} ", 6.5f * p, Color.White, Color.Black, 0.7f * p, Modifier.padding(horizontal = dp(2f * p)))
                }
                list.forEach { row ->
                    // SPOILERS on HIDE: one the save hasn't met is ??? (no icon); a tap shows it, as on GUIDE > HERE.
                    val known = xyKnown(row.species, marks)
                    val line = Modifier.fillMaxWidth().height(dp(17f * p)).drawBehind { drawXyRowPill(p, tint) }
                    Row(
                        if (known) line else line.soundClickable { com.pokedaisy.app.companion.Spoilers.reveal(com.pokedaisy.app.companion.Spoilers.monKey(row.species)) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (known) SpeciesIcon(row.iconAsset, size = dp(15f * p), modifier = Modifier.padding(start = dp(4f * p)))
                        else Spacer(Modifier.width(dp(19f * p)))
                        Box(Modifier.weight(1f).padding(start = dp(2f * p))) {
                            XyText(if (known) row.name else "???", 7f * p, XyColors.name, Color.Transparent, 0f, weight = FontWeight.Medium)
                        }
                        val lv = if (row.minLevel == row.maxLevel) "${row.minLevel}" else "${row.minLevel}-${row.maxLevel}"
                        XyText(tr("LV {0}", lv), 5.5f * p, XyColors.name, Color.Transparent, 0f)
                        Box(Modifier.width(dp(24f * p)).padding(end = dp(4f * p)), contentAlignment = Alignment.CenterEnd) {
                            XyText("${row.percent}%", 6.5f * p, Color.White, tint.outline, 0.8f * p)
                        }
                    }
                }
            }
        }
    }
}

/** A party cell: the pill's layers, rounded (not a full pill: it's nearly square). */
private fun DrawScope.drawXyCell(p: Float, tint: XyTint) {
    val r = CornerRadius(8f * p)
    drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(0f, 1.2f * p), size, r)
    drawRoundRect(tint.outline, cornerRadius = r)
    val rim = Rect(0.7f * p, 0.7f * p, size.width - 0.7f * p, size.height - 0.7f * p)
    drawRoundRect(Brush.verticalGradient(listOf(tint.rimTop, tint.rimBottom), rim.top, rim.bottom), rim.topLeft, rim.size, CornerRadius(7.3f * p))
    val face = rim.deflate(1.8f * p)
    drawRoundRect(Brush.verticalGradient(listOf(XyColors.faceTop, XyColors.faceBottom), face.top, face.bottom), face.topLeft, face.size, CornerRadius(5.5f * p))
}

/** A wild row's pill: a thin dark edge (X's green, Y's red) round the game's white-grey face. */
private fun DrawScope.drawXyRowPill(p: Float, tint: XyTint) {
    val r = CornerRadius(size.height / 2)
    drawRoundRect(tint.outline, cornerRadius = r)
    val face = Rect(0.9f * p, 0.9f * p, size.width - 0.9f * p, size.height - 0.9f * p)
    drawRoundRect(Brush.verticalGradient(listOf(XyColors.faceLow, XyColors.faceBottom), face.top, face.bottom), face.topLeft, face.size, CornerRadius(face.height / 2))
}

/** HP under a party cell's icon: the bar alone, in its dark frame. */
private fun DrawScope.drawXyMiniHp(r: Rect, hp: Int, maxHp: Int) {
    drawRoundRect(XyColors.hpFrame, r.topLeft, r.size, CornerRadius(r.height / 2))
    val share = if (maxHp > 0) (hp.toFloat() / maxHp).coerceIn(0f, 1f) else 0f
    if (share <= 0f) return
    val (light, dark) = when {
        share > 0.5f -> XyColors.hpHigh to XyColors.hpHighDark
        share > 0.2f -> XyColors.hpMid to XyColors.hpMidDark
        else -> XyColors.hpLow to XyColors.hpLowDark
    }
    val bar = r.deflate(r.height * 0.22f)
    drawRoundRect(Brush.verticalGradient(listOf(light, dark), bar.top, bar.bottom), bar.topLeft, Size(bar.width * share, bar.height), CornerRadius(bar.height / 2))
}

/** A button's picture in white with a dark edge: grass blades (WILD), a screen and stylus (TOUCH),
 * a chevron (COMPANION: it opens from the right). */
private fun DrawScope.drawXyGlyph(a: XyAction, face: Rect, p: Float) {
    val c = face.center
    val s = face.width
    fun stroke(path: Path, w: Float) {
        drawPath(path, a.ink.copy(alpha = 0.55f), style = Stroke(w + 1.4f * p, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Color.White, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    when (a) {
        WILD_BUTTON -> stroke(Path().apply {
            moveTo(c.x - s * 0.22f, c.y + s * 0.2f); quadraticBezierTo(c.x - s * 0.24f, c.y - s * 0.02f, c.x - s * 0.32f, c.y - s * 0.16f)
            moveTo(c.x, c.y + s * 0.2f); lineTo(c.x, c.y - s * 0.26f)
            moveTo(c.x + s * 0.22f, c.y + s * 0.2f); quadraticBezierTo(c.x + s * 0.24f, c.y - s * 0.02f, c.x + s * 0.32f, c.y - s * 0.16f)
        }, 2.2f * p)
        TOUCH_BUTTON -> stroke(Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(c.x - s * 0.28f, c.y - s * 0.2f, c.x + s * 0.2f, c.y + s * 0.2f), CornerRadius(2f * p)))
            moveTo(c.x + s * 0.06f, c.y + s * 0.04f); lineTo(c.x + s * 0.32f, c.y - s * 0.28f)
        }, 1.6f * p)
        else -> stroke(Path().apply {
            moveTo(c.x + s * 0.08f, c.y - s * 0.24f); lineTo(c.x - s * 0.14f, c.y); lineTo(c.x + s * 0.08f, c.y + s * 0.24f)
        }, 2.6f * p)
    }
}
