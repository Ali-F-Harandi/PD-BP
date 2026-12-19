package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/*
 * Pokemon Mystery Dungeon: Red Rescue Team (GBA, US "B24E"). pret/pmd-red builds the cart byte for byte, so its structs
 * are the game's; the RAM addresses below are its EWRAM_INIT globals (in sym_ewram_init.txt's order, read off headless
 * captures of a new game: the `pmd_red*` fixtures). A dungeon's data (gDungeon) is one heap block, there only while a
 * floor is up.
 *
 * Gotcha: pmd-red's offset comments in struct Dungeon run 0x800 high past `tiles` (its Tile is 0x18 bytes): the stairs
 * are +0xE21C, not the +0xEA1C the comment says. The offsets here were each checked against RAM.
 */

/** Where Red Rescue Team keeps what the companion reads (US cart). */
object PmdRed {
    /** FeatureFlags.mysteryDungeon: off = the cart is NOT SUPPORTED, as before (set by the app at start). */
    @Volatile
    var enabled = false

    const val GAME_CODE = "B24E"
    /** pret/pmd-red's build (its red.sha1): the US cart. */
    const val SHA1 = "9f4cfc5b5f4859d17169a485462e977c7aac2b89"

    /**
     * The European cart (En / Fr / De / Es / It), headless-checked on a new game (it won't take the US save: its save
     * struct is another size): the US code with five languages' text, so its EWRAM globals moved (each found by the US
     * code around its literal uses) but every struct offset below is the US one (team, floor, stairs, items, team info,
     * play time and Pelipper's board all read right). Set by the Poller with the game.
     */
    const val EU_CODE = "B24P"
    const val EU_SHA1 = "afee3b060dd5fd4a68afb1b003456aef3a2af073"

    /**
     * The same carts as the running game reads them: mGBA gives an RTC to any cart titled POKEMON it doesn't know, and an
     * RTC reads its GPIO registers (zero) at 0xC4-0xC9 in place of the cart's bytes there, so the Poller's hash of the
     * bus was these, and both carts showed NOT SUPPORTED on the device (2026-11-29; the tests read the file).
     */
    const val SHA1_RTC = "33b2c7518d30a2194444db0342c444d516f45068"
    const val EU_SHA1_RTC = "77e101d671ac194256c0654288934e7b22010656"

    /** [hash] is the US cart's ([europe] false) or the European one's, read with or without mGBA's RTC. */
    fun known(hash: String?, europe: Boolean): Boolean =
        if (europe) hash == EU_SHA1 || hash == EU_SHA1_RTC else hash == SHA1 || hash == SHA1_RTC
    @Volatile
    var europe = false

    // EWRAM_INIT pointers (pokemon.o, items.o, rescue_team_info.o, ..., play_time.o; run_dungeon.o's gDungeon).
    const val DUNGEON_PTR = 0x0203B418L          // Dungeon *gDungeon: null outside a dungeon
    const val MAIL_PTR = 0x0203B490L             // unkStruct_203B490 *gUnknown_203B490: mailbox, Pelipper's board, Job List
    const val RECRUITED_PTR = 0x0203B45CL        // RecruitedMon *gRecruitedPokemonRef
    const val INVENTORY_PTR = 0x0203B460L        // TeamInventory *gTeamInventoryRef
    const val TEAM_INFO_PTR = 0x0203B464L        // RescueTeamData *gRescueTeamInfoRef
    const val PLAY_TIME_PTR = 0x0203B47CL        // struct PlayTimeStruct *gPlayTimeRef

    // struct Pokemon (0x58 bytes) and RecruitedMon.
    const val MON_SIZE = 0x58
    const val TEAM_OFF = 0x8F88                  // RecruitedMon.team[4]: the team out of a dungeon
    const val DUNGEON_TEAM_OFF = 0x8DF8          // RecruitedMon.dungeonTeam[4] (DungeonMon, 0x64 bytes): names in a dungeon
    const val DUNGEON_MON_SIZE = 0x64
    const val TEAM_SIZE = 4

    // struct Dungeon.
    const val D_LOCATION = 0x644                 // unk644.dungeonLocation: {u8 id, u8 floor}
    const val D_TILES = 0x3A18                   // Tile tiles[32][56], 0x18 bytes each
    const val TILE_SIZE = 0x18
    const val MAP_W = 56
    const val MAP_H = 32
    const val D_STAIRS = 0xE21C                  // stairsSpawn (DungeonPos)
    const val D_TEAM = 0x1357C                   // Entity *teamPokemon[4]
    const val D_WILD = 0x1358C                   // Entity *wildPokemon[16]
    const val ENTITY_INFO = 0x70                 // Entity.info (EntityInfo *)

    // TeamInventory.
    const val INVENTORY_SIZE = 20
    const val MONEY_OFF = 0x260
    const val SAVINGS_OFF = 0x264
}

/** A floor tile the team hasn't seen (or a wall). */
const val PMD_TILE_UNSEEN: Byte = 0
/** A floor tile the team has walked by. */
const val PMD_TILE_FLOOR: Byte = 1
/** Water / lava the team has seen. */
const val PMD_TILE_LIQUID: Byte = 2
/** Shown by an orb, not visited (the game draws it greyed out). */
const val PMD_TILE_REVEALED: Byte = 3

/** What a Mystery Dungeon game adds to the companion's [Telemetry]. */
data class PmdState(
    val teamName: String,
    /** The team's rank points; null where they aren't mapped (Sky). */
    val rankPoints: Int?,
    /** gDungeonNames' id and floor while a floor is up; -1 / 0 in town. */
    val dungeonId: Int = -1,
    val floor: Int = 0,
    /** Each team member's belly (current, max), in [Telemetry.party]'s order; empty in town. */
    val bellies: List<Pair<Int, Int>> = emptyList(),
    /** Each team member's IQ, in [Telemetry.party]'s order. */
    val iq: List<Int> = emptyList(),
    val savings: Long = 0,
    /** The floor's stairs (tile x, y), the leader's tile; null in town. */
    val stairs: Pair<Int, Int>? = null,
    val leader: Pair<Int, Int>? = null,
    /** The team's tiles (leader first), for the floor map. */
    val team: List<Pair<Int, Int>> = emptyList(),
    /** The floor as the team has seen it, [PmdRed.MAP_W] x [PmdRed.MAP_H] by row: [PMD_TILE_UNSEEN] and the rest. */
    val map: ByteArray? = null,
    /** The jobs the team has taken (the game's Job List) and those posted on the board, in the game's order. */
    val jobs: List<PmdJob> = emptyList(),
    val board: List<PmdJob> = emptyList(),
    /** The Explorers games' Outlaw Notice Board; null where the game has none (Red) or it isn't read. */
    val outlaws: List<PmdJob>? = null,
) {
    val inDungeon: Boolean get() = dungeonId >= 0
}

/**
 * What a job asks: the client's own rescue, a friend's, an escort, an item to find or to deliver; the Explorers games add
 * exploring with the client, finding someone, an outlaw to arrest or to take an item from, a challenge letter, a treasure
 * memo. SPECIAL: the game's own.
 */
enum class PmdJobKind {
    RESCUE_CLIENT, RESCUE_TARGET, ESCORT, FIND_ITEM, DELIVER_ITEM, SPECIAL,
    EXPLORE, SEARCH, OUTLAW, OUTLAW_ITEM, CHALLENGE, TREASURE,
}

/** What a job pays, as the game's job list words it: money or an item, with or without a surprise on top, or a friend area. */
enum class PmdReward { MONEY, MONEY_EXTRA, ITEM, ITEM_EXTRA, FRIEND_AREA, OTHER }

/** One job: who asks, what for, where (dungeon id and floor, the running game's), the item it's about, its reward. */
data class PmdJob(
    val kind: PmdJobKind,
    val client: Int,
    val target: Int,
    val dungeonId: Int,
    val floor: Int,
    /** The item to find / deliver (0 = none). */
    val item: Int,
    val reward: PmdReward,
    /** The reward's item (0 = none, or a surprise the game doesn't show). */
    val rewardItem: Int,
)

/**
 * Red's jobs: pret/pmd-red's mail block (`gUnknown_203B490`, code_80958E8.h): 4 mailbox letters, Pelipper's 8 board jobs at
 * +0x50 and the 8 taken jobs at +0xF0, each a 0x14-byte WonderMail (mailType 0 = empty; missionType; its DungeonLocation at
 * +4; client / target species +0xC / +0xE; targetItem +0x10; rewardType +0x11 - str_mission_rewards.h's RewardType -;
 * itemReward +0x12).
 */
private fun redJobs(r: MemoryReader, at: Long): List<PmdJob> {
    val raw = r.readCoreMemory(at, 8 * 0x14)
    return (0 until 8).mapNotNull { k ->
        val o = k * 0x14
        if (raw[o].toInt() == 0) return@mapNotNull null
        val kind = when (raw[o + 1].toInt()) {
            0 -> PmdJobKind.RESCUE_CLIENT; 1 -> PmdJobKind.RESCUE_TARGET; 2 -> PmdJobKind.ESCORT
            3 -> PmdJobKind.FIND_ITEM; 4 -> PmdJobKind.DELIVER_ITEM; else -> PmdJobKind.SPECIAL
        }
        val reward = when (raw[o + 0x11].toInt()) {
            0, 5 -> PmdReward.MONEY; 1, 6 -> PmdReward.MONEY_EXTRA; 2, 7 -> PmdReward.ITEM; 3, 8 -> PmdReward.ITEM_EXTRA
            9 -> PmdReward.FRIEND_AREA; else -> PmdReward.OTHER
        }
        val item = raw[o + 0x10].toInt() and 0xFF
        PmdJob(
            kind = kind, client = s16(raw, o + 0x0C), target = s16(raw, o + 0x0E),
            dungeonId = raw[o + 4].toInt() and 0xFF, floor = raw[o + 5].toInt() and 0xFF,
            item = if (kind == PmdJobKind.FIND_ITEM || kind == PmdJobKind.DELIVER_ITEM) item else 0,
            reward = reward,
            // Money + ?? keeps its item a surprise in the game: so here.
            rewardItem = if (reward == PmdReward.ITEM || reward == PmdReward.ITEM_EXTRA) raw[o + 0x12].toInt() and 0xFF else 0,
        )
    }
}

private fun le(b: ByteArray, o: Int, n: Int): Long {
    var v = 0L
    for (i in n - 1 downTo 0) v = (v shl 8) or (b[o + i].toLong() and 0xFF)
    return v
}
private fun s16(b: ByteArray, o: Int): Int = le(b, o, 2).toInt().toShort().toInt()

private fun ptr(r: MemoryReader, at: Long): Long? =
    le(r.readCoreMemory(at, 4), 0, 4).takeIf { it in 0x02000000L until 0x02040000L }

/** The game's text: Latin-1 for what the companion shows, up to the first 0. */
internal fun pmdText(b: ByteArray, o: Int, len: Int): String = buildString {
    for (i in 0 until len) {
        val c = b[o + i].toInt() and 0xFF
        if (c == 0) break
        append(c.toChar())
    }
}

/** A struct Pokemon (team / recruited list) as a [Mon]: full HP (the game keeps no current HP out of a dungeon). */
internal fun decodePmdPokemon(b: ByteArray, o: Int): Mon? {
    val flags = le(b, o, 2).toInt()
    if (flags and 1 == 0) return null
    val species = s16(b, o + 0x08)
    if (species <= 0) return null
    val hp = s16(b, o + 0x16)
    val moves = IntArray(4) { if (b[o + 0x2C + it * 8].toInt() and 1 != 0) le(b, o + 0x2C + it * 8 + 2, 2).toInt() else 0 }
    val pp = IntArray(4) { if (moves[it] != 0) b[o + 0x2C + it * 8 + 4].toInt() and 0xFF else 0 }
    return Mon(
        species = species,
        level = b[o + 3].toInt() and 0xFF,
        hp = hp,
        maxHp = hp,
        status = 0,
        moves = moves,
        pp = pp,
        exp = le(b, o + 0x1C, 4),
        heldItem = b[o + 0x28].toInt() and 0xFF,
        nickname = pmdText(b, o + 0x4C, 10).ifEmpty { null },
    )
}

/** An EntityInfo (a Pokemon on the floor) as a [Mon]; [name] from its DungeonMon. */
internal fun decodePmdEntity(info: ByteArray, name: String?): Mon? {
    val species = s16(info, 0x02)
    if (species <= 0) return null
    val moves = IntArray(4) { if (info[0x118 + it * 8].toInt() and 1 != 0) le(info, 0x118 + it * 8 + 2, 2).toInt() else 0 }
    val pp = IntArray(4) { if (moves[it] != 0) info[0x118 + it * 8 + 4].toInt() and 0xFF else 0 }
    val held = if (info[0x60].toInt() and 1 != 0) info[0x62].toInt() and 0xFF else 0
    return Mon(
        species = species,
        level = info[0x09].toInt() and 0xFF,
        hp = s16(info, 0x0E).coerceAtLeast(0),
        maxHp = s16(info, 0x10),
        status = 0,
        moves = moves,
        pp = pp,
        exp = le(info, 0x18, 4),
        heldItem = held,
        nickname = name,
    )
}

/** The floor's tiles as the team has seen them (a tile's visibility: VISITED 2, REVEALED 1; its terrain: NORMAL 1,
 * SECONDARY 2 = water / lava). */
private fun readPmdMap(r: MemoryReader, dungeon: Long): ByteArray {
    val raw = r.readCoreMemory(dungeon + PmdRed.D_TILES, PmdRed.MAP_W * PmdRed.MAP_H * PmdRed.TILE_SIZE)
    return ByteArray(PmdRed.MAP_W * PmdRed.MAP_H) { i ->
        val o = i * PmdRed.TILE_SIZE
        val terrain = raw[o].toInt() and 0x3
        val seen = raw[o + 4].toInt() and 0x3
        when {
            terrain == 0 -> PMD_TILE_UNSEEN
            seen and 2 != 0 -> if (terrain and 1 != 0) PMD_TILE_FLOOR else PMD_TILE_LIQUID
            seen and 1 != 0 -> PMD_TILE_REVEALED
            else -> PMD_TILE_UNSEEN
        }
    }
}

/** A FixedPoint belly: its whole part (the low halfword). */
private fun belly(info: ByteArray, o: Int): Int = s16(info, o)

fun readPmdRedTelemetry(r: MemoryReader): Telemetry {
    // The European cart's globals: the US ones moved (PmdRed.europe).
    val eu = PmdRed.europe
    val recruited = ptr(r, if (eu) 0x0203D704L else PmdRed.RECRUITED_PTR)
    val inventory = ptr(r, if (eu) 0x0203E4A0L else PmdRed.INVENTORY_PTR)
    val teamInfo = ptr(r, if (eu) 0x0203E4ACL else PmdRed.TEAM_INFO_PTR)
    val playTime = ptr(r, if (eu) 0x0203E50CL else PmdRed.PLAY_TIME_PTR)
    val dungeon = ptr(r, if (eu) 0x0203D580L else PmdRed.DUNGEON_PTR)
    val mail = ptr(r, if (eu) 0x0203E520L else PmdRed.MAIL_PTR)

    var party = emptyList<Mon>()
    var bellies = emptyList<Pair<Int, Int>>()
    var iq = emptyList<Int>()
    var location: Pair<Int, Int>? = null
    var stairs: Pair<Int, Int>? = null
    var leader: Pair<Int, Int>? = null
    var map: ByteArray? = null
    val spots = mutableListOf<Pair<Int, Int>>()
    if (dungeon != null) {
        val loc = r.readCoreMemory(dungeon + PmdRed.D_LOCATION, 2)
        location = (loc[0].toInt() and 0xFF) to (loc[1].toInt() and 0xFF)
        val st = r.readCoreMemory(dungeon + PmdRed.D_STAIRS, 4)
        stairs = s16(st, 0) to s16(st, 2)
        val names = recruited?.let { r.readCoreMemory(it + PmdRed.DUNGEON_TEAM_OFF, PmdRed.TEAM_SIZE * PmdRed.DUNGEON_MON_SIZE) }
        val team = r.readCoreMemory(dungeon + PmdRed.D_TEAM, PmdRed.TEAM_SIZE * 4)
        map = readPmdMap(r, dungeon)
        val mons = mutableListOf<Mon>()
        val bs = mutableListOf<Pair<Int, Int>>()
        val iqs = mutableListOf<Int>()
        for (i in 0 until PmdRed.TEAM_SIZE) {
            val entity = le(team, i * 4, 4)
            if (entity !in 0x02000000L until 0x02040000L) continue
            val e = r.readCoreMemory(entity, 8)
            if (le(e, 0, 4) != 1L) continue   // ENTITY_MONSTER
            val infoAt = ptr(r, entity + PmdRed.ENTITY_INFO) ?: continue
            val info = r.readCoreMemory(infoAt, 0x148)
            // DungeonMon's name; its teamIndex says which.
            val idx = info[0x0A].toInt() and 0xFF
            val name = names?.takeIf { idx < PmdRed.TEAM_SIZE }?.let { pmdText(it, idx * PmdRed.DUNGEON_MON_SIZE + 0x58, 10) }?.ifEmpty { null }
            val mon = decodePmdEntity(info, name) ?: continue
            val at = s16(e, 4) to s16(e, 6)
            if (info[0x07].toInt() != 0) leader = at
            spots += at
            mons += mon
            bs += belly(info, 0x13C) to belly(info, 0x140)
            iqs += s16(info, 0x0C)
        }
        party = mons
        bellies = bs
        iq = iqs
    } else if (recruited != null) {
        val raw = r.readCoreMemory(recruited + PmdRed.TEAM_OFF, PmdRed.TEAM_SIZE * PmdRed.MON_SIZE)
        val members = (0 until PmdRed.TEAM_SIZE).mapNotNull { i -> decodePmdPokemon(raw, i * PmdRed.MON_SIZE)?.let { it to s16(raw, i * PmdRed.MON_SIZE + 0x14) } }
        party = members.map { it.first }
        iq = members.map { it.second }
    }

    val items = mutableListOf<Item>()
    var money = 0L
    var savings = 0L
    if (inventory != null) {
        val inv = r.readCoreMemory(inventory, 0x268)
        for (i in 0 until PmdRed.INVENTORY_SIZE) {
            val o = i * 4
            if (inv[o].toInt() and 1 == 0) continue
            val id = inv[o + 2].toInt() and 0xFF
            if (id == 0) continue
            items += Item(id, (inv[o + 1].toInt() and 0xFF).coerceAtLeast(1))
        }
        money = le(inv, PmdRed.MONEY_OFF, 4)
        savings = le(inv, PmdRed.SAVINGS_OFF, 4)
    }

    val info = teamInfo?.let { r.readCoreMemory(it, 0x10) }
    val frames = playTime?.let { r.readCoreMemory(it, 6) }?.let { t ->
        ((s16(t, 0) * 60L + (t[2].toInt() and 0xFF)) * 60L + (t[3].toInt() and 0xFF)) * 60L + (t[4].toInt() and 0xFF)
    } ?: 0L

    val pmd = PmdState(
        teamName = info?.let { pmdText(it, 0, 10) }.orEmpty(),
        rankPoints = info?.let { le(it, 0x0C, 4).toInt() } ?: 0,
        dungeonId = location?.first ?: -1,
        floor = location?.second ?: 0,
        bellies = bellies,
        iq = iq,
        savings = savings,
        stairs = stairs,
        leader = leader,
        team = spots,
        map = map,
        jobs = mail?.let { redJobs(r, it + 0xF0) }.orEmpty(),
        board = mail?.let { redJobs(r, it + 0x50) }.orEmpty(),
    )
    return Telemetry(
        frameCounter = frames,
        inBattle = false,
        isDoubleBattle = false,
        mapGroup = 0,
        mapNum = pmd.dungeonId.coerceAtLeast(0),
        regionMapSectionId = 0,
        x = leader?.first ?: 0,
        y = leader?.second ?: 0,
        facingDirection = 0,
        partyCount = party.size,
        party = party,
        battleMons = List(4) { NO_BATTLE_MON },
        itemCount = items.size,
        items = items,
        money = money,
        mapSecName = pmdPlaceName(pmd),
        pmd = pmd,
    )
}

private val NO_BATTLE_MON = BattleMon(0, 0, 0, 0, 0, 0, 0, IntArray(4), IntArray(4))

/** The running game's dungeon names (gDungeonNames / Sky's text block). */
val pmdDungeonNames: Map<Int, String> get() = when {
    activeGame == GameKind.PMD_SKY -> dungeonNamesPmdSky
    activeGame.isPmdTd -> if (PmdTd.europe) dungeonNamesPmdTdEurope else dungeonNamesPmdTd
    else -> dungeonNamesPmdRed
}

/** A move's full PP in the running game (its base PP: what a member has on entering a dungeon). */
fun pmdMovePp(move: Int): Int = when {
    activeGame == GameKind.PMD_SKY -> movePpPmdSky
    activeGame.isPmdTd -> movePpPmdTd
    else -> movePpPmdRed
}[move] ?: 0

/** Where the team is, as the game's floor banner says it ("Tiny Woods B2F", "Mt. Steel 3F"); null in town. */
fun pmdPlaceName(s: PmdState): String? {
    if (!s.inDungeon) return null
    return pmdFloorName(s.dungeonId, s.floor)
}

/** A dungeon and floor as the game writes them: B2F going down, 2F where the dungeon's stairs go up; null for an unknown dungeon. */
fun pmdFloorName(dungeonId: Int, floor: Int): String? {
    val name = pmdDungeonNames[dungeonId] ?: return null
    val up = when {
        activeGame == GameKind.PMD_SKY -> dungeonGoesUpPmdSky
        activeGame.isPmdTd -> dungeonGoesUpPmdTd
        else -> dungeonGoesUpPmdRed
    }
    return if (dungeonId in up) "$name ${floor}F" else "$name B${floor}F"
}

// ---- Explorers of Sky / Time / Darkness (DS) ----

/**
 * Where Explorers of Sky (US "C2SE") keeps what the companion reads: pmdsky-debug's US symbols (ram.yml, arm9.yml,
 * overlay29.yml) and its structs (headers/types: team_member_table, team_member, monster, entity, tile), each checked
 * against headless dumps of a new game (the `pmd_sky*` fixtures). Main RAM, read like the other DS games'.
 */
object PmdSky {
    const val GAME_CODE = "C2SE"
    const val SHA1 = "5fa96ca8d8dd6405d6cd2bad73ed68bc73a9d152"

    internal val LAYOUT = PmdExplorersLayout(
        dungeonPtr = 0x02353538L,       // struct dungeon *: null outside a dungeon
        teamTablePtr = 0x020B0A48L,     // struct team_member_table *
        bagItemsPtr = 0x022A3BA8L,      // struct item * (the bag's items)
        money = 0x022A4BB8L,
        moneyStored = 0x022A4BC4L,
        playSeconds = 0x022AB694L,
        teamName = 0x022AB918L,
        missionsPtr = 0x020B0A60L + 0x18,   // the missions' block (GetAcceptedMission's literal, then +0x18)
        rosterOff = 0x936C,             // active_team_rosters[TEAM_MAIN][4], struct team_member (104 bytes)
        memberLevel = 0x02,
        dId = 0x748,                    // dungeon_id_8, then the floor at +0x749
        dTilePtrs = 0xD2E4,             // struct tile *tile_ptrs[32][56]
        dActive = 0x12B28 + 0x50,       // entity_table.header.active_monster_ptrs[20], null-terminated
        monIndex = 0x0C, monIndexWide = true, monIq = 0x0E, monHp = 0x10, monMaxHp = 0x12, monHpBoost = 0x16,
        monExp = 0x20, monHeld = 0x62, monMoves = 0x124, monBelly = 0x146, monBellyMax = 0x14A,
    )
}

/**
 * Explorers of Time ("YFTE") and Darkness ("YFYE"), US: Sky's engine a build earlier, no symbols of their own, so every
 * address was found in headless dumps of a new game (the `pmd_time*` fixtures) beside Sky's and its code: the money is
 * the bag block's +0x1230 as the game's own getter reads it, the bag its +0x258 as the bag loop does (50 items of 6
 * bytes). Darkness is Time's code with its statics moved (0xA0 / 0xC0 lower), found by the same code around each literal
 * use; it loads Time's save. Their team member keeps the leader flag before the level, their monster struct is Sky's
 * with a few fields left out (the team index a byte at +0x0B, HP from +0x0E, the moves at +0x11C).
 */
object PmdTd {
    const val TIME_CODE = "YFTE"
    const val DARKNESS_CODE = "YFYE"
    const val TIME_EU_CODE = "YFTP"
    const val DARKNESS_EU_CODE = "YFYP"
    const val TIME_SHA1 = "19763f0065a6b32f7b5c2a936404a65eafb0238a"
    const val DARKNESS_SHA1 = "ee69bb80ff278851fb5074a118039bd4a86f01e0"
    const val TIME_EU_SHA1 = "b1917415190c8d5d9b65b17b75d350ac661959a2"
    const val DARKNESS_EU_SHA1 = "b91a9716f08e2780ab4392331de2349aaec3d42a"

    /** Every cart the reader knows, by its header's game code (revision 0 each). */
    val CODES = setOf(TIME_CODE, DARKNESS_CODE, TIME_EU_CODE, DARKNESS_EU_CODE)

    /**
     * The running cart is a European one (set by the Poller with the game): the same game kinds, its own addresses, one
     * dungeon renamed. They carry five languages' text and show the DS's; the companion's names stay English.
     */
    @Volatile
    var europe: Boolean = false

    internal val TIME = PmdExplorersLayout(
        dungeonPtr = 0x0234F8BCL,
        teamTablePtr = 0x020A7BB8L,
        bagItemsPtr = 0x0229B148L,
        money = 0x0229C120L,
        moneyStored = 0x0229C128L,
        playSeconds = 0x022A2BE8L,
        teamName = 0x022A2E2CL,
        rosterOff = 0xA3E8,
        memberLevel = 0x03,
        dId = 0x740,
        dTilePtrs = 0xD06C,
        dActive = 0x12894 + 0x50,
        monIndex = 0x0B, monIndexWide = false, monIq = 0x0C, monHp = 0x0E, monMaxHp = 0x10, monHpBoost = 0x14,
        monExp = 0x1C, monHeld = 0x5E, monMoves = 0x11C, monBelly = 0x13E, monBellyMax = 0x142,
    )

    internal val DARKNESS = TIME.copy(
        dungeonPtr = 0x0234F81CL,
        teamTablePtr = 0x020A7AF8L,
        bagItemsPtr = 0x0229B088L,
        money = 0x0229C060L,
        moneyStored = 0x0229C068L,
        playSeconds = 0x022A2B28L,
        teamName = 0x022A2D6CL,
    )

    /**
     * The European carts (`YFTP` / `YFYP`, En / Fr / De / Es / It): Time's US code with five languages' text, so every
     * static moved; found the Darkness way (Time's code before each literal), the bag block's money and items checked by
     * the same getter and bag loop, the dungeon code's struct offsets the US carts' (each one counted in both overlays).
     * Both load the US Time save.
     */
    internal val TIME_EU = TIME.copy(
        dungeonPtr = 0x023530BCL,
        teamTablePtr = 0x020A92ACL,
        bagItemsPtr = 0x0229C848L,
        money = 0x0229D820L,
        moneyStored = 0x0229D828L,
        playSeconds = 0x022A5EECL,
        teamName = 0x022A6130L,
    )

    internal val DARKNESS_EU = TIME.copy(
        dungeonPtr = 0x02352FFCL,
        teamTablePtr = 0x020A91ECL,
        bagItemsPtr = 0x0229C788L,
        money = 0x0229D760L,
        moneyStored = 0x0229D768L,
        playSeconds = 0x022A5E2CL,
        teamName = 0x022A6070L,
    )

    internal fun layout(game: GameKind?, europe: Boolean): PmdExplorersLayout = when {
        game == GameKind.PMD_DARKNESS -> if (europe) DARKNESS_EU else DARKNESS
        else -> if (europe) TIME_EU else TIME
    }
}

/** One Explorers game's addresses and struct offsets (dungeon struct `d*`, monster `mon*`, team member `member*`). */
internal data class PmdExplorersLayout(
    val dungeonPtr: Long,
    val teamTablePtr: Long,
    val bagItemsPtr: Long,
    val money: Long,
    val moneyStored: Long,
    val playSeconds: Long,
    val teamName: Long,
    /**
     * Where the pointer to the missions' block is; 0 = not read. GenerateDailyMissions fills the Job Bulletin Board at +0
     * and the Outlaw Notice Board at +0x200 (4 to 8 each, 8 slots), one mission each at +0x300 / +0x320; the Job List
     * (GetAcceptedMission) is at +0x100.
     */
    val missionsPtr: Long = 0,
    val rosterOff: Int,
    val memberLevel: Int,
    val dId: Int,
    val dTilePtrs: Int,
    val dActive: Int,
    val monIndex: Int,
    val monIndexWide: Boolean,
    val monIq: Int,
    val monHp: Int,
    val monMaxHp: Int,
    val monHpBoost: Int,
    val monExp: Int,
    val monHeld: Int,
    val monMoves: Int,
    val monBelly: Int,
    val monBellyMax: Int,
) {
    companion object {
        const val TEAM_MEMBER_SIZE = 104
        const val BAG_SIZE = 50                  // struct item, 6 bytes each
        const val ENTITY_INFO = 0xB4
        const val ENTITY_SIZE = 184
    }
}

private fun skyPtr(r: MemoryReader, at: Long): Long? =
    le(r.readCoreMemory(at, 4), 0, 4).takeIf { it in 0x02000000L until 0x02400000L }

/** A struct move list (8 bytes each: f_exists bit 0, the id at +4, PP at +6). */
private fun skyMoves(b: ByteArray, o: Int): Pair<IntArray, IntArray> {
    val ids = IntArray(4) { if (b[o + it * 8].toInt() and 1 != 0) le(b, o + it * 8 + 4, 2).toInt() else 0 }
    val pp = IntArray(4) { if (ids[it] != 0) b[o + it * 8 + 6].toInt() and 0xFF else 0 }
    return ids to pp
}

/** A struct item's id when it exists ({flags, held_by, quantity u16, id u16}). */
private fun skyItem(b: ByteArray, o: Int): Int = if (b[o].toInt() and 1 != 0) le(b, o + 4, 2).toInt() else 0

/**
 * Eight of an Explorers game's missions from [at] (pmdsky-debug's struct mission, 0x20 bytes: status +0 - 0 = an empty
 * slot -, type +1, dungeon / floor +4 / +5, client / target +0xE / +0x10, the item wanted +0x14, reward type +0x16, the
 * reward's item +0x18). Sky's layout; Time / Darkness keep theirs another way (not read yet).
 */
private fun explorersJobs(r: MemoryReader, at: Long): List<PmdJob> {
    val raw = r.readCoreMemory(at, 8 * 0x20)
    return (0 until 8).mapNotNull { k ->
        val o = k * 0x20
        if (raw[o].toInt() == 0) return@mapNotNull null
        val kind = when (raw[o + 1].toInt()) {
            0 -> PmdJobKind.RESCUE_CLIENT; 1 -> PmdJobKind.RESCUE_TARGET; 2 -> PmdJobKind.ESCORT
            3, 4, 5 -> PmdJobKind.EXPLORE; 6 -> PmdJobKind.FIND_ITEM; 7 -> PmdJobKind.DELIVER_ITEM; 8 -> PmdJobKind.SEARCH
            9 -> PmdJobKind.OUTLAW_ITEM; 10 -> PmdJobKind.OUTLAW; 11 -> PmdJobKind.CHALLENGE; 12 -> PmdJobKind.TREASURE
            else -> PmdJobKind.SPECIAL
        }
        // Money / item / either + ??; the hidden ones (an exclusive item, hidden money, an egg or a recruit) read "??".
        val reward = when (raw[o + 0x16].toInt()) {
            0 -> PmdReward.MONEY; 1 -> PmdReward.MONEY_EXTRA; 2 -> PmdReward.ITEM; 3 -> PmdReward.ITEM_EXTRA
            else -> PmdReward.OTHER
        }
        PmdJob(
            kind = kind, client = s16(raw, o + 0x0E), target = s16(raw, o + 0x10),
            dungeonId = raw[o + 4].toInt() and 0xFF, floor = raw[o + 5].toInt() and 0xFF,
            item = if (kind == PmdJobKind.FIND_ITEM || kind == PmdJobKind.DELIVER_ITEM || kind == PmdJobKind.OUTLAW_ITEM) s16(raw, o + 0x14) else 0,
            reward = reward,
            rewardItem = if (reward == PmdReward.ITEM || reward == PmdReward.ITEM_EXTRA) s16(raw, o + 0x18) else 0,
        )
    }
}

fun readPmdSkyTelemetry(r: MemoryReader): Telemetry = readPmdExplorersTelemetry(r, PmdSky.LAYOUT)

/** Explorers of Time / Darkness, by the running game ([activeGame]) and its region ([PmdTd.europe]). */
fun readPmdTdTelemetry(r: MemoryReader): Telemetry = readPmdExplorersTelemetry(r, PmdTd.layout(activeGame, PmdTd.europe))

internal fun readPmdExplorersTelemetry(r: MemoryReader, l: PmdExplorersLayout): Telemetry {
    val memberSize = PmdExplorersLayout.TEAM_MEMBER_SIZE
    val table = skyPtr(r, l.teamTablePtr)
    val roster = table?.let { r.readCoreMemory(it + l.rosterOff, 4 * memberSize) }
    val dungeon = skyPtr(r, l.dungeonPtr)

    var party = emptyList<Mon>()
    var bellies = emptyList<Pair<Int, Int>>()
    var iq = emptyList<Int>()
    var location: Pair<Int, Int>? = null
    var stairs: Pair<Int, Int>? = null
    var leader: Pair<Int, Int>? = null
    var map: ByteArray? = null
    val spots = mutableListOf<Pair<Int, Int>>()
    if (dungeon != null) {
        val loc = r.readCoreMemory(dungeon + l.dId, 2)
        location = (loc[0].toInt() and 0xFF) to (loc[1].toInt() and 0xFF)
        val ptrs = r.readCoreMemory(dungeon + l.dTilePtrs, PmdRed.MAP_W * PmdRed.MAP_H * 4)
        val tiles = ByteArray(PmdRed.MAP_W * PmdRed.MAP_H)
        for (i in tiles.indices) {
            val t = le(ptrs, i * 4, 4)
            if (t !in 0x02000000L until 0x02400000L) continue
            val tile = r.readCoreMemory(t, 4)
            val terrain = le(tile, 0, 2).toInt()
            val seen = le(tile, 2, 2).toInt() and 3
            if (terrain and 0x200 != 0) stairs = (i % PmdRed.MAP_W) to (i / PmdRed.MAP_W)
            tiles[i] = when {
                terrain and 3 == 0 -> PMD_TILE_UNSEEN
                seen and 2 != 0 -> if (terrain and 1 != 0) PMD_TILE_FLOOR else PMD_TILE_LIQUID
                seen and 1 != 0 -> PMD_TILE_REVEALED
                else -> PMD_TILE_UNSEEN
            }
        }
        map = tiles
        val active = r.readCoreMemory(dungeon + l.dActive, 20 * 4)
        val mons = mutableListOf<Pair<Int, Mon>>()
        val bs = mutableMapOf<Int, Pair<Int, Int>>()
        val iqs = mutableMapOf<Int, Int>()
        for (k in 0 until 20) {
            val e = le(active, k * 4, 4)
            if (e !in 0x02000000L until 0x02400000L) break
            val ent = r.readCoreMemory(e, PmdExplorersLayout.ENTITY_SIZE)
            if (le(ent, 0, 4) != 1L) continue   // ENTITY_MONSTER
            val infoAt = le(ent, PmdExplorersLayout.ENTITY_INFO, 4).takeIf { it in 0x02000000L until 0x02400000L } ?: continue
            val info = r.readCoreMemory(infoAt, 0x150)
            if (info[0x06].toInt() != 0) continue   // is_not_team_member: a foe or an NPC ally
            val species = le(info, 0x02, 2).toInt()
            if (species <= 0) continue
            val index = if (l.monIndexWide) s16(info, l.monIndex) else info[l.monIndex].toInt() and 0xFF
            val name = roster?.takeIf { index in 0..3 }?.let { pmdText(it, index * memberSize + 0x5E, 10) }?.ifEmpty { null }
            val (ids, pp) = skyMoves(info, l.monMoves)
            val at = s16(ent, 4) to s16(ent, 6)
            if (info[0x07].toInt() != 0) leader = at
            spots += at
            mons += index to Mon(
                species = species, level = info[0x0A].toInt() and 0xFF,
                hp = s16(info, l.monHp).coerceAtLeast(0), maxHp = s16(info, l.monMaxHp) + s16(info, l.monHpBoost),
                status = 0, moves = ids, pp = pp, exp = le(info, l.monExp, 4), heldItem = skyItem(info, l.monHeld), nickname = name,
            )
            bs[index] = s16(info, l.monBelly) to s16(info, l.monBellyMax)
            iqs[index] = s16(info, l.monIq)
        }
        val ordered = mons.sortedBy { it.first }
        party = ordered.map { it.second }
        bellies = ordered.map { bs.getValue(it.first) }
        iq = ordered.map { iqs.getValue(it.first) }
    } else if (roster != null) {
        val members = (0 until 4).mapNotNull { i ->
            val o = i * memberSize
            if (roster[o].toInt() and 1 == 0) return@mapNotNull null
            val species = le(roster, o + 0x0C, 2).toInt()
            if (species <= 0) return@mapNotNull null
            val (ids, pp) = skyMoves(roster, o + 0x1C)
            Triple(
                Mon(
                    species = species, level = roster[o + l.memberLevel].toInt() and 0xFF,
                    hp = le(roster, o + 0x0E, 2).toInt(), maxHp = le(roster, o + 0x10, 2).toInt(),
                    status = 0, moves = ids, pp = pp, exp = le(roster, o + 0x18, 4), heldItem = skyItem(roster, o + 0x3E),
                    nickname = pmdText(roster, o + 0x5E, 10).ifEmpty { null },
                ),
                s16(roster, o + 0x44) to s16(roster, o + 0x48),
                le(roster, o + 0x06, 2).toInt(),
            )
        }
        party = members.map { it.first }
        iq = members.map { it.third }
    }

    val items = mutableListOf<Item>()
    skyPtr(r, l.bagItemsPtr)?.let { bag ->
        val raw = r.readCoreMemory(bag, PmdExplorersLayout.BAG_SIZE * 6)
        for (i in 0 until PmdExplorersLayout.BAG_SIZE) {
            val o = i * 6
            if (raw[o].toInt() and 1 == 0) continue
            val id = le(raw, o + 4, 2).toInt()
            if (id <= 0) continue
            items += Item(id, le(raw, o + 2, 2).toInt().coerceAtLeast(1))
        }
    }
    val money = le(r.readCoreMemory(l.money, 4), 0, 4)
    val savings = le(r.readCoreMemory(l.moneyStored, 4), 0, 4)
    val seconds = le(r.readCoreMemory(l.playSeconds, 4), 0, 4)
    val missions = if (l.missionsPtr != 0L) skyPtr(r, l.missionsPtr) else null
    val pmd = PmdState(
        teamName = pmdText(r.readCoreMemory(l.teamName, 10), 0, 10),
        rankPoints = null,
        dungeonId = location?.first ?: -1,
        floor = location?.second ?: 0,
        bellies = bellies,
        iq = iq,
        savings = savings,
        stairs = stairs,
        leader = leader,
        team = spots,
        map = map,
        jobs = missions?.let { explorersJobs(r, it + 0x100) }.orEmpty(),
        board = missions?.let { explorersJobs(r, it) }.orEmpty(),
        outlaws = missions?.let { explorersJobs(r, it + 0x200) },
    )
    return Telemetry(
        frameCounter = seconds * 60,
        inBattle = false,
        isDoubleBattle = false,
        mapGroup = 0,
        mapNum = pmd.dungeonId.coerceAtLeast(0),
        regionMapSectionId = 0,
        x = leader?.first ?: 0,
        y = leader?.second ?: 0,
        facingDirection = 0,
        partyCount = party.size,
        party = party,
        battleMons = List(4) { NO_BATTLE_MON },
        itemCount = items.size,
        items = items,
        money = money,
        mapSecName = pmdPlaceName(pmd),
        pmd = pmd,
    )
}
