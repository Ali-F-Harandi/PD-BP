package com.pokedaisy.app.companion.data

/**
 * Pokemon Battle Revolution's battle (Wii, docs/plans/battle-revolution.md, "Battle memory"): Diamond / Pearl's battle
 * engine with Platinum's structures, big-endian, all off one static word. The DS games' twin ([readGen4Telemetry]) for
 * the companion's BATTLE tab; native-capture/wii_dump/read_battle.py is the reference, the `pbr_battle*` fixtures its
 * tests. PBR has no field, bag or map: outside a battle the telemetry is empty.
 */
object PbrReader {
    /** BattleSystem*, 0 outside a battle. */
    const val ROOT = 0x80628890L
    /** The menus' focused button + 1 (the action menu's FIGHT 1 / POKEMON 2 / GIVE IN 3, a move 1-4; the party screen's
     * places 1-6, its B card 0x1E; a party slot's sub-menu SHIFT 1 / SUMMARY 2 / CHECK MOVES 3). */
    const val FOCUS = 0x80626E9BL
    /** The last menu opened: 0 the action menu (and a party slot's sub-menu), 5 the moves, [MENU_PARTY] the party list. */
    const val LAST_MENU = 0x80626EACL
    const val MENU_PARTY = 0x1E
    /** u8 1 while the party screen's list is up: POKéMON's, and the one a faint opens (whose selection state stays the
     * turn's, 0x0D); 0 on the action and move menus and through a turn. Not set in a faint's sub-menu. */
    const val PARTY_SCREEN = 0x804FE3D4L

    private const val SYSTEM_CONTEXT = 0x30
    private const val SYSTEM_PARTIES = 0x68
    private const val CONTEXT_SELECTION = 0x0000
    private const val CONTEXT_PARTY_SLOTS = 0x219C
    private const val CONTEXT_BATTLERS = 0x2D40
    /** u8 partyOrder[4][6]: the party screen's places by party record, per battler (Platinum's, after recycleItem). */
    private const val CONTEXT_PARTY_ORDER = 0x312C
    private const val BATTLER_SIZE = 0xC0
    private const val RECORD_SIZE = 0xA4
    private val NO_BATTLER = BattleMon(0, 0, 0, 0, 0, 0, 0, IntArray(4), IntArray(4))

    /** The party screen's list is up ([PARTY_SCREEN]); false where it can't be read. */
    fun partyScreen(r: MemoryReader): Boolean = runCatching { u8(r.readCoreMemory(PARTY_SCREEN, 1), 0) == 1 }.getOrDefault(false)

    /** The last menu opened ([LAST_MENU]), for the party screen's list ([MENU_PARTY]) against a slot's sub-menu (0). */
    fun lastMenu(r: MemoryReader): Int = u8(r.readCoreMemory(LAST_MENU, 1), 0)

    /** The party screen's places for the player's side: place k (focus k + 1) shows party record `[k]` (the first the
     * one out); empty outside a battle. The game's switches swap places, so it isn't the records' order. */
    fun partyOrder(r: MemoryReader): IntArray {
        val system = word(r, ROOT)
        if (!valid(system)) return IntArray(0)
        val ctx = word(r, system + SYSTEM_CONTEXT)
        if (!valid(ctx)) return IntArray(0)
        val b = r.readCoreMemory(ctx + CONTEXT_PARTY_ORDER, PARTY_SIZE)
        return IntArray(PARTY_SIZE) { u8(b, it) }
    }

    /** The context's selection state: the action menu, the move menu (anything else: the turn playing, a screen). */
    const val SELECTING_ACTION = 1
    const val SELECTING_MOVE = 3
    /** The party screen (POKéMON, and after a faint), the list and a slot's sub-menu alike. */
    const val SELECTING_PARTY = 9

    /** Gen 4's block orders (A growth, B moves, C contest, D misc) by ((personality >> 13) & 0x1F) % 24. */
    private val ORDERS = arrayOf(
        "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
        "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
    )

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun u16(b: ByteArray, o: Int) = (u8(b, o) shl 8) or u8(b, o + 1)
    private fun u32(b: ByteArray, o: Int): Long = (u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong()

    /** MEM1 or MEM2, where a pointer may lead. */
    private fun valid(p: Long) = p in 0x80000000L until 0x81800000L || p in 0x90000000L until 0x94000000L

    private fun word(r: MemoryReader, addr: Long) = u32(r.readCoreMemory(addr, 4), 0)

    /** Battler [o] of [b] (pokeplatinum's BattleMon), or [NO_BATTLER] for an empty place. */
    internal fun battler(b: ByteArray, o: Int): BattleMon {
        val species = u16(b, o)
        if (species !in 1..493) return NO_BATTLER
        return BattleMon(
            species = species,
            level = u8(b, o + 0x34),
            type1 = u8(b, o + 0x24),
            type2 = u8(b, o + 0x25),
            hp = u32(b, o + 0x4C).toInt().coerceAtLeast(0),
            maxHp = u32(b, o + 0x50).toInt(),
            status1 = u32(b, o + 0x6C),
            moves = IntArray(4) { u16(b, o + 0x0C + it * 2) },
            pp = IntArray(4) { u8(b, o + 0x2C + it) },
            ability = u8(b, o + 0x27),
            item = u16(b, o + 0x78),
            stats = IntArray(5) { u16(b, o + 2 + it * 2) },
            // statBoosts[8] starts with HP's (never used): the seven the companion shows, 6 = unchanged.
            statStages = IntArray(7) { u8(b, o + 0x19 + it) },
            personality = u32(b, o + 0x68),
        )
    }

    /** A party record (Gen 4's Pokemon, big-endian, blocks shuffled, not encrypted, 0xA4 bytes), or null for an empty slot. */
    internal fun record(b: ByteArray, o: Int): Mon? {
        val personality = u32(b, o)
        val order = ORDERS[(((personality ushr 13) and 0x1F) % 24).toInt()]
        fun block(c: Char) = o + 8 + order.indexOf(c) * 32
        val a = block('A')
        val m = block('B')
        val species = u16(b, a)
        if (species !in 1..493) return null
        val ivWord = u32(b, m + 0x10)
        val flags = u8(b, m + 0x18)
        val egg = (ivWord ushr 30) and 1L != 0L
        val otId = u32(b, a + 4)
        return Mon(
            species = species,
            level = u8(b, o + 0x8C),
            hp = u16(b, o + 0x8E),
            maxHp = u16(b, o + 0x90),
            status = u32(b, o + 0x88),
            moves = IntArray(4) { u16(b, m + it * 2) },
            pp = IntArray(4) { u8(b, m + 8 + it) },
            // The DS's bitfield byte (fateful encounter, gender, form) packed from the top bit down by the Wii's
            // compiler: gender is bits 6-5 (0 male, 1 female, 2 none), not the DS's bits 1-2.
            genderSymbol = when ((flags shr 5) and 3) {
                1 -> GENDER_SYMBOL_FEMALE
                2 -> GENDER_SYMBOL_NONE
                else -> GENDER_SYMBOL_MALE
            },
            exp = u32(b, a + 8),
            personality = personality,
            isEgg = egg,
            shiny = !egg && gen45Shiny(personality, otId),
            heldItem = u16(b, a + 2),
            nickname = Gen4Text.nameBigEndian(b, block('C'), 11).takeIf { it.isNotBlank() },
            stats = if (egg) null else MonStats(
                ivs = List(6) { ((ivWord shr (5 * it)) and 0x1F).toInt() },
                evs = List(6) { u8(b, a + 0x10 + it) },
                nature = (personality % 25).toInt(),
                stats = List(6) { u16(b, o + 0x90 + 2 * it) },
            ),
        )
    }

    /** The battle now, as the companion takes the DS games' ([readGen4Telemetry]); empty outside a battle. */
    fun read(r: MemoryReader): Telemetry {
        val system = word(r, ROOT)
        if (!valid(system)) return EMPTY
        val head = r.readCoreMemory(system, SYSTEM_PARTIES + 16)
        val ctx = u32(head, SYSTEM_CONTEXT)
        if (!valid(ctx)) return EMPTY
        val raw = r.readCoreMemory(ctx + CONTEXT_BATTLERS, 4 * BATTLER_SIZE)
        val battlers = List(4) { battler(raw, it * BATTLER_SIZE) }
        val selection = u8(r.readCoreMemory(ctx + CONTEXT_SELECTION, 1), 0)
        val parties = List(2) { side ->
            val party = u32(head, SYSTEM_PARTIES + 4 * side)
            if (!valid(party)) return@List emptyList()
            val count = u32(r.readCoreMemory(party + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
            val recs = r.readCoreMemory(party + 8, PARTY_SIZE * RECORD_SIZE)
            (0 until count).mapNotNull { record(recs, it * RECORD_SIZE) }
        }
        val (party, foes) = parties
        // A battler is shiny when its party record is, matched by personality.
        val shinies = (party + foes).filter { it.shiny }.map { it.personality }.toSet()
        val foePid = battlers[BATTLE_POS_OPPONENT_LEFT].personality
        return Telemetry(
            frameCounter = 0, inBattle = true,
            isDoubleBattle = battlers[BATTLE_POS_PLAYER_RIGHT].species != 0,
            mapGroup = 0, mapNum = 0, regionMapSectionId = -1, x = 0, y = 0, facingDirection = 0,
            partyCount = party.size, party = party,
            battleMons = battlers.map { if (it.personality != 0L && it.personality in shinies) it.copy(shiny = true) else it },
            itemCount = 0, items = emptyList(),
            battleInputState = when (selection) {
                SELECTING_ACTION -> BATTLE_INPUT_ACTION_SELECT
                SELECTING_MOVE -> BATTLE_INPUT_MOVE_SELECT
                SELECTING_PARTY -> BATTLE_INPUT_PARTY_OPEN
                // A faint's party screen: the turn's state, the party screen's flag up.
                else -> if (partyScreen(r)) BATTLE_INPUT_PARTY_OPEN else BATTLE_INPUT_BUSY
            },
            // Every PBR battle is against a trainer: their whole team is the FOE TEAM.
            isTrainerBattle = true,
            enemyParty = foes,
            battleFoes = foes,
            enemyActive = foes.indexOfFirst { it.personality == foePid },
        )
    }

    /** Which battle menu button is focused, 0-based (the action menu's FIGHT 0, a move 0-3); -1 for none read. */
    fun focus(r: MemoryReader): Int = u8(r.readCoreMemory(FOCUS, 1), 0) - 1

    /** The context's selection state ([SELECTING_ACTION], [SELECTING_MOVE], else the turn or a screen); -1 outside a
     * battle. Cheap: two words and a byte, for the battle buttons' steering. */
    fun selection(r: MemoryReader): Int {
        val system = word(r, ROOT)
        if (!valid(system)) return -1
        val ctx = word(r, system + SYSTEM_CONTEXT)
        if (!valid(ctx)) return -1
        return u8(r.readCoreMemory(ctx + CONTEXT_SELECTION, 1), 0)
    }

    private val EMPTY = Telemetry(
        frameCounter = 0, inBattle = false, isDoubleBattle = false, mapGroup = 0, mapNum = 0, regionMapSectionId = -1,
        x = 0, y = 0, facingDirection = 0, partyCount = 0, party = emptyList(), battleMons = List(4) { NO_BATTLER },
        itemCount = 0, items = emptyList(),
    )
}
