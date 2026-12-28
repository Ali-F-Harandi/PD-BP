package com.pokedaisy.app.companion.data

/**
 * PC anywhere, FLY and WILD ENCOUNTERS on the Game Boy games (Yellow in all five languages, Red / Blue, Brown; Crystal rev
 * 0, rev 1 and Australia): the GBA's FieldItems.kt / Pc.kt / Fly.kt / WildEncounters.kt calls have no counterpart
 * here, so each game gets the way its own code already takes, from pret/pokeyellow's, pokered's and pokecrystal's
 * sources (their builds are the retail ROMs; the European Yellows' addresses mapped by scripts/port_gen1.py):
 *
 * - Crystal queues a map script for the overworld to run once the player stands free (RunMemScript, from
 *   PlayerEvents: wMapReentryScriptQueueFlag / Bank / Address). The PC is the Pokémon Center PC's own standard
 *   script (PCScript: opentext, special PokemonCenterPC, closetext), FLY the field move's own
 *   (FlyFunction.FlyScript, after wDefaultSpawnpoint = the Fly map's pick). Its random encounters wait while
 *   wWildEncounterCooldown is 2 or more (CheckWildEncounterCooldown, a step at a time), which is held there.
 * - Gen 1 has no such queue. Its PC is the Pokémon Center PC tile's routine (OpenPokemonCenterPC past its facing
 *   check: the PC's predef text), called from the overworld loop right after its frame wait through the game's own
 *   Bankswitch (MgbaCore.pkGbCallAt, pk_gb_field.c); FLY is what the town map's A leaves for the loop - the
 *   destination, BIT_FLY_WARP / BIT_USED_FLY and (Yellow) Pikachu hidden (Func_1510) - which then flies; its
 *   encounters roll against the map's wGrassRate / wWaterRate, which are held at 0 (and put back from the map's
 *   wild data in ROM).
 *
 * Checked headless on Yellow, Red, Blue, the European Yellows and Crystal (mgba_dump's `gbpoke` / `gbcallat`): the
 * PC's menus over the field and back to walking, the take-off and the landing at the picked town's Pokémon Center,
 * and no battle in 100 steps of Route 29's grass (one within ~15 without). The code each step relies on is checked
 * in the ROM first ([signatures]).
 */
sealed class GbField {
    /** Cart offsets and the bytes the code there must have (RAM addresses it uses included). */
    protected abstract val signatures: List<Pair<Long, String>>

    fun codeMatches(rom: (Long, Int) -> ByteArray?): Boolean = matches(signatures, rom)

    /** TRADE EVOLUTIONS here (GbTradeEvolution.kt); null = none. Its code is checked apart ([tradeCodeMatches]). */
    open val tradeEvo: GbTradeEvo? get() = null

    fun tradeCodeMatches(rom: (Long, Int) -> ByteArray?): Boolean = tradeEvo?.let { matches(it.signatures, rom) } == true

    /** The party Pokémon a trade would evolve, by their key ([gbMonKey]): the species each becomes. */
    open fun tradeTargets(g: GameCalls): Map<Long, Int> = emptyMap()

    /** Evolves party slot [slot] (its key [key]) as a trade would: EVOLVING = started (Gen 2: queued, [taken] says). */
    open fun tradeEvolve(slot: Int, key: Long, g: GameCalls): TradeEvoResult = TradeEvoResult.FAILED

    private fun matches(sigs: List<Pair<Long, String>>, rom: (Long, Int) -> ByteArray?) = sigs.all { (off, hex) ->
        val want = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        rom(off, want.size)?.contentEquals(want) == true
    }

    /** Opens the game's PC: USED = started (or queued: [taken] says), NOT_NOW where the player isn't free. */
    abstract fun openPc(g: GameCalls): ItemUseResult

    abstract fun flyTargets(g: GameCalls): FlyTargets

    /** Flies to [mapsec], one of [targets]' destinations: OK = the game has it (or has it queued: [taken]). */
    abstract fun fly(mapsec: Int, targets: FlyTargets, g: GameCalls): FlyResult

    /** A few frames after [openPc] / [fly]: whether the game took it; if not, it's withdrawn. */
    open fun taken(g: GameCalls): Boolean = true

    /** Every frame while WILD ENCOUNTERS is OFF. */
    abstract fun holdWild(g: GameCalls)

    /** Once WILD ENCOUNTERS is back ON, on the field: false = not now, try again. */
    open fun releaseWild(g: GameCalls): Boolean = true

    /** The PC's moves on the current box (Gen1BoxSwap.kt, Gen2BoxSwap.kt), where they're mapped: null otherwise. */
    open val pcBox: GbBoxMoves? get() = null

    /** The party order can be changed here ([swapParty]). */
    open val swapsParty: Boolean get() = false

    /** [swapParty]'s own code is in the cart (Gen 2 calls the game's SwapMonAndMail; Gen 1 writes the lists itself). */
    open fun partySwapMatches(rom: (Long, Int) -> ByteArray?): Boolean = true

    /** Party slots [a] ([keyA]) and [b] ([keyB]) trade places, as the game's party menu SWITCH does. */
    open fun swapParty(g: GameCalls, a: Int, keyA: Long, b: Int, keyB: Long): PartySwapResult = PartySwapResult.FAILED

    /** Where the bag's PC could open: a PC move or a box change only then. */
    protected open fun pcFree(g: GameCalls): Boolean = false

    /** Writes the map state the free-field check wants, as the overworld leaves it (tests' RAM). */
    internal abstract fun standOnMap(g: GameCalls)

    /** QUICK HATCH here ([hatchSoon]): Gen 2's egg step counter is mapped. */
    open val quickHatch: Boolean get() = false

    /** The bag's GIVE / TAKE here (Gen 2's held items), their code checked in the cart ([Gen2ItemCalls.giveMatches]). */
    open fun givesItems(rom: (Long, Int) -> ByteArray?): Boolean = false
    open fun givable(itemId: Int): Boolean = false
    open fun giveTargets(g: GameCalls, itemId: Int): PartyTargets = PartyTargets(ItemUseResult.FAILED)
    open fun giveItem(g: GameCalls, itemId: Int, target: PartyTarget): ItemUseOutcome = ItemUseOutcome(ItemUseResult.FAILED)
    open fun heldItems(g: GameCalls): PartyTargets = PartyTargets(ItemUseResult.FAILED)
    open fun takeItem(g: GameCalls, target: PartyTarget): ItemUseOutcome = ItemUseOutcome(ItemUseResult.FAILED)

    /** [hatchSoon]'s step counter is the one this cart's own step code counts (searched in the cart, once per game). */
    open fun hatchMatches(rom: (Long, Int) -> ByteArray?): Boolean = false

    /** Makes party slot [slot] (its key [key]), an Egg, hatch on the player's next step, the game's own way. */
    open fun hatchSoon(g: GameCalls, slot: Int, key: Long): HatchResult = HatchResult.FAILED

    /** USE on the ITEMS tab (Gen1ItemUse.kt, Gen2ItemUse.kt), where it's mapped: null otherwise. */
    open val bagUse: GbBagUse? get() = null

    /** The PC's item storage, moved from the BAG (GbPcItems.kt), where it's mapped: null otherwise. */
    open val pcItems: GbPcItems? get() = null

    /** A move on [pcItems] where the bag's PC could open: NOT_NOW otherwise. */
    fun pcItemMove(g: GameCalls, move: (GbPcItems) -> PcItemResult): PcItemResult {
        val items = pcItems ?: return PcItemResult.FAILED
        return if (!pcFree(g)) PcItemResult.NOT_NOW else move(items)
    }

    /** USE's party pick on [bagUse] where the bag's PC could open: NOT_NOW otherwise. */
    open fun itemTargets(g: GameCalls, itemId: Int): PartyTargets {
        val use = bagUse ?: return PartyTargets(ItemUseResult.FAILED)
        return if (!pcFree(g)) PartyTargets(ItemUseResult.NOT_NOW) else use.targets(g, itemId)
    }

    /** USE of [itemId] on [bagUse]: on the spot ([target] null) or on [target]. NOT_NOW off the free field. */
    open fun useItem(g: GameCalls, itemId: Int, target: PartyTarget?, moveIndex: Int): ItemUseOutcome {
        val use = bagUse ?: return ItemUseOutcome(ItemUseResult.FAILED)
        return if (!pcFree(g)) ItemUseOutcome(ItemUseResult.NOT_NOW) else use.use(g, itemId, target, moveIndex)
    }

    /** The POKéMON CENTER's HEAL ([GbBagUse.center]) where the bag's PC could open: NOT_NOW otherwise. */
    fun centerHeal(g: GameCalls): CenterResult {
        val center = bagUse?.center ?: return CenterResult.FAILED
        return if (!pcFree(g)) CenterResult.NOT_NOW else center.heal(g)
    }

    /** The POKéMON CENTER's FORGET ([GbCenter.forget]) where the bag's PC could open: NOT_NOW otherwise. */
    fun centerForget(g: GameCalls, slot: Int, key: Long, moveIndex: Int, move: Int, hmFree: Boolean): CenterResult {
        val center = bagUse?.center ?: return CenterResult.FAILED
        return if (!pcFree(g)) CenterResult.NOT_NOW else center.forget(g, slot, key, moveIndex, move, hmFree)
    }

    /** AUTO REFILL's Repel ([GbBagUse.topUpRepel]) where the bag's PC could open: NOT_NOW otherwise. */
    fun refillRepel(g: GameCalls, itemId: Int): ItemUseOutcome {
        val use = bagUse ?: return ItemUseOutcome(ItemUseResult.FAILED)
        return if (!pcFree(g)) ItemUseOutcome(ItemUseResult.NOT_NOW) else use.topUpRepel(g, itemId)
    }

    /** A PC move on [pcBox] where the bag's PC could open: NOT_NOW otherwise. */
    fun pcMove(g: GameCalls, move: (GbBoxMoves) -> BoxSwapResult): BoxSwapResult {
        val box = pcBox ?: return BoxSwapResult.FAILED
        return if (!pcFree(g)) BoxSwapResult.NOT_NOW else move(box)
    }

    /** A move from box to box on [pcBox] where the bag's PC could open: NOT_NOW otherwise. */
    fun pcMoveBetweenBoxes(g: GameCalls, from: Int, slot: Int, key: Long, to: Int): BoxMoveResult {
        val box = pcBox ?: return BoxMoveResult.FAILED
        return if (!pcFree(g)) BoxMoveResult.NOT_NOW else box.moveBetweenBoxes(g, from, slot, key, to)
    }

    /** CHANGE BOX on [pcBox] (the game saves itself) where the bag's PC could open: NOT_NOW otherwise. */
    fun pcChangeBox(g: GameCalls, to: Int): BoxChangeResult {
        val box = pcBox ?: return BoxChangeResult.FAILED
        return if (!pcFree(g)) BoxChangeResult.NOT_NOW else box.changeBox(g, to)
    }

    /** SAVE GAME's own code (GameSave.kt); null = not mapped. */
    open val gameSave: GbGameSave? get() = null

    /** SAVE GAME ([gameSave]) where the bag's PC could open and [savesHere]. */
    fun saveGame(g: GameCalls): GameSaveResult {
        val save = gameSave ?: return GameSaveResult.FAILED
        return if (!pcFree(g)) GameSaveResult.NOT_NOW else if (!savesHere(g)) GameSaveResult.NOT_HERE else save.save(g)
    }

    /** Whether the game's own START menu has SAVE on this map. */
    protected open fun savesHere(g: GameCalls): Boolean = true

    protected fun u8(g: GameCalls, addr: Long) = g.read(addr, 1)[0].toInt() and 0xFF

    /** A refused free-field check's RAM, once per change ([refusedLog]): a bug report's answer to "NOT NOW on the field". */
    protected fun refused(what: String): Boolean {
        if (what != lastRefused) { lastRefused = what; refusedLog?.invoke(what) }
        return false
    }
    private var lastRefused: String? = null

    protected fun put(g: GameCalls, addr: Long, vararg v: Int) = g.write(addr, ByteArray(v.size) { v[it].toByte() })

    companion object {
        /** Where [refused] goes (the app's bug report log); null = nowhere. */
        var refusedLog: ((String) -> Unit)? = null

        /** Frames [taken] waits: Yellow's loop and Crystal's PlayerEvents take theirs within one step. */
        const val TAKE_FRAMES = 24

        /** The running game's, or null (it's checked against the ROM by the caller). */
        fun forGame(game: GameKind?): GbField? = when {
            game == GameKind.YELLOW -> when (romLanguage) {
                'E' -> GB_FIELD_YELLOW
                'D' -> GB_FIELD_YELLOW_DE
                'F' -> GB_FIELD_YELLOW_FR
                'I' -> GB_FIELD_YELLOW_IT
                'S' -> GB_FIELD_YELLOW_ES
                else -> null
            }
            // Shin Pokémon Red moved Red's code: none of Red's field calls are checked there.
            (game == GameKind.RED || game == GameKind.BLUE) && gen1Shin -> null
            game == GameKind.RED || game == GameKind.BLUE -> when (romLanguage) {
                'E' -> GB_FIELD_RED_BLUE
                'D' -> GB_FIELD_RED_BLUE_DE
                'F' -> GB_FIELD_RED_BLUE_FR
                'I' -> if (game == GameKind.BLUE) GB_FIELD_BLUE_IT else GB_FIELD_RED_IT
                'S' -> GB_FIELD_RED_BLUE_ES
                else -> null
            }
            game.isPureRgb -> if (pureRgbV278) GB_FIELD_PURE_RGB_V278 else GB_FIELD_PURE_RGB
            game == GameKind.BROWN -> GB_FIELD_BROWN
            game == GameKind.GREEN_JP -> GB_FIELD_GREEN_LANDAR
            game == GameKind.YELLOW_LEGACY -> GB_FIELD_YELLOW_LEGACY
            game == GameKind.CRYSTAL && activeGen2 === GEN2_CRYSTAL -> Crystal
            game == GameKind.CRYSTAL && activeGen2 === GEN2_CRYSTAL_DE -> CrystalDe
            game == GameKind.CRYSTAL_LEGACY -> CrystalLegacy
            game == GameKind.AMBROSIA -> Ambrosia
            game == GameKind.GOLD && activeGen2 === GEN2_GOLD -> Gold
            game == GameKind.SILVER && activeGen2 === GEN2_SILVER -> Silver
            game == GameKind.GOLD && activeGen2 === GEN2_GOLD_DE -> GoldDe
            game == GameKind.SILVER && activeGen2 === GEN2_SILVER_DE -> SilverDe
            game == GameKind.CRYSTAL && activeGen2 === GEN2_CRYSTAL_FR -> CrystalFr
            game == GameKind.CRYSTAL && activeGen2 === GEN2_CRYSTAL_IT -> CrystalIt
            game == GameKind.CRYSTAL && activeGen2 === GEN2_CRYSTAL_ES -> CrystalEs
            game == GameKind.GOLD && activeGen2 === GEN2_GOLD_FR -> GoldFr
            game == GameKind.SILVER && activeGen2 === GEN2_SILVER_FR -> SilverFr
            game == GameKind.GOLD && activeGen2 === GEN2_GOLD_IT -> GoldIt
            game == GameKind.SILVER && activeGen2 === GEN2_SILVER_IT -> SilverIt
            game == GameKind.GOLD && activeGen2 === GEN2_GOLD_ES -> GoldEs
            game == GameKind.SILVER && activeGen2 === GEN2_SILVER_ES -> SilverEs
            else -> null
        }
    }

    /**
     * Gen 1: Yellow in all five languages and Red / Blue - pret/pokeyellow's and pret/pokered's symbols (their builds are the
     * English carts; the European Yellows' addresses mapped by scripts/port_gen1.py, their RAM English's + 5 from wWalkCounter
     * up; Red / Blue's RAM is Yellow's + 1). One instance per cart ([GB_FIELD_YELLOW] ...), [signatures] its own bytes.
     */
    class Gen1(
        /** OverworldLoopLessDelay, past its `call DelayFrame`. */
        private val loopAfterWait: Int,
        private val bankswitch: Int,
        /** OpenPokemonCenterPC + 6 (bank 0x18): EnableAutoTextBoxDrawing .. PrintPredefTextID of the PC's text. */
        private val pcRoutine: Int,
        private val walkCounter: Long,
        /** wStatusFlags5: bit 7 scripted movement, bit 5 joypad off. */
        private val flags5: Long,
        private val inBattle: Long,
        /** wObtainedBadges: bit 2, the Thunder Badge. */
        private val badges: Long,
        /** wCurMapTileset: OVERWORLD 0 / PLATEAU 23 (CheckIfInOutsideMap). */
        private val tileset: Long,
        /** wTownVisitedFlag: a bit per town map id 0..10. */
        private val townsVisited: Long,
        private val destination: Long,
        /** wStatusFlags6 (bit 2 a fly / dungeon warp under way, bit 3 BIT_FLY_WARP), then wStatusFlags7 (bit 7 BIT_USED_FLY). */
        private val flags6: Long,
        /** Yellow's Func_1510: Pikachu hidden for the flight (-1: Red / Blue have none). */
        private val pikachuFlags: Long,
        private val pikachuImage: Long,
        private val partyCount: Long,
        private val partyMoves: Long,
        private val curMap: Long,
        private val grassRate: Long,
        private val waterRate: Long,
        /** WildDataPointers, in bank [wildBank] with the data. */
        private val wildDataPointers: Int,
        override val signatures: List<Pair<Long, String>>,
        /** OpenPokemonCenterPC's bank (0x18; PureRGB's 0x33) and the wild data's (3; PureRGB's 0x2C). */
        private val pcBank: Int = 0x18,
        private val wildBank: Int = 0x03,
        /**
         * A game's own Fly list (Brown's BuildFlyLocationsList): (a bit of wTownVisitedFlag's 16, the destination it lists)
         * in its order; null = Red's, town map ids 0..10 by their own bits. [flyWarpMap]: a listed destination the pick
         * turns into another map (Brown's 0xD5, SENECA CAVERNS, flies to map 0x21).
         */
        private val flySlots: List<Pair<Int, Int>>? = null,
        private val flyWarpMap: Map<Int, Int> = emptyMap(),
        /** Maps FLY works on whatever their tileset (Brown's 64 / 7E / 83), and maps it never does (B2): its own outside check. */
        private val flyMaps: Set<Int> = emptySet(),
        private val noFlyMaps: Set<Int> = emptySet(),
        /** The PC's moves on the current box (Gen1BoxSwap.kt), where they're mapped. */
        private val boxCalls: Gen1BoxCalls? = null,
        /** The party order ([swapParty]): the retail carts, whose party lists are pokered's / pokeyellow's. */
        private val partySwap: Boolean = false,
        /** USE on the ITEMS tab (Gen1ItemUse.kt), where it's mapped. */
        private val itemCalls: Gen1ItemCalls? = null,
        /** wJoyIgnore: CD6B in every Western cart, the Japanese RAM's CD66. */
        private val joyIgnore: Long = 0xCD6BL,
        /** NAME_LENGTH: an OT name's / nickname's bytes in the party lists (11; the Japanese RAM's 6). */
        private val nameLength: Int = NAME_LENGTH,
        /** TRADE EVOLUTIONS' addresses; null = none on this cart. */
        override val tradeEvo: GbTradeEvo.Gen1? = null,
    ) : GbField() {
        private val flags7 = flags6 + 1

        override val swapsParty get() = partySwap

        /**
         * The party menu's SWITCH: what SwitchPartyMon_InitVarOrSwapData does (engine/menus/start_sub_menus.asm, the same
         * in Red / Blue and Yellow), written straight into the party's lists: the species entries, the 44-byte records,
         * the OT names and the nicknames (11 bytes each; Japanese Green's 6) of both slots. Gen 1 has no mail or anything else per slot. Only
         * where the bag's PC could open, refused if the party isn't what the companion showed; read back. The party
         * reaches the save at the next in-game save.
         */
        override fun swapParty(g: GameCalls, a: Int, keyA: Long, b: Int, keyB: Long): PartySwapResult {
            if (!partySwap) return PartySwapResult.FAILED
            if (u8(g, inBattle) != 0) return PartySwapResult.IN_BATTLE
            if (!free(g)) return PartySwapResult.NOT_NOW
            val n = u8(g, partyCount).coerceAtMost(PARTY_MAX)
            if (a == b || a !in 0 until n || b !in 0 until n) return PartySwapResult.FAILED
            val mons = partyCount + 8
            val ots = mons + PARTY_MAX * PARTY_MON_SIZE
            val nicks = ots + PARTY_MAX * nameLength
            fun key(i: Int) = gen1MonKey(g.read(mons + i * PARTY_MON_SIZE, PARTY_MON_SIZE), 0)
            if (key(a) != keyA || key(b) != keyB) return PartySwapResult.FAILED
            fun trade(base: Long, size: Int) {
                val x = g.read(base + a * size, size)
                val y = g.read(base + b * size, size)
                g.write(base + a * size, y)
                g.write(base + b * size, x)
            }
            trade(partyCount + 1, 1)
            trade(mons, PARTY_MON_SIZE)
            trade(ots, nameLength)
            trade(nicks, nameLength)
            return if (key(a) == keyB && key(b) == keyA) PartySwapResult.SWAPPED else PartySwapResult.FAILED
        }

        override val pcBox: GbBoxMoves? get() = boxCalls
        // The Japanese cart (6-byte names) saves its own way.
        override val gameSave: GbGameSave? by lazy {
            if (nameLength == NAME_LENGTH) Gen1GameSave(loopAfterWait, bankswitch, partyCount, playerId = curMap - 5) else null
        }
        override val bagUse: GbBagUse? get() = itemCalls
        /** The PC's items: wNumBoxItems is wNumBagItems + 0x21D in every retail cart (the carts with [itemCalls]). */
        override val pcItems: GbPcItems? by lazy { itemCalls?.let { Gen1PcItems(it, it.numBagItems + 0x21D) } }
        override fun pcFree(g: GameCalls) = free(g)
        /** Not in the link rooms (TRADE_CENTER, COLOSSEUM): the save would put the player back in one, alone. */
        override fun savesHere(g: GameCalls) = u8(g, curMap) !in 0xEF..0xF0

        override fun standOnMap(g: GameCalls) { put(g, tileset, u8(g, tileset) and 0x7F, 1, 1) }

        // wFontLoaded (right before wWalkCounter in every cart) bit 0: a text box is up. The games without an EXPAND
        // scene (the European Yellows, Red / Blue) have only these to go by.
        // The title's main menu and its CONTINUE window pass all of those: the map is the field's only once its header
        // is loaded. Init clears WRAM (the title screen: no map, height and width 0), LoadSAV brings the save's
        // wCurMapTileset with bit 7 (BIT_NO_PREVIOUS_MAP) set, and LoadMapHeader clears it as the overworld takes the map.
        private fun free(g: GameCalls): Boolean {
            val walk = u8(g, walkCounter); val font = u8(g, walkCounter - 1); val joy = u8(g, joyIgnore)
            val f5 = u8(g, flags5); val battle = u8(g, inBattle); val f6 = u8(g, flags6)
            val map = g.read(tileset, 3).map { it.toInt() and 0xFF }   // wCurMapTileset, wCurMapHeight, wCurMapWidth
            val onMap = map[0] and 0x80 == 0 && map[1] != 0 && map[2] != 0
            return onMap && walk == 0 && font and 1 == 0 && joy == 0 && f5 and 0xA0 == 0 && battle == 0 && f6 and 0x1C == 0 ||
                refused("gb field busy: map ${map.joinToString(" ") { it.toString(16) }} walk $walk font ${font.toString(16)} joy ${joy.toString(16)} flags5 ${f5.toString(16)} battle $battle flags6 ${f6.toString(16)}")
        }

        override fun openPc(g: GameCalls): ItemUseResult {
            if (!free(g)) return ItemUseResult.NOT_NOW
            return if (g.gbCallAt(loopAfterWait, bankswitch, 0, pcBank, pcRoutine)) ItemUseResult.USED else ItemUseResult.NOT_NOW
        }

        private fun flyer(g: GameCalls): Int {
            val n = u8(g, partyCount).coerceAtMost(6)
            return (0 until n).firstOrNull { i ->
                g.read(partyMoves + i * PARTY_MON_SIZE, 4).any { (it.toInt() and 0xFF) == FLY_MOVE_ID }
            } ?: if (HmFree.active && n > 0) 0 else -1   // NO HMS NEEDED: the lead (Gen 1 has no eggs)
        }

        override fun flyTargets(g: GameCalls): FlyTargets {
            if (!free(g)) return FlyTargets(FlyResult.NOT_NOW)
            if (u8(g, badges) and 0x04 == 0) return FlyTargets(FlyResult.NO_BADGE)
            val map = u8(g, curMap)
            if (map in noFlyMaps || map !in flyMaps && u8(g, tileset) !in setOf(0, 23)) return FlyTargets(FlyResult.CANT_FLY_HERE)
            val slot = flyer(g).takeIf { it >= 0 } ?: return FlyTargets(FlyResult.NO_FLYER)
            val v = g.read(townsVisited, 2).let { (it[0].toInt() and 0xFF) or ((it[1].toInt() and 0xFF) shl 8) }
            // BuildFlyLocationsList's order: the town map ids (or the game's own list), visited ones only.
            val listed = flySlots?.filter { (bit, _) -> v shr bit and 1 != 0 }?.map { it.second }
                ?: (0 until NUM_CITY_MAPS).filter { v shr it and 1 != 0 }
            return FlyTargets(FlyResult.OK, listed, slot)
        }

        private var pikachuBefore: Pair<Int, Int>? = null

        override fun fly(mapsec: Int, targets: FlyTargets, g: GameCalls): FlyResult {
            val now = flyTargets(g)
            if (now.result != FlyResult.OK) return now.result
            if (mapsec !in now.destinations) return FlyResult.FAILED
            put(g, destination, flyWarpMap[mapsec] ?: mapsec)
            if (pikachuFlags >= 0) {
                pikachuBefore = u8(g, pikachuFlags) to u8(g, pikachuImage)
                put(g, pikachuFlags, pikachuBefore!!.first or 0x80)
                put(g, pikachuImage, 0xFF)
            }
            put(g, flags7, u8(g, flags7) or 0x80)
            put(g, flags6, u8(g, flags6) or 0x08)
            return FlyResult.OK
        }

        override fun taken(g: GameCalls): Boolean {
            val f6 = u8(g, flags6)
            // HandleFlyWarpOrDungeonWarp sets bit 2 on its way; bit 3 still alone = the loop never came by.
            if (f6 and 0x08 == 0 || f6 and 0x04 != 0) return true
            put(g, flags6, f6 and 0x08.inv())
            put(g, flags7, u8(g, flags7) and 0x80.inv())
            if (pikachuFlags >= 0) pikachuBefore?.let { (flags, image) -> put(g, pikachuFlags, flags); put(g, pikachuImage, image) }
            return false
        }

        // wGrassRate shares its bytes with a link battle's enemy name (and the old man's catch copies the player's
        // name over it): only out of battle.
        override fun holdWild(g: GameCalls) {
            if (u8(g, inBattle) != 0) return
            if (u8(g, grassRate) != 0) put(g, grassRate, 0)
            if (u8(g, waterRate) != 0) put(g, waterRate, 0)
        }

        /** WILD PIN ([GbWildPin.gen1]): wCurMap and wIsInBattle. */
        val curMapAt: Long get() = curMap
        val inBattleAt: Long get() = inBattle

        /** Map [map]'s grass (or [water]) slots as LoadWildData copies them: their WRAM address (wGrassMons / wWaterMons)
         * and the ROM's 20 bytes; null where the map has none. */
        fun wildSlots(rom: (Long, Int) -> ByteArray?, map: Int, water: Boolean): Pair<Long, ByteArray>? {
            val p = rom(wildBank * 0x4000L + (wildDataPointers - 0x4000) + 2 * map, 2) ?: return null
            val ptr = (p[0].toInt() and 0xFF) or ((p[1].toInt() and 0xFF) shl 8)
            if (ptr !in 0x4000..0x7FFF) return null
            val data = rom(wildBank * 0x4000L + (ptr - 0x4000), 42) ?: return null
            val grass = data[0].toInt() and 0xFF
            val w = if (grass != 0) 21 else 1
            return if (!water) {
                if (grass == 0) null else (grassRate + 1) to data.copyOfRange(1, 21)
            } else {
                if (data[w].toInt() and 0xFF == 0 || w + 21 > data.size) null else (waterRate + 1) to data.copyOfRange(w + 1, w + 21)
            }
        }

        /** LoadWildData's rates for the current map, unless the game has some there already. */
        override fun releaseWild(g: GameCalls): Boolean {
            if (u8(g, inBattle) != 0 || !free(g)) return false
            if (u8(g, grassRate) != 0 || u8(g, waterRate) != 0) return true
            val map = u8(g, curMap)
            val p = g.rom(wildBank * 0x4000L + (wildDataPointers - 0x4000) + 2 * map, 2) ?: return false
            val ptr = (p[0].toInt() and 0xFF) or ((p[1].toInt() and 0xFF) shl 8)
            if (ptr !in 0x4000..0x7FFF) return true
            val data = g.rom(wildBank * 0x4000L + (ptr - 0x4000), 22) ?: return false
            val grass = data[0].toInt() and 0xFF
            val water = data[if (grass != 0) 21 else 1].toInt() and 0xFF
            if (grass != 0) put(g, grassRate, grass)
            if (water != 0) put(g, waterRate, water)
            return true
        }

        override fun tradeTargets(g: GameCalls): Map<Long, Int> = tradeEvo?.targets(g, partyCount).orEmpty()

        override fun tradeEvolve(slot: Int, key: Long, g: GameCalls): TradeEvoResult {
            val t = tradeEvo ?: return TradeEvoResult.FAILED
            if (!free(g)) return TradeEvoResult.NOT_NOW
            if (slot !in 0 until u8(g, partyCount).coerceAtMost(6)) return TradeEvoResult.MOVED
            if (gen1MonKey(g.read(partyCount + 8 + slot * PARTY_MON_SIZE, PARTY_MON_SIZE), 0) != key) return TradeEvoResult.MOVED
            if (t.targets(g, partyCount)[key] == null) return TradeEvoResult.NO_EVOLUTION
            if (!g.write(t.stub, t.helper(slot, bankswitch))) return TradeEvoResult.FAILED
            return if (g.gbCallAt(loopAfterWait, t.stub.toInt(), 0, 0, 0)) TradeEvoResult.EVOLVING else TradeEvoResult.NOT_NOW
        }

        private companion object {
            const val PARTY_MON_SIZE = 44
            const val PARTY_MAX = 6
            const val NAME_LENGTH = 11
            const val NUM_CITY_MAPS = 11
        }
    }

    /** Crystal's engine: the addresses a game keeps them at. */
    open class CrystalEngine(
        private val cfg: Gen2Config,
        /** wMapReentryScriptQueueFlag, then Bank, Address (lo, hi). */
        private val QUEUE: Long,
        /** PCScript (the standard script every PC runs). */
        private val PC_SCRIPT: Int,
        /** FlyFunction.FlyScript. */
        private val FLY_SCRIPT: Int,
        private val SCRIPT_RUNNING: Long,
        /** MAPEVENTS_ON 0. */
        private val MAP_EVENT_STATUS: Long,
        private val VISITED_SPAWNS: Long,
        /** bit 5: ENGINE_STORMBADGE. */
        private val JOHTO_BADGES: Long,
        /** TOWN 1, ROUTE 2: CheckOutdoorMap. */
        private val ENVIRONMENT: Long,
        private val PARTY_MON1_MOVES: Long,
        /** wWildEncounterCooldown. */
        private val COOLDOWN: Long,
        private val FLYPOINTS: Long,
        override val signatures: List<Pair<Long, String>>,
        /** wDefaultSpawnpoint (Gold / Silver keep it in bank 0). */
        private val DEFAULT_SPAWN: Long = wramx(1, 0xD001),
        /** PCScript's bank (Gold / Silver's 0x40). */
        private val PC_SCRIPT_BANK: Int = 0x2F,
        /** KANTO_LANDMARK (Gold / Silver have one Johto landmark fewer: 46). */
        private val KANTO_LANDMARK: Int = 47,
        /** The PC's moves on the current box (Gen2BoxSwap.kt), where they're mapped. */
        val boxCalls: Gen2BoxCalls? = null,
        /** USE on the ITEMS tab (Gen2ItemUse.kt), where it's mapped. */
        val itemCalls: Gen2ItemCalls? = null,
        /**
         * wStatusFlags2 (bit 2: the Bug-Catching Contest's timer; the contest hides all but the lead, ContestDropOffMons,
         * and its START menu has no SAVE) and wLinkMode: no PC there. Null = not mapped.
         */
        private val STATUS_FLAGS2: Long? = null,
        private val LINK_MODE: Long? = null,
        /** TRADE EVOLUTIONS' addresses; null = none in this game. */
        override val tradeEvo: GbTradeEvo.Gen2? = null,
        /**
         * wCurPartyMon: the party menu leaves the flyer there, and the Fly script's animation draws that Pokémon's icon
         * (FlyFunction_InitGFX). Queued from the field it held whatever was last picked: a garbled sprite all flight.
         * Null = not mapped (the flight keeps the game's last pick).
         */
        private val CUR_PARTY_MON: Long? = wramx(1, 0xD109),
        /** wStepCount, which CountStep raises a step at a time ([hatchSoon]); null = QUICK HATCH isn't mapped here. */
        private val STEP_COUNT: Long? = null,
        override val gameSave: GbGameSave? = boxCalls?.gameSave,
    ) : GbField() {
        private val BATTLE_MODE = cfg.battleMode
        private val PARTY_COUNT = cfg.partyCount          // then wPartySpecies
        private val FLY_SCRIPT_BANK = 0x03
        private val PARTY_MON_SIZE = 0x30
        private val EGG = cfg.egg
        /** party_struct's MON_HAPPINESS: an Egg's cycles left. */
        private val HAPPINESS = 0x1B
        /** The wStepCount DoEggStep runs on. */
        private val EGG_STEP = 0x80
        private val COUNT_STEP_BANK = 0x25
        private val KANTO_FLYPOINT = 12
        private val SPAWN_INDIGO = 13
        private val MAPSTATUS_HANDLE = 2

        override fun standOnMap(g: GameCalls) { put(g, MAP_EVENT_STATUS - 1, MAPSTATUS_HANDLE) }

        // wMapStatus (right before wMapEventStatus in pokecrystal's and pokegold's WRAM) is MAPSTATUS_HANDLE (2) only while
        // the overworld loop runs the map: the title, the main menu and the CONTINUE window leave it 0 (or WRAM's
        // fill), a map being entered has START / ENTER. The others pass on those screens too.
        private fun free(g: GameCalls): Boolean {
            val script = u8(g, SCRIPT_RUNNING); val event = u8(g, MAP_EVENT_STATUS); val battle = u8(g, BATTLE_MODE)
            val queue = u8(g, QUEUE); val status2 = STATUS_FLAGS2?.let { u8(g, it) } ?: 0; val link = LINK_MODE?.let { u8(g, it) } ?: 0
            val map = u8(g, MAP_EVENT_STATUS - 1)
            return map == MAPSTATUS_HANDLE && script == 0 && event == 0 && battle == 0 && queue == 0 && status2 and 0x04 == 0 && link == 0 ||
                refused("gb field busy: map $map script $script event $event battle $battle queue $queue status2 ${status2.toString(16)} link $link")
        }

        private fun queue(g: GameCalls, bank: Int, addr: Int) {
            put(g, QUEUE + 1, bank, addr and 0xFF, addr shr 8)
            put(g, QUEUE, 1)
        }

        override fun openPc(g: GameCalls): ItemUseResult {
            if (!free(g)) return ItemUseResult.NOT_NOW
            queue(g, PC_SCRIPT_BANK, PC_SCRIPT)
            return ItemUseResult.USED
        }

        override val pcBox: GbBoxMoves? by lazy { boxCalls?.let { Gen2BoxMoves(it, cfg) } }
        override fun pcFree(g: GameCalls) = free(g)

        /** A PC move ([boxCalls]) where the bag's PC could open: NOT_NOW otherwise. */
        fun boxMove(g: GameCalls, move: (Gen2BoxCalls, Gen2Config) -> BoxSwapResult): BoxSwapResult {
            val calls = boxCalls ?: return BoxSwapResult.FAILED
            return if (!free(g)) BoxSwapResult.NOT_NOW else move(calls, cfg)
        }

        override val swapsParty get() = boxCalls != null
        override fun partySwapMatches(rom: (Long, Int) -> ByteArray?) = boxCalls?.switchMatches(rom) == true

        /** The party menu's SWITCH ([Gen2BoxCalls.swapParty]) where the bag's PC could open: NOT_NOW otherwise. */
        override fun swapParty(g: GameCalls, a: Int, keyA: Long, b: Int, keyB: Long): PartySwapResult {
            val calls = boxCalls ?: return PartySwapResult.FAILED
            if (u8(g, BATTLE_MODE) != 0) return PartySwapResult.IN_BATTLE
            return if (!free(g)) PartySwapResult.NOT_NOW else calls.swapParty(g, cfg, a, keyA, b, keyB)
        }

        /** CHANGE BOX ([Gen2BoxCalls.changeBox]: a box change saves the game) where the bag's PC could open: NOT_NOW otherwise. */
        fun changeBox(g: GameCalls, to: Int): BoxChangeResult {
            val calls = boxCalls ?: return BoxChangeResult.FAILED
            return if (!free(g)) BoxChangeResult.NOT_NOW else calls.changeBox(g, to)
        }

        override val bagUse: GbBagUse? by lazy { itemCalls?.let { Gen2BagUse(it, cfg) } }
        override val pcItems: GbPcItems? by lazy { itemCalls?.takeIf { cfg.numPcItems >= 0 }?.let { Gen2PcItems(it, cfg) } }

        /** USE's party pick ([itemCalls]) where the bag's PC could open: NOT_NOW otherwise. */
        override fun itemTargets(g: GameCalls, itemId: Int): PartyTargets {
            val calls = itemCalls ?: return PartyTargets(ItemUseResult.FAILED)
            return if (!free(g)) PartyTargets(ItemUseResult.NOT_NOW) else calls.targets(g, cfg, itemId)
        }

        /** USE of [itemId]: a Repel, the BICYCLE, a rod or a field item on the spot, a TM or an item with its own screen in the
         * game ([target] null), anything else on [target]. NOT_NOW off the free field. */
        override fun useItem(g: GameCalls, itemId: Int, target: PartyTarget?, moveIndex: Int): ItemUseOutcome {
            val calls = itemCalls ?: return ItemUseOutcome(ItemUseResult.FAILED)
            if (!free(g)) return ItemUseOutcome(ItemUseResult.NOT_NOW)
            if (calls.onTheSpot(itemId) || calls.fieldEffect(itemId)) {
                val (bank, addr) = (if (calls.onTheSpot(itemId)) calls.onTheSpot(g, itemId) else calls.fieldEffect(g, cfg, itemId))
                    ?: return ItemUseOutcome(ItemUseResult.FAILED)
                queue(g, bank, addr)
                return ItemUseOutcome(ItemUseResult.USED)
            }
            if (calls.inGame(itemId)) return calls.openInGame(g, cfg, itemId)
            return if (target == null) calls.useRepel(g, cfg, itemId) else calls.useOn(g, cfg, itemId, target, moveIndex)
        }

        override fun givesItems(rom: (Long, Int) -> ByteArray?) = itemCalls?.let { it.codeMatches(rom) && it.giveMatches(rom) } == true
        override fun givable(itemId: Int) = itemCalls?.givable(itemId) == true

        /** GIVE / TAKE's party pick and moves ([itemCalls]) where the bag's PC could open: NOT_NOW otherwise. */
        override fun giveTargets(g: GameCalls, itemId: Int): PartyTargets {
            val calls = itemCalls ?: return PartyTargets(ItemUseResult.FAILED)
            return if (!free(g)) PartyTargets(ItemUseResult.NOT_NOW) else calls.giveTargets(g, cfg, itemId)
        }
        override fun giveItem(g: GameCalls, itemId: Int, target: PartyTarget): ItemUseOutcome {
            val calls = itemCalls ?: return ItemUseOutcome(ItemUseResult.FAILED)
            return if (!free(g)) ItemUseOutcome(ItemUseResult.NOT_NOW) else calls.give(g, cfg, itemId, target)
        }
        override fun heldItems(g: GameCalls): PartyTargets = itemCalls?.heldItems(g, cfg) ?: PartyTargets(ItemUseResult.FAILED)
        override fun takeItem(g: GameCalls, target: PartyTarget): ItemUseOutcome {
            val calls = itemCalls ?: return ItemUseOutcome(ItemUseResult.FAILED)
            return if (!free(g)) ItemUseOutcome(ItemUseResult.NOT_NOW) else calls.take(g, cfg, target)
        }

        override fun taken(g: GameCalls): Boolean {
            if (u8(g, QUEUE) == 0) return true
            put(g, QUEUE, 0)
            return false
        }

        private fun flyer(g: GameCalls): Int {
            val n = u8(g, PARTY_COUNT).coerceAtMost(6)
            val species = g.read(PARTY_COUNT + 1, 6)
            return (0 until n).firstOrNull { i ->
                (species[i].toInt() and 0xFF) != EGG &&
                    g.read(PARTY_MON1_MOVES + i * PARTY_MON_SIZE, 4).any { (it.toInt() and 0xFF) == FLY_MOVE_ID }
            } ?: if (HmFree.active) (0 until n).firstOrNull { (species[it].toInt() and 0xFF) != EGG } ?: -1 else -1   // NO HMS NEEDED
        }

        private fun visited(g: GameCalls, spawn: Int) = u8(g, VISITED_SPAWNS + spawn / 8) shr (spawn % 8) and 1 != 0

        /** The Fly map's points as (landmark, spawn), the ROM's own Flypoints table: Johto's, then Kanto's. */
        private fun flypoints(g: GameCalls): List<Pair<Int, Int>> {
            val raw = g.rom(FLYPOINTS, 64) ?: return emptyList()
            return (0 until 32).map { (raw[2 * it].toInt() and 0xFF) to (raw[2 * it + 1].toInt() and 0xFF) }.takeWhile { it.first != 0xFF }
        }

        /** FlyMap's choice of map: Kanto's points from a Kanto landmark once Indigo Plateau is visited, else Johto's. */
        private fun shownPoints(g: GameCalls): List<Pair<Int, Int>> {
            val map = g.read(cfg.mapGroup, 2)
            val backup = g.read(cfg.backupMapGroup, 2)
            val landmark = gen2Landmark(cfg, map[0].toInt() and 0xFF, map[1].toInt() and 0xFF, backup[0].toInt() and 0xFF, backup[1].toInt() and 0xFF)
            val points = flypoints(g)
            return if (landmark >= KANTO_LANDMARK && visited(g, SPAWN_INDIGO)) points.drop(KANTO_FLYPOINT) else points.take(KANTO_FLYPOINT)
        }

        override fun flyTargets(g: GameCalls): FlyTargets {
            if (!free(g)) return FlyTargets(FlyResult.NOT_NOW)
            if (u8(g, JOHTO_BADGES) and 0x20 == 0) return FlyTargets(FlyResult.NO_BADGE)
            if (u8(g, ENVIRONMENT) !in 1..2) return FlyTargets(FlyResult.CANT_FLY_HERE)
            val slot = flyer(g).takeIf { it >= 0 } ?: return FlyTargets(FlyResult.NO_FLYER)
            return FlyTargets(FlyResult.OK, shownPoints(g).filter { visited(g, it.second) }.map { it.first }, slot)
        }

        override fun fly(mapsec: Int, targets: FlyTargets, g: GameCalls): FlyResult {
            val now = flyTargets(g)
            if (now.result != FlyResult.OK) return now.result
            val spawn = shownPoints(g).firstOrNull { it.first == mapsec && visited(g, it.second) }?.second ?: return FlyResult.FAILED
            put(g, DEFAULT_SPAWN, spawn)
            CUR_PARTY_MON?.let { put(g, it, now.flyerSlot) }
            // The Fly script's reloadmappart redraws the screen at the BG map's anchor: after a few steps on the field that
            // is still where the last menu left it, so the picture jumped by the steps walked with a blank strip at its
            // edge. The party menu's way in reanchors first; so do we (ReanchorMap, as SELECT's item use does).
            itemCalls?.reanchor(g)
            queue(g, FLY_SCRIPT_BANK, FLY_SCRIPT)
            return FlyResult.OK
        }

        // A step meets nothing while the cooldown is still 2 or more when it's counted down.
        override fun tradeTargets(g: GameCalls): Map<Long, Int> = tradeEvo?.targets(g, PARTY_COUNT).orEmpty()

        override fun tradeEvolve(slot: Int, key: Long, g: GameCalls): TradeEvoResult {
            val t = tradeEvo ?: return TradeEvoResult.FAILED
            if (!free(g)) return TradeEvoResult.NOT_NOW
            if (slot !in 0 until u8(g, PARTY_COUNT).coerceAtMost(6)) return TradeEvoResult.MOVED
            if (gen2MonKey(g.read(PARTY_COUNT + 8 + slot * PARTY_MON_SIZE, PARTY_MON_SIZE), 0) != key) return TradeEvoResult.MOVED
            if (t.targets(g, PARTY_COUNT)[key] == null) return TradeEvoResult.NO_EVOLUTION
            if (!g.write(t.script.toLong(), t.queuedScript(slot))) return TradeEvoResult.FAILED
            queue(g, 0x01, t.script)   // the script is in WRAM: any bank reads it
            return TradeEvoResult.EVOLVING
        }

        override fun holdWild(g: GameCalls) {
            if (u8(g, COOLDOWN) < 3) put(g, COOLDOWN, 5)
        }

        override val quickHatch get() = STEP_COUNT != null

        /** CountStep's `ld hl, wStepCount; inc [hl]` and, a farcall later, `ld a, [wStepCount]; cp $80; jr nz` somewhere in the
         * cart: every language's build of this engine that keeps wStepCount where [STEP_COUNT] says. */
        override fun hatchMatches(rom: (Long, Int) -> ByteArray?): Boolean {
            val steps = STEP_COUNT ?: return false
            val lo = (steps and 0xFF).toByte(); val hi = (steps shr 8 and 0xFF).toByte()
            val inc = byteArrayOf(0x21, lo, hi, 0x34)
            val check = byteArrayOf(0xFA.toByte(), lo, hi, 0xFE.toByte(), EGG_STEP.toByte(), 0x20)
            // CountStep's bank in every retail cart (engine/overworld/events.asm): one bank read, not the whole cart on the UI thread.
            rom(COUNT_STEP_BANK * 0x4000L, 0x4000)?.let { b ->
                for (i in 0 until b.size - 32) {
                    if (!inc.indices.all { b[i + it] == inc[it] }) continue
                    if ((i + 4 until i + 20).any { j -> check.indices.all { b[j + it] == check[it] } }) return true
                }
            }
            return false
        }

        /**
         * QUICK HATCH. CountStep (engine/overworld/events.asm) runs on each step the player takes and, the step wStepCount
         * reaches 0x80, calls DoEggStep (engine/pokemon/breeding.asm): it walks the party in order and takes one off each
         * Egg's cycles (its happiness byte), stopping at the first that reaches 0; then OverworldHatchEgg / HatchEggs hatch
         * every Egg at 0, with the game's own scene and nickname question. So the Egg's cycles go to 1 and wStepCount to
         * 0x7F: the next counted step hatches it. The Eggs ahead of it lose their cycle early, those after it keep theirs.
         * An Egg ahead at 1 would reach 0 first and stop the walk (this one would wait 256 steps), and one at 0 would wrap
         * to 255: HATCH refuses then ([HatchResult.EGG_AHEAD]).
         */
        override fun hatchSoon(g: GameCalls, slot: Int, key: Long): HatchResult {
            val steps = STEP_COUNT ?: return HatchResult.FAILED
            if (!free(g)) return HatchResult.NOT_NOW
            val count = u8(g, PARTY_COUNT).coerceAtMost(6)
            if (slot !in 0 until count) return HatchResult.MOVED
            val mons = PARTY_COUNT + 8
            val record = mons + slot * PARTY_MON_SIZE
            if (gen2MonKey(g.read(record, PARTY_MON_SIZE), 0) != key) return HatchResult.MOVED
            val species = g.read(PARTY_COUNT + 1, 6)
            if ((species[slot].toInt() and 0xFF) != EGG) return HatchResult.NOT_EGG
            for (i in 0 until slot) {
                if ((species[i].toInt() and 0xFF) == EGG && u8(g, mons + i * PARTY_MON_SIZE + HAPPINESS) <= 1) return HatchResult.EGG_AHEAD
            }
            put(g, record + HAPPINESS, 1)
            put(g, steps, EGG_STEP - 1)
            return if (u8(g, record + HAPPINESS) == 1 && u8(g, steps) == EGG_STEP - 1) HatchResult.HATCHING else HatchResult.FAILED
        }
    }

    /** Pokémon Crystal (rev 0, rev 1, Australia: one set of addresses): pret/pokecrystal's symbols. */
    object Crystal : CrystalEngine(
        cfg = GEN2_CRYSTAL,
        QUEUE = wramx(1, 0xD45C), PC_SCRIPT = 0x41A9, FLY_SCRIPT = 0x4AA3, SCRIPT_RUNNING = wramx(1, 0xD438),
        MAP_EVENT_STATUS = wramx(1, 0xD433), VISITED_SPAWNS = wramx(1, 0xDCA5), JOHTO_BADGES = wramx(1, 0xD857),
        ENVIRONMENT = wramx(1, 0xD19A), PARTY_MON1_MOVES = wramx(1, 0xDCE1), COOLDOWN = wramx(1, 0xD452), STEP_COUNT = wramx(1, 0xDC73),
        FLYPOINTS = 0x24 * 0x4000L + (0x5C5E - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x7C30 - 0x4000) to "fa5cd4a7c8215ed42a666ffa5dd4cd1f", // RunMemScript
            0x2F * 0x4000L + (0x41A9 - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4AA3 - 0x4000) to "7c0e0016300f3500",                // the Fly script's first commands
            0x25 * 0x4000L + (0x68C7 - 0x4000) to "2152d47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5C5E - 0x4000) to "010e030f",                         // Flypoints: NEW BARK, CHERRYGROVE
        ),
        boxCalls = GEN2_BOX_CALLS_CRYSTAL,
        itemCalls = GEN2_ITEM_CALLS_CRYSTAL,
        STATUS_FLAGS2 = wramx(1, 0xD84D), LINK_MODE = 0xC2DCL,
        tradeEvo = GB_TRADE_EVO_CRYSTAL,
    )

    /** German Crystal (Kristall): English Crystal's RAM and scripts, its Flypoints table 0x1E later. */
    object CrystalDe : CrystalEngine(
        cfg = GEN2_CRYSTAL_DE,
        QUEUE = wramx(1, 0xD45C), PC_SCRIPT = 0x41A9, FLY_SCRIPT = 0x4AA3, SCRIPT_RUNNING = wramx(1, 0xD438),
        MAP_EVENT_STATUS = wramx(1, 0xD433), VISITED_SPAWNS = wramx(1, 0xDCA5), JOHTO_BADGES = wramx(1, 0xD857),
        ENVIRONMENT = wramx(1, 0xD19A), PARTY_MON1_MOVES = wramx(1, 0xDCE1), COOLDOWN = wramx(1, 0xD452), STEP_COUNT = wramx(1, 0xDC73),
        FLYPOINTS = 0x24 * 0x4000L + (0x5C7C - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x7C31 - 0x4000) to "fa5cd4a7c8215ed42a666ffa5dd4cd09", // RunMemScript
            0x2F * 0x4000L + (0x41A9 - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4AA3 - 0x4000) to "7c0e0000300f3500",                // the Fly script's first commands
            0x25 * 0x4000L + (0x68C7 - 0x4000) to "2152d47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5C7C - 0x4000) to "010e030f",                         // Flypoints: NEUBORKIA, ROSALIA CITY
        ),
        boxCalls = GEN2_BOX_CALLS_CRYSTAL_DE,
        itemCalls = GEN2_ITEM_CALLS_CRYSTAL_DE,
        STATUS_FLAGS2 = wramx(1, 0xD84D), LINK_MODE = 0xC2DCL,
    )

    /**
     * Gold and Silver (USA / Europe), pret/pokegold's symbols (its `symbols` branch, 2026-11-18): Crystal's way in - the same
     * RunMemScript queue, PCScript and FlyFunction.FlyScript, CheckWildEncounterCooldown - at their own addresses; PCScript in
     * bank 0x40, wDefaultSpawnpoint in bank 0, the Kanto landmarks from 46. Silver's Fly script sits 2 bytes before Gold's.
     * [boxCalls]: the PC moves on the current box (Gen2BoxSwap.kt); [itemCalls]: the bag's USE (Gen2ItemUse.kt).
     */
    open class GoldSilver(
        cfg: Gen2Config, flyScript: Int, runMemScript: Int = 0x7A61, flypoints: Int = 0x5BCC,
        runMemScriptCall: String = "48", flyText: String = "0a", boxCalls: Gen2BoxCalls? = null, itemCalls: Gen2ItemCalls? = null,
        tradeEvo: GbTradeEvo.Gen2? = null,
    ) : CrystalEngine(
        cfg = cfg,
        QUEUE = wramx(1, 0xD183), PC_SCRIPT = 0x4145, FLY_SCRIPT = flyScript, SCRIPT_RUNNING = wramx(1, 0xD15F),
        MAP_EVENT_STATUS = wramx(1, 0xD15A), VISITED_SPAWNS = wramx(1, 0xD9EE), JOHTO_BADGES = wramx(1, 0xD57C),
        ENVIRONMENT = wramx(1, 0xD083), PARTY_MON1_MOVES = wramx(1, 0xDA2C), COOLDOWN = wramx(1, 0xD179), STEP_COUNT = wramx(1, 0xD9BD),
        FLYPOINTS = 0x24 * 0x4000L + (flypoints - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (runMemScript - 0x4000) to "fa83d1a7c82185d12a666ffa84d1cd$runMemScriptCall", // RunMemScript
            0x40 * 0x4000L + (0x4145 - 0x4000) to "470f1c00499084",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (flyScript - 0x4000) to "7b0e00${flyText}310f3400",             // the Fly script's first commands
            0x25 * 0x4000L + (0x67F4 - 0x4000) to "2179d17ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (flypoints - 0x4000) to "010e030f",                         // Flypoints: NEW BARK, CHERRYGROVE
        ),
        DEFAULT_SPAWN = 0xCEEC, PC_SCRIPT_BANK = 0x40, KANTO_LANDMARK = 46, boxCalls = boxCalls, itemCalls = itemCalls,
        STATUS_FLAGS2 = wramx(1, 0xD572), LINK_MODE = wramx(1, 0xD042), tradeEvo = tradeEvo,
        CUR_PARTY_MON = wramx(1, 0xD005),
    )

    object Gold : GoldSilver(GEN2_GOLD, 0x4AC2, boxCalls = GEN2_BOX_CALLS_GOLD, itemCalls = GEN2_ITEM_CALLS_GOLD,
        tradeEvo = GB_TRADE_EVO_GOLD_SILVER)
    object Silver : GoldSilver(GEN2_SILVER, 0x4AC0, boxCalls = GEN2_BOX_CALLS_SILVER, itemCalls = GEN2_ITEM_CALLS_SILVER,
        tradeEvo = GB_TRADE_EVO_GOLD_SILVER)

    /** German Gold / Silver (Goldene / Silberne Edition): English's RAM, scripts and Fly script, RunMemScript 0x1F later and
     * the Flypoints table 0x31 later (bank 0x24). */
    object GoldDe : GoldSilver(GEN2_GOLD_DE, 0x4AC2, runMemScript = 0x7A80, flypoints = 0x5BFD, runMemScriptCall = "75", flyText = "37",
        boxCalls = GEN2_BOX_CALLS_GOLD_DE, itemCalls = GEN2_ITEM_CALLS_GOLD_DE)
    object SilverDe : GoldSilver(GEN2_SILVER_DE, 0x4AC0, runMemScript = 0x7A80, flypoints = 0x5BFD, runMemScriptCall = "75", flyText = "37",
        boxCalls = GEN2_BOX_CALLS_SILVER_DE, itemCalls = GEN2_ITEM_CALLS_SILVER_DE)

    /** French, Italian and Spanish Crystal / Gold / Silver: English's RAM and scripts (German's code), RunMemScript, the Fly
     * script and Flypoints at each cart's own place. */
    object CrystalFr : CrystalEngine(
        cfg = GEN2_CRYSTAL_FR,
        QUEUE = wramx(1, 0xD45C), PC_SCRIPT = 0x41A9, FLY_SCRIPT = 0x4A72, SCRIPT_RUNNING = wramx(1, 0xD438),
        MAP_EVENT_STATUS = wramx(1, 0xD433), VISITED_SPAWNS = wramx(1, 0xDCA5), JOHTO_BADGES = wramx(1, 0xD857),
        ENVIRONMENT = wramx(1, 0xD19A), PARTY_MON1_MOVES = wramx(1, 0xDCE1), COOLDOWN = wramx(1, 0xD452), STEP_COUNT = wramx(1, 0xDC73),
        FLYPOINTS = 0x24 * 0x4000L + (0x5C75 - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x7C31 - 0x4000) to "fa5cd4a7c8215ed42a666ffa5dd4cd00", // RunMemScript
            0x2F * 0x4000L + (0x41A9 - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4A72 - 0x4000) to "7c0e0003300f3500",                // the Fly script's first commands
            0x25 * 0x4000L + (0x68C7 - 0x4000) to "2152d47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5C75 - 0x4000) to "010e030f",                         // Flypoints: the first two towns
        ),
        boxCalls = GEN2_BOX_CALLS_CRYSTAL_FR,
        itemCalls = GEN2_ITEM_CALLS_CRYSTAL_FR,
        STATUS_FLAGS2 = wramx(1, 0xD84D), LINK_MODE = 0xC2DCL,
    )
    object CrystalIt : CrystalEngine(
        cfg = GEN2_CRYSTAL_IT,
        QUEUE = wramx(1, 0xD45C), PC_SCRIPT = 0x41A9, FLY_SCRIPT = 0x4AA4, SCRIPT_RUNNING = wramx(1, 0xD438),
        MAP_EVENT_STATUS = wramx(1, 0xD433), VISITED_SPAWNS = wramx(1, 0xDCA5), JOHTO_BADGES = wramx(1, 0xD857),
        ENVIRONMENT = wramx(1, 0xD19A), PARTY_MON1_MOVES = wramx(1, 0xDCE1), COOLDOWN = wramx(1, 0xD452), STEP_COUNT = wramx(1, 0xDC73),
        FLYPOINTS = 0x24 * 0x4000L + (0x5C70 - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x7C2F - 0x4000) to "fa5cd4a7c8215ed42a666ffa5dd4cd01", // RunMemScript
            0x2F * 0x4000L + (0x41A9 - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4AA4 - 0x4000) to "7c0e0004300f3500",                // the Fly script's first commands
            0x25 * 0x4000L + (0x68C7 - 0x4000) to "2152d47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5C70 - 0x4000) to "010e030f",                         // Flypoints: the first two towns
        ),
        boxCalls = GEN2_BOX_CALLS_CRYSTAL_IT,
        itemCalls = GEN2_ITEM_CALLS_CRYSTAL_IT,
        STATUS_FLAGS2 = wramx(1, 0xD84D), LINK_MODE = 0xC2DCL,
    )
    object CrystalEs : CrystalEngine(
        cfg = GEN2_CRYSTAL_ES,
        QUEUE = wramx(1, 0xD45C), PC_SCRIPT = 0x41A9, FLY_SCRIPT = 0x4A71, SCRIPT_RUNNING = wramx(1, 0xD438),
        MAP_EVENT_STATUS = wramx(1, 0xD433), VISITED_SPAWNS = wramx(1, 0xDCA5), JOHTO_BADGES = wramx(1, 0xD857),
        ENVIRONMENT = wramx(1, 0xD19A), PARTY_MON1_MOVES = wramx(1, 0xDCE1), COOLDOWN = wramx(1, 0xD452), STEP_COUNT = wramx(1, 0xDC73),
        FLYPOINTS = 0x24 * 0x4000L + (0x5C86 - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x7C29 - 0x4000) to "fa5cd4a7c8215ed42a666ffa5dd4cdfd", // RunMemScript
            0x2F * 0x4000L + (0x41A9 - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4A71 - 0x4000) to "7c0e0000300f3500",                // the Fly script's first commands
            0x25 * 0x4000L + (0x68C7 - 0x4000) to "2152d47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5C86 - 0x4000) to "010e030f",                         // Flypoints: the first two towns
        ),
        boxCalls = GEN2_BOX_CALLS_CRYSTAL_ES,
        itemCalls = GEN2_ITEM_CALLS_CRYSTAL_ES,
        STATUS_FLAGS2 = wramx(1, 0xD84D), LINK_MODE = 0xC2DCL,
    )
    object GoldFr : GoldSilver(GEN2_GOLD_FR, 0x4AC2, runMemScript = 0x7A80, flypoints = 0x5BF3, runMemScriptCall = "5a", flyText = "1c",
        boxCalls = GEN2_BOX_CALLS_GOLD_FR, itemCalls = GEN2_ITEM_CALLS_GOLD_FR)
    object SilverFr : GoldSilver(GEN2_SILVER_FR, 0x4AC0, runMemScript = 0x7A80, flypoints = 0x5BF3, runMemScriptCall = "5a", flyText = "1c",
        boxCalls = GEN2_BOX_CALLS_SILVER_FR, itemCalls = GEN2_ITEM_CALLS_SILVER_FR)
    object GoldIt : GoldSilver(GEN2_GOLD_IT, 0x4AC3, runMemScript = 0x7A7E, flypoints = 0x5BE5, runMemScriptCall = "6d", flyText = "2f",
        boxCalls = GEN2_BOX_CALLS_GOLD_IT, itemCalls = GEN2_ITEM_CALLS_GOLD_IT)
    object SilverIt : GoldSilver(GEN2_SILVER_IT, 0x4ABF, runMemScript = 0x7A7E, flypoints = 0x5BE5, runMemScriptCall = "6d", flyText = "2f",
        boxCalls = GEN2_BOX_CALLS_SILVER_IT, itemCalls = GEN2_ITEM_CALLS_SILVER_IT)
    object GoldEs : GoldSilver(GEN2_GOLD_ES, 0x4AC1, runMemScript = 0x7A78, flypoints = 0x5C02, runMemScriptCall = "6c", flyText = "2e",
        boxCalls = GEN2_BOX_CALLS_GOLD_ES, itemCalls = GEN2_ITEM_CALLS_GOLD_ES)
    object SilverEs : GoldSilver(GEN2_SILVER_ES, 0x4ABF, runMemScript = 0x7A78, flypoints = 0x5C02, runMemScriptCall = "6c", flyText = "2e",
        boxCalls = GEN2_BOX_CALLS_SILVER_ES, itemCalls = GEN2_ITEM_CALLS_SILVER_ES)

    /** Crystal Legacy v1.3.1 (its pokecrystal.sym): Crystal's scripts and rules at its own addresses. */
    object CrystalLegacy : CrystalEngine(
        cfg = GEN2_CRYSTAL_LEGACY,
        QUEUE = wramx(1, 0xD467), PC_SCRIPT = 0x41E3, FLY_SCRIPT = 0x4AEC, SCRIPT_RUNNING = wramx(1, 0xD443),
        MAP_EVENT_STATUS = wramx(1, 0xD43E), VISITED_SPAWNS = wramx(1, 0xDCB0), JOHTO_BADGES = wramx(1, 0xD862),
        ENVIRONMENT = wramx(1, 0xD1A5), PARTY_MON1_MOVES = wramx(1, 0xDCEC), COOLDOWN = wramx(1, 0xD45D),
        FLYPOINTS = 0x24 * 0x4000L + (0x5D18 - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x7C8F - 0x4000) to "fa67d4a7c82169d42a666ffa68d4cde8", // RunMemScript
            0x2F * 0x4000L + (0x41E3 - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4AEC - 0x4000) to "7c0e00df2f0f3700",                // the Fly script's first commands
            0x25 * 0x4000L + (0x68D9 - 0x4000) to "215dd47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5D18 - 0x4000) to "010e030f",                         // Flypoints: NEW BARK, CHERRYGROVE
        ),
        STATUS_FLAGS2 = wramx(1, 0xD858),
        LINK_MODE = 0xC2DCL,
        gameSave = GAME_SAVE_CRYSTAL_LEGACY,
        CUR_PARTY_MON = null,
    )

    /** Ambrosia v3.2.1 (its tag's pokecrystal.sym; each script and table here is the release's byte for byte): Crystal's
     * scripts and rules at its own addresses, Kanto's landmarks from 0x35. */
    object Ambrosia : CrystalEngine(
        cfg = GEN2_AMBROSIA,
        QUEUE = wramx(1, 0xD467), PC_SCRIPT = 0x41DF, FLY_SCRIPT = 0x4CB0, SCRIPT_RUNNING = wramx(1, 0xD443),
        MAP_EVENT_STATUS = wramx(1, 0xD43E), VISITED_SPAWNS = wramx(1, 0xDCB0), JOHTO_BADGES = wramx(1, 0xD849),
        ENVIRONMENT = wramx(1, 0xD1A5), PARTY_MON1_MOVES = wramx(1, 0xDCEC), COOLDOWN = wramx(1, 0xD45D),
        FLYPOINTS = 0x24 * 0x4000L + (0x5D64 - 0x4000),
        signatures = listOf(
            0x25 * 0x4000L + (0x654B - 0x4000) to "fa67d4a7c82169d42a66",           // RunMemScript
            0x2F * 0x4000L + (0x41DF - 0x4000) to "470f1c00499185",                  // opentext, special, closetext, end
            0x03 * 0x4000L + (0x4CB0 - 0x4000) to "7c0f35000e103d47",                // the Fly script's first commands
            0x25 * 0x4000L + (0x50DD - 0x4000) to "215dd47ea7c835c837c9",           // CheckWildEncounterCooldown
            0x24 * 0x4000L + (0x5D64 - 0x4000) to "010e030f",                         // Flypoints: NEW BARK, CHERRYGROVE
        ),
        KANTO_LANDMARK = 0x35,
        STATUS_FLAGS2 = wramx(1, 0xD83F),
        LINK_MODE = 0xC2DCL,
        CUR_PARTY_MON = wramx(1, 0xD114),
        STEP_COUNT = wramx(1, 0xDC7E),
        gameSave = GAME_SAVE_AMBROSIA,
    )
}

/** MOVE_FLY in Gen 1 and 2 (19, as in Gen 3). */
private const val FLY_MOVE_ID = 19

/** Each Gen 1 cart's addresses and code (generated from the carts: pret/pokeyellow / pokered, port_gen1.py). */
val GB_FIELD_YELLOW = GbField.Gen1(
    loopAfterWait = 0x0248, bankswitch = 0x3E84, pcRoutine = 0x66F4,
    walkCounter = 0xCFC4L, flags5 = 0xD72FL, inBattle = 0xD056L, badges = 0xD355L,
    tileset = 0xD366L, townsVisited = 0xD70AL, destination = 0xD719L, flags6 = 0xD731L, pikachuFlags = 0xD42FL, pikachuImage = 0xC1F2L,
    partyCount = 0xD162L, partyMoves = 0xD172L, curMap = 0xD35DL, grassRate = 0xD886L,
    waterRate = 0xD8A3L, wildDataPointers = 0x4B95,
    boxCalls = GEN1_BOX_CALLS_YELLOW,
    tradeEvo = GB_TRADE_EVO_YELLOW,
    partySwap = true,
    itemCalls = GEN1_ITEM_CALLS_YELLOW,
    signatures = listOf(
        0x245L to "cd641ecd2a34cd6f1ecde10ffac4cfa7c2c303cd",
        0x3E84L to "f0b8f578e0b8ea0020cd983e",
        0x3F3AL to "e08c21673fcd543f2111cfcb",
        0x626EEL to "fa09c1fe04c0cd293c3e01ea0ccf3e21c33a3ff9",
        0x710B4L to "7eea19d72131d7cbde23cbfe",
        0x710FBL to "213dcd36ff23fa0ad75ffa0bd75701",
        0xCB62L to "21954bfa5dd34f060009092a666f2aea86d8",
        0x1510L to "e5212fd4cbfe21f2c136ffe1c9",
    ),
)
val GB_FIELD_YELLOW_DE = GbField.Gen1(
    loopAfterWait = 0x0248, bankswitch = 0x3E89, pcRoutine = 0x66F4,
    walkCounter = 0xCFC9L, flags5 = 0xD734L, inBattle = 0xD05BL, badges = 0xD35AL,
    tileset = 0xD36BL, townsVisited = 0xD70FL, destination = 0xD71EL, flags6 = 0xD736L, pikachuFlags = 0xD434L, pikachuImage = 0xC1F2L,
    partyCount = 0xD167L, partyMoves = 0xD177L, curMap = 0xD362L, grassRate = 0xD88BL,
    waterRate = 0xD8A8L, wildDataPointers = 0x4B95,
    boxCalls = GEN1_BOX_CALLS_YELLOW_DE,
    partySwap = true,
    itemCalls = GEN1_ITEM_CALLS_YELLOW_DE,
    signatures = listOf(
        0x245L to "cd691ecd2f34cd741ecde10ffac9cfa7c2c303cd",
        0x3E89L to "f0b8f578e0b8ea0020cd9d3e",
        0x3F3FL to "e08c216c3fcd593f2116cfcb",
        0x626EEL to "fa09c1fe04c0cd2e3c3e01ea11cf3e21c33f3ff9",
        0x710B2L to "7eea1ed72136d7cbde23cbfe",
        0x710F9L to "213dcd36ff23fa0fd75ffa10d75701",
        0xCB62L to "21954bfa62d34f060009092a666f2aea8bd8",
        0x1510L to "e52134d4cbfe21f2c136ffe1c9",
    ),
)
val GB_FIELD_YELLOW_FR = GbField.Gen1(
    loopAfterWait = 0x0248, bankswitch = 0x3E87, pcRoutine = 0x66F4,
    walkCounter = 0xCFC9L, flags5 = 0xD734L, inBattle = 0xD05BL, badges = 0xD35AL,
    tileset = 0xD36BL, townsVisited = 0xD70FL, destination = 0xD71EL, flags6 = 0xD736L, pikachuFlags = 0xD434L, pikachuImage = 0xC1F2L,
    partyCount = 0xD167L, partyMoves = 0xD177L, curMap = 0xD362L, grassRate = 0xD88BL,
    waterRate = 0xD8A8L, wildDataPointers = 0x4B95,
    partySwap = true,
    signatures = listOf(
        0x245L to "cd601ecd2d34cd6b1ecde10ffac9cfa7c2c303cd",
        0x3E87L to "f0b8f578e0b8ea0020cd9b3e",
        0x3F3DL to "e08c216a3fcd573f2116cfcb",
        0x626EEL to "fa09c1fe04c0cd2c3c3e01ea11cf3e21c33d3ff9",
        0x710B7L to "7eea1ed72136d7cbde23cbfe",
        0x710FEL to "213dcd36ff23fa0fd75ffa10d75701",
        0xCB62L to "21954bfa62d34f060009092a666f2aea8bd8",
        0x150DL to "e52134d4cbfe21f2c136ffe1c9",
    ),
)
val GB_FIELD_YELLOW_IT = GbField.Gen1(
    loopAfterWait = 0x0248, bankswitch = 0x3E82, pcRoutine = 0x66F4,
    walkCounter = 0xCFC9L, flags5 = 0xD734L, inBattle = 0xD05BL, badges = 0xD35AL,
    tileset = 0xD36BL, townsVisited = 0xD70FL, destination = 0xD71EL, flags6 = 0xD736L, pikachuFlags = 0xD434L, pikachuImage = 0xC1F2L,
    partyCount = 0xD167L, partyMoves = 0xD177L, curMap = 0xD362L, grassRate = 0xD88BL,
    waterRate = 0xD8A8L, wildDataPointers = 0x4B95,
    partySwap = true,
    signatures = listOf(
        0x245L to "cd641ecd2834cd6f1ecde10ffac9cfa7c2c303cd",
        0x3E82L to "f0b8f578e0b8ea0020cd963e",
        0x3F38L to "e08c21653fcd523f2116cfcb",
        0x626EEL to "fa09c1fe04c0cd273c3e01ea11cf3e21c3383ff9",
        0x710B5L to "7eea1ed72136d7cbde23cbfe",
        0x710FCL to "213dcd36ff23fa0fd75ffa10d75701",
        0xCB62L to "21954bfa62d34f060009092a666f2aea8bd8",
        0x1510L to "e52134d4cbfe21f2c136ffe1c9",
    ),
)
val GB_FIELD_YELLOW_ES = GbField.Gen1(
    loopAfterWait = 0x0248, bankswitch = 0x3E89, pcRoutine = 0x66F4,
    walkCounter = 0xCFC9L, flags5 = 0xD734L, inBattle = 0xD05BL, badges = 0xD35AL,
    tileset = 0xD36BL, townsVisited = 0xD70FL, destination = 0xD71EL, flags6 = 0xD736L, pikachuFlags = 0xD434L, pikachuImage = 0xC1F2L,
    partyCount = 0xD167L, partyMoves = 0xD177L, curMap = 0xD362L, grassRate = 0xD88BL,
    waterRate = 0xD8A8L, wildDataPointers = 0x4B95,
    partySwap = true,
    signatures = listOf(
        0x245L to "cd631ecd2f34cd6e1ecde10ffac9cfa7c2c303cd",
        0x3E89L to "f0b8f578e0b8ea0020cd9d3e",
        0x3F3FL to "e08c216c3fcd593f2116cfcb",
        0x626EEL to "fa09c1fe04c0cd2e3c3e01ea11cf3e21c33f3ff9",
        0x710B8L to "7eea1ed72136d7cbde23cbfe",
        0x710FFL to "213dcd36ff23fa0fd75ffa10d75701",
        0xCB62L to "21954bfa62d34f060009092a666f2aea8bd8",
        0x1510L to "e52134d4cbfe21f2c136ffe1c9",
    ),
)
/** Yellow Legacy v1.0.10 (its pokeyellow.sym): Yellow's ways in at its own addresses. */
val GB_FIELD_YELLOW_LEGACY = GbField.Gen1(
    loopAfterWait = 0x0242, bankswitch = 0x3E87, pcRoutine = 0x6733,
    walkCounter = 0xCFC4L, flags5 = 0xD72FL, inBattle = 0xD057L, badges = 0xD3A3L,
    tileset = 0xD3B4L, townsVisited = 0xD70AL, destination = 0xD719L, flags6 = 0xD731L, pikachuFlags = 0xD47DL, pikachuImage = 0xC1F2L,
    partyCount = 0xD162L, partyMoves = 0xD172L, curMap = 0xD3ABL, grassRate = 0xD886L,
    waterRate = 0xD8A3L, wildDataPointers = 0x4C35,
    signatures = listOf(
        0x23FL to "cd051ecd1534cd101ecd0810fac4cfa7c2c303cd",
        0x3E87L to "f0b8f578e0b8ea0020cd9b3e",
        0x3F39L to "e08c21663fcd533f2111cfcb",
        0x6272DL to "fa09c1fe04c0cd2e3c3e01ea0ccf3e21c3393ff9",
        0x71154L to "7eea19d72131d7cbde23cbfe",
        0x7119BL to "213dcd36ff23fa0ad75ffa0bd75701",
        0xCC02L to "21354cfaabd34f060009092a666f2aea86d8",
        0x151CL to "e5217dd4cbfe21f2c136ffe1c9",
    ),
)
val GB_FIELD_RED_BLUE = GbField.Gen1(
    loopAfterWait = 0x0405, bankswitch = 0x35D6, pcRoutine = 0x651C,
    walkCounter = 0xCFC5L, flags5 = 0xD730L, inBattle = 0xD057L, badges = 0xD356L,
    tileset = 0xD367L, townsVisited = 0xD70BL, destination = 0xD71AL, flags6 = 0xD732L, pikachuFlags = -1L, pikachuImage = -1L,
    partyCount = 0xD163L, partyMoves = 0xD173L, curMap = 0xD35EL, grassRate = 0xD887L,
    waterRate = 0xD8A4L, wildDataPointers = 0x4EEB,
    boxCalls = GEN1_BOX_CALLS_RED,
    partySwap = true,
    tradeEvo = GB_TRADE_EVO_RED_BLUE,
    itemCalls = GEN1_ITEM_CALLS_RED,
    signatures = listOf(
        0x402L to "cdaf20cdba20fa36d7cb77c49e03fac5cfa7c2b5",
        0x35D6L to "f0b8f578e0b8ea002001e435",
        0x3EF5L to "e08c21223fcd0f3f2111cfcb",
        0x62516L to "fa09c1fe04c0cd3c3c3e01ea0ccf3e1fc3f53ef9",
        0x7102BL to "7eea1ad72132d7cbde23cbfe",
        0x71070L to "213dcd36ff23fa0bd75ffa0cd75701",
        0xCEB8L to "21eb4efa5ed34f060009092a666f2aea87d8",
    ),
)

/**
 * Pokémon Brown 6.1.2 / 6.0.1 (the same code at the same places in both): Red's RAM and Red's PC routine, Bankswitch and wild
 * data code, but its own town map: BuildFlyLocationsList (1D:6BE0) lists 14 places from wTownVisitedFlag's bits in an order
 * of its own (two of them not towns: SENECA CAVERNS, whose pick flies to map 0x21, and FINAL DUNGEON), and FLY's outside
 * check (4:792C) also allows maps 0x64 / 0x7E / 0x83 and refuses 0xB2. Checked headless on the player's save: the PC opened
 * over the field and was backed out of; flights to GRAVEL TOWN, map 0x21 and 0xCA (the game's own Fly menu lists the same
 * places in the same order); Route 67's path counted as grass (wGrassTile) met a battle on the second step at a rate of 255,
 * at step 21 at the map's own 25, none in 100 steps held at 0.
 */
val GB_FIELD_BROWN = GbField.Gen1(
    loopAfterWait = 0x0405, bankswitch = 0x35D6, pcRoutine = 0x651C,
    walkCounter = 0xCFC5L, flags5 = 0xD730L, inBattle = 0xD057L, badges = 0xD356L,
    tileset = 0xD367L, townsVisited = 0xD70BL, destination = 0xD71AL, flags6 = 0xD732L, pikachuFlags = -1L, pikachuImage = -1L,
    partyCount = 0xD163L, partyMoves = 0xD173L, curMap = 0xD35EL, grassRate = 0xD887L,
    waterRate = 0xD8A4L, wildDataPointers = 0x4EEB,
    signatures = listOf(
        0x402L to "cdaf20cdaa04fa36d7cb77c49e03fac5cfa7c2b5",           // OverworldLoopLessDelay (its own second call)
        0x35D6L to "f0b8f578e0b8ea002001e435",                           // Bankswitch
        0x3EF5L to "e08c21223fcd0f3f2111cfcb",
        0x62516L to "fa09c1fe04c0cd3c3c3e01ea0ccf3e1fc3f53ef9",           // OpenPokemonCenterPC
        0x7690EL to "626b3e8ecdb1237efed520023e21ea1ad72132d7cbde23cbfec9", // the town map's FLY pick
        0x76BE0L to "113dcd3eff1213210bd7cb4e3e01cdd86b",                 // BuildFlyLocationsList
        0x1392CL to "fa5ed3feb22811fe64c8fe7ec8fe83c8fa67d3a7c8fe17c9a7c9", // FLY's outside check
        0xCEB8L to "21eb4efa5ed34f060009092a666f2aea87d8",               // LoadWildData
    ),
    flySlots = listOf(1 to 0x01, 0 to 0x00, 4 to 0x04, 3 to 0x03, 7 to 0x07, 11 to 0x0B, 6 to 0x06, 2 to 0x02, 10 to 0x0A,
        5 to 0x05, 8 to 0x08, 12 to 0xD5, 9 to 0x09, 13 to 0xCA),
    flyWarpMap = mapOf(0xD5 to 0x21),
    flyMaps = setOf(0x64, 0x7E, 0x83),
    noFlyMaps = setOf(0xB2),
)

/**
 * Japanese Green in LandaR's English translation (v1.0): pret/pokegreen's symbols (its build is the Japanese cart, and the
 * translation keeps every routine below at the same place, byte for byte), the Japanese RAM. Red's ways in: the PC routine
 * in bank 0x18, Red's town map list and FLY pick, Red's wild data.
 */
val GB_FIELD_GREEN_LANDAR = GbField.Gen1(
    loopAfterWait = 0x1E22, bankswitch = 0x3620, pcRoutine = 0x7FC2,
    walkCounter = 0xCFACL, flags5 = 0xD6AFL, inBattle = 0xD034L, badges = 0xD2D5L,
    tileset = 0xD2E6L, townsVisited = 0xD68AL, destination = 0xD699L, flags6 = 0xD6B1L, pikachuFlags = -1L, pikachuImage = -1L,
    partyCount = 0xD123L, partyMoves = 0xD133L, curMap = 0xD2DDL, grassRate = 0xD806L,
    waterRate = 0xD823L, wildDataPointers = 0x4F61,
    joyIgnore = 0xCD66L,
    boxCalls = GEN1_BOX_CALLS_GREEN_LANDAR,
    partySwap = true,
    nameLength = 6,
    signatures = listOf(
        0x1E1FL to "cd310bcd3c0bfab5d6cb77c4bb1dfaaccfa7c2cc",           // OverworldLoopLessDelay
        0x3620L to "f0b8f578e0b8ea0020012e36",                           // Bankswitch
        0x3F25L to "e08c21523fcd3f3f210ccfcb",                           // PrintPredefTextID
        0x63FBCL to "fa09c1fe04c0cd6c3c3e01ea07cf3e1fc3253ff9",           // OpenPokemonCenterPC
        0x715A0L to "7eea99d621b1d6cbde23cbfe",                           // the town map's FLY pick
        0x715ECL to "213dcd36ff23fa8ad65ffa8bd65701",                     // BuildFlyLocationsList
        0xCF2EL to "21614ffaddd24f060009092a666f2aea06d8",               // LoadWildData
    ),
)

/** German Red / Blue (the same code at the same places in both carts): Red's ways in, mapped by scripts/port_gen1.py. */
val GB_FIELD_RED_BLUE_DE = GbField.Gen1(
    loopAfterWait = 0x0405, bankswitch = 0x35F0, pcRoutine = 0x651C,
    walkCounter = 0xCFCAL, flags5 = 0xD735L, inBattle = 0xD05CL, badges = 0xD35BL,
    tileset = 0xD36CL, townsVisited = 0xD710L, destination = 0xD71FL, flags6 = 0xD737L, pikachuFlags = -1L, pikachuImage = -1L,
    partyCount = 0xD168L, partyMoves = 0xD178L, curMap = 0xD363L, grassRate = 0xD88CL,
    waterRate = 0xD8A9L, wildDataPointers = 0x4EEB,
    boxCalls = GEN1_BOX_CALLS_RED_DE,
    partySwap = true,
    itemCalls = GEN1_ITEM_CALLS_RED_DE,
    signatures = listOf(
        0x402L to "cdaf20cdba20fa3bd7cb77c49e03facacfa7c2b5",
        0x35F0L to "f0b8f578e0b8ea002001fe35",
        0x3F0FL to "e08c213c3fcd293f2116cfcb",
        0x62516L to "fa09c1fe04c0cd563c3e01ea11cf3e1fc30f3ff9",
        0x71029L to "7eea1fd72137d7cbde23cbfe",
        0x7106EL to "213dcd36ff23fa10d75ffa11d75701",
        0xCEB8L to "21eb4efa63d34f060009092a666f2aea8cd8",
    ),
)

/** French, Italian and Spanish Red / Blue (each language's two carts the same code at the same places): German Red's RAM and ways in,
 * their bank 0 moved (Bankswitch), found by the German signatures' bytes with their calls masked. No PC moves or item calls yet. */
private fun redBlueEurope(bankswitch: Int, boxCalls: Gen1BoxCalls, itemCalls: Gen1ItemCalls, signatures: List<Pair<Long, String>>) = GbField.Gen1(
    loopAfterWait = 0x0405, bankswitch = bankswitch, pcRoutine = 0x651C,
    walkCounter = 0xCFCAL, flags5 = 0xD735L, inBattle = 0xD05CL, badges = 0xD35BL,
    tileset = 0xD36CL, townsVisited = 0xD710L, destination = 0xD71FL, flags6 = 0xD737L, pikachuFlags = -1L, pikachuImage = -1L,
    partyCount = 0xD168L, partyMoves = 0xD178L, curMap = 0xD363L, grassRate = 0xD88CL,
    waterRate = 0xD8A9L, wildDataPointers = 0x4EEB,
    boxCalls = boxCalls,
    partySwap = true,
    itemCalls = itemCalls,
    signatures = signatures,
)
val GB_FIELD_RED_BLUE_FR = redBlueEurope(
    bankswitch = 0x35F3, boxCalls = GEN1_BOX_CALLS_RED_BLUE_FR, itemCalls = GEN1_ITEM_CALLS_RED_BLUE_FR,
    signatures = listOf(
        0x402L to "cdab20cdb620fa3bd7cb77c49e03facacfa7c2b5",
        0x35F3L to "f0b8f578e0b8ea0020010136",
        0x3F12L to "e08c213f3fcd2c3f2116cfcb",
        0x62516L to "fa09c1fe04c0cd593c3e01ea11cf3e1fc3123ff9",
        0x7102EL to "7eea1fd72137d7cbde23cbfe",
        0x71073L to "213dcd36ff23fa10d75ffa11d75701",
        0xCEB8L to "21eb4efa63d34f060009092a666f2aea8cd8",
    ),
)
private val RED_BLUE_IT_SIGNATURES = listOf(
    0x402L to "cdaf20cdba20fa3bd7cb77c49e03facacfa7c2b5",
    0x35EEL to "f0b8f578e0b8ea002001fc35",
    0x3F0DL to "e08c213a3fcd273f2116cfcb",
    0x62516L to "fa09c1fe04c0cd543c3e01ea11cf3e1fc30d3ff9",
    0x7102CL to "7eea1fd72137d7cbde23cbfe",
    0x71071L to "213dcd36ff23fa10d75ffa11d75701",
    0xCEB8L to "21eb4efa63d34f060009092a666f2aea8cd8",
)
/** Italian Versione Rossa / Blu: one field, but Blu's PC and bag calls are its own ([GEN1_BOX_CALLS_BLUE_IT]). */
val GB_FIELD_RED_IT = redBlueEurope(
    bankswitch = 0x35EE, boxCalls = GEN1_BOX_CALLS_RED_IT, itemCalls = GEN1_ITEM_CALLS_RED_IT,
    signatures = RED_BLUE_IT_SIGNATURES,
)
val GB_FIELD_BLUE_IT = redBlueEurope(
    bankswitch = 0x35EE, boxCalls = GEN1_BOX_CALLS_BLUE_IT, itemCalls = GEN1_ITEM_CALLS_BLUE_IT,
    signatures = RED_BLUE_IT_SIGNATURES,
)
val GB_FIELD_RED_BLUE_ES = redBlueEurope(
    bankswitch = 0x35F5, boxCalls = GEN1_BOX_CALLS_RED_BLUE_ES, itemCalls = GEN1_ITEM_CALLS_RED_BLUE_ES,
    signatures = listOf(
        0x402L to "cdae20cdb920fa3bd7cb77c49e03facacfa7c2b5",
        0x35F5L to "f0b8f578e0b8ea0020010336",
        0x3F14L to "e08c21413fcd2e3f2116cfcb",
        0x62516L to "fa09c1fe04c0cd5b3c3e01ea11cf3e1fc3143ff9",
        0x7102FL to "7eea1fd72137d7cbde23cbfe",
        0x71074L to "213dcd36ff23fa10d75ffa11d75701",
        0xCEB8L to "21eb4efa63d34f060009092a666f2aea8cd8",
    ),
)
/**
 * PureRed / PureBlue v2.7.6 (pureRGB's pokered.sym; both carts the same code at the same places): Red's ways in at its own
 * addresses. Its overworld loop waits for the frame at OverworldLoop's `rst DelayFrame` and goes on into
 * OverworldLoopLessDelay (no wait of its own there: GBC double speed), so the PC is called from 0x03D7; its PC routine is
 * in bank 0x33 (DisableAutoTextBoxDrawing, then the PC's predef text), its wild data in bank 0x2C, and its game state in
 * WRAM bank 1 (read and written by bank). Checked headless from the converted retail Red save: the PC's menus from
 * Vermilion's Pokemon Center, FLY's flags taken by the loop (landed in Saffron, then walked), and the game's own FLY menu
 * landing at the same spots.
 */
val GB_FIELD_PURE_RGB = pureRgbField(
    bankswitch = 0x3297,
    signatures = listOf(
        0x3D6L to "d721bd680635c7cdb01efa3ed7cb7728",      // OverworldLoop: rst DelayFrame, callfar GBCSetCPU2xSpeed, ...
        0x3297L to "f0b8f578cda332cda932c178",               // Bankswitch
        0xCC6AFL to "fa09c1fe04c0cd9b363e05c37129",           // OpenPokemonCenterPC
        0x70AE8L to "7eea22d7213ad7cbde23cbfe",               // the town map's FLY pick
        0x70B2DL to "213dcd3eff22fa13d75ffa14d757",           // BuildFlyLocationsList
        0xB076AL to "214a484f060009092a666f2aea8fd8",         // LoadWildDataCommon
    ),
)
/** v2.7.8 of the three: the same code, Bankswitch and the town map's FLY code moved. Checked headless as v2.7.6. */
val GB_FIELD_PURE_RGB_V278 = pureRgbField(
    bankswitch = 0x3417,
    signatures = listOf(
        0x3D6L to "d721bd680635c7cdcc1ffa3ed7cb7728",      // OverworldLoop
        0x3417L to "f0b8f578cd2334cd2934c178",               // Bankswitch
        0xCC6AFL to "fa09c1fe04c0cd1d383e05c3c32ad5",         // OpenPokemonCenterPC
        0x70AEFL to "7eea22d7213ad7cbde23cbfe",               // the town map's FLY pick
        0x70B34L to "213dcd3eff22fa13d75ffa14d757",           // BuildFlyLocationsList
        0xB076AL to "214a484f060009092a666f2aea8fd8",         // LoadWildDataCommon
    ),
)
private fun pureRgbField(bankswitch: Int, signatures: List<Pair<Long, String>>) = GbField.Gen1(
    loopAfterWait = 0x03D7, bankswitch = bankswitch, pcRoutine = 0x46B5,
    walkCounter = 0xCFC5L, flags5 = wramx(1, 0xD738), inBattle = wramx(1, 0xD057), badges = wramx(1, 0xD35E),
    tileset = wramx(1, 0xD36F), townsVisited = wramx(1, 0xD713), destination = wramx(1, 0xD722), flags6 = wramx(1, 0xD73A),
    pikachuFlags = -1L, pikachuImage = -1L,
    partyCount = wramx(1, 0xD16B), partyMoves = wramx(1, 0xD17B), curMap = wramx(1, 0xD366), grassRate = wramx(1, 0xD88F),
    waterRate = wramx(1, 0xD8AC), wildDataPointers = 0x484A,
    signatures = signatures,
    pcBank = 0x33,
    wildBank = 0x2C,
)

/** A Game Boy game's bag USE: which items it takes and how, for the ITEMS tab. */
interface GbBagUse {
    fun codeMatches(rom: (Long, Int) -> ByteArray?): Boolean
    fun usable(itemId: Int): Boolean
    /** The items whose own screen or text the game shows: the companion hands over to it. */
    fun inGame(itemId: Int): Boolean
    fun picksMon(itemId: Int): Boolean
    fun picksMove(itemId: Int): Boolean
    fun targets(g: GameCalls, itemId: Int): PartyTargets
    fun use(g: GameCalls, itemId: Int, target: PartyTarget?, moveIndex: Int): ItemUseOutcome

    /** The Repels the bag takes (item id to steps), weakest first: the QUICK MENU's REPEL and AUTO REFILL. */
    val repels: Map<Int, Int> get() = emptyMap()

    /** The byte that holds a working Repel's steps (wRepelRemainingSteps, wRepelEffect): the HUD's REPEL, AUTO REFILL. */
    val repelStepsAddr: Long? get() = null

    /** AUTO REFILL: one more [itemId] out of the bag, its steps added to the 1..[RepelRefill.REFILL_AT] left (255 at most). */
    fun topUpRepel(g: GameCalls, itemId: Int): ItemUseOutcome = ItemUseOutcome(ItemUseResult.FAILED)

    /** The POKéMON CENTER's HEAL and FORGET on the party's records (GbCenter.kt). */
    val center: GbCenter? get() = null
}

/** Crystal's [Gen2ItemCalls] as [GbBagUse], with the cart's config (its [GbField.CrystalEngine.useItem] runs the uses). */
class Gen2BagUse(private val calls: Gen2ItemCalls, private val cfg: Gen2Config) : GbBagUse {
    override fun codeMatches(rom: (Long, Int) -> ByteArray?) = calls.codeMatches(rom)
    override fun usable(itemId: Int) = calls.usable(itemId)
    override fun inGame(itemId: Int) = calls.inGame(itemId)
    override fun picksMon(itemId: Int) = calls.picksMon(itemId)
    override fun picksMove(itemId: Int) = calls.picksMove(itemId)
    override fun targets(g: GameCalls, itemId: Int) = calls.targets(g, cfg, itemId)
    override fun use(g: GameCalls, itemId: Int, target: PartyTarget?, moveIndex: Int) =
        if (target == null) calls.useRepel(g, cfg, itemId) else calls.useOn(g, cfg, itemId, target, moveIndex)
    override val repels get() = Gen2ItemCalls.REPELS
    override val repelStepsAddr: Long get() = calls.repelEffect
    override fun topUpRepel(g: GameCalls, itemId: Int) = calls.topUpRepel(g, cfg, itemId)
    override val center: GbCenter by lazy { calls.center(cfg) }
}

/** A working Repel's steps on a Game Boy cart whose bag USE is mapped ([GbBagUse.repelStepsAddr]); null = not known here. */
fun gbRepelSteps(r: MemoryReader, game: GameKind?): Int? =
    GbField.forGame(game)?.bagUse?.repelStepsAddr?.let { r.readCoreMemory(it, 1)[0].toInt() and 0xFF }
