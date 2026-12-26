package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.Gen4Text
import com.pokedaisy.app.companion.i18n.tr
import kotlin.random.Random

/**
 * A 3DS save's working copy, by the DS editors' rules ([Gen5SaveEditor]): every value one the game could hold. X, Y, Omega
 * Ruby and Alpha Sapphire are written; Sun, Moon and the Ultra games sign their save ([Gen6SaveFile.withData]), so theirs is
 * read only ([writable]) and every change is refused.
 */
class Gen6SaveEditor(val file: Gen6SaveFile, val game: Gen6GameData) : MonSaveEditor, TrainerBagEditor {
    private val work = file.bytes.copyOf()
    private val l: Gen6Layout get() = file.layout

    init { require(game.layout == file.layout) { "another game's save" } }

    val writable: Boolean get() = !l.gen7

    private fun refuseIf(condition: Boolean, why: () -> String) { if (condition) throw SaveEditRefused(why()) }
    private fun changing() = refuseIf(!writable) { tr("This game's save can only be looked at") }

    override val data: Gen6SaveData get() = Gen6SaveData(game, work)
    override val changed: Boolean get() = !work.contentEquals(file.bytes)
    override fun fresh(): Gen6SaveEditor = Gen6SaveEditor(file, game)
    override fun build(): ByteArray = file.withData(work)
    override fun snapshot() = EditorSnapshot(listOf(work.copyOf()))
    override fun restore(snapshot: EditorSnapshot) { snapshot.parts[0].copyInto(work) }

    private fun putRecord(at: BoxSlot, record: ByteArray) {
        require(record.size == Gen6BoxMon.SIZE)
        record.copyInto(work, data.recordOff(at))
    }
    private fun record(at: BoxSlot): ByteArray = data.recordOff(at).let { work.copyOfRange(it, it + Gen6BoxMon.SIZE) }

    // ---- Names ----

    override val canWriteNames: Boolean get() = writable
    override val canEditItems: Boolean get() = writable
    /** Six for a Japanese, Korean or Chinese Pokémon, twelve for the others. */
    override fun nicknameMax(at: MonRef): Int = if (monAt(at)?.language in SHORT_NAMES) 6 else Gen6BoxMon.NAME_MAX
    override val boxNameMax: Int get() = 14
    override fun canWrite(text: String): Boolean = Gen4Text.encode(text) != null

    override fun renameBox(box: Int, name: String) {
        changing()
        require(box in 0 until l.boxCount)
        require(name.isNotBlank() && name.length <= boxNameMax && canWrite(name)) { "box name $name" }
        Gen6BoxMon.putText(work, l.boxNames + Gen6Layout.BOX_NAME_BYTES * box, name, Gen6Layout.BOX_NAME_BYTES / 2)
    }

    override fun isOwn(mon: SaveMon): Boolean {
        val d = data
        return mon.otTid == d.trainerId && mon.otSid == d.secretId && mon.otName == d.trainerName
    }

    override fun setNickname(at: MonRef, name: String) {
        val (mon, _) = editable(at)
        require(isOwn(mon)) { "only its OT renames it" }
        require(name.isNotBlank() && name.length <= nicknameMax(at) && canWrite(name)) { "name $name" }
        put(at, mon.withChanges(nickname = name, nicknamed = name != game.speciesName(mon.species)))
    }

    // ---- The party ----

    private val countAt: Int get() = l.party + 6 * Gen6BoxMon.PARTY_SIZE
    private val partyCount: Int get() = data.partyCount
    private fun partyOff(i: Int) = l.party + i * Gen6BoxMon.PARTY_SIZE
    private fun partyBytes(i: Int) = work.copyOfRange(partyOff(i), partyOff(i) + Gen6BoxMon.PARTY_SIZE)
    private val extSize = Gen6BoxMon.PARTY_SIZE - Gen6BoxMon.SIZE

    override fun monAt(at: MonRef): Gen6BoxMon? = data.mon(at)?.first

    private fun aliveExcept(except: Int): Int = data.partyMons.withIndex().count { (i, p) -> i != except && !p.mon.isEgg && !p.mon.isBadEgg && p.hp > 0 }

    /** Writes [record] as party slot [index]: no status, its level and stats, full HP; [keep] keeps a party Pokémon's own. */
    private fun writePartyMon(index: Int, record: ByteArray, keep: ByteArray? = null) {
        val mon = Gen6BoxMon.read(record, 0, game)
        val ext = if (keep != null) Gen6BoxMon.crypt(keep, Gen6BoxMon.SIZE, extSize, u32(keep, 0)) else ByteArray(extSize)
        val level = mon.level.coerceIn(1, 100)
        val stats = game.stats(mon, level)
        val hp = u16(ext, 8)
        val oldMax = u16(ext, 0x0A)
        ext[4] = level.toByte()
        putU16(ext, 8, when {
            keep == null || (hp == 0 && oldMax == 0) -> stats[0]
            hp == 0 -> 0
            else -> (hp + stats[0] - oldMax).coerceIn(1, stats[0])
        })
        for (i in 0 until 6) putU16(ext, 0x0A + i * 2, stats[i])
        record.copyInto(work, partyOff(index))
        Gen6BoxMon.crypt(ext, 0, extSize, mon.constant).copyInto(work, partyOff(index) + Gen6BoxMon.SIZE)
    }

    /** The party's rest moved up, the last slot cleared, the count down. */
    private fun removePartyMon(index: Int) {
        val count = partyCount
        for (i in index until count - 1) work.copyInto(work, partyOff(i), partyOff(i + 1), partyOff(i + 1) + Gen6BoxMon.PARTY_SIZE)
        Gen6BoxMon.emptyRecord().copyInto(work, partyOff(count - 1))
        Gen6BoxMon.crypt(ByteArray(extSize), 0, extSize, 0).copyInto(work, partyOff(count - 1) + Gen6BoxMon.SIZE)
        work[countAt] = (count - 1).toByte()
    }

    override fun move(from: MonRef, to: MonRef) {
        if (from == to) return
        changing()
        when {
            from is MonRef.Pc && to is MonRef.Pc -> {
                val a = data.mon(from.at)
                val b = data.mon(to.at)
                refuseIf(a.isEmpty || a.isBadEgg) { "nothing movable there" }
                refuseIf(!b.isEmpty && b.isBadEgg) { "a Bad Egg sits there" }
                val ra = record(from.at)
                putRecord(from.at, record(to.at))
                putRecord(to.at, ra)
            }
            from is MonRef.Party && to is MonRef.Party -> {
                val count = partyCount
                refuseIf(from.index >= count) { "nothing there" }
                val target = to.index.coerceAtMost(count - 1)
                if (target == from.index) return
                val a = partyBytes(from.index)
                partyBytes(target).copyInto(work, partyOff(from.index))
                a.copyInto(work, partyOff(target))
            }
            from is MonRef.Pc && to is MonRef.Party -> {
                val mon = data.mon(from.at)
                refuseIf(mon.isEmpty || mon.isBadEgg) { "nothing movable there" }
                val count = partyCount
                if (to.index >= count) {
                    refuseIf(count >= 6) { tr("Your party is full") }
                    writePartyMon(count, record(from.at))
                    work[countAt] = (count + 1).toByte()
                    putRecord(from.at, Gen6BoxMon.emptyRecord())
                } else {
                    refuseIf(mon.isEgg && aliveExcept(to.index) == 0) { tr("That's your last Pokémon able to battle") }
                    val boxed = partyBytes(to.index).copyOf(Gen6BoxMon.SIZE)
                    writePartyMon(to.index, record(from.at))
                    putRecord(from.at, boxed)
                }
            }
            from is MonRef.Party && to is MonRef.Pc -> {
                requireNotNull(data.partyMons.getOrNull(from.index)) { "nothing there" }
                val target = data.mon(to.at)
                refuseIf(!target.isEmpty && target.isBadEgg) { "a Bad Egg sits there" }
                refuseIf((target.isEmpty || target.isEgg) && aliveExcept(from.index) == 0) { tr("That's your last Pokémon able to battle") }
                val boxed = partyBytes(from.index).copyOf(Gen6BoxMon.SIZE)
                if (target.isEmpty) removePartyMon(from.index) else writePartyMon(from.index, record(to.at))
                putRecord(to.at, boxed)
            }
        }
    }

    override fun release(at: BoxSlot) {
        changing()
        val mon = data.mon(at)
        require(!mon.isEmpty && !mon.isBadEgg) { "nothing to release at $at" }
        refuseIf(mon.isEgg) { tr("An egg can't be released") }
        putRecord(at, Gen6BoxMon.emptyRecord())
    }

    override fun sortBox(box: Int, by: BoxSort, name: (SaveMon) -> String) {
        changing()
        val slots = (0 until Gen6Layout.BOX_SLOTS).map { BoxSlot(box, it) }
        val (good, bad) = slots.map { record(it) to data.mon(it) }.filter { !it.second.isEmpty }.partition { !it.second.isBadEgg }
        val order = when (by) {
            BoxSort.DEX -> good.sortedWith(compareBy({ it.second.isEgg }, { it.second.species }, { -it.second.level }))
            BoxSort.LEVEL -> good.sortedWith(compareBy({ it.second.isEgg }, { -it.second.level }, { it.second.species }))
            BoxSort.NAME -> good.sortedWith(compareBy({ it.second.isEgg }, { name(it.second) }))
        } + bad
        slots.forEachIndexed { i, at -> putRecord(at, order.getOrNull(i)?.first ?: Gen6BoxMon.emptyRecord()) }
    }

    // ---- A Pokémon's page ----

    private fun editable(at: MonRef): Pair<Gen6BoxMon, Int> {
        changing()
        val (mon, level) = requireNotNull(data.mon(at)) { "nothing at $at" }
        require(!mon.isBadEgg && !mon.isEgg) { "eggs and Bad Eggs aren't edited" }
        return mon to level
    }

    private fun put(at: MonRef, record: ByteArray) {
        when (at) {
            is MonRef.Pc -> putRecord(at.at, record)
            is MonRef.Party -> writePartyMon(at.index, record, keep = partyBytes(at.index))
        }
    }

    override fun levelAsRead(at: MonRef): Int {
        val mon = monAt(at) ?: return 1
        val read = Gen6SaveData(game, file.bytes)
        fun same(o: SaveMon) = !o.isEmpty && o.sameAs(mon) && (o as Gen6BoxMon).constant == mon.constant
        val was = read.partyMons.map { it.mon }.firstOrNull(::same)
            ?: (0 until read.boxCount).asSequence().flatMap { read.boxMons(it) }.firstOrNull(::same)
        return was?.level ?: mon.level
    }

    override fun setLevel(at: MonRef, level: Int) {
        val (mon, _) = editable(at)
        require(level in levelAsRead(at)..100) { "level $level" }
        put(at, mon.withChanges(exp = game.expForLevel(mon.species, level)))
    }

    override fun setIvs(at: MonRef, ivs: IntArray) {
        val (mon, _) = editable(at)
        require(ivs.size == 6 && ivs.all { it in 0..Gen3StatLimits.IV_MAX }) { "IVs ${ivs.toList()}" }
        put(at, mon.withChanges(ivs = ivs))
    }

    override fun setEvs(at: MonRef, evs: IntArray) {
        val (mon, _) = editable(at)
        require(evs.size == 6 && evs.all { it in 0..Gen6BoxMon.EV_MAX } && evs.sum() <= Gen3StatLimits.EV_TOTAL) { "EVs ${evs.toList()}" }
        put(at, mon.withChanges(evs = evs))
    }

    override fun setFriendship(at: MonRef, value: Int) {
        val (mon, _) = editable(at)
        require(value in 0..255) { "friendship $value" }
        put(at, mon.withChanges(friendship = value))
    }

    /**
     * The 3DS games keep each of these on its own, so only a change of shininess needs a new personality. The encryption
     * constant stays: it decides Wurmple's branch and other marks. One caught in an older game got its nature, gender and
     * ability from its personality there, so none of it changes.
     */
    override fun reroll(at: MonRef, nature: Int?, shiny: Boolean?, gender: Gen3Gender?, abilityNum: Int?) {
        val (mon, _) = editable(at)
        require(nature == null || nature in 0..24) { "nature $nature" }
        val abilities = game.abilities(mon.species, mon.form)
        require(abilityNum == null || abilityNum in abilities.indices) { "ability $abilityNum" }
        val newNature = nature?.takeIf { it != mon.nature }
        val newGender = gender?.takeIf { it != mon.gender }
        val newShiny = shiny?.takeIf { it != mon.isShiny }
        val newAbility = abilityNum?.takeIf { abilities[it] != mon.ability }
        if (newNature == null && newGender == null && newShiny == null && newAbility == null) return
        refuseIf(mon.fromOlderGame) { tr("It came from an older game, where these can't change") }
        refuseIf(newGender != null && (newGender == Gen3Gender.GENDERLESS || !game.hasBothGenders(mon.species))) { tr("No Pokémon like that can exist") }
        refuseIf(newAbility != null && mon.hiddenAbility) { tr("No Pokémon like that can exist") }
        put(at, mon.withChanges(
            nature = newNature, gender = newGender,
            // Meowstic's two forms are its genders.
            form = if (newGender != null && mon.species == MEOWSTIC) (if (newGender == Gen3Gender.FEMALE) 1 else 0) else null,
            ability = newAbility?.let { abilities[it] }, abilitySlot = newAbility?.let { it + 1 },
            personality = newShiny?.let { personality(mon.otId, it) },
        ))
    }

    private fun personality(otId: Long, shiny: Boolean, random: Random = Random.Default): Long {
        val ids = ((otId shr 16) xor otId) and 0xFFFF
        while (true) {
            val low = random.nextInt(0x10000).toLong()
            val high = if (shiny) (ids xor low xor random.nextInt(16).toLong()) and 0xFFFF else random.nextInt(0x10000).toLong()
            val p = (high shl 16) or low
            if (p != 0L && Gen6BoxMon.shiny(p, otId) == shiny) return p
        }
    }

    /** Its level-up moves and machines, and the moves it came with, which the Move Reminder gives back. */
    override fun learnable(at: MonRef): Set<Int> = data.mon(at)?.let { (mon, level) ->
        game.learnable(mon.species, mon.form, level) + mon.relearnMoves.filter { it != 0 }
    } ?: emptySet()

    override fun setMoves(at: MonRef, moves: List<Int>) {
        val (mon, _) = editable(at)
        require(moves.size in 1..4 && moves.all { it > 0 && game.basePp(it) > 0 } && moves.toSet().size == moves.size) { "moves $moves" }
        val known = mon.moves
        val learnable by lazy { learnable(at) }
        require(moves.all { it in known || it in learnable }) { "a move ${mon.species} can't learn" }
        val ids = IntArray(4)
        val pp = IntArray(4)
        val ups = IntArray(4)
        moves.forEachIndexed { i, m ->
            ids[i] = m
            val was = known.indexOf(m)
            pp[i] = if (was >= 0) mon.pp[was] else game.basePp(m)
            if (was >= 0) ups[i] = (mon.ppBonuses shr (was * 2)) and 3
        }
        put(at, mon.withChanges(moves = ids, pp = pp, ppUps = ups))
    }

    // ---- What a trade puts in or takes out ----

    /** [mon] as this save's trainer receives it. An Egg gets its trainer as it hatches. */
    fun received(mon: Gen6BoxMon): ByteArray {
        if (mon.isEgg) return mon.encode()
        val d = data
        return mon.withChanges(trainer = Gen6BoxMon.Trainer(
            d.trainerId.toLong() or (d.secretId.toLong() shl 16), d.trainerName, d.female, d.region, d.country,
            game.firstFriendship(mon.species, mon.form),
        ))
    }

    fun partyRecord(index: Int): ByteArray? = if (index < partyCount) partyBytes(index) else null

    /** Puts a traded-in [record] at [at] (a party slot past the last = the end of the party); [partyMon] = its party bytes. */
    fun putIncoming(at: MonRef, record: ByteArray, partyMon: ByteArray? = null) {
        changing()
        when (at) {
            is MonRef.Pc -> putRecord(at.at, record)
            is MonRef.Party -> {
                val count = partyCount
                if (at.index >= count) {
                    refuseIf(count >= 6) { tr("Your party is full") }
                    writePartyMon(count, record, partyMon)
                    work[countAt] = (count + 1).toByte()
                } else writePartyMon(at.index, record, partyMon)
            }
        }
    }

    internal fun returnToBag(item: Int): Boolean = addOne(item)

    fun takeOut(at: MonRef) {
        changing()
        when (at) {
            is MonRef.Pc -> putRecord(at.at, Gen6BoxMon.emptyRecord())
            is MonRef.Party -> removePartyMon(at.index)
        }
    }

    // ---- The bag ----

    /** [cart]: the pocket's number in the cart's item records. */
    private class Pocket(val kind: PocketKind, val off: Int, val slots: Int, val cart: Int)

    private val pocketList: List<Pocket> = when (l) {
        Gen6Layout.XY -> listOf(
            Pocket(PocketKind.ITEMS, 0x400, 400, 0), Pocket(PocketKind.MEDICINE, 0xD68, 64, 1), Pocket(PocketKind.TMHM, 0xBC0, 106, 2),
            Pocket(PocketKind.BERRIES, 0xE68, 72, 3), Pocket(PocketKind.KEY, 0xA40, 96, 4),
        )
        Gen6Layout.ORAS -> listOf(
            Pocket(PocketKind.ITEMS, 0x400, 400, 0), Pocket(PocketKind.MEDICINE, 0xD70, 64, 1), Pocket(PocketKind.TMHM, 0xBC0, 108, 2),
            Pocket(PocketKind.BERRIES, 0xE70, 72, 3), Pocket(PocketKind.KEY, 0xA40, 96, 4),
        )
        Gen6Layout.SM -> listOf(
            Pocket(PocketKind.ITEMS, 0x000, 430, 0), Pocket(PocketKind.MEDICINE, 0xB48, 64, 1), Pocket(PocketKind.TMHM, 0x998, 108, 2),
            Pocket(PocketKind.BERRIES, 0xC48, 72, 3), Pocket(PocketKind.KEY, 0x6B8, 184, 4),
        )
        Gen6Layout.USUM -> listOf(
            Pocket(PocketKind.ITEMS, 0x000, 427, 0), Pocket(PocketKind.MEDICINE, 0xB74, 60, 1), Pocket(PocketKind.TMHM, 0x9C4, 108, 2),
            Pocket(PocketKind.BERRIES, 0xC64, 67, 3), Pocket(PocketKind.KEY, 0x6AC, 198, 4),
        )
    }

    private fun pocketFor(kind: PocketKind) = pocketList.first { it.kind == kind }

    /** Gen 6 keeps an item and its count in 16 bits each; Gen 7 in ten bits each of one word. */
    private fun slots(p: Pocket): MutableList<IntArray> = MutableList(p.slots) { i ->
        val o = p.off + i * 4
        if (l.gen7) u32(work, o).toInt().let { intArrayOf(it and 0x3FF, (it ushr 10) and 0x3FF) } else intArrayOf(u16(work, o), u16(work, o + 2))
    }

    private fun writeSlots(p: Pocket, s: List<IntArray>) {
        changing()
        s.forEachIndexed { i, (id, q) -> putU16(work, p.off + i * 4, id); putU16(work, p.off + i * 4 + 2, q) }
    }

    private fun compact(s: MutableList<IntArray>) {
        val kept = s.filter { it[0] != 0 && it[1] > 0 }
        for (i in s.indices) s[i] = kept.getOrNull(i) ?: intArrayOf(0, 0)
    }

    override fun holdable(): List<Int> = pocketList.filter { it.kind != PocketKind.KEY && it.kind != PocketKind.TMHM }
        .flatMap { p -> slots(p).filter { it[0] != 0 && it[1] > 0 }.map { it[0] } }.distinct()

    /** The pocket the game files [item] in. */
    private fun pocketForItem(item: Int): Pocket? = game.pocketOf(item)?.let { c -> pocketList.firstOrNull { it.cart == c } }

    private fun takeOne(item: Int): Boolean {
        val p = pocketList.firstOrNull { p -> slots(p).any { it[0] == item && it[1] > 0 } } ?: return false
        val s = slots(p)
        val slot = s.first { it[0] == item && it[1] > 0 }
        if (--slot[1] == 0) { slot[0] = 0; compact(s) }
        writeSlots(p, s)
        return true
    }

    private fun addOne(item: Int): Boolean {
        val p = pocketForItem(item) ?: return false
        val s = slots(p)
        val have = s.firstOrNull { it[0] == item && it[1] > 0 }
        if (have != null && have[1] >= stackMax(p.kind, item)) return false
        val slot = have ?: s.firstOrNull { it[0] == 0 || it[1] == 0 } ?: return false
        if (have == null) { slot[0] = item; slot[1] = 1 } else slot[1]++
        writeSlots(p, s)
        return true
    }

    override fun setHeldItem(at: MonRef, item: Int) {
        val (mon, _) = editable(at)
        if (item == mon.heldItem) return
        require(item == 0 || item in holdable()) { "item $item isn't in the bag" }
        val before = work.copyOf()
        if (item != 0 && !takeOne(item)) { before.copyInto(work); throw IllegalArgumentException("item $item isn't in the bag") }
        if (mon.heldItem != 0 && !addOne(mon.heldItem)) {
            before.copyInto(work)
            throw SaveEditRefused(tr("The bag has no room for it"))
        }
        put(at, mon.withChanges(heldItem = item))
    }

    override val money: Long get() = data.money
    override val maxMoney: Long get() = MAX_MONEY
    override val badges: Pair<Int, Int>? get() = data.badges
    override val playTime: String? get() = data.playTime

    override fun setMoney(amount: Long) {
        changing()
        require(amount in 0..MAX_MONEY) { "money $amount" }
        putU32(work, l.money, amount)
    }

    override val pockets: List<SavePocket> get() = pocketList.map { p ->
        SavePocket(p.kind, p.slots, slots(p).filter { it[0] != 0 && it[1] > 0 }.map { ItemStack(it[0], it[1]) })
    }

    override fun stackMax(kind: PocketKind, item: Int): Int = if (kind == PocketKind.TMHM || kind == PocketKind.KEY) 1 else 999
    override fun fixedStack(kind: PocketKind, item: Int): Boolean = kind == PocketKind.KEY || isHm(item)
    private fun isHm(item: Int) = item in 420..427 || item == 737

    override fun addable(kind: PocketKind): List<Int> {
        if (kind == PocketKind.KEY || !writable) return emptyList()
        val cart = pocketFor(kind).cart
        return (1 until game.itemCount).filter { game.pocketOf(it) == cart && !isHm(it) && it != PRETTY_WING && (kind != PocketKind.TMHM || game.tmMove(it) != null) }
    }

    override fun tmMove(item: Int): Int? = game.tmMove(item)

    override fun setQuantity(kind: PocketKind, index: Int, quantity: Int) {
        val p = pocketFor(kind)
        val s = slots(p)
        val filled = s.filter { it[0] != 0 && it[1] > 0 }
        require(index in filled.indices) { "no stack $index in $kind" }
        val slot = filled[index]
        require(!fixedStack(kind, slot[0])) { "item ${slot[0]} stays" }
        if (quantity == 0) {
            slot[0] = 0; slot[1] = 0
            compact(s)
        } else {
            require(quantity in 1..stackMax(kind, slot[0])) { "$quantity of item ${slot[0]}" }
            slot[1] = quantity
        }
        writeSlots(p, s)
    }

    override fun addItem(kind: PocketKind, item: Int, quantity: Int) {
        require(item in addable(kind) && quantity in 1..stackMax(kind, item)) { "$quantity of item $item in $kind" }
        val p = pocketFor(kind)
        val s = slots(p)
        require(s.none { it[0] == item && it[1] > 0 }) { "$item is in the bag already" }
        val slot = s.firstOrNull { it[0] == 0 || it[1] == 0 } ?: throw IllegalArgumentException("$kind is full")
        slot[0] = item; slot[1] = quantity
        writeSlots(p, s)
    }

    // ---- The Pokédex: caught, seen by gender and shininess (four rows), shown (four rows), forms (four), then a bit a language ----

    private fun bit(off: Int, n: Int) = (work[off + (n shr 3)].toInt() shr (n and 7)) and 1 == 1
    private fun setBit(off: Int, n: Int) { work[off + (n shr 3)] = (work[off + (n shr 3)].toInt() or (1 shl (n and 7))).toByte() }
    private val row: Int get() = if (l.gen7) 0x8C else 0x60
    private fun seenRow(r: Int) = l.dex + (if (l.gen7) 0xF0 else 0x68) + r * row
    private fun shownRow(r: Int) = seenRow(4 + r)
    private val languages: Int get() = l.dex + if (l == Gen6Layout.XY) 0x3C8 else 0x400
    private fun languageBit(language: Int): Int? = when (language) { in 1..5 -> language - 1; 7 -> 5; 8 -> 6; else -> null }

    fun seen(species: Int): Boolean = species in 1..l.lastSpecies && (0 until 4).any { bit(seenRow(it), species - 1) }
    fun caughtInDex(species: Int): Boolean = data.caughtInDex(species)

    override val dex: DexSummary get() = DexSummary(
        null, 0, 0, (1..l.lastSpecies).count { seen(it) || caughtInDex(it) }, (1..l.lastSpecies).count { caughtInDex(it) }, true,
    )

    /** The four rows of the forms (seen, seen shiny, shown, shown shiny), between the shown rows and the languages. */
    private fun formRow(r: Int) = shownRow(4) + r * ((languages - shownRow(4)) / 4)

    /**
     * As the games keep it: a species with several forms has the one met marked, and one of them shown; Omega Ruby and Alpha
     * Sapphire count the meetings the DexNav shows, one at least for any species seen.
     */
    private fun mark(species: Int, region: Int, language: Int?, form: Int? = null) {
        val n = species - 1
        setBit(seenRow(region), n)
        if ((0 until 4).none { bit(shownRow(it), n) }) setBit(shownRow(region), n)
        game.dexForms(species)?.let { bits ->
            val shiny = region shr 1
            val met = form?.let { bits.first + it }?.takeIf { it in bits } ?: bits.firstOrNull { bit(formRow(0), it) || bit(formRow(1), it) } ?: bits.first
            if (form != null || bits.none { bit(formRow(0), it) || bit(formRow(1), it) }) setBit(formRow(shiny), met)
            if (bits.none { bit(formRow(2), it) || bit(formRow(3), it) }) setBit(formRow(2 + shiny), met)
        }
        if (l == Gen6Layout.ORAS) (l.dex + DEXNAV + n * 2).let { if (u16(work, it) == 0) putU16(work, it, 1) }
        if (language == null) return
        setBit(l.dex + l.dexOwned, n)
        languageBit(language)?.let { setBit(languages, n * 7 + it) }
    }

    /** What the game records for a Pokémon it receives. */
    fun registerCaught(mon: Gen6BoxMon) {
        changing()
        if (mon.species !in 1..l.lastSpecies || mon.isEgg) return
        mark(mon.species, (if (mon.isShiny) 2 else 0) or (if (mon.gender == Gen3Gender.FEMALE) 1 else 0), mon.language, mon.form)
    }

    override fun registerOwned() {
        changing()
        val d = data
        val all = d.partyMons.map { it.mon } + (0 until l.boxCount).flatMap { d.boxMons(it) }
        for (mon in all) if (!mon.isEmpty && !mon.isEgg && !mon.isBadEgg) registerCaught(mon as Gen6BoxMon)
    }

    override fun markAllDex(caught: Boolean) {
        changing()
        for (sp in 1..l.lastSpecies) {
            if (caughtInDex(sp) || !caught && seen(sp)) continue
            val seenAs = (0 until 4).firstOrNull { bit(seenRow(it), sp - 1) }
            mark(sp, seenAs ?: if (game.genderRatio(sp) == 254) 1 else 0, if (caught) data.language else null)
        }
    }

    companion object {
        const val MAX_MONEY = 9_999_999L
        private const val MEOWSTIC = 678
        /** The DexNav's counts in Omega Ruby and Alpha Sapphire's Pokédex, 16 bits a species. */
        private const val DEXNAV = 0x686
        /** One real save has it with the items (as the cart files it), another with the medicine: offered in neither. */
        private const val PRETTY_WING = 571
        /** Japanese, Korean and the two Chinese. */
        private val SHORT_NAMES = setOf(1, 8, 9, 10)
    }
}
