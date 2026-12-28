package com.pokedaisy.app.companion.data

/**
 * A DS cart in another language (or build) of a supported US / Europe game: its header's code and revision, the game it
 * runs as, its own title and SHA-1, and the globals the readers need ([saveData]: Gen 4's SaveData pointer / Gen 5's
 * SaveControl; [system]: the FieldSystem / GameSystem pointer; [battleTemplate]: Gen 4's battle overlay template).
 * [followed]: its touch-screen moments are followed (DsLayout.followed). The list is [NDS_PORTS], written by
 * scripts/gen_nds_ports.py from gamedata/nds/ports.toml, which also writes the native side's tables (pk_nds_ports_gen.h).
 */
data class NdsPort(
    val code: String,
    val revision: Int,
    val kind: GameKind,
    val title: String,
    val sha1: String,
    val saveData: Long,
    val system: Long,
    val battleTemplate: Long = 0,
    val followed: Boolean,
    /** A Diamond / Pearl build: runs as PLATINUM on [GEN4_DIAMOND_US] / [GEN4_PEARL_US], not on Platinum's config. */
    val diamondPearl: Boolean = false,
)

/** One word of a port row ([NdsPortBase.words]): its name in gamedata/nds/ports.toml, and whether every row needs it. */
data class NdsPortWord(val name: String, val required: Boolean)

/**
 * A base a DS port can run on (gamedata/nds/ports.toml's `base`): [id] as written there, [native] its number in
 * pk_nds_field_set_kit, the [kinds] that run on it, its [words] in the native struct's order, and which of them the
 * Kotlin side reads ([save], [system], [battle]) and the touch-screen moments need ([followedBy]). [NDS_PORT_BASES].
 */
data class NdsPortBase(
    val id: String,
    val native: Int,
    val kinds: List<GameKind>,
    val words: List<NdsPortWord>,
    val save: String,
    val system: String,
    val battle: String?,
    val followedBy: List<String>,
) {
    /** A port of this base from its words by name (a game kit's `[ds]`): what [NdsPort] is for the Kotlin side. */
    fun port(code: String, revision: Int, kind: GameKind, title: String, sha1: String, w: Map<String, Long>) = NdsPort(
        code, revision, kind, title, sha1, saveData = w[save] ?: 0, system = w[system] ?: 0,
        battleTemplate = battle?.let { w[it] } ?: 0, followed = followedBy.all { (w[it] ?: 0L) != 0L },
    )

    /** [w] in the native struct's order, for pk_nds_field_set_kit (a word not given is 0). */
    fun nativeWords(w: Map<String, Long>): IntArray = IntArray(words.size) { (w[words[it].name] ?: 0L).toInt() }

    companion object {
        fun byId(id: String) = NDS_PORT_BASES.firstOrNull { it.id == id }
    }
}

/** [NDS_PORTS]' lookups and the configs they run with: the US cart's, with the port's globals. */
object DsPorts {
    /**
     * The port a game kit adds for the running cart (docs/plans/game-kits.md's DS kits), set before the game starts while
     * the kit is what reads it; looked up after [NDS_PORTS], so a built-in port always wins.
     */
    @kotlin.concurrent.Volatile var kit: NdsPort? = null

    /** The port with this header, or null. */
    fun of(code: String?, revision: Int?): NdsPort? = NDS_PORTS.firstOrNull { it.code == code && it.revision == revision }
        ?: kit?.takeIf { it.code == code && it.revision == revision }

    /** The port of the cart that's running (the poller's detection), null for any other game: a reader that only knows the
     * code gets its revision's globals from it. */
    @kotlin.concurrent.Volatile var running: NdsPort? = null

    /** The port with this code, or null: the [running] cart's when it's its code, else the first. Most codes' revisions share
     * their globals (Europe rev 10 HeartGold is the US cart's code); Japanese Pearl's rev 1 and 6 don't share rev 0 and 5's. */
    fun byCode(code: String?): NdsPort? = running?.takeIf { it.code == code } ?: NDS_PORTS.firstOrNull { it.code == code }
        ?: kit?.takeIf { it.code == code }

    /** Diamond or Pearl by header code: the English carts and the ports built on them. */
    fun isDiamondPearl(code: String?): Boolean = code == "ADAE" || code == "APAE" || byCode(code)?.diamondPearl == true

    /** Of [isDiamondPearl]'s carts, Pearl (APA and the language's letter). */
    fun isPearl(code: String?): Boolean = isDiamondPearl(code) && code!!.startsWith("APA")

    /** The game codes the ports add. */
    private val builtInCodes: Set<String> by lazy { NDS_PORTS.mapTo(LinkedHashSet()) { it.code } }
    val codes: Set<String> get() = kit?.let { builtInCodes + it.code } ?: builtInCodes

    /** Every port: [NDS_PORTS], then the kit's. */
    val all: List<NdsPort> get() = kit?.let { NDS_PORTS + it } ?: NDS_PORTS

    fun gen4Config(p: NdsPort): Gen4Config? {
        if (p.diamondPearl) {
            val us = if (isPearl(p.code)) GEN4_PEARL_US else GEN4_DIAMOND_US
            return us.copy(
                saveDataPtr = p.saveData,
                battle = us.battle!!.copy(fieldSystemPtr = p.system, battleTemplate = p.battleTemplate),
                townMap = us.townMap!!.copy(fieldSystemPtr = p.system),
            )
        }
        if (p.kind == GameKind.PLATINUM) {
            val us = GEN4_PLATINUM_US
            return us.copy(
                saveDataPtr = p.saveData,
                battle = us.battle!!.copy(fieldSystemPtr = p.system, battleTemplate = p.battleTemplate),
                townMap = us.townMap!!.copy(fieldSystemPtr = p.system),
                gen5Battle = PlatinumReforged.BATTLE.takeIf { p.code == PlatinumReforged.CODE },
            )
        }
        val us = when (p.kind) {
            GameKind.HEARTGOLD -> GEN4_HEARTGOLD_US
            GameKind.SOULSILVER -> GEN4_SOULSILVER_US
            else -> return null
        }
        // A build at the US cart's globals (Europe's rev 10) runs on the US config itself.
        val battle = us.battle!!
        if (p.saveData == us.saveDataPtr && p.system == battle.fieldSystemPtr && p.battleTemplate == battle.battleTemplate) return us
        return gen4HeartGoldFamily(saveDataPtr = p.saveData, fieldSystemPtr = p.system, battleTemplate = p.battleTemplate)
    }

    fun gen5Config(p: NdsPort): Gen5Config? {
        val base = when (p.kind) {
            GameKind.BLACK -> GEN5_BLACK
            GameKind.WHITE -> GEN5_WHITE
            GameKind.BLACK2 -> GEN5_BLACK2
            GameKind.WHITE2 -> GEN5_WHITE2
            else -> return null
        }
        return base.copy(saveControlPtr = p.saveData, gameSystemPtr = p.system, battle = base.battle?.copy(gameSystemPtr = p.system))
    }
}
