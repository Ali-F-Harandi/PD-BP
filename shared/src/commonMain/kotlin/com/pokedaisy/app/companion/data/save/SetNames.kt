package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.itemNames
import com.pokedaisy.app.companion.data.itemNamesBlack
import com.pokedaisy.app.companion.data.moveDataBlack
import com.pokedaisy.app.companion.data.speciesNamesNationalDex

/**
 * The names a set's text uses ([SetText]): English ones, whatever language the cart is in, for the retail games, whose moves,
 * abilities and (from Gen 4 on) items keep one number in all of them. A ROM hack's own names are used as they are: its numbers
 * may mean something else. Reading takes the game's own names too.
 */
internal object SetNames {
    /** Natures by number. */
    val natures = listOf(
        "Hardy", "Lonely", "Brave", "Adamant", "Naughty", "Bold", "Docile", "Relaxed", "Impish", "Lax", "Timid", "Hasty", "Serious",
        "Jolly", "Naive", "Modest", "Mild", "Quiet", "Bashful", "Rash", "Calm", "Gentle", "Sassy", "Careful", "Quirky",
    )

    /** Hidden Power's types by the number the IVs give. */
    val hiddenPowerTypes = listOf(
        "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel",
        "Fire", "Water", "Grass", "Electric", "Psychic", "Ice", "Dragon", "Dark",
    )
    const val HIDDEN_POWER = 237

    /** Abilities by their number from Gen 4 on (Gen 3 counts Cacophony as 76 and Air Lock as 77). */
    internal val abilities = (
        "-|Stench|Drizzle|Speed Boost|Battle Armor|Sturdy|Damp|Limber|Sand Veil|Static|Volt Absorb|Water Absorb|Oblivious|Cloud Nine|" +
            "Compound Eyes|Insomnia|Color Change|Immunity|Flash Fire|Shield Dust|Own Tempo|Suction Cups|Intimidate|Shadow Tag|" +
            "Rough Skin|Wonder Guard|Levitate|Effect Spore|Synchronize|Clear Body|Natural Cure|Lightning Rod|Serene Grace|Swift Swim|" +
            "Chlorophyll|Illuminate|Trace|Huge Power|Poison Point|Inner Focus|Magma Armor|Water Veil|Magnet Pull|Soundproof|Rain Dish|" +
            "Sand Stream|Pressure|Thick Fat|Early Bird|Flame Body|Run Away|Keen Eye|Hyper Cutter|Pickup|Truant|Hustle|Cute Charm|Plus|" +
            "Minus|Forecast|Sticky Hold|Shed Skin|Guts|Marvel Scale|Liquid Ooze|Overgrow|Blaze|Torrent|Swarm|Rock Head|Drought|" +
            "Arena Trap|Vital Spirit|White Smoke|Pure Power|Shell Armor|Air Lock|Tangled Feet|Motor Drive|Rivalry|Steadfast|Snow Cloak|" +
            "Gluttony|Anger Point|Unburden|Heatproof|Simple|Dry Skin|Download|Iron Fist|Poison Heal|Adaptability|Skill Link|Hydration|" +
            "Solar Power|Quick Feet|Normalize|Sniper|Magic Guard|No Guard|Stall|Technician|Leaf Guard|Klutz|Mold Breaker|Super Luck|" +
            "Aftermath|Anticipation|Forewarn|Unaware|Tinted Lens|Filter|Slow Start|Scrappy|Storm Drain|Ice Body|Solid Rock|Snow Warning|" +
            "Honey Gather|Frisk|Reckless|Multitype|Flower Gift|Bad Dreams|Pickpocket|Sheer Force|Contrary|Unnerve|Defiant|Defeatist|" +
            "Cursed Body|Healer|Friend Guard|Weak Armor|Heavy Metal|Light Metal|Multiscale|Toxic Boost|Flare Boost|Harvest|Telepathy|" +
            "Moody|Overcoat|Poison Touch|Regenerator|Big Pecks|Sand Rush|Wonder Skin|Analytic|Illusion|Imposter|Infiltrator|Mummy|Moxie|" +
            "Justified|Rattled|Magic Bounce|Sap Sipper|Prankster|Sand Force|Iron Barbs|Zen Mode|Victory Star|Turboblaze|Teravolt|" +
            "Aroma Veil|Flower Veil|Cheek Pouch|Protean|Fur Coat|Magician|Bulletproof|Competitive|Strong Jaw|Refrigerate|Sweet Veil|" +
            "Stance Change|Gale Wings|Mega Launcher|Grass Pelt|Symbiosis|Tough Claws|Pixilate|Gooey|Aerilate|Parental Bond|Dark Aura|" +
            "Fairy Aura|Aura Break|Primordial Sea|Desolate Land|Delta Stream"
        ).split('|')

    /** The moves X and Y added and the two games after them: 560 to 621. */
    internal const val FIRST_GEN6_MOVE = 560
    internal val gen6Moves = (
        "Flying Press|Mat Block|Belch|Rototiller|Sticky Web|Fell Stinger|Phantom Force|Trick-or-Treat|Noble Roar|Ion Deluge|" +
            "Parabolic Charge|Forest's Curse|Petal Blizzard|Freeze-Dry|Disarming Voice|Parting Shot|Topsy-Turvy|Draining Kiss|" +
            "Crafty Shield|Flower Shield|Grassy Terrain|Misty Terrain|Electrify|Play Rough|Fairy Wind|Moonblast|Boomburst|Fairy Lock|" +
            "King's Shield|Play Nice|Confide|Diamond Storm|Steam Eruption|Hyperspace Hole|Water Shuriken|Mystical Fire|Spiky Shield|" +
            "Aromatic Mist|Eerie Impulse|Venom Drench|Powder|Geomancy|Magnetic Flux|Happy Hour|Electric Terrain|Dazzling Gleam|" +
            "Celebrate|Hold Hands|Baby-Doll Eyes|Nuzzle|Hold Back|Infestation|Power-Up Punch|Oblivion Wing|Thousand Arrows|" +
            "Thousand Waves|Land's Wrath|Light of Ruin|Origin Pulse|Precipice Blades|Dragon Ascent|Hyperspace Fury"
        ).split('|')

    /** Names that changed after the older games: what the text writes, by the key ([key]) of the older one. */
    private val renamed = mapOf(
        "faintattack" to "Feint Attack", "smellingsalt" to "Smelling Salts", "hijumpkick" to "High Jump Kick", "vicegrip" to "Vise Grip",
        "stick" to "Leek",
    )

    /** Forms a set's text names after the species, by National Pokédex number and the form's number in the record. */
    private val forms = mapOf(
        386 to listOf("", "Attack", "Defense", "Speed"), 413 to listOf("", "Sandy", "Trash"),
        479 to listOf("", "Heat", "Wash", "Frost", "Fan", "Mow"), 487 to listOf("", "Origin"), 492 to listOf("", "Sky"),
        550 to listOf("", "Blue-Striped"), 641 to listOf("", "Therian"), 642 to listOf("", "Therian"), 645 to listOf("", "Therian"),
        646 to listOf("", "White", "Black"), 647 to listOf("", "Resolute"), 678 to listOf("", "F"),
        710 to listOf("", "Small", "Large", "Super"), 711 to listOf("", "Small", "Large", "Super"), 720 to listOf("", "Unbound"),
    )

    fun retail(g: SaveGameData): Boolean = when (g) {
        is Gen3Rules -> g.family == RETAIL
        is Gen4GameData -> g.family == RETAIL
        is Gen5GameData -> g.family == RETAIL
        is Gen6GameData -> g.family == RETAIL
        else -> true
    }

    fun gen3(g: SaveGameData): Boolean = g is Gen3Rules || g === Gen3GameData

    /** A name as it's compared: letters and digits only, a gender sign its letter, an accent dropped. */
    fun key(name: String): String = buildString {
        for (c in name.lowercase()) when {
            c == '♀' -> append('f')
            c == '♂' -> append('m')
            c == 'é' || c == 'è' -> append('e')
            c.isLetterOrDigit() -> append(c)
        }
    }

    /** The key two spellings of one thing share ("Hi Jump Kick", "High Jump Kick"). */
    private fun sameKey(name: String): String = key(name).let { k -> renamed[k]?.let(::key) ?: k }

    /** An all-caps name as the text writes it ("PIKACHU"); one with small letters stays as it is. */
    private fun cased(name: String): String {
        if (name.any { it.isLowerCase() }) return name
        var start = true
        return buildString { for (c in name) { append(if (start) c else c.lowercaseChar()); start = !c.isLetterOrDigit() && c != '\'' && c != '’' } }
    }

    private fun english(own: String?, english: String?): String? =
        (english ?: own?.let(::cased))?.let { renamed[key(it)] ?: it }

    fun species(g: SaveGameData, id: Int): String? =
        english(g.speciesName(id), if (retail(g)) g.nationalDex(id)?.let { speciesNamesNationalDex[it] } else null)
            ?.replace("♀", "-F")?.replace("♂", "-M")

    /** The form's name in the text, "" for the plain one or one it has no name for. */
    fun form(g: SaveGameData, species: Int, form: Int): String =
        if (retail(g)) forms[g.nationalDex(species)]?.getOrNull(form).orEmpty() else ""

    fun move(g: SaveGameData, id: Int): String? = when {
        g.moveName(id) == null -> null
        !retail(g) -> english(g.moveName(id), null)
        else -> english(g.moveName(id), moveDataBlack[id]?.name ?: gen6Moves.getOrNull(id - FIRST_GEN6_MOVE))
    }

    fun ability(g: SaveGameData, id: Int): String? = english(
        g.abilityName(id).takeIf { it.isNotBlank() && it != "-" && !it.startsWith("#") },
        if (!retail(g) || id < 1) null else if (gen3(g) && id == 77) "Air Lock" else if (gen3(g) && id == 76) "Cacophony" else abilities.getOrNull(id),
    )

    fun item(g: SaveGameData, id: Int): String? = when {
        g.itemName(id) == null -> null
        !retail(g) || g is GbGameData -> english(g.itemName(id), null)
        gen3(g) -> english(g.itemName(id), itemNames[id])
        // Gen 5 wrote new mail over the older games' numbers.
        g is Gen4GameData && g.isMail(id) -> english(g.itemName(id), null)
        else -> english(g.itemName(id), itemNamesBlack[id])
    }

    private fun sameAs(text: String, own: String?, written: String?): Boolean {
        val k = sameKey(text)
        return k.isNotEmpty() && (own != null && sameKey(own) == k || written != null && sameKey(written) == k)
    }

    fun isSpecies(g: SaveGameData, id: Int, text: String): Boolean = sameAs(text, g.speciesName(id), species(g, id))

    fun isAbility(g: SaveGameData, id: Int, text: String): Boolean = sameAs(text, g.abilityName(id), ability(g, id))

    /** The move [text] names or null. */
    fun findMove(g: SaveGameData, text: String): Int? = (1..LAST_ID).firstOrNull { g.moveName(it) != null && sameAs(text, g.moveName(it), move(g, it)) }

    fun findItem(g: SaveGameData, text: String): Int? = (1..LAST_ID).firstOrNull { g.itemName(it) != null && sameAs(text, g.itemName(it), item(g, it)) }

    fun findNature(text: String): Int? = natures.indexOfFirst { key(it) == key(text) }.takeIf { it >= 0 }

    /** More than any game's last move or item. */
    private const val LAST_ID = 0x7FF
}
