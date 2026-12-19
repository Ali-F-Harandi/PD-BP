package com.pokedaisy.app.companion.kits

/**
 * A kit's `[features]` table (docs/plans/game-kits.md, "Feature switches"): the QoL features its game shouldn't offer
 * ([off]), and where the app's own search for a feature's code missed it ([hints]). The app finds each feature's place
 * in a ROM by the code's shape (WildEncounters.find, InstantText.find, ...); a hack that moved that code past where the
 * search looks, or has two look-alikes, gets nothing. A hint names the place: the same shape is checked there, and only
 * if the kit's CRC32 of the [KitHint.BYTES] bytes there is the ROM's. What's written is always the feature's own patch,
 * never bytes from the kit.
 */
data class KitFeatures(
    val off: Set<KitFeature> = emptySet(),
    val hints: Map<KitFeature, List<KitHint>> = emptyMap(),
) {
    fun offers(f: KitFeature) = f !in off

    companion object {
        internal fun read(t: KitTomlTable, path: String): KitFeatures {
            fun fail(k: String, what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` $what")
            val off = when (val v = t.entries["off"]) {
                null -> emptySet()
                is KitValue.Arr -> v.items.map { item ->
                    val s = (item as? KitValue.Str)?.value ?: fail("off", "lists features by name, like 'instantText'")
                    KitFeature.byKey(s) ?: fail("off", "can't name $s (one of ${KitFeature.entries.joinToString { it.key }})")
                }.toSet()
                else -> fail("off", "is a list, like ['instantText']")
            }
            val hints = LinkedHashMap<KitFeature, List<KitHint>>()
            for ((k, v) in t.entries) {
                if (k == "off") continue
                val f = KitFeature.byKey(k) ?: fail(k, "isn't something [features] has")
                if (f in off) fail(k, "is also off")
                val items = when (v) {
                    is KitValue.Inline -> listOf(v)
                    is KitValue.Arr -> v.items.map { it as? KitValue.Inline ?: fail(k, "lists places as { at = 0x08..., crc32 = '...' }") }
                    else -> fail(k, "is a place, { at = 0x08..., crc32 = '...' }, or a list of them")
                }
                if (items.size !in f.places) fail(k, "takes ${f.placesText()}")
                hints[f] = items.map { p ->
                    p.entries.keys.firstOrNull { it != "at" && it != "crc32" }?.let { fail(k, "has `$it`: a place is only `at` and `crc32`") }
                    val at = (p.entries["at"] as? KitValue.Num)?.value ?: fail(k, "needs `at`, the place in the ROM (0x08...)")
                    if (at !in 0x08000000L..0x09FFFFFFL - KitHint.BYTES || at % 2 != 0L) fail(k, "`at` isn't a place of code in the ROM")
                    val crc = (p.entries["crc32"] as? KitValue.Str)?.value?.lowercase()
                        ?.takeIf { CRC.matches(it) } ?: fail(k, "needs `crc32`, 8 hex digits: the CRC32 of the ${KitHint.BYTES} bytes at `at`")
                    KitHint(at, crc.toLong(16))
                }
            }
            return KitFeatures(off, hints)
        }

        private val CRC = Regex("[0-9a-f]{8}")
    }
}

/** One place a feature's code is: ROM address [at] and the CRC32 of the [BYTES] bytes there ([crc32]). */
data class KitHint(val at: Long, val crc32: Long) {
    /** The ROM file offset of [at]. */
    val offset: Int get() = (at - 0x08000000L).toInt()

    companion object {
        /** How many bytes a hint's CRC32 covers. */
        const val BYTES = 32
    }
}

/**
 * The features a kit can switch: its key in `[features]`, and how many places it takes. The places,
 * in order, are where the app's search would have matched (docs/game-kits/README.md):
 */
enum class KitFeature(val key: String, val places: IntRange) {
    /** WILD ENCOUNTERS: StandardWildEncounter's first line (agbcc) or its `ldr` of the switch (gcc, CFRU). */
    WILD_ENCOUNTERS("wildEncounters", 1..1),
    /** INSTANT TEXT: RenderFont; Ruby / Sapphire: UpdateWindowText's PrintNextChar call, then its delay. */
    INSTANT_TEXT("instantText", 1..2),
    /** REUSABLE TMS: each `movs r0, #0xA9` before a TM's RemoveBagItem (FireRed 3, Emerald 1). */
    REUSABLE_TMS("reusableTms", 1..3),
    /** NO HMS NEEDED: ScrCmd_checkpartymove, then PartyHasMonWithSurf. */
    HM_FREE("hmFree", 2..2),
    /** EXP SHARE: Cmd_getexp (LEVEL CAP takes it too). */
    EXP_SHARE("expShare", 1..1),
    /** LEVEL CAP: Cmd_getexp, when EXP SHARE's isn't given. */
    LEVEL_CAP("levelCap", 1..1),
    /** LOW HP BEEP: the `movs r0, #SE_LOW_HEALTH` of its PlaySE call. */
    LOW_HP_BEEP("lowHpBeep", 1..1),
    /** FIELD POISON: UpdatePoisonStepCounter's DoPoisonFieldEffect call. */
    FIELD_POISON("fieldPoison", 1..1),
    /** POKéMON CENTER anywhere: gSpecials (its first entry HealPlayerParty). */
    POKEMON_CENTER("pokemonCenter", 1..1),
    ;

    fun placesText() = if (places.first == places.last) "${places.first} place${if (places.first > 1) "s" else ""}" else "${places.first} to ${places.last} places"

    companion object {
        fun byKey(k: String) = entries.firstOrNull { it.key == k }
    }
}
