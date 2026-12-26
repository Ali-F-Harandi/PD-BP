package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.natureName
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.SaveCollection
import com.pokedaisy.app.companion.data.save.Vault
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultCard
import com.pokedaisy.app.companion.data.save.VaultMon
import com.pokedaisy.app.companion.data.save.VaultSort
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** The Vault's box colours ([VaultBook.BOX_COLOURS] of them), our own, and their names for the pick-list. */
private val BOX_TINTS = listOf(
    "RED" to Color(0xFFD9534A), "ORANGE" to Color(0xFFE58A34), "YELLOW" to Color(0xFFD8B02C), "LIME" to Color(0xFF8CBF3F),
    "GREEN" to Color(0xFF3FA35B), "TEAL" to Color(0xFF2FA39A), "SKY" to Color(0xFF45A6DE), "BLUE" to Color(0xFF3F6FDC),
    "INDIGO" to Color(0xFF5B55C9), "PURPLE" to Color(0xFF9556C6), "PINK" to Color(0xFFDC6BA4), "GREY" to Color(0xFF7D8798),
)

internal fun boxTint(colour: Int): Color = OptionColors.tint(BOX_TINTS[colour].second)

@Composable
fun VaultScreen(
    state: VaultState, m: GbaTextMetrics, onBack: () -> Unit, onSave: () -> Unit, onGame: (String) -> Unit,
    gameIcons: MonIconLoader? = null, icons: VaultIcons? = null,
    onExport: () -> Unit = {}, onImport: () -> Unit = {},
    /** Null where the Vault's folder can't be changed. */
    onFolder: (() -> Unit)? = null,
    /** LIVING DEX's missing species. */
    shadows: DexIcons? = null,
) {
    state.livingDex?.let { dex ->
        // A save's own sprites too: the game's loader by the save's home isn't known here, so by number like the missing ones.
        LivingDexScreen(dex, m, onBack = { state.back(onBack) }, icon = { e, size -> LivingIcon(e, size, icons, shadows) }, shadows = shadows) { state.goTo(it, onGame) }
        return
    }
    val small = rememberGbaTextMetrics(textScale = 1f)
    val cell = rememberGbaTextMetrics(textScale = 0.8f)
    val game = state.game
    val book = state.book
    val saving = state.saving
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A low screen (the RG DS): the party is a page of the game's boxes, no titles over the two, so the slots keep their size.
        val low = maxHeight < 400.dp && maxWidth > maxHeight
        val gap = if (low) m.u * 2 else m.u * 4
        AppBackdrop()
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            ToolHeader(tk("VAULT"), "VAULT", m, trailing = if (low && game != null) game.title else tr("{0} POKéMON", book.size), onBack = { if (!saving) state.back(onBack) })
            Spacer(Modifier.height(gap))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth > maxHeight * 1.1f
                if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    GamePane(state, m, cell, small, gameIcons, Modifier.weight(1f).fillMaxHeight(), low, onGame)
                    VaultPane(state, m, cell, small, icons, Modifier.weight(1f).fillMaxHeight(), low)
                } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    VaultPane(state, m, cell, small, icons, Modifier.weight(0.9f).fillMaxWidth(), low = false)
                    GamePane(state, m, cell, small, gameIcons, Modifier.weight(1.1f).fillMaxWidth(), low = false, onGame)
                }
            }
            Spacer(Modifier.height(gap))
            VaultBar(state, m, if (low) cell else small, saving, game != null)
        }
        VaultOverlays(state, m, small, icons, onBack, onSave, onGame, onExport, onImport, onFolder)
    }
}

/** The hint and the buttons: in one row, or the hint over them on a phone held upright. */
@Composable
private fun VaultBar(state: VaultState, m: GbaTextMetrics, small: GbaTextMetrics, saving: Boolean, hasGame: Boolean) {
    val inVault = state.picksVault.size
    val inGame = state.picksGame.size
    // One picked: its rules are known before anything moves. Several: each one's own answer comes with the move.
    val blocker = remember(state.revision, state.picksVault.toList(), state.picksGame.toList(), hasGame) { state.blocker }
    val hint = (if (saving) null else state.notice ?: blocker) ?: when {
        saving -> tr("Saving…")
        state.opening -> tr("Reading the save…")
        inGame > 0 -> tr("DEPOSIT, or tap an empty slot in the Vault")
        inVault > 0 && hasGame -> tr("WITHDRAW, or tap an empty slot in the game's PC")
        inVault > 0 -> tr("Pick a game to WITHDRAW to, or tap an empty slot to move it there")
        state.several -> tr("Tap as many as you like, or ALL for the whole box")
        state.changed -> tr("Not saved yet")
        state.goesWithApp && state.book.size > 0 ->
            if (state.hasFolders) tr("Uninstalling PokeDaisy deletes this Vault: give it a folder of its own in MORE")
            else tr("Deleting PokeDaisy deletes this Vault: EXPORT in MORE keeps a copy")
        else -> tr("Tap a Pokémon to pick it")
    }
    val warn = state.notice == null && blocker != null
    val text: @Composable (Modifier) -> Unit = { mod ->
        // Two lines' room always, so the boxes above don't jump as it changes.
        Box(mod.height(small.lineHeight * 2), contentAlignment = Alignment.CenterStart) {
            GbaText(hint, if (warn) OptionColors.value else OptionColors.onBackdrop, if (warn) OptionColors.valueShadow else OptionColors.onBackdropShadow, small, maxLines = 2)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 560.dp
        val buttons: @Composable (Modifier, Int) -> Unit = { mod, pad ->
            val bm = if (narrow) small else m
            OptionButton(
                if (inVault > 0) tk("WITHDRAW") else tk("DEPOSIT"), bm, onClick = { if (inVault > 0) state.withdraw() else state.deposit() }, mod,
                emphasis = true, enabled = !saving && hasGame && inVault + inGame > 0 && blocker == null, sidePadding = pad,
            )
            OptionButton(tk("PICK SEVERAL"), bm, onClick = { state.several = !state.several; if (!state.several) state.clearPicks(); state.notice = null }, mod,
                emphasis = state.several, enabled = !saving, sidePadding = pad)
            OptionButton(tk("MORE"), bm, onClick = { state.over = VaultState.Over.More }, mod, enabled = !saving, sidePadding = pad)
            OptionButton(tk("SAVE"), bm, onClick = { state.over = VaultState.Over.Save }, mod, emphasis = true, enabled = state.changed && !saving, sidePadding = pad)
        }
        if (narrow) Column(verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
            text(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 3)) { buttons(Modifier, 5) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
            text(Modifier.weight(1f))
            buttons(Modifier, 8)
        }
    }
}

/** The game: its party over its box, or why there's none yet. */
@Composable
private fun GamePane(
    state: VaultState, m: GbaTextMetrics, cell: GbaTextMetrics, small: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier, low: Boolean, onGame: (String) -> Unit,
) {
    val game = state.game
    if (game == null) {
        OptionListWindow(m, modifier) {
            Column(Modifier.fillMaxSize().padding(m.u * 6), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val games = state.games
                val text = when {
                    state.opening -> tr("Reading the save…")
                    games == null -> tr("Looking at your games' saves…")
                    games.isEmpty() -> tr("No game here has a save the Vault can open. Save once in a game first.")
                    state.book.size == 0 -> tr("The Vault keeps Pokémon outside your games. Pick a game to bring some in.")
                    else -> tr("Pick a game to bring Pokémon in or take them out.")
                }
                if (state.opening || games == null) { RockingPokeBall(Modifier.size(m.lineHeight * 1.6f)); Spacer(Modifier.height(m.u * 4)) }
                GbaText(text, OptionColors.label, OptionColors.labelShadow, m, maxLines = Int.MAX_VALUE)
                if (!games.isNullOrEmpty() && !state.opening) {
                    Spacer(Modifier.height(m.u * 6))
                    OptionButton(tk("PICK A GAME"), m, onClick = { state.over = VaultState.Over.Games }, Modifier.focusLanding(Unit, take = false), emphasis = true)
                }
            }
        }
        return
    }
    val data = remember(state.revision, game) { game.editor.data }
    // A game just picked: the D-pad goes on from its first Pokémon, not from the Vault's side.
    val landing = Modifier.focusLanding(state.gameKey, take = true)
    val tools: @Composable () -> Unit = {
        if (state.several && !(low && state.partyPage)) OptionButton(tk("ALL"), small, onClick = { state.wholeBox(vault = false) }, sidePadding = 4)
        // A low screen has room for one of them beside the box's name.
        if (!low || !state.several || state.partyPage) OptionButton(tk("GAME"), small, enabled = !state.saving, onClick = { state.over = VaultState.Over.Games }, sidePadding = 4)
    }
    if (low) {
        // The party, then the PC's boxes.
        val page = if (state.partyPage) 0 else state.boxGame + 1
        BoxFrame(
            if (page == 0) tr("PARTY") else data.boxName(page - 1).ifBlank { "BOX $page" }, page, data.boxCount + 1,
            { state.partyPage = it == 0; if (it > 0) state.boxGame = it - 1 }, m, cell, modifier, slots = if (page == 0) 30 else data.game.traits.boxSlots, tools = tools,
        ) { at, slot ->
            val mod = if (at.slot == 0) slot.then(landing) else slot
            val ref = if (page == 0) MonRef.Party(at.slot) else MonRef.Pc(BoxSlot(page - 1, at.slot))
            val party = if (page == 0) data.partyMons.getOrNull(at.slot) else null
            if (page == 0 && at.slot >= 6) Box(mod)
            else MonCell(if (page == 0) party?.mon else data.boxMons(page - 1)[at.slot].takeIf { !it.isEmpty }, party?.level, cell, mod, icons,
                selected = ref in state.picksGame, onClick = { state.tapGame(ref) })
        }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
        PartyStrip(
            data, cell, icons, Modifier.fillMaxWidth(), columns = 6, title = tr("{0} · PARTY", game.title),
            selected = { it in state.picksGame }, target = { false }, onTap = { state.tapGame(it) }, first = landing,
        )
        BoxGrid(
            data, state.boxGame, { state.boxGame = it }, m, cell, icons, Modifier.weight(1f).fillMaxWidth(),
            selected = { MonRef.Pc(it) in state.picksGame }, target = { false }, onTap = { state.tapGame(MonRef.Pc(it)) },
            tools = tools,
        )
    }
}

/** One of the Vault's boxes, in its colour. */
@Composable
private fun VaultPane(state: VaultState, m: GbaTextMetrics, cell: GbaTextMetrics, small: GbaTextMetrics, icons: VaultIcons?, modifier: Modifier, low: Boolean) {
    val book = state.book
    val box = state.boxVault.coerceIn(0, book.boxes.lastIndex)
    BoxFrame(
        boxLabel(book, box), box, book.boxes.size, { state.boxVault = it }, m, cell, modifier,
        title = if (low) null else tr("THE VAULT · {0} of {1}", box + 1, book.boxes.size), tint = boxTint(book.boxes[box].colour),
        tools = { if (state.several) OptionButton(tk("ALL"), small, onClick = { state.wholeBox(vault = true) }, sidePadding = 4) },
    ) { at, mod ->
        val card = book.stored(at)?.card
        SlotCell(
            card?.let { c ->
                SlotMon(cardLabel(c), if (c.egg) "" else "Lv${c.level}", c.shiny && !c.egg, icon = icons?.let { l -> { size -> VaultMonIcon(l, book.mon(at)!!, size) } })
            },
            cell, mod, selected = at in state.picksVault, onClick = { state.tapVault(at) },
        )
    }
}

/** [mon]'s sprite at [size]; its number where no ROM of the player's has one. */
@Composable
internal fun VaultMonIcon(loader: VaultIcons, mon: VaultMon, size: Dp) {
    val key = mon.card
    // Null: still looking. An empty one: there's none.
    val found by produceState<Pair<VaultCard, ImageBitmap?>?>(null, loader, key) {
        value = key to withContext(Dispatchers.IO) { runCatching { loader.load(mon) }.getOrNull()?.let { cropToFirstFrame(it) } }
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val now = found?.takeIf { it.first == key } ?: return@Box
        val bmp = now.second
        if (bmp != null) Image(bmp, contentDescription = null, modifier = Modifier.size(size), filterQuality = FilterQuality.None)
        else GbaText(cardLabel(key).take(6), OptionColors.label, OptionColors.labelShadow, rememberGbaTextMetrics(textScale = 0.8f))
    }
}

@Composable
private fun VaultOverlays(
    state: VaultState, m: GbaTextMetrics, small: GbaTextMetrics, icons: VaultIcons?,
    onBack: () -> Unit, onSave: () -> Unit, onGame: (String) -> Unit, onExport: () -> Unit, onImport: () -> Unit, onFolder: (() -> Unit)?,
) {
    val close = { state.over = null }
    val book = state.book
    when (val o = state.over) {
        null -> {}
        VaultState.Over.Games -> {
            val games = state.games.orEmpty()
            OptionSelector(
                tk("PICK A GAME"), games.map { it.key }, state.gameKey.orEmpty(), { k -> games.first { it.key == k }.title }, m,
                onPick = { close(); if (it != state.gameKey) onGame(it) }, onDismiss = close,
            )
        }
        VaultState.Over.More -> MoreMenu(state, m, close, onExport, onImport, onFolder)
        VaultState.Over.Save -> {
            val games = state.desk.changedGames.values.joinToString(", ") { it.title }
            OptionConfirm(
                title = tk("SAVE CHANGES?"),
                message = if (games.isEmpty()) tr("The Vault is written, and a copy of it kept.")
                    else tr("The Vault and these saves are written together, each backed up first: {0}. If one can't be written, none is, so no Pokémon is lost or copied. The games start from their saves next time, not from a resume state.", games),
                confirmLabel = tk("SAVE"), m = m, onDismiss = close, onConfirm = { close(); onSave() },
            )
        }
        VaultState.Over.Discard -> OptionConfirm(
            title = tk("DISCARD CHANGES?"), message = tr("Your changes aren't saved. Leave without saving them?"),
            confirmLabel = tk("DISCARD"), m = m, onDismiss = close, onConfirm = { close(); onBack() },
        )
        VaultState.Over.Release -> {
            val one = state.picksVault.singleOrNull()?.let { book.stored(it)?.card }
            OptionConfirm(
                title = tk("RELEASE?"),
                message = if (one != null) tr("{0} leaves the Vault. TAKEN OUT still has it, if you change your mind.", cardLabel(one))
                    else tr("{0} Pokémon leave the Vault. TAKEN OUT still has them, if you change your mind.", state.picksVault.size),
                confirmLabel = tk("RELEASE"), m = m, onDismiss = close, onConfirm = { state.release() },
            )
        }
        VaultState.Over.BoxName -> NamePicker(
            tk("BOX NAME"), book.boxes[state.boxVault].name, VaultBook.BOX_NAME_MAX, m, close, encodable = { true },
        ) { state.setBox(name = it) }
        VaultState.Over.BoxColour -> OptionSelector(
            tk("THIS BOX'S COLOR"), BOX_TINTS.indices.toList(), book.boxes[state.boxVault].colour, { tk(BOX_TINTS[it].first) }, m,
            onPick = { state.setBox(colour = it) }, onDismiss = close,
            labelIcon = { c -> { Box(Modifier.fillMaxSize().drawBehind { drawPixelRoundRect(boxTint(c), radius = 2 * m.u.toPx(), step = m.u.toPx()) }) } },
        )
        is VaultState.Over.Stayed -> StayedWindow(o, m, small, close)
        is VaultState.Over.Page -> VaultMonPage(state, o.at, m, small, icons, close)
        VaultState.Over.TakenOut -> TakenOutWindow(state, m, icons, close)
        VaultState.Over.Find -> FindWindow(state, m, icons, close)
        VaultState.Over.Sort -> OptionSelector(
            tk("SORT"), VaultSort.Order.entries, null, { orderLabel(it!!) }, m, onPick = { state.askSort(it!!) }, onDismiss = close,
            subtitle = { if (it == VaultSort.Order.LIVING_DEX) tr("One of each at its Pokédex number, with gaps for the missing") else null },
        )
        is VaultState.Over.SortHow -> SortHowWindow(state, o, m, small, close)
        is VaultState.Over.PutBack -> {
            val name = cardLabel(o.out.card)
            val where = state.savesWith(o.out.card)
            val again = { state.over = VaultState.Over.TakenOut }
            when {
                state.saves == null -> OptionConfirm(tk("PUT BACK?"), tr("Still reading your games' saves, to see where {0} is. Try again in a moment.", name), tk("OK"), m, again, again, cancelLabel = null)
                where.isNotEmpty() -> OptionConfirm(tk("PUT BACK?"), tr("{0} is in {1}. Pick that game and DEPOSIT it, or there would be two.", name, where.joinToString(", ")), tk("OK"), m, again, again, cancelLabel = null)
                else -> OptionConfirm(
                    title = tk("PUT BACK?"), message = tr("{0} isn't in any save here. It comes back to the Vault just as it left.", name),
                    confirmLabel = tk("PUT BACK"), m = m, onDismiss = again, onConfirm = { state.putBack(o.out) },
                )
            }
        }
    }
}

@Composable
private fun MoreMenu(state: VaultState, m: GbaTextMetrics, close: () -> Unit, onExport: () -> Unit, onImport: () -> Unit, onFolder: (() -> Unit)?) {
    OptionOverlay(close, Modifier.widthIn(min = 360.dp, max = 560.dp)) {
        Column {
            OptionTitleWindow(tk("MORE"), m, onBack = close)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val one = state.picksVault.singleOrNull()
                    if (one != null) OptionLine(tk("SEE"), null, false, m, divider = true, chevron = true,
                        subtitle = tr("Where it came from and where it can go")) { state.over = VaultState.Over.Page(one) }
                    if (state.picksVault.isNotEmpty()) OptionLine(tk("RELEASE"), null, false, m, divider = true) { state.over = VaultState.Over.Release }
                    OptionLine(tk("FIND"), null, false, m, divider = true, chevron = true, enabled = state.book.size > 0, subtitle = tr("By name, in every box")) { state.over = VaultState.Over.Find }
                    OptionLine(tk("LIVING DEX"), null, false, m, divider = true, chevron = true, subtitle = tr("Every kind you have, here or in a save, and what's missing")) { state.openLivingDex() }
                    OptionLine(tk("SORT"), null, false, m, divider = true, chevron = true, enabled = state.book.size > 0) { state.over = VaultState.Over.Sort }
                    if (state.canUndoSort) OptionLine(tk("UNDO SORT"), null, false, m, divider = true, subtitle = tr("Everyone back where they were")) { state.undoSort() }
                    OptionLine(tk("UNDO ALL"), null, false, m, divider = true, enabled = state.changed, subtitle = tr("Back to how it was last saved")) { close(); state.undoAll() }
                    OptionLine(tk("BOX NAME"), null, false, m, divider = true, chevron = true) { state.over = VaultState.Over.BoxName }
                    OptionLine(tk("THIS BOX'S COLOR"), null, false, m, divider = true, chevron = true) { state.over = VaultState.Over.BoxColour }
                    OptionLine(tk("NAMES"), if (MonCellNames.shown) tk("ON") else tk("OFF"), false, m, divider = true) { MonCellNames.shown = !MonCellNames.shown }
                    OptionLine(tk("TAKEN OUT"), state.book.out.size.toString(), false, m, divider = true, chevron = true,
                        subtitle = tr("Everything that left the Vault, to put back if it got lost")) { state.over = VaultState.Over.TakenOut }
                    OptionLine(tk("EXPORT"), null, false, m, divider = true, enabled = !state.changed,
                        subtitle = if (state.changed) tr("Save your changes first") else tr("A copy of the whole Vault as one file")) { close(); onExport() }
                    OptionLine(tk("IMPORT"), null, false, m, divider = onFolder != null, subtitle = tr("Adds the Pokémon of an exported file that aren't here")) { close(); onImport() }
                    onFolder?.let { pick ->
                        OptionLine(tk("VAULT FOLDER"), null, false, m, chevron = true, enabled = !state.changed,
                            subtitle = if (state.changed) tr("Save your changes first") else if (state.goesWithApp) tr("In the app's own files: an uninstall deletes it") else state.place) { close(); pick() }
                    }
                }
            }
        }
    }
}

internal fun orderLabel(o: VaultSort.Order): String = when (o) {
    VaultSort.Order.NUMBER -> tk("BY NUMBER")
    VaultSort.Order.LEVEL -> tk("BY LEVEL")
    VaultSort.Order.GAME -> tk("BY GAME")
    VaultSort.Order.LIVING_DEX -> tk("LIVING DEX")
}

/** What a sort does before it does it: this box or all of them, or a living dex with its counts. */
@Composable
private fun SortHowWindow(state: VaultState, o: VaultState.Over.SortHow, m: GbaTextMetrics, small: GbaTextMetrics, close: () -> Unit) {
    val dex = o.dex
    if (dex != null) {
        OptionConfirm(
            title = tk("SORT AS A LIVING DEX?"),
            message = listOfNotNull(
                tr("{0} kinds go to their place in boxes 1 to {1}, with {2} gaps for the missing.", dex.placed, dex.boxes, dex.gaps),
                if (dex.spare > 0) tr("The other {0} go in the boxes after.", dex.spare) else null,
                tr("Box names stay as they are. You can undo it."),
            ).joinToString(" "),
            confirmLabel = tk("SORT"), m = m, onDismiss = close, onConfirm = { state.sort(o.order, box = false) },
        )
        return
    }
    OptionOverlay(close, Modifier.widthIn(max = 520.dp)) {
        Column {
            OptionTitleWindow(orderLabel(o.order), m, onBack = close)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    OptionLine(tk("THIS BOX"), boxLabel(state.book, state.boxVault), false, m, divider = true, enabled = state.book.count(state.boxVault) > 0) { state.sort(o.order, box = true) }
                    OptionLine(tk("EVERY BOX"), null, false, m, subtitle = tr("From box 1 on, with no gaps")) { state.sort(o.order, box = false) }
                }
            }
        }
    }
}

/** FIND: the Vault's Pokémon by name; a tap goes to its box with it picked. */
@Composable
private fun FindWindow(state: VaultState, m: GbaTextMetrics, icons: VaultIcons?, close: () -> Unit) {
    val found = remember(state.revision, state.query) { state.found() }
    OptionOverlay(close, Modifier.widthIn(max = 680.dp)) {
        Column {
            OptionTitleWindow(tk("FIND"), m, trailing = found.size.toString(), onBack = close)
            Spacer(Modifier.height(m.u * 4))
            OptionTextField(state.query, { state.query = it.take(12) }, m, Modifier.fillMaxWidth(), placeholder = tr("A name or a species"), leadingIcon = PixelIcons.search)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                // As tall whatever is found: the field stays at the top, with the first ones in sight over the keyboard.
                if (found.isEmpty()) Box(Modifier.fillMaxWidth().height(600.dp)) {
                    GbaText(tr("No Pokémon like that in the Vault."), OptionColors.muted, OptionColors.mutedShadow, m, Modifier.padding(m.u * 4))
                } else LazyColumn(Modifier.height(600.dp)) {
                    items(found.size) { i ->
                        val k = found[i]
                        val card = k.mon.card
                        OptionLine(
                            cardLabel(card), if (card.egg) null else tr("Lv{0}", card.level), false, m, labelWeight = 0.75f, divider = true, stripe = i % 2 == 1,
                            valueBadge = if (card.shiny && !card.egg) tk("SHINY") else null,
                            subtitle = listOfNotNull(boxLabel(state.book, k.at.box), caps(card.speciesName).takeIf { !card.egg && it != cardLabel(card) }, k.mon.source.title).joinToString(" · "),
                            leading = icons?.let { l -> { VaultMonIcon(l, k.mon, m.rowHeight) } },
                        ) { state.goTo(k.at) }
                    }
                }
            }
        }
    }
}

/** One of LIVING DEX's Pokémon: the Vault's as it's drawn there, a save's by its number. */
@Composable
private fun LivingIcon(e: SaveCollection.Entry, size: Dp, icons: VaultIcons?, byNumber: DexIcons?) {
    when (e) {
        is SaveCollection.Kept -> if (icons != null) VaultMonIcon(icons, e.mon, size)
        is SaveCollection.Item -> if (byNumber != null) DexIcon(byNumber, e.national, size)
    }
}

/** The ones a move left where they were, each with its reason. */
@Composable
private fun StayedWindow(o: VaultState.Over.Stayed, m: GbaTextMetrics, small: GbaTextMetrics, close: () -> Unit) {
    OptionOverlay(close, Modifier.widthIn(max = 560.dp)) {
        Column {
            OptionTitleWindow(tk("THESE STAYED"), m, onBack = close)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        // One reason, everyone it goes for.
                        for ((why, them) in o.left.groupBy { it.why }) {
                            GbaText(them.joinToString(", ") { cardLabel(it.card) }, OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE)
                            GbaText(why, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE)
                        }
                    }
                    OptionButton(tk("OK"), m, onClick = close, modifier = Modifier.fillMaxWidth().padding(m.u * 4), focusStart = true)
                }
            }
        }
    }
}

/** A stored Pokémon, to look at: who it is, where it came from, and every game here with whether it could go there. */
@Composable
private fun VaultMonPage(state: VaultState, at: BoxSlot, m: GbaTextMetrics, small: GbaTextMetrics, icons: VaultIcons?, close: () -> Unit) {
    val stored = state.book.stored(at) ?: return
    val mon = state.book.mon(at) ?: return
    val card = stored.card
    OptionOverlay(close, Modifier.widthIn(max = 680.dp)) {
        Column {
            OptionTitleWindow(cardLabel(card), m, trailing = if (card.egg) null else "Lv${card.level}", onBack = close)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(m.u * 4)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (icons != null) { VaultMonIcon(icons, mon, m.lineHeight * 3); Spacer(Modifier.width(m.u * 6)) }
                        Column(Modifier.weight(1f)) {
                            if (!card.egg) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GbaText(buildString { if (card.national > 0) append("No.${card.national.toString().padStart(3, '0')} "); append(caps(card.speciesName)) },
                                        OptionColors.value, OptionColors.valueShadow, m, Modifier.weight(1f, fill = false))
                                    CardMarks(card, m)
                                }
                            }
                            GbaText(tr("From {0}, here since {1}", mon.source.title, stored.since), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 2)
                        }
                    }
                    Spacer(Modifier.height(m.u * 4))
                    if (!card.egg) {
                        Fact(tk("TRAINER"), "${card.otName} · ${tr("ID No.")} ${id5(card.otTid)}", small)
                        if (!card.gameBoy) Fact(tk("NATURE"), caps(natureName(card.nature)), small)
                        Fact(tk("MOVES"), card.moves.joinToString(", "), small)
                    }
                    val also = remember(state.revision, state.saves) { state.savesWith(card) }
                    if (also.isNotEmpty()) Fact(tk("ALSO IN"), also.joinToString(", "), small)
                    Spacer(Modifier.height(m.u * 4))
                    GbaText(tr("WHERE IT CAN GO"), OptionColors.value, OptionColors.valueShadow, small)
                    Separator(m)
                    val saves = state.saves
                    if (saves == null) GbaText(tr("Reading your saves…"), OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(m.u * 2))
                    else {
                        val today = state.today()
                        val rows = remember(state.revision, saves, card) {
                            saves.map { (key, side) -> (state.desk.game(key) ?: side) }.map { it.title to Vault.withdrawBlocker(mon, it, state.gen4(), today) }.sortedBy { it.second != null }
                        }
                        for ((title, why) in rows) Column(Modifier.fillMaxWidth().padding(horizontal = m.u * 2, vertical = m.u * 1.5f)) {
                            Row {
                                GbaText(title, if (why == null) OptionColors.label else OptionColors.muted, if (why == null) OptionColors.labelShadow else OptionColors.mutedShadow, small, Modifier.weight(1f))
                                GbaText(if (why == null) tr("YES") else tr("NO"), if (why == null) OptionColors.value else OptionColors.muted, if (why == null) OptionColors.valueShadow else OptionColors.mutedShadow, small)
                            }
                            why?.let { GbaText(it, OptionColors.muted, OptionColors.mutedShadow, rememberGbaTextMetrics(textScale = 0.8f), maxLines = Int.MAX_VALUE) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardMarks(card: VaultCard, m: GbaTextMetrics) {
    val size = m.lineHeight * 0.8f
    when (card.gender) {
        Gen3Gender.MALE -> { Spacer(Modifier.width(m.u * 2)); PixelIcon(PixelIcons.male, GENDER_BLUE, Modifier.size(size)) }
        Gen3Gender.FEMALE -> { Spacer(Modifier.width(m.u * 2)); PixelIcon(PixelIcons.female, GENDER_RED, Modifier.size(size)) }
        Gen3Gender.GENDERLESS -> {}
    }
    if (card.shiny) { Spacer(Modifier.width(m.u * 2)); PixelIcon(PixelIcons.sparkle, OptionColors.favorite, Modifier.size(size)) }
}

@Composable
private fun Fact(label: String, value: String, m: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth().padding(vertical = m.u * 0.5f)) {
        GbaText(tr(label), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(0.3f))
        GbaText(value, OptionColors.value, OptionColors.valueShadow, m, Modifier.weight(0.7f), maxLines = 3)
    }
}

/** Everything that left, newest first; a tap asks to put one back. */
@Composable
private fun TakenOutWindow(state: VaultState, m: GbaTextMetrics, icons: VaultIcons?, close: () -> Unit) {
    val out = state.book.out
    OptionOverlay(close, Modifier.widthIn(max = 680.dp)) {
        Column {
            OptionTitleWindow(tk("TAKEN OUT"), m, trailing = out.size.toString(), onBack = close)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                if (out.isEmpty()) GbaText(tr("Nothing has left the Vault yet."), OptionColors.muted, OptionColors.mutedShadow, m, Modifier.padding(m.u * 4))
                else LazyColumn(Modifier.heightIn(max = 600.dp)) {
                    items(out.size) { i ->
                        val o = out[i]
                        OptionLine(
                            cardLabel(o.card), if (o.card.egg) null else tr("Lv{0}", o.card.level), false, m, labelWeight = 0.75f, divider = true, stripe = i % 2 == 1,
                            subtitle = if (o.released) tr("Released {0}", o.on) else tr("To {0}, {1}", o.toTitle, o.on),
                            leading = icons?.let { l -> { VaultMonIcon(l, state.desk.book.mon(o), m.rowHeight) } },
                        ) { state.over = VaultState.Over.PutBack(o) }
                    }
                }
            }
        }
    }
}

/** Why the Vault didn't open, and what can be done about it. */
enum class VaultProblem { MISSING, DAMAGED, NEWER, NO_ACCESS }

@Composable
fun VaultProblemScreen(problem: VaultProblem, place: String, m: GbaTextMetrics, onBack: () -> Unit, onRetry: () -> Unit, onFolder: (() -> Unit)?, onAccess: (() -> Unit)?, onStartOver: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            ToolHeader(tk("VAULT"), "VAULT", m, onBack = onBack)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val text = when (problem) {
                        VaultProblem.MISSING -> if (onFolder == null) tr("Your Vault isn't in PokeDaisy's folder any more: {0}. If you moved it, put it back and try again.", place)
                            else tr("Your Vault isn't where it was: {0}. If it's on an SD card, put the card back in. If you moved it, pick its folder.", place)
                        VaultProblem.DAMAGED -> tr("The Vault's file can't be read, and neither can any of its copies: {0}. The app leaves them as they are.", place)
                        VaultProblem.NEWER -> tr("This Vault was written by a newer PokeDaisy. Update the app to open it. Nothing in it is changed.")
                        VaultProblem.NO_ACCESS -> if (onFolder == null) tr("The app can't open the Vault's folder: {0}.", place) else tr("The app can't open the Vault's folder: {0}. Allow access to all files, or pick another folder.", place)
                    }
                    GbaText(text, OptionColors.label, OptionColors.labelShadow, m, Modifier.padding(m.u * 4), maxLines = Int.MAX_VALUE)
                    if (problem != VaultProblem.NEWER) {
                        if (problem == VaultProblem.NO_ACCESS && onAccess != null) OptionLine(tk("ALLOW ACCESS"), null, false, m, divider = true) { onAccess() }
                        OptionLine(tk("TRY AGAIN"), null, false, m, divider = true) { onRetry() }
                        onFolder?.let { pick -> OptionLine(tk("PICK ITS FOLDER"), null, false, m, divider = true, chevron = true) { pick() } }
                        if (problem != VaultProblem.NO_ACCESS) OptionLine(tk("START A NEW VAULT"), null, false, m) { sure = true }
                    }
                }
            }
        }
        if (sure) OptionConfirm(
            title = tk("START A NEW VAULT?"), message = tr("An empty Vault starts here. A file that's there now is kept beside it, not deleted."),
            confirmLabel = tk("START"), m = m, onDismiss = { sure = false }, onConfirm = { sure = false; onStartOver() },
        )
    }
}
