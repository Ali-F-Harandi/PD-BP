package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.*
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.update
import kotlinx.coroutines.*
import okio.Path
import kotlin.time.TimeSource
import kotlin.time.TimeMark

/** Shared option discovery and desired state. [tick], [coreStarted] and [close] run between frames;
 * the host retains frame scheduling and co-op guards. UI setters never patch the core. */
class GameOptions internal constructor(
    private val core: RomOptionPatcher,
    private val allowed: () -> Boolean,
    private val publish: CoroutineDispatcher,
    private val capLookup: (SnapshotView) -> LevelCap.Cap?,
    private val bossesLookup: (SnapshotView) -> Boolean?,
) {
    constructor(core: RomOptionPatcher, allowed: () -> Boolean, publish: CoroutineDispatcher = Dispatchers.Main) :
        this(core, allowed, publish, LevelCap::next, LevelCap::hasBosses)

    data class Discovery(val wildFlag: Long = 0, val sites: List<ReusableTms.Site> = emptyList(),
                         val text: InstantText.Patch? = null, val hm: HmFree.Patch? = null,
                         val exp: ExpShare.Found? = null, val cap: LevelCap.Found? = null,
                         val center: PokemonCenter.Found? = null,
                         /** A Game Boy cart's LOW HP BEEP off ([GbGamePatches]: the GBA's comes from QuietPatches). */
                         val gbBeep: InstantText.Patch? = null,
                         val gbPoison: InstantText.Patch? = null,
                         /** A Game Boy cart's RUNNING SHOES ([GbGamePatches.Found.run]). */
                         val gbRun: InstantText.Patch? = null, val quiet: QuietPatches.Found? = null,
                         /** The ROM's own data says its TMs never run out ([ReusableTms.alreadyReusable]). */
                         val tmsBuiltIn: Boolean = false,
                         /** The game pays the whole party itself ([ExpShare.sharedByGame]): nothing to switch. */
                         val expBuiltIn: Boolean = false,
                         /** A RANDOMIZE-made FireRed / LeafGreen: its evolutions past the first 151 before the National Dex
                          * ([EvolutionUnlock]), always in while found. */
                         val evo: HmFree.Patch? = null,
                         /** ALWAYS CATCH's patch ([AlwaysCatch]). */
                         val catchAll: InstantText.Patch? = null,
                         /** EASY FISHING's patch ([EasyFishing]). */
                         val fish: InstantText.Patch? = null,
                         /** MIRAGE ISLAND's patch ([MirageIsland]). */
                         val mirage: InstantText.Patch? = null,
                         /** SKIP NICKNAMES' patch ([SkipNicknames], a Game Boy cart's [GbGamePatches.Found.nick]). */
                         val nick: InstantText.Patch? = null,
                         /** TEXT CLICK's off patch ([TextClick], a Game Boy cart's [GbGamePatches.Found.click]). */
                         val click: InstantText.Patch? = null,
                         /** WILD ENCOUNTERS OFF by StandardWildEncounter itself ([WildEncounters.Gate.find]), where the game
                          * has no switch the app knows ([wildFlag] 0), or none the host can hold, and its config names no gate. */
                         val wildGate: InstantText.Patch? = null,
                         /** A DS game's ALWAYS CATCH ([AlwaysCatch.dsFind]: its native side patches the battle's code, each frame). */
                         val dsCatch: Boolean = false,
                         /** A DS game's LOW HP BEEP OFF ([QuietPatches.dsBeepFind]: its native side patches the battle's code). */
                         val dsQuiet: Boolean = false,
                         /** A DS game's EASY FISHING ([EasyFishing.dsFind]: its native side patches the field's code). */
                         val dsFish: Boolean = false,
                         /** A DS game's FIELD POISON OFF ([QuietPatches.dsPoisonFind]: its native side patches the field's code). */
                         val dsPoison: Boolean = false) {
        /** Without what would change code the game checks ([GuardedCode]): those options are N/A there. */
        internal fun outside(guarded: List<LongRange>): Discovery {
            if (guarded.isEmpty()) return this
            fun InstantText.Patch?.kept() = takeUnless { GuardedCode.touched(guarded, this?.writes) }
            return copy(
                sites = sites.takeUnless { all -> GuardedCode.touched(guarded, all.map { InstantText.Write(it.branch, it.value, it.value) }) }.orEmpty(),
                text = text.kept(), hm = hm.takeUnless { GuardedCode.touched(guarded, it?.writes) },
                exp = exp.takeUnless { GuardedCode.touched(guarded, it?.full) || GuardedCode.touched(guarded, it?.modern) },
                cap = cap.takeUnless { it != null && !it.ds && GuardedCode.touched(guarded, LevelCap.writes(it, 50)) },
                quiet = quiet?.let { QuietPatches.Found(it.beep.kept(), it.poison.kept()) },
                catchAll = catchAll.kept(), fish = fish.kept(), mirage = mirage.kept(), nick = nick.kept(), click = click.kept(), wildGate = wildGate.kept(),
            )
        }
    }
    private data class Patches(val sites: List<ReusableTms.Site> = emptyList(), val tms: Boolean = false,
                               val text: InstantText.Patch? = null, val instant: Boolean = false,
                               val hm: HmFree.Patch? = null, val full: ExpShare.Found? = null,
                               val cap: LevelCap.Found? = null, val level: Int = 0,
                               val beep: InstantText.Patch? = null, val poison: InstantText.Patch? = null,
                               val run: InstantText.Patch? = null,
                               /** WILD ENCOUNTERS OFF in a game with a gate function instead of a switch ([WildEncounters.Gate]). */
                               val wildOff: InstantText.Patch? = null, val evo: HmFree.Patch? = null,
                               val catchAll: InstantText.Patch? = null, val fish: InstantText.Patch? = null,
                               /** WILD PIN's slots on a Game Boy game that reads them from ROM ([setWildPin]). */
                               val pin: InstantText.Patch? = null, val mirage: InstantText.Patch? = null,
                               val nick: InstantText.Patch? = null, val click: InstantText.Patch? = null)
    private data class Inputs(val autoRun: Boolean = false, val indoors: Boolean = false, val wild: Int = 100)
    private val desired = atomic(Patches())
    private val inputs = atomic(Inputs())
    private val found = atomic(Discovery())
    private val wildAvailable = atomic(false)
    /** The running game's wild gate ([NativeConfig.wildGate], from its config: [observe]), its patch, and whether the ROM
     * refused it (the code wasn't the config's). */
    private val wildGateAt = atomic(0L)
    private val wildGate = atomic<InstantText.Patch?>(null)
    private val wildGateRefused = atomic(false)
    private val closed = atomic(false)
    private val generation = atomic(0)
    private var revision by mutableIntStateOf(0)
    private var appliedSource: Patches? = null
    private var applied: Patches? = null
    private var appliedAny = false
    private var appliedPin = false
    private var scan: Job? = null
    private var capJob: Job? = null
    private val capBusy = atomic(false)
    private var capAt: TimeMark? = null
    private val capEnabled = atomic(false)
    /** ALWAYS CATCH's setting, kept for a discovery that lands after it ([start]). */
    private val catchWanted = atomic(false)
    private val beepWanted = atomic(true)
    private val poisonWanted = atomic(true)
    /** EASY FISHING's setting, the same way. */
    private val fishWanted = atomic(false)
    /** MIRAGE ISLAND's setting, the same way. */
    private val mirageWanted = atomic(false)
    /** SKIP NICKNAMES' setting, the same way. */
    private val nickWanted = atomic(false)
    /** TEXT CLICK's setting, the same way (true = the game's own). */
    private val clickWanted = atomic(true)
    private val capNow = atomic<LevelCap.Cap?>(null)
    private val capBosses = atomic<Boolean?>(null)
    private val expMode = atomic(ExpShare.Mode.OFF)
    private val expMetadata = atomic<ExpShare.Found?>(null)
    private val partyMask = atomic(0)
    /** A Game Boy Gen 2 game's battle byte (wBattleMode) for [markExp]'s gate; 0 = none known. */
    private val gbBattle = atomic(0L)
    /** A Game Boy game in a battle (the latest sample): an EXP SHARE change waits for it to end ([tick]). */
    private val gbBattling = atomic(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val discovery: Discovery get() { revision; return found.value }
    val wildFlagFound: Boolean get() { revision; return allowed() && wildAvailable.value }
    /** WILD ENCOUNTERS by a ROM patch on the game's gate ([WildEncounters.Gate]) where it has no switch byte. */
    val wildGateFound: Boolean get() { revision; return allowed() && wildGate.value != null && !wildGateRefused.value }
    val instantTextSupported get() = allowed() && discovery.text != null
    val reusableTmsSupported get() = allowed() && discovery.sites.isNotEmpty()
    /** A newer-engine hack built with reusable TMs: REUSABLE TMS reads ON, greyed, like the games on ReusableTms.BUILT_IN. */
    val reusableTmsBuiltIn get() = allowed() && discovery.tmsBuiltIn
    val hmFreeSupported get() = allowed() && discovery.hm != null
    val expShareSupported get() = allowed() && discovery.exp != null
    val expShareModernSupported get() = allowed() && discovery.exp?.modern != null
    /** EXP SHARE is ON / OFF here ([ExpShare.Found.gameDivides]). */
    val expShareGameDivides get() = allowed() && discovery.exp?.gameDivides == true
    val expShareBuiltIn get() = allowed() && discovery.expBuiltIn
    val expShareActive get() = !closed.value && allowed() && expMetadata.value != null && expMode.value != ExpShare.Mode.OFF
    /** A DS game's EXP SHARE ([ExpShare.Found.ds]: its native side marks the battle and patches FULL EXP itself, each
     * frame): the mode's id while it's on, else 0; [expSharePartyMask] the party it marks. */
    val dsExpShareMode: Int get() = if (expShareActive && expMetadata.value?.ds == true) expMode.value.id else 0
    val expSharePartyMask: Int get() = partyMask.value
    val runningShoesSupported get() = allowed() && discovery.gbRun != null
    val lowHpBeepSupported get() = allowed() && ((discovery.quiet?.beep ?: discovery.gbBeep) != null || discovery.dsQuiet)
    /** A DS game's LOW HP BEEP OFF ([Discovery.dsQuiet]): in while the row is OFF. */
    val dsLowHpQuiet: Boolean get() = !closed.value && allowed() && found.value.dsQuiet && !beepWanted.value
    val fieldPoisonSupported get() = allowed() && ((discovery.quiet?.poison ?: discovery.gbPoison) != null || discovery.dsPoison)
    /** A DS game's FIELD POISON OFF ([Discovery.dsPoison]): in while the row is OFF. */
    val dsFieldPoisonQuiet: Boolean get() = !closed.value && allowed() && found.value.dsPoison && !poisonWanted.value
    val alwaysCatchSupported get() = allowed() && (discovery.catchAll != null || discovery.dsCatch)
    /** ALWAYS CATCH is in (RetroAchievements idle meanwhile, like SHINY ODDS). */
    val alwaysCatchActive get() = !closed.value && allowed() && !Nuzlocke.on &&
        (desired.value.catchAll != null || found.value.dsCatch && catchWanted.value)
    /** A DS game's ALWAYS CATCH ([Discovery.dsCatch]): on while it's wanted, never in a Nuzlocke run. */
    val dsAlwaysCatch: Boolean get() = alwaysCatchActive && found.value.dsCatch
    val mirageIslandSupported get() = allowed() && discovery.mirage != null
    val skipNicknamesSupported get() = allowed() && discovery.nick != null
    val textClickSupported get() = allowed() && discovery.click != null
    /** MIRAGE ISLAND is in (RetroAchievements idle meanwhile, like ALWAYS CATCH). */
    val mirageIslandActive get() = !closed.value && allowed() && desired.value.mirage != null
    val easyFishingSupported get() = allowed() && (discovery.fish != null || discovery.dsFish)
    /** A DS game's EASY FISHING ([Discovery.dsFish]): in while it's wanted. */
    val dsEasyFishing: Boolean get() = !closed.value && allowed() && found.value.dsFish && fishWanted.value
    val levelCapSupported get() = allowed() && discovery.cap != null && capBosses.value != false
    val levelCapNow: LevelCap.Cap? get() { revision; return capNow.value }
    /** A DS game's LEVEL CAP ([LevelCap.Found.ds]: its native side patches the battle's checks itself, each frame): the cap
     * while it's on, else 0. */
    val dsLevelCap: Int get() = if (!closed.value && allowed()) desired.value.takeIf { it.cap?.ds == true }?.level ?: 0 else 0
    val dirty get() = !closed.value && if (allowed()) wanted(desired.value) != applied else appliedAny

    /** Read both overrides every frame. Reuse the applied patches while their source and both overrides
     * are unchanged, even when a wild gate or Nuzlocke makes the effective settings differ from [desired]. */
    private fun wanted(source: Patches): Patches {
        val wild = wildGate.value.takeIf { inputs.value.wild == 0 && !wildGateRefused.value }
        val catchPatch = source.catchAll.takeUnless { Nuzlocke.on }
        val previous = applied
        if (source === appliedSource && previous != null && previous.wildOff == wild && previous.catchAll == catchPatch) return previous
        if (source.wildOff == wild && source.catchAll == catchPatch) return source
        return source.copy(wildOff = wild, catchAll = catchPatch)
    }

    var autoRun: Boolean
        get() = inputs.value.autoRun
        set(v) { inputs.update { it.copy(autoRun = v) } }
    var runIndoors: Boolean
        get() = inputs.value.indoors
        set(v) { inputs.update { it.copy(indoors = v) } }
    var wildEncounters: Int
        get() = inputs.value.wild
        set(v) { inputs.update { it.copy(wild = if (v == 0) 0 else 100) } }

    fun setReusableTms(sites: List<ReusableTms.Site>, on: Boolean) {
        desired.update { it.copy(sites = sites.toList(), tms = on) }
    }
    fun setInstantText(patch: InstantText.Patch?, on: Boolean) {
        desired.update { it.copy(text = patch, instant = on) }
    }
    fun setHmFree(patch: HmFree.Patch?, on: Boolean) {
        if (closed.value) return
        desired.update { it.copy(hm = patch.takeIf { on }) }
        HmFree.active = !closed.value && allowed() && on && patch != null
    }
    fun setFullExp(found: ExpShare.Found?, on: Boolean) {
        desired.update { it.copy(full = found.takeIf { on }) }
    }
    fun setLevelCap(found: LevelCap.Found?, level: Int) {
        desired.update { it.copy(cap = found.takeIf { level in 1..99 }, level = level.takeIf { it in 1..99 } ?: 0) }
    }
    fun setQuietOptions(beep: Boolean, poison: Boolean) {
        beepWanted.value = beep
        poisonWanted.value = poison
        val metadata = found.value
        desired.update {
            it.copy(
                beep = (metadata.quiet?.beep ?: metadata.gbBeep).takeUnless { beep },
                poison = (metadata.quiet?.poison ?: metadata.gbPoison).takeUnless { poison },
            )
        }
    }
    /** ALWAYS CATCH: the ROM's patch ([Discovery.catchAll]) in while [on]. */
    fun setAlwaysCatch(on: Boolean) {
        catchWanted.value = on
        val patch = found.value.catchAll
        desired.update { it.copy(catchAll = patch.takeIf { on }) }
    }
    /** MIRAGE ISLAND: the ROM's patch ([Discovery.mirage]) in while [on]. */
    fun setMirageIsland(on: Boolean) {
        mirageWanted.value = on
        val patch = found.value.mirage
        desired.update { it.copy(mirage = patch.takeIf { on }) }
    }
    /** SKIP NICKNAMES: the ROM's patch ([Discovery.nick]) in while [on]. */
    fun setSkipNicknames(on: Boolean) {
        nickWanted.value = on
        val patch = found.value.nick
        desired.update { it.copy(nick = patch.takeIf { on }) }
    }
    /** TEXT CLICK: the ROM's patch ([Discovery.click]) in while it's not [on]. */
    fun setTextClick(on: Boolean) {
        clickWanted.value = on
        val patch = found.value.click
        desired.update { it.copy(click = patch.takeUnless { on }) }
    }
    /** EASY FISHING: the ROM's patch ([Discovery.fish]) in while [on]. */
    fun setEasyFishing(on: Boolean) {
        fishWanted.value = on
        val patch = found.value.fish
        desired.update { it.copy(fish = patch.takeIf { on }) }
    }
    /** WILD PIN on a Game Boy game whose slots are in ROM ([GbWildPin.Plan.rom]): in until it's set back to null. */
    fun setWildPin(patch: InstantText.Patch?) {
        desired.update { it.copy(pin = patch) }
    }
    /** WILD PIN's ROM patch is in now (the last [tick] took it). */
    val wildPinApplied: Boolean get() = appliedPin

    /** RUNNING SHOES: the cart's patch ([Discovery.gbRun]) in while [on]. */
    fun setRunningShoes(found: InstantText.Patch?, on: Boolean) {
        desired.update { it.copy(run = found.takeIf { on }) }
    }
    fun setExpShare(found: ExpShare.Found?, mode: ExpShare.Mode) {
        // MODERN where the game hasn't got it runs as FULL EXP (a DS game's native side never sees its id).
        val m = mode.effective(found?.modern != null)
        expMetadata.value = found; expMode.value = m
        when (m) {
            ExpShare.Mode.MODERN -> setFullExp(found?.asModern(), true)
            else -> setFullExp(found, m == ExpShare.Mode.FULL)
        }
    }
    /** EXP SHARE found by the host outside [start]'s GBA scan (a DS cart by its header: [ExpShare.dsFind]). */
    fun setExpFound(exp: ExpShare.Found?) {
        if (closed.value) return
        found.update { it.copy(exp = exp) }
        revision++
    }
    /** LEVEL CAP found by the host outside [start]'s GBA scan (a DS cart by its header: [LevelCap.dsFind]). */
    fun setLevelCapFound(cap: LevelCap.Found?) {
        if (closed.value) return
        found.update { it.copy(cap = cap) }
        setLevelCap(cap, if (capEnabled.value && capBosses.value != false) capNow.value?.level ?: 0 else 0)
        revision++
    }
    /** ALWAYS CATCH found by the host outside [start]'s GBA scan (a DS cart by its header: [AlwaysCatch.dsFind]). */
    fun setDsCatchFound(found: Boolean) {
        if (closed.value) return
        this.found.update { it.copy(dsCatch = found) }
        revision++
    }
    /** EASY FISHING found by the host outside [start]'s GBA scan (a DS cart by its header: [EasyFishing.dsFind]). */
    fun setDsFishFound(found: Boolean) {
        if (closed.value) return
        this.found.update { it.copy(dsFish = found) }
        revision++
    }
    /** LOW HP BEEP OFF found by the host outside [start]'s GBA scan (a DS cart by its header: [QuietPatches.dsBeepFind]). */
    fun setDsQuietFound(found: Boolean) {
        if (closed.value) return
        this.found.update { it.copy(dsQuiet = found) }
        revision++
    }
    /** FIELD POISON OFF found by the host outside [start]'s GBA scan (a Gen 4 DS cart by its header: [QuietPatches.dsPoisonFind]). */
    fun setDsPoisonFound(found: Boolean) {
        if (closed.value) return
        this.found.update { it.copy(dsPoison = found) }
        revision++
    }
    fun setLevelCapEnabled(on: Boolean) {
        if (capEnabled.getAndSet(on) != on) capAt = null
        setLevelCap(found.value.cap, if (on && capBosses.value != false) capNow.value?.level ?: 0 else 0)
    }

    /** Fresh samples and workers belong to this game; only native reads/writes are supplied by the hosts. */
    fun observe(snapshot: SnapshotView) {
        if (closed.value || !allowed()) return
        // A sample read through the running game's config: its wild gate, if it has one.
        if (snapshot.connected) useWildGate(activeNativeConfig?.wildGate ?: 0L)
        val gen2 = snapshot.game.isGen2
        // Gen 2 pays a held Exp. Share in a pass of its own: GiveExperiencePoints run again with the participants byte set to
        // the holders, then put back. A per-frame mark would overwrite that pass, so no mark while one is held (pokegold /
        // pokecrystal's EXP_SHARE, 0x39; a hack that numbers it otherwise only loses this guard).
        val holdsExpShare = gen2 && snapshot.party.any { !it.isEgg && it.heldItemId == GEN2_EXP_SHARE }
        partyMask.value = if (snapshot.connected && !holdsExpShare) ExpShare.maskOf(snapshot.party) else 0
        // Gen 2's battle byte, from the running game's config (Gen 1's comes with the ROM's own [ExpShare.Found.battle]).
        gbBattle.value = if (snapshot.connected && gen2) activeGen2.battleMode else 0L
        gbBattleSeen(snapshot.connected && snapshot.inBattle && snapshot.game.isGameBoyGame)
        val source = found.value.cap ?: desired.value.cap ?: return
        if (!snapshot.connected || capBosses.value == false) return
        if (!capEnabled.value && capBosses.value != null) return
        if (capAt?.elapsedNow()?.inWholeMilliseconds?.let { it < 2000 } == true || !capBusy.compareAndSet(false, true)) return
        capAt = TimeSource.Monotonic.markNow()
        val ticket = generation.value
        capJob = scope.launch {
            try {
                val bosses = runCatching { bossesLookup(snapshot) }.getOrNull()
                val cap = if (capEnabled.value && bosses != false) runCatching { capLookup(snapshot) }.getOrNull() else null
                withContext(publish) {
                    if (closed.value || ticket != generation.value || !allowed()) return@withContext
                    capBosses.value = bosses; capNow.value = cap
                    setLevelCap(source, if (capEnabled.value && bosses != false) cap?.level ?: 0 else 0)
                    revision++
                }
            } finally { if (ticket == generation.value) capBusy.value = false }
        }
    }

    /** Runs between native frames, with the same party policy on both platforms. */
    fun markExp(read: (Long, Int) -> ByteArray, write: (Long, ByteArray) -> Boolean) {
        if (!expShareActive || partyMask.value == 0) return
        // A DS game's are marked by its native side ([dsExpShareMode]).
        expMetadata.value?.takeIf { !it.ds && it.marks(expMode.value) }?.let { metadata -> runCatching { ExpShare.mark(metadata, partyMask.value, read, write, gbBattle.value) } }
    }

    /** The running game's wild gate at [addr] (0 = none): its patch goes in while WILD ENCOUNTERS is OFF. */
    fun useWildGate(addr: Long) {
        if (closed.value || wildGateAt.value == addr) return
        wildGateAt.value = addr; wildGate.value = WildEncounters.Gate.patch(addr) ?: found.value.wildGate; wildGateRefused.value = false
        revision++
    }

    fun resetMetadata() {
        if (closed.value) return
        cancelDiscovery()
        found.value = Discovery(); desired.value = Patches(); wildAvailable.value = false
        wildGateAt.value = 0L; wildGate.value = null; wildGateRefused.value = false
        expMetadata.value = null; expMode.value = ExpShare.Mode.OFF; partyMask.value = 0; gbBattle.value = 0L
        capBosses.value = null; capNow.value = null; capEnabled.value = false
        HmFree.active = false; revision++
    }

    fun settingsChanged(
        s: CompanionSettings,
        runIndoorsSupported: Boolean = true,
        reusableTmsBuiltIn: Boolean = s.reusableTmsBuiltIn,
    ) {
        autoRun = s.autoRun
        runIndoors = s.runIndoors && runIndoorsSupported
        wildEncounters = s.wildEncounters
        val metadata = found.value
        setReusableTms(metadata.sites, s.reusableTms && !reusableTmsBuiltIn)
        setInstantText(metadata.text, s.instantText)
        setHmFree(metadata.hm, s.hmFree)
        setExpShare(metadata.exp, s.expShare)
        setLevelCapEnabled(s.levelCap)
        setQuietOptions(s.lowHpBeep, s.fieldPoison)
        setRunningShoes(metadata.gbRun, s.runningShoes)
        setAlwaysCatch(s.alwaysCatch)
        setEasyFishing(s.easyFishing)
        setMirageIsland(s.mirageIsland)
        setSkipNicknames(s.skipNicknames)
        setTextClick(s.textClick)
    }

    /** Discovery reads files off-thread; publication, availability checks and host notifications use its UI dispatcher. */
    /** [kit]: the game kit's `[features]` for this ROM (docs/plans/game-kits.md), asked off the UI thread; null = none.
     * [wildHeld]: the host can hold a wild-encounter switch (it reads this build's field); without that, OFF patches the
     * game's StandardWildEncounter. */
    fun start(path: Path, configureWild: (Long, Boolean) -> Boolean, ready: (Discovery) -> Unit = {}, gameBoy: Boolean = false,
              wildHeld: Boolean = true, kit: () -> com.pokedaisy.app.companion.kits.KitFeatures? = { null }) {
        cancelDiscovery()
        if (closed.value || !allowed()) return
        val ticket = generation.value
        scan = scope.launch {
            // A Game Boy cart: its own options (GbGamePatches; NO HMS NEEDED from HmFreeGb on the English carts, else GbGamePatches), nothing of the GBA's finders.
            val gb = if (gameBoy) runCatching { GbGamePatches.find(path) }.getOrNull() else null
            // A GBA game: each finder the way its game kit's [features] says, if it has one (KitFeatureFinds).
            val finds = if (gameBoy) null else KitFeatureFinds(path, runCatching(kit).getOrNull())
            val result = if (finds == null) Discovery(sites = gb?.tms.orEmpty(), text = gb?.text, hm = runCatching { HmFreeGb.find(path) }.getOrNull() ?: gb?.hm, exp = gb?.exp, cap = gb?.cap, gbBeep = gb?.beep, gbPoison = gb?.poison, gbRun = gb?.run, catchAll = gb?.catchAll, fish = gb?.fish, nick = gb?.nick, click = gb?.click) else Discovery(
                finds.wild(), finds.tms(), finds.text(), finds.hm(), finds.exp(), finds.cap(), finds.center(), quiet = finds.quiet(), tmsBuiltIn = finds.tmsBuiltIn(), expBuiltIn = finds.expBuiltIn(),
                evo = runCatching { EvolutionUnlock.find(path) }.getOrNull(), catchAll = finds.catchAll(),
                fish = runCatching { EasyFishing.find(path) }.getOrNull(), mirage = runCatching { MirageIsland.find(path) }.getOrNull(),
                nick = runCatching { SkipNicknames.find(path) }.getOrNull(), click = runCatching { TextClick.find(path) }.getOrNull(), wildGate = finds.wildGate(wildHeld))
                .outside(GuardedCode.find(path))
            finds?.refused?.forEach { (f, why) -> Logs.i("game kit: ${f.key} not found at the kit's place: $why") }
            withContext(publish) {
                if (closed.value || ticket != generation.value || !allowed()) return@withContext
                found.value = result
                // The gate the ROM's own code shows, unless the running game's config named one already.
                if (result.wildGate != null && wildGate.value == null) { wildGate.value = result.wildGate; wildGateRefused.value = false }
                desired.update { it.copy(sites = result.sites, text = result.text, evo = result.evo,
                    catchAll = result.catchAll.takeIf { catchWanted.value }, fish = result.fish.takeIf { fishWanted.value },
                    mirage = result.mirage.takeIf { mirageWanted.value }, nick = result.nick.takeIf { nickWanted.value },
                    click = result.click.takeUnless { clickWanted.value }) }
                wildAvailable.value = configureWild(result.wildFlag, wildEncounters == 0)
                revision++
                ready(result)
            }
        }
    }

    /** A new core has no patches, even if its desired settings equal the previous run. */
    fun coreStarted() { appliedSource = null; applied = null; appliedAny = false; appliedPin = false }

    /** A Game Boy game's battle seen (or over): [tick] holds EXP SHARE's change meanwhile. */
    internal fun gbBattleSeen(battling: Boolean) { gbBattling.value = battling }

    fun tick(): GameOptionPatches.Result? {
        if (closed.value) return null
        if (!allowed()) {
            if (!appliedAny) return null
            core.unpatch(); appliedSource = null; applied = null; appliedAny = false; appliedPin = false
            return GameOptionPatches.Result(false, false)
        }
        val source = desired.value
        val state = wanted(source)
        if (state == applied) {
            appliedSource = source
            return null
        }
        // A Game Boy battle: EXP SHARE's patch changes once it's over. MODERN prints its line from a routine in the ROM's
        // padding and returns into it; taken away while that line waits for A, the game would return into nothing.
        val before = applied
        if (gbBattling.value && before != null && !sameWrites(state.full, before.full)) return null
        val result = GameOptionPatches.apply(core, state.sites.takeIf { state.tms }.orEmpty(), state.text.takeIf { state.instant },
            state.hm, state.full, state.cap?.takeUnless { it.ds }, state.level, state.beep, state.poison, state.run, state.wildOff, state.evo, state.catchAll, state.fish, state.pin, state.mirage, state.nick, state.click)
        // A gate whose code isn't the config's: WILD ENCOUNTERS goes N/A rather than being retried every frame.
        val gateRefused = state.wildOff != null && !result.wild
        if (gateRefused) { wildGateRefused.value = true; revision++ }
        appliedSource = source
        applied = if (gateRefused) state.copy(wildOff = null) else state
        appliedPin = result.pin
        appliedAny = result.pin || result.tms || result.text || result.hm || result.full || result.cap || result.beep || result.poison || result.run || result.wild || result.evo || result.catchAll || result.fish || result.mirage || result.nick || result.click
        Logs.i("game-option patches: text=${result.text}, reusableTms=${result.tms}" +
            if (state.wildOff != null) ", wild gate=${result.wild}" else "")
        return result
    }

    fun fieldState(step: (Boolean, Int) -> Int, indoorsSupported: Boolean = true,
                   wildKnown: Boolean = wildAvailable.value): Int {
        if (closed.value || !allowed()) return 0
        val state = inputs.value
        return step(state.indoors && indoorsSupported, if (wildKnown) state.wild else 100)
    }
    fun keys(held: Int, field: Int, onField: Boolean, ownAutoRun: Boolean): Int =
        if (!closed.value && allowed() && autoRun) AutoRunPolicy.apply(held, field, onField, ownAutoRun) else held

    fun cancelDiscovery() {
        generation.incrementAndGet(); scan?.cancel(); scan = null
        capJob?.cancel(); capJob = null; capBusy.value = false; capAt = null
    }
    /** Retire portable work. Hosts whose engine frees the core retain its native patch cleanup. */
    fun close(restorePatches: Boolean = true) {
        if (closed.getAndSet(true)) return
        HmFree.active = false
        cancelDiscovery(); scope.cancel()
        if (restorePatches) {
            if (appliedAny) core.unpatch()
            appliedAny = false; appliedSource = null; applied = null
        }
    }
}

/** Whether [a] and [b] write the same bytes ([ExpShare.Found] has no equality of its own). */
private fun sameWrites(a: ExpShare.Found?, b: ExpShare.Found?): Boolean {
    if (a == null || b == null) return a == null && b == null
    return a.full.size == b.full.size && a.full.indices.all { i ->
        val x = a.full[i]; val y = b.full[i]
        x.addr == y.addr && x.expect.contentEquals(y.expect) && x.value.contentEquals(y.value)
    }
}

/** pokegold / pokecrystal's EXP_SHARE item id (constants/item_constants.asm). */
private const val GEN2_EXP_SHARE = 0x39
