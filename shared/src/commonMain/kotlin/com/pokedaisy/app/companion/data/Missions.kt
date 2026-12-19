package com.pokedaisy.app.companion.data

import androidx.compose.runtime.Immutable
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Where a game keeps a mission log of its own (the MISSIONS tab, docs/plans/missions-tab.md): Unbound's Mission Log
 * ([LAYOUT_UNBOUND]) or the quest menu several expansion hacks carry ([LAYOUT_QUEST_MENU]: Lazarus, Super Mariomon).
 * Everything here is an address or an id (gamedata/gen3/records/missions*.toml, by scripts/gen_unbound_missions.py and
 * scripts/gen_quest_menu_missions.py); the missions' words are read from the player's ROM ([RomMissionText]).
 */
data class MissionTable(
    // Unbound: pointers to the 16-byte mission records, a non-pointer ends it, record 0 the story. The quest menu: the
    // 28-byte records themselves, a record without a name ends it.
    val table: Long,
    val maxCount: Int,
    // How the table and the save keep them: 0 Unbound's (states from vars), 1 the quest menu (bits in SaveBlock2), 2 Odyssey's
    // side quests (a pair of flags each).
    val layout: Int = LAYOUT_UNBOUND,
    // CFRU's expanded flags (flagsFirst ...) and vars (varsFirst ...): fixed EWRAM, not in the save blocks.
    val flagsAddr: Long = 0,
    val flagsFirst: Int = 0,
    val flagsCount: Int = 0,
    val varsAddr: Long = 0,
    val varsFirst: Int = 0,
    val varsCount: Int = 0,
    // SaveBlock1's flags / vars below those (FireRed's places) and game stats (u32 XOR the encryption key).
    val lowFlagsOff: Long = 0,
    val lowVarsOff: Long = 0,
    val gameStatsOff: Long = 0,
    // SaveBlock1's owned flags by national dex number (CFRU_DEX_FLAGS): a checklist item that's a Pokémon to catch.
    val caughtOff: Long = 0,
    // SaveBlock1.rivalName: what the game's texts print for {FD}06 (SaveBlock2's start is the player's, {FD}01).
    val rivalNameOff: Long = 0,
    // The game's own "\nRemaining: " and "Return to {FD}02 to receive your reward!" (the quest menu's: {FD}03).
    val remainingText: Long = 0,
    val rewardText: Long = 0,
    // The start menu's story line: GetStory(u8 *mapsec, u16 *person, const u8 **text), run by [ThumbEval] with VarGet /
    // FlagGet answered from the save. 0 = none.
    val storyFn: Long = 0,
    val varGet: Long = 0,
    val flagGet: Long = 0,
    // The quest menu's state bits in SaveBlock2: five a quest from questBitsOff (unlocked, active, reward, done,
    // favourite) and one a sub-quest, by its id, from subBitsOff.
    val questBitsOff: Long = 0,
    val subBitsOff: Long = 0,
    // LAYOUT_FLAG_QUESTS' records: their size and where the name, the text and the two u16 flags sit (Odyssey's 16-byte
    // ones by default; Rhythm's 20-byte ones lead with the flags).
    val recordStride: Int = 16,
    val nameOff: Int = 0,
    val textOff: Int = 4,
    val unlockOff: Int = 8,
    val doneOff: Int = 10,
    // More lists after [table] (Rhythm's daily and raid quests), each with its count, and the game's own heading for each
    // list, [table]'s first (pointers to its text); empty = one list under the tab's own heading.
    val moreTables: List<Long> = emptyList(),
    val moreCounts: List<Int> = emptyList(),
    val categoryNames: List<Long> = emptyList(),
)

/** [MissionTable.layout]: Unbound's Mission Log. */
const val LAYOUT_UNBOUND = 0
/** [MissionTable.layout]: the quest menu (QuestMenu_GetSetQuestState's bits) of Lazarus and Super Mariomon. */
const val LAYOUT_QUEST_MENU = 1
/** [MissionTable.layout]: a list of records each with an unlock flag and a done flag (Odyssey's side quests; Rhythm's main,
 * daily and raid quests), their shape in [MissionTable.recordStride] / [MissionTable.nameOff] ... */
const val LAYOUT_FLAG_QUESTS = 2

/** One record of the table, as the ROM has it. */
data class MissionRecord(
    val index: Int,
    val name: Long,
    val variable: Int,
    val activeAt: Int,
    val rewardAt: Int,
    val doneAt: Int,
    /** The overworld sprite the game shows by the text (not drawn yet). */
    val person: Int,
    val mapsec: Int,
    val kind: Int,
    /** Kind 0: the description; else the kind's block. */
    val data: Long,
    /** The quest menu's: where it is (a text, not a map section), its text once done and its sub-quests. */
    val place: Long = 0,
    val doneText: Long = 0,
    val subs: Long = 0,
    val subCount: Int = 0,
    /** Odyssey's: the flag that puts it on the list and the one that marks it done. */
    val unlockFlag: Int = -1,
    val doneFlag: Int = -1,
    /** Which of the table's lists it's in ([MissionTable.categoryNames]). */
    val category: Int = 0,
) {
    /** The state the var [value] puts it in; null = not started (the game leaves it out). */
    fun stateAt(value: Int): MissionState? = when {
        value < activeAt -> null
        value >= doneAt -> MissionState.DONE
        rewardAt != 0 && value >= rewardAt -> MissionState.REWARD
        else -> MissionState.ACTIVE
    }

    val isStory get() = kind == KIND_STORY

    companion object {
        const val KIND_TEXT = 0
        const val KIND_STAGES = 1
        const val KIND_STAT = 2
        const val KIND_COUNT = 3
        const val KIND_CHECKLIST = 4
        const val KIND_STORY = 5
    }
}

/** A checklist mission's item: done once its flag is set, or its Pokémon caught. */
data class MissionItem(
    /** 0 = the item's Pokémon's name. */
    val name: Long,
    val text: Long,
    val key: Int,
    val icon: Int,
    val mapsec: Int,
    val iconIsSpecies: Boolean,
    val keyIsSpecies: Boolean,
    /** A quest menu sub-quest's place (a text); [key] is its sub-quest id. */
    val place: Long = 0,
)

/** INACTIVE: a quest menu's quest given but not under way (the game lists it). */
enum class MissionState { ACTIVE, REWARD, DONE, INACTIVE }

/** A started mission as the save has it now. */
data class Mission(
    val index: Int,
    val state: MissionState,
    /** Its var's value. */
    val value: Int,
    /** The description shown now (kind 1 picks one per stage). */
    val text: Long,
    /** What `{FD}02` reads in [text]: a stat mission's goal, a count mission's what's left; null = none. */
    val number: Long?,
    /** The "Remaining: N" the game adds under it (stat missions, checklists); null = none. */
    val remaining: Long?,
    /** A checklist's items, done or not, in order. */
    val items: List<Boolean> = emptyList(),
    /** Which of the game's lists it's in ([MissionTable.categoryNames]). */
    val category: Int = 0,
)

/** The start menu's story line: its text and map section (-1 = none). */
data class StoryLine(val text: Long, val mapsec: Int)

/** The log as the save has it: the story (if started) and the missions started, in the game's order. */
@Immutable
data class MissionLog(
    val story: Mission?,
    val storyLine: StoryLine?,
    val missions: List<Mission>,
    /** The game's text buffers its missions print: 1 the player's name, 6 the rival's. */
    val names: Map<Int, String> = emptyMap(),
    /** Where it was read from (the game's "Remaining:" and reward lines, the checklists). */
    val table: MissionTable? = null,
) {
    val all get() = listOfNotNull(story) + missions
    val doneCount get() = missions.count { it.state == MissionState.DONE }
}

/** The flags / vars / stats a mission log reads, from the save in RAM. */
class MissionSave(
    private val t: MissionTable,
    private val lowFlags: ByteArray,
    private val lowVars: ByteArray,
    private val flags: ByteArray,
    private val vars: ByteArray,
    private val stats: ByteArray,
    private val key: Long,
    private val caught: ByteArray,
    /** The player's and the rival's names, as the texts' {FD}01 / {FD}06 print them. */
    val names: Map<Int, String> = emptyMap(),
    /** The quest menu's bits ([MissionTable.questBitsOff], [MissionTable.subBitsOff]). */
    private val questBits: ByteArray = ByteArray(0),
    private val subBits: ByteArray = ByteArray(0),
) {
    /** Quest [q]'s state bit [j] (0 unlocked, 1 active, 2 reward, 3 done). */
    fun questBit(q: Int, j: Int): Boolean = bit(questBits, q * 5 + j)

    /** Sub-quest [id]'s bit: found / done. */
    fun subDone(id: Int): Boolean = id >= 0 && bit(subBits, id)

    fun flag(n: Int): Boolean {
        val i = n - t.flagsFirst
        if (i in 0 until t.flagsCount) return bit(flags, i)
        return n in 1 until lowFlags.size * 8 && bit(lowFlags, n)
    }

    fun variable(id: Int): Int {
        val i = id - t.varsFirst
        if (i in 0 until t.varsCount) return u16le(vars, i * 2)
        val j = id - 0x4000
        return if (j in 0 until lowVars.size / 2) u16le(lowVars, j * 2) else 0
    }

    fun stat(id: Int): Long = if (id * 4 + 4 <= stats.size) u32le(stats, id * 4) xor key else 0L

    /** Owned flag of national dex number [national] (1-based). */
    fun caught(national: Int): Boolean = national > 0 && bit(caught, national - 1)

    private fun bit(b: ByteArray, i: Int) = i / 8 < b.size && (b[i / 8].toInt() shr (i % 8)) and 1 != 0

    fun sameAs(o: MissionSave) = lowFlags.contentEquals(o.lowFlags) && lowVars.contentEquals(o.lowVars) &&
        flags.contentEquals(o.flags) && vars.contentEquals(o.vars) && stats.contentEquals(o.stats) && caught.contentEquals(o.caught) &&
        names == o.names && questBits.contentEquals(o.questBits) && subBits.contentEquals(o.subBits)
}

private const val LOW_FLAG_BYTES = 0x120
private const val LOW_VAR_COUNT = 0x100
private const val GAME_STAT_COUNT = 64
private const val CAUGHT_BYTES = 125
private const val NAME_BYTES = 8
private const val SUB_BIT_BYTES = 32

fun readMissionSave(c: MemoryReader, cfg: NativeConfig, t: MissionTable): MissionSave? {
    val sb1 = saveBlock1(c, cfg)
    val sb2 = saveBlock2(c, cfg)
    if (sb1 !in 0x02000000L until 0x04000000L || sb2 !in 0x02000000L until 0x04000000L) return null
    val key = if (cfg.encryptionKeyOff < 0) 0L else u32le(c.readCoreMemory(sb2 + cfg.encryptionKeyOff, 4), 0)
    if (t.layout == LAYOUT_FLAG_QUESTS) {
        val none = ByteArray(0)
        return MissionSave(
            t, c.readCoreMemory(sb1 + t.lowFlagsOff, LOW_FLAG_BYTES), none, c.readCoreMemory(t.flagsAddr, (t.flagsCount + 7) / 8),
            none, none, 0L, none, mapOf(1 to Gen3Text.decode(c.readCoreMemory(sb2, NAME_BYTES))).filterValues { it.isNotBlank() },
        )
    }
    if (t.layout == LAYOUT_QUEST_MENU) {
        val none = ByteArray(0)
        return MissionSave(
            t, none, none, none, none, none, 0L, none,
            mapOf(1 to Gen3Text.decode(c.readCoreMemory(sb2, NAME_BYTES))).filterValues { it.isNotBlank() },
            c.readCoreMemory(sb2 + t.questBitsOff, (t.maxCount * 5 + 7) / 8),
            c.readCoreMemory(sb2 + t.subBitsOff, SUB_BIT_BYTES),
        )
    }
    return MissionSave(
        t,
        c.readCoreMemory(sb1 + t.lowFlagsOff, LOW_FLAG_BYTES),
        c.readCoreMemory(sb1 + t.lowVarsOff, LOW_VAR_COUNT * 2),
        c.readCoreMemory(t.flagsAddr, (t.flagsCount + 7) / 8),
        c.readCoreMemory(t.varsAddr, t.varsCount * 2),
        c.readCoreMemory(sb1 + t.gameStatsOff, GAME_STAT_COUNT * 4),
        key,
        c.readCoreMemory(sb1 + t.caughtOff, CAUGHT_BYTES),
        mapOf(
            1 to Gen3Text.decode(c.readCoreMemory(sb2, NAME_BYTES)),
            6 to Gen3Text.decode(c.readCoreMemory(sb1 + t.rivalNameOff, NAME_BYTES)),
        ).filterValues { it.isNotBlank() },
    )
}

/**
 * The records and checklists of a game's table, read from the ROM once per ROM; the log of a save from them
 * ([read]). Read through the sampler's reader (the ROM is part of its address space).
 */
object MissionLogs {
    /** The MISSIONS tab's flag (FlaggedFeatures.missions): off, the sample doesn't read the log. */
    @kotlin.concurrent.Volatile var enabled = false

    private class Rom(val records: List<MissionRecord>, val items: Map<Int, List<MissionItem>>, val stages: Map<Int, List<Long>>)

    private val roms = LockedMap<Long, Rom>()
    private val lock = SynchronizedObject()
    private var lastSave: MissionSave? = null
    private var lastTable: MissionTable? = null
    private var lastLog: MissionLog? = null

    /** The table's records (record 0 the story), or empty when the ROM doesn't have it there. */
    fun records(c: MemoryReader, t: MissionTable): List<MissionRecord> = rom(c, t)?.records.orEmpty()

    /** A checklist mission's items (empty for other kinds). */
    fun items(c: MemoryReader, t: MissionTable, index: Int): List<MissionItem> = rom(c, t)?.items?.get(index).orEmpty()

    private fun rom(c: MemoryReader, t: MissionTable): Rom? {
        val stride = when (t.layout) { LAYOUT_QUEST_MENU -> QUEST_RECORD; LAYOUT_FLAG_QUESTS -> t.recordStride; else -> 4 }
        val head = runCatching { c.readCoreMemory(t.table, t.maxCount * stride) }.getOrNull() ?: return null
        // The table's own fields count too: Rhythm v1.6.0 and v1.7.1 share their first list byte for byte, but not the
        // others (moreTables / moreCounts), and one build's records were handed to the other.
        val id = (head.contentHashCode() * 31 + t.hashCode()).toLong() shl 32 or (t.table and 0xFFFFFFFFL)
        roms[id]?.let { return it }
        val made = runCatching {
            when (t.layout) {
                LAYOUT_QUEST_MENU -> readQuestMenu(c, t, head)
                LAYOUT_FLAG_QUESTS -> readFlagQuests(c, t)
                else -> readRom(c, t, head)
            }
        }.getOrNull() ?: return null
        roms[id] = made
        return made
    }

    private fun readRom(c: MemoryReader, t: MissionTable, head: ByteArray): Rom {
        val records = mutableListOf<MissionRecord>()
        val items = HashMap<Int, List<MissionItem>>()
        val stages = HashMap<Int, List<Long>>()
        for (i in 0 until t.maxCount) {
            val p = u32le(head, i * 4)
            if (!Gfx.inRom(p)) break
            val b = c.readCoreMemory(p, 16)
            val rec = MissionRecord(
                index = i, name = u32le(b, 0), variable = u16le(b, 4),
                activeAt = b[6].toInt() and 0xFF, rewardAt = b[7].toInt() and 0xFF, doneAt = b[8].toInt() and 0xFF,
                person = b[9].toInt() and 0xFF, mapsec = b[10].toInt() and 0xFF, kind = b[11].toInt() and 0xFF,
                data = u32le(b, 12),
            )
            records += rec
            when (rec.kind) {
                MissionRecord.KIND_CHECKLIST -> if (Gfx.inRom(rec.data)) {
                    val list = mutableListOf<MissionItem>()
                    var at = rec.data + 4
                    while (list.size < MAX_ITEMS) {
                        val e = c.readCoreMemory(at, 16)
                        val text = u32le(e, 4)
                        if (!Gfx.inRom(text)) break
                        list += MissionItem(u32le(e, 0), text, u16le(e, 8), u16le(e, 10), u16le(e, 12), e[14].toInt() != 0, e[15].toInt() != 0)
                        at += 16
                    }
                    items[i] = list
                }
                MissionRecord.KIND_STAGES -> if (Gfx.inRom(rec.data)) {
                    val raw = c.readCoreMemory(rec.data, 4 * (rec.doneAt + 1).coerceAtMost(MAX_ITEMS))
                    stages[i] = (0 until raw.size / 4).map { u32le(raw, it * 4) }.takeWhile { Gfx.inRom(it) }
                }
            }
        }
        return Rom(records, items, stages)
    }

    /** Each list's records: a name, a text, an unlock flag and a done flag (u16s) where [t] says; a record without a name
     * ends a list. Indexes run on across the lists. */
    private fun readFlagQuests(c: MemoryReader, t: MissionTable): Rom {
        val records = mutableListOf<MissionRecord>()
        val lists = listOf(t.table to t.maxCount) + t.moreTables.zip(t.moreCounts)
        lists.forEachIndexed { cat, (table, count) ->
            val b = c.readCoreMemory(table, count * t.recordStride)
            for (i in 0 until count) {
                val o = i * t.recordStride
                val name = u32le(b, o + t.nameOff)
                if (!Gfx.inRom(name)) break
                records += MissionRecord(
                    index = records.size, name = name, variable = -1, activeAt = 0, rewardAt = 0, doneAt = 0,
                    person = 0, mapsec = 0, kind = MissionRecord.KIND_TEXT, data = u32le(b, o + t.textOff),
                    unlockFlag = u16le(b, o + t.unlockOff), doneFlag = u16le(b, o + t.doneOff), category = cat,
                )
            }
        }
        return Rom(records, emptyMap(), emptyMap())
    }

    /** The quest menu's records: name, text, text once done, place, sprite (u16), its kind (u8), sub-quests, their count. */
    private fun readQuestMenu(c: MemoryReader, t: MissionTable, head: ByteArray): Rom {
        val records = mutableListOf<MissionRecord>()
        val items = HashMap<Int, List<MissionItem>>()
        for (i in 0 until t.maxCount) {
            val o = i * QUEST_RECORD
            val name = u32le(head, o)
            if (!Gfx.inRom(name)) break
            val subs = u32le(head, o + 20)
            val subCount = head[o + 24].toInt() and 0xFF
            records += MissionRecord(
                index = i, name = name, variable = -1, activeAt = 0, rewardAt = 0, doneAt = 0,
                person = u16le(head, o + 16), mapsec = 0, kind = MissionRecord.KIND_TEXT, data = u32le(head, o + 4),
                place = u32le(head, o + 12), doneText = u32le(head, o + 8), subs = subs, subCount = subCount,
            )
            if (subCount > 0 && Gfx.inRom(subs)) {
                val b = c.readCoreMemory(subs, SUB_RECORD * subCount.coerceAtMost(MAX_ITEMS))
                items[i] = (0 until b.size / SUB_RECORD).map { k ->
                    val e = k * SUB_RECORD
                    MissionItem(u32le(b, e + 4), u32le(b, e + 8), u32le(b, e).toInt(), u16le(b, e + 16), 0, false, false,
                        place = u32le(b, e + 12))
                }
            }
        }
        return Rom(records, items, emptyMap())
    }

    /**
     * The log [save] makes of [t]: started missions only (the game's own ALL), in the table's order, the story first.
     * [nationalOf] turns a species id into its national dex number (a checklist's Pokémon to catch).
     */
    fun read(c: MemoryReader, t: MissionTable, save: MissionSave, nationalOf: (Int) -> Int): MissionLog? {
        val rom = rom(c, t) ?: return null
        if (rom.records.isEmpty()) return null
        synchronized(lock) {
            val same = lastTable == t && lastSave?.sameAs(save) == true
            if (same) lastLog?.let { return it }
        }
        val missions = mutableListOf<Mission>()
        var story: Mission? = null
        if (t.layout == LAYOUT_FLAG_QUESTS) {
            // The game's QUESTS: open ones on its first page, done ones on SELECT's.
            for (rec in rom.records) {
                val state = when {
                    save.flag(rec.doneFlag) -> MissionState.DONE
                    save.flag(rec.unlockFlag) -> MissionState.ACTIVE
                    else -> continue
                }
                missions += Mission(rec.index, state, 0, rec.data, null, null, category = rec.category)
            }
            val log = MissionLog(null, null, missions, save.names, t)
            synchronized(lock) { lastSave = save; lastTable = t; lastLog = log }
            return log
        }
        if (t.layout == LAYOUT_QUEST_MENU) {
            for (rec in rom.records) {
                val q = rec.index
                // The game's ALL: every unlocked quest.
                if (!save.questBit(q, 0)) continue
                val state = when {
                    save.questBit(q, 3) -> MissionState.DONE
                    save.questBit(q, 2) -> MissionState.REWARD
                    save.questBit(q, 1) -> MissionState.ACTIVE
                    else -> MissionState.INACTIVE
                }
                val done = rom.items[q].orEmpty().map { save.subDone(it.key) }
                val text = if (state == MissionState.DONE && Gfx.inRom(rec.doneText)) rec.doneText else rec.data
                missions += Mission(q, state, 0, text, null, null, done)
            }
            val log = MissionLog(null, null, missions, save.names, t)
            synchronized(lock) { lastSave = save; lastTable = t; lastLog = log }
            return log
        }
        for (rec in rom.records) {
            val value = save.variable(rec.variable)
            val state = rec.stateAt(value) ?: continue
            val m = mission(c, rec, value, state, save, rom, nationalOf)
            if (rec.isStory) story = m else missions += m
        }
        val line = if (story != null) story(c, t, save) else null
        val log = MissionLog(story, line, missions, save.names, t)
        synchronized(lock) { lastSave = save; lastTable = t; lastLog = log }
        return log
    }

    private fun mission(
        c: MemoryReader, rec: MissionRecord, value: Int, state: MissionState, save: MissionSave, rom: Rom,
        nationalOf: (Int) -> Int,
    ): Mission = when (rec.kind) {
        MissionRecord.KIND_STAGES -> {
            val list = rom.stages[rec.index].orEmpty()
            Mission(rec.index, state, value, list.getOrNull(value.coerceAtMost(list.size - 1)) ?: 0L, null, null)
        }
        MissionRecord.KIND_STAT -> {
            val b = c.readCoreMemory(rec.data, 12)
            val goal = u32le(b, 4)
            Mission(rec.index, state, value, u32le(b, 8), goal, (goal - save.stat(u32le(b, 0).toInt())).coerceAtLeast(0))
        }
        MissionRecord.KIND_COUNT -> {
            val b = c.readCoreMemory(rec.data, 12)
            val goal = u32le(b, 4)
            Mission(rec.index, state, value, u32le(b, 8), (goal - save.variable(u16le(b, 0))).coerceAtLeast(0), null)
        }
        MissionRecord.KIND_CHECKLIST -> {
            val list = rom.items[rec.index].orEmpty()
            val done = list.map { if (it.keyIsSpecies) save.caught(nationalOf(it.key)) else save.flag(it.key) }
            Mission(rec.index, state, value, u32le(c.readCoreMemory(rec.data, 4), 0), null, done.count { !it }.toLong(), done)
        }
        MissionRecord.KIND_STORY -> Mission(rec.index, state, value, 0L, null, null)
        else -> Mission(rec.index, state, value, rec.data, null, null)
    }

    /** The game's own GetStory run on the side ([ThumbEval]), its flags and vars from [save]. */
    fun story(c: MemoryReader, t: MissionTable, save: MissionSave): StoryLine? {
        val eval = ThumbEval(c, mapOf(
            (t.varGet and 1L.inv()) to { a: IntArray -> save.variable(a[0] and 0xFFFF) },
            (t.flagGet and 1L.inv()) to { a: IntArray -> if (save.flag(a[0] and 0xFFFF)) 1 else 0 },
        ))
        val out = ThumbEval.SCRATCH
        eval.call(t.storyFn, out.toInt(), (out + 4).toInt(), (out + 8).toInt()) ?: return null
        val text = (eval.read32(out + 8) ?: return null).toLong() and 0xFFFFFFFFL
        val mapsec = eval.read8(out) ?: -1
        // A line the game builds in code hands back a function instead: [RomMissionText] reads only what's text.
        if (!Gfx.inRom(text)) return null
        return StoryLine(text, mapsec)
    }

    private const val MAX_ITEMS = 64
    private const val QUEST_RECORD = 28
    private const val SUB_RECORD = 24
}
