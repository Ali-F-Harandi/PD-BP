package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.i18n.tr

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.BuildConfig
import com.pokedaisy.app.FeatureFlags
import com.pokedaisy.app.GameTitles
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.RomArchive
import com.pokedaisy.app.RomPatcher
import com.pokedaisy.app.RomIdentity
import com.pokedaisy.app.SaveBackups
import com.pokedaisy.app.SaveStates
import com.pokedaisy.app.SavesLocation
import com.pokedaisy.app.CloudSettingsPages
import com.pokedaisy.app.companion.ui.BackgroundTasks
import com.pokedaisy.app.companion.data.RomCategory
import com.pokedaisy.app.companion.data.StateResume
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * CLOUD SYNC for the whole app: the sign-in, the engine ([CloudSync]) for the signed-in account, one worker thread for
 * every cloud call, and Compose state the screens read ([status], [tags]). Hidden behind [FeatureFlags.cloudSync] and a
 * build with the project's keys ([CloudConfig]); with either missing every entry point here does nothing.
 */
object Cloud {
    private const val TAG = "pokedaisy/cloud"

    /** What the screens show about the account and the last sync. */
    data class Status(
        val signedIn: Boolean = false,
        val email: String? = null,
        val deviceName: String = "",
        val busy: Boolean = false,
        val lastSyncAt: Long = 0,
        /** Why the last sync stopped (offline, not invited, paused, this device removed); null = fine. */
        val problem: CloudException.Reason? = null,
        val waitingUploads: Int = 0,
    )

    /** A library game's cloud tag. OTHER_COPY: the device has this game twice and another file's save is the one synced. */
    enum class Tag { SYNCED, WAITING, CONFLICT, OFF, OTHER_COPY }

    var status by mutableStateOf(Status())
        private set
    /** Library tags by ROM path. */
    var tags by mutableStateOf<Map<String, Tag>>(emptyMap())
        private set
    /** Bumped whenever something the screens list changed (heads, versions, devices, ROMs). */
    var generation by mutableStateOf(0)
        private set

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "pokedaisy-cloud").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    private var auth: CloudAuth? = null
    private var api: CloudApi? = null
    private var engine: CloudSync? = null
    private var engineUid: String? = null
    private lateinit var app: Context

    /** The ui-preview / tests' cloud: an in-memory one, signed in. */
    private var preview: FakeCloud.Device? = null
    /** ui-preview's signed-out shots: the screens show CLOUD SYNC with nobody signed in. */
    private var previewSignedOut = false

    fun endpoints() = CloudEndpoints(
        apiKey = BuildConfig.FIREBASE_API_KEY, project = BuildConfig.FIREBASE_PROJECT, bucket = BuildConfig.FIREBASE_BUCKET,
        webClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID,
    )

    /**
     * The flag is on, this build has the project's keys and it's PokeDaisy's own APK (CloudOrigin: a fork's build has
     * no cloud, keys or not): the screens show CLOUD SYNC.
     */
    fun available(context: Context) = preview != null || previewSignedOut ||
        (FeatureFlags.cloudSync(context) && endpoints().configured && CloudOrigin.allowed(CloudSigner.of(context)))

    /** Every request's transport, carrying this APK's package and certificate (CloudOrigin.headers). */
    private fun transport() = UrlTransport(always = CloudOrigin.headers(CloudSigner.of(app)))

    /** The cloud is on and signed in, and SYNC SAVES is on. */
    fun active(context: Context) = available(context) && status.signedIn && Prefs(context).cloudSyncSaves

    /**
     * [active], the player confirmed this device's first sync ([SyncState.confirmed]), and the connection is one MOBILE
     * DATA allows for saves (NOTHING: Wi-Fi only).
     */
    fun allowedNow(context: Context) = active(context) && engine()?.state?.confirmed == true &&
        !(Prefs(context).cloudMobileData == 2 && CloudNet.kind(context) == CloudNet.Kind.METERED)

    /** FIRST SYNC's numbers: games going up, coming down, already the same, different on both sides. */
    data class FirstSync(val up: Int, val down: Int, val same: Int, val differ: Int)

    /** Whether this device still has to see FIRST SYNC (signed in, never confirmed). */
    fun firstSyncPending(): Boolean = status.signedIn && engine()?.state?.confirmed == false

    /** FIRST SYNC's summary over the library's [roms], nothing changed (the cloud's worker; [done] on the UI thread). */
    fun previewFirstSync(context: Context, roms: List<File>, done: (FirstSync?, CloudException.Reason?) -> Unit) {
        worker.execute {
            val r = runCatching {
                val e = engine() ?: throw CloudException(CloudException.Reason.SIGNED_OUT)
                val heads = e.api.heads().associateBy { it.gameKey }
                var up = 0; var down = 0; var same = 0; var differ = 0
                val prefs = Prefs(context)
                val seen = HashSet<String>()
                for (rom in roms) {
                    if (CloudKeys.cached(context, rom) == null && rom.length() > 64L * 1024 * 1024 &&
                        !SavesLocation.saveFor(context, prefs, rom).isFile) continue
                    val g = localGame(context, rom) ?: continue
                    if (!seen.add(g.gameKey)) continue
                    when (e.preview(g, heads[g.gameKey])) {
                        SyncPlanner.Action.UPLOAD -> up++
                        SyncPlanner.Action.DOWNLOAD, SyncPlanner.Action.WAIT -> down++
                        SyncPlanner.Action.ADOPT, SyncPlanner.Action.NOTHING -> same++
                        SyncPlanner.Action.CONFLICT, SyncPlanner.Action.FIRST_CONFLICT, SyncPlanner.Action.ASK_ROLLBACK -> differ++
                        else -> {}
                    }
                }
                FirstSync(up, down, same, differ)
            }
            main.post { done(r.getOrNull(), reasonOf(r.exceptionOrNull())) }
        }
    }

    /** START SYNC on FIRST SYNC: from now on this device syncs; the library's games right away. */
    fun confirmFirstSync(context: Context, roms: List<File>, done: () -> Unit = {}) {
        worker.execute {
            engine()?.state?.confirmed = true
            main.post { syncLibrary(context, roms, done = done) }
        }
    }

    /**
     * Whether [rom] is the copy of its game whose save syncs (claiming the game when no copy has yet, or when the one
     * that had it is gone: renamed, moved, deleted). False: another file of the same game syncs; this one plays unsynced.
     */
    private fun isSyncedCopy(e: CloudSync, g: LocalGame, rom: File): Boolean {
        val linked = e.state[g.gameKey].path
        if (linked == rom.absolutePath) return true
        if (linked != null && File(linked).isFile) return false
        e.state.update(g.gameKey) { it.copy(path = rom.absolutePath) }
        return true
    }

    /** SYNC THIS COPY (the game's library menu): [rom]'s save becomes the one that syncs for its game. */
    fun useThisCopy(context: Context, rom: File, done: () -> Unit = {}) {
        worker.execute {
            val e = engine()
            val g = localGame(context, rom)
            if (e != null && g != null) e.state.update(g.gameKey) { it.copy(path = rom.absolutePath, conflict = false) }
            main.post { tags = tags + (rom.absolutePath to Tag.WAITING); generation++; done() }
        }
    }

    /** DON'T SYNC THIS GAME / SYNC THIS GAME (the library menu). */
    fun setGameOff(context: Context, rom: File, off: Boolean, done: () -> Unit = {}) {
        worker.execute {
            val e = engine()
            val g = localGame(context, rom)
            if (e != null && g != null) e.state.update(g.gameKey) { it.copy(off = off) }
            main.post { tags = tags + (rom.absolutePath to if (off) Tag.OFF else Tag.WAITING); generation++; done() }
        }
    }

    @Synchronized
    fun init(context: Context) {
        app = context.applicationContext
        if (auth != null || preview != null || previewSignedOut || !available(context)) return
        auth = CloudAuth(endpoints(), transport(), CloudTokenStore(app))
        refreshStatus()
    }

    fun deviceInfo(context: Context) = DeviceInfo(
        name = deviceName(context),
        // "AYN Thor", not "AYN AYN Thor": many makers already start the model with their name.
        model = Build.MODEL.orEmpty().let { m ->
            val maker = Build.MANUFACTURER.orEmpty()
            if (maker.isEmpty() || m.startsWith(maker, ignoreCase = true)) m else "$maker $m"
        }.trim(),
        platform = "android",
        appVersion = BuildConfig.VERSION_NAME,
    )

    fun deviceName(context: Context) = Prefs(context).cloudDeviceName.ifEmpty { Build.MODEL.orEmpty().ifEmpty { "Android" } }

    // ---- signing in ----

    /** SIGN IN WITH GOOGLE, once the account picker gave its token. [done] on the UI thread: null = in, else why not. */
    /** Google's sign-in waiting for the account's authenticator code (an account with one: the owner's). */
    var secondFactor by mutableStateOf<CloudAuth.SecondFactorNeeded?>(null)
        private set

    /** Done with null and [secondFactor] set when the account wants its authenticator code first ([finishSecondFactor]). */
    fun signInWithGoogle(context: Context, googleIdToken: String, done: (CloudException.Reason?) -> Unit) = run(done) {
        try {
            auth().signInWithGoogle(googleIdToken, deviceInfo(context))
        } catch (n: CloudAuth.SecondFactorNeeded) {
            main.post { secondFactor = n }
            return@run
        }
        afterSignIn()
    }

    /** The authenticator's code for the Google sign-in in [secondFactor]. */
    fun finishSecondFactor(code: String, done: (CloudException.Reason?) -> Unit) = run(done) {
        val n = secondFactor ?: throw CloudException(CloudException.Reason.SIGNED_OUT, "no sign-in waiting")
        auth().finishSecondFactor(n, code)
        main.post { secondFactor = null }
        afterSignIn()
    }

    fun cancelSecondFactor() { secondFactor = null }

    fun startLink(context: Context, done: (LinkTicket?, CloudException.Reason?) -> Unit) {
        worker.execute {
            val r = runCatching { auth().startLink(deviceInfo(context)) }
            main.post { done(r.getOrNull(), (r.exceptionOrNull() as? CloudException)?.reason ?: r.exceptionOrNull()?.let { CloudException.Reason.OFFLINE }) }
        }
    }

    /** One poll of a waiting code; on DONE the device is signed in. */
    fun pollLink(ticket: LinkTicket, done: (CloudAuth.LinkState?) -> Unit) {
        worker.execute {
            val r = runCatching { auth().pollLink(ticket) }.onSuccess { if (it == CloudAuth.LinkState.DONE) afterSignIn() }
            main.post { done(r.getOrNull()) }
        }
    }

    /** ADD A DEVICE (approving side): who waits behind [code]. */
    fun lookUpLink(code: String, done: (DeviceInfo?, CloudException.Reason?) -> Unit) {
        worker.execute {
            val r = runCatching { auth().lookUpLink(code) }
            main.post { done(r.getOrNull(), reasonOf(r.exceptionOrNull())) }
        }
    }

    fun answerLink(code: String, approve: Boolean, done: (CloudException.Reason?) -> Unit) = run(done) {
        auth().answerLink(code, approve)
    }

    /**
     * SIGN OUT, at once (UI thread): the session forgotten here and now, so a sync or download already running on the
     * worker fails its next call instead of holding the sign-out back; the engine is dropped behind it.
     */
    fun signOut() {
        runCatching { auth?.signOut() }.onFailure { Log.e(TAG, "sign out: ${it.javaClass.simpleName}") }
        status = Status(); tags = emptyMap(); secondFactor = null; generation++
        worker.execute { api = null; engine = null; engineUid = null }
    }

    fun deleteAccount(done: (CloudException.Reason?) -> Unit) = run(done) {
        auth().deleteAccount()
        api = null; engine = null; engineUid = null
        main.post { status = Status(); tags = emptyMap() }
    }

    // ---- syncing ----

    /**
     * Library open / SYNC NOW: every game of [roms] brought in step (one query for every head). Conflicts are tagged.
     */
    fun syncLibrary(context: Context, roms: List<File>, done: () -> Unit = {}) {
        if (!allowedNow(context)) { done(); return }
        // Floated over every page while it runs (BackgroundTasksOver); only the UI thread touches it.
        var task: BackgroundTasks.Task? = null
        main.post {
            status = status.copy(busy = true)
            task = BackgroundTasks.start(BackgroundTasks.CLOUD, tr("CLOUD SYNC"))
        }
        worker.execute {
            var problem: CloudException.Reason? = null
            val newTags = HashMap<String, Tag>()
            try {
                val e = engine() ?: return@execute
                val heads = e.api.heads().associateBy { it.gameKey }
                val prefs = Prefs(context)
                for ((i, rom) in roms.withIndex()) {
                    // A big DS cart with no save here isn't read whole just to look (its key is worked out when it starts).
                    if (CloudKeys.cached(context, rom) == null && rom.length() > 64L * 1024 * 1024 &&
                        !SavesLocation.saveFor(context, prefs, rom).isFile) continue
                    val g = localGame(context, rom) ?: continue
                    main.post { task?.progress(i + 1, roms.size, g.title) }
                    if (e.state[g.gameKey].off) { newTags[rom.absolutePath] = Tag.OFF; continue }
                    if (!isSyncedCopy(e, g, rom)) { newTags[rom.absolutePath] = Tag.OTHER_COPY; continue }
                    val out = e.sync(g, heads[g.gameKey], headKnown = true, gameOpen = openRom == rom.absolutePath || openGame == g.gameKey)
                    if (out is CloudSync.Outcome.Failed) Log.w(TAG, "sync ${g.title}: ${out.error.reason} ${out.error.message}")
                    if (out is CloudSync.Outcome.Failed && out.error.reason != CloudException.Reason.LIMIT) { problem = out.error.reason; break }
                    newTags[rom.absolutePath] = tagFor(e, g, out)
                    // The game's sprites for the website, once per ROM (never fails the sync).
                    if (out !is CloudSync.Outcome.Failed) {
                        runCatching { CloudArt.send(e.api, e.state, g, rom) }
                            .onFailure { Log.w(TAG, "sprites ${g.title}: ${it.javaClass.simpleName} ${it.message}") }
                        // A ROM hack's rules, so the website can read and edit its save.
                        runCatching { CloudRules.send(e.api, e.state, g, rom) }
                            .onFailure { Log.w(TAG, "rules ${g.title}: ${it.javaClass.simpleName} ${it.message}") }
                        // The cover the library shows, as the app got it (CLOUD SYNC > COVERS).
                        if (prefs.cloudCovers) runCatching { CloudCovers.send(context, e.api, e.state, g, rom) }
                            .onFailure { Log.w(TAG, "cover ${g.title}: ${it.javaClass.simpleName} ${it.message}") }
                    }
                }
            } catch (x: CloudException) {
                problem = x.reason
            } catch (x: Exception) {
                Log.w(TAG, "library sync: ${x.javaClass.simpleName}")
                problem = CloudException.Reason.REFUSED
            } finally {
                val p = problem
                if (auth?.session == null && preview == null) newTags.clear()   // signed out meanwhile: no tags come back
                main.post {
                    tags = tags + newTags
                    status = status.copy(busy = false, problem = p, lastSyncAt = if (p == null) System.currentTimeMillis() else status.lastSyncAt,
                        waitingUploads = tags.values.count { it == Tag.WAITING })
                    generation++
                    task?.let { t ->
                        BackgroundTasks.finish(t, if (p == null) tr("Up to date") else CloudSettingsPages.reasonText(p), failed = p != null)
                    }
                    handleProblem(p)
                    done()
                }
            }
        }
    }

    /**
     * The ROM on this device whose cloud key is the one asked for (a DS trade reads its cart), playable (an archive's
     * inner ROM unpacked into the cache), or null. Blocking.
     */
    fun cartFinder(context: Context, roms: List<File>): (String) -> File? = { key ->
        roms.firstOrNull { rom -> localGame(context, rom)?.gameKey == key }?.let { rom -> com.pokedaisy.app.RomArchive.playable(rom, context.cacheDir) ?: rom }
    }

    /** As [query], with the server's own words for a refusal ([CloudException.said]) for the screens. */
    fun <T> ask(block: (CloudSync) -> T, done: (T?, CloudException.Reason?, String?) -> Unit) {
        worker.execute {
            val r = runCatching { block(engine() ?: throw CloudException(CloudException.Reason.SIGNED_OUT)) }
            val x = r.exceptionOrNull()
            main.post {
                done(r.getOrNull(), if (x is com.pokedaisy.app.companion.data.save.TradeRefused) null else reasonOf(x),
                    (x as? com.pokedaisy.app.companion.data.save.TradeRefused)?.message ?: (x as? CloudException)?.said)
                if (r.isSuccess) generation++
            }
        }
    }

    /**
     * A step of a trade between friends ([CloudTrades]), on the worker. The games in [gameKeys] that are on this device
     * are synced first (unsent play goes up, so the trade edits the newest save) and again after (the edited save comes
     * down); a game open here, or waiting on a conflict, refuses the step. [done] on the UI thread: the result, or why not
     * (a [CloudException.Reason], or the games' own words for a trade they refuse).
     */
    fun <T> trade(context: Context, roms: List<File>, gameKeys: Set<String>, block: (CloudTrades) -> T, done: (T?, CloudException.Reason?, String?) -> Unit) {
        worker.execute {
            val r = runCatching {
                val e = engine() ?: throw CloudException(CloudException.Reason.SIGNED_OUT)
                val here = roms.mapNotNull { rom -> localGame(context, rom)?.takeIf { it.gameKey in gameKeys && isSyncedCopy(e, it, rom) } }
                fun bringInStep() {
                    for (g in here) {
                        if (openGame == g.gameKey) throw com.pokedaisy.app.companion.data.save.TradeRefused(tr("Close {0} first", g.title))
                        when (val out = e.sync(g)) {
                            is CloudSync.Outcome.Failed -> throw out.error
                            is CloudSync.Outcome.Conflict, is CloudSync.Outcome.Rollback ->
                                throw com.pokedaisy.app.companion.data.save.TradeRefused(tr("Pick which save of {0} to keep first", g.title))
                            else -> {}
                        }
                    }
                }
                bringInStep()
                val out = block(CloudTrades(e.api, cartFinder(context, roms)))
                runCatching { bringInStep() }.onFailure { Log.w(TAG, "after a trade: ${it.javaClass.simpleName}") }
                out
            }
            val x = r.exceptionOrNull()
            main.post {
                done(r.getOrNull(), if (x is com.pokedaisy.app.companion.data.save.TradeRefused) null else x?.let { reasonOf(it) },
                    (x as? com.pokedaisy.app.companion.data.save.TradeRefused)?.message ?: (x as? CloudException)?.said)
                if (r.isSuccess) generation++
            }
        }
    }

    /**
     * Before a game starts: its save brought in step, at most [CloudLimits.LAUNCH_CHECK_MS]. [done] on the UI thread with
     * what happened (null = no cloud, timed out or offline: play the local save); a [CloudSync.Outcome.Conflict] or
     * [CloudSync.Outcome.Rollback] waits for the player. Also reports another device holding the game ([lease]).
     */
    fun beforeLaunch(context: Context, rom: File, done: (CloudSync.Outcome?, CloudLease?) -> Unit) {
        if (!allowedNow(context)) { done(null, null); return }
        // The check either finishes before the game opens its save, or never writes it: once it has started (a download
        // may be under way) the timeout and SKIP wait for it; given up before it started, it only reads (uploads).
        val phase = java.util.concurrent.atomic.AtomicInteger(WAITING)
        launchPhase = phase
        openRom = rom.absolutePath   // from now on the library sync never writes this game's save
        var answered = false
        fun answer(o: CloudSync.Outcome?, l: CloudLease?) = main.post {
            if (answered) return@post
            answered = true
            done(o, l)
        }
        main.postDelayed({ if (phase.compareAndSet(WAITING, GAVE_UP)) answer(null, null) }, CloudLimits.LAUNCH_CHECK_MS)
        skipLaunch = { if (phase.compareAndSet(WAITING, GAVE_UP)) { answer(null, null); true } else phase.get() == GAVE_UP }
        worker.execute {
            val started = phase.compareAndSet(WAITING, STARTED)
            val r = runCatching {
                val e = engine() ?: return@runCatching null to null
                val g = localGame(context, rom) ?: return@runCatching null to null
                if (e.state[g.gameKey].off || !isSyncedCopy(e, g, rom)) return@runCatching null to null
                val lease = runCatching { e.api.lease(g.gameKey) }.getOrNull()
                    ?.takeIf { it.deviceId != e.api.deviceId && e.api.serverNow() - it.heartbeat < CloudLimits.LEASE_STALE_MS }
                // Gave up before starting: the game may have its save open now, so nothing is written.
                val out = e.syncOrSuggest(g, gameOpen = !started)
                tagLater(rom, tagFor(e, g, out))
                out to lease
            }.getOrDefault(null to null)
            if (started) { phase.set(DONE); answer(r.first, r.second) }
        }
    }

    private const val WAITING = 0
    private const val STARTED = 1
    private const val GAVE_UP = 2
    private const val DONE = 3
    @Volatile private var launchPhase: java.util.concurrent.atomic.AtomicInteger? = null

    /**
     * SKIP on "Checking your cloud save…": true = the game may start now (the check hadn't begun, so it won't write);
     * false = a check is running and may be writing the save: wait for its answer.
     */
    @Volatile var skipLaunch: () -> Boolean = { true }
        private set

    /** USE IT on "use this save?" (a same-named game's cloud save), or USE FOR ANOTHER GAME on a version. */
    fun copyInto(context: Context, rom: File, fromKey: String, version: CloudVersion?, from: CloudHead?, done: (CloudSync.Outcome?) -> Unit) {
        worker.execute {
            val out = runCatching {
                val e = engine() ?: return@runCatching null
                val g = localGame(context, rom) ?: return@runCatching null
                if (openGame == g.gameKey && openRom != rom.absolutePath) return@runCatching null
                e.copyInto(g, fromKey, version, from).also { tagLater(rom, tagFor(e, g, it)) }
            }.getOrNull()
            main.post { generation++; done(out) }
        }
    }

    /** The player's answer to a conflict / rollback window. [done] on the UI thread. */
    fun resolve(context: Context, rom: File, keepLocal: Boolean?, done: (CloudSync.Outcome?) -> Unit) {
        worker.execute {
            val out = runCatching {
                val e = engine() ?: return@runCatching null
                val g = localGame(context, rom) ?: return@runCatching null
                when (keepLocal) {
                    true -> e.keepLocal(g)
                    false -> e.keepCloud(g)
                    null -> { e.decideLater(g); null }
                }.also { tagLater(rom, if (it == null) Tag.CONFLICT else tagFor(e, g, it)) }
            }.getOrNull()
            main.post { generation++; done(out) }
        }
    }

    /** The game key of the game open on this device: no download touches it, its lease is held. */
    @Volatile var openGame: String? = null
        private set
    /** The ROM being launched or played (set at once, before any hashing): the library sync never writes its save. */
    @Volatile private var openRom: String? = null

    private var leaseBeat: Runnable? = null

    /** A launch the player called off before the game started (CANCEL on "open on another device"). */
    fun launchCancelled(rom: File) {
        if (openRom == rom.absolutePath) openRom = null
    }

    /** A game just started: hold its "open on <device>" lease while it runs. */
    fun gameStarted(context: Context, rom: File) {
        if (!allowedNow(context)) return
        openRom = rom.absolutePath
        worker.execute {
            val g = localGame(context, rom) ?: return@execute
            openGame = g.gameKey
            runCatching { engine()?.api?.holdLease(g.gameKey) }
        }
        leaseBeat?.let(main::removeCallbacks)
        leaseBeat = object : Runnable {
            override fun run() {
                val key = openGame ?: return
                worker.execute { runCatching { engine()?.api?.holdLease(key) } }
                main.postDelayed(this, CloudLimits.LEASE_BEAT_MS)
            }
        }.also { main.postDelayed(it, CloudLimits.LEASE_BEAT_MS) }
    }

    /** What was last sent of each game's RetroAchievements ([RaSnapshot.fingerprint]): an unchanged list isn't sent again. */
    private val sentAchievements = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * The game's save was just finished: closed, put to sleep, or a copy while it's played ([stillOpen]). Sends it if it
     * changed; never downloads here. [achievements]: the game's RetroAchievements as they stand, sent beside it when
     * they changed (CLOUD SYNC > ACHIEVEMENTS). [guide]: its GUIDE for the website ([CloudGuides]), sent when it changed.
     * [logs]: its NUZLOCKE run and SHINY HUNT log for the website ([CloudLogs]), the same. [look]: its TRAINER CARD, badges
     * and map head for the website ([CloudLooks]), drawn here and sent when the picture changed. [map]: its region map
     * and where the player is on it ([CloudMaps]), the same. [items]: its item icons ([CloudItems]), once.
     */
    fun afterPlay(context: Context, rom: File, stillOpen: Boolean, snapshot: ByteArray? = null, achievements: RaSnapshot? = null,
                  guide: CloudGuides.Built? = null, logs: CloudLogs.Logs? = null, look: CloudLooks.Seen? = null,
                  map: CloudMaps.Built? = null, items: CloudItems.Built? = null) {
        if (!stillOpen && openRom == rom.absolutePath) openRom = null
        if (!allowedNow(context)) return
        if (!stillOpen) leaseBeat?.let(main::removeCallbacks)
        worker.execute {
            val e = engine() ?: return@execute
            val real = localGame(context, rom) ?: return@execute
            if (e.state[real.gameKey].off || !isSyncedCopy(e, real, rom)) return@execute
            // A copy taken between frames (the game still running): read from it, never written over.
            val copy = snapshot?.let { b -> File(context.cacheDir, "cloud-snapshot.sav").also { it.writeBytes(b) } }
            val g = if (copy != null) real.copy(save = copy) else real
            val out = runCatching { e.afterPlay(g) }.getOrNull()
            copy?.delete()
            if (achievements != null && Prefs(context).cloudAchievements) sendAchievements(e.api, real.gameKey, achievements)
            if (guide != null && out !is CloudSync.Outcome.Failed) runCatching { CloudGuides.send(e.api, real.gameKey, guide) }
                .onFailure { Log.i(TAG, "guide not sent: ${it.message}") }
            if (logs != null && out !is CloudSync.Outcome.Failed) runCatching { CloudLogs.send(e.api, real.gameKey, logs) }
                .onFailure { Log.i(TAG, "logs not sent: ${it.message}") }
            if (look != null && out !is CloudSync.Outcome.Failed) runCatching { CloudLooks.send(e.api, real.gameKey, look) }
                .onFailure { Log.i(TAG, "card picture not sent: ${it.message}") }
            if (map != null && out !is CloudSync.Outcome.Failed) runCatching { CloudMaps.send(e.api, real.gameKey, map) }
                .onFailure { Log.i(TAG, "map not sent: ${it.message}") }
            if (items != null && out !is CloudSync.Outcome.Failed) runCatching { CloudItems.send(e.api, real.gameKey, items) }
                .onFailure { Log.i(TAG, "item icons not sent: ${it.message}") }
            if (!stillOpen) {
                if (openGame == real.gameKey) openGame = null
                if (openRom == rom.absolutePath) openRom = null
                runCatching { e.api.dropLease(g.gameKey) }
                CloudLive.ended(e.api, real.gameKey)
            }
            out?.let { tagLater(rom, tagFor(e, real, it)) }
        }
    }

    /** Worker thread. A refusal (the server's 10 s between two, offline) leaves it to the next time the save goes up. */
    internal fun sendAchievements(api: CloudApi, gameKey: String, s: RaSnapshot) {
        val print = s.fingerprint
        if (sentAchievements[gameKey] == print) return
        runCatching { api.putAchievements(gameKey, s) }
            .onSuccess { sentAchievements[gameKey] = print; main.post { generation++ } }
            .onFailure { Log.i("pokedaisy/cloud", "achievements not sent: ${it.message}") }
    }

    /** LIVE VIEW's send ([CloudLive], its own thread): false when there's no session or the server said too soon. */
    internal fun sendLive(gameKey: String, fields: Map<String, Any?>, ended: Boolean): Boolean =
        engine()?.api?.setLive(gameKey, fields, ended) ?: false

    /** Whether the cloud moved on past this device's copy of [rom] while it was asleep (CLOSE AND LOAD?). */
    fun movedSince(context: Context, rom: File, done: (CloudHead?) -> Unit) {
        if (!active(context)) { done(null); return }
        worker.execute {
            val head = runCatching {
                val e = engine() ?: return@runCatching null
                val g = localGame(context, rom) ?: return@runCatching null
                val h = e.api.head(g.gameKey) ?: return@runCatching null
                h.takeIf { e.state[g.gameKey].base?.rev?.let { it != h.rev } == true && h.deviceId != e.api.deviceId }
            }.getOrNull()
            main.post { done(head) }
        }
    }

    // ---- what the screens list ----

    /** Runs [block] with the engine on the worker; [done] gets its answer or the failure's reason, on the UI thread. */
    fun <T> query(block: (CloudSync) -> T, done: (T?, CloudException.Reason?) -> Unit) {
        worker.execute {
            val r = runCatching { block(engine() ?: throw CloudException(CloudException.Reason.SIGNED_OUT)) }
            main.post { done(r.getOrNull(), reasonOf(r.exceptionOrNull())); if (r.isSuccess) generation++ }
        }
    }

    fun syncState(): SyncState? = engine?.state

    /** [rom]'s platform from its header alone ("gb", "gbc", "gba", "nds"), cheap enough for a list. */
    fun platformOf(rom: File): String {
        val head = RomArchive.readAt(rom, 0, 0x200) ?: ByteArray(0)
        return when (RomPatcher.platformOf(head)) {
            RomPatcher.Platform.GB -> "gb"
            RomPatcher.Platform.GBC -> "gbc"
            RomPatcher.Platform.NDS -> "nds"
            RomPatcher.Platform.GBA -> "gba"
        }
    }

    fun localGame(context: Context, rom: File): LocalGame? {
        // A Mac's "._<name>" file beside a game (its metadata, copied onto SD cards) is never a game.
        if (rom.name.startsWith("._")) return null
        val key = CloudKeys.of(context, rom) ?: return null
        romsByKey[key] = rom
        val platform = when (GameTitles.platform(context, rom) ?: GameTitles.platformOf(rom) { key }) {
            RomCategory.GB -> "gb"
            RomCategory.GBC -> "gbc"
            RomCategory.NDS -> "nds"
            RomCategory.N3DS -> return null
            else -> "gba"
        }
        val prefs = Prefs(context)
        val code = if (platform == "gba") runCatching { RomIdentity.gameCode(rom) }.getOrNull() else null
        return LocalGame(
            gameKey = key,
            title = GameTitles.label(context, prefs, rom),
            platform = platform,
            save = SavesLocation.saveFor(context, prefs, rom),
            gameCode = code,
            retail = GameTitles.isRetail(key),
        )
    }

    // ---- the plumbing ----

    private fun auth(): CloudAuth = auth ?: throw CloudException(CloudException.Reason.SIGNED_OUT)

    @Synchronized
    private fun engine(): CloudSync? {
        preview?.let { p -> return engine ?: CloudSync(p, SyncState(File(app.filesDir, "cloud/preview/state.json")), hooks).also { engine = it } }
        val a = auth ?: return null
        val s = a.session ?: return null
        if (engine == null || engineUid != s.uid) {
            val fresh = FirebaseCloudApi(a, transport(), deviceName(app))
            api = fresh
            engine = CloudSync(fresh, SyncState(File(app.filesDir, "cloud/${s.uid}/state.json")), hooks)
            engineUid = s.uid
        }
        return engine
    }

    private val hooks = object : SaveHooks {
        // A new backup, or the newest one already holds these bytes (snapshot skips a copy of the same save).
        override fun backup(save: File): Boolean = SaveBackups.snapshot(save, force = true) != null ||
            SaveBackups.list(save).firstOrNull()?.let { SaveBackups.sameSave(it.readBytes(), save.readBytes()) } == true

        override fun replaced(game: LocalGame) {
            // The resume point holds the old save: the next start boots from the new one (as LOAD SAVE does).
            val rom = romFor(game) ?: return
            runCatching {
                val crc = SaveStates.crc32(rom)
                StateResume.startFresh(SaveStates(app.getExternalFilesDir(null) ?: app.filesDir, crc).files)
            }
        }
    }

    /** The ROM file a game's key came from (for its states' folder). */
    private fun romFor(game: LocalGame): File? = romsByKey[game.gameKey]

    /** This device's id in the account (DEVICES' THIS DEVICE tag). */
    fun thisDeviceId(): String? = preview?.deviceId ?: auth?.session?.did

    /** This device's ROM for a cloud game, if the library has listed it. */
    fun romForKey(gameKey: String): File? = romsByKey[gameKey]

    private val romsByKey = java.util.concurrent.ConcurrentHashMap<String, File>()

    private fun afterSignIn() {
        engine = null
        engine()?.let { e ->
            runCatching { e.api.renameDevice(deviceName(app), BuildConfig.VERSION_NAME) }
        }
        refreshStatus()
    }

    private fun refreshStatus() {
        val s = auth?.session
        val name = if (::app.isInitialized) deviceName(app) else ""
        val apply = { status = status.copy(signedIn = s != null || preview != null, email = s?.email ?: preview?.let { "you@example.com" }, deviceName = name) }
        // At app start (init, on the main thread) at once: the library's first resume asks [active] before a post would land.
        if (Looper.myLooper() == Looper.getMainLooper()) apply() else main.post { apply() }
    }

    private fun handleProblem(p: CloudException.Reason?) {
        // Removed from the list or this device revoked: signed out here, the files untouched.
        if (p == CloudException.Reason.REVOKED || p == CloudException.Reason.SIGNED_OUT) {
            worker.execute { runCatching { auth?.signOut() }; engine = null; api = null; engineUid = null; refreshStatus() }
        }
    }

    private fun tagFor(e: CloudSync, g: LocalGame, out: CloudSync.Outcome): Tag = when {
        e.state[g.gameKey].off -> Tag.OFF
        out is CloudSync.Outcome.Conflict || out is CloudSync.Outcome.Rollback || e.state[g.gameKey].conflict -> Tag.CONFLICT
        out is CloudSync.Outcome.Failed || out is CloudSync.Outcome.Waiting || out is CloudSync.Outcome.Unreadable -> Tag.WAITING
        else -> Tag.SYNCED
    }

    private fun tagLater(rom: File, tag: Tag) = main.post { tags = tags + (rom.absolutePath to tag) }

    private fun reasonOf(t: Throwable?): CloudException.Reason? = when (t) {
        null -> null
        is CloudException -> t.reason
        else -> CloudException.Reason.REFUSED
    }

    private fun run(done: (CloudException.Reason?) -> Unit, block: () -> Unit) {
        worker.execute {
            val r = runCatching(block)
            val why = reasonOf(r.exceptionOrNull())
            if (why != null) {
                val t = r.exceptionOrNull()
                // What failed, never what was sent (tokens): the exception's kind and our own message.
                Log.w(TAG, "call failed: $why (${t?.javaClass?.simpleName}: ${if (t is CloudException) t.message else ""})")
            }
            main.post { done(why); generation++ }
        }
    }

    /** ui-preview: a signed-in device of [cloud] (never the network). */
    fun usePreview(context: Context, cloud: FakeCloud.Device, firstSyncDone: Boolean = true) {
        app = context.applicationContext
        previewSignedOut = false
        preview = cloud
        engine = null
        engine()?.state?.confirmed = firstSyncDone
        status = Status(signedIn = true, email = "you@example.com", deviceName = cloud.deviceName, lastSyncAt = System.currentTimeMillis())
    }

    /** ui-preview: CLOUD SYNC shown, nobody signed in. */
    fun usePreviewSignedOut(context: Context) {
        app = context.applicationContext
        preview = null
        engine = null
        previewSignedOut = true
        status = Status()
    }

    /** For the tests and previews: drains the worker. */
    fun settle() { worker.submit {}.get(10, TimeUnit.SECONDS) }

    /** Remember which ROM file a key came from (the library tells us as it lists games). */
    fun know(context: Context, rom: File) {
        CloudKeys.cached(context, rom)?.let { romsByKey[it] = rom }
    }
}
