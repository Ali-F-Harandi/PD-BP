package com.pokedaisy.app.companion.data

import okio.Path

/**
 * Per-cart DS gameplay features proved on retail US cartridges (not retail-header ROM hacks, and melonDS only).
 */
data class DsCartFeatures(
    val bag: Boolean = false,
    val bagGen5: Boolean = false,
    val hmFree: Boolean = false,
    val tradeEvo: Boolean = false,
)

/**
 * Shared DS per-ROM gameplay helpers used by both Android and iOS:
 * - Wild encounter rate tables for retail carts, language ports, and supported DS hacks (`pk_nds_set_wild_rates`)
 * - Battle-engine / retail-header hack detection for `ExpShare.dsFind`, `DsBag`, `DsHmFree`, `DsTradeEvo`
 * - Gen 4 code-patch eligibility for `DsInstantText` / `DsReusableTms`
 * - DS Repel support & RAM-write execution
 */
object DsWildRates {
    /** Gen 4 game code prefixes whose ARM9 text printer and TM-use sites match [DsInstantText] / [DsReusableTms]. */
    val DS_TEXT_CODES = setOf("IPK", "IPG", "CPU")

    /** Whether [code] belongs to a Gen 4 DS cart supporting Instant Text / Reusable TMs code writes. */
    fun supportsCodeMods(code: String?): Boolean = !code.isNullOrEmpty() && code.take(3) in DS_TEXT_CODES

    /** Whether the ROM at [path] with header [code] is Origin HeartGold. */
    fun isOriginHeartGold(path: Path, code: String): Boolean =
        code == OriginHeartGold.CODE && runCatching { OriginHeartGold.matches(path) }.getOrDefault(false)

    /**
     * Hacks that keep a retail Gen 4 / Gen 5 header and ship modified battle/field code where retail offsets
     * ([ExpShare.dsFind], [DsBag], [DsHmFree], [DsTradeEvo]) are not verified.
     */
    fun isBattleHack(path: Path, code: String): Boolean = runCatching {
        code == RenegadePlatinum.CODE && RenegadePlatinum.matches(path) ||
            (code == Black2Redux.CODE_BLACK2 || code == Black2Redux.CODE_WHITE2) && Black2Redux.matches(path) ||
            (code == BlazeBlack.CODE_BLACK || code == BlazeBlack.CODE_WHITE) && BlazeBlack.ownTables(path) ||
            code == HeartfeltGold.CODE && (HeartfeltGold.matches(path) || HgReloaded.matches(path)) ||
            (code == SacredGold.CODE_SACRED_GOLD || code == SacredGold.CODE_STORM_SILVER) && SacredGold.matches(path)
    }.getOrDefault(true)

    /**
     * Resolves which proved melonDS features ([DsBag], [DsHmFree], [DsTradeEvo]) apply to the cart at [path]. One of the
     * hacks on a retail header gets a helper only where its own file proves the helper's code is the retail cart's
     * ([DsRetailCode]: Renegade Platinum, Sacred Gold / Storm Silver, the Redux pair and Blaze Black / Volt White all of them, Heartfelt Gold the party
     * move checks alone).
     */
    fun cartFeatures(path: Path?, code: String, revision: Int?): DsCartFeatures {
        if (code.isEmpty()) return DsCartFeatures()
        if (code == BoundlessBlack2.CODE) return boundlessFeatures(path)
        val proven = path?.takeIf { isBattleHack(it, code) }?.let { p ->
            DsRetailCode.proof(p, code, revision).also { Logs.i("DS hack on $code's header, ${it.report}") }.helpers
        }
        fun ok(h: DsHelper) = proven == null || h in proven
        // Gen 5's USE applies the effects the app lists for the retail items (DsBag.effect), which a hack's item data may
        // not match: the bag stays the game's own there until that data is checked too.
        val bag = DsBag.proved(code, revision) && ok(DsHelper.BAG) && !(proven != null && DsBag.gen5(code))
        return DsCartFeatures(
            bag = bag,
            bagGen5 = bag && DsBag.gen5(code),
            // Origin HeartGold sits on the Japanese HeartGold's header with an engine of its own: never its checks.
            hmFree = DsHmFree.proved(code, revision) && ok(DsHelper.HM) &&
                !(code == OriginHeartGold.CODE && path != null && OriginHeartGold.matches(path)),
            tradeEvo = DsTradeEvo.proved(code, revision) && ok(DsHelper.EVO),
        )
    }

    /**
     * Boundless Black 2 (its own header, Black 2's code): the bag's USE / GIVE / TAKE on the builds it was tried on
     * ([BoundlessBlack2.Build.gen5Qol]: v1.0.9, v1.1.0 and both Definitive Editions). Its Pokémon setter is a jump into
     * its own code (pk_nds_call.cpp's BOUNDLESS_BLACK2_ITEMS), its helper's arguments sit in the ITCM window the core
     * puts back ([BoundlessBlack2.ITCM_KEEP_LEN]), and its items' data for [DsBag.effect]'s items is Black 2's byte for
     * byte (all four builds). TRADE EVOS on the same builds: its evolution check is a jump into its own code that keeps
     * Black 2's arguments and rule for a trade (pk_nds_call.cpp's BOUNDLESS_BLACK2_EVO), the trade evolutions of its
     * evolution table Black 2's (methods 5 to 7) plus its added ones. The POKéMON CENTER, TMs from the bag and party / move
     * order ([DsCenter], [DsTm], [DsPartyOrder], offered where [DsCartFeatures.bag] is) on the same builds: its party
     * records and TM pocket are Black 2's in Black 2's save image (headless on all four: each written, the game's party,
     * summary and bag showing it, saved in game and read back after a reboot).
     */
    private fun boundlessFeatures(path: Path?): DsCartFeatures {
        val build = path?.let { p -> runCatching { BoundlessBlack2.buildOf(p) }.getOrNull() }
        val proven = BoundlessBlack2.gen5QolProven(build)
        return DsCartFeatures(bag = proven, bagGen5 = proven, tradeEvo = proven)
    }

    /** EXP SHARE's answer for [ExpShare.dsFind]'s `hack`: a hack on a retail header whose battle EXP code isn't proven the
     * retail cart's ([DsRetailCode]: Heartfelt Gold's is its own engine's), or a cart never seen here whose own file doesn't
     * have the routine where it should be ([DsExpRoutine]: German Platinum). */
    fun expShareUnproven(path: Path, code: String, revision: Int?): Boolean =
        DsExpRoutine.UNSEEN_CARTS[code to (revision ?: 0)]?.let { !DsExpRoutine.at(path, it) } == true ||
        isBattleHack(path, code) && DsHelper.EXP !in DsRetailCode.proven(path, code, revision)

    /** Whether [game] is a DS game whose Repel step counter offset is known (Platinum, HG/SS, B/W/B2/W2). */
    fun repelKnown(game: GameKind?): Boolean =
        game != null && (gen4ConfigFor(game)?.repelStepsOff ?: gen5ConfigFor(game)?.repelStepsOff) != null

    /** Applies a DS Repel directly in RAM when [fieldBits] reports a free overworld field. */
    fun useRepel(
        game: GameKind?,
        calls: GameCalls,
        itemId: Int,
        steps: Int,
        fieldBits: Int,
        topUp: Boolean = false,
    ): ItemUseOutcome {
        if (game == null) return ItemUseOutcome(ItemUseResult.FAILED)
        val free = fieldBits and GameField.SCREEN != 0 &&
            fieldBits and (GameField.LOCKED or GameField.MENU or GameField.BATTLE) == 0
        return gen5ConfigFor(game)?.let { useGen5Repel(it, calls, itemId, steps, free, topUp) }
            ?: gen4ConfigFor(game)?.let { useGen4Repel(it, calls, itemId, steps, free, topUp) }
            ?: ItemUseOutcome(ItemUseResult.FAILED)
    }

    /**
     * Returns a lazy `[map, grass, surf]` wild-encounter rate loader for [code] (and [path] for supported ROM hacks),
     * or null when the cart is unknown. Hack detection runs here; the returned lambda loads/reads the rate table lazily
     * when the emulator core starts (preserving Android's lazy rate loading while sharing one resolver across hosts).
     */
    fun resolver(path: Path?, code: String, isOrigin: Boolean? = null): (() -> IntArray)? =
        hackOrRetailResolver(path, code, isOrigin)?.let { load ->
            // A cart the hack's reader can't read (a build that moved a file it opens) has no rates, it doesn't end the
            // game: the loader runs on the emulator thread as the game starts (Crashlytics, 1.7.1-beta.3 / 4: "not a NARC"
            // from Following Renegade Platinum and two other Renegade Platinum dumps closed the app at every start).
            { runCatching(load).getOrElse { IntArray(0) } }
        }

    private fun hackOrRetailResolver(path: Path?, code: String, isOrigin: Boolean?): (() -> IntArray)? {
        if (code.isEmpty()) return null
        if (path != null) {
            val origin = isOrigin ?: isOriginHeartGold(path, code)
            if (origin) {
                return { (OriginHeartGold.data ?: NdsArt.readOrigin(path))?.wildRates ?: IntArray(0) }
            }
            if (code == RenegadePlatinum.CODE && runCatching { RenegadePlatinum.matches(path) }.getOrDefault(false)) {
                return { (RenegadePlatinum.data ?: NdsArt.readRenegade(path))?.wildRates ?: IntArray(0) }
            }
            if ((code == Black2Redux.CODE_BLACK2 || code == Black2Redux.CODE_WHITE2) &&
                runCatching { Black2Redux.matches(path) }.getOrDefault(false)
            ) {
                return { (Black2Redux.data ?: NdsArt.readRedux(path))?.wildRateWords() ?: IntArray(0) }
            }
            if ((code == BlazeBlack.CODE_BLACK || code == BlazeBlack.CODE_WHITE) &&
                runCatching { BlazeBlack.ownTables(path) }.getOrDefault(false)
            ) {
                return { (BlazeBlack.data ?: NdsArt.readBlazeBlack(path))?.wildRateWords() ?: IntArray(0) }
            }
            // Black 2 251 Edition: retail's code, two zones' rates its own.
            if (code == Black2Edition251.CODE && runCatching { Black2Edition251.matches(path) }.getOrDefault(false)) {
                return { (Black2Edition251.data ?: NdsArt.read251(path))?.wildRateWords() ?: IntArray(0) }
            }
            if (code == HgReloaded.CODE && HgReloaded.matches(path)) {
                return { (HgReloaded.data ?: NdsArt.readHgReloaded(path))?.tables?.wildRates ?: IntArray(0) }
            }
            if (code == HeartfeltGold.CODE && runCatching { HeartfeltGold.matches(path) }.getOrDefault(false)) {
                return { (HeartfeltGold.data ?: NdsArt.readHeartfelt(path))?.wildRates ?: IntArray(0) }
            }
            if ((code == SacredGold.CODE_SACRED_GOLD || code == SacredGold.CODE_STORM_SILVER) &&
                runCatching { SacredGold.matches(path) }.getOrDefault(false)
            ) {
                return { (SacredGold.data ?: NdsArt.readSacredGold(path))?.wildRates ?: IntArray(0) }
            }
            // Boundless Black 2: its own game code, Black 2's zones (the 615 retail ones unchanged) and the ones it added.
            if (code == BoundlessBlack2.CODE && BoundlessBlack2.matches(path)) {
                return { (BoundlessBlack2.data ?: NdsArt.readBoundless(path))?.tables?.wildRateWords() ?: IntArray(0) }
            }
        }
        return retailResolverForCode(code)
    }

    /**
     * A hack's own ITCM code under the PC / FLY jobs' hook, for `pk_nds_keep_itcm` ([BoundlessBlack2.ITCM_KEEP_ADDR] on):
     * a lazy loader like [resolver]'s, null for every other cart (nothing of a game's is there).
     */
    fun itcmKeep(path: Path?, code: String): (() -> ByteArray)? =
        if (path != null && code == BoundlessBlack2.CODE && BoundlessBlack2.matches(path)) {
            { runCatching { (BoundlessBlack2.data ?: NdsArt.readBoundless(path))?.itcm }.getOrNull() ?: ByteArray(0) }
        } else null

    /**
     * Resolves `[map, grass, surf]` wild-encounter rate triples for [code] (and [path] for supported ROM hacks).
     * Returns null when the cart is unknown, or an [IntArray] ready for `pk_nds_set_wild_rates`.
     */
    fun resolve(path: Path?, code: String, isOrigin: Boolean? = null): IntArray? =
        resolver(path, code, isOrigin)?.invoke()

    /** Lazy wild-encounter rate loader for retail carts and language ports by 4-character DS cart code. */
    fun retailResolverForCode(code: String): (() -> IntArray)? = when (code) {
        "CPUE", "CPUF" -> PLATINUM_WORLD::wildRates
        // Diamond / Pearl (USA): from pret/pokediamond (scripts/gen_dp_field_tables.py), the rates [DIAMOND_WORLD] / [PEARL_WORLD] have too.
        "ADAE" -> ({ DIAMOND_WILD_RATES })
        "APAE" -> ({ PEARL_WILD_RATES })
        "IPKE", "IPKD", "IPKF" -> HEARTGOLD_WORLD::wildRates
        "IPGE", "IPGD", "IPGF" -> SOULSILVER_WORLD::wildRates
        "IRBO", "IRBF" -> ({ BLACK_WORLD.wildRateWords() })
        "IRAO", "IRAF" -> ({ WHITE_WORLD.wildRateWords() })
        "IREO" -> ({ BLACK2_WORLD.wildRateWords() })
        "IRDO" -> ({ WHITE2_WORLD.wildRateWords() })
        else -> if (DsPorts.isDiamondPearl(code)) ({ if (DsPorts.isPearl(code)) PEARL_WILD_RATES else DIAMOND_WILD_RATES })
        else when (DsPorts.byCode(code)?.kind) {
            GameKind.PLATINUM -> PLATINUM_WORLD::wildRates
            GameKind.HEARTGOLD -> HEARTGOLD_WORLD::wildRates
            GameKind.SOULSILVER -> SOULSILVER_WORLD::wildRates
            GameKind.BLACK -> ({ BLACK_WORLD.wildRateWords() })
            GameKind.WHITE -> ({ WHITE_WORLD.wildRateWords() })
            GameKind.BLACK2 -> ({ BLACK2_WORLD.wildRateWords() })
            GameKind.WHITE2 -> ({ WHITE2_WORLD.wildRateWords() })
            else -> null
        }
    }

    /** Retail and language-port wild encounter rate tables by 4-character DS cart code. */
    fun retailRatesForCode(code: String): IntArray? = retailResolverForCode(code)?.invoke()
}
