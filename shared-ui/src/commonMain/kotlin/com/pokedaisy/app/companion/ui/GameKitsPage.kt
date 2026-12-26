package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.kits.GameKit
import com.pokedaisy.app.companion.kits.GameKitRegistry
import com.pokedaisy.app.companion.kits.GameKitStore
import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.KitPackage
import com.pokedaisy.app.companion.kits.OfficialKitCatalog
import com.pokedaisy.app.companion.kits.OfficialKitCatalogs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Platform hooks for [GameKitsPage]: preferences, version, file storage, the network and system file picker. */
interface GameKitsHost {
    val prefs: Prefs
    val appVersion: String
    fun list(): List<GameKitStore.Stored>
    fun add(files: Map<String, ByteArray>): GameKit
    fun delete(id: String)
    fun setOff(id: String, off: Boolean)
    fun pick()
    /** A GET of [url] (at most [maxBytes]), blocking: the official kits' catalog. */
    fun fetch(url: String, maxBytes: Int): ByteArray
    /** GET on an official kit: [com.pokedaisy.app.companion.kits.OfficialKitUpdater.getOne] and kept. Blocking. */
    fun getOfficial(id: String): GameKit
    fun nowMillis(): Long
}

/**
 * Settings > LIBRARY > GAME KITS and the library's TOOLS > GAME KITS (docs/plans/game-kits.md): OFFICIAL KITS, every kit
 * we publish (the catalog, [OfficialKitCatalog]) with GET / ADDED / UPDATE, then the player's own kits, each ON / OFF /
 * CAN'T READ; ADD A GAME KIT (after the one-time notice that kits are other people's), and a kit's own window (GET,
 * TURN OFF / ON, DELETE). Reads, imports and downloads run off the UI thread.
 */
class GameKitsPage(private val host: GameKitsHost) {
    private val ui = CoroutineScope(Dispatchers.Main)
    private var work: Job? = null
    private var revision by mutableIntStateOf(0)
    private var notice by mutableStateOf<Pair<String, String>?>(null)
    private var asking by mutableStateOf(false)
    private var open by mutableStateOf<String?>(null)
    private var deleting by mutableStateOf<String?>(null)

    private var catalog by mutableStateOf(OfficialKitCatalogs.last)
    private var catalogFailed by mutableStateOf(false)
    private var getting by mutableStateOf<String?>(null)
    private var openOfficial by mutableStateOf<String?>(null)
    /** A kit to open once the catalog has it (a game's INFO: GET THE KIT). */
    private var pendingOpen by mutableStateOf<String?>(null)

    /** A kit read and checked, waiting on ADD (what it is, who made it, and the notice the first time). */
    private class Offer(val files: Map<String, ByteArray>, val kit: GameKit)
    private var offer by mutableStateOf<Offer?>(null)

    /** The row on LIBRARY's page: how many kits are on. */
    fun value(): String {
        @Suppress("UNUSED_EXPRESSION") revision
        val n = GameKitRegistry.kits.size
        return if (n == 0) tk("NONE") else n.toString()
    }

    /** Re-reads the list (e.g. after background official kit sync). */
    fun refresh() {
        revision++
    }

    /** Reads the official kits' catalog off the UI thread (the cached one while it's fresh). */
    fun loadCatalog(force: Boolean = false) {
        ui.launch {
            val cat = withContext(Dispatchers.IO) {
                try {
                    OfficialKitCatalogs.load(host.nowMillis(), host::fetch, force)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            if (cat != null) catalog = cat
            catalogFailed = cat == null
        }
    }

    /** Opens an official kit's window as soon as the catalog has it (a game's INFO). */
    fun showOfficial(id: String) {
        pendingOpen = id
        loadCatalog()
    }

    /** GET / UPDATE: the kit downloaded, checked against the signed list and its signature, and kept. */
    private fun get(e: OfficialKitCatalog.Entry) {
        if (getting != null) return
        getting = e.id
        ui.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val kit = host.getOfficial(e.id)
                    tk("KIT ADDED") to tr(
                        "{0} by {1}, for {2}. Its game reads with it from its next start.",
                        kit.info.name, kit.info.author, kit.game.title,
                    )
                } catch (x: KitError) {
                    tk("THAT KIT CAN'T BE ADDED") to (x.message ?: "")
                } catch (x: CancellationException) {
                    throw x
                } catch (_: Exception) {
                    tk("THAT KIT CAN'T BE ADDED") to tr("PokeDaisy couldn't reach pokedaisy.com. Try again later.")
                }
            }
            getting = null
            notice = result
            revision++
        }
    }

    /** What an official kit's row says: GETTING…, OFF, UPDATE, ADDED, NEWER APP or GET. */
    private fun status(e: OfficialKitCatalog.Entry, k: GameKitStore.Stored?): String = when {
        getting == e.id -> tk("GETTING…")
        k != null && k.off -> tk("OFF")
        k?.kit != null && k.kit!!.info.version < e.version -> tk("UPDATE")
        k?.kit != null -> tk("ADDED")
        e.needsNewerApp(host.appVersion) -> tk("NEWER APP")
        else -> tk("GET")
    }

    /** ADD A GAME KIT: the notice first (once), then the file picker. */
    fun add() {
        if (host.prefs.gameKitsNoticeSeen) host.pick() else asking = true
    }

    /** Reads a kit's unzipped files off the UI thread, then offers it for confirmation. */
    fun read(files: () -> Map<String, ByteArray>) {
        work?.cancel()
        work = ui.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val f = files()
                    Offer(f, KitPackage.read(f, host.appVersion)) to null
                } catch (e: KitError) {
                    null to (tk("THAT KIT CAN'T BE ADDED") to (e.message ?: ""))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null to (tk("THAT KIT CAN'T BE ADDED") to tr("That file couldn't be read"))
                }
            }
            offer = result.first
            notice = result.second
        }
    }

    fun close() {
        work?.cancel()
        work = null
    }

    private fun keep(o: Offer) {
        work?.cancel()
        work = ui.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val kit = host.add(o.files)
                    tk("KIT ADDED") to tr(
                        "{0} by {1}, for {2}. Its game reads with it from its next start.",
                        kit.info.name, kit.info.author, kit.game.title,
                    )
                } catch (e: KitError) {
                    tk("THAT KIT CAN'T BE ADDED") to (e.message ?: "")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    tk("THAT KIT CAN'T BE ADDED") to tr("That file couldn't be read")
                }
            }
            notice = result
            revision++
        }
    }

    @Composable
    fun Screen(m: GbaTextMetrics, small: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val kits = remember(revision) { host.list() }
        val prefs = host.prefs
        val cat = catalog
        LaunchedEffect(Unit) { loadCatalog() }
        LaunchedEffect(cat, pendingOpen) {
            val id = pendingOpen ?: return@LaunchedEffect
            if (cat?.entries?.any { it.id == id } == true) { openOfficial = id; pendingOpen = null }
        }
        val offered = cat?.offered(host.appVersion).orEmpty()
        // Official kits kept that the catalog doesn't list (offline, or since taken off it) stay with the official ones.
        val keptOfficial = kits.filter { k -> k.kit?.official == true && offered.none { it.id == k.id } }
        val own = kits.filter { k -> k.kit?.official != true }
        Column(Modifier.fillMaxWidth()) {
            PageHint(
                tr("A game kit teaches PokeDaisy a game it doesn't support yet. OFFICIAL KITS are ours: GET one, or let OFFICIAL KITS: AUTO fetch them all. Kits by other players are theirs: add only kits you trust."),
                m, small,
            )
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GroupTitleLine(tk("OFFICIAL KITS"), m, first = true)
                    if (offered.isEmpty() && keptOfficial.isEmpty()) {
                        val text = when {
                            cat == null && !catalogFailed -> tr("LOADING…")
                            cat == null -> tr("PokeDaisy couldn't reach pokedaisy.com. Try again later.")
                            else -> tr("NO OFFICIAL KITS RIGHT NOW")
                        }
                        GbaText(text, OptionColors.muted, OptionColors.mutedShadow, m,
                            modifier = Modifier.padding(horizontal = m.u * 8, vertical = m.u * 4))
                    }
                    offered.forEachIndexed { i, e ->
                        val k = kits.firstOrNull { it.id == e.id }
                        OptionLine(
                            e.title, status(e, k), selected = false, m, labelWeight = 0.66f,
                            divider = i < offered.lastIndex || keptOfficial.isNotEmpty(), stripe = i % 2 == 1,
                            subtitle = e.versions.joinToString(" · ").ifEmpty { tr("By {0}", e.author) },
                        ) { openOfficial = e.id }
                    }
                    keptOfficial.forEachIndexed { i, k -> KitRow(k, m, divider = i < keptOfficial.lastIndex, stripe = (offered.size + i) % 2 == 1) }
                    GroupTitleLine(tk("YOUR KITS"), m, first = false)
                    if (own.isEmpty()) {
                        GbaText(
                            tr("NO GAME KITS"), OptionColors.muted, OptionColors.mutedShadow, m,
                            modifier = Modifier.padding(horizontal = m.u * 8, vertical = m.u * 4),
                        )
                    }
                    own.forEachIndexed { i, k -> KitRow(k, m, divider = i < own.lastIndex, stripe = i % 2 == 1) }
                }
            }
            Spacer(Modifier.height(m.u * 4))
            Row {
                // OFFICIAL KITS: our signed kits fetched now and then, or not at all.
                OptionButton(tr("OFFICIAL KITS: {0}", if (prefs.officialKitsAuto) tk("AUTO") else tk("OFF")), m, onClick = {
                    prefs.officialKitsAuto = !prefs.officialKitsAuto
                    if (prefs.officialKitsAuto) prefs.officialKitsCheckedAt = 0L
                    revision++
                })
                Spacer(Modifier.weight(1f))
                OptionButton(tk("ADD A GAME KIT"), m, onClick = { add() })
            }
        }
    }

    /** A kept kit's row: its name, OFFICIAL / ON / OFF / CAN'T READ, its game and author. */
    @Composable
    private fun KitRow(k: GameKitStore.Stored, m: GbaTextMetrics, divider: Boolean, stripe: Boolean) {
        val kit = k.kit
        OptionLine(
            kit?.info?.name ?: k.id,
            when {
                kit == null -> tk("CAN'T READ")
                k.off -> tk("OFF")
                kit.official -> tk("OFFICIAL")
                else -> tk("ON")
            },
            selected = false, m, labelWeight = 0.66f, divider = divider, stripe = stripe,
            subtitle = kit?.let { tr("{0} by {1}", it.game.title, it.info.author) } ?: k.error,
        ) { open = k.id }
    }

    @Composable
    fun Dialogs(m: GbaTextMetrics) {
        val prefs = host.prefs
        if (asking) {
            OptionConfirm(
                title = tk("GAME KITS"),
                message = tr("Game kits are made by other people. PokeDaisy doesn't make, check, host or support them, and isn't responsible for what they do or hold. Add only kits you trust and have the right to use. A game played with a kit isn't a supported game: report its problems to the kit's author."),
                confirmLabel = tk("I UNDERSTAND"),
                m = m,
                onDismiss = { asking = false },
                onConfirm = { asking = false; prefs.gameKitsNoticeSeen = true; host.pick() },
            )
        }
        openOfficial?.let { id ->
            val e = catalog?.entries?.firstOrNull { it.id == id }
            val k = remember(id, revision) { host.list().firstOrNull { it.id == id } }
            if (e == null) {
                openOfficial = null
                return@let
            }
            val kept = k?.kit != null
            val update = kept && k!!.kit!!.info.version < e.version
            val newer = e.needsNewerApp(host.appVersion)
            OptionConfirm(
                title = e.title,
                message = listOfNotNull(
                    e.versions.takeIf { it.isNotEmpty() }?.let { tr("For {0}", it.joinToString(", ")) },
                    tr("By {0}, version {1}", e.author, e.version.toString()),
                    e.size?.let { tr("{0} KB", ((it + 1023) / 1024).toString()) },
                    if (newer) tr("Needs PokeDaisy {0} or newer.", e.minApp ?: "") else null,
                    tr("An official kit, signed by PokeDaisy."),
                ).joinToString("\n"),
                confirmLabel = when {
                    update && !newer -> tk("UPDATE")
                    kept -> if (k!!.off) tk("TURN ON") else tk("TURN OFF")
                    newer -> tk("OK")
                    else -> tk("GET")
                },
                m = m,
                cancelLabel = if (kept) tk("DELETE") else tk("CLOSE"),
                onDismiss = { openOfficial = null },
                onCancel = { openOfficial = null; if (kept) deleting = id },
                onConfirm = {
                    openOfficial = null
                    when {
                        update && !newer -> get(e)
                        kept -> { host.setOff(id, !k!!.off); revision++ }
                        !newer -> get(e)
                    }
                },
            )
        }
        open?.let { id ->
            val k = remember(id, revision) { host.list().firstOrNull { it.id == id } }
            val kit = k?.kit
            if (k == null) open = null else OptionConfirm(
                title = kit?.info?.name ?: id,
                message = if (kit == null) (k.error?.let { tr(it) } ?: "") else listOfNotNull(
                    tr("For {0}{1}", kit.game.title, kit.game.gameVersion?.let { " ($it)" } ?: ""),
                    tr("By {0}, version {1}", kit.info.author, kit.info.version.toString()),
                    if (kit.official) tr("An official kit, signed by PokeDaisy.") else tr("Made by its author, not by PokeDaisy."),
                ).joinToString("\n"),
                confirmLabel = if (kit == null) tk("DELETE") else if (k.off) tk("TURN ON") else tk("TURN OFF"),
                m = m,
                cancelLabel = if (kit == null) tk("CLOSE") else tk("DELETE"),
                onDismiss = { open = null },
                onCancel = { if (kit == null) open = null else { open = null; deleting = id } },
                onConfirm = {
                    open = null
                    if (kit == null) deleting = id else { host.setOff(id, !k.off); revision++ }
                },
            )
        }
        deleting?.let { id ->
            OptionConfirm(
                title = tk("DELETE THIS KIT?"),
                message = tr("Its game goes back to how PokeDaisy reads it without the kit."),
                confirmLabel = tk("DELETE"),
                m = m,
                onDismiss = { deleting = null },
                onConfirm = { deleting = null; host.delete(id); revision++ },
            )
        }
        offer?.let { o ->
            val k = o.kit
            OptionConfirm(
                title = tk("ADD THIS KIT?"),
                message = listOfNotNull(
                    tr("{0} by {1}, for {2}.", k.info.name, k.info.author, k.game.title),
                    if (k.official) tr("An official kit, signed by PokeDaisy.") else tr("Made by its author, not by PokeDaisy."),
                    // Opened from a file, the one-time notice is here (the picker showed it before picking).
                    if (prefs.gameKitsNoticeSeen || k.official) null else tr("Game kits are made by other people. PokeDaisy doesn't make, check, host or support them, and isn't responsible for what they do or hold. Add only kits you trust and have the right to use. A game played with a kit isn't a supported game: report its problems to the kit's author."),
                ).joinToString("\n\n"),
                confirmLabel = tk("ADD"),
                m = m,
                onDismiss = { offer = null },
                onConfirm = { offer = null; prefs.gameKitsNoticeSeen = true; keep(o) },
            )
        }
        notice?.let { (title, message) ->
            OptionConfirm(title, message, tk("OK"), m, onConfirm = { notice = null }, onDismiss = { notice = null }, cancelLabel = null)
        }
    }
}
