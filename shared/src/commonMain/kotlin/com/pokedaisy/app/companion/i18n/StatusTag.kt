package com.pokedaisy.app.companion.i18n

/** The German games' letters for a status (German HeartGold's party screen); badly poisoned reads as poisoned there. */
private val GERMAN_STATUS = mapOf(
    "FNT" to "BSG", "PSN" to "GIF", "TOX" to "GIF", "SLP" to "SLF", "BRN" to "BRT", "FRZ" to "GFR",
)

/**
 * A status label (MonView.status's "PSN", "FNT"...) as its tag is drawn: the code compares the English ones, so only what
 * draws a tag asks for this. Not in the tables ([translations]): only German's letters have been looked up in the game, the
 * other languages keep the English.
 */
fun statusTag(label: String): String = if (L10n.language == AppLanguage.DE) GERMAN_STATUS[label] ?: label else label
