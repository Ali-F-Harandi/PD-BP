package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeMoveData
import com.pokedaisy.app.companion.data.hasData
import com.pokedaisy.app.companion.data.gbMoveHintsGame
import kotlin.math.floor
import kotlinx.coroutines.delay

/*
 * HINTS ON GAME (SETTINGS > BATTLE, on by default): while the game's own move list waits for a pick, each damaging
 * move's multiplier against the foe (2x, 1x, ½x, 0x) stands inside the game's move box, at its right edge on that move's
 * line, in the verdict's colour (green, grey, red, dark grey), the way the newer games mark their move buttons. Only the
 * multiplier, never the words (the user's call, 2026-12-13): it fits beside most names, and one form on every line reads
 * at a glance. It goes over the box's empty paper only: a smaller tag where the name leaves less room, a dot in the
 * colour where it leaves no room for a tag (a 12-letter name without EXPAND).
 * EXPAND leaves no room beside the picture in a battle, so it's never outside the box. EXPAND also runs the box on into
 * the margin (pk_wide_gb.c's gbBattleLayout: its right corner v.w * 11 / 128 from the view's side), so the tag's edge
 * follows the corner there ([moveBoxBorderX]).
 *
 * Gold / Silver / Crystal and Red / Blue / Yellow ([gbMoveHintsGame]): their move list is MoveSelectionScreen's box from
 * tile (4, 12) to (19, 17), a move a tile row from (6, 13) ([MoveRows]). PokeDaisyActivity shows it over the game;
 * GameMoveHintsScreenshotTest draws it over a headless frame of Crystal's (when one is on the machine).
 */

/** Where a game's move list puts its moves, in tiles: the first move's row and column, the column the box's right border
 * starts at, and the screen's width. */
internal data class MoveRows(val firstRow: Int, val nameColumn: Int, val borderColumn: Int, val screenTilesW: Int)

/** The game's own move list layout, for the games HINTS ON GAME knows ([gbMoveHintsGame], which also offers its row);
 * null = none. */
internal fun moveRowsFor(game: GameKind?, language: Char = 'E'): MoveRows? = when {
    gbMoveHintsGame(game, language) -> MoveRows(firstRow = 13, nameColumn = 6, borderColumn = 19, screenTilesW = 20)
    else -> null
}

/** How many tiles the game's own move list takes for [mv]'s name: the cart's name, not [MoveView.name], which a Chinese
 * screen shows in Chinese ([com.pokedaisy.app.companion.data.lookupMove] through GameNamesZh) - the tag went over the game's printed name there. */
internal fun printedNameLength(mv: MoveView): Int = activeMoveData[mv.id]?.name?.length ?: mv.name.length

/** [mv]'s multiplier against a single foe and its percent; null = nothing to show (a status move, no PP, no foe read). */
internal fun gameMoveHint(mv: MoveView): Pair<String, Int>? {
    if (mv.pp == 0 || mv.power == 0) return null
    val v = mv.vs.singleOrNull() ?: return null
    return v.label to v.pct
}

/**
 * Where the move box's right border tile starts, in game pixels from the game picture's left: the game's own column, or
 * with EXPAND ([wideView]: the view, in this box's px, that shows the frame and its margins) where gbBattleLayout puts the
 * corner - v.w * 11 / 128 in from the view's right side, when the margin has room for it.
 */
internal fun moveBoxBorderX(rows: MoveRows, core: Rect, wideView: Rect?): Int {
    val own = rows.borderColumn * 8
    if (wideView == null) return own
    val gamePx = core.width / (rows.screenTilesW * 8)
    val vw = kotlin.math.round(wideView.width / gamePx).toInt()
    val left = kotlin.math.round((core.left - wideView.left) / gamePx).toInt()
    val right = vw - left - rows.screenTilesW * 8
    val inset = vw * 11 / 128
    return if (right - inset >= 8) vw - inset - 8 - left else own
}

/** How long the tags outlast the move list reading busy: past a cursor move's gap, short of the game's reply to a pick. */
private const val MOVE_GAP_HOLD_MS = 200L
/** Game pixels kept clear after a move's name and before the box's border. */
private const val NAME_GAP = 2
private const val BORDER_GAP = 1

/**
 * The verdicts in the game's move box. [core]: where the game's own picture is in this box (px; EXPAND's battle: its
 * middle at full height).
 */
@Composable
fun GameMoveHints(
    snapshot: SnapshotView,
    enabled: Boolean,
    core: Rect?,
    modifier: Modifier = Modifier,
    /** EXPAND: the view showing the frame and its margins (this box's px); null = the game's own picture alone. */
    wideView: Rect? = null,
) {
    // A cursor move: the game takes the new row a couple of frames before it redraws its arrow there, so the menu reads as
    // busy in between (Yellow, headless: 2 frames). The tags stay through such a gap ([MOVE_GAP_HOLD_MS]) rather than blink.
    val waiting = snapshot.battleInputState == BATTLE_INPUT_MOVE_SELECT
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (waiting) held = true else { delay(MOVE_GAP_HOLD_MS); held = false }
    }
    if (!enabled || core == null || core.width <= 0f) return
    if (!snapshot.hasData || snapshot.unsupported || snapshot.blocked != null) return
    val shown = waiting || (held && snapshot.battleInputState == BATTLE_INPUT_BUSY)
    if (!snapshot.inBattle || snapshot.isDoubleBattle || !shown) return
    val rows = moveRowsFor(snapshot.game, snapshot.textLanguage) ?: return
    val moves = snapshot.battlePlayer.getOrNull(0)?.moves.orEmpty().take(4)
    if (moves.isEmpty()) return
    Box(modifier.fillMaxSize()) {
        // The game's pixel on screen, and a tag pixel ([GameTagBox]'s 12 tall) so the tag is ~7 of a row's 8 game pixels.
        val gamePx = core.width / (rows.screenTilesW * 8)
        val k = floor(7 * gamePx / 12f).toInt().coerceAtLeast(1)
        val right = core.left + (moveBoxBorderX(rows, core, wideView) - BORDER_GAP) * gamePx
        val rowH = 8 * gamePx
        moves.forEachIndexed { i, mv ->
            val (label, pct) = gameMoveHint(mv) ?: return@forEachIndexed
            val color = verdictColor(pct)
            // The name as the game prints it: a letter a tile. Its paper after it is the tag's room.
            val nameEnd = core.left + ((rows.nameColumn + printedNameLength(mv)) * 8 + NAME_GAP) * gamePx
            val room = (right - nameEnd).toInt()
            if (room <= 0) return@forEachIndexed
            val rowTop = core.top + (rows.firstRow + i) * rowH
            FirstThatFits(
                room, Modifier.offset { IntOffset(nameEnd.toInt(), (rowTop + (rowH - 12 * k) / 2).toInt()) },
                { GameTagBox(label, color, k) },
                { if (k > 1) GameTagBox(label, color, k - 1) },
                { VerdictDot(color, gamePx, 12 * k) },
            )
        }
    }
}

/** A dot of [color], DOT game pixels with its corners cut (a GB-sized round), centred in [height] px. */
@Composable
private fun VerdictDot(color: androidx.compose.ui.graphics.Color, gamePx: Float, height: Int) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val side = DOT * gamePx
    androidx.compose.foundation.Canvas(
        Modifier.size(with(density) { side.toDp() }, with(density) { height.toDp() }),
    ) {
        val top = (size.height - side) / 2
        val g = gamePx
        drawRect(color, androidx.compose.ui.geometry.Offset(g, top), androidx.compose.ui.geometry.Size(side - 2 * g, side))
        drawRect(color, androidx.compose.ui.geometry.Offset(0f, top + g), androidx.compose.ui.geometry.Size(side, side - 2 * g))
    }
}

/** The dot's side, in game pixels. */
private const val DOT = 4

/** The first of [options] no wider than [room] px, right-aligned in it; none when nothing fits. */
@Composable
private fun FirstThatFits(room: Int, modifier: Modifier, vararg options: @Composable () -> Unit) {
    Layout({ options.forEach { it() } }, modifier) { measurables, _ ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val pick = placeables.firstOrNull { it.width in 1..room }
        layout(room, pick?.height ?: 0) { pick?.place(room - pick.width, 0) }
    }
}
