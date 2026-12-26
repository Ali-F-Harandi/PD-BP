package com.pokedaisy.app.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.save.Gen8SaveFile
import com.pokedaisy.app.companion.data.save.Gen8SaveViewer
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CompanionBackHandler
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.PcBoxesScreen
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.SaveViewPick
import com.pokedaisy.app.companion.ui.SaveViewPicker
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.saveViewState
import com.pokedaisy.app.game.RomPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.UIKit.UIViewController

/** TOOLS > LOOK AT A SAVE, as Android's SaveViewActivity: the file picked in Files is read and nothing is written. Files only: no folder. */
@Composable
internal fun IosSaveView(host: UIViewController, paths: List<String>, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf<SaveViewPick>(SaveViewPick.Ask()) }
    var opened by remember { mutableStateOf<Pair<PcBoxesState, String>?>(null) }
    var icons by remember { mutableStateOf<MonIconLoader?>(null) }
    // The Pokémon's sprites come from a DS game of the player's: its species have the same numbers.
    LaunchedEffect(Unit) {
        icons = withContext(Dispatchers.Default) {
            scanIosSaveCandidates(paths, allowed = setOf(IosSaveGen.GEN4, IosSaveGen.GEN5))
                .firstNotNullOfOrNull { (readIosSave(it.path, "") as? IosSaveFile.Ready)?.icons }
        }
    }
    fun open(path: String) {
        pick = SaveViewPick.Reading
        scope.launch {
            val parsed = withContext(Dispatchers.Default) {
                runCatching {
                    FileSystem.SYSTEM.read(path.toPath()) {
                        request(Gen8SaveFile.MAX_BYTES.toLong())
                        Gen8SaveFile.parse(readByteArray(minOf(buffer.size, Gen8SaveFile.MAX_BYTES.toLong())))
                    }
                }.getOrNull()
            }
            when (parsed) {
                is Gen8SaveFile.Parsed.Ok -> Gen8SaveViewer(parsed.save).let { opened = saveViewState(it) to it.gameName }
                is Gen8SaveFile.Parsed.Failed -> pick = SaveViewPick.Ask(parsed.reason)
                null -> pick = SaveViewPick.Ask(tr("Can't read that file"))
            }
        }
    }
    val m = rememberGbaTextMetrics()
    SaveEditorText {
        val save = opened
        if (save != null) {
            val back = { opened = null; pick = SaveViewPick.Ask() }
            CompanionBackHandler { save.first.back(back) }
            PcBoxesScreen(save.first, save.second, m, onBack = back, onSave = {}, icons = icons)
        } else {
            CompanionBackHandler { onClose() }
            SaveViewPicker(
                pick, m, onBack = onClose, onFile = { RomPicker.pickData(host) { p -> if (p != null) open(p) } }, onFolder = null, onFound = {},
            )
        }
    }
}
