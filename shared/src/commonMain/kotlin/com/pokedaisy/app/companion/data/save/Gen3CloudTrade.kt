package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.speciesNames
import com.pokedaisy.app.companion.i18n.tr

/**
 * Trades between friends' saves through the cloud, one side at a time ([Gen3Trade] has both saves at hand; here each
 * player's device or browser writes only its own): the games' rules ([Gen3Trade]'s, by the facts the other side's offer
 * carries) and what a trade does to the save that receives ([Gen3Trade]'s arrival: the Pokédex told, the trade
 * evolution and its rename, Ruby / Sapphire's National Dex). The website's `src/lib/saves/gen3-trade.js` and
 * `gen3-edit.js` (receive / afterTrade) are this in JavaScript: keep them in step. A ROM hack's save trades only with
 * saves of the same hack ([Side.rules]: its own regional Pokédex, mail, trade evolutions and names, read from its ROM).
 */
object Gen3CloudTrade {
    /**
     * One side of a trade: its game's family, its National Dex, FireRed / LeafGreen's link with Hoenn, English or not, and
     * a ROM hack's [rules] (null for retail: the generated tables).
     */
    data class Side(
        val label: String, val format: Gen3SaveFormat, val national: Boolean, val linkRs: Boolean, val english: Boolean,
        val rules: Gen3Rules? = null,
    ) {
        /** The family the cloud's offers carry: RS / E / FRLG, a hack's own after its shape's (E:unbound): functions/friends.js' cleanGame. */
        val family: String get() = familyOf(format) + (rules?.let { ":${it.family}" } ?: "")
    }

    /** RS / E / FRLG; a hack's save by its shape (FireRed's SaveBlock1, or Emerald's). */
    fun familyOf(format: Gen3SaveFormat): String = when {
        format == Gen3SaveFormat.RUBY_SAPPHIRE -> "RS"
        format == Gen3SaveFormat.FIRERED_LEAFGREEN || format.partyOff == 0x38 -> "FRLG"
        else -> "E"
    }

    /** [editor]'s rules when they're a ROM hack's own (a randomized cart keeps retail's family: same species, items, names). */
    fun hackRules(editor: Gen3SaveEditor): Gen3Rules? = editor.file.rules.takeIf { it.family != RETAIL }

    fun formatOf(family: String): Gen3SaveFormat? = when (family) {
        "RS" -> Gen3SaveFormat.RUBY_SAPPHIRE
        "FRLG" -> Gen3SaveFormat.FIRERED_LEAFGREEN
        "E" -> Gen3SaveFormat.EMERALD
        else -> null
    }

    /** The retail English games, by the library's name the app puts on a cloud save. */
    fun englishRetail(title: String?): Boolean = Regex("^Pokémon (FireRed|LeafGreen|Emerald|Ruby|Sapphire)$").matches(title.orEmpty())

    /**
     * [bytes] read as a retail Gen 3 save, whichever family it is, or null. A family's checksums also hold for another
     * whose blocks are a few bytes longer when those bytes are blank (FireRed's in Emerald's sizes), so of the families
     * that read, the one whose layout makes sense wins (a party that reads), then the smaller blocks: the website's
     * gen3.js parseSave does the same.
     */
    fun open(bytes: ByteArray): Gen3SaveEditor? = listOf(Gen3SaveFormat.EMERALD, Gen3SaveFormat.FIRERED_LEAFGREEN, Gen3SaveFormat.RUBY_SAPPHIRE)
        .mapNotNull { (Gen3SaveFile.parse(bytes, it) as? Gen3SaveFile.Parsed.Ok)?.let { ok -> Gen3SaveEditor(ok.save) } }
        .sortedWith(compareByDescending<Gen3SaveEditor> { layoutScore(it) }.thenBy { it.file.format.saveBlock2Size })
        .firstOrNull()

    private fun layoutScore(ed: Gen3SaveEditor): Int {
        val d = runCatching { ed.data }.getOrNull() ?: return 0
        val count = runCatching { d.partyCount }.getOrDefault(-1)
        if (count !in 0..6) return 0
        return 1 + runCatching { d.party.count { !it.mon.isEmpty && !it.mon.isBadEgg } }.getOrDefault(0)
    }

    fun sideOf(editor: Gen3SaveEditor, label: String, english: Boolean): Side {
        val f = editor.file.format
        return Side(label, f, editor.nationalDex, f.linkRsFlag < 0 || editor.flag(f.linkRsFlag), english, hackRules(editor))
    }

    /** [editor] read in [format] with a ROM hack's [rules] (its cart's: the app's SaveFileEdits), or null. */
    fun openHack(bytes: ByteArray, format: Gen3SaveFormat, rules: Gen3Rules): Gen3SaveEditor? =
        (Gen3SaveFile.parse(bytes, format, rules) as? Gen3SaveFile.Parsed.Ok)?.let { Gen3SaveEditor(it.save) }
            ?.takeIf { runCatching { Gen3SaveData(it.file).mismatch() }.getOrNull() == null }

    /** Why the two games can't link at all, or null. */
    fun linkBlocker(a: Side, b: Side): String? {
        // A ROM hack only with its own kind: its species, moves and items are its own.
        if (a.family.contains(':') || b.family.contains(':')) return if (a.family == b.family) null else tr("{0} and {1} can't link", a.label, b.label)
        val frlg = listOf(a, b).filter { it.format == Gen3SaveFormat.FIRERED_LEAFGREEN }
        if (frlg.size != 1 || frlg.single().linkRs) return null
        return tr("{0} links with Ruby, Sapphire and Emerald only after the Sevii Islands", frlg.single().label)
    }

    /** Why [mon] can't go from [from] to [to], or null if the games would trade it ([Gen3Trade.blocker]'s rules). */
    fun blocker(mon: Gen3BoxMon, from: Side, to: Side): String? {
        if (mon.isEmpty) return tr("There's no Pokémon there")
        if (mon.isBadEgg) return tr("A Bad Egg can't be traded")
        linkBlocker(from, to)?.let { return it }
        // Both sides are the same hack here (linkBlocker): its rules for both.
        val hack = from.rules ?: to.rules
        val label = (hack?.speciesName(mon.species) ?: speciesNames[mon.species])?.uppercase() ?: "#${mon.species}"
        for (side in listOf(from, to)) {
            if ((side.format == Gen3SaveFormat.RUBY_SAPPHIRE && hack == null) || side.national) continue
            if (mon.isEgg) return tr("{0} has no National Dex yet, so no eggs", side.label)
            val regional = hack?.inRegionalDex(mon.species) ?: Gen3Trade.inRegionalDex(mon.species, side.format)
            if (!regional) return tr("{0} has no National Dex yet, so no {1}", side.label, label)
        }
        if (hack == null && (mon.species == SPECIES_MEW || mon.species == SPECIES_DEOXYS) && !mon.fatefulEncounter) {
            return tr("This {0} isn't from an event, so the games won't trade it", label)
        }
        val staysWithSave = if (hack != null) hack.isMail(mon.heldItem) else mon.heldItem in MAIL_ITEMS || mon.heldItem == ITEM_ENIGMA_BERRY
        if (staysWithSave) return tr("Mail and Enigma Berries stay with their save: take it off in the game first")
        return null
    }

    /** The trade evolution [mon] goes through arriving in [to], or null. */
    fun evolution(mon: Gen3BoxMon, to: Side): TradeEvolution? {
        if (mon.isEmpty || mon.isBadEgg || mon.isEgg) return null
        val hack = to.rules
        if (hack != null) {
            // A hack's own list and its own Everstone (by name: its item ids are its own); it renames by its own names.
            if (hack.itemName(mon.heldItem).equals("Everstone", ignoreCase = true)) return null
            return (hack.tradeEvolutions ?: tradeEvolutions).firstOrNull { it.species == mon.species && (it.item == 0 || it.item == mon.heldItem) }
        }
        if (!to.english || mon.heldItem == ITEM_EVERSTONE) return null
        return tradeEvolutions.firstOrNull { it.species == mon.species && (it.item == 0 || it.item == mon.heldItem) }
    }

    /** Whether [editor]'s party or PC holds the Pokémon with [personality] and [otId]. */
    fun holds(editor: Gen3SaveEditor, personality: Long, otId: Long): Boolean {
        val d = editor.data
        val party = d.party.any { it.mon.personality == personality && it.mon.otId == otId && !it.mon.isEmpty }
        return party || d.boxes.any { b -> b.mons.any { !it.isEmpty && it.personality == personality && it.otId == otId } }
    }

    /** The PC Pokémon at [at] as its 80-byte record. */
    fun record(editor: Gen3SaveEditor, at: BoxSlot): ByteArray {
        if (editor.data.mon(at).isEmpty) throw TradeRefused(tr("There's no Pokémon there"))
        return editor.record(at)
    }

    /** Empties PC [at]: the Pokémon left in a trade. */
    fun takeOut(editor: Gen3SaveEditor, at: BoxSlot) {
        if (editor.data.mon(at).isEmpty) throw TradeRefused(tr("There's no Pokémon there"))
        editor.takeOut(MonRef.Pc(at))
    }

    /**
     * [record] (from a friend's save) into the first empty PC slot of [editor], as a trade lands it: the Pokédex told,
     * then [evolution] applied (the item it needed used up, its name following when it was the species' own). Returns
     * where it went. Refused for an unreadable record, one this save already has, or a full PC.
     */
    fun receive(editor: Gen3SaveEditor, record: ByteArray, evolution: TradeEvolution?): BoxSlot {
        if (record.size != Gen3BoxMon.SIZE) throw TradeRefused(tr("That Pokémon can't be read"))
        val mon = Gen3BoxMon.read(record, 0, editor.file.rules)
        if (mon.isEmpty || mon.isBadEgg) throw TradeRefused(tr("That Pokémon can't be read"))
        if (holds(editor, mon.personality, mon.otId)) throw TradeRefused(tr("This save already has that Pokémon"))
        val at = (0 until editor.file.format.boxes * Gen3SaveData.BOX_SLOTS).map { BoxSlot(it / Gen3SaveData.BOX_SLOTS, it % Gen3SaveData.BOX_SLOTS) }
            .firstOrNull { editor.data.mon(it).isEmpty } ?: throw TradeRefused(tr("The PC is full"))
        if (!mon.isEgg) editor.markCaught(mon.species, mon.personality)
        val landed = if (evolution == null || mon.isEgg) record else {
            val hack = hackRules(editor)
            val newName = if (hack == null) {
                val oldName = Gen3Trade.englishName(mon.species)
                val renamed = oldName != null && mon.nicknameBytes.takeWhile { it != 0xFF.toByte() } == oldName.takeWhile { it != 0xFF.toByte() }
                if (renamed) Gen3Trade.englishName(evolution.into) else null
            } else hackRename(mon, evolution.into, hack)
            editor.markCaught(evolution.into, mon.personality)
            mon.withChanges(
                species = evolution.into,
                heldItem = if (evolution.item != 0) 0 else null,
                nickname = newName,
            )
        }
        editor.putIncoming(MonRef.Pc(at), landed)
        return at
    }

    /**
     * EvolutionRenameMon in a hack: a Pokémon still called by its species' name (its own names, in the case the save has it)
     * takes the new species' name; null when it was nicknamed or the new name can't be written.
     */
    private fun hackRename(mon: Gen3BoxMon, into: Int, rules: Gen3Rules): ByteArray? {
        val old = rules.speciesName(mon.species) ?: return null
        val now = rules.speciesName(into) ?: return null
        val shown = mon.nickname ?: return null
        if (!shown.equals(old, ignoreCase = true)) return null
        val name = if (shown == shown.uppercase() && shown != shown.lowercase()) now.uppercase() else now
        return name.takeIf { it.length <= Gen3BoxMon.NICKNAME_BYTES && Gen3Names.encodable(it) }?.let { Gen3Names.encode(it, Gen3BoxMon.NICKNAME_BYTES) }
    }

    /** What any trade with [partnerFamily] does after: Ruby / Sapphire get their National Dex from the other games. */
    fun afterTrade(editor: Gen3SaveEditor, partnerFamily: String) {
        if (editor.file.format == Gen3SaveFormat.RUBY_SAPPHIRE && partnerFamily != "RS" && !editor.nationalDex) editor.enableNationalDex()
    }
}
