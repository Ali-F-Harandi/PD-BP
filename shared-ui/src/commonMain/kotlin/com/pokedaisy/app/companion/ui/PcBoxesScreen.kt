package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.pokedaisy.app.companion.data.Gen3Text
import com.pokedaisy.app.companion.data.natureName
import com.pokedaisy.app.companion.data.readsAsText
import com.pokedaisy.app.companion.data.save.PocketKind
import com.pokedaisy.app.companion.data.save.TrainerBagEditor
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen3BoxMon
import com.pokedaisy.app.companion.data.save.Gen3Event
import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.Gen3Legal
import com.pokedaisy.app.companion.data.save.Gen3SaveData
import com.pokedaisy.app.companion.data.save.Gen3SaveEditor
import com.pokedaisy.app.companion.data.save.Gen3Species
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.Gen3GameData
import com.pokedaisy.app.companion.data.save.MonSave
import com.pokedaisy.app.companion.data.save.MonSaveEditor
import com.pokedaisy.app.companion.data.save.SaveGameData
import com.pokedaisy.app.companion.data.save.SaveMon
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.data.speciesNames
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.IO
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.focusRequester
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing

/**
 * The SAVE EDITOR (a game's library menu, or TOOLS): a save file read while the game is closed, in three pages -
 * POKéMON (the party and the 14 PC boxes: move any Pokémon between them, sort / rename / search the boxes, release, and
 * a Pokémon's own page: [MonPage]), BAG and TRAINER (money, coins, the Pokédex and the event tickets). Every value
 * offered is one the game itself could hold ([com.pokedaisy.app.companion.data.save.Gen3Legal], [Gen3SaveEditor]); an
 * edit the game wouldn't make shows its reason as [PcBoxesState.notice]. SAVE writes it the way the game saves
 * ([Gen3SaveEditor.build]) through the activity's [onSave].
 */
class PcBoxesState(editor: MonSaveEditor) {
    var editor = editor
        private set
    /** The Gen 3 editor behind it (coins and the event tickets are Gen 3's), or null for a DS save. */
    val gen3: Gen3SaveEditor? get() = editor as? Gen3SaveEditor
    /** BAG and TRAINER's side of the editor, read again on every edit. */
    val bag: TrainerBagEditor get() { revision; return editor as TrainerBagEditor }
    /** Bumped on every edit: [data] is re-read from the editor's blocks. */
    var revision by mutableIntStateOf(0)
        private set
    var box by mutableIntStateOf(editor.data.currentBox.coerceIn(0, editor.data.boxCount - 1))
    var selected by mutableStateOf<MonRef?>(null)
    /** MOVE was pressed on this Pokémon: the next slot tapped (a box slot, or a party slot) is where it goes. */
    var moving by mutableStateOf<MonRef?>(null)
    /** The Pokémon whose page is open. */
    var detail by mutableStateOf<MonRef?>(null)
    var detailTab by mutableStateOf(DetailTab.INFO)
    /** Why the last edit didn't happen (the game's rule), or what it did; cleared by the next tap. */
    var notice by mutableStateOf<String?>(null)
    var confirmSave by mutableStateOf(false)
    var confirmDiscard by mutableStateOf(false)
    var page by mutableStateOf(Page.POKEMON)
    /** The BAG page's open pocket. */
    var pocket by mutableStateOf(PocketKind.ITEMS)
    /** A pick-list, amount, name or confirm over the page, if one is open. */
    var editing by mutableStateOf<Editing?>(null)

    fun focus(at: MonRef) {
        selected = at
        if (at is MonRef.Pc) box = at.at.box
    }

    fun back(onLeave: () -> Unit) {
        when {
            editing != null -> editing = null
            missing != null -> missing = null
            pickups -> pickups = false
            confirmSave -> confirmSave = false
            confirmDiscard -> confirmDiscard = false
            detail != null -> detail = null
            moving != null -> moving = null
            changed -> confirmDiscard = true
            else -> onLeave()
        }
    }

    enum class Page { POKEMON, BAG, TRAINER, JOURNEY }
    /** The editor's save has a JOURNEY page ([JourneyPage]); read once a save. */
    val hasJourney: Boolean by lazy { com.pokedaisy.app.companion.data.save.SaveJourney.read(this.editor) != null }
    enum class DetailTab { INFO, STATS, MOVES, MORE }

    sealed class Editing {
        object Money : Editing()
        object Coins : Editing()
        /** A stack's amount (stack [index] of [pocket]). */
        data class Stack(val pocket: PocketKind, val index: Int) : Editing()
        /** ADD ITEM's pick-list, then the amount of the [item] picked. */
        data class AddItem(val pocket: PocketKind) : Editing()
        data class NewStack(val pocket: PocketKind, val item: Int) : Editing()
        data class HeldItem(val at: MonRef) : Editing()
        /** Move [slot] (0-3; one past the last move = a new one) of the Pokémon at [at]. */
        data class Move(val at: MonRef, val slot: Int) : Editing()
        data class Nature(val at: MonRef) : Editing()
        data class Ability(val at: MonRef) : Editing()
        data class Level(val at: MonRef) : Editing()
        data class Friendship(val at: MonRef) : Editing()
        data class Nickname(val at: MonRef) : Editing()
        /** IV ([ev] false) or EV of stat [stat] (0-5, the game's order). */
        data class Stat(val at: MonRef, val stat: Int, val ev: Boolean) : Editing()
        data class Release(val at: BoxSlot) : Editing()
        data class RenameBox(val box: Int) : Editing()
        data class SortBox(val box: Int) : Editing()
        object Search : Editing()
        data class Dex(val kind: DexAction) : Editing()
        data class Event(val event: Gen3Event) : Editing()
        /** ADD A CARD's question ([openCard]). */
        data class Gift(val card: com.pokedaisy.app.companion.data.save.GiftCard) : Editing()
        /** PASTE A SET's question ([openSet]). */
        data class Set(val at: MonRef, val plan: com.pokedaisy.app.companion.data.save.SetPlan) : Editing()
        /** JOURNEY's BRING BACK on a Pokémon that got away. */
        data class BringBack(val met: com.pokedaisy.app.companion.data.save.SaveJourney.MetOnce) : Editing()
        /** JOURNEY's PUT BACK on an item already picked up. */
        class PutBack(val item: com.pokedaisy.app.companion.data.save.SaveJourney.Pickup) : Editing()
        /** JOURNEY's LINK A SAVE: the pick-list, then the question. */
        class LinkPick(val sources: List<LinkSource>) : Editing()
        class Link(val name: String, val from: com.pokedaisy.app.companion.data.save.SaveMemoryLink.Source, val plan: com.pokedaisy.app.companion.data.save.SaveMemoryLink.Plan) : Editing()
    }

    enum class DexAction { REGISTER_OWNED, ALL_SEEN, ALL_CAUGHT }

    /** The TRAINER page's MISSING list, while it's open. */
    var missing by mutableStateOf<MissingView?>(null)
    var missingFilter by mutableStateOf(MissingFilter.ALL)
    /** JOURNEY's ITEMS list ([PickupsPage]), while it's open, and which of them it lists. */
    var pickups by mutableStateOf(false)
    var pickupsTaken by mutableStateOf(true)

    /**
     * Runs an edit on the save. One the game wouldn't make changes nothing and says why in [notice] (a check the screens
     * already make silently never gets there). Closes [editing].
     */
    fun edit(done: String? = null, change: MonSaveEditor.() -> Unit) {
        notice = try {
            editor.change()
            revision++
            done
        } catch (e: SaveEditRefused) {
            e.message
        } catch (e: IllegalArgumentException) {
            null
        }
        editing = null
    }

    val data: MonSave get() { revision; return editor.data }
    /** The Gen 3 save (BAG, TRAINER). */
    val data3: Gen3SaveData get() { revision; return gen3!!.data }

    /** [edit] on the Gen 3 editor (BAG, TRAINER). */
    fun edit3(done: String? = null, change: Gen3SaveEditor.() -> Unit) = edit(done) { (this as Gen3SaveEditor).change() }
    val changed: Boolean get() { revision; return editor.changed }

    /** A tap on a slot: the end of a MOVE, or the Pokémon there selected (a party slot past the last is empty). */
    fun tap(at: MonRef) {
        notice = null
        val from = moving
        if (from != null) {
            moving = null
            if (at == from) return
            val before = revision
            // A Game Boy box keeps no gaps: a tap on an empty place puts it after the last one.
            val lands = editor.landing(from, at)
            edit { move(from, at) }
            if (revision != before) {
                // Where it went: a deposit closes the party up, a withdraw lands at its end.
                selected = when {
                    lands is MonRef.Party -> MonRef.Party(lands.index.coerceAtMost(data.partyCount - 1))
                    else -> lands
                }
            }
            return
        }
        selected = if (editor.monAt(at) == null) null else at
    }

    /** Back to the save as read: a fresh editor over the same file. */
    fun undoAll() {
        editor = editor.fresh()
        moving = null
        editing = null
        detail = null
        pickups = false
        notice = null
        revision++
    }
}

/**
 * The SAVE EDITOR's and TRADE SAVES' text size: the main text a font pixel smaller than the library's on any window
 * ([LocalTextStep] -1), so more of a save fits on screen. Wrap the screens (and the [GbaTextMetrics] passed in) in it.
 */
@Composable
fun SaveEditorText(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalTextStep provides -1, content = content)
}

@Composable
fun PcBoxesScreen(
    state: PcBoxesState,
    gameName: String,
    m: GbaTextMetrics,
    onBack: () -> Unit,
    onSave: () -> Unit,
    /** Busy writing: the buttons wait. */
    saving: Boolean = false,
    /** The party icons from the game's ROM ([com.pokedaisy.app.companion.data.save.RomMonIcons]); null = names only. */
    icons: MonIconLoader? = null,
    /** Front pictures from the ROM ([com.pokedaisy.app.companion.data.save.RomMonSprites]); null = icon only. */
    sprites: MonSpriteLoader? = null,
    /** TRADE: pick another game's save to trade with (only while nothing here is unsaved). */
    onTrade: (() -> Unit)? = null,
    /** TRAINER's MISSING: read the other saves for what this Pokédex lacks ([PcBoxesState.missing]). */
    onMissing: (() -> Unit)? = null,
    /** A MISSING row tapped: open the trade or Pal Park that brings that Pokémon. */
    onGet: ((com.pokedaisy.app.companion.data.save.MissingDex.Owned) -> Unit)? = null,
    /** TRAINER's ADD A CARD on a DS save: pick a file and hand its bytes to [openCard]. Null: the host can't. */
    onAddCard: (() -> Unit)? = null,
    /** The library's Black / White games with a save, for JOURNEY's MEMORY LINK; called off the UI thread. Null: the host can't. */
    linkSources: (() -> List<LinkSource>)? = null,
) {
    val small = rememberGbaTextMetrics(textScale = 1f)
    // The box's cards: a step denser, so ten-letter names fit six across.
    val cell = rememberGbaTextMetrics(textScale = 0.8f)
    val data = state.data
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        // A Pokémon's page takes the screen; the boxes come back as they were.
        state.detail?.let { at -> MonPage(state, at, m, small, icons, sprites, onClose = { state.detail = null }) }
        state.missing?.let { v -> if (state.detail == null) MissingPage(state, v, m, small, onGet = { onGet?.invoke(it) }, onClose = { state.missing = null }) }
        val pickups = state.pickups && state.detail == null && state.missing == null
        if (pickups) PickupsPage(state, m, small, onClose = { state.pickups = false })
        if (state.detail == null && state.missing == null && !pickups) Column(Modifier.fillMaxSize().padding(16.dp)) {
            ToolHeader(if (state.editor.readOnly) tk("LOOK AT A SAVE") else tk("SAVE EDITOR"), if (state.editor.readOnly) "VIEW" else "EDIT", m, trailing = gameName, onBack = { if (!saving) state.back(onBack) })
            Spacer(Modifier.height(m.u * 4))
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                // A DS save has its POKéMON page only (its bag and trainer come later).
                for (p in PcBoxesState.Page.entries.filter {
                    when (it) { PcBoxesState.Page.POKEMON -> true; PcBoxesState.Page.JOURNEY -> state.hasJourney; else -> state.editor is TrainerBagEditor }
                }) {
                    // The NEW tag sits on the button's corner: beside it, it pushed the trainer's ID off a phone's row.
                    Box {
                        OptionButton(
                            when (p) {
                                PcBoxesState.Page.POKEMON -> tk("POKéMON")
                                PcBoxesState.Page.BAG -> tk("BAG")
                                PcBoxesState.Page.TRAINER -> tk("TRAINER")
                                PcBoxesState.Page.JOURNEY -> tk("JOURNEY")
                            },
                            m, onClick = { state.page = p; state.moving = null; state.notice = null }, emphasis = state.page == p,
                            // The D-pad's first press lands here when no slot is selected.
                            modifier = Modifier.focusStart(state.page == p),
                        )
                        if (p == PcBoxesState.Page.JOURNEY) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SAVE_JOURNEY)?.let {
                            OptionBadge(it, cell, Modifier.align(Alignment.TopEnd).offset(x = m.u * 4, y = -m.u * 5))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                // Whose save it is, always in sight.
                BackdropText("${data.trainerName} · ${tr("ID No.")} ${data.trainerIdText}", small)
            }
            Spacer(Modifier.height(m.u * 4))
            val content = Modifier.weight(1f).fillMaxWidth()
            when (state.page) {
                PcBoxesState.Page.BAG -> BagPage(state, state.bag, m, content)
                PcBoxesState.Page.TRAINER -> TrainerPage(state, state.bag, m, small, content, onMissing, onAddCard)
                PcBoxesState.Page.JOURNEY -> JourneyPage(state, m, small, icons, content, linkSources)
                PcBoxesState.Page.POKEMON -> BoxWithConstraints(content) {
                    val wide = maxWidth > maxHeight * 1.1f
                    if (wide) {
                        // A short screen (640x480) has no room for the card under the party, and its buttons are the only way to
                        // a Pokémon's page: the column scrolls there, to the card once one is picked.
                        val short = maxHeight < m.u * SHORT_PAGE
                        val room = maxHeight
                        val scroll = rememberScrollState()
                        if (short) LaunchedEffect(state.selected, state.moving) {
                            val end = snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
                            scroll.animateScrollTo(if (state.selected != null && state.moving == null) end else 0)
                        }
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                            Column(
                                Modifier.weight(0.34f).fillMaxHeight().then(if (short) Modifier.verticalScroll(scroll) else Modifier),
                                verticalArrangement = Arrangement.spacedBy(m.u * 4),
                            ) {
                                PartyWindow(state, data, cell, icons, Modifier.fillMaxWidth(), columns = 2)
                                if (short) BoxTools(state, data, small, Modifier.fillMaxWidth())
                                PreviewCard(state, data, small, icons, (if (short) Modifier.height(room) else Modifier.weight(1f)).fillMaxWidth(), stacked = short)
                            }
                            BoxWindow(state, data, m, cell, icons, Modifier.weight(0.66f).fillMaxHeight(), short = short)
                        }
                    } else {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                            BoxWindow(state, data, m, cell, icons, Modifier.fillMaxWidth().weight(0.55f))
                            PartyWindow(state, data, cell, icons, Modifier.fillMaxWidth(), columns = 3)
                            PreviewCard(state, data, small, icons, Modifier.weight(0.45f).fillMaxWidth())
                        }
                    }
                }
            }
            Spacer(Modifier.height(m.u * 4))
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                val hint = when {
                    state.notice != null -> state.notice!!
                    state.moving != null -> tr("Tap where it goes: a box slot or a party slot")
                    state.changed -> tr("Not saved yet")
                    state.editor.readOnly -> tr("This game's save can only be looked at")
                    state.page == PcBoxesState.Page.POKEMON && state.selected == null -> tr("Tap a Pokémon to see it, change it or move it")
                    else -> ""
                }
                GbaText(
                    hint, if (state.notice != null) OptionColors.value else OptionColors.onBackdrop,
                    if (state.notice != null) OptionColors.valueShadow else OptionColors.onBackdropShadow, small, Modifier.weight(1f), maxLines = 2,
                )
                if (state.moving != null) {
                    OptionButton(tk("CANCEL"), m, onClick = { state.moving = null })
                } else {
                    if (onTrade != null && !state.changed) OptionButton(tk("TRADE"), m, onClick = onTrade, enabled = !saving)
                    // Names under the sprites, or the sprites alone and larger (hidden at first): one switch for every box grid.
                    if (icons != null) MonNamesButton(m)
                    if (!state.editor.readOnly) OptionButton(tk("UNDO ALL"), m, onClick = { state.undoAll() }, enabled = state.changed && !saving)
                    if (!state.editor.readOnly) OptionButton(tk("SAVE"), m, onClick = { state.confirmSave = true }, emphasis = true, enabled = state.changed && !saving)
                }
            }
        }

        if (state.confirmSave) {
            OptionConfirm(
                title = tk("SAVE CHANGES?"),
                message = if (data.game.traits.fallbackSave) tr("Written the way the game saves: the save as it is now stays in the file as the game's fallback, and a copy goes to pokedaisy-backups. The game starts from the save next time, not from a resume state.")
                    else tr("Written the way the game saves, with a copy of the save as it is now in pokedaisy-backups. The game starts from the save next time, not from a resume state."),
                confirmLabel = tk("SAVE"),
                m = m,
                onDismiss = { state.confirmSave = false },
                onConfirm = { state.confirmSave = false; onSave() },
            )
        }
        if (state.confirmDiscard) {
            OptionConfirm(
                title = tk("DISCARD CHANGES?"),
                message = tr("Your changes aren't saved. Leave without saving them?"),
                confirmLabel = tk("DISCARD"),
                m = m,
                onDismiss = { state.confirmDiscard = false },
                onConfirm = { state.confirmDiscard = false; onBack() },
            )
        }
        PcEditOverlays(state, m)
    }
}

/** The party: six slots ([columns] across), the selected one framed; while a MOVE waits, the empty ones take it too. */
@Composable
private fun PartyWindow(
    state: PcBoxesState, data: MonSave, m: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier, columns: Int,
) {
    PartyStrip(
        data, m, icons, modifier, columns = columns,
        selected = { state.selected == it || state.moving == it },
        target = { state.moving != null && state.moving != it },
        onTap = { state.tap(it) },
    )
}

/**
 * A save's party as slots under a PARTY title: [columns] across (2 = three rows, 3 = two, 6 = one), the Pokémon's
 * levels from the party records. Shared by the editor and TRADE. An empty slot is [MonRef.Party] past the last one.
 */
@Composable
internal fun PartyStrip(
    data: MonSave, m: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier, columns: Int, title: String? = tr("PARTY"),
    selected: (MonRef) -> Boolean, target: (MonRef) -> Boolean, onTap: (MonRef) -> Unit,
    /** On the first slot (where the D-pad lands). */
    first: Modifier = Modifier,
) {
    val party = data.partyMons
    OptionListWindow(m, modifier) {
        Column(Modifier.fillMaxWidth()) {
            title?.let { PanelHeader(it, m) }
            val rows = (Gen3SaveData.PARTY_SIZE + columns - 1) / columns
            for (row in 0 until rows) Row(Modifier.fillMaxWidth().height(if (icons != null) m.lineHeight * 2.6f else m.lineHeight * 2 + m.u * 6)) {
                for (col in 0 until columns) {
                    val i = row * columns + col
                    val p = party.getOrNull(i)
                    // An empty slot stands for the end of the party.
                    val ref = MonRef.Party(if (p == null) party.size else i)
                    MonCell(
                        p?.mon, p?.level, m, Modifier.weight(1f).fillMaxHeight().then(if (i == 0) first else Modifier), icons,
                        selected = if (p == null) i == party.size && selected(ref) else selected(ref),
                        target = if (p == null) i == party.size && target(ref) else target(ref),
                        onClick = { onTap(ref) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxWindow(
    state: PcBoxesState, data: MonSave, m: GbaTextMetrics, cell: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier,
    /** A short screen: SORT and RENAME are under the party there, or the box's name has no room beside them. */
    short: Boolean = false,
) {
    BoxGrid(
        data, state.box, { state.box = it; state.notice = null }, m, cell, icons, modifier,
        selected = { state.selected == MonRef.Pc(it) || state.moving == MonRef.Pc(it) },
        target = { state.moving != null && state.moving != MonRef.Pc(it) },
        onTap = { state.tap(MonRef.Pc(it)) },
        tools = {
            val t = rememberGbaTextMetrics(textScale = 1f)
            OptionButton(null, t, onClick = { state.editing = PcBoxesState.Editing.Search }, pixelIcon = PixelIcons.search,
                sidePadding = 4, modifier = Modifier.semantics { contentDescription = tr("Search the boxes") })
            if (!short) BoxTools(state, data, t, Modifier)
        },
    )
}

/** SORT and RENAME for the box shown. */
@Composable
private fun BoxTools(state: PcBoxesState, data: MonSave, m: GbaTextMetrics, each: Modifier) {
    if (!state.editor.readOnly) OptionButton(tk("SORT"), m, onClick = { state.editing = PcBoxesState.Editing.SortBox(state.box) }, modifier = each, sidePadding = 4)
    if (state.editor.canWriteNames && data.game.traits.boxNames) {
        OptionButton(tk("RENAME"), m, onClick = { state.editing = PcBoxesState.Editing.RenameBox(state.box) }, modifier = each, sidePadding = 4)
    }
}

/**
 * The selected Pokémon at a glance - its icon, name, gender and shiny star, level, nature, ability and item - with what
 * can be done with it: SEE / CHANGE (its page), MOVE and, for a box Pokémon, RELEASE.
 */
@Composable
private fun PreviewCard(
    state: PcBoxesState, data: MonSave, m: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier,
    /** Its buttons one under the other: side by side in a narrow column, their labels were cut off. */
    stacked: Boolean = false,
) {
    val sel = state.selected
    val found = sel?.let { data.mon(it) }
    OptionListWindow(m, modifier) {
        if (sel == null || found == null) {
            GbaText(
                tr("Pick a Pokémon from your party or a box."), OptionColors.muted, OptionColors.mutedShadow, m,
                maxLines = Int.MAX_VALUE, modifier = Modifier.padding(m.u * 4),
            )
            return@OptionListWindow
        }
        val (mon, level) = found
        Column(Modifier.fillMaxSize().padding(horizontal = m.u * 4, vertical = m.u * 2)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                MonHeader(mon, level, m, icons, Modifier.fillMaxWidth())
                if (!mon.isEgg && !mon.isBadEgg) {
                    val f = rememberGbaTextMetrics(textScale = 0.8f)
                    Spacer(Modifier.height(m.u * 2))
                    val t = mon.game.traits
                    if (t.nature) InfoPair(tk("NATURE"), caps(natureName(mon.nature)), f)
                    if (t.ability) InfoPair(tk("ABILITY"), mon.game.abilityName(mon.ability), f)
                    if (t.heldItem) InfoPair(tk("ITEM"), if (mon.heldItem == 0) tr("NONE") else itemLabel(mon.game, mon.heldItem), f)
                    // A Game Boy Pokémon has neither nature nor ability: its moves instead.
                    if (!t.nature) mon.moves.filter { it != 0 }.forEachIndexed { i, id -> InfoPair(if (i == 0) tk("MOVES") else "", moveLabel(id, mon.game), f) }
                }
            }
            Spacer(Modifier.height(m.u * 2))
            val buttons = @Composable { each: Modifier ->
                val movable = !mon.isBadEgg
                OptionButton(
                    if (editableMon(mon) && !state.editor.readOnly) tk("CHANGE") else tk("SEE"), m, onClick = { state.detail = sel; state.detailTab = PcBoxesState.DetailTab.INFO },
                    emphasis = true, enabled = !mon.isBadEgg, modifier = each, sidePadding = 2,
                )
                if (!state.editor.readOnly) OptionButton(tk("MOVE"), m, onClick = { state.moving = sel; state.notice = null }, enabled = movable, modifier = each, sidePadding = 2)
                if (sel is MonRef.Pc && !state.editor.readOnly) {
                    OptionButton(tk("RELEASE"), m, onClick = { state.editing = PcBoxesState.Editing.Release(sel.at) },
                        enabled = !mon.isEgg && !mon.isBadEgg, modifier = each, sidePadding = 2)
                }
            }
            if (stacked) Column(verticalArrangement = Arrangement.spacedBy(m.u * 2)) { buttons(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(m.u * 3)) { buttons(Modifier.weight(1f)) }
        }
    }
}

/** A Pokémon's icon (when the ROM gave icons) beside its name with gender and shiny marks, and "Lv52 · CHARIZARD" under it. */
@Composable
internal fun MonHeader(mon: SaveMon, level: Int, m: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier, iconLines: Float = 2.4f) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icons != null && !mon.isBadEgg) {
            BoxMonIcon(icons, mon, m.lineHeight * iconLines)
            Spacer(Modifier.width(m.u * 3))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GbaText(monLabel(mon), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f, fill = false))
                if (!mon.isEgg && !mon.isBadEgg) GenderAndShiny(mon, m)
            }
            if (!mon.isEgg && !mon.isBadEgg) {
                GbaText("Lv$level · ${speciesLabel(mon.species, mon.game)}", OptionColors.value, OptionColors.valueShadow, m)
            }
        }
    }
}

/** ♂ / ♀ (none for a genderless species) and a gold star for a shiny one. */
@Composable
internal fun GenderAndShiny(mon: SaveMon, m: GbaTextMetrics) {
    val icon = m.lineHeight * 0.8f
    when (mon.gender) {
        Gen3Gender.MALE -> { Spacer(Modifier.width(m.u * 2)); PixelIcon(PixelIcons.male, GENDER_BLUE, Modifier.size(icon)) }
        Gen3Gender.FEMALE -> { Spacer(Modifier.width(m.u * 2)); PixelIcon(PixelIcons.female, GENDER_RED, Modifier.size(icon)) }
        Gen3Gender.GENDERLESS -> {}
    }
    if (mon.isShiny) { Spacer(Modifier.width(m.u * 2)); PixelIcon(PixelIcons.sparkle, OptionColors.favorite, Modifier.size(icon)) }
}

internal val GENDER_BLUE = androidx.compose.ui.graphics.Color(0xFF3060D8)
internal val GENDER_RED = androidx.compose.ui.graphics.Color(0xFFD83838)

/** A page under this many GBA pixels tall is a short screen's (640x480). */
internal const val SHORT_PAGE = 190

/** A page narrower than this, in GBA pixels, puts its windows one under the other: side by side they cut their words off. */
internal const val NARROW_PAGE = 360

/** A grey label over a value, one line each half: the preview card's facts. */
@Composable
private fun InfoPair(label: String, value: String, m: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth().padding(vertical = m.u * 0.5f), verticalAlignment = Alignment.CenterVertically) {
        GbaText(tr(label), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(0.42f))
        GbaText(value, OptionColors.value, OptionColors.valueShadow, m, Modifier.weight(0.58f))
    }
}

/** Party icons, decoded on demand (blocking: called off the UI thread) and cached by whoever loads them. [species] is the
 * save's own id; an egg is [egg] (its species is the Pokémon inside, and each game keeps its egg's icon apart). */
fun interface MonIconLoader {
    fun load(species: Int, egg: Boolean): ImageBitmap?
    /** [mon]'s own: its form's (and a female's), where the game's icons are read by them ([FormIconLoader]). */
    fun load(mon: SaveMon): ImageBitmap? = load(mon.species, mon.isEgg)
}

/** Icons that go by form and gender too: a DS or 3DS cart's. */
class FormIconLoader(val icon: (species: Int, egg: Boolean, form: Int, female: Boolean) -> ImageBitmap?) : MonIconLoader {
    override fun load(species: Int, egg: Boolean) = icon(species, egg, 0, false)
    override fun load(mon: SaveMon) = icon(mon.species, mon.isEgg, mon.form, mon.gender == Gen3Gender.FEMALE)
}

/** 64x64 front pictures for the SAVE EDITOR's Pokémon page, from the player's own ROM (null = no known dex tables). */
fun interface MonSpriteLoader {
    fun load(species: Int): ImageBitmap?
}

/**
 * One PC box of [data], 6 x 5 as the game lays it out (a Game Boy one, a list of 20 there, 5 x 4), its name between box arrows ([onBox] gets the new box); a
 * [title] over it (whose save, on the trade screen). Shared by PC BOXES and TRADE.
 */
@Composable
internal fun BoxGrid(
    data: MonSave, box: Int, onBox: (Int) -> Unit, m: GbaTextMetrics, cell: GbaTextMetrics, icons: MonIconLoader?,
    modifier: Modifier, title: String? = null,
    selected: (BoxSlot) -> Boolean, target: (BoxSlot) -> Boolean, onTap: (BoxSlot) -> Unit,
    /** Buttons after the box's name (the editor's SEARCH / SORT / RENAME). */
    tools: (@Composable () -> Unit)? = null,
) {
    val boxMons = data.boxMons(box)
    BoxFrame(data.boxName(box).ifBlank { "BOX ${box + 1}" }, box, data.boxCount, onBox, m, cell, modifier, title, slots = data.game.traits.boxSlots, tools = tools) { at, mod ->
        MonCell(
            boxMons[at.slot].takeIf { !it.isEmpty }, null, cell, mod, icons,
            selected = selected(at), target = target(at), onClick = { onTap(at) },
        )
    }
}

/** A box's window: its [name] between arrows (in [tint], or the app's colour) over its 6 x 5 [slot]s. A save's box ([BoxGrid])
 * or one of the Vault's. */
@Composable
internal fun BoxFrame(
    name: String, box: Int, boxCount: Int, onBox: (Int) -> Unit, m: GbaTextMetrics, cell: GbaTextMetrics, modifier: Modifier,
    title: String? = null, tint: Color? = null, slots: Int = 30, tools: (@Composable () -> Unit)? = null, slot: @Composable (BoxSlot, Modifier) -> Unit,
) {
    OptionListWindow(cell, modifier) {
        Column(Modifier.fillMaxSize()) {
            title?.let { PanelHeader(it, cell) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                BoxHeader(
                    name, m, Modifier.weight(1f),
                    onPrev = { onBox((box + boxCount - 1) % boxCount) }, onNext = { onBox((box + 1) % boxCount) }, tint = tint,
                )
                tools?.invoke()
            }
            Spacer(Modifier.height(cell.u * 4))
            val columns = if (slots < 30) 5 else 6
            Column(Modifier.weight(1f).fillMaxWidth()) {
                for (row in 0 until slots / columns) Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (col in 0 until columns) slot(BoxSlot(box, row * columns + col), Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/** The box's colour band (the section colour, lightened over the paper) and the pill's own white. */
private val boxBand: Color get() = androidx.compose.ui.graphics.lerp(OptionColors.listFill, OptionColors.style?.let { OptionColors.tint(it.sectionFill) } ?: OptionColors.headerFill, 0.42f)
private val boxAccent: Color get() = OptionColors.style?.let { OptionColors.tint(it.sectionFill) } ?: OptionColors.headerFill

/** [BoxGrid]'s header: an arrow button, the box's name in a pill on the band with a pointer under it, an arrow button. */
@Composable
private fun BoxHeader(name: String, m: GbaTextMetrics, modifier: Modifier, onPrev: () -> Unit, onNext: () -> Unit, tint: Color? = null) { KeepCaps {
    val u = m.u
    val modern = modernView
    val band = tint?.let { androidx.compose.ui.graphics.lerp(OptionColors.listFill, it, 0.42f) } ?: boxBand
    val accent = tint ?: boxAccent
    val paper = OptionColors.listFill
    Row(
        modifier.height(m.rowHeight * 1.1f)
            .drawBehind {
                val r = if (modern) size.height / 2f else 3 * u.toPx()
                if (modern) drawRoundRect(band, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
                else drawPixelRoundRect(band, radius = r, step = u.toPx())
            }
            .padding(horizontal = u * 2, vertical = u * 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 3),
    ) {
        BoxArrow(left = true, m, accent, paper, onPrev, Modifier.semantics { contentDescription = tr("Previous box") })
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .drawBehind {
                    val px = u.toPx()
                    val r = if (modern) size.height / 2f else 3 * px
                    if (modern) {
                        drawRoundRect(paper, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
                        drawRoundRect(OptionColors.divider, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    } else {
                        drawPixelRoundRect(OptionColors.listLayers.first().first, radius = r, step = px)
                        drawPixelRoundRect(paper, Offset(px, px), Size(size.width - 2 * px, size.height - 2 * px), (r - px).coerceAtLeast(0f), px)
                    }
                    // The pointer under the pill's middle, into the box.
                    val w = 6 * px
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width / 2f - w, size.height - px); lineTo(size.width / 2f + w, size.height - px)
                        lineTo(size.width / 2f, size.height + w * 0.9f); close()
                    }
                    drawPath(path, accent)
                },
            contentAlignment = Alignment.Center,
        ) { GbaText(name, OptionColors.label, OptionColors.labelShadow, m, maxLines = 1) }
        BoxArrow(left = false, m, accent, paper, onNext, Modifier.semantics { contentDescription = tr("Next box") })
    }
}}

/** One of [BoxHeader]'s arrow buttons: a rounded key in the paper's white with the arrow in the band's colour. */
@Composable
private fun BoxArrow(left: Boolean, m: GbaTextMetrics, accent: Color, paper: Color, onClick: () -> Unit, modifier: Modifier) {
    val u = m.u
    val modern = modernView
    val noRipple = remember { MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    Box(
        modifier.fillMaxHeight().aspectRatio(1.3f)
            .gbaFocusRing(focused, if (modern) androidx.compose.foundation.shape.CircleShape else PixelRoundedShape(u * 3))
            .drawBehind {
                val px = u.toPx()
                val r = if (modern) size.height / 2f else 3 * px
                if (modern) drawRoundRect(paper, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
                else {
                    drawPixelRoundRect(OptionColors.listLayers.first().first, radius = r, step = px)
                    drawPixelRoundRect(paper, Offset(px, px), Size(size.width - 2 * px, size.height - 2 * px), (r - px).coerceAtLeast(0f), px)
                }
            }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val icon = if (left) PixelIcons.cursorLeft else PixelIcons.cursorRight
        PixelIcon(icon, accent, Modifier.size(m.lineHeight * 0.8f))
    }
}

/** A Pokémon's party icon from [loader], first frame, pixel-scaled to [size]. An egg is the egg's icon. */
@Composable
internal fun BoxMonIcon(loader: MonIconLoader, mon: SaveMon, size: Dp) =
    LoadedIcon(size, loader, listOf(mon.species, mon.isEgg, mon.form, mon.gender)) { loader.load(mon) }

@Composable
internal fun SpeciesIcon(loader: MonIconLoader, species: Int, size: Dp, egg: Boolean = false) =
    LoadedIcon(size, loader, listOf(species, egg)) { loader.load(species, egg) }

@Composable
private fun LoadedIcon(size: Dp, loader: MonIconLoader, key: List<Any>, load: () -> ImageBitmap?) {
    val bmp by produceState<ImageBitmap?>(null, loader, key) {
        value = withContext(Dispatchers.IO) { runCatching(load).getOrNull()?.let { cropToFirstFrame(it) } }
    }
    Box(Modifier.size(size)) {
        bmp?.let { Image(it, contentDescription = null, modifier = Modifier.size(size), filterQuality = FilterQuality.None) }
    }
}

/** Every save tool's slots ([MonCell]): the Pokémon's names under their sprites, or not (the default, so the sprites are
 * larger). Compose state, one switch for all of them while the app runs. */
object MonCellNames {
    var shown by androidx.compose.runtime.mutableStateOf(false)
}

/** NAMES: shows or hides the names under the sprites in every box grid ([MonCellNames]). */
@Composable
internal fun MonNamesButton(m: GbaTextMetrics) {
    OptionButton(tk("NAMES"), m, onClick = { MonCellNames.shown = !MonCellNames.shown }, emphasis = MonCellNames.shown)
}

/** What a slot shows of its Pokémon: a save's own ([MonCell]) or one of the Vault's. [level] is "" when it has none to show;
 * [icon] draws its sprite at a size, null with no ROM to take it from. */
internal class SlotMon(val label: String, val level: String, val shiny: Boolean, val bad: Boolean = false, val icon: (@Composable (Dp) -> Unit)?)

/** A save's Pokémon in a slot ([SlotCell]). */
@Composable
internal fun MonCell(
    mon: SaveMon?, partyLevel: Int?, m: GbaTextMetrics, modifier: Modifier, icons: MonIconLoader?,
    selected: Boolean, target: Boolean = false, onClick: () -> Unit,
) = SlotCell(
    mon?.let { x ->
        SlotMon(
            monLabel(x), if (x.isBadEgg || x.isEgg) "" else "Lv${partyLevel ?: x.level}", x.isShiny && !x.isEgg && !x.isBadEgg, x.isBadEgg,
            icons?.takeIf { !x.isBadEgg }?.let { loader -> { size -> BoxMonIcon(loader, x, size) } },
        )
    },
    m, modifier, selected, target, onClick,
)

/**
 * One slot: a Pokémon's card - its icon over its name when the ROM gave icons, else its name and level - with the
 * selected one framed in red; an empty slot is an outline (red while a MOVE / trade is looking for a place).
 */
@Composable
internal fun SlotCell(mon: SlotMon?, m: GbaTextMetrics, modifier: Modifier, selected: Boolean, target: Boolean = false, onClick: () -> Unit) {
    val u = m.u
    val noRipple = remember { MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    val sprite = mon?.icon
    // A window it opens (LIVING DEX's) gives the cursor back to it.
    val overlays = LocalOverlayStack.current
    val self = remember { androidx.compose.ui.focus.FocusRequester() }
    Box(
        modifier
            .padding(u * 0.5f)
            .focusRequester(self)
            // The D-pad's cursor: the orange ring, and where it starts (the selected slot) when nothing has it yet.
            .focusStart(selected)
            .gbaFocusRing(focused, PixelRoundedShape(u * 2))
            .drawBehind {
                // No cell frames (the newer games' boxes): each slot a soft round placeholder under its Pokémon (an empty
                // one just the placeholder), red while a MOVE / trade looks for a place, the picked one ringed in red.
                val px = u.toPx()
                val r = 2 * px
                val d = minOf(size.width, size.height) * 0.78f
                val c = Offset(size.width / 2f, size.height / 2f)
                val well = androidx.compose.ui.graphics.lerp(OptionColors.listFill, boxAccent, if (mon != null) 0.12f else 0.18f)
                when {
                    target -> drawCircle(OptionColors.value.copy(alpha = 0.22f), d / 2f, c)
                    // No rim: a solid disc whose last part fades out (the user's call: a soft edge, not the blurry glow of
                    // the first try, so the fade is only the outer fifth).
                    modernView -> drawCircle(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            0f to well, 0.8f to well, 1f to well.copy(alpha = 0f), center = c, radius = d / 2f,
                        ),
                        d / 2f, c,
                    )
                    else -> {
                        // RETRO: a stepped disc in whole pixels, its colour flat, softened by a ring a pixel wider at half
                        // its strength.
                        val side = (d / px).toInt().coerceAtLeast(4) * px
                        val outer = side + 2 * px
                        drawPixelRoundRect(well.copy(alpha = well.alpha * 0.45f), Offset(c.x - outer / 2f, c.y - outer / 2f), Size(outer, outer), outer / 2f, px)
                        drawPixelRoundRect(well, Offset(c.x - side / 2f, c.y - side / 2f), Size(side, side), side / 2f, px)
                    }
                }
                if (selected) {
                    if (modernView) drawRoundRect(OptionColors.value, cornerRadius = androidx.compose.ui.geometry.CornerRadius(6 * px), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * px))
                    else drawPixelRoundFrame(OptionColors.value, Offset.Zero, size, r, 1.5f * px)
                }
            }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = { overlays?.lastClicked = self; onClick() })
            .padding(horizontal = u * 2, vertical = u * 2),
        contentAlignment = if (sprite != null) Alignment.Center else Alignment.CenterStart,
    ) {
        if (mon == null) return@Box
        val level = mon.level
        if (sprite != null && !MonCellNames.shown) BoxWithConstraints(Modifier.fillMaxSize()) {
            // Names hidden: the sprite as large as the slot lets it be, the level and shiny star in its top-right corner.
            val iconSize = minOf(maxHeight, maxWidth).coerceAtLeast(m.lineHeight)
            // A slot as small as its sprite (a low screen) has no room for the level: it broke over two lines.
            val levelFits = maxWidth >= m.lineHeight * 2.2f
            Box(Modifier.align(Alignment.Center)) { sprite(iconSize) }
            Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
                if (level.isNotEmpty() && levelFits) GbaText(level, OptionColors.value, OptionColors.valueShadow, m)
                if (mon.shiny) PixelIcon(PixelIcons.sparkle, OptionColors.favorite, Modifier.size(m.lineHeight * 0.7f))
            }
        } else if (sprite != null) BoxWithConstraints {
            // The icon with its level beside it, the name under both; the icon takes what the name's line leaves
            // (up to 2 lines' height: 2x on the Thor).
            val iconSize = (maxHeight - m.lineHeight).coerceIn(m.lineHeight, m.lineHeight * 2)
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    sprite(iconSize)
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        if (level.isNotEmpty()) GbaText(level, OptionColors.value, OptionColors.valueShadow, m)
                        if (mon.shiny) PixelIcon(PixelIcons.sparkle, OptionColors.favorite, Modifier.size(m.lineHeight * 0.7f))
                    }
                }
                GbaText(mon.label, OptionColors.label, OptionColors.labelShadow, m)
            }
        } else Column {
            GbaText(mon.label, if (mon.bad) OptionColors.muted else OptionColors.label, OptionColors.labelShadow, m)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (level.isNotEmpty()) GbaText(level, OptionColors.value, OptionColors.valueShadow, m)
                if (mon.shiny) PixelIcon(PixelIcons.sparkle, OptionColors.favorite, Modifier.size(m.lineHeight * 0.7f))
            }
        }
    }
}

/** What PC BOXES lets you change: not an egg, not a Bad Egg. */
internal fun editableMon(mon: SaveMon): Boolean = !mon.isEmpty && !mon.isBadEgg && !mon.isEgg

/** A trainer ID as the game prints it, five digits. (Not String.format around names: the games' charset has a %.) */
internal fun id5(id: Int): String = id.toString().padStart(5, '0')

internal fun caps(s: String): String = buildString(s.length) { for (c in s) append(if (c == 'é') c else c.uppercaseChar()) }

internal fun speciesLabel(id: Int, game: SaveGameData = Gen3GameData): String = game.speciesName(id)?.let(::caps) ?: "#$id"

/** The nickname as the game shows it, else the species' name (a Japanese Gen 3 game's kana the Western table can't read,
 * or a translated ROM's own character set, which decodes to junk like "ÉóÉpÉõ": [readsAsText]). */
internal fun monLabel(mon: SaveMon): String = when {
    mon.isBadEgg -> tk("BAD EGG")
    mon.isEgg -> tk("EGG")
    else -> mon.nickname?.takeIf { it.readsAsText() } ?: speciesLabel(mon.species, mon.game)
}

/** An item's name in [game]'s words, in capitals. */
internal fun itemLabel(game: SaveGameData, id: Int): String = game.itemName(id)?.let(::caps) ?: "#$id"
