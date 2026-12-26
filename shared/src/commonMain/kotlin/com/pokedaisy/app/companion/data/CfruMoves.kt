package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * A CFRU game's moves past name / type / power, read from the ROM's gBattleMoves (Radical Red so far): vanilla's
 * 12-byte record with CFRU's category at +0x0A (0 physical, 1 special, 2 status). It gives the battle's numbers and the
 * move advice what the original games get from MoveStatsGen.kt, and [MoveSplit] its categories (so a CFRU game takes the
 * later games' damage formula and rules, as its engine does).
 *
 * CFRU keeps vanilla's effect numbers for most moves but merges many (every recoil share is 48, Close Combat shares
 * Superpower's) and gives a few numbers a new meaning; what a number doesn't settle goes by the move's name. A move whose
 * damage hangs on something the battle doesn't read gets no number rather than a wrong one.
 */
object CfruMoves {
    class Data(val categories: ByteArray, val stats: List<MoveStats?>, val effects: Array<MoveEffect?>)

    @Volatile
    private var data: Data? = null

    val known: Boolean get() = data != null

    fun use(d: Data?) {
        data = d
    }

    fun stats(id: Int): MoveStats? = data?.stats?.getOrNull(id)

    /** Whether move [id]'s effect name can be put in words: always outside a CFRU game. A hit with no effect number says
     * nothing there ("plain damage"), since many of CFRU's carry what they do in code. */
    fun told(id: Int): Boolean = !known || lookupMove(id).name !in PARTLY_TOLD && stats(id)?.effect != "HIT"

    /**
     * [moves]' records from gBattleMoves at [base]; null when it doesn't read, under 90% of the records have the type and
     * power [moves] has for them, or a category isn't one (another build's address).
     */
    fun read(reader: MemoryReader, base: Long, moves: Map<Int, MoveInfo>): Data? {
        if (base <= 0L || moves.size < MIN_MOVES) return null
        val count = (moves.keys.max() + 1).coerceAtMost(MAX_MOVES)
        val raw = runCatching { reader.readCoreMemory(base, count * RECORD) }.getOrNull()?.takeIf { it.size >= count * RECORD } ?: return null
        val categories = ByteArray(count) { UNKNOWN }
        val stats = arrayOfNulls<MoveStats>(count)
        val effects = arrayOfNulls<MoveEffect>(count)
        var agree = 0
        for ((id, info) in moves) {
            if (id !in 1 until count) continue
            fun b(o: Int) = raw[id * RECORD + o].toInt() and 0xFF
            if (b(1) != info.power || b(2) != info.type || b(SPLIT_OFF) !in 0..2) continue
            agree++
            categories[id] = b(SPLIT_OFF).toByte()
            stats[id] = MoveStats(effectName(b(0), info), b(3), b(4), b(5), raw[id * RECORD + 7].toInt())
            effects[id] = effect(b(0), info)
        }
        return if (agree * 10 >= moves.size * 9) Data(categories, stats.toList(), effects) else null
    }

    /** The advice's effect name ([MoveStats.effect]); "" where CFRU's number isn't one of the original games'. */
    internal fun effectName(number: Int, info: MoveInfo): String = NAMED[info.name]
        ?: if (number in NEW_NUMBERS || number >= vanillaMoveEffectNames.size || number == 0 && info.power <= 1) "" else vanillaMoveEffectNames[number]

    /** What [info]'s move does past a plain hit; null for a plain hit. */
    internal fun effect(number: Int, info: MoveInfo): MoveEffect? {
        if (info.power == 0) return null
        BY_NAME[info.name]?.let { return it }
        if (info.name in UNREAD_POWER || number == MAX_MOVE) return MoveEffect(unknownDamage = true)
        if (info.name in PLAIN) return null
        return if (number in DAMAGE_NUMBERS) moveEffectOf(vanillaMoveEffectNames[number]) else null
    }

    private const val RECORD = 12
    private const val SPLIT_OFF = 0x0A
    private const val MIN_MOVES = 354
    private const val MAX_MOVES = 1024
    private const val UNKNOWN: Byte = 3
    /** Z-Moves and Max Moves: their power comes from the move they replace. */
    private const val MAX_MOVE = 253

    /** Vanilla's numbers with another meaning in CFRU (185 Poltergeist, 198 Fickle Beam, 207 No Retreat...). */
    private val NEW_NUMBERS = setOf(96, 110, 125, 135, 185, 193, 198, 207, 209, 213)

    /** Vanilla's effects that change the numbers and mean the same in CFRU, whichever move has them. */
    private val DAMAGE_NUMBERS = setOf(
        3, 7, 8, 26, 29, 39, 40, 41, 43, 44, 75, 80, 87, 88, 89, 92, 99, 101, 104, 117, 119, 122, 126, 130, 144, 145, 148, 151,
        155, 158, 161, 170, 171, 182, 189, 204,
    )

    /** Effects the advice has a tier or a weight for, by move where the number doesn't say. */
    private val NAMED = mapOf(
        "Facade" to "FACADE", "Eruption" to "ERUPTION", "Water Spout" to "ERUPTION", "Dragon Energy" to "ERUPTION",
        "Return" to "RETURN", "Frustration" to "FRUSTRATION", "Weather Ball" to "WEATHER_BALL", "Poison Fang" to "POISON_FANG",
        "Double-Edge" to "DOUBLE_EDGE", "Brave Bird" to "DOUBLE_EDGE", "Wood Hammer" to "DOUBLE_EDGE",
        "Endure" to "ENDURE",
    ) + listOf(
        // They help an ally, cure the target or guard against some moves only: nothing the number's own effect says.
        "Purify", "Flower Guard", "Aromatic Mist", "Magnetic Flux", "Rototiller", "Gear Up",
        "Crafty Guard", "Mat Block", "Quick Guard", "Wide Guard",
    ).associateWith { "" } + listOf(
        "Low Kick", "Grass Knot", "Heavy Slam", "Heat Crash", "Gyro Ball", "Electro Ball", "Wring Out", "Punishment", "Trump Card", "Hard Press",
    ).associateWith { "LOW_KICK" }

    /** Moves whose effect name tells only a part or the wrong thing (checked against the game's own move descriptions):
     * more stats than one, another amount, a condition. The advice still weighs them by it; no words are put to it. */
    private val PARTLY_TOLD = setOf(
        "Hone Claws", "Acupressure", "Growth", "Work Up", "Minimize", "Noble Roar", "Tearful Look", "Venom Drench", "Tar Shot",
        "Life Dew", "Jungle Healing", "Lunar Blessing", "Cotton Guard", "Toxic Thread", "Strength Sap", "Captivate",
        "Steamroller", "Burning Jealousy", "Alluring Voice", "Salt Cure", "Surging Strikes", "Triple Dive", "Drain Kiss",
        "Oblivion Wing", "Flower Trick", "Beak Blast", "Final Gambit",
    )

    /** Moves that share a number with one that does something else. */
    private val PLAIN = setOf("Beak Blast", "Sparkling Aria", "Round", "Hyperspace Hole")

    /** Power from what the battle doesn't read: weight, friendship, items, PP, damage taken, stats read another way. */
    private val UNREAD_POWER = setOf(
        "Low Kick", "Grass Knot", "Heavy Slam", "Heat Crash", "Return", "Frustration", "Punishment", "Trump Card", "Hard Press",
        "Sonic Slash", "Natural Gift", "Fling", "Beat Up", "Body Press", "Photon Geyser", "Shell Side Arm", "Shell Trap", "Draco Barrage",
        "Rage Fist", "Last Respects", "Guillotine", "Horn Drill", "Sheer Cold",
    )

    private val BY_NAME: Map<String, MoveEffect> = buildMap {
        fun put(e: MoveEffect, vararg names: String) = names.forEach { put(it, e) }
        fun rule(r: PowerRule, vararg names: String) = put(MoveEffect(power = r), *names)
        put(MoveEffect(recoilDiv = 4), "Take Down", "Submission", "Wild Charge", "Struggle", "Head Charge")
        put(MoveEffect(recoilDiv = 3), "Double-Edge", "Brave Bird", "Wood Hammer", "Wave Crash", "Flare Blitz", "Volt Tackle")
        put(MoveEffect(recoilDiv = 2), "Head Smash", "Light of Ruin")
        put(MoveEffect(selfDrops = listOf(1, 4), selfDropBy = 1), "Close Combat", "Dragon Ascent", "Headlong Rush", "Armor Cannon")
        put(MoveEffect(selfDrops = listOf(1), selfDropBy = 1), "Hyperspace Fury", "Clanging Scales")
        put(MoveEffect(selfDrops = listOf(2), selfDropBy = 1), "Hammer Arm", "Ice Hammer")
        put(MoveEffect(selfDrops = listOf(2), selfDropBy = 2), "Spin Out")
        put(MoveEffect(selfDrops = listOf(3), selfDropBy = 1), "Make It Rain")
        put(MoveEffect(selfDrops = listOf(2, 1, 4), selfDropBy = 1), "V-create")
        put(MoveEffect(alwaysCrit = true, highCrit = true), "Storm Throw", "Frost Breath", "Wicked Blow", "Flower Trick", "Zippy Zap")
        put(MoveEffect(hitsMin = 3, hitsMax = 3, alwaysCrit = true, highCrit = true), "Surging Strikes")
        put(MoveEffect(hitsMin = 3, hitsMax = 3), "Triple Dive")
        put(MoveEffect(hitsMin = 2, hitsMax = 2), "Twineedle", "Dragon Darts", "Double Iron Bash")
        put(MoveEffect(hitsMin = 1, hitsMax = 10), "Population Bomb")
        put(MoveEffect(hitsDefense = true), "Psyshock", "Psystrike", "Secret Sword")
        put(MoveEffect(targetAttack = true), "Foul Play")
        put(MoveEffect(charge = 1), "Freeze Shock", "Ice Burn", "Sky Drop")
        put(MoveEffect(fixed = FixedDamage.USER_HP, selfFaint = true), "Final Gambit")
        put(MoveEffect(highCrit = true), "Blaze Kick", "Poison Tail", "Cross Poison", "Snipe Shot", "Triple Arrows")
        rule(PowerRule.FACADE, "Facade")
        rule(PowerRule.REVENGE, "Revenge", "Avalanche")
        rule(PowerRule.ERUPTION, "Eruption", "Water Spout", "Dragon Energy")
        rule(PowerRule.WAKE_UP_SLAP, "Wake-Up Slap")
        rule(PowerRule.VENOSHOCK, "Venoshock")
        rule(PowerRule.PAYBACK, "Payback")
        rule(PowerRule.HEX, "Hex", "Barb Barrage", "Bitter Malice", "Inferno Parade")
        rule(PowerRule.ACROBATICS, "Acrobatics")
        rule(PowerRule.BRINE, "Brine")
        rule(PowerRule.STORED_POWER, "Stored Power", "Power Trip")
        rule(PowerRule.ECHOED_VOICE, "Echoed Voice")
        rule(PowerRule.GYRO_BALL, "Gyro Ball")
        rule(PowerRule.ELECTRO_BALL, "Electro Ball")
        rule(PowerRule.WRING_OUT, "Wring Out")
    }

    /** Every move name above, for the test that the game has them. */
    internal val namedMoves: Set<String> get() = NAMED.keys + PARTLY_TOLD + PLAIN + UNREAD_POWER + BY_NAME.keys
}
