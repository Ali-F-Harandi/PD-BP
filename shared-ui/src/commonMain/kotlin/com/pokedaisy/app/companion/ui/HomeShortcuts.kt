package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.HomeTab
import com.pokedaisy.app.companion.QuickAction
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A HOME shortcut's name: a QUICK MENU action's, or the tab's as the running game calls it. */
internal fun shortcutName(id: String): String = HomeTab.actionOf(id)?.let { tr(it.label) } ?: companionTabLabel(id)

/** VIEW MODERN's drawing of an action, beside the tabs' glyphs; null = the game's own picture (its item, the Pokémon that flies). */
private fun actionGlyph(action: QuickAction, flying: Boolean = false): ModernGlyph? = when (action) {
    QuickAction.PC -> ModernGlyph.PC
    QuickAction.HEAL -> ModernGlyph.HEAL
    QuickAction.FLIGHT -> if (flying) ModernGlyph.LAND else ModernGlyph.TAKE_OFF
    QuickAction.FLASH -> ModernGlyph.FLASH
    QuickAction.WILD -> ModernGlyph.GRASS
    QuickAction.SAVE_GAME -> ModernGlyph.GAME_SAVE
    QuickAction.CLOCK -> ModernGlyph.GAME_CLOCK
    QuickAction.SAVE_STATE -> ModernGlyph.STATE_SAVE
    QuickAction.LOAD_STATE -> ModernGlyph.STATE_LOAD
    QuickAction.FF -> ModernGlyph.FAST
    QuickAction.TURBO -> ModernGlyph.TURBO
    QuickAction.TOUCH_SCREEN -> ModernGlyph.TOUCH
    QuickAction.COMPANION -> ModernGlyph.COMPANION
    QuickAction.HUD -> ModernGlyph.HUD
    QuickAction.SOFT_RESET -> ModernGlyph.RESET
    QuickAction.READ_ALOUD -> ModernGlyph.VOICE
    QuickAction.SAY_AGAIN -> ModernGlyph.SAY_AGAIN
    QuickAction.FLY, QuickAction.REPEL, QuickAction.BIKE, QuickAction.ROD -> null
}

/** A HOME shortcut's icon on a settings row or in CUSTOMIZE's lists: the action's or the tab's. */
@Composable
internal fun ShortcutIcon(id: String, modifier: Modifier) {
    val action = HomeTab.actionOf(id)
    val glyph = if (modernView) action?.let { actionGlyph(it) } else null
    when {
        glyph != null -> ModernColorIcon(glyph, modifier)
        action != null -> Box(modifier) { quickRowIcon(action)() }
        modernView -> ModernGlyph.forTab(id)?.let { ModernColorIcon(it, modifier) }
        else -> TabIcons.forTab(id)?.let { PixelArt(it.bitmap, it.palette, modifier) }
    }
}

/** These are for the game's screen: on one screen the companion's window gets out of their way. */
private val ON_THE_GAME = setOf(
    QuickAction.HEAL, QuickAction.FLIGHT, QuickAction.FLASH, QuickAction.BIKE, QuickAction.ROD, QuickAction.LOAD_STATE,
    QuickAction.TOUCH_SCREEN, QuickAction.COMPANION, QuickAction.SOFT_RESET,
)

/**
 * HOME's QUICK MENU actions: the menu's own ([QuickActions.on]), each run by itself ([QuickMenuState.start]) with its list
 * or question over the companion ([HomeActionAsk]) and what it has to say in a notice there.
 */
internal class HomeActions(quick: QuickActions) {
    val menu = QuickMenuState(single = true)
    var notice by mutableStateOf<ItemNotice?>(null)

    /** Up with every action run, so the tiles read their ON / OFF again. */
    var runs by mutableIntStateOf(0)
        private set
    val quick: QuickActions = quick.on(menu) { say(it) }

    init {
        val run = menu.onRun
        menu.onRun = { a ->
            // The companion opening itself: from in here it closes.
            if (a != QuickAction.COMPANION) run(a)
            if (a in ON_THE_GAME) this.quick.toGame()
            runs++
        }
        val set = menu.onClock
        menu.onClock = { pick -> set(pick); runs++ }
    }

    /** The game's own day and time, on CLOCK's tile ([readClock]); null: not read yet, or no save loaded. */
    var clock by mutableStateOf<com.pokedaisy.app.companion.data.Gen2Clock.Reading?>(null)
        private set

    fun readClock() = quick.readClock { clock = it }

    fun say(text: String) { notice = ItemNotice(0, text, ok = false) }

    /** Whether FLASH would light this place up, as [readDark] last found it (null: not read yet, or it can't be told). */
    private var dark by mutableStateOf<Boolean?>(null)

    /** Off the UI thread: it reads the game's memory, which waits for the frame being made (the QUICK MENU's was an ANR). */
    suspend fun readDark() { dark = withContext(Dispatchers.Default) { quick.flashDark() } }

    fun blocked(action: QuickAction, s: SnapshotView): String? =
        quickBlocked(action, s, quick.repelSteps(), if (action == QuickAction.FLASH) dark else null, quick.flying())

    /** A tap on [action]'s tile: it runs, or says why it can't now. */
    fun tap(action: QuickAction, s: SnapshotView) {
        val why = blocked(action, s)
        if (why != null) say(why) else menu.start(action, repelKindsIn(s))
    }
}

/** What one of HOME's actions asks (where to FLY, which REPEL, heal everyone?), over the whole tab, and its notices. */
@Composable
internal fun HomeActionAsk(a: HomeActions, snapshot: SnapshotView) {
    val m = rememberGbaTextMetrics()
    val u = m.u
    if (a.menu.open && a.menu.listing) {
        // The D-pad and A are the list's while it's up.
        CompanionKeyHandler { key, _ -> a.menu.key(key) }
        OptionOverlay(onDismiss = { a.menu.close() }) {
            CompositionLocalProvider(LocalHudLook provides com.pokedaisy.app.companion.FieldHudLook.WINDOW) {
                Column(
                    Modifier.hudPanel(u).padding(u * 8), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 5),
                ) { QuickAsk(a.menu, snapshot, m) }
            }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ItemNoticeHost(a.notice, m, Modifier.padding(top = 12.dp)) { a.notice = null }
    }
}

private data class ShortcutPoll(
    /** The tiles [labels] was read for: a poll of another list is never indexed by this one's tiles. */
    val ids: List<String>,
    val wild: Boolean,
    val ff: Boolean?,
    val turbo: Boolean?,
    val hud: Boolean,
    val flying: Boolean,
    val labels: List<String>,
)

/** The shortcuts' tiles, side by side: [ids] as many as [layout] has room for. [actions] null = CUSTOMIZE's preview: an
 * action's tile is drawn and does nothing. */
@Composable
internal fun HomeShortcuts(
    ids: List<String>, layout: HomeLayouts.HomeLayout, snapshot: SnapshotView, actions: HomeActions?, small: GbaTextMetrics, modifier: Modifier,
    onOpenTab: (String) -> Unit,
) {
    val u = small.u
    val shownIds = remember(ids, layout.shortcutCount) { ids.take(layout.shortcutCount) }
    val quick = actions?.quick ?: NoActions
    // The switches (WILD, FF, TURBO A) can be flipped elsewhere too (a hotkey, SETTINGS), and an action may take a frame
    // or two: read again a moment after a tap, and once a second. The read is published only when it changed, so a
    // quiet second recomposes nothing; a new list of tiles is read at once, never shown with the last list's reading.
    fun readPoll(shown: List<String>) = ShortcutPoll(
        ids = shown,
        wild = quick.wildEncounters() != 0,
        ff = quick.fastForward(),
        turbo = quick.turbo(),
        hud = quick.hudShown(),
        flying = quick.flying(),
        labels = shown.map { id -> HomeTab.actionOf(id)?.let { quickLabel(it, quick) } ?: "" },
    )
    val polled by produceState<ShortcutPoll?>(null, shownIds, quick, actions?.runs) {
        value = readPoll(shownIds)
        delay(150)
        while (true) {
            value = readPoll(shownIds)
            delay(1000)
        }
    }
    val poll = polled?.takeIf { it.ids == shownIds } ?: readPoll(shownIds)
    if (actions != null && shownIds.any { HomeTab.actionOf(it) == QuickAction.FLASH }) LaunchedEffect(actions, actions.runs) {
        while (true) { actions.readDark(); delay(1000) }
    }
    if (actions != null && shownIds.any { HomeTab.actionOf(it) == QuickAction.CLOCK }) LaunchedEffect(actions, actions.runs) {
        while (true) { actions.readClock(); delay(2000) }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(u * HomeLayouts.GAP)) {
        for ((idx, id) in shownIds.withIndex()) {
            val tile = Modifier.width(u * layout.shortcutTileW).fillMaxSize().testTag("home-$id")
            val action = HomeTab.actionOf(id)
            if (action == null) {
                HomeTile(companionTabLabel(id), layout.shortcutLabels, small, tile, icon = { ShortcutIcon(id, Modifier.size(it)) }) { onOpenTab(id) }
                continue
            }
            val on = when (action) {
                QuickAction.WILD -> poll.wild
                QuickAction.FF -> poll.ff
                QuickAction.TURBO -> poll.turbo
                QuickAction.HUD -> poll.hud
                QuickAction.READ_ALOUD -> quick.readingAloud()
                else -> null
            }
            HomeTile(
                actions?.clock?.takeIf { action == QuickAction.CLOCK }?.let(::clockLabel) ?: poll.labels[idx], layout.shortcutLabels, small, tile, switch = on, switchWord = layout.shortcutTileW >= SWITCH_WORD_W, dimmed = actions?.blocked(action, snapshot) != null,
                icon = { size ->
                    val glyph = if (modernView) actionGlyph(action, poll.flying) else null
                    if (glyph != null) ModernColorIcon(glyph, Modifier.size(size))
                    // (The menu draws its 16 x 16 pictures at 0.8 of their place: here a GBA pixel each, like the tabs'.)
                    else Box(Modifier.size(size).wrapContentSize(unbounded = true), contentAlignment = Alignment.Center) {
                        QuickIcon(action, snapshot, quick, size * 1.25f, tileText())
                    }
                },
            ) { actions?.tap(action, snapshot) }
        }
    }
}

/** EDIT, at the strip's end: SETTINGS > HOME TAB. */
@Composable
internal fun HomeEditTile(label: Boolean, small: GbaTextMetrics, modifier: Modifier, onEdit: () -> Unit) {
    HomeTile(
        tr("EDIT"), label, small, modifier.testTag("home-edit"),
        icon = { if (modernView) ModernIcon(ModernGlyph.PENCIL, tileText(), Modifier.size(it)) else PixelArt(PENCIL_ICON, PENCIL_COLORS, Modifier.size(it)) },
        onClick = onEdit,
    )
}

private object NoActions : QuickActions {
    override fun offered(action: QuickAction) = true
    override fun run(action: QuickAction) {}
    override fun fastForward() = false
}

@Composable
private fun tileText(): Color = if (modernButtons) ModernButtons.text else OptionColors.label

/**
 * One tile of the strip: its icon over its name ([label] false: the icon alone), a key to press. [switch]: it's a switch,
 * on or off now (a tag in its corner, a dot without names or [switchWord]). [dimmed]: it can't run now.
 */
@Composable
private fun HomeTile(
    name: String, label: Boolean, m: GbaTextMetrics, modifier: Modifier, switch: Boolean? = null, switchWord: Boolean = true, dimmed: Boolean = false,
    icon: @Composable (Dp) -> Unit, onClick: () -> Unit,
) {
    val u = m.u
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val says = if (switch == null) name else "$name ${tr(if (switch) "ON" else "OFF")}"
    val corner = 12.dp
    Box(
        modifier
            .gbaFocusRing(focused, if (modernButtons) androidx.compose.foundation.shape.RoundedCornerShape(corner) else PixelRoundedShape(u * 3))
            .drawBehind {
                if (modernButtons) { modernButton(null, corner = corner); return@drawBehind }
                val px = u.toPx()
                val fill = if (focused) OptionColors.tabSelectedFill else lerp(OptionColors.tabIdleFill, OptionColors.titleFill, 0.9f)
                drawLayeredBox(OptionColors.chipLayers.inPx(px), fill, radius = 3 * px, twoTone = true, low = if (cutBoxes) null else lerp(fill, twoToneLow(fill), 0.5f))
            }
            .soundClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = says },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = u * 4).padding(bottom = if (modernButtons) ModernButtons.lift else 0.dp).alpha(if (dimmed) 0.45f else 1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // A little to the left of the word in the corner, which would touch it.
            Box(if (switch != null && label && switchWord) Modifier.offset(x = -u * 5) else Modifier) { icon(u * HomeLayouts.TILE_ICON) }
            if (label) {
                Spacer(Modifier.height(u))
                GbaText(name, tileText(), if (modernButtons) Color.Transparent else OptionColors.labelShadow, m, bold = gameBoldLabels() || modernView, modifier = Modifier.narrowToFit(m))
            }
        }
        if (switch != null) SwitchTag(switch, label && switchWord, u, Modifier.align(Alignment.TopEnd))
    }
}

/** A tile this wide has room for ON / OFF beside its icon. */
private const val SWITCH_WORD_W = 60f

/** ON (green) / OFF (grey) in a tile's corner; a dot where the tiles have no names, or no room for the word. */
@Composable
private fun SwitchTag(on: Boolean, text: Boolean, u: Dp, modifier: Modifier) {
    val color = if (on) Color(0xFF2E9E50) else Color(0xFF7A8290)
    if (!text) {
        Box(modifier.padding(u * if (modernButtons) 5 else 4).size(u * 5).drawBehind { drawPixelRoundRect(color, radius = size.height / 2f, step = u.toPx()) })
        return
    }
    val m = rememberGbaTextMetrics(0.6f)
    Box(
        modifier.padding(u * if (modernButtons) 5 else 4).widthIn(min = u * 14)
            .drawBehind { drawPixelRoundRect(color, radius = if (modernView) size.height / 2f else 2 * u.toPx(), step = u.toPx()) }
            .padding(horizontal = u * 2),
        contentAlignment = Alignment.Center,
    ) { GbaText(tr(if (on) "ON" else "OFF"), Color.White, Color.Transparent, m, bold = modernView) }
}

internal val PENCIL_ICON = listOf(
    "...........KK...",
    "..........KRRK..",
    ".........KSRRRK.",
    "........KYSSRRK.",
    ".......KYYYSSK..",
    "......KYYOYYK...",
    ".....KYYOYYK....",
    "....KYYOYYK.....",
    "...KYYOYYK......",
    "..KYYOYYK.......",
    "..KWOYYK........",
    ".KWWWYK.........",
    ".KWWWK..........",
    ".KKKK...........",
    "................",
    "................",
)

private val PENCIL_COLORS = mapOf(
    'K' to Color(0xFF383840), 'R' to Color(0xFFF08090), 'S' to Color(0xFFC8D0D8), 'Y' to Color(0xFFF8D048), 'O' to Color(0xFFE09828), 'W' to Color(0xFFF8E0B8),
)
