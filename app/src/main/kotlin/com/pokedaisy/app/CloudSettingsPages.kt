package com.pokedaisy.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pokedaisy.app.cloud.Cloud
import com.pokedaisy.app.cloud.CloudAccount
import com.pokedaisy.app.cloud.CloudAuth
import com.pokedaisy.app.cloud.CloudDevice
import com.pokedaisy.app.cloud.CloudException
import com.pokedaisy.app.cloud.CloudHead
import com.pokedaisy.app.cloud.CloudKeys
import com.pokedaisy.app.cloud.CloudLimits
import com.pokedaisy.app.cloud.CloudSettings
import com.pokedaisy.app.cloud.CloudVersion
import com.pokedaisy.app.cloud.DeviceInfo
import com.pokedaisy.app.cloud.GoogleSignIn
import com.pokedaisy.app.cloud.LinkTicket
import com.pokedaisy.app.cloud.VersionKind
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CoopQrCode
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.GroupedRows
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.ui.OptionTextField
import com.pokedaisy.app.companion.ui.PageHint
import com.pokedaisy.app.companion.ui.SettingRow
import com.pokedaisy.app.companion.ui.groupTitle
import kotlinx.coroutines.launch
import java.io.File

/**
 * Settings > CLOUD SYNC's pages (top screen): signing in (Google, or a code shown here and approved on a phone / another
 * device), then the account, SYNC SAVES, the cloud's saves and their history, DEVICES, ADD A
 * DEVICE, SIGN OUT and DELETE CLOUD DATA. Everything slow runs on [Cloud]'s worker. Hidden while [Cloud.available] says no.
 * [library]: the library's ROMs (which cloud games are on this device).
 */
internal class CloudSettingsPages(
    private val activity: ComponentActivity,
    private val prefs: () -> Prefs,
    private val library: () -> List<File>,
    /** Out of CLOUD SYNC (to Settings' HOME, or out of Settings when the library's menu opened it). */
    private val leave: () -> Unit,
    private val changed: () -> Unit,
) {
    enum class Page { HOME, CODE, ADD_DEVICE, SAVES, GAME, DEVICES, FRIENDS }

    /** CLOUD SYNC > FRIENDS (its own pages). */
    private val friendsPages = CloudFriendsPages(activity, library)

    var page by mutableStateOf(Page.HOME)
    private var error by mutableStateOf<String?>(null)
    /** A short "done" line (where a file went). */
    private var notice by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var ticket by mutableStateOf<LinkTicket?>(null)
    private var ticketEnded by mutableStateOf(false)
    /** The code was approved but the account has no room for another device: it waits for one to be removed. */
    private var ticketFull by mutableStateOf(false)
    private var heads by mutableStateOf<List<CloudHead>?>(null)
    /** Each game's RetroAchievements counts in the cloud (CLOUD SAVES' rows), by game key. */
    private var achievementCounts by mutableStateOf<Map<String, com.pokedaisy.app.cloud.CloudAchievementsInfo>>(emptyMap())
    private var game by mutableStateOf<CloudHead?>(null)
    private var versions by mutableStateOf<List<CloudVersion>?>(null)
    private var devices by mutableStateOf<List<CloudDevice>?>(null)
    private var keep by mutableStateOf(CloudLimits.KEEP_DEFAULT)
    /** This account's limits and space (the server's answer; the defaults until it comes). */
    private var account by mutableStateOf(CloudAccount())
    private var picker by mutableStateOf<Picker?>(null)
    private var confirm by mutableStateOf<Confirm?>(null)
    private var code by mutableStateOf("")
    private var waiting by mutableStateOf<DeviceInfo?>(null)
    private var deleteWord by mutableStateOf("")
    private var renameTo by mutableStateOf("")
    /** The settings a device sent to the cloud (USE CLOUD SETTINGS), once asked for. */
    private var cloudSettings by mutableStateOf<CloudSettings?>(null)
    private var settingsLoaded by mutableStateOf(false)

    private sealed class Picker {
        object Keep : Picker()
        class Version(val v: CloudVersion) : Picker()
        /** USE FOR ANOTHER GAME: which game on this device gets [v] (of the open game). */
        class OtherGame(val v: CloudVersion) : Picker()
    }

    private sealed class Confirm {
        class RemoveDevice(val d: CloudDevice) : Confirm()
        object SignOut : Confirm()
        object Delete : Confirm()
        object SendSettings : Confirm()
        class UseSettings(val s: CloudSettings) : Confirm()
    }

    /** CLOUD SAVE from a game's library menu: its history, once its cloud save is found (else CLOUD SAVES). */
    fun openGame(rom: File) {
        page = Page.SAVES
        Cloud.query({ e ->
            val g = Cloud.localGame(activity, rom) ?: return@query null
            e.api.head(g.gameKey)
        }) { h, why ->
            error = why?.let(::reasonText)
            if (h != null) { game = h; versions = null; page = Page.GAME; loadVersions(h) }
            else if (why == null) error = tr("This game has no save in the cloud yet")
        }
    }

    /** ui-preview: the code page as it waits for an OK ([full]: approved, the account out of room for devices). */
    internal fun previewCode(t: LinkTicket, full: Boolean = false) {
        ticket = t
        ticketEnded = false
        ticketFull = full
        page = Page.CODE
    }

    /** The row on Settings' HOME (ONLINE group), or none while the cloud is hidden. */
    fun homeRows(open: () -> Unit): List<SettingRow> {
        if (!Cloud.available(activity)) return emptyList()
        Cloud.init(activity)   // the marker file may have been made after the app started
        val s = Cloud.status
        return listOf(SettingRow(
            tk("CLOUD SYNC"), if (s.signedIn) tk("ON") else tk("OFF"), opensPage = true,
            labelBadge = NewFeatures.badge(NewFeatures.CLOUD_SYNC), subtitle = "Your saves on every device, invite only",
        ) { page = Page.HOME; open() })
    }

    fun title(): String = when (page) {
        Page.HOME, Page.CODE -> tk("CLOUD SYNC")
        Page.ADD_DEVICE -> tk("ADD A DEVICE")
        Page.SAVES -> tk("CLOUD SAVES")
        Page.GAME -> game?.title ?: tk("CLOUD SAVES")
        Page.DEVICES -> tk("DEVICES")
        Page.FRIENDS -> friendsPages.title()
    }

    /** BACK: a page goes back to the one it came from; true = handled here (false: leave CLOUD SYNC). */
    fun back(): Boolean {
        error = null
        when {
            picker != null -> picker = null
            confirm != null -> confirm = null
            page == Page.GAME -> page = Page.SAVES
            page == Page.FRIENDS && friendsPages.back() -> {}
            page != Page.HOME -> { ticket = null; page = Page.HOME }
            else -> return false
        }
        return true
    }

    @Composable
    fun Content(m: GbaTextMetrics, small: GbaTextMetrics) {
        val s = Cloud.status
        @Suppress("UNUSED_EXPRESSION") Cloud.generation
        // The pages with a list of rows (GroupedRows scrolls itself) sit in a plain column; the others scroll here.
        val scrolls = page == Page.CODE || !s.signedIn || page == Page.ADD_DEVICE || (page == Page.HOME && Cloud.firstSyncPending())
        Column(if (scrolls) Modifier.fillMaxWidth().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()) {
            when {
                page == Page.CODE -> CodePage(m, small)
                !s.signedIn -> SignInPage(m, small)
                page == Page.ADD_DEVICE -> AddDevicePage(m, small)
                page == Page.SAVES -> SavesPage(m, small)
                page == Page.GAME -> GamePage(m, small)
                page == Page.DEVICES -> DevicesPage(m, small)
                page == Page.FRIENDS -> friendsPages.Content(m, small)
                Cloud.firstSyncPending() -> FirstSyncPage(m, small)
                else -> AccountPage(m, small)
            }
        }
    }

    // ---- signed out ----

    /** After Google, for an account with an authenticator app (the owner's): its 6-digit code. */
    @Composable
    private fun SecondFactorPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        PageHint(tr("This account has an authenticator app. Type the 6-digit code it shows now."), m, small)
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                OptionTextField(code, { code = it.filter(Char::isDigit).take(6); error = null }, m, placeholder = "123456", code = true)
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    OptionButton(tk("CANCEL"), m, enabled = !busy, onClick = { Cloud.cancelSecondFactor(); code = ""; error = null })
                    OptionButton(if (busy) tk("CHECKING…") else tk("OK"), m, emphasis = true, enabled = !busy && code.length == 6, onClick = {
                        busy = true
                        Cloud.finishSecondFactor(code) { why ->
                            busy = false
                            error = why?.let { if (it == CloudException.Reason.REFUSED) tr("That code didn't work. Type the one it shows now.") else reasonText(it) }
                            if (why == null) { code = ""; afterSignIn(null) }
                        }
                    })
                }
                error?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, maxLines = 3) }
            }
        }
    }

    @Composable
    private fun SignInPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        if (Cloud.secondFactor != null) { SecondFactorPage(m, small); return }
        val scope = rememberCoroutineScope()
        PageHint(tr("Keep every game's save in the cloud and pick up where you left off on any device. Cloud sync is invite only while it's tested."), m, small)
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                if (GoogleSignIn.possible(Cloud.endpoints().webClientId)) {
                    OptionButton(if (busy) tk("SIGNING IN…") else tk("SIGN IN WITH GOOGLE"), m, emphasis = true, enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                        error = null
                        busy = true
                        scope.launch {
                            when (val r = GoogleSignIn.pick(activity, Cloud.endpoints().webClientId)) {
                                is GoogleSignIn.Result.Token -> Cloud.signInWithGoogle(activity, r.idToken) { why ->
                                    busy = false
                                    error = why?.let(::reasonText)
                                    if (Cloud.secondFactor == null) afterSignIn(why) else code = ""
                                }
                                GoogleSignIn.Result.Cancelled -> busy = false
                                GoogleSignIn.Result.Unavailable -> { busy = false; error = tr("Google sign-in isn't available on this device. Use a code instead.") }
                            }
                        }
                    })
                }
                OptionButton(tk("USE A CODE"), m, enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { newCode() })
                GbaText(tr("A code works without a keyboard or a Google account: scan it with your phone, or type it on a device that's already signed in."),
                    OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 4)
                error?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, maxLines = 4) }
            }
        }
    }

    private fun newCode() {
        error = null
        ticketEnded = false
        ticketFull = false
        ticket = null
        page = Page.CODE
        Cloud.startLink(activity) { t, why ->
            ticket = t
            if (t == null) { error = why?.let(::reasonText); ticketEnded = true } else startPolling(t)
        }
    }

    /**
     * Asks every few seconds whether [t] was approved, on a thread of its own (a delay loop in Compose would keep it from
     * ever going idle: ui-preview hung on one once). Stops when the code ends, is used, or another page opens.
     */
    private fun startPolling(t: LinkTicket) {
        Thread({
            while (ticket === t && page == Page.CODE) {
                Thread.sleep(3_000)
                if (ticket !== t || page != Page.CODE) return@Thread
                val done = java.util.concurrent.CountDownLatch(1)
                var state: CloudAuth.LinkState? = null
                Cloud.pollLink(t) { state = it; done.countDown() }
                done.await(30, java.util.concurrent.TimeUnit.SECONDS)
                activity.runOnUiThread {
                    when (state) {
                        CloudAuth.LinkState.DONE -> if (ticket === t) { ticket = null; page = Page.HOME; afterSignIn(null) }
                        CloudAuth.LinkState.DECLINED, CloudAuth.LinkState.EXPIRED -> if (ticket === t) ticketEnded = true
                        CloudAuth.LinkState.FULL -> if (ticket === t) ticketFull = true
                        CloudAuth.LinkState.PENDING -> if (ticket === t) ticketFull = false
                        null -> {}
                    }
                }
                if (state != null && state != CloudAuth.LinkState.PENDING && state != CloudAuth.LinkState.FULL) return@Thread
            }
        }, "pokedaisy-cloud-link").apply { isDaemon = true; start() }
    }

    @Composable
    private fun CodePage(m: GbaTextMetrics, small: GbaTextMetrics) {
        val t = ticket
        PageHint(tr("On your phone, scan this or open pokedaisy.com/link and sign in. Or on a signed-in PokeDaisy, open CLOUD SYNC > ADD A DEVICE and type the code."), m, small)
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(m.u * 4), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    t != null && !ticketEnded -> {
                        CoopQrCode(t.url, m)
                        Spacer(Modifier.height(m.u * 4))
                        GbaText(t.code, OptionColors.value, OptionColors.valueShadow, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(2.5f))
                        if (ticketFull) {
                            GbaText(tr("YOUR ACCOUNT HAS NO ROOM FOR ANOTHER DEVICE. REMOVE ONE UNDER DEVICES ON THE WEB AND THIS ONE SIGNS IN BY ITSELF."), OptionColors.value, OptionColors.valueShadow, small, maxLines = 3)
                        } else {
                            GbaText(tr("WAITING FOR YOUR OK…"), OptionColors.muted, OptionColors.mutedShadow, small)
                        }
                    }
                    ticketEnded -> {
                        GbaText(error?.uppercase() ?: tr("THIS CODE ENDED. GET A NEW ONE."), OptionColors.value, OptionColors.valueShadow, small, maxLines = 3)
                        Spacer(Modifier.height(m.u * 4))
                        OptionButton(tk("NEW CODE"), m, emphasis = true, onClick = { newCode() })
                    }
                    else -> GbaText(tr("GETTING A CODE…"), OptionColors.muted, OptionColors.mutedShadow, small)
                }
            }
        }
    }

    /** Signed in: FIRST SYNC shows next (nothing moves until the player has seen it); a device that had it syncs. */
    private fun afterSignIn(why: CloudException.Reason?) {
        if (why != null) return
        firstSync = null
        changed()
        if (!Cloud.firstSyncPending()) Cloud.syncLibrary(activity, library())
    }

    private var firstSync by mutableStateOf<Cloud.FirstSync?>(null)

    /**
     * A device's first sync for this account, before anything moves: how many games go up, come down, are already the
     * same, and differ on both sides (each of those asks when the game starts, nothing is overwritten).
     */
    @Composable
    private fun FirstSyncPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        LaunchedEffect(Unit) { Cloud.previewFirstSync(activity, library()) { f, why -> firstSync = f; error = why?.let(::reasonText) } }
        PageHint(tr("Before anything moves, here is what your first sync on this device will do. Nothing is overwritten: where a game differs here and in the cloud, you pick when it starts."), m, small)
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
                val f = firstSync
                if (f == null) {
                    GbaText(error?.uppercase() ?: tr("LOOKING AT YOUR GAMES…"), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                } else {
                    GbaText(tr("GOING UP TO THE CLOUD: {0}", f.up), OptionColors.label, OptionColors.labelShadow, m)
                    GbaText(tr("COMING DOWN FROM THE CLOUD: {0}", f.down), OptionColors.label, OptionColors.labelShadow, m)
                    GbaText(tr("ALREADY THE SAME: {0}", f.same), OptionColors.label, OptionColors.labelShadow, m)
                    GbaText(tr("DIFFERENT, YOU PICK WHEN EACH STARTS: {0}", f.differ), if (f.differ > 0) OptionColors.value else OptionColors.label,
                        if (f.differ > 0) OptionColors.valueShadow else OptionColors.labelShadow, m)
                    GbaText(tr("A save that comes down is backed up here first."), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        OptionButton(tk("NOT NOW"), m, onClick = leave)
                        OptionButton(tk("START SYNC"), m, emphasis = true, onClick = {
                            Cloud.confirmFirstSync(activity, library()) { changed() }
                            changed()
                        })
                    }
                }
            }
        }
        // A new device's settings can come before its saves: nothing here moves a save.
        LaunchedEffect(Unit) { loadSettings() }
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
                GbaText(tr("SETTINGS"), OptionColors.label, OptionColors.labelShadow, m)
                val cs = cloudSettings
                GbaText(cs?.let { tr("Settings from {0}, {1}: take them here before your saves if you like.", it.deviceName, ago(it.updatedAt).lowercase()) }
                    ?: tr("No settings in the cloud yet"), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                (error ?: notice)?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, maxLines = 3) }
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    OptionButton(tk("USE CLOUD SETTINGS"), m, enabled = cs != null, onClick = { cs?.let { confirm = Confirm.UseSettings(it) } })
                    OptionButton(tk("SEND MY SETTINGS"), m, onClick = { confirm = Confirm.SendSettings })
                }
            }
        }
    }

    // ---- signed in ----

    @Composable
    private fun AccountPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        val s = Cloud.status
        val p = prefs()
        LaunchedEffect(Unit) {
            Cloud.query({ it.api.keepVersions() }) { n, _ -> if (n != null) keep = n }
            loadAccount()
            loadSettings()
        }
        OptionListWindow(m, Modifier.fillMaxWidth().padding(bottom = m.u * 4)) {
            Column(Modifier.padding(horizontal = m.u * 4, vertical = m.u * 2)) {
                GbaText(tr("SIGNED IN AS"), OptionColors.label, OptionColors.labelShadow, m)
                GbaText((s.email ?: tr("YOUR ACCOUNT")).uppercase(), OptionColors.value, OptionColors.valueShadow, m)
                GbaText(tr("THIS DEVICE: {0}", s.deviceName.uppercase()), OptionColors.muted, OptionColors.mutedShadow, small)
                GbaText(statusLine(), if (s.problem != null) OptionColors.value else OptionColors.muted,
                    if (s.problem != null) OptionColors.valueShadow else OptionColors.mutedShadow, small, maxLines = 3)
                Row(Modifier.padding(vertical = m.u * 4), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    OptionButton(if (s.busy) tk("SYNCING…") else tk("SYNC NOW"), m, emphasis = true, enabled = !s.busy && p.cloudSyncSaves,
                        onClick = { Cloud.syncLibrary(activity, library()) })
                }
            }
        }
        val rows = listOf(
            groupTitle(tk("SAVES")),
            SettingRow(tk("SYNC SAVES"), if (p.cloudSyncSaves) tk("ON") else tk("OFF"), subtitle = "Off: nothing moves; you stay signed in") {
                p.cloudSyncSaves = !p.cloudSyncSaves; changed()
                if (p.cloudSyncSaves) Cloud.syncLibrary(activity, library())
            },
            SettingRow(tk("CLOUD SAVES"), heads?.size?.toString(), opensPage = true, subtitle = "Every game in the cloud and its older saves") {
                page = Page.SAVES; loadHeads()
            },
            SettingRow(tk("BACKUPS PER GAME"), keep.toString(), subtitle = "Older saves the cloud keeps for each game") { picker = Picker.Keep },
            SettingRow(tk("SAVES STORED"), tr("{0} OF {1}", account.saveCount, account.maxSaves),
                subtitle = "Every game's save and its older copies; past this, the oldest copies go") { loadAccount() },
            SettingRow(tk("CLOUD SPACE"), tr("{0} OF {1}", mb(account.usedBytes), mb(account.maxBytes)),
                subtitle = "Your saves and their older copies") { loadAccount() },
            SettingRow(tk("ACHIEVEMENTS"), if (p.cloudAchievements) tk("ON") else tk("OFF"),
                subtitle = "Each game's RetroAchievements go up beside its save, to see on the web") {
                p.cloudAchievements = !p.cloudAchievements; changed()
            },
            SettingRow(tk("COVERS"), if (p.cloudCovers) tk("ON") else tk("OFF"), labelBadge = NewFeatures.badge(NewFeatures.CLOUD_COVERS),
                subtitle = "Each game's cover from your library goes up beside its save, to see on the web") {
                p.cloudCovers = !p.cloudCovers; changed()
                if (p.cloudCovers) Cloud.syncLibrary(activity, library())
            },
            SettingRow(tk("LIVE VIEW"), if (p.cloudLiveView) tk("ON") else tk("OFF"), labelBadge = NewFeatures.badge(NewFeatures.CLOUD_LIVE_VIEW),
                subtitle = "While you play, your party, where you are and your battles show on the web as they happen") {
                p.cloudLiveView = !p.cloudLiveView; changed()
            },
            SettingRow(tk("MOBILE DATA"), if (p.cloudMobileData == 2) tk("OFF") else tk("ON"), subtitle = "Off: saves wait for Wi-Fi") {
                p.cloudMobileData = if (p.cloudMobileData == 2) 0 else 2; changed()
            },
            groupTitle(tk("SETTINGS")),
            SettingRow(tk("SEND MY SETTINGS"), null, subtitle = "This device's settings, buttons, hotkeys and cheats, for your other devices") {
                confirm = Confirm.SendSettings
            },
            SettingRow(tk("USE CLOUD SETTINGS"), cloudSettings?.let { ago(it.updatedAt) } ?: if (settingsLoaded) tk("NONE YET") else null,
                subtitle = cloudSettings?.let { tr("From {0}: every setting here becomes theirs", it.deviceName) } ?: tr("Send them from another device first")) {
                cloudSettings?.let { confirm = Confirm.UseSettings(it) }
            },
            groupTitle(tk("FRIENDS")),
            SettingRow(tk("FRIENDS"), null, opensPage = true, subtitle = "Add friends by code, see what they show, trade Pokémon") {
                page = Page.FRIENDS; friendsPages.open()
            },
            groupTitle(tk("DEVICES")),
            SettingRow(tk("DEVICES"), devices?.count { !it.revoked }?.toString(), opensPage = true, subtitle = "Rename this one, remove one you don't use") {
                page = Page.DEVICES; renameTo = Cloud.deviceName(activity); loadDevices()
            },
            SettingRow(tk("ADD A DEVICE"), null, opensPage = true, subtitle = "Type the code another device shows") { code = ""; waiting = null; page = Page.ADD_DEVICE },
            groupTitle(tk("ACCOUNT")),
            SettingRow(tk("PLAN"), when (account.plan) { "free" -> tk("FREE PLAN"); "basic" -> tk("BASIC PLAN"); else -> account.plan.uppercase() },
                subtitle = account.until?.let { end ->
                    if (account.expired) tr("Ended: your saves stay in the cloud to download")
                    else tr("Ends in {0} days", ((end - System.currentTimeMillis()) / 86_400_000L + 1).coerceAtLeast(1))
                } ?: tr("Your cloud space, saves and devices")) { loadAccount() },
            SettingRow(tk("SIGN OUT"), null, subtitle = "Your saves on this device stay") { confirm = Confirm.SignOut },
            SettingRow(tk("DELETE CLOUD DATA"), null, subtitle = "Every save in the cloud, and the account") { deleteWord = ""; confirm = Confirm.Delete },
        )
        LaunchedEffect(Unit) { loadDevices() }
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
        }
    }

    @Composable
    private fun AddDevicePage(m: GbaTextMetrics, small: GbaTextMetrics) {
        PageHint(tr("On the new device, open CLOUD SYNC and pick USE A CODE. Type the code it shows here. Only approve a code that's on your own device's screen right now."), m, small)
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                val w = waiting
                if (w == null) {
                    OptionTextField(code, { code = it.uppercase().take(9); error = null }, m, placeholder = "XXXX-XXXX", code = true)
                    OptionButton(if (busy) tk("LOOKING…") else tk("LOOK UP"), m, emphasis = true, enabled = !busy && code.count { it.isLetterOrDigit() } == 8, onClick = {
                        busy = true
                        Cloud.lookUpLink(code) { d, why -> busy = false; waiting = d; error = why?.let { if (it == CloudException.Reason.REFUSED) tr("No device is waiting with that code") else reasonText(it) } }
                    })
                } else {
                    GbaText(tr("THIS DEVICE WANTS TO JOIN YOUR CLOUD"), OptionColors.label, OptionColors.labelShadow, m)
                    GbaText(w.name.uppercase(), OptionColors.value, OptionColors.valueShadow, m)
                    GbaText(listOf(w.model, w.appVersion.takeIf { it.isNotEmpty() }?.let { "PokeDaisy $it" }).filterNotNull().joinToString("  "),
                        OptionColors.muted, OptionColors.mutedShadow, small)
                    Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        OptionButton(tk("DECLINE"), m, onClick = { Cloud.answerLink(code, false) { waiting = null; code = ""; page = Page.HOME } })
                        OptionButton(tk("APPROVE"), m, emphasis = true, onClick = {
                            Cloud.answerLink(code, true) { why -> error = why?.let(::reasonText); if (why == null) { waiting = null; code = ""; page = Page.HOME } }
                        })
                    }
                }
                error?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, maxLines = 3) }
            }
        }
    }

    @Composable
    private fun SavesPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        LaunchedEffect(Unit) { loadHeads() }
        val list = heads
        val tags = Cloud.tags
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            when {
                list == null -> GbaText(error?.uppercase() ?: tr("LOADING…"), OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(m.u * 4), maxLines = 3)
                list.isEmpty() -> GbaText(tr("NO SAVES IN THE CLOUD YET"), OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(m.u * 4))
                else -> {
                    val rows = list.sortedByDescending { it.updatedAt }.map { h ->
                        val here = Cloud.romForKey(h.gameKey)
                        val conflict = here != null && tags[here.absolutePath] == Cloud.Tag.CONFLICT
                        SettingRow(h.title.ifBlank { tk("A GAME") }, ago(h.updatedAt), opensPage = true,
                            badge = if (conflict) tk("CONFLICT") else null,
                            subtitle = listOfNotNull(tr("From {0}", h.deviceName), playTime(h.summary?.playMinutes),
                                achievementCounts[h.gameKey]?.counts?.let { tr("{0}/{1} achievements", it.unlocked, it.total) },
                                if (here == null) tr("Not on this device") else null).joinToString(" · ")) {
                            game = h; versions = null; page = Page.GAME; loadVersions(h)
                        }
                    }
                    GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
                }
            }
        }
    }

    @Composable
    private fun GamePage(m: GbaTextMetrics, small: GbaTextMetrics) {
        val h = game ?: return
        PageHint(tr("The newest save is first. RESTORE makes an older one the newest, on every device; the one it replaces stays here. Conflict copies are kept {0} days.", CloudLimits.CONFLICT_DAYS), m, small)
        (error ?: notice)?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, Modifier.padding(bottom = m.u * 4), maxLines = 3) }
        val list = versions
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            if (list == null) {
                GbaText(tr("LOADING…"), OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(m.u * 4))
            } else {
                val rows = list.map { v ->
                    SettingRow(ago(v.createdAt), if (v.id == h.versionId) tk("NEWEST") else null,
                        badge = when { v.kind == VersionKind.CONFLICT -> tk("CONFLICT"); v.pinned -> tk("PINNED"); v.kind == VersionKind.RESTORED -> tk("RESTORED"); v.kind == VersionKind.UPLOADED -> tk("UPLOADED"); v.kind == VersionKind.EDITED -> tk("EDITED"); else -> null },
                        subtitle = listOfNotNull(tr("From {0}", v.deviceName), playTime(v.summary?.playMinutes), v.summary?.badges?.let { tr("{0} badges", it) }).joinToString(" · ")) {
                        picker = Picker.Version(v)
                    }
                }
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
        }
    }

    @Composable
    private fun DevicesPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        LaunchedEffect(Unit) { loadDevices() }
        OptionListWindow(m, Modifier.fillMaxWidth().padding(bottom = m.u * 4)) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 2)) {
                GbaText(tr("THIS DEVICE'S NAME"), OptionColors.label, OptionColors.labelShadow, m)
                OptionTextField(renameTo, { renameTo = it.take(40) }, m)
                OptionButton(tk("SAVE NAME"), m, enabled = renameTo.isNotBlank() && renameTo != Cloud.deviceName(activity), onClick = {
                    prefs().cloudDeviceName = renameTo.trim()
                    Cloud.query({ it.api.renameDevice(renameTo.trim(), BuildConfig.VERSION_NAME) }) { _, why -> error = why?.let(::reasonText); loadDevices() }
                })
            }
        }
        error?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, Modifier.padding(m.u * 4), maxLines = 3) }
        val mine = Cloud.thisDeviceId()
        val list = devices
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            if (list == null) GbaText(tr("LOADING…"), OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(m.u * 4))
            else {
                val rows = list.sortedWith(compareBy({ it.revoked }, { -(it.lastSeen ?: 0) })).map { d ->
                    SettingRow(d.name.ifBlank { d.model }, if (d.revoked) tk("REMOVED") else d.lastSeen?.let(::ago),
                        badge = if (d.did == mine) tk("THIS DEVICE") else null,
                        subtitle = listOf(d.model, d.platform.uppercase(), d.appVersion).filter { it.isNotBlank() }.joinToString(" · "),
                        enabled = !d.revoked && d.did != mine) { confirm = Confirm.RemoveDevice(d) }
                }
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
        }
    }

    // ---- pick-lists and confirms ----

    /**
     * The page's pick-lists and confirms (SIGN OUT?, REMOVE THIS DEVICE?, ...). Drawn by SettingsActivity over the whole
     * window, beside its own pop-ups: inside [Content]'s column the row list took all the height and they had no room.
     */
    @Composable
    fun Overlays(m: GbaTextMetrics, small: GbaTextMetrics) {
        when (val p = picker) {
            Picker.Keep -> OptionSelector(tk("BACKUPS PER GAME"), CloudLimits.KEEP_CHOICES, keep, { it.toString() }, m, onPick = { n ->
                picker = null
                Cloud.query({ it.api.setKeepVersions(n) }) { _, why -> if (why == null) keep = n else error = reasonText(why) }
            }, onDismiss = { picker = null }, note = "Older saves past this are deleted from the cloud; pinned ones stay")
            is Picker.Version -> {
                val h = game
                val here = h?.let { Cloud.romForKey(it.gameKey) }
                val actions = buildList {
                    if (h != null && p.v.id != h.versionId && here != null) add("RESTORE")
                    add(if (p.v.pinned) "UNPIN" else "PIN")
                    add("USE FOR ANOTHER GAME")
                    add("SAVE TO DOWNLOADS")
                }
                OptionSelector(ago(p.v.createdAt), actions, "", ::actionLabel, m, onPick = { a ->
                    picker = null
                    when (a) {
                        "USE FOR ANOTHER GAME" -> picker = Picker.OtherGame(p.v)
                        "SAVE TO DOWNLOADS" -> {
                            val name = "${(h?.title ?: "save").ifBlank { "save" }} (${ago(p.v.createdAt).lowercase()}).sav"
                            Cloud.query({ e -> com.pokedaisy.app.cloud.CloudFiles.toDownloads(activity, name, e.api.download(h!!.gameKey, p.v.id)) }) { saved, why ->
                                error = when {
                                    why != null -> reasonText(why)
                                    saved == null -> tr("Couldn't write to Downloads")
                                    else -> null
                                }
                                notice = saved?.let { tr("In Downloads as {0}", it) }
                            }
                        }
                        "RESTORE" -> Cloud.query({ e ->
                            val g = Cloud.localGame(activity, here!!) ?: error("no game")
                            e.restore(g, p.v)
                        }) { _, why -> error = why?.let(::reasonText); h?.let(::loadVersions) }
                        else -> Cloud.query({ it.api.setPinned(h!!.gameKey, p.v, a == "PIN") }) { _, why -> error = why?.let(::reasonText); h?.let(::loadVersions) }
                    }
                }, onDismiss = { picker = null }, note = if (here == null) "This game isn't on this device: RESTORE works where it is" else null)
            }
            is Picker.OtherGame -> {
                val h = game
                val candidates = library().filter { f -> h != null && CloudKeys.cached(activity, f) != h.gameKey && Cloud.platformOf(f) == h.platform }
                if (h == null || candidates.isEmpty()) {
                    OptionConfirm(tk("USE FOR ANOTHER GAME"), tr("No other game on this device of the same console."), tk("OK"), m,
                        onConfirm = { picker = null }, onDismiss = { picker = null }, cancelLabel = null)
                } else {
                    OptionSelector(tk("USE FOR ANOTHER GAME"), candidates, candidates.first(), { GameTitles.label(activity, prefs(), it) }, m, onPick = { f ->
                        picker = null
                        Cloud.copyInto(activity, f, h.gameKey, p.v, null) { out ->
                            error = if (out is com.pokedaisy.app.cloud.CloudSync.Outcome.Downloaded) null else tr("That didn't work. Try again in a moment.")
                        }
                    }, onDismiss = { picker = null }, note = "It becomes that game's newest save, here and in the cloud; its old one is backed up and kept")
                }
            }
            null -> {}
        }
        when (val c = confirm) {
            is Confirm.RemoveDevice -> OptionConfirm(tk("REMOVE THIS DEVICE?"),
                tr("{0} is signed out of your cloud at once. Its saves on that device stay.", c.d.name), tk("REMOVE"), m,
                onConfirm = { confirm = null; Cloud.query({ it.api.revoke(c.d.did) }) { _, why -> error = why?.let(::reasonText); loadDevices() } },
                onDismiss = { confirm = null })
            Confirm.SendSettings -> OptionConfirm(tk("SEND YOUR SETTINGS?"),
                tr("Your settings, buttons, hotkeys and cheats replace the ones in the cloud. Sign-ins and keys never go."), tk("SEND"), m,
                onConfirm = {
                    confirm = null
                    Cloud.query({ it.api.putSettings(SettingsFile.exportText(activity), BuildConfig.VERSION_NAME) }) { _, why ->
                        error = why?.let(::reasonText)
                        if (why == null) notice = tr("Settings sent. On another device, open CLOUD SYNC and pick USE CLOUD SETTINGS.")
                        loadSettings()
                    }
                }, onDismiss = { confirm = null })
            is Confirm.UseSettings -> OptionConfirm(tk("USE THE CLOUD'S SETTINGS?"),
                tr("Every setting here becomes the one from {0}, then the app starts again. This device's sign-ins, keys and cloud setup stay.", c.s.deviceName),
                tk("USE THEM"), m, onConfirm = { confirm = null; useCloudSettings() }, onDismiss = { confirm = null })
            Confirm.SignOut -> OptionConfirm(tk("SIGN OUT?"), tr("This device stops syncing. Its saves stay, and the cloud keeps yours."), tk("SIGN OUT"), m,
                onConfirm = { confirm = null; Cloud.signOut(); changed() }, onDismiss = { confirm = null })
            Confirm.Delete -> com.pokedaisy.app.companion.ui.OptionOverlay(onDismiss = { confirm = null }) {
                Column {
                    com.pokedaisy.app.companion.ui.OptionTitleWindow(tk("DELETE CLOUD DATA?"), m)
                    OptionListWindow(m, Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                            GbaText(tr("Every save and older save in the cloud is deleted, then the account. This can't be undone. The saves on your devices stay. Type DELETE to go on."),
                                OptionColors.label, OptionColors.labelShadow, small, maxLines = 6)
                            OptionTextField(deleteWord, { deleteWord = it }, m, placeholder = "DELETE")
                            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                                OptionButton(tk("CANCEL"), m, onClick = { confirm = null })
                                OptionButton(tk("DELETE"), m, emphasis = true, enabled = deleteWord.trim() == "DELETE", onClick = {
                                    confirm = null
                                    Cloud.deleteAccount { why -> error = why?.let(::reasonText); changed() }
                                })
                            }
                        }
                    }
                }
            }
            null -> {}
        }
    }

    // ---- loading ----

    private fun loadHeads() {
        Cloud.query({ it.api.heads() }) { h, why -> heads = h ?: heads; error = why?.let(::reasonText) }
        Cloud.query({ it.api.achievements() }) { a, _ -> if (a != null) achievementCounts = a.associateBy { it.gameKey } }
    }
    private fun loadVersions(h: CloudHead) = Cloud.query({ it.api.versions(h.gameKey) }) { v, why -> versions = v ?: emptyList(); error = why?.let(::reasonText) }
    private fun loadDevices() = Cloud.query({ it.api.devices() }) { d, why -> devices = d ?: devices; error = why?.let(::reasonText) }
    private fun loadAccount() = Cloud.query({ it.api.account() }) { a, _ -> if (a != null) account = a }
    private fun loadSettings() = Cloud.query({ it.api.settings() }) { s, why -> if (why == null) { cloudSettings = s; settingsLoaded = true } }

    /** USE CLOUD SETTINGS: the newest settings file from the cloud put back here (SettingsFile's import), then a restart. */
    private fun useCloudSettings() = Cloud.query({ api ->
        val s = api.api.settings() ?: return@query null
        SettingsFile.importText(activity, s.text)
    }) { r, why ->
        when (r) {
            is SettingsFile.Imported.Done -> SettingsFile.restart(activity)
            is SettingsFile.Imported.Refused -> error = r.message
            null -> error = why?.let(::reasonText) ?: tr("No settings in the cloud yet")
        }
    }

    private fun statusLine(): String {
        val s = Cloud.status
        return when {
            s.problem != null -> reasonText(s.problem)
            s.busy -> tr("Syncing…")
            s.waitingUploads > 0 -> tr("{0} games waiting to sync", s.waitingUploads)
            s.lastSyncAt > 0 -> tr("Up to date, {0}", ago(s.lastSyncAt).lowercase())
            else -> tr("Not synced yet")
        }
    }

    companion object {
        /** A pick-list action's words (the actions are compared in English). */
        fun actionLabel(a: String) = when (a) {
            "RESTORE" -> tr("RESTORE")
            "PIN" -> tr("PIN")
            "UNPIN" -> tr("UNPIN")
            "USE FOR ANOTHER GAME" -> tr("USE FOR ANOTHER GAME")
            "SAVE TO DOWNLOADS" -> tr("SAVE TO DOWNLOADS")
            else -> a
        }

        fun reasonText(r: CloudException.Reason): String = when (r) {
            CloudException.Reason.OFFLINE -> tr("Can't reach the cloud right now. Your games play from this device and sync later.")
            CloudException.Reason.SIGNED_OUT -> tr("Signed out. Sign in again to sync.")
            CloudException.Reason.NOT_INVITED -> tr("Cloud sync is invite only while it's tested, and this account isn't on the list.")
            CloudException.Reason.PAUSED -> tr("Cloud sync is paused for now. Your saves on this device are fine.")
            CloudException.Reason.REVOKED -> tr("This device was removed from your cloud. Its saves are untouched.")
            CloudException.Reason.LIMIT -> tr("The cloud said no to that (a limit). Try again in a moment.")
            CloudException.Reason.FULL -> tr("Your cloud space is full. Delete older saves to make room.")
            CloudException.Reason.PLAN_ENDED -> tr("Your free time in the cloud ended. Your saves stay there to download; new ones wait here.")
            CloudException.Reason.REFUSED -> tr("The cloud said no to that.")
        }

        /** "JUST NOW", "5 MIN AGO", "3 H AGO", "2 DAYS AGO". */
        fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
            val s = ((now - at) / 1000).coerceAtLeast(0)
            return when {
                s < 60 -> tr("JUST NOW")
                s < 3600 -> tr("{0} MIN AGO", s / 60)
                s < 86400 -> tr("{0} H AGO", s / 3600)
                else -> tr("{0} DAYS AGO", s / 86400)
            }
        }

        fun playTime(minutes: Int?): String? = minutes?.let { tr("{0}:{1} played", it / 60, (it % 60).toString().padStart(2, '0')) }

        fun mb(bytes: Long) = tr("{0} MB", "%.1f".format(bytes / 1_048_576.0))
    }
}
