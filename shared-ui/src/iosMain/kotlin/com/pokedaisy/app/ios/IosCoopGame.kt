package com.pokedaisy.app.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.CoopApp
import com.pokedaisy.app.CoopBattleSession
import com.pokedaisy.app.CoopBattleField
import com.pokedaisy.app.EmeraldBattleField
import com.pokedaisy.app.CoopEmu
import com.pokedaisy.app.CoopFrameHook
import com.pokedaisy.app.CoopGlueEnv
import com.pokedaisy.app.CoopGuards
import com.pokedaisy.app.CoopLock
import com.pokedaisy.app.CoopPresence
import com.pokedaisy.app.CoopPresenceChannel
import com.pokedaisy.app.LockNative
import com.pokedaisy.app.PartnerCore
import com.pokedaisy.app.companion.PlayerLookSession
import com.pokedaisy.app.companion.coop.CoopEndpointSession
import com.pokedaisy.app.companion.coop.CoopGameStartup
import com.pokedaisy.app.companion.coop.CoopGameShutdown
import com.pokedaisy.app.companion.coop.CoopGameSettings
import com.pokedaisy.app.companion.coop.CoopPair
import com.pokedaisy.app.companion.coop.CoopSaveId
import com.pokedaisy.app.companion.coop.EMERALD_COOP_SHA1
import com.pokedaisy.app.companion.coop.coopLog
import com.pokedaisy.app.companion.coop.coopRetailSha1
import com.pokedaisy.app.companion.coop.lock.CoopLockStore
import com.pokedaisy.app.companion.coop.lock.LockWait
import com.pokedaisy.app.companion.data.LookChar
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.coop.CoopIdentity
import com.pokedaisy.app.companion.data.coop.FileCatchStore
import com.pokedaisy.app.companion.data.coop.PartnerArt
import com.pokedaisy.app.companion.data.coop.PartnerPlacement
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CoopOverlayState
import com.pokedaisy.app.companion.ui.MenuKey
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.core.PkCoopCore
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

/** Binds the shared co-op game to the iOS controller, routing native work onto the dedicated emulator thread. */
internal class IosCoopGame(
    private val rom: Path,
    private val save: Path,
    private val files: Path,
    private val look: PlayerLookSession,
    private val postToEmu: (() -> Unit) -> Unit,
    private val runBetweenFrames: (Long, () -> Unit) -> Boolean,
    private val setFrameGate: (((Int) -> Int?)?) -> Unit,
) {
    private val endpoint = IosCoopHost.session
    private val link = endpoint.link
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val startedAt = TimeSource.Monotonic.markNow()
    private fun now() = startedAt.elapsedNow().inWholeMilliseconds
    private val battle = CoopBattleSession(::now) { PkCoopCore }
    val overlay = CoopOverlayState()
    /** FAST FORWARD TOGETHER: the shared runner (as Android's), made with the story lock; the host points it at its game run. */
    val speedRunner = com.pokedaisy.app.companion.coop.speed.CoopSpeedRunner(scope)
    /** The game's buttons on the speed prompts over the game: as one opens, [onSpeedTakesKeys] lets go of the game's held keys. */
    var onSpeedTakesKeys: () -> Unit = {}
    val speedKeys = com.pokedaisy.app.companion.ui.CoopSpeedKeys().apply { onTakeKeys = { onSpeedTakesKeys() } }
    @Volatile private var hook: CoopFrameHook? = null
    @Volatile private var startupPending = false
    private val startup = CoopGameStartup { pending ->
        startupPending = pending
        setFrameGate(if (pending) ({ _: Int -> null }) else if (engaged) ::beforeFrame else null)
    }
    private val shutdown = CoopGameShutdown(
        restoreBattle = battle::stopNow,
        resumeBattles = battle::resume,
        stopEndpoint = { if (started) endpoint.stopGame() },
        detachGame = ::detach,
    )
    private val settings = CoopGameSettings(
        startup = startup,
        ownSave = { activePair?.ownSave },
        refuseBattle = ::refuseBattle,
        pauseBattles = shutdown::stopBattle,
        resumeBattles = shutdown::resume,
        detach = shutdown::detachAfterEndpointStop,
    )
    @Volatile private var started = false
    @Volatile private var activePair: CoopPair? = null
    private var pair by mutableStateOf<CoopPair?>(null)
    @Volatile private var activeLock: CoopLock? = null
    var storyLock by mutableStateOf<CoopLock?>(null)
        private set
    val partnerName get() = activePair?.partner?.name ?: tr("Partner")
    val engaged get() = activePair != null
    val battleActive get() = battle.busy
    val blocksLoad get() = startupPending || CoopGuards.statesBlocked
    @Volatile private var presence: CoopPresence? = null
    private val artLock = SynchronizedObject()
    private val art = mutableMapOf<Pair<Boolean, LookChar?>, ByteArray?>()
    private var artJob: Job? = null

    private val emulation = object : CoopEmu {
        override fun post(job: () -> Unit) { postToEmu(job) }
        override fun runBetweenFrames(waitMs: Long, job: () -> Unit): Boolean =
            this@IosCoopGame.runBetweenFrames(waitMs, job)
    }

    fun start(code: String?, revision: Int, cheatsLoaded: () -> Boolean) {
        if (started || shutdown.detached) return
        started = true
        val fs = FileSystem.SYSTEM
        val size = fs.metadataOrNull(rom)?.size ?: 0L
        val retail = CoopEndpointSession.mayBeRetailEmerald(code, size)
        if (retail) {
            // Gate frames immediately before the first emulator frame runs while async pairing resolution completes.
            startupPending = true
            setFrameGate { _: Int -> null }
        }
        scope.launch {
            if (shutdown.detached) return@launch
            endpoint.bindGameSettings(settings)
            if (!retail) {
                endpoint.startUnsupportedGame()
                return@launch
            }
            startup.start(scope, resolve = {
                withContext(Dispatchers.Default) {
                    val hash = coopRetailSha1(code, revision, size, { RomIdentityReader.forPath(rom).sha1() }) { fs.source(rom) }
                    val selection = endpoint.lookupGame(hash, save)
                    // English Emerald only on iOS for now: German Emerald (COOP_EMERALD_SHA1S) gets no lock, so nothing is attached.
                    selection to selection.decide(false).pair?.takeIf { selection.romSha1 == EMERALD_COOP_SHA1 }?.let { makeStoryLock(it.ownSave, it) }
                }
            }) { (selection, lock) ->
                val decision = selection.decide(cheatsLoaded())
                val paired = decision.pair
                if (paired != null && lock != null) attach(paired.ownSave, paired, lock)
                endpoint.startForGame(decision)
            }
        }
    }

    private fun attach(id: CoopSaveId, paired: CoopPair, lock: CoopLock) {
        activePair = paired
        pair = paired
        com.pokedaisy.app.companion.WildPins.host?.unpin()
        val channel = CoopPresenceChannel(link)
        presence = CoopPresence(IosPartnerCore, ::now, ::partnerArt).also { player ->
            player.link = channel
            scope.launch { channel.received.collect(player::onReceived) }
        }
        battle.attach(object : CoopApp {
            override val coopOn = true
            override val emu = emulation
            override val overlay get() = this@IosCoopGame.overlay
            override val env = gameFacts(id, paired)
            override fun core() = PkCoopCore
            override fun setHook(hook: CoopFrameHook?) { this@IosCoopGame.hook = hook }
        }, link, EMERALD_COOP_SHA1)

        activeLock = lock
        storyLock = lock
        lock.start()
        scope.launch { link.messages.collect(lock::onMessage) }
        // FAST FORWARD TOGETHER, as on Android: every speed control asks the partner, the partner's asks are answered here.
        speedRunner.start(link, paired, ::now, battleBusy = { CoopGuards.battleActive() })
    }

    private fun makeStoryLock(id: CoopSaveId, paired: CoopPair) = CoopLock(
        link, CoopLockStore(IosCoopHost.directory() / "locks.json"), id.key,
        paired.partner.save.key, IosStoryCore, { battleField.partySize() ?: 0 }, ::now, battle::storyPending,
    )

    private val battleField = EmeraldBattleField(
        PkApiCore::read, PkCoopCore::partnerPosition, { presence?.lastReceived },
        { (activeLock?.ui?.value?.waiting as? LockWait.AtStory)?.eventId },
    )

    private fun gameFacts(id: CoopSaveId, paired: CoopPair) = object : CoopGlueEnv, CoopBattleField by battleField {
        override val range get() = iosPreferences.coopNearbyRange
        override fun partnerName() = paired.partner.name
        override fun identity() = CoopIdentity(id.name, if (look.isFemale) 1 else 0, (id.secretId shl 16) or id.trainerId)
        override fun beforeSave() = runCatching { StateFiles.backupBattery(save) != null }.getOrDefault(false)
        override fun busyChanged(busy: Boolean) { IosAchievements.session.coopBattle = busy }

        override fun playTogetherOnly() = activeLock?.ui?.value?.locked == true
        override fun pairKey() = id.key + ":" + paired.partner.peer.hex
        override fun catchStore() = FileCatchStore(IosCoopHost.directory() / "catches.txt")
        override fun log(text: String) = coopLog(text)
    }


    private fun partnerArt(female: Boolean, look: LookChar?): ByteArray? {
        val key = female to look
        synchronized(artLock) {
            if (key in art || artJob?.isActive == true) return art[key]
            artJob = scope.launch {
                val built = withContext(Dispatchers.Default) {
                    runCatching { PartnerArt.build(files, rom.readBytes(), female, look) }.getOrNull()
                }
                synchronized(artLock) { art[key] = built }
            }
        }
        return null
    }

    fun beforeFrame(keys: Int): Int? {
        val running = hook ?: return keys
        val allowed = running.beforeFrame(keys)
        activeLock?.onFrame()
        return allowed.takeUnless { CoopGuards.held }
    }

    fun afterFrame(field: Boolean) {
        hook?.afterFrame()
        presence?.let {
            it.myLook = look.wornHero
            it.myFemale = look.isFemale
            it.onFrame(field)
        }
    }

    fun refuseBattle(): Boolean {
        if (!battleActive) return false
        overlay.showNotice(tr("Not during a co-op battle."))
        return true
    }

    fun refuseLoad(): Boolean {
        if (refuseBattle()) return true
        if (!blocksLoad) return false
        overlay.showNotice(tr("Not while PLAY TOGETHER ONLY is on."))
        return true
    }

    fun refuseCheats(on: Boolean): Boolean {
        if (refuseBattle()) return true
        if (!CoopEndpointSession.refusesCheats(on, engaged)) return false
        overlay.showNotice(tr("Not while co-op is on."))
        return true
    }

    /** A game button for a co-op overlay: the battle's first (it can't wait), else FAST FORWARD TOGETHER's prompt. */
    fun key(key: MenuKey): Boolean {
        if (battle.takeKey(key)) return true
        val speed = speedRunner.speed.value ?: return false
        return speedKeys.takesKeys(speed.ui.value) && speedKeys.key(speed.ui.value, key, speed)
    }
    fun saveForSuspend(save: () -> Boolean): Boolean = shutdown.saveIfRestored(save)
    fun resumeGame() = shutdown.resume()

    fun close() {
        shutdown.terminate()
    }

    private fun detach() {
        battle.detach()
        hook = null
        speedRunner.stop { close -> emulation.runBetweenFrames(2_500L, close) }
        setFrameGate(null)
        val lockToClose = activeLock
        val presenceToStop = presence
        val wasEngaged = engaged
        activeLock = null
        storyLock = null
        presence = null
        activePair = null
        pair = null
        if (lockToClose != null || presenceToStop != null || wasEngaged) {
            emulation.runBetweenFrames(2_500L) {
                lockToClose?.close()
                presenceToStop?.stop()
                if (wasEngaged) PkCoopCore.disable()
            }
        }
        endpoint.unbindGameSettings(settings)
        startup.cancel()
        scope.cancel()
    }
}

private object IosPartnerCore : PartnerCore {
    override fun self() = PkCoopCore.partnerPosition()
    override fun setArt(art: ByteArray?) = PkCoopCore.partnerArt(art)
    override fun place(p: PartnerPlacement?) = PkCoopCore.placePartner(p)
}

private object IosStoryCore : LockNative {
    override fun install() = PkCoopCore.installStoryLock()
    override fun uninstall() = PkCoopCore.uninstallStoryLock()
    override fun setActive(on: Boolean) = PkCoopCore.activateStoryLock(on)
    override fun held() = PkCoopCore.heldStory()
    override fun go(id: Int) = PkCoopCore.continueStory(id)
    override fun cancel() = PkCoopCore.cancelStory()
}
