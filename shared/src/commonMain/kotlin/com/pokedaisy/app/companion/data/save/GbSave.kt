package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.Gen1Charset
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * [PD-BP] The GB games' saves in the SAVE EDITOR: Red / Blue / Yellow and Gold / Silver / Crystal, the
 * English carts (a GB game keeps one plain 32 KB save; mGBA dumps it whole). Everything a generation's
 * save holds is read and edited in place: its Pokémon ([GbMon]), the party and the boxes ([GbList]s in
 * a [GbSaveFile]), the editor over them ([GbSaveEditor]) and the games' own numbers ([GbGameData] -
 * pret's tables in [GbData]). Neither generation trades here (they don't appear among TRADE's games),
 * and the bag page stays away (TrainerBagEditor isn't implemented: the editor shows its POKéMON page
 * alone, the DS games' way). A save whose own checksum doesn't check out refuses to open, exactly as
 * the game would refuse to load it: no edit can make a save less readable than it was.
 *
 * The formats are pret's (pokered / pokecrystal sram.asm) as PKHeX reads and writes them (SAV1 / SAV2):
 *  - Gen 1: the party at 0x2F2C, the open box's own copy at 0x30C0 (the freshest one: a box's bank slot
 *    is written only once it was closed), the twelve boxes 0x462 apart over banks 2-3, and one 8-bit
 *    checksum at 0x3523 (the sum of 0x2598..0x3522 with its bits inverted).
 *  - Gen 2: the main block at 0x2009 (its TID first, its name right after) with its 16-bit sum at two
 *    places, a scattered mirror keeping the second copy, and the fourteen boxes 1104 apart over banks
 *    2-3. Crystal's and Gold / Silver's own party, box and checksum offsets (PKHeX's SAV2Offsets).
 */

/** Which of the six English retail games a ROM is, by its header title. */
enum class GbGame(val gen: Int, val label: String) {
    RED_BLUE(1, "RED/BLUE"), YELLOW(1, "YELLOW"),
    GOLD_SILVER(2, "GOLD/SILVER"), CRYSTAL(2, "CRYSTAL");

    val isGen1 get() = gen == 1
}

/** [title] (the ROM header's, [com.pokedaisy.app.companion.data.RomIdentityReader.gameBoyTitle]) to its game. */
fun gbGameForTitle(title: String?): GbGame? = when {
    title == "POKEMON RED" || title == "POKEMON BLUE" -> GbGame.RED_BLUE
    title == "POKEMON YELLOW" -> GbGame.YELLOW
    title == null -> null
    title.startsWith("POKEMON GOLD") || title.startsWith("POKEMON SILVER") -> GbGame.GOLD_SILVER
    title.startsWith("PM_CRYSTAL") -> GbGame.CRYSTAL
    else -> null
}

/** One game's save offsets (PKHeX's SAV1Offsets.INT / SAV2Offsets.INT; Crystal's own next to GS's). */
class GbFormat(val game: GbGame) {
    val isGen1 = game.isGen1

    // Gen 1
    val trainerName = 0x2598
    val trainerId = 0x2605
    val currentBoxIndex = 0x284C
    val party = 0x2F2C
    val currentBox = 0x30C0
    val checksum = 0x3523

    // Gen 2: the trainer block opens with the TID, the name right after (PKHeX's SAV2 TID16 / OT).
    val gTrainerName = 0x2009 + 2
    val gTrainerId = 0x2009
    val gCurrentBoxIndex = if (game == GbGame.CRYSTAL) 0x2700 else 0x2724
    val gBoxNames = if (game == GbGame.CRYSTAL) 0x2703 else 0x2727
    val gBoxNameLength = 9
    val gParty = if (game == GbGame.CRYSTAL) 0x2865 else 0x288A
    val gCurrentBox = if (game == GbGame.CRYSTAL) 0x2D10 else 0x2D6C
    val gChecksumEnd = if (game == GbGame.CRYSTAL) 0x2B82 else 0x2D68
    val gChecksum = if (game == GbGame.CRYSTAL) 0x2D0D else 0x2D69
    val gChecksum2 = if (game == GbGame.CRYSTAL) 0x1F0D else 0x7E6D

    val boxes = if (isGen1) 12 else 14
    val slots = 20
    val partySlots = 6
    val nameLength = 11
    /** A box mon's bytes; a party mon's carry the level and its stats after them. */
    val bodySize = if (isGen1) 33 else 32
    val partyBodySize = if (isGen1) 44 else 48

    /** A list's bytes: the count, the species markers, the mons, then the OT names and the nicknames. */
    fun listSize(party: Boolean) = 1 + (if (party) partySlots + 1 else slots + 1) +
        (if (party) partySlots * partyBodySize else slots * bodySize) +
        (if (party) partySlots else slots) * nameLength * 2

    /** A box block's own length on the cart (Gen 2 pads each with 2 more bytes). */
    val boxBlockSize get() = listSize(false)
    val boxStride get() = if (isGen1) 0x462 else 1104

    /** Box [i]'s place in the file: bank 2 (its first half) and bank 3. */
    fun boxOffset(i: Int) = if (i < boxes / 2) 0x4000 + i * boxStride else 0x6000 + (i - boxes / 2) * boxStride

    val speciesCount get() = if (isGen1) 151 else 251
    val moveCount get() = if (isGen1) 165 else 251
}

/**
 * The whole 32 KB save: [bytes] with its checksum verified, the party and every box read into one
 * [GbList] each (Gen 1's open box from its own copy at 0x30C0, where the freshest one sits).
 */
class GbSaveFile(private val game: GbGame, val bytes: ByteArray) {
    val f = GbFormat(game)
    val party = GbList(bytes, if (f.isGen1) f.party else f.gParty, f.partySlots, true, f)
    val boxes: List<GbList>
    val trainerName: String
    val trainerId: Int

    init {
        require(bytes.size == 0x8000) { "bad size" }
        if (!checksumOk()) throw IllegalArgumentException("checksum")
        trainerName = GbText.decode(bytes, if (f.isGen1) f.trainerName else f.gTrainerName, f.nameLength)
        trainerId = u16be(bytes, if (f.isGen1) f.trainerId else f.gTrainerId)
        val cur = bytes[if (f.isGen1) f.currentBoxIndex else f.gCurrentBoxIndex].toInt() and 0x7F
        boxes = (0 until f.boxes).map { i ->
            if (f.isGen1 && i == cur) GbList(bytes, f.currentBox, f.slots, false, f)
            else GbList(bytes, f.boxOffset(i), f.slots, false, f)
        }
    }

    fun checksumOk(): Boolean = if (f.isGen1) {
        var sum = 0
        for (i in f.trainerName until f.checksum) sum = (sum + (bytes[i].toInt() and 0xFF)) and 0xFF
        (bytes[f.checksum].toInt() and 0xFF) == (sum.inv() and 0xFF)
    } else {
        var sum = 0
        for (i in f.gTrainerId..f.gChecksumEnd) sum += bytes[i].toInt() and 0xFF
        sum and 0xFFFF == ((bytes[f.gChecksum].toInt() and 0xFF) or ((bytes[f.gChecksum + 1].toInt() and 0xFF) shl 8))
    }

    /** The open box, as an index into [boxes]. */
    fun currentBoxIndex() = (bytes[if (f.isGen1) f.currentBoxIndex else f.gCurrentBoxIndex].toInt() and 0x7F)
        .coerceIn(0, f.boxes - 1)

    /** The file as a whole again: every list written back, the open box's copy, the checksums, the mirror. */
    fun build(): ByteArray {
        party.write()
        for (list in boxes) list.write()
        val cur = currentBoxIndex()
        for (i in boxes.indices) {
            System.arraycopy(bytes, boxes[i].at, bytes, f.boxOffset(i), f.boxBlockSize)
            if (i == cur) {
                val copyAt = if (f.isGen1) f.currentBox else f.gCurrentBox
                System.arraycopy(bytes, boxes[i].at, bytes, copyAt, f.boxBlockSize)
            }
        }
        if (f.isGen1) {
            // A save that never changed boxes shows banks 2-3 as empty: mark them live once one holds a mon.
            if ((bytes[f.currentBoxIndex].toInt() and 0x80) == 0 && boxes.any { it.hasContent() }) {
                bytes[f.currentBoxIndex] = ((bytes[f.currentBoxIndex].toInt() or 0x80) and 0xFF).toByte()
            }
            var sum = 0
            for (i in f.trainerName until f.checksum) sum = (sum + (bytes[i].toInt() and 0xFF)) and 0xFF
            bytes[f.checksum] = (sum.inv() and 0xFF).toByte()
        } else {
            var sum = 0
            for (i in f.gTrainerId..f.gChecksumEnd) sum += bytes[i].toInt() and 0xFF
            val lo = (sum and 0xFF).toByte()
            val hi = ((sum shr 8) and 0xFF).toByte()
            bytes[f.gChecksum] = lo; bytes[f.gChecksum + 1] = hi
            bytes[f.gChecksum2] = lo; bytes[f.gChecksum2 + 1] = hi
            mirror()
        }
        return bytes.copyOf()
    }

    /** The game's second copy of the main block (PKHeX's GetFinalData map). */
    private fun mirror() {
        if (game == GbGame.CRYSTAL) {
            System.arraycopy(bytes, 0x2009, bytes, 0x1209, 0xB7A)
        } else {
            System.arraycopy(bytes, 0x2009, bytes, 0x15C7, 0x222F - 0x2009)
            System.arraycopy(bytes, 0x222F, bytes, 0x3D69, 0x23D9 - 0x222F)
            System.arraycopy(bytes, 0x23D9, bytes, 0x0C6B, 0x2856 - 0x23D9)
            System.arraycopy(bytes, 0x2856, bytes, 0x7E39, 0x288A - 0x2856)
            System.arraycopy(bytes, 0x288A, bytes, 0x10E8, 0x2D69 - 0x288A)
        }
    }

    companion object {
        internal fun u16be(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    }
}

/**
 * One list of Pokémon (the party, or a box): the count, the species markers, the mons, the OT names and
 * the nicknames, edited in place over [raw] at [at]. [GbMon]s read their bytes through it, so a change
 * through a mon shows up here and vice versa; [write] puts the list back as the game keeps it, the
 * filled slots first (a game list never holds a gap).
 */
class GbList(
    val raw: ByteArray, val at: Int, val capacity: Int, val party: Boolean, private val f: GbFormat,
) {
    private val bodySize get() = if (party) f.partyBodySize else f.bodySize
    private val bodiesAt get() = at + 1 + capacity + 1
    fun bodyAt(i: Int) = bodiesAt + i * bodySize
    private fun otsAt(i: Int) = bodiesAt + capacity * bodySize + i * f.nameLength
    private fun nicksAt(i: Int) = bodiesAt + capacity * bodySize + capacity * f.nameLength + i * f.nameLength

    /** The filled slots: the list's own count byte (a game list never holds a gap). */
    val count: Int get() = raw[at].toInt().coerceIn(0, capacity)

    /** A slot's species marker: 0xFF none; Gen 2 also 0xFD an egg (its struct holds the species). */
    fun marker(i: Int) = raw[at + 1 + i].toInt() and 0xFF

    fun hasContent() = (0 until capacity).any { marker(it) != 0 && marker(it) != 0xFF }

    fun mon(i: Int): GbMon? {
        if (i !in 0 until capacity) return null
        val m = marker(i)
        if (m == 0 || m == 0xFF) return null
        val mon = monView(i)
        if (mon.speciesRaw == 0) return null
        return mon
    }

    /** The slot's Pokémon as the screens see it: an empty slot's reads as an empty one. */
    fun monView(i: Int): GbMon =
        GbMon(raw, bodyAt(i), otsAt(i), nicksAt(i), party, f, isEgg = !f.isGen1 && marker(i) == 0xFD)

    /** An empty slot's record: what [GbSaveEditor.release] leaves behind. */
    fun emptyRecord(): ByteArray {
        val out = ByteArray(bodySize + 2 * f.nameLength + 1)
        if (!f.isGen1) out[0] = 0xFF.toByte()
        for (i in bodySize until bodySize + 2 * f.nameLength) out[i] = 0x50
        out[out.size - 1] = 0xFF.toByte()
        return out
    }

    /** One slot's whole record: its body, OT name, nickname and marker, to put back with [putRecord]. */
    fun record(i: Int): ByteArray {
        val out = ByteArray(bodySize + 2 * f.nameLength + 1)
        System.arraycopy(raw, bodyAt(i), out, 0, bodySize)
        System.arraycopy(raw, otsAt(i), out, bodySize, f.nameLength)
        System.arraycopy(raw, nicksAt(i), out, bodySize + f.nameLength, f.nameLength)
        out[out.size - 1] = raw[at + 1 + i]
        return out
    }

    fun putRecord(i: Int, record: ByteArray) {
        if (i !in 0 until capacity) return
        val tail = 2 * f.nameLength + 1   // the OT name, the nickname and the marker
        // A party record holds more than a box one; the shared bytes go over, the tail recalculates.
        val copyLen = (record.size - tail).coerceAtMost(bodySize)
        System.arraycopy(record, 0, raw, bodyAt(i), copyLen)
        System.arraycopy(record, record.size - tail, raw, otsAt(i), f.nameLength)
        System.arraycopy(record, record.size - tail + f.nameLength, raw, nicksAt(i), f.nameLength)
        raw[at + 1 + i] = record[record.size - 1]
        if (party) refreshStats(i)
    }

    /** Writes the list: the filled slots first, the count, the terminator. */
    fun write() {
        var write = 0
        for (i in 0 until capacity) {
            if (mon(i) == null) continue
            if (write != i) {
                System.arraycopy(raw, bodyAt(i), raw, bodyAt(write), bodySize)
                System.arraycopy(raw, otsAt(i), raw, otsAt(write), f.nameLength)
                System.arraycopy(raw, nicksAt(i), raw, nicksAt(write), f.nameLength)
                raw[at + 1 + write] = raw[at + 1 + i]
            }
            write++
        }
        for (i in write until capacity) {
            raw[at + 1 + i] = 0xFF.toByte()
            for (b in 0 until bodySize) raw[bodyAt(i) + b] = if (!f.isGen1 && b == 0) 0xFF.toByte() else 0
            for (b in 0 until f.nameLength) { raw[otsAt(i) + b] = 0x50; raw[nicksAt(i) + b] = 0x50 }
        }
        raw[at] = write.toByte()
        raw[at + 1 + capacity] = 0xFF.toByte()
    }

    /** A party slot's stored level, HP and stats, recomputed for what its bytes now hold. */
    fun refreshStats(i: Int) {
        val mon = mon(i) ?: return
        val g = GbGameData(f)
        val stats = g.gbStats(mon.species, mon.level, mon.ivs, mon.evs)
        mon.writePartyStats(stats)
    }
}

/** A Pokémon as its 33 / 44 (or 32 / 48) bytes hold it, with its OT name and nickname beside them. */
class GbMon(
    private val raw: ByteArray, private val at: Int, private val otAt: Int, private val nickAt: Int,
    val isParty: Boolean, private val f: GbFormat, override val isEgg: Boolean,
) : SaveMon {
    private val gen1 get() = f.isGen1
    private fun u8(o: Int) = raw[at + o].toInt() and 0xFF
    private fun set8(o: Int, v: Int) { raw[at + o] = v.toByte() }
    private fun u16(o: Int) = ((raw[at + o].toInt() and 0xFF) shl 8) or (raw[at + o + 1].toInt() and 0xFF)
    private fun set16(o: Int, v: Int) { raw[at + o] = ((v shr 8) and 0xFF).toByte(); raw[at + o + 1] = (v and 0xFF).toByte() }

    private val idOff = if (gen1) 0x0C else 0x06
    private val expOff = if (gen1) 0x0E else 0x08
    private val dvOff = if (gen1) 0x1B else 0x15
    private val ppOff = if (gen1) 0x1D else 0x17

    /** The struct's own species byte: Gen 1's internal id as National, Gen 2's as it is. */
    val speciesRaw: Int get() {
        val s = u8(0)
        return when {
            gen1 -> GbData.internalToDex1.getOrElse(s) { 0 }
            s == 0xFD || s == 0xFF -> 0
            else -> s
        }
    }

    override val isEmpty get() = speciesRaw == 0
    override val isBadEgg get() = false
    override val species: Int get() = speciesRaw
    override val personality: Long get() = dv16.toLong()
    override val otTid: Int get() = u16(idOff)
    override val otSid: Int get() = 0
    override val heldItem: Int get() = if (gen1) 0 else u8(1)
    override val friendship: Int get() = if (gen1) 0 else u8(0x1B)
    override val exp: Long get() = ((u16(expOff) shl 8) or u8(expOff + 2)).toLong()

    private val dv16: Int get() = u16(dvOff)
    private val atkDv get() = (dv16 shr 12) and 15
    private val defDv get() = (dv16 shr 8) and 15
    private val speDv get() = (dv16 shr 4) and 15
    private val spcDv get() = dv16 and 15
    private val hpDv get() = ((atkDv and 1) shl 3) or ((defDv and 1) shl 2) or ((speDv and 1) shl 1) or (spcDv and 1)

    override val nature: Int get() = 0
    override val abilityNum: Int get() = 0
    override val ability: Int get() = 0

    override val gender: Gen3Gender
        get() {
            if (gen1 || species == 0 || species == 201) return Gen3Gender.GENDERLESS
            return when (val r = GbData.genderRatio2.getOrElse(species) { 255 }) {
                0 -> Gen3Gender.MALE
                254, 255 -> Gen3Gender.GENDERLESS
                else -> if (atkDv < GbGameData.femaleCount(r)) Gen3Gender.FEMALE else Gen3Gender.MALE
            }
        }

    override val isShiny: Boolean
        get() = !gen1 && defDv == 10 && speDv == 10 && spcDv == 10 && (atkDv and 2) == 2

    override val moves: IntArray get() = IntArray(4) { i -> u8(if (gen1) 0x08 + i else 0x02 + i) }
    override val pp: IntArray get() = IntArray(4) { i -> u8(ppOff + i) and 0x3F }
    override val ppBonuses: Int
        get() {
            var v = 0
            for (i in 0 until 4) v = v or (((u8(ppOff + i) shr 6) and 3) shl (2 * i))
            return v
        }

    override val ivs: IntArray get() = intArrayOf(hpDv, atkDv, defDv, speDv, spcDv, spcDv)
    override val evs: IntArray
        get() = if (gen1) {
            intArrayOf(u16(0x11), u16(0x13), u16(0x15), u16(0x17), u16(0x19), u16(0x19))
        } else {
            intArrayOf(u16(0x0B), u16(0x0D), u16(0x0F), u16(0x11), u16(0x13), u16(0x13))
        }
    override val pokerus: Int get() = if (gen1) 0 else (u8(0x1C) shr 4)

    override val metLevel: Int get() =
        if (gen1 || f.game == GbGame.GOLD_SILVER) 0 else (u16(0x1D) shr 8) and 0x3F

    /** The level as the bytes hold it (the party record repeats it past the body in Gen 1). */
    val storedLevel: Int get() = if (gen1) u8(0x03) else u8(0x1F)
    fun setStoredLevel(level: Int) {
        if (gen1) { set8(0x03, level); if (isParty) set8(0x21, level) } else set8(0x1F, level)
    }

    override val level: Int get() = storedLevel.coerceIn(1, 100)
    override val nickname: String? get() = GbText.decode(raw, nickAt, f.nameLength).ifEmpty { null }
    override val otName: String get() = GbText.decode(raw, otAt, f.nameLength)

    override val metGameLabel: String get() = f.game.label
    override val game: SaveGameData get() = GbGameData(f)

    /** The party record's HP and stats, as the bytes hold them ([refreshStats] writes them anew). */
    fun storedHp(): Int = if (gen1) u16(0x01) else u16(0x22)
    fun storedStats(): IntArray = if (gen1) {
        intArrayOf(u16(0x22), u16(0x24), u16(0x26), u16(0x28), u16(0x2A), u16(0x2A))
    } else {
        intArrayOf(u16(0x24), u16(0x26), u16(0x28), u16(0x2A), u16(0x2C), u16(0x2E))
    }

    // ---- the editor's writes ----

    fun setExp(value: Long) {
        val v = value.coerceIn(0, 0xFFFFFF).toInt()
        set16(expOff, v shr 8)
        set8(expOff + 2, v and 0xFF)
    }

    fun setMoves(moves: List<Int>, game: GbGameData) {
        for (i in 0 until 4) {
            val m = moves.getOrNull(i) ?: 0
            set8(if (gen1) 0x08 + i else 0x02 + i, m)
            set8(ppOff + i, game.basePp(m).coerceAtMost(63) and 0x3F)
        }
    }

    fun setIvArray(ivs: IntArray) {
        val atk = ivs.getOrElse(1) { 15 }.coerceIn(0, 15)
        val def = ivs.getOrElse(2) { 15 }.coerceIn(0, 15)
        val spe = ivs.getOrElse(3) { 15 }.coerceIn(0, 15)
        val spc = ivs.getOrElse(4) { 15 }.coerceIn(0, 15)
        set16(dvOff, (atk shl 12) or (def shl 8) or (spe shl 4) or spc)
    }

    fun setEvArray(evs: IntArray) {
        val o = if (gen1) 0x11 else 0x0B
        for (i in 0 until 5) set16(o + 2 * i, evs.getOrElse(i) { 0 }.coerceIn(0, 0xFFFF))
    }

    fun setHeldItem(item: Int) {
        if (!gen1) set8(1, item.coerceIn(0, 255))
    }

    fun setFriendshipValue(value: Int) {
        if (!gen1) set8(0x1B, value.coerceIn(0, 255))
    }

    fun setNicknameBytes(text: String) = GbText.encode(raw, nickAt, f.nameLength, text)
    fun setOtBytes(text: String) = GbText.encode(raw, otAt, f.nameLength, text)

    fun rerollDvs(shiny: Boolean?, female: Boolean?) {
        if (gen1) {
            set16(dvOff, Random.nextInt(0x10000))
            return
        }
        if (shiny == true) {
            set16(dvOff, (10 shl 12) or (10 shl 8) or (10 shl 4) or 10)
            return
        }
        var atk = Random.nextInt(16); val def = Random.nextInt(16); val spe = Random.nextInt(16); val spc = Random.nextInt(16)
        if (shiny == false && def == 10 && spe == 10 && spc == 10 && (atk and 2) == 2) atk = atk xor 1
        if (female != null && species != 201 && species != 0) {
            val r = GbData.genderRatio2.getOrElse(species) { 255 }
            val threshold = GbGameData.femaleCount(r)
            if (threshold in 1..15) {
                if (female && atk >= threshold) atk = (threshold - 1).coerceAtLeast(0)
                else if (!female && atk < threshold) atk = threshold
            }
        }
        set16(dvOff, (atk shl 12) or (def shl 8) or (spe shl 4) or spc)
    }

    /** A party record's level, HP and stats, as the game would recalculate them. */
    fun writePartyStats(stats: IntArray) {
        if (!isParty) return
        if (gen1) {
            set16(0x01, stats[0])
            set16(0x22, stats[0]); set16(0x24, stats[1]); set16(0x26, stats[2]); set16(0x28, stats[3]); set16(0x2A, stats[4])
            set8(0x04, 0)
        } else {
            set16(0x22, stats[0]); set16(0x24, stats[0])
            set16(0x26, stats[1]); set16(0x28, stats[2]); set16(0x2A, stats[3]); set16(0x2C, stats[4]); set16(0x2E, stats[4])
            set8(0x20, 0)
        }
    }
}

/** The games' text: names and numbers as GB bytes, over [Gen1Charset]'s English set. */
object GbText {
    private val decodeMap: Map<Int, String> = Gen1Charset.EN.chars
    private val encodeMap: Map<Char, Int> =
        decodeMap.entries.filter { it.value.length == 1 }.associate { (k, v) -> v[0] to k }

    fun decode(raw: ByteArray, at: Int, length: Int): String {
        val out = StringBuilder()
        for (i in 0 until length) {
            val b = raw[at + i].toInt() and 0xFF
            if (b == 0x50) break
            decodeMap[b]?.let { out.append(it) }
        }
        return out.toString()
    }

    fun canWrite(text: String) = text.all { it in encodeMap }

    fun encode(raw: ByteArray, at: Int, length: Int, text: String) {
        for (i in 0 until length) {
            val c = text.getOrNull(i)
            raw[at + i] = if (c == null || c !in encodeMap) 0x50 else encodeMap.getValue(c).toByte()
        }
    }
}

/** The games' numbers as the editor needs them: pret's tables in [GbData], the two generations' rules. */
class GbGameData(private val f: GbFormat) : SaveGameData {
    private val gen1 get() = f.isGen1

    override fun speciesName(species: Int): String? =
        (if (gen1) GbData.speciesName1 else GbData.speciesName2).getOrNull(species)?.ifEmpty { null }

    override fun moveName(move: Int): String? =
        (if (gen1) GbData.moveName1 else GbData.moveName2).getOrNull(move)?.ifEmpty { null }

    override fun itemName(item: Int): String = if (gen1) "" else GbData.itemName2.getOrElse(item) { "" }

    override fun abilityName(ability: Int): String = "—"
    override fun nationalDex(species: Int): Int? = species.takeIf { it in 1 until (if (gen1) 152 else 252) }
    override fun abilities(species: Int): List<Int> = emptyList()
    override fun genderRatio(species: Int): Int =
        if (gen1) 255 else GbData.genderRatio2.getOrElse(species) { 255 }
    override fun baseStats(species: Int): IntArray =
        (if (gen1) GbData.baseStats1 else GbData.baseStats2).getOrElse(species) { IntArray(6) }
    override fun expForLevel(species: Int, level: Int): Long {
        val n = level.coerceIn(1, 100).toLong()
        return when ((if (gen1) GbData.growth1 else GbData.growth2).getOrElse(species) { 2 }) {
            1 -> 4 * n * n * n / 5
            3 -> 6 * n * n * n / 5 - 15 * n * n + 100 * n - 140
            5 -> 5 * n * n * n / 4
            else -> n * n * n
        }.coerceAtLeast(0)
    }
    override fun basePp(move: Int): Int =
        (if (gen1) GbData.movePp1 else GbData.movePp2).getOrElse(move) { 0 }

    override val unown: Int = 201
    override val wurmpleLine: IntRange = 0..-1
    override val shedinja: Int = 0

    /** Mail can't be held (it never leaves the MAIL pocket), so it never reaches [holdable]. */
    override fun isMail(item: Int): Boolean = false

    /** Gen 1 and 2's own stat calc: the DV added straight, the square root of the EVs over four. */
    fun gbStats(species: Int, level: Int, ivs: IntArray, evs: IntArray): IntArray {
        val base = baseStats(species)
        fun stat(i: Int): Int {
            val evTerm = floor(sqrt(evs.getOrElse(i) { 0 }.toDouble())).toInt() / 4
            return ((base.getOrElse(i) { 0 } + ivs.getOrElse(i) { 0 }) * 2 + evTerm) * level / 100 + 5
        }
        return intArrayOf(stat(0) + level + 5, stat(1), stat(2), stat(3), stat(4), stat(5))
    }

    override fun stats(species: Int, level: Int, ivs: IntArray, evs: IntArray, nature: Int): IntArray =
        gbStats(species, level, ivs, evs)

    companion object {
        /** Gen 2's gender: how many of the sixteen Attack DV values read as female. */
        internal fun femaleCount(gen3Ratio: Int): Int = when (gen3Ratio) {
            31 -> 2; 63 -> 4; 127 -> 8; 191 -> 12; 254 -> 16; else -> 0
        }
    }
}
