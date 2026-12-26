package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.pokedaisy.app.companion.data.isN3ds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.pokedaisy.app.companion.HomeCard
import com.pokedaisy.app.companion.HomeTab
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TrainerCardInfo
import com.pokedaisy.app.companion.data.gameCase
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.spriteAsset
import com.pokedaisy.app.companion.i18n.groupedNumber
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.HomeLayouts.Form
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import kotlin.time.Clock

/**
 * The HOME tab (docs/plans/companion-home.md): the player's [cards] where [HomeLayouts] puts them for this screen, the
 * [shortcuts] (tabs and QUICK MENU actions, [HomeTab]) along the bottom with EDIT at their end. A party slot opens that Pokémon's summary ([onOpenMon]), a card or a shortcut
 * its tab ([onOpenTab]). Along the top, a status bar like the game screen's: [gameName], money, the clock and the battery -
 * left out while STATUS BAR shows the same one over the companion ([statusBarShown]). Built from the menus' own pieces:
 * SUMMARY MINT's windows and cells, MODERN's through them.
 */
@Composable
internal fun HomeScreen(
    snapshot: SnapshotView,
    cards: List<HomeCard>,
    shortcuts: List<String>,
    trainerCard: TrainerCardInfo?,
    statusBarShown: Boolean,
    /** The game's name, the status bar's first word (the Library's). */
    gameName: String,
    onOpenMon: (Int) -> Unit,
    onOpenTab: (String) -> Unit,
    /** Where TRAINER goes: CARD where the game has it, else DEX; null = TRAINER opens nothing. */
    trainerTab: String?,
    /** The QUICK MENU's actions, for the shortcuts that are one; null = they're drawn only (CUSTOMIZE's preview). */
    actions: HomeActions? = null,
    /** EDIT: SETTINGS > HOME TAB; null = no button. */
    onEdit: (() -> Unit)? = null,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = m.u
    val mm = rememberMiniMap(snapshot)
    // A 3DS game: its Town Map from the cart (the 3DS session's spot), and no MAP tab to open.
    val xyMap = if (snapshot.game.isN3ds) XyMapNow.spot else null
    val money = snapshot.money ?: trainerCard?.money
    // What the game has something for: a card with nothing to show isn't drawn (and its room goes to the others).
    val shown = cards.filter { c ->
        when (c) {
            HomeCard.PARTY -> true
            HomeCard.MAP -> xyMap != null || mm.drawn || snapshot.location.mapSecName.isNotEmpty()
            HomeCard.TRAINER -> trainerCard != null || snapshot.pokedex != null || snapshot.trainer != null
        }
    }
    Column(modifier.testTag("home")) {
    // The status bar: where you are only when the MAP card doesn't say it.
    if (!statusBarShown) {
        val place = snapshot.location.mapSecName.takeIf { HomeCard.MAP !in shown && it.isNotEmpty() }?.let { gameCase(placeText(it)) }
        // A one-screen window with no room beside it: its X ends this bar, not over the clock.
        Box(Modifier.padding(bottom = u * HomeLayouts.GAP)) { WithTopBarClose { HomeStatusBar(gameName, place, money, it) } }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val short = LocalShortCompanion.current
        val text = HomeLayouts.Text(line = m.lineHeight / u, small = small.lineHeight / u)
        val w = maxWidth / u
        val h = maxHeight / u
        val picture = mm.drawn
        val edit = onEdit != null
        val layout = remember(w, h, short, shown, shortcuts.size, text, picture, edit) {
            HomeLayouts.layout(w, h, short, shown, shortcuts.size, text, picture, edit)
        }
        fun Modifier.at(b: HomeLayouts.Box) = offset(u * b.x, u * b.y).size(u * b.w, u * b.h)
        layout.party?.let { b ->
            HomeParty(snapshot.party, small, Modifier.at(b), onOpenMon)
        }
        layout.map?.let { b -> HomeMap(snapshot, mm, xyMap, b, small, Modifier.at(b), { onOpenTab("MAP") }) }
        for (p in layout.cards) {
            val open = when (p.card) {
                HomeCard.TRAINER -> trainerTab
                HomeCard.MAP -> "MAP"
                else -> null
            }
            HomeSmallCard(p, Modifier.at(p.box), open?.let { { onOpenTab(it) } }) {
                when (p.card) {
                    HomeCard.TRAINER -> TrainerCardContent(p.form, trainerCard, snapshot, small)
                    // No map picture for the game: where you are, on one line.
                    HomeCard.MAP -> PlaceLine(placeText(snapshot.location.mapSecName), small)
                    else -> {}
                }
            }
        }
        layout.shortcuts?.let { b -> HomeShortcuts(shortcuts, layout, snapshot, actions, small, Modifier.at(b), onOpenTab) }
        layout.edit?.let { b -> HomeEditTile(layout.shortcutLabels, small, Modifier.at(b)) { onEdit?.invoke() } }
    }
    }
    actions?.let { HomeActionAsk(it, snapshot) }
}

/** A focusable, clickable window: the ring the D-pad shows on it, its click. */
@Composable
private fun Modifier.homeClickable(u: Dp, onClick: (() -> Unit)?): Modifier {
    if (onClick == null) return this
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    return gbaFocusRing(focused, PixelRoundedShape(u * 2)).soundClickable(interactionSource = interaction, indication = null, onClick = onClick)
}

// ---- PARTY --------------------------------------------------------------------------------------

/**
 * The six in one window, one to a row whatever the size (the user's call, 2026-12-17). The rows run out to the frame, in
 * the cells' two colours by turn; what each tells goes by its size ([HomeLayouts.rowForm]). VIEW MODERN: a card each, a gap
 * between them (the user's call, 2026-12-17: two near whites in one window ran together).
 */
@Composable
private fun HomeParty(party: List<MonView>, small: GbaTextMetrics, modifier: Modifier, onOpen: (Int) -> Unit) {
    val u = small.u
    val line = OptionColors.cells?.line ?: OptionColors.divider
    val a = OptionColors.cells?.a ?: OptionColors.listFill
    val b = OptionColors.cells?.b ?: OptionColors.well
    val held = party.any { it.heldItemId != 0 && !it.isEgg }
    val hp = party.filter { !it.isEgg }.map { "${it.hp}/${it.maxHp}" }.maxByOrNull { it.length }.orEmpty()
    if (modernView) {
        val look = optionLook
        val gap = u * 2
        Column(
            modifier.drawBehind {
                // All six behind the icons, as below.
                val px = u.toPx()
                val h = (size.height - 5 * gap.toPx()) / 6
                for (i in 0 until 6) {
                    val y0 = kotlin.math.round(i * (h + gap.toPx()))
                    inset(0f, y0, 0f, size.height - y0 - kotlin.math.round(h)) {
                        if (i < party.size) drawLayeredBox(look.listLayers.inPx(px), look.listFill, radius = 2 * px)
                        // An empty place: the shape alone, faint on the page.
                        else drawPixelRoundRect(look.listFill.copy(alpha = 0.45f), radius = 2 * px)
                    }
                }
            },
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            for (i in 0 until 6) {
                val mon = party.getOrNull(i)
                val row = Modifier.fillMaxWidth().weight(1f).testTag("home-slot-$i")
                if (mon == null) Box(row) else HomeRow(mon, hp, held, small, row.focusStart(i == 0), HomeLayouts.PARTY_FRAME) { onOpen(i) }
            }
        }
        return
    }
    // (The frame alone: the window's own padding is the rows'.)
    OptionListWindow(small, modifier, margin = -2) {
        val edge = LocalWindowInset.current
        Column(Modifier.fillMaxSize().drawBehind {
            // Behind every row at once, so an icon taller than its row isn't cut by the next one's.
            val side = edge?.side ?: 0f
            val top = edge?.top ?: 0f
            val r = edge?.radius ?: 0f
            val lw = kotlin.math.floor(u.toPx()).coerceAtLeast(1f).let { if (modernView) 1.dp.toPx() else it }
            for (i in 0 until 6) {
                val y0 = if (i == 0) -top else kotlin.math.round(size.height * i / 6)
                val y1 = if (i == 5) size.height + top else kotlin.math.round(size.height * (i + 1) / 6)
                drawPixelCornersRect(
                    if (i % 2 == 0) a else b, if (i == 0) r else 0f, if (i == 0) r else 0f, if (i == 5) r else 0f, if (i == 5) r else 0f,
                    Offset(-side, y0), Size(size.width + 2 * side, y1 - y0), step = u.toPx(),
                )
                if (i > 0) drawRect(line, Offset(-side, y0), Size(size.width + 2 * side, lw), alpha = if (modernView) 0.6f else 1f)
            }
        }) {
            for (i in 0 until 6) {
                val mon = party.getOrNull(i)
                val row = Modifier.fillMaxWidth().weight(1f).testTag("home-slot-$i")
                if (mon == null) Box(row) else HomeRow(mon, hp, held, small, row.focusStart(i == 0)) { onOpen(i) }
            }
        }
    }
}

/** One of the six: [widestHp] keeps every row's HP bar as long as the others', [held] = someone in the party holds an item
 * (so its place is kept in every row). */
@Composable
private fun HomeRow(mon: MonView, widestHp: String, held: Boolean, small: GbaTextMetrics, modifier: Modifier, /** More room at both ends, GBA pixels. */ pad: Float = 0f, onOpen: () -> Unit) {
    val u = small.u
    val density = LocalDensity.current
    val pictures = LocalPokemonPictures.current != null && !mon.isEgg
    BoxWithConstraints(modifier.homeClickable(u, onOpen).padding(horizontal = u * (HomeLayouts.ROW_PAD + pad))) {
        val h = maxHeight / u
        val w = maxWidth / u
        val form = HomeLayouts.rowForm(w + 2 * HomeLayouts.ROW_PAD, h, HomeLayouts.Text(small.lineHeight / u, small.lineHeight / u))
        // POKéMON PICTURES: the front picture as big as the row leaves room for (whole screen pixels a picture pixel, its
        // 56-pixel box), never smaller than the icon; at the icon's size it was a speck.
        val picture = if (!pictures) u * HomeLayouts.ICON else with(density) {
            val k = kotlin.math.floor(minOf(maxHeight.toPx(), maxWidth.toPx() * 0.3f) / 56f).toInt()
            if (k < 1) u * HomeLayouts.ICON else maxOf(u * HomeLayouts.ICON, (56 * k).toDp())
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            SlotIcon(mon, picture, u, marker = form == HomeLayouts.Row.SLIM)
            Spacer(Modifier.width(u * 4))
            if (mon.isEgg) {
                RowName(mon, small, Modifier.weight(1f))
                return@Row
            }
            when (form) {
                HomeLayouts.Row.THREE -> Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 2)) {
                    NameLine(mon, small)
                    HomeHpBar(mon, u * 6, Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (mon.heldItemId != 0) {
                            HeldIcon(mon.heldItemId, u * 16)
                            Spacer(Modifier.width(u * 2))
                            GbaText(gameCase(itemName(mon.heldItemId)), OptionColors.muted, OptionColors.labelShadow, small, modifier = Modifier.weight(1f).narrowToFit(small, start = true))
                            Spacer(Modifier.width(u * 4))
                        } else Spacer(Modifier.weight(1f))
                        HpNumbers(mon, null, small)
                    }
                }
                HomeLayouts.Row.TWO -> {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * if (h > 2 * (small.lineHeight / u) + 4) 2 else 0)) {
                        NameLine(mon, small)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            HomeHpBar(mon, u * 5, Modifier.weight(1f))
                            Spacer(Modifier.width(u * 5))
                            HpNumbers(mon, widestHp, small)
                        }
                    }
                    if (held) {
                        Spacer(Modifier.width(u * 4))
                        HeldIcon(mon.heldItemId, u * 16)
                    }
                }
                HomeLayouts.Row.LINE -> {
                    Box(Modifier.weight(1f)) { NameLine(mon, small) }
                    Spacer(Modifier.width(u * 6))
                    HomeHpBar(mon, u * 5, Modifier.weight(0.7f))
                    Spacer(Modifier.width(u * 5))
                    HpNumbers(mon, widestHp, small)
                    if (held) {
                        Spacer(Modifier.width(u * 4))
                        HeldIcon(mon.heldItemId, u * 16)
                    }
                }
                HomeLayouts.Row.SLIM -> Column(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RowName(mon, small, Modifier.weight(1f))
                        val status = mon.hp == 0 || mon.status.isNotEmpty()
                        RowStatus(mon, small, low = true)
                        // The level goes first, where it and the status would squeeze the name.
                        if (w >= (if (status) SLIM_BOTH else SLIM_LEVEL)) {
                            Spacer(Modifier.width(u * 4))
                            GbaText(tr("Lv{0}", mon.level), OptionColors.value, OptionColors.valueShadow, small)
                        }
                        // Then, beside a status, the most HP (the bar tells it), and a fainted one's 0.
                        if (!status || w >= SLIM_LEVEL) {
                            Spacer(Modifier.width(u * 4))
                            HpNumbers(mon, null, small)
                        } else if (mon.hp > 0) {
                            Spacer(Modifier.width(u * 4))
                            GbaText(mon.hp.toString(), OptionColors.label, OptionColors.labelShadow, small)
                        }
                    }
                    HomeHpBar(mon, u * 3, Modifier.fillMaxWidth(), thin = true)
                }
            }
        }
    }
}

/** A [HomeLayouts.Row.SLIM] row this wide (inside) has room for the level; and for it beside a status. */
private const val SLIM_LEVEL = 150f
private const val SLIM_BOTH = 180f

/** The name and its gender, then the status and the level at the end. */
@Composable
private fun NameLine(mon: MonView, small: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            RowName(mon, small, Modifier.weight(1f, fill = false))
            GenderMark(mon.genderSymbol, small, Modifier.padding(start = small.u * 3))
        }
        RowStatus(mon, small)
        Spacer(Modifier.width(small.u * 4))
        GbaText(tr("Lv{0}", mon.level), OptionColors.value, OptionColors.valueShadow, small)
    }
}

@Composable
private fun RowName(mon: MonView, small: GbaTextMetrics, modifier: Modifier) {
    GbaText(mon.shownName, OptionColors.label, OptionColors.labelShadow, small, bold = modernView, modifier = modifier.narrowToFit(small, start = true))
}

/** PSN, FNT... in its colour; nothing while it's well. */
@Composable
private fun RowStatus(mon: MonView, small: GbaTextMetrics, low: Boolean = false) {
    val status = mon.partyAilment
    if (status.isEmpty()) return
    val tag = rememberGbaTextMetrics(0.75f)
    Spacer(Modifier.width(small.u * 4))
    if (modernView) ModernStatusChip(status, tag) else HudStatusChip(status, small.u, tag, low = low)
}

/** "84/137", at the end of [widest]'s width, so the bars beside them are all as long. */
@Composable
private fun HpNumbers(mon: MonView, widest: String?, small: GbaTextMetrics) {
    Box(contentAlignment = Alignment.CenterEnd) {
        if (widest != null) GbaText(widest, Color.Transparent, Color.Transparent, small)
        GbaText("${mon.hp}/${mon.maxHp}", OptionColors.label, OptionColors.labelShadow, small)
    }
}

@Composable
private fun HomeHpBar(mon: MonView, height: Dp, modifier: Modifier, thin: Boolean = false) {
    if (modernView) ModernHpBar(mon.hp, mon.maxHp, modifier.height(height))
    else HudHpBar(mon.hp, mon.maxHp, modifier.height(height), thin)
}

/** The held item's picture; its place alone with none. */
@Composable
private fun HeldIcon(itemId: Int, size: Dp) {
    Box(Modifier.size(size)) { if (itemId != 0) ItemIcon(spriteAsset("items", itemId), size) }
}

/** The party icon (a fainted one faded), its 32 x 32 frame's width kept (the sprite fills it), its height free to spill
 * past a low row, like the game's. [marker]: the party menu's held-item mark on it, where the row has no room for the item. */
@Composable
private fun SlotIcon(mon: MonView, icon: Dp, u: Dp, marker: Boolean) {
    // A front picture (POKéMON PICTURES) fills its square itself: the icon's wider frame only took the HP bar's room.
    val width = if (LocalPokemonPictures.current != null && !mon.isEgg) icon else icon * 32 / 24
    val px = with(LocalDensity.current) { u.roundToPx() }
    Box(Modifier.size(width, icon), contentAlignment = Alignment.Center) {
        Box(Modifier.wrapContentSize(unbounded = true)) {
            HudMonIcon(mon, icon, u, tag = false)
            if (marker && mon.heldItemId != 0 && !mon.isEgg) Box(Modifier.size(icon)) { HeldItemMarker(mon.heldItemId, px, 15f * px, 15f * px) }
        }
    }
}

/** MAP with no picture for the game: a pin and the place's name. */
@Composable
private fun PlaceLine(name: String, small: GbaTextMetrics) {
    val cell = small.lineHeight / 16
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PixelArt(MAP_PIN, mapOf('o' to OptionColors.value, 's' to OptionColors.valueShadow), Modifier.size(cell * MAP_PIN[0].length, cell * MAP_PIN.size))
        Spacer(Modifier.width(cell * 3))
        GbaText(gameCase(name).uppercase().replace('É', 'é'), OptionColors.label, OptionColors.labelShadow, small, modifier = Modifier.weight(1f).narrowToFit(small, start = true))
    }
}

// ---- MAP ----------------------------------------------------------------------------------------

/** The minimap filling [box] (GBA pixels), the place's name under it; no map = the name alone. */
@Composable
private fun HomeMap(snapshot: SnapshotView, mm: MiniMap, xyMap: XyMapSpot?, box: HomeLayouts.Box, small: GbaTextMetrics, modifier: Modifier, onOpen: (() -> Unit)?) {
    val u = small.u
    val name = placeText(snapshot.location.mapSecName)
    OptionListWindow(small, modifier.homeClickable(u, onOpen).testTag("home-map")) {
        // (VIEW MODERN's frame is a hairline: the same room round the map as in RETRO.)
        Column(Modifier.fillMaxSize().padding(vertical = if (modernView) u * 3 else 0.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val nameH = if (name.isNotEmpty()) small.lineHeight / u + 2f else 0f
            val mapW = (box.w - 2 * HomeLayouts.FRAME).toInt()
            val mapH = (box.h - 2 * HomeLayouts.FRAME - nameH).toInt()
            if (xyMap != null && mapW > 8 && mapH > 8) {
                XyMapWindow(xyMap, Modifier.size(u * mapW, u * mapH).clip(PixelRoundedShape(u * 2)))
                Spacer(Modifier.height(u * 2))
            } else if (mm.drawn && mapW > 8 && mapH > 8) {
                MiniMapPicture(snapshot, mm, mapW, mapH, u, wholeIfFits = true, expandMark = false)
                Spacer(Modifier.height(u * 2))
            }
            if (name.isNotEmpty()) {
                GbaText(
                    gameCase(name).uppercase().replace('É', 'é'), OptionColors.label, OptionColors.labelShadow, small,
                    modifier = Modifier.fillMaxWidth().narrowToFit(small),
                )
            }
        }
    }
}

// ---- Small cards --------------------------------------------------------------------------------

@Composable
private fun HomeSmallCard(p: HomeLayouts.Placed, modifier: Modifier, onOpen: (() -> Unit)?, content: @Composable () -> Unit) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    // A LINE sits closer to its frame: one line of text in the smallest window.
    val line = p.form == Form.LINE
    OptionListWindow(small, modifier.homeClickable(u, onOpen).testTag("home-${p.card.id}"), margin = if (line) -1 else 0) {
        // VIEW MODERN's frame is a hairline: more room inside, so the text sits as far from it as in RETRO.
        Box(Modifier.fillMaxSize().padding(horizontal = u * (HomeLayouts.PAD_X + if (modernView) 3f else 0f), vertical = u * if (line) 0f else HomeLayouts.PAD_Y + if (modernView) 2f else 0f),
            contentAlignment = if (line) Alignment.CenterStart else Alignment.TopStart) { content() }
    }
}

/** A heading in the card's corner: the values' colour, like a settings group's title. */
@Composable
private fun CardHeading(text: String, small: GbaTextMetrics) = KeepCaps {
    GbaText(text, OptionColors.value, OptionColors.valueShadow, small, modifier = Modifier.narrowToFit(small))
}

@Composable
private fun LabelValue(label: String, value: String, small: GbaTextMetrics, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GbaText(label, OptionColors.label, OptionColors.labelShadow, small, modifier = Modifier.weight(1f).narrowToFit(small, start = true))
        GbaText(value, OptionColors.label, OptionColors.labelShadow, small)
    }
}

/** TRAINER: its heading and the play time, the badges, the POKéDEX's count. A LINE: the badges and the play time. */
@Composable
private fun TrainerCardContent(form: Form, card: TrainerCardInfo?, snapshot: SnapshotView, small: GbaTextMetrics) {
    val u = small.u
    // A game with no card of its own to draw (a 3DS game) brings the same facts as a TrainerGlance.
    val glance = snapshot.trainer
    val time = card?.let { "${it.hours}:${it.minutes.toString().padStart(2, '0')}" }
        ?: glance?.let { "${it.hours}:${it.minutes.toString().padStart(2, '0')}" }
    val badges = card?.badges ?: glance?.badges
    val dexLine = snapshot.pokedex?.let { "${it.caught.size} / ${it.seen.size}" }
        ?: glance?.dexCaught?.let { c -> glance.dexSeen?.let { "$c / $it" } ?: "$c" }
    if (form == Form.LINE) {
        // A game with no trainer card (the DS games): the line is the POKéDEX's count, not an empty frame.
        if (badges == null && time == null && dexLine != null) {
            LabelValue(tr("POKéDEX"), dexLine, small)
            return
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 6)) {
            badges?.let { BadgePips(it, small, Modifier.weight(1f).height(u * 6)) } ?: Spacer(Modifier.weight(1f))
            time?.let { GbaText(it, OptionColors.label, OptionColors.labelShadow, small) }
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(u * 2)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { CardHeading(tr("TRAINER"), small) }
            time?.let { GbaText(it, OptionColors.label, OptionColors.labelShadow, small) }
        }
        Spacer(Modifier.height(u))
        Box(Modifier.fillMaxWidth().height(small.lineHeight), contentAlignment = Alignment.CenterStart) {
            if (badges != null) BadgePips(badges, small, Modifier.fillMaxWidth().height(u * 7))
        }
        dexLine?.let { LabelValue(tr("POKéDEX"), it, small) }
    }
}

/** The badges as pips, got ones gold: 8, or 16 when the game has two regions' (a bit past the eighth is set). */
@Composable
internal fun BadgePips(bits: Int, small: GbaTextMetrics, modifier: Modifier) {
    val count = if (bits ushr 8 != 0) 16 else 8
    val got = OptionColors.favorite
    val empty = OptionColors.divider
    val u = small.u
    Canvas(modifier) {
        val px = u.toPx()
        val d = minOf(size.height, (size.width - (count - 1) * px) / count).coerceAtLeast(px)
        val gap = ((size.width - count * d) / (count - 1)).coerceIn(px, d)
        for (i in 0 until count) {
            val on = bits shr i and 1 == 1
            drawPixelRoundRect(if (on) got else empty, Offset(i * (d + gap), (size.height - d) / 2f), Size(d, d), radius = d / 2f, step = px)
        }
    }
}

/**
 * HOME's status bar, the game screen's ([GameStatusBar]): the game's name, where you are (when the MAP card isn't showing
 * it), money, the clock and the battery. The clock is read again once a second ([rememberSteps]).
 */
@Composable
private fun HomeStatusBar(gameName: String, location: String?, money: Long?, modifier: Modifier = Modifier) {
    val time by produceState(deviceTime()) {
        while (true) {
            delay(1000)
            value = deviceTime()
        }
    }
    GameStatusBar(gameName, location, money, time, modifier.testTag("home-status"), filled = true)
}

private fun deviceTime(): String {
    val now = Clock.System.now().toEpochMilliseconds()
    return DeviceDates.current?.shortTime(now) ?: ""
}
