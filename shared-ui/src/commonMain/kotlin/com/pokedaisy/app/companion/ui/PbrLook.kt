package com.pokedaisy.app.companion.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.typeLabel
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.FontSource

/*
 * Pokemon Battle Revolution's look (Wii; docs/plans/battle-revolution.md): the companion in the game's own menus' style,
 * drawn here from colours and shapes sampled off its screens headless (wii_dump, 2026-11-25) - nothing of the game's is
 * bundled. Its menus are dark glass over a scene: navy panels you see through, a grey rim, a white gloss band across a
 * button's top, white rounded letters edged in black, an orange frame on the focused button. Its menu screens sit on a
 * deep blue that lightens to cyan in the middle, two glowing rings round it. The skin ([CompanionSkins.BATTLE_REVOLUTION])
 * carries the colours to every window; this file draws the pieces the skin can't: the backdrop, the glass buttons and
 * the battle menu ([PbrBattleControls]: the game's action menu and move cards).
 */

/** The game's colours (sampled). */
internal object PbrColors {
    /** The deep blue at the backdrop's corners, its middle blue, and the cyan it lightens to. */
    val Deep = Color(0xFF142A6C)
    val Blue = Color(0xFF215B93)
    val Cyan = Color(0xFF4A9FB3)
    /** The rings' glow. */
    val Ring = Color(0xFF34B6EE)
    /** Windows: the title bar's navy and the text box's, both see-through. */
    val Bar = Color(0xE60F2E46)
    val Window = Color(0xD90A2940)
    val RowSelected = Color(0xFF2E5F86)
    /** A glass button's rim and the faint line inside it. */
    val Rim = Color(0xFF555B5E)
    val RimInner = Color(0xFF2F5C7A)
    /** A glass button's body, top to bottom: a neutral dark glass the scene (or the backdrop's blue) shows through, as
     * the game's over a battle; and its gloss band, top to bottom. */
    val GlassDark = Color(0x8C10161C)
    val GlassLight = Color(0x8C5A6670)
    val Gloss = listOf(Color(0xFFFAFAFA), Color(0xFFE3E3E3), Color(0xFFB5B9BD), Color(0xFF778997))
    /** The focus frame. */
    val Focus = Color(0xFFC96400)
    val FocusLight = Color(0xFFF08A1C)
    /** White letters' black edge; the HP boxes' yellow names; grey text; lines. */
    val TextEdge = Color(0xCC0A1420)
    val Yellow = Color(0xFFFFD84A)
    val Muted = Color(0xFFA9BCCB)
    val Divider = Color(0xFF2E5470)
    /** The HP bar's green (the game's own, bright), the label's red box. */
    val HpGreen = Color(0xFF14F020)
    val HpYellow = Color(0xFFF8D030)
    val HpRed = Color(0xFFF04038)
    val HpLabel = Color(0xFF9D0410)
    /** The message band over a battle ("What will X do?"). */
    val Message = Color(0xC01B242F)
}

/** The game's menu backdrop: deep blue, cyan in the middle, two glowing rings round it (no logo: the game's art). */
@Composable
internal fun PbrBackdrop(modifier: Modifier = Modifier.fillMaxSize()) {
    if (PlainBackdrop(modifier)) return
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val far = maxOf(size.width, size.height) * 0.72f
        drawRect(
            Brush.radialGradient(
                0f to PbrColors.Cyan, 0.38f to lerp(PbrColors.Cyan, PbrColors.Blue, 0.6f), 0.7f to PbrColors.Blue, 1f to PbrColors.Deep,
                center = c, radius = far,
            ),
        )
        // Two rings near the sides, each a bright line in a soft glow (wider strokes, fainter, under it).
        val r = minOf(size.width * 0.47f, size.height * 0.62f)
        val line = 1.6.dp.toPx()
        for ((k, rr) in listOf(1f to r, 0.75f to r - 7.dp.toPx())) {
            for ((w, a) in listOf(9f to 0.10f, 5f to 0.18f, 2.5f to 0.35f, 1f to 0.95f)) {
                drawCircle(PbrColors.Ring.copy(alpha = a * k), rr, c, style = Stroke(line * w))
            }
        }
        // The edges darken, as the game's screen does.
        drawRect(Brush.radialGradient(0.6f to Color.Transparent, 1f to Color(0x66040A24), center = c, radius = far))
    }
}

/**
 * A glass button in [r]: the grey rim, the see-through steel-blue body lightening downwards, a white gloss band across
 * the top fifth, a white line along the bottom; [focused] = the orange frame round it, [pressed] = lit.
 */
internal fun DrawScope.drawPbrGlass(r: Rect, unit: Float, focused: Boolean, pressed: Boolean, body: Color? = null) {
    val corner = CornerRadius(4f * unit)
    val rim = 1.5f * unit
    if (focused) {
        val f = r.inflate(2.2f * unit)
        drawRoundRect(PbrColors.Focus, f.topLeft, f.size, CornerRadius(6f * unit))
        val i = r.inflate(0.9f * unit)
        drawRoundRect(PbrColors.FocusLight, i.topLeft, i.size, CornerRadius(5f * unit), style = Stroke(0.8f * unit))
    }
    drawRoundRect(PbrColors.Rim, r.topLeft, r.size, corner)
    val inner = r.deflate(rim)
    val top = body ?: PbrColors.GlassDark
    val bottom = body?.let { lerp(it, Color.White, 0.18f) } ?: PbrColors.GlassLight
    drawRoundRect(
        Brush.verticalGradient(listOf(if (pressed) lerp(top, Color.White, 0.2f) else top, if (pressed) lerp(bottom, Color.White, 0.2f) else bottom), inner.top, inner.bottom),
        inner.topLeft, inner.size, CornerRadius(3f * unit),
    )
    // The gloss: a band across the top, white fading to the body's grey-blue, its own rounded top.
    val glossH = minOf(inner.height * 0.2f, 16f * unit)
    val band = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(inner, CornerRadius(3f * unit)))
    }
    clipPath(band) {
        drawRect(
            Brush.verticalGradient(*PbrColors.Gloss.mapIndexed { i, c -> i / 3f to c }.toTypedArray(), startY = inner.top, endY = inner.top + glossH),
            Offset(inner.left, inner.top), Size(inner.width, glossH),
        )
        drawRect(Color.White.copy(alpha = 0.85f), Offset(inner.left, inner.bottom - 1.2f * unit), Size(inner.width, 1.2f * unit))
    }
}

/** The game's letters: Nunito ExtraBold, white edged in black, shrunk to fit its box's width. */
@Composable
internal fun PbrText(
    text: String, size: Dp, modifier: Modifier = Modifier, fill: Color = Color.White, edge: Dp = size * 0.09f,
    weight: FontWeight = FontWeight.ExtraBold, spacing: Float = 0.02f,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val family = remember { FontSource.get().modern() }
    BoxWithConstraints(modifier) {
        val e = with(density) { edge.toPx() }
        val max = constraints.maxWidth.toFloat() - 2 * e
        fun style(px: Float) = TextStyle(fontSize = with(density) { px.toSp() }, fontFamily = family, fontWeight = weight, letterSpacing = spacing.em)
        val px = with(density) { size.toPx() }
        val layout = remember(text, px, weight, max, family) {
            val first = measurer.measure(text, style(px), maxLines = 1, softWrap = false)
            if (first.size.width <= max || first.size.width == 0) first
            else measurer.measure(text, style(px * max / first.size.width * 0.98f), maxLines = 1, softWrap = false)
        }
        val under = remember(layout, e) { layout.ownColor(PbrColors.TextEdge, Stroke(2 * e, join = StrokeJoin.Round)) }
        val over = remember(layout, fill) { layout.ownColor(fill, androidx.compose.ui.graphics.drawscope.Fill) }
        Spacer(
            Modifier.size(with(density) { (layout.size.width + 2 * e).toDp() }, with(density) { (layout.size.height + 2 * e).toDp() })
                .drawBehind {
                    if (e > 0f) drawText(under, PbrColors.TextEdge, Offset(e, e), drawStyle = Stroke(2 * e, join = StrokeJoin.Round))
                    drawText(over, fill, Offset(e, e), drawStyle = androidx.compose.ui.graphics.drawscope.Fill)
                },
        )
    }
}

/** A glass button: [drawPbrGlass] behind [content], the orange frame on Compose focus or [highlighted] (the game's own
 * cursor). [pressesGame]: the game plays its select sound, so no click of ours. */
@Composable
internal fun PbrButton(
    modifier: Modifier, unit: Float, enabled: Boolean, onClick: () -> Unit,
    highlighted: Boolean = false, pressesGame: Boolean = true, label: String? = null, body: Color? = null,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val click = LocalClickSound.current
    val gameSilent = LocalGameSilent.current
    Box(
        modifier
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .drawBehind { drawPbrGlass(Rect(Offset.Zero, size), unit, focused || highlighted, pressed, body) }
            .then(
                if (!pressesGame) Modifier.soundClickable(source, null, enabled, onClick)
                else Modifier.clickable(interactionSource = source, indication = null, enabled = enabled) { onClick(); if (gameSilent()) click() },
            )
            .alpha(if (enabled) 1f else 0.55f),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The battle's message band across the screen: dark, see-through, the game's words in the middle. */
@Composable
private fun PbrMessage(text: String, unit: Float, modifier: Modifier = Modifier) {
    val d = LocalDensity.current
    Box(
        modifier.fillMaxWidth().height(with(d) { (30f * unit).toDp() }).drawBehind { drawRect(PbrColors.Message) },
        contentAlignment = Alignment.Center,
    ) { PbrText(text, with(d) { (17f * unit).toDp() }, weight = FontWeight.Bold, edge = 0.dp) }
}

/** A type's tag on a move card: a glossy pill in the type's colour, a pale rim, its word white. */
@Composable
private fun PbrTypeTag(type: String, unit: Float, modifier: Modifier = Modifier) {
    val d = LocalDensity.current
    val c = AppColors.typeColors[type] ?: Color(0xFFA1A080)
    Box(
        modifier
            .size(with(d) { (64f * unit).toDp() }, with(d) { (17f * unit).toDp() })
            .drawBehind {
                val cr = CornerRadius(3f * unit)
                drawRoundRect(lerp(c, Color.White, 0.55f), Offset.Zero, size, cr)
                val i = Rect(Offset.Zero, size).deflate(1f * unit)
                drawRoundRect(
                    Brush.verticalGradient(0f to lerp(c, Color.White, 0.25f), 0.5f to lerp(c, Color.Black, 0.12f), 1f to lerp(c, Color.White, 0.08f), startY = i.top, endY = i.bottom),
                    i.topLeft, i.size, CornerRadius(2.2f * unit),
                )
            },
        contentAlignment = Alignment.Center,
    ) { PbrText(typeLabel(type).uppercase(), with(d) { (11f * unit).toDp() }, edge = with(d) { (0.9f * unit).toDp() }) }
}

private enum class PbrPage { ACTIONS, MOVES, PARTY, WAIT }

/**
 * The BATTLE tab's controls in Battle Revolution, laid out like the game's own menu: "What will X do?" on its dark band,
 * FIGHT a wide glass button over POKéMON and GIVE IN; FIGHT turns them into the four move cards (name, the type's tag,
 * PP, the verdict on the foe) with B, the way back, beside the second row. The game's cursor ([BattleInput.menuCursor],
 * its focus byte) is the orange frame, so the buttons always show where the game is. Every press steers the game's own
 * menu (WiiGameActivity's closed loop on that byte), so its select sound is the click. Lengths in [unit]s: the game's
 * own pixels of its 875 x 480 picture, scaled to the tab.
 */
@Composable
internal fun PbrBattleControls(
    activeMon: MonView?,
    battleInput: BattleInput?,
    battleInputState: Int,
    modifier: Modifier,
    showHints: Boolean,
    onShowInfo: () -> Unit,
    onShowSuggestions: () -> Unit,
    battleInfo: Boolean,
    party: List<MonView> = emptyList(),
    foe: MonView? = null,
    active: List<MonView> = emptyList(),
) {
    val busy = rememberBattleInputBusy(battleInput)
    var choosingMove by remember { mutableStateOf(false) }
    var choosingMon by remember { mutableStateOf(false) }
    LaunchedEffect(battleInputState) {
        if (battleInputState != BATTLE_INPUT_ACTION_SELECT) { choosingMove = false; choosingMon = false }
    }
    val canSwitch = battleInput?.canSwitch == true
    val page = when (battleInputState) {
        BATTLE_INPUT_MOVE_SELECT -> PbrPage.MOVES
        BATTLE_INPUT_ACTION_SELECT -> if (choosingMove) PbrPage.MOVES else if (choosingMon) PbrPage.PARTY else PbrPage.ACTIONS
        // The game's own party screen (POKéMON, or after a faint): the companion's cards pick on it.
        BATTLE_INPUT_PARTY_OPEN -> if (canSwitch) PbrPage.PARTY else PbrPage.WAIT
        else -> PbrPage.WAIT
    }
    val enabled = battleInput != null && !busy
    // The game's cursor, on the menu it's really on (the moves' only once the game shows them).
    val cursor = rememberPbrCursor(battleInput)
    val actionCursor = if (battleInputState == BATTLE_INPUT_ACTION_SELECT && !choosingMove) cursor else -1
    val moveCursor = if (battleInputState == BATTLE_INPUT_MOVE_SELECT) cursor else -1
    val name = activeMon?.name.orEmpty()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val d = LocalDensity.current
        val w = with(d) { maxWidth.toPx() }
        val h = with(d) { maxHeight.toPx() }
        // The menu block (moves and B: 510 of the game's pixels across; message, cards and the INFO row: 320 down).
        val unit = minOf(w / 520f, h / 330f)
        fun u(v: Float): Dp = with(d) { (v * unit).toDp() }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            PbrMessage(
                when {
                    page == PbrPage.WAIT -> tr("Waiting for your turn…")
                    page == PbrPage.PARTY -> tr("Choose a POKéMON.")
                    name.isNotEmpty() -> tr("What will {0} do?", name)
                    else -> ""
                },
                unit,
            )
            Spacer(Modifier.height(u(14f)))
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    if (com.pokedaisy.app.companion.ReduceMotion.still) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    else fadeIn(tween(160)) togetherWith fadeOut(tween(100))
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "pbr-page",
            ) { p ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (p) {
                        PbrPage.ACTIONS -> Column(Modifier.width(u(382f)), verticalArrangement = Arrangement.spacedBy(u(12f))) {
                            val fight = tr("FIGHT")
                            PbrButton(
                                Modifier.fillMaxWidth().height(u(100f)), unit, enabled, label = fight,
                                highlighted = actionCursor == 0,
                                // FIGHT opens the cards at once, from the moves read; a card then picks FIGHT and itself.
                                pressesGame = activeMon?.moves.isNullOrEmpty(),
                                onClick = { if (activeMon?.moves.isNullOrEmpty()) battleInput?.selectAction(0) else choosingMove = true },
                            ) { PbrText(fight, u(34f), spacing = 0.06f) }
                            Row(horizontalArrangement = Arrangement.spacedBy(u(12f))) {
                                val pokemon = tr("POKéMON")
                                // With the switch steered from here, POKéMON opens the cards at once; a card then picks
                                // POKéMON and itself on the game's screen.
                                PbrButton(
                                    Modifier.weight(1f).height(u(98f)), unit, enabled, label = pokemon,
                                    highlighted = actionCursor == 2, pressesGame = !canSwitch,
                                    onClick = { if (canSwitch) choosingMon = true else battleInput?.selectAction(2) },
                                ) { PbrText(pokemon, u(28f), spacing = 0.04f) }
                                val giveIn = tr("GIVE IN")
                                PbrButton(
                                    Modifier.weight(1f).height(u(98f)), unit, enabled, label = giveIn,
                                    highlighted = actionCursor == 3, onClick = { battleInput?.selectAction(3) },
                                ) { PbrText(giveIn, u(28f), spacing = 0.04f) }
                            }
                        }
                        PbrPage.MOVES -> {
                            val cancel: (() -> Unit)? = if (battleInputState == BATTLE_INPUT_ACTION_SELECT) ({ choosingMove = false }) else null
                            CompanionBackHandler(enabled = enabled) { cancel?.invoke() ?: battleInput?.back() }
                            Row(horizontalArrangement = Arrangement.spacedBy(u(18f)), verticalAlignment = Alignment.Bottom) {
                                Column(Modifier.width(u(382f)), verticalArrangement = Arrangement.spacedBy(u(12f))) {
                                    for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(u(12f))) {
                                        for (col in 0..1) {
                                            val i = row * 2 + col
                                            PbrMoveCard(
                                                activeMon?.moves?.getOrNull(i), i, unit, enabled, showHints,
                                                highlighted = moveCursor == i,
                                                modifier = Modifier.weight(1f).height(u(98f)),
                                                onClick = { battleInput?.selectMove(i) },
                                            )
                                        }
                                    }
                                }
                                PbrBackButton(unit, enabled, pressesGame = cancel == null, modifier = Modifier.size(u(100f), u(98f))) {
                                    cancel?.invoke() ?: battleInput?.back()
                                }
                            }
                        }
                        PbrPage.PARTY -> {
                            val cancel: () -> Unit = { if (battleInputState == BATTLE_INPUT_PARTY_OPEN) battleInput?.back() else choosingMon = false }
                            CompanionBackHandler(enabled = enabled) { cancel() }
                            val best = remember(party, foe, active, showHints) { if (showHints) recommendedSwitch(party, foe, active) else null }
                            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                                PbrPartyGrid(
                                    party, Modifier.weight(1f).fillMaxHeight(),
                                    tag = { mon ->
                                        when {
                                            mon === best -> tr("BEST") to Color(0xFFC9A030)
                                            isOut(mon, active, party) -> tr("OUT") to Color(0xFF6E7C88)
                                            else -> null
                                        }
                                    },
                                    enabled = { enabled && canSendIn(it, active, party) }, pressesGame = true,
                                    onClick = { battleInput?.switchTo(it.personality) },
                                )
                                Spacer(Modifier.width(u(10f)))
                                PbrBackButton(unit * 0.8f, enabled, pressesGame = battleInputState == BATTLE_INPUT_PARTY_OPEN, modifier = Modifier.padding(bottom = u(40f)).size(u(80f), u(78f))) { cancel() }
                            }
                        }
                        PbrPage.WAIT -> Unit
                    }
                }
            }
            if (battleInfo) Row(
                Modifier.padding(top = u(8f)).height(u(40f)),
                horizontalArrangement = Arrangement.spacedBy(u(12f)),
            ) {
                // Not the game's: they open our own panes, so they click themselves.
                PbrButton(Modifier.width(u(140f)).fillMaxHeight(), unit, enabled = true, pressesGame = false, onClick = onShowInfo, label = tr("INFO")) {
                    PbrText(tr("INFO"), u(17f))
                }
                PbrButton(Modifier.width(u(200f)).fillMaxHeight(), unit, enabled = true, pressesGame = false, onClick = onShowSuggestions, label = tr("SUGGESTIONS")) {
                    PbrText(tr("SUGGESTIONS"), u(17f))
                }
            }
            Spacer(Modifier.height(u(6f)))
        }
        AnimatedVisibility(
            visible = busy, enter = fadeIn(tween(150)), exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center),
        ) { ProcessingBall() }
    }
}

/** [BattleInput.menuCursor] polled into Compose state, shown from the start (the game's menu is on the other screen,
 * its cursor already somewhere). */
@Composable
private fun rememberPbrCursor(battleInput: BattleInput?): Int {
    var shown by remember(battleInput) { mutableStateOf(battleInput?.menuCursor ?: -1) }
    LaunchedEffect(battleInput) {
        while (battleInput != null) {
            androidx.compose.runtime.withFrameMillis { }
            shown = battleInput.menuCursor
        }
    }
    return shown
}

/** A move as the game's card: its name top left, the type's tag under it on the right, PP bottom right, the verdict on
 * the foe bottom left (BATTLE HINTS). Out of PP: dimmed, no tap. */
@Composable
private fun PbrMoveCard(
    move: MoveView?, index: Int, unit: Float, enabled: Boolean, showHints: Boolean, highlighted: Boolean,
    modifier: Modifier, onClick: () -> Unit,
) {
    val d = LocalDensity.current
    fun u(v: Float): Dp = with(d) { (v * unit).toDp() }
    val usable = move != null && move.pp > 0
    PbrButton(modifier, unit, enabled && usable, onClick, highlighted = highlighted, label = move?.name ?: "-") {
        if (move == null) {
            PbrText("-", u(22f))
            return@PbrButton
        }
        Box(Modifier.fillMaxSize().padding(start = u(6f), end = u(8f), top = u(5f), bottom = u(5f))) {
            PbrText(move.name, u(21f), Modifier.align(Alignment.TopStart))
            PbrTypeTag(move.type, unit, Modifier.align(Alignment.CenterEnd).padding(top = u(6f)))
            val pp = if (move.maxPp > 0) "${move.pp}/${move.maxPp}" else "${move.pp}"
            PbrText(pp, u(18f), Modifier.align(Alignment.BottomEnd), fill = if (move.pp == 0) Color(0xFFFF8A7A) else Color.White)
            if (showHints) move.vs.firstOrNull()?.let { v ->
                MultiplierChip(v.label, v.pct, Modifier.align(Alignment.BottomStart).padding(bottom = u(2f)), fontSize = with(d) { (13f * unit).toSp() })
            }
        }
    }
}

/** The way back: the game's B card, a "B" key over a return arrow. */
@Composable
private fun PbrBackButton(unit: Float, enabled: Boolean, pressesGame: Boolean, modifier: Modifier, onClick: () -> Unit) {
    PbrButton(modifier, unit, enabled, onClick, pressesGame = pressesGame, label = tr("BACK")) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val k = unit
                // The key: a pale rounded card top left, its letter dark.
                val key = Rect(Offset(size.width * 0.2f, size.height * 0.2f), Size(size.width * 0.34f, size.height * 0.44f))
                drawRoundRect(Color(0xFF8D99A3), key.topLeft, key.size, CornerRadius(3f * k))
                drawRoundRect(Color(0xFFDFE4E8), key.topLeft, key.size, CornerRadius(3f * k), style = Stroke(1.2f * k))
                // The arrow: down the right side, then left, its head pointing left.
                val s = 5.5f * k
                val x = size.width * 0.72f
                val y0 = size.height * 0.38f
                val y1 = size.height * 0.76f
                val x1 = size.width * 0.42f
                val arrow = Path().apply { moveTo(x, y0); lineTo(x, y1); lineTo(x1 + s, y1) }
                drawPath(arrow, Color(0xFF6E7C88), style = Stroke(s * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(arrow, Color.White, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                val head = Path().apply { moveTo(x1 - s * 0.6f, y1); lineTo(x1 + s * 1.4f, y1 - s * 1.6f); lineTo(x1 + s * 1.4f, y1 + s * 1.6f); close() }
                drawPath(head, Color.White)
            },
        ) {
            PbrText("B", with(LocalDensity.current) { (20f * unit).toDp() }, Modifier.align(Alignment.TopStart).padding(start = with(LocalDensity.current) { (28f * unit).toDp() }, top = with(LocalDensity.current) { (22f * unit).toDp() }), fill = Color(0xFF2A3540), edge = 0.dp)
        }
    }
}

/**
 * The PARTY tab in Battle Revolution's look: each Pokemon a glass card after the game's own panel in a battle (its
 * POKéMON screen): the icon in a round dark frame, the name and gender, the level, the types as its gold tags, the held
 * item, the HP bar. Two columns of three, as big as the tab allows.
 */
@Composable
internal fun PbrPartyScreen(party: List<MonView>, onMonClick: (MonView) -> Unit) =
    PbrPartyGrid(party, Modifier.fillMaxSize(), onClick = onMonClick)

/** The party's glass cards, two columns of three (the right one lower, as the game's), as big as [modifier] allows;
 * [tag] puts a word on a card's corner (OUT, BEST), [enabled] dims the ones that can't be picked, [pressesGame] when a
 * tap steers the game's own screen. */
@Composable
internal fun PbrPartyGrid(
    party: List<MonView>, modifier: Modifier, tag: (MonView) -> Pair<String, Color>? = { null },
    enabled: (MonView) -> Boolean = { true }, highlighted: MonView? = null, pressesGame: Boolean = false,
    onClick: (MonView) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val d = LocalDensity.current
        val w = with(d) { maxWidth.toPx() }
        val h = with(d) { maxHeight.toPx() }
        // A card is 300 x 104 of the game's pixels; two across, three down, 12 apart, the right column 24 lower.
        val unit = minOf((w - 12f) / (2 * 300f + 12f), (h - 12f) / (3 * 104f + 24f + 24f))
        fun u(v: Float): Dp = with(d) { (v * unit).toDp() }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(u(12f), Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            for (col in 0..1) Column(Modifier.padding(top = if (col == 1) u(48f) else 0.dp), verticalArrangement = Arrangement.spacedBy(u(12f))) {
                for (row in 0..2) {
                    val mon = party.getOrNull(row * 2 + col)
                    val m = Modifier.size(u(300f), u(104f))
                    if (mon == null) Box(m.drawBehind {
                        drawRoundRect(PbrColors.Rim.copy(alpha = 0.5f), Offset.Zero, size, CornerRadius(4f * unit), style = Stroke(1.5f * unit))
                    })
                    else Box(m) {
                        PbrButton(
                            Modifier.fillMaxSize(), unit, enabled = enabled(mon), pressesGame = pressesGame, label = mon.shownName,
                            highlighted = highlighted != null && mon === highlighted, onClick = { onClick(mon) },
                        ) { PbrPartyCard(mon, unit) }
                        tag(mon)?.let { (word, color) -> PbrTag(word, color, unit, Modifier.align(Alignment.TopEnd).padding(top = u(1f), end = u(6f))) }
                    }
                }
            }
        }
    }
}

/** A word in a small pill on a card's corner (OUT grey, BEST gold). */
@Composable
private fun PbrTag(word: String, color: Color, unit: Float, modifier: Modifier) {
    val d = LocalDensity.current
    Box(
        modifier.drawBehind {
            drawRoundRect(lerp(color, Color.White, 0.5f), Offset.Zero, size, CornerRadius(size.height / 2f))
            val i = Rect(Offset.Zero, size).deflate(1f * unit)
            drawRoundRect(color, i.topLeft, i.size, CornerRadius(i.height / 2f))
        }.padding(horizontal = with(d) { (7f * unit).toDp() }, vertical = with(d) { (1f * unit).toDp() }),
    ) { PbrText(word, with(d) { (11f * unit).toDp() }, edge = with(d) { (0.9f * unit).toDp() }) }
}

/** A card's face (over [PbrButton]'s glass), after the game's party screen: the game's own round face with the
 * level under it, the name and gender, the HP bar behind a red HP box; the held item and the HP on the last line (the
 * types are in the summary a tap away). */
@Composable
private fun PbrPartyCard(mon: MonView, unit: Float) {
    val d = LocalDensity.current
    fun u(v: Float): Dp = with(d) { (v * unit).toDp() }
    Box(Modifier.fillMaxSize().padding(start = u(8f), end = u(10f), top = u(14f), bottom = u(6f))) {
        Column(Modifier.align(Alignment.CenterStart).width(u(72f)), horizontalAlignment = Alignment.CenterHorizontally) {
            // The game's face comes in its own round silver frame (PbrArt); a dark disc stands in until it's read.
            Box(
                Modifier.size(u(62f)).drawBehind {
                    drawCircle(Color(0xFF2D3E46), radius = size.minDimension * 0.46f)
                },
                contentAlignment = Alignment.Center,
            ) { SpeciesIcon(mon.iconAsset, size = u(62f)) }
            if (!mon.isEgg) PbrText(tr("LV {0}", mon.level), u(15f), weight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().padding(start = u(80f)), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val gender = when (mon.genderSymbol) {
                    com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE -> "♂" to Color(0xFF5AAEFF)
                    com.pokedaisy.app.companion.data.GENDER_SYMBOL_FEMALE -> "♀" to Color(0xFFFF7A9C)
                    else -> null
                }
                PbrText(mon.shownName, u(21f), weight = FontWeight.Bold)
                if (gender != null && !mon.isEgg) PbrText(gender.first, u(19f), fill = gender.second)
            }
            if (!mon.isEgg) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u(4f))) {
                Box(
                    Modifier.size(u(26f), u(15f)).drawBehind { drawRoundRect(PbrColors.HpLabel, Offset.Zero, size, CornerRadius(2f * unit)) },
                    contentAlignment = Alignment.Center,
                ) { PbrText(tr("HP"), u(11f), edge = 0.dp) }
                Canvas(Modifier.weight(1f).height(u(13f))) { drawPbrHpBar(mon.hp, mon.maxHp, unit) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (mon.heldItemId != 0) PbrText(bagItemName(mon.heldItemId), u(14f), fill = PbrColors.Muted, weight = FontWeight.Bold, edge = 0.dp)
                }
                if (!mon.isEgg) PbrText("${mon.hp}/${mon.maxHp}", u(18f), weight = FontWeight.Bold)
            }
        }
    }
}

/** The game's HP bar: a dark trough with rounded ends, the HP's colour filling it. */
internal fun DrawScope.drawPbrHpBar(hp: Int, maxHp: Int, unit: Float) {
    val cr = CornerRadius(2f * unit)
    drawRoundRect(Color(0xFF3C3326), Offset.Zero, size, cr)
    drawRoundRect(Color(0xFF6E6E6E), Offset.Zero, size, cr, style = Stroke(1.2f * unit))
    val frac = if (maxHp <= 0) 0f else (hp.toFloat() / maxHp).coerceIn(0f, 1f)
    if (frac > 0f) {
        val inner = Rect(Offset.Zero, size).deflate(1.8f * unit)
        val c = when { frac > 0.5f -> PbrColors.HpGreen; frac > 0.2f -> PbrColors.HpYellow; else -> PbrColors.HpRed }
        drawRoundRect(
            Brush.verticalGradient(listOf(lerp(c, Color.White, 0.35f), c, lerp(c, Color.Black, 0.15f)), inner.top, inner.bottom),
            inner.topLeft, Size(maxOf(inner.height, inner.width * frac), inner.height), CornerRadius(1f * unit),
        )
    }
}
