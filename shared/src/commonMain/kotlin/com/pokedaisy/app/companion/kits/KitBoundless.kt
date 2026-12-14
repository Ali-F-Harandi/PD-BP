package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.BoundlessBlack2

/**
 * A DS kit's `[boundless]` (docs/game-kits/README.md): one Boundless Black 2 build the app doesn't know, told by its ARM9
 * like the built-in ones ([BoundlessBlack2.Build]) and read with the same code at its own offsets. The one way a kit adds to
 * a DS cart the app already reads (code IMWE): a new build moves the tables its added code keeps, nothing else (the
 * game's RAM, save and overlays stay Black 2's), so the offsets are all a build needs.
 *
 * `base` (optional) starts from a built-in build ("v1.0.9"); the rest are numbers, each over the one before: the base's,
 * the kit's own `[boundless]`, then a build's `[build.<name>.boundless]`. What comes out must have every field but the
 * [OPTIONAL] ones (from 1.7.1-beta.5, for v1.1.0's kind of build): `arm9Offset`, the header's ARM9 offset (one of [ARM9_OFFSETS],
 * the two the native side knows), and `machineCount` / `machineStride`, the added machines' records.
 */
internal object KitBoundless {
    private val FIELDS = listOf(
        "arm9Crc", "arm9Size", "chart", "newSpecies", "itemIconGaps", "itemIconGapCount", "newMachines", "itcmInArm9", "ramShift",
    )
    private val OPTIONAL = listOf("arm9Offset", "machineCount", "machineStride")
    /** The header ARM9 offsets the native check (pk_nds_boundless_black2) takes a kit's ARM9 size at. */
    private val ARM9_OFFSETS = setOf(BoundlessBlack2.SIG_ARM9_OFFSET, BoundlessBlack2.V1_1_0.arm9Offset)

    /** The fields [t] sets over [parent]'s ([parent] may be partial). */
    fun fields(t: KitTomlTable?, path: String, parent: Map<String, Long>): Map<String, Long> {
        val out = LinkedHashMap(parent)
        if (t == null) return out
        for ((k, v) in t.entries) {
            fun fail(what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` $what")
            if (k == "base") {
                val name = (v as? KitValue.Str)?.value ?: fail("should be a string")
                val b = BoundlessBlack2.BUILDS.firstOrNull { it.version == name }
                    ?: fail("is one of the builds the app knows: ${BoundlessBlack2.BUILDS.joinToString { it.version }}")
                out.putAll(of(b))
                continue
            }
            if (k !in FIELDS && k !in OPTIONAL) fail("isn't something [boundless] has (${(FIELDS + OPTIONAL).joinToString()} and base)")
            out[k] = (v as? KitValue.Num)?.value ?: fail("should be a number")
        }
        return out
    }

    /** The build [f] describes, checked; [game] names it (its version, its SHA-1 if any). */
    fun build(f: Map<String, Long>, path: String, game: KitGame, name: String?): BoundlessBlack2.Build {
        FIELDS.firstOrNull { it !in f }?.let { throw KitError("[$path] needs $it (or a `base` build that has it)") }
        fun v(k: String, range: LongRange): Long = f.getValue(k).also {
            if (it !in range) throw KitError("`$path.$k` (0x${it.toString(16)}) is ${range.first.hex()} to ${range.last.hex()}")
        }
        val arm9Size = v("arm9Size", 0x80000L..0x200000L)
        val unpacked = 0x0L..0x400000L
        val shift = v("ramShift", 0L..0x10000L)
        if (shift % 4 != 0L) throw KitError("`$path.ramShift` is a multiple of 4")
        val arm9Offset = f["arm9Offset"] ?: BoundlessBlack2.SIG_ARM9_OFFSET
        if (arm9Offset !in ARM9_OFFSETS) {
            throw KitError("`$path.arm9Offset` (0x${arm9Offset.toString(16)}) is one of ${ARM9_OFFSETS.joinToString { it.hex() }}")
        }
        fun optional(k: String, default: Int, range: IntRange): Int = (f[k] ?: default.toLong()).also {
            if (it !in range.first.toLong()..range.last.toLong()) throw KitError("`$path.$k` ($it) is ${range.first} to ${range.last}")
        }.toInt()
        val machineCount = optional("machineCount", BoundlessBlack2.NEW_MACHINE_COUNT, 1..BoundlessBlack2.LAST_ITEM - BoundlessBlack2.LAST_RETAIL_ITEM)
        val machineStride = optional("machineStride", 6, 4..16)
        return BoundlessBlack2.Build(
            version = game.gameVersion ?: name ?: "kit",
            sha1 = game.sha1s.firstOrNull().orEmpty(),
            arm9Crc = v("arm9Crc", 0L..0xFFFFFFFFL),
            chart = v("chart", unpacked).toInt(),
            newSpecies = v("newSpecies", unpacked).toInt(),
            itemIconGaps = v("itemIconGaps", unpacked).toInt(),
            itemIconGapCount = v("itemIconGapCount", 0L..(BoundlessBlack2.LAST_ITEM - BoundlessBlack2.LAST_RETAIL_ITEM).toLong()).toInt(),
            newMachines = v("newMachines", unpacked).toInt(),
            itcmInArm9 = v("itcmInArm9", unpacked).toInt(),
            ramShift = shift,
            arm9Size = arm9Size,
            arm9Offset = arm9Offset,
            machineCount = machineCount,
            machineStride = machineStride,
        )
    }

    private fun of(b: BoundlessBlack2.Build): Map<String, Long> = mapOf(
        "arm9Crc" to b.arm9Crc, "arm9Size" to b.arm9Size, "chart" to b.chart.toLong(), "newSpecies" to b.newSpecies.toLong(),
        "itemIconGaps" to b.itemIconGaps.toLong(), "itemIconGapCount" to b.itemIconGapCount.toLong(),
        "newMachines" to b.newMachines.toLong(), "itcmInArm9" to b.itcmInArm9.toLong(), "ramShift" to b.ramShift,
        "arm9Offset" to b.arm9Offset, "machineCount" to b.machineCount.toLong(), "machineStride" to b.machineStride.toLong(),
    )

    private fun Long.hex() = "0x" + toString(16)
}
