package com.pokedaisy.app.companion.ui

import kotlinx.coroutines.IO

import androidx.compose.ui.graphics.RectangleShape
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_FEMALE
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE
import com.pokedaisy.app.companion.data.MonStats
import com.pokedaisy.app.companion.data.abilityIn
import com.pokedaisy.app.companion.data.abilitySlotReadable
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.TypeMatchup
import com.pokedaisy.app.companion.data.eggHatchName
import com.pokedaisy.app.companion.ui.theme.AppColors

/**
 * A party member's summary, filling the PARTY tab (opened by tapping a slot):
 * name / level / gender / types / HP top-left, type matchups bottom-left,
 * the four moves on the right - in the app's OPTION-screen windows. Up/down
 * cycle through the party (wrapping), back returns to the slots; the buttons
 * are the battle screen's [PlatinumButton]s with pixel-art icons.
 *
 * Takes the whole party plus an index (not one [MonView]) so it keeps
 * following live telemetry while open. STATS (when the read has IVs, i.e.
 * the native paths) swaps the moves for [MonStatsSection], and stays swapped
 * while cycling through the party. LEARN ([learn], where `MoveLearning.available`)
 * puts the moves on the left and [CanLearnSection] on the right: a picked option
 * tags the move it would replace FORGET. TAKE ([itemUse], FieldItems.kt) shows when the Pokémon
 * holds an item the game lets it give up: it asks first, then says what happened. The party (or a
 * box's Pokémon, six at a time) is a column on the right with Back under it, like battle INFO's
 * foe team; the PC's DEPOSIT (a party Pokémon) or WITHDRAW (a box one) sits with STATS / LEARN.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonDetailScreen(
    party: List<MonView>,
    index: Int,
    onIndexChange: (Int) -> Unit,
    onBack: () -> Unit,
    /** A second tap on the active party slot: open that Pokémon's dex entry. */
    onOpenDex: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Open on the STATS page (screenshot tests). */
    initialShowStats: Boolean = false,
    /** The move advice's game data; null = no LEARN page. */
    learn: LearnContext? = null,
    /** BATTLE HINTS: a 3DS game's LEARN page draws its verdicts ([learn] carries the other games'). */
    hintsOn: Boolean = true,
    /** Open on the LEARN page with this option (a move id) picked (screenshot tests). */
    initialLearnPick: Int? = null,
    /** Open on this move's page (screenshot tests, which can't tap). */
    initialMove: Int? = null,
    /** TAKE (a held item back to the bag); null or a game without it = no button. */
    itemUse: com.pokedaisy.app.companion.ItemUse? = null,
    /** Open with TAKE's question up (screenshot tests). */
    initialTakeAsk: Boolean = false,
    /** A TAKE result popped up first - for screenshot tests. */
    initialNotice: ItemNotice? = null,
    /** DEPOSIT (a party Pokémon's summary: into a PC box); null = no button. */
    onDeposit: (() -> Unit)? = null,
    /** WITHDRAW (a box Pokémon's summary: into the party, or SWAP's pick when it's full); null = no button. */
    onWithdraw: (() -> Unit)? = null,
    /** MOVE (a box Pokémon's summary: into another box, Gold / Silver / Crystal); null = no button. */
    onMove: (() -> Unit)? = null,
    /** Open with TRADE EVOLUTIONS' question up (screenshot tests). */
    initialEvolveAsk: Boolean = false,
    /** It's the party on show, not a box: SWITCH trades two of its Pokémon. */
    partyOrder: Boolean = true,
    /** Open on SWITCH's party (screenshot tests). */
    initialSwitching: Boolean = false,
    /** The running game's dex tables, for the STATS page's ABILITY row; null = no row. */
    dexTables: PokedexTables? = null,
    /** Open with the CENTER's list up (screenshot tests). */
    initialCenterMenu: Boolean = false,
    /** Newly available party/storage operations on this host. */
    partyBadge: String? = itemUse?.partyBadge,
    /** Open with QUICK HATCH's question up (screenshot tests). */
    initialHatchAsk: Boolean = false,
) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val gap = m.u * 3
    var showStats by remember { mutableStateOf(initialShowStats) }
    var showLearn by remember { mutableStateOf(initialLearnPick != null) }
    // The picked CAN LEARN option, by move id (0 = none); kept while cycling through the party.
    var learnPick by remember { mutableStateOf(initialLearnPick ?: 0) }
    // A 3DS game: its own list from the cart (XyLearnSection), the shared tables aren't filled for it.
    val xyLearn = com.pokedaisy.app.companion.data.activeGame.isN3ds && XyDexNow.detail != null
    val canLearn = xyLearn || learn != null && com.pokedaisy.app.companion.data.MoveLearning.available(learn.tables, learn.guide)
    // SWITCH: the party takes the summary's place and the Pokémon tapped there trades places with this one, as in the game's
    // party menu (the column beside the summary only steps through the Pokémon).
    val reorders = itemUse?.takeIf { partyOrder && it.canReorderParty() && party.size > 1 }
    // MOVES: dragging one onto another changes the order in the game too (its own summary does the same).
    val moveOrder = itemUse?.takeIf { partyOrder && it.canReorderMoves() }
    var switching by remember { mutableStateOf(initialSwitching) }
    // What each Pokémon holds, asked of the game whenever the party read changes (TAKE).
    val takes = itemUse?.takeIf { it.canTake() }
    var held by remember { mutableStateOf<List<com.pokedaisy.app.companion.data.PartyTarget>>(emptyList()) }
    fun refreshHeld() = takes?.heldItems { t -> held = t.targets }
    remember { refreshHeld(); true } // in the first composition: a screenshot draws one frame
    LaunchedEffect(party) { refreshHeld() }
    // What the Pokémon on show holds (it, not one the read hasn't caught up with), and whether TAKE can have it.
    fun heldOf(i: Int) = held.getOrNull(i)?.takeIf { t ->
        val mon = party.getOrNull(i)
        t.heldItem != 0 && mon != null && (mon.personality == 0L || mon.personality == t.personality)
    }
    val heldHere = heldOf(index)?.takeIf { it.verdict == com.pokedaisy.app.companion.data.SlotVerdict.OK }
    // TAKE's question, then what it did (null = closed).
    var takeAsk by remember { mutableStateOf(initialTakeAsk) }
    var takeResult by remember { mutableStateOf<String?>(null) }
    // A TAKE that went through closes its question and pops up like the bag's USE / GIVE.
    var notice by remember { mutableStateOf(initialNotice) }
    // TRADE EVOLUTIONS: which Pokémon the game would evolve by trade (asked whenever the party read changes), the question,
    // then what it said when it didn't.
    val evolves = itemUse?.takeIf { it.canTradeEvolve() }
    var tradeTargets by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    remember { evolves?.tradeEvolveTargets { tradeTargets = it }; true } // in the first composition: a screenshot draws one frame
    LaunchedEffect(party, evolves != null) { evolves?.tradeEvolveTargets { tradeTargets = it } }
    val evoTarget = party.getOrNull(index)?.takeIf { !it.isEgg }?.let { tradeTargets[it.personality] }
    var evolveAsk by remember { mutableStateOf(initialEvolveAsk) }
    // A tapped move's own page (its slot, 0..3), in the summary's window; null = the summary.
    var openMove by remember { mutableStateOf(initialMove) }
    var evolveResult by remember { mutableStateOf<String?>(null) }
    // The POKéMON CENTER (PokemonCenter.kt): its list, then FORGET's moves and its question.
    val center = itemUse?.takeIf { partyOrder }?.center()
    var centerMenu by remember { mutableStateOf(initialCenterMenu) }
    var forgetPick by remember { mutableStateOf(false) }
    var forgetAsk by remember { mutableStateOf<Int?>(null) }
    // RELEARN picked on the companion (the DS games): the move, then the one it replaces when it knows four, then the question.
    var relearnPick by remember { mutableStateOf(false) }
    var relearnMove by remember { mutableStateOf<Int?>(null) }
    var relearnAsk by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // NICKNAME typed on the companion (the DS games): the name so far, null = not naming; small = the small letters' keys.
    var naming by remember { mutableStateOf<String?>(null) }
    var namingSmall by remember { mutableStateOf(false) }
    val centerMon = party.getOrNull(index)?.takeIf { !it.isEgg && it.personality != 0L }
    // What the Move Tutor would list for it (its level-up moves so far it doesn't know); null = not known here.
    val relearnable by androidx.compose.runtime.produceState<List<Int>?>(null, centerMon?.species, centerMon?.level, centerMon?.moves, learn) {
        val mon = centerMon
        val l = learn
        value = if (mon == null || center?.relearn != true) null
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                itemUse?.relearnable(mon) ?: if (l == null) null else com.pokedaisy.app.companion.data.relearnableMoves(l.tables, l.guide, mon.species, mon.level, mon.moves.map { it.id })
            }.getOrNull()
        }
    }
    fun centerDone(r: com.pokedaisy.app.companion.data.CenterResult, ok: String?) {
        val name = centerMon?.name.orEmpty()
        if (r == com.pokedaisy.app.companion.data.CenterResult.OK) { if (ok != null) notice = ItemNotice(0, ok) }
        else notice = ItemNotice(0, centerMessage(r, name), ok = false)
    }
    if (switching && reorders != null) {
        CompanionBackHandler { switching = false }
        Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyGrid(
                party, selected = index, modifier = Modifier.fillMaxWidth().weight(1f),
                onSlotClick = { mon ->
                    val i = party.indexOfFirst { it === mon }
                    switching = false
                    if (i >= 0 && i != index) reorders.reorderParty(index, i) { r ->
                        if (r == com.pokedaisy.app.companion.data.PartySwapResult.SWAPPED) onIndexChange(i)
                        else partySwapMessage(r)?.let { notice = ItemNotice(0, it, ok = false) }
                    }
                },
            )
            OptionTitleWindow(tr("Choose a POKéMON."), m) {
                OptionButton(tr("CANCEL"), m, onClick = { switching = false })
            }
        }
        return
    }
    val namingMon = party.getOrNull(index)
    val typed = naming
    if (typed != null && itemUse != null && namingMon != null) {
        val keys = remember(namingSmall) { nicknameKeys(namingSmall) }
        DexNameSearch(
            typed, keys, if (typed.length < itemUse.nicknameMax) keys.toSet() else emptySet(), m, small,
            onQuery = { naming = it.take(itemUse.nicknameMax) },
            onClose = { naming = null },
            modifier = modifier.fillMaxSize(),
            title = tk("NICKNAME"),
            onDone = {
                // OK on an empty name keeps the one it has, as the game's naming screen does.
                naming = null
                val name = typed.ifEmpty { null }
                if (name != null) itemUse.centerNicknameTo(index, namingMon.personality, name, namingMon.name) { r ->
                    centerDone(r, tr("{0} is now {1}.", namingMon.shownName, name))
                }
            },
            // The keys themselves, in no language.
            toggle = (if (namingSmall) "ABC" else "abc") to { namingSmall = !namingSmall },
        )
        return
    }
    // QUICK HATCH: an Egg's summary gets HATCH; the question, then what it did.
    val hatches = itemUse?.takeIf { it.canHatch() }
    var hatchAsk by remember { mutableStateOf(initialHatchAsk) }
    var hatchResult by remember { mutableStateOf<String?>(null) }
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                // Down the party slides the next one up from below, like a list.
                val down = targetState > initialState
                ((fadeIn(tween(180)) + slideInVertically(tween(200)) { h -> if (down) h / 8 else -h / 8 }) togetherWith
                    (fadeOut(tween(120)) + slideOutVertically(tween(160)) { h -> if (down) -h / 8 else h / 8 })).unlessStill()
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "mon-detail",
        ) { i ->
            // (No early return in here: a `return@AnimatedContent` breaks
            // Compose's slot table mid-transition.)
            val mon = party.getOrNull(i)
            if (mon != null) {
                // One white window, split by separators: info over matchups
                // on the left, the moves on the right.
                // A menu style: the window round blocks of cells with their own borders (the moves), a little more room
                // inside its frame; the parts that aren't cells sit on the window as before.
                val cells = OptionColors.cells?.takeIf { optionLook === OptionLook.Live }
                OptionListWindow(m, Modifier.fillMaxSize(), fill = optionLook.titleFill, margin = if (cells != null) CELL_MARGIN else 0) {
                    val moveOpen = openMove?.takeIf { !showLearn && mon.moves.getOrNull(it) != null }
                    if (moveOpen != null) MoveDetailPage(mon, moveOpen, { openMove = it }, m, small)
                    else Row(Modifier.fillMaxSize()) {
                        if (showLearn && xyLearn) {
                            val options = rememberXyLearnOptions(mon)
                            val forget = options?.firstOrNull { it.move == learnPick }?.advice?.forget?.takeIf { hintsOn } ?: 0
                            MovesSection(mon, m, small, Modifier.weight(0.5f).fillMaxHeight().padding(end = gap), forget = forget)
                            Separator(m, Modifier.fillMaxHeight(), vertical = true)
                            CanLearnSection(options, learnPick, { learnPick = it }, hintsOn, m, small,
                                Modifier.weight(0.5f).fillMaxHeight().padding(start = gap), species = mon.species, level = mon.level)
                        } else if (showLearn && canLearn) {
                            val options = rememberLearnOptions(learn!!, mon)
                            val pick = options?.firstOrNull { it.move == learnPick }
                            val forget = pick?.advice?.forget?.takeIf { learn.showHints } ?: 0
                            MovesSection(mon, m, small, Modifier.weight(0.5f).fillMaxHeight().padding(end = gap), forget = forget)
                            Separator(m, Modifier.fillMaxHeight(), vertical = true)
                            CanLearnSection(options, learnPick, { learnPick = it }, learn.showHints, m, small,
                                Modifier.weight(0.5f).fillMaxHeight().padding(start = gap), species = mon.species, level = mon.level)
                        } else {
                            val heldItem = heldOf(i)
                            val held: (@Composable () -> Unit)? = heldItem?.let { t ->
                                {
                                    HeldItemLine(t.heldItem, small, onTake = if (t.verdict == com.pokedaisy.app.companion.data.SlotVerdict.OK) {
                                        { takeResult = null; takeAsk = true }
                                    } else null, bagFull = t.verdict == com.pokedaisy.app.companion.data.SlotVerdict.BAG_FULL)
                                }
                            }
                            val u = m.u
                            val dexNumber = rememberDexNumber(mon, dexTables)
                            if (cells != null) {
                                // A menu style: INFO and the moves / STATS each a block under a heading, where there's room.
                                HeadedBlock(tr("INFO"), small, Modifier.weight(0.5f).fillMaxHeight().padding(end = gap), minBody = u * SUMMARY_INFO_MIN) { headed ->
                                    SummaryLeftColumn(mon, m, small, gap, Modifier.fillMaxWidth().weight(1f).headedBody(headed, u), held = held, dexNumber = dexNumber)
                                }
                            } else {
                                SummaryLeftColumn(mon, m, small, gap, Modifier.weight(0.5f).fillMaxHeight().padding(end = gap), held = held, dexNumber = dexNumber)
                                Separator(m, Modifier.fillMaxHeight(), vertical = true)
                            }
                            val side = Modifier.weight(0.5f).fillMaxHeight().padding(start = gap)
                            val stats = mon.stats
                            if (showStats && stats != null) {
                                if (cells != null) HeadedBlock(tr("STATS"), small, side, minBody = u * SUMMARY_STATS_MIN) { headed ->
                                    MonStatsSection(stats, m, Modifier.fillMaxWidth().weight(1f).headedBody(headed, u), ability = individualAbility(mon, stats, dexTables)
                                        .let { a -> a?.let { it.first to rememberAbilityDescription(it.second, dexTables) } }, innates = rememberInnates(mon, dexTables))
                                } else MonStatsSection(stats, m, side, ability = individualAbility(mon, stats, dexTables).let { a -> a?.let { it.first to rememberAbilityDescription(it.second, dexTables) } }, innates = rememberInnates(mon, dexTables))
                            } else MovesSection(
                                mon, m, small, side, onMoveClick = { openMove = it },
                                // Not an egg's: the game's summary doesn't move those either.
                                reorderMoves = moveOrder?.takeIf { !mon.isEgg }?.let { use ->
                                    { from, to, done ->
                                        use.reorderMoves(i, mon.personality, from, to) { r ->
                                            if (r != com.pokedaisy.app.companion.data.MoveOrderResult.REORDERED) {
                                                notice = ItemNotice(0, moveOrderMessage(r), ok = false)
                                            }
                                            done(r)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        CompanionBackHandler(onBack = onBack)
        // BACK on a move's page goes back to the summary (newer than the summary's own, so it wins).
        if (openMove != null) CompanionBackHandler { openMove = null }
        // No up / down arrows (STATS needed the room): the column's slots pick the Pokémon.
        val stats = party.getOrNull(index)?.stats != null && !showLearn
        val learns = canLearn && party.getOrNull(index)?.isEgg == false
        val evolve = evolves != null && evoTarget != null && !showLearn
        val centers = center != null && centerMon != null && !showLearn
        val hatch = hatches != null && party.getOrNull(index)?.isEgg == true && !showLearn
        // Its DEX entry (also a tap on it in the party column): last, so a full row puts it under MORE first.
        val dexes = onOpenDex != null && party.getOrNull(index)?.isEgg == false && !showLearn
        if (stats || learns || evolve || hatch || centers || dexes || reorders != null || onDeposit != null || onWithdraw != null || onMove != null) {
            val actions = buildList {
                if (stats) add(SummaryAction(if (showStats) tr("MOVES") else tr("STATS"), StatsPurple, StatsPurpleDark) { showStats = !showStats })
                if (learns) add(SummaryAction(if (showLearn) tr("MOVES") else tr("LEARN"), SuggestGold, SuggestGoldDark) { showLearn = !showLearn; learnPick = 0 })
                if (evolve) add(SummaryAction(tr("EVOLVE"), EvolveBlue, EvolveBlueDark, badge = itemUse?.evolveBadge) { evolveResult = null; evolveAsk = true })
                if (hatch) add(SummaryAction(tr("HATCH"), HatchOrange, HatchOrangeDark) { hatchResult = null; hatchAsk = true })
                if (reorders != null) add(SummaryAction(tr("SWITCH"), RunBlue, RunBlueDark, badge = partyBadge) { switching = true })
                if (centers) add(SummaryAction(tr("CENTER"), CenterPink, CenterPinkDark, badge = itemUse?.centerButtonBadge) { centerMenu = true })
                if (onDeposit != null) add(SummaryAction(tr("DEPOSIT"), PcGreen, PcGreenDark, partyBadge, onDeposit))
                if (onWithdraw != null) add(SummaryAction(tr("WITHDRAW"), PcGreen, PcGreenDark, partyBadge, onWithdraw))
                if (onMove != null) add(SummaryAction(tr("MOVE"), PcGreen, PcGreenDark,
                    com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.BOX_TO_BOX), onMove))
                if (dexes) add(SummaryAction(tr("DEX"), DexRed, DexRedDark,
                    com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SUMMARY_DEX)) { onOpenDex?.invoke(index) })
            }
            SummaryButtons(actions, SummaryButtonSize, m, Modifier.fillMaxWidth().height(SummaryButtonSize))
        }
    }
    Column(Modifier.width(SummaryButtonSize).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PartyColumn(party, index, onIndexChange, small, Modifier.weight(1f).fillMaxWidth(), onOpenDex = onOpenDex)
        BackNavButton(onBack, SummaryButtonSize)
    }
    }
    val asked = heldHere ?: held.getOrNull(index)
    if (takeAsk && takes != null && asked != null) {
        val mon = party.getOrNull(index)
        TakeDialog(
            mon, asked, takeResult, m,
            onTake = {
                takes.take(asked) { o ->
                    val text = takeMessage(o, mon?.name.orEmpty())
                    if (o.result == com.pokedaisy.app.companion.data.ItemUseResult.TAKEN) {
                        takeAsk = false; takeResult = null; notice = ItemNotice(o.swapped, text)
                    } else takeResult = text
                    refreshHeld()
                }
            },
            onClose = { takeAsk = false; takeResult = null },
        )
    }
    val evolving = party.getOrNull(index)
    if (evolveAsk && evolves != null && evolving != null) {
        val target = tradeTargets[evolving.personality]
        if (evolveResult == null && target != null) {
            OptionConfirm(
                tk("TRADE EVOLUTION"),
                tr("{0} evolves into {1}, as if it had been traded. It stays yours.", evolving.name, com.pokedaisy.app.companion.data.speciesName(target)),
                tk("EVOLVE"), m,
                onConfirm = {
                    val slot = index
                    evolves.tradeEvolve(slot, evolving.personality) { r ->
                        if (r == com.pokedaisy.app.companion.data.TradeEvoResult.EVOLVING) evolveAsk = false
                        else evolveResult = tradeEvoMessage(r, evolving.name)
                        evolves.tradeEvolveTargets { tradeTargets = it }
                    }
                },
                onDismiss = { evolveAsk = false },
            )
        } else {
            OptionConfirm(tk("TRADE EVOLUTION"), evolveResult ?: tradeEvoMessage(com.pokedaisy.app.companion.data.TradeEvoResult.NO_EVOLUTION, evolving.name),
                tk("OK"), m, onConfirm = { evolveAsk = false }, onDismiss = { evolveAsk = false }, cancelLabel = null)
        }
    }
    val cm = centerMon
    if (center != null && cm != null) {
        val i = index
        val moves = cm.moves.filter { it.id != 0 }
        if (centerMenu) {
            // The services this Pokémon can have here, as the game's own NPCs would offer them.
            val options = buildList {
                if (center.heal) add(tk("HEAL THE PARTY"))
                if (center.relearn && relearnable?.isNotEmpty() == true) add(tk("RELEARN A MOVE"))
                if (center.forget && moves.size > 1) add(tk("FORGET A MOVE"))
                if (center.nickname) add(tk("NICKNAME"))
            }
            OptionSelector(
                title = tr("POKéMON CENTER"),
                options = options,
                selected = "",
                label = { it },
                m = m,
                badge = { option -> when (option) {
                    tk("RELEARN A MOVE") -> itemUse.relearnBadge
                    tk("NICKNAME") -> itemUse.nicknameBadge
                    tk("FORGET A MOVE") -> itemUse.centerBadge
                    else -> null
                } },
                onPick = { o ->
                    centerMenu = false
                    when (o) {
                        "HEAL THE PARTY" -> itemUse.centerHeal { r -> centerDone(r, tr("Your POKéMON are fully healed.")) }
                        "RELEARN A MOVE" -> if (itemUse.relearnsHere()) relearnPick = true
                            else itemUse.centerRelearn(i, cm.personality) { r -> centerDone(r, null) }
                        "FORGET A MOVE" -> forgetPick = true
                        "NICKNAME" -> if (itemUse.nicknamesHere()) { naming = ""; namingSmall = false }
                            else itemUse.centerNickname(i, cm.personality) { r -> centerDone(r, null) }
                    }
                },
                onDismiss = { centerMenu = false },
            )
        }
        if (forgetPick) {
            OptionSelector(
                title = tr("Forget which move?"),
                options = moves.indices.toList(),
                selected = -1,
                label = { moves[it].name },
                m = m,
                onPick = { forgetPick = false; forgetAsk = it },
                onDismiss = { forgetPick = false },
            )
        }
        val relearnList = relearnable.orEmpty()
        if (relearnPick && relearnList.isNotEmpty()) {
            OptionSelector(
                title = tr("Relearn which move?"),
                options = relearnList,
                selected = -1,
                label = { com.pokedaisy.app.companion.data.lookupMove(it).name },
                m = m,
                onPick = { move ->
                    relearnPick = false
                    // A free move slot takes it; with four, the one it replaces is asked for.
                    if (moves.size < 4) {
                        val learnsName = com.pokedaisy.app.companion.data.lookupMove(move).name
                        itemUse.centerRelearnMove(i, cm.personality, move, -1) { r -> centerDone(r, tr("{0} learned {1}.", cm.name, learnsName)) }
                    } else relearnMove = move
                },
                onDismiss = { relearnPick = false },
            )
        }
        relearnMove?.let { learns ->
            val replaceable = moves.filter { itemUse.forgettable(it.id) }
            OptionSelector(
                title = tr("Forget which move?"),
                options = replaceable.indices.toList(),
                selected = -1,
                label = { replaceable[it].name },
                m = m,
                onPick = { relearnMove = null; relearnAsk = learns to cm.moves.indexOf(replaceable[it]) },
                onDismiss = { relearnMove = null },
            )
        }
        relearnAsk?.let { (learns, k) ->
            val learnsName = com.pokedaisy.app.companion.data.lookupMove(learns).name
            val forgets = cm.moves.getOrNull(k)?.name
            if (forgets == null) relearnAsk = null
            else OptionConfirm(
                title = tr("FORGET {0}", forgets),
                message = tr("{0} will forget {1} for good to learn {2}.", cm.name, forgets, learnsName),
                confirmLabel = tk("FORGET"),
                m = m,
                onConfirm = {
                    relearnAsk = null
                    itemUse.centerRelearnMove(i, cm.personality, learns, k) { r -> centerDone(r, tr("{0} learned {1}.", cm.name, learnsName)) }
                },
                onDismiss = { relearnAsk = null },
            )
        }
        forgetAsk?.let { k ->
            val move = moves.getOrNull(k)
            if (move == null) forgetAsk = null
            else OptionConfirm(
                tk("FORGET A MOVE"), tr("{0} forgets {1}?", cm.name, move.name), tk("FORGET"), m,
                onConfirm = {
                    forgetAsk = null
                    itemUse.centerForget(i, cm.personality, cm.moves.indexOf(move), move.id) { r ->
                        centerDone(r, tr("{0} forgot {1}.", cm.name, move.name))
                    }
                },
                onDismiss = { forgetAsk = null },
            )
        }
    }
    val egg = party.getOrNull(index)
    if (hatchAsk && hatches != null && egg != null) {
        val said = hatchResult
        if (said == null) {
            OptionConfirm(
                tk("QUICK HATCH"), tr("This Egg hatches the next time you take a step on the field."), tk("HATCH"), m,
                onConfirm = {
                    val slot = index
                    hatches.hatch(slot, egg.personality) { r -> hatchResult = hatchMessage(r) }
                },
                onDismiss = { hatchAsk = false },
            )
        } else {
            OptionConfirm(tk("QUICK HATCH"), said, tk("OK"), m, onConfirm = { hatchAsk = false }, onDismiss = { hatchAsk = false }, cancelLabel = null)
        }
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        ItemNoticeHost(notice, m, Modifier.align(Alignment.TopCenter).padding(top = m.u * 6, start = m.u * 8, end = m.u * 8)) { notice = null }
    }
}

/** TAKE's question and then its answer, over the summary. */
@Composable
private fun TakeDialog(
    mon: MonView?, target: com.pokedaisy.app.companion.data.PartyTarget, result: String?, m: GbaTextMetrics,
    onTake: () -> Unit, onClose: () -> Unit,
) {
    val item = bagItemName(target.heldItem)
    if (result == null) {
        OptionConfirm(tk("TAKE"), tr("{0} is holding {1}. Take it?", mon?.name.orEmpty(), item), tk("TAKE"), m, onConfirm = onTake, onDismiss = onClose)
    } else {
        OptionConfirm(tk("TAKE"), result, tk("OK"), m, onConfirm = onClose, onDismiss = onClose, cancelLabel = null)
    }
}

/** Why the party couldn't be reordered, in the companion's words; null = it was. */
internal fun partySwapMessage(r: com.pokedaisy.app.companion.data.PartySwapResult): String? = when (r) {
    com.pokedaisy.app.companion.data.PartySwapResult.SWAPPED -> null
    com.pokedaisy.app.companion.data.PartySwapResult.IN_BATTLE -> tr("Not during a battle")
    com.pokedaisy.app.companion.data.PartySwapResult.NOT_NOW -> tr("Not right now")
    com.pokedaisy.app.companion.data.PartySwapResult.FAILED -> tr("That didn't work")
}

/** Why a move drag didn't take, in the companion's words ([REORDERED] never shows one). */
internal fun moveOrderMessage(r: com.pokedaisy.app.companion.data.MoveOrderResult): String = when (r) {
    com.pokedaisy.app.companion.data.MoveOrderResult.REORDERED -> ""
    com.pokedaisy.app.companion.data.MoveOrderResult.IN_BATTLE -> tr("Not during a battle")
    com.pokedaisy.app.companion.data.MoveOrderResult.NOT_NOW -> tr("Not right now")
    com.pokedaisy.app.companion.data.MoveOrderResult.CHANGED -> tr("The party has changed. Try again.")
    com.pokedaisy.app.companion.data.MoveOrderResult.FAILED -> tr("That didn't work")
}

/** Why TRADE EVOLUTIONS didn't evolve [mon], in the companion's words. */
internal fun tradeEvoMessage(r: com.pokedaisy.app.companion.data.TradeEvoResult, mon: String): String = when (r) {
    com.pokedaisy.app.companion.data.TradeEvoResult.NOT_NOW -> tr("Not now: it evolves on the field, with no menu, text or battle open.")
    com.pokedaisy.app.companion.data.TradeEvoResult.NO_EVOLUTION -> tr("{0} wouldn't evolve from a trade right now.", mon)
    com.pokedaisy.app.companion.data.TradeEvoResult.MOVED -> tr("The party has changed. Try again.")
    else -> tr("It can't be used here.")
}

/** What QUICK HATCH did, in the companion's words. */
internal fun hatchMessage(r: com.pokedaisy.app.companion.data.HatchResult): String = when (r) {
    com.pokedaisy.app.companion.data.HatchResult.HATCHING -> tr("Take one step and it hatches.")
    com.pokedaisy.app.companion.data.HatchResult.NOT_NOW -> tr("Not now: close the game's menus and battles first.")
    com.pokedaisy.app.companion.data.HatchResult.NOT_EGG -> tr("This one won't hatch.")
    com.pokedaisy.app.companion.data.HatchResult.MOVED -> tr("The party has changed. Try again.")
    com.pokedaisy.app.companion.data.HatchResult.EGG_AHEAD -> tr("An Egg higher in your party hatches first. Hatch that one, then this one.")
    else -> tr("It can't be used here.")
}

/** What TAKE did, in the companion's words. */
internal fun takeMessage(o: com.pokedaisy.app.companion.data.ItemUseOutcome, mon: String): String = when (o.result) {
    com.pokedaisy.app.companion.data.ItemUseResult.TAKEN -> takenMessage(o.swapped, mon)
    com.pokedaisy.app.companion.data.ItemUseResult.BAG_FULL -> tr("The bag is full: {0} can't go back in it.", bagItemName(o.swapped))
    com.pokedaisy.app.companion.data.ItemUseResult.MAILBOX_FULL -> tr("The PC's mailbox is full.")
    com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW -> tr("Not now: close the game's menus and battles first.")
    com.pokedaisy.app.companion.data.ItemUseResult.IN_BATTLE -> tr("You can't do that during a battle.")
    com.pokedaisy.app.companion.data.ItemUseResult.PARTY_CHANGED -> tr("The party has changed. Try again.")
    else -> tr("It can't be used here.")
}

/** The summary's ITEM line: what the Pokémon holds, its icon and name, and TAKE where it can be taken ([onTake]) -
 * or BAG FULL where TAKE would be, when the bag has no room for it ([bagFull]). */
@Composable
private fun HeldItemLine(itemId: Int, small: GbaTextMetrics, onTake: (() -> Unit)?, bagFull: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = small.u * 3)) {
        GbaText(tr("ITEM"), optionLook.value, optionLook.valueShadow, small)
        Spacer(Modifier.width(small.u * 6))
        ItemIcon(com.pokedaisy.app.companion.data.spriteAsset("items", itemId), size = small.lineHeight)
        Spacer(Modifier.width(small.u * 3))
        GbaText(bagItemName(itemId), optionLook.label, optionLook.labelShadow, small, modifier = Modifier.weight(1f))
        if (onTake != null) OptionButton(tk("TAKE"), small, onClick = onTake, modifier = Modifier.padding(start = small.u * 4))
        else if (bagFull) GbaText(tr("BAG FULL"), optionLook.label, optionLook.labelShadow, small, modifier = Modifier.padding(start = small.u * 4))
    }
}

/** The square buttons under a full-tab view (BACK, a summary's party strip, the battle panes' bar); smaller on a short
 * screen ([LocalShortCompanion]), where 60 dp was a fifth of the RG DS's height. */
internal val NavButtonSize: androidx.compose.ui.unit.Dp
    @Composable get() = if (LocalShortCompanion.current) 44.dp else 60.dp

/** The Pokémon summary's buttons (STATS / LEARN / the PC's, Back) and its party column: a little over a tab chip's height
 * (44 dp was a touch small to tap, the user's call, 2026-11-03; a short screen's stays 34, its STATS page has no width to
 * spare). The battle panes keep [NavButtonSize], whose bar holds the FOE TEAM's icons. */
internal val SummaryButtonSize: androidx.compose.ui.unit.Dp
    @Composable get() = if (LocalShortCompanion.current) 34.dp else 48.dp

@Composable
internal fun NavButton(
    icon: List<String>,
    description: String,
    fill: Color,
    frame: Color,
    enabled: Boolean,
    size: Dp = NavButtonSize,
    onClick: () -> Unit,
) {
    PlatinumButton(
        bordered = true,
        fill = fill, frame = frame,
        modifier = Modifier.size(size).semantics { contentDescription = description },
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        onClick = onClick,
    ) { PixelIcon(icon, buttonContent, Modifier.size(size * 26 / 60)) }
}

/** [mon]'s own ability, its name as drawn and its id: Gen 3's aptitude bit picks one of its species' two (SoulGold's slot
 * one of three), read from the dex tables off the UI thread. */
@Composable
private fun individualAbility(mon: MonView, stats: MonStats, tables: PokedexTables?): Pair<String, Int>? {
    if (tables == null || mon.isEgg) return null
    // Formats that don't read the bit (Elite Redux, R.O.W.E.) leave it null, and games with hidden abilities keep the
    // slot elsewhere: say nothing rather than guess.
    val slot = stats.abilityNum ?: return null
    if (!abilitySlotReadable(tables)) return null
    // Its own form's page: a regional form has other abilities than its number's.
    fun of(entry: com.pokedaisy.app.companion.data.DexEntry?) =
        entry?.takeIf { tables.expansion == null || it.species == mon.species }?.abilityIn(slot)
    return rememberLoaded(
        // The language too: a Chinese screen's name for it (DexEntry.abilitiesShown).
        tables, mon.species, slot, com.pokedaisy.app.companion.i18n.L10n.language,
        cached = { PokedexSource.nationalNow(tables, mon.species)?.let { of(PokedexSource.cachedEntry(tables, it, mon.species)) } },
        load = {
            val national = PokedexSource.nationalOf(tables, mon.species)
            if (national > 0) of(PokedexSource.entry(tables, national, mon.species)) else null
        },
    )
}

/** [mon]'s innates with what each does, as its level and the game's switches have them ([com.pokedaisy.app.companion.data.Innates]);
 * empty (and nothing read) in a game that has none. */
@Composable
internal fun rememberInnates(mon: MonView, tables: PokedexTables?): List<InnateLine> {
    if (tables?.expansion?.innates == null || mon.isEgg) return emptyList()
    val found = rememberLoaded(
        "innates", tables, mon.species,
        cached = {
            PokedexSource.nationalNow(tables, mon.species)?.let { PokedexSource.cachedEntry(tables, it, mon.species) }
                ?.takeIf { it.species == mon.species }?.innates
        },
        load = {
            val national = PokedexSource.nationalOf(tables, mon.species)
            (if (national > 0) PokedexSource.entry(tables, national, mon.species) else null)?.takeIf { it.species == mon.species }?.innates
        },
    ).orEmpty()
    val texts = rememberLoaded(
        "innate texts", tables, found, cached = { null }, load = { found.map { PokedexSource.abilityDescription(tables, it.id) } },
    )
    val mode = com.pokedaisy.app.companion.data.Innates.mode
    return found.mapIndexed { i, it -> innateLine(it, mon.level, mode).copy(about = texts?.getOrNull(i)) }
}

/** [mon]'s Pokédex number as the DEX tab counts it ("147"); null for an egg, or where the game's dex isn't known. */
@Composable
internal fun rememberDexNumber(mon: MonView?, tables: PokedexTables?): String? {
    if (mon == null || mon.isEgg) return null
    val number = when {
        tables != null -> rememberLoaded(
            tables, mon.species,
            cached = { PokedexSource.nationalNow(tables, mon.species) },
            load = { PokedexSource.nationalOf(tables, mon.species) },
        )
        // A 3DS game's species are the National Pokédex's numbers.
        com.pokedaisy.app.companion.data.activeGame.isN3ds -> mon.species
        else -> null
    }
    return number?.takeIf { it > 0 }?.toString()?.padStart(3, '0')
}

/** What ability [id] does, in the game's own words ([PokedexSource.abilityDescription]); null where the ROM's table isn't read. */
@Composable
private fun rememberAbilityDescription(id: Int, tables: PokedexTables?): String? {
    tables ?: return null
    return rememberLoaded(tables, id, cached = { null }, load = { PokedexSource.abilityDescription(tables, id) })
}

/** Opens [AbilityNoticeHost]'s notice with these abilities (name, what it does); null where no screen hosts one. */
internal val LocalAbilityNotice = androidx.compose.runtime.staticCompositionLocalOf<((List<Pair<String, String>>) -> Unit)?> { null }

/**
 * Where a tapped ability's text shows ([abilityTap]): the one-button notice ([OptionConfirm]) over [content], its
 * title the ability's name (ABILITY for several), what each does under it in the game's own words.
 */
@Composable
internal fun AbilityNoticeHost(m: GbaTextMetrics, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    Box(modifier) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAbilityNotice provides { shown = it }) { content() }
        shown?.let { list ->
            val close = { shown = null }
            OptionConfirm(
                list.singleOrNull()?.first ?: tk("ABILITY"),
                list.singleOrNull()?.second ?: list.joinToString("\n\n") { (name, text) -> "$name\n$text" },
                tk("OK"), m, onConfirm = close, onDismiss = close, cancelLabel = null,
            )
        }
    }
}

/**
 * What [abilities] (name as drawn, id) do, for [abilityTap]: the ones whose text the game has
 * ([PokedexSource.abilityDescription], read off the UI thread), as (name, text). Empty where none is read or no screen
 * hosts the notice.
 */
@Composable
internal fun rememberAbilityTexts(abilities: List<Pair<String, Int>>, tables: PokedexTables?): List<Pair<String, String>> {
    if (LocalAbilityNotice.current == null || tables == null) return emptyList()
    val ids = abilities.map { it.second }
    val texts = rememberLoaded(tables, ids, cached = { null }, load = { ids.map { PokedexSource.abilityDescription(tables, it) } })
    return texts?.let { t -> abilities.zip(t).mapNotNull { (a, text) -> text?.let { a.first to it } } }.orEmpty()
}

/**
 * A row tappable for what its abilities ([rememberAbilityTexts]) do, in [AbilityNoticeHost]'s notice: a D-pad stop,
 * white while the D-pad is on it like a list row. Plain (no stop) with nothing [found].
 */
@Composable
internal fun Modifier.abilityTap(found: List<Pair<String, String>>): Modifier {
    val open = LocalAbilityNotice.current ?: return this
    if (found.isEmpty()) return this
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    return background(if (focused) OptionColors.rowSelected else androidx.compose.ui.graphics.Color.Transparent)
        .soundClickable(interactionSource = source, indication = null) { open(found) }
}

/** The party as a column of slots on the right, like battle INFO's foe team: the one shown framed in red, a tap on
 * another shows it. As big as the height allows (up to [SummaryButtonSize]). A PC box's (BOXES) shows six of its Pokémon at
 * a time, the one on show among them. */
@Composable
private fun PartyColumn(
    party: List<MonView>, index: Int, onPick: (Int) -> Unit, small: GbaTextMetrics, modifier: Modifier = Modifier,
    /** A tap on the active slot again: open its dex entry. */
    onOpenDex: ((Int) -> Unit)? = null,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val gap = 4.dp
        val first = (index - STRIP_MAX / 2).coerceIn(0, (party.size - STRIP_MAX).coerceAtLeast(0))
        val shown = party.withIndex().drop(first).take(STRIP_MAX)
        val n = shown.size.coerceAtLeast(1)
        val cell = minOf(SummaryButtonSize, (maxHeight - gap * (n - 1)) / n)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            shown.forEach { (i, mon) -> PartyColumnSlot(mon, current = i == index, small, cell) {
                if (i == index) onOpenDex?.invoke(i) else onPick(i)
            } }
        }
    }
}

/** One of [PartyColumn]'s slots: [mon]'s icon in a white window, the one on show ([current]) framed in the values' red
 * (battle INFO's FoeSlot), in the summary's look (the HUD's GLASS too). */
@Composable
private fun PartyColumnSlot(mon: MonView, current: Boolean, small: GbaTextMetrics, cell: Dp, onClick: () -> Unit) {
    val u = small.u
    val look = optionLook
    val noRipple = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(cell)
            .gbaFocusRing(focused, PixelRoundedShape(u * 3))
            .drawBehind {
                val px = u.toPx()
                val frame = if (current) listOf(look.value to 2 * px, look.valueShadow to px) else look.listLayers.inPx(px)
                drawLayeredBox(frame, look.titleFill, radius = 3 * px)
            }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onClick)
            .semantics { contentDescription = tr("{0} Lv {1}", mon.name, mon.level) },
    ) {
        MonIcon(mon, size = cell * 0.85f, modifier = Modifier.alpha(if (mon.hp == 0 && !mon.isEgg) 0.35f else 1f), fit = true)
    }
}

/** The most Pokémon the summary's strip shows: a party. */
private const val STRIP_MAX = 6
/** A move card under the finger grows a little, so it reads as lifted off its row. */
private const val DRAGGED_MOVE_SCALE = 1.04f

/** A 1-GBA-pixel rule between the summary's sections, in the window frame's light grey. */
@Composable
internal fun Separator(m: GbaTextMetrics, modifier: Modifier = Modifier, vertical: Boolean = false) {
    val look = optionLook
    Box(
        modifier
            .then(if (vertical) Modifier.width(m.u * 2) else Modifier.height(m.u * 2))
            .drawBehind {
                val px = m.u.toPx()
                // Dark line + light line, like the window's own inner frame.
                if (vertical) {
                    drawRect(look.separatorDark, Offset.Zero, Size(px, size.height))
                    drawRect(look.separatorLight, Offset(px, 0f), Size(px, size.height))
                } else {
                    drawRect(look.separatorDark, Offset.Zero, Size(size.width, px))
                    drawRect(look.separatorLight, Offset(0f, px), Size(size.width, px))
                }
            },
    )
}

/** One of the summary's buttons ([SummaryButtons]): its label, colours and what it does. */
class SummaryAction(val label: String, val fill: Color, val frame: Color, val badge: String? = null, val onClick: () -> Unit)

/**
 * The summary's buttons in a row: as many as fit, the rest under a MORE button at the end that opens them as a small
 * pick-list (the user's call, 2026-11-22: a narrow screen cut the last ones off). A row a little short first draws every
 * button tighter, then with narrower letters ([TextNavButton]'s squeeze); MORE never holds a single button (the user's
 * call, 2026-11-29: German VERSCHIEBEN went under MORE alone).
 */
@Composable
fun SummaryButtons(actions: List<SummaryAction>, size: Dp, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    // Written while measuring: the buttons left out, for MORE's list.
    val hidden = remember { mutableStateOf<List<SummaryAction>>(emptyList()) }
    var menu by remember { mutableStateOf(false) }
    val latest by androidx.compose.runtime.rememberUpdatedState(actions)
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { constraints ->
        val gap = 8.dp.roundToPx()
        val loose = androidx.compose.ui.unit.Constraints(maxHeight = constraints.maxHeight)
        fun measured(squeeze: Int) = actions.mapIndexed { i, a ->
            subcompose("$squeeze-$i") { TextNavButton(a.label, a.fill, a.frame, size, badge = a.badge, squeeze = squeeze, onClick = a.onClick) }
                .first().measure(loose)
        }
        fun width(row: List<androidx.compose.ui.layout.Placeable>) = row.sumOf { it.width } + gap * (row.size - 1).coerceAtLeast(0)
        // The first look that fits them all; else the tightest, with MORE.
        var buttons = measured(0)
        for (squeeze in 1..2) { if (width(buttons) <= constraints.maxWidth) break; buttons = measured(squeeze) }
        var shown = buttons.size
        var more: androidx.compose.ui.layout.Placeable? = null
        if (width(buttons) > constraints.maxWidth && buttons.size > 1) {
            more = subcompose("more") { TextNavButton(tr("MORE"), MoreGrey, MoreGreyDark, size, squeeze = 2) { menu = true } }.first().measure(loose)
            var used = more.width
            shown = 0
            while (shown < buttons.size && used + gap + buttons[shown].width <= constraints.maxWidth) { used += gap + buttons[shown].width; shown++ }
            // A MORE for one button would take that button's place: two go under it then.
            if (buttons.size - shown == 1 && shown > 0) shown--
        }
        val left = actions.drop(shown)
        if (hidden.value.map { it.label } != left.map { it.label } || hidden.value.size != left.size) hidden.value = left
        val height = (buttons + listOfNotNull(more)).maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            var x = 0
            for (i in 0 until shown) { buttons[i].place(x, (height - buttons[i].height) / 2); x += buttons[i].width + gap }
            more?.place(x, (height - more.height) / 2)
        }
    }
    if (menu) {
        // By label: the latest actions' (a list kept from the last layout may hold an old onClick).
        val options = hidden.value.map { it.label }
        OptionSelector(
            tr("MORE"), options, "", { it }, m,
            onPick = { l -> menu = false; latest.firstOrNull { it.label == l }?.onClick?.invoke() },
            onDismiss = { menu = false },
        )
    }
}

/** MORE's button: a plain grey. */
private val MoreGrey = Color(0xFF8A93A6)
private val MoreGreyDark = Color(0xFF4E5566)

/** TRADE EVOLUTIONS' EVOLVE button: the party menu's field-move blue. */
private val EvolveBlue = Color(0xFF5878E8)
private val EvolveBlueDark = Color(0xFF3152CD)

/** The POKéMON CENTER's button: its roof's pink. */
/** The DEX button: the Pokédex's red. */
private val DexRed = Color(0xFFD84838)
private val DexRedDark = Color(0xFF982818)
private val CenterPink = Color(0xFFE8687C)
private val CenterPinkDark = Color(0xFFB03850)

/** What a POKéMON CENTER service said instead of going ahead, in the companion's words. */
fun centerMessage(r: com.pokedaisy.app.companion.data.CenterResult, mon: String): String = when (r) {
    com.pokedaisy.app.companion.data.CenterResult.NOT_NOW -> tr("Not now: close the game's menus and battles first.")
    com.pokedaisy.app.companion.data.CenterResult.IN_BATTLE -> tr("You can't do that during a battle.")
    com.pokedaisy.app.companion.data.CenterResult.EGG -> tr("Not for an EGG.")
    com.pokedaisy.app.companion.data.CenterResult.TRADED -> tr("Only the trainer who caught {0} can rename it.", mon)
    com.pokedaisy.app.companion.data.CenterResult.LAST_MOVE -> tr("{0} knows only one move.", mon)
    com.pokedaisy.app.companion.data.CenterResult.LAST_SURFER -> tr("{0} is the only one in your party that knows SURF.", mon)
    com.pokedaisy.app.companion.data.CenterResult.HM_MOVE -> tr("{0} can't forget an HM move.", mon)
    com.pokedaisy.app.companion.data.CenterResult.PARTY_CHANGED -> tr("The party has changed. Try again.")
    else -> tr("It can't be used here.")
}
/** NICKNAME's keys: the letters in one case, the digits and the marks both DS games' text has. */
private fun nicknameKeys(small: Boolean): List<Char> =
    (if (small) ('a'..'z') else ('A'..'Z')).toList() + ('0'..'9') + listOf('.', ',', '!', '?', '-', '\'', '♂', '♀')
        .filter { com.pokedaisy.app.companion.data.Gen4Text.encode(it.toString()) != null }

/** QUICK HATCH's HATCH button: a warm shell orange. */
private val HatchOrange = Color(0xFFE88A48)
private val HatchOrangeDark = Color(0xFFC0602A)

/** The PC's DEPOSIT / WITHDRAW buttons: the party menu's HP green. */
private val PcGreen = Color(0xFF58C060)
private val PcGreenDark = Color(0xFF2E7C38)

/** The summary screen's EXP bar blue. */
private val ExpBlue = Color(0xFF40B8F8)

/**
 * The summary's left column: [InfoSection] over the matchups. Where that doesn't fit (a 4:3 screen,
 * the Retroid Pocket Duo Lite's 1280x960, has ~120 px less height than the Thor) the types move up
 * beside the icon, a row less - measured, so a screen it fits keeps the full layout.
 */
@Composable
private fun SummaryLeftColumn(
    mon: MonView, m: GbaTextMetrics, small: GbaTextMetrics, gap: Dp, modifier: Modifier,
    /** The held item's line (TAKE), under the info; null = none. */
    held: (@Composable () -> Unit)? = null,
    dexNumber: String? = null,
) {
    val sections = listOf(mon.weaknesses, mon.resistances, mon.immunities)
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { c ->
        val fits = !c.hasBoundedHeight || run {
            val loose = c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
            val probe = subcompose("probe") {
                Column(Modifier.fillMaxWidth()) {
                    InfoSection(mon, m, small, Modifier.fillMaxWidth(), dexNumber = dexNumber)
                    held?.invoke()
                    Separator(m, Modifier.fillMaxWidth().padding(vertical = gap))
                    MatchupColumn(
                        listOf(tr("WEAK TO"), tr("RESISTS"), tr("IMMUNE TO")).zip(sections).filter { it.second.isNotEmpty() },
                        small, inline = false, scroll = false,
                    )
                }
            }
            probe.sumOf { it.measure(loose).height } <= c.maxHeight
        }
        val shown = subcompose(if (fits) "full" else "compact") {
            Column(Modifier.fillMaxSize()) {
                InfoSection(mon, m, small, Modifier.fillMaxWidth(), typesBesideIcon = !fits, dexNumber = dexNumber)
                held?.invoke()
                Separator(m, Modifier.fillMaxWidth().padding(vertical = gap))
                MatchupSection(mon, small, Modifier.fillMaxWidth().weight(1f))
            }
        }.map { it.measure(c) }
        layout(c.maxWidth, c.maxHeight) { shown.forEach { it.place(0, 0) } }
    }
}

/** Name + gender, the Pokédex number at the top right, icon, level, types, status, HP - the summary's top-left block. [typesBesideIcon]:
 * the types under the level, next to the icon, instead of a row of their own (a short screen). */
@Composable
internal fun InfoSection(mon: MonView, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier, typesBesideIcon: Boolean = false, dexNumber: String? = null) {
    val u = m.u
    Box(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(u * 3)) {
            NameLine(dexNumber, small, u * 3) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GbaText(mon.shownName, optionLook.label, optionLook.labelShadow, m, modifier = Modifier.weight(1f, fill = false))
                    GenderMark(mon.genderSymbol, m, Modifier.padding(start = u * 3))
                    if (mon.shiny) ShinySparkle(m, Modifier.padding(start = u * 3))
                    // A nickname of the player's own: the species after it, like the game's summary.
                    if (mon.renamed) GbaText("/" + mon.name, optionLook.label, optionLook.labelShadow, small, Modifier.padding(start = u * 3))
                    // An egg: the hatch species after "EGG", in the same place.
                    mon.eggHatchName?.let { GbaText("/" + it, optionLook.label, optionLook.labelShadow, small, Modifier.padding(start = u * 3)) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The 32px icon at a whole multiple of the frame's GBA pixel, so it stays crisp.
                // A shiny one: in a gold frame, as on battle INFO.
                Box(Modifier.monIconBox(u * 36, u, mon.shiny, if (optionLook === OptionLook.Live) OptionColors.well else optionLook.listFill), contentAlignment = Alignment.Center) {
                    MonIcon(mon, size = u * 32, fit = true)
                }
                Spacer(Modifier.width(u * 5))
                if (!mon.isEgg) {
                    Column(verticalArrangement = Arrangement.spacedBy(u * 3)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            GbaText(tr("Lv"), optionLook.label, optionLook.labelShadow, small)
                            GbaText("${mon.level}", optionLook.value, optionLook.valueShadow, m, modifier = Modifier.padding(start = u * 2))
                        }
                        if (mon.status.isNotEmpty()) StatusBadge(mon.status)
                        if (typesBesideIcon) Types(mon)
                    }
                }
            }
            // Own row, side by side: the block keeps one height for single and dual types.
            if (!typesBesideIcon) Types(mon)
            if (!mon.isEgg) {
                SummaryBar(tr("HP"), "${mon.hp}/${mon.maxHp}", mon.hp, mon.maxHp, AppColors.hpColor(mon.hp, mon.maxHp), small)
                // Progress through the current level; the text is what's left to the next.
                mon.exp?.let { xp ->
                    val span = (xp.nextLevel - xp.levelStart).coerceAtLeast(1)
                    SummaryBar(
                        tr("EXP"), if (mon.level >= 100) tr("MAX") else tr("NEXT {0}", xp.toNext),
                        (xp.fraction * span).toInt(), span.toInt(), ExpBlue, small,
                    )
                }
            }
        }
    }
}

/** The summary's [name] row with the Pokédex number small at its right end. Where a long name (a nickname and its species)
 * leaves no room, the number sits in the free corner [below] it, beside the level: the name is never cut for it. */
@Composable
private fun NameLine(dexNumber: String?, small: GbaTextMetrics, below: Dp, name: @Composable () -> Unit) {
    if (dexNumber == null) return name()
    androidx.compose.ui.layout.Layout(content = {
        Box { name() }
        GbaText("#$dexNumber", optionLook.label, optionLook.labelShadow, small)
    }) { (nameBox, number), c ->
        val n = number.measure(c.copy(minWidth = 0, minHeight = 0))
        val gap = below.roundToPx()
        val fits = nameBox.maxIntrinsicWidth(androidx.compose.ui.unit.Constraints.Infinity) + gap + n.width <= c.maxWidth
        val row = nameBox.measure(c.copy(minWidth = 0, minHeight = 0, maxWidth = if (fits) c.maxWidth - gap - n.width else c.maxWidth))
        layout(c.maxWidth, row.height) {
            row.place(0, 0)
            n.place(c.maxWidth - n.width, if (fits) (row.height - n.height) / 2 else row.height + gap)
        }
    }
}

@Composable
private fun Types(mon: MonView) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        mon.types.filter { it.isNotEmpty() }.distinct().forEach { TypeBadge(it) }
    }
}

@Composable
internal fun GenderMark(symbol: Int, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val mark = when (symbol) {
        GENDER_SYMBOL_MALE -> PixelIcons.male to Color(0xFF3984F7)
        GENDER_SYMBOL_FEMALE -> PixelIcons.female to Color(0xFFF75A5A)
        else -> null
    }
    // About the pixel font's cap height, so it sits beside the name.
    if (mark != null) PixelIcon(mark.first, mark.second, modifier.size(m.lineHeight * 0.55f))
}

/** "HP [=====    ] 30/35" - the summary screen's labelled bar, drawn at GBA-pixel steps. */
@Composable
internal fun SummaryBar(label: String, text: String, value: Int, max: Int, color: Color, small: GbaTextMetrics) {
    val frac = if (max > 0) (value.toFloat() / max).coerceIn(0f, 1f) else 0f
    val u = small.u
    val frameDark = optionLook.frameDark
    Row(verticalAlignment = Alignment.CenterVertically) {
        GbaText(label, optionLook.value, optionLook.valueShadow, small)
        Spacer(Modifier.width(u * 3))
        Box(
            Modifier
                .weight(1f)
                .height(u * 6)
                .drawBehind {
                    val px = u.toPx()
                    drawPixelRoundRect(frameDark, radius = 2 * px, step = px)
                    val inner = Size(size.width - 2 * px, size.height - 2 * px)
                    drawPixelRoundRect(Color(0xFF506858), Offset(px, px), inner, radius = px, step = px)
                    val fill = kotlin.math.floor(inner.width * frac / px) * px
                    if (fill > 0) drawPixelRoundRect(color, Offset(px, px), Size(fill, inner.height), radius = px, step = px)
                },
        )
        Spacer(Modifier.width(u * 3))
        GbaText(text, optionLook.label, optionLook.labelShadow, small)
    }
}

/**
 * WEAK TO / RESISTS / IMMUNE TO, each a heading over its type chips - or, where that doesn't fit
 * the column (a 4:3 screen, the Retroid Pocket Duo Lite's 1280x960, has ~120 px less than the
 * Thor), each heading on the line of its chips, a line less a group. Scrolls if even that won't fit.
 */
@Composable
internal fun MatchupSection(mon: MonView, small: GbaTextMetrics, modifier: Modifier = Modifier) {
    val sections = listOf(tr("WEAK TO") to mon.weaknesses, tr("RESISTS") to mon.resistances, tr("IMMUNE TO") to mon.immunities)
        .filter { it.second.isNotEmpty() }
    // Measured, not guessed: the full layout first, the inline one only when that runs over. Inline, a game font set larger
    // (Gen 1's) goes back to the base size: its headings ate the row and pushed the last group off the column.
    val compact = rememberGbaTextMetrics(1f, gameScaled = false)
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { c ->
        val loose = c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
        val full = subcompose("full") { MatchupColumn(sections, small, inline = false, scroll = false) }.map { it.measure(loose) }
        val shown = if (c.hasBoundedHeight && full.sumOf { it.height } > c.maxHeight) {
            subcompose("inline") { MatchupColumn(sections, compact, inline = true, scroll = true) }.map { it.measure(c.copy(minHeight = 0)) }
        } else full
        layout(c.maxWidth, if (c.hasBoundedHeight) c.maxHeight else shown.sumOf { it.height }) { shown.forEach { it.place(0, 0) } }
    }
}

@Composable
private fun MatchupColumn(sections: List<Pair<String, List<TypeMatchup>>>, small: GbaTextMetrics, inline: Boolean, scroll: Boolean) {
    Column(
        Modifier.fillMaxWidth().then(
            if (!scroll) Modifier
            // Nothing to tap: one D-pad stop that scrolls (the companion's window).
            else rememberScrollState().let { s -> Modifier.dpadScroll(s, RectangleShape, small.lineHeight * 3).verticalScroll(s) },
        ),
        verticalArrangement = Arrangement.spacedBy(small.u * 3),
    ) {
        if (sections.isEmpty()) {
            GbaText(tr("NO MATCHUP DATA"), optionLook.muted, optionLook.mutedShadow, small)
        }
        sections.forEach { (heading, list) -> MatchupGroup(heading, list, small, inline) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MatchupGroup(heading: String, list: List<TypeMatchup>, small: GbaTextMetrics, inline: Boolean = false) {
    if (inline) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // At least the chip's own height (a 12 sp line + its 3 dp padding), so the heading sits level with them - and
            // as tall as its own line where that's taller (Gen 1's larger font: a chip-tall box clipped it), the chips
            // centred on it.
            Box(Modifier.heightIn(min = with(LocalDensity.current) { 12.sp.toDp() } + 6.dp).padding(end = 2.dp)
                .align(Alignment.CenterVertically), contentAlignment = Alignment.CenterStart) {
                GbaText(heading, optionLook.label, optionLook.labelShadow, small)
            }
            list.forEach { Box(Modifier.align(Alignment.CenterVertically)) { TypeBadgeWithLabel(it) } }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(small.u * 2)) {
        GbaText(heading, optionLook.label, optionLook.labelShadow, small)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            list.forEach { TypeBadgeWithLabel(it) }
        }
    }
}

/** The four moves, sharing out the column's height, separated by rules. With [reorderMoves], a non-empty one can be
 * dragged onto another slot: it and its PP move there, the moves between shifting, as in the game's own summary. */
@Composable
private fun MovesSection(
    mon: MonView, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier, forget: Int = 0,
    /** A tap on a move opens its page ([MoveDetailPage]); null = the rows aren't buttons (LEARN's side). */
    onMoveClick: ((Int) -> Unit)? = null,
    /** A drag of a non-empty move: [from] goes to [to]; the game's answer comes back through [done]. Null = fixed. */
    reorderMoves: ((from: Int, to: Int, done: (com.pokedaisy.app.companion.data.MoveOrderResult) -> Unit) -> Unit)? = null,
) {
    // What the player just dropped, shown while the game's read catches up.
    var pending by remember(mon.personality) { mutableStateOf<List<MoveView>?>(null) }
    LaunchedEffect(mon.moves) {
        val p = pending ?: return@LaunchedEffect
        if (mon.moves.map { it.id } == p.map { it.id }) pending = null
    }
    val moves = pending ?: mon.moves
    val count = moves.size.coerceAtMost(4)
    var dragFrom by remember(mon.personality) { mutableStateOf(-1) }
    var dragBy by remember(mon.personality) { mutableStateOf(Offset.Zero) }
    var dropOn by remember(mon.personality) { mutableStateOf(-1) }
    // One game write at a time: a second drag waits for the first to answer.
    var reordering by remember(mon.personality) { mutableStateOf(false) }
    val places = remember(mon.personality) { arrayOfNulls<Rect>(4) }
    val reorder by androidx.compose.runtime.rememberUpdatedState(reorderMoves)
    val shownMoves by androidx.compose.runtime.rememberUpdatedState(moves)
    val click = LocalClickSound.current
    fun slotAt(i: Int): Int {
        val centre = (places[i] ?: return -1).center + dragBy
        return (0 until count).firstOrNull { it != i && places[it]?.contains(centre) == true } ?: -1
    }

    /** Row [i]'s tap (its page) and drag (a new order), shared by both looks. */
    @Composable
    fun Modifier.moveGestures(i: Int, mv: MoveView?): Modifier {
        val lift by animateFloatAsState(if (dragFrom == i) DRAGGED_MOVE_SCALE else 1f, tween(120), label = "move-lift")
        val tap = if (mv != null && onMoveClick != null) Modifier.testTag("move-$i").soundClickable { onMoveClick(i) } else Modifier
        val drag = if (reorder != null && mv != null && i < count && !reordering) Modifier.pointerInput(i, count, mon.personality) {
            detectDragGestures(
                onDragStart = { dragFrom = i; dragBy = Offset.Zero; dropOn = -1 },
                onDrag = { change, by ->
                    change.consume()
                    dragBy += by
                    dropOn = slotAt(i)
                },
                onDragEnd = {
                    val to = slotAt(i)
                    dragFrom = -1; dropOn = -1
                    if (to >= 0 && to != i) {
                        // The companion's click (no haptics in the companion); the game makes no sound of its own here.
                        click()
                        val before = shownMoves
                        pending = before.toMutableList().apply { add(to, removeAt(i)) }
                        reordering = true
                        reorder?.invoke(i, to) { r ->
                            reordering = false
                            if (r != com.pokedaisy.app.companion.data.MoveOrderResult.REORDERED) pending = null
                        }
                    }
                },
                onDragCancel = { dragFrom = -1; dropOn = -1 },
            )
        } else Modifier
        return this
            .onGloballyPositioned { places[i] = it.boundsInParent() }
            .zIndex(if (dragFrom == i) 1f else 0f)
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
                if (dragFrom == i) translationY = dragBy.y
            }
            .then(drag)
            .then(tap)
    }

    val cells = OptionColors.cells?.takeIf { optionLook === OptionLook.Live }
    if (cells != null) {
        // A menu style: the four moves a block of connected cells, as HG / Black draw them, under MOVES where there's room.
        HeadedBlock(tr("MOVES"), small, modifier, minBody = m.u * MOVES_BODY_MIN) { headed ->
            for (i in 0 until 4) {
                val mv = moves.getOrNull(i)
                val target = dropOn == i
                val line = optionLook.value
                MoveCell(
                    mv, m, small,
                    cappedRow(m.u).fillMaxWidth().cell(if (i % 2 == 0) cells.a else cells.b, cells.line, m.u, top = i == 0 && !headed, bottom = i == 3)
                        .drawWithContent {
                            drawContent()
                            // Where a dragged move would land: lines over and under the cell.
                            if (target) {
                                val w = 2 * m.u.toPx()
                                drawRect(line, Offset(0f, 0f), Size(size.width, w))
                                drawRect(line, Offset(0f, size.height - w), Size(size.width, w))
                            }
                        }
                        .moveGestures(i, mv),
                    forget = forget != 0 && mv?.id == forget,
                ) { v -> if (v.vs.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { v.vs.forEach { MultiplierChip(it.label, it.pct) } } else MoveKindIcon(v, m) }
            }
        }
        return
    }
    Column(modifier) {
        for (i in 0 until 4) {
            if (i > 0) Separator(m, Modifier.fillMaxWidth())
            val mv = moves.getOrNull(i)
            MoveRow(
                mv, m, small, cappedRow(m.u).fillMaxWidth().moveGestures(i, mv),
                forget = forget != 0 && mv?.id == forget,
                lifted = dragFrom == i,
                dropTarget = dropOn == i,
            )
        }
    }
}

/** One move: a type-colored stripe, then name, type badge, power and PP; [forget] tags it FORGET (LEARN's pick).
 * [lifted] = under the finger while dragged, [dropTarget] = a dragged move would land here. */
@Composable
private fun MoveRow(
    mv: MoveView?, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier, forget: Boolean = false,
    lifted: Boolean = false, dropTarget: Boolean = false,
) {
    val u = m.u
    val look = optionLook
    val edge = mv?.let { AppColors.typeColors[it.type] } ?: look.muted
    // A short screen's two tight lines (below) take the row's whole height.
    val pad = if (LocalShortCompanion.current) 0.dp else u * 3
    Box(
        modifier
            .drawBehind {
                val px = u.toPx()
                if (lifted) drawLayeredBox(look.listLayers.inPx(px), look.titleFill, radius = 2 * px)
                if (dropTarget) {
                    drawRect(look.value.copy(alpha = 0.10f))
                    val line = 2 * px
                    drawRect(look.value, Offset(0f, 0f), Size(size.width, line))
                    drawRect(look.value, Offset(0f, size.height - line), Size(size.width, line))
                }
                if (mv != null) {
                    // The type stripe down the left.
                    drawPixelRoundRect(edge, Offset(0f, 4 * px), Size(3 * px, size.height - 8 * px), radius = px, step = px)
                }
            }
            .padding(start = u * 8, top = pad, bottom = pad),
    ) {
        if (mv == null) {
            GbaText("—", optionLook.muted, optionLook.mutedShadow, m, modifier = Modifier.align(Alignment.CenterStart))
        } else if (mv.vs.isEmpty() && LocalShortCompanion.current) {
            // A short screen (the RG DS): no room for the type badge's line - the name over power and PP, the type left
            // to the stripe's colour. (Power and PP beside the name left it three letters once the party column took
            // its width.)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GbaText(mv.name, optionLook.label, optionLook.labelShadow, m, Modifier.weight(1f, fill = false))
                    if (forget) { Spacer(Modifier.width(u * 4)); ForgetTag() }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    Stat(tr("PWR"), powerLabel(mv.power), small)
                    Spacer(Modifier.width(u * 6))
                    Stat(tr("PP"), "${mv.pp}", small)
                }
            }
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GbaText(mv.name, optionLook.label, optionLook.labelShadow, m, Modifier.weight(1f, fill = false))
                if (forget) { Spacer(Modifier.width(u * 4)); ForgetTag() }
            }
            MoveStatsLine(mv, m, small)
            // In battle: how the move fares against each foe.
            if (mv.vs.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    mv.vs.forEach { MultiplierChip(it.label, it.pct) }
                }
            }
        }
    }
}

/**
 * A move's second line in the summary: its type tag and category icon left, power and PP right. Where they don't fit
 * (a game font set larger, German's STÄRKE / AP, a long type like ELECTRIC, FONT SIZE up), the gaps close up first, then
 * power and PP move to a line of their own under the tag at the same size (the cell has the room), and only where that
 * doesn't fit either do they step down to the denser text - never PP cut off at the edge (it once read "AP ." on the Thor).
 */
@Composable
private fun MoveStatsLine(mv: MoveView, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = m.u
    val dense = rememberGbaTextMetrics(1f, gameScaled = false)
    @Composable fun stats(mm: GbaTextMetrics, between: Dp) = Row(verticalAlignment = Alignment.CenterVertically) {
        Stat(tr("PWR"), powerLabel(mv.power), mm)
        Spacer(Modifier.width(between))
        Stat(tr("PP"), "${mv.pp}", mm)
    }
    androidx.compose.ui.layout.Layout(
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) { TypeBadge(mv.type); MoveKindIcon(mv, m) }
            stats(small, u * 6)
            stats(small, u * 3)
            stats(dense, u * 3)
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val (left, wide, tight, narrow) = measurables.map { it.measure(loose) }
        val room = constraints.maxWidth
        fun beside(r: androidx.compose.ui.layout.Placeable, gap: Int) = left.width + gap + r.width <= room
        val (right, below) = when {
            beside(wide, (u * 4).roundToPx()) -> wide to false
            beside(tight, (u * 2).roundToPx()) -> tight to false
            wide.width <= room && left.height + wide.height <= constraints.maxHeight -> wide to true
            else -> narrow to false
        }
        val height = if (below) left.height + right.height else maxOf(left.height, right.height)
        layout(room, height) {
            if (below) {
                left.place(0, 0)
                right.place(room - right.width, left.height)
            } else {
                left.place(0, (height - left.height) / 2)
                right.place(room - right.width, (height - right.height) / 2)
            }
        }
    }
}

@Composable
internal fun Stat(label: String, value: String, small: GbaTextMetrics) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GbaText(label, optionLook.label, optionLook.labelShadow, small)
        Spacer(Modifier.width(small.u * 3))
        GbaText(value, optionLook.value, optionLook.valueShadow, small)
    }
}

/** A labelled button for the summary screens' bottom row, as tall as [NavButton] (or [size]; the label scales with it). */
@Composable
internal fun TextNavButton(
    label: String, fill: Color, frame: Color, size: Dp = NavButtonSize, badge: String? = null,
    /** 0 = as drawn; 1 = less room beside the label; 2 = that and narrower letters ([SummaryButtons] on a short row). */
    squeeze: Int = 0,
    onClick: () -> Unit,
) {
    val scale = size / NavButtonSize
    PlatinumButton(
        bordered = true,
        fill = fill, frame = frame,
        modifier = Modifier.height(size),
        contentPadding = PaddingValues(horizontal = (if (squeeze == 0) 20.dp else 10.dp) * scale),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp * scale)) {
            ButtonLabel(label, 24.sp * scale, bold = true, narrow = if (squeeze >= 2) 0.75f else 1f)
            badge?.let { OptionBadge(it, rememberGbaTextMetrics(0.7f * scale), fill = OptionColors.newBadge, shadow = OptionColors.newBadgeShadow) }
        }
    }
}

/** The summary screens' Back button: bottom-right, blue, a U-turn arrow. */
@Composable
internal fun BackNavButton(onBack: () -> Unit, size: Dp = NavButtonSize) {
    NavButton(PixelIcons.back, tr("Back"), RunBlue, RunBlueDark, enabled = true, size = size, onClick = onBack)
}

/**
 * The summary screens' frame (Pokémon details, battle INFO, SUGGESTIONS):
 * one white OPTION window filling the tab, over a bottom row of square
 * battle-style buttons - [buttons] on the left, Back (when [onBack] is set)
 * on the right.
 */
@Composable
internal fun SummaryFrame(
    m: GbaTextMetrics,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    buttons: @Composable RowScope.() -> Unit = {},
    /** Fills the space between [buttons] and Back (e.g. a strip of icons). */
    middle: (@Composable () -> Unit)? = null,
    /** The content is blocks of cells ([cell]): under a menu style a little more room round them inside the frame. */
    cells: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (onBack != null) CompanionBackHandler(onBack = onBack)
    // A menu style's windows sit closer to the buttons under them.
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (OptionColors.joined) 4.dp else 8.dp)) {
        // A MENU STYLE fills it with its own window (its paper, its lines); the HUD's GLASS keeps its own.
        val look = optionLook
        val fill = if (look === OptionLook.Live && OptionColors.style != null) OptionColors.listFill else look.titleFill
        OptionListWindow(m, Modifier.weight(1f).fillMaxWidth(), fill = fill,
            margin = if (cells && look === OptionLook.Live && OptionColors.cells != null) CELL_MARGIN else 0) { content() }
        Row(
            Modifier.fillMaxWidth().height(NavButtonSize),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            buttons()
            if (middle != null) Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { middle() }
            else Spacer(Modifier.weight(1f))
            if (onBack != null) BackNavButton(onBack)
        }
    }
}

/** GBA pixels more room inside a window round blocks of cells (they have borders of their own). */
internal const val CELL_MARGIN = 2

/** What a summary block needs under its heading for the heading to show, in GBA pixels: the four moves at a readable
 * height, the INFO side's name / level / HP and a line of matchups, the STATS table. */
internal const val MOVES_BODY_MIN = 4 * 36
internal const val SUMMARY_INFO_MIN = 150
internal const val SUMMARY_STATS_MIN = 130
