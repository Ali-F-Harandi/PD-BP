package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import kotlin.time.TimeSource
import kotlinx.coroutines.channels.Channel

/** Told once per game when the Poller has decided what it is (a GameKind's name, and a BEST EFFORT match's title):
 * crash reports name it (CrashReports.gameIdentified, set up in PokeDaisyApp). */
@Volatile var onGameIdentified: ((kind: String, how: String?) -> Unit)? = null

/**
 * Builds a [SnapshotView] from the running core's memory. In-process replacement
 * for android-companion's UDP `telemetryFlow` — no sockets, no reconnect loop.
 *
 * [sample] must run on the emulator thread (EmulatorEngine.onSample) so bus
 * reads never race a frame. Detection (ROM code, size and hash) is cached.
 */
class TelemetrySampler {
    /** The game's move-learning summary (the HUD's MOVE ADVICE card): this sampler's game only. */
    private val moveWatch = MoveLearningWatch()

    init {
        activePositionReader = null
        activeRepelReader = null
        resetNativeBagCache()
        RomItemText.use(null)
        RomMissionText.clear()
        MoveSplit.use(null)
        ExpansionMoveEffects.use(null)
        ExpansionMoveFacts.use(null)
        CfruMoves.use(null)
    }

    private var kind: GameKind? = null

    /** What [activePositionReader] reads with for this game: the config or WRAM its sample reads the location from. */
    private fun positionReader(): ((MemoryReader) -> PlayerPosition?)? {
        val k = kind ?: return null
        gen1Cfg?.takeIf { k.isGen1 }?.let { c -> return { r -> readGen1Position(r, c) } }
        gen2Cfg?.takeIf { k.isGen2 }?.let { c -> return { r -> readGen2Position(r, c) } }
        val cfg = if (k == GameKind.UNBOUND) nativeCfg ?: unboundCfg else nativeCfg
        return cfg?.let { c -> { r -> readNativePosition(r, c) } }
    }

    /** What [activeRepelReader] reads with for this game: the config its sample reads the steps from. */
    private fun repelReader(): ((MemoryReader, Int?) -> Int?)? {
        val k = kind ?: return null
        if (k.isGameBoyGame) return { r, _ -> gbRepelSteps(r, k) }
        gen5Cfg?.takeIf { k.isDsGame }?.let { c -> return { r, _ -> readGen5RepelSteps(r, c) } }
        gen4Cfg?.takeIf { k.isDsGame }?.let { c -> return { r, _ -> readGen4RepelSteps(r, c) } }
        val cfg = (if (k == GameKind.UNBOUND) nativeCfg ?: unboundCfg else nativeCfg) ?: return null
        val t = cfg.guideTables ?: return null
        return { r, id -> id?.let { readSaveVariable(r, cfg, t, it) } }
    }
    private var nativeCfg: NativeConfig? = null
        set(v) {
            // A hack gets the shiny marks, shiny icons and SHINY ODDS only by its hash, at its own shiny check (measured
            // headless: ShinyOdds.HACK_SHINY_BELOW); retail's config comes with its own.
            field = v?.let(::shinyMarked)
            unmarkedCfg = v
            activeNativeConfig = field
            activeUnmarkedNativeConfig = v
        }
    // The config as detect() picked it: the builds' own tables go by identity (fireRedHackFor, soulGoldV12, ...), and a
    // marked one is a copy.
    private var unmarkedCfg: NativeConfig? = null
    private var mappedText: HackText? = null
    private var localizedQuetzal: QuetzalGermanText? = null
    private var localizedSoulGoldMoves: Map<Int, MoveInfo>? = null

    /** [c] with its hack's own shiny check when the ROM's hash is a verified hack's (ShinyOdds.HACK_SHINY_BELOW). */
    private fun shinyMarked(c: NativeConfig): NativeConfig =
        if (c === NATIVE_MODERN_EMERALD) c.copy(shinyBelow = modernEmeraldShinyBelow)
        else ShinyOdds.HACK_SHINY_BELOW[romSha1]?.takeIf { c.shinyBelow == 0 }?.let { c.copy(shinyBelow = it) } ?: c

    /** Modern Emerald's shiny check follows the save's SHINY CHANCE ([ModernEmerald.Settings.shinyBelow], read each sample). */
    private var modernEmeraldShinyBelow = 8

    // English Unbound reads through a fallback config (nativeCfg stays null): that one marked too.
    private val unboundCfg: NativeConfig get() = shinyMarked(NATIVE_UNBOUND_WITH_DEX)
    // The ROM's masked SHA-1 once detect() has hashed it (for the hacks' shiny check), and whether its code is the FireRed
    // engine's (BPR* / BPG*: gEnemyParty right before gPlayerParty where a config doesn't name it).
    private var romSha1: String? = null
    private var fireRedEngine = false

    /** The whole cart, read off the bus. */
    private fun readRom(reader: MemoryReader, size: Int): ByteArray {
        val out = ByteArray(size)
        var off = 0
        while (off < size) {
            val n = minOf(0x10000, size - off)
            reader.readCoreMemory(0x08000000L + off, n).copyInto(out, off)
            off += n
        }
        return out
    }

    private fun romHash(reader: MemoryReader, size: Long): String = sha1HexChunked(reader, 0x08000000L, size).also { romSha1 = it }
    // A Game Boy game's (Gen 1) addresses instead of [nativeCfg].
    private var gen1Cfg: Gen1Config? = null
    // A Game Boy Color game's (Gen 2) addresses instead.
    private var gen2Cfg: Gen2Config? = null
    // A DS game's (Gen 4) addresses instead.
    private var gen4Cfg: Gen4Config? = null
    private var dsGameCode = ""
    /** The DS header's revision byte, with [dsGameCode]: SHINY ODDS goes by both ([ShinyOdds.DS_VERIFIED]). */
    private var dsRevision = -1
    /** The DS cart is Origin HeartGold's ([OriginHeartGold]: a Japanese HeartGold's header, English text). */
    private var dsOrigin = false
    /** The DS cart is Renegade Platinum's ([RenegadePlatinum]: the retail Platinum header, its own tables). */
    private var dsRenegade = false
    private var dsFairy = false
    /** The DS cart is Diamond / Pearl's ([DsPorts.isDiamondPearl]; [GEN4_DIAMOND_US], run as PLATINUM). */
    private var dsDiamondPearl = false
    /** The DS cart is Heartfelt Gold's ([HeartfeltGold]: the US HeartGold's header, its own tables). */
    private var dsHeartfelt = false
    /** The DS cart is HG Reloaded's ([HgReloaded]: the US HeartGold's header too, Heartfelt Gold's ARM9 size). */
    private var dsHgReloaded = false
    /** The DS cart is Sacred Gold / Storm Silver ([SacredGold]: the retail HeartGold's / SoulSilver's header, their own tables). */
    private var dsSacredGold = false
    /** The Game Boy cart is Pokémon Brown 6.0.1 ([brownV601]). */
    private var gbBrownV601 = false
    /** The Game Boy cart is a Gen II Graphics hack ([gen1Gen2Graphics]). */
    private var gbGen2Graphics = false
    /** The Game Boy cart is Shin Pokémon Red ([gen1Shin]). */
    private var gbShin = false

    /** The Game Boy cart is PureRed, PureBlue or PureGreen v2.7.8 ([pureRgbV278]). */
    @Volatile
    private var gbPureV278 = false
    private var dsRedux = false
    private var dsBlaze = false
    private var ds251 = false
    private var dsBoundless = false
    /** The DS cart's language letter before its text is read: its header's, but English for Origin HeartGold. */
    private val dsLanguage: Char? get() = if (dsOrigin) 'E' else dsGameCode.getOrNull(3)
    private var gen5Cfg: Gen5Config? = null
    private var lastError: String? = null
    // Set instead of nativeCfg for a large BPRE ROM that isn't recognized as
    // Unbound (see detect()) - a different hack we have no addresses for.
    private var unsupportedHackLabel: String? = null
    // A game its makers asked PokeDaisy not to read ([BlockedGames]): unsupported, with its notice, and nothing guessed.
    private var blocked: BlockedGame? = null
    // The ROM hashed as retail FireRed / Emerald.
    private var retailHash = false
    // Retail FireRed / Emerald with a randomizer's data (RandomizedRetail): read as retail, with its own tables.
    private var randomizedRom: RandomizedRetailRom? = null
    private var randomizedText: HackText? = null
    // [nativeCfg]'s RAM is known to be this ROM's: a retail hash, or another language's retail
    // path - not an unrecognised same-size hack or a BEST EFFORT match landing on a retail config.
    private var ramVerified = false

    /** A retail cart by its hash (any language or revision, a collection dump, a randomizer's output): FREE FLIGHT's
     * retail records fly it (Flight.kt's [flightAllowed]); a hack edited in place keeps retail's code but not its maps. */
    @Volatile
    var retailRom = false
        private set
    // An unrecognised FireRed / Emerald hack whose code proves it kept retail's engine and RAM (RetailEngine): its
    // battle cursors and gPartyMenu are retail's, whatever BEST EFFORT reads its names with.
    private var retailEngine: RetailEngine.Proof? = null

    // BEST EFFORT (BestEffort.kt) for an unsupported ROM of a Gen 3 base game: its header code and
    // SHA-1 (what the match is kept by), the match in use and the config it was made from (the
    // version flags below compare by identity, and a partial match reads through a trimmed copy).
    private var beCode: String? = null
    private var beSha1: String? = null
    private var beSize = 0L
    private var beRev = 0
    private var beLabel: String? = null
    private var beMatch: BestEffort.Match? = null
    private var baseCfg: NativeConfig? = null
    // Where the match came from and whether a party has confirmed it (BestEffortStore.Entry).
    private var beSource = BestEffortStore.Source.AUTO
    private var beVerified = false
    // Best effort chose it just now (a notice), it's only a guess from the ROM's names, or a party
    // read since doesn't hold with it (PICK AGAIN / KEEP; beSuggest: the game that is sure instead).
    private var beFresh = false
    private var beGuess = false
    private var beDoubt = false
    private var beSuggest: BestEffort.Candidate? = null
    private var beDeclined = false
    // The ROM's text (once per ROM) and the last look at every config, for the picker's order.
    private var beText: BestEffort.RomText? = null
    private var beVerdict: BestEffort.Verdict? = null
    private var beSamples = 0
    private var beGuessSamples = 0

    // The player's answers from the companion (any thread), taken on the next sample.
    private sealed interface PickAnswer {
        class Pick(val id: String) : PickAnswer
        object None : PickAnswer
        object Keep : PickAnswer
        object Seen : PickAnswer
    }
    private val answers = Channel<PickAnswer>(Channel.UNLIMITED)

    /** WHICH GAME IS THIS?: read the ROM as candidate [id] ([BestEffort.candidate]). */
    fun pickGame(id: String) { answers.trySend(PickAnswer.Pick(id)) }
    /** NONE OF THESE: no game - NOT SUPPORTED, until the player opens the picker again. */
    fun pickNone() { answers.trySend(PickAnswer.None) }
    /** KEEP: the doubted match stays, as the player's own pick. */
    fun keepGame() { answers.trySend(PickAnswer.Keep) }
    /** The match notice was seen. */
    fun bestEffortSeen() { answers.trySend(PickAnswer.Seen) }

    /** [label]: the ROM isn't one detect() knows. A match kept for it ([BestEffortStore]) reads it anyway. */
    private fun unsupportedRom(reader: MemoryReader, code: String, size: Long, hash: String?, label: String) {
        unsupportedHackLabel = label
        if (!BestEffort.canTry(code)) return
        beCode = code
        beSize = size
        beLabel = label
        beRev = runCatching { reader.readCoreMemory(0x080000BCL, 1)[0].toInt() and 0xFF }.getOrDefault(0)
        beSha1 = hash ?: runCatching { sha1HexChunked(reader, 0x08000000L, size) }.getOrNull()
        beDeclined = BestEffortStore.declined(beSha1)
        BestEffortStore.load(beSha1)?.let { e ->
            BestEffortStore.matchOf(e)?.let(::useBestEffort)
            beSource = e.source
            beVerified = e.verified
            // Best effort's own choice no party has confirmed yet (a guess, or a row from before the
            // stricter checks): a guess again, which a party confirms or the timeout drops.
            beGuess = e.source == BestEffortStore.Source.AUTO && !e.verified
        }
        // Look at it on the first sample: a guess or a sure match shows up at once.
        beSamples = EVALUATE_EVERY
        // No match kept for it: an expansion hack is read by itself (its own names, nothing borrowed from another game).
        // NONE OF THESE was about the games the picker listed, so it doesn't turn this away.
        if (beMatch == null) findExpansionAuto(reader, size)
    }

    // An expansion hack read without a config of its own (ExpansionAuto): what its ROM says, the config in use and its
    // names; [autoOn] while that's what reads the game (not after the player picked a game or said none).
    private class AutoGame(val rom: ExpansionAuto.Rom, var cfg: NativeConfig, val text: HackText)
    private var auto: AutoGame? = null
    private var autoOn = false
    private var autoKeyed = false
    private var autoBattle = false
    private var autoBad = 0
    private var autoTries = 0

    /** Stops reading the game by itself (a kit, a blocked game, the player's pick or a party that doesn't read). */
    private fun leaveExpansionAuto() {
        if (!autoOn) return
        autoOn = false
        mappedText = null
    }

    /**
     * What it reads must be a party: a count past six, a Pokémon that doesn't decode or one no game could hold, five
     * samples running, and the game goes back to what an unknown ROM gets (BEST EFFORT, the picker) for this run.
     */
    private fun checkExpansionAuto(t: Telemetry) {
        val a = auto ?: return
        val mons = t.party.take(t.partyCount)
        val bad = t.partyCount > PARTY_SIZE || mons.size < t.partyCount ||
            mons.any { it.species !in 1..a.rom.speciesCount || it.level !in 1..100 || it.maxHp !in 1..999 || it.hp > it.maxHp }
        if (!bad) { autoBad = 0; return }
        if (++autoBad < AUTO_BAD_SAMPLES) return
        Logs.i("expansion auto: the party doesn't read (${t.partyCount} Pokémon), left to best effort")
        leaveExpansionAuto()
        auto = null
        kind = if (BestEffort.isFireRedFamily(beCode)) GameKind.FIRERED else GameKind.EMERALD
        nativeCfg = null
        unsupportedHackLabel = beLabel
        itemTextChosen = false
        resetNativeBagCache()
    }

    private fun findExpansionAuto(reader: MemoryReader, size: Long) {
        val t0 = TimeSource.Monotonic.markNow()
        val rom = ExpansionAuto.describe(reader, size)
        if (rom == null) {
            Logs.i("expansion auto: not read (${ExpansionAuto.why})")
            return
        }
        val globals = runCatching {
            EngineSites.find(size) { off, len -> reader.readCoreMemory(0x08000000L + off, len) }.mapValues { it.value.address }
        }.getOrDefault(emptyMap())
        val cfg = ExpansionAuto.config(rom, globals)
        val text = runCatching { rom.text().read(reader) }.getOrNull()
        Logs.i("expansion auto: $rom, ${globals.size} globals, ${if (cfg == null) "a global missing" else "read"} in ${t0.elapsedNow().inWholeMilliseconds} ms")
        if (cfg == null || text == null) return
        auto = AutoGame(rom, cfg, text)
        useExpansionAuto()
    }

    private fun useExpansionAuto() {
        val a = auto ?: return
        kind = GameKind.EXPANSION
        nativeCfg = a.cfg
        baseCfg = null
        mappedText = a.text
        unsupportedHackLabel = null
        autoOn = true
        itemTextChosen = false
        resetNativeBagCache()
    }

    /** What the running game settles of the config (ExpansionAuto.settle): until the save key is found, then until a battle has shown its layout. */
    private fun settleExpansionAuto(reader: MemoryReader) {
        val a = auto?.takeIf { autoOn && (!autoKeyed || !autoBattle) } ?: return
        // A bag that never keys (an empty one, or a build that keeps it another way) is looked at less often.
        if (!autoKeyed && ++autoTries > AUTO_EAGER_TRIES && autoTries % AUTO_SLOW_EVERY != 0) return
        val s = runCatching { ExpansionAuto.settle(reader, a.rom, a.cfg) }.getOrNull() ?: return
        autoKeyed = autoKeyed || s.keyed
        autoBattle = autoBattle || s.battleSeen
        if (s.cfg != a.cfg) {
            Logs.i("expansion auto: key +${s.cfg.encryptionKeyOff.toString(16)}, ${s.cfg.bagPocketCount} pockets, battle record ${s.cfg.battleMonLayout.size.toString(16)}")
            a.cfg = s.cfg
            nativeCfg = s.cfg
            resetNativeBagCache()
        }
    }

    /** A listed game: no config, no BEST EFFORT, no picker - only its notice ([SnapshotView.blocked]). */
    // The game kit the game is read with (useKit), and what the companion says of it.
    private var kitInUse: com.pokedaisy.app.companion.kits.GameKit? = null
    private var kitText: HackText? = null
    private var kitMap: KitRegionMap? = null
    private var kitScreens: RomRegionMap.Data? = null
    // The kit's battle cursors are in the ROM's code where it says ([KitProof.cursors]).
    private var kitCursors = false

    /** A kit for this ROM ([com.pokedaisy.app.companion.kits.GameKitRegistry]): read with its config, as BEST EFFORT reads
     * a match (its base config as [baseCfg], so the base game's own tables come with it). GBA only. */
    private fun useKit(reader: MemoryReader): Boolean {
        val registry = com.pokedaisy.app.companion.kits.GameKitRegistry
        if (runCatching { EmulatorCore.current.platform() }.getOrDefault(-1) != EmulatorCore.PLATFORM_GBA) return false
        val code = runCatching { EmulatorCore.current.romCode() }.getOrNull().orEmpty()
        val size = runCatching { EmulatorCore.current.romSize() }.getOrDefault(0L)
        if (!registry.mayMatch(size, code)) return false
        val sha1 = romSha1 ?: runCatching { romHash(reader, size) }.getOrNull()
        val kit = registry.forRom(sha1, registry.romCrc, size, code)?.takeIf { it.config != null } ?: return false
        blocked = null
        unsupportedHackLabel = null
        beCode = null
        beMatch = null
        beSha1 = null
        leaveExpansionAuto()
        auto = null
        kind = kit.kind
        fireRedEngine = kit.game.engine == com.pokedaisy.app.companion.kits.KitEngine.FIRERED
        nativeCfg = kit.config!!
        baseCfg = kit.baseKey?.let(::kitBaseConfig)
        ramVerified = false
        retailRom = false
        retailEngine = null
        // A game the app supports by itself had its own text picked as it was detected: the kit's names replace it.
        randomizedRom = null
        randomizedText = null
        mappedText = null
        kitInUse = kit
        // Its own names (Hyper Emerald's 1,200 species): read from the ROM once, laid over the base game's every sample.
        kitCursors = runCatching { com.pokedaisy.app.companion.kits.KitProof.cursors(reader, size, kit.config) }.getOrDefault(false)
        if (!kitCursors) Logs.i("kit ${kit.info.id}: its battle cursors aren't in the ROM's code, the menus are walked")
        kitText = kit.names?.let { n -> runCatching { KitText.read(reader, n, kit.map) }.getOrNull() }
        // Its own region map ([map], since 1.7.2): drawn into rom-art once, its cursor grid read every start.
        kitScreens = kit.screens?.let { m -> runCatching { KitRegionMaps.buildScreens(reader, size.toInt(), m, sha1 ?: registry.romCrc ?: "rom") }.getOrNull() }
        kitMap = kit.map?.let { m -> runCatching { KitRegionMaps.build(reader, m, sha1 ?: registry.romCrc ?: "rom") }.getOrNull() }
        registry.active = kit
        itemTextChosen = false
        moveSplitChosen = false
        resetNativeBagCache()
        return true
    }

    private fun block(b: BlockedGame) {
        // Nothing of ours reads a blocked game, the expansion's own tables included.
        leaveExpansionAuto()
        auto = null
        if (kind == GameKind.EXPANSION) kind = null
        blocked = b
        kind = kind ?: GameKind.FIRERED
        nativeCfg = null
        baseCfg = null
        beCode = null
        beMatch = null
        unsupportedHackLabel = "${b.title} is blocked"
    }

    private fun useBestEffort(m: BestEffort.Match) {
        leaveExpansionAuto()
        kind = m.candidate.kind
        // Clover is FireRed's engine under an Emerald header (the hash check sets the same).
        fireRedEngine = fireRedEngine || m.candidate.cfg === NATIVE_CLOVER
        nativeCfg = m.config
        baseCfg = m.candidate.cfg
        unsupportedHackLabel = null
        beMatch = m
        itemTextChosen = false
        moveSplitChosen = false
    }

    /** Back to NOT SUPPORTED (WHICH GAME IS THIS? on the companion). */
    private fun dropBestEffort() {
        beMatch = null
        baseCfg = null
        nativeCfg = null
        kind = if (BestEffort.isFireRedFamily(beCode)) GameKind.FIRERED else GameKind.EMERALD
        unsupportedHackLabel = beLabel
        beFresh = false
        beGuess = false
        beDoubt = false
        beSuggest = null
        itemTextChosen = false
        moveSplitChosen = false
        resetNativeBagCache()
        leaveExpansionAuto()
    }

    private fun save(m: BestEffort.Match, source: BestEffortStore.Source, verified: Boolean) {
        beSource = source
        beVerified = verified
        beSha1?.let { BestEffortStore.save(it, m, source, verified) }
    }

    private fun takeAnswers(reader: MemoryReader) {
        while (true) {
            when (val a = answers.tryReceive().getOrNull() ?: return) {
                is PickAnswer.Pick -> {
                    val c = BestEffort.candidate(a.id) ?: continue
                    val code = beCode ?: continue
                    // Its ROM-side parts checked as usual; picked, it's verified once a party holds with it.
                    val fit = verdict(reader, code)?.fits?.firstOrNull { it.candidate === c }
                    val m = fit?.match() ?: BestEffort.Match(c, false, BestEffort.Part.entries.toSet(), 0)
                    dropBestEffort()
                    useBestEffort(m)
                    beDeclined = false
                    save(m, BestEffortStore.Source.PICKED, verified = fit?.sure == true)
                    Logs.i("best effort: picked ${c.id} off=${m.off} for sha1=$beSha1")
                }
                PickAnswer.None -> {
                    dropBestEffort()
                    beDeclined = true
                    beSha1?.let(BestEffortStore::decline)
                }
                PickAnswer.Keep -> beMatch?.let { m ->
                    beDoubt = false
                    beSuggest = null
                    save(m, BestEffortStore.Source.PICKED, verified = true)
                }
                PickAnswer.Seen -> beFresh = false
            }
        }
    }

    private fun verdict(reader: MemoryReader, code: String): BestEffort.Verdict? {
        val text = beText ?: runCatching {
            val t0 = TimeSource.Monotonic.markNow()
            BestEffort.romText(reader, code, beSize).also {
                Logs.i("best effort: ROM text read in ${t0.elapsedNow().inWholeMilliseconds} ms")
            }
        }.getOrNull()?.also { beText = it } ?: return null
        return BestEffort.evaluate(reader, code, beSize, text).also { beVerdict = it }
    }

    /**
     * Every [EVALUATE_EVERY] samples, while there's nothing to read the ROM with yet or the match
     * hasn't been confirmed by a party: what best effort makes of the running game. A SURE match is
     * used (and kept) without asking; with no party yet, a guess from the ROM's names stands in until
     * one reads. A match a party contradicts goes - or, the player's own pick, asks.
     */
    private fun runBestEffort(reader: MemoryReader) {
        val code = beCode ?: return
        // Read by itself (ExpansionAuto): nothing to look for until the player picks a game.
        if (autoOn) return
        val unresolved = beMatch == null && !beDeclined
        val unverified = beMatch != null && !beVerified && !beDoubt
        if (beVerdict != null && !unresolved && !unverified) return
        if (beGuess && ++beGuessSamples > GUESS_SAMPLES) {
            // A guess no party ever confirmed (the RAM isn't the guessed game's): the player picks.
            Logs.i("best effort: guess ${beMatch?.candidate?.id} never read a party, asking")
            dropBestEffort()
            return
        }
        if (++beSamples < EVALUATE_EVERY) return
        beSamples = 0
        val v = verdict(reader, code) ?: return
        val sure = v.sure
        // The player's pick (here or in the library's INFO) reads with its ROM-side parts as this ROM has them.
        beMatch?.takeIf { beSource == BestEffortStore.Source.PICKED }?.let { m ->
            val checked = v.fits.firstOrNull { it.candidate === m.candidate }?.match() ?: return@let
            if (checked.off != m.off || checked.full != m.full || checked.moved != m.moved) { useBestEffort(checked); save(checked, beSource, beVerified) }
        }
        val current = beMatch
        // A confirmed match isn't judged again (that look was only for the picker's order).
        if (current != null && beVerified) return
        when {
            current == null -> if (!beDeclined) {
                val pick = sure ?: v.guess ?: return
                val m = pick.match()
                useBestEffort(m)
                beFresh = true
                beGuess = sure == null
                beGuessSamples = 0
                save(m, BestEffortStore.Source.AUTO, verified = sure != null)
                Logs.i("best effort: ${if (sure != null) "sure" else "guess"} ${m.candidate.id} off=${m.off} for sha1=$beSha1")
            }
            !v.sawParty -> {}
            sure != null && sure.candidate.kind == current.candidate.kind -> {
                // Confirmed - by the very build, or a better one of the same game.
                val m = if (beSource == BestEffortStore.Source.AUTO) sure.match() else current
                if (m.candidate !== current.candidate) useBestEffort(m)
                beGuess = false
                save(m, beSource, verified = true)
            }
            beSource == BestEffortStore.Source.AUTO -> {
                // Best effort's own choice didn't hold: the sure one instead, else the player picks.
                dropBestEffort()
                sure?.let { useBestEffort(it.match()); beFresh = true; save(it.match(), BestEffortStore.Source.AUTO, verified = true) }
                    ?: beSha1?.let(BestEffortStore::forget)
            }
            else -> {
                val fit = v.fits.firstOrNull { it.candidate === current.candidate }
                if (sure == null && fit?.party != null && fit.shownHolds) {
                    save(current, beSource, verified = true)
                } else {
                    beDoubt = true
                    beSuggest = sure?.candidate
                }
            }
        }
    }

    /** The latest snapshot, tagged with the game it came from (null while still detecting). */
    fun sample(reader: MemoryReader): SnapshotView {
        val s = sampleUntagged(reader)
        // A BEST EFFORT guess no party has confirmed reads the battle byte at the guessed game's address, which on another
        // game can flip every sample: no battle until a party reads (the companion jumped to BATTLE and back each second on
        // an unsupported ROM guessed as Super Mariomon, an in-app report on 1.7.0).
        val unconfirmedGuess = beGuess && beMatch != null && s.party.isEmpty()
        // An unsupported ROM has no game look to borrow - the app's own backdrop.
        return s.copy(
            inBattle = s.inBattle && !unconfirmedGuess,
            game = if (s.unsupported) null else kind ?: if (s.connected) activeGame else null,
            textCode = romGameCode,
            textLanguage = romLanguage,
            bestEffort = beMatch?.let { m ->
                BestEffortView(
                    m.candidate.title, m.full, m.off, beFresh,
                    report = beSha1?.takeIf { beFresh && !beGuess }?.let { BestEffortReport(it.lowercase(), beSize, beCode.orEmpty(), beRev, m.candidate.id, m.full, m.off) },
                    id = m.candidate.id,
                    picked = beSource == BestEffortStore.Source.PICKED,
                    guess = beGuess,
                    doubt = beDoubt,
                    suggest = beSuggest?.title,
                )
            },
            gamePicker = beCode?.let { code -> gamePicker(code) },
            kit = kitInUse?.let { KitView(it.info.id, it.info.name, it.info.author, it.official) },
        )
    }

    /** The picker's list: the last look's order, every config of the base game (before one, in the list's
     * own order) - one row per title (two builds of SoulGold v1.2 share one), the one in use where it's one. */
    private fun gamePicker(code: String): GamePickerView {
        val v = beVerdict
        val current = beMatch?.candidate?.id
        val all = v?.fits?.map { f -> GameOption(f.candidate.id, f.candidate.title, v.likely(f), f.party != null) }
            ?: BestEffort.candidatesFor(code).map { GameOption(it.id, it.title, likely = false, readsParty = false) }
        val options = all.groupBy { it.title }.values.map { same -> same.firstOrNull { it.id == current } ?: same.first() }
        return GamePickerView(options, current = current, miss = if (beMatch == null) v?.miss else null, declined = beDeclined)
    }

    private fun sampleUntagged(reader: MemoryReader): SnapshotView {
        try {
            if (kind == null) {
                detect(reader)
                // A game kit naming this exact ROM (docs/plans/game-kits.md): its data reads the game, over the app's own
                // support too (a kit fixes or extends a game between releases; the player can turn it off in GAME KITS),
                // and over a blocked game's notice: the kit's own data, never the built-in support the block holds back
                // (kitBaseConfig has no blocked config).
                val listed = BlockedGames.forSha1(romSha1)
                if (!useKit(reader)) listed?.let(::block)
            }
            if (beCode != null) {
                takeAnswers(reader)
                runBestEffort(reader)
                settleExpansionAuto(reader)
            }
            if (kind != null && !itemTextChosen) {
                itemTextChosen = true
                onGameIdentified?.invoke(kind!!.name, beMatch?.candidate?.title)
                PokedexSource.romChanged()
                moveWatch.reset()
                // A DS cart: its text's language once NdsArt has read it (it applies it itself when it lands later), else the header's.
                (nativeCfg?.language ?: gen1Cfg?.language ?: NdsArt.names?.takeIf { kind?.isDsGame == true }?.language
                    ?: dsLanguage)?.let { com.pokedaisy.app.companion.i18n.L10n.applyGameLanguage(it) }
                RomItemText.use(itemTable(reader))
                RomMissionText.clear()
                romHeaderCode = runCatching { EmulatorCore.current.romCode() }.getOrNull().orEmpty()
            }
            activeGame = kind ?: GameKind.FIRERED
            val base = baseCfg ?: unmarkedCfg
            soulGoldV12 = base === NATIVE_SOULGOLD_V1_2 || base === NATIVE_SOULGOLD_V1_2B || base === NATIVE_SOULGOLD_V1_2C ||
                base === NATIVE_SOULGOLD_V1_2_1 || base === NATIVE_SOULGOLD_V1_2_DE_ALPHA1
            amethystV141 = base === NATIVE_AMETHYST_V1_4_1 || base === NATIVE_AMETHYST_V1_4_3
            rhythmV160 = base === NATIVE_RHYTHM_V1_6_0 || base === NATIVE_RHYTHM_V1_7_1
            rhythmV171 = base === NATIVE_RHYTHM_V1_7_1
            eliteRedux265_3 = base === NATIVE_ELITE_REDUX_V2_65_3B
            eliteRedux265_5 = base === NATIVE_ELITE_REDUX_V2_65_5_2B
            monomythV1_2 = base === NATIVE_MONOMYTH_V1_2
            gen3EvolvedV1_1_6 = base === NATIVE_GEN3_EVOLVED_V1_1_6 || base === NATIVE_GEN3_EVOLVED_V1_1_7
            rogueVanilla = base === NATIVE_EMERALD_ROGUE_VANILLA
            teamRocketV3 = base === NATIVE_TEAM_ROCKET_V3 || base === NATIVE_TEAM_ROCKET_V3_1
            wishesV13 = base === NATIVE_WISHES_V1_3_2 || base === NATIVE_WISHES_V1_3_0
            originHeartGold = dsOrigin
            renegadePlatinum = dsRenegade
            RenegadePlatinum.platinumWorld = dsRenegade && dsFairy
            diamondPearl = dsDiamondPearl
            pearlVersion = DsPorts.isPearl(dsGameCode)
            heartfeltGold = dsHeartfelt
            hgReloaded = dsHgReloaded
            sacredGold = dsSacredGold
            black2Redux = dsRedux
            blazeBlack = dsBlaze
            black2Edition251 = ds251
            boundlessBlack2 = dsBoundless
            fireRedHack = if (kind == GameKind.MERCURY) {
                mappedText ?: readMercuryRomText(reader).also { mappedText = it }
            } else fireRedHackFor(base)
            // Modern Emerald's tables follow the save's settings (a few bytes a sample).
            emeraldHack = when {
                kind.usesMappedExpansion -> mappedText
                base === NATIVE_MODERN_EMERALD -> ModernEmerald.text(
                    runCatching { ModernEmerald.read(reader, base) }.getOrDefault(ModernEmerald.Settings()).also {
                        ModernEmerald.current = it
                        // Its shiny marks and SHINY ODDS at the save's SHINY CHANCE: the config marked again when it moves.
                        if (it.shinyBelow != modernEmeraldShinyBelow) {
                            modernEmeraldShinyBelow = it.shinyBelow
                            if (unmarkedCfg === NATIVE_MODERN_EMERALD) nativeCfg = unmarkedCfg
                        }
                    },
                )
                else -> emeraldHackFor(base)
            }
            // A kit's own names ([kitText]): in place of the base game's hack text on FireRed / Emerald, over the kind's own
            // tables on a game that has them (kitOverlay, since 1.7.2: before, names on such a kind did nothing).
            val plainKind = kind == GameKind.FIRERED || kind == GameKind.EMERALD
            kitText?.let { if (!plainKind) Unit else if (fireRedEngine) fireRedHack = it else emeraldHack = it }
            kitOverlay = kitText?.takeIf { !plainKind }
            KitRegionMaps.current = kitMap
            KitRegionMaps.screens = kitScreens
            kitPocketOrder = kitInUse?.config?.let { kitPocketTabs(it.bagPocketOrder) }
            // A kit's own GUIDE (since 1.7.2); a DS kit's build the app reads by itself has no [kitInUse].
            ownGuide = (kitInUse ?: com.pokedaisy.app.companion.kits.GameKitRegistry.active.takeIf { gen4Cfg != null || gen5Cfg != null })?.guide
            randomizedRetail = randomizedText
            mariomonV13 = base === NATIVE_MARIOMON_V1_3 || base === NATIVE_MARIOMON_V1_2_2 || base === NATIVE_MARIOMON_V1_2_1
            mariomonV14 = base === NATIVE_MARIOMON_V1_4_2
            quetzalV084 = base?.quetzalV084 == true
            brownV601 = gbBrownV601
            gen1Gen2Graphics = gbGen2Graphics
            gen1Shin = gbShin
            pureRgbV278 = gbPureV278
            quetzalV1 = base?.quetzalV1 == true
            gen2Cfg?.let { activeGen2 = it }
            // A DS cart: its own text's language (NdsArt.names: a French Sacred Gold is an IPKE HeartGold, GitHub #230).
            romLanguage = nativeCfg?.language ?: gen1Cfg?.language ?: gen2Cfg?.language ?: NdsArt.names?.takeIf { kind?.isDsGame == true }?.language ?: dsLanguage ?: 'E'
            romGameCode = nativeCfg?.gameCode ?: gen1Cfg?.gameCode ?: gen2Cfg?.gameCode ?: dsGameCode
            if (kind.usesMappedExpansion && mappedText == null) {
                val text = when (kind) {
                    GameKind.CRESTFALL -> if (nativeCfg === NATIVE_CRESTFALL_V2_1_0) CRESTFALL_V2_1_0_ROM_TEXT else CRESTFALL_ROM_TEXT
                    GameKind.JOURNEY -> if (nativeCfg === NATIVE_JOURNEY_V1_0_4) JOURNEY_V1_0_4_ROM_TEXT else JOURNEY_ROM_TEXT
                    GameKind.HOMESTEAD -> HOMESTEAD_ROM_TEXT
                    GameKind.SUPER_EMERALD -> SUPER_EMERALD_ROM_TEXT
                    GameKind.ROUGEROGUE -> ROUGEROGUE_ROM_TEXT
                    GameKind.LIGHT_AND_SHADOW -> LIGHT_AND_SHADOW_ROM_TEXT
                    GameKind.FIRE_OF_SKY -> FIRE_OF_SKY_ROM_TEXT
                    GameKind.WILD_INDIGO -> WILD_INDIGO_ROM_TEXT
                    GameKind.HEART_AND_SOUL -> HEART_AND_SOUL_DE_ROM_TEXT
                    GameKind.EXPANSION -> auto?.rom?.text()
                    else -> if (nativeCfg === NATIVE_PETALBURG_DYNASTY_V1_9_1) PETALBURG_DYNASTY_V1_9_1_ROM_TEXT else PETALBURG_DYNASTY_ROM_TEXT
                }
                mappedText = text?.read(reader)?.also { emeraldHack = it }
            }
            // Quetzal picks each kind of name's language from its own options (a few bytes a sample).
            quetzalNames = nativeCfg?.takeIf { it.quetzalPlacesDefault >= 0 }
                ?.let { runCatching { readQuetzalNames(reader, it) }.getOrNull() } ?: QuetzalNames()
            quetzalGermanText = if (base === NATIVE_QUETZAL_DE_V1) {
                localizedQuetzal ?: readQuetzalGermanText(reader).also { localizedQuetzal = it }
            } else null
            soulGoldGermanMoves = if (base === NATIVE_SOULGOLD_V1_2_DE_ALPHA1) {
                localizedSoulGoldMoves ?: readExpansionMoveData(reader, 0x08777E64L, 0x48, 936)
                    .also { localizedSoulGoldMoves = it }
            } else null

            // An expansion game's moves split by category (its gMovesInfo), checked against the move table chosen above.
            if (kind != null && !moveSplitChosen) {
                moveSplitChosen = true
                val cfg = nativeCfg
                // Radical Red's (CFRU) keep theirs in gBattleMoves, the table its boxes' PP come from.
                val cfru = cfg?.pcStorage?.cfru?.takeIf { kind == GameKind.RADICAL_RED }?.let { CfruMoves.read(reader, it.movesTable, activeMoveData) }
                CfruMoves.use(cfru)
                val split = cfg?.let { MoveSplit.read(reader, it.movesInfoBase, it.movesInfoStride, activeMoveData) }
                MoveSplit.use(split ?: cfru?.categories)
                // The move page's texts and numbers read from the same gMovesInfo where the config names one (MoveTexts).
                MoveTexts.useMovesInfo(cfg?.movesInfoBase ?: 0L, cfg?.movesInfoStride ?: 0)
                // ... and each move's effect, learned from the same table (only where its categories checked out).
                ExpansionMoveEffects.use(
                    if (cfg != null && split != null) ExpansionMoveEffects.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, split.size) else cfru?.effects
                )
                // ... and its accuracy, PP and priority (its words are MoveTexts').
                ExpansionMoveFacts.use(
                    if (cfg != null && split != null) ExpansionMoveFacts.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, split.size) else null
                )
                // ... and, where its TMs are located, what they teach and each move's worth to the advice (LEARN).
                ExpansionMachines.use(cfg?.pokedex?.let { ExpansionMachines.read(it, reader::readCoreMemory) ?: ExpansionMachines.byName() })
                ExpansionAdvice.use(
                    if (cfg != null && split != null && ExpansionMachines.known && ExpansionMoveFacts.current != null) ExpansionAdvice.read(
                        reader, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData, split.size, ExpansionMoveEffects.effects) else null
                )
            }

            activePositionReader = positionReader()
            activeRepelReader = repelReader()
            val telemetry = when (kind) {
                // English Unbound leaves nativeCfg null (see detect()); its French translation sets its own.
                GameKind.UNBOUND -> readNativeTelemetry(reader, nativeCfg ?: unboundCfg, moveWatch)
                GameKind.YELLOW, GameKind.RED, GameKind.BLUE, GameKind.PURE_RED, GameKind.PURE_BLUE, GameKind.PURE_GREEN, GameKind.YELLOW_LEGACY,
                GameKind.BROWN, GameKind.GREEN_JP ->
                    readGen1Telemetry(reader, gen1Cfg ?: GEN1_YELLOW).withGbRepel(reader, kind)
                GameKind.CRYSTAL, GameKind.CRYSTAL_CLEAR, GameKind.PRISM, GameKind.GOLD, GameKind.SILVER, GameKind.POLISHED_CRYSTAL,
                GameKind.CRYSTAL_LEGACY, GameKind.AMBROSIA ->
                    readGen2Telemetry(reader, gen2Cfg ?: GEN2_CRYSTAL).withGbRepel(reader, kind)
                GameKind.PLATINUM, GameKind.HEARTGOLD, GameKind.SOULSILVER -> readGen4Telemetry(reader, gen4Cfg ?: GEN4_PLATINUM_US)
                GameKind.BLACK, GameKind.WHITE, GameKind.BLACK2, GameKind.WHITE2 -> readGen5Telemetry(reader, gen5Cfg ?: GEN5_BLACK)
                GameKind.CONQUEST -> readConquestTelemetry(reader)
                GameKind.PMD_SKY -> readPmdSkyTelemetry(reader)
                GameKind.PMD_TIME, GameKind.PMD_DARKNESS -> readPmdTdTelemetry(reader)
                GameKind.PMD_RED -> {
                    unsupportedHackLabel?.let { return SnapshotView(connected = false, error = it, unsupported = true, blocked = blocked) }
                    readPmdRedTelemetry(reader)
                }
                else -> {
                    unsupportedHackLabel?.let { return SnapshotView(connected = false, error = it, unsupported = true, blocked = blocked) }
                    val cfg = nativeCfg ?: return SnapshotView(connected = false, error = "no telemetry source")
                    readNativeTelemetry(reader, cfg, moveWatch)
                }
            }
            lastError = null
            if (autoOn) checkExpansionAuto(telemetry)
            // RougeRogue's battles all stand on one map (LITTLEROOT TOWN's section), a place the game never names: none shown.
            val locationName = mappedText?.mapSecs?.get(telemetry.regionMapSectionId)?.takeIf { telemetry.mapWidth > 0 && activeGame != GameKind.ROUGEROGUE }
            return buildSnapshotView(if (locationName == null) telemetry else telemetry.copy(mapSecName = locationName))
        } catch (e: TelemetryDecodeException) {
            lastError = e.message
            return SnapshotView(connected = false, error = e.message)
        } catch (e: Exception) {
            return SnapshotView(connected = false, error = e.message ?: e.toString())
        }
    }

    /** A Game Boy cart's Repel steps where its bag USE is mapped ([gbRepelSteps]): the HUD's REPEL and AUTO REFILL. */
    private fun Telemetry.withGbRepel(reader: MemoryReader, game: GameKind?): Telemetry =
        runCatching { gbRepelSteps(reader, game) }.getOrNull()?.let { copy(repelSteps = it) } ?: this

    private var itemTextChosen = false
    private var moveSplitChosen = false

    /** Where the detected game's item descriptions are ([RomItemText]): its config's
     * table when the ROM has it there, else the vanilla table found by its shape. */
    private fun itemTable(reader: MemoryReader): ItemDescTable? {
        if (kind.isGen1 || kind.isGen2 || kind.isDsGame || kind.isPmd || kind.isConquest || unsupportedHackLabel != null) return null
        val cfg = if (kind == GameKind.UNBOUND) nativeCfg ?: NATIVE_UNBOUND_WITH_DEX else nativeCfg
        val t = cfg?.itemDescs
        if (t != null && RomItemText.matchesRom(reader, t)) return t
        if (cfg != null && t == null) return null
        val size = runCatching { EmulatorCore.current.romSize() }.getOrDefault(0L)
        return RomItemText.findVanillaItems(reader, size)
    }

    private fun detect(reader: MemoryReader) {
        runningHasep = null
        when (runCatching { EmulatorCore.current.platform() }.getOrDefault(0)) {
            EmulatorCore.PLATFORM_GB -> return detectGameBoy()
            EmulatorCore.PLATFORM_NDS -> return detectDs()
        }
        val code = runCatching { EmulatorCore.current.romCode() }.getOrNull().orEmpty()
        val size = runCatching { EmulatorCore.current.romSize() }.getOrDefault(0L)
        romSha1 = null
        retailEngine = null
        ownRandomizedGuide = null
        fireRedEngine =code.startsWith("BPR") || code.startsWith("BPG")

        // LeafGreen / Ruby / Sapphire / the other Emeralds: retail only, read
        // natively straight away. LeafGreen looks like FireRed, the rest like
        // Emerald (same species / item / map-section ids).
        if (code in OTHER_RETAIL_CODES) {
            val rev = runCatching { reader.readCoreMemory(0x080000BCL, 1)[0].toInt() and 0xFF }.getOrDefault(-1)
            val cfg = otherRetailConfig(code, rev)
            kind = if (code.startsWith("BPR") || code.startsWith("BPG")) GameKind.FIRERED else GameKind.EMERALD
            // A Ruby / Sapphire hack edited in place keeps retail's header, and may outgrow retail's 16 MB (Royal
            // Sapphire) or not (Light Platinum+), so it is looked up by its hash before the size or the retail path
            // takes it. The retail path below hashes the ROM anyway: one hash for both.
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            val inPlace = rubySapphireHackConfig(hash)
            when {
                inPlace != null -> {
                    // Its RAM, save and battle code are retail's, so the battle cursors and the POKéMON switch go
                    // out as for a hash-matched hack (`ramVerified`), and its PC storage stays (every box record's
                    // checksum held on the save each was checked on). `shinyBelow` is the config's: Royal Sapphire's raised
                    // threshold, Light Platinum+'s retail one.
                    nativeCfg = withCheckedTables(reader, inPlace)
                    ramVerified = true
                }
                size > 0x1000000L -> unsupportedRom(reader, code, size, romSha1,
                    "unrecognized $code-based ROM hack (${size / (1024 * 1024)} MB) - no known RAM addresses for this build")
                cfg == null -> unsupportedRom(reader, code, size, null, "${gameLabel(code)} revision $rev isn't supported yet")
                else -> {
                    // The shiny marks, shiny icons and SHINY ODDS: only on a ROM whose hash is retail's (ShinyOdds.RETAIL_SHA1S).
                    // BOXES too: the configs' storage was checked on retail captures only (every box record's checksum held).
                    // A cart the library's RANDOMIZE made from retail counts as retail: it changes data only, never code or RAM.
                    val made = if (size == 0x1000000L && hash !in ShinyOdds.RETAIL_SHA1S) runCatching {
                        readRom(reader, size.toInt()).let { b ->
                            RomRandomizer.recognise(b)?.let { g ->
                                val id = when (g.code) { "BPGE" -> GuideId.LEAFGREEN; "AXVE" -> GuideId.RUBY; "AXPE" -> GuideId.SAPPHIRE; else -> null }
                                id?.let { it to RomRandomizer.guide(b, g) }
                            }
                        }
                    }.getOrNull() else null
                    ownRandomizedGuide = made
                    val retail = hash in ShinyOdds.RETAIL_SHA1S || made != null
                    retailRom = retail
                    // Retail LeafGreen's battle cursors: on its own configs, checked on the retail carts only.
                    val cfg = when {
                        !retail -> cfg
                        cfg === NATIVE_LEAFGREEN_REV0 -> NATIVE_LEAFGREEN_REV0_RETAIL
                        cfg === NATIVE_LEAFGREEN_REV1 -> NATIVE_LEAFGREEN_REV1_RETAIL
                        else -> cfg
                    }
                    nativeCfg = withCheckedTables(reader, cfg).let { if (retail) it.copy(shinyBelow = 8) else it.copy(pokemonStoragePtr = 0) }
                    ramVerified = true
                }
            }
            return
        }

        // Pokémon Ultra Violet: FireRed 1.0 under a game code of its own (PUVV) - by its hash.
        if (code == ULTRA_VIOLET_CODE) {
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            kind = GameKind.FIRERED
            if (hash == ULTRA_VIOLET_V1_22_SHA1) {
                nativeCfg = NATIVE_ULTRA_VIOLET
                // Hash-matched like the hacks in SUPPORTED_HACK_SHA1S: its battle cursors (checked headless) go out, so
                // the battle buttons pick in one press and HIDE BATTLE MENU is offered. It was never set: they walked.
                ramVerified = true
            } else unsupportedRom(reader, code, size, hash, "unrecognized Ultra Violet build (sha1 ${hash?.take(12) ?: "unknown"}…)")
            return
        }

        // Pokémon Monomyth: its own pokeemerald build under a game code of its own (MONE) - by its hash.
        if (code == MONOMYTH_CODE) {
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            kind = GameKind.EMERALD
            if (hash == MONOMYTH_V1_0_SHA1) {
                kind = GameKind.MONOMYTH
                nativeCfg = NATIVE_MONOMYTH
                ramVerified = true   // its battle cursors: a written cell + A checked headless
            } else unsupportedRom(reader, code, size, hash, "unrecognized Monomyth build (sha1 ${hash?.take(12) ?: "unknown"}…)")
            return
        }

        // Pokémon Mystery Dungeon: Red Rescue Team (US, Europe): its own engine and reader ([readPmdRedTelemetry]), by its hash.
        if (code == PmdRed.GAME_CODE || code == PmdRed.EU_CODE) {
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            kind = GameKind.PMD_RED
            PmdRed.europe = code == PmdRed.EU_CODE
            if (!PmdRed.enabled) unsupportedRom(reader, code, size, hash, "game code $code isn't a supported Pokémon game")
            else if (!PmdRed.known(hash, PmdRed.europe))
                unsupportedRom(reader, code, size, hash, "unrecognized Red Rescue Team build (sha1 ${hash?.take(12) ?: "unknown"}…)")
            return
        }

        // Not FireRed/Emerald-based at all (another GBA game): nothing here
        // knows its RAM - say so rather than read it as FireRed.
        // [CompanionSupport] makes the same call from the file at import.
        if (code.length == 4 && code != "BPRE" && code != "BPEE") {
            kind = GameKind.FIRERED
            // A Gen 3 base game's code under another letter (a regional build nothing maps) may still read as one.
            unsupportedRom(reader, code, size, null, "game code $code isn't a supported Pokémon game")
            return
        }

        var smallHash: String? = null   // a ≤16 MB FireRed / Emerald ROM's, from the checks below
        // Not every BPRE hack expands past 16 MB either (Orange Islands is exactly 16 MB, like
        // retail): hash once, like the small-BPEE check below. An unknown hash falls through to
        // the retail check at the end.
        if (code == "BPRE" && size <= 0x1000000L) {
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            if (hash == ORANGE_ISLANDS_UNVERSIONED_SHA1 || hash == ORANGE_ISLANDS_V5_7_BETA_SHA1) {
                kind = GameKind.ORANGE_ISLANDS
                nativeCfg = NATIVE_ORANGE_ISLANDS
                return
            }
            // FireRed 1.0 hacks edited in place, run as FireRed with their own names (ActiveTables' fireRedHack).
            fireRedHackConfig(hash)?.let {
                kind = GameKind.FIRERED
                nativeCfg = it
                ramVerified = true   // rev 0's battle code and cursors: a written cell + A checked headless on each
                return
            }
            // Recharged Yellow: a 16 MB rebuild of pokefirered, one config per release.
            rechargedYellowConfig(hash)?.let {
                kind = GameKind.RECHARGED_YELLOW
                nativeCfg = it
                return
            }
            retailHash = hash in RETAIL_SHA1S || retailDump(reader, code, size) || randomizedDump(reader, code, size)
            retailRom = retailHash
            smallHash = hash
        }

        // A big (>16 MB) BPRE ROM isn't unique to Unbound - other FireRed-based
        // hacks (Gaia, Radical Red, ...) share the same game code and also
        // expand past the vanilla 16 MB size for their added content. Size and
        // code alone can't tell them apart, and assuming Unbound would apply
        // its (wrong) RAM addresses to a different hack's memory layout,
        // producing silently wrong/garbage telemetry instead of an honest
        // "not supported" - so confirm with an exact whole-ROM hash instead of
        // guessing. One-time cost per launch (a few hundred ms at most to read
        // and hash up to 32 MB), not worth caching more cleverly than "only
        // runs once, since detect() itself is only called while kind == null".
        if (code == "BPRE" && size > 0x1000000L) {
            // Chunked, not one big readCoreMemory(size) call: the native
            // pkReadBytes bridge caps a single read at 16 MB (len > 1<<24 ->
            // null), so a whole-ROM read here would silently fail for any
            // ROM past that (i.e. exactly the large hacks this check exists
            // for) and the hash would always come back null.
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            // FireRed 1.0 hacks edited in place past 16 MB (Ghost Grey): run as FireRed with their own names.
            fireRedHackConfig(hash)?.let {
                kind = GameKind.FIRERED
                nativeCfg = it
                ramVerified = true   // rev 0's battle code and cursors: a written cell + A checked headless on each
                return
            }
            when (hash) {
                UNBOUND_V2_1_1_1_SHA1 -> kind = GameKind.UNBOUND
                UNBOUND_V2_1_1_1_FR_SHA1 -> { kind = GameKind.UNBOUND; nativeCfg = NATIVE_UNBOUND_FR }
                UNBOUND_V2_1_1_1_IT_SHA1 -> { kind = GameKind.UNBOUND; nativeCfg = NATIVE_UNBOUND_IT }
                UNBOUND_V2_1_1_1_ES_SHA1 -> { kind = GameKind.UNBOUND; nativeCfg = NATIVE_UNBOUND_ES }
                UNBOUND_V2_1_1_1_DE_SHA1, UNBOUND_V2_1_1_1_DE_V2_0_0_SHA1 -> { kind = GameKind.UNBOUND; nativeCfg = NATIVE_UNBOUND_DE }
                UNBOUND_V2_1_1_1_ES_ZA_SHA1 -> { kind = GameKind.UNBOUND; nativeCfg = NATIVE_UNBOUND_ES_ZA }
                UNBOUND_V2_1_1_1_ZA_SHA1 -> { kind = GameKind.UNBOUND; nativeCfg = NATIVE_UNBOUND_ZA }
                GAIA_V3_2_SHA1 -> { kind = GameKind.GAIA; nativeCfg = NATIVE_GAIA_V3_2 }
                RADICAL_RED_V4_1_SHA1 -> { kind = GameKind.RADICAL_RED; nativeCfg = NATIVE_RADICAL_RED_V4_1 }
                ODYSSEY_V4_1_1_SHA1 -> { kind = GameKind.ODYSSEY; nativeCfg = NATIVE_ODYSSEY }
                MERCURY_DE_B28_SHA1 -> { kind = GameKind.MERCURY; nativeCfg = NATIVE_MERCURY_DE_B28 }
                AMETHYST_V1_3_0_SHA1 -> { kind = GameKind.AMETHYST; nativeCfg = NATIVE_AMETHYST }
                AMETHYST_V1_4_1_SHA1 -> { kind = GameKind.AMETHYST; nativeCfg = NATIVE_AMETHYST_V1_4_1 }
                AMETHYST_V1_4_3_SHA1 -> { kind = GameKind.AMETHYST; nativeCfg = NATIVE_AMETHYST_V1_4_3 }
                CELIA_V1_1_4_SHA1 -> { kind = GameKind.CELIA; nativeCfg = NATIVE_CELIA }
                SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_SHA1, SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_SHA1,
                SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_PERFORMANCE_SHA1, SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_PERFORMANCE_SHA1,
                -> { kind = GameKind.SWORD_SHIELD; nativeCfg = NATIVE_SWORD_SHIELD }
                GS_CHRONICLES_V2_7_6_SHA1 -> { kind = GameKind.GS_CHRONICLES; nativeCfg = NATIVE_GS_CHRONICLES }
                RHYTHM_V1_4_0_SHA1 -> { kind = GameKind.RHYTHM; nativeCfg = NATIVE_RHYTHM; ramVerified = true }
                RHYTHM_V1_6_0_SHA1 -> { kind = GameKind.RHYTHM; nativeCfg = NATIVE_RHYTHM_V1_6_0; ramVerified = true }
                RHYTHM_V1_7_1_SHA1 -> { kind = GameKind.RHYTHM; nativeCfg = NATIVE_RHYTHM_V1_7_1; ramVerified = true }
                OOPS_ALL_EEVEES_V1_3_2_SHA1 -> { kind = GameKind.OOPS_ALL_EEVEES; nativeCfg = NATIVE_OOPS_ALL_EEVEES; ramVerified = true }
                SUPER_DARK_WORSHIP_V2_0_3_EN_SHA1 -> { kind = GameKind.SUPER_DARK_WORSHIP; nativeCfg = NATIVE_SUPER_DARK_WORSHIP; ramVerified = true }
                // Beta 32: Beta 33's code and every table the config reads at the same place (gen_cfru_tables.py azoth_beta_32).
                AZOTH_BETA_33_EN_SHA1, AZOTH_BETA_32_EN_SHA1 -> { kind = GameKind.AZOTH; nativeCfg = NATIVE_AZOTH; ramVerified = true }
                GEN3_EVOLVED_V1_0_0_SHA1 -> { kind = GameKind.GEN3_EVOLVED; nativeCfg = NATIVE_GEN3_EVOLVED_V1_0_0; ramVerified = true }
                GEN3_EVOLVED_V1_0_22_SHA1 -> { kind = GameKind.GEN3_EVOLVED; nativeCfg = NATIVE_GEN3_EVOLVED; ramVerified = true }
                GEN3_EVOLVED_V1_0_17_SHA1 -> { kind = GameKind.GEN3_EVOLVED; nativeCfg = NATIVE_GEN3_EVOLVED_V1_0_17; ramVerified = true }
                GEN3_EVOLVED_V1_0_26_SHA1 -> { kind = GameKind.GEN3_EVOLVED; nativeCfg = NATIVE_GEN3_EVOLVED_V1_0_26; ramVerified = true }
                GEN3_EVOLVED_V1_1_6_SHA1 -> { kind = GameKind.GEN3_EVOLVED; nativeCfg = NATIVE_GEN3_EVOLVED_V1_1_6; ramVerified = true }
                GEN3_EVOLVED_V1_1_7_SHA1 -> { kind = GameKind.GEN3_EVOLVED; nativeCfg = NATIVE_GEN3_EVOLVED_V1_1_7; ramVerified = true }
                JOURNEY_V1_0_3_SHA1 -> { kind = GameKind.JOURNEY; nativeCfg = NATIVE_JOURNEY; ramVerified = true }
                JOURNEY_V1_0_4_SHA1 -> { kind = GameKind.JOURNEY; nativeCfg = NATIVE_JOURNEY_V1_0_4; ramVerified = true }
                else -> {
                    kind = GameKind.FIRERED
                    unsupportedRom(reader, code, size, hash, "unrecognized FireRed-based ROM hack " +
                        "(BPRE, ${size / (1024 * 1024)} MB, sha1 ${hash?.take(12) ?: "unknown"}…) " +
                        "- no known RAM addresses for this build")
                    // Full hash, not just the 12-char prefix in the UI-facing
                    // message above - needed to add a new *_SHA1 constant.
                    // This is the LIVE-BUS hash (see RADICAL_RED_V4_1_SHA1's
                    // comment on why it can differ from a plain `shasum` on
                    // the file - RTC/GPIO registers mapped into the ROM's
                    // address space), so don't substitute a file-hash here.
                    Logs.i("unrecognized BPRE hack: full sha1=$hash size=$size")
                    proveRetailEngine(reader, code)
                }
            }
            // A hash-matched hack's RAM is as vouched for as retail's: a config carrying the battle menus' cursors
            // (Unbound, SoulGold) gets the one-press picks (knownCursorAddrs); an unrecognised hash never does.
            ramVerified = hash != null && hash in SUPPORTED_HACK_SHA1S
            return
        }

        // Same idea for Emerald-based hacks (BPEE) - see the BPRE block above
        // for why a hash, not a guess: a large BPEE ROM read with retail
        // Emerald's addresses would show silently wrong data for a real hack.
        if (code == "BPEE" && size > 0x1000000L) {
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            // Hasep: no hash to match (every build is new), its own table of addresses instead (Hasep.kt).
            val hasep = HasepSymbols.parse { a, n -> reader.readCoreMemory(a, n) }
            if (hasep != null) {
                runningHasep = hasep
                kind = GameKind.HEART_AND_SOUL
                nativeCfg = hasepConfig(hasep) { a, n -> reader.readCoreMemory(a, n) }
                ramVerified = true   // the build's own linker wrote the addresses (checked headless on a new game)
                return
            }
            when (hash) {
                HEART_AND_SOUL_V2_0_6_SHA1 -> { kind = GameKind.HEART_AND_SOUL; nativeCfg = NATIVE_HEART_AND_SOUL }
                HEART_AND_SOUL_DE_SHA1 -> { kind = GameKind.HEART_AND_SOUL; nativeCfg = NATIVE_HEART_AND_SOUL_DE }
                LAZARUS_V2_0_SHA1 -> { kind = GameKind.LAZARUS; nativeCfg = NATIVE_LAZARUS }
                ROWE_V2_1_9_1_SHA1 -> { kind = GameKind.ROWE; nativeCfg = NATIVE_ROWE }
                EMERALD_ROGUE_V2_2_1_EX_SHA1 -> { kind = GameKind.EMERALD_ROGUE; nativeCfg = NATIVE_EMERALD_ROGUE }
                EMERALD_ROGUE_V2_2_1_Vanilla_SHA1 -> { kind = GameKind.EMERALD_ROGUE; nativeCfg = NATIVE_EMERALD_ROGUE_VANILLA }
                TMT2_V1_5_2_SHA1 -> { kind = GameKind.TMT2; nativeCfg = NATIVE_TMT2 }
                SOULGOLD_V1_1_4_SHA1 -> { kind = GameKind.SOULGOLD; nativeCfg = NATIVE_SOULGOLD }
                SOULGOLD_V1_2_SHA1 -> { kind = GameKind.SOULGOLD; nativeCfg = NATIVE_SOULGOLD_V1_2 }
                SOULGOLD_V1_2B_SHA1 -> { kind = GameKind.SOULGOLD; nativeCfg = NATIVE_SOULGOLD_V1_2B }
                SOULGOLD_V1_2_DE_ALPHA1_SHA1 -> { kind = GameKind.SOULGOLD; nativeCfg = NATIVE_SOULGOLD_V1_2_DE_ALPHA1 }
                SOULGOLD_V1_2C_SHA1 -> { kind = GameKind.SOULGOLD; nativeCfg = NATIVE_SOULGOLD_V1_2C }
                SOULGOLD_V1_2_1_SHA1, SOULGOLD_V1_2_1B_SHA1 -> { kind = GameKind.SOULGOLD; nativeCfg = NATIVE_SOULGOLD_V1_2_1 }
                GLAZED_V9_2_0_SHA1 -> { kind = GameKind.GLAZED; nativeCfg = NATIVE_GLAZED }
                // RiverTeal: retail Emerald edited in place at 32 MB - retail's RAM and code, its own region and names
                // (RIVERTEAL_TEXT). Its battle cursors: a written cell + A checked headless.
                RIVERTEAL_2026_12_07_UNVERSIONED_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_RIVERTEAL }
                IMPERIUM_V1_3_1_SHA1 -> { kind = GameKind.IMPERIUM; nativeCfg = NATIVE_IMPERIUM }
                QUETZAL_V9_0_ALPHA_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL }
                QUETZAL_V9_0_ALPHA_ES_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_ES }
                QUETZAL_V9_1_ALPHA_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_V1 }
                QUETZAL_V9_1_ALPHA_ES_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_ES_V1 }
                QUETZAL_V9_1_ALPHA_DE_V017_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_DE_V1 }
                QUETZAL_V0_8_4_ALPHA_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_V084 }
                QUETZAL_V0_8_4_ALPHA_ES_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_V084_ES }
                MOEMON_QUETZAL_V0_8_4_ALPHA_Hotfix_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_MOEMON_V084 }
                MOEMON_QUETZAL_V0_8_4_ALPHA_ES_Hotfix_SHA1 -> { kind = GameKind.QUETZAL; nativeCfg = NATIVE_QUETZAL_MOEMON_V084_ES }
                MARIOMON_V1_5_2_Anniversary_SHA1 -> { kind = GameKind.MARIOMON; nativeCfg = NATIVE_MARIOMON_V1_5_2 }
                PISCES_V1_5_4_SHA1 -> { kind = GameKind.PISCES; nativeCfg = NATIVE_PISCES; ramVerified = true }
                PLATINUM_EMERALD_V0_52_1_SHA1 -> { kind = GameKind.PLATINUM_EMERALD; nativeCfg = NATIVE_PLATINUM_EMERALD; ramVerified = true }
                PLATINUM_EMERALD_V0_54_8_SHA1 -> { kind = GameKind.PLATINUM_EMERALD; nativeCfg = NATIVE_PLATINUM_EMERALD_V0_54_8; ramVerified = true }
                MARIOMON_V1_5_1_Anniversary_SHA1 -> { kind = GameKind.MARIOMON; nativeCfg = NATIVE_MARIOMON_V1_5_1 }
                MARIOMON_V1_4_2_SHA1 -> { kind = GameKind.MARIOMON; nativeCfg = NATIVE_MARIOMON_V1_4_2 }
                MARIOMON_V1_3_SHA1 -> { kind = GameKind.MARIOMON; nativeCfg = NATIVE_MARIOMON_V1_3 }
                MARIOMON_V1_2_2_SHA1 -> { kind = GameKind.MARIOMON; nativeCfg = NATIVE_MARIOMON_V1_2_2 }
                MARIOMON_V1_2_1_SHA1 -> { kind = GameKind.MARIOMON; nativeCfg = NATIVE_MARIOMON_V1_2_1 }
                ELITE_REDUX_V2_65_3B_SHA1 -> { kind = GameKind.ELITE_REDUX; nativeCfg = NATIVE_ELITE_REDUX_V2_65_3B }
                ELITE_REDUX_V2_65_4_1B_SHA1 -> { kind = GameKind.ELITE_REDUX; nativeCfg = NATIVE_ELITE_REDUX_V2_65_4_1B }
                ELITE_REDUX_V2_65_5_2B_SHA1 -> { kind = GameKind.ELITE_REDUX; nativeCfg = NATIVE_ELITE_REDUX_V2_65_5_2B }
                TEAM_ROCKET_DRAGONSDEN_V1_5_SHA1 -> { kind = GameKind.TEAM_ROCKET; nativeCfg = NATIVE_TEAM_ROCKET }
                TEAM_ROCKET_2026_V3_0_9_ES_SHA1 -> { kind = GameKind.TEAM_ROCKET; nativeCfg = NATIVE_TEAM_ROCKET_V3 }
                TEAM_ROCKET_2026_V3_1_ES_SHA1 -> { kind = GameKind.TEAM_ROCKET; nativeCfg = NATIVE_TEAM_ROCKET_V3_1 }
                CRESTFALL_V2_0_0_SHA1 -> { kind = GameKind.CRESTFALL; nativeCfg = NATIVE_CRESTFALL }
                CRESTFALL_V2_1_0_SHA1 -> { kind = GameKind.CRESTFALL; nativeCfg = NATIVE_CRESTFALL_V2_1_0 }
                HOMESTEAD_V1_0_1_SHA1 -> { kind = GameKind.HOMESTEAD; nativeCfg = NATIVE_HOMESTEAD }
                LIGHT_AND_SHADOW_V2_0_4_SHA1 -> { kind = GameKind.LIGHT_AND_SHADOW; nativeCfg = NATIVE_LIGHT_AND_SHADOW }
                FIRE_OF_SKY_V1_0_3_SHA1 -> { kind = GameKind.FIRE_OF_SKY; nativeCfg = NATIVE_FIRE_OF_SKY }
                WILD_INDIGO_V1_0_2_SHA1 -> { kind = GameKind.WILD_INDIGO; nativeCfg = NATIVE_WILD_INDIGO }
                SUPER_EMERALD_V1_8_SHA1 -> { kind = GameKind.SUPER_EMERALD; nativeCfg = NATIVE_SUPER_EMERALD }
                // Its battle cursors: a written cell + A checked headless (gamedata/gen3/hacks/rougerogue.toml).
                ROUGEROGUE_V1_0_2_SHA1 -> { kind = GameKind.ROUGEROGUE; nativeCfg = NATIVE_ROUGEROGUE; ramVerified = true }
                PETALBURG_DYNASTY_V1_11_1_SHA1 -> { kind = GameKind.PETALBURG_DYNASTY; nativeCfg = NATIVE_PETALBURG_DYNASTY }
                PETALBURG_DYNASTY_V1_9_1_SHA1 -> { kind = GameKind.PETALBURG_DYNASTY; nativeCfg = NATIVE_PETALBURG_DYNASTY_V1_9_1 }
                WISHES_OF_TOMORROW_V1_2_6_SHA1 -> { kind = GameKind.WISHES; nativeCfg = NATIVE_WISHES }
                WISHES_OF_TOMORROW_V1_3_2_SHA1 -> { kind = GameKind.WISHES; nativeCfg = NATIVE_WISHES_V1_3_2 }
                WISHES_OF_TOMORROW_V1_3_0_SHA1 -> { kind = GameKind.WISHES; nativeCfg = NATIVE_WISHES_V1_3_0 }
                HNS_LEGENDS_M9_16_UNVERSIONED_SHA1 -> { kind = GameKind.HNS_LEGENDS; nativeCfg = NATIVE_HNS_LEGENDS }
                HNS_LEGENDS_M8_1B_SHA1 -> { kind = GameKind.HNS_LEGENDS; nativeCfg = NATIVE_HNS_LEGENDS_M8_1B }
                HNS_LEGENDS_M9_17F_SHA1 -> { kind = GameKind.HNS_LEGENDS; nativeCfg = NATIVE_HNS_LEGENDS_M9_17F }
                CERULEUM_V1_1_1_SHA1 -> { kind = GameKind.CERULEUM; nativeCfg = NATIVE_CERULEUM; ramVerified = true }
                CERULEUM_V1_1_1_ALT_SHA1 -> { kind = GameKind.CERULEUM; nativeCfg = NATIVE_CERULEUM_ALT; ramVerified = true }
                RECORDKEEPERS_V1_2_1_SHA1 -> { kind = GameKind.RECORDKEEPERS; nativeCfg = NATIVE_RECORDKEEPERS }
                DREAMSTONE_MYSTERIES_UNVERSIONED_SHA1 -> { kind = GameKind.DREAMSTONE; nativeCfg = NATIVE_DREAMSTONE }
                EMERALD_EX_V1_0_5_SHA1 -> { kind = GameKind.EMERALD_EX; nativeCfg = NATIVE_EMERALD_EX }
                MONOMYTH_V1_1_SHA1 -> { kind = GameKind.MONOMYTH; nativeCfg = NATIVE_MONOMYTH_V1_1 }
                MONOMYTH_V1_2_SHA1 -> { kind = GameKind.MONOMYTH; nativeCfg = NATIVE_MONOMYTH_V1_2 }
                // Modern Emerald: a gcc build of pokeemerald on Emerald's ids, run as Emerald with its own RAM and tables
                // (ModernEmerald: its types follow the save's settings).
                ModernEmerald.V3_6_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_MODERN_EMERALD }
                // Epsilon Emerald: a gcc pokeemerald on Emerald's ids with an expansion battle engine (EpsilonEmerald).
                EpsilonEmerald.V1_0_0_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_EPSILON_EMERALD }
                EpsilonEmerald.V1_0_3_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_EPSILON_EMERALD_V1_0_3 }
                EpsilonEmerald.V1_0_4_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_EPSILON_EMERALD_V1_0_4 }
                EpsilonEmerald.V1_0_5_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_EPSILON_EMERALD_V1_0_5 }
                EpsilonEmerald.V1_0_6_SHA1 -> { kind = GameKind.EMERALD; nativeCfg = NATIVE_EPSILON_EMERALD_V1_0_6 }
                else -> {
                    kind = GameKind.EMERALD
                    unsupportedRom(reader, code, size, hash, "unrecognized Emerald-based ROM hack " +
                        "(BPEE, ${size / (1024 * 1024)} MB, sha1 ${hash?.take(12) ?: "unknown"}…) " +
                        "- no known RAM addresses for this build")
                    Logs.i("unrecognized BPEE hack: full sha1=$hash size=$size")
                    proveRetailEngine(reader, code)
                }
            }
            // A hash-matched hack's RAM is as vouched for as retail's: a config carrying the battle menus' cursors
            // (Unbound, SoulGold) gets the one-press picks (knownCursorAddrs); an unrecognised hash never does.
            ramVerified = hash != null && hash in SUPPORTED_HACK_SHA1S
            return
        }

        // Not every BPEE hack expands past 16 MB (Emerald Seaglass is exactly
        // 16 MB, same as retail) - hash those too, before the retail check below.
        if (code == "BPEE") {
            val hash = runCatching { romHash(reader, size) }.getOrNull()
            if (hash == EMERALD_SEAGLASS_V3_0_SHA1) {
                kind = GameKind.EMERALD_SEAGLASS
                nativeCfg = NATIVE_EMERALD_SEAGLASS
                return
            }
            // Pokémon Clover: FireRed 1.0 edited in place under an Emerald header - FireRed's engine, rev 0's RAM.
            if (hash == CLOVER_V1_3_3_SHA1) {
                kind = GameKind.FIRERED
                fireRedEngine = true
                nativeCfg = NATIVE_CLOVER
                ramVerified = true   // rev 0's battle cursors: a written cell + A checked headless (the clover_battle README)
                return
            }
            // Emerald Kaizo: retail Emerald edited in place - retail's RAM, its own moves and wild table.
            if (hash == EMERALD_KAIZO_V2_0_SHA1) {
                kind = GameKind.EMERALD
                nativeCfg = NATIVE_EMERALD_KAIZO
                ramVerified = true   // retail's battle code and cursors: a written cell + A checked headless on it
                return
            }
            // Recharged Emerald: a 16 MB rebuild of pokeemerald, run as Emerald with its own RAM and names.
            rechargedEmeraldConfig(hash)?.let {
                kind = GameKind.EMERALD
                nativeCfg = it
                ramVerified = true   // its cursors: walked, and a written cell + A checked headless on each build
                return
            }
            // Emerald Legacy: pokeemerald rebuilt from its own source - its own RAM and code (NATIVE_EMERALD_LEGACY).
            if (hash == EMERALD_LEGACY_V1_1_4_SHA1) {
                kind = GameKind.EMERALD
                nativeCfg = NATIVE_EMERALD_LEGACY
                ramVerified = true   // its build's own symbols; the battle cursors kept retail's EWRAM (checked headless)
                return
            }
            // MWisBest's RTC / RNG fix of retail: retail's config, cursors and all (checked headless on it).
            retailHash = hash in RETAIL_SHA1S || hash == EMERALD_MWISBEST_V1_0_SHA1 ||
                retailDump(reader, code, size) || randomizedDump(reader, code, size)
            retailRom = retailHash
            smallHash = hash
        }

        // FireRed / Emerald: retail by its hash. Any other ROM under those codes is a hack
        // nothing here maps - NOT SUPPORTED, or BEST EFFORT's pick.
        val emerald = code == "BPEE"
        kind = if (emerald) GameKind.EMERALD else GameKind.FIRERED
        if (!retailHash) {
            unsupportedRom(reader, code, size, smallHash, "unrecognized ${if (emerald) "Emerald" else "FireRed"}-based ROM hack " +
                "($code, ${size / (1024 * 1024)} MB, sha1 ${smallHash?.take(12) ?: "unknown"}…) - no known RAM addresses for this build")
            Logs.i("unrecognized $code ROM: full sha1=$smallHash size=$size")
            proveRetailEngine(reader, code)
            return
        }
        val rev = runCatching { reader.readCoreMemory(0x080000BCL, 1)[0].toInt() and 0xFF }.getOrDefault(1)
        val cfg = when {
            emerald -> NATIVE_EMERALD_RETAIL
            rev >= 1 -> NATIVE_FIRERED_REV1
            // NATIVE_FIRERED_REV0 is the hacks' base too: only retail gets the card and the battle cursors.
            else -> NATIVE_FIRERED_REV0_RETAIL
        }
        // The SHINY marks: retail's shiny check (8 of 65536), on this copy only - a randomizer leaves it be. BOXES:
        // gPokemonStoragePtr, right after gSaveBlock2Ptr (FireRed 0x03005010 in both revisions, Emerald 0x03005D94; read
        // off captures: every box record's checksum held). LeafGreen's is set where the other retail games are detected.
        nativeCfg = withCheckedTables(reader, cfg).copy(shinyBelow = 8, pokemonStoragePtr = cfg.saveBlock2Ptr + 4)
        ramVerified = true
        randomizedText = randomizedRom?.let { runCatching { RandomizedRetail.read(reader, it) }.getOrNull() }
        if (randomizedRom != null && randomizedText == null) {
            // Its tables didn't read: retail's would be wrong, so nothing at all.
            nativeCfg = null
            unsupportedHackLabel = "a randomized ${if (emerald) "Emerald" else "FireRed"} whose tables didn't read"
        }
    }

    /** An unrecognised hack of retail FireRed / Emerald: whether its code proves retail's engine ([RetailEngine]). Once per ROM. */
    private fun proveRetailEngine(reader: MemoryReader, code: String) {
        val rev = runCatching { reader.readCoreMemory(0x080000BCL, 1)[0].toInt() and 0xFF }.getOrNull() ?: return
        val proof = runCatching {
            RetailEngine.check(code, rev) { off, len -> reader.readCoreMemory(0x08000000L + off, len) }
        }.getOrNull() ?: return
        Logs.i("retail engine: ${proof.build.id} " +
            if (proof.ramProven) "proven (EXPAND row ${if (proof.wideRow != null) "rebuilt" else "not proven"})" else "not proven: ${proof.why.take(4)}")
        retailEngine = proof.takeIf { it.ramProven }
    }

    /** The proven engine's, while BEST EFFORT reads the hack as a retail FireRed / Emerald config (the battle input's
     * handlers come from that config; another engine's would mean BEST EFFORT and the code disagree). */
    private val retailEngineBuild: RetailEngineBuild?
        get() = retailEngine?.build?.takeIf { beMatch != null && (kind == GameKind.FIRERED || kind == GameKind.EMERALD) }

    /** Retail with a randomizer's data (UPR ZX: [RandomizedRetail]): retail's RAM and code, so read as retail. */
    private fun randomizedDump(reader: MemoryReader, code: String, size: Long): Boolean {
        val rev = runCatching { reader.readCoreMemory(0x080000BCL, 1)[0].toInt() and 0xFF }.getOrNull()
        randomizedRom = runCatching {
            RandomizedRetail.match(code, rev, size) { off, len -> reader.readCoreMemory(0x08000000L + off, len) }
        }.getOrNull()?.also { Logs.i("$code: retail randomized by Universal Pokemon Randomizer (retail ${it.retailSha1})") }
        return randomizedRom != null
    }

    /** A trimmed / save-patched retail dump ([RetailDumps]): retail's RAM and code, so read as retail. */
    private fun retailDump(reader: MemoryReader, code: String, size: Long): Boolean {
        val rev = runCatching { reader.readCoreMemory(0x080000BCL, 1)[0].toInt() and 0xFF }.getOrNull()
        return runCatching {
            RetailDumps.match(code, rev, size) { off, len -> reader.readCoreMemory(0x08000000L + off, len) }
        }.getOrNull()?.also { Logs.i("$code: a retail dump with its save code patched / end trimmed (retail $it)") } != null
    }

    /** No DEX tab, and no HERE / NEXT BOSS guide pages, unless the config's
     * tables are really where it expects them in this ROM. */
    private fun withCheckedTables(reader: MemoryReader, cfg: NativeConfig): NativeConfig {
        val checked = cfg.pokedex?.takeIf { !pokedexMatchesRom(reader, it) }?.let { cfg.copy(pokedex = null) } ?: cfg
        // A randomized retail ROM may rename its trainers (BROCK as "Leo"): the probe trainer's name is no test there.
        return checked.guideTables?.takeIf { !guideTablesMatchRom(reader, it, byName = randomizedRom == null) }
            ?.let { checked.copy(guideTables = null, enemyParty = 0) } ?: checked
    }

    /**
     * Fast, 2-byte peek at battleActiveBattler/battleInputState — unlike
     * [sample], not throttled to ~1 Hz, for driving the bottom-screen touch
     * battle control (see PLAN.md Phase 5). Returns null before
     * [sample] has resolved which game/path is active, or on a pre-v3 ROM
     * (structSize too small to have these fields at all).
     */
    /** The detected game's verified gMain and its inBattle offset (its native config), or null
     * (not detected yet) - for SMART FF's menu watch ([FfMenuWatch]). */
    val knownGMain: Pair<Long, Long>?
        get() = (if (kind == GameKind.UNBOUND) NATIVE_UNBOUND else nativeCfg)?.takeIf { it.gMain != 0L }?.let { it.gMain to it.inBattleOff }

    /** The detected game's ROM tables, there without its RAM too: a game that isn't running, read from its file ([CatchIndex]).
     * Null = not a game the app reads. */
    internal val romTables: Pair<GuideTables?, PokedexTables?>?
        get() = if (kind == null || unsupportedHackLabel != null || blocked != null) null
        else (nativeCfg ?: unboundCfg.takeIf { kind == GameKind.UNBOUND }).let { it?.guideTables to it?.pokedex }

    /** A Game Boy / Color cart, by the whole ROM's SHA1 (read from the cart: it's bank-switched). */
    /**
     * A DS cart: by its header's game code and revision (a 128 MB+ ROM isn't hashed live). Platinum USA rev 1 and
     * HeartGold / SoulSilver USA / Germany are mapped (pret/pokeplatinum and pret/pokeheartgold build them), Black, White, Black 2 and
     * White 2 (USA / Europe) from headless captures (Gen5Reader); anything else gets the
     * "not supported" notice.
     */
    private fun detectDs() {
        val code = runCatching { EmulatorCore.current.romCode() }.getOrNull().orEmpty()
        dsGameCode = code
        val rev = runCatching { reader0x1E() }.getOrDefault(-1)
        dsRevision = rev
        dsOrigin = code == OriginHeartGold.CODE && OriginHeartGold.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        DsPorts.running = DsPorts.of(code, rev)
        dsDiamondPearl = DsPorts.isDiamondPearl(code)
        dsRenegade = code == RenegadePlatinum.CODE && RenegadePlatinum.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        dsFairy = dsRenegade && RenegadePlatinum.fairyType { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        dsHeartfelt = code == HeartfeltGold.CODE && HeartfeltGold.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        dsHgReloaded = code == HgReloaded.CODE && HgReloaded.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        dsSacredGold = (code == SacredGold.CODE_SACRED_GOLD || code == SacredGold.CODE_STORM_SILVER) &&
            SacredGold.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        dsRedux = (code == Black2Redux.CODE_BLACK2 || code == Black2Redux.CODE_WHITE2) &&
            Black2Redux.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        dsBlaze = (code == BlazeBlack.CODE_BLACK || code == BlazeBlack.CODE_WHITE) &&
            BlazeBlack.ownTables { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        ds251 = code == Black2Edition251.CODE && rev == Black2Edition251.REV && !dsRedux &&
            Black2Edition251.matches { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        // A game kit's hack of Black / White ([BlazeBlack.kitCart]): INFO names the kit.
        if (dsBlaze && BlazeBlack.kitCart) kitInUse = com.pokedaisy.app.companion.kits.GameKitRegistry.active
        val boundlessBuild = if (code == BoundlessBlack2.CODE) {
            BoundlessBlack2.buildOf { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }
        } else null
        dsBoundless = boundlessBuild != null
        BoundlessBlack2.build = boundlessBuild
        when {
            // Boundless Black 2 (its own game code, told by its header's ARM9 words and their CRC: each build's own
            // offsets): Black 2's reader, its cart's tables.
            dsBoundless && NDS_SUPPORT -> { kind = GameKind.BLACK2; gen5Cfg = gen5BoundlessConfig(boundlessBuild) }
            // Pokémon Mystery Dungeon: Explorers of Sky (US): its own reader ([readPmdSkyTelemetry]), behind its flag.
            code == PmdSky.GAME_CODE && rev == 0 && PmdRed.enabled -> kind = GameKind.PMD_SKY
            // Explorers of Time / Darkness (US and Europe), the same way; the region picks the addresses (PmdTd.europe).
            code in PmdTd.CODES && rev == 0 && PmdRed.enabled -> {
                kind = if (code == PmdTd.TIME_CODE || code == PmdTd.TIME_EU_CODE) GameKind.PMD_TIME else GameKind.PMD_DARKNESS
                PmdTd.europe = code == PmdTd.TIME_EU_CODE || code == PmdTd.DARKNESS_EU_CODE
            }
            // Pokémon Conquest (US rev 0 / 1, Europe, Japan): its own reader, the code picking the addresses.
            code in Conquest.CODES && ndsSupported(code, rev) -> { kind = GameKind.CONQUEST; Conquest.code = code }
            dsOrigin && NDS_SUPPORT -> { kind = GameKind.HEARTGOLD; gen4Cfg = GEN4_ORIGIN_HEARTGOLD }
            ndsSupported(code, rev) && DsPorts.of(code, rev) != null -> {
                val port = DsPorts.of(code, rev)!!
                kind = port.kind
                gen4Cfg = DsPorts.gen4Config(port)
                gen5Cfg = DsPorts.gen5Config(port)
            }
            ndsSupported(code, rev) -> when (code) {
                "IPKE" -> { kind = GameKind.HEARTGOLD; gen4Cfg = if (dsHeartfelt) GEN4_HEARTFELT_GOLD else if (dsHgReloaded) GEN4_HG_RELOADED else GEN4_HEARTGOLD_US }
                "IPKD" -> { kind = GameKind.HEARTGOLD; gen4Cfg = GEN4_HEARTGOLD_DE }
                "IPKF" -> { kind = GameKind.HEARTGOLD; gen4Cfg = GEN4_HEARTGOLD_FR }
                "IPGD" -> { kind = GameKind.SOULSILVER; gen4Cfg = GEN4_SOULSILVER_DE }
                "IPGF" -> { kind = GameKind.SOULSILVER; gen4Cfg = GEN4_SOULSILVER_FR }
                "IPGE" -> { kind = GameKind.SOULSILVER; gen4Cfg = GEN4_SOULSILVER_US }
                "IRBO" -> { kind = GameKind.BLACK; gen5Cfg = GEN5_BLACK }
                "IRAO" -> { kind = GameKind.WHITE; gen5Cfg = GEN5_WHITE }
                "IRBF" -> { kind = GameKind.BLACK; gen5Cfg = GEN5_BLACK_FR }
                "IRAF" -> { kind = GameKind.WHITE; gen5Cfg = GEN5_WHITE_FR }
                "IREO" -> { kind = GameKind.BLACK2; gen5Cfg = if (dsRedux) GEN5_BLACK2_REDUX else GEN5_BLACK2 }
                "IRDO" -> { kind = GameKind.WHITE2; gen5Cfg = if (dsRedux) GEN5_WHITE2_REDUX else GEN5_WHITE2 }
                "CPUF" -> { kind = GameKind.PLATINUM; gen4Cfg = GEN4_PLATINUM_FR }
                "ADAE" -> { kind = GameKind.PLATINUM; gen4Cfg = GEN4_DIAMOND_US }
                "APAE" -> { kind = GameKind.PLATINUM; gen4Cfg = GEN4_PEARL_US }
                else -> { kind = GameKind.PLATINUM; gen4Cfg = if (dsRenegade) GEN4_RENEGADE_PLATINUM else GEN4_PLATINUM_US }
            }
            // A game kit's DS cart (docs/plans/game-kits.md): the port its [ds] gives, which the app set beside the built-in
            // ones (DsPorts.kit) and on the native side before the game started.
            NDS_SUPPORT && DsPorts.kit?.let { it.code == code && it.revision == rev } == true -> {
                val port = DsPorts.kit!!
                kind = port.kind
                gen4Cfg = DsPorts.gen4Config(port)
                gen5Cfg = DsPorts.gen5Config(port)
                kitInUse = com.pokedaisy.app.companion.kits.GameKitRegistry.active
            }
            else -> {
                kind = GameKind.FIRERED
                unsupportedHackLabel = if (code == BoundlessBlack2.CODE &&
                    BoundlessBlack2.isAnyBuild { off, len -> EmulatorCore.current.readBytes(0x08000000L + off, len) }) {
                    BoundlessBlack2.UNSUPPORTED_BUILD
                } else if (code == UNKNOWN_PLATINUM) "this build of a Platinum ROM hack isn't supported yet"
                else "DS game $code (rev $rev) isn't supported yet"
            }
        }
    }

    /** The DS header's revision byte (0x1E), from the cart's ROM window (pk_nds_read: 0x08000000 + offset). */
    private fun reader0x1E(): Int = EmulatorCore.current.readBytes(0x0800001EL, 1)?.get(0)?.toInt()?.and(0xFF) ?: -1

    private fun detectGameBoy() {
        val size = runCatching { EmulatorCore.current.romSize() }.getOrDefault(0L)
        val digest = Sha1()
        var off = 0L
        while (off < size) {
            val len = minOf(1L shl 20, size - off).toInt()
            digest.update(EmulatorCore.current.romRead(off, len) ?: break)
            off += len
        }
        val own = if (off == size && size > 0) digest.digest().hex() else null
        // A cart the library's RANDOMIZE made is read as the one it came from (only data moved: species and moves).
        val hash = own?.takeIf { it !in SUPPORTED_GB_SHA1S && size <= 0x200000 }?.let {
            runCatching { GbRandomizer.recognise(EmulatorCore.current.romRead(0, size.toInt()) ?: ByteArray(0))?.retailSha1 }.getOrNull()
        } ?: own
        gbBrownV601 = hash == BROWN_V6_0_1_SHA1
        gbGen2Graphics = hash == RED_GEN2_GRAPHICS_V2_0_SHA1 || hash == YELLOW_GEN2_GRAPHICS_V1_1_SHA1
        gbPureV278 = hash in PURE_RGB_V2_7_8_SHA1S
        gbShin = hash == SHIN_RED_V1_25_0_SHA1 || hash == SHIN_BLUE_V1_25_0_SHA1
        when {
            GAME_BOY_SUPPORT && hash == RED_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_RED }
            GAME_BOY_SUPPORT && hash == RED_GEN2_GRAPHICS_V2_0_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_RED_GEN2_GRAPHICS }
            GAME_BOY_SUPPORT && hash == SHIN_RED_V1_25_0_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_SHIN_RED }
            // Shin Blue keeps every table at Shin Red's places (checked): the same config, as BLUE.
            GAME_BOY_SUPPORT && hash == SHIN_BLUE_V1_25_0_SHA1 -> { kind = GameKind.BLUE; gen1Cfg = GEN1_SHIN_RED }
            GAME_BOY_SUPPORT && hash == BLUE_SHA1 -> { kind = GameKind.BLUE; gen1Cfg = GEN1_BLUE }
            GAME_BOY_SUPPORT && hash == RED_DE_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_RED_DE }
            GAME_BOY_SUPPORT && hash == BLUE_DE_SHA1 -> { kind = GameKind.BLUE; gen1Cfg = GEN1_BLUE_DE }
            GAME_BOY_SUPPORT && hash == RED_FR_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_RED_FR }
            GAME_BOY_SUPPORT && hash == BLUE_FR_SHA1 -> { kind = GameKind.BLUE; gen1Cfg = GEN1_BLUE_FR }
            GAME_BOY_SUPPORT && hash == RED_IT_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_RED_IT }
            GAME_BOY_SUPPORT && hash == BLUE_IT_SHA1 -> { kind = GameKind.BLUE; gen1Cfg = GEN1_BLUE_IT }
            GAME_BOY_SUPPORT && hash == RED_ES_SHA1 -> { kind = GameKind.RED; gen1Cfg = GEN1_RED_ES }
            GAME_BOY_SUPPORT && hash == BLUE_ES_SHA1 -> { kind = GameKind.BLUE; gen1Cfg = GEN1_BLUE_ES }
            // Japanese Green in LandaR's English translation: the Japanese cart's RAM (GEN1_GREEN_LANDAR), Red's tables.
            GAME_BOY_SUPPORT && hash == GREEN_LANDAR_V1_0_SHA1 -> { kind = GameKind.GREEN_JP; gen1Cfg = GEN1_GREEN_LANDAR }
            GAME_BOY_SUPPORT && hash == PURE_RED_V2_7_6_SHA1 -> { kind = GameKind.PURE_RED; gen1Cfg = GEN1_PURE_RED }
            GAME_BOY_SUPPORT && hash == PURE_BLUE_V2_7_6_SHA1 -> { kind = GameKind.PURE_BLUE; gen1Cfg = GEN1_PURE_BLUE }
            GAME_BOY_SUPPORT && hash == PURE_GREEN_V2_7_6_SHA1 -> { kind = GameKind.PURE_GREEN; gen1Cfg = GEN1_PURE_GREEN }
            GAME_BOY_SUPPORT && hash == PURE_RED_V2_7_8_SHA1 -> { kind = GameKind.PURE_RED; gen1Cfg = GEN1_PURE_RED_V278 }
            GAME_BOY_SUPPORT && hash == PURE_BLUE_V2_7_8_SHA1 -> { kind = GameKind.PURE_BLUE; gen1Cfg = GEN1_PURE_BLUE_V278 }
            GAME_BOY_SUPPORT && hash == PURE_GREEN_V2_7_8_SHA1 -> { kind = GameKind.PURE_GREEN; gen1Cfg = GEN1_PURE_GREEN_V278 }
            GAME_BOY_SUPPORT && hash == YELLOW_LEGACY_V1_0_10_SHA1 -> { kind = GameKind.YELLOW_LEGACY; gen1Cfg = GEN1_YELLOW_LEGACY }
            // Pokémon Brown (Koolboyman's Rijon on Red's engine): Red's RAM, its own tables (GEN1_BROWN; 6.0.1: brownV601).
            GAME_BOY_SUPPORT && hash == BROWN_V6_1_2_SHA1 -> { kind = GameKind.BROWN; gen1Cfg = GEN1_BROWN }
            GAME_BOY_SUPPORT && hash == BROWN_V6_0_1_SHA1 -> { kind = GameKind.BROWN; gen1Cfg = GEN1_BROWN_V601 }
            GAME_BOY_SUPPORT && hash == CRYSTAL_LEGACY_V1_3_1_SHA1 -> { kind = GameKind.CRYSTAL_LEGACY; gen2Cfg = GEN2_CRYSTAL_LEGACY }
            GAME_BOY_SUPPORT && hash == AMBROSIA_V3_2_1_SHA1 -> { kind = GameKind.AMBROSIA; gen2Cfg = GEN2_AMBROSIA }
            GAME_BOY_SUPPORT && hash == AMBROSIA_V3_2_0_SHA1 -> { kind = GameKind.AMBROSIA; gen2Cfg = GEN2_AMBROSIA_V3_2_0 }
            GAME_BOY_SUPPORT && (hash == AMBROSIA_V3_2_2_SHA1 || hash == AMBROSIA_V3_2_2_ALT1_SHA1) -> { kind = GameKind.AMBROSIA; gen2Cfg = GEN2_AMBROSIA_V3_2_2 }
            GAME_BOY_SUPPORT && gen1ConfigFor(hash) != null -> { kind = GameKind.YELLOW; gen1Cfg = gen1ConfigFor(hash) }
            hash in CRYSTAL_SHA1S && GAME_BOY_SUPPORT -> { kind = GameKind.CRYSTAL; gen2Cfg = GEN2_CRYSTAL }
            GAME_BOY_SUPPORT && hash == CRYSTAL_DE_SHA1 -> { kind = GameKind.CRYSTAL; gen2Cfg = GEN2_CRYSTAL_DE }
            GAME_BOY_SUPPORT && hash == GOLD_SHA1 -> { kind = GameKind.GOLD; gen2Cfg = GEN2_GOLD }
            GAME_BOY_SUPPORT && hash == SILVER_SHA1 -> { kind = GameKind.SILVER; gen2Cfg = GEN2_SILVER }
            GAME_BOY_SUPPORT && hash == GOLD_DE_SHA1 -> { kind = GameKind.GOLD; gen2Cfg = GEN2_GOLD_DE }
            GAME_BOY_SUPPORT && hash == SILVER_DE_SHA1 -> { kind = GameKind.SILVER; gen2Cfg = GEN2_SILVER_DE }
            GAME_BOY_SUPPORT && gen2EuropeConfigFor(hash) != null -> {
                val cfg = gen2EuropeConfigFor(hash)!!
                kind = when (cfg.gameCode?.take(3)) { "BYT" -> GameKind.CRYSTAL; "AAU" -> GameKind.GOLD; else -> GameKind.SILVER }
                gen2Cfg = cfg
            }
            GAME_BOY_SUPPORT && crystalClearConfigFor(hash) != null -> { kind = GameKind.CRYSTAL_CLEAR; gen2Cfg = crystalClearConfigFor(hash) }
            GAME_BOY_SUPPORT && hash == PRISM_V0_95_254_SHA1 -> { kind = GameKind.PRISM; gen2Cfg = GEN2_PRISM }
            GAME_BOY_SUPPORT && hash in POLISHED_CRYSTAL_SHA1S ->
                { kind = GameKind.POLISHED_CRYSTAL
                  gen2Cfg = polishedCrystalConfigFor(hash!!) }
            else -> {
                kind = GameKind.FIRERED
                unsupportedHackLabel = "this Game Boy game isn't supported yet (sha1 ${hash?.take(12) ?: "unknown"}…)"
            }
        }
    }

    /** The battle menus' cursors (gActionSelectionCursor, gMoveSelectionCursor), only where the RAM is
     * known to be this ROM's ([ramVerified]: a retail hash or a hash-matched hack, never a BEST EFFORT
     * match) - or proven by the ROM's code ([RetailEngine]: a hack that kept retail's engine): a wrong address that
     * happened to hold the cell wanted would confirm the wrong choice. */
    val knownCursorAddrs: Pair<Long, Long>?
        get() = kitInUse?.config?.let { c -> if (kitCursors) c.actionCursor to c.moveCursor else null }
            ?: retailEngineBuild?.let { it.actionCursor to it.moveCursor }
            ?: (if (kind == GameKind.UNBOUND) nativeCfg ?: NATIVE_UNBOUND else nativeCfg)
                ?.takeIf { ramVerified && beMatch == null && it.actionCursor != 0L && it.moveCursor != 0L }
                ?.let { it.actionCursor to it.moveCursor }

    /** What a double battle's buttons need ([Gen3Doubles]: the target screen's handler, its engine's rule and, where its code
     * doesn't show it, the target cursor), where [knownCursorAddrs] are known: retail carts ([retailRom], every language,
     * randomized ones too) on the original games' rule, and the hacks proven headless on their own engines' rules
     * ([gen3DoublesRuleFor]); any other hack's engine may light other boxes, unchecked. */
    val knownDoubles: Gen3Doubles?
        get() {
            if (knownCursorAddrs == null) return null
            val cfg = nativeCfg?.takeIf { it.handleInputChooseTarget != 0L } ?: return null
            val rule = if (retailRom) Gen3TargetRule.RETAIL else gen3DoublesRuleFor(cfg) ?: return null
            return Gen3Doubles(cfg.handleInputChooseTarget, rule, cfg.targetCursor)
        }

    /** The game kit the running game is read with ([useKit]), or null. */
    val readsKit: com.pokedaisy.app.companion.kits.GameKit?
        get() = kitInUse

    /** The detected game's gPartyMenu + gPlayerParty when its config has them (SoulGold), or null. */
    val knownPartyMenu: Pair<Long, Long>?
        get() = nativeCfg?.takeIf { it.partyMenu != 0L }?.let { it.partyMenu to it.playerParty }

    /** The detected game's party layout, for overworld reordering only. English Unbound reads through a fallback;
     * admit that fallback only after its exact supported ROM has been verified, without enabling other config users. */
    val knownPartyReorderConfig: NativeConfig?
        get() = if (kind == GameKind.MERCURY || kind.usesMappedExpansion ||
            nativeCfg === NATIVE_QUETZAL_DE_V1 || nativeCfg === NATIVE_HNS_LEGENDS_M8_1B ||
            nativeCfg === NATIVE_GEN3_EVOLVED_V1_0_0 || nativeCfg === NATIVE_SOULGOLD_V1_2_DE_ALPHA1) null else nativeCfg ?: NATIVE_UNBOUND_WITH_DEX.takeIf {
            kind == GameKind.UNBOUND && romSha1 == UNBOUND_V2_1_1_1_SHA1 && ramVerified && beMatch == null
        }

    /** Where the detected game's save keeps the option that shapes its battle party menu (gSaveBlock1Ptr + the offset:
     * SoulGold's PARTY MENU), or null when the shape is fixed. */
    val knownPartyMenuStyle: Pair<Long, Int>?
        get() = nativeCfg?.takeIf { it.partyMenuStyleOff >= 0 }?.let { it.saveBlock1Ptr to it.partyMenuStyleOff }

    /** gPartyMenu + gPlayerParty of a hack whose code proves retail's engine ([RetailEngine]), for the POKéMON switch. */
    val retailEnginePartyMenu: Pair<Long, Long>?
        get() = retailEngineBuild?.let { it.partyMenu to it.playerParty }

    /** SHINY ODDS' foe party and player ID: on a config the Poller marked by its ROM's hash ([NativeConfig.shinyBelow]),
     * never a hack on retail's RAM - CFRU's plaintext boxes would be scrambled by a re-encryption. */
    val knownShinyTarget: ShinyOdds.FoeTarget?
        get() = if (kind.isDsGame) dsShinyTarget
            else if (kind.isGen2) gbShinyTarget
            else (nativeCfg ?: unboundCfg.takeIf { kind == GameKind.UNBOUND })?.takeIf { it.shinyBelow > 0 && beMatch == null }
                ?.let { ShinyOdds.targetFor(it, fireRedFamily = fireRedEngine,
                    plaintext = romSha1 in ShinyOdds.PLAINTEXT_SHA1S || kitInUse?.let(com.pokedaisy.app.companion.kits.KitProof::plainMons) == true,
                    national = romSha1 in ShinyOdds.NATIONAL_SHA1S || runningHasep != null ||
                        kitInUse?.let(com.pokedaisy.app.companion.kits.KitProof::nationalSpecies) == true,
                    daycare = retailDaycare(it), gifts = retailRom) }

    /** Where a retail cart's SaveBlock1 keeps the daycare's Pokémon (SHINY ODDS' starters and gifts tell them from new
     * ones by it): the Western carts only, not a hack (several grew SaveBlock1) nor a Japanese cart (its own layout). */
    private fun retailDaycare(cfg: NativeConfig): Pair<Int, Int>? = when {
        !retailRom || romHeaderCode.length < 4 || romHeaderCode.endsWith("J") -> null
        kind == GameKind.FIRERED -> ShinyOdds.DAYCARE_FIRERED
        cfg.staticSaveBlocks -> ShinyOdds.DAYCARE_RUBY
        else -> ShinyOdds.DAYCARE_EMERALD
    }

    /** Gold / Silver / Crystal's SHINY ODDS ([ShinyOdds.GbRoller]): the English and German carts, by the config their hash
     * picked (the German ones keep English's RAM; the hacks keep RAM of their own). */
    private val gbShinyTarget: ShinyOdds.GbTarget?
        get() = when (gen2Cfg) {
            GEN2_CRYSTAL, in GEN2_CRYSTAL_EU -> ShinyOdds.GB_CRYSTAL
            GEN2_GOLD, GEN2_SILVER, in GEN2_GOLD_SILVER_EU -> ShinyOdds.GB_GOLD_SILVER
            else -> null
        }

    /** A DS cart's SHINY ODDS: one it was checked on ([ShinyOdds.DS_VERIFIED]), the retail engine only (not Origin HeartGold's,
     * Heartfelt Gold's, HG Reloaded's or Sacred Gold / Storm Silver's - hg-engine and Drayano's, under the US HeartGold / SoulSilver header -
     * nor Renegade Platinum / the Redux builds, whose shiny rules are their own), and Boundless Black 2's builds
     * [BoundlessBlack2.shinyOddsProven] names. */
    private val dsShinyTarget: ShinyOdds.DsTarget?
        get() {
            if (dsOrigin || dsHeartfelt || dsHgReloaded || dsSacredGold || dsRenegade || dsRedux || dsBlaze) return null
            // Boundless Black 2 (its own header, Black 2's battle setup) on the builds it was tried on; other carts by header.
            if (if (dsBoundless) !BoundlessBlack2.shinyOddsProven(BoundlessBlack2.build) else "$dsGameCode$dsRevision" !in ShinyOdds.DS_VERIFIED) return null
            // By the game's kind: the other generation's config can be left over from an earlier cart.
            return if (kind.isGen5) gen5Cfg?.battle?.let { ShinyOdds.DsTarget(gen5 = true, systemPtr = it.gameSystemPtr, battleOverlay = it.battleOverlay) }
                else gen4Cfg?.battle?.let { ShinyOdds.DsTarget(gen5 = false, systemPtr = it.fieldSystemPtr, battleTemplate = it.battleTemplate) }
        }

    /** The detected game's own USE / GIVE / TAKE tables when its config has them (Recharged Emerald), or null. */
    val knownFieldItems: FieldItemFns?
        get() = nativeCfg?.fieldItems

    /** A Game Boy game's battle party menu, for the POKéMON switch ([GbPartySwitch]): Yellow (every language) and the
     * Red / Blue and the Gen 2 games, each checked headless (a switch from PkMn / PKMN and the pick after a faint); null otherwise. */
    val gbPartySwitch: GbPartySwitch?
        get() = when {
            kind.isGen1 -> gen1Cfg?.let { c -> gbSwitchFor(c) { Gen1PartySwitch(c) } }
            kind.isGen2 -> gen2Cfg?.let { c -> gbSwitchFor(c) { Gen2PartySwitch(c) } }
            else -> null
        }

    // One switch reader per config, not one a sample.
    private var gbSwitch: Pair<Any, GbPartySwitch>? = null
    private fun gbSwitchFor(cfg: Any, make: () -> GbPartySwitch): GbPartySwitch =
        gbSwitch?.takeIf { it.first === cfg }?.second ?: make().also { gbSwitch = cfg to it }

    /** The open battle menu's cursor from the last fast sample, for a Gen 1 game ([readGen1BattleInput]); -1 otherwise. */
    @Volatile var battleMenuCursor = -1
        private set

    /** A DS double battle's target screen while it's up ([TargetScreen]): HeartGold / SoulSilver's, Platinum's, Origin
     * HeartGold's, and Black / White's and their sequels'; null otherwise. */
    fun sampleTargetScreen(reader: MemoryReader): TargetScreen? {
        if (kind.isGen5) return gen5Cfg?.battle?.let { b ->
            runCatching { readGen5TargetScreen(reader, b, NdsArt.names?.moveTargets ?: IntArray(0)) }.getOrNull()
        }
        if (kind != GameKind.HEARTGOLD && kind != GameKind.SOULSILVER && kind != GameKind.PLATINUM) return null
        val cfg = gen4Cfg ?: return null
        cfg.gen5Battle?.let { b ->
            val ranges = NdsArt.names?.moveRanges ?: IntArray(0)
            runCatching { readGen5TargetScreen(reader, b) { move, asking -> gen4TargetBoxes(ranges.getOrElse(move) { 0 }, asking) } }
                .getOrNull()?.let { return it }
        }
        return runCatching {
            if (originHeartGold && kind == GameKind.HEARTGOLD) cfg.managedBattle?.let { b ->
                readManagedTargetScreen(reader, b, OriginHeartGold.data?.moveTargets.orEmpty())
            }
            else cfg.battle?.takeIf { it.offBattleInput != 0 }?.let { b ->
                readGen4TargetScreen(reader, b, NdsArt.names?.moveRanges ?: IntArray(0))
            }
        }.getOrNull()
    }

    /** Whether a DS battle's panel takes a tap yet ([com.pokedaisy.app.NdsBattleTaps.takesTaps]): only Origin HeartGold's
     * engine reports its panels before they do. */
    fun dsPanelTakesTaps(reader: MemoryReader): Boolean {
        val b = gen4Cfg?.managedBattle?.takeIf { originHeartGold && kind == GameKind.HEARTGOLD } ?: return true
        return runCatching { managedPanelTakesTaps(reader, b) }.getOrDefault(true)
    }

    fun sampleBattleInputFast(reader: MemoryReader): Pair<Int, Int>? {
        // A DS game: HeartGold / SoulSilver's and Platinum's battle panels, Black / White's and their sequels' (their
        // states for BATTLE BUTTONS).
        if (kind.isDsGame) {
            if (gen5Cfg != null) return gen5Cfg?.battle?.let { b ->
                runCatching { 0 to readGen5BattleInput(reader, b) }.getOrNull()
            }
            // Origin HeartGold: its own battle engine (0 outside a battle: the manager pointer is cleared after one).
            gen4Cfg?.managedBattle?.takeIf { originHeartGold && kind == GameKind.HEARTGOLD }?.let { b ->
                return runCatching { 0 to readManagedBattleInput(reader, b) }.getOrNull()
            }
            // Platinum Reforged: Black 2's battle engine first, then the retail one it keeps for its link battles.
            gen4Cfg?.gen5Battle?.let { b ->
                runCatching { readGen5BattleInput(reader, b) }.getOrNull()?.takeIf { it != BATTLE_INPUT_NONE }?.let { return 0 to it }
            }
            return gen4Cfg?.battle?.takeIf { it.offBattleInput != 0 }?.let { b ->
                if (kind != GameKind.HEARTGOLD && kind != GameKind.SOULSILVER && kind != GameKind.PLATINUM) null
                else runCatching { 0 to readGen4BattleInput(reader, b) }.getOrNull()
            }
        }
        if (kind.isGen1) {
            val (state, cursor) = runCatching { readGen1BattleInput(reader, gen1Cfg ?: GEN1_YELLOW) }.getOrNull() ?: return null
            battleMenuCursor = cursor
            return 0 to state
        }
        if (kind.isGen2) {
            val (state, cursor) = runCatching { readGen2BattleInput(reader, gen2Cfg ?: GEN2_CRYSTAL) }.getOrNull() ?: return null
            battleMenuCursor = cursor
            return 0 to state
        }
        // Unbound's `kind` is decided directly in detect() without ever
        // populating nativeCfg (see the GameKind.UNBOUND branch there) -
        // sample() has its own matching special case for the same reason.
        if (kind == GameKind.UNBOUND) return readNativeBattleInputFast(reader, NATIVE_UNBOUND)
        return nativeCfg?.let { readNativeBattleInputFast(reader, it) }
    }

    companion object {
        // Pokémon Unbound v2.1.1.1 - the only version this project's Unbound
        // support (native-RAM addresses, gen3mon decode, icon fetch, etc.) has
        // ever been built or verified against. A different Unbound version
        // would need re-verifying the same way, same as any other hack.
        //
        // Equals a plain `shasum` on the file (b4776b82a4c7915d0fadeaa27e01
        // 3523f99dfd94, also what CLAUDE.md's project notes pin) now that
        // sha1HexChunked masks the RTC/GPIO hole (see its own comment) -
        // wasn't always true, see git history if this needs re-deriving on an
        // older checkout.
        /** The other retail games, read natively: LeafGreen, Ruby, Sapphire, the other languages. */
        val OTHER_RETAIL_CODES = setOf("BPGE", "AXVE", "AXPE") + EMERALD_LOCALIZED_CODES +
            RETAIL_PORTS.keys.map { it.dropLast(1) }

        /** The config for [code] at header revision [rev], or null if that revision isn't mapped. */
        fun otherRetailConfig(code: String, rev: Int): NativeConfig? = RETAIL_PORTS["$code$rev"]?.invoke() ?: when (code) {
            "BPGE" -> when (rev) { 0 -> NATIVE_LEAFGREEN_REV0; 1 -> NATIVE_LEAFGREEN_REV1; else -> null }
            // Revs 1 and 2 share every address (both built from pokeruby); rev 0 wasn't checked.
            "AXVE" -> if (rev == 1 || rev == 2) NATIVE_RUBY else null
            "AXPE" -> if (rev == 1 || rev == 2) NATIVE_SAPPHIRE else null
            // Each European Emerald had one release (rev 0).
            "BPES" -> if (rev == 0) NATIVE_EMERALD_ES else null
            "BPED" -> if (rev == 0) NATIVE_EMERALD_DE else null
            "BPEF" -> if (rev == 0) NATIVE_EMERALD_FR else null
            "BPEI" -> if (rev == 0) NATIVE_EMERALD_IT else null
            "BPEJ" -> if (rev == 0) NATIVE_EMERALD_JA else null
            else -> null
        }

        fun gameLabel(code: String) = when (code) {
            "BPGE" -> "LeafGreen"
            "AXVE" -> "Ruby"
            "AXPE" -> "Sapphire"
            "BPES", "BPED", "BPEF", "BPEI", "BPEJ" -> "Emerald (${code.last()})"
            else -> RETAIL_PORT_CODE_TITLES[code] ?: code
        }

        const val UNBOUND_V2_1_1_1_SHA1 = "b4776b82a4c7915d0fadeaa27e013523f99dfd94"
        // Its French fan translation (the same release's code and RAM, French text) - host-side
        // masked hash (GPIO bytes zero, so a plain `shasum`).
        const val UNBOUND_V2_1_1_1_FR_SHA1 = "0ce2a880aa097f1dce4e1db8ee513d0e82d15859"
        // Its Italian fan translation (giacomo-spadoni/pokemon-unbound-ita, patch v7): the same, Italian text.
        const val UNBOUND_V2_1_1_1_IT_SHA1 = "8114e0f81eb3581f699c74a5891c7b75a130269d"
        // Its Spanish fan translation v1.25, the "No ZA" build (text in place; the other build moved its data tables).
        const val UNBOUND_V2_1_1_1_ES_SHA1 = "e7573638cd25aa455b933090775de42338a0dcd7"
        // Its German fan translation ("2.1.1.1 DE Port"), v2.1.3 and v2.0.0: text in place too, four names apart.
        const val UNBOUND_V2_1_1_1_DE_SHA1 = "945c6532be1a1bc066b09f37055d8e112c2d685d"
        const val UNBOUND_V2_1_1_1_DE_V2_0_0_SHA1 = "8f47e43555917e33823d3f69efb1b765f9db0896"
        // Its other v1.25 build, with Legends Z-A's Mega Evolutions: the No ZA build's RAM, its species / items tables moved.
        const val UNBOUND_V2_1_1_1_ES_ZA_SHA1 = "4f9d1c691828f62c227f9678eed92fe9d2c82905"
        // English v2.1.1.1 with Alphapenguin42's unofficial ZA Megas patch v1.2: English's RAM, the ZA builds' tables.
        const val UNBOUND_V2_1_1_1_ZA_SHA1 = "5a4354488753896608125d4dbdaa33451b1fbeb7"
        // Pokémon Gaia v3.2 - see NATIVE_GAIA_V3_2 in NativeReader.kt for the
        // verification this address reuse is based on.
        const val GAIA_V3_2_SHA1 = "d5b1e77975fcda831e0e9a7b527906bf3f40ecd0"
        // Pokémon Radical Red v4.1 - equals a plain `shasum` on the file now
        // that sha1HexChunked masks the RTC/GPIO hole (see its own comment) -
        // this hack maps a real-time-clock feature into the classic
        // 0x080000C4-C9 GPIO hole a few official carts and several modern
        // hacks use, and reading through it unmasked returns live,
        // NOT-necessarily-stable-across-a-session hardware state instead of
        // static ROM data (confirmed 2026-09-22 via Heart and Soul: matched a
        // file hash on a truly fresh boot, came out completely different
        // after resuming a session with real elapsed play time).
        const val RADICAL_RED_V4_1_SHA1 = "964f951a0fdaf209e4ea1344883ef0d557bb3a80"
        // Pokemon Odyssey (English) v4.1.1 - confirmed live on-device 2026-09-22.
        const val ODYSSEY_V4_1_1_SHA1 = "8745ddbdbfadf6abaf66de4e9055923b62eb4668"
        // Emerald-based (BPEE) hacks - confirmed live on-device 2026-09-22 via
        // the full-hash debug log in the BPEE `else` branch above.
        const val HEART_AND_SOUL_V2_0_6_SHA1 = "79ee6df0869c1773c8c6a5f764afc1f8d833d8bb"
        const val HEART_AND_SOUL_DE_SHA1 = "7c7aeb5a0773a0aae674202ee3c86a65606873ee"
        const val LAZARUS_V2_0_SHA1 = "7dcdc7e280bc4631487e13dd37e6e0cea04adea6"
        const val ROWE_V2_1_9_1_SHA1 = "81bd0f4bfa1c04ab2c6faab1bddd10e8a390ea77"
        // Emerald Rogue v2.2.1-EX - confirmed live on-device 2026-09-22; equals
        // a plain `shasum` on the file (7600af1fe08444c850c3c1227fd7dfd81336ae8e).
        const val EMERALD_ROGUE_V2_2_1_EX_SHA1 = "7600af1fe08444c850c3c1227fd7dfd81336ae8e"
        // Emerald Rogue v2.2.1-Vanilla ("v2.2.1a" in game): the non-expansion build, retail Emerald's ids (NATIVE_EMERALD_ROGUE_VANILLA).
        const val EMERALD_ROGUE_V2_2_1_Vanilla_SHA1 = "95a91a0863ed43dd17d6f4a99f70d592725dd6cc"
        // Pokemon Amethyst v1.3.0 - a BPRE (FireRed-based) hack, unlike the
        // other two above - confirmed live on-device 2026-09-22; equals a
        // plain `shasum` on the file (00e70c0384a5f1698588034201fd5b849d3542e2).
        const val AMETHYST_V1_3_0_SHA1 = "00e70c0384a5f1698588034201fd5b849d3542e2"
        // Pokemon Amethyst v1.4.1 - host-side masked hash (GPIO bytes zero, so a plain `shasum`).
        const val AMETHYST_V1_4_1_SHA1 = "91291aade04b4b111cd03ae7b6e2ff460e1edd8a"
        // v1.4.3 (its UPS over FireRed 1.0): NATIVE_AMETHYST_V1_4_3, v1.4.1's names (amethystV141).
        const val AMETHYST_V1_4_3_SHA1 = "b43db8fec159324f8eef63d779a19d618d30d3c1"
        // Retail FireRed rev 0 / rev 1 and Emerald (USA, Europe): pret's sha1s, which equal the
        // masked hash (their GPIO bytes are zero).
        val RETAIL_SHA1S = setOf(
            "41cb23d8dccc8ebd7c649cd8fbb58eeace6e2fdc",
            "dd5945db9b930750cb39d00c84da8571feebf417",
            "f3ae088181bf583e55daf962a92bb46f4f1d07b7",
        )
        // Emerald Seaglass v3.0 - GPIO-hole-masked hash computed host-side from
        // the file (its 0x080000C4-C9 bytes are zero, so it also equals a plain
        // `shasum`). NOT yet confirmed via the on-device live-bus log.
        const val EMERALD_SEAGLASS_V3_0_SHA1 = "b9f4d332d30fc88c379f9e037f9eae3b2755ead4"
        // Pokemon Celia's Stupid Romhack v1.1.4 - same host-side masked hash as
        // Seaglass (GPIO bytes are zero, so it equals a plain `shasum`).
        const val CELIA_V1_1_4_SHA1 = "3cbd5a2e72ce60cfae1e0c28d83e01f855c51537"
        // Pokemon Too Many Types 2 v1.5.2 - host-side masked hash (GPIO bytes zero).
        const val TMT2_V1_5_2_SHA1 = "3fa8e61ec1727cc51540c54677623f736a446e1b"
        // Pokémon SoulGold v1.1.4 (BPEE, 32 MB) - host-side masked hash (GPIO bytes zero).
        const val SOULGOLD_V1_1_4_SHA1 = "ea5d369cc8a31cbf1cfacb7c9470ea670f08957b"
        // Pokémon SoulGold v1.2 - host-side masked hash (GPIO bytes zero).
        const val SOULGOLD_V1_2_SHA1 = "805d880ee229fb6dc3ce03d7b03baf48f0d759d0"
        // A second build released as SoulGold v1.2 (its title screen says v1.2 too) - masked hash
        // (GPIO bytes zero).
        const val SOULGOLD_V1_2B_SHA1 = "5d6a036260fdbde96f85b5c1b92d0256d3aebafb"
        const val SOULGOLD_V1_2_DE_ALPHA1_SHA1 = "cf1ef78123c43a5bcdf1ac9dc608ec75b347a69e"
        // A third build released as SoulGold v1.2 ("v1.2" on its title screen too) - masked hash
        // (GPIO bytes zero).
        const val SOULGOLD_V1_2C_SHA1 = "2be7c99aa473308debe1d03ff2015bab7d9addb5"
        // Pokémon SoulGold v1.2.1 ("Soulgold" in its header) and a second build of it, 2 bytes of item data
        // apart - masked hashes (GPIO bytes zero).
        const val SOULGOLD_V1_2_1_SHA1 = "32988f918ca09923466ae3bc5bbfe5f2a771c728"
        const val SOULGOLD_V1_2_1B_SHA1 = "dacb6e40e7f572ddefd2dfa10e99c0da6835b062"
        // Pokémon RiverTeal, its 2026-12-07 build (BPEE, 32 MB; the game names no version, only that date) - its GPIO
        // bytes are zero, so the masked hash is the file's.
        const val RIVERTEAL_2026_12_07_UNVERSIONED_SHA1 = "2a15013b8f8729a903f3b467d6fbee5657a53870"
        // Pokémon Emerald Kaizo v2.0 (BPEE, 16 MB) - its GPIO bytes are zero, so the masked hash is the file's.
        const val EMERALD_KAIZO_V2_0_SHA1 = "a7c4e34fafb53f2d5283eb6d43dad285c0dd40a8"
        // MWisBest's "32-bit RTC + Timer RNG Fix" v1.0 of retail Emerald (USA, Europe), 16 MB: retail byte for byte but 76
        // bytes (AgbMain calls a new routine, one callback pointer, the routine itself in retail's zero space at 0x089C0D00:
        // the RNG seeded from a timer and the RTC). Retail's RAM, code and tables, so it's read as retail Emerald.
        const val EMERALD_MWISBEST_V1_0_SHA1 = "bfe52fb1b279792bc02aa5ebb7e162cb91435f4f"
        // Its CRC32 and retail Emerald's: EXPAND / the field reads look it up by retail's ([retailTablesCrc]).
        private const val EMERALD_MWISBEST_V1_0_CRC = 0x67c39b5a
        private const val EMERALD_RETAIL_CRC = 0x1f1c08fb

        // Royal Sapphire v1.7's CRC32 and retail Sapphire rev 1's. The hack edits retail in place and leaves every
        // table WIDE's row names untouched (gMapGroups and the four object / palette tables are byte for byte
        // retail's), so EXPAND and the field reads look it up by retail's row ([retailTablesCrc]). Checked headless
        // with `wideon 22 bafedae5` + `widecheck`: a walk round Slateport City with BG0 off is exact on 1,677 of
        // 1,723 map frames, and the 46 that miss are one door's opening animation - the leftover
        // docs/DEVELOPMENT.md's sweep already records for retail. A scripted wild battle (`layers 0x18`) is exact on
        // all 900 frames, and 600 standing still on all 600.
        private const val ROYAL_SAPPHIRE_V1_7_CRC = 0xfde50ad2.toInt()
        private const val SAPPHIRE_REV1_RETAIL_CRC = 0xbafedae5.toInt()

        // Light Platinum+'s CRC32 and retail Ruby rev 0's: every ROM table WIDE's row names (gMapGroups, the object
        // graphics / palette tables) is still at rev 0's address, its maps and art rewritten in place. Checked headless
        // with `wideon 22 f0815ee7` + `widecheck`: a walk round one of its towns with BG0 off is exact on 757 of 758 map
        // frames (the first after `wideon`), and a scripted wild battle (`layers 0x18`) on all 807 battle frames.
        private const val LIGHT_PLATINUM_PLUS_CRC = 0x6f3d0145
        // The second Light Platinum+ build: the same tables at the same addresses, its maps edited in place too.
        private const val LIGHT_PLATINUM_PLUS_B_CRC = 0x4499ae2f
        // The game without the "+" patch: the same again.
        private const val LIGHT_PLATINUM_CRC = 0x3dc1f0a8
        private const val RUBY_REV0_RETAIL_CRC = 0xf0815ee7.toInt()

        /** Retail's CRC32 for a ROM that is retail with a patch leaving its code, RAM, maps and sprites alone
         * ([EMERALD_MWISBEST_V1_0_SHA1], [ROYAL_SAPPHIRE_V1_7_SHA1], [LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1]), else null - for
         * [com.pokedaisy.app.WideScreen.tablesCrc]. */
        fun retailTablesCrc(crc: Int): Int? = when (crc) {
            EMERALD_MWISBEST_V1_0_CRC -> EMERALD_RETAIL_CRC
            ROYAL_SAPPHIRE_V1_7_CRC -> SAPPHIRE_REV1_RETAIL_CRC
            LIGHT_PLATINUM_PLUS_CRC, LIGHT_PLATINUM_PLUS_B_CRC, LIGHT_PLATINUM_CRC -> RUBY_REV0_RETAIL_CRC
            else -> null
        }
        // Pokémon Emerald Legacy v1.1.4 (BPEE, 16 MB) - its source at tag V1.1.4 built with agbcc is this file byte for byte.
        const val EMERALD_LEGACY_V1_1_4_SHA1 = "cbd71af65ee3dcd53280a6a12014bfb11e8f626a"
        // Pokémon Glazed 9.2.0 (BPEE, 32 MB) - host-side masked hash (GPIO bytes zero).
        const val GLAZED_V9_2_0_SHA1 = "e10105d8544469c6a11ca2cf510289981df3c3b0"
        // Pokémon Emerald Imperium v1.3.1 (BPEE, 32 MB) - host-side masked hash (GPIO bytes zero).
        const val IMPERIUM_V1_3_1_SHA1 = "1d20091c4d936f5eb122db8780554dd0829ffb63"
        // Pokémon Quetzal English Alpha 9 v0 (BPEE, 32 MB) - host-side masked hash (GPIO bytes zero).
        const val QUETZAL_V9_0_ALPHA_SHA1 = "d0658315da1e8827f66f15c3d3a000fe747e163e"
        // Pokémon Quetzal Spanish Alpha 9 v0 (BPEE, 32 MB) - host-side masked hash (GPIO bytes zero).
        const val QUETZAL_V9_0_ALPHA_ES_SHA1 = "fe346b5b0eb022e3a103f81e7dcefba6f1dc542f"
        // Pokémon Quetzal English / Spanish Alpha 9 v1 (BPEE, 32 MB): plain `shasum`s (their GPIO bytes are zero).
        const val QUETZAL_V9_1_ALPHA_SHA1 = "c108cec750a35775084c0806cc704d8abd1994e7"
        const val QUETZAL_V9_1_ALPHA_ES_SHA1 = "ff008b70b6f2b330da9ffa8a405fc951a9e54147"
        const val QUETZAL_V9_1_ALPHA_DE_V017_SHA1 = "64c03f28f3d00390435343c830f2af7a1a216425"
        // Pokémon Quetzal Alpha 0.8.4, English / Spanish, and the Moemon Hotfix builds of both (BPEE, 32 MB) - host-side
        // masked hashes (GPIO bytes zero, so a plain `shasum`).
        const val QUETZAL_V0_8_4_ALPHA_SHA1 = "6806c7146aff457a4be85ef2030e9ddcdb17b665"
        const val QUETZAL_V0_8_4_ALPHA_ES_SHA1 = "b6542c7dbb40cf6ea96714a7a0e30cb468102861"
        const val MOEMON_QUETZAL_V0_8_4_ALPHA_Hotfix_SHA1 = "f1035f615c13c46394a18fa99181c24c3cd15e12"
        const val MOEMON_QUETZAL_V0_8_4_ALPHA_ES_Hotfix_SHA1 = "ae5d88bb823a8f9d0d07e8784da2376ff7c1ae43"
        // Pokémon Orange Islands (BPRE rev 0, 16 MB - the size of retail, so checked by hash before
        // the retail check): Beta 5.7, and a build with no version on it that differs from it
        // in 80 bytes of map text and data (a typo Beta 5.7 doesn't have - likely an earlier beta).
        // Both host-side masked hashes (GPIO bytes zero).
        const val ORANGE_ISLANDS_V5_7_BETA_SHA1 = "d2e3800e69e44c9649c3d9a15dc1cd12c1d90501"
        const val ORANGE_ISLANDS_UNVERSIONED_SHA1 = "8bac897de515f88e6ce92d0712ce2c018a394b37"
        // Pokémon Ultra Violet v1.22 (16 MB, FireRed rev 0 code under the game code PUVV) - host-side
        // masked hash (GPIO bytes zero, so a plain `shasum`).
        const val ULTRA_VIOLET_V1_22_SHA1 = "3b6c51d8fb6b513bdd01b7bda3ed8965bc985d58"
        const val ULTRA_VIOLET_CODE = "PUVV"
        // Pokémon Sword and Shield Ultimate Plus v1.2.1.2 (BPRE, 32 MB, CFRU) - host-side masked hash
        // (GPIO bytes zero).
        const val SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_SHA1 = "afe4c8e0f9c7186860fcea5f25d8318f5d7929b9"
        // Its three patched releases: the same tables and RAM (the Casual patch changes some item prices and
        // trainers, the Performance patch some code), so the same config. Masked hashes (GPIO bytes zero).
        const val SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_SHA1 = "daa2f89934d2c0447d5271dabeba86bfba04e1fd"
        const val SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_PERFORMANCE_SHA1 = "4858cc3d7b335bb5eed553861d7a4a17bad9ce2c"
        const val SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_PERFORMANCE_SHA1 = "932323d1fa3732d8673d1319fa86ed4df41087b9"
        // Pokémon GS Chronicles v2.7.6 (BPRE, 32 MB, CFRU; Ruki Studios) - host-side masked hash (GPIO bytes zero).
        const val GS_CHRONICLES_V2_7_6_SHA1 = "25f8840ecb58e584edf18ffde35f845e94f3f17c"

        // Pokémon FireRed Rocket Edition (BPRE rev 0, 16 MB; no version on it) - host-side masked hash (GPIO bytes zero).
        const val FIRERED_ROCKET_EDITION_UNVERSIONED_SHA1 = "033d05374ae34eb84fae62c693ca8f3da23dd1bd"
        // Pokémon Ash Gray v4.5.3 and its Fork Bug Fix v1.0 build (BPRE rev 0, 16 MB, the same tables) -
        // host-side masked hashes (GPIO bytes zero).
        const val ASH_GRAY_V4_5_3_SHA1 = "1ee1557db1e4c2e0e94c6306efcc40506bc40cc9"
        const val ASH_GRAY_FORK_BUG_FIX_V1_0_SHA1 = "92ed82145c013069472153391c7aab1cfbf37b75"

        // Pokémon Elite Redux 2.65.3b, 2.65.4.1b and 2.65.5.2b (BPEE, 32 MB; a pokeemerald rebuild of its own) - host-side masked
        // hashes (GPIO bytes zero, so a plain `shasum`). Each its own build: RAM and ROM tables moved between them.
        const val ELITE_REDUX_V2_65_3B_SHA1 = "5b38a681b6924ef3e0bb9f6cfbf22426c4c4e523"
        const val ELITE_REDUX_V2_65_4_1B_SHA1 = "2f3e17e55c6afe23da97ec0f96a067eeb142ad15"
        const val ELITE_REDUX_V2_65_5_2B_SHA1 = "2528d43021b28e71a11736cfbf2ae683100ffbc9"
        // Pokémon Team Rocket Edition: Dragonsden Version 1.5 (its START menu says so; BPEE, 32 MB; DragonsdenTV's own build)
        // - host-side masked hash (GPIO bytes zero, so a plain `shasum`).
        const val TEAM_ROCKET_DRAGONSDEN_V1_5_SHA1 = "40780347d0b4df6bf491eaf12603e5422caee677"
        // Pokémon Team Rocket Edition 2026 - Dragonsden, Spanish (its START menu says v3.0.9; BPEE, 32 MB, an expansion
        // 1.14.4 rebuild) - host-side masked hash (GPIO bytes zero, so a plain `shasum`).
        const val TEAM_ROCKET_2026_V3_0_9_ES_SHA1 = "0d8bdaeeca0856175037a75679c1a2b73ad2b68a"
        /** v3.1: v3.0.9's RAM and tables, its ROM moved (NATIVE_TEAM_ROCKET_V3_1). */
        const val TEAM_ROCKET_2026_V3_1_ES_SHA1 = "32d9e438ab791a0477fffe9f1cca750cab5a4a80"
        // Pokémon Wishes of Tomorrow v1.2.6 (FlatFoot Labs; BPEE, 32 MB, pokeemerald-expansion 1.15.3) - host-side masked
        // hash (GPIO bytes zero, so a plain `shasum`).
        const val CRESTFALL_V2_0_0_SHA1 = "42ea70a45ab67dd4c4ed5629eff7f13404b7650d"
        const val CRESTFALL_V2_1_0_SHA1 = "75f4ba9cc8c1a8afd3dceaaa0b20c2984fec7e18"
        const val MERCURY_DE_B28_SHA1 = "f86c0228dd40a8408b5fb98f14dbd8db1cbc4007"
        const val PETALBURG_DYNASTY_V1_11_1_SHA1 = "9c0100b78a76b1e71a14571239ff369cd8a6aeea"
        // v1.9.1: the same engine built earlier, its RAM and ROM a step from 1.11.1's (gamedata/gen3/hacks/petalburg_dynasty.toml).
        const val PETALBURG_DYNASTY_V1_9_1_SHA1 = "0d2e71cb8302567d4bade87ffe4e75b67daedbbd"

        const val WISHES_OF_TOMORROW_V1_2_6_SHA1 = "60182b934d2e8eb3eef226a9bbc25e5df6becd4f"
        /** 1.3.2 and 1.3.0: 1.2.6 rebuilt (more species, moves and items), their RAM shared, their ROM moved
         * (NATIVE_WISHES_V1_3_2 / _V1_3_0, the *WishesV13.kt tables: [wishesV13]). */
        const val WISHES_OF_TOMORROW_V1_3_2_SHA1 = "4a0eb6afb076aad32deadf8531da8dc8d2929cbf"
        const val WISHES_OF_TOMORROW_V1_3_0_SHA1 = "0fb19d1d9ed68b550a4c1f562eaf0977d1007dbc"
        // Pokémon Heart and Soul Legends, its M9.16 build (pokeemerald-expansion 1.15.2, BPEE 32 MB; "M" builds aren't
        // plain version numbers, so the site shows none).
        const val HNS_LEGENDS_M9_16_UNVERSIONED_SHA1 = "18624b59e398eb1406d236150bfac2c685e84c45"
        const val HNS_LEGENDS_M8_1B_SHA1 = "6dae8b08bc7b50f294a6e5823bf7d01f636e3354"
        const val HNS_LEGENDS_M9_17F_SHA1 = "60eeefa2f55c689b5004b95ee8959279ee78f183"

        // Pokémon Ceruleum v1.1.1 (selenol; the PokeCommunity thread's xdelta over Emerald): pokeemerald-expansion 1.13.2, 32 MB.
        const val CERULEUM_V1_1_1_SHA1 = "2b0b608666cc2d553ce08d88fa76dce1fa577e51"
        // Its other v1.1.1 build (the same code, its data 0x30 lower): NATIVE_CERULEUM_ALT.
        const val CERULEUM_V1_1_1_ALT_SHA1 = "1e27af00f8969375428a4393faccc87eebb93dca"

        // Pokémon RecordKeepers v1.2.1 (Eventide Devs; the Hackdex patch over Emerald): a roguelike on pokeemerald-expansion, 32 MB.
        const val RECORDKEEPERS_V1_2_1_SHA1 = "8df1c9720842c668448d5ad880e9c48bb29d7200"
        // Pokémon Dreamstone Mysteries (BPEE, 32 MB; dsmyst; the game shows no version: its title, START menu and save screen
        // have none) - host-side masked hash (GPIO bytes zero, so a plain `shasum`).
        const val DREAMSTONE_MYSTERIES_UNVERSIONED_SHA1 = "20e91aecb3243eea7cd610659846f37062f5d709"
        // Pokémon Emerald Ex v1.0.5: pokeemerald-expansion 1.8.2, BPEE, 32 MB (gamedata/gen3/hacks/emerald_ex.toml).
        const val EMERALD_EX_V1_0_5_SHA1 = "aa5e1310d0f0cb192549f61b5b5b43afbd99971f"
        // Pokémon Ghost Grey v1.0.1, v1.0.2 and v1.0.4 (BPRE rev 0, 32 MB; JoeyZeed) - host-side masked hashes (GPIO
        // bytes zero, so a plain `shasum`).
        const val GHOST_GREY_V1_0_1_SHA1 = "20dfaea1d5317cf95fe0b493208edce7d50b865f"
        const val GHOST_GREY_V1_0_2_SHA1 = "74337272566a74625d6dedefe47d2d153eb48ec1"
        const val GHOST_GREY_V1_0_4_SHA1 = "0dafc0116b74406a2df491e26ccb40dd362fb0b7"
        // Pokémon Let's Go Pikachu / Eevee (BPRE rev 0, 32 MB; Kevin Pokefan, English translation, no version in the game),
        // each with a "Translation Only" build - host-side masked hashes (GPIO bytes zero, so a plain `shasum`).
        const val LETS_GO_PIKACHU_UNVERSIONED_SHA1 = "62bb900925118796fb963b7df92d02cb548c404e"
        const val LETS_GO_PIKACHU_TRANSLATION_ONLY_UNVERSIONED_SHA1 = "11f6ee3890a0aaeb95903471ec73413c846e86fc"
        const val LETS_GO_EEVEE_UNVERSIONED_SHA1 = "4a41d539cbf6108cfe3344db5ba997fc5660d77d"
        const val LETS_GO_EEVEE_TRANSLATION_ONLY_UNVERSIONED_SHA1 = "5b6146adec1a30f88c565e8f555ab7a578825598"

        // Pokémon Royal Sapphire v1.7: retail Sapphire rev 1 edited in place, padded out to 32 MB, under retail's
        // own header (AXPE rev 1). The first Ruby / Sapphire hack, so it comes in through OTHER_RETAIL_CODES rather
        // than the BPRE / BPEE hash checks (gamedata/gen3/hacks/royal_sapphire.toml).
        const val ROYAL_SAPPHIRE_V1_7_SHA1 = "c4e74c4adbf161bc1f8584298f0030fe5fa81f1d"
        // Pokémon Light Platinum+: retail Ruby rev 0 edited in place at retail's 16 MB, under retail's own header (AXVE
        // rev 0); it holds zeros at 0xC4-0xC9 like retail, so the bus hash is the file's (gamedata/gen3/hacks/light_platinum.toml).
        const val LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1 = "06efa7979977e0020f38787b62077d1e4e2a7cfc"
        // Its second build (a later release of the "+" patch, no version in the game): the first's code, RAM and ROM
        // tables, its own places and map boxes (NATIVE_LIGHT_PLATINUM_B).
        const val LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1 = "a4dc4641d54b41bda3a89b6180a3d2cb86b3f24e"
        // The game itself, without the "+" patch: the same RAM, its own wild table, places and map (NATIVE_LIGHT_PLATINUM_ORIGINAL).
        const val LIGHT_PLATINUM_UNVERSIONED_SHA1 = "ff84d28fd4facb4f137d5ab96864bbd6e238cbe2"

        /** The config of a Ruby / Sapphire hack edited in place that runs on retail's RAM (Royal Sapphire), or null.
         * Its ROM is bigger than retail's, so [detect] and [RomSupportClassifier] ask this before turning a
         * [OTHER_RETAIL_CODES] ROM away for its size.
         *
         * One hash each: mGBA gives an AXPE cart an RTC, whose GPIO registers read as zero at 0xC4-0xC9 in place of
         * the cart's bytes, but retail Sapphire and Royal Sapphire both already hold zeros there, so the Poller's
         * hash of the bus is the file's (checked). A hack that doesn't would need its RTC hash too, as PMD Red does
         * ([PmdReader.SHA1_RTC]). */
        fun rubySapphireHackConfig(hash: String?): NativeConfig? = when (hash) {
            ROYAL_SAPPHIRE_V1_7_SHA1 -> NATIVE_ROYAL_SAPPHIRE
            LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1 -> NATIVE_LIGHT_PLATINUM
            LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1 -> NATIVE_LIGHT_PLATINUM_B
            LIGHT_PLATINUM_UNVERSIONED_SHA1 -> NATIVE_LIGHT_PLATINUM_ORIGINAL
            else -> null
        }

        /** The config of a FireRed 1.0 hack edited in place that runs as FireRed (Rocket Edition, Ash Gray, Ghost Grey,
         * Let's Go Pikachu / Eevee), or null. */
        fun fireRedHackConfig(hash: String?): NativeConfig? = when (hash) {
            FIRERED_ROCKET_EDITION_UNVERSIONED_SHA1 -> NATIVE_ROCKET_EDITION
            ASH_GRAY_V4_5_3_SHA1, ASH_GRAY_FORK_BUG_FIX_V1_0_SHA1 -> NATIVE_ASH_GRAY
            GHOST_GREY_V1_0_2_SHA1, GHOST_GREY_V1_0_4_SHA1 -> NATIVE_GHOST_GREY
            GHOST_GREY_V1_0_1_SHA1 -> NATIVE_GHOST_GREY_V1_0_1
            LETS_GO_PIKACHU_UNVERSIONED_SHA1, LETS_GO_PIKACHU_TRANSLATION_ONLY_UNVERSIONED_SHA1 -> NATIVE_LETS_GO_PIKACHU
            LETS_GO_EEVEE_UNVERSIONED_SHA1, LETS_GO_EEVEE_TRANSLATION_ONLY_UNVERSIONED_SHA1 -> NATIVE_LETS_GO_EEVEE
            ELYSIUM_V2_5_0_A_SHA1 -> NATIVE_ELYSIUM_A
            ELYSIUM_V2_5_0_B_SHA1 -> NATIVE_ELYSIUM_B
            PHOENIX_RED_V2_0_SHA1 -> NATIVE_PHOENIX_RED
            CRYSTAL_ADVANCE_REDUX_22_11_25_UNVERSIONED_SHA1 -> NATIVE_CRYSTAL_ADVANCE_REDUX
            // A rebuild, not an edit, but FireRed's names and rules: its own addresses, FireRed's text.
            FRLG_PLUS_V1_5_1_SHA1 -> NATIVE_FRLG_PLUS
            // Another, in three languages: its own addresses, FireRed's text.
            AZUL_AGUA_V1_4_BETA_SHA1 -> NATIVE_AZUL_AGUA
            // Another rebuild (pokefireredlegacy, agbcc): its own addresses and SaveBlock1, its own moves (fireRedHack).
            FIRERED_REIGNITED_V2_19_5_SHA1 -> NATIVE_FIRERED_REIGNITED
            else -> null
        }

        // Pokémon Rhythm v1.4.0 (Hackdex's xdelta over FireRed 1.0): Vedeo on CFRU, 32 MB.
        const val RHYTHM_V1_4_0_SHA1 = "b0d6b91356ee4d4c8f8c70020fe0352c391a12e2"
        // v1.6.0: v1.4.0's RAM and most tables (NATIVE_RHYTHM_V1_6_0, rhythmV160).
        const val RHYTHM_V1_6_0_SHA1 = "6df2b5dcf6bcea936c643929146b336246c4a210"
        // v1.7.1: v1.6.0's RAM and tables but two new items, four renamed map sections and its own quest lists
        // (NATIVE_RHYTHM_V1_7_1, rhythmV171).
        const val RHYTHM_V1_7_1_SHA1 = "34d5478fd6d91e3081b7d46bfbbb7b68f47a10a0"

        // Pokémon Generation 3 Evolved (the author's BPS over FireRed 1.0): pokeemerald-expansion 1.16.3's FireRed build, 32 MB.
        // v1.0.17 is the same RAM, its ROM tables a little lower (NATIVE_GEN3_EVOLVED_V1_0_17).
        const val GEN3_EVOLVED_V1_0_0_SHA1 = "07f9c0735b2e26778f4844daad29743fdd64dc45"
        const val GEN3_EVOLVED_V1_0_22_SHA1 = "558de0902cc92f67d10f0524724a46a37afbe003"
        const val GEN3_EVOLVED_V1_0_17_SHA1 = "35dd71e1831e39ca6ac5ec1f76a49eaab9812095"
        const val GEN3_EVOLVED_V1_0_26_SHA1 = "26d9feea3e8dde937a6f43ebb24758e515be8a61"
        // v1.1.6: rebuilt, its RAM and ROM tables moved, v1.0.22's tables but a few items and moves (NATIVE_GEN3_EVOLVED_V1_1_6, gen3EvolvedV1_1_6).
        const val GEN3_EVOLVED_V1_1_6_SHA1 = "118206eed741488cc99833be235dd5fdc51a9b3d"
        // v1.1.7: rebuilt again, its RAM and ROM tables moved, v1.1.6's tables (NATIVE_GEN3_EVOLVED_V1_1_7, gen3EvolvedV1_1_6).
        const val GEN3_EVOLVED_V1_1_7_SHA1 = "3ea196b323a062dc61d9ae6880110299b20596c0"

        // Pokémon Journey v1.0.3 (Strey; the author's patch over FireRed 1.0): pokeemerald-expansion 1.17.2's FireRed build, 32 MB.
        const val JOURNEY_V1_0_3_SHA1 = "ad473f849b952efe224a8b968e523b49a8afad65"
        // v1.0.4: 1.0.3 rebuilt, every address moved (gamedata/gen3/hacks/journey.toml).
        const val JOURNEY_V1_0_4_SHA1 = "9367bb24f02149fa6107fc3dab5b78763a001ffd"
        // Pokémon Homestead v1.0.1: pokeemerald-expansion 1.16.3, 32 MB BPEE.
        const val HOMESTEAD_V1_0_1_SHA1 = "3d2693078b404c5e73468f38b80224d33b244c7c"
        // Pokémon Super Emerald v1.8 (the author's BPS over Emerald): pokeemerald-expansion 1.18.0, 32 MB BPEE.
        const val SUPER_EMERALD_V1_8_SHA1 = "9c0715a0958de697bcb12a052bc6adb244fccf39"
        // Pokémon RougeRogue v1.0.2 (DigiThorn; the xdelta over Emerald): pokeemerald-expansion 1.16.4, 32 MB BPEE.
        const val ROUGEROGUE_V1_0_2_SHA1 = "1b9d105a039b942d99a9ee0012d830f6fd425b89"
        // Pokémon Light and Shadow v2.0.4: pokeemerald-expansion 1.15.2, 32 MB BPEE (a plain shasum).
        const val LIGHT_AND_SHADOW_V2_0_4_SHA1 = "369aca7dca71596f8e6e9098c3c6e4faed86f329"
        // Pokémon Fire of Sky v1.0.3: pokeemerald-expansion 1.13.4, 32 MB BPEE (a plain shasum).
        const val FIRE_OF_SKY_V1_0_3_SHA1 = "b9a94b4d07b149ec3227ce763d15e83445241bd6"
        // Pokémon Wild Indigo v1.0.2: pokeemerald-expansion 1.16.0, 32 MB BPEE (a plain shasum).
        const val WILD_INDIGO_V1_0_2_SHA1 = "f6229466c9a3276b0781351b2e456bd2f3fcc71c"

        // Pokémon Oops All Eevees! v1.3.2 Alpha (the author's BPS over FireRed 1.0): Kanto on CFRU, 32 MB.
        const val OOPS_ALL_EEVEES_V1_3_2_SHA1 = "4234507f92101a322aa5c0518a6aa1f1fe807832"
        const val SUPER_DARK_WORSHIP_V2_0_3_EN_SHA1 = "dcbeb6ca23a566b8ebff7979acfbe49fc2182355"
        // Pokémon Azoth English Beta 33 (sum-light's Johto and Kanto on CFRU, the BPS over FireRed 1.0): a plain shasum.
        const val AZOTH_BETA_33_EN_SHA1 = "bc9abacb849d622ef7d7692c55bcc2b08140a0ad"
        // Beta 32 (the English translation team's BPS over FireRed 1.0): a plain shasum of the patch's output.
        const val AZOTH_BETA_32_EN_SHA1 = "52aeda81ffe21d0e130d706d5ac5381d8d922425"
        // Pokémon FireRed & LeafGreen+ v1.5.1 (Deokishisu's pokefirered fork, 16 MB BPRE rev 0, its GPIO bytes zero).
        const val FRLG_PLUS_V1_5_1_SHA1 = "c34a4401f2fe86c515fc6d9a6d231224a98f55d5"
        // Pokémon Azul Agua beta 1.4, the multilingual build (16 MB BPRE rev 0): a plain shasum.
        const val AZUL_AGUA_V1_4_BETA_SHA1 = "7f557088fa4645da181e08e51a9dc4b7559cb16f"
        // Pokémon FireRed Reignited v2.19.5 (Bruhcation's pokefireredlegacy, BPRE rev 0, 16 MB): its tag builds it byte for byte.
        const val FIRERED_REIGNITED_V2_19_5_SHA1 = "b7d14d9f01a3a6ba502a9927c61dd0ccca1e469b"

        // Pokémon Elysium v2.5.0 (Hackdex's BPS patches over FireRed 1.0), its two parts: FireRed 1.0 edited in place, 16 MB.
        // Pokémon Crystal Advance Redux, its 22-11-25 build (32 MB, FireRed 1.0 edited in place, no version in the game).
        const val CRYSTAL_ADVANCE_REDUX_22_11_25_UNVERSIONED_SHA1 = "9e8256086f1e41ac137ccd895444e93ee3fc4132"
        const val ELYSIUM_V2_5_0_A_SHA1 = "d2440fd6bae5a12dfc3cecc129b9bbff22d74b2e"
        const val ELYSIUM_V2_5_0_B_SHA1 = "71bf40178a1f5c69dc1c22099623434ba1e74318"
        const val PHOENIX_RED_V2_0_SHA1 = "32deb6855a9893d10a0bf8136c113de738b4c83a"

        // Pokémon Clover v1.3.3 (poclo.net's BPS over FireRed 1.0): FireRed 1.0 edited in place, its header's game code
        // BPEE. Host-side masked hash.
        const val CLOVER_V1_3_3_SHA1 = "7eca3ef1580e21b96027b721ecd3ba1aa36a6ea2"

        // Pokémon Monomyth v1.0 (Team Monomyth; 32 MB, its own pokeemerald build under the game code MONE) - host-side
        // masked hash (GPIO bytes zero, so a plain `shasum`).
        const val MONOMYTH_V1_0_SHA1 = "ae1c4be9be8d706bb989602bc05731203d42860d"
        // v1.1: v1.0 rebuilt under Emerald's own game code (BPEE), so it's told apart with the big BPEE hacks.
        const val MONOMYTH_V1_1_SHA1 = "eb660caffbc26e1f09f86714d03af4c3eccd9e4d"
        // v1.2 (released 2026-11-15): BPEE too, its RAM 4 bytes later from gMapHeader on.
        const val MONOMYTH_V1_2_SHA1 = "742e62ffa5a8d607171fdb8477eb1f417dc36086"
        const val MONOMYTH_CODE = "MONE"

        /** Hacks under a game code of their own that detect() reads as their base game (by hash). */
        val HACK_GAME_CODES = setOf(ULTRA_VIOLET_CODE, MONOMYTH_CODE)
        // Pokémon Recharged Yellow (BPRE rev 0, 16 MB, a pokefirered rebuild): four releases, each
        // its own build (NATIVE_RECHARGED_YELLOW_*). Host-side masked hashes (GPIO bytes zero).
        const val RECHARGED_YELLOW_V1_8_0_SHA1 = "be5033598e91d0e80fa93e551406f02a7876d7c2"
        const val RECHARGED_YELLOW_V1_9_0_SHA1 = "ac30d1ed80e75104a3fb92f71e2b9a51c26e80c8"
        const val RECHARGED_YELLOW_V1_9_4_SHA1 = "7d9fae6cf31c07bc7fa5cf7afe137ad5385cefb1"
        const val RECHARGED_YELLOW_V1_9_7_SHA1 = "ed60654d7525ba005bfc8f799bf0ecba2ef08a2e"

        /** Recharged Yellow's config for a release's hash; null for any other ROM. */
        fun rechargedYellowConfig(hash: String?): NativeConfig? = when (hash) {
            RECHARGED_YELLOW_V1_8_0_SHA1 -> NATIVE_RECHARGED_YELLOW_V1_8_0
            RECHARGED_YELLOW_V1_9_0_SHA1 -> NATIVE_RECHARGED_YELLOW_V1_9_0
            RECHARGED_YELLOW_V1_9_4_SHA1 -> NATIVE_RECHARGED_YELLOW_V1_9_4
            RECHARGED_YELLOW_V1_9_7_SHA1 -> NATIVE_RECHARGED_YELLOW_V1_9_7
            else -> null
        }

        // Pokémon Recharged Emerald (Jaizu; BPEE, 16 MB, a pokeemerald rebuild): three builds, each its own
        // (NATIVE_RECHARGED_EMERALD_*). Their GPIO bytes are zero, so the masked hashes are the files'.
        const val RECHARGED_EMERALD_V2_2_5_SHA1 = "67f44fb4cdbb16c0d1a495ac219f2979b1e3005f"
        const val RECHARGED_EMERALD_V2_2_8_SHA1 = "56c9777215f5be627f7c3099e68985aefc10f2b7"
        const val RECHARGED_EMERALD_REBALANCED_V2_2_8_SHA1 = "08b9c7903ae4c4e26d80ef945a90c004ae1e0ebb"

        // Pokémon Modern Emerald (resetes12; BPEE, 32 MB, a pokeemerald build with its source public): NATIVE_MODERN_EMERALD.
        const val MODERN_EMERALD_V3_6_SHA1 = "ab3bc012598d73dce965450df79893aeff97c834"

        // Pokémon Epsilon Emerald (pokemerrp; BPEE, 32 MB, closed): NATIVE_EPSILON_EMERALD (EpsilonEmerald).
        const val EPSILON_EMERALD_V1_0_0_SHA1 = "8decf0571ba3f17d31c76168346e240a14e248ce"
        // v1.0.3 (the author's BPS over retail Emerald): NATIVE_EPSILON_EMERALD_V1_0_3.
        const val EPSILON_EMERALD_V1_0_3_SHA1 = "fec5d3190cf396fa21d4bed815f088289501a78d"
        // v1.0.4 (the author's BPS over retail Emerald): NATIVE_EPSILON_EMERALD_V1_0_4.
        const val EPSILON_EMERALD_V1_0_4_SHA1 = "879133929202eb7adf6bd130e0dcf233c89c85f9"
        // v1.0.5 (the author's BPS over retail Emerald): NATIVE_EPSILON_EMERALD_V1_0_5.
        const val EPSILON_EMERALD_V1_0_5_SHA1 = "1ee631faecf8aad1c7c12fe12cdb96d6e308a21b"
        // v1.0.6 (the author's BPS over retail Emerald, the build pokeepsilon.net's patcher serves): NATIVE_EPSILON_EMERALD_V1_0_6.
        const val EPSILON_EMERALD_V1_0_6_SHA1 = "5efff35296f6510b56400861514a03d5887e8fa7"

        /** Recharged Emerald's config for a build's hash; null for any other ROM. */
        fun rechargedEmeraldConfig(hash: String?): NativeConfig? = when (hash) {
            RECHARGED_EMERALD_V2_2_5_SHA1 -> NATIVE_RECHARGED_EMERALD_V2_2_5
            RECHARGED_EMERALD_V2_2_8_SHA1 -> NATIVE_RECHARGED_EMERALD_V2_2_8
            RECHARGED_EMERALD_REBALANCED_V2_2_8_SHA1 -> NATIVE_RECHARGED_EMERALD_REBALANCED_V2_2_8
            else -> null
        }

        // Super Mariomon (Too Many Productions; BPEE, 32 MB): every release the user has, host-side
        // masked hashes (GPIO bytes zero, so a plain `shasum`).
        const val MARIOMON_V1_2_1_SHA1 = "43dd208b23eade69aa3384301e934ecafbf6c2b3"
        const val MARIOMON_V1_2_2_SHA1 = "08d1c275c0ba4d559b33427292702d61ad49fb5c"
        const val MARIOMON_V1_3_SHA1 = "043512c2497871c018df606fb90ffbd4c81430f4"
        // v1.4.2: its BPS over English Emerald (archive.org's copies of the release; the patched ROM is the same bytes).
        const val MARIOMON_V1_4_2_SHA1 = "c2ee8cc6b0a80bde0f4fb0d4a2e1fb984bccec77"
        const val MARIOMON_V1_5_1_Anniversary_SHA1 = "831fe0f97301f17b24a9cd4a64ef0520835c4dde"
        const val MARIOMON_V1_5_2_Anniversary_SHA1 = "06e79d12afa578db97c23c1f7ba771fe2f8fe905"
        // Pokémon Pisces v1.5.4 (Pebbler Platoon; BPEE, 32 MB, an older pokeemerald-expansion on agbcc, Mariomon's shape):
        // NATIVE_PISCES. Its GPIO bytes are zero, so the masked hash is the file's.
        const val PISCES_V1_5_4_SHA1 = "31ba55bedc00addf7104debf0e47ca29a6483fd7"
        // Pokémon Platinum Emerald v0.52.1 (BPEE, 32 MB, pokeemerald-expansion 1.17.1, built by its own patcher from four carts):
        // NATIVE_PLATINUM_EMERALD. A plain shasum (its GPIO bytes are zero).
        const val PLATINUM_EMERALD_V0_52_1_SHA1 = "d3361269f980993e7765e1e52b6f7be7009b3e9c"
        // v0.54.8, the build its patcher makes now (the same four carts): NATIVE_PLATINUM_EMERALD_V0_54_8, v0.52.1's tables at
        // its own addresses. A plain shasum too.
        const val PLATINUM_EMERALD_V0_54_8_SHA1 = "5cb695eecae1c7edcacb9d299edd9fe542e00db9"

        // Pokémon Yellow (USA, Europe) - the Game Boy cart (pret/pokeyellow builds it byte for byte).
        const val YELLOW_SHA1 = "cc7d03262ebfaf2f06772c1a480c7d9d5f4a38e1"
        // Pokémon Yellow Gen II Graphics V1.1
        const val YELLOW_GEN2_GRAPHICS_V1_1_SHA1 = "8e3d5a2b508ad832b86ae1dea72dd6d646b634c0"
        // The German, French, Italian and Spanish carts (GBC, SGB Enhanced): plain `shasum`s.
        const val YELLOW_DE_SHA1 = "42f3714eec6eca25200d42461ff08d57c98f6d1d"
        const val YELLOW_FR_SHA1 = "0aceec0ef7aa2ca5aa831554598d91f61a925591"
        const val YELLOW_IT_SHA1 = "05bb8e99f24d498613930949730afa8024e77d08"
        const val YELLOW_ES_SHA1 = "1dc242039218fba50928d1afb66b70565b6b9daf"

        // Pokémon Red and Blue (USA, Europe): pret/pokered builds both byte for byte.
        const val RED_SHA1 = "ea9bcae617fdf159b045185467ae58b2e4a48b9a"
        // Pokémon Red Gen II Graphics V2.0
        const val RED_GEN2_GRAPHICS_V2_0_SHA1 = "ad1adc824456f593f5bdb4cbfeb0ec12b24abb6d"
        // Shin Pokémon Red v1.25.0 (jojobear13's pokered fork, the release's BPS over Red): Red's RAM, its own ROM (a plain shasum).
        const val SHIN_RED_V1_25_0_SHA1 = "0785d2831939eda071648440b98581d2b7690567"
        const val SHIN_BLUE_V1_25_0_SHA1 = "b3f063e50d6f6c5daaa71c7ed759d9236f02740a"
        const val BLUE_SHA1 = "d7037c83e1ae5b39bde3c30787637ba1d4c48ce2"
        // Pokémon Rote / Blaue Edition (Germany) (SGB Enhanced): English Red's code translated (GEN1_RED_DE). Plain `shasum`s.
        const val RED_DE_SHA1 = "87d523fe1a0c548db7c5477b451ddec1eb083c06"
        const val BLUE_DE_SHA1 = "20e72dc6f41493eee1fdd0cef54214e6c3389688"
        // Version Rouge / Bleue (France), Versione Rossa / Blu (Italy), Edicion Roja / Azul (Spain) (SGB Enhanced): English Red's
        // code with the European Yellows' text, German Red's RAM (GEN1_RED_FR ...). Plain `shasum`s.
        const val RED_FR_SHA1 = "47a7622fa30e6402a3891fe65b3a930bf9bd7aec"
        const val BLUE_FR_SHA1 = "47faa910d0e073c600665bf9c83b6bd17babdf8a"
        const val RED_IT_SHA1 = "65b97cf8f2f1cff711a6d08c6c894c8ce65ce522"
        const val BLUE_IT_SHA1 = "f69ed1a1332f04c24c7db899a09019bb045fa8b3"
        const val RED_ES_SHA1 = "fc17c5b904d551b1b908054ccd1c493f755f832a"
        const val BLUE_ES_SHA1 = "7715e7b133e8634df48918b9138374110212a108"

        // PureRed / PureBlue / PureGreen v2.7.6 (Vortyne/pureRGB): its source at tag v2.7.6 builds the three byte for byte
        // (PureGreen is a BPS over retail Blue, the same file).
        const val PURE_RED_V2_7_6_SHA1 = "2e94d09c1e16a57eb079404c030f26fdeeac949d"
        // v2.7.8: v2.7.6's RAM and tables, six ROM addresses moved ([pureRgbV278]).
        const val PURE_RED_V2_7_8_SHA1 = "740114ff0a7c967816cee0b204cfca3e5365733c"
        const val PURE_BLUE_V2_7_8_SHA1 = "2bda54862e47baa913ec270e7e73ac6e4143c0e8"
        const val PURE_GREEN_V2_7_8_SHA1 = "fbc9abe39106929eeb6986307ce7f4ebcf01053d"
        val PURE_RGB_V2_7_8_SHA1S = setOf(PURE_RED_V2_7_8_SHA1, PURE_BLUE_V2_7_8_SHA1, PURE_GREEN_V2_7_8_SHA1)
        // Pokémon Brown (Koolboyman's; 2 MB Game Boy carts, a hack of Red): GEN1_BROWN.
        const val BROWN_V6_1_2_SHA1 = "24eeda80ee78fa214a6f4a85164a2492d2b017ad"
        const val BROWN_V6_0_1_SHA1 = "2d6d1f1a6010f578d67045802611a288ebd8748b"
        // Pocket Monsters Green (Japan) v1.0 in LandaR's English translation v1.0 (GEN1_GREEN_LANDAR). A plain `shasum`.
        const val GREEN_LANDAR_V1_0_SHA1 = "a2fcbaeaeac0ca6ef13776147aeedba301775028"
        // Yellow Legacy v1.0.10 and Crystal Legacy v1.3.1: the release BPS patches over retail (Crystal Legacy's two patches, one
        // for each retail revision, make the same ROM) = `make` at their tags (rgbds 0.6.1 / 0.5.2).
        const val YELLOW_LEGACY_V1_0_10_SHA1 = "2ac87de42afc70ef6016805acb3b206644417f97"
        const val CRYSTAL_LEGACY_V1_3_1_SHA1 = "74a6727e4406c35bc2d4f81347a5c5fdb8970663"
        // Ambrosia v3.2.1 (AndrewC101/PokemonAmbrosia): the release IPS over either retail Crystal revision makes the same ROM.
        const val AMBROSIA_V3_2_1_SHA1 = "44a9b6063f2a18197d4aea662da3eab0612f3981"
        // Ambrosia v3.2.0: the same, the release before (its tag v3.2.0 builds it byte for byte).
        const val AMBROSIA_V3_2_0_SHA1 = "d4bec2e218b5f215e8be0cc026a730bc6dca56ba"
        // Ambrosia v3.2.2 (its IPS over either Crystal, as the others).
        const val AMBROSIA_V3_2_2_SHA1 = "2b66e7fab2d180f823ffc378bc854b1c51830fee"
        // Ambrosia v3.2.2 again: its release was replaced under the same number (same RAM, same tables).
        const val AMBROSIA_V3_2_2_ALT1_SHA1 = "e53be24cc2ec5baa65c560c753f0c85750d9962d"
        const val PURE_BLUE_V2_7_6_SHA1 = "d419fe244fa17196f7df46ddab47c840e7573652"
        const val PURE_GREEN_V2_7_6_SHA1 = "fe4c63a67c8b28770916cc7b1788f9eeb04ccf02"

        /** A Yellow cart's config by its hash, or null for any other Game Boy game. */
        fun gen1ConfigFor(hash: String?): Gen1Config? = when (hash) {
            YELLOW_SHA1 -> GEN1_YELLOW
            YELLOW_GEN2_GRAPHICS_V1_1_SHA1 -> GEN1_YELLOW_GEN2_GRAPHICS
            YELLOW_DE_SHA1 -> GEN1_YELLOW_DE
            YELLOW_FR_SHA1 -> GEN1_YELLOW_FR
            YELLOW_IT_SHA1 -> GEN1_YELLOW_IT
            YELLOW_ES_SHA1 -> GEN1_YELLOW_ES
            else -> null
        }

        // Pokémon Crystal - rev 0 (USA), rev 1 (USA, Europe) and Australia: pret/pokecrystal builds all three byte for byte.
        const val CRYSTAL_SHA1 = "f4cd194bdee0d04ca4eac29e09b8e4e9d818c133"
        const val CRYSTAL_REV1_SHA1 = "f2f52230b536214ef7c9924f483392993e226cfb"
        const val CRYSTAL_AU_SHA1 = "a0fc810f1d4e124434f7be2c989ab5b5892ddf36"
        val CRYSTAL_SHA1S = setOf(CRYSTAL_SHA1, CRYSTAL_REV1_SHA1, CRYSTAL_AU_SHA1)
        // Pokémon Kristall-Edition (Germany): English Crystal's code translated, its own ROM tables (GEN2_CRYSTAL_DE).
        const val CRYSTAL_DE_SHA1 = "accb584293ba056152f1fd908439b019017ff2fe"

        // Pokémon Gold and Silver (USA, Europe): pret/pokegold builds both byte for byte.
        const val GOLD_SHA1 = "d8b8a3600a465308c9953dfa04f0081c05bdcb94"
        const val SILVER_SHA1 = "49b163f7e57702bc939d642a18f591de55d92dae"
        // Pokémon Goldene / Silberne Edition (Germany): English Gold / Silver's code translated (GEN2_GOLD_DE / GEN2_SILVER_DE).
        const val GOLD_DE_SHA1 = "9254195d461ea942eaaa08cc4b83de3cf82aea0d"
        const val SILVER_DE_SHA1 = "8ecc58d621faaedf2a934bd2583d527220df7bb9"
        // French / Italian / Spanish Crystal, Gold and Silver: English's code translated, English's RAM, their own ROM tables.
        const val CRYSTAL_FR_SHA1 = "c055992b16b7399c687647725cdd1f4f13a2f75c"
        const val CRYSTAL_IT_SHA1 = "6cee05e5b95beeae74b8365ad18ec4a07a8c4af8"
        const val CRYSTAL_ES_SHA1 = "889a06fc0bb863666865aa69def0adf97945ac2a"
        const val GOLD_FR_SHA1 = "c147c0d8c2b71b7628a7233436f5c052b5b17081"
        const val SILVER_FR_SHA1 = "a4a7e8079b7a53e4d9ef43382bbb1090b9d45d1a"
        const val GOLD_IT_SHA1 = "032608fe8947b627584a4a0eccc7bf9ad3588426"
        const val SILVER_IT_SHA1 = "c9eca9d0a837beb9137bb7d779e469c54e9f8d77"
        const val GOLD_ES_SHA1 = "162ea54c6a3cff374642e6dd842f9bffac847e7b"
        const val SILVER_ES_SHA1 = "05bd978ab2cb104b0aff3f696896e30885203a18"
        val GOLD_SILVER_EU_SHA1S = setOf(GOLD_FR_SHA1, SILVER_FR_SHA1, GOLD_IT_SHA1, SILVER_IT_SHA1, GOLD_ES_SHA1, SILVER_ES_SHA1)
        val GEN2_EUROPE_SHA1S = setOf(CRYSTAL_FR_SHA1, CRYSTAL_IT_SHA1, CRYSTAL_ES_SHA1) + GOLD_SILVER_EU_SHA1S
        /** A French / Italian / Spanish Crystal, Gold or Silver by its SHA-1. */
        fun gen2EuropeConfigFor(sha1: String?): Gen2Config? = when (sha1) {
            CRYSTAL_FR_SHA1 -> GEN2_CRYSTAL_FR
            CRYSTAL_IT_SHA1 -> GEN2_CRYSTAL_IT
            CRYSTAL_ES_SHA1 -> GEN2_CRYSTAL_ES
            GOLD_FR_SHA1 -> GEN2_GOLD_FR
            SILVER_FR_SHA1 -> GEN2_SILVER_FR
            GOLD_IT_SHA1 -> GEN2_GOLD_IT
            SILVER_IT_SHA1 -> GEN2_SILVER_IT
            GOLD_ES_SHA1 -> GEN2_GOLD_ES
            SILVER_ES_SHA1 -> GEN2_SILVER_ES
            else -> null
        }

        // Pokémon Crystal Clear (ShockSlayer's open-world Crystal hack): v2.5.11 and v2.6.0, each a Standard Colors
        // build and a Color Filter one (the same code and tables, other palettes): one RAM, a version's ROM tables.
        const val CRYSTAL_CLEAR_V2_5_11_SHA1 = "a1c4da6b0057c98fe4ebea45d6812a484fc69abd"
        const val CRYSTAL_CLEAR_V2_5_11_COLOR_FILTER_SHA1 = "6fc677bf7a9db103cb9ee11ac08d26782e69ae41"
        const val CRYSTAL_CLEAR_V2_6_0_SHA1 = "84d5c4924c3f1f3fc690669148b7e392948fb23d"
        const val CRYSTAL_CLEAR_V2_6_0_COLOR_FILTER_SHA1 = "534876e4e4d0d79a82fef3bbe5bea11c40451727"
        val CRYSTAL_CLEAR_SHA1S = setOf(CRYSTAL_CLEAR_V2_5_11_SHA1, CRYSTAL_CLEAR_V2_5_11_COLOR_FILTER_SHA1,
            CRYSTAL_CLEAR_V2_6_0_SHA1, CRYSTAL_CLEAR_V2_6_0_COLOR_FILTER_SHA1)

        fun crystalClearConfigFor(sha1: String?): Gen2Config? = when (sha1) {
            CRYSTAL_CLEAR_V2_5_11_SHA1, CRYSTAL_CLEAR_V2_5_11_COLOR_FILTER_SHA1 -> GEN2_CRYSTAL_CLEAR_V2_5_11
            CRYSTAL_CLEAR_V2_6_0_SHA1, CRYSTAL_CLEAR_V2_6_0_COLOR_FILTER_SHA1 -> GEN2_CRYSTAL_CLEAR_V2_6_0
            else -> null
        }

        // Pokémon Prism (RainbowDevs' Crystal-engine hack): v0.95 build 254 (Hotfix 5), the final release. A file named
        // as a patched Crystal that calls itself "LOL PRISM" isn't Prism: Crystal rev 0 with its first 32 KB replaced by a
        // program that fills the screen with "LOL" and halts - nothing to read.
        const val PRISM_V0_95_254_SHA1 = "752076692ae3387cf426ce5f51a98c6b60e8df6a"

        // Polished Crystal 3.2.0 - 3.2.3 and 3.3.0 (Rangi42's open-source Crystal hack): every official release build - normal,
        // faithful (the original games' types / moves / item names) and their debug builds - plain `shasum`s.
        const val POLISHED_CRYSTAL_V3_3_0_SHA1 = "fd653cd1cef00c167c58b61b90bf8944ce02dfa1"
        const val POLISHED_CRYSTAL_V3_3_0_Debug_SHA1 = "5784cacac6374bd09fbcc66ac62d6f4d39d00f15"
        const val POLISHED_CRYSTAL_V3_3_0_Faithful_SHA1 = "0c79305c4c9f2ac7c1f7cd7ecdeaad0c58402d15"
        const val POLISHED_CRYSTAL_V3_3_0_Faithful_Debug_SHA1 = "d40c0ff58d2a3327cc0253fcd6c7f36365cfd9c7"
        const val POLISHED_CRYSTAL_V3_2_3_SHA1 = "6930b48af5844d373e3c9130f26d6dd1084cf4ed"
        const val POLISHED_CRYSTAL_V3_2_2_SHA1 = "beb8b38280af59e9ef84be12684a6ecf09021c9b"
        const val POLISHED_CRYSTAL_V3_2_1_SHA1 = "79ebf9984eac8081f488d15a35a6c5d11b4f84e2"
        const val POLISHED_CRYSTAL_V3_2_0_SHA1 = "e55859484c5cda70e05daed59b14662e0a0f8eac"
        const val POLISHED_CRYSTAL_V3_2_3_Debug_SHA1 = "457d61dfc28a17388b87792595433ba20bd1c1ed"
        const val POLISHED_CRYSTAL_V3_2_2_Debug_SHA1 = "bea9804dc88a4ee370af62ff3139fdf1380277bf"
        const val POLISHED_CRYSTAL_V3_2_1_Debug_SHA1 = "9c13585eb34efdcd881c2e68f029b820bddf349d"
        const val POLISHED_CRYSTAL_V3_2_0_Debug_SHA1 = "11d461629363402fc15b5005ef51b8f44e726140"
        const val POLISHED_CRYSTAL_V3_2_3_Faithful_SHA1 = "3ff091a8e94a0c031372b6f0275e12620fe3d766"
        const val POLISHED_CRYSTAL_V3_2_2_Faithful_SHA1 = "e63b1e52a9f71c3948e3e7e515e9939d728fc679"
        const val POLISHED_CRYSTAL_V3_2_1_Faithful_SHA1 = "666f8edfb9efd8c301adbc14d38ccfaae33a047d"
        const val POLISHED_CRYSTAL_V3_2_0_Faithful_SHA1 = "b012f6d55c34c972778f5566e1cc910962dd7ab5"
        const val POLISHED_CRYSTAL_V3_2_3_Faithful_Debug_SHA1 = "b5393eb27fec51970cc9186f36c34e94494bfd39"
        const val POLISHED_CRYSTAL_V3_2_2_Faithful_Debug_SHA1 = "772858dd5a3e66dea4454d5f83b48c83d732ca69"
        const val POLISHED_CRYSTAL_V3_2_1_Faithful_Debug_SHA1 = "c4bd263e58325c6c04c34462c1b4a37fba085e9c"
        const val POLISHED_CRYSTAL_V3_2_0_Faithful_Debug_SHA1 = "c0a2c70d73ce68830a891ddd292300c90766acdd"
        /** The 3.3.0 builds: battle and menu RAM of their own, some maps renumbered, their own text coding. */
        val POLISHED_CRYSTAL_V3_3_0_SHA1S = setOf(
            POLISHED_CRYSTAL_V3_3_0_SHA1, POLISHED_CRYSTAL_V3_3_0_Debug_SHA1, POLISHED_CRYSTAL_V3_3_0_Faithful_SHA1,
            POLISHED_CRYSTAL_V3_3_0_Faithful_Debug_SHA1,
        )
        val POLISHED_CRYSTAL_FAITHFUL_SHA1S = setOf(
            POLISHED_CRYSTAL_V3_3_0_Faithful_SHA1, POLISHED_CRYSTAL_V3_3_0_Faithful_Debug_SHA1,
            POLISHED_CRYSTAL_V3_2_3_Faithful_SHA1, POLISHED_CRYSTAL_V3_2_2_Faithful_SHA1, POLISHED_CRYSTAL_V3_2_1_Faithful_SHA1,
            POLISHED_CRYSTAL_V3_2_0_Faithful_SHA1, POLISHED_CRYSTAL_V3_2_3_Faithful_Debug_SHA1, POLISHED_CRYSTAL_V3_2_2_Faithful_Debug_SHA1,
            POLISHED_CRYSTAL_V3_2_1_Faithful_Debug_SHA1, POLISHED_CRYSTAL_V3_2_0_Faithful_Debug_SHA1,
        )
        val POLISHED_CRYSTAL_SHA1S = POLISHED_CRYSTAL_FAITHFUL_SHA1S + POLISHED_CRYSTAL_V3_3_0_SHA1S + setOf(
            POLISHED_CRYSTAL_V3_2_3_SHA1, POLISHED_CRYSTAL_V3_2_2_SHA1, POLISHED_CRYSTAL_V3_2_1_SHA1, POLISHED_CRYSTAL_V3_2_0_SHA1,
            POLISHED_CRYSTAL_V3_2_3_Debug_SHA1, POLISHED_CRYSTAL_V3_2_2_Debug_SHA1, POLISHED_CRYSTAL_V3_2_1_Debug_SHA1,
            POLISHED_CRYSTAL_V3_2_0_Debug_SHA1,
        )

        /** The Game Boy / Color carts the companion reads ([CompanionSupport] checks imports against it). */
        val SUPPORTED_GB_SHA1S = setOf(YELLOW_SHA1, YELLOW_GEN2_GRAPHICS_V1_1_SHA1, YELLOW_DE_SHA1, YELLOW_FR_SHA1, YELLOW_IT_SHA1, YELLOW_ES_SHA1, RED_SHA1, RED_GEN2_GRAPHICS_V2_0_SHA1, SHIN_RED_V1_25_0_SHA1, SHIN_BLUE_V1_25_0_SHA1, BLUE_SHA1,
            RED_DE_SHA1, BLUE_DE_SHA1, RED_FR_SHA1, BLUE_FR_SHA1, RED_IT_SHA1, BLUE_IT_SHA1, RED_ES_SHA1, BLUE_ES_SHA1) +
            CRYSTAL_SHA1S + CRYSTAL_DE_SHA1 + CRYSTAL_CLEAR_SHA1S + PRISM_V0_95_254_SHA1 + GOLD_SHA1 + SILVER_SHA1 + GOLD_DE_SHA1 + SILVER_DE_SHA1 + GEN2_EUROPE_SHA1S + POLISHED_CRYSTAL_SHA1S +
            PURE_RED_V2_7_6_SHA1 + PURE_BLUE_V2_7_6_SHA1 + PURE_GREEN_V2_7_6_SHA1 + PURE_RGB_V2_7_8_SHA1S + YELLOW_LEGACY_V1_0_10_SHA1 + CRYSTAL_LEGACY_V1_3_1_SHA1 + AMBROSIA_V3_2_1_SHA1 + AMBROSIA_V3_2_0_SHA1 + AMBROSIA_V3_2_2_SHA1 + AMBROSIA_V3_2_2_ALT1_SHA1 +
            BROWN_V6_1_2_SHA1 + BROWN_V6_0_1_SHA1 + GREEN_LANDAR_V1_0_SHA1

        /**
         * Game Boy / Color (Pokémon Yellow): the library, folder scan, frontend launch and
         * archives take .gb / .gbc (RomArchive.ROM_EXTENSIONS) and a Yellow cart is read by the
         * Gen 1 reader. False turns all of it off again (then drop the manifest's .gb / .gbc
         * VIEW patterns too): a cart that arrives anyway gets the "not supported" notice.
         */
        const val GAME_BOY_SUPPORT = true

        /**
         * Nintendo DS (on melonDS): the library, folder scan, frontend launch and archives take .nds and a known cart
         * ([NDS_GAMES]) is read by the Gen 4 reader. False turns all of it off again (then drop the manifest's .nds
         * VIEW pattern too): a DS cart is then never listed.
         */
        const val NDS_SUPPORT = true

        /** The DS carts the companion reads, by their header's game code (0x0C) and revision (0x1E): Platinum USA rev 1 and
         * France rev 0, HeartGold / SoulSilver USA / Germany / France (rev 0), Black and White (USA / Europe, France, rev 0),
         * Black 2 and White 2 (USA / Europe, rev 0), then the language ports ([NDS_PORTS]: gamedata/nds/ports.toml). The
         * website's ROM check gets them through compat.json. */
        val NDS_GAMES: List<Pair<String, Int>> = listOf(
            "CPUE" to 1, "CPUF" to 0, "IPKE" to 0, "IPKD" to 0, "IPKF" to 0, "IPGE" to 0, "IPGD" to 0, "IPGF" to 0,
            "IRBO" to 0, "IRBF" to 0, "IRAO" to 0, "IRAF" to 0, "IREO" to 0, "IRDO" to 0,
            // English Diamond / Pearl rev 5 (pret/pokediamond's builds; GEN4_DIAMOND_US / GEN4_PEARL_US).
            "ADAE" to 5, "APAE" to 5,
            // Pokémon Conquest: US rev 0 and 1, Europe, Japan (ConquestReader.kt).
            Conquest.US_CODE to 0, Conquest.US_CODE to 1, Conquest.EU_CODE to 0, Conquest.JP_CODE to 0,
        ) + NDS_PORTS.map { it.code to it.revision }

        private val NDS_GAME_SET by lazy { NDS_GAMES.toSet() }

        /** [detectDs] and the library's [com.pokedaisy.app.CompanionSupport] both ask this. */
        fun ndsSupported(code: String?, revision: Int?): Boolean =
            NDS_SUPPORT && code != null && revision != null && (code to revision) in NDS_GAME_SET

        /** Every hack detect() has RAM addresses for - the >16 MB ones it
         * hashes, plus Seaglass, Emerald Kaizo, Emerald Legacy, Orange Islands, Recharged Yellow / Emerald and Ultra Violet (16 MB). [CompanionSupport] checks imports against it. */
        val SUPPORTED_HACK_SHA1S = setOf(
            UNBOUND_V2_1_1_1_SHA1, GAIA_V3_2_SHA1, RADICAL_RED_V4_1_SHA1, ODYSSEY_V4_1_1_SHA1,
            AMETHYST_V1_3_0_SHA1, AMETHYST_V1_4_1_SHA1, AMETHYST_V1_4_3_SHA1, CELIA_V1_1_4_SHA1, HEART_AND_SOUL_V2_0_6_SHA1, LAZARUS_V2_0_SHA1,
            ROWE_V2_1_9_1_SHA1, EMERALD_ROGUE_V2_2_1_EX_SHA1, EMERALD_ROGUE_V2_2_1_Vanilla_SHA1, TMT2_V1_5_2_SHA1, EMERALD_SEAGLASS_V3_0_SHA1, EMERALD_KAIZO_V2_0_SHA1, EMERALD_LEGACY_V1_1_4_SHA1,
            EMERALD_MWISBEST_V1_0_SHA1,
            SOULGOLD_V1_1_4_SHA1, SOULGOLD_V1_2_SHA1, SOULGOLD_V1_2B_SHA1, SOULGOLD_V1_2C_SHA1, GLAZED_V9_2_0_SHA1, RIVERTEAL_2026_12_07_UNVERSIONED_SHA1, IMPERIUM_V1_3_1_SHA1,
            SOULGOLD_V1_2_1_SHA1, SOULGOLD_V1_2_1B_SHA1, SOULGOLD_V1_2_DE_ALPHA1_SHA1,
            QUETZAL_V9_0_ALPHA_SHA1, QUETZAL_V9_0_ALPHA_ES_SHA1, QUETZAL_V9_1_ALPHA_SHA1, QUETZAL_V9_1_ALPHA_ES_SHA1, UNBOUND_V2_1_1_1_FR_SHA1, UNBOUND_V2_1_1_1_IT_SHA1, UNBOUND_V2_1_1_1_ES_SHA1,
            UNBOUND_V2_1_1_1_DE_SHA1, UNBOUND_V2_1_1_1_DE_V2_0_0_SHA1, UNBOUND_V2_1_1_1_ES_ZA_SHA1, UNBOUND_V2_1_1_1_ZA_SHA1,
            QUETZAL_V9_1_ALPHA_DE_V017_SHA1, QUETZAL_V0_8_4_ALPHA_SHA1, QUETZAL_V0_8_4_ALPHA_ES_SHA1, MOEMON_QUETZAL_V0_8_4_ALPHA_Hotfix_SHA1,
            MOEMON_QUETZAL_V0_8_4_ALPHA_ES_Hotfix_SHA1,
            ORANGE_ISLANDS_V5_7_BETA_SHA1, ORANGE_ISLANDS_UNVERSIONED_SHA1,
            FIRERED_ROCKET_EDITION_UNVERSIONED_SHA1, ASH_GRAY_V4_5_3_SHA1, ASH_GRAY_FORK_BUG_FIX_V1_0_SHA1,
            GHOST_GREY_V1_0_1_SHA1, GHOST_GREY_V1_0_2_SHA1, GHOST_GREY_V1_0_4_SHA1,
            LETS_GO_PIKACHU_UNVERSIONED_SHA1, LETS_GO_PIKACHU_TRANSLATION_ONLY_UNVERSIONED_SHA1, CLOVER_V1_3_3_SHA1,
            ELYSIUM_V2_5_0_A_SHA1, ELYSIUM_V2_5_0_B_SHA1, PHOENIX_RED_V2_0_SHA1, CRYSTAL_ADVANCE_REDUX_22_11_25_UNVERSIONED_SHA1, RHYTHM_V1_4_0_SHA1, RHYTHM_V1_6_0_SHA1, RHYTHM_V1_7_1_SHA1, OOPS_ALL_EEVEES_V1_3_2_SHA1, SUPER_DARK_WORSHIP_V2_0_3_EN_SHA1,
            FRLG_PLUS_V1_5_1_SHA1, AZUL_AGUA_V1_4_BETA_SHA1, FIRERED_REIGNITED_V2_19_5_SHA1, AZOTH_BETA_33_EN_SHA1, AZOTH_BETA_32_EN_SHA1,
            GEN3_EVOLVED_V1_0_0_SHA1, GEN3_EVOLVED_V1_0_22_SHA1, GEN3_EVOLVED_V1_0_17_SHA1, GEN3_EVOLVED_V1_0_26_SHA1, GEN3_EVOLVED_V1_1_6_SHA1, GEN3_EVOLVED_V1_1_7_SHA1, JOURNEY_V1_0_3_SHA1, JOURNEY_V1_0_4_SHA1, HOMESTEAD_V1_0_1_SHA1, SUPER_EMERALD_V1_8_SHA1, LIGHT_AND_SHADOW_V2_0_4_SHA1, FIRE_OF_SKY_V1_0_3_SHA1, WILD_INDIGO_V1_0_2_SHA1, ROUGEROGUE_V1_0_2_SHA1,
            LETS_GO_EEVEE_UNVERSIONED_SHA1, LETS_GO_EEVEE_TRANSLATION_ONLY_UNVERSIONED_SHA1,
            ELITE_REDUX_V2_65_3B_SHA1, ELITE_REDUX_V2_65_4_1B_SHA1, ELITE_REDUX_V2_65_5_2B_SHA1, TEAM_ROCKET_DRAGONSDEN_V1_5_SHA1,
            TEAM_ROCKET_2026_V3_0_9_ES_SHA1, TEAM_ROCKET_2026_V3_1_ES_SHA1,
            CRESTFALL_V2_0_0_SHA1, CRESTFALL_V2_1_0_SHA1, PETALBURG_DYNASTY_V1_11_1_SHA1, PETALBURG_DYNASTY_V1_9_1_SHA1, MERCURY_DE_B28_SHA1,
            HEART_AND_SOUL_DE_SHA1, HNS_LEGENDS_M8_1B_SHA1, HNS_LEGENDS_M9_17F_SHA1,
            WISHES_OF_TOMORROW_V1_2_6_SHA1, WISHES_OF_TOMORROW_V1_3_2_SHA1, WISHES_OF_TOMORROW_V1_3_0_SHA1, HNS_LEGENDS_M9_16_UNVERSIONED_SHA1, CERULEUM_V1_1_1_SHA1, CERULEUM_V1_1_1_ALT_SHA1, RECORDKEEPERS_V1_2_1_SHA1,
            DREAMSTONE_MYSTERIES_UNVERSIONED_SHA1, EMERALD_EX_V1_0_5_SHA1, MONOMYTH_V1_0_SHA1, MONOMYTH_V1_1_SHA1, MONOMYTH_V1_2_SHA1,
            ULTRA_VIOLET_V1_22_SHA1, SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_SHA1, SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_SHA1,
            SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_PERFORMANCE_SHA1, SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_PERFORMANCE_SHA1,
            RECHARGED_YELLOW_V1_8_0_SHA1, RECHARGED_YELLOW_V1_9_0_SHA1, RECHARGED_YELLOW_V1_9_4_SHA1,
            RECHARGED_YELLOW_V1_9_7_SHA1,
            RECHARGED_EMERALD_V2_2_5_SHA1, RECHARGED_EMERALD_V2_2_8_SHA1, RECHARGED_EMERALD_REBALANCED_V2_2_8_SHA1,
            ModernEmerald.V3_6_SHA1,
            EpsilonEmerald.V1_0_0_SHA1, EpsilonEmerald.V1_0_3_SHA1, EpsilonEmerald.V1_0_4_SHA1, EpsilonEmerald.V1_0_5_SHA1,
            EpsilonEmerald.V1_0_6_SHA1,
            MARIOMON_V1_2_1_SHA1, MARIOMON_V1_2_2_SHA1, MARIOMON_V1_3_SHA1, MARIOMON_V1_4_2_SHA1, MARIOMON_V1_5_1_Anniversary_SHA1,
            MARIOMON_V1_5_2_Anniversary_SHA1, PISCES_V1_5_4_SHA1, PLATINUM_EMERALD_V0_52_1_SHA1,
            PLATINUM_EMERALD_V0_54_8_SHA1,
            GS_CHRONICLES_V2_7_6_SHA1, ROYAL_SAPPHIRE_V1_7_SHA1, LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1,
            LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1, LIGHT_PLATINUM_UNVERSIONED_SHA1,
        )
    }
}

// The classic GBA cart RTC/rumble GPIO hole: 3 memory-mapped u16 registers
// (data/direction/control) a handful of official carts and several modern
// hacks map into what's otherwise plain ROM address space. Reading through
// it returns LIVE hardware state, not static ROM bytes - and unlike what the
// RADICAL_RED_V4_1_SHA1/UNBOUND_V2_1_1_1_SHA1 comments originally assumed,
// that state is NOT necessarily stable across a session (confirmed
// 2026-09-22: Heart and Soul's live-bus hash matched a plain file hash on a
// truly fresh boot, then came out completely different after resuming a
// session with real elapsed play time - almost certainly the RTC clock
// itself having ticked forward). Masking these 6 bytes out before hashing
// makes detection stable regardless of how long the game's been running,
// instead of only working on the very first boot.
/** Samples (~1 a second) between best effort's looks while it has something to settle. */
private const val EVALUATE_EVERY = 5
/** Samples running whose party doesn't read before an expansion hack read by itself is given up on. */
private const val AUTO_BAD_SAMPLES = 5
/** [ExpansionAuto.settle] every sample this many times, then every [AUTO_SLOW_EVERY]th while the bag's key isn't known. */
private const val AUTO_EAGER_TRIES = 60
private const val AUTO_SLOW_EVERY = 20
/** How long a guess from the ROM's names stands without a party to confirm it (~10 minutes). */
private const val GUESS_SAMPLES = 600

private val GPIO_HOLE_START = 0x080000C4L
private const val GPIO_HOLE_SIZE = 6

private fun sha1HexChunked(reader: MemoryReader, baseAddr: Long, size: Long): String {
    val chunkSize = 1 shl 20 // 1 MB - comfortably under pkReadBytes' 16 MB cap
    val digest = Sha1()
    var off = 0L
    while (off < size) {
        val len = minOf(chunkSize.toLong(), size - off).toInt()
        val chunk = reader.readCoreMemory(baseAddr + off, len)
        val holeStart = GPIO_HOLE_START - (baseAddr + off)
        if (holeStart in 0 until len) {
            val holeEnd = minOf(len.toLong(), holeStart + GPIO_HOLE_SIZE)
            for (i in holeStart until holeEnd) chunk[i.toInt()] = 0
        }
        digest.update(chunk)
        off += len
    }
    return digest.digest().hex()
}
