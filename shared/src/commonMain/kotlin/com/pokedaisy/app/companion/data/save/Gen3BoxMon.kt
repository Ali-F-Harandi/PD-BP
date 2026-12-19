package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.gen3ExperienceTables
import com.pokedaisy.app.companion.data.gen3GrowthRates
import com.pokedaisy.app.companion.data.gen3SubstructOrder

/**
 * One struct BoxPokemon (80 bytes: the PC's records, and the first 80 bytes of a party mon), with
 * its four 12-byte substructs decrypted (key = personality ^ OT id) and put in logical order:
 * Growth, Attacks, EVs / condition, Misc. [encode] puts it back the way the game would - checksum
 * over the decrypted words, then reordered by personality % 24 and encrypted - so a record that
 * was never changed encodes to its own bytes.
 *
 * A CFRU game's record ([Gen3Rules.plainRecords]) is the same 80 bytes unencrypted, the substructs in logical order, the
 * checksum 0.
 *
 * A pokeemerald-expansion game's record ([Gen3Rules.packedRecords]: Seaglass) is the same 80 bytes, key, order and
 * checksum, with its fields packed (include/pokemon.h, 1.9 / 1.10): species 11 bits (tera type above), held item 10, experience
 * 21 (the nickname's 11th letter above), the ball in the growth substruct's last u16, moves 11 bits (an evolution counter
 * above), PP 7 (a Hyper Training bit above), the ability 2 bits of the ribbons word (29-30), the language 3 bits of +0x12
 * (a Mint's nature above), a shiny flip at +0x1E's bit 14. Every bit it doesn't change is kept.
 */
class Gen3BoxMon private constructor(
    private val header: ByteArray,
    private val data: ByteArray,
    val checksumOk: Boolean,
    /** The record as read: what an unreadable one [encode]s back to. */
    private val original: ByteArray,
    /** The game's rules its names, ability, gender and level are read with. */
    val rules: Gen3Rules,
) : SaveMon {

    override val game: SaveGameData get() = rules
    override val personality: Long get() = u32(header, 0)
    val otId: Long get() = u32(header, 4)
    val nicknameBytes: ByteArray get() = header.copyOfRange(0x08, 0x12)
    private val packed: Boolean get() = rules.packedRecords
    val language: Int get() = (header[0x12].toInt() and 0xFF).let { if (packed) it and 0x07 else it }
    private val flags: Int get() = header[0x13].toInt() and 0xFF
    /** The game's own "Bad Egg" bit (set when it found the checksum wrong). */
    override val isBadEgg: Boolean get() = flags and 1 != 0 || !checksumOk
    val otNameBytes: ByteArray get() = header.copyOfRange(0x14, 0x1B)

    // Growth
    override val species: Int get() = u16(data, 0).let { if (packed) it and 0x7FF else it }
    override val heldItem: Int get() = u16(data, 2).let { if (packed) it and 0x3FF else it }
    override val exp: Long get() = u32(data, 4).let { if (packed) it and EXP_MASK else it }
    override val ppBonuses: Int get() = data[8].toInt() and 0xFF
    override val friendship: Int get() = data[9].toInt() and 0xFF
    // Attacks
    override val moves: IntArray get() = IntArray(4) { u16(data, 12 + it * 2).let { m -> if (packed) m and 0x7FF else m } }
    override val pp: IntArray get() = IntArray(4) { (data[20 + it].toInt() and 0xFF).let { p -> if (packed) p and 0x7F else p } }
    // EVs / condition
    override val evs: IntArray get() = IntArray(6) { data[24 + it].toInt() and 0xFF }
    // Misc
    val metLocation: Int get() = data[37].toInt() and 0xFF
    private val origins: Int get() = u16(data, 38)
    override val metLevel: Int get() = origins and 0x7F
    /** GAME_VERSION the mon was met in (1 Sapphire, 2 Ruby, 3 Emerald, 4 FireRed, 5 LeafGreen, 15 Colosseum / XD). */
    val metGame: Int get() = (origins shr 7) and 0xF
    val ball: Int get() = when {
        packed -> u16(data, 10) and 0x3F
        rules.hiddenAbilityBit -> data[10].toInt() and 0xFF   // CFRU: a byte of the growth substruct
        else -> (origins shr 11) and 0xF
    }
    private val ivWord: Long get() = u32(data, 40)
    override val ivs: IntArray get() = IntArray(6) { ((ivWord shr (it * 5)) and 0x1F).toInt() }
    override val isEgg: Boolean get() = (ivWord shr 30) and 1L == 1L
    override val abilityNum: Int get() = when {
        packed -> ((u32(data, 44) shr 29) and 3L).toInt()
        // CFRU: the IV word's top bit is the hidden ability; else the personality's lowest bit picks of the two.
        rules.hiddenAbilityBit -> if ((ivWord shr 31) and 1L == 1L) 2 else (personality and 1L).toInt()
        else -> ((ivWord shr 31) and 1L).toInt()
    }
    /** The ribbons word: five contest ranks (3 bits each), the twelve others' bits, then the fateful-encounter bit. */
    val ribbons: Long get() = u32(data, 44)
    /** The top ribbon bit: the "fateful encounter" the trade code checks on Mew and Deoxys (obedience). */
    val fatefulEncounter: Boolean get() = (ribbons shr 31) and 1L == 1L
    /** The summary's marks (circle, square, triangle, heart). */
    val markings: Int get() = header[0x1B].toInt() and 0xFF
    /** Condition: cool, beauty, cute, smart, tough, then sheen. */
    val contest: IntArray get() = IntArray(6) { data[30 + it].toInt() and 0xFF }
    /** The original trainer's gender (1 = female). */
    val otGender: Int get() = (origins shr 15) and 1

    override val isEmpty: Boolean get() = checksumOk && species == 0
    override val nature: Int get() {
        val p = (personality % 25).toInt()
        if (!packed) return p
        // A Mint: hiddenNatureModifier XORed in (GetNature), unless that makes no nature.
        return (p xor ((header[0x12].toInt() and 0xFF) ushr 3)).takeIf { it < 25 } ?: p
    }

    /** The trainer ID / secret ID halves of [otId]. */
    override val otTid: Int get() = (otId and 0xFFFF).toInt()
    override val otSid: Int get() = ((otId shr 16) and 0xFFFF).toInt()

    /** IsShinyOtIdPersonality: OT ID ^ secret ID ^ the personality's halves under 8. */
    override val isShiny: Boolean get() =
        Gen3Personality.isShiny(personality, otId) != (packed && u16(header, 0x1E) and SHINY_MODIFIER != 0)

    /** The species' ability this one has (its ability bit; a species with one ability always has that). */
    override val ability: Int get() = rules.ability(species, abilityNum)

    /** GetGenderFromSpeciesAndPersonality. */
    override val gender: Gen3Gender get() = rules.gender(species, personality)

    /** The nickname in the games' Western text; a Japanese game's (language 1) is in kana the Western table can't read. */
    override val nickname: String? get() {
        if (language == 1) return null
        // Expansion's 11th letter sits above the experience.
        val bytes = if (packed) nicknameBytes + ((u32(data, 4) shr 21) and 0xFF).toByte() else nicknameBytes
        return com.pokedaisy.app.companion.data.Gen3Text.decode(bytes, 0, bytes.size).trim().ifEmpty { null }
    }

    override val otName: String get() = if (language == 1) "-" else com.pokedaisy.app.companion.data.Gen3Text.decode(otNameBytes, 0, 7).trim()

    override val metGameLabel: String get() = when (metGame) {
        1 -> "SAPPHIRE"; 2 -> "RUBY"; 3 -> "EMERALD"; 4 -> "FIRERED"; 5 -> "LEAFGREEN"; 15 -> "COLOSSEUM / XD"
        else -> "?"
    }

    /** Pokérus (strain / days) as stored: 0 = never had it. */
    override val pokerus: Int get() = data[36].toInt() and 0xFF

    /** Level from experience and the species' growth rate (box records keep no level byte). */
    override val level: Int get() = rules.levelFor(species, exp)

    /**
     * This record with [species], [heldItem] and / or [nickname] (10 bytes, the game's charset) changed - what a trade
     * evolution does to it (EvolutionScene's SetMonData + EvolutionRenameMon) - or its moves, encoded with a new
     * checksum. Only for a record that read correctly.
     */
    fun withChanges(
        species: Int? = null, heldItem: Int? = null, nickname: ByteArray? = null,
        /** Four move ids, their PP and the PP Up bits (2 per move) - set together. */
        moves: IntArray? = null, pp: IntArray? = null, ppBonuses: Int? = null,
        exp: Long? = null, friendship: Int? = null,
        /** Six values in the game's stat order (HP, Attack, Defense, Speed, Sp. Atk, Sp. Def). */
        evs: IntArray? = null, ivs: IntArray? = null,
        /** The ability bit (which of the species' two abilities). */
        abilityNum: Int? = null,
    ): ByteArray {
        require(checksumOk) { "an unreadable record is never changed" }
        val h = header.copyOf()
        val d = data.copyOf()
        fun bits(old: Int, value: Int, mask: Int): Int { require(value and mask.inv() == 0) { "$value past $mask" }; return (old and mask.inv()) or value }
        if (packed) {
            species?.let { putU16(d, 0, bits(u16(d, 0), it, 0x7FF)) }
            heldItem?.let { putU16(d, 2, bits(u16(d, 2), it, 0x3FF)) }
            exp?.let { require(it in 0..EXP_MASK) { "exp $it" }; putU32(d, 4, (u32(d, 4) and EXP_MASK.inv() and 0xFFFFFFFFL) or it) }
        } else {
            species?.let { putU16(d, 0, it) }
            heldItem?.let { putU16(d, 2, it) }
            exp?.let { putU32(d, 4, it) }
        }
        ppBonuses?.let { d[8] = it.toByte() }
        friendship?.let { require(it in 0..255); d[9] = it.toByte() }
        moves?.let {
            require(it.size == 4)
            for (i in 0 until 4) {
                val old = u16(d, 12 + i * 2)
                // A move that stays keeps its evolution counter; a new one starts it from 0.
                putU16(d, 12 + i * 2, if (!packed) it[i] else if (old and 0x7FF == it[i]) old else bits(0, it[i], 0x7FF))
            }
        }
        pp?.let {
            require(it.size == 4)
            for (i in 0 until 4) d[20 + i] = (if (packed) bits(d[20 + i].toInt() and 0xFF, it[i], 0x7F) else it[i]).toByte()
        }
        evs?.let { require(it.size == 6 && it.all { v -> v in 0..255 }); for (i in 0 until 6) d[24 + i] = it[i].toByte() }
        if (ivs != null || abilityNum != null) {
            var word = u32(d, 40)
            ivs?.let {
                require(it.size == 6 && it.all { v -> v in 0..31 })
                word = word and 0x3FFFFFFFL.inv() and 0xFFFFFFFFL
                for (i in 0 until 6) word = word or (it[i].toLong() shl (i * 5))
            }
            if (!packed) abilityNum?.let {
                val bit = if (rules.hiddenAbilityBit) (if (it == 2) 1L else 0L) else it.toLong() and 1L
                word = (word and 0x7FFFFFFFL) or (bit shl 31)
            }
            putU32(d, 40, word)
        }
        if (packed) abilityNum?.let {
            require(it in 0..3)
            putU32(d, 44, (u32(d, 44) and (3L shl 29).inv() and 0xFFFFFFFFL) or (it.toLong() shl 29))
        }
        nickname?.let {
            require(it.size == NICKNAME_BYTES); it.copyInto(h, 0x08)
            // Ten letters at most: the 11th (above the experience) ends the name.
            if (packed) putU32(d, 4, (u32(d, 4) and (0xFFL shl 21).inv() and 0xFFFFFFFFL) or (0xFFL shl 21))
        }
        return Gen3BoxMon(h, d, true, original, rules).encode()
    }

    /** This record under another [personality] (SHINY ODDS): its substructs reordered and encrypted with the new key. */
    fun withPersonality(personality: Long): ByteArray {
        require(checksumOk) { "an unreadable record is never changed" }
        val h = header.copyOf()
        putU32(h, 0, personality and 0xFFFFFFFFL)
        if (packed) {
            // The new personality decides nature and shininess alone: no Mint, no shiny flip over it.
            h[0x12] = (h[0x12].toInt() and 0x07).toByte()
            putU16(h, 0x1E, u16(h, 0x1E) and SHINY_MODIFIER.inv())
        }
        return Gen3BoxMon(h, data.copyOf(), true, original, rules).encode()
    }

    /** The record's 80 bytes, checksum recomputed and encrypted as the game stores it. */
    fun encode(): ByteArray {
        val out = header.copyOf(SIZE)
        if (!checksumOk) return original.copyOf()   // never re-encode a record we couldn't read
        if (rules.plainRecords) { data.copyInto(out, 0x20); return out }
        var sum = 0
        for (i in 0 until 24) sum = (sum + u16(data, i * 2)) and 0xFFFF
        putU16(out, 0x1C, sum)
        val order = gen3SubstructOrder[(personality % 24).toInt()]
        val key = personality xor otId
        for (slot in 0 until 4) {
            val logical = order[slot]
            for (w in 0 until 3) putU32(out, 0x20 + slot * 12 + w * 4, u32(data, logical * 12 + w * 4) xor key)
        }
        return out
    }

    companion object {
        const val SIZE = 80
        const val NICKNAME_BYTES = 10
        /** Expansion's 21-bit experience and its shinyModifier (+0x1E's bit 14). */
        private const val EXP_MASK = 0x1FFFFFL
        private const val SHINY_MODIFIER = 0x4000

        fun read(b: ByteArray, off: Int, rules: Gen3Rules = Gen3Rules.RETAIL): Gen3BoxMon {
            val header = b.copyOfRange(off, off + 0x20)
            // CFRU: no encryption, no checksum (the game keeps 0 there): a record reads as it is.
            if (rules.plainRecords) return Gen3BoxMon(header, b.copyOfRange(off + 0x20, off + SIZE), true, b.copyOfRange(off, off + SIZE), rules)
            val personality = u32(b, off)
            val key = personality xor u32(b, off + 4)
            val order = gen3SubstructOrder[(personality % 24).toInt()]
            val data = ByteArray(48)
            var sum = 0
            for (slot in 0 until 4) {
                val logical = order[slot]
                for (w in 0 until 3) {
                    val word = u32(b, off + 0x20 + slot * 12 + w * 4) xor key
                    putU32(data, logical * 12 + w * 4, word)
                    sum = (sum + (word and 0xFFFF).toInt() + ((word shr 16) and 0xFFFF).toInt()) and 0xFFFF
                }
            }
            return Gen3BoxMon(header, data, sum == u16(b, off + 0x1C), b.copyOfRange(off, off + SIZE), rules)
        }

        /**
         * CFRU's 58-byte CompressedPokemon at [off] as the 80-byte record (CreateBoxMonFromCompressedMon): the header, the
         * growth substruct (the ball its 11th byte), the moves with their PP worked out (CalculatePPWithBonus), the EVs,
         * then Pokérus, met location, met info and the IV word; contest stats and ribbons 0. An empty slot stays zeros.
         */
        fun fromCompressed(c: ByteArray, off: Int, rules: Gen3Rules): ByteArray {
            if ((0 until CfruSave.RECORD).all { c[off + it].toInt() == 0 }) return ByteArray(SIZE)
            val header = ByteArray(0x20)
            c.copyInto(header, 0, off, off + 0x1C)
            val d = ByteArray(48)
            c.copyInto(d, 0, off + 0x1C, off + 0x1C + 11)          // species, item, exp, PP Ups, friendship, ball
            var packed = 0L
            for (i in 0 until 5) packed = packed or ((c[off + 0x27 + i].toLong() and 0xFF) shl (8 * i))
            val bonuses = c[off + 0x24].toInt() and 0xFF
            for (i in 0 until 4) {
                val move = ((packed shr (10 * i)) and 0x3FF).toInt()
                putU16(d, 12 + i * 2, move)
                val base = if (move == 0) 0 else rules.basePp(move)
                d[20 + i] = (base + base * 20 * ((bonuses shr (2 * i)) and 3) / 100).toByte()
            }
            c.copyInto(d, 24, off + 0x2C, off + 0x2C + 6)           // EVs
            c.copyInto(d, 36, off + 0x32, off + 0x32 + 8)           // Pokérus, met location, met info, IV word
            return Gen3BoxMon(header, d, true, ByteArray(SIZE), rules).encode()
        }

        /** The 80-byte record [rec] packed as CFRU packs it into a box (CreateCompressedMonFromBoxMon). */
        fun toCompressed(rec: ByteArray, rules: Gen3Rules): ByteArray {
            val out = ByteArray(CfruSave.RECORD)
            if (rec.all { it.toInt() == 0 }) return out
            val m = read(rec, 0, rules)
            require(m.checksumOk) { "a record that doesn't read isn't put in a box" }
            m.header.copyInto(out, 0, 0, 0x1C)
            m.data.copyInto(out, 0x1C, 0, 11)
            var packed = 0L
            for (i in 0 until 4) {
                val move = u16(m.data, 12 + i * 2)
                require(move in 0..0x3FF) { "move $move" }
                packed = packed or (move.toLong() shl (10 * i))
            }
            for (i in 0 until 5) out[0x27 + i] = ((packed shr (8 * i)) and 0xFF).toByte()
            m.data.copyInto(out, 0x2C, 24, 30)
            m.data.copyInto(out, 0x32, 36, 44)
            return out
        }

        fun levelFor(species: Int, exp: Long): Int {
            val rate = gen3GrowthRates.getOrNull(species)?.toInt() ?: return 0
            val table = gen3ExperienceTables.getOrNull(rate) ?: return 0
            var level = 1
            while (level < 100 && exp >= table[level + 1]) level++
            return level
        }
    }
}
