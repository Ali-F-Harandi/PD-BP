package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.KitLimits
import com.pokedaisy.app.companion.kits.KitTomlDoc
import com.pokedaisy.app.companion.kits.KitTomlTable
import com.pokedaisy.app.companion.kits.KitValue

/**
 * One table of a game kit's `[config]` (or a record spelled out under it, `[config.pokedex]`), as KitConfigsGen.kt's
 * builders read it: each field through the accessor for its type, which takes the value from the table or keeps
 * [the base's][kitBuildNativeConfig]. Every key read is noted, so [unread] can refuse one no field has (a typo would
 * otherwise do nothing quietly). Numbers go through [KitValueRules]: a kit's values stay in the ranges the app's own
 * configs use.
 */
class KitNode internal constructor(
    private val doc: KitTomlDoc,
    private val table: KitTomlTable,
    val path: String,
    /** A build's table ([build.<name>.config]): a record spelled out without a `base` starts from the one the build
     * inherits, not from nothing (gamedata's own rule, which the kit's main [config] keeps). */
    private val inherit: Boolean = false,
) {
    private val read = HashSet<String>()
    private val children = ArrayList<KitNode>()

    /** The name this table's `base` gives (a spelled-out record's), or null. */
    internal fun baseName(): String? {
        read += "base"
        return when (val v = table.entries["base"]) {
            null -> null
            is KitValue.Str -> v.value
            else -> fail("base", "should name a record")
        }
    }

    /** This table's name and the record tables under it that were read. */
    fun tablesRead(): List<String> = listOf(table.name) + children.flatMap { it.tablesRead() }

    /** Keys nothing read, here and in the records under it. */
    fun unread(): List<String> =
        table.entries.keys.filter { it !in read }.map { "$path.$it" } + children.flatMap { it.unread() }

    private fun fail(name: String, what: String): Nothing =
        throw KitError("Line ${table.lines[name] ?: table.line}: `$path.$name` $what")

    private fun get(name: String): KitValue? {
        read += name
        return table.entries[name]
    }

    /** Whether the table sets [name] (a required field that may be `'none'`). */
    fun has(name: String): Boolean = table.entries.containsKey(name)

    private fun <T> named(name: String, v: KitValue, refs: ((String) -> T)?): T? {
        if (v !is KitValue.Inline) return null
        val keys = v.entries.keys
        return when {
            keys == setOf("ref") || keys == setOf("kotlin") -> {
                val n = (v.entries.values.single() as? KitValue.Str)?.value ?: fail(name, "names a value with a string")
                (refs ?: fail(name, "can't name a value")).invoke(n)
            }
            else -> null
        }
    }

    /** `{ from = <config>, field = <name> }`: a built-in config's value. */
    private fun from(name: String, v: KitValue): Any? {
        if (v !is KitValue.Inline || "from" !in v.entries) return null
        if (!(v.entries.keys == setOf("from") || v.entries.keys == setOf("from", "field"))) fail(name, "takes from (and field) only")
        val cfg = (v.entries["from"] as? KitValue.Str)?.value ?: fail(name, "from names a config")
        val field = (v.entries["field"] as? KitValue.Str)?.value ?: name
        val c = kitBaseConfig(cfg) ?: fail(name, "from: no config $cfg")
        return kitConfigField(c, field)
    }

    private fun num(name: String, v: KitValue): Long = (v as? KitValue.Num)?.value ?: fail(name, "should be a number")

    @Suppress("UNCHECKED_CAST")
    fun <T> long(name: String, def: T, refs: ((String) -> Long)?): T {
        val v = get(name) ?: return def
        from(name, v)?.let { return (it as? Long ?: fail(name, "from: that field isn't a number")) as T }
        named(name, v, refs)?.let { return it as T }
        if (KitValueRules.isCrc(name)) return KitValueRules.crc(num(name, v)) { fail(name, it) } as T
        return KitValueRules.long(num(name, v)) { fail(name, it) } as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> int(name: String, def: T, refs: ((String) -> Int)?): T {
        val v = get(name) ?: return def
        from(name, v)?.let { return (it as? Int ?: fail(name, "from: that field isn't a number")) as T }
        named(name, v, refs)?.let { return it as T }
        return KitValueRules.int(num(name, v)) { fail(name, it) } as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> bool(name: String, def: T, refs: ((String) -> Boolean)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        return ((v as? KitValue.Bool)?.value ?: fail(name, "should be true or false")) as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> char(name: String, def: T, refs: ((String) -> Char)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        val s = (v as? KitValue.Str)?.value ?: fail(name, "should be one letter")
        if (s.length != 1) fail(name, "should be one letter")
        return s[0] as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> string(name: String, def: T, refs: ((String) -> String)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        return ((v as? KitValue.Str)?.value ?: fail(name, "should be a string")) as T
    }

    /** A number that may be absent (`'none'`). */
    fun intOrNull(name: String, def: Int?, refs: ((String) -> Int?)?): Int? {
        val v = get(name) ?: return def
        if (v == NONE) return null
        named(name, v, refs)?.let { return it }
        return KitValueRules.int(num(name, v)) { fail(name, it) }
    }

    /** An address that may be absent (`'none'`). */
    fun longOrNull(name: String, def: Long?, refs: ((String) -> Long?)?): Long? {
        val v = get(name) ?: return def
        if (v == NONE) return null
        named(name, v, refs)?.let { return it }
        return KitValueRules.long(num(name, v)) { fail(name, it) }
    }

    fun stringOrNull(name: String, def: String?, refs: ((String) -> String?)?): String? {
        val v = get(name) ?: return def
        if (v == NONE) return null
        named(name, v, refs)?.let { return it }
        return (v as? KitValue.Str)?.value ?: fail(name, "should be a string")
    }

    fun intRangeOrNull(name: String, def: IntRange?, refs: ((String) -> IntRange?)?): IntRange? {
        val v = get(name) ?: return def
        if (v == NONE) return null
        named(name, v, refs)?.let { return it }
        val items = (v as? KitValue.Arr)?.items ?: fail(name, "should be [first, last]")
        if (items.size != 2) fail(name, "should be [first, last]")
        val (a, b) = items.map { KitValueRules.int(num(name, it)) { m -> fail(name, m) } }
        return a..b
    }

    fun itemDescsOrNull(name: String, def: ItemDescTable?, refs: ((String) -> ItemDescTable?)?): ItemDescTable? {
        val v = get(name) ?: return def
        if (v == NONE) return null
        named(name, v, refs)?.let { return it }
        return itemDescs(name, v as? KitValue.Inline ?: fail(name, "should be an inline table"))
    }

    private fun itemDescs(name: String, t: KitValue.Inline): ItemDescTable {
        val allowed = setOf("preset", "base", "stride", "descOff", "idOff", "first", "count", "next")
        t.entries.keys.firstOrNull { it !in allowed }?.let { fail(name, "has no $it") }
        fun n(k: String) = when (val v = t.entries[k]) {
            null -> null
            is KitValue.Inline -> kitItemDescsRef((v.entries["ref"] as? KitValue.Str)?.value ?: fail(name, "$k names a value with ref"))
            else -> KitValueRules.long(num(name, v)) { m -> fail(name, m) }
        }
        val base = n("base") ?: fail(name, "needs base")
        val count = n("count")?.toInt() ?: Int.MAX_VALUE
        val preset = (t.entries["preset"] as? KitValue.Str)?.value
        if (preset != null) {
            if (t.entries.keys - setOf("preset", "base", "count") != emptySet<String>()) fail(name, "with a preset takes base and count")
            return when (preset) {
                "vanilla" -> vanillaItems(base, count)
                "japanese" -> japaneseItems(base, count)
                else -> fail(name, "has no preset $preset")
            }
        }
        val next = when (val nx = t.entries["next"]) {
            null, NONE -> null
            is KitValue.Inline -> itemDescs(name, nx)
            else -> fail(name, "next should be an inline table")
        }
        return ItemDescTable(base, (n("stride") ?: fail(name, "needs stride")).toInt(), (n("descOff") ?: fail(name, "needs descOff")).toInt(),
            idOff = n("idOff")?.toInt() ?: ItemDescTable(0, 0, 0).idOff, first = n("first")?.toInt() ?: ItemDescTable(0, 0, 0).first,
            count = count, next = next)
    }

    private fun numbers(name: String, v: KitValue, longs: Boolean): List<Long> =
        ((v as? KitValue.Arr)?.items ?: fail(name, "should be a list of numbers")).map {
            val x = num(name, it)
            if (longs && KitValueRules.isCrc(name)) KitValueRules.crc(x) { m -> fail(name, m) }
            else if (longs) KitValueRules.long(x) { m -> fail(name, m) } else KitValueRules.int(x) { m -> fail(name, m) }.toLong()
        }

    @Suppress("UNCHECKED_CAST")
    fun <T> longList(name: String, def: T, refs: ((String) -> List<Long>)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        return (numbers(name, v, true)) as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> intList(name: String, def: T, refs: ((String) -> List<Int>)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        return (numbers(name, v, false).map { it.toInt() }) as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> intSet(name: String, def: T, refs: ((String) -> Set<Int>)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        val l = numbers(name, v, false).map { it.toInt() }
        if (l.toSet().size != l.size) fail(name, "lists a number twice")
        return (l.toSet()) as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> longSet(name: String, def: T, refs: ((String) -> Set<Long>)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        val l = numbers(name, v, true)
        if (l.toSet().size != l.size) fail(name, "lists a number twice")
        return (l.toSet()) as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> intMap(name: String, def: T, refs: ((String) -> Map<Int, Int>)?): T {
        val v = get(name) ?: return def
        named(name, v, refs)?.let { return it as T }
        val pairs = (v as? KitValue.Arr)?.items ?: fail(name, "should be [[key, value], ...]")
        val out = LinkedHashMap<Int, Int>()
        for (p in pairs) {
            val kv = numbers(name, p, false)
            if (kv.size != 2) fail(name, "should be [[key, value], ...]")
            if (kv[0].toInt() in out) fail(name, "has a key twice")
            out[kv[0].toInt()] = kv[1].toInt()
        }
        return (out) as T
    }

    /** A field that names a value ([refs]: the names it may use), or `'none'` where it may be null. */
    @Suppress("UNCHECKED_CAST")
    fun <T> ref(name: String, def: T, nullable: Boolean, refs: ((String) -> T)?): T {
        val v = get(name) ?: return def
        if (v == NONE) return if (nullable) null as T else fail(name, "can't be none")
        named(name, v, refs)?.let { return it }
        val n = (v as? KitValue.Str)?.value ?: fail(name, "should name a value")
        return (refs ?: fail(name, "can't name a value")).invoke(n)
    }

    /** A record: named like [ref], or spelled out as the table under this one (`[config.pokedex]`). */
    fun <T> record(name: String, def: T, nullable: Boolean, refs: ((String) -> T)?, build: (KitNode, String?, T?) -> T): T {
        val sub = doc.table("${table.name}.$name")
        if (sub != null) {
            if (name in table.entries) fail(name, "is set here and spelled out in [${sub.name}]")
            read += name
            // Under a record spelled out on a `base` ([config.fieldItems] on FIELD_ITEMS_EMERALD), a record without one
            // ([config.fieldItems.fly]) starts from that base's own: a kit changes a few of its numbers. The config's
            // own records keep gamedata's rule (no base = from nothing).
            val fromParent = inherit || ('.' in path && table.entries.containsKey("base"))
            val node = KitNode(doc, sub, "$path.$name", fromParent)
            children += node
            return build(node, node.baseName(), if (fromParent) def else null)
        }
        return ref(name, def, nullable, refs)
    }

    private companion object {
        val NONE = KitValue.Str("none")
    }
}

/** A field a builder needs when the kit names no base. */
internal fun <T : Any> kitRequired(v: T?, name: String): T = v ?: throw KitError("`$name` must be set (the kit's config has no base)")

/** A field a builder needs when the kit names no base, which may be `'none'` (so [kitRequired] can't tell). */
internal fun kitMissing(name: String): Nothing = throw KitError("`$name` must be set (the kit's config has no base)")

/** A name a kit gave that isn't one of the values the app has for [field]. */
internal fun kitUnknown(field: String, name: String): Nothing =
    throw KitError("`$field` can't be ${name.take(60)}: the app has no value by that name")

/**
 * The ranges a kit's numbers must keep (the app's own configs all do: `KitRoundTripTest`). A config's numbers are
 * GBA addresses (IWRAM, EWRAM, the ROM and its mirrors, save RAM) or small offsets, sizes, ids and flags.
 */
object KitValueRules {
    // Everything below the end of save RAM (0x0E00FFFF, past the ROM's mirrors), or a small negative (-1 = none).
    inline fun long(v: Long, fail: (String) -> Nothing): Long =
        if (v in -0x10000L..0x0E00FFFFL) v else fail("is out of range (${v.toString(16)})")

    inline fun int(v: Long, fail: (String) -> Nothing): Int =
        if (v in -0x10000L..0x0E00FFFFL) v.toInt() else fail("is out of range (${v.toString(16)})")

    /** A code CRC32 (`codeCrcs`, `canLearnCrc`...: a field whose name ends in Crc / Crcs). */
    inline fun crc(v: Long, fail: (String) -> Nothing): Long =
        if (v in 0L..0xFFFFFFFFL) v else fail("isn't a CRC32 (${v.toString(16)})")

    fun isCrc(name: String) = name.endsWith("Crc") || name.endsWith("Crcs")
}
