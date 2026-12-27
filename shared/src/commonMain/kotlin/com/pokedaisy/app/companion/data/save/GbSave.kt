package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.gbDvs
import com.pokedaisy.app.companion.data.gbMonKey
import com.pokedaisy.app.companion.data.gen2Shiny
import com.pokedaisy.app.companion.i18n.tr

private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
private fun be16(b: ByteArray, o: Int) = (u8(b, o) shl 8) or u8(b, o + 1)
private fun putBe16(b: ByteArray, o: Int, v: Int) { b[o] = (v shr 8).toByte(); b[o + 1] = v.toByte() }

/** GetUnownLetter: the letter (1 = A) a DV pair gives, two middle bits of each DV. */
internal fun gbUnownLetter(dv0: Int, dv1: Int): Int {
    val bits = ((dv0 and 0x60) shl 1) or ((dv0 and 0x06) shl 3) or ((dv1 and 0x60) shr 3) or ((dv1 and 0x06) shr 1)
    return bits / 10 + 1
}

/** GetGender: female when the Attack and Speed DVs together aren't over the species' ratio. */
internal fun gbGender(ratio: Int, dv0: Int, dv1: Int): Gen3Gender = when (ratio) {
    0 -> Gen3Gender.MALE
    254 -> Gen3Gender.FEMALE
    255 -> Gen3Gender.GENDERLESS
    else -> if (((dv0 and 0xF0) or (dv1 shr 4)) <= ratio) Gen3Gender.FEMALE else Gen3Gender.MALE
}

/**
 * A Game Boy Pokémon on its own: its party record ([struct]: 44 bytes in Gen 1, 48 in Gen 2; a box one's level and stats worked
 * out), the names the games keep in lists of their own, the list's own species byte (EGG for an egg) and, for a party Pokémon
 * holding Mail, its letter.
 */
class GbBoxMon(
    override val game: GbGameData,
    val struct: ByteArray,
    val ot: ByteArray,
    val nick: ByteArray,
    /** The byte in the party's or box's list. */
    val listed: Int,
    val mail: ByteArray? = null,
) : SaveMon {
    /** The record's own generation: one from Red kept in the Vault is read with the cart it goes to. */
    val gen: Int get() = if (struct.size == GbLayout.GEN1.partyMon) 1 else 2
    private val gen1 get() = gen == 1
    private val movesAt get() = if (gen1) 8 else 2
    private val otAt get() = if (gen1) 12 else 6
    private val expAt get() = if (gen1) 14 else 8
    private val statExpAt get() = if (gen1) 17 else 11
    internal val dvsAt get() = if (gen1) 27 else 21
    private val ppAt get() = if (gen1) 29 else 23
    private val hpAt get() = if (gen1) 1 else 34
    private val levelAt get() = if (gen1) 33 else 31
    private val statsAt get() = if (gen1) 34 else 36

    override val isEmpty: Boolean get() = listed == 0
    override val isEgg: Boolean get() = !gen1 && listed == GbGameData.EGG
    /** A record that isn't a Pokémon (a glitch one, a list that disagrees with it): shown, never changed or moved. */
    override val isBadEgg: Boolean get() = !isEmpty &&
        (species !in 1..game.speciesCount || (!isEgg && listed != u8(struct, 0)) || u8(struct, levelAt) !in 1..100)

    /** Its National Dex number. */
    override val species: Int get() = if (gen1) GbGameData.dexOf(u8(struct, 0)) else u8(struct, 0)
    /** Its species byte, trainer ID and DVs: what tells it apart (these games have no personality value). */
    override val personality: Long get() = gbMonKey(u8(struct, 0), otTid, be16(struct, dvsAt))
    override val otTid: Int get() = be16(struct, otAt)
    override val otSid: Int get() = 0
    override val heldItem: Int get() = if (gen1) 0 else u8(struct, 1)
    /** Gen 1's catch rate byte, which Gen 2 takes for the held item. */
    val catchRate: Int get() = u8(struct, 7)
    override val friendship: Int get() = if (gen1) 0 else u8(struct, 27)
    override val exp: Long get() = (u8(struct, expAt).toLong() shl 16) or be16(struct, expAt + 1).toLong()
    override val nature: Int get() = 0
    override val abilityNum: Int get() = 0
    override val ability: Int get() = 0
    internal val dv0: Int get() = u8(struct, dvsAt)
    internal val dv1: Int get() = u8(struct, dvsAt + 1)
    override val gender: Gen3Gender get() = gbGender(game.genderRatio(species), dv0, dv1)
    /** Gen 1 has no shiny Pokémon; one with the DVs is once it's traded to Gen 2. */
    override val isShiny: Boolean get() = gen2Shiny(dv0, dv1)
    val unownLetter: Int get() = gbUnownLetter(dv0, dv1)
    override val moves: IntArray get() = IntArray(4) { u8(struct, movesAt + it) }
    override val pp: IntArray get() = IntArray(4) { u8(struct, ppAt + it) and 0x3F }
    override val ppBonuses: Int get() = (0 until 4).fold(0) { a, i -> a or ((u8(struct, ppAt + i) shr 6) shl (i * 2)) }
    /** The PP bytes as kept: the PP, and the PP Ups in the top two bits. */
    internal fun rawPp(): IntArray = IntArray(4) { u8(struct, ppAt + it) }
    /** The DVs: HP's from the others' lowest bits, one Special for both. */
    override val ivs: IntArray get() = gbDvs(dv0, dv1).toIntArray()
    /** The stat experience, one Special for both. */
    override val evs: IntArray get() = IntArray(6) { be16(struct, statExpAt + it.coerceAtMost(4) * 2) }
    override val pokerus: Int get() = if (gen1) 0 else u8(struct, 28)
    override val metLevel: Int get() = 0
    override val level: Int get() = game.levelFor(species, exp).coerceIn(1, 100)
    override val nickname: String? get() = game.names.decode(nick, 0).takeIf { it.isNotEmpty() }
    override val otName: String get() = game.names.decode(ot, 0)
    override val metGameLabel: String get() = ""

    val hp: Int get() = be16(struct, hpAt)
    val status: Int get() = u8(struct, if (gen1) 4 else 32)
    val partyStats: IntArray get() = if (gen1) IntArray(6) { be16(struct, statsAt + it.coerceAtMost(4) * 2) } else IntArray(6) { be16(struct, statsAt + it * 2) }
    /** Whether it still has its species' name. */
    val nicknamed: Boolean get() = nickname != game.speciesName(species)

    /**
     * A copy with some of it changed, its level and stats worked out again. HP follows the new maximum the way a level up or an
     * evolution moves it (a fainted one stays so); [heal] fills it and clears the status, as Gen 2's PC does.
     */
    fun with(
        species: Int? = null, exp: Long? = null, moves: IntArray? = null, pp: IntArray? = null, dvs: Pair<Int, Int>? = null,
        statExp: IntArray? = null, heldItem: Int? = null, friendship: Int? = null, nick: ByteArray? = null, mail: ByteArray? = this.mail,
        heal: Boolean = false,
    ): GbBoxMon {
        val s = struct.copyOf()
        species?.let { s[0] = (if (gen1) GbGameData.internalOf(it) else it).toByte() }
        exp?.let { s[expAt] = (it shr 16).toByte(); putBe16(s, expAt + 1, it.toInt() and 0xFFFF) }
        moves?.forEachIndexed { i, m -> s[movesAt + i] = m.toByte() }
        pp?.forEachIndexed { i, p -> s[ppAt + i] = p.toByte() }
        dvs?.let { s[dvsAt] = it.first.toByte(); s[dvsAt + 1] = it.second.toByte() }
        statExp?.forEachIndexed { i, v -> putBe16(s, statExpAt + i * 2, v) }
        if (!gen1) { heldItem?.let { s[1] = it.toByte() }; friendship?.let { s[27] = it.toByte() } }
        val list = if (isEgg || species == null) listed else s[0].toInt() and 0xFF
        val out = GbBoxMon(game, s, ot, nick ?: this.nick, list, mail)
        // The games work a party Pokémon's stats out again only at a level up, an evolution or the PC.
        if (heal || species != null || exp != null || dvs != null || statExp != null) out.recompute(heal)
        return out
    }

    /** The level its experience gives, the stats and the HP that go with it. */
    internal fun recompute(heal: Boolean) {
        val s = species
        if (s !in 1..game.speciesCount) return
        val lv = level
        val wasMax = partyStats[0]
        val now = game.stats(s, lv, ivs, evs, 0)
        struct[levelAt] = lv.toByte()
        if (gen1) {
            struct[3] = lv.toByte()
            val t = game.types[s]
            struct[5] = t[0].toByte(); struct[6] = t[1].toByte()
            for (i in 0 until 5) putBe16(struct, statsAt + i * 2, now[i])
        } else for (i in 0 until 6) putBe16(struct, statsAt + i * 2, now[i])
        val was = hp
        val newHp = when {
            isEgg -> 0
            heal -> now[0]
            was == 0 -> 0
            wasMax == 0 -> was.coerceAtMost(now[0])
            else -> (was + now[0] - wasMax).coerceIn(1, now[0])
        }
        putBe16(struct, hpAt, newHp)
        if (heal) struct[if (gen1) 4 else 32] = 0
    }

    /** Everything of it in one row, as the Vault keeps it: the party record, the trainer's name, the nickname, the list's byte. No letter. */
    fun encode(): ByteArray = struct + ot + nick + listed.toByte()

    /** The same Pokémon as [o], whatever it did since: its trainer's ID and DVs, and one evolution line. There's no better mark in these games. */
    fun isSameAs(national: Int, tid: Int, dvs: Int): Boolean =
        !isEmpty && otTid == tid && be16(struct, dvsAt) == dvs && game.sameLine(national, species)

    companion object {
        /** An [encode]d one, of either generation. */
        fun read(record: ByteArray, game: GbGameData): GbBoxMon {
            val size = record.size - 2 * GbLayout.NAME - 1
            require(size == GbLayout.GEN1.partyMon || size == GbLayout.CRYSTAL.partyMon) { "not a Game Boy record" }
            fun part(from: Int, length: Int) = record.copyOfRange(from, from + length)
            return GbBoxMon(game, part(0, size), part(size, GbLayout.NAME), part(size + GbLayout.NAME, GbLayout.NAME), u8(record, record.size - 1))
        }

        fun empty(game: GbGameData) = GbBoxMon(game, ByteArray(game.layout.partyMon), ByteArray(GbLayout.NAME), ByteArray(GbLayout.NAME), 0)
    }
}

/** A Game Boy save's trainer, party and boxes. [d] is the 32 KB ([GbSaveFile.data]) or an editor's working copy. */
class GbSaveData(override val game: GbGameData, private val d: ByteArray) : MonSave {
    private val l: GbLayout get() = game.layout

    override val trainerName: String get() = game.names.decode(d, l.playerName)
    override val trainerId: Int get() = be16(d, l.playerId)
    override val secretId: Int get() = 0
    override val partyCount: Int get() = u8(d, l.party)
    override val partyMons: List<PartyEntry> get() = (0 until partyCount).map { partyMon(it).let { m -> PartyEntry(m, m.level, m.hp, m.partyStats) } }
    override val boxCount: Int get() = l.boxCount
    override val currentBox: Int get() = GbSaveFile.currentBox(d, l)
    override fun boxName(box: Int): String =
        if (l.boxNames == 0) tr("BOX {0}", box + 1) else game.names.decode(d, l.boxNames + box * BOX_NAME).ifEmpty { tr("BOX {0}", box + 1) }

    /** How many Pokémon box [box] holds: none before Gen 1 has set its boxes up. */
    fun boxCountOf(box: Int): Int = if (!ready(box) || GbSaveFile.unset(d, l, box)) 0 else u8(d, GbSaveFile.boxOffset(d, l, box))
    internal fun ready(box: Int): Boolean = l.gen == 2 || box == currentBox || GbSaveFile.boxesReady(d)

    override fun boxMons(box: Int): List<GbBoxMon> = (0 until GbLayout.BOX_SLOTS).map { mon(BoxSlot(box, it)) }

    fun mon(at: BoxSlot): GbBoxMon {
        val o = GbSaveFile.boxOffset(d, l, at.box)
        if (at.slot >= boxCountOf(at.box)) return GbBoxMon.empty(game)
        val size = l.boxMon
        val names = o + 2 + GbLayout.BOX_SLOTS + GbLayout.BOX_SLOTS * size
        val struct = ByteArray(l.partyMon)
        d.copyInto(struct, 0, o + 2 + GbLayout.BOX_SLOTS + at.slot * size, o + 2 + GbLayout.BOX_SLOTS + (at.slot + 1) * size)
        return GbBoxMon(game, struct, name(names + at.slot * GbLayout.NAME),
            name(names + (GbLayout.BOX_SLOTS + at.slot) * GbLayout.NAME), u8(d, o + 1 + at.slot)).also { m ->
            // A box keeps no stats: they come back with the level as the PC gives it out (Gen 1 keeps the HP, Gen 2 heals).
            if (l.gen == 1) struct[33] = struct[3]
            if (!m.isBadEgg) m.recompute(heal = l.gen == 2 && !m.isEgg)
        }
    }

    internal fun partyMon(i: Int): GbBoxMon {
        val o = l.party
        val structs = o + 2 + GbLayout.PARTY_SLOTS
        val names = structs + GbLayout.PARTY_SLOTS * l.partyMon
        val struct = d.copyOfRange(structs + i * l.partyMon, structs + (i + 1) * l.partyMon)
        val m = GbBoxMon(game, struct, name(names + i * GbLayout.NAME), name(names + (GbLayout.PARTY_SLOTS + i) * GbLayout.NAME), u8(d, o + 1 + i))
        if (!game.isMail(m.heldItem)) return m
        val letter = (GbLayout.MAIL_BACKUP + i * GbLayout.MAIL_SIZE).let { d.copyOfRange(it, it + GbLayout.MAIL_SIZE) }
        return GbBoxMon(game, struct, m.ot, m.nick, m.listed, letter)
    }

    private fun name(o: Int) = d.copyOfRange(o, o + GbLayout.NAME)

    override fun mon(at: MonRef): Pair<GbBoxMon, Int>? = when (at) {
        is MonRef.Party -> if (at.index in 0 until partyCount) partyMon(at.index).let { it to it.level } else null
        is MonRef.Pc -> mon(at.at).takeIf { !it.isEmpty }?.let { it to it.level }
    }

    companion object { internal const val BOX_NAME = 9 }
}

/**
 * The SAVE EDITOR on a Game Boy save. The party and the boxes are lists without gaps, so a Pokémon that leaves closes one up and
 * a new one goes last ([landing]). What a trade or the PC does to a record is the games' own: Gen 2's PC heals and fills the PP
 * back up, Gen 1's keeps both; letters stay with the party slot, so a Pokémon holding Mail doesn't go in the PC.
 */
class GbSaveEditor(val file: GbSaveFile, val game: GbGameData) : MonSaveEditor, TrainerBagEditor {
    private val original = file.data
    private val work = original.copyOf()
    private val l: GbLayout get() = file.layout
    private val gen1 get() = l.gen == 1

    init { require(game.layout == file.layout) }

    private fun refuseIf(condition: Boolean, why: () -> String) { if (condition) throw SaveEditRefused(why()) }

    override val data: GbSaveData get() = GbSaveData(game, work)
    override val changed: Boolean get() = !work.contentEquals(original)
    override fun fresh(): GbSaveEditor = GbSaveEditor(file, game)
    override fun build(): ByteArray = file.withData(work)
    override fun snapshot() = EditorSnapshot(listOf(work.copyOf()))
    override fun restore(snapshot: EditorSnapshot) { snapshot.parts[0].copyInto(work) }

    // ---- The lists ----

    private fun partyList(): MutableList<GbBoxMon> = data.let { d -> MutableList(d.partyCount) { d.partyMon(it) } }
    private fun boxList(box: Int): MutableList<GbBoxMon> = data.let { d -> MutableList(d.boxCountOf(box)) { d.mon(BoxSlot(box, it)) } }

    /** [mons] at [o]: the count, the species and their end mark, the records, the trainers' names, the nicknames; the rest as it was. */
    private fun writeList(o: Int, slots: Int, size: Int, mons: List<GbBoxMon>) {
        require(mons.size <= slots)
        work[o] = mons.size.toByte()
        mons.forEachIndexed { i, m -> work[o + 1 + i] = m.listed.toByte() }
        work[o + 1 + mons.size] = 0xFF.toByte()
        val structs = o + 2 + slots
        val names = structs + slots * size
        mons.forEachIndexed { i, m ->
            m.struct.copyInto(work, structs + i * size, 0, size)
            m.ot.copyInto(work, names + i * GbLayout.NAME)
            m.nick.copyInto(work, names + (slots + i) * GbLayout.NAME)
        }
    }

    private fun writeParty(mons: List<GbBoxMon>) {
        writeList(l.party, GbLayout.PARTY_SLOTS, l.partyMon, mons)
        if (!gen1) mons.forEachIndexed { i, m ->
            val letter = m.mail ?: return@forEachIndexed
            letter.copyInto(work, GbLayout.MAIL + i * GbLayout.MAIL_SIZE)
            letter.copyInto(work, GbLayout.MAIL_BACKUP + i * GbLayout.MAIL_SIZE)
        }
    }

    private fun writeBox(box: Int, mons: List<GbBoxMon>) {
        if (!data.ready(box)) setBoxesUp()
        writeList(GbSaveFile.boxOffset(work, l, box), GbLayout.BOX_SLOTS, l.boxMon, mons)
        // Gen 2 loads the box the PC is on from the banks, and keeps it open in a copy of its own.
        if (!gen1 && box == data.currentBox) l.box(box).let { work.copyInto(work, l.curBox, it, it + l.boxSize - 2) }
    }

    /** EmptyAllSRAMBoxes: what Gen 1 does the first time the player changes box. */
    private fun setBoxesUp() {
        for (b in 0 until l.boxCount) l.box(b).let { work[it] = 0; work[it + 1] = 0xFF.toByte() }
        work[l.curBoxNumber] = (u8(work, l.curBoxNumber) or 0x80).toByte()
    }

    /** The first [n] empty places from the box the PC is on; fewer when the PC is full. */
    fun freePlaces(n: Int): List<BoxSlot> {
        val d = data
        val out = ArrayList<BoxSlot>()
        for (k in 0 until l.boxCount) {
            val box = (d.currentBox + k) % l.boxCount
            for (slot in d.boxCountOf(box) until GbLayout.BOX_SLOTS) {
                if (out.size == n) return out
                out += BoxSlot(box, slot)
            }
        }
        return out
    }

    override fun monAt(at: MonRef): GbBoxMon? = data.mon(at)?.first

    /** Another Pokémon that can battle stays in the party. */
    private fun aliveExcept(except: Int): Int = partyList().withIndex().count { (i, m) -> i != except && !m.isEgg && !m.isBadEgg && m.hp > 0 }

    /** Yellow's own Pikachu: the player's first, which follows them (IsThisPartyMonStarterPikachu: its species, trainer ID and name). */
    fun isWalkingPikachu(m: GbBoxMon): Boolean = game.cart.yellow && m.species == PIKACHU && isOwn(m)

    private fun intoPc(m: GbBoxMon): GbBoxMon {
        refuseIf(game.isMail(m.heldItem)) { tr("A Pokémon holding mail can't go in the PC") }
        refuseIf(isWalkingPikachu(m)) { tr("Your own Pikachu stays with you") }
        // A box keeps a Gen 1 Pokémon's level in a byte of its own, which a traded one's party record may not have.
        if (gen1) return GbBoxMon(game, m.struct.copyOf().also { it[3] = m.level.toByte() }, m.ot, m.nick, m.listed)
        if (m.isEgg) return m
        // RestorePPOfDepositedPokemon.
        val ups = m.ppBonuses
        return m.with(pp = IntArray(4) { i -> m.moves[i].let { mv -> if (mv == 0) 0 else game.ppWithBonus(mv, (ups shr (i * 2)) and 3) or (((ups shr (i * 2)) and 3) shl 6) } }, heal = true)
    }

    override fun landing(from: MonRef, to: MonRef): MonRef = when (to) {
        is MonRef.Party -> data.partyCount.let { n -> if (to.index < n) to else MonRef.Party(if (from is MonRef.Party) n - 1 else n) }
        is MonRef.Pc -> data.boxCountOf(to.at.box).let { n ->
            if (to.at.slot < n) to else MonRef.Pc(BoxSlot(to.at.box, if (from is MonRef.Pc && from.at.box == to.at.box) n - 1 else n))
        }
    }

    override fun move(from: MonRef, to: MonRef) {
        if (from == to) return
        val mon = requireNotNull(monAt(from)) { "nothing there" }
        refuseIf(mon.isBadEgg) { "nothing movable there" }
        val other = monAt(to)
        refuseIf(other?.isBadEgg == true) { "a Bad Egg sits there" }
        when {
            from is MonRef.Party && to is MonRef.Party -> writeParty(partyList().also { p ->
                if (other != null) { p[from.index] = other; p[to.index] = mon } else { p.removeAt(from.index); p += mon }
            })
            from is MonRef.Pc && to is MonRef.Pc -> if (from.at.box == to.at.box) writeBox(from.at.box, boxList(from.at.box).also { b ->
                if (other != null) { b[from.at.slot] = other; b[to.at.slot] = mon } else { b.removeAt(from.at.slot); b += mon }
            }) else {
                val a = boxList(from.at.box)
                val b = boxList(to.at.box)
                if (other != null) { a[from.at.slot] = other; b[to.at.slot] = mon } else { a.removeAt(from.at.slot); b += mon }
                writeBox(from.at.box, a)
                writeBox(to.at.box, b)
            }
            from is MonRef.Pc && to is MonRef.Party -> {
                val p = partyList()
                val b = boxList(from.at.box)
                if (other == null) {
                    refuseIf(p.size >= GbLayout.PARTY_SLOTS) { tr("Your party is full") }
                    b.removeAt(from.at.slot); p += mon
                } else {
                    refuseIf((mon.isEgg || mon.hp == 0) && aliveExcept(to.index) == 0) { tr("That's your last Pokémon able to battle") }
                    b[from.at.slot] = intoPc(other); p[to.index] = mon
                }
                writeParty(p)
                writeBox(from.at.box, b)
            }
            from is MonRef.Party && to is MonRef.Pc -> {
                val p = partyList()
                val b = boxList(to.at.box)
                refuseIf((other == null || other.isEgg || other.hp == 0) && aliveExcept(from.index) == 0) { tr("That's your last Pokémon able to battle") }
                val stored = intoPc(mon)
                if (other == null) { p.removeAt(from.index); b += stored } else { p[from.index] = other; b[to.at.slot] = stored }
                writeParty(p)
                writeBox(to.at.box, b)
            }
        }
    }

    override fun release(at: BoxSlot) {
        val mon = data.mon(at)
        require(!mon.isEmpty && !mon.isBadEgg) { "nothing to release at $at" }
        refuseIf(mon.isEgg) { tr("An egg can't be released") }
        refuseIf(isWalkingPikachu(mon)) { tr("Your own Pikachu stays with you") }
        writeBox(at.box, boxList(at.box).also { it.removeAt(at.slot) })
    }

    override fun sortBox(box: Int, by: BoxSort, name: (SaveMon) -> String) {
        val (bad, good) = boxList(box).partition { it.isBadEgg }
        writeBox(box, when (by) {
            BoxSort.DEX -> good.sortedWith(compareBy({ it.isEgg }, { it.species }, { -it.level }))
            BoxSort.LEVEL -> good.sortedWith(compareBy({ it.isEgg }, { -it.level }, { it.species }))
            BoxSort.NAME -> good.sortedWith(compareBy({ it.isEgg }, { name(it) }))
        } + bad)
    }

    // ---- Names ----

    override val canWriteNames: Boolean get() = true
    override fun nicknameMax(at: MonRef): Int = GbLayout.NAME - 1
    override val boxNameMax: Int get() = if (gen1) 0 else GbSaveData.BOX_NAME - 1
    override fun canWrite(text: String): Boolean = game.names.canWrite(text)
    override fun canWriteBoxName(text: String): Boolean = game.names.canWrite(text, box = true)

    override fun renameBox(box: Int, name: String) {
        require(!gen1 && box in 0 until l.boxCount)
        require(name.isNotBlank() && name.length <= boxNameMax && canWriteBoxName(name)) { "box name $name" }
        requireNotNull(game.names.encode(name, GbSaveData.BOX_NAME)).copyInto(work, l.boxNames + box * GbSaveData.BOX_NAME)
    }

    override fun isOwn(mon: SaveMon): Boolean = data.let { mon.otTid == it.trainerId && mon.otName == it.trainerName }

    override fun setNickname(at: MonRef, name: String) {
        val mon = editable(at)
        require(isOwn(mon)) { "only its OT renames it" }
        require(name.isNotBlank() && name.length <= nicknameMax(at) && canWrite(name)) { "name $name" }
        put(at, mon.with(nick = requireNotNull(game.names.encode(name))))
    }

    // ---- A Pokémon's page ----

    /** The level each Pokémon had in the file, by what tells it apart; carried along when an edit changes that. */
    private val floors = HashMap<Long, Int>().also { m ->
        val d = GbSaveData(game, original)
        for (b in l.boxCount - 1 downTo 0) for (i in 0 until d.boxCountOf(b)) d.mon(BoxSlot(b, i)).let { m[it.personality] = it.level }
        d.partyMons.forEach { m[it.mon.personality] = it.level }
    }

    private fun editable(at: MonRef): GbBoxMon {
        val mon = requireNotNull(monAt(at)) { "nothing at $at" }
        require(!mon.isBadEgg && !mon.isEgg) { "eggs and glitch Pokémon aren't edited" }
        return mon
    }

    private fun put(at: MonRef, mon: GbBoxMon) {
        val before = monAt(at)
        if (before != null && before.personality != mon.personality) floors[before.personality]?.let { floors.getOrPut(mon.personality) { it } }
        when (at) {
            is MonRef.Party -> writeParty(partyList().also { it[at.index] = mon })
            is MonRef.Pc -> writeBox(at.at.box, boxList(at.at.box).also { it[at.at.slot] = mon })
        }
    }

    override fun levelAsRead(at: MonRef): Int = monAt(at)?.let { floors[it.personality]?.coerceAtMost(it.level) ?: it.level } ?: 1

    override fun setLevel(at: MonRef, level: Int) {
        val mon = editable(at)
        require(level in levelAsRead(at)..100) { "level $level" }
        put(at, mon.with(exp = game.expForLevel(mon.species, level)))
    }

    /** The DVs of Attack, Defense, Speed and Special ([ivs] in the stats' order); HP's follows from them. */
    override fun setIvs(at: MonRef, ivs: IntArray) {
        val mon = editable(at)
        require(ivs.size == 6 && (1..4).all { ivs[it] in 0..15 }) { "DVs ${ivs.toList()}" }
        val dvs = ((ivs[1] shl 4) or ivs[2]) to ((ivs[3] shl 4) or ivs[4])
        refuseIf(mon.species == game.unown && gbUnownLetter(dvs.first, dvs.second) != mon.unownLetter) { tr("That would make it another letter") }
        put(at, mon.with(dvs = dvs))
    }

    /** Stat experience: HP, Attack, Defense, Speed, Special. */
    override fun setEvs(at: MonRef, evs: IntArray) {
        val mon = editable(at)
        require(evs.size == 6 && evs.all { it in 0..0xFFFF }) { "stat experience ${evs.toList()}" }
        put(at, mon.with(statExp = evs.copyOf(5)))
    }

    override fun setFriendship(at: MonRef, value: Int) {
        val mon = editable(at)
        require(!gen1 && value in 0..255) { "friendship $value" }
        put(at, mon.with(friendship = value))
    }

    /**
     * Gen 2's DVs decide whether a Pokémon is shiny and its gender (and Unown's letter): the nearest DVs that give what's asked
     * and keep the rest of it.
     */
    override fun reroll(at: MonRef, nature: Int?, shiny: Boolean?, gender: Gen3Gender?, abilityNum: Int?) {
        val mon = editable(at)
        require(!gen1 && nature == null && abilityNum == null) { "not in these games" }
        val ratio = game.genderRatio(mon.species)
        val wantShiny = shiny ?: mon.isShiny
        val wantGender = gender ?: mon.gender
        val now = mon.ivs
        val best = (0..0xFFFF).filter { v ->
            val a = v shr 8; val b = v and 0xFF
            gen2Shiny(a, b) == wantShiny && gbGender(ratio, a, b) == wantGender && (mon.species != game.unown || gbUnownLetter(a, b) == mon.unownLetter)
        }.minByOrNull { v -> gbDvs(v shr 8, v and 0xFF).let { d -> (1..4).sumOf { (d[it] - now[it]) * (d[it] - now[it]) } } }
            ?: throw SaveEditRefused(tr("No Pokémon like that can exist"))
        put(at, mon.with(dvs = (best shr 8) to (best and 0xFF)))
    }

    override fun learnable(at: MonRef): Set<Int> = monAt(at)?.let { game.learnable(it.species, it.level) } ?: emptySet()
    override fun eggMoves(at: MonRef): Set<Int>? = monAt(at)?.let { game.eggMoves(it.species) }

    override fun setMoves(at: MonRef, moves: List<Int>) {
        val mon = editable(at)
        require(moves.size in 1..4 && moves.all { it > 0 && game.basePp(it) > 0 } && moves.toSet().size == moves.size) { "moves $moves" }
        val known = mon.moves
        val learnable by lazy { game.learnable(mon.species, mon.level) }
        require(moves.all { it in known || it in learnable }) { "a move ${mon.species} can't learn" }
        val ids = IntArray(4)
        val pp = IntArray(4)
        moves.forEachIndexed { i, m ->
            ids[i] = m
            val was = known.indexOf(m)
            pp[i] = if (was >= 0) mon.pp[was] or (((mon.ppBonuses shr (was * 2)) and 3) shl 6) else game.basePp(m)
        }
        put(at, mon.with(moves = ids, pp = pp))
    }

    override val canEditItems: Boolean get() = !gen1

    /** What the bag has that the PACK's GIVE hands over. Mail needs a letter written, so it isn't among them. */
    override fun holdable(): List<Int> = if (gen1) emptyList() else listOf(PocketKind.ITEMS, PocketKind.BALLS)
        .flatMap { k -> readPocket(k).map { it.item } }.filter { !game.isMail(it) }.distinct()

    override fun setHeldItem(at: MonRef, item: Int) {
        val mon = editable(at)
        if (item == mon.heldItem) return
        refuseIf(game.isMail(mon.heldItem)) { tr("Mail stays with its letter") }
        require(item == 0 || item in holdable()) { "item $item isn't in the bag" }
        val before = work.copyOf()
        if (item != 0) takeOne(item)
        if (mon.heldItem != 0 && !addOne(mon.heldItem)) {
            before.copyInto(work)
            throw SaveEditRefused(tr("The bag has no room for it"))
        }
        put(at, mon.with(heldItem = item))
    }

    private fun takeOne(item: Int) {
        val k = requireNotNull(game.pocketOf(item))
        val s = readPocket(k)
        val i = s.indexOfFirst { it.item == item }
        writePocket(k, if (s[i].quantity > 1) s.toMutableList().also { it[i] = ItemStack(item, s[i].quantity - 1) } else s.filterIndexed { j, _ -> j != i })
    }

    private fun addOne(item: Int): Boolean {
        val k = game.pocketOf(item) ?: return false
        val s = readPocket(k)
        val i = s.indexOfFirst { it.item == item && it.quantity < MAX_STACK }
        if (i < 0 && s.size >= slotsOf(k)) return false
        writePocket(k, if (i >= 0) s.toMutableList().also { it[i] = ItemStack(item, s[i].quantity + 1) } else s + ItemStack(item, 1))
        return true
    }

    // ---- What a trade puts in or takes out ----

    /** Puts a traded-in Pokémon at [at]: in place of one there, or last. */
    fun putIncoming(at: MonRef, mon: GbBoxMon) {
        when (at) {
            is MonRef.Party -> writeParty(partyList().also { p -> if (at.index < p.size) p[at.index] = mon else p += mon })
            is MonRef.Pc -> writeBox(at.at.box, boxList(at.at.box).also { b -> val m = intoPc(mon); if (at.at.slot < b.size) b[at.at.slot] = m else b += m })
        }
    }

    internal fun returnToBag(item: Int): Boolean = addOne(item)

    internal fun takeOut(at: MonRef) {
        when (at) {
            is MonRef.Party -> writeParty(partyList().also { it.removeAt(at.index) })
            is MonRef.Pc -> writeBox(at.at.box, boxList(at.at.box).also { it.removeAt(at.at.slot) })
        }
    }

    /** An event flag as the game's scripts check it. */
    internal fun event(flag: Int): Boolean = u8(work, l.events + flag / 8) shr (flag % 8) and 1 != 0
    /** Gen 2's Time Capsule is open: BILL has been met (his event is cleared then), and not today. */
    internal val timeCapsuleOpen: Boolean get() = gen1 || (!event(EVENT_MET_BILL) && u8(work, l.dailyFlags) and DAILY_TIME_CAPSULE == 0)
    /** The Cable Club trades: with the Pokédex in Gen 1, once ELM has the egg in Gen 2. */
    internal val cableClubOpen: Boolean get() = event(if (gen1) EVENT_GOT_POKEDEX else EVENT_GAVE_EGG)

    // ---- The bag ----

    private fun slotsOf(k: PocketKind) = when (k) { PocketKind.ITEMS -> l.itemSlots; PocketKind.KEY -> 25; PocketKind.BALLS -> 12; else -> 57 }
    private fun offsetOf(k: PocketKind) = when (k) { PocketKind.ITEMS -> l.items; PocketKind.KEY -> l.keyItems; else -> l.balls }

    private fun readPocket(k: PocketKind): List<ItemStack> {
        if (k == PocketKind.TMHM) return TM_ITEMS.withIndex().mapNotNull { (i, item) -> u8(work, l.tmsHms + i).takeIf { it > 0 }?.let { ItemStack(item, it) } }
        val o = offsetOf(k)
        val n = u8(work, o).coerceAtMost(slotsOf(k))
        return (0 until n).map { if (k == PocketKind.KEY) ItemStack(u8(work, o + 1 + it), 1) else ItemStack(u8(work, o + 1 + it * 2), u8(work, o + 2 + it * 2)) }
    }

    private fun writePocket(k: PocketKind, s: List<ItemStack>) {
        if (k == PocketKind.TMHM) {
            TM_ITEMS.forEachIndexed { i, item -> work[l.tmsHms + i] = (s.firstOrNull { it.item == item }?.quantity ?: 0).toByte() }
            return
        }
        require(k != PocketKind.KEY && s.size <= slotsOf(k))
        val o = offsetOf(k)
        work[o] = s.size.toByte()
        s.forEachIndexed { i, it -> work[o + 1 + i * 2] = it.item.toByte(); work[o + 2 + i * 2] = it.quantity.toByte() }
        work[o + 1 + s.size * 2] = 0xFF.toByte()
    }

    override val pockets: List<SavePocket> get() =
        (if (gen1) listOf(PocketKind.ITEMS) else listOf(PocketKind.ITEMS, PocketKind.BALLS, PocketKind.KEY, PocketKind.TMHM)).map { SavePocket(it, slotsOf(it), readPocket(it)) }
    override fun stackMax(kind: PocketKind, item: Int): Int = if (kind == PocketKind.KEY || game.fixedItem(item)) 1 else MAX_STACK
    override fun fixedStack(kind: PocketKind, item: Int): Boolean = game.fixedItem(item)
    override fun addable(kind: PocketKind): List<Int> = if (kind == PocketKind.KEY) emptyList() else game.addable(kind)
    override fun tmMove(item: Int): Int? = game.machineMove(item)

    override fun setQuantity(kind: PocketKind, index: Int, quantity: Int) {
        val s = readPocket(kind)
        require(index in s.indices) { "no stack $index in $kind" }
        require(!fixedStack(kind, s[index].item)) { "item ${s[index].item} stays" }
        require(quantity in 0..stackMax(kind, s[index].item)) { "$quantity of item ${s[index].item}" }
        writePocket(kind, if (quantity == 0) s.filterIndexed { i, _ -> i != index } else s.toMutableList().also { it[index] = ItemStack(s[index].item, quantity) })
    }

    override fun addItem(kind: PocketKind, item: Int, quantity: Int) {
        require(item in addable(kind) && quantity in 1..stackMax(kind, item)) { "$quantity of item $item in $kind" }
        val s = readPocket(kind)
        require(s.none { it.item == item }) { "$item is in the bag already" }
        require(s.size < slotsOf(kind)) { "$kind is full" }
        writePocket(kind, s + ItemStack(item, quantity))
    }

    // ---- The trainer ----

    /** Gen 1 keeps it in decimal digits, two a byte. */
    override val money: Long get() = if (gen1) (0 until 3).fold(0L) { a, i -> u8(work, l.money + i).let { a * 100 + (it shr 4) * 10 + (it and 0xF) } }
        else (u8(work, l.money).toLong() shl 16) or be16(work, l.money + 1).toLong()
    override val maxMoney: Long get() = MAX_MONEY
    override fun setMoney(amount: Long) {
        require(amount in 0..MAX_MONEY) { "money $amount" }
        val n = amount.toInt()
        for (i in 0 until 3) work[l.money + i] = if (gen1) (n / intArrayOf(10000, 100, 1)[i] % 100).let { (it / 10 shl 4) or it % 10 }.toByte() else (n shr (16 - 8 * i)).toByte()
    }
    override val badges: Pair<Int, Int> get() = (0 until l.badgeBytes).sumOf { u8(work, l.badges + it).countOneBits() } to l.badgeBytes * 8
    override val playTime: String get() = "${if (gen1) u8(work, l.playHours) else be16(work, l.playHours)}:${u8(work, l.playMinutes).toString().padStart(2, '0')}"

    // ---- The Pokédex ----

    private fun bit(off: Int, n: Int) = u8(work, off + n / 8) shr (n % 8) and 1 != 0
    private fun setBit(off: Int, n: Int) { work[off + n / 8] = (u8(work, off + n / 8) or (1 shl (n % 8))).toByte() }

    override val dex: DexSummary get() {
        val all = 1..game.speciesCount
        return DexSummary(null, 0, 0, all.count { bit(l.seen, it - 1) }, all.count { bit(l.caught, it - 1) }, true)
    }
    fun caughtInDex(species: Int): Boolean = species in 1..game.speciesCount && bit(l.caught, species - 1)

    /** SetSeenAndCaughtMon, and Unown's letter in its own list. */
    internal fun registerCaught(mon: GbBoxMon) {
        if (mon.isEgg || mon.isBadEgg || mon.isEmpty) return
        mark(mon.species, caught = true, letter = mon.unownLetter)
    }

    private fun mark(species: Int, caught: Boolean, letter: Int) {
        setBit(l.seen, species - 1)
        if (caught) setBit(l.caught, species - 1)
        if (gen1 || species != game.unown) return
        // The Pokédex draws the letter seen first; the caught ones are listed in the order they came.
        if (u8(work, l.firstUnown) == 0) work[l.firstUnown] = letter.toByte()
        if (caught) for (i in 0 until UNOWN_LETTERS) when (u8(work, l.unownDex + i)) {
            letter -> return
            0 -> { work[l.unownDex + i] = letter.toByte(); return }
        }
    }

    override fun registerOwned() {
        partyList().forEach(::registerCaught)
        for (b in 0 until l.boxCount) boxList(b).forEach(::registerCaught)
    }

    override fun markAllDex(caught: Boolean) {
        for (s in 1..game.speciesCount) if (!(if (caught) bit(l.caught, s - 1) else bit(l.seen, s - 1))) mark(s, caught, letter = 1)
    }

    companion object {
        const val MAX_MONEY = 999_999L
        private const val MAX_STACK = 99
        private const val PIKACHU = 25
        private const val UNOWN_LETTERS = 26
        private const val EVENT_GOT_POKEDEX = 0x25
        private const val EVENT_GAVE_EGG = 0x1F
        private const val EVENT_MET_BILL = 0x712
        private const val DAILY_TIME_CAPSULE = 0x08
        private val TM_ITEMS get() = com.pokedaisy.app.companion.data.gen2TmItemsCrystal
    }
}
