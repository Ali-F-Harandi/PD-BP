package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.coop.CoopState
import com.pokedaisy.app.companion.coop.speed.CoopSpeedActions
import com.pokedaisy.app.companion.coop.speed.CoopSpeedUi
import com.pokedaisy.app.companion.coop.speed.CoopSpeedWire
import com.pokedaisy.app.companion.coop.speed.SpeedNotice
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/*
 * FAST FORWARD TOGETHER on screen: the requester's pick-list, the partner's YES / NO and the requester's waiting line. Like
 * PLAY TOGETHER ONLY's proposal, they take their state and actions as arguments (the running game's CoopSpeed feeds them):
 * on the companion with two screens, over the game on one. The notices are the caller's (a line on the companion, a HUD line
 * over the game).
 */

/** The partner the co-op prompts name: the link's, while it has one (connecting / connected / dropped). */
fun coopPartnerName(st: CoopState): String = when (st) {
    is CoopState.Connected -> st.partner.name
    is CoopState.Connecting -> st.partner.name
    is CoopState.Disconnected -> st.partner.name
    else -> ""
}

/** A shared speed (x100) as the pick-list shows it: 150 = "1.5x", 200 = "2x". */
fun coopSpeedLabel(x100: Int): String {
    val frac = x100 % 100
    val tail = if (frac == 0) "" else "." + frac.toString().padStart(2, '0').trimEnd('0')
    return "${x100 / 100}${tail}x"
}

/** The pick-list's rows (x100): STOP (100) first while a shared speed is on, then every speed faster than 1x. */
fun coopSpeedRows(shared: Int): List<Int> =
    (if (shared > 100) listOf(100) else emptyList()) + CoopSpeedWire.SPEEDS.filter { it > 100 }

fun coopSpeedRowLabel(x100: Int): String = if (x100 <= 100) tk("STOP") else coopSpeedLabel(x100)

/** The partner's question: a speed, or going back to 1x. */
fun coopSpeedAskText(speed: Int, partnerName: String): String =
    if (speed <= 100) tr("{0} WANTS TO STOP FAST FORWARD", partnerName) else tr("{0} WANTS {1} SPEED", partnerName, coopSpeedLabel(speed))

fun coopSpeedWaitText(partnerName: String): String = tr("WAITING FOR {0}...", partnerName)

/** Why our request came to nothing, in a line. */
fun speedNoticeText(n: SpeedNotice, partnerName: String): String = when (n) {
    SpeedNotice.DECLINED -> tr("{0} SAID NO.", partnerName)
    SpeedNotice.NO_ANSWER -> tr("{0} DIDN'T ANSWER.", partnerName)
}

/**
 * The game's buttons on the prompts over the game (one screen: the game view keeps the focus, so no Compose focus there).
 * [cursor] is the white row: the pick-list's row (its rows' count = CANCEL), or the ask's button (0 = NO, 1 = YES). UI thread.
 */
class CoopSpeedKeys {
    var cursor by mutableIntStateOf(0)
        private set
    private var mode = Mode.NONE

    /**
     * A prompt starts taking the buttons (none was up): the caller lets go of the game's held keys there, or a key held as
     * it opened would stay held for the game (its release is the prompt's now).
     */
    var onTakeKeys: () -> Unit = {}

    private enum class Mode { NONE, PICK, ASK }

    private fun modeOf(ui: CoopSpeedUi) = when {
        ui.asked != null -> Mode.ASK
        ui.picking -> Mode.PICK
        else -> Mode.NONE
    }

    /** A prompt that takes the buttons is up. */
    fun takesKeys(ui: CoopSpeedUi): Boolean = modeOf(ui) != Mode.NONE

    /** The cursor's start when a prompt opens: the shared speed's row on the pick-list, YES on the ask (like the join prompt's JOIN). */
    fun sync(ui: CoopSpeedUi) {
        val m = modeOf(ui)
        if (m == mode) return
        val was = mode
        mode = m
        if (was == Mode.NONE) onTakeKeys()
        cursor = when (m) {
            Mode.PICK -> coopSpeedRows(ui.shared).indexOf(ui.shared).coerceAtLeast(0)
            Mode.ASK -> 1
            Mode.NONE -> 0
        }
    }

    /** A game button while [takesKeys]: true = it was the prompt's (every button is, so none reaches the game). */
    fun key(ui: CoopSpeedUi, k: MenuKey, actions: CoopSpeedActions): Boolean {
        sync(ui)
        when (mode) {
            Mode.NONE -> return false
            Mode.ASK -> when (k) {
                MenuKey.UP, MenuKey.DOWN, MenuKey.LEFT, MenuKey.RIGHT -> cursor = 1 - cursor
                MenuKey.A -> if (cursor == 1) actions.accept() else actions.decline()
                MenuKey.B -> actions.decline()
                else -> {}
            }
            Mode.PICK -> {
                val rows = coopSpeedRows(ui.shared)
                val n = rows.size + 1
                when (k) {
                    MenuKey.UP -> cursor = (cursor - 1 + n) % n
                    MenuKey.DOWN -> cursor = (cursor + 1) % n
                    MenuKey.A -> rows.getOrNull(cursor)?.let(actions::request) ?: actions.closePicker()
                    MenuKey.B -> actions.closePicker()
                    else -> {}
                }
            }
        }
        return true
    }
}

/**
 * The prompts: the pick-list while [CoopSpeedUi.picking], the partner's ask (YES / NO) while [CoopSpeedUi.asked], else the
 * waiting line while our request waits. [keys]: the game's buttons steer them (over the game); null = touch and focus only.
 * BACK or a tap outside closes the pick-list, and says NO to the ask (it would run out in a few seconds anyway).
 * [lineAt]: where the waiting line sits (the companion: the top, clear of its tab bar; over the game: the bottom).
 */
@Composable
fun CoopSpeedPrompts(
    ui: CoopSpeedUi, partnerName: String, actions: CoopSpeedActions, keys: CoopSpeedKeys? = null,
    lineAt: Alignment = Alignment.BottomCenter,
) {
    val m = rememberGbaTextMetrics()
    val asked = ui.asked
    val waiting = ui.waitingFor
    when {
        asked != null -> OptionConfirm(
            title = tk("FAST FORWARD TOGETHER"),
            message = coopSpeedAskText(asked, partnerName),
            confirmLabel = tk("YES"),
            m = m,
            onConfirm = actions::accept,
            onDismiss = actions::decline,
            cancelLabel = tk("NO"),
            cursorConfirm = keys?.let { it.cursor == 1 },
        )
        ui.picking -> OptionSelector(
            title = tk("FAST FORWARD TOGETHER"),
            options = coopSpeedRows(ui.shared),
            selected = ui.shared,
            label = ::coopSpeedRowLabel,
            m = m,
            onPick = actions::request,
            onDismiss = actions::closePicker,
            cursor = keys?.cursor,
        )
        // The speed as it is ("3x"), STOP in the player's language: only STOP is a key.
        waiting != null -> CoopSpeedLine(coopSpeedWaitText(partnerName), coopSpeedRowLabel(waiting).let { if (waiting <= 100) tr(it) else it }, lineAt)
    }
}

/**
 * A small window that takes no touches (the game or the tab under it stays usable): the waiting line with the speed asked
 * for, or a notice alone. At the bottom ([at]) or the top, a few pixels in. [text] and [value] are drawn as given (the
 * caller translates).
 */
@Composable
fun CoopSpeedLine(text: String, value: String? = null, at: Alignment = Alignment.BottomCenter) {
    val m = rememberGbaTextMetrics()
    Box(Modifier.fillMaxSize().padding(vertical = m.u * 8), contentAlignment = at) {
        OptionListWindow(m, Modifier.widthIn(max = 480.dp)) {
            Column(Modifier.padding(horizontal = m.u * 8, vertical = m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 2)) {
                GbaText(text, OptionColors.label, OptionColors.labelShadow, m, maxLines = 2)
                value?.let { GbaText(it, OptionColors.value, OptionColors.valueShadow, m, maxLines = 1) }
            }
        }
    }
}

/**
 * FAST FORWARD TOGETHER over the game, the same on every host: [promptsHere] (one screen) draws the pick-list, the partner's
 * YES / NO and our waiting line here (the game's buttons steer them through [keys]), and a NO / no answer is a [showNotice] line;
 * otherwise the companion shows them and the partner's ask is a [showNotice] line on the game. [onAsked]: the partner's ask came
 * up here (a host closes whatever would cover it: it runs out).
 */
@Composable
fun CoopSpeedOverlay(
    speed: com.pokedaisy.app.companion.coop.speed.CoopSpeed, partnerName: String, keys: CoopSpeedKeys, promptsHere: Boolean,
    showNotice: (String) -> Unit, onAsked: () -> Unit = {},
) {
    val ui by speed.ui.collectAsState()
    LaunchedEffect(ui.picking, ui.asked) { keys.sync(ui) }
    if (promptsHere) CoopSpeedPrompts(ui, partnerName, speed, keys)
    LaunchedEffect(ui.asked) {
        val asked = ui.asked ?: return@LaunchedEffect
        if (promptsHere) onAsked() else showNotice(coopSpeedAskText(asked, partnerName))
    }
    LaunchedEffect(ui.notice) {
        val n = ui.notice ?: return@LaunchedEffect
        if (!promptsHere) return@LaunchedEffect   // the companion shows it and clears it
        showNotice(speedNoticeText(n, partnerName))
        speed.clearNotice()
    }
}
