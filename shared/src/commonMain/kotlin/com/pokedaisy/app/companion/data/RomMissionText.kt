package com.pokedaisy.app.companion.data

/**
 * The MISSIONS tab's words, read from the player's own ROM - the game's text isn't bundled (like [RomItemText]): a
 * mission's name and description, a checklist item's, the story line, the game's "Remaining:" and its reward line.
 * Read through [PokedexSource.reader] on first use and kept until the ROM changes ([clear], from the Poller). Line
 * breaks become spaces (the tab rewraps), `{FD}` placeholders take the buffers given.
 */
object RomMissionText {
    private val cache = LockedMap<String, String>()

    /** Where the words are read from: the running ROM ([PokedexSource.reader]); previews hand in an invented one. */
    @kotlin.concurrent.Volatile
    var source: MemoryReader? = null
    val reader: MemoryReader get() = source ?: PokedexSource.reader

    fun clear() = cache.clear()

    /** The text at [ptr] as one paragraph, or "" when there's none (no ROM, not text: a line the game builds in code). */
    fun text(ptr: Long, buffers: Map<Int, String> = emptyMap()): String {
        if (!Gfx.inRom(ptr)) return ""
        val key = "$ptr:$buffers"
        cache[key]?.let { return it }
        val raw = runCatching { reader.readCoreMemory(ptr, MAX_TEXT) }.getOrNull()
            ?: runCatching { reader.readCoreMemory(ptr, 64) }.getOrNull()
            ?: return ""
        val decoded = Gen3Text.decode(raw, buffers = buffers)
        // Code, not text: bytes the charset has no letter for, or too few letters.
        val text = if (Gen3Text.UNKNOWN in decoded.take(24) || decoded.count { it.isLetter() } < 2) "" else RomItemText.clean(decoded)
        cache[key] = text
        return text
    }

    fun name(rec: MissionRecord): String = text(rec.name)

    /** What [m] says now: its stage's text, `{FD}02` its number, the names [log] has. */
    fun description(m: Mission, log: MissionLog): String =
        text(m.text, if (m.number != null) log.names + (2 to m.number.toString()) else log.names)

    /** The game's "Remaining: N" under a stat mission or a checklist; null = none. */
    fun remaining(t: MissionTable, m: Mission): String? {
        val n = m.remaining ?: return null
        val label = text(t.remainingText).trim().ifEmpty { return null }
        return "$label $n"
    }

    /** The game's "Return to <place> to receive your reward!" (Unbound's place is {FD}02, the quest menu's {FD}03). */
    fun reward(t: MissionTable, place: String): String = text(t.rewardText, mapOf(2 to place, 3 to place))

    /** Where a mission is: the quest menu's place text, else its map section's name ([placeName] from the UI). */
    fun place(rec: MissionRecord): String? = if (rec.place != 0L) text(rec.place).ifEmpty { null } else null

    /** A checklist item's name: its own, else its Pokémon's. */
    fun itemName(item: MissionItem): String = when {
        item.name != 0L -> text(item.name)
        item.iconIsSpecies -> speciesName(item.icon)
        item.keyIsSpecies -> speciesName(item.key)
        else -> ""
    }

    fun itemText(item: MissionItem): String = text(item.text)

    private const val MAX_TEXT = 320
}
