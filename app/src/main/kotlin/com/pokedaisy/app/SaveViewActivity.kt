package com.pokedaisy.app

import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import com.pokedaisy.app.companion.data.save.Gen8SaveFile
import com.pokedaisy.app.companion.data.save.Gen8SaveViewer
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.BackgroundTasksOver
import com.pokedaisy.app.companion.ui.FocusStarts
import com.pokedaisy.app.companion.ui.LocalFocusStarts
import com.pokedaisy.app.companion.ui.LocalOverlayStack
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OverlayStack
import com.pokedaisy.app.companion.ui.PcBoxesScreen
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.SaveViewPick
import com.pokedaisy.app.companion.ui.SaveViewPicker
import com.pokedaisy.app.companion.ui.SnowOver
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.saveViewState
import com.pokedaisy.app.companion.ui.theme.AppTheme

/**
 * TOOLS > LOOK AT A SAVE: a Brilliant Diamond / Shining Pearl save ([Gen8SaveFile]) from a file or a folder the player picks, on the
 * SAVE EDITOR's pages with nothing to change. The file is read into memory and never written, so it needs no backup.
 */
class SaveViewActivity : ComponentActivity() {
    private sealed class Page {
        class Pick(val state: SaveViewPick) : Page()
        class Ready(val state: PcBoxesState, val name: String) : Page()
    }

    private var page by mutableStateOf<Page>(Page.Pick(SaveViewPick.Ask()))
    /** A folder's saves, as [SaveViewPick.Found] lists them. */
    private var found: List<Uri> = emptyList()
    private var icons by mutableStateOf<MonIconLoader?>(null)

    private val overlays = OverlayStack()
    private val starts = FocusStarts()
    private var composeHasFocus = false
    private var backTaken = false

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        saveEditorKey(this, event, overlays, starts, composeHasFocus, { backTaken }, { backTaken = it }) ?: super.dispatchKeyEvent(event)

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::open) }
    private val pickFolder = registerForActivityResult(StorageAccess.PickFolder()) { uri -> uri?.let(::look) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        com.pokedaisy.app.companion.i18n.L10n.apply(prefs.appLanguage, null)
        edgeToEdge()
        setContent {
            AppTheme { EdgePage(inside = true) { SnowOver { BackgroundTasksOver { SaveEditorText {
                CompositionLocalProvider(LocalOverlayStack provides overlays, LocalFocusStarts provides starts) {
                    Box(Modifier.fillMaxSize().onFocusChanged { composeHasFocus = it.hasFocus }) { Root() }
                }
            } } } } }
        }
        // The Pokémon's sprites come from a DS game of the player's: its species have the same numbers.
        Thread {
            val saves = ClosedSaves(this, prefs)
            for (rom in runCatching { RomFolder.libraryRoms(this, prefs) }.getOrDefault(emptyList())) {
                if (!SaveFileEdits.isGen5(rom) && !SaveFileEdits.isDsEditable(rom)) continue
                val loader = runCatching { saves.icons(rom) }.getOrNull() ?: continue
                runOnUiThread { icons = loader }
                break
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        OptionColors.inGame = false
    }

    private fun open(uri: Uri) {
        page = Page.Pick(SaveViewPick.Reading)
        Thread {
            val bytes = runCatching {
                contentResolver.openInputStream(uri)!!.use { s ->
                    // No save is longer: a picked film or ROM is read no further.
                    val buf = ByteArray(Gen8SaveFile.MAX_BYTES)
                    var n = 0
                    while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                    buf.copyOf(n)
                }
            }.getOrNull()
            val parsed = bytes?.let { runCatching { Gen8SaveFile.parse(it) }.getOrNull() }
            val next = when (parsed) {
                is Gen8SaveFile.Parsed.Ok -> Gen8SaveViewer(parsed.save).let { Page.Ready(saveViewState(it), it.gameName) }
                is Gen8SaveFile.Parsed.Failed -> Page.Pick(SaveViewPick.Ask(parsed.reason))
                null -> Page.Pick(SaveViewPick.Ask(tr("Can't read that file")))
            }
            runOnUiThread { page = next }
        }.start()
    }

    /** The saves in the folder picked and the ones in it: one is opened, more are listed. */
    private fun look(tree: Uri) {
        page = Page.Pick(SaveViewPick.Reading)
        Thread {
            val saves = runCatching { savesIn(tree) }.getOrDefault(emptyList())
            runOnUiThread {
                found = saves.map { it.second }
                when (saves.size) {
                    0 -> page = Page.Pick(SaveViewPick.Ask(tr("There's no Brilliant Diamond or Shining Pearl save in that folder")))
                    1 -> open(saves[0].second)
                    else -> page = Page.Pick(SaveViewPick.Found(saves.map { it.first }))
                }
            }
        }.start()
    }

    /** Files of a save's size under [tree], each with its place there; so many folders deep, so many files at most. */
    private fun savesIn(tree: Uri): List<Pair<String, Uri>> {
        val out = ArrayList<Pair<String, Uri>>()
        val folders = ArrayDeque(listOf(Triple(DocumentsContract.getTreeDocumentId(tree), "", 0)))
        var looked = 0
        while (folders.isNotEmpty() && looked++ < MAX_FOLDERS && out.size < MAX_SAVES) {
            val (id, path, depth) = folders.removeFirst()
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
            )
            contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val child = c.getString(0) ?: continue
                    val name = c.getString(1).orEmpty()
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < MAX_DEPTH) folders += Triple(child, "$path$name/", depth + 1)
                    } else if (Gen8SaveFile.isSize(c.getLong(3)) && out.size < MAX_SAVES) {
                        out += "$path$name" to DocumentsContract.buildDocumentUriUsingTree(tree, child)
                    }
                }
            }
        }
        return out.sortedBy { it.first.lowercase() }
    }

    @Composable
    private fun Root() {
        val m = rememberGbaTextMetrics()
        when (val p = page) {
            is Page.Ready -> {
                val back = { page = Page.Pick(SaveViewPick.Ask()) }
                BackHandler { p.state.back(back) }
                PcBoxesScreen(p.state, p.name, m, onBack = back, onSave = {}, icons = icons)
            }
            is Page.Pick -> {
                BackHandler { finish() }
                SaveViewPicker(
                    p.state, m, onBack = ::finish,
                    onFile = { runCatching { pickFile.launch(arrayOf("*/*")) } }, onFolder = { runCatching { pickFolder.launch(null) } },
                    onFound = { i -> found.getOrNull(i)?.let(::open) },
                )
            }
        }
    }

    private companion object {
        const val MAX_DEPTH = 6
        const val MAX_FOLDERS = 2000
        const val MAX_SAVES = 60
    }
}
