package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.SharedCoverArtSync
import com.pokedaisy.app.SharedRaBoxArt
import com.pokedaisy.app.SharedSteamGridDbClient
import com.pokedaisy.app.SharedSteamGridDbClient.GameHit
import com.pokedaisy.app.SharedSteamGridDbClient.Icon
import com.pokedaisy.app.SharedSteamGridDbGames
import com.pokedaisy.app.companion.data.LockedLru
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath

/**
 * Platform-independent cover-picker data source, generic over the host's ROM handle [T]
 * (`java.io.File` on Android, `okio.Path` on iOS). All calls are blocking — invoked off the UI thread.
 */
interface SharedCoverSource<T> {
    val steamGridDb: Boolean
    fun gameFor(rom: T): GameHit?
    fun search(term: String): List<GameHit>
    fun icons(gameId: Int): List<Icon>
    fun thumbBytes(url: String): ByteArray?
    fun raBoxArt(rom: T): Icon?
    fun screenScraperBoxArt(rom: T): Icon? = null
}

/** Default [SharedCoverSource] over [okio.Path] using SteamGridDB and RetroAchievements. */
class PathCoverSource(
    private val apiKey: String?,
    private val raKey: String?,
) : SharedCoverSource<Path> {
    override val steamGridDb get() = !apiKey.isNullOrBlank()
    override fun gameFor(rom: Path): GameHit? = apiKey?.takeIf { it.isNotBlank() }?.let {
        SharedSteamGridDbGames.forPath(rom)?.let { GameHit(it.id, it.displayName) }
    }
    override fun search(term: String): List<GameHit> =
        apiKey?.takeIf { it.isNotBlank() }?.let { SharedSteamGridDbClient.searchGames(it, term) }.orEmpty()
    override fun icons(gameId: Int): List<Icon> =
        apiKey?.takeIf { it.isNotBlank() }?.let { SharedSteamGridDbClient.listIcons(it, gameId) }.orEmpty()
    override fun thumbBytes(url: String): ByteArray? =
        if (url.startsWith("/")) runCatching { url.toPath().readBytes() }.getOrNull()
        else SharedSteamGridDbClient.fetchBytes(url)
    override fun raBoxArt(rom: Path): Icon? =
        raKey?.takeIf { it.isNotBlank() }?.let { SharedRaBoxArt.boxArtUrl(rom, it) }?.let(::sharedRaBoxArtIcon)
}

fun sharedRaBoxArtIcon(url: String) =
    Icon(id = -1, url = url, thumb = url, authorSteam64 = null, authorName = "RetroAchievements")

/**
 * Shared REPLACE COVER overlay: shows ScreenScraper/RA box art and SteamGridDB icons for [rom].
 */
@Composable
fun <T> SharedCoverPicker(
    rom: T,
    displayName: String,
    source: SharedCoverSource<T>?,
    saving: Boolean,
    error: String?,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onPick: (Icon) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val noKey = tr("Add a SteamGridDB or RetroAchievements Web API key in Settings > Cover Art first.")
    var query by remember { mutableStateOf(displayName) }
    var loading by remember { mutableStateOf(source != null) }
    var message by remember { mutableStateOf(if (source == null) noKey else null) }
    var games by remember { mutableStateOf<List<GameHit>?>(null) }
    var game by remember { mutableStateOf<GameHit?>(null) }
    var known by remember { mutableStateOf<GameHit?>(null) }
    var icons by remember { mutableStateOf<List<Icon>>(emptyList()) }
    var boxArt by remember { mutableStateOf<Icon?>(null) }
    var ssArt by remember { mutableStateOf<Icon?>(null) }
    val steamGridDb = source?.steamGridDb == true

    fun run(block: suspend () -> Unit) {
        loading = true
        message = null
        scope.launch {
            runCatching { block() }.onFailure { message = tr("COULDN'T REACH SteamGridDB") }
            loading = false
        }
    }
    fun openGame(g: GameHit) = run {
        game = g
        icons = withContext(Dispatchers.IO) { source!!.icons(g.id) }
        if (icons.isEmpty() && (g != known || (boxArt == null && ssArt == null))) {
            message = tr("NO ICONS FOR THIS GAME YET")
        }
    }
    fun search() = run {
        game = null
        icons = emptyList()
        games = withContext(Dispatchers.IO) { source!!.search(query) }
        if (games.isNullOrEmpty()) message = tr("NO GAMES MATCH \"{0}\"", query.trim())
    }

    LaunchedEffect(source) {
        if (source == null) return@LaunchedEffect
        ssArt = runCatching { withContext(Dispatchers.IO) { source.screenScraperBoxArt(rom) } }.getOrNull()
        boxArt = runCatching { withContext(Dispatchers.IO) { source.raBoxArt(rom) } }.getOrNull()
        known = runCatching { withContext(Dispatchers.IO) { source.gameFor(rom) } }.getOrNull()
        val k = known
        when {
            k != null -> openGame(k)
            boxArt != null || ssArt != null -> loading = false
            steamGridDb -> search()
            else -> { loading = false; message = tr("NO COVER FOR THIS GAME YET") }
        }
    }

    val shown = (if (game == null || game == known) listOfNotNull(ssArt, boxArt) else emptyList()) +
        (if (game != null) icons else emptyList())

    OptionOverlay(onDismiss, Modifier.widthIn(max = 1100.dp).fillMaxHeight(0.92f)) {
        Column(Modifier.fillMaxSize()) {
            OptionTitleWindow(tr("REPLACE COVER"), m, trailing = game?.name?.uppercase())
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.fillMaxSize()) {
                    if (steamGridDb) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                            OptionTextField(query, { query = it }, small, Modifier.weight(1f), placeholder = tr("game name"))
                            OptionButton(tr("SEARCH"), small, enabled = !loading && !saving, onClick = { search() })
                        }
                        Spacer(Modifier.height(m.u * 4))
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        when {
                            loading || saving -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                RockingPokeBall(Modifier.size(m.u * 28))
                                Spacer(Modifier.height(m.u * 4))
                                GbaText(if (saving) tr("SAVING COVER…") else tr("LOADING…"), OptionColors.label, OptionColors.labelShadow, m)
                            }
                            game == null && !games.isNullOrEmpty() -> CoverGameList(games!!, m) { openGame(it) }
                            shown.isNotEmpty() -> CoverIconGrid(shown, source!!, m, small, onPick)
                            message != null -> GbaText(message!!, OptionColors.label, OptionColors.labelShadow, m, maxLines = 3)
                        }
                    }
                    if (error != null && !saving) {
                        Spacer(Modifier.height(m.u * 2))
                        GbaText(error, OptionColors.value, OptionColors.valueShadow, small)
                    }
                    Spacer(Modifier.height(m.u * 4))
                    Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        if (game != null && !games.isNullOrEmpty()) {
                            OptionButton(
                                tr("OTHER GAMES"), m, enabled = !loading && !saving,
                                onClick = { game = null; icons = emptyList(); message = null },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        OptionButton(tr("CANCEL"), m, enabled = !saving, onClick = onDismiss)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverGameList(games: List<GameHit>, m: GbaTextMetrics, onOpen: (GameHit) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        GbaText(tr("WHICH GAME?"), OptionColors.muted, OptionColors.mutedShadow, m, Modifier.padding(horizontal = m.u * 8))
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            itemsIndexed(games) { i, g ->
                OptionLine(g.name, null, selected = false, m, divider = i < games.lastIndex, stripe = i % 2 == 1) { onOpen(g) }
            }
        }
    }
}

@Composable
private fun <T> CoverIconGrid(
    icons: List<Icon>,
    source: SharedCoverSource<T>,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onPick: (Icon) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(m.u * 4),
        verticalArrangement = Arrangement.spacedBy(m.u * 4),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(icons, key = { it.id }) { icon ->
            Column(Modifier.clickable { onPick(icon) }) {
                SharedRemoteThumb(icon.thumb, source, m)
                GbaText(
                    icon.authorName ?: "",
                    if (icon.preferred) OptionColors.value else OptionColors.muted,
                    if (icon.preferred) OptionColors.valueShadow else OptionColors.mutedShadow,
                    small,
                    Modifier.padding(top = m.u * 2),
                )
            }
        }
    }
}

private val remoteThumbCache = LockedLru<String, ImageBitmap>(200)

@Composable
private fun <T> SharedRemoteThumb(url: String, source: SharedCoverSource<T>, m: GbaTextMetrics) {
    val bitmap by produceKeyedState(remoteThumbCache[url], url) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                source.thumbBytes(url)?.let { bytes ->
                    runCatching { PictureCodec.get().decode(bytes) }.getOrNull()
                }
            }?.also { remoteThumbCache[url] = it }
        }
    }
    val u = m.u
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(PixelRoundedShape(u * 3))
            .background(OptionColors.imageWell)
            .drawWithContent {
                drawContent()
                val px = u.toPx()
                drawLayeredFrame(listOf(OptionColors.frameDark to px, OptionColors.frameLight to px), radius = 3 * px)
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
        } ?: RockingPokeBall(Modifier.size(m.u * 14))
    }
}

/**
 * Shared cover sync controller for fetching covers across all ROMs in the library.
 */
class SharedCoverSync {
    var running by mutableStateOf(false)
        private set
    var replace by mutableStateOf(false)
        private set
    var index by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    val log = mutableStateListOf<Pair<String, SharedCoverArtSync.Status>>()

    fun start(
        scope: CoroutineScope,
        roms: List<Path>,
        coversDir: Path,
        prefs: Prefs,
        labelOf: (Path) -> String,
        replace: Boolean,
        onFinished: () -> Unit = {},
    ) {
        if (running) return
        log.clear()
        index = 0
        total = roms.size
        this.replace = replace
        running = true
        scope.launch {
            withContext(Dispatchers.IO) { coversDir.mkdirs() }
            roms.forEachIndexed { i, rom ->
                val label = labelOf(rom)
                val status = withContext(Dispatchers.IO) {
                    val out = coversDir / "${rom.name}.png"
                    val res = SharedCoverArtSync.fetchOne(rom, out, prefs, replace)
                    if (res == SharedCoverArtSync.Status.REPLACED) prefs.setRomCoverManual(rom.name, false)
                    res
                }
                index = i + 1
                log.add(0, label to status)
            }
            running = false
            onFinished()
        }
    }
}

@Composable
fun SharedCoverSyncPanel(sync: SharedCoverSync, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier) {
    if (!sync.running && sync.log.isEmpty()) return
    OptionListWindow(m, modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = m.u * 4)) {
            val fetched = sync.log.count { it.second == SharedCoverArtSync.Status.REPLACED || it.second == SharedCoverArtSync.Status.FETCHED }
            GbaText(
                when {
                    sync.running && sync.replace -> tr("REPLACING COVERS… {0} / {1}", sync.index, sync.total)
                    sync.running -> tr("FETCHING COVERS… {0} / {1}", sync.index, sync.total)
                    sync.replace -> tr("DONE — {0} NEW, {1} UNCHANGED", fetched, sync.total - fetched)
                    else -> tr("DONE — {0} ROM(S) CHECKED, {1} NEW COVER(S)", sync.total, fetched)
                },
                OptionColors.label, OptionColors.labelShadow, m,
            )
            Spacer(Modifier.height(m.u * 3))
            SetupProgressBar(fraction = if (sync.total > 0) sync.index.toFloat() / sync.total else 0f, m = m)
            Spacer(Modifier.height(m.u * 3))
            sync.log.forEach { (label, status) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = small.u),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GbaText(label, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f))
                    GbaText(status.label(), status.tint(), OptionColors.labelShadow, small)
                }
            }
        }
    }
}

private fun SharedCoverArtSync.Status.label(): String = when (this) {
    SharedCoverArtSync.Status.FETCHED -> tr("FETCHED")
    SharedCoverArtSync.Status.REPLACED -> tr("REPLACED")
    SharedCoverArtSync.Status.KEPT -> tr("KEPT (NO NEW ART)")
    SharedCoverArtSync.Status.ALREADY_CACHED -> tr("CACHED")
    SharedCoverArtSync.Status.MANUAL_COVER -> tr("MANUAL")
    SharedCoverArtSync.Status.UNKNOWN_GAME -> tr("NOT SUPPORTED")
    SharedCoverArtSync.Status.FETCH_FAILED -> tr("NO ICON FOUND")
    SharedCoverArtSync.Status.NO_API_KEY -> tr("NO API KEY")
}

private fun SharedCoverArtSync.Status.tint(): Color = when (this) {
    SharedCoverArtSync.Status.FETCHED, SharedCoverArtSync.Status.REPLACED -> Color(0xFF208038)
    SharedCoverArtSync.Status.FETCH_FAILED, SharedCoverArtSync.Status.NO_API_KEY -> OptionColors.value
    else -> OptionColors.muted
}

/** Shared Settings > COVER ART page for managing RetroAchievements & SteamGridDB keys and syncing covers. */
@Composable
fun SharedCoverArtSettingsPage(
    prefs: Prefs,
    sync: SharedCoverSync,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onOpenUrl: (String) -> Unit,
    onStartSync: (replace: Boolean) -> Unit,
    onRequestReplaceAll: () -> Unit,
    onKeysChanged: () -> Unit = {},
) {
    var sgdbText by remember { mutableStateOf(prefs.steamGridDbApiKey ?: "") }
    var raText by remember { mutableStateOf(prefs.raWebApiKey ?: "") }
    var saved by remember { mutableStateOf(prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null) }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            GbaText(
                tr("Library covers are fetched once per ROM and kept on-device — nothing is bundled in the app. RetroAchievements has box art for every game with a set, SteamGridDB icons for FireRed, Emerald and the supported hacks; box art wins where there are both. Each needs your own free key: tap GET KEY, copy it from that page, paste it below and tap SAVE. Long-press a game for REPLACE COVER to pick another."),
                OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                modifier = Modifier.padding(horizontal = m.u * 4),
            )
        }
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                CoverKeyLabel(tr("{0} WEB API KEY", "RetroAchievements"), m, small) { onOpenUrl(SharedCoverArtSync.RA_KEY_PAGE) }
                OptionTextField(raText, { raText = it }, small, placeholder = tr("paste key here"))
                Spacer(Modifier.height(m.u * 4))
                CoverKeyLabel(tr("{0} API KEY", "SteamGridDB"), m, small) { onOpenUrl(SharedCoverArtSync.STEAMGRIDDB_KEY_PAGE) }
                OptionTextField(sgdbText, { sgdbText = it }, small, placeholder = tr("paste key here"))
                Spacer(Modifier.height(m.u * 4))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    OptionButton(
                        if (sync.running) tk("FETCHING…") else tk("SAVE"),
                        m, emphasis = true, enabled = !sync.running,
                        onClick = {
                            prefs.steamGridDbApiKey = sgdbText
                            prefs.raWebApiKey = raText
                            saved = prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null
                            onKeysChanged()
                            onStartSync(false)
                        },
                    )
                    if (saved) {
                        OptionButton(
                            tk("CLEAR"), m, enabled = !sync.running,
                            onClick = {
                                sgdbText = ""
                                raText = ""
                                prefs.steamGridDbApiKey = null
                                prefs.raWebApiKey = null
                                saved = false
                                onKeysChanged()
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        OptionButton(tk("REPLACE ALL"), m, enabled = !sync.running, onClick = onRequestReplaceAll)
                    }
                }
            }
        }
        Spacer(Modifier.height(m.u * 4))
        SharedCoverSyncPanel(sync, m, small)
    }
}

@Composable
private fun CoverKeyLabel(label: String, m: GbaTextMetrics, small: GbaTextMetrics, onGetKey: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = m.u * 2),
    ) {
        GbaText(label, OptionColors.label, OptionColors.labelShadow, m)
        Spacer(Modifier.width(m.u * 6))
        OptionButton(tr("GET KEY"), small, onClick = onGetKey)
    }
}
