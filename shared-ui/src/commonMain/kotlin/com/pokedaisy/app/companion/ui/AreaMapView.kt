package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlin.math.round
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.pokedaisy.app.companion.data.AreaMap
import com.pokedaisy.app.companion.data.AreaMaps
import com.pokedaisy.app.companion.data.AreaMarkers
import com.pokedaisy.app.companion.data.ExpansionMachines
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.areaMapFirst
import com.pokedaisy.app.companion.data.gameCase
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * SETTINGS > MAP OPENS ON, on both screens (Prefs.mapOpensOn, loaded by the app): which map the MAP tab and the HUD's
 * minimap start on where the player's place has a map of its own. AUTO = the place's own default ([AreaMap.Area.opensOn]:
 * a large cave or building floor its AREA map, a small room of it and a town or route the region map, but a small indoor
 * room with an item still on it its AREA map when MAP ITEMS is ON, [rememberShowsArea]); AREA = the AREA map wherever
 * there is one; REGION = always the region map, the AREA map a button away. [label] stays English.
 */
enum class MapOpensOn(val id: Int, val label: String) {
    AUTO(0, tk("AUTO")), AREA(1, tk("AREA MAP")), REGION(2, tk("REGION MAP"));
    companion object { fun of(id: Int) = entries.firstOrNull { it.id == id } ?: AUTO }
}

/**
 * Which map the MAP tab and the HUD's minimap show while the player is in an area with a map of its own (AreaMap.kt):
 * [MapOpensOn]'s pick ([mode]), or REGION MAP / AREA MAP's, which holds on every floor of the area until the player leaves
 * it (a town or route is its own area). Shared by both screens; Compose state, so both follow a change at once.
 */
object AreaMapChoice {
    /** SETTINGS > MAP OPENS ON. Set it through [pick], which keeps it ([onChange]). */
    var mode by mutableStateOf(MapOpensOn.AUTO)
        private set
    /** Keeps [mode] (the app writes Prefs). */
    var onChange: ((MapOpensOn) -> Unit)? = null
    fun pick(m: MapOpensOn) { mode = m; onChange?.invoke(m) }
    /** The kept pick, at start (and in previews): nothing written. */
    fun load(m: MapOpensOn) { mode = m }

    /**
     * The AREA map's zoom, kept from map to map (and, through [onZoomChange], across starts): the game's own pixels
     * times this, null = fitted to the tab. A map that doesn't fill the tab at it is drawn fitted instead.
     */
    var zoom by mutableStateOf<Float?>(null)
    /** Keeps [zoom] (the app writes Prefs), called once a pinch has settled, not on every step. */
    var onZoomChange: ((Float?) -> Unit)? = null
    /** The kept zoom, at start: nothing written. */
    fun loadZoom(z: Float?) { zoom = z }

    /**
     * SETTINGS > MAP ITEMS (one setting for every ROM, OFF by default): whether the AREA map shows the item balls and hidden
     * items (markers, tap-to-name), the HUD's minimap their dots, and a small indoor room opens on its AREA map while an item
     * is left. Set it through [pickItems], which keeps it ([onItemsChange]).
     */
    var items by mutableStateOf(false)
        private set
    /** Keeps [items] (the app writes Prefs). */
    var onItemsChange: ((Boolean) -> Unit)? = null
    fun pickItems(on: Boolean) { items = on; onItemsChange?.invoke(on) }
    /** The kept choice, at start (and in previews): nothing written. */
    fun loadItems(on: Boolean) { items = on }

    /** The area the player picked a map in (its key) and whether that pick was the AREA map; null = none yet. */
    private var picked by mutableStateOf<Pair<AreaMap.MapId?, Boolean>?>(null)

    /** The area's key: its first floor (the same whichever floor the player is on). */
    private fun key(area: AreaMap.Area) = area.floors.firstOrNull()?.id

    /** [itemsLeft]: an item ball or hidden item on [here]'s floor is still there, which opens an indoor room on its AREA map
     * under [MapOpensOn.AUTO]. The caller passes it false while [items] (SETTINGS > MAP ITEMS) is OFF ([rememberShowsArea]).
     * [areaFirst]: a game whose AREA maps come first under AUTO everywhere. */
    fun showsArea(area: AreaMap.Area?, here: AreaMap.MapId, itemsLeft: Boolean = false, areaFirst: Boolean = false): Boolean {
        if (area == null) return false
        val p = picked
        if (p != null && p.first == key(area)) return p.second
        return when (mode) {
            MapOpensOn.AUTO -> areaFirst || area.opensOn(here) || (itemsLeft && !area.outdoor && area.indexOf(here) >= 0)
            MapOpensOn.AREA -> true
            MapOpensOn.REGION -> false
        }
    }
    fun showRegion(area: AreaMap.Area) { picked = key(area) to false }
    fun showArea(area: AreaMap.Area) { picked = key(area) to true }
    /** Back to each floor's default (previews and tests); [mode] is left alone. */
    fun reset() { picked = null }
}

/** The area the player is in, when it's worth a map ([AreaMap.Area.worthShowing]): an outdoor map, a cave or a building;
 * null before it's read. */
@Composable
fun rememberPlayerArea(snapshot: SnapshotView): AreaMap.Area? {
    val id = AreaMap.MapId(snapshot.mapGroup, snapshot.mapNum)
    val area by produceState(AreaMaps.cachedArea(id), snapshot.game, id) {
        value = withContext(Dispatchers.IO) { runCatching { AreaMaps.area(id) }.getOrNull() }
    }
    return area?.takeIf { it.worthShowing && it.indexOf(id) >= 0 }
}

/**
 * Whether the MAP tab and the HUD show [area]'s AREA map ([AreaMapChoice.showsArea]) on the player's floor, an indoor room
 * of a screen or less opening on it while one of its item balls or hidden items is still there ([AreaMarkers.anyLeft]), and
 * only while SETTINGS > MAP ITEMS is ON ([AreaMapChoice.items]; OFF, the room follows MAP OPENS ON alone, a held room
 * included). Once that holds on a floor it holds until the player leaves it, so picking up the last item doesn't swap the
 * map away.
 */
@Composable
fun rememberShowsArea(area: AreaMap.Area?, snapshot: SnapshotView, hasRegionMap: Boolean = true): Boolean {
    // No region map to open on (a hack that never drew its own world's, or a place off it): the place's own map, whatever
    // MAP OPENS ON says.
    if (!hasRegionMap) return area != null
    val here = AreaMap.MapId(snapshot.mapGroup, snapshot.mapNum)
    val left = if (area != null && !area.outdoor) AreaMarkers.anyLeft(rememberAreaMarkers(here), snapshot.progress) else false
    var held by remember(here) { mutableStateOf(false) }
    LaunchedEffect(here, left) { if (left) held = true }
    return AreaMapChoice.showsArea(area, here, AreaMapChoice.items && (left || held), areaFirst = snapshot.game.areaMapFirst)
}

@Composable
private fun rememberAreaImage(id: AreaMap.MapId): ImageBitmap? {
    val img by produceState(AreaMaps.cachedImage(id)?.imageBitmap(), id) {
        value = withContext(Dispatchers.IO) { runCatching { AreaMaps.image(id)?.imageBitmap() }.getOrNull() }
    }
    return img
}

/** The item balls and hidden items of map [id]; none until they're read, and none from another map meanwhile (a marker
 * in the wrong place is worse than none), and none at all while SETTINGS > MAP ITEMS is OFF ([AreaMapChoice.items]; nothing
 * is read then). Read once per map off the UI thread ([AreaMaps.markers]). */
@Composable
private fun rememberAreaMarkers(id: AreaMap.MapId): List<AreaMarkers.Marker> {
    val on = AreaMapChoice.items
    var list by remember(id) { mutableStateOf(AreaMaps.cachedMarkers(id)) }
    LaunchedEffect(id, on) {
        if (on) list = withContext(Dispatchers.IO) { runCatching { AreaMaps.markers(id) }.getOrDefault(emptyList()) }
    }
    return if (on) list else emptyList()
}

/** A marker's colour: item balls red, hidden items cyan. */
internal fun markerColor(kind: AreaMarkers.Kind): Color = when (kind) {
    AreaMarkers.Kind.BALL -> Color(0xFFE8442C)
    AreaMarkers.Kind.HIDDEN -> Color(0xFF38C8F0)
}

/** What a tap on [m] says: the item's name, "(hidden)" for a hidden one, "picked up" once the save has taken it. */
internal fun markerLabel(m: AreaMarkers.Marker, taken: Boolean): String = buildString {
    append(itemName(m.item))
    ExpansionMachines.moveName(m.item)?.let { append(' ').append(it) }   // "TM14 Blizzard"
    if (m.kind == AreaMarkers.Kind.HIDDEN) append(' ').append(tr("(hidden)"))
    if (taken) append(' ').append(tr("picked up"))
}

/** Where an AREA map sits in its room: [s] screen pixels a map pixel, its corner at ([left], [top]). */
internal class AreaPlacement(val s: Float, val left: Float, val top: Float) {
    /** The screen point [p] as tiles from the map's corner (a tile is 16 map pixels). */
    fun tileAt(p: Offset) = Offset((p.x - left) / s / 16f, (p.y - top) / s / 16f)
}

/** Where a map [imgW] x [imgH] sits in [room] ([scale] null = fitted; else zoomed around [focus], moved by [pan]). */
internal fun areaPlacement(room: Offset, imgW: Int, imgH: Int, scale: Float?, pan: Offset, focus: Offset?): AreaPlacement {
    val s = scale ?: minOf(room.x / imgW, room.y / imgH)
    val f = focus ?: Offset(imgW / 2f, imgH / 2f)
    return AreaPlacement(
        s,
        areaPlace(imgW * s, room.x, f.x * s, pan.x, fitted = scale == null),
        areaPlace(imgH * s, room.y, f.y * s, pan.y, fitted = scale == null),
    )
}

/**
 * The MAP tab's AREA map: the floor the player is on drawn whole (fitted to the tab, or at the game's own size around
 * the player with ZOOM), their head where they stand; over it the place and floor with ME / REGION MAP / ZOOM, under it
 * a chip per floor. Two fingers zoom from fitted to [MAX_ZOOM] times the game's size around where they pinch, one drags
 * a map bigger than the tab; a zoomed map follows the player, the drag kept as an offset from them.
 */
@Composable
fun AreaMapPane(
    area: AreaMap.Area, snapshot: SnapshotView,
    /** REGION MAP; null = the game has none, so no button. */
    onRegion: (() -> Unit)?, modifier: Modifier = Modifier,
    /** Another place's name (opened from the region map's pick card); null = the player's place. */
    title: String? = null,
    /** The way out, when the HUD's MAP has no title of its own ([mapHasBar]). */
    onClose: (() -> Unit)? = null,
) {
    val m = rememberGbaTextMetrics(1f)
    val u = m.u
    val here = AreaMap.MapId(snapshot.mapGroup, snapshot.mapNum)
    var shown by remember(area) { mutableStateOf(area.indexOf(here).coerceAtLeast(0)) }
    // Back to the player's floor when they take the stairs.
    LaunchedEffect(here) { area.indexOf(here).takeIf { it >= 0 }?.let { shown = it } }
    // The zoom is the same on every map ([AreaMapChoice.zoom]): ZOOM flips fitted / the game's size, a pinch anything
    // between fitted and [MAX_ZOOM] times that. Kept once a pinch has settled.
    val zoom = AreaMapChoice.zoom
    val zoomed = zoom != null
    LaunchedEffect(zoom) { delay(600); AreaMapChoice.onZoomChange?.invoke(zoom) }
    var pan by remember(area, shown) { mutableStateOf(Offset.Zero) }
    val floor = area.floors[shown]
    val onFloor = floor.id == here
    // The point the zoomed view centres on (in map pixels): the player, or the floor's middle on another floor.
    // A town's or route's picture has its neighbours round it: the map starts at the floor's origin.
    // Where the player stands, gliding between reads (LivePosition): read while drawing, so only the map redraws.
    val tile = rememberGlidingTile(snapshot.mapGroup, snapshot.mapNum, snapshot.x, snapshot.y)
    val origin = Offset(floor.originX.toFloat(), floor.originY.toFloat())
    val onFloorNow by rememberUpdatedState(onFloor)
    val originNow by rememberUpdatedState(origin)
    fun playerPx(): Offset = tile.value.let { Offset((it.x + originNow.x) * 16 + 8f, (it.y + originNow.y) * 16 + 8f) }
    fun focus(): Offset? = if (onFloorNow) playerPx() else null
    val image = rememberAreaImage(floor.id)
    // The picture's size in map pixels, sixteen a tile: a DS map's is drawn at half that ([AreaMap.Floor.tilePx]).
    val mapW = (image?.width ?: 0) * 16 / floor.tilePx
    val mapH = (image?.height ?: 0) * 16 / floor.tilePx
    val markers = rememberAreaMarkers(floor.id)
    // The marker the last tap hit (its name shows in the title bar), until the next tap or floor change.
    var picked by remember(area, shown) { mutableStateOf<AreaMarkers.Marker?>(null) }
    val style = MapLabelStyle.of(snapshot.game)
    val head = regionMapBitmap(playerHeadAsset(snapshot, style))
    val headImage = remember(head) { head }
    val gbaPx = with(LocalDensity.current) { u.toPx() }
    // Screen pixels a map pixel at [zoom] for a view of this size: never smaller than fitted. null = fitted.
    fun scaleIn(fit: Float): Float? = AreaMapChoice.zoom?.let { maxOf(it * gbaPx, fit) }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        // The place and floor, REGION MAP, ZOOM: a bar over the map (the map stays whole under it).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
            OptionTitleWindow((title ?: gameCase(placeText(snapshot.location.mapSecName))).ifEmpty { " " }, m, Modifier.weight(1f), trailing = picked?.let { markerLabel(it, AreaMarkers.collected(it, snapshot.progress)) } ?: floor.label.ifEmpty { null }, onBack = onClose)
            if (!onFloor && area.indexOf(here) >= 0) OptionButton(tr("ME"), m, emphasis = true, onClick = { area.indexOf(here).takeIf { it >= 0 }?.let { shown = it } })
            if (onRegion != null) OptionButton(tr("REGION MAP"), m, onClick = onRegion)
            OptionButton(
                null, rememberGbaTextMetrics(), onClick = { AreaMapChoice.zoom = if (zoomed) null else 1f; pan = Offset.Zero },
                contentDescription = tr("ZOOM"),
                pixelIcon = if (zoomed) PixelIcons.zoomOut else PixelIcons.zoomIn,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(PixelRoundedShape(u * 2)).background(Color.Black)) {
            if (image != null) Canvas(
                Modifier.fillMaxSize().pointerInput(image, shown, markers) {
                    // A tap on a marker names it, anywhere else clears the name. Outside the drag below, so a drag isn't a tap.
                    detectTapGestures { tap ->
                        val room = Offset(size.width.toFloat(), size.height.toFloat())
                        val fit = minOf(room.x / mapW, room.y / mapH)
                        val at = areaPlacement(room, mapW, mapH, scaleIn(fit), pan, focus()).tileAt(tap)
                        picked = AreaMarkers.hit(markers, at.x - floor.originX, at.y - floor.originY)
                    }
                }.pointerInput(image, shown) {
                    detectTransformGestures { centroid, drag, zoom, _ ->
                        val room = Offset(size.width.toFloat(), size.height.toFloat())
                        val fit = minOf(room.x / mapW, room.y / mapH)
                        val scale = scaleIn(fit)
                        val s0 = scale ?: fit
                        if (!areaCanZoom(fit, gbaPx)) return@detectTransformGestures
                        val s1 = areaPinch(s0 * zoom, fit, gbaPx)
                            ?: run { AreaMapChoice.zoom = null; pan = Offset.Zero; return@detectTransformGestures }
                        val f = focus() ?: Offset(mapW / 2f, mapH / 2f)
                        // Where the map's corner is now, then zoomed about the fingers and moved with them.
                        val left0 = areaPlace(mapW * s0, room.x, f.x * s0, if (scale == null) 0f else pan.x, fitted = scale == null)
                        val top0 = areaPlace(mapH * s0, room.y, f.y * s0, if (scale == null) 0f else pan.y, fitted = scale == null)
                        val left1 = centroid.x - (centroid.x - left0) * (s1 / s0) + drag.x
                        val top1 = centroid.y - (centroid.y - top0) * (s1 / s0) + drag.y
                        AreaMapChoice.zoom = s1 / gbaPx
                        // Kept as an offset from centring on the focus (so the view follows the player), within the map.
                        pan = Offset(
                            areaPan(mapW * s1, room.x, f.x * s1, left1),
                            areaPan(mapH * s1, room.y, f.y * s1, top1),
                        )
                    }
                },
            ) {
                val fit = minOf(size.width / mapW, size.height / mapH)
                // Fitted: centred. Zoomed: the player (or the floor's middle) in the middle and the drag, the map kept on screen.
                val place = areaPlacement(Offset(size.width, size.height), mapW, mapH, scaleIn(fit), pan, focus())
                val s = place.s
                val left = place.left
                val top = place.top
                val w = mapW * s
                val h = mapH * s
                drawImage(
                    image, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
                    filterQuality = FilterQuality.None,
                )
                val markerPx = maxOf(s, gbaPx)
                for (m in markers) {
                    val mx = left + ((m.x + floor.originX) * 16 + 8) * s
                    val my = top + ((m.y + floor.originY) * 16 + 8) * s
                    drawMarker(m.kind, mx, my, markerPx, AreaMarkers.collected(m, snapshot.progress))
                }
                if (onFloor) {
                    val p = playerPx()
                    // The arrow is smaller than a head: half as big again, still whole screen pixels.
                    val least = if (headImage != null) gbaPx else round(gbaPx * 1.5f)
                    drawHead(headImage, left + p.x * s, top + p.y * s, maxOf(s, least), snapshot.facingDirection)
                }
            }
        }
        // A button per floor: the one shown red, the player's with their pin. Big enough to hit: the buttons share the
        // row (up to [FLOOR_MAX_W] each, centred) when they fit at [FLOOR_MIN_W] GBA pixels, else keep that width and
        // the row scrolls (Silph Co.'s 11).
        if (area.floors.size > 1) {
            val chipM = rememberGbaTextMetrics()
            val scroll = rememberScrollState()
            // The shown floor in view (stepping floors, or the player taking the stairs to one off the edge).
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val gap = u * 3
                val n = area.floors.size
                val chipW = ((maxWidth - gap * (n - 1)) / n).coerceIn(u * FLOOR_MIN_W, u * FLOOR_MAX_W)
                val stepPx = with(LocalDensity.current) { (chipW + gap).roundToPx() }
                val viewPx = constraints.maxWidth
                LaunchedEffect(shown, stepPx) {
                    scroll.animateScrollTo((stepPx * shown - (viewPx - stepPx) / 2).coerceAtLeast(0))
                }
                Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    area.floors.forEachIndexed { i, f ->
                        OptionButton(
                            f.label, chipM, onClick = { shown = i }, emphasis = i == shown,
                            modifier = Modifier.width(chipW).heightIn(min = u * FLOOR_MIN_H),
                            pixelIcon = if (f.id == here) PixelIcons.pin else null, sidePadding = 4,
                        )
                    }
                }
            }
        }
    }
}

/** How far two fingers zoom an AREA map: this many times the game's own size. */
private const val MAX_ZOOM = 4f

/** Whether a map [fit] screen pixels a map pixel when fitted leaves a pinch any room: a small map on a big screen is
 * past [MAX_ZOOM] already ([gbaPx]: the game's own size). A pinch there does nothing, the other maps' zoom kept. */
internal fun areaCanZoom(fit: Float, gbaPx: Float): Boolean = fit < gbaPx * MAX_ZOOM

/** The scale a pinch to [wanted] ends at on a map that can zoom ([areaCanZoom]); null = back to fitted. */
internal fun areaPinch(wanted: Float, fit: Float, gbaPx: Float): Float? =
    if (wanted <= fit) null else minOf(wanted, gbaPx * MAX_ZOOM)

/** Where a map [len] long starts in [room]: centred when it fits (or [fitted]), else [focus] in the middle moved by
 * [pan], kept covering the room. */
private fun areaPlace(len: Float, room: Float, focus: Float, pan: Float, fitted: Boolean): Float =
    if (fitted || len <= room) (room - len) / 2 else (room / 2 - focus + pan).coerceIn(room - len, 0f)

/** The pan that puts a map [len] long at [start] (within what [areaPlace] allows). */
private fun areaPan(len: Float, room: Float, focus: Float, start: Float): Float =
    if (len <= room) 0f else start.coerceIn(room - len, 0f) - (room / 2 - focus)

/** A floor button's width (least, most) and least height in GBA pixels: a thumb's width on the Thor's bottom screen. */
private const val FLOOR_MIN_W = 40
private const val FLOOR_MAX_W = 72
private const val FLOOR_MIN_H = 26

private val ballMarkerPalette by lazy { mapOf('K' to Color(0xFF181818), 'F' to markerColor(AreaMarkers.Kind.BALL), 'H' to Color.White) }
private val hiddenMarkerPalette by lazy { mapOf('K' to Color(0xFF181818), 'F' to markerColor(AreaMarkers.Kind.HIDDEN), 'H' to Color.White) }

/** A marker of [kind] centred on (cx, cy), [px] screen pixels a pixel of its art; dim once [taken]. */
private fun DrawScope.drawMarker(kind: AreaMarkers.Kind, cx: Float, cy: Float, px: Float, taken: Boolean) {
    val art = if (kind == AreaMarkers.Kind.BALL) PixelIcons.itemBall else PixelIcons.hiddenItem
    val palette = if (kind == AreaMarkers.Kind.BALL) ballMarkerPalette else hiddenMarkerPalette
    if (modernView) {
        with(ModernArt) { marker(kind != AreaMarkers.Kind.BALL, cx, cy, px * 3.2f, markerColor(kind), Color(0xFF181818), if (taken) MARKER_TAKEN_ALPHA else 1f) }
        return
    }
    val cell = kotlin.math.floor(px).coerceAtLeast(1f)
    val left = kotlin.math.floor(cx - art.maxOf { it.length } * cell / 2f)
    val top = kotlin.math.floor(cy - art.size * cell / 2f)
    val alpha = if (taken) MARKER_TAKEN_ALPHA else 1f
    val img = pixelArtBitmap(art, palette)
    if (img != null) {
        drawImage(
            img,
            dstOffset = IntOffset(left.toInt(), top.toInt()),
            dstSize = IntSize((img.width * cell).toInt(), (img.height * cell).toInt()),
            alpha = alpha,
            filterQuality = FilterQuality.None,
        )
        return
    }
    art.forEachIndexed { row, bits ->
        bits.forEachIndexed { col, c ->
            palette[c]?.let { drawRect(it, Offset(left + col * cell, top + row * cell), Size(cell, cell), alpha = alpha) }
        }
    }
}

/** How dim a marker is once the save has taken what it marks. */
private const val MARKER_TAKEN_ALPHA = 0.35f

/** The player's region-map head centred on (cx, cy), [px] screen pixels a head pixel; no head = an arrow
 * pointing the way they face ([PlayerArrow]). */
private fun DrawScope.drawHead(head: ImageBitmap?, cx: Float, cy: Float, px: Float, facing: String) {
    if (head != null) {
        val w = head.width * px
        val h = head.height * px
        drawImage(
            head, dstOffset = IntOffset((cx - w / 2).toInt(), (cy - h / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
            filterQuality = FilterQuality.None,
        )
    } else {
        drawPlayerArrow(facing, cx, cy, px)
    }
}

/**
 * The HUD minimap's AREA map: [mapW] x [mapH] GBA pixels of the player's floor around them, a quarter size (a metatile
 * 4 pixels, [AreaMaps.miniImage]: about three screens of room around the player, the whole of most floors), their head
 * in the middle.
 */
@Composable
internal fun HudAreaMap(snapshot: SnapshotView, mapW: Int, mapH: Int, u: Dp, modifier: Modifier = Modifier) {
    val id = AreaMap.MapId(snapshot.mapGroup, snapshot.mapNum)
    val image by produceState(AreaMaps.cachedMiniImage(id)?.imageBitmap(), id) {
        value = withContext(Dispatchers.IO) { runCatching { AreaMaps.miniImage(id)?.imageBitmap() }.getOrNull() }
    }
    val img = image ?: return
    // A town's or route's picture has its neighbours round it ([AreaMap.Floor.originX]).
    val floor = AreaMaps.cachedArea(id)?.floors?.firstOrNull { it.id == id }
    val ox = floor?.originX ?: 0
    val oy = floor?.originY ?: 0
    val markers = rememberAreaMarkers(id)
    val style = MapLabelStyle.of(snapshot.game)
    val head = regionMapBitmap(playerHeadAsset(snapshot, style))
    val headImage = remember(head) { head }
    val tile = rememberGlidingTile(snapshot.mapGroup, snapshot.mapNum, snapshot.x, snapshot.y)
    // Quantize to whole map pixels here so sub-pixel glide frames that land on the same pixel skip redraws.
    val mapPixel = remember(tile, ox, oy) {
        derivedStateOf {
            val at = tile.value
            val cell = AreaMaps.MINI_SCALE
            IntOffset(
                round((at.x + ox) * cell + cell / 2f).toInt(),
                round((at.y + oy) * cell + cell / 2f).toInt(),
            )
        }
    }
    Box(modifier.size(u * mapW, u * mapH).clip(PixelRoundedShape(u * 2)).background(Color.Black)) {
        Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
            // A map pixel a GBA pixel, at whole screen pixels like the region minimap.
            val s = u.toPx()
            val w = img.width * s
            val h = img.height * s
            val cell = AreaMaps.MINI_SCALE
            // The gliding tile, kept to whole map pixels like the map under it.
            val mp = mapPixel.value
            val px = mp.x * s
            val py = mp.y * s
            fun place(len: Float, room: Float, focus: Float) =
                if (len <= room) (room - len) / 2 else (room / 2 - focus).coerceIn(room - len, 0f)
            // Whole GBA pixels, so the map's pixels stay even.
            val left = (place(w, size.width, px) / s).toInt() * s
            val top = (place(h, size.height, py) / s).toInt() * s
            drawImage(img, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.None)
            // A dot of the marker's colour in a dark ring, on the tile's middle; dim once taken.
            for (m in markers) {
                val dx = left + ((m.x + ox) * cell + cell / 2f) * s
                val dy = top + ((m.y + oy) * cell + cell / 2f) * s
                val a = if (AreaMarkers.collected(m, snapshot.progress)) MARKER_TAKEN_ALPHA else 1f
                drawRect(Color(0xFF181818), Offset(dx - 2.5f * s, dy - 2.5f * s), Size(5 * s, 5 * s), alpha = a)
                drawRect(markerColor(m.kind), Offset(dx - 1.5f * s, dy - 1.5f * s), Size(3 * s, 3 * s), alpha = a)
            }
            drawHead(headImage, left + px, top + py, s, snapshot.facingDirection)
        }
    }
}
