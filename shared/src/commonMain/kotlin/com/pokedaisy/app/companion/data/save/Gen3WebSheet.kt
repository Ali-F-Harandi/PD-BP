package com.pokedaisy.app.companion.data.save

/**
 * A ROM hack's save layout and rules as one JSON sheet, for the website's save pages (/cloud/): the website has no ROM,
 * so the app sends what the save editor read from the player's own ROM ([Gen3SaveReader]: names, abilities, base stats,
 * growth, items and their pockets, the Pokédex) and the layout its saves are in ([Gen3SaveFormat]). The website's
 * `src/lib/saves/gen3.js` reads a save with it (`sheetRules`, `sheetFormat`) and `gen3-edit.js` edits it: keep the three
 * in step. Never game art or text beyond names; built on a worker, the cloud keeps one copy per sheet (functions/art.js).
 */
object Gen3WebSheet {
    /** Bumped when the sheet changes shape: devices send theirs again (2: types, type names, Hidden Power). */
    const val VERSION = 2

    /** Item ids looked at: expansion's 10-bit items, CFRU's below that. */
    private const val MAX_ITEM = 0x3FF

    /** The website's pocket names (gen3.js' FORMATS). */
    private fun pocketName(p: BagPocket) = p.name.lowercase()

    /**
     * The badges' first flag, where it's known: FireRed's (0x820) for a save in FireRed's shape (CFRU's, the in-place
     * FireRed hacks'), and for one in Emerald's the National Pokédex's flag less Emerald's distance (FLAG_BADGE01_GET is
     * 0x2F before FLAG_SYS_NATIONAL_DEX in pokeemerald and the expansion: Legacy's renumbered system flags move both).
     */
    fun badgeFlag(f: Gen3SaveFormat): Int? = when {
        f.partyOff == 0x38 -> 0x820
        f == Gen3SaveFormat.RUBY_SAPPHIRE -> 0x807
        f.nationalFlag > 0x2F -> f.nationalFlag - 0x2F
        else -> null
    }

    /**
     * Whether a Pokémon's Hidden Power is Gen 3's (the IVs' bits over the retail type numbers): a hack on the decomps' own
     * code ([RomGen3Rules]) whose types 1..17 (but 9) are retail's; not CFRU's or the expansion's, which work it out their way.
     */
    fun hiddenPower(rules: Gen3Rules): Boolean {
        if (rules !is RomGen3Rules) return false
        val names = rules.typeNames ?: return false
        val retail = com.pokedaisy.app.companion.data.typeNames
        // By the first four letters: the ROMs write FIGHT / ELECTR, the generated table Fighting / Electric.
        return (1..17).filter { it != 9 }.all { names[it]?.take(4) != null && names[it]?.take(4) == retail[it]?.uppercase()?.take(4) }
    }

    /**
     * [rules]' type names up to the highest type a species or move has: a table found by its names can run on into other
     * names (the expansion's trainer classes after its types).
     */
    fun usedTypeNames(rules: Gen3Rules): Map<Int, String> {
        val names = rules.typeNames ?: return emptyMap()
        var top = -1
        for (s in 1 until rules.eggSpecies) runCatching { rules.types(s) }.getOrNull()?.forEach { top = maxOf(top, it) }
        for (m in 1..rules.lastMove) runCatching { rules.moveType(m) }.getOrNull()?.let { top = maxOf(top, it) }
        return names.filterKeys { it <= top }
    }

    fun build(format: Gen3SaveFormat, rules: Gen3Rules, title: String? = null): String {
        val o = Json()
        o.obj {
            field("v", VERSION)
            title?.let { field("title", it) }
            key("format"); o.obj {
                field("id", format.name); field("label", format.label)
                field("sb2", format.saveBlock2Size); field("sb1", format.saveBlock1Size); field("storage", format.storageSize)
                field("partyCount", format.partyCountOff); field("party", format.partyOff); field("money", format.moneyOff)
                field("key", format.encryptionKeyOff); field("coins", format.coinsOff); field("flags", format.flagsOff); field("vars", format.varsOff)
                field("seen1", format.seen1Off); field("seen2", format.seen2Off)
                field("nationalMagicOff", format.nationalMagicOff); field("nationalMagic", format.nationalMagic)
                field("nationalVar", format.nationalVar); field("nationalVarValue", format.nationalVarValue); field("nationalFlag", format.nationalFlag)
                field("linkRsFlag", format.linkRsFlag); field("kanto", format.kanto); field("stackMax", format.stackMax)
                field("blockLead", format.blockLead); field("dexOwnedSb1", format.dexOwnedSb1Off); field("dexSeenSb1", format.dexSeenSb1Off)
                field("boxes", format.boxes); field("cfru", format.cfru); field("cfruLite", format.cfruLite)
                field("signature", format.signature); field("badgeFlag", badgeFlag(format))
                key("pockets"); o.arr { for (p in format.pockets) o.arr { o.value(pocketName(p.pocket)); o.value(p.off); o.value(p.slots) } }
            }
            key("rules"); o.obj {
                field("family", rules.family); field("egg", rules.eggSpecies); field("lastMove", rules.lastMove)
                field("nationalCount", rules.nationalCount); field("hiddenAbilityBit", rules.hiddenAbilityBit)
                field("plainRecords", rules.plainRecords); field("packedRecords", rules.packedRecords)
                field("abilityFromPersonality", rules.abilityFromPersonality)
                field("unown", rules.unown); field("shedinja", rules.shedinja)
                // Growth: each distinct EXP table once (levels 0..100), species by index.
                val tables = ArrayList<List<Long>>()
                val tableOf = HashMap<List<Long>, Int>()
                val abilityIds = mutableSetOf<Int>()
                key("species"); o.arr {
                    for (s in 0..rules.eggSpecies) {
                        val name = runCatching { rules.speciesName(s) }.getOrNull()
                        if (s == 0 || name == null) { o.nil(); continue }
                        val exp = (0..100).map { lv -> if (lv == 0) 0L else runCatching { rules.expForLevel(s, lv) }.getOrDefault(0L) }
                        val growth = tableOf.getOrPut(exp) { tables += exp; tables.size - 1 }
                        val abilities = runCatching { rules.abilities(s) }.getOrDefault(emptyList())
                        abilityIds += abilities
                        o.arr {
                            o.value(name)
                            o.value(runCatching { rules.nationalDex(s) }.getOrNull() ?: 0)
                            o.value(runCatching { rules.genderRatio(s) }.getOrDefault(255))
                            o.value(growth)
                            o.arr { abilities.forEach { o.value(it) } }
                            o.arr { runCatching { rules.baseStats(s) }.getOrDefault(IntArray(6)).forEach { o.value(it) } }
                            o.value(if (runCatching { rules.inRegionalDex(s) }.getOrDefault(false)) 1 else 0)
                            val types = runCatching { rules.types(s) }.getOrNull()
                            if (types == null) o.nil() else o.arr { o.value(types[0]); o.value(types[1]) }
                        }
                    }
                }
                key("expTables"); o.arr { for (t in tables) o.arr { t.forEach { o.value(it) } } }
                key("abilityNames"); o.obj { for (a in abilityIds.sorted()) field(a.toString(), runCatching { rules.abilityName(a) }.getOrDefault("")) }
                key("moves"); o.arr {
                    for (m in 0..rules.lastMove) {
                        val name = if (m == 0) null else runCatching { rules.moveName(m) }.getOrNull()
                        if (name == null) o.nil() else o.arr {
                            o.value(name); o.value(runCatching { rules.basePp(m) }.getOrDefault(0)); o.value(runCatching { rules.moveType(m) }.getOrNull())
                        }
                    }
                }
                // [name, pocket or null, 1 mail | 2 HM, the move a TM / HM teaches or 0].
                key("items"); o.obj {
                    for (i in 1..MAX_ITEM) {
                        val name = runCatching { rules.itemName(i) }.getOrNull()?.takeIf { it.isNotBlank() } ?: continue
                        key(i.toString()); o.arr {
                            o.value(name)
                            val pocket = runCatching { rules.pocketOf(i) }.getOrNull()
                            if (pocket == null) o.nil() else o.value(pocketName(pocket))
                            o.value((if (runCatching { rules.isMail(i) }.getOrDefault(false)) 1 else 0) or (if (runCatching { rules.isHm(i) }.getOrDefault(false)) 2 else 0))
                            o.value(runCatching { rules.tmHmMove(i) }.getOrNull() ?: 0)
                        }
                    }
                }
                key("typeNames"); o.obj { usedTypeNames(rules).forEach { (id, name) -> field(id.toString(), name) } }
                field("hiddenPower", hiddenPower(rules))
                key("tradeEvolutions"); o.arr {
                    for (e in rules.tradeEvolutions ?: com.pokedaisy.app.companion.data.save.tradeEvolutions) o.arr { o.value(e.species); o.value(e.item); o.value(e.into) }
                }
            }
        }
        return o.toString()
    }

    /** A small JSON writer (commonMain has no JSON library): commas and escapes, nothing else. */
    internal class Json {
        private val sb = StringBuilder()
        private val first = ArrayList<Boolean>()
        /** Right after a key: its value takes no comma. */
        private var afterKey = false

        private fun sep() {
            if (afterKey) { afterKey = false; return }
            if (first.isEmpty()) return
            if (first.last()) first[first.size - 1] = false else sb.append(',')
        }

        fun obj(body: Json.() -> Unit) { sep(); sb.append('{'); first += true; body(); first.removeAt(first.size - 1); sb.append('}') }
        fun arr(body: Json.() -> Unit) { sep(); sb.append('['); first += true; body(); first.removeAt(first.size - 1); sb.append(']') }

        fun key(k: String) { sep(); str(k); sb.append(':'); afterKey = true }

        fun field(k: String, v: Any?) { key(k); value(v) }

        fun value(v: Any?) {
            when (v) {
                null -> { sep(); sb.append("null") }
                is String -> { sep(); str(v) }
                is Boolean, is Int, is Long -> { sep(); sb.append(v.toString()) }
                else -> error("no JSON for ${v::class}")
            }
        }

        fun nil() = value(null)

        private fun str(s: String) {
            sb.append('"')
            for (c in s) when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> sb.append(c)
            }
            sb.append('"')
        }

        override fun toString() = sb.toString()
    }
}
