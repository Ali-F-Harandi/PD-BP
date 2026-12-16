package com.pokedaisy.app.companion.data.save

/**
 * [PD-BP] The GB save editor: the party and the boxes of a [GbSaveFile] behind the editor's own
 * interface ([MonSave] / [MonSaveEditor]), the Gen 3 editor's way but each generation's own rules.
 * Every change lands in the file's own bytes, so [build] alone turns the working state into a whole
 * save; [GbSaveFile]'s checksums, the open box's copy and the mirror are written there. Held items,
 * nicknames and box names are Gen 2's alone; Gen 1 shows no ability, gender or shiny of its own
 * (the games themselves have none), and either generation's every move can sit in a moveset.
 */
class GbSaveEditor(val file: GbSaveFile) : MonSaveEditor {    private val f = file.f
    private val original = file.bytes.copyOf()
    private var edited = false

    /** The file as the editor's screens see it. */
    override val data: MonSave = GbSaveData()

    override val changed: Boolean get() = edited

    override fun fresh(): MonSaveEditor = GbSaveEditor(GbSaveFile(file.f.game, original.copyOf()))

    override fun build(): ByteArray = file.build()

    override fun snapshot(): EditorSnapshot = EditorSnapshot(listOf(file.bytes.copyOf()))

    override fun restore(snapshot: EditorSnapshot) {
        val parts = snapshot.parts
        if (parts.size == 1) {
            System.arraycopy(parts[0], 0, file.bytes, 0, file.bytes.size)
            edited = true
        }
    }

    // ---- where a reference sits ----

    private fun ref(at: MonRef): Pair<GbList, Int>? = when (at) {
        is MonRef.Party -> file.party to at.index
        is MonRef.Pc -> file.boxes.getOrNull(at.at.box)?.let { it to at.at.slot }
    }

    override fun monAt(at: MonRef): SaveMon? = ref(at)?.let { (l, i) -> l.mon(i) }

    private fun monToEdit(at: MonRef): GbMon = ref(at)?.let { (l, i) -> l.mon(i) }
        ?: throw IllegalArgumentException("no Pokémon at $at")

    override fun move(from: MonRef, to: MonRef) {
        val a = ref(from) ?: throw IllegalArgumentException("no Pokémon at $from")
        val b = ref(to) ?: throw IllegalArgumentException("no place at $to")
        a.first.mon(a.second) ?: throw IllegalArgumentException("no Pokémon at $from")
        if (a == b) return
        val recordA = a.first.record(a.second)
        val recordB = b.first.record(b.second)
        // The Gen 3 editor's way: the two records trade places, an empty target simply takes one.
        b.first.putRecord(b.second, recordA)
        a.first.putRecord(a.second, recordB)
        edited = true
    }

    override fun release(at: BoxSlot) {
        val box = file.boxes.getOrNull(at.box) ?: throw IllegalArgumentException("no box ${at.box}")
        val mon = box.mon(at.slot) ?: throw IllegalArgumentException("nothing at $at")
        box.putRecord(at.slot, box.emptyRecord())
        edited = true
    }

    override fun sortBox(box: Int, by: BoxSort, name: (SaveMon) -> String) {
        val list = file.boxes.getOrNull(box) ?: return
        val filled = (0 until list.capacity).filter { list.mon(it) != null }
        val records = (0 until list.capacity).map { list.record(it) }
        val order = filled.sortedWith { i, j ->
            val mi = list.mon(i)!!
            val mj = list.mon(j)!!
            when (by) {
                BoxSort.DEX -> mi.species.compareTo(mj.species)
                BoxSort.LEVEL -> mi.level.compareTo(mj.level)
                BoxSort.NAME -> name(mi).compareTo(name(mj))
            }
        }
        order.forEachIndexed { out, i -> list.putRecord(out, records[i]) }
        // The records that moved up from behind the sorted run stay behind: clear them, or the
        // list's own compaction would read the same Pokémon twice.
        filled.filter { it >= order.size }.forEach { list.putRecord(it, list.emptyRecord()) }
        edited = true
    }

    // ---- names ----

    /** Gen 1's boxes have no names; the empty max hides the box's own naming. */
    override val canWriteNames: Boolean get() = true
    override val canEditItems: Boolean get() = !f.isGen1
    override val boxNameMax: Int get() = if (f.isGen1) 0 else f.gBoxNameLength - 1

    override fun nicknameMax(at: MonRef): Int = f.nameLength - 1

    override fun canWrite(text: String): Boolean = GbText.canWrite(text)

    override fun renameBox(box: Int, name: String) {
        if (f.isGen1) throw IllegalArgumentException("Red / Blue / Yellow's boxes have no names")
        if (box !in 0 until f.boxes || name.length > boxNameMax || !canWrite(name)) return
        GbText.encode(file.bytes, f.gBoxNames + box * f.gBoxNameLength, f.gBoxNameLength, name)
        edited = true
    }

    override fun isOwn(mon: SaveMon): Boolean = mon.otName == file.trainerName && mon.otTid == file.trainerId

    override fun setNickname(at: MonRef, name: String) {
        if (name.length > nicknameMax(at) || !canWrite(name)) return
        monToEdit(at).setNicknameBytes(name)
        edited = true
    }

    // ---- the numbers ----

    override fun levelAsRead(at: MonRef): Int = monToEdit(at).level

    override fun setLevel(at: MonRef, level: Int) {
        if (level !in 1..100) throw IllegalArgumentException("level $level")
        val mon = monToEdit(at)
        val g = GbGameData(f)
        mon.setExp(g.expForLevel(mon.species, level))
        mon.setStoredLevel(level)
        ref(at)?.let { (l, i) -> l.refreshStats(i) }
        edited = true
    }

    override fun setIvs(at: MonRef, ivs: IntArray) {
        val mon = monToEdit(at)
        mon.setIvArray(ivs)
        ref(at)?.let { (l, i) -> l.refreshStats(i) }
        edited = true
    }

    override fun setEvs(at: MonRef, evs: IntArray) {
        val mon = monToEdit(at)
        mon.setEvArray(evs)
        ref(at)?.let { (l, i) -> l.refreshStats(i) }
        edited = true
    }

    override fun setFriendship(at: MonRef, value: Int) {
        monToEdit(at).setFriendshipValue(value)
        edited = true
    }

    override fun reroll(at: MonRef, nature: Int?, shiny: Boolean?, gender: Gen3Gender?, abilityNum: Int?) {
        if (f.isGen1) {
            monToEdit(at).rerollDvs(shiny = null, female = null)
        } else {
            monToEdit(at).rerollDvs(shiny = shiny, female = gender?.let { it == Gen3Gender.FEMALE })
        }
        ref(at)?.let { (l, i) -> l.refreshStats(i) }
        edited = true
    }

    /** Either game's whole move list: the games keep no legality the editor would refuse. */
    override fun learnable(at: MonRef): Set<Int> {
        monToEdit(at)
        val game = GbGameData(f)
        return (1 until f.moveCount + 1).filterTo(mutableSetOf()) { game.moveName(it) != null }
    }

    override fun setMoves(at: MonRef, moves: List<Int>) {
        val game = GbGameData(f)
        for (m in moves) require(m == 0 || (m in 1..f.moveCount && game.moveName(m) != null)) { "move $m" }
        monToEdit(at).setMoves(moves, game)
        edited = true
    }

    override fun holdable(): List<Int> =
        if (f.isGen1) emptyList() else GbData.holdable2.toList()

    override fun setHeldItem(at: MonRef, item: Int) {
        if (f.isGen1) throw IllegalArgumentException("Red / Blue / Yellow hold no items")
        if (item != 0 && item !in holdable()) return
        monToEdit(at).setHeldItem(item)
        edited = true
    }

    /** A save's own view: the trainer, the party and the boxes as they are this moment. */
    private inner class GbSaveData : MonSave {
        override val game: SaveGameData get() = GbGameData(f)
        override val trainerName: String get() = file.trainerName
        override val trainerId: Int get() = file.trainerId
        override val secretId: Int get() = 0
        override val partyCount: Int get() = file.party.count
        override val partyMons: List<PartyEntry>
            get() = (0 until file.party.count).mapNotNull { i ->
                file.party.mon(i)?.let { PartyEntry(it, it.level, it.storedHp(), it.storedStats()) }
            }
        override val boxCount: Int get() = f.boxes
        override val currentBox: Int get() = file.currentBoxIndex().coerceIn(0, f.boxes - 1)

        override fun boxName(box: Int): String {
            if (box !in 0 until f.boxes) return ""
            if (f.isGen1) return "BOX ${box + 1}"
            return GbText.decode(file.bytes, f.gBoxNames + box * f.gBoxNameLength, f.gBoxNameLength)
                .ifEmpty { "BOX ${box + 1}" }
        }

        override fun boxMons(box: Int): List<SaveMon> = List(f.slots) { s ->
            file.boxes[box].monView(s)
        }

        override fun mon(at: MonRef): Pair<SaveMon, Int>? = ref(at)?.let { (l, i) ->
            l.mon(i)?.let { it to it.level }
        }
    }
}
