package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.save.Gen8SaveFile
import com.pokedaisy.app.companion.data.save.Gen8SaveViewer
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/** LOOK AT A SAVE before a save is open. */
sealed class SaveViewPick {
    /** Which file: [said] is why the last one didn't open. */
    class Ask(val said: String? = null) : SaveViewPick()
    data object Reading : SaveViewPick()
    /** A folder held several: their places in it. */
    class Found(val places: List<String>) : SaveViewPick()
}

/** The SAVE EDITOR's pages on [viewer]'s save; a file the game itself would call damaged says so. */
fun saveViewState(viewer: Gen8SaveViewer): PcBoxesState = PcBoxesState(viewer).also {
    if (!viewer.file.intact) it.notice = tr("This save is damaged, or was changed outside the game")
}

/** TOOLS > LOOK AT A SAVE: the file or folder to open, or a folder's saves to pick from. [onFolder] null: the host picks files only. */
@Composable
fun SaveViewPicker(
    state: SaveViewPick, m: GbaTextMetrics, onBack: () -> Unit, onFile: () -> Unit, onFolder: (() -> Unit)?, onFound: (Int) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            ToolHeader(tk("LOOK AT A SAVE"), "VIEW", m, onBack = onBack)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    when (state) {
                        SaveViewPick.Reading -> Row(Modifier.padding(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                            RockingPokeBall(Modifier.size(m.lineHeight * 1.4f))
                            GbaText(tr("Reading the save…"), OptionColors.label, OptionColors.labelShadow, m, Modifier.padding(start = m.u * 4))
                        }
                        is SaveViewPick.Found -> state.places.forEachIndexed { i, place ->
                            OptionLine(place, null, selected = false, m, divider = true, chevron = true, stripe = i % 2 == 1) { onFound(i) }
                        }
                        is SaveViewPick.Ask -> {
                            state.said?.let { Words(it, m, strong = true) }
                            OptionLine(tk("OPEN A FILE"), null, selected = false, m, divider = true, chevron = true, subtitle = Gen8SaveFile.FILE_NAME, onClick = onFile)
                            if (onFolder != null) OptionLine(
                                tk("LOOK IN A FOLDER"), null, selected = false, m, divider = true, chevron = true, stripe = true,
                                subtitle = tr("Finds the saves in it and in its folders"), onClick = onFolder,
                            )
                            Words(tr("For Brilliant Diamond and Shining Pearl: the party, boxes, bag and Pokédex. The file is only read, never changed."), m)
                            Words(tr("The names are in English. The sprites come from a DS game in your library, if there is one."), m)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Words(text: String, m: GbaTextMetrics, strong: Boolean = false) = GbaText(
    text, if (strong) OptionColors.value else OptionColors.muted, if (strong) OptionColors.valueShadow else OptionColors.mutedShadow, m,
    maxLines = Int.MAX_VALUE, modifier = Modifier.padding(m.u * 4),
)
