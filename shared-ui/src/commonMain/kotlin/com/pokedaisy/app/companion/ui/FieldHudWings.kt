package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.DeviceBattery
import com.pokedaisy.app.companion.FieldHudPart
import com.pokedaisy.app.companion.data.LevelCap
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.gameCase
import com.pokedaisy.app.companion.data.spriteAsset
import com.pokedaisy.app.companion.i18n.groupedNumber
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Clock

/**
 * HUD > LAYOUT > WINGS: where the game goes so the wings have room (the stage asks it: GameViewportView on Android). The
 * game keeps its own shape at [GAME_SHARE] of the height, centred, which on a 16:9 screen leaves wings about a sixth of the
 * width each side and a bar a tenth of the height above and below (the desktop host's WING ROOM AUTO, which keeps WINGS FIRST
 * while the game still fills 80% of the height). A narrower screen shrinks the game further to keep [minWing] beside it, down
 * to [MIN_SHARE] of the height; below that there's no room, null, and the HUD goes on as RAILS over the plain game.
 */
object WingsRoom {
    const val GAME_SHARE = 0.8f
    const val MIN_SHARE = 0.6f

    /** A side wing's least width in the HUD's GBA pixels (before its 12.5%): the party's cards, a name and an HP bar. */
    const val MIN_WING_GBA = 72

    /** The game's picture in a [w] x [h] area for a game of [aspect] (width / height), or null when the wings won't fit. */
    fun gameRect(w: Int, h: Int, aspect: Float, minWing: Int): IntRect? {
        if (w <= 0 || h <= 0 || aspect <= 0f || w <= h) return null
        var gh = h * GAME_SHARE
        var gw = gh * aspect
        if (w - gw < 2f * minWing) {
            gw = (w - 2f * minWing)
            gh = gw / aspect
        }
        if (gh < h * MIN_SHARE || gw <= 0f) return null
        val iw = gw.roundToInt()
        val ih = gh.roundToInt()
        val x = (w - iw) / 2
        val y = (h - ih) / 2
        return IntRect(x, y, x + iw, y + ih)
    }

    /** [MIN_WING_GBA] in screen pixels at a HUD GBA pixel of [k] screen pixels (FieldHud's SIZE step included). */
    fun minWingPx(k: Int): Int = (MIN_WING_GBA * k * 1.125f).roundToInt()

    /** The height a wing keeps for itself between the touch controls' rows (HUD GBA pixels, before its 12.5%): a one-line
     * card for each of the party, the right wing's small map over its buttons. */
    const val MIN_ROOM_GBA = 110

    /** [MIN_ROOM_GBA] in screen pixels at a HUD GBA pixel of [k] screen pixels. */
    fun minRoomPx(k: Int): Float = MIN_ROOM_GBA * k * 1.125f

    /** How far past a touch button's drawing a wing keeps (px at [density]): a press reaches past it. */
    fun marginPx(density: Float): Float = 10f * density

    /**
     * The room a wing across the columns [l, r) of a [h] tall box keeps clear at its top and bottom (px) for the touch
     * controls' buttons over it ([buttons], their drawn boxes, the box's px): down to the lowest of those in its upper half,
     * up to the highest of those in its lower half, each [margin] further. Null when that leaves the wing less than
     * [minRoom]: then WINGS gives way to CORNERS ([fits]). The touch controls are over the wings and take every tap on
     * their buttons, so a HUD button left under one could never be pressed (a Discord report, 1.7.0-beta.3: BAG and
     * COMPANION under a DS game's Y and B on a phone).
     */
    fun clears(buttons: List<Rect>, l: Float, r: Float, h: Float, margin: Float, minRoom: Float): Pair<Float, Float>? {
        var top = 0f
        var bottom = 0f
        for (b in buttons) {
            if (b.right <= l || b.left >= r || b.bottom <= 0f || b.top >= h) continue
            if (b.center.y < h / 2) top = maxOf(top, b.bottom + margin)
            else bottom = maxOf(bottom, h - b.top + margin)
        }
        return (top to bottom).takeIf { h - top - bottom >= minRoom }
    }

    /** Both wings beside [game] in a [w] x [h] box have their room between the touch controls' rows ([clears]). */
    fun fits(buttons: List<Rect>, w: Float, h: Float, game: Rect, margin: Float, minRoom: Float): Boolean =
        clears(buttons, 0f, game.left, h, margin, minRoom) != null && clears(buttons, game.right, w, h, margin, minRoom) != null
}

/**
 * The WINGS layout ([com.pokedaisy.app.companion.FieldHudLayout.WINGS]) in the HUD's whole box, the game's picture [left] /
 * [top] / [right] / [bottom] from its edges (the HUD's own dp, before its scale): the party down the left wing, the map, this
 * area's wild kinds, the balls and buttons down the right one (the foe, you and your moves in a battle), a bar above the game
 * (where you are, the time, the next boss and the level cap) and one under it (this area's catches and the money; a battle's
 * foe, its best answer and how a ball would do).
 */
@Composable
internal fun WingsLayout(
    p: HudParts, left: Dp, top: Dp, right: Dp, bottom: Dp, clockText: ((Long) -> String)?,
    /** Each wing's room kept clear at its top and bottom for the touch controls' buttons over it ([WingsRoom.clears]). */
    leftClear: Pair<Dp, Dp> = 0.dp to 0.dp, rightClear: Pair<Dp, Dp> = 0.dp to 0.dp,
) {
    val u = p.m.u
    val battle = p.snapshot.inBattle
    Box(Modifier.fillMaxSize()) {
        WingParty(p, battle, Modifier.align(Alignment.TopStart).width(left).fillMaxHeight()
            .padding(top = leftClear.first, bottom = leftClear.second).padding(u * 3))
        Box(Modifier.align(Alignment.TopEnd).width(right).fillMaxHeight()
            .padding(top = rightClear.first, bottom = rightClear.second).padding(u * 3)) {
            if (battle) WingBattle(p) else WingField(p)
        }
        val barRoom = p.m.lineHeight + u * 6
        if (top >= barRoom) {
            WingBar(p, Modifier.align(Alignment.TopStart).padding(start = left + u * 3, end = right + u * 3).fillMaxWidth().height(top)) {
                topBarItems(p, clockText)
            }
        }
        if (bottom >= barRoom) {
            WingBar(p, Modifier.align(Alignment.BottomStart).padding(start = left + u * 3, end = right + u * 3).fillMaxWidth().height(bottom)) {
                if (battle) battleBarItems(p) else fieldBarItems(p)
            }
        }
    }
}

// ---- The bars -----------------------------------------------------------------------------------

/** A bar's facts spread across it, each cut short (never wrapped) when the bar is too narrow. */
@Composable
private fun WingBar(p: HudParts, modifier: Modifier, items: @Composable () -> List<WingFact>) {
    val u = p.m.u
    val facts = items().filter { it.text.isNotEmpty() }
    if (facts.isEmpty()) return
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().hudPanel(u).padding(horizontal = u * 6, vertical = u * 3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            facts.forEachIndexed { i, f ->
                if (i > 0) Spacer(Modifier.width(u * 8))
                // The last fact (the clock, the money, the catch hint) is measured first and kept whole; the others share
                // what's left and are the ones cut short.
                GbaText(f.text, if (f.accent) ink.accent else ink.text, if (f.accent) ink.accentShadow else ink.shadow, p.m,
                    modifier = if (i == facts.lastIndex) Modifier else Modifier.weight(1f, fill = false))
            }
        }
    }
}

private class WingFact(val text: String, val accent: Boolean = false)

@Composable
private fun topBarItems(p: HudParts, clockText: ((Long) -> String)?): List<WingFact> {
    val s = p.snapshot
    val place = placeText(s.location.mapSecName).takeIf { s.connected }.orEmpty()
    val time = rememberWingClock(clockText)
    val battery by DeviceBattery.status.collectAsState()
    val cap = rememberNextCap(s)
    return listOfNotNull(
        WingFact(gameCase(place).uppercase().replace('É', 'é'), accent = true).takeIf { place.isNotEmpty() },
        WingFact(listOfNotNull(time, battery?.let { "${it.percent}%" }).joinToString("  ")),
        cap?.let { WingFact(tr("NEXT BOSS") + " " + it.boss.uppercase()) },
        cap?.let { WingFact(tr("LEVEL CAP") + " " + tr("Lv{0}", it.level)) },
    )
}

@Composable
private fun fieldBarItems(p: HudParts): List<WingFact> {
    val s = p.snapshot
    val wild = p.wild.orEmpty().distinctBy { it.species }
    val dex = s.pokedex
    return listOfNotNull(
        WingFact(tr("HERE") + " ${wild.count { it.caught }}/${wild.size}").takeIf { wild.isNotEmpty() },
        dex?.let { WingFact(tr("CAUGHT") + " ${it.caught.size}  " + tr("SEEN") + " ${it.seen.size}") },
        s.money?.let { WingFact("$" + groupedNumber(it)) },
    )
}

@Composable
private fun battleBarItems(p: HudParts): List<WingFact> {
    val s = p.snapshot
    val foe = s.battleOpponent.firstOrNull() ?: return emptyList()
    val best = bestMove(s)
    return listOfNotNull(
        WingFact(tr("FOE") + " " + foe.name + " " + tr("Lv{0}", foe.level), accent = true),
        best?.let { (move, vs) -> WingFact(tr("BEST") + " " + move.name + " " + vs.label) },
        catchHint(s)?.let { WingFact(it) },
    )
}

/** The move out with the best verdict against the first foe, and that verdict. */
private fun bestMove(s: SnapshotView): Pair<com.pokedaisy.app.companion.data.MoveView, com.pokedaisy.app.companion.data.MoveVsFoe>? =
    s.battlePlayer.firstOrNull()?.moves
        ?.mapNotNull { m -> m.vs.firstOrNull()?.takeIf { m.power > 0 }?.let { m to it } }
        ?.maxByOrNull { it.second.pct }

/** A wild battle with one foe: whether a ball would do now (its HP down to half or less, or it sleeps or is frozen). */
private fun catchHint(s: SnapshotView): String? {
    if (s.isTrainerBattle != false || s.isDoubleBattle) return null
    val foe = s.battleOpponent.firstOrNull() ?: return null
    val weak = foe.maxHp > 0 && foe.hp * 2 <= foe.maxHp || foe.status == "SLP" || foe.status == "FRZ"
    return tr(if (weak) "CATCH: GOOD CHANCE" else "CATCH: WEAKEN IT FIRST")
}

/** The time, again at each minute: the host's format (12 / 24 hours), else hours and minutes. */
@Composable
private fun rememberWingClock(clockText: ((Long) -> String)?): String {
    val text = clockText ?: ::plainClock
    val time by produceState(text(Clock.System.now().toEpochMilliseconds()), text) {
        while (true) {
            val now = Clock.System.now().toEpochMilliseconds()
            value = text(now)
            delay(60_000L - now.mod(60_000L))
        }
    }
    return time
}

private fun plainClock(millis: Long): String {
    val t = kotlin.time.Instant.fromEpochMilliseconds(millis).toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}

/** NEXT BOSS and its level cap ([LevelCap.next]: the ROM's trainer table, read off the UI thread), every few seconds. */
@Composable
private fun rememberNextCap(s: SnapshotView): LevelCap.Cap? {
    val latest by rememberUpdatedState(s)
    val cap by produceState<LevelCap.Cap?>(null, s.game) {
        while (true) {
            value = withContext(Dispatchers.Default) { runCatching { LevelCap.next(latest) }.getOrNull() }
            delay(3_000)
        }
    }
    return cap
}

// ---- The party wing -----------------------------------------------------------------------------

/** PARTY: six places down the wing, each member's icon, name, level, HP bar and HP; an empty place a ball's outline. */
@Composable
private fun WingParty(p: HudParts, battle: Boolean, modifier: Modifier) {
    if (!p.style.shows(FieldHudPart.PARTY)) return
    val u = p.m.u
    val small = rememberGbaTextMetrics(0.75f)
    // In a battle, the one out is lit.
    val out = if (battle) p.snapshot.playerBattlers.firstOrNull() ?: -1 else -1
    Column(modifier.hudPanel(u).padding(u * 3), verticalArrangement = Arrangement.spacedBy(u * 2)) {
        GbaText(tr("PARTY"), ink.accent, ink.accentShadow, p.m, modifier = Modifier.padding(start = u * 2))
        for (i in 0 until 6) {
            val mon = p.party.getOrNull(i)
            val cell = Modifier.fillMaxWidth().weight(1f).clipToBounds()
                .background(if (i == out) ink.cellOn else ink.cell, PixelRoundedShape(u * 2))
            if (mon == null) WingEmptySlot(cell, u)
            else WingMonCard(mon, p.m, small, cell.soundClickable { p.open(FieldHudPanel.SUMMARY, i) })
        }
    }
}

@Composable
private fun WingMonCard(mon: MonView, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    val u = m.u
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        // A card the touch controls' rows left short ([WingsRoom.clears]): the name and the HP bar, no more.
        val short = maxHeight < u * FULL_CARD_GBA
        Row(Modifier.fillMaxSize().padding(horizontal = u * 2, vertical = u), verticalAlignment = Alignment.CenterVertically) {
            HudMonIcon(mon, hudIconSize(m), u)
            Column(Modifier.padding(start = u * 2).weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                GbaText(if (mon.isEgg) tr("EGG") else mon.name, ink.text, ink.shadow, small)
                if (!mon.isEgg) {
                    if (!short) GbaText(tr("Lv{0}", mon.level), ink.muted, ink.shadow, small)
                    HudHpBar(mon.hp, mon.maxHp, Modifier.fillMaxWidth().height(u * if (short) 3 else 5))
                    if (!short) GbaText("${mon.hp}/${mon.maxHp}", ink.text, ink.shadow, small, modifier = Modifier.align(Alignment.End))
                }
            }
        }
    }
}

/** A party card's height (HUD GBA pixels) with its level and HP numbers; under it, only the name and the bar. */
private const val FULL_CARD_GBA = 34

/** The minimap's frame and its name's two lines (HUD GBA pixels), round its picture. */
private const val MAP_FRAME_GBA = 34

/** The shortest minimap picture (HUD GBA pixels): under it a map tells nothing. */
private const val MIN_MAP_H_GBA = 24

/** A free place in the party: a ball's outline in the cell's middle. */
@Composable
private fun WingEmptySlot(modifier: Modifier, u: Dp) {
    val line = ink.divider
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(u * 10)) {
            val w = u.toPx()
            val r = size.minDimension / 2 - w
            drawCircle(line, r, center, style = Stroke(w))
            drawLine(line, Offset(center.x - r, center.y), Offset(center.x + r, center.y), w)
            drawCircle(line, w * 1.5f, center)
        }
    }
}

// ---- The right wing -----------------------------------------------------------------------------

/** The field's right wing: the minimap, this area's wild kinds, then the balls, REPEL's steps and the buttons at its foot. */
@Composable
private fun WingField(p: HudParts) {
    val u = p.m.u
    val small = rememberGbaTextMetrics(0.75f)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val inner = ((maxWidth / u).toInt() - 12).coerceAtLeast(24)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 3)) {
          // The map and the wild kinds take what the foot leaves; the list as long as it fits, cut at its window's edge.
          androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
          // The map as wide as the wing, shorter where the touch controls' rows leave the wing short ([WingsRoom.clears]):
          // its picture and its name's two lines within the room. It keeps the wing's width and gives up height (a DS
          // game's X and Y on the right: shrunk in both, Boundless Black 2's Town Map showed a town's icon and little
          // else, a Discord report on 1.7.1-beta.4).
          val mapW = inner
          val mapH = minOf(inner * 3 / 4, ((maxHeight / u).toInt() - MAP_FRAME_GBA).coerceAtLeast(MIN_MAP_H_GBA))
          Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 3)) {
            if (p.map) HudMiniMap(p.snapshot, mapW = mapW, mapH = mapH, m = p.m, nameLines = 2) { p.open(FieldHudPanel.MAP, 0) }
            val wild = p.wild.orEmpty().distinctBy { it.species }
            if (wild.isNotEmpty() && p.style.shows(FieldHudPart.WILD)) {
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).clipToBounds().hudPanel(u)
                        .soundClickable { p.open(FieldHudPanel.WILD, 0) }.padding(u * 4),
                    verticalArrangement = Arrangement.spacedBy(u * 2),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        GbaText(tr("HERE"), ink.accent, ink.accentShadow, p.m)
                        GbaText("${wild.count { it.caught }}/${wild.size}", ink.text, ink.shadow, p.m)
                    }
                    wild.sortedBy { it.minLevel }.forEach { w ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // An unseen one stays a "?" (the WILD panel's rule: open it there to look).
                            Box(Modifier.size(hudItemSize(p.m)), contentAlignment = Alignment.Center) {
                                if (w.seen) HudSpecies(w.icon ?: spriteAsset("pokemon", w.species), hudItemSize(p.m))
                                else GbaText("?", ink.muted, ink.shadow, small)
                            }
                            Spacer(Modifier.width(u * 2))
                            val lv = if (w.minLevel == w.maxLevel) tr("Lv{0}", w.minLevel) else tr("Lv{0}", "${w.minLevel}-${w.maxLevel}")
                            GbaText(lv, if (w.caught) ink.text else ink.muted, ink.shadow, small)
                        }
                    }
                }
            }
          }
          }
            HudStatus(p, narrow = true)
            if (p.ballsRow) HudBalls(p, vertical = true)
            HudButtons(p, vertical = false, perRow = 2)
        }
    }
}

/** A battle's right wing, from its foot up (BATTLE BUTTONS stand at the top of the room right of the game): each foe, you,
 * and your moves with PP and what each does to the foe. */
@Composable
private fun WingBattle(p: HudParts) {
    val s = p.snapshot
    val u = p.m.u
    val small = rememberGbaTextMetrics(0.75f)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 3, Alignment.Bottom)) {
        val wild = s.isTrainerBattle == false
        s.battleOpponent.take(2).forEach { foe ->
            WingBattler(foe, if (wild) tr("WILD") else tr("TRAINER"), p.m, small, weak = true)
        }
        val me = s.battlePlayer.firstOrNull() ?: return@Column
        WingBattler(me, tr("YOU"), p.m, small, weak = false)
        if (me.moves.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().hudPanel(u).padding(u * 3), verticalArrangement = Arrangement.spacedBy(u * 2)) {
                me.moves.forEach { mv ->
                    val color = AppColors.typeColors[mv.type] ?: ink.muted
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(u * 2).height(p.m.lineHeight).background(color))
                        Spacer(Modifier.width(u * 2))
                        Column(Modifier.weight(1f)) {
                            GbaText(mv.name, ink.text, ink.shadow, small)
                            val verdict = mv.vs.firstOrNull()?.label?.takeIf { mv.power > 0 } ?: tr("STATUS")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                GbaText(verdict, ink.muted, ink.shadow, small, modifier = Modifier.weight(1f, fill = false))
                                GbaText(tr("PP {0}", mv.pp), ink.muted, ink.shadow, small)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A battler's card: who it is ([title]), its icon, name and level, its HP bar, its types and, for a foe, what it's weak to. */
@Composable
private fun WingBattler(mon: MonView, title: String, m: GbaTextMetrics, small: GbaTextMetrics, weak: Boolean) {
    val u = m.u
    Column(Modifier.fillMaxWidth().hudPanel(u).padding(u * 3), verticalArrangement = Arrangement.spacedBy(u * 2)) {
        GbaText(title, ink.accent, ink.accentShadow, small)
        Row(verticalAlignment = Alignment.CenterVertically) {
            HudMonIcon(mon, hudItemSize(m), u)
            Spacer(Modifier.width(u * 2))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                GbaText(mon.name, ink.text, ink.shadow, small)
                GbaText(tr("Lv{0}", mon.level), ink.muted, ink.shadow, small)
            }
        }
        HudHpBar(mon.hp, mon.maxHp, Modifier.fillMaxWidth().height(u * 5))
        if (!weak) GbaText("${mon.hp}/${mon.maxHp}", ink.text, ink.shadow, small, modifier = Modifier.align(Alignment.End))
        if (mon.types.isNotEmpty()) WingTags(mon.types, u)
        if (weak && mon.weaknesses.isNotEmpty()) {
            GbaText(tr("WEAK TO"), ink.muted, ink.shadow, small)
            WingTags(mon.weaknesses.sortedByDescending { it.pct }.take(3).map { it.type }, u)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun WingTags(types: List<String>, u: Dp) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(u * 2), verticalArrangement = Arrangement.spacedBy(u * 2)) {
        types.forEach { TypeBadge(it) }
    }
}
