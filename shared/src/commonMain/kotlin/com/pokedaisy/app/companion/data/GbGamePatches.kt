package com.pokedaisy.app.companion.data

/**
 * GAMEPLAY's ROM options on the Game Boy games (2026-11-18): INSTANT TEXT, REUSABLE TMS, FIELD POISON, EXP SHARE, LOW HP BEEP and LEVEL CAP, each one small edit of
 * the cart's own code, found by its shape (pret's pokered / pokeyellow / pokegold / pokecrystal), every one unique in the cart
 * or none. Patched like the GBA's (`pk_cheats_patch`): only where the cart holds the shape, the cart's bytes kept for the
 * Poller's hash; addresses are [TAG] + the cart offset (bank * 0x4000 + the address in its bank).
 *
 * - INSTANT TEXT: PrintLetterDelay (its two flag checks first, `ld a, [nn]; bit n, a; ret nz` twice) returns at once: a `ret`
 *   on its first byte. Every letter goes down without a frame's wait; the A / B press still closes a page.
 * - REUSABLE TMS, Gen 1: ItemUseTMHM's end, `ld a, [wCurItem]; call IsItemHM; ret c; jp RemoveUsedItem`, then BootedUpTMText:
 *   the `ret c` made a `ret` (Japanese Green: its BootedUpTMText inline, not a `text_far`). Gen 2: TeachTMHM's `ld a, [wCurItem]; call IsHM; ret c; ld c, ..; callfar ChangeHappiness;
 *   call ConsumeTM; jr`: the `call ConsumeTM` three `nop`s (the happiness the move brings stays).
 * - FIELD POISON off: Gen 1's ApplyOutOfBattlePoisonDamage skips its damage (the day care's EXP and Pikachu's mood still run),
 *   Gen 2's DoPoisonStep takes its "no party" way out.
 * - EXP SHARE: Gen 1's DivideExpDataByNumMonsGainingExp counts wPartyGainExpFlags' bits, Gen 2's GiveExperiencePoints
 *   .EvenlyDivideExpAmongParticipants wBattleParticipantsNotFainted's (`ld a, [nn]; ld b, a; ... srl b; adc d; ... cp 2; ret c`),
 *   and divides the win by them; each Pokémon with its bit set (and HP) gets its share. The byte's address comes from that load
 *   ([Found.exp]: SPLIT sets every bit each frame, like Gen 3's gSentPokesToOpponent); FULL makes the `cp 2` a `ret`, no division.
 *   MODERN ([expModern], [expModernGen1]): FULL's `ret`, and the ones that didn't fight get half, quietly, with one line for them all.
 * - LOW HP BEEP off: the HUD's low-health check sets the alarm's bit (`ld hl, wLowHealthAlarm; set 7, [hl]`), Gen 1's
 *   DrawPlayerHUDAndHPBar.setLowHealthAlarm, Gen 2's CheckDanger.danger: the `set` two `nop`s. The music then never hears it.
 * - RUNNING SHOES: holding B while walking moves at the bike's speed ([run]). Red / Blue: .moveAhead2's bike check
 *   (`ld a, [wWalkBikeSurfState]; dec a; jr nz, .normalPlayerSpriteAdvancement`, before the ledge check and
 *   `call DoBikeSpeedup`) jumps to a trampoline; Yellow: DoBikeSpeedup's own first check (`...; dec a; ret nz`); Gold /
 *   Silver / Crystal: DoPlayerMovement's .BikeCheck (`ld a, [wPlayerState]; cp PLAYER_BIKE; ret z; cp PLAYER_SKATE; ret`).
 *   Each trampoline keeps the game's own answer for the bike (and Gen 2's skates), says "walking" for any other state
 *   (surfing above all), and says "bike" for walking only while the joypad byte (Gen 1's hJoyHeld from DoBikeSpeedup's
 *   Cycling Road check, Gen 2's hJoyDown from .GetDPad) has B. It goes at the very end of the hook's bank (bank 0 for
 *   Gen 1: its caller is home code), in the cart's padding, which its write checks is still there.
 * - LEVEL CAP ([levelCap], 2026-11-27): GainExperience's / GiveExperiencePoints' party loop (`ld a, [hli]; or [hl]; jp z,
 *   .next_mon`, the HP check) jumps to a trampoline 130 bytes before the battle bank's end that also skips a Pokémon at the
 *   cap, and the `ld d, MAX_LEVEL` before CalcExperience / CalcExpAtLevel (Gen 2's AnimateExpBar's too) takes the cap: one
 *   under it stops at the cap's EXP. Not in Japanese Green (no padding there).
 * - ALWAYS CATCH ([Found.catchAll], 2026-12-14): the ball routine's Master Ball test (Gen 1's ItemUseBall, Gen 2's
 *   PokeBallEffect: `cp MASTER_BALL; jp z`) made a `jp`, so every ball takes the sure catch's way. What the game refuses
 *   comes first and stays: a trainer's Pokemon, a full box, Gen 1's ghosts. Played headless on Red, Yellow, Gold and
 *   Crystal (a Lv 70 legend at full HP, one plain ball: missed / broke free without, caught with).
 * - EASY FISHING ([Found.fish], 2026-12-14): the rods' bite rolls. Gen 1: the Good Rod's coin toss (ItemUseGoodRod's
 *   `srl a; jr c`) and the Super Rod's (Red / Blue's ReadSuperRodData `ret c`, Yellow's `call Random; and 1`); the Old Rod
 *   always bit. Gen 2: Fish's `cp [hl]; jr nc, .no_bite` against the fish group's bite chance. The game still decides
 *   whether there's water and fish at all. Called headless: 16 of 16 bites with it, about half without.
 * - SKIP NICKNAMES ([Found.nick], 2026-12-22): the question answered with NO and never shown. Gen 1's AskName, which every
 *   catch and gift calls, goes from its text straight to .declinedNickname. Gen 2 asks in four places: a catch for the party,
 *   one for the box, a hatched egg and a gift (GiveANickname_YesNo): `call PrintText` goes and `call YesNoBox` is `scf`, a NO.
 * - TEXT CLICK off ([Found.click], 2026-12-27): the sound after the button press that turns a dialogue's page. Gen 1's
 *   ManualTextScroll ends `ld a, SFX_PRESS_AB; jp PlaySound`: the `jp` a `ret`. Gen 2's PromptButton `ld de, SFX_READ_TEXT_2;
 *   call PlaySFX`: the call three `nop`s. Menus play the same sounds through code of their own and keep them.
 * - NO HMS NEEDED ([Found.hm], the other languages' carts: the English ones take [HmFreeGb]'s generated patch first): a
 *   field move with the badge alone. Gen 1's DisplayFieldMoveMonMenu calls GetMonFieldMoves through a trampoline that,
 *   after the Pokémon's own field moves, lists each HM whose badge is in (CUT Cascade, FLY Thunder, SURF Soul, STRENGTH
 *   Rainbow, FLASH Boulder), up to the menu's four rows, with the cart's own names and columns (FieldMoveDisplayData); the
 *   game's handlers then run as for a Pokémon that knows it. Gen 2's CheckPartyMove, which every A press at a tree, a
 *   boulder, the water, a whirlpool or a waterfall asks after its badge check, answers the first Pokémon that isn't an egg
 *   when nobody knows an HM; Headbutt and Rock Smash are TMs there and keep the game's rule; its party menu also gets FLY
 *   and FLASH once their badges are in, as the English carts' does. Neither asks for the HM in the bag.
 *
 * Found in Red, Blue, Yellow (every language), Gold, Silver, Crystal (rev 0, rev 1, Australia) and the hacks on that code
 * (Brown, Yellow Legacy, Crystal Clear, Crystal Legacy), and in Japanese Green's English translation (no RUNNING SHOES or EXP SHARE
 * MODERN there: their shapes aren't in it); PureRed / PureBlue's text check is three places, so INSTANT TEXT
 * isn't offered there. Played headless (mgba_dump `rompatch`).
 */
object GbGamePatches {
    const val TAG = 0x10000000L

    class Found(val tms: List<ReusableTms.Site>, val text: InstantText.Patch?, val beep: InstantText.Patch?, val poison: InstantText.Patch? = null,
                val exp: ExpShare.Found? = null, val run: InstantText.Patch? = null, val cap: LevelCap.Found? = null,
                val hm: HmFree.Patch? = null,
                /** ALWAYS CATCH: the ball routine's Master Ball test made to pass for every ball ([catchPatch]). */
                val catchAll: InstantText.Patch? = null,
                /** EASY FISHING: the rods' bite rolls made bites ([fishPatch]). */
                val fish: InstantText.Patch? = null,
                /** SKIP NICKNAMES: the nickname questions answered with NO, unseen ([nickPatch]). */
                val nick: InstantText.Patch? = null,
                /** TEXT CLICK off: the sound of a dialogue's next page ([clickPatch]). */
                val click: InstantText.Patch? = null)

    private const val ANY = -1
    private val TEXT = sig("fa????cb??c0fa????cb??c8")
    private val TM1 = sig("fa????cd????d8c3????17??????50")
    // Japanese Green (pret/pokegreen): the same end, BootedUpTMText's text inline after it (`text` = 00), not a `text_far`.
    private val TM1_INLINE = sig("fa????cd????d8c3????00")
    private val TM2 = sig("fa????cd????d80e??21????3e??cfcd????18")
    private val BEEP1 = sig("21????cb7e3600c8afea????c921????cbfec9")
    private val BEEP2 = sig("21????cbbe18??21????cbfec9")
    private val POISON1 = sig("fa????e603c2????ea????21????")
    private val POISON2 = sig("fa????a728??af0e??21????")
    private val EXP1 = sig("fa????47af0e081600afcb388a570d20f8fe02d8")
    private val EXP2 = sig("fa????470e061600afcb388a570d20f8fe02d8")
    // MODERN (Gen 2's GiveExperiencePoints, pokegold / pokecrystal): `ld a, [wCurPartyMon]; ld hl, wPartyMonNicknames;
    // call GetNickname; ld hl, Text_MonGainedExpPoint; call BattleTextbox; ld a, [wStringBuffer2 + 1]; ldh [hQuotient + 3], a;
    // ld a, [wStringBuffer2]; ldh [hQuotient + 2], a; pop bc; call AnimateExpBar`.
    private val EXP_TEXT = sig("fa????21????cd????21????cd????fa????e0??fa????e0??c1cd????")
    private const val EXP_TEXT_HOOK = 9
    // .next_mon's end: `... ld a, MON_SPECIES; call GetPartyParamLocation; ld b, h; ld c, l; jp .loop`, then .done: `jp ResetBattleParticipants`.
    private val EXP_DONE = sig("fa????47fa????3cb828??ea????3e00cd????444dc3????c3????")
    // ResetBattleParticipants: `xor a; ld [wBattleParticipantsNotFainted], a; ld [wBattleParticipantsIncludingFainted], a; ld a, [wCurBattleMon]; ld c, a; ld hl, ...`.
    private val EXP_RESET = sig("afea????ea????fa????4f21")
    // The held Exp. Share's pass: `ld a, 1; ld [wGivingExperienceToExpShareHolders], a; call GiveExperiencePoints; pop af;
    // ld [wBattleParticipantsNotFainted], a; ret`.
    private val EXP_HOLD = sig("3e01ea????cd????f1ea????c9")
    // GiveExperiencePoints' loop: `push bc; ld hl, wBattleParticipantsNotFainted; ld a, [wCurPartyMon]; ld c, a; ld b, CHECK_FLAG;
    // ld d, 0; predef SmallFarFlagAction; ld a, c; and a; pop bc; jp z, .next_mon`. MODERN calls its own check over the 18 bytes
    // from the `ld hl`.
    private val EXP_CHECK = sig("c521????fa????4f060216003e??cd????79a7c1ca????")
    private const val EXP_CHECK_LEN = 18
    // Its start after the link checks: `call .EvenlyDivideExpAmongParticipants; xor a; ld [wCurPartyMon], a`.
    private val EXP_START = sig("cd????afea????")
    // MODERN on Gen 1 (pokered / pokeyellow's GainExperience). The loop's flag check: `push hl; ld hl, wPartyGainExpFlags;
    // ld a, [wWhichPokemon]; ld c, a; ld b, FLAG_TEST; predef FlagActionPredef; ld a, c; and a; pop hl; jp z, .nextMon`.
    private val EXP1_CHECK = sig("e521????fa????4f06023e??cd????79a7e1ca????")
    private const val EXP1_CHECK_LEN = 16
    // Its start: `call DivideExpDataByNumMonsGainingExp; ld hl, wPartyMon1; xor a; ld [wWhichPokemon], a`.
    private val EXP1_START = sig("cd????21????afea????")
    // The trainer battle's boost: `ld a, [wIsInBattle]; dec a; call nz, BoostExp; inc hl` x3, then the EXP added from hQuotient.
    private val EXP1_BOOST = sig("fa????3dc4????23232346f0??ea????803246f0??")
    // The gained box: `ld a, [wWhichPokemon]; ld hl, wPartyMonNicks; call GetPartyMonName; ld hl, GainedText; call PrintText;
    // xor a; ld [wMonDataLocation], a`.
    private val EXP1_PRINT = sig("fa????21????cd????21????cd????afea????")
    // GainedText: `text_far _GainedText; text_asm; ld a, [wBoostExpByExpAll]; ld hl, WithExpAllText; and a; ret nz; ...`.
    private val EXP1_GAINED = sig("17??????08fa????21????a7c021????fa????a7c821????c9")
    // .done: `ld hl, wPartyGainExpFlags; xor a; ld [hl], a; ld a, [wPlayerMonNumber]; ld c, a; ld b, FLAG_SET; push bc; predef;
    // ld hl, wPartyFoughtCurrentEnemyFlags; xor a; ld [hl], a; pop bc; predef_jump`.
    private val EXP1_DONE = sig("21????af77fa????4f0601c53e??cd????21????af77c13e??c3????")
    // RUNNING SHOES. Red / Blue's .moveAhead2 check, and DoBikeSpeedup for hJoyHeld (`cp ROUTE_17; jr nz; ldh a, [hJoyHeld]`).
    private val RUN_RED = sig("fa????3d200afa????cb??2003cd????")
    private val RUN_RED_SPEEDUP = sig("fa????a7c0fa????fe1c2005f0??e670c0c3????")
    // Yellow's DoBikeSpeedup, its own check first and hJoyHeld in its Cycling Road check.
    private val RUN_YELLOW = sig("fa????3dc0fa????cb??c0fa????a7c0fa????fe1c2005f0??e670c0cd????c9")
    // Gen 2's .BikeCheck and .GetDPad (`ldh a, [hJoyDown]; ld [wCurInput], a`, then the downhill bike's own code).
    private val RUN_GS = sig("fa????fe01c8fe02c9")
    private val RUN_GS_DPAD = sig("f0??ea????21????cb??c84fe6f0c079f680ea????c9")
    // NO HMS NEEDED, Gen 1. DisplayFieldMoveMonMenu's start: `xor a; ld hl, wFieldMoves; ld [hli], a` five times (the four
    // moves and wNumFieldMoves), `ld [hl], n` (wFieldMovesLeftmostXCoord), `call GetMonFieldMoves; ld a, [wNumFieldMoves]`.
    private val HM1_MENU = sig("af21????222222222236??cd????fa????")
    // GetMonFieldMoves' look-up: `inc de; ld hl, FieldMoveDisplayData; ld a, [hli]; cp $ff; jr z; cp b; jr z`.
    private val HM1_TABLE = sig("1321????2afeff28??b828")
    // StartMenu_Pokemon.choseOutOfBattleMove: `ld a, [hli]; ld h, [hl]; ld l, a; ld a, [wObtainedBadges]; jp hl`.
    private val HM1_BADGES = sig("2a666ffa????e9")
    /** The HMs (move id) and each one's badge bit in wObtainedBadges (start_sub_menus.asm's checks), the game's order. */
    private val GEN1_HMS = listOf(0x0F to 0x02, 0x13 to 0x04, 0x39 to 0x10, 0x46 to 0x08, 0x94 to 0x01)
    // Gen 2's CheckPartyMove: `ld e, 0; xor a; ld [wCurPartyMon], a`, the party loop (wPartySpecies, EGG, wPartyMon1Moves,
    // AddNTimes, the four moves against d), .yes (`ld a, e; ld [wCurPartyMon], a; xor a; ret`) and .no (`scf; ret`).
    private val HM2 = sig("1e00afea????4b060021????097ea728??feff28??fe??28??01300021????7bcd????06042aba28??0520f91c18??7bea????afc937c9")
    private const val HM2_SPECIES = 10
    private const val HM2_EGG = 22
    private const val HM2_YES = 47
    /** pokecrystal's HMs (constants/move_constants.asm): CUT, FLY, SURF, STRENGTH, WATERFALL, FLASH, WHIRLPOOL. */
    private val GEN2_HMS = intArrayOf(0x0F, 0x13, 0x39, 0x46, 0x7F, 0x94, 0xFA)
    // Gen 2's GetMonSubmenuItems: `ld a, [wCurPartySpecies]; cp EGG; jr z, .egg; ld a, [wLinkMode]; and a; jr nz, .skip_moves`,
    // the moves loop (`ld a, MON_MOVES; call GetPartyParamLocation; ...; call AddMonMenuItem`), then .skip_moves'
    // `ld a, MONMENUITEM_STATS; call AddMonMenuItem; ld a, MONMENUITEM_SWITCH; call AddMonMenuItem`.
    private val HM2_MENU = sig("fa????fefd28??fa????a720??3e02cd????545d0e04c5d51aa728??e5cd????e130??cd????d113c10d20??3e0fcd????3e10cd????")
    private const val HM2_MENU_LINK = 8
    private const val HM2_MENU_ADD = 36
    private const val HM2_MENU_STATS = 44
    // AddMonMenuItem: `push hl; push de; push af; ld a, [wMonSubmenuCount]; ld e, a; inc a; ld [wMonSubmenuCount], a;
    // ld d, 0; ld hl, wMonSubmenuItems; add hl, de; pop af; ld [hl], a; pop de`.
    private val HM2_ADD = sig("e5d5f5fa????5f3cea????160021????19f177d1")

    /** What [rom] (a whole Game Boy cart) has; null for anything that isn't one. */
    fun find(rom: ByteArray): Found? {
        if (rom.size < 0x8000 || rom.size > 0x800000) return null
        fun one(s: IntArray): Int? = hits(rom, s).singleOrNull()
        // Each write checks the cart's bytes from its own address: the whole shape for the text, the `set 7, [hl]; ret` for the beep.
        val text = one(TEXT)?.let { at ->
            InstantText.Patch(listOf(InstantText.Write(TAG + at, rom.copyOfRange(at, at + TEXT.size), byteArrayOf(0xC9.toByte()))))
        }
        val tms = (one(TM1)?.let { at -> Triple(at, TM1, 6 to byteArrayOf(0xC9.toByte())) }
            ?: one(TM1_INLINE)?.let { at -> Triple(at, TM1_INLINE, 6 to byteArrayOf(0xC9.toByte())) }
            ?: one(TM2)?.let { at -> Triple(at, TM2, 15 to byteArrayOf(0, 0, 0)) })
            ?.let { (at, s, p) -> listOf(ReusableTms.Site(TAG + at, rom.copyOfRange(at, at + s.size), TAG + at + p.first, p.second)) }
            .orEmpty()
        val beep = (one(BEEP1)?.let { it + 16 } ?: one(BEEP2)?.let { it + 10 })?.let { at ->
            InstantText.Patch(listOf(InstantText.Write(TAG + at, rom.copyOfRange(at, at + 3), byteArrayOf(0, 0))))
        }
        // FIELD POISON off: Gen 1's `jp nz, .skipPoisonEffectAndSound` (every fourth step) made a `jp` - the day care's EXP and
        // Pikachu's mood before it still run; Gen 2's DoPoisonStep's `jr z, .no_faint` (no party) made a `jr`.
        val poison = one(POISON1)?.let { at -> Triple(at, POISON1, 5 to 0xC3) } ?: one(POISON2)?.let { at -> Triple(at, POISON2, 4 to 0x18) }
        val poisonPatch = poison?.let { (at, s, p) ->
            InstantText.Patch(listOf(InstantText.Write(TAG + at + p.first, rom.copyOfRange(at + p.first, at + s.size), byteArrayOf(p.second.toByte()))))
        }
        // EXP SHARE: the participants byte's load and the `cp 2; ret c` that skips the division for one Pokémon.
        val exp = (one(EXP1)?.let { it to EXP1 } ?: one(EXP2)?.let { it to EXP2 })?.let { (at, s) ->
            val flags = (rom[at + 1].toInt() and 0xFF) or ((rom[at + 2].toInt() and 0xFF) shl 8)
            val cp = at + s.size - 3
            val full = listOf(InstantText.Write(TAG + cp, rom.copyOfRange(cp, cp + 2), byteArrayOf(0xC9.toByte(), 0)))
            val modern = (if (s === EXP2) expModern(rom, at, flags) else expModernGen1(rom, at, flags))?.let { full + it }
            // C000-CFFF is plain WRAM; D000-DFFF read in WRAM bank 1 (a Color cart may page it), as the readers do.
            val addr = if (flags >= 0xD000) 0x10000L or flags.toLong() else flags.toLong()
            // Gen 1 (EXP1: DivideExpDataByNumMonsGainingExp) keeps wIsInBattle right before wPartyGainExpFlags in every
            // build of pokered's WRAM (GbExpShareGateTest checks it against each config); Gen 2's battle byte isn't next to
            // its participants', so the host hands it to [ExpShare.mark] from the game's config.
            val battle = if (s === EXP1) addr - 1 else 0L
            if (flags !in 0xC000..0xDFFF) null
            else ExpShare.Found(addr, full, width = 1, battle = battle, modern = modern)
        }
        // NO HMS NEEDED only on the carts it was tried in: the hacks on this code (PureRed / PureBlue, Yellow Legacy, Crystal
        // Legacy, the Gen II Graphics builds) match its pieces too, but nobody has played them with it.
        val hm = if (sha1(rom).hex() in HM_CARTS) hmGen1(rom, ::one) ?: hmGen2(rom, ::one) else null
        return Found(tms, text, beep, poisonPatch, exp, runPatch(rom, ::one), levelCap(rom), hm, catchPatch(rom, ::one), fishPatch(rom, ::one), nickPatch(rom, ::one), clickPatch(rom, ::one))
    }

    /** The carts [Found.hm] is built for: the German, French, Italian and Spanish Red, Blue, Yellow, Gold, Silver and Crystal
     * (the English ones take [HmFreeGb]'s generated patch). */
    private val HM_CARTS: Set<String> by lazy {
        with(TelemetrySampler) {
            setOf(RED_DE_SHA1, BLUE_DE_SHA1, RED_FR_SHA1, BLUE_FR_SHA1, RED_IT_SHA1, BLUE_IT_SHA1, RED_ES_SHA1, BLUE_ES_SHA1,
                YELLOW_DE_SHA1, YELLOW_FR_SHA1, YELLOW_IT_SHA1, YELLOW_ES_SHA1, CRYSTAL_DE_SHA1, GOLD_DE_SHA1, SILVER_DE_SHA1) +
                GEN2_EUROPE_SHA1S
        }
    }

    // A cart offset's CPU address while its bank is mapped (bank 0 at 0000-3FFF, the others at 4000-7FFF), and back.
    private fun cpuOf(off: Int) = if (off < 0x4000) off else 0x4000 + off % 0x4000
    private fun offIn(bank: Int, cpu: Int) = if (cpu < 0x4000) cpu else bank * 0x4000 + cpu - 0x4000
    private fun lohi(v: Int) = listOf(v and 0xFF, v shr 8)

    /** The trampoline at [at] first, then the hook to it, so the hook never lands on a half-written trampoline; 4 bytes at
     * most a piece (pk_cheats_patch), each checking its own bytes. */
    private fun hmPatch(rom: ByteArray, at: Int, t: List<Int>, hook: Int, hookBytes: List<Int>): HmFree.Patch {
        fun pieces(off: Int, v: List<Int>) = (v.indices step 4).map { i ->
            val n = minOf(4, v.size - i)
            InstantText.Write(TAG + off + i, rom.copyOfRange(off + i, off + i + n), ByteArray(n) { v[i + it].toByte() })
        }
        return HmFree.Patch(pieces(at, t) + pieces(hook, hookBytes))
    }

    /** Where a [size]-byte trampoline goes in [bank]'s padding: 32 bytes clear of its end (RUNNING SHOES' trampoline takes
     * the last 21 at most), in a run of at least size + 48; null where the cart has less. */
    private fun placeHm(rom: ByteArray, bank: Int, size: Int): Int? {
        val end = (bank + 1) * 0x4000
        if (end > rom.size || run(rom, bank) < size + 48) return null
        return end - 32 - size
    }

    /**
     * NO HMS NEEDED, Gen 1 ([Found.hm]): DisplayFieldMoveMonMenu calls a trampoline in its bank's padding instead of
     * GetMonFieldMoves. It calls GetMonFieldMoves, then adds each HM whose badge is in and that isn't listed yet while the
     * list has room (wFieldMoves' four), with FieldMoveDisplayData's name index and leftmost column for it: the menu's box,
     * cursor and handlers then take it as one of the Pokémon's own.
     */
    private fun hmGen1(rom: ByteArray, one: (IntArray) -> Int?): HmFree.Patch? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
        val menu = one(HM1_MENU) ?: return null
        val moves = u16(menu + 2)
        val num = u16(menu + 15)
        if (num != moves + 4 || moves !in 0xC000..0xDFFF) return null
        val getMoves = u16(menu + 12)
        val bank = menu / 0x4000
        val badges = one(HM1_BADGES)?.let { u16(it + 4) }?.takeIf { it in 0xC000..0xDFFF } ?: return null
        // The look-up sits in GetMonFieldMoves, which the menu calls without a bank switch: its bank or bank 0.
        val hit = one(HM1_TABLE)?.takeIf { it / 0x4000 == bank || it < 0x4000 } ?: return null
        val table = offIn(hit / 0x4000, u16(hit + 2))
        // FieldMoveDisplayData: move id, name index, leftmost column, to the $ff.
        val display = HashMap<Int, Pair<Int, Int>>()
        var i = table
        while (i + 2 < rom.size && u8(i) != 0xFF && display.size < 32) { display[u8(i)] = u8(i + 1) to u8(i + 2); i += 3 }
        val entries = GEN1_HMS.map { (move, badge) -> display[move]?.let { (name, x) -> listOf(badge, name, x) } ?: return null }
        val size = 54 + entries.size * 3 + 1
        val at = placeHm(rom, bank, size) ?: return null
        val t = ArrayList<Int>()
        t += listOf(0xCD) + lohi(getMoves)                                  // call GetMonFieldMoves
        t += listOf(0xFA) + lohi(badges) + 0x4F                             // ld a, [wObtainedBadges]; ld c, a
        t += listOf(0x21) + lohi(cpuOf(at + 54))                            // ld hl, the HMs below
        t += listOf(0xFA) + lohi(num) + listOf(0xFE, 0x04, 0xD0)            // .next: ld a, [wNumFieldMoves]; cp 4; ret nc
        t += listOf(0x2A, 0xA7, 0xC8, 0xA1)                                 // ld a, [hli]; and a; ret z (the end); and c (its badge)
        t += listOf(0x2A, 0x46, 0x23, 0x28, (10 - 25) and 0xFF)             // ld a, [hli]; ld b, [hl]; inc hl; jr z, .next
        t += listOf(0xE5, 0x57, 0x21) + lohi(moves)                         // push hl; ld d, a; ld hl, wFieldMoves
        t += listOf(0x2A, 0xA7, 0x28, 5, 0xBA, 0x28, 14, 0x18, (30 - 39) and 0xFF) // .dup: the first free one, or listed already
        t += listOf(0x2B, 0x72, 0x21) + lohi(num)                           // .free: dec hl; ld [hl], d; ld hl, wNumFieldMoves
        t += listOf(0x34, 0x23, 0x7E, 0xB8, 0x38, 1, 0x70)                  // inc [hl]; inc hl; the leftmost column = min(it, b)
        t += listOf(0xE1, 0x18, (10 - 54) and 0xFF)                         // .skip: pop hl; jr .next
        check(t.size == 54)
        entries.forEach { t += it }                                         // badge bit, name index, leftmost column
        t += 0
        check(t.size == size)
        return hmPatch(rom, at, t, menu + 11, listOf(0xCD) + lohi(cpuOf(at)))
    }

    /**
     * NO HMS NEEDED, Gen 2 ([Found.hm]): CheckPartyMove's first three bytes (`ld e, 0; xor a`) jump to a trampoline near
     * the end of its bank, which runs the game's own check (from its `ld [wCurPartyMon], a`, with e and a set as it would)
     * and keeps its answer when someone knows the move. Else, for an HM, it walks the party as the game does and hands the
     * first Pokémon that isn't an egg to the game's own .yes (wCurPartyMon = it, no carry); a TM or a party of eggs gets the
     * game's carry. d (the move) comes back from the game's check untouched.
     */
    private fun hmGen2(rom: ByteArray, one: (IntArray) -> Int?): HmFree.Patch? {
        val f = one(HM2) ?: return null
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        val size = 8 + GEN2_HMS.size * 4 + 2 + 25 + 2
        val at = placeHm(rom, f / 0x4000, size) ?: return null
        val t = ArrayList<Int>()
        t += listOf(0x1E, 0x00, 0xAF, 0xCD) + lohi(cpuOf(f + 3)) + listOf(0xD0, 0x7A)  // ld e, 0; xor a; call the check; ret nc; ld a, d
        val hm = t.size + GEN2_HMS.size * 4 + 2
        GEN2_HMS.forEach { id -> t += listOf(0xFE, id, 0x28, hm - (t.size + 4)) }      // cp HM; jr z, .hm
        t += listOf(0x37, 0xC9)                                                         // scf; ret
        check(t.size == hm)
        val loop = hm + 2
        val fail = loop + 23
        t += listOf(0x1E, 0x00)                                                         // .hm: ld e, 0
        t += listOf(0x4B, 0x06, 0x00, 0x21, u8(f + HM2_SPECIES), u8(f + HM2_SPECIES + 1), 0x09, 0x7E, 0xA7)
        t += listOf(0x28, fail - (t.size + 2))                                          // and a; jr z, .fail
        t += listOf(0xFE, 0xFF, 0x28, fail - (t.size + 4))                              // cp -1; jr z, .fail
        t += listOf(0xFE, u8(f + HM2_EGG), 0xC2) + lohi(cpuOf(f + HM2_YES))             // cp EGG; jp nz, .yes
        t += listOf(0x1C, 0x18, (loop - (t.size + 3)) and 0xFF)                         // inc e; jr .loop
        check(t.size == fail)
        t += listOf(0x37, 0xC9)                                                         // .fail: scf; ret
        check(t.size == size)
        val check = hmPatch(rom, at, t, f, listOf(0xC3) + lohi(cpuOf(at)))
        // Both trampolines take their bank's same last bytes: the menu's only where it's another bank (it always is so far).
        return hmMenu2(rom, one, notInBank = f / 0x4000)?.let { HmFree.Patch(check.writes + it.writes) } ?: check
    }

    /**
     * NO HMS NEEDED, Gen 2's party menu: GetMonSubmenuItems' `ld a, MONMENUITEM_STATS; call AddMonMenuItem` becomes a call
     * to a trampoline that adds FLY (STORMBADGE) and FLASH (ZEPHYRBADGE) when they aren't listed yet and leave room for
     * the rest and CANCEL (fewer than 3 items so far), not in a link, then adds STATS as the game would. The menu's own
     * handlers run them with their badge checks. The same code as the English carts' (scripts/hm_free_gb.asm's HmMenu2),
     * its addresses read from the cart: wLinkMode from the routine, wMonSubmenuCount / wMonSubmenuItems from AddMonMenuItem,
     * wJohtoBadges from the engine flags' table (its eight bits, then wKantoBadges' eight).
     */
    private fun hmMenu2(rom: ByteArray, one: (IntArray) -> Int?, notInBank: Int): HmFree.Patch? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
        val m = one(HM2_MENU) ?: return null
        val bank = m / 0x4000
        if (bank == notInBank) return null
        val add = u16(m + HM2_MENU_ADD)
        if (u16(m + HM2_MENU_STATS + 3) != add || add !in 0x4000..0x7FFF) return null
        val addAt = offIn(bank, add)
        if (addAt + HM2_ADD.size > rom.size || HM2_ADD.indices.any { HM2_ADD[it] != ANY && u8(addAt + it) != HM2_ADD[it] }) return null
        val count = u16(addAt + 4)
        val items = u16(addAt + 14)
        if (u16(addAt + 9) != count || items != count + 1) return null
        val link = u16(m + HM2_MENU_LINK)
        val badges = johtoBadges(rom) ?: return null
        val size = 55
        val at = placeHm(rom, bank, size) ?: return null
        val addFn = cpuOf(at + 31)
        val t = ArrayList<Int>()
        t += listOf(0xFA) + lohi(link) + listOf(0xA7, 0x20, 0x14)                       // ld a, [wLinkMode]; and a; jr nz, .done
        t += listOf(0xFA) + lohi(badges) + listOf(0xCB, 0x6F, 0x3E, 0x02, 0xC4) + lohi(addFn) // bit STORMBADGE; FLY; call nz, .add
        t += listOf(0xFA) + lohi(badges) + listOf(0xCB, 0x47, 0x3E, 0x06, 0xC4) + lohi(addFn) // bit ZEPHYRBADGE; FLASH; call nz, .add
        t += listOf(0x3E, 0x0F, 0xC3) + lohi(add)                                       // .done: ld a, STATS; jp AddMonMenuItem
        check(t.size == 31)
        t += listOf(0x5F, 0xFA) + lohi(count) + listOf(0xFE, 0x03, 0xD0, 0x47)           // .add: ld e, a; 3 items or more: ret
        t += listOf(0x21) + lohi(items) + listOf(0xA7, 0x28, 0x06)                       // ld hl, wMonSubmenuItems; none yet: .put
        t += listOf(0x2A, 0xBB, 0xC8, 0x05, 0x20, 0xFA)                                 // listed already: ret
        t += listOf(0x7B, 0xC3) + lohi(add)                                             // .put: ld a, e; jp AddMonMenuItem
        check(t.size == size)
        return hmPatch(rom, at, t, m + HM2_MENU_STATS, listOf(0xCD) + lohi(cpuOf(at)) + listOf(0x00, 0x00))
    }

    /** wJohtoBadges: the first engine-flags run of eight `dwb` entries on one address, bits 1 to 128, followed by the
     * same on the next address (wKantoBadges). */
    private fun johtoBadges(rom: ByteArray): Int? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
        fun run(i: Int, a: Int) = (0 until 8).all { u16(i + 3 * it) == a && u8(i + 3 * it + 2) == 1 shl it }
        for (i in 0 until rom.size - 48) {
            val a = u16(i)
            if (a in 0xC000..0xDFFF && run(i, a) && run(i + 24, a + 1)) return a
        }
        return null
    }

    // LEVEL CAP. Gen 1's GainExperience: `ld a, [wLinkState]; cp LINK_STATE_BATTLING; ret z; call DivideExpDataByNumMonsGainingExp;
    // ld hl, wPartyMon1; xor a; ld [wWhichPokemon], a`, then .partyMonLoop's `inc hl; ld a, [hli]; or [hl]; jp z, .nextMon`.
    private val CAP1_LOOP = sig("fa????fe04c8cd????21????afea????232ab6ca????")
    // Its EXP cut: `call GetMonHeader; ld d, MAX_LEVEL; callfar CalcExperience` (ld hl; ld b; call Bankswitch), then hExperience
    // into b, c, d and `pop hl`.
    private val CAP1_MAX = sig("cd????166421????06??cd????f0??47f0??4ff0??57e1")
    // Gen 2's GiveExperiencePoints: `call .EvenlyDivideExpAmongParticipants; xor a; ld [wCurPartyMon], a; ld bc, wPartyMon1Species`,
    // then .loop's `ld hl, MON_HP; add hl, bc; ld a, [hli]; or [hl]; jp z, .next_mon`.
    private val CAP2_LOOP = sig("cd????afea????01????212200092ab6ca????")
    // Its EXP cut: `push bc; ld d, MAX_LEVEL; callfar CalcExpAtLevel` (ld hl; ld a; rst FarCall); `pop bc; ld hl, MON_EXP + 2; add hl, bc`.
    private val CAP2_MAX = sig("c5166421????3e??cfc121??0009")
    // AnimateExpBar's: `ld d, MAX_LEVEL; callfar CalcExpAtLevel`, then hProduct into b, c, d and `ld hl, wTempMonExp + 2`.
    private val CAP2_BAR = sig("166421????3e??cff0??47f0??4ff0??5721????")
    // The level read after CalcLevel: `pop bc; ld hl, MON_LEVEL; add hl, bc; ld a, [hl]` (twice in the bank, both MON_LEVEL).
    private val CAP2_LEVEL = sig("c121??00097e")
    /** Gen 1's party_struct level (MON_LEVEL, 0x21) from .partyMonLoop's hl after `ld a, [hli]` (the struct + 2). */
    private const val GEN1_LEVEL_FROM_HL = 0x1F
    /** The trampoline's place: this far from its bank's end, between NO HMS NEEDED's / RUNNING SHOES' last ~100 bytes and
     * EXP SHARE MODERN's routine (160 bytes and more from the end), should either be in the same bank. */
    private const val CAP_FROM_END = 130

    /**
     * LEVEL CAP ([LevelCap.Found.writer]): the loop's HP check (`ld a, [hli]; or [hl]; jp z, .next`, 5 bytes) made a `jp` to a
     * trampoline that runs it and then skips a Pokémon at the cap or past it to .next too, and the EXP cut's MAX_LEVEL made
     * the cap (Gen 2's EXP bar's with it). All in one bank (the loop's), the trampoline in its padding; null where a part
     * isn't there once (Japanese Green: no padding in its bank).
     */
    internal fun levelCap(rom: ByteArray): LevelCap.Found? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun one(s: IntArray): Int? = hits(rom, s).singleOrNull()
        fun cpu(off: Int) = if (off < 0x4000) off else 0x4000 + off % 0x4000
        fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        val gen1 = one(CAP1_LOOP)
        val loop = gen1?.let { it + 17 } ?: one(CAP2_LOOP)?.let { it + 14 } ?: return null
        val bank = loop / 0x4000
        val maxes = if (gen1 != null) listOfNotNull(one(CAP1_MAX)?.let { it + 4 })
            else listOfNotNull(one(CAP2_MAX)?.let { it + 2 }, one(CAP2_BAR)?.let { it + 1 })
        if (maxes.size != (if (gen1 != null) 1 else 2) || maxes.any { it / 0x4000 != bank || u8(it) != 100 }) return null
        val level = if (gen1 != null) null else hits(rom, CAP2_LEVEL).filter { it / 0x4000 == bank }.map { u8(it + 2) }.distinct().singleOrNull() ?: return null
        val end = (bank + 1) * 0x4000
        val size = if (gen1 != null) 22 else 18
        val at = end - CAP_FROM_END
        if (end > rom.size || run(rom, bank) < CAP_FROM_END) return null
        // .next's address, from the hook's own `jp z`; the way back is right after the hook.
        val next = u8(loop + 3) or (u8(loop + 4) shl 8)
        val back = cpu(loop + 5)
        val hook = b(0xC3, cpu(at) and 0xFF, cpu(at) shr 8, 0, 0)
        fun pieces(off: Int, value: ByteArray) = (value.indices step 4).map { i ->
            val n = minOf(4, value.size - i)
            InstantText.Write(TAG + off + i, rom.copyOfRange(off + i, off + i + n), value.copyOfRange(i, i + n))
        }
        return LevelCap.Found(emptyList()) { cap ->
            // ld a, [hli]; or [hl]; jp z, .next - the game's own check - then the level against the cap.
            val hp = b(0x2A, 0xB6, 0xCA, next and 0xFF, next shr 8)
            val t = hp + if (gen1 != null)
                // push de; push hl; ld de, MON_LEVEL - 2; add hl, de; ld a, [hl]; pop hl; pop de; cp cap; jp nc, .next; jp back
                b(0xD5, 0xE5, 0x11, GEN1_LEVEL_FROM_HL, 0, 0x19, 0x7E, 0xE1, 0xD1, 0xFE, cap, 0xD2, next and 0xFF, next shr 8,
                    0xC3, back and 0xFF, back shr 8)
            else
                // ld hl, MON_LEVEL; add hl, bc; ld a, [hl]; cp cap; jp nc, .next; jp back (hl is loaded again after the check)
                b(0x21, level!!, 0, 0x09, 0x7E, 0xFE, cap, 0xD2, next and 0xFF, next shr 8, 0xC3, back and 0xFF, back shr 8)
            check(t.size == size)
            // The trampoline first, then the jump to it, then the cuts: never a jump to half a trampoline.
            pieces(at, t) + pieces(loop, hook) + maxes.map { InstantText.Write(TAG + it, byteArrayOf(100), byteArrayOf(cap.toByte())) }
        }
    }

    // ALWAYS CATCH. Gen 1's ItemUseBall.loop (pokered / pokeyellow): `call Random; ld b, a; ld hl, wCurItem; ld a, [hl];
    // cp MASTER_BALL; jp z, .captured; cp POKE_BALL; jr z`. The ghost (Pokemon Tower's, the Marowak) and the old man's
    // tutorial are decided before the loop, trainers' Pokemon and a full box before that.
    private val CATCH1 = sig("cd????4721????7efe01ca????fe0428")
    private const val CATCH1_JP = 10
    // Gen 2's PokeBallEffect (pokegold / pokecrystal), after its trainer / full box checks: `ld a, [wBattleType];
    // cp BATTLETYPE_TUTORIAL; jp z, .catch_without_fail; ld a, [wCurItem]; cp MASTER_BALL; jp z, .catch_without_fail;
    // ld a, [wCurItem]; ld c, a; ld hl, BallMultiplierFunctionTable`.
    private val CATCH2 = sig("fa????fe??ca????fa????fe01ca????fa????4f21")
    private const val CATCH2_JP = 13
    // EASY FISHING. Gen 1's ItemUseGoodRod.RandomLoop: `call Random; srl a; jr c, .SetBite` (carry = no bite); `and %11;
    // cp 2; jr nc, .RandomLoop`.
    private val ROD_GOOD1 = sig("cd????cb3f38??e603fe0230")
    // Red / Blue's ReadSuperRodData: `ld e, 0; .RandomLoop: call Random; srl a; ret c` (50% no bite); `and %11; cp b; jr nc`.
    private val ROD_SUPER_RED = sig("1e00cd????cb3fd8e603b830")
    // Yellow's ItemUseSuperRod: `ld a, 1; ld [wRodResponse], a; call Random; and 1; jr nz, RodResponse; xor a;
    // ld [wRodResponse], a` (half the casts no bite; the 1 left in a is RodResponse's bite).
    private val ROD_SUPER_YELLOW = sig("3e01ea????cd????e60120??afea????")
    // Gen 2's Fish.Fish: `call Random; cp [hl]; jr nc, .no_bite` (the fish group's bite chance), then the rod's table:
    // `inc hl; ld e, b; ld d, 0; add hl, de; add hl, de; ld a, [hli]; ld h, [hl]; ld l, a`.
    private val FISH2 = sig("cd????be30??2358160019192a666f")

    /** ALWAYS CATCH: the Master Ball's `jp z` made a `jp`, so every ball takes the sure catch's way (its own shakes, text,
     * Pokedex entry and nickname); null where the cart doesn't hold exactly one of the shapes. */
    private fun catchPatch(rom: ByteArray, one: (IntArray) -> Int?): InstantText.Patch? {
        val at = one(CATCH1)?.let { it + CATCH1_JP } ?: one(CATCH2)?.let { a ->
            // Both jumps go to .catch_without_fail.
            if (rom[a + 6] != rom[a + CATCH2_JP + 1] || rom[a + 7] != rom[a + CATCH2_JP + 2]) null else a + CATCH2_JP
        } ?: return null
        return InstantText.Patch(listOf(InstantText.Write(TAG + at, rom.copyOfRange(at, at + 3), byteArrayOf(0xC3.toByte()))))
    }

    /** EASY FISHING: every cast where the map has fish bites. Gen 1: the Good Rod's coin toss and the Super Rod's (the Old
     * Rod always bites); Gen 2: Fish's bite chance (the map's fish group decides whether there's anything, as before). The
     * games have no rounds of dots to cut. All of a cart's rolls or none. */
    private fun fishPatch(rom: ByteArray, one: (IntArray) -> Int?): InstantText.Patch? {
        fun nop(at: Int, n: Int) = InstantText.Write(TAG + at, rom.copyOfRange(at, at + n), ByteArray(n))
        one(FISH2)?.let { return InstantText.Patch(listOf(nop(it + 4, 2))) }
        val good = one(ROD_GOOD1) ?: return null
        val sup = one(ROD_SUPER_RED)?.let { nop(it + 7, 1) }
            // Yellow: its `call Random` made `ld a, 1; nop`, so `and 1` leaves 1 (a bite) for RodResponse.
            ?: one(ROD_SUPER_YELLOW)?.let { at -> InstantText.Write(TAG + at + 5, rom.copyOfRange(at + 5, at + 8), byteArrayOf(0x3E, 0x01, 0x00)) }
            ?: return null
        return InstantText.Patch(listOf(nop(good + 5, 2), sup))
    }

    // Gen 1's AskName: `call GetMonName; ld hl, DoYouWantToNicknameText; call PrintText; hlcoord 14, 7; lb bc, 8, 15 (14 in
    // German); ld a, TWO_OPTION_MENU; ld [wTextBoxID], a; call DisplayTextBoxID; pop hl; ld a, [wCurrentMenuItem]; and a;
    // jr nz, .declinedNickname`.
    private val NICK1 = sig("cd????21????cd????21????01??083e14ea????cd????e1fa????a720??")
    // Gen 2's PokeBallEffect: `ld hl, AskGiveNicknameText; call PrintText; ld a, [wCurPartySpecies]; ld [wNamedObjectIndex], a;
    // call GetPokemonName; call YesNoBox`, then `jp c` (the party) or `jr c` (the box).
    private val NICK2 = sig("21????cd????fa????ea????cd????cd????")
    private const val NICK2_YESNO = 15

    /** SKIP NICKNAMES. Gen 2's catch gives the words and the two calls the other two questions are told by; all three kinds, or
     * just the catch's where a hack has no other. */
    private fun nickPatch(rom: ByteArray, one: (IntArray) -> Int?): InstantText.Patch? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun write(at: Int, vararg v: Int) = InstantText.Write(TAG + at, rom.copyOfRange(at, at + v.size), ByteArray(v.size) { v[it].toByte() })
        one(NICK1)?.let { at ->
            // `pop hl; jr .declinedNickname` over the `ld hl`.
            val text = at + 3
            val declined = at + NICK1.size + rom[at + NICK1.size - 1]
            val by = declined - (text + 3)
            return if (by in 0..127) InstantText.Patch(listOf(write(text, 0xE1, 0x18, by))) else null
        }
        // A question's words, through `text_far` where it is one.
        fun words(at: Int): List<Byte>? {
            fun off(bank: Int, p: Int) = if (p < 0x4000) p else bank * 0x4000 + p - 0x4000
            var o = off(at / 0x4000, u8(at + 1) or (u8(at + 2) shl 8))
            if (o + 4 > rom.size) return null
            if (u8(o) == 0x16) o = off(u8(o + 3), u8(o + 1) or (u8(o + 2) shl 8))
            return if (o + 12 <= rom.size) rom.slice(o until o + 12) else null
        }
        val asks = hits(rom, NICK2).filter { u8(it + NICK2.size) == 0xDA || u8(it + NICK2.size) == 0x38 }
        val caught = asks.groupBy { Triple(words(it), rom.slice(it + 4..it + 5), rom.slice(it + NICK2_YESNO + 1..it + NICK2_YESNO + 2)) }
            .filter { it.key.first != null && it.value.size == 2 }.entries.singleOrNull() ?: return null
        val (words, print, yesNo) = caught.key
        val writes = caught.value.flatMap { listOf(write(it + 3, 0, 0, 0), write(it + NICK2_YESNO, 0x37, 0, 0)) }.toMutableList()
        fun same(call: Int) = intArrayOf(0x21, ANY, ANY, 0xCD, print[0].toInt() and 0xFF, print[1].toInt() and 0xFF,
            call, yesNo[0].toInt() and 0xFF, yesNo[1].toInt() and 0xFF)
        // The hatched egg's `call YesNoBox`, and the gift's `jp YesNoBox` (its caller takes the carry).
        for (at in hits(rom, same(0xCD)).filter { words(it) == words }) writes += listOf(write(at + 3, 0, 0, 0), write(at + 6, 0x37, 0, 0))
        for (at in hits(rom, same(0xC3)).filter { words(it) == words }) writes += listOf(write(at + 3, 0, 0, 0), write(at + 6, 0x37, 0xC9, 0))
        return InstantText.Patch(writes)
    }

    // TEXT CLICK, Gen 1's ManualTextScroll: `ld a, [wLinkState]; cp LINK_STATE_BATTLING; jr z, .inLinkBattle; call
    // WaitForTextScrollButtonPress; ld a, SFX_PRESS_AB; jp PlaySound`, .inLinkBattle: `ld c, 65; jp DelayFrames`.
    private val CLICK1 = sig("fa????fe0428??cd????3e??c3????0e41c3????")
    private const val CLICK1_JP = 12
    // Yellow's has one more call between the wait and the sound.
    private val CLICK1_YELLOW = sig("fa????fe04280bcd????cd????3e??c3????0e41c3????")
    private const val CLICK1_YELLOW_JP = 15
    // Gen 2's PromptButton: `ld a, [wLinkMode]; and a; jr nz, .link; call .wait_input; push de; ld de, SFX_READ_TEXT_2;
    // call PlaySFX; pop de; ret`, .link: `ld c, 65; jp DelayFrames`.
    private val CLICK2 = sig("fa????a720??cd????d511????cd????d1c90e41c3????")
    private const val CLICK2_CALL = 13

    /** TEXT CLICK off. */
    private fun clickPatch(rom: ByteArray, one: (IntArray) -> Int?): InstantText.Patch? {
        val (at, value) = one(CLICK1)?.let { it + CLICK1_JP to byteArrayOf(0xC9.toByte()) }
            ?: one(CLICK1_YELLOW)?.let { it + CLICK1_YELLOW_JP to byteArrayOf(0xC9.toByte()) }
            ?: one(CLICK2)?.let { it + CLICK2_CALL to ByteArray(3) } ?: return null
        return InstantText.Patch(listOf(InstantText.Write(TAG + at, rom.copyOfRange(at, at + 3), value)))
    }

    /**
     * RUNNING SHOES ([Found.run]): the hook and its trampoline, or null. The trampoline sits at the end of the hook's bank,
     * in a run of the cart's padding (one byte, 00 or FF, to the bank's end) longer than itself: its write expects that
     * padding, so a cart that uses the space is refused there.
     */
    private fun runPatch(rom: ByteArray, one: (IntArray) -> Int?): InstantText.Patch? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun place(bank: Int, size: Int): Int? {
            val end = (bank + 1) * 0x4000
            if (end > rom.size) return null
            val fill = rom[end - 1]
            if (u8(end - 1) != 0 && u8(end - 1) != 0xFF) return null
            var start = end
            while (start > bank * 0x4000 && rom[start - 1] == fill) start--
            return if (end - start > size) end - size else null
        }
        // A cart offset's CPU address while its bank is mapped (bank 0 at 0000-3FFF, the others at 4000-7FFF).
        fun cpu(off: Int) = if (off < 0x4000) off else 0x4000 + off % 0x4000
        fun jp(to: Int) = byteArrayOf(0xC3.toByte(), (to and 0xFF).toByte(), (to shr 8).toByte())
        fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        // A Game Boy cart's patch is written 4 bytes at most at a time (pk_cheats_patch), each piece checking its own bytes:
        // the trampoline first, then the jump to it, so the jump never lands on a half-written trampoline.
        fun pieces(off: Int, value: ByteArray) = (value.indices step 4).map { i ->
            val n = minOf(4, value.size - i)
            InstantText.Write(TAG + off + i, rom.copyOfRange(off + i, off + i + n), value.copyOfRange(i, i + n))
        }
        fun patch(hook: Int, hookSize: Int, trampoline: ByteArray, at: Int) = InstantText.Patch(
            pieces(at, trampoline) + pieces(hook, jp(cpu(at)) + ByteArray(hookSize - 3)))
        one(RUN_RED)?.let { hook ->
            if (hook >= 0x4000) return null
            val joy = one(RUN_RED_SPEEDUP)?.let { u8(it + 13) } ?: return null
            val at = place(0, 21) ?: return null
            // ld a, [wWalkBikeSurfState]; dec a; jr z, .bike; inc a; jr nz, .normal; ldh a, [hJoyHeld]; and B; jr z, .normal
            // .bike: jp the ledge check; .normal: jp .normalPlayerSpriteAdvancement
            val t = b(0xFA, u8(hook + 1), u8(hook + 2), 0x3D, 0x28, 9, 0x3C, 0x20, 9, 0xF0, joy, 0xE6, 0x02, 0x28, 3) +
                jp(cpu(hook + 6)) + jp(cpu(hook + 16))
            return patch(hook, 6, t, at)
        }
        one(RUN_YELLOW)?.let { hook ->
            if (hook >= 0x4000) return null
            val at = place(0, 16) ?: return null
            // ld a, [wWalkBikeSurfState]; dec a; jr z, .bike; inc a; ret nz; ldh a, [hJoyHeld]; and B; ret z
            // .bike: jp DoBikeSpeedup's ledge check
            val t = b(0xFA, u8(hook + 1), u8(hook + 2), 0x3D, 0x28, 7, 0x3C, 0xC0, 0xF0, u8(hook + 24), 0xE6, 0x02, 0xC8) +
                jp(cpu(hook + 5))
            return patch(hook, 5, t, at)
        }
        one(RUN_GS)?.let { hook ->
            val bank = hook / 0x4000
            val joy = hits(rom, RUN_GS_DPAD).singleOrNull { it / 0x4000 == bank }?.let { u8(it + 1) } ?: return null
            // Gen 2 carts keep 64 bytes or more of padding there; a hack with less is left alone (Prism: 27).
            val at = place(bank, 18)?.takeIf { (bank + 1) * 0x4000 - it >= 18 && run(rom, bank) >= 64 } ?: return null
            // ld a, [wPlayerState]; cp BIKE; ret z; cp SKATE; ret z; and a; ret nz; ldh a, [hJoyDown]; and B; xor B; ret
            val t = b(0xFA, u8(hook + 1), u8(hook + 2), 0xFE, 0x01, 0xC8, 0xFE, 0x02, 0xC8, 0xA7, 0xC0, 0xF0, joy, 0xE6, 0x02, 0xEE, 0x02, 0xC9)
            return patch(hook, 3, t, at)
        }
        return null
    }

    /** The padding run at the end of [bank] (one byte, 00 or FF): its length. */
    private fun run(rom: ByteArray, bank: Int): Int {
        val end = (bank + 1) * 0x4000
        if (end > rom.size) return 0
        val fill = rom[end - 1]
        var start = end
        while (start > bank * 0x4000 && rom[start - 1] == fill) start--
        return end - start
    }

    /** A Game Boy cart file: its header's logo check (0x104) and size. */
    fun find(path: okio.Path): Found? = runCatching {
        val bytes = path.readBytes()
        if (!isGameBoyRom(bytes)) null else find(bytes)
    }.getOrNull()

    private fun isGameBoyRom(b: ByteArray) = b.size >= 0x150 && (b[0x104].toInt() and 0xFF) == 0xCE && (b[0x105].toInt() and 0xFF) == 0xED

    private fun hits(rom: ByteArray, s: IntArray): List<Int> {
        val out = ArrayList<Int>()
        var i = 0
        while (i + s.size <= rom.size) {
            var ok = true
            for (k in s.indices) if (s[k] != ANY && (rom[i + k].toInt() and 0xFF) != s[k]) { ok = false; break }
            if (ok) out += i
            i++
        }
        return out
    }

    private fun sig(hex: String) = IntArray(hex.length / 2) { i ->
        val p = hex.substring(i * 2, i * 2 + 2)
        if (p == "??") ANY else p.toInt(16)
    }

    /**
     * EXP SHARE's MODERN on Gen 2 ([ExpShare.Found.modern], FULL's `ret` added by the caller): as Gen 6 pays a win. The ones
     * that fought are paid first, each with the game's box, level-ups and new moves; then one line for the rest; then the rest,
     * half each, with their level-ups and moves but no "gained N EXP. Points!" box. Who fought is
     * wBattleParticipantsIncludingFainted, which the game sets as each one goes out and EXP SHARE never touches (SPLIT's
     * every-frame mark is on wBattleParticipantsNotFainted, the byte the loop pays). The pass is kept in
     * wGivingExperienceToExpShareHolders, which only the battle's win code writes (0, then 1 for a held Exp. Share's pass) and
     * nothing reads: 2 = the rest's pass.
     *  - The loop's NotFainted check (`ld hl, wBattleParticipantsNotFainted; ... predef SmallFarFlagAction; ld a, c; and a`)
     *    calls T0: marked and, on the first pass, a fighter; on the rest's pass, not one; the holders' pass as the game.
     *  - The gained box's `ld hl, Text_MonGainedExpPoint; call BattleTextbox` calls T1: on the rest's pass wStringBuffer2's EXP
     *    is halved (the game reads it back right after) and no box shows, else the game's box. The EXP bar only moves for the
     *    one out (AnimateExpBar).
     *  - .done's `jp ResetBattleParticipants` goes by T2: after the first pass, with anyone marked who didn't fight, it shows
     *    the line and runs GiveExperiencePoints' loop again as the rest's pass; after that one it puts the byte back to 0.
     * All in GiveExperiencePoints' bank (Gen 2's battle bank), clear of the other trampolines, in the cart's padding; the
     * line in the cart's language (English, German, French, Italian, Spanish).
     */
    private fun expModern(rom: ByteArray, divide: Int, notFainted: Int): List<InstantText.Write>? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
        fun cpu(off: Int) = if (off < 0x4000) off else 0x4000 + off % 0x4000
        fun lohi(v: Int) = listOf(v and 0xFF, v shr 8)
        val bank = divide / 0x4000
        fun inBank(s: IntArray) = hits(rom, s).filter { it / 0x4000 == bank }
        val text = inBank(EXP_TEXT).singleOrNull() ?: return null
        val done = inBank(EXP_DONE).singleOrNull() ?: return null
        val reset = inBank(EXP_RESET).singleOrNull { u16(it + 2) == notFainted } ?: return null
        val hold = inBank(EXP_HOLD).singleOrNull { u16(it + 10) == notFainted } ?: return null
        val curMon = u16(text + 1)
        val loopCheck = inBank(EXP_CHECK).singleOrNull { u16(it + 2) == notFainted && u16(it + 5) == curMon } ?: return null
        // GiveExperiencePoints' `call .EvenlyDivideExpAmongParticipants; xor a; ld [wCurPartyMon], a`: the rest's pass starts
        // there (FULL's `ret` makes the division a no-op).
        val restart = inBank(EXP_START).singleOrNull { u16(it + 1) == cpu(divide) && u16(it + 5) == curMon } ?: return null
        // The loop runs before .EvenlyDivideExpAmongParticipants, which follows .done.
        if (!(restart < loopCheck && loopCheck < text && text < done && done < divide && divide - restart < 0x400)) return null
        val gained = u16(text + EXP_TEXT_HOOK + 1)
        val textbox = u16(text + EXP_TEXT_HOOK + 4)
        val buffer2 = u16(text + 21)
        val including = u16(reset + 5)
        val pass = u16(hold + 3)
        val resetFn = u16(done + EXP_DONE.size - 2)
        if (u16(text + 16) != buffer2 + 1 || listOf(curMon, buffer2, including, pass).any { it !in 0xC000..0xDFFF }) return null
        if (cpu(reset) != resetFn) return null
        val line = when (u8(0x142).toChar()) {
            'D' -> EXP_LINE_DE; 'F' -> EXP_LINE_FR; 'I' -> EXP_LINE_IT; 'S' -> EXP_LINE_ES; else -> EXP_LINE_EN
        }
        val size = T0_SIZE + T1_SIZE + T2_SIZE + line.size
        val end = (bank + 1) * 0x4000
        // Clear of NO HMS NEEDED's and RUNNING SHOES' trampolines, should one be in this bank (they take its last ~100 bytes).
        val at = end - 160 - size
        if (end > rom.size || run(rom, bank) < size + 160) return null
        val t0 = at; val t1 = t0 + T0_SIZE; val t2 = t1 + T1_SIZE; val msg = t2 + T2_SIZE
        val t = ArrayList<Int>()
        fun rel(from: Int, to: Int) { t[from] = to - (from + 1) }
        // T0: ld a, [wCurPartyMon]; inc a; ld c, a; xor a; scf; .shift: rla; dec c; jr nz, .shift; ld b, a (the mon's bit)
        t += listOf(0xFA) + lohi(curMon) + listOf(0x3C, 0x4F, 0xAF, 0x37, 0x17, 0x0D, 0x20, 0xFC, 0x47)
        // ld a, [NotFainted]; and b; ret z; ld a, [pass]; and a; jr z, .first; dec a; jr z, .yes
        t += listOf(0xFA) + lohi(notFainted) + listOf(0xA0, 0xC8, 0xFA) + lohi(pass) + listOf(0xA7, 0x28, 0)
        val first = t.size - 1
        t += listOf(0x3D, 0x28, 0)
        val yes1 = t.size - 1
        // the rest's pass: ld a, [IncludingFainted]; and b; jr z, .yes; xor a; ret
        t += listOf(0xFA) + lohi(including) + listOf(0xA0, 0x28, 0)
        val yes2 = t.size - 1
        t += listOf(0xAF, 0xC9)
        // .first: ld a, [IncludingFainted]; and b; ret; .yes: ld a, 1; and a; ret
        rel(first, t.size)
        t += listOf(0xFA) + lohi(including) + listOf(0xA0, 0xC9)
        rel(yes1, t.size); rel(yes2, t.size)
        t += listOf(0x3E, 0x01, 0xA7, 0xC9)
        check(t.size == T0_SIZE)
        // T1: ld a, [pass]; cp 2; jr z, .half; ld hl, Text_MonGainedExpPoint; jp BattleTextbox
        t += listOf(0xFA) + lohi(pass) + listOf(0xFE, 0x02, 0x28, 0)
        val half = t.size - 1
        t += listOf(0x21) + lohi(gained) + listOf(0xC3) + lohi(textbox)
        // .half: ld hl, wStringBuffer2; srl [hl]; inc hl; rr [hl]; ret (the EXP, big-endian, halved; the game reads it back next)
        rel(half, t.size)
        t += listOf(0x21) + lohi(buffer2) + listOf(0xCB, 0x3E, 0x23, 0xCB, 0x1E, 0xC9)
        check(t.size == T0_SIZE + T1_SIZE)
        // T2: ld a, [pass]; and a; jr nz, .after; ld a, [IncludingFainted]; cpl; ld b, a; ld a, [NotFainted]; and b; jr z, .reset
        t += listOf(0xFA) + lohi(pass) + listOf(0xA7, 0x20, 0)
        val after = t.size - 1
        t += listOf(0xFA) + lohi(including) + listOf(0x2F, 0x47, 0xFA) + lohi(notFainted) + listOf(0xA0, 0x28, 0)
        val reset1 = t.size - 1
        // ld hl, the line; call BattleTextbox; ld a, 2; ld [pass], a; jp the loop again
        t += listOf(0x21) + lohi(cpu(msg)) + listOf(0xCD) + lohi(textbox) + listOf(0x3E, 0x02, 0xEA) + lohi(pass) + listOf(0xC3) + lohi(cpu(restart))
        // .after: cp 2; jr nz, .reset; xor a; ld [pass], a; .reset: jp ResetBattleParticipants
        rel(after, t.size)
        t += listOf(0xFE, 0x02, 0x20, 0)
        val reset2 = t.size - 1
        t += listOf(0xAF, 0xEA) + lohi(pass)
        rel(reset1, t.size); rel(reset2, t.size)
        t += listOf(0xC3) + lohi(resetFn)
        check(t.size == T0_SIZE + T1_SIZE + T2_SIZE)
        val all = ByteArray(t.size + line.size) { if (it < t.size) t[it].toByte() else line[it - t.size] }
        fun pieces(off: Int, value: ByteArray) = (value.indices step 4).map { i ->
            val n = minOf(4, value.size - i)
            InstantText.Write(TAG + off + i, rom.copyOfRange(off + i, off + i + n), value.copyOfRange(i, i + n))
        }
        fun call(to: Int, len: Int) = ByteArray(len).also { it[0] = 0xCD.toByte(); it[1] = (cpu(to) and 0xFF).toByte(); it[2] = (cpu(to) shr 8).toByte() }
        val hook0 = loopCheck + 1
        val hook1 = text + EXP_TEXT_HOOK
        val hook2 = done + EXP_DONE.size - 3
        // The trampolines and the line first, then the jumps to them.
        return pieces(at, all) + pieces(hook0, call(t0, EXP_CHECK_LEN)) + pieces(hook1, call(t1, 6)) +
            pieces(hook2, byteArrayOf(0xC3.toByte(), (cpu(t2) and 0xFF).toByte(), (cpu(t2) shr 8).toByte()))
    }

    /**
     * MODERN on Gen 1 ([Found.exp]'s other half, pokered / pokeyellow's GainExperience): FULL's `ret` (each one marked gets the
     * whole win), then the ones that fought get their boxes and level-ups as the game gives them, then one line for the rest,
     * then theirs. [gain] is wPartyGainExpFlags, which SPLIT marks every frame; the ones that fought are
     * wPartyFoughtCurrentEnemyFlags' bits (set with the gain bit when a Pokémon goes out, cleared at .done). The pass lives in
     * wBoostExpByExpAll: 0 the game's first pass (FaintEnemyPokemon zeroes it), 1 the EXP.ALL item's own pass (the game's, kept),
     * 2 the rest's (its "with EXP.ALL," is only read by the box, which the rest's pass doesn't show).
     *  - The loop's flag check calls T0: marked and, on the first pass, fought; on the rest's pass, not; the item's pass as the game.
     *  - `call nz, BoostExp` calls TH: the trainer boost as before, then on the rest's pass hQuotient's EXP halved (stat EXP stays).
     *  - `ld hl, GainedText; call PrintText` calls T1: no box on the rest's pass.
     *  - .done's `ld hl, wPartyGainExpFlags` jumps to T2: after the first pass, with anyone marked who didn't fight, the line and
     *    the loop again as the rest's pass; after that one the byte back to 0; then .done as the game.
     * All in GainExperience's bank, clear of the other trampolines, in the cart's padding; the line in the cart's language (German,
     * French, Italian or Spanish by the gained box's words, else English).
     */
    private fun expModernGen1(rom: ByteArray, divide: Int, gain: Int): List<InstantText.Write>? {
        fun u8(i: Int) = rom[i].toInt() and 0xFF
        fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
        fun cpu(off: Int) = if (off < 0x4000) off else 0x4000 + off % 0x4000
        fun lohi(v: Int) = listOf(v and 0xFF, v shr 8)
        val bank = divide / 0x4000
        fun inBank(s: IntArray) = hits(rom, s).filter { it / 0x4000 == bank }
        val restart = inBank(EXP1_START).singleOrNull { u16(it + 1) == cpu(divide) } ?: return null
        val curMon = u16(restart + 8)
        val loopCheck = inBank(EXP1_CHECK).singleOrNull { u16(it + 2) == gain && u16(it + 5) == curMon } ?: return null
        val boost = inBank(EXP1_BOOST).singleOrNull() ?: return null
        val print = inBank(EXP1_PRINT).singleOrNull { u16(it + 1) == curMon } ?: return null
        val gained = inBank(EXP1_GAINED).singleOrNull { cpu(it) == u16(print + 10) } ?: return null
        val done = inBank(EXP1_DONE).singleOrNull { u16(it + 1) == gain } ?: return null
        if (!(restart < loopCheck && loopCheck < boost && boost < print && print < done && done < divide && divide - restart < 0x400)) return null
        val boostFn = u16(boost + 5)
        val printText = u16(print + 13)
        val q3 = u8(boost + 12)
        val q2 = u8(boost + 20)
        val pass = u16(gained + 6)
        val fought = u16(done + 18)
        if (q2 != q3 - 1 || listOf(curMon, pass, fought).any { it !in 0xC000..0xDFFF }) return null
        // The gained box's own words: _GainedText is `text_ram wNameBuffer` (01 nn nn), then `text " ..."`.
        val far = u8(gained + 3) * 0x4000 + (u16(gained + 1) - 0x4000)
        // German " erh(ält)", French " gag(ne)", Italian " ric(eve)" after the name; Spanish opens with "¡" and the name, then " gan(ó)".
        fun at(i: Int, vararg b: Int) = far + i + b.size <= rom.size && b.indices.all { u8(far + i + it) == b[it] }
        val line = when {
            at(4, 0x7F, 0xA4, 0xB1, 0xA7) -> EXP_LINE_DE
            at(4, 0x7F, 0xA6, 0xA0, 0xA6) -> EXP_LINE_FR
            at(4, 0x7F, 0xB1, 0xA8, 0xA2) -> EXP_LINE_IT
            at(1, 0xE5, 0x50) && at(7, 0x7F, 0xA6, 0xA0, 0xAD) -> EXP_LINE_ES
            else -> EXP_LINE_EN
        }
        val size = T0_SIZE + G1_TH_SIZE + G1_T1_SIZE + G1_T2_SIZE + line.size
        val end = (bank + 1) * 0x4000
        val at = end - 160 - size
        if (end > rom.size || run(rom, bank) < size + 160) return null
        val t0 = at; val th = t0 + T0_SIZE; val t1 = th + G1_TH_SIZE; val t2 = t1 + G1_T1_SIZE; val msg = t2 + G1_T2_SIZE
        val t = ArrayList<Int>()
        fun rel(from: Int, to: Int) { t[from] = to - (from + 1) }
        // T0: the mon's bit in b, then ld a, [gain]; and b; ret z; by the pass: 0 fought, 1 the game's, 2 not fought.
        t += listOf(0xFA) + lohi(curMon) + listOf(0x3C, 0x4F, 0xAF, 0x37, 0x17, 0x0D, 0x20, 0xFC, 0x47)
        t += listOf(0xFA) + lohi(gain) + listOf(0xA0, 0xC8, 0xFA) + lohi(pass) + listOf(0xA7, 0x28, 0)
        val first = t.size - 1
        t += listOf(0x3D, 0x28, 0)
        val yes1 = t.size - 1
        t += listOf(0xFA) + lohi(fought) + listOf(0xA0, 0x28, 0)
        val yes2 = t.size - 1
        t += listOf(0xAF, 0xC9)
        rel(first, t.size)
        t += listOf(0xFA) + lohi(fought) + listOf(0xA0, 0xC9)
        rel(yes1, t.size); rel(yes2, t.size)
        t += listOf(0x3E, 0x01, 0xA7, 0xC9)
        check(t.size == T0_SIZE)
        // TH: call nz, BoostExp; ld a, [pass]; cp 2; ret nz; hQuotient + 2 / + 3 (big-endian) halved
        t += listOf(0xC4) + lohi(boostFn) + listOf(0xFA) + lohi(pass) + listOf(0xFE, 0x02, 0xC0)
        t += listOf(0xF0, q2, 0xCB, 0x3F, 0xE0, q2, 0xF0, q3, 0x1F, 0xE0, q3, 0xC9)
        check(t.size == T0_SIZE + G1_TH_SIZE)
        // T1: ld a, [pass]; cp 2; ret z; ld hl, GainedText; jp PrintText
        t += listOf(0xFA) + lohi(pass) + listOf(0xFE, 0x02, 0xC8, 0x21) + lohi(cpu(gained)) + listOf(0xC3) + lohi(printText)
        check(t.size == T0_SIZE + G1_TH_SIZE + G1_T1_SIZE)
        // T2: ld a, [pass]; and a; jr nz, .after; ld a, [fought]; cpl; ld b, a; ld a, [gain]; and b; jr z, .out
        t += listOf(0xFA) + lohi(pass) + listOf(0xA7, 0x20, 0)
        val after = t.size - 1
        t += listOf(0xFA) + lohi(fought) + listOf(0x2F, 0x47, 0xFA) + lohi(gain) + listOf(0xA0, 0x28, 0)
        val out1 = t.size - 1
        // ld hl, the line; call PrintText; ld a, 2; ld [pass], a; jp the loop's start
        t += listOf(0x21) + lohi(cpu(msg)) + listOf(0xCD) + lohi(printText) + listOf(0x3E, 0x02, 0xEA) + lohi(pass) + listOf(0xC3) + lohi(cpu(restart + 3))
        // .after: cp 2; jr nz, .out; xor a; ld [pass], a; .out: ld hl, wPartyGainExpFlags; jp .done + 3
        rel(after, t.size)
        t += listOf(0xFE, 0x02, 0x20, 0)
        val out2 = t.size - 1
        t += listOf(0xAF, 0xEA) + lohi(pass)
        rel(out1, t.size); rel(out2, t.size)
        t += listOf(0x21) + lohi(gain) + listOf(0xC3) + lohi(cpu(done + 3))
        check(t.size == T0_SIZE + G1_TH_SIZE + G1_T1_SIZE + G1_T2_SIZE)
        val all = ByteArray(t.size + line.size) { if (it < t.size) t[it].toByte() else line[it - t.size] }
        fun pieces(off: Int, value: ByteArray) = (value.indices step 4).map { i ->
            val n = minOf(4, value.size - i)
            InstantText.Write(TAG + off + i, rom.copyOfRange(off + i, off + i + n), value.copyOfRange(i, i + n))
        }
        fun jump(op: Int, to: Int, len: Int) = ByteArray(len).also { it[0] = op.toByte(); it[1] = (cpu(to) and 0xFF).toByte(); it[2] = (cpu(to) shr 8).toByte() }
        return pieces(at, all) + pieces(loopCheck + 1, jump(0xCD, t0, EXP1_CHECK_LEN)) + pieces(boost + 4, jump(0xCD, th, 3)) +
            pieces(print + 9, jump(0xCD, t1, 6)) + pieces(done, jump(0xC3, t2, 3))
    }
    private const val G1_TH_SIZE = 21
    private const val G1_T1_SIZE = 12
    private const val G1_T2_SIZE = 45

    /** A text for BattleTextbox in Gen 2's charmap: `text`, the lines (`line`, then `cont`), `prompt`. */
    private fun gen2Text(vararg lines: String): ByteArray {
        val out = ArrayList<Int>()
        out += 0x00
        lines.forEachIndexed { i, l ->
            if (i == 1) out += 0x4F else if (i > 1) out += 0x55
            // "d'" is one tile in the French carts (0xD5); é (0xBC) and ¡ (0xE5) are the Spanish carts' (their charset's).
            for (c in l.replace("d'", "\u0001")) out += when (c) {
                in 'A'..'Z' -> 0x80 + (c - 'A'); in 'a'..'z' -> 0xA0 + (c - 'a')
                ' ' -> 0x7F; '!' -> 0xE7; '.' -> 0xE8; 'ä' -> 0xC3; 'ö' -> 0xC4; 'ü' -> 0xC5
                '\u0001' -> 0xD5; 'é' -> 0xBC; '¡' -> 0xE5
                else -> error("no Gen 2 glyph for $c")
            }
        }
        out += 0x58
        return ByteArray(out.size) { out[it].toByte() }
    }
    private const val T0_SIZE = 43
    private const val T1_SIZE = 22
    private const val T2_SIZE = 42
    private val EXP_LINE_EN = gen2Text("The others gained", "EXP. Points!")
    private val EXP_LINE_DE = gen2Text("Die anderen", "erhalten auch EP!")
    // The second line ends a tile short of the box: its last column is the ▼.
    private val EXP_LINE_FR = gen2Text("Les autres gagnent", "des points d'EXP!")
    private val EXP_LINE_IT = gen2Text("Gli altri ricevono", "anche Punti ESP.!")
    private val EXP_LINE_ES = gen2Text("¡Los otros también", "ganan Puntos EXP!")
}
