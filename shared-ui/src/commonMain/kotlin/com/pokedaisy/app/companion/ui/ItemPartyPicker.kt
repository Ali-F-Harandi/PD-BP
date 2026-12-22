package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.Gen2ItemCalls
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.isGen2
import com.pokedaisy.app.companion.data.isGen1
import com.pokedaisy.app.companion.data.Gen1ItemCalls
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.data.POCKET_TM_HM
import com.pokedaisy.app.companion.data.PP_BOOST_ITEMS
import com.pokedaisy.app.companion.data.PartyTarget
import com.pokedaisy.app.companion.data.SlotVerdict
import com.pokedaisy.app.companion.data.spriteAsset
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/** A USE ([give] false) or GIVE of [item] waiting for its Pokémon: [targets] are the game's answers, slot by slot; [move]
 * the move a TM teaches, where the pick knows it (0 = not known: its forget question names the TM). */
data class ItemPick(val item: com.pokedaisy.app.companion.data.ItemView, val give: Boolean, val targets: List<PartyTarget>, val move: Int = 0)

/**
 * Who gets the item: the PARTY tab's own slots, the ones it won't help (or that can't hold it - an egg,
 * a Mail holder, one holding it already) greyed out, each slot's held item in its corner. Below, the
 * game's prompt beside the item and CANCEL. A one-move PP item ([picksMove]) then asks for the move, and a TM which move
 * a Pokémon with four forgets (its targets carry moves only then).
 * [onPick] gets the slot and the move (0 where there's none to pick).
 */
@Composable
fun ItemPartyPicker(
    pick: ItemPick,
    party: List<MonView>,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    itemName: String,
    picksMove: Boolean,
    boostsPp: Boolean = pick.item.itemId in PP_BOOST_ITEMS && !activeGame.isGen2 && !activeGame.isGen1,
    onCancel: () -> Unit,
    onPick: (PartyTarget, Int) -> Unit,
    /** The move pick open first, for this slot - for screenshot tests, which can't tap. */
    initialMoveSlot: Int? = null,
    /** With [initialMoveSlot]: a TM's forget question open for this move, for screenshot tests. */
    initialForget: Int? = null,
) {
    var moveFor by remember(pick) { mutableStateOf(initialMoveSlot?.let { pick.targets.getOrNull(it) }) }
    // A TM's move to forget, asked once more before it's gone for good.
    var forget by remember(pick) { mutableStateOf(initialForget?.let { f -> moveFor?.let { it to f } }) }
    // A TM / HM: Gen 1's bag keeps them with the rest, so its pick names the move it teaches.
    val teachesMove = pick.item.pocket == POCKET_TM_HM || pick.move != 0
    CompanionBackHandler(onBack = onCancel)
    // A slot is only what the pick saw: the same Pokémon (by personality, where the party read has it).
    fun targetOf(index: Int, mon: MonView): PartyTarget? =
        pick.targets.getOrNull(index)?.takeIf { mon.personality == 0L || it.personality == mon.personality }
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PartyGrid(
            party, selected = -1,
            onSlotClick = { mon ->
                val t = targetOf(party.indexOf(mon), mon)
                if (t != null && t.verdict == SlotVerdict.OK) {
                    if (picksMove && t.moves.isNotEmpty()) moveFor = t else onPick(t, 0)
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f),
            dimmed = { mon -> targetOf(party.indexOf(mon), mon)?.verdict != SlotVerdict.OK },
        ) { mon ->
            targetOf(party.indexOf(mon), mon)?.heldItem?.takeIf { it != 0 }?.let { held ->
                HeldItemTag(held, Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 8.dp))
            }
        }
        OptionTitleWindow(
            if (pick.give) tr("Give {0} to which POKéMON?", itemName) else tr("Use {0} on which POKéMON?", itemName), m,
            leading = { ItemIcon(spriteAsset("items", pick.item.itemId), size = m.lineHeight) },
            titleMaxLines = 2,
        ) {
            OptionButton(tr("CANCEL"), m, onClick = onCancel, modifier = Modifier.padding(start = m.u * 8))
        }
    }
    moveFor?.let { t ->
        MovePicker(
            t, party.getOrNull(t.slot), m,
            title = when {
                teachesMove -> "Forget which move?"
                boostsPp -> "Boost PP of which move?"
                pick.item.itemId == Gen2ItemCalls.PP_UP && activeGame.isGen2 -> "Boost PP of which move?"
                pick.item.itemId == Gen1ItemCalls.PP_UP && activeGame.isGen1 -> "Boost PP of which move?"
                else -> "Restore which move?"
            },
            onBack = { moveFor = null },
            onPick = { move ->
                if (teachesMove) forget = t to move else { moveFor = null; onPick(t, move) }
            },
        )
    }
    forget?.let { (t, move) ->
        val mon = party.getOrNull(t.slot)
        val moveName = mon?.moves?.getOrNull(move)?.name ?: "-"
        // The move it learns, named as the party's moves are; the TM's own name where the pick doesn't know it.
        val learns = if (pick.move != 0) lookupMove(pick.move).name else itemName
        OptionConfirm(
            title = tr("FORGET {0}", moveName),
            message = tr("{0} will forget {1} for good to learn {2}.", mon?.name ?: "", moveName, learns),
            confirmLabel = tk("FORGET"),
            m = m,
            onConfirm = { forget = null; moveFor = null; onPick(t, move) },
            onDismiss = { forget = null },
        )
    }
}

/** A party slot's held item: its icon and name on a small white tag, like the title window (also the PARTY tab's). */
@Composable
internal fun HeldItemTag(itemId: Int, modifier: Modifier = Modifier) {
    val m = rememberGbaTextMetrics(0.75f)
    val u = m.u
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .drawBehind { drawLayeredBox(OptionColors.titleLayers.inPx(u.toPx()), OptionColors.titleFill, radius = 2 * u.toPx()) }
            .padding(horizontal = u * 5, vertical = u * 2),
    ) {
        val ownNames = ownItemNames()
        if (ownNames == null) {
            ItemIcon(spriteAsset("items", itemId), size = m.lineHeight)
            Spacer(Modifier.padding(start = u * 3))
        }
        GbaText(ownNames?.invoke(itemId) ?: bagItemName(itemId), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f, fill = false).narrowToFit(m))
    }
}

/** Which of [target]'s moves a one-move PP item goes on: its moves with their PP, the ones it won't help greyed. */
@Composable
private fun MovePicker(target: PartyTarget, mon: MonView?, m: GbaTextMetrics, title: String, onBack: () -> Unit, onPick: (Int) -> Unit) {
    OptionOverlay(onBack, Modifier.widthIn(max = 520.dp)) {
        Column {
            OptionTitleWindow(tr(title), m, onBack = onBack, trailing = mon?.name)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    (0 until 4).forEach { i ->
                        val move = mon?.moves?.getOrNull(i)
                        OptionLine(
                            move?.name ?: "-", move?.let { tr("PP {0}", it.pp) }, selected = false, m,
                            height = m.rowHeight * 1.2f, labelWeight = 0.7f, divider = true,
                            enabled = move != null && target.moves.getOrNull(i) == true,
                        ) { onPick(i) }
                    }
                    OptionLine(tr("CANCEL"), null, selected = false, m, height = m.rowHeight * 1.2f, onClick = onBack)
                }
            }
        }
    }
}
