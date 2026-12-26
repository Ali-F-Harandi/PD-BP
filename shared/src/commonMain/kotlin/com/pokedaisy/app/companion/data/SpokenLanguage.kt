package com.pokedaisy.app.companion.data

/**
 * A language READ ALOUD can say, by the letter a cart's game code ends in ([cart]). [label]: its own name, the same whatever
 * language the app is in. [initials] are said letter by letter, as the games write them; the signs' words are [male] and [female].
 */
enum class SpokenLanguage(
    val cart: Char, val tag: String, val country: String, val label: String,
    internal val initials: Set<String>, internal val male: String, internal val female: String,
    /** What the VOICE page says to try a voice. */
    val sample: String,
) {
    ENGLISH('E', "en", "US", "ENGLISH", words("HP PP TM HM PC TV ID SS VS OK EXP"), "male", "female", "Hello there! It's a lovely day for a walk."),
    SPANISH('S', "es", "ES", "ESPAÑOL", words("PS PP MT MO PC TV ID SS VS OK EXP"), "macho", "hembra", "¡Hola! Hace un día precioso para pasear."),
    FRENCH('F', "fr", "FR", "FRANÇAIS", words("PV PP CT CS PC TV ID SS VS OK EXP"), "mâle", "femelle", "Bonjour ! C'est une belle journée pour se promener."),
    GERMAN('D', "de", "DE", "DEUTSCH", words("KP AP TM VM PC TV ID SS VS OK EP"), "männlich", "weiblich", "Hallo! Heute ist ein schöner Tag für einen Spaziergang."),
    ITALIAN('I', "it", "IT", "ITALIANO", words("PS PP MT MN PC TV ID SS VS OK ESP"), "maschio", "femmina", "Ciao! È una bella giornata per una passeggiata.");

    companion object {
        /** The language of the cart with this game code; null for one no voice here speaks (Japanese). */
        fun ofCart(gameCode: String?): SpokenLanguage? = gameCode?.getOrNull(3)?.let { c -> entries.firstOrNull { it.cart == c } }
        fun of(tag: String?): SpokenLanguage? = entries.firstOrNull { it.tag == tag }
    }
}

private fun words(all: String) = all.split(' ').toSet()
