package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.gen3ExperienceTables

/** Where a 3DS game's save (`main`) keeps what the editor reads. Offsets are the file's own; measured on real saves. */
enum class Gen6Layout(
    val label: String,
    val size: Int,
    /** 6 (X / Y, Omega Ruby / Alpha Sapphire) or 7 (Sun / Moon and the Ultra games). */
    val generation: Int,
    val trainer: Int, val nameAt: Int, val languageAt: Int,
    val party: Int,
    val boxes: Int, val boxCount: Int,
    val boxNames: Int, val currentBoxAt: Int,
    val dex: Int, val dexOwned: Int,
    val money: Int, val badgesAt: Int,
    val playTime: Int,
    val lastSpecies: Int,
    /** The block with the save's signature (Gen 7), or -1. */
    val signatureBlock: Int = -1,
) {
    XY(
        "X / Y", 0x65600, 6, trainer = 0x14000, nameAt = 0x48, languageAt = 0x2D, party = 0x14200, boxes = 0x22600, boxCount = 31,
        boxNames = 0x4400, currentBoxAt = 0x43F, dex = 0x15000, dexOwned = 0x8, money = 0x4208, badgesAt = 0x420C, playTime = 0x1800, lastSpecies = 721,
    ),
    ORAS(
        "Omega Ruby / Alpha Sapphire", 0x76000, 6, trainer = 0x14000, nameAt = 0x48, languageAt = 0x2D, party = 0x14200, boxes = 0x33000, boxCount = 31,
        boxNames = 0x4400, currentBoxAt = 0x43F, dex = 0x15000, dexOwned = 0x8, money = 0x4208, badgesAt = 0x420C, playTime = 0x1800, lastSpecies = 721,
    ),
    SM(
        "Sun / Moon", 0x6BE00, 7, trainer = 0x1200, nameAt = 0x38, languageAt = 0x35, party = 0x1400, boxes = 0x4E00, boxCount = 32,
        boxNames = 0x4800, currentBoxAt = 0x5E3, dex = 0x2A00, dexOwned = 0x88, money = 0x4004, badgesAt = -1, playTime = 0x40C00, lastSpecies = 802,
        signatureBlock = 36,
    ),
    USUM(
        "Ultra Sun / Ultra Moon", 0x6CC00, 7, trainer = 0x1400, nameAt = 0x38, languageAt = 0x35, party = 0x1600, boxes = 0x5200, boxCount = 32,
        boxNames = 0x4C00, currentBoxAt = 0x5E3, dex = 0x2C00, dexOwned = 0x88, money = 0x4404, badgesAt = -1, playTime = 0x41000, lastSpecies = 807,
        signatureBlock = 36,
    );

    val gen7: Boolean get() = generation == 7
    /** The block table's magic, "FEEB", 0x1F0 before the file's end. */
    val table: Int get() = size - 0x1F0

    companion object {
        const val MAGIC = 0x42454546L
        const val BOX_SLOTS = 30
        const val BOX_NAME_BYTES = 0x22
        const val DEX_MAGIC = 0x2F120F17L
    }
}

/**
 * A 3DS game's save file, `main`: blocks starting on 0x200, listed with their checksums at the file's end (a u32 length, a
 * u16 id, a u16 CRC each). One copy only: the game has no older one to fall back to.
 */
class Gen6SaveFile private constructor(val bytes: ByteArray, val layout: Gen6Layout) {
    class Block(val off: Int, val len: Int, val id: Int, val crcAt: Int)

    val blocks: List<Block> = blocks(bytes, layout)!!

    /**
     * The file with [edited] as its data, the changed blocks' checksums written again. Sun, Moon and the Ultra games sign
     * the save and refuse one whose signature is off (Moon headless, 2026-12-24: money changed with its checksum right, and
     * it never left the title), so theirs can't be written here.
     */
    fun withData(edited: ByteArray): ByteArray {
        require(edited.size == bytes.size)
        check(!layout.gen7) { "a signed save isn't written" }
        val out = edited.copyOf()
        bytes.copyInto(out, layout.table, layout.table, bytes.size)
        for (b in blocks) {
            if ((b.off until b.off + b.len).all { out[it] == bytes[it] }) continue
            putU16(out, b.crcAt, crc(out, b.off, b.len, layout))
        }
        return out
    }

    sealed class Parsed {
        class Ok(val save: Gen6SaveFile) : Parsed()
        class Failed(val reason: String) : Parsed()
    }

    companion object {
        fun parse(bytes: ByteArray): Parsed {
            val layout = Gen6Layout.entries.firstOrNull { it.size == bytes.size }
                ?: return Parsed.Failed("not a 3DS Pokémon save (${bytes.size} bytes)")
            val blocks = blocks(bytes, layout) ?: return Parsed.Failed("not a 3DS Pokémon save (no block table)")
            for (b in blocks) {
                // The signature's own block is summed before it's signed.
                if (b.id != layout.signatureBlock && crc(bytes, b.off, b.len, layout) != u16(bytes, b.crcAt)) return Parsed.Failed("its checksums don't match")
            }
            if (u32(bytes, layout.dex) != Gen6Layout.DEX_MAGIC) return Parsed.Failed("its Pokédex isn't where it should be")
            return Parsed.Ok(Gen6SaveFile(bytes.copyOf(), layout))
        }

        private fun blocks(b: ByteArray, l: Gen6Layout): List<Block>? {
            if (u32(b, l.table) != Gen6Layout.MAGIC) return null
            val out = ArrayList<Block>()
            var at = l.table + 4
            var off = 0
            while (at + 8 <= b.size) {
                val len = u32(b, at)
                if (len == 0L) break
                if (len > l.table - off) return null
                out += Block(off, len.toInt(), u16(b, at + 4), at + 6)
                off += (len.toInt() + 0x1FF) and 0x1FF.inv()
                at += 8
            }
            return out.takeIf { it.isNotEmpty() }
        }

        /** Gen 6: CRC-16 by 0x1021 from 0xFFFF, as the DS games. Gen 7: the reflected one by 0xA001, inverted. */
        internal fun crc(b: ByteArray, off: Int, len: Int, l: Gen6Layout): Int {
            if (!l.gen7) return Gen4SaveFile.crc16(b, off, len)
            var c = 0xFFFF
            for (i in off until off + len) {
                c = c xor (b[i].toInt() and 0xFF)
                repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xA001 else c ushr 1 }
            }
            return c xor 0xFFFF
        }
    }
}

/**
 * One 3DS Pokémon (PK6 / PK7: 0xE8 bytes in a box, 0x104 in the party), [plain] deciphered with its four parts in order.
 * The games keep the nature, ability, gender and personality each on its own, and an encryption constant beside them.
 */
class Gen6BoxMon private constructor(
    private val plain: ByteArray,
    private val checksumOk: Boolean,
    private val original: ByteArray,
    override val game: SaveGameData,
) : SaveMon {
    private fun u8(o: Int) = plain[o].toInt() and 0xFF

    /** The encryption constant. */
    val constant: Long get() = u32(plain, 0)
    override val isEmpty: Boolean get() = checksumOk && species == 0
    /** One whose checksum is off, or the game's own mark for it. */
    override val isBadEgg: Boolean get() = !checksumOk || u16(plain, 4) != 0
    override val species: Int get() = u16(plain, 0x08)
    override val heldItem: Int get() = u16(plain, 0x0A)
    val otId: Long get() = u32(plain, 0x0C)
    override val otTid: Int get() = u16(plain, 0x0C)
    override val otSid: Int get() = u16(plain, 0x0E)
    override val otIdText: String get() = if (Gen8BoxMon.shortId(version)) super.otIdText else Gen8BoxMon.longId(otTid, otSid)
    override val exp: Long get() = u32(plain, 0x10)
    override val ability: Int get() = u8(0x14)
    val hiddenAbility: Boolean get() = u8(0x15) and 7 == 4
    override val abilityNum: Int get() = if (u8(0x15) and 7 == 2) 1 else 0
    override val personality: Long get() = u32(plain, 0x18)
    override val nature: Int get() = u8(0x1C)
    override val gender: Gen3Gender get() = when ((u8(0x1D) shr 1) and 3) {
        0 -> Gen3Gender.MALE; 1 -> Gen3Gender.FEMALE; else -> Gen3Gender.GENDERLESS
    }
    override val form: Int get() = u8(0x1D) shr 3
    override val evs: IntArray get() = IntArray(6) { u8(0x1E + it) }
    override val pokerus: Int get() = u8(0x2B)
    override val nickname: String? get() = text(plain, 0x40, 13).ifEmpty { null }
    override val moves: IntArray get() = IntArray(4) { u16(plain, 0x5A + it * 2) }
    override val pp: IntArray get() = IntArray(4) { u8(0x62 + it) }
    override val ppBonuses: Int get() = (0 until 4).sumOf { (u8(0x66 + it) and 3) shl (it * 2) }
    /** The moves it knew as it was received, which the Move Reminder gives back. */
    val relearnMoves: IntArray get() = IntArray(4) { u16(plain, 0x6A + it * 2) }
    private val ivWord: Long get() = u32(plain, 0x74)
    override val ivs: IntArray get() = IntArray(6) { ((ivWord shr (it * 5)) and 0x1F).toInt() }
    override val isEgg: Boolean get() = (ivWord shr 30) and 1L == 1L
    val nicknamed: Boolean get() = (ivWord shr 31) and 1L == 1L
    /** Its last trainer, when that isn't its first, and whether that one has it now. */
    val handlerName: String get() = text(plain, 0x78, 13)
    val withHandler: Boolean get() = u8(0x93) == 1
    /** The memory its last trainer gave it: which one, how strong, the feeling and the place. */
    val handlerMemory: List<Int> get() = listOf(u8(0xA5), u8(0xA4), u8(0xA6), u16(plain, 0xA8))
    /** The friendship of the trainer it's with. */
    override val friendship: Int get() = u8(if (withHandler) 0xA2 else 0xCA)
    override val otName: String get() = text(plain, 0xB0, 13)
    val metLocation: Int get() = u16(plain, 0xDA)
    override val metLevel: Int get() = u8(0xDD) and 0x7F
    val otFemale: Boolean get() = u8(0xDD) and 0x80 != 0
    /** The stats Hyper Training has maxed (Gen 7), in the stat order's bits: HP, Attack, Defense, Sp. Atk, Sp. Def, Speed. */
    val hyperTrained: Int get() = if ((game as? Gen6GameData)?.layout?.gen7 == true) u8(0xDE) else 0
    val version: Int get() = u8(0xDF)
    val language: Int get() = u8(0xE3)
    /** It was first caught in a game before the 3DS ones: its nature, gender and ability come from its personality there. */
    val fromOlderGame: Boolean get() = version !in 24..33
    override val isShiny: Boolean get() = shiny(personality, otId)
    override val level: Int get() = (game as? Gen6GameData)?.levelFor(this) ?: game.levelFor(species, exp)
    override val metGameLabel: String get() = gameLabel(version)

    /** This record with the given fields changed, enciphered with a new checksum. Only for one that read correctly. */
    fun withChanges(
        exp: Long? = null, friendship: Int? = null, ability: Int? = null, abilitySlot: Int? = null, evs: IntArray? = null,
        ivs: IntArray? = null, moves: IntArray? = null, pp: IntArray? = null, ppUps: IntArray? = null, gender: Gen3Gender? = null,
        form: Int? = null, personality: Long? = null, heldItem: Int? = null, nature: Int? = null, species: Int? = null,
        nickname: String? = null, nicknamed: Boolean? = null, trainer: Trainer? = null,
    ): ByteArray {
        require(checksumOk) { "an unreadable record is never changed" }
        val n = plain.copyOf()
        species?.let { putU16(n, 0x08, it) }
        heldItem?.let { putU16(n, 0x0A, it) }
        exp?.let { putU32(n, 0x10, it) }
        ability?.let { require(it in 1..255); n[0x14] = it.toByte() }
        abilitySlot?.let { require(it == 1 || it == 2 || it == 4); n[0x15] = ((n[0x15].toInt() and 0xF8) or it).toByte() }
        personality?.let { putU32(n, 0x18, it) }
        nature?.let { require(it in 0..24); n[0x1C] = it.toByte() }
        gender?.let { n[0x1D] = ((n[0x1D].toInt() and 0xF9) or (it.ordinalInRecord() shl 1)).toByte() }
        form?.let { require(it in 0..31); n[0x1D] = ((n[0x1D].toInt() and 0x07) or (it shl 3)).toByte() }
        evs?.let { require(it.size == 6 && it.all { v -> v in 0..EV_MAX }); for (i in 0 until 6) n[0x1E + i] = it[i].toByte() }
        nickname?.let { putText(n, 0x40, it) }
        moves?.let { require(it.size == 4); for (i in 0 until 4) putU16(n, 0x5A + i * 2, it[i]) }
        pp?.let { require(it.size == 4); for (i in 0 until 4) n[0x62 + i] = it[i].toByte() }
        ppUps?.let { require(it.size == 4); for (i in 0 until 4) n[0x66 + i] = it[i].toByte() }
        ivs?.let {
            require(it.size == 6 && it.all { v -> v in 0..31 })
            var w = u32(n, 0x74) and 0xC0000000L
            for (i in 0 until 6) w = w or (it[i].toLong() shl (i * 5))
            putU32(n, 0x74, w)
        }
        nicknamed?.let { putU32(n, 0x74, (u32(n, 0x74) and 0x7FFFFFFFL) or (if (it) 1L shl 31 else 0L)) }
        trainer?.let { handOver(n, it) }
        friendship?.let { require(it in 0..255); n[if (withHandler) 0xA2 else 0xCA] = it.toByte() }
        return build(n)
    }

    /** The player a trade gives a Pokémon to: [region] and [country] as the save has them, [friendship] the species' first one. */
    class Trainer(val otId: Long, val name: String, val female: Boolean, val region: Int, val country: Int, val friendship: Int)

    /**
     * A trade's mark, as the traded Pokémon of real X and Omega Ruby saves have it: back with its first trainer, that one has
     * it again; with another, that one's name, gender and place, the friendship the species starts with, no affection, and the
     * memory of being traded, with a feeling at random. The one it was with already keeps what's there.
     */
    private fun handOver(n: ByteArray, t: Trainer) {
        if (otId == t.otId && otName == t.name && otFemale == t.female) { n[0x93] = 0; return }
        n[0x93] = 1
        if (handlerName == t.name && (u8(0x92) == 1) == t.female) return
        putText(n, 0x78, t.name)
        n[0x92] = if (t.female) 1 else 0
        if (t.country != 0 && (u8(0x94) != t.region || u8(0x95) != t.country)) {
            n.copyInto(n, 0x96, 0x94, 0x9C)
            n[0x94] = t.region.toByte()
            n[0x95] = t.country.toByte()
        }
        n[0xA2] = t.friendship.toByte()
        n[0xA3] = 0
        n[0xA4] = 1
        n[0xA5] = MEMORY_TRADED.toByte()
        n[0xA6] = TRADED_FEELINGS.random().toByte()
        putU16(n, 0xA8, TRADED_PLACE)
    }

    /** The 0xE8 bytes as the game stores them. An unreadable record encodes back to itself. */
    fun encode(): ByteArray = if (!checksumOk) original.copyOf() else build(plain)

    companion object {
        const val SIZE = 0xE8
        const val PARTY_SIZE = 0x104
        const val EV_MAX = 252
        const val NAME_MAX = 12
        /** The memory "it was traded". */
        private const val MEMORY_TRADED = 4
        /** Where that memory is set, and the feelings the games give it: all that 130 link-traded Pokémon have. */
        private const val TRADED_PLACE = 9
        private val TRADED_FEELINGS = intArrayOf(0, 2, 3, 4, 5, 6, 7, 8, 9, 11, 14, 15, 18)

        /** Each order of the four parts (A growth, B moves, C the last trainer, D the first one): which part is stored k-th. */
        private val ORDERS = listOf(
            "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
            "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
        ).map { o -> IntArray(4) { "ABCD".indexOf(o[it]) } }

        internal fun order(constant: Long) = ORDERS[(((constant shr 13) and 31) % 24).toInt()]

        /** A record's origin game, by its number. */
        internal fun gameLabel(version: Int): String = when (version) {
            1 -> "SAPPHIRE"; 2 -> "RUBY"; 3 -> "EMERALD"; 4 -> "FIRERED"; 5 -> "LEAFGREEN"; 7 -> "HEARTGOLD"; 8 -> "SOULSILVER"
            10 -> "DIAMOND"; 11 -> "PEARL"; 12 -> "PLATINUM"; 15 -> "COLOSSEUM / XD"
            20 -> "WHITE"; 21 -> "BLACK"; 22 -> "WHITE 2"; 23 -> "BLACK 2"
            24 -> "X"; 25 -> "Y"; 26 -> "ALPHA SAPPHIRE"; 27 -> "OMEGA RUBY"
            30 -> "SUN"; 31 -> "MOON"; 32 -> "ULTRA SUN"; 33 -> "ULTRA MOON"
            35 -> "RED"; 36 -> "GREEN"; 37 -> "BLUE"; 38 -> "YELLOW"; 39 -> "GOLD"; 40 -> "SILVER"; 41 -> "CRYSTAL"
            else -> "?"
        }

        fun shiny(personality: Long, otId: Long): Boolean =
            ((personality xor (personality shr 16) xor otId xor (otId shr 16)) and 0xFFFF) < 16

        fun read(b: ByteArray, off: Int, game: SaveGameData): Gen6BoxMon {
            val original = b.copyOfRange(off, off + SIZE)
            val constant = u32(original, 0)
            val deciphered = original.copyOf()
            crypt(original, 8, SIZE - 8, constant).copyInto(deciphered, 8)
            val plain = deciphered.copyOf()
            order(constant).forEachIndexed { k, part -> deciphered.copyInto(plain, 8 + 56 * part, 8 + 56 * k, 8 + 56 * (k + 1)) }
            return Gen6BoxMon(plain, sum(plain) == u16(plain, 6), original, game)
        }

        private fun sum(plain: ByteArray): Int {
            var s = 0
            for (i in 8 until SIZE step 2) s += u16(plain, i)
            return s and 0xFFFF
        }

        private fun build(fields: ByteArray): ByteArray {
            val plain = fields.copyOf(SIZE)
            putU16(plain, 6, sum(plain))
            val constant = u32(plain, 0)
            val shuffled = plain.copyOf()
            order(constant).forEachIndexed { k, part -> plain.copyInto(shuffled, 8 + 56 * k, 8 + 56 * part, 8 + 56 * (part + 1)) }
            crypt(shuffled, 8, SIZE - 8, constant).copyInto(shuffled, 8)
            return shuffled
        }

        /** [len] bytes from [off] through the games' cipher, started at [seed] (the same both ways). */
        internal fun crypt(b: ByteArray, off: Int, len: Int, seed: Long): ByteArray {
            val out = ByteArray(len)
            var s = seed
            for (i in 0 until len step 2) {
                s = (s * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL
                putU16(out, i, u16(b, off + i) xor (s shr 16).toInt())
            }
            return out
        }

        /** An empty place as the games leave one a Pokémon was taken out of: nothing, enciphered from 0. */
        fun emptyRecord(): ByteArray = build(ByteArray(SIZE))

        private const val MALE_SIGN = 0xE08E
        private const val FEMALE_SIGN = 0xE08F

        /** Up to [n] characters of UTF-16 from [off], to the 0 that ends them. The games print ♂ / ♀ with signs of their own. */
        internal fun text(b: ByteArray, off: Int, n: Int): String = buildString {
            for (i in 0 until n) {
                val ch = u16(b, off + i * 2)
                if (ch == 0) break
                append(when (ch) { MALE_SIGN -> '♂'; FEMALE_SIGN -> '♀'; else -> ch.toChar() })
            }
        }

        /** [s] as a Pokémon's name at [off]: twelve characters at most, zeroes after. */
        internal fun putText(b: ByteArray, off: Int, s: String, chars: Int = NAME_MAX + 1) {
            require(s.length < chars) { "too long" }
            for (i in 0 until chars) {
                putU16(b, off + i * 2, when (val ch = s.getOrNull(i)) { null -> 0; '♂' -> MALE_SIGN; '♀' -> FEMALE_SIGN; '\'' -> 0x2019; else -> ch.code })
            }
        }

        private fun Gen3Gender.ordinalInRecord() = when (this) { Gen3Gender.MALE -> 0; Gen3Gender.FEMALE -> 1; Gen3Gender.GENDERLESS -> 2 }
    }
}

/** A species' (or a form's) personal record, as the cart has it. [abilities]: its two and the hidden one. */
class Gen6Personal(
    val stats: IntArray, val genderRatio: Int, val growth: Int, val abilities: IntArray,
    /** Its other forms' records: the first one's number (0 = they share this one) and how many forms it has. */
    val formRecords: Int, val formCount: Int,
    /** A bit a machine. */
    val machines: ByteArray,
    /** The friendship it starts with. */
    val friendship: Int = 70,
)

/**
 * A 3DS game's data the editor needs, read from the player's own cart by its host: names, personal records, level-up moves,
 * evolutions, each move's PP, the machines' moves and each item's bag pocket.
 */
class Gen6GameData(
    val layout: Gen6Layout,
    private val species: List<String>,
    private val moveNames: List<String>,
    private val items: List<String>,
    private val abilityNames: List<String>,
    private val personal: List<Gen6Personal>,
    /** By personal record, as (level, move). */
    private val levelUp: List<List<Pair<Int, Int>>> = emptyList(),
    /** By personal record. */
    private val evolutions: List<List<Evolution>> = emptyList(),
    private val movePp: IntArray = IntArray(0),
    /** The machines' moves in the order of the personal records' bits, and each one's item. */
    private val machineMoves: List<Int> = emptyList(),
    private val machineItems: List<Int> = emptyList(),
    /** Each item's pocket in the cart's own numbers, -1 = none. */
    private val itemPockets: IntArray = IntArray(0),
    /** The species whose forms the Pokédex keeps, in the cart's order, each with how many: their bits follow one another. */
    formRows: List<Pair<Int, Int>> = emptyList(),
    /** A ROM hack's save trades only with saves of the same hack. */
    val family: String = RETAIL,
) : SaveGameData {
    /** [form]: the form it takes, -1 = the one it has. */
    class Evolution(val method: Int, val argument: Int, val species: Int, val form: Int = -1)

    override val traits: SaveTraits get() = TRAITS

    private val dexForms: Map<Int, IntRange> = buildMap {
        var at = 0
        for ((species, count) in formRows) { put(species, at until at + count); at += count }
    }
    /** The bits of [species]' forms in a form row of the Pokédex, or null: it keeps none for it. */
    fun dexForms(species: Int): IntRange? = dexForms[species]

    private fun recordOf(species: Int, form: Int): Int {
        val base = personal.getOrNull(species) ?: return species
        return if (form in 1 until base.formCount && base.formRecords != 0) base.formRecords + form - 1 else species
    }
    private fun p(species: Int, form: Int = 0): Gen6Personal? = personal.getOrNull(recordOf(species, form))

    override fun speciesName(species: Int): String? = this.species.getOrNull(species)?.takeIf { species in 1..layout.lastSpecies && it.isNotBlank() }
    override fun moveName(move: Int): String? = moveNames.getOrNull(move)?.takeIf { move > 0 && it.isNotBlank() }
    override fun itemName(item: Int): String? = items.getOrNull(item)?.takeIf { item > 0 && it.isNotBlank() && it != "???" }
    override fun abilityName(ability: Int): String = abilityNames.getOrNull(ability).orEmpty()
    override fun nationalDex(species: Int): Int? = species.takeIf { it in 1..layout.lastSpecies }
    override fun abilities(species: Int): List<Int> = abilities(species, 0)
    override fun abilities(mon: SaveMon): List<Int> = abilities(mon.species, (mon as? Gen6BoxMon)?.form ?: 0)
    /** A form's own abilities (an Alolan one's). */
    fun abilities(species: Int, form: Int): List<Int> =
        p(species, form)?.abilities?.take(2)?.filter { it != 0 }?.distinct().orEmpty().ifEmpty { listOf(0) }
    fun firstFriendship(species: Int, form: Int): Int = p(species, form)?.friendship ?: 70
    fun hiddenAbility(species: Int, form: Int): Int = p(species, form)?.abilities?.getOrNull(2) ?: 0
    override fun genderRatio(species: Int): Int = p(species)?.genderRatio ?: 127
    override fun baseStats(species: Int): IntArray = p(species)?.stats ?: IntArray(6)

    override fun stats(mon: SaveMon, level: Int): IntArray {
        val m = mon as? Gen6BoxMon ?: return super.stats(mon, level)
        // Hyper Training counts a stat's IV as 31 and leaves the IV as it is. Its bits end with Speed, the stats' order has it fourth.
        val trained = intArrayOf(0, 1, 2, 5, 3, 4)
        val ivs = IntArray(6) { if ((m.hyperTrained shr trained[it]) and 1 == 1) 31 else m.ivs[it] }
        val id = recordOf(m.species, m.form)
        return if (m.species == shedinja) stats(m.species, level, ivs, m.evs, m.nature) else statsOf(personal.getOrNull(id)?.stats ?: IntArray(6), level, ivs, m.evs, m.nature)
    }

    private fun statsOf(base: IntArray, level: Int, ivs: IntArray, evs: IntArray, nature: Int): IntArray = IntArray(6) { i ->
        val n = (2 * base[i] + ivs[i] + evs[i] / 4) * level / 100
        when {
            i == 0 -> n + level + 10
            nature / 5 == nature % 5 -> n + 5
            i - 1 == nature / 5 -> (n + 5) * 110 / 100
            i - 1 == nature % 5 -> (n + 5) * 90 / 100
            else -> n + 5
        }
    }

    private fun curve(species: Int): IntArray = gen3ExperienceTables.getOrNull(p(species)?.growth ?: 0) ?: gen3ExperienceTables[0]
    override fun expForLevel(species: Int, level: Int): Long = curve(species)[level.coerceIn(1, 100)].toLong()
    internal fun levelFor(mon: Gen6BoxMon): Int = levelFor(mon.species, mon.exp)
    override fun basePp(move: Int): Int = movePp.getOrElse(move) { 0 }
    /** No mail on the 3DS. */
    override fun isMail(item: Int): Boolean = false
    override val unown: Int get() = 201
    override val abilityFromPersonality: Boolean get() = false
    override val wurmpleLine: IntRange get() = 265..269
    override val shedinja: Int get() = 292

    fun hasItem(item: Int): Boolean = item == 0 || itemName(item) != null && (itemPockets.isEmpty() || itemPockets.getOrElse(item) { -1 } >= 0)
    fun pocketOf(item: Int): Int? = itemPockets.getOrNull(item)?.takeIf { it >= 0 && itemName(item) != null }
    val itemCount: Int get() = items.size
    fun tmMove(item: Int): Int? = machineItems.indexOf(item).takeIf { it >= 0 }?.let { machineMoves.getOrNull(it) }

    /** Whether this game has [species] in [form]. */
    fun hasForm(species: Int, form: Int): Boolean = form == 0 || form < (personal.getOrNull(species)?.formCount ?: 1)

    /** What a trade turns [mon] into ([partner]: the species it's traded for); an Everstone stops it. */
    fun tradeEvolution(mon: Gen6BoxMon, partner: Int? = null): Pair<TradeEvolution, Int>? {
        if (mon.heldItem == EVERSTONE) return null
        for (e in evolutions.getOrNull(recordOf(mon.species, mon.form)).orEmpty()) {
            val form = if (e.form >= 0) e.form else mon.form
            when {
                e.method == 5 -> return TradeEvolution(mon.species, 0, e.species) to form
                e.method == 6 && e.argument == mon.heldItem -> return TradeEvolution(mon.species, e.argument, e.species) to form
                e.method == 7 && partner != null && e.argument == partner -> return TradeEvolution(mon.species, 0, e.species) to form
            }
        }
        return null
    }

    val hasLearnsets: Boolean get() = levelUp.isNotEmpty()

    /** Each record's pre-evolution's record. */
    private val before: IntArray by lazy {
        IntArray(personal.size).also { pre ->
            for (from in evolutions.indices) for (e in evolutions[from]) {
                if (from == 0 || e.species !in 1..layout.lastSpecies) continue
                val to = recordOf(e.species, e.form.coerceAtLeast(0))
                if (to in pre.indices && pre[to] == 0) pre[to] = from
            }
        }
    }

    /** What [species] in [form] (or what it evolved from) could know at [level]: level-up moves to then, and its machines'. */
    fun learnable(species: Int, form: Int, level: Int): Set<Int> {
        if (species == SMEARGLE) return movePp.indices.filter { it != 0 && it != STRUGGLE && movePp[it] > 0 }.toSet()
        val out = HashSet<Int>()
        var r = recordOf(species, form)
        repeat(4) {
            if (r == 0) return out
            levelUp.getOrNull(r)?.forEach { (lv, m) -> if (lv <= level && m > 0) out += m }
            personal.getOrNull(r)?.machines?.let { bits ->
                machineMoves.forEachIndexed { i, m -> if (bits.getOrElse(i / 8) { 0 }.toInt() shr (i % 8) and 1 == 1) out += m }
            }
            r = before.getOrElse(r) { 0 }
        }
        return out
    }

    companion object {
        private const val SMEARGLE = 235
        private const val EVERSTONE = 229
        private const val STRUGGLE = 165
        /** The one 3DS cap that differs: 252 effort values in a stat. One save, no older copy in the file. */
        private val TRAITS = SaveTraits(evMax = Gen6BoxMon.EV_MAX, fallbackSave = false)
    }
}

/** A 3DS save's trainer, party and PC, read from [data], the whole file. */
class Gen6SaveData(override val game: Gen6GameData, private val data: ByteArray) : MonSave {
    private val l: Gen6Layout get() = game.layout
    override val trainerName: String get() = Gen6BoxMon.text(data, l.trainer + l.nameAt, 13)
    override val trainerId: Int get() = u16(data, l.trainer)
    override val secretId: Int get() = u16(data, l.trainer + 2)
    override val trainerIdText: String get() = if (l.gen7) Gen8BoxMon.longId(trainerId, secretId) else super.trainerIdText
    /** The game it was played in (24 X ... 33 Ultra Moon). */
    val version: Int get() = data[l.trainer + 4].toInt() and 0xFF
    val female: Boolean get() = data[l.trainer + 5].toInt() and 1 == 1
    /** The console's region and country (Gen 6), as a Pokémon's places are. */
    val region: Int get() = data[l.trainer + 0x26].toInt() and 0xFF
    val country: Int get() = data[l.trainer + 0x27].toInt() and 0xFF
    val language: Int get() = data[l.trainer + l.languageAt].toInt() and 0xFF
    override val partyCount: Int get() = (data[l.party + 6 * Gen6BoxMon.PARTY_SIZE].toInt() and 0xFF).coerceIn(0, 6)
    override val partyMons: List<PartyEntry> get() = (0 until partyCount).map { i ->
        val mon = Gen6BoxMon.read(data, partyOff(i), game)
        val ext = partyStats(i)
        // The game's stat order after HP: Attack, Defense, Speed, Sp. Atk, Sp. Def.
        PartyEntry(mon, ext[4].toInt() and 0xFF, u16(ext, 8), IntArray(6) { u16(ext, 0x0A + it * 2) })
    }
    override val boxCount: Int get() = l.boxCount
    override val currentBox: Int get() = (data[l.boxNames + l.currentBoxAt].toInt() and 0xFF).coerceIn(0, l.boxCount - 1)
    override fun boxName(box: Int): String = Gen6BoxMon.text(data, l.boxNames + Gen6Layout.BOX_NAME_BYTES * box, Gen6Layout.BOX_NAME_BYTES / 2)
    override fun boxMons(box: Int): List<SaveMon> = (0 until Gen6Layout.BOX_SLOTS).map { mon(BoxSlot(box, it)) }
    fun mon(at: BoxSlot): Gen6BoxMon = Gen6BoxMon.read(data, recordOff(at), game)
    override fun mon(at: MonRef): Pair<Gen6BoxMon, Int>? = when (at) {
        is MonRef.Party -> partyMons.getOrNull(at.index)?.let { (it.mon as Gen6BoxMon) to it.level }
        is MonRef.Pc -> mon(at.at).takeIf { !it.isEmpty }?.let { it to it.level }
    }

    internal fun partyOff(i: Int): Int = l.party + i * Gen6BoxMon.PARTY_SIZE
    internal fun recordOff(at: BoxSlot): Int {
        require(at.box in 0 until l.boxCount && at.slot in 0 until Gen6Layout.BOX_SLOTS) { "no box slot $at" }
        return l.boxes + (at.box * Gen6Layout.BOX_SLOTS + at.slot) * Gen6BoxMon.SIZE
    }
    /** Party Pokémon [i]'s own 0x1C bytes: status, level, HP and stats. */
    internal fun partyStats(i: Int): ByteArray =
        Gen6BoxMon.crypt(data, partyOff(i) + Gen6BoxMon.SIZE, Gen6BoxMon.PARTY_SIZE - Gen6BoxMon.SIZE, u32(data, partyOff(i)))

    val money: Long get() = u32(data, l.money)
    /** The badges won of eight, or null in Alola. */
    val badges: Pair<Int, Int>? get() = if (l.badgesAt < 0) null else (data[l.badgesAt].toInt() and 0xFF).countOneBits() to 8
    val playTime: String get() = "${u16(data, l.playTime)}:${(data[l.playTime + 2].toInt() and 0xFF).toString().padStart(2, '0')}"
    fun caughtInDex(species: Int): Boolean = species in 1..l.lastSpecies && bit(l.dex + l.dexOwned, species - 1)
    private fun bit(off: Int, i: Int) = (data[off + i / 8].toInt() shr (i % 8)) and 1 == 1

    /** Why this doesn't read as the cart's save, or null. */
    fun mismatch(): String? {
        if ((data[l.party + 6 * Gen6BoxMon.PARTY_SIZE].toInt() and 0xFF) > 6) return "party count"
        partyMons.forEachIndexed { i, p ->
            if (p.mon.isBadEgg) return "party Pokémon ${i + 1} doesn't decode"
            if (p.mon.species !in 1..l.lastSpecies) return "party Pokémon ${i + 1} has species ${p.mon.species}"
            if (!p.mon.isEgg && p.level !in 1..100) return "party Pokémon ${i + 1} is level ${p.level}"
        }
        var used = 0
        var bad = 0
        for (b in 0 until boxCount) for (m in boxMons(b)) if (!m.isEmpty) { used++; if (m.isBadEgg || m.species !in 1..l.lastSpecies) bad++ }
        return if (used >= 4 && bad * 2 > used) "$bad of $used PC records don't decode" else null
    }
}
