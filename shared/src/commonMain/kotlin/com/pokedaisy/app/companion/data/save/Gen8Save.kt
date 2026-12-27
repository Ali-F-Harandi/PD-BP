package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.gen3ExperienceTables
import com.pokedaisy.app.companion.data.genderRatiosEmeraldEx
import com.pokedaisy.app.companion.data.growthRatesEmeraldEx
import com.pokedaisy.app.companion.i18n.tr
import okio.ByteString.Companion.toByteString

/**
 * A Brilliant Diamond / Shining Pearl save (SaveData.bin), only ever read: the app has neither game, so the file is one the
 * player picked and nothing is written back to it. One layout for both games and every update; an update only makes the file
 * longer. The places are the format's as the community documents it, not yet held against a real save.
 */
class Gen8SaveFile private constructor(val bytes: ByteArray, /** The game's update, "1.0" to "1.3". */ val update: String) {

    /** Whether the MD5 the game keeps of the whole file is right; the game calls one where it isn't damaged. */
    val intact: Boolean by lazy {
        val zeroed = bytes.copyOf()
        zeroed.fill(0, HASH, HASH + 16)
        zeroed.toByteString().md5() == bytes.toByteString(HASH, 16)
    }

    sealed class Parsed {
        class Ok(val save: Gen8SaveFile) : Parsed()
        class Failed(val reason: String) : Parsed()
    }

    companion object {
        /** Each update's file size and the number it starts with. */
        private val UPDATES = listOf(
            Triple(0xE9828, 0x25, "1.0"), Triple(0xEDC20, 0x2C, "1.1"), Triple(0xEED8C, 0x32, "1.2"), Triple(0xEF0A4, 0x34, "1.3"),
        )
        /** Longer than any of them: a picked file is read no further. */
        const val MAX_BYTES = 0xEF0A5
        /** What the games name the file. */
        const val FILE_NAME = "SaveData.bin"
        internal const val HASH = 0xE9818

        fun isSize(size: Long): Boolean = UPDATES.any { it.first.toLong() == size }

        fun parse(bytes: ByteArray): Parsed {
            val update = UPDATES.firstOrNull { it.first == bytes.size && it.second.toLong() == u32(bytes, 0) }?.third
                ?: return Parsed.Failed(tr("This isn't a Brilliant Diamond or Shining Pearl save. The file is named {0}", FILE_NAME))
            val save = Gen8SaveFile(bytes, update)
            return if (Gen8SaveData(bytes).readable()) Parsed.Ok(save) else Parsed.Failed(tr("The save doesn't read as Brilliant Diamond's or Shining Pearl's"))
        }
    }
}

/**
 * One Pokémon as Brilliant Diamond and Shining Pearl keep it, 0x158 bytes in the party and in a box alike: Gen 6's cipher and
 * order ([Gen6BoxMon]) over four parts of 80 bytes, then its level and stats.
 */
class Gen8BoxMon private constructor(private val plain: ByteArray, private val blank: Boolean, private val checksumOk: Boolean) : SaveMon {
    private fun u8(o: Int) = plain[o].toInt() and 0xFF

    override val game: SaveGameData get() = Gen8GameData
    override val isEmpty: Boolean get() = blank || checksumOk && species == 0
    override val isBadEgg: Boolean get() = !blank && (!checksumOk || u16(plain, 4) != 0)
    override val species: Int get() = u16(plain, 0x08)
    override val heldItem: Int get() = u16(plain, 0x0A)
    override val otTid: Int get() = u16(plain, 0x0C)
    override val otSid: Int get() = u16(plain, 0x0E)
    override val otIdText: String get() = if (shortId(version)) super.otIdText else longId(otTid, otSid)
    override val exp: Long get() = u32(plain, 0x10)
    override val ability: Int get() = u16(plain, 0x14)
    override val abilityNum: Int get() = if (u8(0x16) and 7 == 2) 1 else 0
    override val personality: Long get() = u32(plain, 0x1C)
    override val nature: Int get() = u8(0x20)
    override val statNature: Int get() = u8(0x21)
    override val gender: Gen3Gender get() = when ((u8(0x22) shr 2) and 3) {
        0 -> Gen3Gender.MALE; 1 -> Gen3Gender.FEMALE; else -> Gen3Gender.GENDERLESS
    }
    override val form: Int get() = u8(0x24)
    override val evs: IntArray get() = IntArray(6) { u8(0x26 + it) }
    override val pokerus: Int get() = u8(0x32)
    override val nickname: String? get() = Gen6BoxMon.text(plain, 0x58, 13).ifEmpty { null }
    override val moves: IntArray get() = IntArray(4) { u16(plain, 0x72 + it * 2) }
    override val pp: IntArray get() = IntArray(4) { u8(0x7A + it) }
    override val ppBonuses: Int get() = (0 until 4).sumOf { (u8(0x7E + it) and 3) shl (it * 2) }
    private val ivWord: Long get() = u32(plain, 0x8C)
    override val ivs: IntArray get() = IntArray(6) { ((ivWord shr (it * 5)) and 0x1F).toInt() }
    override val isEgg: Boolean get() = (ivWord shr 30) and 1L == 1L
    /** The friendship of the trainer it's with. */
    override val friendship: Int get() = u8(if (u8(0xC4) == 1) 0xC8 else 0x112)
    val version: Int get() = u8(0xDE)
    override val otName: String get() = Gen6BoxMon.text(plain, 0xF8, 13)
    /** 0 = hatched, as for the other games: the record says 1 and where its egg came from. */
    override val metLevel: Int get() = if (u16(plain, 0x120).let { it != 0 && it != NOWHERE }) 0 else u8(0x125) and 0x7F
    override val isShiny: Boolean get() = Gen6BoxMon.shiny(personality, u32(plain, 0x0C))
    override val level: Int get() = game.levelFor(species, exp)
    override val metGameLabel: String get() = when (version) {
        34 -> "GO"; 42 -> "LET'S GO PIKACHU"; 43 -> "LET'S GO EEVEE"; 44 -> "SWORD"; 45 -> "SHIELD"; 47 -> "LEGENDS ARCEUS"
        48 -> "BRILLIANT DIAMOND"; 49 -> "SHINING PEARL"; 50 -> "SCARLET"; 51 -> "VIOLET"
        else -> Gen6BoxMon.gameLabel(version)
    }

    /** The level and stats the game wrote after the record, in [stats]' order; null when it left them out. */
    val storedLevel: Int get() = u8(0x148)
    val storedStats: IntArray? get() = IntArray(6) { u16(plain, 0x14A + it * 2) }.takeIf { it[0] > 0 }
    val hp: Int get() = u16(plain, 0x8A)

    companion object {
        const val STORED = 0x148
        const val SIZE = 0x158
        private const val PART = 0x50
        /** "No place": 0 is one here. */
        private const val NOWHERE = 0xFFFF
        /** The games before Sun and Moon (and the 3DS's Game Boy ones) print an ID of five digits, the later ones six. */
        internal fun shortId(version: Int): Boolean = version in 1..29 || version in 35..41
        internal fun longId(tid: Int, sid: Int): String = (((sid.toLong() shl 16) or tid.toLong()) % 1_000_000).toString().padStart(6, '0')

        fun read(b: ByteArray, off: Int): Gen8BoxMon {
            val raw = b.copyOfRange(off, off + SIZE)
            if (raw.all { it == 0.toByte() }) return Gen8BoxMon(raw, blank = true, checksumOk = false)
            val constant = u32(raw, 0)
            val plain = raw.copyOf()
            val parts = Gen6BoxMon.crypt(raw, 8, STORED - 8, constant)
            Gen6BoxMon.order(constant).forEachIndexed { k, part -> parts.copyInto(plain, 8 + PART * part, PART * k, PART * (k + 1)) }
            Gen6BoxMon.crypt(raw, STORED, SIZE - STORED, constant).copyInto(plain, STORED)
            var sum = 0
            for (i in 8 until STORED step 2) sum += u16(plain, i)
            return Gen8BoxMon(plain, blank = false, checksumOk = sum and 0xFFFF == u16(plain, 6))
        }
    }
}

/**
 * What the app knows of the two games without having either: English names ([Gen8Names]), growth and genders, which no game
 * changed. Not the base stats, the moves' PP or the species' abilities, so those read as 0 or none.
 */
object Gen8GameData : SaveGameData {
    const val LAST_SPECIES = 493
    override val traits = SaveTraits(evMax = Gen6BoxMon.EV_MAX, fallbackSave = false)
    override fun speciesName(species: Int): String? = Gen8Names.species(species)
    override fun moveName(move: Int): String? = Gen8Names.move(move)
    override fun itemName(item: Int): String? = Gen8Names.item(item)
    override fun abilityName(ability: Int): String = Gen8Names.ability(ability) ?: "#$ability"
    override fun nationalDex(species: Int): Int? = species.takeIf { it in 1..LAST_SPECIES }
    override fun abilities(species: Int): List<Int> = emptyList()
    override fun genderRatio(species: Int): Int = if (species in 1..LAST_SPECIES) genderRatiosEmeraldEx[species] else 127
    override fun baseStats(species: Int): IntArray = IntArray(6)
    override fun stats(mon: SaveMon, level: Int): IntArray = (mon as? Gen8BoxMon)?.storedStats ?: IntArray(6)
    override fun expForLevel(species: Int, level: Int): Long =
        gen3ExperienceTables[if (species in 1..LAST_SPECIES) growthRatesEmeraldEx[species] else 0][level.coerceIn(1, 100)].toLong()
    override fun basePp(move: Int): Int = 0
    override fun isMail(item: Int): Boolean = false
    override val unown: Int get() = 201
    override val abilityFromPersonality: Boolean get() = false
    override val wurmpleLine: IntRange get() = 265..269
    override val shedinja: Int get() = 292
}

/** The trainer, party and boxes in [data], the whole file. */
class Gen8SaveData(private val data: ByteArray) : MonSave {
    override val game: Gen8GameData get() = Gen8GameData
    override val trainerName: String get() = Gen6BoxMon.text(data, TRAINER, 13)
    override val trainerId: Int get() = u16(data, TRAINER + 0x1C)
    override val secretId: Int get() = u16(data, TRAINER + 0x1E)
    override val trainerIdText: String get() = Gen8BoxMon.longId(trainerId, secretId)
    val money: Long get() = u32(data, TRAINER + 0x20)
    val badges: Int get() = u8(TRAINER + 0x29).coerceAtMost(8)
    val shiningPearl: Boolean get() = u8(TRAINER + 0x2B) == 1
    val playTime: String get() = "${u16(data, PLAY_TIME)}:${u8(PLAY_TIME + 2).toString().padStart(2, '0')}"

    override val partyCount: Int get() = u8(PARTY + 6 * Gen8BoxMon.SIZE).coerceAtMost(6)
    override val partyMons: List<PartyEntry> get() = (0 until partyCount).map { i ->
        val mon = Gen8BoxMon.read(data, PARTY + i * Gen8BoxMon.SIZE)
        PartyEntry(mon, mon.storedLevel.takeIf { it in 1..100 } ?: mon.level, mon.hp, mon.storedStats ?: IntArray(6))
    }
    override val boxCount: Int get() = 40
    override val currentBox: Int get() = u8(BOX_LAYOUT + 0x61E).coerceAtMost(boxCount - 1)
    override fun boxName(box: Int): String = Gen6BoxMon.text(data, BOX_LAYOUT + BOX_NAME_BYTES * box, BOX_NAME_BYTES / 2)
    override fun boxMons(box: Int): List<SaveMon> = (0 until 30).map { read(BoxSlot(box, it)) }
    override fun mon(at: MonRef): Pair<SaveMon, Int>? = when (at) {
        is MonRef.Party -> partyMons.getOrNull(at.index)?.let { it.mon to it.level }
        is MonRef.Pc -> read(at.at).takeIf { !it.isEmpty }?.let { it to it.level }
    }

    private fun read(at: BoxSlot): Gen8BoxMon {
        require(at.box in 0 until boxCount && at.slot in 0 until 30) { "no box slot $at" }
        return Gen8BoxMon.read(data, BOXES + (at.box * 30 + at.slot) * Gen8BoxMon.SIZE)
    }

    private fun u8(o: Int) = data[o].toInt() and 0xFF

    /** Each species' word: 2 seen, 3 caught. */
    private fun dexCount(least: Long): Int = (0 until Gen8GameData.LAST_SPECIES).count { u32(data, DEX + it * 4) in least..3L }
    val dex: DexSummary get() = DexSummary(null, 0, 0, dexCount(2), dexCount(3), national = u32(data, DEX + 0x30B4) == 1L)

    /** The bag: 16 bytes an item at its number, how many first; one never had has no place in the sort order. */
    val pockets: List<SavePocket> get() = Gen8Names.pockets.map { (kind, items) ->
        val stacks = items.mapNotNull { id ->
            val at = ITEMS + id * 16
            val n = u32(data, at)
            if (n in 1L..999L && u16(data, at + 12) != 0) Pair(ItemStack(id, n.toInt()), u16(data, at + 12)) else null
        }.sortedBy { it.second }.map { it.first }
        SavePocket(kind, stacks.size, stacks)
    }

    /** Whether the party and most of what's in the boxes decode. */
    internal fun readable(): Boolean {
        if (u8(PARTY + 6 * Gen8BoxMon.SIZE) > 6) return false
        fun good(m: SaveMon) = !m.isBadEgg && m.species in 1..Gen8GameData.LAST_SPECIES
        if (partyMons.any { !good(it.mon) }) return false
        val used = (0 until boxCount).flatMap(::boxMons).filter { !it.isEmpty }
        return used.count { !good(it) } * 2 <= used.size
    }

    companion object {
        private const val ITEMS = 0x563C
        private const val PARTY = 0x14098
        private const val BOX_LAYOUT = 0x148AA
        private const val BOX_NAME_BYTES = 0x22
        private const val BOXES = 0x14EF4
        private const val TRAINER = 0x79BB4
        private const val PLAY_TIME = 0x79C04
        private const val DEX = 0x7A328
    }
}

/** The save tools' screens on a [Gen8SaveFile]: everything is shown and every change refused ([readOnly]). */
class Gen8SaveViewer(val file: Gen8SaveFile) : MonSaveEditor, TrainerBagEditor {
    private fun no(): Nothing = throw SaveEditRefused(tr("This game's save can only be looked at"))

    override val readOnly: Boolean get() = true
    override val data = Gen8SaveData(file.bytes)
    val gameName: String get() = if (data.shiningPearl) "Shining Pearl" else "Brilliant Diamond"
    override val changed: Boolean get() = false
    override fun fresh() = Gen8SaveViewer(file)
    override fun build(): ByteArray = no()
    override fun snapshot() = EditorSnapshot(emptyList())
    override fun restore(snapshot: EditorSnapshot) {}
    override fun monAt(at: MonRef): SaveMon? = data.mon(at)?.first
    override fun isOwn(mon: SaveMon): Boolean =
        mon.otTid == data.trainerId && mon.otSid == data.secretId && mon.otName == data.trainerName
    override fun levelAsRead(at: MonRef): Int = data.mon(at)?.second ?: 0
    override fun learnable(at: MonRef): Set<Int> = emptySet()
    override fun holdable(): List<Int> = emptyList()

    override val canWriteNames: Boolean get() = false
    override val canEditItems: Boolean get() = false
    override fun nicknameMax(at: MonRef): Int = Gen6BoxMon.NAME_MAX
    override val boxNameMax: Int get() = 16
    override fun canWrite(text: String): Boolean = false
    override fun move(from: MonRef, to: MonRef) = no()
    override fun release(at: BoxSlot) = no()
    override fun sortBox(box: Int, by: BoxSort, name: (SaveMon) -> String) = no()
    override fun renameBox(box: Int, name: String) = no()
    override fun setNickname(at: MonRef, name: String) = no()
    override fun setLevel(at: MonRef, level: Int) = no()
    override fun setIvs(at: MonRef, ivs: IntArray) = no()
    override fun setEvs(at: MonRef, evs: IntArray) = no()
    override fun setFriendship(at: MonRef, value: Int) = no()
    override fun reroll(at: MonRef, nature: Int?, shiny: Boolean?, gender: Gen3Gender?, abilityNum: Int?) = no()
    override fun setMoves(at: MonRef, moves: List<Int>) = no()
    override fun setHeldItem(at: MonRef, item: Int) = no()

    override val money: Long get() = data.money
    override val maxMoney: Long get() = 999_999
    override val playTime: String get() = data.playTime
    override val badges: Pair<Int, Int> get() = data.badges to 8
    /** Read once: the file never changes. */
    override val pockets: List<SavePocket> by lazy { data.pockets }
    override val dex: DexSummary by lazy { data.dex }
    override fun stackMax(kind: PocketKind, item: Int): Int = 999
    override fun fixedStack(kind: PocketKind, item: Int): Boolean = true
    override fun addable(kind: PocketKind): List<Int> = emptyList()
    override fun tmMove(item: Int): Int? = null
    override fun setMoney(amount: Long) = no()
    override fun setQuantity(kind: PocketKind, index: Int, quantity: Int) = no()
    override fun addItem(kind: PocketKind, item: Int, quantity: Int) = no()
    override fun registerOwned() = no()
    override fun markAllDex(caught: Boolean) = no()
}
