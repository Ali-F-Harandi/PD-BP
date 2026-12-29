package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.CfruMoves
import com.pokedaisy.app.companion.data.moveStats
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.PokedexTables
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.NO_NATURE
import com.pokedaisy.app.companion.data.TYPE_NONE
import com.pokedaisy.app.companion.data.TypeMatchup
import com.pokedaisy.app.companion.data.formatMultiplier
import com.pokedaisy.app.companion.data.natureName
import com.pokedaisy.app.companion.data.typeIdOf
import com.pokedaisy.app.companion.data.typeMultiplierPct
import com.pokedaisy.app.companion.data.withMovesVs
import com.pokedaisy.app.companion.data.DamageRange
import com.pokedaisy.app.companion.data.TurnOrder
import com.pokedaisy.app.companion.data.bestMoveIndex
import com.pokedaisy.app.companion.data.turnOrder
import com.pokedaisy.app.companion.Spoilers
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.LocalGameFont
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.pixelFontFamily
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.foundation.interaction.collectIsFocusedAsState

/**
 * The BATTLE tab's INFO pane, laid out around the questions a player has
 * mid-battle, most important first:
 *
 *  1. Who's out, and how healthy? - a compact card per battler across the top
 *     (YOU left, FOE right): icon, name, level, status, types, HP.
 *  2. Which of my moves should I use? - YOUR MOVES, bottom-left, in the
 *     Pokémon summary's move-row look, each with a plain-words verdict against
 *     the foe (SUPER 2x / RESISTED ½x / NEUTRAL 1x / IMMUNE 0x ...).
 *  3. What hits the foe hard, and what does it threaten me with? - bottom-right:
 *     the foe's WEAK TO / RESISTS / IMMUNE TO, then how its own types land on
 *     my Pokémon.
 *
 * Everything fits the window without scrolling in a single battle (doubles
 * scroll). With hints off (SETTINGS), the verdicts and the matchup column
 * are hidden and the moves take the full width. Touch control is
 * [BattleControlsScreen]; [onBack] null = no way back (it isn't the player's
 * turn, so there are no controls to go back to).
 *
 * In a trainer battle the bottom bar carries the FOE TEAM ([foeTeam], the
 * trainer's whole party in order) between SUGGESTIONS and Back, the way the
 * Pokémon summary carries the party strip: Pokémon already sent out or
 * announced ([seenFoes], party indexes) show, the rest are Poké Balls until
 * tapped; fainted ones are faded. The foe the screen is about ([shownFoe],
 * framed in red) is the one out, the one about to come in, or whichever slot
 * was tapped ([onSelectFoe]; tapping it again goes back). [foeHeading] says which.
 * [onShowStats] (SETTINGS > FOE IVS, when the foe's IVs were read) adds STATS
 * beside SUGGESTIONS: [BattleStatsScreen].
 *
 * FOE DETAILS (GitHub #34): under the foe's matchups (scroll down) come its
 * ability, held item, stats with their stages, and its moveset - each move with
 * what it does to the player's battler. [onToggleFoeDetails] adds a button,
 * floating bottom-right, that hands the foe nearly the whole window
 * ([foeDetails], kept across battles): the player's side shrinks to a strip of
 * sprite and HP. [dexTables] names the foe's ability from the ROM.
 */
@Composable
fun BattleInfoScreen(
    player: List<MonView>,
    opponent: List<MonView>,
    isDouble: Boolean,
    showHints: Boolean,
    onBack: (() -> Unit)?,
    onShowSuggestions: () -> Unit,
    modifier: Modifier = Modifier,
    foeTeam: List<MonView> = emptyList(),
    seenFoes: Set<Int> = emptySet(),
    shownFoe: Int = -1,
    foeHeading: String = "FOE",
    /** The player has this species: the foe's card carries a ball, as the games' own battle box does (GitHub discussion #305). */
    isCaught: (Int) -> Boolean = { false },
    onSelectFoe: (Int) -> Unit = {},
    onShowStats: (() -> Unit)? = null,
    foeDetails: Boolean = false,
    onToggleFoeDetails: (() -> Unit)? = null,
    dexTables: PokedexTables? = null,
    /** The CATCH line ([CatchChance.forSnapshot]): each ball's chance at a wild foe; empty = none shown. */
    catchChances: List<com.pokedaisy.app.companion.data.BallChance> = emptyList(),
    /** A double battle: [player]'s place of the Pokémon the game is asking about, whose moves show first. */
    asking: Int = 0,
) {
    // A double battle: one of yours (the one asked about) and one foe at a time, a tap on a card for the other.
    var mine by remember(isDouble) { mutableStateOf(asking) }
    androidx.compose.runtime.LaunchedEffect(asking) { mine = asking }
    var theirs by remember(isDouble) { mutableStateOf(0) }
    val pick = if (isDouble && (player.size > 1 || opponent.size > 1)) DoublePick(
        mine.coerceIn(0, (player.size - 1).coerceAtLeast(0)),
        // A fainted foe gives way to the one still up.
        theirs.coerceIn(0, (opponent.size - 1).coerceAtLeast(0)).let { t -> if (opponent.getOrNull(t)?.hp == 0) opponent.indexOfFirst { it.hp > 0 }.takeIf { it >= 0 } ?: t else t },
        { mine = it }, { theirs = it },
    ) else null
    androidx.compose.runtime.CompositionLocalProvider(LocalDoublePick provides pick) {
        BattleInfoBody(player, opponent, showHints, onBack, onShowSuggestions, modifier, foeTeam, seenFoes, shownFoe, foeHeading, isCaught,
            onSelectFoe, onShowStats, foeDetails, onToggleFoeDetails, dexTables, catchChances)
    }
}

/** A double battle's picks in INFO ([BattleInfoScreen]): [mine] / [theirs] index the player's battlers and the foes. */
internal class DoublePick(val mine: Int, val theirs: Int, val pickMine: (Int) -> Unit, val pickTheirs: (Int) -> Unit)

internal val LocalDoublePick = androidx.compose.runtime.staticCompositionLocalOf<DoublePick?> { null }

/** [mons] narrowed to the one picked ([DoublePick]), else all of them. */
private fun List<MonView>.picked(at: Int?): List<MonView> = if (at == null || size < 2) this else listOfNotNull(getOrNull(at))

@Composable
private fun BattleInfoBody(
    player: List<MonView>,
    opponent: List<MonView>,
    showHints: Boolean,
    onBack: (() -> Unit)?,
    onShowSuggestions: () -> Unit,
    modifier: Modifier,
    foeTeam: List<MonView>,
    seenFoes: Set<Int>,
    shownFoe: Int,
    foeHeading: String,
    isCaught: (Int) -> Boolean,
    onSelectFoe: (Int) -> Unit,
    onShowStats: (() -> Unit)?,
    foeDetails: Boolean,
    onToggleFoeDetails: (() -> Unit)?,
    dexTables: PokedexTables?,
    catchChances: List<com.pokedaisy.app.companion.data.BallChance>,
) {
    // Sized to fit a whole battle: a game font keeps Pixel Operator's metrics here.
    val m = rememberGbaTextMetrics(gameScaled = false)
    val small = rememberGbaTextMetrics(1f, gameScaled = false)
    val gap = m.u * 3
    // The foe's moves, each with what it does to the player's battler(s).
    val foes = remember(opponent, player) { opponent.map { it.withMovesVs(player) } }
    // Who moves first, on the foe's card.
    val order = infoTurnOrder(player, opponent, showHints)
    // Room under the scrolling foe column for the floating button, so nothing ends up behind it.
    val buttonRoom = if (onToggleFoeDetails != null) m.rowHeight + m.u * 4 else 0.dp
    AbilityNoticeHost(m, modifier) { SummaryFrame(
        m, onBack,
        buttons = {
            TextNavButton(tr("SUGGESTIONS"), SuggestGold, SuggestGoldDark, onClick = onShowSuggestions)
            if (onShowStats != null) TextNavButton(tr("STATS"), StatsPurple, StatsPurpleDark, onClick = onShowStats)
        },
        middle = if (foeTeam.size > 1) ({ FoeTeamStrip(foeTeam, seenFoes, shownFoe, small, onSelectFoe) }) else null,
        cells = true,
    ) {
        Box(Modifier.fillMaxSize()) {
            if (foeDetails && OptionColors.joined) {
                StyledFoeDetailsBody(player, foes, foeHeading, showHints, isCaught, dexTables, m, small, buttonRoom, catchChances)
            } else if (foeDetails) Column(Modifier.fillMaxSize()) {
                // The player's side shrinks to a strip: YOU and the sprite level with the
                // foe card's FOE and icon, the HP standing under them.
                val strip = Modifier.width(m.u * (PLAYER_STRIP_ICON + 8))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    PlayerStripSprites(player, m, small, strip.fillMaxHeight().padding(end = gap))
                    Separator(m, Modifier.fillMaxHeight(), vertical = true)
                    BattlerCards(foeHeading, foes, m, small, Modifier.weight(1f).padding(start = gap), isCaught = isCaught, order = order, foes = true)
                }
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    PlayerStripHp(player, m, small, strip.fillMaxHeight().padding(end = gap, top = m.u * 4))
                    Separator(m, Modifier.fillMaxHeight(), vertical = true)
                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = gap)) {
                        Separator(m, Modifier.fillMaxWidth().padding(vertical = m.u * 2))
                        FoeDetailsColumn(foes, player.size, showHints, matchups = showHints, dexTables, m, small,
                            Modifier.fillMaxWidth().weight(1f), expanded = true, bottomRoom = buttonRoom, catchChances = catchChances)
                    }
                }
            } else if (OptionColors.joined) {
                StyledInfoBody(player, opponent, foes, foeHeading, showHints, onToggleFoeDetails != null, isCaught, dexTables, m, small, buttonRoom, catchChances)
            } else Column(Modifier.fillMaxSize()) {
                // 1. Who's out.
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    BattlerCards(tk("YOU"), player, m, small, Modifier.weight(1f).padding(end = gap),
                        threats = if (showHints) opponent else emptyList())
                    Separator(m, Modifier.fillMaxHeight(), vertical = true)
                    BattlerCards(foeHeading, foes, m, small, Modifier.weight(1f).padding(start = gap), isCaught = isCaught, order = order, foes = true)
                }
                Separator(m, Modifier.fillMaxWidth().padding(vertical = m.u * 2))
                // 2 + 3. What to do about it.
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    MovesColumn(player, opponent, showHints, m, small, Modifier.weight(1f).fillMaxHeight().padding(end = gap))
                    if (showHints || onToggleFoeDetails != null) {
                        Separator(m, Modifier.fillMaxHeight(), vertical = true)
                        FoeDetailsColumn(foes, player.size, showHints, matchups = showHints, dexTables, m, small,
                            Modifier.weight(1f).fillMaxHeight().padding(start = gap), bottomRoom = buttonRoom, catchChances = catchChances)
                    }
                }
            }
            if (onToggleFoeDetails != null) {
                FoeDetailsToggle(foeDetails, m, onToggleFoeDetails, Modifier.align(Alignment.BottomEnd))
            }
        }
    } }
}

/**
 * INFO in a menu style: the classic pane's four parts as blocks of connected cells ([cell], HG / Black's) - the two
 * cards across the top (yours, the foe's in the style's foe colour), your moves under yours, the foe's matchups, stats
 * and moves under its own - so each reads on its own without rules across the window.
 */
@Composable
private fun StyledInfoBody(
    player: List<MonView>, opponent: List<MonView>, foes: List<MonView>, foeHeading: String, showHints: Boolean,
    toggle: Boolean, isCaught: (Int) -> Boolean, dexTables: PokedexTables?, m: GbaTextMetrics, small: GbaTextMetrics,
    buttonRoom: androidx.compose.ui.unit.Dp, catchChances: List<com.pokedaisy.app.companion.data.BallChance>,
) {
    val u = m.u
    val gap = u * 3
    val foeSide = foeHeading.substringBefore(" · ")
    val foeState = foeHeading.substringAfter(" · ", "")
    val mine = OptionColors.cellsOrPlain
    val theirs = OptionColors.foeCellsOrPlain
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
        // Who's out: one row of two cells, yours and the foe's, sharing their edge.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.weight(1f).fillMaxHeight().cell(mine.a, mine.line, u, top = true, bottom = true, right = false).padding(horizontal = u * 4, vertical = u * 3)) {
                BattlerCards(tk("YOU"), player, m, small, Modifier.fillMaxWidth(), threats = if (showHints) opponent else emptyList(),
                    sideColor = mine.head, sideShadow = mine.headShadow)
            }
            Box(Modifier.weight(1f).fillMaxHeight().cell(theirs.a, theirs.line, u, top = true, bottom = true, left = false).padding(horizontal = u * 4, vertical = u * 3)) {
                BattlerCards(if (foeState.isEmpty()) foeSide else "$foeSide · $foeState", foes, m, small, Modifier.fillMaxWidth(),
                    isCaught = isCaught, sideColor = theirs.head, sideShadow = theirs.headShadow, order = infoTurnOrder(player, foes, showHints), foes = true)
            }
        }
        // Your moves under your card, what the foe is weak to under its own: each a block of connected cells.
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
            // Your moves under "<NAME>'S MOVES" where the pane has room (the foe's column has its own headings).
            val shown = player.picked(LocalDoublePick.current?.mine)
            val title = if (shown.size == 1) tr("{0}'S MOVES", shown[0].name) else tr("MOVES")
            HeadedBlock(title, small, Modifier.weight(1f).fillMaxHeight(), minBody = u * INFO_MOVES_BODY_MIN, c = mine) { headed ->
                MovesColumn(player, opponent, showHints, m, small, Modifier.fillMaxWidth().weight(1f), striped = true, headed = headed)
            }
            if (showHints || toggle) {
                FoeDetailsColumn(foes, player.size, showHints, matchups = showHints, dexTables, m, small,
                    Modifier.weight(1f).fillMaxHeight(), bottomRoom = buttonRoom, styled = true, catchChances = catchChances)
            }
        }
    }
}

/**
 * FOE DETAILS in a menu style: the player's strip (YOU over the sprites, the HP under them) and the foe's card as cells,
 * the foe's stats, moves and matchups as blocks of cells beside the strip.
 */
@Composable
private fun StyledFoeDetailsBody(
    player: List<MonView>, foes: List<MonView>, foeHeading: String, showHints: Boolean, isCaught: (Int) -> Boolean,
    dexTables: PokedexTables?, m: GbaTextMetrics, small: GbaTextMetrics, buttonRoom: androidx.compose.ui.unit.Dp,
    catchChances: List<com.pokedaisy.app.companion.data.BallChance>,
) {
    val u = m.u
    val gap = u * 3
    val mine = OptionColors.cellsOrPlain
    val theirs = OptionColors.foeCellsOrPlain
    val strip = Modifier.width(u * (PLAYER_STRIP_ICON + 12))
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(strip.fillMaxHeight().cell(mine.a, mine.line, u, top = true, bottom = true, right = false).padding(u * 3)) {
                PlayerStripSprites(player, m, small, Modifier.fillMaxWidth(), sideColor = mine.head, sideShadow = mine.headShadow)
            }
            Box(Modifier.weight(1f).fillMaxHeight().cell(theirs.a, theirs.line, u, top = true, bottom = true, left = false).padding(horizontal = u * 4, vertical = u * 3)) {
                BattlerCards(foeHeading, foes, m, small, Modifier.fillMaxWidth(), isCaught = isCaught, sideColor = theirs.head, sideShadow = theirs.headShadow,
                    order = infoTurnOrder(player, foes, showHints), foes = true)
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Box(strip.fillMaxHeight().cell(mine.b, mine.line, u, top = true, bottom = true).padding(u * 3)) {
                PlayerStripHp(player, m, small, Modifier.fillMaxSize())
            }
            FoeDetailsColumn(foes, player.size, showHints, matchups = showHints, dexTables, m, small,
                Modifier.weight(1f).fillMaxHeight(), expanded = true, bottomRoom = buttonRoom, styled = true, catchChances = catchChances)
        }
    }
}

/** FOE DETAILS' button: the expand / shrink corners of a "full screen" switch. */
@Composable
private fun FoeDetailsToggle(expanded: Boolean, m: GbaTextMetrics, onClick: () -> Unit, modifier: Modifier) {
    OptionButton(
        null, m, onClick, modifier,
        pixelIcon = if (expanded) PixelIcons.shrink else PixelIcons.expand,
        contentDescription = tr(if (expanded) "Hide foe details" else "Show foe details"),
    )
}

private const val PLAYER_STRIP_ICON = 36
private const val PLAYER_STRIP_ICON_DOUBLE = 22

/**
 * FOE DETAILS' player side, top: YOU over each battler's sprite, laid out like
 * [BattlerCard]'s side + icon column, so YOU sits on the foe's name line beside
 * FOE and the sprite level with its icon (the card sizes as
 * [BattlerCard] does: a full icon alone, compact ones in a double battle).
 */
@Composable
private fun PlayerStripSprites(
    player: List<MonView>, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    sideColor: Color? = null, sideShadow: Color? = null,
) {
    val u = m.u
    val icon = if (player.size > 1) PLAYER_STRIP_ICON_DOUBLE else PLAYER_STRIP_ICON
    val nameLine = battlerNameLine(player.size > 1, m, small)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(u * 3), horizontalAlignment = Alignment.CenterHorizontally) {
        player.forEachIndexed { i, mon ->
            Column(horizontalAlignment = Alignment.Start) {
                if (i == 0) SideLabel(tk("YOU"), nameLine, small, sideColor, sideShadow)
                Box(
                    Modifier.dexLink(mon.species, mon.name, PixelRoundedShape(u * 4))
                        .size(u * icon).clip(PixelRoundedShape(u * 4)).background(OptionColors.listFill),
                    contentAlignment = Alignment.Center,
                ) { MonIcon(mon, size = u * (icon - 4), fit = true) }
            }
        }
    }
}

/** FOE DETAILS' player side, below the sprites: each battler's HP as an upright bar
 * filling the height (side by side in a double battle), its status and numbers under it. */
@Composable
private fun PlayerStripHp(player: List<MonView>, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    val u = m.u
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        player.forEach { mon ->
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 2)) {
                UprightHpBar(mon.hp, mon.maxHp, u, Modifier.weight(1f).width(u * 8))
                if (mon.status.isNotEmpty()) StatusBadge(mon.status)
                GbaText("${mon.hp}", OptionColors.label, OptionColors.labelShadow, small, maxLines = 1)
                GbaText("/${mon.maxHp}", OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 1)
            }
        }
    }
}

/** [SummaryBar]'s HP bar stood on end: it empties from the top. */
@Composable
private fun UprightHpBar(hp: Int, maxHp: Int, u: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    val frac = if (maxHp > 0) (hp.toFloat() / maxHp).coerceIn(0f, 1f) else 0f
    val color = AppColors.hpColor(hp, maxHp)
    Box(modifier.drawBehind {
        val px = u.toPx()
        drawPixelRoundRect(OptionColors.frameDark, radius = 2 * px, step = px)
        val inner = Size(size.width - 2 * px, size.height - 2 * px)
        drawPixelRoundRect(Color(0xFF506858), Offset(px, px), inner, radius = px, step = px)
        val fill = kotlin.math.floor(inner.height * frac / px) * px
        if (fill > 0) drawPixelRoundRect(color, Offset(px, px + inner.height - fill), Size(inner.width, fill), radius = px, step = px)
    })
}

/**
 * What the foe brings beyond its types: ABILITY and HELD ITEM, then its stats as
 * the battle has them, a stage pill (+2 green, -1 red) on any that's been raised
 * or lowered, and accuracy / evasion when they've moved. A Pokémon the trainer
 * hasn't sent out has no battle stats yet: its party stats stand in. Not [wide]
 * (INFO's half-width column): a line each for ability and item, stats three across.
 * [abilityAndItem] off leaves out the ability and item (BATTLE FOCUS shows them in its header).
 */
@Composable
internal fun FoeFacts(
    foe: MonView, dexTables: PokedexTables?, m: GbaTextMetrics, small: GbaTextMetrics, wide: Boolean,
    abilityAndItem: Boolean = true,
) {
    val u = m.u
    val ability = rememberFoeAbility(foe, dexTables).takeIf { abilityAndItem }
    // A tap says what it does ([abilityTap]).
    val abilityTap = Modifier.abilityTap(rememberAbilityTexts(listOfNotNull(ability?.let { it to foe.abilityId }), dexTables))
    // SoulGold's innates, a line each; the ones that don't work say from which level they would.
    val innates = if (abilityAndItem) rememberInnates(foe, dexTables) else emptyList()
    val innateTap = Modifier.abilityTap(innates.mapNotNull { i -> i.about?.let { i.name to it } })
    // Attack, Defense, Speed, Sp. Atk, Sp. Def - the battle's, else the party struct's.
    val stats = foe.battleStats ?: foe.stats?.stats?.drop(1)
    // SETTINGS > FOE IVS ([LocalFoeIvs]): each stat's IV (DV) beside it, HP's and the nature on a line of their own when
    // the header has the ability and item (BATTLE FOCUS, which has no STATS page: players asked where the IVs were).
    val ivs = foe.stats?.takeIf { LocalFoeIvs.current }
    // No nature in Gen 1 / 2 (their wild foes carry DVs with NO_NATURE): no row rather than a "?".
    val nature = foe.stats?.nature?.takeIf { it != NO_NATURE && (abilityAndItem || ivs != null) }?.let { natureName(it) }
    val item = foe.heldItem?.ifEmpty { tr("NONE") }?.takeIf { abilityAndItem }
    val evYield = foe.evYield?.let(::evYieldText)
    if (ability == null && nature == null && item == null && stats == null && evYield == null) return
    val ivLabel = if (ivs?.kind?.dvs == true) tr("DV") else tr("IV")
    Column(verticalArrangement = Arrangement.spacedBy(u * 2)) {
        if (!abilityAndItem && ivs != null) Row(verticalAlignment = Alignment.CenterVertically) {
            nature?.let { FactPair(tr("NATURE"), it, small, Modifier.weight(1f)) }
            FactPair(tr("HP") + " " + ivLabel, "${ivs.ivs[com.pokedaisy.app.companion.data.STAT_HP]}", small, Modifier.weight(1f))
        }
        if (abilityAndItem) {
            if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
                ability?.let { FactPair(tr("ABILITY"), it, small, Modifier.weight(1f).then(abilityTap)) }
                nature?.let { FactPair(tr("NATURE"), it, small, Modifier.weight(1f)) }
                item?.let { FactPair(tr("HELD ITEM"), it, small, Modifier.weight(1f)) }
            } else {
                ability?.let { FactPair(tr("ABILITY"), it, small, Modifier.fillMaxWidth().then(abilityTap)) }
                nature?.let { FactPair(tr("NATURE"), it, small, Modifier.fillMaxWidth()) }
                item?.let { FactPair(tr("HELD ITEM"), it, small, Modifier.fillMaxWidth()) }
            }
            if (innates.isNotEmpty()) FactPair(
                tr("INNATE|ability"), innates.joinToString(if (wide) " / " else "\n") { it.text }, small, Modifier.fillMaxWidth().then(innateTap),
                maxLines = innates.size,
            )
            // HP's IV (not in the stats below: HP shows on the card).
            ivs?.let { FactPair(tr("HP") + " " + ivLabel, "${it.ivs[com.pokedaisy.app.companion.data.STAT_HP]}", small, Modifier.fillMaxWidth()) }
        }
        evYield?.let { FactPair(tr("EV YIELD"), it, small, Modifier.fillMaxWidth()) }
        if (stats != null && stats.size == 5) {
            // The summary's order: Attack, Defense, Sp. Atk, Sp. Def, Speed.
            val order = listOf(0 to "ATTACK", 1 to "DEFENSE", 3 to "SP. ATK", 4 to "SP. DEF", 2 to "SPEED")
            val across = if (wide) 5 else 3
            order.chunked(across).forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    for (k in 0 until across) Column(Modifier.weight(1f)) {
                        val (i, label) = line.getOrNull(k) ?: return@Column
                        GbaText(tr(label), OptionColors.label, OptionColors.labelShadow, small, maxLines = 1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GbaText("${stats[i]}", OptionColors.value, OptionColors.valueShadow, m, maxLines = 1)
                            foe.statStages?.getOrNull(i)?.takeIf { it != 0 }?.let { StagePill(it, Modifier.padding(start = u * 2)) }
                            // Its IV: the battle stats are the game's order from ATTACK, the IVs from HP.
                            ivs?.ivs?.getOrNull(i + 1)?.let {
                                GbaText("$ivLabel $it", OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(start = u * 3), maxLines = 1)
                            }
                        }
                    }
                }
            }
            val others = listOf("ACCURACY" to foe.statStages?.getOrNull(5), "EVASION" to foe.statStages?.getOrNull(6))
                .filter { (it.second ?: 0) != 0 }
            if (others.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(u * 6), verticalAlignment = Alignment.CenterVertically) {
                others.forEach { (label, stage) ->
                    GbaText(tr(label), OptionColors.label, OptionColors.labelShadow, small, maxLines = 1)
                    StagePill(stage!!, Modifier.padding(start = u * 2))
                }
            }
        }
    }
}

/** SETTINGS > FOE IVS, for [FoeFacts]: the foe's IVs and nature beside its stats (CompanionScreen provides it). */
val LocalFoeIvs = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Whether [FoeFacts] has anything to show for [foe]: an ability (read or readable), a held item or stats. */
internal fun hasFoeFacts(foe: MonView, dexTables: PokedexTables?): Boolean =
    foe.abilityName != null || dexTables != null || foe.heldItem != null || foe.battleStats != null || foe.stats != null ||
        foe.evYield != null

/** The EV yield as the facts print it: "2 ATTACK", "1 HP, 1 SP. DEF" (null = none, which no species has). */
internal fun evYieldText(yields: List<Int>): String? =
    listOf("HP", "ATTACK", "DEFENSE", "SPEED", "SP. ATK", "SP. DEF").zip(yields).filter { it.second > 0 }
        .joinToString(", ") { (stat, n) -> "$n ${tr(stat)}" }.ifEmpty { null }

/** The ability's name, read from the ROM if the battle didn't give one; a Chinese screen's own ([abilityText]). */
@Composable
internal fun rememberFoeAbility(foe: MonView, dexTables: PokedexTables?): String? = rememberLoaded(
    foe.abilityName, dexTables, foe.abilityId,
    cached = { foe.abilityName ?: dexTables?.let { PokedexSource.cachedAbilityName(it, foe.abilityId) } },
    load = { dexTables?.let { PokedexSource.abilityName(it, foe.abilityId) } },
)?.let { com.pokedaisy.app.companion.data.abilityText(it, foe.abilityId) }

@Composable
private fun FactPair(label: String, value: String, small: GbaTextMetrics, modifier: Modifier, maxLines: Int = 1) {
    Row(modifier, verticalAlignment = if (maxLines == 1) Alignment.CenterVertically else Alignment.Top) {
        GbaText(label, OptionColors.label, OptionColors.labelShadow, small, maxLines = 1)
        Spacer(Modifier.width(small.u * 4))
        GbaText(value, OptionColors.value, OptionColors.valueShadow, small, Modifier.weight(1f, fill = false), maxLines = maxLines)
    }
}

/** A stat stage: "+2" on the foe is bad news for the player (red), "-1" good (green). */
@Composable
private fun StagePill(stage: Int, modifier: Modifier = Modifier) {
    Box(modifier) { VerdictPill(if (stage > 0) "+$stage" else "$stage", if (stage > 0) verdictColor(50) else verdictColor(200)) }
}

/**
 * A card per battler (two in a double battle). [heading] is "SIDE" or
 * "SIDE · STATE" (English ids, translated here): the side goes above the
 * first icon, the state (e.g. NEXT) in a pill beside the name - so neither
 * costs a line.
 */
@Composable
private fun BattlerCards(
    heading: String,
    mons: List<MonView>,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    modifier: Modifier,
    /** The other side's Pokémon, for the [ThreatPill] (player side, hints on). */
    threats: List<MonView> = emptyList(),
    isCaught: (Int) -> Boolean = { false },
    /** False: a panel's band already says whose side it is. */
    showSide: Boolean = true,
    /** A menu style's side pill in this colour (the foe's), else the section's. */
    sideColor: Color? = null,
    sideShadow: Color? = null,
    /** The foe's card: who moves first against your battler ([infoTurnOrder]). */
    order: TurnOrder? = null,
    /** A double battle's cards pick which one the panes under them are about ([LocalDoublePick]): the foes' ([foes]) or yours. */
    foes: Boolean = false,
) {
    val side = heading.substringBefore(" · ")
    val state = heading.substringAfter(" · ", "")
    val pick = LocalDoublePick.current?.takeIf { mons.size > 1 }
    val picked = pick?.let { if (foes) it.theirs else it.mine }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
        if (mons.isEmpty()) GbaText(tr(side), OptionColors.value, OptionColors.valueShadow, small)
        mons.forEachIndexed { i, mon ->
            // The one not picked is faded: a tap picks it.
            val card = if (pick == null) Modifier else Modifier.alpha(if (i == picked) 1f else 0.5f)
                .soundClickable { if (foes) pick.pickTheirs(i) else pick.pickMine(i) }
            Box(card) {
                BattlerCard(mon, compact = mons.size > 1, if (i == 0 && showSide) side else null, state, m, small, threats, caught = isCaught(mon.species),
                    sideColor = sideColor, sideShadow = sideShadow, order = order.takeIf { i == 0 })
            }
        }
    }
}

/** [side] over the icon, on the name's line; name / gender / status, then types / level / a pill, then HP.
 * [side] and [state] are English ids ("FOE", "1ST", "NEXT", "OUT"), translated here. */
@Composable
internal fun BattlerCard(
    mon: MonView,
    compact: Boolean,
    side: String?,
    state: String,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    threats: List<MonView>,
    caught: Boolean = false,
    sideColor: Color? = null,
    sideShadow: Color? = null,
    /** Who moves first (the foe's card, BATTLE HINTS on): its pill where the player's card has its [ThreatPill]. */
    order: TurnOrder? = null,
) {
    val u = m.u
    val icon = if (compact) 22 else 36
    val nameLine = battlerNameLine(compact, m, small)
    val types = mon.types.filter { it.isNotEmpty() }.distinct()
    // Three types (Too Many Types 2) fill the types' line, and on a small screen pushed the level off the card:
    // the level goes on the name's line then, as in the compact card.
    val levelOnName = compact || types.size > 2
    Row(verticalAlignment = Alignment.Top) {
        // At least the icon's width; wider when the side's word is (GEGNER, ENEMIGO).
        Column(Modifier.widthIn(min = u * icon)) {
            if (side != null) SideLabel(side, nameLine, small, sideColor, sideShadow)
            // A tap opens its DEX entry ([LocalDexLink]).
            Box(
                Modifier.dexLink(if (mon.isEgg) 0 else mon.species, mon.name, PixelRoundedShape(u * 4))
                    .monIconBox(u * icon, u, mon.shiny, OptionColors.listFill),
                contentAlignment = Alignment.Center,
            ) {
                MonIcon(mon, size = u * (icon - 4), fit = true)
            }
        }
        Spacer(Modifier.width(u * 5))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 2)) {
            Row(Modifier.heightIn(min = nameLine), verticalAlignment = Alignment.CenterVertically) {
                // The name takes what the state pill leaves.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    GbaText(
                        mon.name, OptionColors.label, OptionColors.labelShadow, if (compact) small else m,
                        modifier = Modifier.weight(1f, fill = false).dexNameLink(if (mon.isEgg) 0 else mon.species, mon.name),
                    )
                    GenderMark(mon.genderSymbol, if (compact) small else m, Modifier.padding(start = u * 2))
                    if (mon.shiny) ShinySparkle(if (compact) small else m, Modifier.padding(start = u * 3))
                    if (caught) PixelArt(PixelIcons.pokeBall, caughtBall, Modifier.padding(start = u * 3).size(u * 9))
                    if (levelOnName) {
                        Spacer(Modifier.width(u * 4))
                        Stat(tr("Lv"), "${mon.level}", small)
                    }
                    if (mon.status.isNotEmpty()) StatusBadge(mon.status, Modifier.padding(start = u * 4))
                }
                if (!compact && state.isNotEmpty()) VerdictPill(tr(state), VerdictGrey)
            }
            if (!compact) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    types.forEach { TypeBadge(it) }
                    if (!levelOnName) {
                        Spacer(Modifier.width(u * 2))
                        Stat(tr("Lv"), "${mon.level}", small)
                    }
                    Spacer(Modifier.weight(1f))
                    if (order != null) TurnOrderPill(order) else ThreatPill(mon, threats)
                }
            }
            SummaryBar(tr("HP"), "${mon.hp}/${mon.maxHp}", mon.hp, mon.maxHp, AppColors.hpColor(mon.hp, mon.maxHp), small)
        }
    }
}

/** The height of [BattlerCard]'s name line, which its side label shares. */
private fun battlerNameLine(compact: Boolean, m: GbaTextMetrics, small: GbaTextMetrics) =
    (if (compact) small else m).lineHeight

/** YOU / FOE / 1ST, centred on a name line [height] tall. */
@Composable
private fun SideLabel(side: String, height: androidx.compose.ui.unit.Dp, small: GbaTextMetrics, color: Color? = null, shadow: Color? = null) {
    Box(Modifier.height(height), contentAlignment = Alignment.CenterStart) {
        // A menu style's label is a pill (INFO's YOU / FOE, SUGGESTIONS' 1ST / 2ND / 3RD).
        if (OptionColors.joined) StylePill(tr(side), small, fill = color, shadow = shadow)
        else GbaText(tr(side), OptionColors.value, OptionColors.valueShadow, small, maxLines = 1)
    }
}

/** YOUR MOVES: the summary's move rows, one per move, sharing out the height. */
@Composable
private fun MovesColumn(
    player: List<MonView>, opponent: List<MonView>, showHints: Boolean, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    /** A menu style's panel: every other move on the stripe. */
    striped: Boolean = false,
    /** A heading cell sits over the first move ([HeadedBlock]). */
    headed: Boolean = false,
) {
    // A double battle's moves: the picked Pokémon's alone, under its name ([LocalDoublePick]).
    val pick = LocalDoublePick.current
    val all = player
    val player = player.picked(pick?.mine)
    val named = pick != null && all.size > 1
    val single = player.size <= 1
    // A double battle's moves keep the tall rows: a pill per foe needs the second line.
    val fits = single && !named
    val foeCount = opponent.size
    Column(if (fits) modifier else modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (single) 0.dp else m.u * 2)) {
        if (player.isEmpty()) GbaText("-", OptionColors.muted, OptionColors.mutedShadow, small)
        player.forEach { mon ->
            // (A single battle's moves need no heading - the verdicts say whose they are.)
            if (!single || (named && !headed)) GbaText(tr("{0}'S MOVES", mon.name), OptionColors.value, OptionColors.valueShadow, small)
            if (mon.moves.isEmpty()) GbaText(tr("NO MOVE DATA"), OptionColors.muted, OptionColors.mutedShadow, small)
            val rowMod = if (fits) cappedRow(m.u).fillMaxWidth() else Modifier.fillMaxWidth().height(m.u * 56)
            val count = if (single) 4 else mon.moves.size
            val cells = OptionColors.cells
            // Against one foe, with BATTLE HINTS on: each move's damage as a share of its HP, and the BEST one.
            val (damage, bestMove) = rememberMoveNumbers(mon.moves, mon, opponent.singleOrNull(), showHints)
            for (i in 0 until count) {
                if (striped && cells != null) {
                    // A block of connected move cells (HG's / Black's move boxes), in turns of the two fills.
                    val short = LocalShortCompanion.current
                    MoveCell(
                        mon.moves.getOrNull(i), m, small,
                        rowMod.cell(if (i % 2 == 0) cells.a else cells.b, cells.line, m.u, top = i == 0 && !headed, bottom = i == count - 1),
                        oneLine = short, best = i == bestMove, showPower = damage.getOrNull(i) == null,
                    ) { mv ->
                        val tight = short || LocalMoveCellOneLine.current
                        if (showHints && foeCount >= 1) MoveVerdict(mv, foeCount, short = foeCount > 1 || tight) else MoveKindIcon(mv, m)
                        // A one-line cell keeps the name's room: the range, no hit count.
                        damage.getOrNull(i)?.let { DamageLabel(it, small, hits = !tight) }
                    }
                } else BattleMoveRow(mon.moves.getOrNull(i), showHints, foeCount, m, small, rowMod, damage = damage.getOrNull(i),
                    best = i == bestMove)
            }
        }
    }
}

/** A type-colored stripe, the name with its verdict vs the foe, then type / power / PP. */
@Composable
internal fun BattleMoveRow(
    mv: MoveView?, showHints: Boolean, foeCount: Int, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    /** A foe's move: its verdicts are what it does to the player, so super effective reads red. */
    threat: Boolean = false,
    /** Just the multiplier beside the name (FOE DETAILS' half-width grid). */
    shortVerdict: Boolean = false,
    /** Its damage as a share of the foe's HP, before PWR (INFO against one foe). */
    damage: DamageRange? = null,
    /** The BEST pick against the foe ([bestMoveIndex]). */
    best: Boolean = false,
) {
    val u = m.u
    val edge = mv?.let { AppColors.typeColors[it.type] } ?: OptionColors.muted
    // Out of PP: still listed, but faded - it can't be picked.
    Box(
        modifier
            .alpha(if (mv != null && mv.pp == 0) 0.45f else 1f)
            .drawBehind {
                val px = u.toPx()
                if (mv != null) drawPixelRoundRect(edge, Offset(0f, 2 * px), Size(3 * px, size.height - 4 * px), radius = px, step = px)
            }
            .padding(start = u * 8),
    ) {
        if (mv == null) {
            GbaText("—", OptionColors.muted, OptionColors.mutedShadow, small, modifier = Modifier.align(Alignment.CenterStart))
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            // A fixed-width game font (Gen 1's 8px letters: THUNDERBOLT is 11 of them) gets
            // the whole line for the name; the verdict moves down beside the type.
            val wideFont = LocalGameFont.current != null
            Row(verticalAlignment = Alignment.CenterVertically) {
                GbaText(mv.name, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                if (best) BestMoveTag(Modifier.padding(end = u * 3))
                if (!wideFont && showHints && foeCount <= 1) MoveVerdict(mv, foeCount, short = shortVerdict, threat = threat)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(mv.type)
                MoveKindIcon(mv, m)
                if (wideFont && showHints && foeCount <= 1) {
                    Spacer(Modifier.width(u * 4))
                    MoveVerdict(mv, foeCount, short = true, threat = threat)
                }
                damage?.let { DamageLabel(it, small) }
                Spacer(Modifier.weight(1f))
                // With a damage range, the share of the foe's HP says more than the power (and needs its room).
                if (damage == null) {
                    Stat(tr("PWR"), powerLabel(mv.power), small)
                    Spacer(Modifier.width(u * 6))
                }
                Stat(tr("PP"), "${mv.pp}", small)
            }
            // Doubles: a chip per foe needs a line of its own.
            if (showHints && foeCount > 1) Row { Spacer(Modifier.weight(1f)); MoveVerdict(mv, foeCount, threat = threat) }
        }
    }
}

/**
 * A move as HG / Black lay it out (a menu style's move cell): its type tag and name on the first line, then [slot] - the
 * verdict against the foe in battle, its category elsewhere, where the games put the move's place in the 2x2 menu - with
 * power and PP (left / most) at the right. [modifier] draws the cell. A move out of PP is faded; [forget] tags LEARN's pick.
 */
@Composable
internal fun MoveCell(
    mv: MoveView?, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, forget: Boolean = false,
    /** One line - tag, name, [slot] - where a cell is too short for two (battle INFO on a short companion). */
    oneLine: Boolean = false,
    /** The BEST pick against the foe: a gold tag after the name. */
    best: Boolean = false,
    /** False where [slot] carries the move's damage, which says more than its power and needs the room. */
    showPower: Boolean = true,
    slot: @Composable (MoveView) -> Unit,
) {
    val u = m.u
    if (!oneLine) {
        // Two lines only where they fit: a phone's companion window gives the four cells less height than the Thor's
        // bottom screen, and the second line (PWR, PP) came out cut in half under the name.
        // Both layouts composed, one measured: a plain Layout, never a SubcomposeLayout, since SUGGESTIONS and INFO put
        // the cells in rows sized by their intrinsic height (IntrinsicSize.Min), which a SubcomposeLayout can't answer.
        androidx.compose.ui.layout.Layout(
            contents = listOf(
                { MoveCellBody(mv, m, small, Modifier, forget, oneLine = false, best, showPower, slot, pp = true) },
                {
                    androidx.compose.runtime.CompositionLocalProvider(LocalMoveCellOneLine provides true) {
                        MoveCellBody(mv, m, small, Modifier, forget, oneLine = true, best, showPower, slot, pp = true)
                    }
                },
            ),
            modifier = modifier,
        ) { (twoLines, oneLine), c ->
            // The two lines' own height; where the cell is shorter, one line with the PP at its end.
            val width = if (c.hasBoundedWidth) c.maxWidth else androidx.compose.ui.unit.Constraints.Infinity
            val natural = twoLines.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0
            // Its padding (4) and a GBA pixel of each line's leading may go: the Thor's cells were always that snug.
            val fits = !c.hasBoundedHeight || natural - (u * 6).roundToPx() <= c.maxHeight
            val placed = (if (fits) twoLines else oneLine).map { it.measure(c) }
            val w = (placed.maxOfOrNull { it.width } ?: 0).coerceIn(c.minWidth, c.maxWidth)
            val h = (placed.maxOfOrNull { it.height } ?: 0).coerceIn(c.minHeight, c.maxHeight)
            layout(w, h) { placed.forEach { it.place(0, 0) } }
        }
        return
    }
    MoveCellBody(mv, m, small, modifier, forget, oneLine = true, best, showPower, slot)
}

/** True inside a [MoveCell] that fell back to one line for want of height: its slot keeps to the short verdict. */
internal val LocalMoveCellOneLine = androidx.compose.runtime.compositionLocalOf { false }

@Composable
private fun MoveCellBody(
    mv: MoveView?, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, forget: Boolean, oneLine: Boolean,
    best: Boolean, showPower: Boolean, slot: @Composable (MoveView) -> Unit,
    /** One line for want of height (not a short companion's own layout): the PP still goes at its end. */
    pp: Boolean = false,
) {
    val u = m.u
    if (oneLine) {
        Row(
            modifier.alpha(if (mv != null && mv.pp == 0) 0.45f else 1f).padding(horizontal = u * 3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (mv == null) { GbaText("—", OptionColors.muted, OptionColors.mutedShadow, small); return@Row }
            TypeBadge(mv.type)
            Spacer(Modifier.width(u * 3))
            GbaText(mv.name, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f), maxLines = 1)
            if (best) BestMoveTag(Modifier.padding(end = u * 3))
            slot(mv)
            if (pp) { Spacer(Modifier.width(u * 5)); Stat(tr("PP"), "${mv.pp}", small) }
        }
        return
    }
    Column(
        modifier.alpha(if (mv != null && mv.pp == 0) 0.45f else 1f).padding(horizontal = u * 4, vertical = u * 2),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        if (mv == null) {
            GbaText("—", OptionColors.muted, OptionColors.mutedShadow, small)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(mv.type)
            Spacer(Modifier.width(u * 4))
            GbaText(mv.name, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f, fill = false), maxLines = 1)
            if (forget) { Spacer(Modifier.width(u * 4)); ForgetTag() }
            if (best) BestMoveTag(Modifier.padding(start = u * 4))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            slot(mv)
            Spacer(Modifier.weight(1f))
            if (showPower) {
                Stat(tr("PWR"), powerLabel(mv.power), small)
                Spacer(Modifier.width(u * 5))
            }
            val max = maxOf(com.pokedaisy.app.companion.data.moveStats(mv.id)?.pp ?: 0, mv.pp)
            Stat(tr("PP"), if (max > 0 && !LocalShortCompanion.current) "${mv.pp}/$max" else "${mv.pp}", small)
        }
    }
}

/** A move's damage range ("40-47%"; "KO" in the value colour when even the lowest roll finishes the foe, "KO?" when
 *  only a high roll does), beside its verdict. */
@Composable
internal fun DamageLabel(d: DamageRange, small: GbaTextMetrics, hits: Boolean = true) {
    Spacer(Modifier.width(small.u * 4))
    val ko = d.knocksOut || d.mayKnockOut
    GbaText(d.label, if (ko) OptionColors.value else OptionColors.muted,
        if (ko) OptionColors.valueShadow else OptionColors.mutedShadow, small, maxLines = 1)
    // How many hits it takes from the HP the foe has left ("2HKO"): the same colour as a KO, since it's the plan.
    d.hitsLabel?.takeIf { hits }?.let {
        Spacer(Modifier.width(small.u * 3))
        GbaText(it, OptionColors.value, OptionColors.valueShadow, small, maxLines = 1)
    }
}

/** The BEST tag on the move [bestMoveIndex] picks (BATTLE HINTS' pick, gold like SUGGESTIONS'). */
@Composable
internal fun BestMoveTag(modifier: Modifier = Modifier) {
    Box(modifier) { VerdictPill(tr("BEST"), SuggestGold) }
}

/** Who moves first, on the foe's card: FASTER (red: it acts before you), SLOWER (green), SPEED TIE (grey, a coin flip). */
@Composable
internal fun TurnOrderPill(order: TurnOrder) {
    val (words, color) = turnOrderTag(order)
    VerdictPill(words, color)
}

/** [TurnOrderPill]'s words and colour, shared with the FIGHT list's first row. */
internal fun turnOrderTag(order: TurnOrder): Pair<String, Color> = when (order) {
    TurnOrder.FOE_FIRST -> tr("FASTER") to verdictColor(50)
    TurnOrder.YOU_FIRST -> tr("SLOWER") to verdictColor(200)
    TurnOrder.TIE -> tr("SPEED TIE") to VerdictGrey
}

/** Who moves first against a single foe, where BATTLE HINTS is on and its Speed may be shown (SPOILERS keeps a foe's
 * stats hidden). */
internal fun infoTurnOrder(player: List<MonView>, opponent: List<MonView>, showHints: Boolean): TurnOrder? =
    if (!showHints || player.size != 1 || opponent.size != 1 || Spoilers.hiding) null
    else turnOrder(player[0], opponent[0])

/** How [mv] fares: one plain-words pill against a single foe, a "NAME 2x"
 * chip per foe in a double battle. Status moves ignore the type chart. */
@Composable
internal fun MoveVerdict(mv: MoveView, foeCount: Int, short: Boolean = false, threat: Boolean = false) {
    // A foe's move against the player: what's good for it is bad news.
    fun color(pct: Int) = if (threat) threatColor(pct) else verdictColor(pct)
    when {
        mv.pp == 0 -> VerdictPill(tr("NO PP"), VerdictGrey)
        // A status move says what it does where its effect is known (the original games' moves), else STATUS.
        mv.power == 0 -> if (!short) VerdictPill(statusMoveTag(mv.id) ?: tr("STATUS"), VerdictGrey)   // short: its "PWR -" says it
        mv.vs.isEmpty() -> {}
        foeCount > 1 || mv.vs.size > 1 -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            mv.vs.forEach { v -> VerdictPill("${v.vsName} ${v.label}", color(v.pct)) }
        }
        // Just the multiplier, where the line is short (its colour still says which).
        short -> mv.vs[0].let { v -> VerdictPill(v.label, color(v.pct)) }
        else -> mv.vs[0].let { v -> VerdictPill(verdictWords(v.pct, v.label), color(v.pct)) }
    }
}

/** What status move [id] does in a few words, or null where that isn't known or would only be a part of it. */
internal fun statusMoveTag(id: Int): String? = moveStats(id)?.takeIf { CfruMoves.told(id) }
    ?.let { statusMoveTag(it.effect) ?: cfruStatusMoveTag(it.effect) }

/** A status move's effect in a few words for its verdict pill (the move page says it in full: [moveEffectWords]); null for
 * effects without a short word. The user's own stats with +, the foe's with -. */
internal fun statusMoveTag(effect: String): String? = when (effect) {
    "SLEEP" -> tr("SLEEP")
    "POISON" -> tr("POISON")
    "TOXIC" -> tr("BAD POISON")
    "PARALYZE" -> tr("PARALYZE")
    "CONFUSE" -> tr("CONFUSE")
    "ATTACK_UP" -> tr("ATK +1")
    "ATTACK_UP_2" -> tr("ATK +2")
    "DEFENSE_UP" -> tr("DEF +1")
    "DEFENSE_UP_2" -> tr("DEF +2")
    "SPEED_UP" -> tr("SPD +1")
    "SPEED_UP_2" -> tr("SPD +2")
    "SPECIAL_ATTACK_UP" -> tr("SP. ATK +1")
    "SPECIAL_ATTACK_UP_2" -> tr("SP. ATK +2")
    "SPECIAL_DEFENSE_UP" -> tr("SP. DEF +1")
    "SPECIAL_DEFENSE_UP_2" -> tr("SP. DEF +2")
    "EVASION_UP" -> tr("EVASION +1")
    "ATTACK_DOWN" -> tr("FOE ATK -1")
    "DEFENSE_DOWN" -> tr("FOE DEF -1")
    "SPEED_DOWN" -> tr("FOE SPD -1")
    "ACCURACY_DOWN" -> tr("FOE ACC -1")
    "RESTORE_HP" -> tr("HEAL 1/2")
    "REST" -> tr("SLEEP, FULL HP")
    "PROTECT" -> tr("PROTECT")
    else -> null
}

/** The harsher drops, in a CFRU game (Radical Red) only for now: the other games' status moves still say STATUS. */
internal fun cfruStatusMoveTag(effect: String): String? = if (!CfruMoves.known) null else when (effect) {
    "ATTACK_DOWN_2" -> tr("FOE ATK -2")
    "DEFENSE_DOWN_2" -> tr("FOE DEF -2")
    "SPEED_DOWN_2" -> tr("FOE SPD -2")
    "SPECIAL_ATTACK_DOWN" -> tr("FOE SP. ATK -1")
    "SPECIAL_ATTACK_DOWN_2" -> tr("FOE SP. ATK -2")
    "SPECIAL_DEFENSE_DOWN_2" -> tr("FOE SP. DEF -2")
    else -> null
}

@Composable
internal fun VerdictPill(text: String, color: Color) {
    GameTag(text, color)
}

/** Darker than [AppColors.multiplierColor]'s bar colors, so white text reads on them. */
internal fun verdictColor(pct: Int): Color = when {
    pct == 0 -> Color(0xFF585048)
    pct > 100 -> Color(0xFF389830)
    pct < 100 -> Color(0xFFD04030)
    else -> VerdictGrey
}

/** [verdictColor] from the player's side: a foe's super-effective hit is red, a resisted one green. */
private fun threatColor(pct: Int): Color = when {
    pct == 0 || pct < 100 -> verdictColor(200)
    pct > 100 -> verdictColor(50)
    else -> VerdictGrey
}

internal val VerdictGrey = Color(0xFF8C8C94)

/** A shiny Pokémon's gold sparkle, after its name (INFO's cards, the summary): drawn at [m]'s font pixel, so it's the
 * size of the letters beside it on any screen. */
@Composable
internal fun ShinySparkle(m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val cell = with(androidx.compose.ui.platform.LocalDensity.current) { m.fontPixel.toDp() }
    ShadowedPixelIcon(PixelIcons.sparkle, ShinyGold, OptionColors.labelShadow, m, modifier = modifier, cell = cell)
}

/** A Pokémon icon's [size] square box: [fill], or for a [shiny] one a gold frame on pale gold (INFO's cards, the summary). */
internal fun Modifier.monIconBox(size: androidx.compose.ui.unit.Dp, u: androidx.compose.ui.unit.Dp, shiny: Boolean, fill: Color): Modifier =
    if (shiny) size(size).clip(PixelRoundedShape(u * 4)).background(ShinyGold).padding(u * 2).clip(PixelRoundedShape(u * 3)).background(ShinyPale)
    else size(size).clip(PixelRoundedShape(u * 4)).background(fill)

/** A shiny Pokémon's colours (the battle screen's SHINY plate, INFO's sparkle and icon frame): pale gold, gold and amber,
 * apart from SUGGESTIONS' saturated gold. */
internal val ShinyPale = Color(0xFFFFF2B0)
internal val ShinyGold = Color(0xFFE8A800)
internal val ShinyAmber = Color(0xFF8A5400)
/** Battle INFO's STATS button. */
internal val StatsPurple = Color(0xFF9070D0)
internal val StatsPurpleDark = Color(0xFF5C4490)

/** The foe's defensive chart - what to hit it with (strongest first), and what
 * not to - then [FoeFacts] and its moves with what each does to the player's
 * battler(s) ([playerCount]). Scrolls when it's long, with a fade at the bottom
 * edge while there's more below; a single battle's matchups fit above the fold,
 * as they did before the rest was added. [matchups] off (hints off) leaves them
 * out. [expanded] (FOE DETAILS) puts the facts and moves first, the moves two by
 * two, and the matchups after, a line a group. [bottomRoom] keeps the end clear
 * of the floating button. */
@Composable
private fun FoeDetailsColumn(
    opponent: List<MonView>, playerCount: Int, showHints: Boolean, matchups: Boolean, dexTables: PokedexTables?,
    m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    expanded: Boolean = false, bottomRoom: androidx.compose.ui.unit.Dp = 0.dp,
    /** In a menu style's panel: its band names a single foe, groups sit on stripes, sub-heads over the rest. */
    styled: Boolean = false,
    /** The CATCH line, first in the column (a wild battle with one foe). */
    catchChances: List<com.pokedaisy.app.companion.data.BallChance> = emptyList(),
) {
    // A double battle: the picked foe's alone ([LocalDoublePick]).
    val opponent = opponent.picked(LocalDoublePick.current?.theirs)
    // SPOILERS on HIDE: what the game never shows of a foe (ability, item, nature, stats, moves) stays out; matchups stay.
    val hide = com.pokedaisy.app.companion.Spoilers.hiding
    // A new foe starts at the top.
    val scroll = key(opponent.map { it.species to it.level }) { rememberScrollState() }
    // A double battle's verdicts take a line of their own (a pill per target).
    val moveRow = m.u * if (showHints && playerCount > 1) 64 else 48
    Box(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = bottomRoom), verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
            opponent.forEachIndexed { i, foe ->
                if (i > 0) Separator(m, Modifier.fillMaxWidth())
                val groups = listOf(
                    tr("WEAK TO") to foe.weaknesses.sortedByDescending { it.pct },
                    tr("RESISTS") to foe.resistances.sortedBy { it.pct },
                    tr("IMMUNE TO") to foe.immunities,
                ).filter { it.second.isNotEmpty() }
                if (i == 0 && catchChances.isNotEmpty()) {
                    if (styled) {
                        val c = OptionColors.foeCellsOrPlain
                        CatchLine(catchChances, m, small, Modifier.fillMaxWidth().cell(c.a, c.line, m.u, top = true, bottom = true), catchLinePadding(m))
                    } else {
                        CatchLine(catchChances, m, small, Modifier.fillMaxWidth(), catchLinePadding(m))
                        Separator(m, Modifier.fillMaxWidth())
                    }
                }
                if (expanded && styled) {
                    val c = OptionColors.foeCellsOrPlain
                    val u = m.u
                    // (No STATS block while nothing about the foe beyond its types has been read.)
                    if (!hide && hasFoeFacts(foe, dexTables)) Column {
                        HeadCell(if (opponent.size > 1) foe.name else tr("STATS"), c, small)
                        Box(Modifier.fillMaxWidth().cell(c.a, c.line, u, top = false, bottom = true).padding(horizontal = u * 4, vertical = u * 3)) {
                            FoeFacts(foe, dexTables, m, small, wide = true)
                        }
                    }
                    if (!hide) Column {
                        HeadCell(tr("{0}'S MOVES", foe.name), c, small)
                        if (foe.moves.isEmpty()) Box(Modifier.fillMaxWidth().cell(c.a, c.line, u, top = false, bottom = true).padding(u * 4)) {
                            GbaText(tr("NO MOVE DATA"), OptionColors.muted, OptionColors.mutedShadow, small)
                        }
                        val rows = foe.moves.chunked(2)
                        rows.forEachIndexed { r, pair ->
                            val fill = if (r % 2 == 0) c.a else c.b
                            Row(Modifier.fillMaxWidth().height(moveRow)) {
                                for (j in 0 until 2) MoveCell(pair.getOrNull(j), m, small,
                                    Modifier.weight(1f).fillMaxHeight().cell(fill, c.line, u, top = false, bottom = r == rows.lastIndex, left = j == 0, right = j == 1)) { v ->
                                    if (showHints) MoveVerdict(v, playerCount, short = true, threat = true) else MoveKindIcon(v, m)
                                }
                            }
                        }
                    }
                    if (matchups && groups.isNotEmpty()) Column {
                        HeadCell(tr("{0} IS", foe.name), c, small)
                        groups.forEachIndexed { g, (label, list) ->
                            Box(Modifier.fillMaxWidth().cell(if (g % 2 == 0) c.a else c.b, c.line, u, top = false, bottom = g == groups.lastIndex)
                                .padding(horizontal = u * 4, vertical = u * 3)) {
                                MatchupGroup(label, list, small, inline = true)
                            }
                        }
                    }
                    return@forEachIndexed
                }
                if (expanded) {
                    if (opponent.size > 1) GbaText(foe.name, OptionColors.value, OptionColors.valueShadow, small)
                    if (!hide) FoeFacts(foe, dexTables, m, small, wide = true)
                    if (hide) Unit else if (foe.moves.isEmpty()) GbaText(tr("NO MOVE DATA"), OptionColors.muted, OptionColors.mutedShadow, small)
                    else foe.moves.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.u * 6)) {
                            for (j in 0 until 2) BattleMoveRow(pair.getOrNull(j), showHints, playerCount, m, small,
                                Modifier.weight(1f).height(moveRow), threat = true, shortVerdict = true)
                        }
                    }
                    if (matchups && groups.isNotEmpty()) {
                        Separator(m, Modifier.fillMaxWidth())
                        groups.forEach { (label, list) -> MatchupGroup(label, list, small, inline = true) }
                    }
                    return@forEachIndexed
                }
                if (styled) {
                    val c = OptionColors.foeCellsOrPlain
                    val u = m.u
                    // Blocks of connected cells, each under a heading cell: what it's weak to, its stats, its moves.
                    if (matchups) Column {
                        HeadCell(tr("{0} IS", foe.name), c, small)
                        if (groups.isEmpty()) Box(Modifier.fillMaxWidth().cell(c.a, c.line, u, top = false, bottom = true).padding(u * 4)) {
                            GbaText(tr("NO MATCHUP DATA"), OptionColors.muted, OptionColors.mutedShadow, small)
                        }
                        groups.forEachIndexed { g, (label, list) ->
                            Box(Modifier.fillMaxWidth().cell(if (g % 2 == 0) c.a else c.b, c.line, u, top = false, bottom = g == groups.lastIndex)
                                .padding(horizontal = u * 4, vertical = u * 3)) {
                                MatchupGroup(label, list, small)
                            }
                        }
                    }
                    if (!hide && hasFoeFacts(foe, dexTables)) Column {
                        HeadCell(tr("STATS"), c, small)
                        Box(Modifier.fillMaxWidth().cell(c.a, c.line, u, top = false, bottom = true).padding(horizontal = u * 4, vertical = u * 3)) {
                            FoeFacts(foe, dexTables, m, small, wide = false)
                        }
                    }
                    if (!hide && foe.moves.isNotEmpty()) Column {
                        HeadCell(tr("{0}'S MOVES", foe.name), c, small)
                        foe.moves.forEachIndexed { k, mv ->
                            MoveCell(mv, m, small, Modifier.fillMaxWidth().height(moveRow)
                                .cell(if (k % 2 == 0) c.a else c.b, c.line, u, top = false, bottom = k == foe.moves.lastIndex)) { v ->
                                if (showHints) MoveVerdict(v, playerCount, short = playerCount > 1, threat = true) else MoveKindIcon(v, m)
                            }
                        }
                    }
                    return@forEachIndexed
                }
                if (matchups) {
                    GbaText(tr("{0} IS", foe.name), OptionColors.value, OptionColors.valueShadow, small)
                    if (groups.isEmpty()) GbaText(tr("NO MATCHUP DATA"), OptionColors.muted, OptionColors.mutedShadow, small)
                    groups.forEach { (label, list) -> MatchupGroup(label, list, small) }
                    Separator(m, Modifier.fillMaxWidth())
                }
                if (!hide) FoeFacts(foe, dexTables, m, small, wide = false)
                if (!hide && foe.moves.isNotEmpty()) {
                    GbaText(tr("{0}'S MOVES", foe.name), OptionColors.value, OptionColors.valueShadow, small)
                    foe.moves.forEach { mv ->
                        BattleMoveRow(mv, showHints, playerCount, m, small, Modifier.fillMaxWidth().height(moveRow), threat = true)
                    }
                }
            }
        }
        if (scroll.canScrollForward) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(m.u * 12)
                    .background(Brush.verticalGradient(listOf(Color.Transparent,
                        if (styled) OptionColors.listFill else OptionColors.titleFill))),
            )
        }
    }
}

/**
 * What the foe's own types do to [mon] - its types (its likely same-type
 * attacks) are the guess the card can fit; its real moves are under its matchups: "ROCK 2x" in
 * red when one lands super effectively, "RESISTS" in green when
 * every one is resisted, nothing when it's neutral.
 */
@Composable
internal fun ThreatPill(mon: MonView, threats: List<MonView>) {
    val hits = remember(mon.types, threats) { threats.flatMap { typesVs(it.types, mon.types) } }
    if (hits.isEmpty()) return
    val worst = hits.maxBy { it.pct }
    when {
        worst.pct > 100 -> FittingVerdictPill("${com.pokedaisy.app.companion.data.typeLabel(worst.type)} ${worst.label}", worst.label, verdictColor(50))
        worst.pct < 100 -> FittingVerdictPill(tr("RESISTS"), worst.label, verdictColor(200))
    }
}

/** A [VerdictPill] of [text], or of [short] where [text] doesn't fit the room left to it (a DS game's companion over its
 * button bar: two types and the level left too little, and RESISTS was cut to RESIS). */
@Composable
private fun FittingVerdictPill(text: String, short: String, color: Color) {
    // Both composed, the one that fits placed (a plain Layout: the card's rows ask for intrinsic sizes).
    androidx.compose.ui.layout.Layout({ VerdictPill(text, color); VerdictPill(short, color) }) { (fullM, shortM), c ->
        val loose = c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)
        val full = fullM.measure(loose)
        val p = if (full.width <= c.maxWidth) full else shortM.measure(c.copy(minWidth = 0))
        layout(p.width, p.height) { p.place(0, 0) }
    }
}

/** Each of [attackers]' types against a Pokémon of [defenders]' types. */
private fun typesVs(attackers: List<String>, defenders: List<String>): List<TypeMatchup> {
    val d = defenders.map(::typeIdOf)
    val d1 = d.getOrElse(0) { TYPE_NONE }
    if (d1 == TYPE_NONE) return emptyList()
    val d2 = d.getOrElse(1) { TYPE_NONE }
    val d3 = d.getOrElse(2) { TYPE_NONE }
    return attackers.filter { it.isNotEmpty() }.distinct().mapNotNull { name ->
        val atk = typeIdOf(name).takeIf { it != TYPE_NONE } ?: return@mapNotNull null
        val pct = typeMultiplierPct(atk, d1, d2, d3)
        TypeMatchup(name, formatMultiplier(pct), pct)
    }
}

/**
 * The foe's party in the bottom bar, as big as the space between the buttons
 * allows (up to the buttons' own height) - like the summary's party strip.
 */
@Composable
internal fun FoeTeamStrip(
    team: List<MonView>,
    seen: Set<Int>,
    shown: Int,
    small: GbaTextMetrics,
    onSelect: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val cell = minOf(NavButtonSize, (maxWidth - 4.dp * (team.size - 1)) / team.size)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            team.forEachIndexed { i, mon ->
                // (One that fainted was out, even if nobody had the companion open then.)
                FoeSlot(mon, i in seen || i == shown || (mon.hp == 0 && mon.maxHp > 0), i == shown, small, cell, { onSelect(i) })
            }
        }
    }
}

/** One of the foe's party: its icon and level once seen (faded when fainted), else a
 * Poké Ball; [current] (the one the screen shows) gets a red frame. */
@Composable
internal fun FoeSlot(mon: MonView, shown: Boolean, current: Boolean, small: GbaTextMetrics, cell: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val u = small.u
    val noRipple = remember { MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(cell)
            // The D-pad's focus (the companion's window), over the slot's own frame.
            .gbaFocusRing(focused, PixelRoundedShape(u * 3))
            .drawBehind {
                val px = u.toPx()
                val frame = if (current) listOf(OptionColors.value to 2 * px, OptionColors.valueShadow to px) else OptionColors.titleLayers.inPx(px)
                drawLayeredBox(frame, if (shown) OptionColors.titleFill else OptionColors.listFill, radius = 3 * px)
            }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onClick)
            .semantics { contentDescription = if (shown) tr("{0} Lv {1}", mon.name, mon.level) else tr("Unknown foe Pokémon") },
    ) {
        if (shown) {
            MonIcon(mon, size = cell * 0.85f, modifier = Modifier.alpha(if (mon.hp == 0) 0.35f else 1f), fit = true)
        } else {
            PixelArt(PixelIcons.pokeBall, caughtBall, Modifier.size(cell * 0.5f))
        }
    }
}

/** INFO's moves under their heading: a verdict pill on the second line needs a little more than the summary's rows. */
internal const val INFO_MOVES_BODY_MIN = 4 * 44
