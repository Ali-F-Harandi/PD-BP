package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.data.save.GiftAlbum
import com.pokedaisy.app.companion.data.save.GiftCardEditor
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/** The open save's Wonder Cards, or null when it has none to show ([GiftCardEditor.gifts]). */
internal val PcBoxesState.gifts: GiftAlbum? get() { revision; return (editor as? GiftCardEditor)?.gifts }

/** The most a card file can be; a host reads no more than this from the file picked. */
const val GIFT_CARD_BYTES = 0x1000

/** The file picked for ADD A CARD (null: it couldn't be read): its card asked about, or why the game can't have it. */
fun PcBoxesState.openCard(file: ByteArray?) {
    val album = gifts ?: return
    notice = try {
        if (file == null) tr("Can't read that file")
        else {
            val card = album.read(file)
            album.refusal(card).also { if (it == null) editing = PcBoxesState.Editing.Gift(card) }
        }
    } catch (e: SaveEditRefused) {
        e.message
    }
}

/** TRAINER's WONDER CARDS on a DS save: the cards it holds, and ADD A CARD where the host can pick a file ([onAddCard]). */
@Composable
internal fun GiftsWindow(state: PcBoxesState, album: GiftAlbum, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, onAddCard: (() -> Unit)?, scroll: Boolean = true) {
    val game = state.data.game
    val held = album.held
    OptionListWindow(m, modifier) {
        Column {
            PanelHeader(tr("WONDER CARDS"), m)
            // The header outside the scroll: it reaches over the window's top edge, which a scroll would cut off.
            Column(if (scroll) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier) {
                if (onAddCard != null) OptionLine(
                    tk("ADD A CARD"), null, selected = false, m, chevron = true, divider = held.isNotEmpty(),
                    labelBadge = NewFeatures.badge(NewFeatures.GIFT_CARDS), onClick = onAddCard,
                )
                held.forEachIndexed { i, h ->
                    val gift = h.gift?.label(game)
                    OptionLine(
                        h.title.ifEmpty { gift ?: "?" }, if (h.waiting) tk("WAITING") else tk("PICKED UP"),
                        selected = false, m, labelWeight = 0.68f, divider = i < held.lastIndex, stripe = i % 2 == 0,
                        subtitle = gift.takeIf { h.title.isNotEmpty() },
                    ) {}
                }
                val note = when {
                    held.any { it.waiting } -> album.pickUp
                    held.isEmpty() -> tr("This save has no Wonder Cards")
                    else -> null
                }
                if (note != null) GbaText(note, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                    modifier = Modifier.padding(horizontal = m.u * 4, vertical = m.u * 2))
            }
        }
    }
}

/** ADD A CARD's question. */
@Composable
internal fun GiftConfirm(state: PcBoxesState, e: PcBoxesState.Editing.Gift, m: GbaTextMetrics) {
    val album = state.gifts ?: return
    val gift = e.card.gift.label(state.data.game)
    OptionConfirm(
        title = e.card.title.ifEmpty { gift },
        message = tr("The gift: {0}. {1}.", gift, album.pickUp),
        confirmLabel = tk("ADD"), m = m, onDismiss = { state.editing = null },
        onConfirm = { state.edit(done = album.pickUp) { (this as GiftCardEditor).gifts?.add(e.card) } },
    )
}
