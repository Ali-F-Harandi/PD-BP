package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr

private fun u8(b: ByteArray, o: Int): Int = b[o].toInt() and 0xFF

/**
 * Black 2 / White 2's Memory Link: what a Black or White save remembers, put in a Black 2 / White 2 save the way the games'
 * own link does it (read from Black 2's code and from the program it sends to the other DS).
 *
 * It lives outside the two copies of the save ([BLOCK]): magic, a write counter, the CRC16-CCITT and the size of the body,
 * then the Key System (which only comes along here, never changed) and the link: a trainer's record for each kind of memory
 * ([Kind]), the story's flags and works, the Musical's props and the Hall of Fame team. Nothing in the save proper changes.
 */
class SaveMemoryLink internal constructor(private val block: ByteArray, private val titles: List<String>, private val hints: List<String>) {
    /** One of the MEMORY LIST's flashbacks. [title] and [hint] are the cart's own words ("" when it has none). */
    class Memory(val title: String, val hint: String, val open: Boolean)

    enum class Kind { STORY, PROPS, TEAM }

    /** A Black / White save's trainer, as the link keeps them. */
    class Trainer internal constructor(internal val record: ByteArray) {
        val name: String get() = Gen5BoxMon.gen5String(record, 4, 8)
        val id: Int get() = u16(record, 0)
        /** 21 Black, 20 White. */
        val version: Int get() = u8(record, 0x15)
        internal fun sameAs(o: Trainer) = (0 until 0x16).all { record[it] == o.record[it] }
    }

    /** The trainers linked so far, a kind each. */
    val linked: Map<Kind, Trainer> = Kind.entries.mapNotNull { k ->
        val at = LINK + k.ordinal * RECORD
        if (block[at + 0x16].toInt() != 1) null else k to Trainer(block.copyOfRange(at, at + RECORD))
    }.toMap()

    val memories: List<Memory> = MEMORIES.mapIndexed { i, bit ->
        val open = if (bit == PROPS_LINKED) Kind.PROPS in linked else u16(block, FLAGS) shr bit and 1 == 1
        Memory(titles.getOrElse(i) { "" }, hints.getOrElse(i) { "" }, open)
    }

    /** What linking [from] would do; [bytes] is null when it would change nothing. */
    class Plan internal constructor(
        val trainer: Trainer,
        /** Memories that open with it. */
        val opens: List<Memory>,
        val kinds: Set<Kind>,
        /** The trainer linked before, when [trainer] is somebody else: the game asks first. */
        val replaces: Trainer?,
        internal val bytes: ByteArray?,
    ) {
        val nothingNew: Boolean get() = bytes == null
    }

    /** The block after linking [from], by the game's rules: story memories are only ever added. [target]: the Black 2 / White 2 save's data. */
    internal fun plan(from: Source, target: ByteArray): Plan {
        val out = block.copyOf()
        val kinds = LinkedHashSet<Kind>()
        val flags = u16(out, FLAGS)
        if (from.flags or flags != flags) { putU16(out, FLAGS, from.flags or flags); kinds += Kind.STORY }
        from.works.forEachIndexed { i, v ->
            val old = u16(out, WORKS + i * 2)
            // The second work only when it's set (the game skips an empty one).
            if (v == old || i == 1 && v == 0) return@forEachIndexed
            putU16(out, WORKS + i * 2, v)
            if (old == 0) kinds += Kind.STORY
        }
        // The props go to the prop case when the player gets it: no use once they have it.
        if (from.musical != 0 && u8(target, MUSICAL + 0x2A0) == 0) {
            val own = target.copyOfRange(MUSICAL + 0x258, MUSICAL + 0x278)
            val differ = !from.props.contentEquals(own) || own.sumOf { (it.toInt() and 0xFF).countOneBits() } >= ALL_PROPS
            val stored = out.copyOfRange(PROPS, PROPS + from.props.size)
            if (differ && !(Kind.PROPS in linked && stored.contentEquals(from.props))) {
                from.props.copyInto(out, PROPS)
                putU16(out, PROPS + 0x20, from.musicalA)
                putU16(out, PROPS + 0x22, from.musical)
                kinds += Kind.PROPS
            }
        }
        if (from.flags and 1 != 0 && !from.team.contentEquals(out.copyOfRange(TEAM, TEAM + TEAM_LEN))) {
            from.team.copyInto(out, TEAM)
            kinds += Kind.TEAM
        }
        if (kinds.isEmpty() && out.contentEquals(block)) return Plan(from.trainer, emptyList(), emptySet(), null, null)
        val replaces = kinds.firstNotNullOfOrNull { k -> linked[k]?.takeIf { !it.sameAs(from.trainer) } }
        for (k in kinds) from.trainer.record.copyInto(out, LINK + k.ordinal * RECORD)
        putU32(out, 0, MAGIC)
        putU32(out, 4, (u32(out, 4) + 1) and 0xFFFFFFFFL)
        putU16(out, 0x0A, BODY_LEN)
        putU16(out, 8, Gen4SaveFile.crc16(out, BODY, BODY_LEN))
        val after = SaveMemoryLink(out, titles, hints)
        val opens = after.memories.filterIndexed { i, m -> m.open && !memories[i].open }
        return Plan(from.trainer, opens, kinds, replaces, out)
    }

    /** What a Black / White save gives (the program Black 2 sends reads the same places). */
    class Source private constructor(d: ByteArray) {
        val trainer = Trainer(ByteArray(RECORD).also { r ->
            d.copyInto(r, 0, Gen5Layout.TRAINER + 0x14, Gen5Layout.TRAINER + 0x18)
            d.copyInto(r, 4, Gen5Layout.TRAINER + 4, Gen5Layout.TRAINER + 0x14)
            r[0x14] = d[Gen5Layout.TRAINER + 0x21]
            r[0x15] = d[Gen5Layout.TRAINER + 0x1F]
            r[0x16] = 1
        })
        internal val flags: Int = run {
            fun flag(i: Int) = u8(d, EVENTS + 0x27C + i / 8) shr (i % 8) and 1 == 1
            // The ending and two of the story's; then five Pokémon still to be met (their flag clear); then the badges.
            val story = listOf(2400, 2401, 2427).withIndex().sumOf { (b, f) -> if (flag(f)) 1 shl b else 0 }
            val unmet = (681..685).withIndex().sumOf { (b, f) -> if (flag(f)) 0 else 8 shl b }
            story or unmet or (u8(d, Gen5Layout.BW.money + 4) shl 8)
        }
        internal val works: List<Int> = listOf(0x30, 0x8E, 0xBC).map { u16(d, EVENTS + it * 2) }
        internal val props: ByteArray = d.copyOfRange(MUSICAL + 0x258, MUSICAL + 0x278)
        internal val musicalA: Int = u16(d, MUSICAL + 0x256)
        /** 0 until the player has been in a musical. */
        internal val musical: Int = u16(d, MUSICAL + 0x252)
        internal val team: ByteArray = d.copyOfRange(FAME, FAME + TEAM_LEN)

        companion object {
            private const val EVENTS = 0x20100
            private const val FAME = 0x23B00
            /** The blocks read, as (offset, length, index in the checksum table). */
            private val BLOCKS = listOf(
                Triple(Gen5Layout.TRAINER, 0x68, 27), Triple(MUSICAL, 0x2A4, 42), Triple(EVENTS, 0x3EC, 45),
                Triple(Gen5Layout.BW.money, 0xEC, 52), Triple(FAME, 0x16C, 66),
            )

            /** [file]'s memories, or [SaveEditRefused] with why the game wouldn't link to it. */
            fun of(file: Gen5SaveFile): Source {
                if (file.layout != Gen5Layout.BW) throw SaveEditRefused(tr("Memory Link reads Black and White saves"))
                val d = file.data
                val sound = BLOCKS.all { (off, len, i) ->
                    val crc = Gen4SaveFile.crc16(d, off, len)
                    crc == u16(d, off + len + 2) && crc == u16(d, Gen5Layout.BW.checksums + i * 2)
                }
                if (!sound || u8(d, Gen5Layout.TRAINER + 0x1F) !in 20..21) throw SaveEditRefused(tr("That save is damaged, so it can't be linked"))
                return Source(d)
            }
        }
    }

    companion object {
        /** Where the block is in the file, and its length. */
        internal const val BLOCK = 0x7E800
        internal const val BLOCK_LEN = 0x220
        private const val MAGIC = 0xA10F49AEL
        private const val BODY = 0x0C
        private const val BODY_LEN = 0x214
        /** The Key System's 0x38 bytes come first in the body, the link after them. */
        private const val KEYS_LEN = 0x38
        private const val LINK = BODY + KEYS_LEN
        private const val RECORD = 0x18
        private const val FLAGS = LINK + 0x48
        private const val WORKS = LINK + 0x4A
        private const val PROPS = LINK + 0x50
        private const val TEAM = LINK + 0x74
        private const val TEAM_LEN = 0x168
        private const val ALL_PROPS = 100
        /** The Musical's block, in the same place in both pairs of games. */
        private const val MUSICAL = 0x1F700
        /** The Key System in Black 2 / White 2's main data. */
        private const val MAIN_KEYS = 0x25828

        /** The flag each memory waits for, in the MEMORY LIST's order. */
        private const val PROPS_LINKED = -1
        private val MEMORIES = listOf(8, 13, 0, 15, 12, 0, PROPS_LINKED, 0)

        /** The titles' and the hints' first lines in the cart's text file [TEXT]. */
        const val TEXT = 67
        const val FIRST_TITLE = 144
        const val FIRST_HINT = 153
        const val COUNT = 8

        /**
         * The link in a Black 2 / White 2 file's [block] ([BLOCK]); one never written starts empty with the save's own keys
         * ([data]: the save's data). Null when the block is damaged: the game leaves its Key System shut then too.
         */
        internal fun of(block: ByteArray, data: ByteArray, titles: List<String>, hints: List<String>): SaveMemoryLink? {
            require(block.size == BLOCK_LEN)
            if (u32(block, 0) != MAGIC) {
                val empty = ByteArray(BLOCK_LEN)
                data.copyInto(empty, BODY, MAIN_KEYS, MAIN_KEYS + KEYS_LEN)
                return SaveMemoryLink(empty, titles, hints)
            }
            if (u16(block, 0x0A) != BODY_LEN || u16(block, 8) != Gen4SaveFile.crc16(block, BODY, BODY_LEN)) return null
            return SaveMemoryLink(block.copyOf(), titles, hints)
        }
    }
}
