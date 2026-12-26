package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.itemNamesBlack
import com.pokedaisy.app.companion.data.moveDataBlack
import com.pokedaisy.app.companion.data.speciesNamesNationalDex

/**
 * Brilliant Diamond's and Shining Pearl's names, in English: there's no cart to read them from ([Gen8GameData]). The older ones are
 * the app's own lists with the later games' spelling, the rest are here by their numbers.
 */
internal object Gen8Names {
    fun species(id: Int): String? = if (id in 1..Gen8GameData.LAST_SPECIES) speciesNamesNationalDex[id] else null

    /** "ThunderPunch" as the later games write it. */
    private fun spaced(s: String): String = s.replace(Regex("([a-z])([A-Z])"), "$1 $2")

    private val newMoveNames = mapOf(
        11 to "Vise Grip", 28 to "Sand Attack", 108 to "Smokescreen", 120 to "Self-Destruct", 135 to "Soft-Boiled",
        136 to "High Jump Kick", 185 to "Feint Attack", 265 to "Smelling Salts",
    )

    /** 659 to 826, "" where no Pokémon knows one (Z-Moves, Max Moves). Hyperspace Fury is 621; the Z-Moves up to 658. */
    private const val FIRST_LATE_MOVE = 659
    private val lateMoves = (
        "Shore Up|First Impression|Baneful Bunker|Spirit Shackle|Darkest Lariat|Sparkling Aria|Ice Hammer|Floral Healing|" +
            "High Horsepower|Strength Sap|Solar Blade|Leafage|Spotlight|Toxic Thread|Laser Focus|Gear Up|Throat Chop|Pollen Puff|" +
            "Anchor Shot|Psychic Terrain|Lunge|Fire Lash|Power Trip|Burn Up|Speed Swap|Smart Strike|Purify|Revelation Dance|" +
            "Core Enforcer|Trop Kick|Instruct|Beak Blast|Clanging Scales|Dragon Hammer|Brutal Swing|Aurora Veil||||||||||Shell Trap|" +
            "Fleur Cannon|Psychic Fangs|Stomping Tantrum|Shadow Bone|Accelerock|Liquidation|Prismatic Laser|Spectral Thief|" +
            "Sunsteel Strike|Moongeist Beam|Tearful Look|Zing Zap|Nature's Madness|Multi-Attack||Mind Blown|Plasma Fists|" +
            "Photon Geyser|||||||Zippy Zap|Splishy Splash|Floaty Fall|Pika Papow|Bouncy Bubble|Buzzy Buzz|Sizzly Slide|Glitzy Glow|" +
            "Baddy Bad|Sappy Seed|Freezy Frost|Sparkly Swirl|Veevee Volley|Double Iron Bash||Dynamax Cannon|Snipe Shot|Jaw Lock|" +
            "Stuff Cheeks|No Retreat|Tar Shot|Magic Powder|Dragon Darts|Teatime|Octolock|Bolt Beak|Fishious Rend|Court Change|" +
            "||||||||||||||||||Clangorous Soul|Body Press|Decorate|Drum Beating|Snap Trap|Pyro Ball|Behemoth Blade|Behemoth Bash|" +
            "Aura Wheel|Breaking Swipe|Branch Poke|Overdrive|Apple Acid|Grav Apple|Spirit Break|Strange Steam|Life Dew|Obstruct|" +
            "False Surrender|Meteor Assault|Eternabeam|Steel Beam|Expanding Force|Steel Roller|Scale Shot|Meteor Beam|" +
            "Shell Side Arm|Misty Explosion|Grassy Glide|Rising Voltage|Terrain Pulse|Skitter Smack|Burning Jealousy|Lash Out|" +
            "Poltergeist|Corrosive Gas|Coaching|Flip Turn|Triple Axel|Dual Wingbeat|Scorching Sands|Jungle Healing|Wicked Blow|" +
            "Surging Strikes|Thunder Cage|Dragon Energy|Freezing Glare|Fiery Wrath|Thunderous Kick|Glacial Lance|Astral Barrage|" +
            "Eerie Spell"
        ).split('|')

    fun move(id: Int): String? = when {
        id < 1 -> null
        id < SetNames.FIRST_GEN6_MOVE -> newMoveNames[id] ?: moveDataBlack[id]?.let { spaced(it.name) }
        id < FIRST_LATE_MOVE -> SetNames.gen6Moves.getOrNull(id - SetNames.FIRST_GEN6_MOVE)
        else -> lateMoves.getOrNull(id - FIRST_LATE_MOVE)?.ifEmpty { null }
    }

    /** 192 to 267, after [SetNames.abilities]. */
    private val lateAbilities = (
        "Stamina|Wimp Out|Emergency Exit|Water Compaction|Merciless|Shields Down|Stakeout|Water Bubble|Steelworker|Berserk|" +
            "Slush Rush|Long Reach|Liquid Voice|Triage|Galvanize|Surge Surfer|Schooling|Disguise|Battle Bond|Power Construct|" +
            "Corrosion|Comatose|Queenly Majesty|Innards Out|Dancer|Battery|Fluffy|Dazzling|Soul-Heart|Tangling Hair|Receiver|" +
            "Power of Alchemy|Beast Boost|RKS System|Electric Surge|Psychic Surge|Misty Surge|Grassy Surge|Full Metal Body|" +
            "Shadow Shield|Prism Armor|Neuroforce|Intrepid Sword|Dauntless Shield|Libero|Ball Fetch|Cotton Down|Propeller Tail|" +
            "Mirror Armor|Gulp Missile|Stalwart|Steam Engine|Punk Rock|Sand Spit|Ice Scales|Ripen|Ice Face|Power Spot|Mimicry|" +
            "Screen Cleaner|Steely Spirit|Perish Body|Wandering Spirit|Gorilla Tactics|Neutralizing Gas|Pastel Veil|Hunger Switch|" +
            "Quick Draw|Unseen Fist|Curious Medicine|Transistor|Dragon's Maw|Chilling Neigh|Grim Neigh|As One|As One"
        ).split('|')

    fun ability(id: Int): String? =
        if (id < 1) null else SetNames.abilities.getOrNull(id) ?: lateAbilities.getOrNull(id - SetNames.abilities.size)

    private val newItemNames: Map<Int, String> = buildMap {
        put(22, "Paralyze Heal"); put(58, "X Defense"); put(61, "X Sp. Atk"); put(83, "Thunder Stone"); put(246, "Never-Melt Ice")
        put(259, "Leek"); put(433, "Guidebook"); put(450, "Bike"); put(453, "Lunar Feather"); put(464, "Secret Medicine")
        for ((i, n) in listOf("Health", "Muscle", "Resist", "Genius", "Clever", "Swift").withIndex()) put(565 + i, "$n Feather")
        for (n in 1..100) put(327 + n, "TM" + n.toString().padStart(2, '0'))
        put(631, "Oval Charm"); put(632, "Shiny Charm"); put(644, "Pixie Plate"); put(645, "Ability Capsule"); put(686, "Roseli Berry")
        put(795, "Bottle Cap"); put(796, "Gold Bottle Cap"); put(849, "Ice Stone"); put(851, "Beast Ball")
        for ((i, n) in listOf(
            "Lonely", "Adamant", "Naughty", "Brave", "Bold", "Impish", "Lax", "Relaxed", "Modest", "Mild", "Rash", "Quiet", "Calm",
            "Gentle", "Careful", "Sassy", "Timid", "Hasty", "Jolly", "Naive", "Serious",
        ).withIndex()) put(1231 + i, "$n Mint")
        put(1267, "Catching Charm"); put(1278, "Rotom Catalog"); put(1606, "Ability Patch")
        for ((i, n) in listOf(
            "Mysterious Shard S", "Mysterious Shard L", "Digger Drill", "Kanto Slate", "Johto Slate", "Soul Slate", "Rainbow Slate",
            "Squall Slate", "Oceanic Slate", "Tectonic Slate", "Stratospheric Slate", "Genome Slate", "Discovery Slate",
            "Distortion Slate", "DS Sounds",
        ).withIndex()) put(1808 + i, n)
    }

    /** Null for a number neither game has. */
    fun item(id: Int): String? = if (id !in known) null else newItemNames[id] ?: itemNamesBlack[id]?.let(::spaced)

    private fun ids(vararg parts: Any): List<Int> = parts.flatMap { if (it is IntRange) it.toList() else listOf(it as Int) }

    /** What the games file in each pocket, in the order the bag has them. */
    val pockets: List<Pair<PocketKind, List<Int>>> = listOf(
        PocketKind.ITEMS to ids(45..53, 72..85, 93, 94, 107..112, 135, 136, 213..215, 217..327, 537, 565..570, 644, 645, 849, 1231..1251, 1606),
        PocketKind.MEDICINE to ids(17..43, 54),
        PocketKind.BALLS to ids(1..16, 492..500, 576, 851),
        PocketKind.BATTLE to ids(55..63),
        PocketKind.BERRIES to ids(149..212, 686),
        PocketKind.TMHM to ids(328..427),
        PocketKind.TREASURE to ids(86..92, 99..106, 795, 796, 1808..1821),
        PocketKind.KEY to ids(428, 431, 432, 433, 438, 439, 440, 443, 445..455, 459..464, 466, 467, 631, 632, 1267, 1278, 1822),
    )
    private val known: Set<Int> = pockets.flatMap { it.second }.toSet()
}
