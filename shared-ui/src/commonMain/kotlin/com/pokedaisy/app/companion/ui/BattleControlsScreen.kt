package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.isSpecified
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.pixelFontFamily
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.isDsGame
import com.pokedaisy.app.companion.data.isGen2
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.data.isGen1
import com.pokedaisy.app.companion.data.DamageRange
import com.pokedaisy.app.companion.data.TurnOutcome
import com.pokedaisy.app.companion.data.battleHasBag
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource

/**
 * Gen 4 (Platinum) style touch battle controls: party-health ball strips
 * (yours top-left, a trainer's top-right), INFO/SUGGESTIONS centred above
 * a big FIGHT button + three smaller BAG/RUN/
 * POKéMON buttons, or a 2x2 move grid with the effectiveness multiplier
 * shown right on each card — as opposed to [BattleInfoScreen]'s information-dense
 * HP/matchup view (reached via the INFO button here; `CompanionScreen` owns
 * that toggle). See PLAN.md Phase 5; this screen is only offered
 * while it's actually the player's turn.
 */
@Composable
fun BattleControlsScreen(
    activeMon: MonView?,
    battleInput: BattleInput?,
    battleInputState: Int,
    party: List<MonView> = emptyList(),
    modifier: Modifier = Modifier,
    showHints: Boolean = true,
    onShowInfo: () -> Unit = {},
    onShowSuggestions: () -> Unit = {},
    /** A trainer battle's whole opposing party (empty in a wild battle). */
    foeParty: List<MonView> = emptyList(),
    /** The foe on the field, for the POKéMON pane's recommendation. */
    foe: MonView? = null,
    /** The player's battlers on the field (their party cards say OUT). */
    active: List<MonView> = emptyList(),
    /** ONE-TAP MOVES (SETTINGS): the action menu shows the moves where FIGHT is. */
    oneTapMoves: Boolean = false,
    /** BATTLE COACH (SETTINGS): the advice line, the foe card, each move's turn result and the better switch-in ([oneTapNumbers]). */
    battleCoach: Boolean = false,
    /** BATTLE STYLE (SETTINGS): GEN 5 draws [Gen5BattleControls] instead (never on Yellow, which keeps its own look). */
    style: com.pokedaisy.app.companion.BattleStyle = com.pokedaisy.app.companion.BattleStyle.GEN4,
    /** BATTLE INFO off: no INFO / SUGGESTIONS buttons. */
    battleInfo: Boolean = true,
    /** RUN was picked: the pane stays up until the battle ends, with no "Waiting for your turn" (there's no turn coming). */
    ranAway: Boolean = false,
    /** A single battle: the moves show BATTLE HINTS' numbers against [foe] (damage, hits to faint it, BEST). */
    singleBattle: Boolean = false,
    /** Hold to preview's card as if move / party slot [previewHeld] were held (screenshot tests can't hold a finger). */
    previewHeld: Int? = null,
    /** A double battle's foes on the field ([com.pokedaisy.app.companion.data.SnapshotView.battleOpponent]), for the target picker. */
    foesOut: List<MonView> = emptyList(),
    /** A double battle's second Pokémon is choosing ([ActionButtons]' runIsBack). */
    secondChoosing: Boolean = false,
) {
    // Two screens, a DS / 3DS game: its D-pad comes down to these buttons ([com.pokedaisy.app.companion.BattleButtons]).
    com.pokedaisy.app.companion.LocalBattleMenu.current?.let { tell ->
        // (A party the companion can't pick from is the game's own screen.)
        val menu = if (battleInputState == BATTLE_INPUT_PARTY_OPEN && battleInput?.canSwitch != true) com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
            else battleInputState
        androidx.compose.runtime.DisposableEffect(menu) {
            tell(menu)
            onDispose { tell(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE) }
        }
    }
    // A double battle's target screen: the companion's own picker, whatever BATTLE STYLE says.
    val targetScreen = rememberTargetScreen(battleInput, battleInputState)
    if (targetScreen != null) {
        val gen5 = style == com.pokedaisy.app.companion.BattleStyle.GEN5 && !gen1Buttons
        return Box(modifier.fillMaxSize().then(if (gen5) Modifier.padding(12.dp) else Modifier)) {
            TargetPicker(
                targetScreen, foesOut, active, activeMon?.moves?.firstOrNull { it.id == targetScreen.move },
                battleInput, rememberBattleInputBusy(battleInput), showHints, onDark = gen5,
            )
        }
    }
    // Battle Revolution: the game's own glass menu, whatever BATTLE STYLE says (it has no DS touch screen to follow).
    if (com.pokedaisy.app.companion.data.battleRevolution) {
        return PbrBattleControls(activeMon, battleInput, battleInputState, modifier, showHints, onShowInfo, onShowSuggestions, battleInfo, party, foe, active)
    }
    if (style == com.pokedaisy.app.companion.BattleStyle.GEN5 && !gen1Buttons) {
        return Gen5BattleControls(
            activeMon, battleInput, battleInputState, party, modifier, showHints,
            onShowInfo, onShowSuggestions, foeParty, foe, active, oneTapMoves, battleCoach, battleInfo, ranAway,
            numbersFoe = foe.takeIf { singleBattle }, previewHeld = previewHeld, runIsBack = secondChoosing,
        )
    }
    // battleInput.busy flips the instant a tap queues a synthetic press
    // sequence and back once the game has actually caught up (see
    // BattleInputController) - polled rather than read directly since it's a
    // plain field, not a Compose State, and this is the one place that needs
    // to react to it moment-to-moment (buttons dim + the processing dots
    // below appear) to mask the real lag between a tap and the ROM noticing.
    val busy = rememberBattleInputBusy(battleInput)
    // The foe the moves' numbers are worked out against: a single battle's only.
    val numbersFoe = foe.takeIf { singleBattle }
    // POKéMON on the action menu opens our own party pane (where the game
    // supports switchTo); the game's party screen only opens once a mon is picked.
    var choosingMon by remember { mutableStateOf(false) }
    // FIGHT opens our move grid at once, from the moves already read - no wait for the game's
    // move screen; a move then picks FIGHT and itself in one go, CANCEL just closes the grid.
    var choosingMove by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(battleInputState) {
        if (battleInputState != BATTLE_INPUT_ACTION_SELECT) choosingMon = false
        if (battleInputState != BATTLE_INPUT_ACTION_SELECT) choosingMove = false
    }
    val movesKnown = activeMon?.moves?.isNotEmpty() == true
    val canSwitch = battleInput?.canSwitch == true
    val menuOnCompanion = battleInput?.menuOnCompanion == true
    // The POKéMON pane is the party screen, full height: no strips or INFO / SUGGESTIONS over it.
    val picking = (battleInputState == BATTLE_INPUT_ACTION_SELECT && choosingMon) ||
        (battleInputState == BATTLE_INPUT_PARTY_OPEN && canSwitch)
    // BATTLE COACH: the coach's line takes the party balls' row on the action menu, so it shows on every screen size
    // without taking the cards' room; its foe card and turn results go with the moves (ONE-TAP MOVES' or FIGHT's).
    val coachNumbers = rememberOneTapNumbers(activeMon, numbersFoe, party, active, battleCoach)
    val coach = if (!gen1Buttons && battleInputState == BATTLE_INPUT_ACTION_SELECT && !choosingMove && !picking) coachNumbers?.coach else null
    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // The coach's line keeps the FOE TEAM's balls at its end in a trainer battle.
            if (coach != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CoachRow(coach, Modifier.weight(1f))
                if (foeParty.isNotEmpty()) PartyBallRow(foeParty, ball = 22.dp, mirrored = true)
                // A wild shiny foe keeps its plate beside the coach's line, as it has beside the party balls.
                else if (foe?.shiny == true) ShinyPlate()
            }
            // In every other sub-state (action-select, move-select, ...) -
            // matches the in-game reference, where these strips never
            // disappear while the battle menu is up. The foe's only in a
            // trainer battle, mirrored: its first Pokémon at the right edge.
            else if (!picking) Row(
                modifier = Modifier.fillMaxWidth().height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Yours bigger than the foe's: it's the one you act on.
                PartyBallRow(party, ball = 34.dp)
                Spacer(Modifier.weight(1f))
                if (foeParty.isNotEmpty()) PartyBallRow(foeParty, ball = 22.dp, mirrored = true)
                // A wild battle has no foe balls there: a shiny foe's plate takes the spot.
                else if (foe?.shiny == true) ShinyPlate()
            }
            if (!picking) Spacer(Modifier.height(6.dp))
            // INFO / SUGGESTIONS centred above FIGHT, in every state but the
            // POKéMON pane: not part of the in-game menu, they only open their
            // own panes (no synthetic input), so they never wait on `busy`.
            if (!picking && battleInfo) Row(
                modifier = Modifier.fillMaxWidth().height(40.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                PlatinumButton(
                    fill = InfoPurple, frame = InfoPurpleDark,
                    modifier = Modifier.width(96.dp).fillMaxHeight(), contentPadding = PaddingValues(0.dp),
                    onClick = onShowInfo,
                ) { ButtonLabel(tr("INFO"), 24.sp) }
                PlatinumButton(
                    fill = SuggestGold, frame = SuggestGoldDark,
                    modifier = Modifier.width(150.dp).fillMaxHeight(), contentPadding = PaddingValues(0.dp),
                    onClick = onShowSuggestions,
                ) { ButtonLabel(tr("SUGGESTIONS"), 22.sp, ink = com.pokedaisy.app.companion.TextShadows.ink(buttonContent, SuggestGold)) }
            }
            if (!picking && battleInfo) Spacer(Modifier.height(8.dp))
            AnimatedContent(
                // The action menu and the moves are one pane: the buttons slide away over the moves (below).
                targetState = if (battleInputState == BATTLE_INPUT_MOVE_SELECT) BATTLE_INPUT_ACTION_SELECT else battleInputState,
                // LIGHT COMPANION: a cut, so a slow device draws one pane, not two crossfading for 180 ms.
                transitionSpec = {
                    if (com.pokedaisy.app.companion.ReduceMotion.still) EnterTransition.None togetherWith ExitTransition.None
                    else fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "battle-controls-state",
            ) { state ->
                when (state) {
                    BATTLE_INPUT_ACTION_SELECT -> if (choosingMon) {
                        PartyPicker(party, foe, active, battleInput, busy, showHints, onBack = { choosingMon = false }, previewHeld = previewHeld, numbersFoe = numbersFoe)
                    } else {
                        // FIGHT: the buttons leave by the nearest edge and the moves are there underneath. The game's own
                        // FIGHT (a real button) opens them the same way.
                        val open = choosingMove || battleInputState == BATTLE_INPUT_MOVE_SELECT
                        val opened by androidx.compose.animation.core.animateFloatAsState(
                            if (open) 1f else 0f,
                            if (com.pokedaisy.app.companion.ReduceMotion.still || androidx.compose.ui.platform.LocalInspectionMode.current) androidx.compose.animation.core.snap()
                            else tween(MENU_SLIDE_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            label = "battle-menu",
                        )
                        Box(Modifier.fillMaxSize().clipToBounds()) {
                            if (open || opened > 0f) MoveGrid(
                                activeMon?.moves.orEmpty(), battleInput, busy, showHints,
                                you = activeMon, foe = numbersFoe, previewHeld = previewHeld, numbers = coachNumbers,
                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                    alpha = opened
                                    scaleX = 0.94f + 0.06f * opened
                                    scaleY = 0.94f + 0.06f * opened
                                },
                                onCancel = if (battleInputState == BATTLE_INPUT_ACTION_SELECT) ({ choosingMove = false }) else null,
                            )
                            if (opened < 1f) ActionButtons(
                                activeMon, battleInput, busy, showHints, oneTapMoves, numbersFoe = numbersFoe, coach = coachNumbers,
                                runIsBack = secondChoosing,
                                // HIDE BATTLE MENU: the game's own FIGHT / POKéMON, so the D-pad, A and B act on what's shown.
                                onFight = if (movesKnown && !menuOnCompanion) ({ choosingMove = true }) else null,
                                onPokemon = if (canSwitch && !menuOnCompanion) ({ choosingMon = true }) else null,
                                modifier = Modifier.fillMaxSize(), out = opened,
                            )
                            // No taps while they slide: a disabled button would dim on its way out.
                            if (opened > 0f && opened < 1f) Box(
                                Modifier.fillMaxSize().pointerInput(Unit) {
                                    awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                                },
                            )
                        }
                    }
                    // The game's own party screen (opened by a pick here, by the
                    // game after a faint, or from the game itself): pick from ours.
                    BATTLE_INPUT_PARTY_OPEN -> if (canSwitch) {
                        PartyPicker(party, foe, active, battleInput, busy, showHints, onBack = { battleInput?.back() }, previewHeld = previewHeld, numbersFoe = numbersFoe)
                    } else {
                        BackOnlyButton(battleInput, busy)
                    }
                    // The real Bag/Party screen is up (a separate CB2, not part
                    // of this Compose tree) - the only thing to offer here is a
                    // way back, since we have no visibility into what's on that
                    // screen.
                    BATTLE_INPUT_BAG_OPEN -> BackOnlyButton(battleInput, busy)
                    // The controller auto-sends a second A to accept the game's
                    // own default target here (see BattleInputController) -
                    // nothing for the user to tap, just a status so the screen
                    // doesn't look stuck.
                    BATTLE_INPUT_TARGET_SELECT -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(tr("Confirming target…"), color = cardMuted, fontSize = 22.sp)
                    }
                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (!ranAway) Text(tr("Waiting for your turn…"), color = cardMuted, fontSize = 22.sp)
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = busy,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center),
        ) { ProcessingBall() }
    }
}

/** The action buttons sliding off over the moves. */
private const val MENU_SLIDE_MS = 280

/** The game's cursor in the battle menu on screen, for a button to show where it is - once the player has moved it (a
 * ring on FIGHT every turn would say nothing), or at once while the game's menu is hidden ([BattleInput.menuOnCompanion]).
 * -1 till then. Polled like [rememberBattleInputBusy]. */
@Composable
internal fun rememberBattleCursor(battleInput: BattleInput?): Int {
    var shown by remember(battleInput) { mutableStateOf(-1) }
    androidx.compose.runtime.LaunchedEffect(battleInput) {
        var first = -1
        while (battleInput != null) {
            androidx.compose.runtime.withFrameMillis { }
            val now = battleInput.menuCursor
            if (first < 0) first = now
            // The game's menu off its screen: these buttons are the menu, so its cursor shows from the start.
            if (now >= 0 && (shown >= 0 || now != first || battleInput.menuOnCompanion)) shown = now
        }
    }
    return shown
}

/** Polls [BattleInput.targetScreen] into Compose state while the game reports its target screen; null otherwise. */
@Composable
private fun rememberTargetScreen(battleInput: BattleInput?, state: Int): com.pokedaisy.app.companion.data.TargetScreen? {
    var shown by remember(battleInput) { mutableStateOf<com.pokedaisy.app.companion.data.TargetScreen?>(null) }
    androidx.compose.runtime.LaunchedEffect(battleInput, state) {
        if (battleInput == null || state != BATTLE_INPUT_TARGET_SELECT || !battleInput.doubles) { shown = null; return@LaunchedEffect }
        while (true) {
            battleInput.targetScreen?.let { shown = it }
            androidx.compose.runtime.withFrameMillis { }
        }
    }
    return shown.takeIf { state == BATTLE_INPUT_TARGET_SELECT }
}

/** Polls [BattleInput.busy] into Compose state - it's a plain field updated
 * from the emulator thread, not a Flow/State, so this is the one spot that
 * needs to notice it change moment-to-moment. 60fps-ish is plenty for a
 * visual dim/undim; far cheaper than wiring a whole new observable path
 * through EmulatorEngine for what's ultimately a cosmetic affordance. */
@Composable
internal fun rememberBattleInputBusy(battleInput: BattleInput?): Boolean {
    val flow = battleInput?.busyFlow
    if (flow != null) return flow.collectAsState().value
    var busy by remember(battleInput) { mutableStateOf(battleInput?.busy ?: false) }
    androidx.compose.runtime.LaunchedEffect(battleInput) {
        // Once per frame (not a delay() timer): paused along with rendering,
        // and it follows a test's frame clock.
        while (battleInput != null) {
            androidx.compose.runtime.withFrameMillis { }
            busy = battleInput.busy
        }
    }
    return busy
}

/** "Your tap registered, the game just hasn't caught up yet" - a rocking
 * Poké Ball in a small white window, centred over the (dimmed) controls,
 * shown only while [BattleInput.busy]: the lag between a tap and the ROM
 * reacting (queued synthetic button presses take several real frames to
 * land - see BattleInputController), e.g. between FIGHT and the move list. */
@Composable
internal fun ProcessingBall() {
    val m = rememberGbaTextMetrics()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .drawBehind {
                val px = m.u.toPx()
                drawLayeredBox(OptionColors.titleLayers.inPx(px), OptionColors.titleFill, radius = 4 * px)
            }
            .padding(m.u * 8),
    ) { RockingPokeBall(Modifier.size(m.u * 24)) }
}

/** One pokéball per team member, dim/gray once that member has fainted - the
 * party-health strip in the corner of the in-game battle menu. [mirrored]
 * (the foe's, top-right) runs right to left, so the empty slots sit inwards. Drawn rather than a bitmap asset: cheap, and scales cleanly at the
 * small size this reads at. */
/** The battle screen's SHINY: amber letters between two sparkles on pale gold, the row's height, a gold frame. */
@Composable
private fun ShinyPlate() {
    Row(
        Modifier.fillMaxHeight().clip(PixelRoundedShape(4.dp)).background(ShinyGold).padding(2.dp)
            .clip(PixelRoundedShape(3.dp)).background(ShinyPale).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PixelIcon(PixelIcons.sparkle, ShinyGold, Modifier.size(14.dp))
        Text(tr("SHINY"), color = ShinyAmber, fontSize = 22.sp, fontFamily = pixelFontFamily(), maxLines = 1, softWrap = false)
        PixelIcon(PixelIcons.sparkle, ShinyGold, Modifier.size(14.dp))
    }
}

@Composable
private fun PartyBallRow(party: List<MonView>, ball: Dp, modifier: Modifier = Modifier, mirrored: Boolean = false) {
    // Six slots, like the game: a ball per member, grey discs for the empty ones.
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(ball / 4), verticalAlignment = Alignment.CenterVertically) {
        for (slot in 0 until 6) {
            val i = if (mirrored) 5 - slot else slot
            val mon = party.getOrNull(i)
            if (mon != null) PokeballDot(alive = mon.hp > 0, dotSize = ball)
            else PixelArt(PixelIcons.disc, mapOf('K' to Color(0xFF8A8A8A), 'G' to Color(0xFFA8A8A8)), Modifier.size(ball))
        }
    }
}

/** A pixel-art Poké Ball; a fainted member's is greyed out. */
@Composable
internal fun PokeballDot(alive: Boolean, dotSize: Dp = 26.dp) {
    val palette = if (alive) {
        mapOf('K' to Color(0xFF202020), 'R' to Color(0xFFE83028), 'W' to Color.White, 'H' to Color(0xFFF8A8A0))
    } else {
        mapOf('K' to Color(0xFF585860), 'R' to Color(0xFF9898A0), 'W' to Color(0xFFC8C8D0), 'H' to Color(0xFFB0B0B8))
    }
    PixelArt(PixelIcons.pokeBall, palette, Modifier.size(dotSize))
}

@Composable
private fun ActionButtons(
    activeMon: MonView?,
    battleInput: BattleInput?,
    busy: Boolean,
    showHints: Boolean,
    oneTapMoves: Boolean,
    /** FIGHT opens the companion's move grid without the game's; null = the game's FIGHT. */
    onFight: (() -> Unit)? = null,
    /** POKéMON opens the companion's party pane instead of the game's; null = the game's. */
    onPokemon: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** 0..1: how far the buttons have slid off, each by its nearest edge (FIGHT opening the moves). */
    out: Float = 0f,
    /** ONE-TAP MOVES' cards: the single battle's foe for their coach ([rememberMoveNumbers]). */
    numbersFoe: MonView? = null,
    /** BATTLE COACH's coach (null = off): the strip over ONE-TAP MOVES' cards, their turn results, the switch-in on POKéMON. */
    coach: OneTapNumbers? = null,
    /** A double battle's second Pokémon is choosing: the game's RUN is its CANCEL there, back to the first one's command. */
    runIsBack: Boolean = false,
) {
    val enabled = battleInput != null && !busy
    val runWord = if (runIsBack) tr("BACK") else tr("RUN")
    if (gen1Buttons) return Gen1ActionButtons(activeMon, battleInput, enabled, onPokemon, modifier.graphicsLayer { alpha = 1f - out })
    val cursor = rememberBattleCursor(battleInput).takeIf { !busy } ?: -1
    val hasBag = battleHasBag
    val side = PaddingValues(horizontal = 4.dp)
    @Composable fun Bag(place: Modifier, label: TextUnit = 36.sp) = PlatinumButton(
        fill = HgOrange, frame = HgOrangeLow,
        modifier = place.graphicsLayer { translationX = -out * size.width * 1.4f },
        enabled = enabled, battleButton = true, highlighted = cursor == 1, contentPadding = side, pressesGame = true, onClick = { battleInput?.selectAction(1) },
    ) { ButtonLabel(tr("BAG"), label, outlined = true) }
    @Composable fun Run(place: Modifier, label: TextUnit = 36.sp) = PlatinumButton(
        fill = HgBlue, frame = HgBlueLow,
        modifier = place.graphicsLayer { translationY = out * size.height * 1.5f },
        enabled = enabled, battleButton = true, highlighted = cursor == 3, contentPadding = side, pressesGame = true, onClick = { battleInput?.selectAction(3) },
    ) { ButtonLabel(runWord, label, outlined = true) }
    @Composable fun Pokemon(place: Modifier, label: TextUnit = 30.sp, suggest: MonView? = null) = PlatinumButton(
        fill = HgGreen, frame = HgGreenLow,
        modifier = place.graphicsLayer { translationX = out * size.width * 1.4f },
        enabled = enabled, battleButton = true, highlighted = cursor == 2, contentPadding = side, pressesGame = onPokemon == null,
        onClick = { onPokemon?.invoke() ?: battleInput?.selectAction(2) },
    ) {
        // ONE-TAP MOVES: the party's better switch-in rides on the button, its word a step smaller beside it.
        if (suggest == null) ButtonLabel(tr("POKéMON"), label, outlined = true)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MonIcon(suggest, size = 40.dp)
            ButtonLabel(tr("POKéMON"), label * (if (LocalShortCompanion.current) 0.62f else 0.8f), outlined = true)
        }
    }
    if (oneTapMoves) {
        val (damage, best) = rememberMoveNumbers(activeMon?.moves.orEmpty(), activeMon, numbersFoe, showHints)
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
        val strip = stripShown(coach)
        val compact = stripCompact(maxHeight, LocalShortCompanion.current)
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(MOVE_BAR_GAP)) {
        // Over the moves: the foe, who moves first and its hardest hit (one line where the pane is short).
        if (strip) coach?.let { OneTapStrip(it, compact = compact) }
    // ONE-TAP MOVES: the moves themselves where FIGHT was - a tap opens FIGHT and picks
    // the move in one go (BattleInput.selectMove from the action menu).
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in 0..1) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0..1) {
                    val idx = row * 2 + col
                    MoveCard(activeMon?.moves?.getOrNull(idx), battleInput, idx, busy, showHints, modifier = Modifier.focusStart(idx == 0).weight(1f).fillMaxHeight(),
                        damage = damage.getOrNull(idx), best = idx == best, outcome = coach?.outcomes?.getOrNull(idx))
                }
            }
        }
            // Where the strip goes to one line the pane is short: BAG / RUN / POKéMON give the cards some of their height.
            Row(Modifier.fillMaxWidth().height(moveBarHeight(compact)), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                battleInput?.lastBall?.let { ball -> LastBallButton(ball, enabled, Modifier.fillMaxHeight().aspectRatio(1f)) { battleInput.throwBall() } }
                battleInput?.undoTurns?.takeIf { it > 0 }?.let { n -> UndoTurnButton(n, enabled, Modifier.fillMaxHeight().aspectRatio(1f)) { battleInput.undoTurn() } }
                if (hasBag) Bag(Modifier.weight(1f).fillMaxHeight(), if (compact) 28.sp else 36.sp)
                Run(Modifier.weight(1f).fillMaxHeight(), if (compact) 28.sp else 36.sp)
                // With LAST BALL's square in the row, POKéMON's word takes a step down to fit.
                Pokemon(Modifier.weight(1f).fillMaxHeight(), if (battleInput?.lastBall != null || compact) 24.sp else 30.sp, suggest = coach?.switchTo)
            }
        }
        }
        return
    }
    // HeartGold's layout and proportions, a DS pixel being [ds]: FIGHT over the four move places, BAG and POKéMON in the bottom
    // corners, RUN between them a little lower, and not cut off by the screen's edge as the game's is. The height a button can
    // take comes from the width, so a tall pane leaves room rather than stretching them.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val ds = minOf(maxWidth / HG_WIDTH, maxHeight / HG_HEIGHT)
        // Widths go on past HeartGold's where the pane has room for it (a short, wide screen), not as far as they'd stretch.
        val wide = minOf(maxWidth / HG_WIDTH, ds * HG_MAX_WIDEN)
        val runDrop = if (hasBag) ds * 8 else 0.dp
        val bottomRow = ds * 46 + runDrop
        // HeartGold's cursor on FIGHT frames the whole panel above BAG / RUN / POKéMON, edge to edge, not the button.
        val fightInteraction = remember { MutableInteractionSource() }
        val fightFocused by fightInteraction.collectIsFocusedAsState()
        val panelCursor = fightFocused || cursor == 0
        val panelPulse = if (panelCursor) rememberDsCursorPulse(1) else 0f
        androidx.compose.runtime.CompositionLocalProvider(LocalHgPixel provides ds) {
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(maxHeight - bottomRow - ds * 3)
                .drawWithContent { drawContent(); if (panelCursor && out < 0.01f) drawHgCursor(ds.toPx(), panelPulse, insideOf = 1) },
        ) {
            Column(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - out }, verticalArrangement = Arrangement.spacedBy(ds * 2)) {
                repeat(2) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(ds * 2)) {
                        repeat(2) { BattlePlaceholder(Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
            // The active mon's mini icon sits to the left of the word, like the game.
            PlatinumButton(
                fill = HgRed, frame = HgRedLow,
                // The D-pad (the companion's window) starts on FIGHT, like the game's cursor.
                // HeartGold's 208 x 88, never wider (the user's call: stretched past it, it read too wide).
                modifier = Modifier.align(Alignment.Center).focusStart(true).width(ds * 208).height(ds * 88)
                    .graphicsLayer { translationY = -out * size.height * 1.8f },
                enabled = enabled, battleButton = true, highlighted = cursor == 0,
                interactionSource = fightInteraction, ownCursor = false,
                pressesGame = onFight == null, onClick = { onFight?.invoke() ?: battleInput?.selectAction(0) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MonIcon(activeMon, size = 48.dp)
                    ButtonLabel(tr("FIGHT"), 52.sp, outlined = true)
                }
            }
            // LAST BALL: the last ball thrown, in one tap (BattleBall.kt), over the panel's corner left of FIGHT.
            battleInput?.lastBall?.let { ball ->
                LastBallButton(
                    ball, enabled, Modifier.align(Alignment.TopStart).size(ds * LAST_BALL_SIZE)
                        .graphicsLayer { translationX = -out * size.width * 2f },
                ) { battleInput.throwBall() }
            }
            // UNDO TURN: back to an earlier turn's menu (GameBattleUndo), over the panel's other corner.
            battleInput?.undoTurns?.takeIf { it > 0 }?.let { n ->
                UndoTurnButton(
                    n, enabled, Modifier.align(Alignment.TopEnd).size(ds * LAST_BALL_SIZE)
                        .graphicsLayer { translationX = out * size.width * 2f },
                ) { battleInput.undoTurn() }
            }
        }
        // Without a BAG (Elite Redux) RUN and POKéMON sit level.
        Row(
            Modifier.align(Alignment.BottomCenter).width(wide * 254).height(bottomRow),
            horizontalArrangement = if (hasBag) Arrangement.SpaceBetween else Arrangement.spacedBy(wide * 6, Alignment.CenterHorizontally),
        ) {
            val button = Modifier.width(wide * 82).height(ds * 46)
            // A label narrows to its button (the RG DS's are small, and a word can be longer in another language).
            fun fit(word: String, size: Float) = minOf(size, (wide.value * 82 - HG_LABEL_ROOM) / (word.length * PIXEL_FONT_LETTER)).sp
            if (hasBag) Bag(button.align(Alignment.Top), fit(tr("BAG"), 36f))
            Run(button.align(Alignment.Bottom), fit(runWord, 36f))
            Pokemon(button.align(Alignment.Top), fit(tr("POKéMON"), 30f))
        }
        }
    }
}

/** LAST BALL's button: [ball]'s own icon on a white face, how many are left in its corner. Throws it without the bag. */
@Composable
private fun LastBallButton(ball: com.pokedaisy.app.companion.data.ItemView, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = tr("LAST BALL")
    PlatinumButton(
        fill = LastBallFace, frame = LastBallFrame,
        modifier = modifier.semantics { contentDescription = label }, enabled = enabled, battleButton = true,
        contentPadding = PaddingValues(2.dp), pressesGame = true, onClick = onClick,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val h = maxHeight
            Box(Modifier.align(Alignment.Center)) { LastBallIcon(ball, h * 0.62f) }
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 2.dp)) {
                ButtonLabel("${ball.quantity}", (h.value * 0.32f).sp, outlined = true)
            }
        }
    }
}

/** [ball]'s own icon from the ROM (Ruby / Sapphire: the battle's ball sprite); a drawn ball where there's none. */
@Composable
internal fun LastBallIcon(ball: com.pokedaisy.app.companion.data.ItemView, size: Dp) {
    val icon = ball.iconAsset ?: com.pokedaisy.app.companion.data.Gen3BallArt.ballAsset(ball.itemId)
    if (icon != null) ItemIcon(icon, size = size, centerArt = true)
    else PokeballDot(alive = true, dotSize = size * 0.8f)
}

/** UNDO TURN's button: a back arrow, how many turns it can go back in its corner. */
@Composable
internal fun UndoTurnButton(turns: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = tr("UNDO TURN")
    PlatinumButton(
        fill = UndoFace, frame = UndoFrame,
        modifier = modifier.semantics { contentDescription = label }, enabled = enabled, battleButton = true,
        contentPadding = PaddingValues(2.dp), pressesGame = false, onClick = onClick,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val h = maxHeight
            PixelIcon(PixelIcons.arrowBack, Color.White, Modifier.align(Alignment.Center).size(h * 0.5f))
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 2.dp)) {
                ButtonLabel("$turns", (h.value * 0.32f).sp, outlined = true)
            }
        }
    }
}

internal val UndoFace = Color(0xFF8C78C0)
internal val UndoFrame = Color(0xFF584888)

/** LAST BALL's size in the HeartGold layout, in DS pixels: a corner of the panel round FIGHT. */
private const val LAST_BALL_SIZE = 38

internal val LastBallFace = Color(0xFFF2F0E8)
internal val LastBallFrame = Color(0xFF7A7870)

/** A DS pixel of the battle pane (HeartGold's layout), for its buttons' cursor; Unspecified outside it. */
internal val LocalHgPixel = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.ui.unit.Dp.Unspecified }

@Composable
internal fun MoveGrid(
    moves: List<MoveView>,
    battleInput: BattleInput?,
    busy: Boolean,
    showHints: Boolean,
    modifier: Modifier = Modifier,
    /** The grid was opened by us (FIGHT not sent yet): CANCEL / BACK just close it; null = press B. */
    onCancel: (() -> Unit)? = null,
    /** ONE-TAP MOVES' two-line cards, names fitted (BATTLE BUTTONS' smaller window). */
    compact: Boolean = false,
    /** A single battle's two battlers: each card's numbers (BATTLE HINTS on), as the FIGHT list over the game has them. */
    you: MonView? = null, foe: MonView? = null,
    /** Hold to preview's card as if move [previewHeld] were held (the screenshot tests: they can't hold a finger down). */
    previewHeld: Int? = null,
    /** BATTLE COACH's numbers (null = off): the foe card over the moves and each card's turn result. */
    numbers: OneTapNumbers? = null,
) {
    CompanionBackHandler(enabled = battleInput != null && !busy) { onCancel?.invoke() ?: battleInput?.back() }
    if (gen1Buttons) return Gen1MoveList(moves, battleInput, busy, showHints, modifier, onCancel, compact)
    // Opened by us ([onCancel]), the game is still on its action menu: its cursor is an action's, not a move's.
    val cursor = rememberBattleCursor(battleInput).takeIf { !busy && onCancel == null } ?: -1
    val (damage, best) = rememberMoveNumbers(moves, you, foe, showHints)
    // Hold to preview: where the numbers show (BATTLE HINTS, a single battle's two battlers).
    val canPreview = showHints && you != null && foe != null
    val (held, shown) = rememberHeldRow(canPreview, previewHeld)
    Box(modifier.fillMaxSize()) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val compactStrip = stripCompact(maxHeight, LocalShortCompanion.current)
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // BATTLE COACH: the foe card over the moves (one line where the pane is short).
        numbers?.takeIf { stripShown(it) && !compact }?.let { OneTapStrip(it, compact = compactStrip) }
        for (row in 0..1) {
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (col in 0..1) {
                    val idx = row * 2 + col
                    // The D-pad (the companion's window) starts on the first move.
                    MoveCard(moves.getOrNull(idx), battleInput, idx, busy, showHints, modifier = Modifier.focusStart(idx == 0).weight(1f).fillMaxHeight()
                        .holdRow(canPreview && moves.getOrNull(idx) != null, idx, held), compact = compact, highlighted = cursor == idx,
                        damage = damage.getOrNull(idx), best = idx == best, outcome = numbers?.outcomes?.getOrNull(idx))
                }
            }
        }
        // Wide blue CANCEL bar, matching the in-game move-select screen's own
        // cancel button (color + label) rather than a plain generic "BACK" pill.
        PlatinumButton(
            fill = HgBlue, frame = HgBlueLow,
            modifier = Modifier.fillMaxWidth().height(moveBarHeight(compactStrip)),
            enabled = battleInput != null && !busy,
            // ONE-TAP's row's room and sizes: no padding over or under the word (8 dp each way left a 46 dp bar 30 dp for a
            // 34 sp label, cut in half), its BAG / RUN size where the bar is the short one.
            contentPadding = if (LocalShortCompanion.current) PaddingValues(0.dp) else PaddingValues(horizontal = 8.dp),
            pressesGame = onCancel == null, onClick = { onCancel?.invoke() ?: battleInput?.back() },
        ) { ButtonLabel(tr("CANCEL"), if (LocalShortCompanion.current) 24.sp else if (compactStrip) 28.sp else 34.sp, outlined = true) }
    }
    }
        // The card over the row away from the held move.
        if (shown != null) MoveWhatIfCard(
            moves, shown, you, foe, rememberGbaTextMetrics(), Modifier.fillMaxWidth().align(awayFrom(shown, 2)),
        )
    }
}

/**
 * Who to send in: the PARTY tab's own slots - the game's party screen - with
 * the game's cursor on SUGGESTIONS' top pick against the foe (BATTLE HINTS on,
 * tagged BEST), else on the one already battling (tagged OUT). Tapping a slot
 * has the app pick it in the game's own party menu ([BattleInput.switchTo]);
 * fainted mons, eggs and the one that's out can't be picked. Below, the game's
 * prompt and CANCEL, which runs [onBack].
 */
@Composable
internal fun PartyPicker(
    party: List<MonView>,
    foe: MonView?,
    active: List<MonView>,
    battleInput: BattleInput?,
    busy: Boolean,
    showHints: Boolean,
    onBack: () -> Unit,
    /** Hold to preview's card as if slot [previewHeld] were held (the screenshot tests). */
    previewHeld: Int? = null,
    /** A single battle's foe ([foe] when there's one on each side): hold to preview works out a switch-in against it. */
    numbersFoe: MonView? = null,
) {
    CompanionBackHandler(enabled = !busy, onBack = onBack)
    val best = remember(party, foe, active, showHints) { if (showHints) recommendedSwitch(party, foe, active) else null }
    // Hold to preview: a single battle's foe, BATTLE HINTS on, never on the Game Boy (no numbers there); not on the one out.
    val canPreview = showHints && numbersFoe != null && !gen1Buttons
    val (held, shown) = rememberHeldRow(canPreview, previewHeld)
    val cursor = party.indexOfFirst { it == best }.takeIf { it >= 0 } ?: party.indexOfFirst { isOut(it, active, party) }
    val enabled = battleInput != null && !busy
    val m = rememberGbaTextMetrics()
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
        PartyGrid(
            party, selected = cursor, sound = false,
            onSlotClick = { mon -> if (enabled && canSendIn(mon, active, party)) battleInput?.sendIn(mon, party) },
            modifier = Modifier.fillMaxSize(),
            slotModifier = { i -> Modifier.holdRow(canPreview && party.getOrNull(i)?.let { canSendIn(it, active, party) } == true, i, held) },
        ) { mon ->
            val tag = when {
                mon == best -> tr("BEST") to SuggestGold
                isOut(mon, active, party) -> tr("OUT") to VerdictGrey
                else -> null
            }
            tag?.let { (text, color) ->
                Box(Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 8.dp)) { VerdictPill(text, color) }
            }
        }
        // The card over the half of the party's six places away from the held one.
        shown?.let { i -> party.getOrNull(i) }?.let { mate ->
            SwitchWhatIfCard(mate, numbersFoe, m, Modifier.fillMaxWidth().align(awayFrom(shown, PARTY_MAX / 2)))
        }
        }
        OptionTitleWindow(tr("Choose a POKéMON."), m) {
            OptionButton(tr("CANCEL"), m, onClick = onBack, enabled = !busy)
        }
    }
}

/** Whether [mon] can be sent in: not fainted, not an egg, not already out (and a real mon to find: a personality of 0 is an
 * unread one, but on a DS / 3DS game, whose party a Pokémon is found in by its place too, [sendIn]). */
internal fun canSendIn(mon: MonView, active: List<MonView>, party: List<MonView> = emptyList()): Boolean =
    !mon.isEgg && mon.hp > 0 && !isOut(mon, active, party) && (mon.personality != 0L || activeGame.isDsGame || activeGame.isN3ds)

/** Sends [mon], one of [party] (the same object: two can be equal), in through the game's party screen. */
internal fun BattleInput.sendIn(mon: MonView, party: List<MonView>) = switchTo(mon.personality, party.indexOfFirst { it === mon })

@Composable
private fun BackOnlyButton(battleInput: BattleInput?, busy: Boolean) {
    CompanionBackHandler(enabled = battleInput != null && !busy) { battleInput?.back() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        PlatinumButton(
            fill = AppColors.slotFillDark, frame = AppColors.slotFrame,
            modifier = Modifier.fillMaxWidth(0.5f).height(56.dp),
            enabled = battleInput != null && !busy,
            pressesGame = true, onClick = { battleInput?.back() },
        ) { ButtonLabel(tr("BACK"), 34.sp) }
    }
}

@Composable
internal fun MoveCard(
    mv: MoveView?,
    battleInput: BattleInput?,
    moveIndex: Int,
    busy: Boolean,
    showHints: Boolean,
    modifier: Modifier = Modifier,
    /** Two lines (BATTLE BUTTONS' small move grid): the type joins the power / PP line. ONE-TAP MOVES draws FIGHT's card. */
    compact: Boolean = false,
    /** The game's cursor is on this move ([rememberBattleCursor]). */
    highlighted: Boolean = false,
    /** BATTLE HINTS' numbers: the share of the foe's HP (and hits to faint it) in PWR's place, and the BEST tag. */
    damage: DamageRange? = null,
    best: Boolean = false,
    /** ONE-TAP MOVES' turn result ([oneTapNumbers]): a tag by BEST, before PP. */
    outcome: TurnOutcome? = null,
) {
    val enabled = mv != null && mv.pp > 0 && battleInput != null && !busy
    // Whole-card color keyed by move type (fill stays a constant pale card
    // color, only the border + type pill change) - matches the reference
    // Gen 4 move-selector sheet. Reuses the same type palette TypeBadge does
    // elsewhere in the app, so a move's color here matches its badge color
    // everywhere else.
    // HeartGold's card: the type's colour round a panel white over beige. A move the Pokémon doesn't have is an empty place.
    if (mv == null) return BattlePlaceholder(modifier)
    val frame = AppColors.typeColors[mv.type] ?: AppColors.slotFrame
    PlatinumButton(
        fill = frame,
        frame = lerp(frame, Color.Black, 0.5f),
        modifier = modifier,
        enabled = enabled,
        battleButton = true, highlighted = highlighted,
        contentPadding = if (modernButtons) PaddingValues(start = MODERN_CARD_EDGE, end = MODERN_CARD_EDGE, top = MODERN_CARD_EDGE, bottom = MODERN_CARD_EDGE + ModernButtons.lift)
            else if (LocalShortCompanion.current) PaddingValues(horizontal = 4.dp, vertical = 0.dp) else PaddingValues(horizontal = 9.dp, vertical = 4.dp),
        pressesGame = true, onClick = { battleInput?.selectMove(moveIndex) },
    ) {
        // VIEW MODERN: a round panel in the button's own shape, in the menus' colours.
        val text = if (modernButtons) OptionColors.label else cardText
        val muted = if (modernButtons) lerp(OptionColors.muted, OptionColors.label, 0.45f) else cardMuted
        val name = if (modernButtons) com.pokedaisy.app.companion.i18n.ModernCase.of(mv.name) else mv.name
        Box(Modifier.fillMaxSize().then(if (modernButtons) Modifier.modernMovePanel(frame) else Modifier.hgMovePanel(lerp(frame, Color.White, 0.4f)).padding(horizontal = 6.dp))) {
            // Name on its own line (the game's own casing, full width), the
            // type under it, then power + per-foe multipliers bottom-left and
            // PP bottom-right. Tight line heights: the three rows have to fit
            // a card a quarter of the landscape grid tall.
            // Bold, with a darker-cream drop shadow like the game's move labels.
            val shadowPx = with(LocalDensity.current) { 2.dp.toPx() }
            val tight = TextStyle(
                fontFamily = pixelFontFamily(), lineHeight = 1.em, fontWeight = if (modernButtons) FontWeight.SemiBold else FontWeight.Bold,
                shadow = if (modernButtons || OptionColors.contrast || com.pokedaisy.app.companion.TextShadows.off) null else Shadow(MoveTextShadow, Offset(shadowPx, shadowPx), 0f),
                // The letters in the middle of their line, the same on every platform (the default shares the room out unevenly).
                lineHeightStyle = if (modernButtons) androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
                ) else null,
            )
            // A short screen (the RG DS): the two lines, smaller - its cards are too short for three.
            val short = LocalShortCompanion.current
            val k = (if (short) SHORT_MOVE_TEXT else 1f) * moveTextScale()
            // VIEW MODERN: a smaller name, about 20 sp, and a larger type tag (the user's call); a short screen's fit as they are.
            val nameK = if (modernButtons && !short) 0.8f else 1f
            // (The pixel fonts' tag keeps whole pixels, and never jumps to RETRO's double size.)
            val tagK = if (modernButtons && !short && !com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel) 1.2f else 1f
            if (compact || short) Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                // Name and PP, then type, power and the multipliers.
                Row(verticalAlignment = if (modernButtons) Alignment.CenterVertically else Alignment.Bottom, modifier = Modifier.fillMaxWidth().then(if (modernButtons) Modifier.weight(1f) else Modifier)) {
                    // A long name (METAL CLAW) steps its size down to fit beside PP rather than being cut.
                    FittedText(name, text, tight, maxSize = (32 * k * nameK).toInt(), minSize = (20 * k * nameK).toInt(), modifier = Modifier.weight(1f).padding(end = 10.dp * k))
                    if (best) { BestMoveTag(); Spacer(Modifier.width(6.dp * k)) }
                    if (outcome != null) { OutcomeTag(outcome); Spacer(Modifier.width(6.dp * k)) }
                    Text(tr("PP {0}", mv.pp), color = text, fontSize = 20.sp * k, style = tight, maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = if (modernButtons) Modifier.weight(1f) else Modifier, horizontalArrangement = Arrangement.spacedBy(6.dp * k)) {
                    TypeBadge(mv.type, fontSize = if (modernButtons) 12.sp else 16.sp * k, grow = tagK)
                    if (damage != null) FittedText(damageWords(damage), text, tight, maxSize = (22 * k).toInt(), minSize = (12 * k).toInt(), modifier = Modifier.weight(1f, fill = false))
                    else Text(tr("PWR {0}", powerLabel(mv.power)), color = muted, fontSize = 22.sp * k, style = tight, maxLines = 1)
                    if (showHints) mv.vs.forEach { v -> MultiplierChip(vsChipLabel(v, mv.vs.size), v.pct, fontSize = 16.sp * k) }
                }
            } else androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            // A card shorter than its text was sized for (BATTLE COACH's strip over the moves) steps the text down with it:
            // the name ran out of the white half and the type tag's second scale climbed into the name.
            val k = k * (maxHeight / FULL_MOVE_CARD_HEIGHT).coerceAtMost(1f)
            // VIEW MODERN's halves are equal, either side of the band between them.
            val band = if (modernButtons) modernBand(maxHeight) else 0.dp
            val upper = if (modernButtons) 0.5f else 0.47f
            // Nunito's capitals sit a hair above their line's middle.
            val nudge = if (modernButtons) 0.5.dp else 0.dp
            Column(modifier = Modifier.fillMaxSize()) {
                // HeartGold's halves: the name on the white, then type, power and PP on the beige; the verdict by the name.
                Row(Modifier.fillMaxWidth().weight(upper).padding(bottom = band), verticalAlignment = Alignment.CenterVertically) {
                    FittedText(name, text, tight, maxSize = (32 * k * nameK).toInt(), minSize = (20 * k * nameK).toInt(), modifier = Modifier.weight(1f).offset(y = nudge * 2))
                    damage?.hitsLabel?.let { VerdictPill(it, VerdictGrey); Spacer(Modifier.width(4.dp)) }
                    if (best) { BestMoveTag(); Spacer(Modifier.width(4.dp)) }
                    // BATTLE COACH: how the turn ends with this move.
                    if (outcome != null) { OutcomeTag(outcome); Spacer(Modifier.width(4.dp)) }
                    if (showHints) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        mv.vs.forEach { v -> MultiplierChip(vsChipLabel(v, mv.vs.size), v.pct, fontSize = 16.sp * k) }
                    }
                }
                Row(Modifier.fillMaxWidth().weight(1f - upper).padding(top = band), verticalAlignment = Alignment.CenterVertically) {
                    TypeBadge(mv.type, fontSize = if (modernButtons) 12.sp else 16.sp * k, grow = tagK)
                    // The numbers step their size down to fit between the type and PP rather than lose the hit count.
                    // The share of the foe's HP in PWR's place (its hit count is a tag up by the name).
                    if (damage != null) Box(Modifier.weight(1f).offset(y = nudge).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        FittedText(damage.label, text, tight, maxSize = (20 * k).toInt(), minSize = (12 * k).toInt())
                    } else Text(
                        tr("PWR {0}", powerLabel(mv.power)), color = muted, fontSize = 20.sp * k, style = tight, maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f).offset(y = nudge),
                    )
                    Text(tr("PP {0}", mv.pp), color = text, fontSize = 20.sp * k, style = tight, maxLines = 1, modifier = Modifier.offset(y = nudge))
                }
            }
            }
        }
    }
}

/** VIEW MODERN's move card's inside: the menus' window, its lower half washed with the move's type. */
private fun Modifier.modernMovePanel(type: Color): Modifier = drawBehind {
    val r = androidx.compose.ui.geometry.CornerRadius(minOf(size.minDimension / 2f, (BUTTON_CORNER - MODERN_CARD_EDGE).toPx()))
    val top = OptionColors.listFill
    // Strong enough to tell from the white half; a pale type (Steel, Ice) takes more.
    val wash = if (OptionColors.dark) 0.3f else (0.42f + (type.luminance() - 0.3f) * 0.8f).coerceIn(0.42f, 0.55f)
    val low = if (OptionColors.contrast) top else lerp(top, type, wash)
    val between = lerp(top, low, 0.68f)
    // The halves meet over a thin band of a colour between them, nearer the lower one, its edges just softened (the user's pick of six joins).
    val band = modernBand(size.height.toDp()).toPx()
    fun at(share: Float) = (0.5f + share * band / size.height).coerceIn(0f, 1f)
    drawRoundRect(
        androidx.compose.ui.graphics.Brush.verticalGradient(0f to top, at(-1f) to top, at(-0.62f) to between, at(0.62f) to between, at(1f) to low, 1f to low),
        cornerRadius = r,
    )
}.padding(horizontal = 12.dp)

/** Half that band's height on a panel [h] tall: the text keeps to the halves past it. */
private fun modernBand(h: Dp): Dp = minOf(4.dp, h * 0.055f)

/** How much of the type's colour shows round that panel. */
private val MODERN_CARD_EDGE = 5.dp

/** HeartGold's move card's inside (sampled, drawn here): a thin [rim], white over beige with a step between them. */
private fun Modifier.hgMovePanel(rim: Color): Modifier =
    this.background(rim).padding(HG_PX).drawBehind {
        // HIGH CONTRAST: the menus' paper, whole; the type stays in the frame and its tag.
        if (OptionColors.contrast) { drawRect(OptionColors.listFill); return@drawBehind }
        val split = size.height * 0.47f
        val step = HG_PX.toPx() * 2
        drawRect(Color(0xFFFBFBFB), Offset.Zero, Size(size.width, split))
        drawRect(Color(0xFFE3DBC3), Offset(0f, split), Size(size.width, step))
        drawRect(Color(0xFFCBBAA2), Offset(0f, split + step), Size(size.width, size.height - split - step))
    }

/**
 * The inside of a full [MoveCard] (FIGHT, ONE-TAP MOVES) its text sizes were made for: the 32 sp name in the white half and
 * the type tag at its second scale in the beige. A shorter card scales its text by the shortfall.
 */
private val FULL_MOVE_CARD_HEIGHT = 72.dp

/** [MoveCard]'s text on a short screen ([LocalShortCompanion]), against its usual sizes. */
private const val SHORT_MOVE_TEXT = 0.7f

/**
 * The bar under the four move cards - FIGHT's CANCEL and ONE-TAP MOVES' ball / BAG / RUN / POKeMON line - and the gap
 * over it. Both menus draw the same four cards in the same pane, so they share these: with a bar 4 dp shorter and a
 * gap 4 dp wider, FIGHT's cards came out 4 dp taller than ONE-TAP's and the boxes jumped as you moved between the two.
 * [paneShort]: the pane has little height ([stripCompact]), where the bar gives the cards some of its own.
 */
private val MOVE_BAR_GAP = 8.dp

private fun moveBarHeight(paneShort: Boolean): Dp = if (paneShort) 46.dp else 60.dp

/**
 * These cards' text sizes are Pixel Operator's: its capitals are 0.5625 em and its letters are narrow. A proportional
 * font (VIEW MODERN's Nunito, SMOOTH, the device's own) draws the same sp taller and much wider, so the type, the
 * power and the verdict stopped fitting the row and the last of them was measured away. Step the card's text down by
 * the cap heights' ratio, never up, so every font gets the fit the pixel one was given. An added font (MY LOOK) goes by
 * its own file's cap height, not [AppFont.CUSTOM]'s stand-in 0.7.
 */
@Composable
private fun moveTextScale(): Float {
    val font = com.pokedaisy.app.companion.ui.theme.AppFonts.current
    val cap = if (font == com.pokedaisy.app.companion.ui.theme.AppFont.CUSTOM) com.pokedaisy.app.companion.ui.theme.AppFonts.custom?.capHeight
        ?: com.pokedaisy.app.companion.ui.theme.AppFont.SMOOTH.capHeight else font.capHeight
    return if (cap > 0f) minOf(1f, com.pokedaisy.app.companion.ui.theme.AppFont.PIXEL.capHeight / cap) else 1f
}

/** A coloured button in HeartGold's battle-menu style (rather than this app's
 * FR/LG chrome - this screen is a distinct "touch controls" mode): pixel-stepped
 * corners, a thick dark outline, a thin white ring and a two-tone face
 * ([drawTwoTone]). Also the summary screens' square nav buttons (MonDetailScreen's SummaryFrame). Taps play
 * the game's click, unless [pressesGame]: a button that presses the game's own
 * buttons (FIGHT, a move, BACK) leaves the sound to the game. */
@Composable
internal fun PlatinumButton(
    fill: Color,
    frame: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** The game's own cursor is on this button: the D-pad's ring. */
    highlighted: Boolean = false,
    pressesGame: Boolean = false,
    /** One of the battle menu's buttons (FIGHT, BAG, POKéMON, RUN, a move): its cursor is HeartGold's own. */
    battleButton: Boolean = false,
    /** The button's interactions, from outside (FIGHT's: its cursor is drawn round the whole panel, as the game's is). */
    interactionSource: MutableInteractionSource? = null,
    /** False: the caller draws the cursor (FIGHT's panel). */
    ownCursor: Boolean = true,
    /** VIEW MODERN: a light button washed with this colour, for dark words ([fill] is RETRO's pale face then). */
    wash: Color? = null,
    /** VIEW RETRO: a page's button (the summary's, the DEX's), in the windows' border where they have one ([cutBoxes]). */
    bordered: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val shape = PixelRoundedShape(5.dp)
    val sound = LocalClickSound.current
    val gameSilent = LocalGameSilent.current
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // A battle button's cursor is HeartGold's own: red corner brackets in a white rim, breathing out and back (the user's
    // call, over the app's orange ring); every other button keeps the ring.
    // Battle Revolution: its glass, the orange frame drawn with it.
    val pbr = com.pokedaisy.app.companion.data.battleRevolution
    val hgCursor = (battleButton || pressesGame) && !gen1Buttons && !pbr
    val pulse = if (hgCursor && ownCursor && (focused || highlighted)) rememberDsCursorPulse(1) else 0f
    val hgPixel = LocalHgPixel.current
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            // The D-pad's focus (the companion's window), over the bevel and the content.
            .then(
                if (pbr) Modifier
                else if (hgCursor) Modifier.drawWithContent {
                    drawContent()
                    if (ownCursor && (focused || highlighted)) drawHgCursor(if (hgPixel.isSpecified) hgPixel.toPx() else 1.5f * gbaPixelPx(), pulse, insideOf = 1)
                } else Modifier.gbaFocusRing(focused || highlighted, shape),
            )
            .then(
                if (pbr) Modifier.drawBehind {
                    drawPbrGlass(androidx.compose.ui.geometry.Rect(Offset.Zero, size), 0.9.dp.toPx(), ownCursor && (focused || highlighted), pressed = false)
                }
                // VIEW MODERN: its own buttons, in this one's colour.
                else if (modernView && !gen1Buttons) Modifier.drawBehind {
                    modernButton(if (wash != null) null else androidx.compose.ui.graphics.lerp(fill, frame, 0.1f), battle = true, wash = wash,
                        // A list's rows run off the screen's edge: their right corners stay past it.
                        corner = if (wash != null) 12.dp else BUTTON_CORNER)
                }
                // Gen 1 (Yellow): a button is its text box - white inside the double line.
                else if (gen1Buttons) Modifier.drawBehind {
                    drawLayeredBox(OptionColors.listLayers.inPx(gbaPixelPx()), OptionColors.listFill, radius = 3 * gbaPixelPx())
                } else if (bordered && cutBoxes) Modifier.drawBehind {
                    drawCutButton(fill, androidx.compose.ui.graphics.lerp(fill, frame, 0.75f), gbaPixelPx())
                } else Modifier
                    // HeartGold's: a thick dark outline, a thin white ring, then [fill] over [frame].
                    // Each layer drawn in the shape, nothing clipped (a path clip is a CPU mask on older renderers: pixelClip).
                    .background(HgOutline, shape).padding(HG_PX * 2)
                    .background(Color(0xFFFBFBFB), shape).padding(HG_PX)
                    .background(frame, shape).padding(HG_PX)
                    .drawBehind { drawTwoTone(fill, frame, HG_PX.toPx() * 2) { color -> drawRoundedFill(color, shape) } },
            )
            .then(
                if (enabled) {
                    // Focused, the button wears its cursor: the theme's own focus shade is a grey square past its round corners.
                    val indication = if (focused) null else androidx.compose.foundation.LocalIndication.current
                    Modifier.menuClickable(interactionSource = interaction, indication = indication, onClick = {
                        onClick()
                        // The game sounds its own button - unless it can't be heard (FF's STEADY music mutes it).
                        if (!pressesGame || gameSilent()) sound()
                    })
                } else Modifier,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** [shape] filled in [color]. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoundedFill(color: Color, shape: androidx.compose.ui.graphics.Shape) {
    drawOutline(shape.createOutline(size, layoutDirection, this), color)
}

@Composable
internal fun ButtonLabel(
    text: String, fontSize: TextUnit, bold: Boolean = false,
    /** HeartGold's lettering: cream with a dark line all round. */
    outlined: Boolean = false,
    /** Narrower letters (the summary's buttons when a row is a little short, [SummaryButtons]): their width times this. */
    narrow: Float = 1f,
    ink: Color = buttonContent,
) {
    @Suppress("NAME_SHADOWING") val fontSize = fontSize * com.pokedaisy.app.companion.ui.theme.AppFonts.plainScale
    val density = LocalDensity.current
    val shadow = with(density) { (fontSize.toPx() / 14f).coerceAtLeast(2f) }
    // Gen 1: the game's font, condensed like every GbaText, and bold (a copy half a font pixel right).
    val fontPixel = with(density) { fontSize.toPx() / 16f }
    val scaleX = (if (gen1Buttons) gameFontScaleX(fontPixel) else 1f) * narrow
    val style = TextStyle(
        // (An explicit style replaces the theme's, font included - so name the pixel font.)
        fontFamily = pixelFontFamily(),
        shadow = if (gen1Buttons || com.pokedaisy.app.companion.TextShadows.off) null else Shadow(Color(0xFF383838), Offset(shadow, shadow), 0f),
        textGeometricTransform = if (scaleX == 1f) null else androidx.compose.ui.text.style.TextGeometricTransform(scaleX = scaleX),
    )
    val weight = if (bold && !gen1Buttons) FontWeight.Bold else FontWeight.Normal
    // VIEW MODERN: plain white letters, never HeartGold's outline.
    if (modernView && !gen1Buttons) {
        Text(
            com.pokedaisy.app.companion.i18n.ModernCase.of(text), color = Color.White,
            // Three sizes, whatever room the button has; a small button's own when that's less.
            fontSize = minOf(if (fontSize.value > 48f) 28f else if (fontSize.value >= 28f) 20f else 16f, fontSize.value * 0.8f).sp,
            maxLines = 1, fontWeight = FontWeight.SemiBold, modifier = Modifier.shrinkToFit(),
            style = style.copy(textGeometricTransform = if (narrow == 1f) null else androidx.compose.ui.text.style.TextGeometricTransform(scaleX = narrow), shadow = null),
        )
        return
    }
    // (HIGH CONTRAST outlines every label: the gold and purple buttons' too.)
    if ((outlined || OptionColors.contrast) && !gen1Buttons) {
        val edge = kotlin.math.round(fontPixel).toInt().coerceAtLeast(1)
        val plain = style.copy(shadow = null)
        return Box(Modifier.shrinkToFit()) {
            for ((x, y) in HG_TEXT_EDGES) Text(
                text, color = HgOutline, fontSize = fontSize, maxLines = 1, style = plain,
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(x * edge, y * edge) },
            )
            Text(text, color = Color(0xFFFBF3E3), fontSize = fontSize, maxLines = 1, style = plain)
        }
    }
    Box(Modifier.shrinkToFit()) {
        if (gen1Buttons) {
            val b = boldOffsetPx(fontPixel * scaleX)
            Text(text, color = ink, fontSize = fontSize, maxLines = 1, fontWeight = weight, style = style, modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(b, 0) })
        }
        Text(text, color = ink, fontSize = fontSize, maxLines = 1, fontWeight = weight, style = style)
    }
}

/**
 * Gen 1's battle menu as the game lays it out: FIGHT and PkMn over ITEM and RUN, four
 * text boxes (the game's own words; [BattleInput]'s indices stay Gen 3's: 1 = ITEM / BAG,
 * 2 = PkMn / POKEMON). The active mon's icon sits by FIGHT, as on the other games.
 */
@Composable
private fun Gen1ActionButtons(
    activeMon: MonView?,
    battleInput: BattleInput?,
    enabled: Boolean,
    onPokemon: (() -> Unit)?,
    modifier: Modifier,
) {
    val m = rememberGbaTextMetrics(2f)
    @Composable
    fun cell(label: String, index: Int, mod: Modifier, icon: Boolean = false) = PlatinumButton(
        fill = Color.White, frame = Color.White, modifier = mod.focusStart(index == 0), enabled = enabled,
        pressesGame = index != 2 || onPokemon == null,
        onClick = { if (index == 2 && onPokemon != null) onPokemon() else battleInput?.selectAction(index) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 6)) {
            if (icon) MonIcon(activeMon, size = m.u * 32)
            GbaText(label, buttonContent, Color.Transparent, m, bold = true)
        }
    }
    // Prism's menu is mixed case (Fight / PkMn / Pack / Run), Polished Crystal's too (its bag a Bag); Yellow's in each
    // language's own words.
    val words = when (com.pokedaisy.app.companion.data.activeGame) {
        com.pokedaisy.app.companion.data.GameKind.PRISM -> listOf("Fight", "PkMn", "Pack", "Run")
        com.pokedaisy.app.companion.data.GameKind.POLISHED_CRYSTAL -> listOf("Fight", "PkMn", "Bag", "Run")
        else -> com.pokedaisy.app.companion.data.gen1BattleMenuWords(com.pokedaisy.app.companion.data.romLanguage)
    }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            cell(words[0], 0, Modifier.weight(1f).fillMaxHeight(), icon = true)
            cell(words[1], 2, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Gen 2 calls the bag PACK (German Crystal: BEUTEL).
            val gen2Bag = if (com.pokedaisy.app.companion.data.romLanguage == 'D') "BEUTEL" else "PACK"
            cell(if (com.pokedaisy.app.companion.data.activeGame.isGen2 && words[2] != "Pack" && words[2] != "Bag") gen2Bag else words[2], 1,
                Modifier.weight(1f).fillMaxHeight())
            cell(words[3], 3, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/**
 * Gen 1's moves in the other games' 2x2 grid (the game itself lists them one under another;
 * [BattleInput.selectMove] steers its cursor either way): each a text box with the name over
 * its type, how it fares and its PP, then CANCEL (B).
 */
@Composable
private fun Gen1MoveList(
    moves: List<MoveView>,
    battleInput: BattleInput?,
    busy: Boolean,
    showHints: Boolean,
    modifier: Modifier,
    onCancel: (() -> Unit)?,
    compact: Boolean,
) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(if (compact) 0.75f else 1f)
    // A short screen (the RG DS): tighter boxes and smaller pills, or the type line was cut off.
    val short = LocalShortCompanion.current
    val pill = if (short || compact) 12.sp else 16.sp
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0..1) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0..1) {
                    val i = row * 2 + col
                    val mv = moves.getOrNull(i)
                    PlatinumButton(
                        fill = Color.White, frame = Color.White,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        enabled = mv != null && mv.pp > 0 && battleInput != null && !busy,
                        contentPadding = PaddingValues(horizontal = m.u * 8, vertical = if (short) m.u else m.u * 4),
                        pressesGame = true, onClick = { battleInput?.selectMove(i) },
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceEvenly,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val name = mv?.name ?: "-"
                            if (compact) FittedGbaText(name, buttonContent, Color.Transparent, m, bold = true)
                            else GbaText(name, buttonContent, Color.Transparent, m, bold = true)
                            if (mv != null) {
                                val pp = tr("PP {0}", mv.pp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TypeBadge(mv.type, fontSize = pill)
                                    if (showHints && mv.power > 0) mv.vs.firstOrNull()?.let { v ->   // status moves ignore the chart
                                        Spacer(Modifier.width(m.u * 4))
                                        MultiplierChip(v.label, v.pct, fontSize = pill)
                                    }
                                    if (!compact) {
                                        Spacer(Modifier.width(m.u * 8))
                                        GbaText(pp, buttonContent, Color.Transparent, small)
                                    }
                                }
                                if (compact) GbaText(pp, buttonContent, Color.Transparent, small)
                            }
                        }
                    }
                }
            }
        }
        PlatinumButton(
            fill = Color.White, frame = Color.White,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            enabled = battleInput != null && !busy,
            pressesGame = onCancel == null, onClick = { onCancel?.invoke() ?: battleInput?.back() },
        ) { ButtonLabel(tr("CANCEL"), 34.sp) }
    }
}

/** A Game Boy game's buttons are plain text boxes ([PlatinumButton]). */
internal val gen1Buttons get() = com.pokedaisy.app.companion.data.activeGame.isGen1 ||
    com.pokedaisy.app.companion.data.activeGame.isGen2   // Gen 2's menu is laid out the same

/** [text] on one line at the largest whole size from [maxSize] down to [minSize] (sp) that fits the
 * width it's given; still too long at [minSize], it ends in an ellipsis. */
@Composable
internal fun FittedText(text: String, color: Color, style: TextStyle, maxSize: Int, minSize: Int, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val size = (maxSize downTo minSize step 2).firstOrNull { s ->
            measurer.measure(text, style.copy(fontSize = s.sp), maxLines = 1, softWrap = false).size.width <= width
        } ?: minSize
        Text(
            text, color = color, fontSize = size.sp, style = style,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}
/** What's drawn on a [PlatinumButton]: white, or Gen 1's black on its white box. */
internal val buttonContent: Color get() = if (gen1Buttons) OptionColors.titleText else Color.White

// HeartGold's battle buttons, sampled headless (the colours; everything is drawn here): one of its pixels on the Thor, the dark
// outline, each button's upper and lower colour, and its bottom screen less the rows above the buttons, RUN's lower place kept.
private val HG_PX = 1.5.dp
/** What a [PlatinumButton]'s border takes of its height, top and bottom together. Drawn without HeartGold's layers: none. */
internal val platinumButtonFrame: Dp
    get() = if (com.pokedaisy.app.companion.data.battleRevolution || modernView || gen1Buttons) 0.dp else HG_PX * 8
private val HgOutline = Color(0xFF414141)
private val HgRed = Color(0xFFEB3838)
private val HgRedLow = Color(0xFF8A4141)
private val HgOrange = Color(0xFFE39A28)
private val HgOrangeLow = Color(0xFF8A6938)
private val HgBlue = Color(0xFF2892CB)
private val HgBlueLow = Color(0xFF415971)
private val HgGreen = Color(0xFF59B228)
private val HgGreenLow = Color(0xFF517141)
private const val HG_WIDTH = 256f
private const val HG_HEIGHT = 160f
private const val HG_MAX_WIDEN = 1.3f
/** A button's width its label can't have, in dp (outline, ring, padding), and a pixel-font letter's width against its size. */
private const val HG_LABEL_ROOM = 20f
private const val PIXEL_FONT_LETTER = 0.46f
private val HG_TEXT_EDGES = listOf(-1 to -1, 0 to -1, 1 to -1, -1 to 0, 1 to 0, -1 to 1, 0 to 1, 1 to 1)
internal val FightRed = Color(0xFFE8483C)
internal val FightRedDark = Color(0xFFA82820)
private val BagOrange = Color(0xFFE0A030)
private val BagOrangeDark = Color(0xFFA87018)
internal val RunBlue = Color(0xFF4890D8)
internal val RunBlueDark = Color(0xFF2860A0)
internal val MonGreen = Color(0xFF58A840)
internal val MonGreenDark = Color(0xFF307020)
internal val MoveCardFill get() = if (OptionColors.contrast) OptionColors.listFill else Color(0xFFE8E8B0)
internal val MoveTextShadow get() = if (OptionColors.contrast) Color.Transparent else Color(0xFFC0C088)
/** The words on a RETRO move card and on the battle's page. */
internal val cardText get() = if (OptionColors.contrast) OptionColors.label else AppColors.text
internal val cardMuted get() = if (OptionColors.contrast) OptionColors.muted else AppColors.muted
internal val InfoPurple = Color(0xFF9068D0)
internal val InfoPurpleDark = Color(0xFF5C3C98)
internal val SuggestGold = Color(0xFFE8B830)
internal val SuggestGoldDark = Color(0xFFA87C10)

/** A move card's multiplier: in a double battle with the foe's name's first letters, so each chip says whose it is. */
internal fun vsChipLabel(v: com.pokedaisy.app.companion.data.MoveVsFoe, foes: Int): String =
    if (foes > 1) "${v.vsName.take(4)} ${v.label}" else v.label

/** A verdict in plain words, as INFO's one-foe pill says it (SUPER 2x, RESISTED ½x, ...). */
internal fun verdictWords(pct: Int, label: String): String = when {
    pct == 0 -> tr("IMMUNE {0}", label)
    pct > 100 -> tr("SUPER {0}", label)
    pct < 100 -> tr("RESISTED {0}", label)
    else -> tr("NEUTRAL {0}", label)
}
