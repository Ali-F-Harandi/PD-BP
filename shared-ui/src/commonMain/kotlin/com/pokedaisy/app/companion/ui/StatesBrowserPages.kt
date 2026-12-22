package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.pokedaisy.app.GameInfoDetails
import com.pokedaisy.app.companion.SharedStatesBrowser
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.Path

/** A state's name on the SAVE STATES pages. */
fun sharedStateLabel(slot: Int): String = when (slot) {
    SharedStatesBrowser.RESUME -> tk("RESUME")
    SharedStatesBrowser.RETRY -> tk("BOSS RETRY")
    else -> tr("SLOT {0}", slot)
}

@Composable
private fun rememberStateThumb(file: Path?, tick: Int): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, file, tick) {
        value = file?.let { f ->
            withContext(Dispatchers.IO) {
                runCatching { PictureCodec.get().decode(f.readBytes()) }.getOrNull()
            }
        }
    }
    return bitmap
}

@Composable
private fun SharedStateThumb(
    file: Path?,
    tick: Int,
    maxWidth: Dp,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Infinity,
) {
    val bitmap = rememberStateThumb(file, tick)
    val ratio = bitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 1.5f
    val width = if (maxHeight == Dp.Infinity) maxWidth else minOf(maxWidth, maxHeight * ratio)
    val shape = PixelRoundedShape(width / 40)
    Box(modifier.width(width).aspectRatio(ratio), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap, null, Modifier.fillMaxWidth().aspectRatio(ratio),
                contentScale = ContentScale.Fit, filterQuality = FilterQuality.None,
            )
        } else {
            Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(OptionColors.muted.copy(alpha = 0.25f), shape))
        }
    }
}

@Composable
private fun Modifier.statePick(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    return this.gbaFocusRing(focused, PixelRoundedShape(Dp(4f)))
        .clickable(interactionSource = source, indication = null, onClick = onClick)
}

/** Display model for [SharedStatesFolderPage]. */
data class SharedStatesModel(
    val rootDisplay: String,
    val custom: Boolean,
    val games: List<SharedStatesBrowser.GameStates>?,
    val moving: String? = null,
)

/** SAVE STATES browser: optional folder header + per-game list with newest thumbnail. */
@Composable
fun SharedStatesFolderPage(
    model: SharedStatesModel,
    tick: Int,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onChangeFolder: (() -> Unit)? = null,
    onUseDefault: (() -> Unit)? = null,
    onCopyPath: (() -> Unit)? = null,
    onOpenGame: (SharedStatesBrowser.GameStates) -> Unit,
) {
    val dates = DeviceDates.current
    fun dateOf(millis: Long) = dates?.shortDateTime(millis).orEmpty()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        if (onChangeFolder != null || onCopyPath != null) {
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = m.u * 4)) {
                    GbaText(
                        tr("Where every game's save states and their pictures go, a folder for each game."),
                        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                    )
                    if (onChangeFolder != null) {
                        GbaText(
                            tr("A folder of your own keeps them when the app is removed. Changing it moves the states already made."),
                            OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                            modifier = Modifier.padding(top = m.u * 2),
                        )
                        GbaText(
                            if (model.custom) tk("CUSTOM") else tk("DEFAULT"),
                            OptionColors.value, OptionColors.valueShadow, small,
                            modifier = Modifier.padding(top = m.u * 4),
                        )
                    }
                    GbaText(model.rootDisplay, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                    model.moving?.let {
                        GbaText(
                            tr("MOVING STATES… {0}", it),
                            OptionColors.value, OptionColors.valueShadow, small,
                            modifier = Modifier.padding(top = m.u * 2),
                        )
                    }
                    Row(Modifier.padding(vertical = m.u * 4), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        if (onChangeFolder != null) OptionButton(tk("CHANGE FOLDER"), small, enabled = model.moving == null, onClick = onChangeFolder)
                        if (model.custom && onUseDefault != null) OptionButton(tk("USE DEFAULT"), small, enabled = model.moving == null, onClick = onUseDefault)
                        if (onCopyPath != null) OptionButton(tk("COPY PATH"), small, onClick = onCopyPath)
                    }
                }
            }
            Spacer(Modifier.height(m.u * 4))
        }
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                val games = model.games
                when {
                    games == null -> GbaText(tr("LOOKING FOR STATES…"), OptionColors.muted, OptionColors.mutedShadow, small)
                    games.isEmpty() -> GbaText(
                        tr("No save states yet. Make one in a game: the companion's STATES tab, or a hotkey."),
                        OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                    )
                    else -> {
                        GbaText(
                            tr("{0} GAME(S) · {1}", games.size, GameInfoDetails.sizeLabel(games.sumOf { it.bytes })),
                            OptionColors.muted, OptionColors.mutedShadow, small,
                        )
                        games.forEachIndexed { i, g ->
                            Row(
                                Modifier.fillMaxWidth().rowBand(i % 2 == 0).statePick { onOpenGame(g) }.padding(horizontal = m.u * 4, vertical = m.u * 3),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SharedStateThumb(g.cover, tick, m.u * 48)
                                Spacer(Modifier.width(m.u * 6))
                                Column(Modifier.weight(1f)) {
                                    GbaText(
                                        g.name ?: tr("UNKNOWN GAME ({0})", g.key.uppercase()),
                                        OptionColors.label, OptionColors.labelShadow, m, maxLines = 2,
                                    )
                                    GbaText(
                                        tr("{0} STATE(S) · {1}", g.states.size, GameInfoDetails.sizeLabel(g.bytes)),
                                        OptionColors.muted, OptionColors.mutedShadow, small,
                                    )
                                    GbaText(dateOf(g.newest), OptionColors.muted, OptionColors.mutedShadow, small)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(m.u * 4))
            }
        }
    }
}

/** One game's save states: thumbnail grid, slot label, date, and DELETE ALL. */
@Composable
fun SharedStatesGamePage(
    game: SharedStatesBrowser.GameStates,
    dirDisplay: String,
    tick: Int,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onOpen: (SharedStatesBrowser.StateEntry) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val dates = DeviceDates.current
    fun dateOf(millis: Long) = dates?.shortDateTime(millis).orEmpty()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                GbaText(
                    game.name ?: tr("UNKNOWN GAME ({0})", game.key.uppercase()),
                    OptionColors.label, OptionColors.labelShadow, m, maxLines = 2,
                )
                GbaText(
                    tr("{0} STATE(S) · {1}", game.states.size, GameInfoDetails.sizeLabel(game.bytes)),
                    OptionColors.muted, OptionColors.mutedShadow, small,
                )
                GbaText(dirDisplay, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                Row(Modifier.padding(vertical = m.u * 4)) {
                    OptionButton(tk("DELETE ALL"), small, onClick = onDeleteAll)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = m.u * 6
                    val perRow = ((maxWidth + gap) / (m.u * 100 + gap)).toInt().coerceIn(1, 5)
                    val width = (maxWidth - gap * (perRow - 1)) / perRow
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                        game.states.chunked(perRow).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                row.forEach { s ->
                                    Column(Modifier.width(width).statePick { onOpen(s) }) {
                                        SharedStateThumb(s.thumb, tick, width)
                                        GbaText(
                                            sharedStateLabel(s.slot),
                                            OptionColors.label, OptionColors.labelShadow, small,
                                            modifier = Modifier.padding(top = m.u * 2),
                                        )
                                        GbaText(dateOf(s.savedAt), OptionColors.muted, OptionColors.mutedShadow, small)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(m.u * 4))
            }
        }
    }
}

/** A save state's large screenshot preview with DELETE and CLOSE. */
@Composable
fun SharedStatePreview(
    game: SharedStatesBrowser.GameStates,
    state: SharedStatesBrowser.StateEntry,
    tick: Int,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dates = DeviceDates.current
    fun dateOf(millis: Long) = dates?.shortDateTime(millis).orEmpty()
    OptionOverlay(onDismiss, Modifier.widthIn(max = m.u * 260)) {
        Column {
            OptionTitleWindow(sharedStateLabel(state.slot), m, onBack = onDismiss)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = m.u * 4)) {
                    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        SharedStateThumb(state.thumb, tick, minOf(maxWidth, m.u * 240), maxHeight = m.u * 160)
                    }
                    GbaText(
                        game.name ?: game.key.uppercase(),
                        OptionColors.label, OptionColors.labelShadow, small,
                        maxLines = 2, modifier = Modifier.padding(top = m.u * 4),
                    )
                    GbaText(
                        "${dateOf(state.savedAt)} · ${GameInfoDetails.sizeLabel(state.bytes)}",
                        OptionColors.muted, OptionColors.mutedShadow, small,
                    )
                    Row(Modifier.fillMaxWidth().padding(vertical = m.u * 4), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        Spacer(Modifier.weight(1f))
                        OptionButton(tk("DELETE"), small, onClick = onDelete)
                        OptionButton(tk("CLOSE"), small, emphasis = true, onClick = onDismiss)
                    }
                }
            }
        }
    }
}

/** SETTINGS FILE: export every setting to one JSON file, or import one back. */
@Composable
fun SharedSettingsFilePage(
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    busy: Boolean,
    message: String?,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                SharedSettingsFileText(small)
                Row(Modifier.padding(vertical = m.u * 4), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    OptionButton(tk("EXPORT"), small, emphasis = true, enabled = !busy, onClick = onExport)
                    OptionButton(tk("IMPORT"), small, enabled = !busy, onClick = onImport)
                }
                message?.let {
                    GbaText(
                        it, OptionColors.value, OptionColors.valueShadow, small,
                        maxLines = Int.MAX_VALUE, modifier = Modifier.padding(bottom = m.u * 4),
                    )
                }
            }
        }
    }
}

/** Shared description of what a settings file holds and leaves out. */
@Composable
fun SharedSettingsFileText(small: GbaTextMetrics) {
    GbaText(
        tr("Save every setting to one file: keep it to put them all back after a reinstall or on another device."),
        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
    )
    GbaText(
        tr("It holds your options, buttons, hotkeys, cheats, game names and folders. Sign-ins and keys stay out: sign in again after an import."),
        OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
        modifier = Modifier.padding(top = small.u * 2),
    )
}
