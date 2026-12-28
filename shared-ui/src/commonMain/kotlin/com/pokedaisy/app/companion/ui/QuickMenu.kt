package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.GameClock
import com.pokedaisy.app.companion.data.Gen2Clock
import com.pokedaisy.app.companion.data.FLY_MOVE
import com.pokedaisy.app.companion.data.FlyWithoutMoveGame
import com.pokedaisy.app.companion.data.HmFree

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.FieldHudLook
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.QuickAction
import com.pokedaisy.app.companion.QuickMenuStyle
import com.pokedaisy.app.companion.REPEL_KINDS
import com.pokedaisy.app.companion.data.FlyTargets
import com.pokedaisy.app.companion.data.dsFlySpotName
import com.pokedaisy.app.companion.data.KeyItems
import com.pokedaisy.app.companion.data.isGameBoyGame
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.activeMapSecData
import com.pokedaisy.app.companion.data.isDsGame
import com.pokedaisy.app.companion.data.gameCase
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.spriteAsset
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the QUICK MENU's actions do in the running game (PokeDaisyActivity). */
interface QuickActions {
    /** Offered at all: the game has it (PC / FLY code, the BIKE / ROD register's layout, WILD's switch; COMPANION on one screen). */
    fun offered(action: QuickAction): Boolean

    /** Runs [action]; FLY answers with its destinations ([QuickMenuState.fly]) or what kept it from starting. */
    fun run(action: QuickAction)

    /** FLY to [mapsec], one of [targets]' destinations. */
    fun flyTo(mapsec: Int, targets: FlyTargets) {}

    /** The game's own clock, read between frames ([done] on the UI thread); null = no save loaded, or no such clock. */
    fun readClock(done: (Gen2Clock.Reading?) -> Unit) = done(null)

    /** CLOCK's [pick]. */
    fun setClock(pick: Gen2Clock.Pick) {}

    /** Uses one [itemId] of the bag's REPEL kinds ([REPEL_KINDS]). */
    fun repel(itemId: Int) {}

    /** The player is on a bike now (the field read's gPlayerAvatar): BIKE is GET OFF. */
    fun riding(): Boolean = false

    /** FREE FLIGHT is up (EmulatorEngine.flightState): TAKE OFF is LAND. */
    fun flying(): Boolean = false

    /** WILD ENCOUNTERS now, as SETTINGS has it (100 = NORMAL, 0 = OFF). */
    fun wildEncounters(): Int = 100

    /** The quick menu's TURBO A is on (holding A mashes it). */
    fun turbo(): Boolean = false

    /** READ ALOUD's voice is on. */
    fun readingAloud(): Boolean = false

    /** The HUD is shown. */
    fun hudShown(): Boolean = true

    /** Steps left on the REPEL in effect (0 = none). */
    fun repelSteps(): Int = 0

    /** FLASH would light this place up (a dark cave, the light not on yet); false = it's light here, null = can't tell. */
    fun flashDark(): Boolean? = null

    /** FF is switched on; null = FF isn't a switch here (a PC fan game's own speed-up button). */
    fun fastForward(): Boolean? = null

    /** The companion's window over the game goes away, the game's to see now (one screen; the buttons back to the game). */
    fun toGame() {}

    /** The same actions answering to another [menu] (HOME's shortcuts): its lists and questions, and [notice] for what it
     * has to say instead of the game screen's. */
    fun on(menu: QuickMenuState, notice: (String) -> Unit): QuickActions = apply {
        menu.onRun = ::run
        menu.onFly = ::flyTo
        menu.onRepel = ::repel
        menu.onClock = ::setClock
    }
}

/** CLOCK's two lists, in the order its first one names them. */
enum class ClockPage(val picks: List<Gen2Clock.Pick>) {
    /** Monday first. */
    DAY((1..7).map { Gen2Clock.Pick.Day(it % 7) }),

    /** MORNING, DAY and NIGHT ([CLOCK_TIMES]), then every hour. */
    HOUR((CLOCK_TIMES.map { it.hour } + (0..23)).map { Gen2Clock.Pick.Hour(it) }),
}

private val CLOCK_TIMES get() = GameClock.Time.entries.filter { it != GameClock.Time.REAL }

/**
 * The QUICK MENU (the QUICK MENU hotkey, L3 by default): a press opens it, the D-pad (or, as a [ring], the left stick)
 * picks an action and A runs it; B or the button again closes it. Taps work too. FLY, and REPEL with more than one kind in the bag, turn it into a list. Compose state; its keys come from the
 * activity while it's open ([key], [aim], [trigger]), withheld from the game like the companion window's.
 */
class QuickMenuState(
    /** For one action at a time ([start], HOME's shortcuts): no tiles, so going back from a list or a question closes it. */
    private val single: Boolean = false,
) {
    /** Async destinations belong to one visit, never a later reopening or return from a list. */
    var visit = 0L
        private set
    var open by mutableStateOf(false)
        private set

    /** Closed by a pick from FLY's / REPEL's list: gone at once, no tiles going back (they flashed up for a moment
     * between the list and the flight). */
    var gone by mutableStateOf(false)
        private set

    /** Laid out as a circle (QUICK MENU > STYLE): the stick points at a tile ([aim]). */
    var ring by mutableStateOf(false)

    /** Each tile's name under its icon (QUICK MENU > LABELS); without, the highlighted one is named on the hint line / in
     * the ring's middle. */
    var labels by mutableStateOf(true)

    /** Where the ring put each tile, as a turn from the top clockwise (0..1), for [aim]; set as it lays out. */
    internal var ringTurns: FloatArray = FloatArray(0)

    /** The tiles' size as last measured (px, zero before): whether the [ring] has room on this screen ([ringFits]). */
    internal var tileSize by mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)

    /** The screen has room for the [ring] as last laid out (else the grid stands in, GitHub #1225): the stick aims only then. */
    internal var ringRoom = true

    /** GRID: tiles a row, as last laid out (0 before). */
    internal var cols = 0

    /** UP / DOWN's place across the grid, in tiles from the middle: kept over a shorter row, dropped by any other move. */
    private var across: Float? = null

    /** The menu's size on this screen, each time it changes ([com.pokedaisy.app.companion.QuickMenuRoom]). */
    var onRoom: (labels: Boolean, com.pokedaisy.app.companion.QuickMenuRoom) -> Unit = { _, _ -> }

    /** The highlighted tile, in [items]. */
    var index by mutableIntStateOf(0)
        private set

    /** FLY's destinations once asked for: the menu turns into their list. */
    var fly by mutableStateOf<FlyTargets?>(null)

    /** REPEL's kinds in the bag (item ids) when there's more than one: the menu turns into their list. */
    var repels by mutableStateOf<List<Int>?>(null)

    /** CLOCK's reading once asked for: the menu turns into its list (weekday, time of day, the device's), then [clockPage]'s. */
    var clock by mutableStateOf<Gen2Clock.Reading?>(null)
        private set
    var clockPage by mutableStateOf<ClockPage?>(null)
        private set

    /** An action that asks first (HEAL: heal the whole party?): the menu turns into its YES / NO, [pickIndex] 0 = YES. */
    var confirm by mutableStateOf<QuickAction?>(null)

    /** The highlighted row of FLY's / REPEL's list, or [confirm]'s answer. */
    var pickIndex by mutableIntStateOf(0)
        private set

    /** The tiles shown (set as it draws), so the D-pad knows how many there are. */
    var items: List<QuickAction> = emptyList()

    /** Why each tile is dimmed now (null = ready), as it draws. */
    var blocked: (QuickAction) -> String? = { null }

    /** REPEL's kinds in the bag, weakest first, as it draws. */
    var repelKinds: List<Int> = emptyList()

    /** FLY's destination ids in its list's order. */
    internal var flyIds: List<Int> = emptyList()

    /** Runs a tile / flies / uses a REPEL (the activity's). */
    var onRun: (QuickAction) -> Unit = {}
    var onFly: (Int, FlyTargets) -> Unit = { _, _ -> }
    var onRepel: (Int) -> Unit = {}
    var onClock: (Gen2Clock.Pick) -> Unit = {}

    /** It closed (any way: a pick, B, the button, a tap outside). */
    var onClose: () -> Unit = {}

    /** The left stick moved the highlight to another tile ([aim]): the activity's haptic tick. */
    var onAimMove: () -> Unit = {}

    /** A list or a question is up (FLY's places, REPEL's kinds, CLOCK's, HEAL's YES / NO). */
    val listing: Boolean get() = fly != null || repels != null || confirm != null || clock != null
    private val listSize get() = when {
        confirm != null -> 2
        fly != null -> flyIds.size
        clock != null -> clockPage?.picks?.size ?: (ClockPage.entries.size + 1)
        else -> repels?.size ?: 0
    }.coerceAtLeast(1)

    /**
     * The hotkey: a press opens it, or closes it again; letting go does nothing. (Holding it, moving and letting go to run
     * the pick was tried and dropped, the user's call: a slip on release ran an action nobody meant.)
     */
    fun trigger(pressed: Boolean) {
        if (!pressed) return
        if (open) close() else {
            visit++
            com.pokedaisy.app.diag.Trail.note { "quick menu: open" }
            open = true
            gone = false
            across = null
            fly = null
            repels = null
            confirm = null
            clock = null
            clockPage = null
        }
    }

    fun close(instant: Boolean = false) {
        val was = open
        visit++
        if (instant && was) gone = true
        open = false
        fly = null
        repels = null
        confirm = null
        clock = null
        clockPage = null
        if (was) onClose()
    }

    /** Runs [action] by itself, the way its tile does: at once, or through its list or question. [kinds]: REPEL's in the bag. */
    fun start(action: QuickAction, kinds: List<Int>) {
        visit++
        items = listOf(action)
        index = 0
        blocked = { null }
        repelKinds = kinds
        open = true
        gone = false
        fly = null
        repels = null
        confirm = null
        clock = null
        clockPage = null
        activate()
    }

    /** From a list back to the tiles. */
    fun back() {
        // From the weekdays or the hours to CLOCK's first list.
        clockPage?.let { page ->
            pickIndex = page.ordinal
            clockPage = null
            return
        }
        if (single) return close()
        visit++
        fly = null
        repels = null
        confirm = null
        clock = null
        clockPage = null
    }

    /** A game button while it's open: true = taken. */
    fun key(key: MenuKey): Boolean {
        if (!open) return false
        if (listing) {
            when (key) {
                MenuKey.UP -> pickIndex = (pickIndex - 1).mod(listSize)
                MenuKey.DOWN -> pickIndex = (pickIndex + 1).mod(listSize)
                // YES / NO sit side by side.
                MenuKey.LEFT, MenuKey.RIGHT -> if (confirm != null) pickIndex = 1 - pickIndex
                MenuKey.A -> pick()
                MenuKey.B -> back()
                else -> {}
            }
            return true
        }
        val n = items.size.coerceAtLeast(1)
        when (key) {
            MenuKey.LEFT -> step(-1, n)
            MenuKey.RIGHT -> step(1, n)
            // Round the ring there is no up or down: they step like LEFT and RIGHT.
            MenuKey.UP -> if (ring && ringRoom) step(-1, n) else row(-1, n)
            MenuKey.DOWN -> if (ring && ringRoom) step(1, n) else row(1, n)
            MenuKey.A -> activate()
            MenuKey.B, MenuKey.START -> close()
            else -> {}
        }
        return true
    }

    private fun step(by: Int, n: Int) {
        across = null
        index = (index + by).mod(n)
    }

    /** GRID: the tile above or below, the nearest across (each row is centred, so a shorter one sits between the columns);
     * past the first or the last row, round to the other. */
    private fun row(by: Int, n: Int) {
        val c = cols.takeIf { it > 0 } ?: return
        val rows = (n + c - 1) / c
        if (rows < 2) return
        fun size(r: Int) = minOf(c, n - r * c)
        val r = index / c
        val x = across ?: (index % c - (size(r) - 1) / 2f)
        val to = (r + by).mod(rows)
        index = to * c + (0 until size(to)).minByOrNull { abs(it - (size(to) - 1) / 2f - x) }!!
        across = x
    }

    /**
     * The left stick on the [ring], pushed out past the dead zone ([x] right, [y] down, as Android reports them): the tile
     * that way, the first one at the top and on round clockwise. True = taken (a ring with tiles, no list up).
     */
    fun aim(x: Float, y: Float): Boolean {
        if (!open || !ring || !ringRoom || listing || items.isEmpty()) return false
        if (sqrt(x * x + y * y) < AIM_DEAD) return true
        val n = items.size
        val turn = (atan2(x, -y) / (2 * PI)).toFloat().let { if (it < 0) it + 1 else it }
        // The tile nearest that way: by where the ring put them (an oval spaces them unevenly), else evenly round.
        val turns = ringTurns.takeIf { it.size == n } ?: FloatArray(n) { it / n.toFloat() }
        fun apart(a: Float, b: Float) = abs(a - b).let { minOf(it, 1 - it) }
        val i = turns.indices.minByOrNull { apart(turns[it], turn) } ?: 0
        if (i != index) {
            index = i
            onAimMove()
        }
        return true
    }

    /** A tap on tile [i]. */
    fun tap(i: Int) {
        index = i
        activate()
    }

    /** A tap on row [i] of FLY's / REPEL's list. */
    fun tapPick(i: Int) {
        pickIndex = i
        pick()
    }

    /** Back on the first tile when the list got shorter (a setting changed). */
    internal fun clamp() {
        if (index >= items.size) index = 0
        across = null
    }

    internal fun startFly(targets: FlyTargets, ids: List<Int>) {
        flyIds = ids
        pickIndex = 0
        fly = targets
    }

    fun startClock(reading: Gen2Clock.Reading) {
        pickIndex = 0
        clockPage = null
        clock = reading
    }

    private fun pickClock(now: Gen2Clock.Reading) {
        val page = clockPage
        if (page == null) ClockPage.entries.getOrNull(pickIndex)?.let { next ->
            // On what it is now.
            val here = if (next == ClockPage.DAY) Gen2Clock.Pick.Day(now.day) else Gen2Clock.Pick.Hour(now.hour)
            pickIndex = next.picks.lastIndexOf(here).coerceAtLeast(0)
            clockPage = next
            return
        }
        val pick = if (page == null) Gen2Clock.Pick.Device else page.picks.getOrNull(pickIndex) ?: return
        close(instant = true)
        onClock(pick)
    }

    private fun pick() {
        clock?.let { return pickClock(it) }
        confirm?.let { a ->
            if (pickIndex == 0) { close(instant = true); onRun(a) } else back()
            return
        }
        val f = fly
        if (f != null) {
            flyIds.getOrNull(pickIndex)?.let { id -> close(instant = true); onFly(id, f) }
            return
        }
        repels?.getOrNull(pickIndex)?.let { id -> close(instant = true); onRepel(id) }
    }

    private fun activate() {
        val a = items.getOrNull(index) ?: return
        // Dimmed: it stays open, its reason already on the hint line.
        val why = blocked(a)
        com.pokedaisy.app.diag.Trail.note { "quick menu: ${a.name}" + (why?.let { " (not now: $it)" } ?: "") }
        if (why != null) return
        when {
            a == QuickAction.FLY || a == QuickAction.CLOCK -> onRun(a)
            // Healing the whole party isn't undone, nor is a reset (what wasn't saved is gone): asked first, YES
            // highlighted for HEAL, NO for SOFT RESET.
            a == QuickAction.SOFT_RESET -> {
                pickIndex = 1
                confirm = a
            }
            // The save it had is gone after: asked first too.
            a == QuickAction.HEAL || a == QuickAction.SAVE_GAME -> {
                pickIndex = 0
                confirm = a
            }
            // More than one kind: which one is the player's.
            a == QuickAction.REPEL && repelKinds.size > 1 -> {
                pickIndex = 0
                repels = repelKinds
            }
            a == QuickAction.REPEL -> repelKinds.firstOrNull()?.let { id -> close(); onRepel(id) }
            else -> { close(); onRun(a) }
        }
    }

    private companion object {
        const val AIM_DEAD = 0.5f
    }
}

/** REPEL's kinds the bag holds, weakest first. */
fun repelKindsIn(s: SnapshotView): List<Int> =
    REPEL_KINDS.map { it.first }.filter { id -> s.items.any { it.itemId == id && it.quantity > 0 } }

/** Why [action] can't run now in [s]; null = it can. The game-side checks (a menu up, fields locked) answer when it runs. */
fun quickBlocked(action: QuickAction, s: SnapshotView, repelSteps: Int = 0, dark: Boolean? = null, flying: Boolean = false): String? {
    val field = !s.inBattle
    return when (action) {
        // Up there, LAND always can (the bird finds the nearest ground).
        QuickAction.FLIGHT -> when {
            flying -> null
            !field -> tr("Not during a battle")
            !HmFree.active && !FlyWithoutMoveGame.active && s.party.none { !it.isEgg && it.moves.any { mv -> mv.id == FLY_MOVE } } ->
                tr("No one in your party knows FLY")
            else -> null
        }
        QuickAction.PC, QuickAction.HEAL, QuickAction.SAVE_GAME -> if (!field) tr("Not during a battle") else null
        QuickAction.FLY -> when {
            !field -> tr("Not during a battle")
            !HmFree.active && !FlyWithoutMoveGame.active && s.party.none { !it.isEgg && it.moves.any { mv -> mv.id == FLY_MOVE } } ->
                tr("No one in your party knows FLY")
            else -> null
        }
        QuickAction.FLASH -> when {
            !field -> tr("Not during a battle")
            !HmFree.active && s.party.none { !it.isEgg && it.moves.any { mv -> mv.id == FLASH_MOVE } } -> tr("No one in your party knows FLASH")
            dark == false -> tr("It isn't dark here")
            else -> null
        }
        QuickAction.REPEL -> when {
            !field -> tr("Not during a battle")
            repelSteps > 0 -> tr("Still working: {0} steps left", repelSteps)
            repelKindsIn(s).isEmpty() -> tr("No REPEL in your bag")
            else -> null
        }
        QuickAction.BIKE -> when {
            !field -> tr("Not during a battle")
            KeyItems.firstIn(s.items, KeyItems.BIKES) == null -> tr("No bike in your bag")
            else -> null
        }
        QuickAction.ROD -> when {
            !field -> tr("Not during a battle")
            KeyItems.firstIn(s.items, KeyItems.RODS) == null -> tr("No rod in your bag")
            else -> null
        }
        else -> null
    }
}

/** Why FLASH didn't start, in the companion's words (the HUD's notice). */
fun flashMessage(r: com.pokedaisy.app.companion.data.FlashResult): String = when (r) {
    com.pokedaisy.app.companion.data.FlashResult.NOT_NOW -> tr("Not now: close the game's menus and battles first.")
    com.pokedaisy.app.companion.data.FlashResult.IN_BATTLE -> tr("You can't do that during a battle.")
    com.pokedaisy.app.companion.data.FlashResult.NO_BADGE -> tr("FLASH needs a new BADGE first.")
    com.pokedaisy.app.companion.data.FlashResult.NO_FLASHER -> tr("No one in your party knows FLASH")
    com.pokedaisy.app.companion.data.FlashResult.CANT_USE_HERE -> tr("It isn't dark here")
    com.pokedaisy.app.companion.data.FlashResult.ALREADY_LIT -> tr("This place is lit already.")
    else -> tr("It can't be used here.")
}

/** A tile's text under its icon. */
internal fun quickLabel(action: QuickAction, actions: QuickActions): String = when (action) {
    QuickAction.BIKE -> if (actions.riding()) tr("GET OFF") else tr(action.label)
    QuickAction.FLIGHT -> if (actions.flying()) tr("LAND") else tr(action.label)
    QuickAction.WILD -> tr("WILD")
    else -> tr(action.label)
}

/** The hint line for the highlighted tile when it can run: what it does, where the label alone doesn't say. */
private fun quickHint(action: QuickAction, actions: QuickActions): String = when (action) {
    QuickAction.WILD -> tr("WILD ENCOUNTERS") + ": " + tr(wildEncountersLabel(actions.wildEncounters()))
    QuickAction.TURBO -> tr("TURBO A") + ": " + tr(if (actions.turbo()) "ON" else "OFF")
    QuickAction.READ_ALOUD -> tr("READ ALOUD") + ": " + tr(if (actions.readingAloud()) "ON" else "OFF")
    QuickAction.HUD -> tr("HUD") + ": " + tr(if (actions.hudShown()) "ON" else "OFF")
    else -> quickLabel(action, actions)
}

/**
 * The QUICK MENU over the game (the HUD's view, so it's there in a battle too): the player's actions as tiles of one
 * size, in rows in a panel in the middle or round a circle ([QuickMenuState.ring]), with a hint line (the highlighted
 * action, or why it's dimmed), over a light dim whose tap closes it. [look]: the HUD's LOOK.
 */
@Composable
fun QuickMenu(state: QuickMenuState, snapshot: SnapshotView, actions: QuickActions, shown: Set<QuickAction>, look: FieldHudLook) {
    // 0 closed, 1 open: the tiles come out of the middle one by one ([tileOut]) and go back the same way, the last one first.
    // It stays drawn while they go, the keys already the game's.
    val fan by androidx.compose.animation.core.animateFloatAsState(
        if (state.open) 1f else 0f,
        // Not LIGHT COMPANION's business: it moves a dozen tiles at placement, nothing composes. REDUCE MOTION's, yes.
        if (com.pokedaisy.app.companion.ReduceMotion.on) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(if (state.open) RING_OPEN_MS else RING_CLOSE_MS, easing = androidx.compose.animation.core.LinearEasing),
        label = "quick-menu-fan",
    )
    if (!state.open && (fan == 0f || state.gone)) return
    val offered = QuickAction.entries.filter { it.shown && actions.offered(it) }
    val all = offered.filter { it in shown }
    val ringItems = com.pokedaisy.app.companion.ringActions(all)
    val repelSteps = actions.repelSteps()
    // Off the UI thread: it reads the game's memory, which waits for the frame being made (an ANR on Crashlytics, 1.7.1, in fast
    // forward). Until it's read FLASH isn't dimmed, as when it can't be told.
    val dark by produceState<Boolean?>(null, QuickAction.FLASH in shown, actions, snapshot) {
        value = if (QuickAction.FLASH in shown) withContext(Dispatchers.Default) { actions.flashDark() } else null
    }
    val flying = actions.flying()
    state.blocked = { quickBlocked(it, snapshot, repelSteps, dark, flying) }
    state.repelKinds = repelKindsIn(snapshot)
    val m = rememberGbaTextMetrics(1f)
    val u = m.u
    CompanionBackHandler(enabled = state.open) { if (state.listing) state.back() else state.close() }
    CompositionLocalProvider(LocalHudLook provides look.resolved()) {
        BoxWithConstraints(
            Modifier.fillMaxSize().bleedingScrim(Color.Black) { 0x55 / 255f * fan }
                .pointerInput(Unit) { detectTapGestures { state.close() } },
            contentAlignment = Alignment.Center,
        ) {
            // RING where it has room: on a small screen (a phone's short side, a split screen) its tiles would run into
            // each other, so the grid stands in (GitHub #1225), with every action: the ring takes RING_MAX.
            val measured = with(LocalDensity.current) {
                state.tileSize.takeIf { it != androidx.compose.ui.unit.IntSize.Zero }?.let { t ->
                    com.pokedaisy.app.companion.QuickMenuRoom(
                        t.width, t.height, (u * RING_GAP).roundToPx(), (maxWidth * RING_ROOM).roundToPx(), (maxHeight * RING_ROOM).roundToPx(), offered.toSet(),
                    )
                }
            }
            LaunchedEffect(measured) { if (measured != null) state.onRoom(state.labels, measured) }
            val room = measured == null || ringHasRoom(ringItems.size, measured)
            state.ringRoom = room
            val ring = state.ring && room
            val items = if (ring) ringItems else all
            state.items = items
            LaunchedEffect(items.size) { state.clamp() }
            val current = items.getOrNull(state.index)
            val why = current?.let { quickBlocked(it, snapshot, repelSteps, dark, flying) }
            val hint = current?.let { why ?: quickHint(it, actions) }
            val tile: @Composable (Int) -> Unit = { i ->
                // UniformTiles' slots can recompose with the count they were last measured with while this lambda
                // already sees the new, shorter list (an action no longer offered): skip the index that's gone.
                val a = items.getOrNull(i)
                if (a != null) QuickTile(a, snapshot, actions, selected = i == state.index, blocked = quickBlocked(a, snapshot, repelSteps, dark, flying) != null, m, label = state.labels) { state.tap(i) }
            }
            if (state.listing || items.isEmpty() || !ring) {
                Column(
                    // Taps on the panel stay in it (the dim around it closes the menu).
                    Modifier.graphicsLayer { alpha = fan }.widthIn(max = maxWidth * 0.92f).hudPanel(u).pointerInput(Unit) { detectTapGestures { } }.padding(u * 6),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(u * 4),
                ) {
                    when {
                        state.listing -> QuickAsk(state, snapshot, m)
                        items.isEmpty() -> GbaText(tr("Nothing to show: pick actions in SETTINGS > QUICK MENU"), ink.text, ink.shadow, m, maxLines = 2)
                        else -> {
                            TileGrid(state, items.size, gap = u * 5, tile)
                            if (hint != null) GbaText(hint, ink.text, ink.shadow, rememberGbaTextMetrics(0.75f), maxLines = 2)
                        }
                    }
                }
            } else {
                // The highlighted one's name (and why it's dimmed) in the middle, like a game's weapon wheel.
                TileRing(state, items.size, gap = u * RING_GAP, maxW = maxWidth * RING_ROOM, maxH = maxHeight * RING_ROOM, { fan }, tile) {
                    // With names on the tiles, the middle only says why the highlighted one is dimmed (or WILD's state).
                    val name = if (state.labels) null else quickLabel(current ?: QuickAction.PC, actions)
                    val note = why ?: if (current == QuickAction.WILD || current == QuickAction.TURBO || current == QuickAction.READ_ALOUD || current == QuickAction.HUD) quickHint(current, actions) else null
                    if (current != null && (name != null || note != null)) {
                        Column(
                            Modifier.hudPanel(u).padding(horizontal = u * 5, vertical = u * 4),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(u * 2),
                        ) {
                            if (name != null) GbaText(name, ink.text, ink.shadow, m, maxLines = 2, bold = gameBoldLabels())
                            if (note != null) GbaText(note, if (name != null) ink.muted else ink.text, ink.shadow, rememberGbaTextMetrics(0.75f), maxLines = 3)
                        }
                    }
                }
            }
        }
    }
}

/** Measures every tile at its own size, then gives all of them the largest one's: every tile the same size. */
@Composable
private fun UniformTiles(
    n: Int,
    modifier: Modifier,
    tile: @Composable (Int) -> Unit,
    extra: @Composable () -> Unit = {},
    place: Placeable.PlacementScope.(tiles: List<Placeable>, w: Int, h: Int, extra: List<Placeable>) -> Unit,
    size: (w: Int, h: Int, c: Constraints) -> Pair<Int, Int>,
    /** How wide [extra] may be, given the tile size. */
    extraWidth: (w: Int, h: Int) -> Int = { _, _ -> Constraints.Infinity },
    /** Told the tiles' size each time they're measured. */
    onTileSize: (w: Int, h: Int) -> Unit = { _, _ -> },
) {
    SubcomposeLayout(modifier) { c ->
        val loose = Constraints()
        val probe = subcompose("probe") { for (i in 0 until n) tile(i) }.map { it.measure(loose) }
        val w = probe.maxOfOrNull { it.width } ?: 0
        val h = probe.maxOfOrNull { it.height } ?: 0
        val tiles = subcompose("tiles") { for (i in 0 until n) tile(i) }.map { it.measure(Constraints.fixed(w, h)) }
        onTileSize(w, h)
        val (lw, lh) = size(w, h, c)
        val more = subcompose("extra", extra).map { it.measure(Constraints(maxWidth = minOf(lw, extraWidth(w, h)).coerceAtLeast(0), maxHeight = lh)) }
        layout(lw, lh) { place(tiles, w, h, more) }
    }
}

/** GRID: as many tiles a row as the width takes, the rows evened out (9 = 5 + 4, not 8 + 1) and each centred. */
@Composable
private fun TileGrid(state: QuickMenuState, n: Int, gap: Dp, tile: @Composable (Int) -> Unit) {
    val g = with(LocalDensity.current) { gap.roundToPx() }
    var cols = 1
    UniformTiles(
        n, Modifier, tile, onTileSize = { w, h -> state.tileSize = androidx.compose.ui.unit.IntSize(w, h) },
        size = { w, h, c ->
            val fit = ((c.maxWidth + g) / (w + g)).coerceIn(1, n.coerceAtLeast(1))
            val rows = ceil(n / fit.toFloat()).toInt().coerceAtLeast(1)
            cols = ceil(n / rows.toFloat()).toInt().coerceAtLeast(1)
            state.cols = cols
            (cols * w + (cols - 1) * g) to (rows * h + (rows - 1) * g)
        },
        place = { tiles, w, h, _ ->
            val full = cols * w + (cols - 1) * g
            tiles.chunked(cols).forEachIndexed { r, row ->
                val rowW = row.size * w + (row.size - 1) * g
                var x = (full - rowW) / 2
                row.forEach { it.place(x, r * (h + g)); x += w + g }
            }
        },
    )
}

/**
 * RING: the tiles round a circle, the first at the top, clockwise; [center] (the hint) in the middle. The tiles are
 * rectangles, so equal angles would leave them closer where corners meet than where sides do: [ringPlaces] puts each the
 * same gap from the last instead. Too tall for the screen, the circle becomes an oval, wider than it is tall.
 */
@Composable
private fun TileRing(state: QuickMenuState, n: Int, gap: Dp, maxW: Dp, maxH: Dp, fan: () -> Float, tile: @Composable (Int) -> Unit, center: @Composable () -> Unit) {
    val density = LocalDensity.current
    val (gapPx, limW, limH) = with(density) { Triple(gap.toPx(), maxW.toPx(), maxH.toPx()) }
    var places = RingPlaces(0f, 0f, FloatArray(0), FloatArray(0))
    UniformTiles(
        n, Modifier, tile, extra = center, onTileSize = { w, h -> state.tileSize = androidx.compose.ui.unit.IntSize(w, h) },
        size = { w, h, _ ->
            places = ringPlaces(n, w.toFloat(), h.toFloat(), gapPx, limW, limH)
            state.ringTurns = places.turns
            (2 * places.rx + w).roundToInt() to (2 * places.ry + h).roundToInt()
        },
        place = { tiles, w, h, extra ->
            val cx = places.rx + w / 2f
            val cy = places.ry + h / 2f
            // Read here, in placement: the tiles move without being composed again.
            val open = fan()
            tiles.forEachIndexed { i, p ->
                val out = tileOut(open, i, n)
                p.placeWithLayer((cx + places.x[i] * out - w / 2f).roundToInt(), (cy + places.y[i] * out - h / 2f).roundToInt()) {
                    alpha = (out * 3f).coerceAtMost(1f)
                    scaleX = TILE_START_SCALE + (1f - TILE_START_SCALE) * out
                    scaleY = scaleX
                }
            }
            extra.forEach { e -> e.placeWithLayer((cx - e.width / 2f).roundToInt(), (cy - e.height / 2f).roundToInt()) { alpha = open } }
        },
        // The hint inside the ring, clear of the tiles at its sides.
        extraWidth = { w, _ -> (2 * places.rx - w - 2 * gapPx).roundToInt() },
    )
}

/** The ring's gap between tiles (GBA pixels) and how much of the screen it may take. */
private const val RING_GAP = 10
private const val RING_ROOM = 0.96f

/**
 * The ring of [n] tiles of [w] x [h] ([ringPlaces] with [gap]) fits [limW] x [limH] with every two tiles at least half a
 * [gap] apart. On a small screen the oval's sides run into each other - not only neighbours: its two halves cross.
 */
fun ringFits(n: Int, w: Float, h: Float, gap: Float, limW: Float, limH: Float): Boolean {
    if (n < 2) return true
    val r = ringPlaces(n, w, h, gap, limW, limH)
    if (2 * r.rx + w > limW + .5f || 2 * r.ry + h > limH + .5f) return false
    for (i in 0 until n) for (j in i + 1 until n)
        if (maxOf(abs(r.x[j] - r.x[i]) - w, abs(r.y[j] - r.y[i]) - h) < gap / 2 - .01f) return false
    return true
}

/** The ring of [n] tiles as the menu last measured them ([room]) has room on this screen. */
fun ringHasRoom(n: Int, room: com.pokedaisy.app.companion.QuickMenuRoom): Boolean =
    ringFits(n, room.w.toFloat(), room.h.toFloat(), room.gap.toFloat(), room.limW.toFloat(), room.limH.toFloat())

/** How long the ring takes to open and to close, how small a tile starts, and how much of that time one tile's trip takes. */
private const val RING_OPEN_MS = 300
private const val RING_CLOSE_MS = 220
private const val TILE_START_SCALE = 0.3f
private const val TILE_TRIP = 0.4f

/**
 * How far tile [i] of [n] is on its way from the ring's middle to its place when the ring is [open] (0..1), 0 to 1: each
 * leaves a little after the one before it and slows as it arrives, so closing, the same run backwards, takes the last one in
 * first.
 */
fun tileOut(open: Float, i: Int, n: Int): Float {
    val start = if (n > 1) i * (1f - TILE_TRIP) / (n - 1) else 0f
    val t = ((open - start) / TILE_TRIP).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t) * (1f - t)
}

/** Tile centres round the ring (from its middle, px), its radii, and each tile's turn from the top (0..1). */
internal class RingPlaces(val rx: Float, val ry: Float, val x: FloatArray, val y: FloatArray) {
    val turns = FloatArray(x.size) { i -> (atan2(x[i], -y[i]) / (2 * PI)).toFloat().let { if (it < 0) it + 1 else it } }
}

/**
 * [n] tiles of [w] x [h] round an oval from the top, clockwise, each [gap] from the last (the space between their facing
 * edges) and mirrored left to right: the right half is walked down from the top tile one [gap] at a time, the left half
 * is its mirror image, and the radius is found by bisection so the halves meet with the same gap (an even count: the
 * walk ends at the bottom; odd: the two bottom tiles are [gap] apart). A circle when it fits [limH], else as tall as that
 * and wider (up to [limW]); never tighter than room for the hint.
 */
internal fun ringPlaces(n: Int, w: Float, h: Float, gap: Float, limW: Float, limH: Float): RingPlaces {
    if (n == 0) return RingPlaces(0f, 0f, FloatArray(0), FloatArray(0))
    fun px(rx: Float, t: Double) = (rx * sin(t)).toFloat()
    fun py(ry: Float, t: Double) = (-ry * cos(t)).toFloat()
    // The space between two tiles' facing edges (negative = they overlap).
    fun between(rx: Float, ry: Float, a: Double, b: Double) =
        maxOf(abs(px(rx, b) - px(rx, a)) - w, abs(py(ry, b) - py(ry, a)) - h)
    val half = n / 2
    // The right half's angles, one gap [g] after another from the top.
    fun walk(rx: Float, ry: Float, g: Float): DoubleArray {
        val t = DoubleArray(half + 1)
        for (i in 1..half) {
            var lo = t[i - 1]
            var hi = t[i - 1] + PI
            repeat(40) {
                val mid = (lo + hi) / 2
                if (between(rx, ry, t[i - 1], mid) < g) lo = mid else hi = mid
            }
            t[i] = hi
        }
        return t
    }
    // Overrun: the halves run past each other (true = a bigger ring, or a smaller gap).
    fun overrun(rx: Float, ry: Float, g: Float): Boolean {
        val t = walk(rx, ry, g)
        // Odd: past the bottom is an overrun too (the pair's gap, measured across the wrap, would look wide).
        return if (n % 2 == 0) t[half] > PI else t[half] >= PI || between(rx, ry, t[half], -t[half]) < g
    }
    fun bisect(lo0: Float, hi0: Float, grow: (Float) -> Boolean): Float {
        var lo = lo0
        var hi = hi0
        repeat(40) {
            val mid = (lo + hi) / 2
            if (grow(mid)) lo = mid else hi = mid
        }
        return hi
    }
    val minR = maxOf(w, h) * 1.6f
    var g = gap
    var ry = if (n == 1) minR else bisect(maxOf(w, h) / 2f, (w + h + gap) * n) { overrun(it, it, gap) }
    if (ry < minR) {
        // Held at the size the hint needs: the gaps grow (all alike) until the halves meet.
        ry = minR
        if (n > 1) g = bisect(gap, 2 * PI.toFloat() * minR) { !overrun(minR, minR, it) }
    }
    var rx = ry
    if (2 * ry + h > limH) {
        // Too tall: as tall as the screen allows, the oval as wide as it then needs.
        ry = ((limH - h) / 2).coerceAtLeast(h)
        rx = minOf(ry * bisect(1f, 8f) { overrun(ry * it, ry, g) }, ((limW - w) / 2).coerceAtLeast(ry))
    }
    // Both screen limits can clamp the oval before the original gap fits. Refit that gap too;
    // otherwise an odd count walks past the bottom and its mirrored last pair overlaps.
    if (overrun(rx, ry, g) && !overrun(rx, ry, 0f)) {
        g = (bisect(0f, g) { !overrun(rx, ry, it) } - .01f).coerceAtLeast(0f)
    }
    val t = walk(rx, ry, g)
    // The right half as walked (a clamped oval squeezed to end at the bottom), then the left as its mirror.
    val squeeze = if (n % 2 == 0 && t[half] > PI) PI / t[half] else 1.0
    val turn = DoubleArray(n) { i -> if (i <= half) t[i] * squeeze else 2 * PI - t[n - i] * squeeze }
    return RingPlaces(rx, ry, FloatArray(n) { px(rx, turn[it]) }, FloatArray(n) { py(ry, turn[it]) })
}

/** What [state] is asking: FLY's places, REPEL's kinds, or a question's YES / NO. */
@Composable
internal fun QuickAsk(state: QuickMenuState, snapshot: SnapshotView, m: GbaTextMetrics) {
    val fly = state.fly
    val repels = state.repels
    val clock = state.clock
    when {
        clock != null -> ClockPicks(state, clock, m)
        fly != null -> FlyDestinations(state, fly, m)
        state.confirm == QuickAction.SOFT_RESET -> ResetConfirm(state, m)
        state.confirm == QuickAction.SAVE_GAME -> SaveConfirm(state, m)
        state.confirm != null -> HealConfirm(state, snapshot, m)
        repels != null -> RepelKinds(state, repels, snapshot, m)
    }
}

/** FLY's places, as the MAP tab's FLY list names them: UP / DOWN and A, or a tap. */
@Composable
private fun FlyDestinations(state: QuickMenuState, targets: FlyTargets, m: GbaTextMetrics) {
    val ids = targets.destinations
    LaunchedEffect(targets) { state.startFly(targets, ids) }
    // A DS game's destinations are its fly spots (Gen 4: spawn ids; Gen 5: the towns' places), not map sections.
    val name: (Int) -> String? = if (activeGame.isDsGame) ({ dsFlySpotName(activeGame, it) })
        else ({ targets.partNames[it] ?: activeMapSecData[it]?.name })
    PickList(tr("FLY"), ids.map { id -> gameCase(name(id) ?: tr("AREA {0}", id)) }, state, m)
}

/** HEAL's question: the party as it is now (HP bars, status), then YES / NO side by side - LEFT / RIGHT and A, or a tap. */
@Composable
private fun HealConfirm(state: QuickMenuState, s: SnapshotView, m: GbaTextMetrics) {
    val u = m.u
    GbaText(tr("Heal all your POKéMON?"), ink.text, ink.shadow, m)
    HealPartyRow(s.party.filter { !it.isEgg }, u) { _, mon -> mon.hp to mon.status }
    ConfirmButtons(state, m)
}

/** SOFT RESET's question: what a reset loses, then YES / NO (NO highlighted). */
@Composable
private fun ResetConfirm(state: QuickMenuState, m: GbaTextMetrics) {
    GbaText(tr("Reset the game?"), ink.text, ink.shadow, m)
    GbaText(tr("Anything you haven't saved in the game is lost."), ink.text, ink.shadow, rememberGbaTextMetrics(0.75f), maxLines = 2)
    ConfirmButtons(state, m)
}

/** SAVE GAME's question: YES highlighted, as in the game. */
@Composable
private fun SaveConfirm(state: QuickMenuState, m: GbaTextMetrics) {
    GbaText(tr("Save the game?"), ink.text, ink.shadow, m)
    GbaText(tr("It's the game's own save, and it replaces your last one."), ink.text, ink.shadow, rememberGbaTextMetrics(0.75f), maxLines = 2)
    ConfirmButtons(state, m)
}

/** A question's YES / NO side by side: LEFT / RIGHT and A, or a tap. */
@Composable
private fun ConfirmButtons(state: QuickMenuState, m: GbaTextMetrics) {
    val u = m.u
    Row(horizontalArrangement = Arrangement.spacedBy(u * 6)) {
        listOf(tr("YES"), tr("NO")).forEachIndexed { i, text ->
            val noRipple = remember { MutableInteractionSource() }
            Box(
                Modifier.widthIn(min = u * 48).hudButtonFace(u, i == state.pickIndex, solid = false, shadow = true)
                    .soundClickable(interactionSource = noRipple, indication = null) { state.tapPick(i) }
                    .padding(horizontal = u * 8, vertical = u * 5),
                contentAlignment = Alignment.Center,
            ) { GbaText(text, ink.text, ink.shadow, m, bold = gameBoldLabels()) }
        }
    }
}

/** The party's icons in a row, each over its HP bar; [state] gives a Pokémon's HP and status as drawn now. */
@Composable
internal fun HealPartyRow(party: List<MonView>, u: Dp, modifier: Modifier = Modifier, lift: (Int) -> Float = { 0f }, state: (Int, MonView) -> Pair<Int, String>) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
        party.forEachIndexed { i, mon ->
            val (hp, status) = state(i, mon)
            Column(Modifier.offset { IntOffset(0, (-lift(i) * u.toPx()).roundToInt()) }, horizontalAlignment = Alignment.CenterHorizontally) {
                HudMonIcon(mon.copy(hp = hp, status = status), u * 24, u)
                Spacer(Modifier.height(u * 2))
                HudHpBar(hp, mon.maxHp, Modifier.width(u * 24).height(u * 5))
            }
        }
    }
}

/** REPEL's kinds in the bag: each one's name, how many and how many steps it lasts. */
@Composable
private fun RepelKinds(state: QuickMenuState, ids: List<Int>, s: SnapshotView, m: GbaTextMetrics) {
    val rows = ids.map { id -> "${itemName(id)} x${s.items.filter { it.itemId == id }.sumOf { it.quantity }}" }
    val steps = ids.map { id -> tr("{0} steps", REPEL_KINDS.first { it.first == id }.second) }
    PickList(tr("REPEL"), rows, state, m, icons = ids, notes = steps)
}

/** One of the menu's lists: UP / DOWN and A, or a tap. [icons]: an item icon per row. */
@Composable
private fun PickList(
    title: String, rows: List<String>, state: QuickMenuState, m: GbaTextMetrics, icons: List<Int>? = null,
    /** A smaller grey note at each row's end. */
    notes: List<String>? = null,
) {
    val u = m.u
    val list = rememberLazyListState()
    LaunchedEffect(state.pickIndex) { if (rows.isNotEmpty()) list.animateScrollToItem(state.pickIndex.coerceIn(0, rows.lastIndex)) }
    GbaText(title, ink.text, ink.shadow, m)
    // Arrows at the list's right edge while rows sit above / below it: five rows show, and a list scrolled by touch to a
    // row that happened to fill the window read as the whole list (FLY's towns past SOOTOPOLIS: a player's report).
    Box(Modifier.width(u * if (notes != null) 190 else 150)) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = u * 110), state = list) {
        itemsIndexed(rows) { i, text ->
            Row(
                Modifier.fillMaxWidth()
                    .background(if (i == state.pickIndex) ink.text.copy(alpha = 0.18f) else Color.Transparent)
                    .gbaFocusRing(i == state.pickIndex, PixelRoundedShape(u * 2))
                    .soundClickable { state.tapPick(i) }
                    // A list that scrolls: its notes end before the arrows.
                    .padding(start = u * 6, end = u * if (notes != null && rows.size > 4) 20 else 6, top = u * 3, bottom = u * 3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u * 3),
            ) {
                icons?.getOrNull(i)?.let { ItemIcon(spriteAsset("items", it), u * 16) }
                GbaText(text, ink.text, ink.shadow, m, modifier = Modifier.weight(1f))
                notes?.getOrNull(i)?.let { GbaText(it, ink.muted, ink.shadow, rememberGbaTextMetrics(0.75f)) }
            }
        }
    }
    if (list.canScrollBackward) ShadowedPixelIcon(PixelIcons.arrowUp, ink.text, ink.shadow, m, Modifier.align(Alignment.TopEnd).padding(end = u * 2))
    if (list.canScrollForward) ShadowedPixelIcon(PixelIcons.arrowDown, ink.text, ink.shadow, m, Modifier.align(Alignment.BottomEnd).padding(end = u * 2))
    }
}

/** One action: its icon over its label, ringed while highlighted, dimmed when it can't run now; fills the size it's given
 * ([UniformTiles]: every tile as big as the biggest). */
@Composable
private fun QuickTile(
    action: QuickAction, s: SnapshotView, actions: QuickActions, selected: Boolean, blocked: Boolean, m: GbaTextMetrics,
    /** Its name under the icon (QUICK MENU > LABELS; without, the highlighted one is named on the hint line / in the ring's middle). */
    label: Boolean = true,
    onClick: () -> Unit,
) {
    val u = m.u
    val small = rememberGbaTextMetrics(0.75f)
    val noRipple = remember { MutableInteractionSource() }
    val off = (action == QuickAction.WILD && actions.wildEncounters() == 0) || (action == QuickAction.TURBO && !actions.turbo()) ||
        (action == QuickAction.READ_ALOUD && !actions.readingAloud()) || (action == QuickAction.HUD && !actions.hudShown())
    Box(
        Modifier.fillMaxSize().hudButtonFace(u, selected, solid = false, shadow = true)
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // Icons alone: a bigger icon and more room round it, so the tiles stay easy to see and tap without names.
            // With names, taller than they were (5u a side): about square, the user's call with the HP box look.
            Modifier.widthIn(min = if (label) u * 38 else 0.dp).padding(horizontal = u * if (label) 5 else 8, vertical = u * 8).alpha(if (blocked) 0.45f else 1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val icon = u * if (label) 20 else 24
            Box(Modifier.size(icon).alpha(if (off) 0.45f else 1f), contentAlignment = Alignment.Center) { QuickIcon(action, s, actions, icon) }
            if (label) {
                Spacer(Modifier.height(u))
                GbaText(quickLabel(action, actions), ink.text, ink.shadow, small, bold = gameBoldLabels())
            }
        }
        // WILD switched off: an OFF tag on its corner; icons alone have no room for one, so a red slash over the icon.
        if (off && label) {
            Box(Modifier.align(Alignment.TopEnd).padding(u).background(ink.accent, PixelRoundedShape(u * 2)).padding(horizontal = u * 2)) {
                GbaText(tr("OFF"), ink.onAccent, Color.Transparent, rememberGbaTextMetrics(0.6f))
            }
        }
        if (off && !label) PixelArt(SLASH_ICON, SLASH_COLORS, Modifier.size(u * 24))
    }
}

private val WEEKDAYS = listOf(tk("SUNDAY"), tk("MONDAY"), tk("TUESDAY"), tk("WEDNESDAY"), tk("THURSDAY"), tk("FRIDAY"), tk("SATURDAY"))
/** In one line: SUN is a game too, and MON half a Pokémon. */
private val WEEKDAYS_SHORT = tk("SUN MON TUE WED THU FRI SAT")

private fun clockTime(hour: Int, minute: Int) = "$hour:${minute.toString().padStart(2, '0')}"

/** The game's day and time on CLOCK's tile: "FRI 20:15". */
internal fun clockLabel(r: Gen2Clock.Reading): String {
    val day = tr(WEEKDAYS_SHORT).split(" ")[r.day]
    // ModernCase keeps a short form without a vowel in capitals: "Di" beside "FR".
    return (if (modernView) day.take(1) + day.drop(1).lowercase() else day) + " " + clockTime(r.hour, r.minute)
}

/** CLOCK's lists: what to change, then the weekdays or the hours, each saying how many days it moves the game on. */
@Composable
private fun ClockPicks(state: QuickMenuState, r: Gen2Clock.Reading, m: GbaTextMetrics) {
    val device = remember(r) { com.pokedaisy.app.companion.data.localNow() }
    fun ahead(pick: Gen2Clock.Pick) = when (val days = Gen2Clock.daysAhead(r, pick, device)) {
        0 -> ""
        1 -> tr("+1 day")
        else -> tr("+{0} days", days)
    }
    val page = state.clockPage
    // A list of its own each, or the next one starts where this one was scrolled to.
    androidx.compose.runtime.key(page) {
        when (page) {
            null -> PickList(
                clockLabel(r), listOf(tr("WEEKDAY"), tr("TIME OF DAY"), tr("SYSTEM TIME")), state, m,
                notes = listOf(tr(WEEKDAYS[r.day]), clockTime(r.hour, r.minute), ahead(Gen2Clock.Pick.Device)),
            )
            ClockPage.DAY -> PickList(tr("WEEKDAY"), page.picks.map { tr(WEEKDAYS[(it as Gen2Clock.Pick.Day).day]) }, state, m, notes = page.picks.map(::ahead))
            ClockPage.HOUR -> PickList(
                tr("TIME OF DAY"),
                page.picks.mapIndexed { i, p ->
                    val time = clockTime((p as Gen2Clock.Pick.Hour).hour, 0)
                    CLOCK_TIMES.getOrNull(i)?.let { tr(it.label) + " " + time } ?: time
                },
                state, m, notes = page.picks.map(::ahead),
            )
        }
    }
}

/** CLOCK: a clock face, K its rim, W the face, R the hands. */
internal val CLOCK_ICON = listOf(
    "...KKKKKK...",
    "..KWWWWWWK..",
    ".KWWWRWWWWK.",
    "KWWWWRWWWWWK",
    "KWWWWRWWWWWK",
    "KWWWWRWWWWWK",
    "KWWWWRRRRWWK",
    "KWWWWWWWWWWK",
    "KWWWWWWWWWWK",
    ".KWWWWWWWWK.",
    "..KWWWWWWK..",
    "...KKKKKK...",
)

internal val CLOCK_COLORS = mapOf('K' to Color(0xFF304878), 'W' to Color(0xFFF8F8F8), 'R' to Color(0xFFE05038))

/** A red slash with a dark edge, over an icon that's switched off. */
internal val SLASH_ICON = listOf(
    "..........KK",
    ".........KRK",
    "........KRK.",
    ".......KRK..",
    "......KRK...",
    ".....KRK....",
    "....KRK.....",
    "...KRK......",
    "..KRK.......",
    ".KRK........",
    "KRK.........",
    "KK..........",
)

private val SLASH_COLORS = mapOf('K' to Color(0xFF301010), 'R' to Color(0xFFE83838))

/** The game's own art where there is some (the bag's item icons, the Pokémon that would FLY), pixel art otherwise. */
@Composable
internal fun QuickIcon(action: QuickAction, s: SnapshotView, actions: QuickActions, size: Dp, tint: Color = ink.text) {
    // The game's item picture, else the menu's own drawing: the Game Boy games have none (their bag draws none), and a
    // game whose pictures weren't read left an empty tile.
    @Composable
    fun item(ids: List<Int>, art: List<String>, colors: Map<Char, Color>) {
        val drawing = @Composable { Box(Modifier.size(size), contentAlignment = Alignment.Center) { PixelArt(art, colors, Modifier.size(size * 0.8f)) } }
        if (s.game.isGameBoyGame) drawing()
        else ItemIcon(spriteAsset("items", KeyItems.firstIn(s.items, ids) ?: ids.first()), size, fallback = drawing)
    }
    when (action) {
        QuickAction.PC -> PixelArt(PC_ICON, PC_COLORS, Modifier.size(size * 0.8f))
        QuickAction.HEAL -> PixelArt(HEAL_ICON, HEAL_COLORS, Modifier.size(size * 0.8f))
        QuickAction.FLY -> {
            val flyer = s.party.firstOrNull { !it.isEgg && it.moves.any { mv -> mv.id == FLY_MOVE } } ?: s.party.firstOrNull()
            MonIcon(flyer, size * 1.2f)
        }
        // The wings: up (TAKE OFF) or down (LAND).
        QuickAction.FLIGHT -> PixelArt(if (actions.flying()) LAND_ICON else TAKE_OFF_ICON, WING_COLORS, Modifier.size(size * 0.8f))
        // The strongest one held.
        QuickAction.REPEL -> item(REPEL_KINDS.map { it.first }.reversed(), REPEL_ROW_ICON, REPEL_ROW_COLORS)
        QuickAction.BIKE -> item(KeyItems.BIKES, BIKE_ROW_ICON, BIKE_ROW_COLORS)
        QuickAction.ROD -> item(KeyItems.RODS, ROD_ROW_ICON, ROD_ROW_COLORS)
        QuickAction.WILD -> PixelArt(GRASS_ICON, GRASS_COLORS, Modifier.size(size * 0.8f))
        QuickAction.CLOCK -> PixelArt(CLOCK_ICON, CLOCK_COLORS, Modifier.size(size * 0.8f))
        QuickAction.FLASH -> PixelArt(FLASH_ICON, FLASH_COLORS, Modifier.size(size * 0.8f))
        QuickAction.SAVE_GAME -> PixelArt(SAVE_GAME_ICON, STATE_COLORS, Modifier.size(size * 0.8f))
        QuickAction.SAVE_STATE -> PixelArt(SAVE_STATE_ICON, STATE_COLORS, Modifier.size(size * 0.8f))
        QuickAction.LOAD_STATE -> PixelArt(LOAD_STATE_ICON, STATE_COLORS, Modifier.size(size * 0.8f))
        QuickAction.FF -> PixelIcon(FF_ICON, tint, Modifier.size(size * 0.8f))
        QuickAction.TURBO -> PixelIcon(TURBO_ICON, tint, Modifier.size(size * 0.8f))
        QuickAction.TOUCH_SCREEN -> PixelArt(TOUCH_ICON, TOUCH_COLORS, Modifier.size(size * 0.8f))
        QuickAction.COMPANION -> PixelIcon(COMPANION_ICON, tint, Modifier.size(size * 0.6f))
        QuickAction.HUD -> PixelArt(HUD_ICON, HUD_COLORS, Modifier.size(size * 0.8f))
        QuickAction.SOFT_RESET -> PixelIcon(SOFT_RESET_ICON, tint, Modifier.size(size * 0.8f))
        QuickAction.READ_ALOUD -> PixelIcon(READ_ALOUD_ICON, tint, Modifier.size(size * 0.8f))
        QuickAction.SAY_AGAIN -> PixelIcon(SAY_AGAIN_ICON, tint, Modifier.size(size * 0.8f))
    }
}

/**
 * SETTINGS > QUICK MENU's page, the same on both screens: what opens it ([binding], set in HOTKEYS), its STYLE and LABELS,
 * then each action.
 */
fun quickMenuRows(
    shown: Set<QuickAction>, binding: String, style: QuickMenuStyle, labels: Boolean,
    setShown: (Set<QuickAction>) -> Unit, setStyle: (QuickMenuStyle) -> Unit, setLabels: (Boolean) -> Unit, onHotkey: () -> Unit,
    available: Set<QuickAction> = QuickAction.entries.toSet(),
    /** A host's own NEW tag for an action's row, before the shared one (iOS: an action it has only just offered). */
    actionBadge: (QuickAction) -> String? = { null },
    /** The menu as it last came up on this device with [labels]; null = not opened yet. */
    room: com.pokedaisy.app.companion.QuickMenuRoom? = null,
): List<SettingRow> {
    fun onOff(b: Boolean) = if (b) tk("ON") else tk("OFF")
    // What the menu would show now, as far as SETTINGS knows: the game's own last time, else what's listed here.
    val offered = QuickAction.entries.filter { it in shown && it in (room?.offered ?: available) }
    val ring = com.pokedaisy.app.companion.ringActions(offered)
    // Too small a screen for this many tiles in a circle: the menu is a grid whatever STYLE says, so STYLE says so.
    val noRoom = room != null && !ringHasRoom(ring.size, room)
    val leftOut = if (style == QuickMenuStyle.RING && !noRoom && room != null) offered - ring.toSet() else emptyList()
    return listOf(
        SettingRow(tk("BUTTON"), binding.ifEmpty { tk("NONE") }, subtitle = "Press it for the menu; change it in HOTKEYS", opensPage = true) { onHotkey() },
        // Two values: a tap flips it.
        if (noRoom) SettingRow(tk("STYLE"), QuickMenuStyle.GRID.label, enabled = false, subtitle = "RING needs a bigger screen, or fewer actions", alwaysSubtitle = true) {}
        else SettingRow(tk("STYLE"), style.label) {
            setStyle(if (style == QuickMenuStyle.RING) QuickMenuStyle.GRID else QuickMenuStyle.RING)
        },
        SettingRow(tk("LABELS"), onOff(labels), subtitle = "Each action's name under its icon") { setLabels(!labels) },
        groupTitle(tk("SHOW")),
    ) + QuickAction.entries.filter { it in available }.map { a ->
        val badge = actionBadge(a) ?: when (a) {
            QuickAction.BIKE, QuickAction.ROD -> NewFeatures.badge(NewFeatures.REGISTERED_ITEMS)
            QuickAction.FLASH -> NewFeatures.badge(NewFeatures.QUICK_FLASH)
            QuickAction.CLOCK -> NewFeatures.badge(NewFeatures.QUICK_CLOCK)
            QuickAction.FLIGHT -> NewFeatures.badge(NewFeatures.FREE_FLIGHT)
            QuickAction.HEAL -> NewFeatures.badge(NewFeatures.POKEMON_CENTER)
            QuickAction.TOUCH_SCREEN -> NewFeatures.badge(NewFeatures.QUICK_TOUCH)
            QuickAction.TURBO -> NewFeatures.badge(NewFeatures.QUICK_TURBO)
            QuickAction.SOFT_RESET -> NewFeatures.badge(NewFeatures.QUICK_SOFT_RESET)
            QuickAction.READ_ALOUD, QuickAction.SAY_AGAIN -> NewFeatures.badge(NewFeatures.READ_ALOUD)
            QuickAction.HUD -> NewFeatures.badge(NewFeatures.QUICK_HUD)
            QuickAction.SAVE_GAME -> NewFeatures.badge(NewFeatures.QUICK_SAVE_GAME)
            else -> null
        }
        SettingRow(a.label, onOff(a in shown), labelBadge = badge, labelIcon = quickRowIcon(a), iconPixels = ROW_ICON_PIXELS,
            subtitle = if (a in leftOut) "Not on the ring: it holds 12. Turn another off to fit it" else null, alwaysSubtitle = true) {
            setShown(if (a in shown) shown - a else shown + a)
        }
    }
}

/** [action]'s icon on its SHOW row: the tile's own pixel art, a stand-in where the tile shows the game's (SettingIcons.kt);
 * the plain glyphs in the row's text colour. */
internal fun quickRowIcon(action: QuickAction): @Composable () -> Unit = {
    val fill = Modifier.fillMaxSize()
    val text = OptionColors.label
    when (action) {
        QuickAction.PC -> PixelArt(PC_ICON, PC_COLORS, fill)
        QuickAction.HEAL -> PixelArt(HEAL_ICON, HEAL_COLORS, fill)
        QuickAction.FLY -> PixelArt(FLY_ROW_ICON, FLY_ROW_COLORS, fill)
        QuickAction.FLIGHT -> PixelArt(TAKE_OFF_ICON, WING_COLORS, fill)
        QuickAction.REPEL -> PixelArt(REPEL_ROW_ICON, REPEL_ROW_COLORS, fill)
        QuickAction.BIKE -> PixelArt(BIKE_ROW_ICON, BIKE_ROW_COLORS, fill)
        QuickAction.ROD -> PixelArt(ROD_ROW_ICON, ROD_ROW_COLORS, fill)
        QuickAction.WILD -> PixelArt(GRASS_ICON, GRASS_COLORS, fill)
        QuickAction.CLOCK -> PixelArt(CLOCK_ICON, CLOCK_COLORS, fill)
        QuickAction.FLASH -> PixelArt(FLASH_ICON, FLASH_COLORS, fill)
        QuickAction.SAVE_GAME -> PixelArt(SAVE_GAME_ICON, STATE_COLORS, fill)
        QuickAction.SAVE_STATE -> PixelArt(SAVE_STATE_ICON, STATE_COLORS, fill)
        QuickAction.LOAD_STATE -> PixelArt(LOAD_STATE_ICON, STATE_COLORS, fill)
        QuickAction.FF -> PixelIcon(FF_ICON, text, fill)
        QuickAction.TURBO -> PixelIcon(TURBO_ICON, text, fill)
        QuickAction.TOUCH_SCREEN -> PixelArt(TOUCH_ICON, TOUCH_COLORS, fill)
        QuickAction.COMPANION -> PixelIcon(COMPANION_ICON, text, Modifier.fillMaxSize(0.75f))
        QuickAction.HUD -> PixelArt(HUD_ICON, HUD_COLORS, fill)
        QuickAction.SOFT_RESET -> PixelIcon(SOFT_RESET_ICON, text, fill)
        QuickAction.READ_ALOUD -> PixelIcon(READ_ALOUD_ICON, text, fill)
        QuickAction.SAY_AGAIN -> PixelIcon(SAY_AGAIN_ICON, text, fill)
    }
}

/** SETTINGS' row for the page. */
fun quickMenuBadge(): String? = NewFeatures.badge(NewFeatures.QUICK_MENU) ?: NewFeatures.badge(NewFeatures.QUICK_FLASH)
    ?: NewFeatures.badge(NewFeatures.FREE_FLIGHT) ?: NewFeatures.badge(NewFeatures.QUICK_TOUCH) ?: NewFeatures.badge(NewFeatures.QUICK_TURBO)
    ?: NewFeatures.badge(NewFeatures.REGISTERED_ITEMS) ?: NewFeatures.badge(NewFeatures.QUICK_SOFT_RESET) ?: NewFeatures.badge(NewFeatures.QUICK_HUD)
    ?: NewFeatures.badge(NewFeatures.QUICK_SAVE_GAME)
    ?: NewFeatures.badge(NewFeatures.QUICK_CLOCK)

/** MOVE_FLASH (the quick menu's FLASH tile, the party check). */
const val FLASH_MOVE = 148

/** FLASH: a burst of light, K outline, Y its glow, W the white middle. */
/** HEAL: a heart in the POKéMON CENTER's pink, a highlight on its left lobe. */
internal val HEAL_ICON = listOf(
    "............",
    "..KKK..KKK..",
    ".KHHPKKPPPK.",
    "KHWHPPPPPPPK",
    "KHHPPPPPPPPK",
    "KPPPPPPPPPPK",
    ".KPPPPPPPPK.",
    "..KPPPPPPK..",
    "...KPPPPK...",
    "....KPPK....",
    ".....KK.....",
    "............",
)

internal val HEAL_COLORS = mapOf(
    'K' to Color(0xFF602030), 'P' to Color(0xFFE8687C), 'H' to Color(0xFFF8A8B8), 'W' to Color(0xFFFFFFFF),
)

internal val FLASH_ICON = listOf(
    ".....KK.....",
    ".K...KK...K.",
    "..K.KYYK.K..",
    "...KYWWYK...",
    "..KYWWWWYK..",
    "KKYWWWWWWYKK",
    "KKYWWWWWWYKK",
    "..KYWWWWYK..",
    "...KYWWYK...",
    "..K.KYYK.K..",
    ".K...KK...K.",
    ".....KK.....",
)

/** FREE FLIGHT: a pair of wings, the arrow over them going up (TAKE OFF) or under them going down (LAND). */
internal val TAKE_OFF_ICON = listOf(
    ".....GG.....",
    "....GGGG....",
    "...G.GG.G...",
    ".....GG.....",
    "K....KK....K",
    "KB..KBBK..BK",
    "KBBKBBBBKBBK",
    "KBWBBBBBBWBK",
    ".KBWBBBBWBK.",
    "..KBBKKBBK..",
    "...KK..KK...",
    "............",
)

internal val LAND_ICON = listOf(
    "K....KK....K",
    "KB..KBBK..BK",
    "KBBKBBBBKBBK",
    "KBWBBBBBBWBK",
    ".KBWBBBBWBK.",
    "..KBBKKBBK..",
    "...KK..KK...",
    "............",
    ".....GG.....",
    "...G.GG.G...",
    "....GGGG....",
    ".....GG.....",
)

private val WING_COLORS = mapOf('K' to Color(0xFF202850), 'B' to Color(0xFF5068C8), 'W' to Color(0xFFB8C8F8), 'G' to Color(0xFF58C858))

private val FLASH_COLORS = mapOf('K' to Color(0xFF584818), 'Y' to Color(0xFFF8D030), 'W' to Color(0xFFFFFFF0))

/** SAVE GAME: a whole disk, its metal shutter over the label. */
internal val SAVE_GAME_ICON = listOf(
    "KKKKKKKKKKK.",
    "KDDLLLLLDDKK",
    "KDDLLLKLDDDK",
    "KDDLLLKLDDDK",
    "KDDLLLLLDDDK",
    "KDDDDDDDDDDK",
    "KDAAAAAAAADK",
    "KDALLLLLLADK",
    "KDALLLLLLADK",
    "KDALLLLLLADK",
    "KDAAAAAAAADK",
    "KKKKKKKKKKKK",
)

/** A disk with an arrow into it: K outline, D the disk, L its label, A the arrow. */
internal val SAVE_STATE_ICON = listOf(
    "....AAAA....",
    "....AAAA....",
    "..AAAAAAAA..",
    "...AAAAAA...",
    "....AAAA....",
    ".....AA.....",
    "KKKKKKKKKKKK",
    "KDDLLLLLLDDK",
    "KDDLLLLLLDDK",
    "KDDDDDDDDDDK",
    "KDDDDDDDDDDK",
    "KKKKKKKKKKKK",
)

/** The disk with an arrow out of it. */
internal val LOAD_STATE_ICON = listOf(
    ".....AA.....",
    "....AAAA....",
    "...AAAAAA...",
    "..AAAAAAAA..",
    "....AAAA....",
    "....AAAA....",
    "KKKKKKKKKKKK",
    "KDDLLLLLLDDK",
    "KDDLLLLLLDDK",
    "KDDDDDDDDDDK",
    "KDDDDDDDDDDK",
    "KKKKKKKKKKKK",
)

private val STATE_COLORS = mapOf(
    'K' to Color(0xFF202838), 'D' to Color(0xFF4870C0), 'L' to Color(0xFFE8ECF4), 'A' to Color(0xFFF8C030),
)

/** HUD: the game's screen with an HP box and a bar over it. */
internal val HUD_ICON = listOf(
    "KKKKKKKKKKKK",
    "KWWWWWBBBBBK",
    "KWGGGWBBBBBK",
    "KWWWWWBBBBBK",
    "KBBBBBBBBBBK",
    "KBBBBBBBBBBK",
    "KBBBBBBBBBBK",
    "KBBBBBBWWWWK",
    "KBBBBBBWYYWK",
    "KKKKKKKKKKKK",
)

private val HUD_COLORS = mapOf(
    'K' to Color(0xFF202838), 'B' to Color(0xFF5890E0), 'W' to Color(0xFFF0F4F8), 'G' to Color(0xFF40B860), 'Y' to Color(0xFFF8B830),
)

/** An arrow round in a circle: SOFT RESET. */
internal val SOFT_RESET_ICON = listOf(
    "............",
    "....1111.1..",
    "..11....111.",
    ".1......111.",
    ".1.....1111.",
    "1...........",
    "1...........",
    ".1........1.",
    ".1........1.",
    "..11....11..",
    "....1111....",
    "............",
)

/** A loudspeaker and its waves: READ ALOUD. */
internal val READ_ALOUD_ICON = listOf(
    "............",
    "....1.....1.",
    "...11..1...1",
    ".1111...1..1",
    ".1111...1..1",
    ".1111...1..1",
    ".1111...1..1",
    ".1111...1..1",
    "...11..1...1",
    "....1.....1.",
    "............",
    "............",
)

/** A speech bubble with an arrow back in it: SAY AGAIN. */
internal val SAY_AGAIN_ICON = listOf(
    ".1111111111.",
    "1..........1",
    "1...1......1",
    "1..11......1",
    "1.1111111..1",
    "1..11....1.1",
    "1...1....1.1",
    "1......11..1",
    "1..........1",
    ".111..11111.",
    "...1.1......",
    "...11.......",
)

/** An A with speed lines: TURBO A. */
internal val TURBO_ICON = listOf(
    "............",
    "......1111..",
    ".....11..11.",
    "111..11..11.",
    ".....11..11.",
    "1111.111111.",
    ".....11..11.",
    "111..11..11.",
    ".....11..11.",
    ".....11..11.",
    "............",
    "............",
)

/** Two arrows pointing right: fast forward. */
internal val FF_ICON = listOf(
    "1.....1.....",
    "11....11....",
    "111...111...",
    "1111..1111..",
    "11111.11111.",
    "111111111111",
    "11111.11111.",
    "1111..1111..",
    "111...111...",
    "11....11....",
    "1.....1.....",
)

// ---- HEAL's healed animation ----------------------------------------------------------------------

/** The party as it was before HEAL ran ([before], eggs left out), shown healing by [HealedAnimation]; [id] tells two heals apart. */
class HealShow(val before: List<MonView>, val id: Long = nextHealId++)

/** Each HEAL's own id (the UI thread's): a second heal while one plays starts its own animation. */
private var nextHealId = 0L

/**
 * HEAL done, over the game (the HUD's view): a window in the middle with the party's icons, each one's HP bar filling to
 * full in turn (its status gone once full) with a sparkle and a hop, then "Your POKéMON are fully healed."; it fades away
 * by itself after [HEAL_TOTAL_MS]. A tap closes it early. The game keeps running under it.
 */
@Composable
fun HealedAnimation(
    show: HealShow?, look: FieldHudLook,
    /** One moment of it, held (screenshot tests, which don't run the clock). */
    frozenAtMs: Int? = null,
    onDone: () -> Unit,
) {
    if (show == null) return
    val party = show.before.filter { !it.isEgg }
    val time = remember(show.id) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(show.id) {
        if (frozenAtMs != null) return@LaunchedEffect
        time.animateTo(HEAL_TOTAL_MS.toFloat(), androidx.compose.animation.core.tween(HEAL_TOTAL_MS, easing = androidx.compose.animation.core.LinearEasing))
        onDone()
    }
    val ms = frozenAtMs?.toFloat() ?: time.value
    // In over the first 180 ms, out over the last 300.
    val alpha = minOf(ms / 180f, (HEAL_TOTAL_MS - ms) / 300f).coerceIn(0f, 1f)
    fun fillOf(i: Int) = ((ms - HEAL_FILL_START_MS - i * HEAL_STAGGER_MS) / HEAL_FILL_MS).coerceIn(0f, 1f)
    // A sparkle and a hop, from the moment a bar is full.
    fun sinceFull(i: Int) = ms - (HEAL_FILL_START_MS + i * HEAL_STAGGER_MS + HEAL_FILL_MS)
    val allFull = HEAL_FILL_START_MS + (party.size - 1).coerceAtLeast(0) * HEAL_STAGGER_MS + HEAL_FILL_MS
    val m = rememberGbaTextMetrics(1f)
    val u = m.u
    CompositionLocalProvider(LocalHudLook provides look.resolved()) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.pointerInput(show.id) { detectTapGestures { onDone() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.hudPanel(u).padding(horizontal = u * 10, vertical = u * 8),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(u * 6),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    HealPartyRow(
                        party, u,
                        // A hop of 3 GBA pixels up and down, whole pixels.
                        lift = { i -> sinceFull(i).let { t -> if (t in 0f..HEAL_HOP_MS) (kotlin.math.sin(t / HEAL_HOP_MS * PI) * 3).roundToInt().toFloat() else 0f } },
                    ) { i, mon ->
                        val f = fillOf(i)
                        val hp = (mon.hp + (mon.maxHp - mon.hp) * f).roundToInt()
                        hp to (if (f >= 1f) "" else mon.status)
                    }
                    // The sparkles, over the row: each icon's own burst, drawn in whole GBA pixels.
                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                        val px = u.toPx()
                        val cell = 24 * px + 4 * px
                        party.indices.forEach { i ->
                            val t = sinceFull(i) / HEAL_SPARKLE_MS
                            if (t !in 0f..1f) return@forEach
                            val cx = i * cell + 12 * px
                            val cy = 12 * px
                            // Four stars on the diagonals, flying out from the icon's edge; their arms grow, then fade.
                            val r = 11 + 9 * t
                            val arm = if (t < 0.4f) 1 + (t / 0.4f * 2).toInt() else 3
                            val a = if (t < 0.6f) 1f else 1f - (t - 0.6f) / 0.4f
                            for (k in 0 until 4) {
                                val ang = k * PI / 2 + PI / 4
                                val sx = ((cx / px) + r * kotlin.math.cos(ang)).roundToInt() * px
                                val sy = ((cy / px) + r * kotlin.math.sin(ang)).roundToInt() * px
                                val c = if (k % 2 == 0) Color(0xFFFFFFFF) else Color(0xFFFFE070)
                                val one = androidx.compose.ui.geometry.Size(px, px)
                                drawRect(c.copy(alpha = a), Offset(sx, sy), one)
                                for (d in 1..arm) {
                                    // Arms thin out toward their tips.
                                    val ca = c.copy(alpha = a * if (d == arm && arm > 1) 0.55f else 1f)
                                    drawRect(ca, Offset(sx + d * px, sy), one)
                                    drawRect(ca, Offset(sx - d * px, sy), one)
                                    drawRect(ca, Offset(sx, sy + d * px), one)
                                    drawRect(ca, Offset(sx, sy - d * px), one)
                                }
                            }
                        }
                    }
                }
                val textAlpha = ((ms - allFull) / 250f).coerceIn(0f, 1f)
                GbaText(tr("Your POKéMON are fully healed."), ink.text, ink.shadow, m, modifier = Modifier.alpha(textAlpha))
            }
        }
    }
}

private const val HEAL_TOTAL_MS = 2900
private const val HEAL_FILL_START_MS = 250f
private const val HEAL_STAGGER_MS = 150f
private const val HEAL_FILL_MS = 420f
private const val HEAL_HOP_MS = 220f
private const val HEAL_SPARKLE_MS = 380f
