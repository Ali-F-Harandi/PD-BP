package com.pokedaisy.app.companion.i18n

import com.pokedaisy.app.diag.BugReportCode

/**
 * VIEW MODERN's letter case (the user's call, 2026-11-29): only the top level is in capitals (page titles, section bands,
 * group tabs, the tab bar, tags); every other label reads as a sentence: "FF SPEED" -> "FF speed", "CREATE A THEME" ->
 * "Create a theme", "SHOWN" -> "Shown". The app's words are written in capitals everywhere (RETRO draws them so), so this
 * turns a label already in capitals into its sentence form when it's drawn; text with any small letter is left as it is
 * (names read from a game, the player's own words, descriptions).
 *
 * Short forms and names keep their own spelling ([KEEP], [NAMES]); German capitalises its nouns, which can't be told from
 * the word alone, so there every word keeps its capital but a few small ones ([GERMAN_SMALL]); Japanese and Korean have no case.
 */
object ModernCase {
    /** Short forms with a vowel (the rule below keeps ones without: FF, PC, HP, DS, GBC, TM...). */
    private val KEEP = setOf(
        "HUD", "GBA", "EXP", "IV", "EV", "RA", "CPU", "FPS", "OK", "KO", "ID", "ROM", "BIOS", "USB", "UI",
        "QR", "USA", "EU", "JPEG", "PNG", "GIF", "TTF", "OTF", "AI", "OT", "VS", "NPC", "IP", "DNS", "API", "AM", "PM",
        "PKMN", "BGM", "SHA", "IPS", "UPS", "BPS", "TV", "LED", "OLED", "GPU", "SOC",
    )

    /** German short forms with a vowel: experience points, a move's PP ("EP-Teiler", "AP-Plus") and paralysis ([statusTag]). */
    private val GERMAN_KEEP = setOf("EP", "AP", "PAR")

    /** Names spelled their own way, by their capitals. */
    private val NAMES = mapOf(
        "POKEDAISY" to "PokeDaisy", "POKéMON" to "Pokémon", "POKéDEX" to "Pokédex",
        "POKé" to "Poké", "IVS" to "IVs", "EVS" to "EVs", "TMS" to "TMs", "HMS" to "HMs", "ROMS" to "ROMs", "NPCS" to "NPCs", "POKéNAV" to "PokéNav", "POKéGEAR" to "PokéGear", "POKéMART" to "PokéMart",
        "RETROACHIEVEMENTS" to "RetroAchievements", "OPENDYSLEXIC" to "OpenDyslexic", "SCREENSCRAPER" to "ScreenScraper", "STEAMGRIDDB" to "SteamGridDB", "STEAM" to "Steam",
        "DISCORD" to "Discord", "ANDROID" to "Android", "BOOTMII" to "BootMii", "KEYS.BIN" to "keys.bin", "WII" to "Wii",
        "NINTENDO" to "Nintendo", "MGBA" to "mGBA", "MELONDS" to "melonDS", "DSPERATE" to "DSperate", "BANANADS" to "BananaDS",
        "AZAHAR" to "Azahar", "DOLPHIN" to "Dolphin", "RETROARCH" to "RetroArch", "GAMESHARK" to "GameShark",
        "CODEBREAKER" to "CodeBreaker", "XBRZ" to "xBRZ", "XBR" to "xBR", "SCALEFX" to "ScaleFX", "GITHUB" to "GitHub",
        "GOOGLE" to "Google", "KO-FI" to "Ko-fi", "PATREON" to "Patreon", "FIRERED" to "FireRed", "LEAFGREEN" to "LeafGreen",
        "HEARTGOLD" to "HeartGold", "SOULSILVER" to "SoulSilver", "THOR" to "Thor", "BLUETOOTH" to "Bluetooth",
        "WI-FI" to "Wi-Fi", "NUZLOCKE" to "Nuzlocke", "RAOFFLINEPROXY" to "RAOfflineProxy", "DELTA" to "Delta", "NR" to "Nr", "SP" to "Sp",
    )

    /** German words that stay small inside a label (everything else keeps its capital: nouns can't be told apart). */
    private val GERMAN_SMALL = setOf(
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "und", "oder", "für", "mit",
        "im", "in", "am", "an", "auf", "aus", "von", "vom", "zu", "zum", "zur", "bei", "beim", "nach", "über", "unter",
        "nicht", "kein", "keine", "ist", "sind", "wird", "alle", "jedes", "jeden", "dieses", "diesen", "dieser", "als", "wie",
        "gegen", "ohne", "durch", "bis", "um", "vor", "pro",
    )

    /** Parts of a hyphenated German word that stay small after the first ("Pop-ups", "Level-up"). */
    private val GERMAN_SMALL_PARTS = setOf("up", "ups")

    /** Small words inside a hyphenated French name ("Bourg-en-Vol"). */
    private val FRENCH_SMALL_PARTS = setOf("en", "de", "du", "des", "la", "le", "les", "sur", "sous", "et", "à")

    /** English words a name keeps small after its first word. */
    private val ENGLISH_SMALL = setOf("and", "or", "of", "the", "in", "on", "at", "to", "for", "a", "an", "by", "with")

    /** The app's own labels in [language] (the translation tables' texts): only these read as sentences. */
    private val labels = HashMap<AppLanguage, Set<String>>()

    private fun labelsOf(language: AppLanguage): Set<String> = labels.getOrPut(language) {
        if (language == AppLanguage.EN) translations.keys.mapTo(HashSet()) { it.substringBefore('|') }
        else translations.values.mapNotNullTo(HashSet()) { it.of(language) }
    }

    /** The labels with blanks ("{0} IS") in [language], as patterns: their filled-in words are a game's names. */
    private val templates = HashMap<AppLanguage, List<Template>>()

    /** One of them: the words before its first blank and after its last decide nearly every text without the pattern
     * (hundreds of patterns on every new text held the first draw of a page: Crashlytics, slow phones, 1.7.0 and 1.7.1). */
    private class Template(private val head: String, private val tail: String, private val pattern: Regex) {
        fun match(text: String): MatchResult? =
            if (text.length > head.length + tail.length && text.startsWith(head) && text.endsWith(tail)) pattern.matchEntire(text) else null
    }

    private fun templatesOf(language: AppLanguage): List<Template> = templates.getOrPut(language) {
        val texts = if (language == AppLanguage.EN) translations.keys.map { it.substringBefore('|') }
            else translations.values.mapNotNull { it.of(language) }
        // Android's regex wants both braces escaped (the JVM takes a bare closing one: a crash on every start, 2026-11-29).
        val blank = runCatching { Regex("""\{\d\}""") }.getOrNull() ?: return@getOrPut emptyList()
        texts.filter { '{' in it && it.any(Char::isLetter) }.mapNotNull { t ->
            val parts = blank.split(t)
            if (parts.all { it.isEmpty() }) null
            else runCatching { Template(parts.first(), parts.last(), Regex(parts.joinToString("(.+?)") { Regex.escape(it) })) }.getOrNull()
        }
    }

    /** [text] as VIEW MODERN draws it in [language]: one of the app's labels as a sentence ("Create a theme"); anything
     * else in capitals (a game's place or Pokémon names) with each word capitalised ("Pallet Town"). A label with blanks
     * ("{0} IS") reads as a sentence, its filled-in words as names ("Pidgey is"). */
    fun of(text: String, language: AppLanguage = L10n.language): String {
        // Each text worked out once a language (it's asked on every draw of every label).
        val cache = results.getOrPut(language) { HashMap() }
        cache[text]?.let { return it }
        if (cache.size > 4000) cache.clear()
        return work(text, language).also { cache[text] = it }
    }

    private val results = HashMap<AppLanguage, HashMap<String, String>>()

    private fun work(text: String, language: AppLanguage): String {
        if (language != AppLanguage.JA && language != AppLanguage.KO && language != AppLanguage.ZH && text !in labelsOf(language)) {
            templatesOf(language).firstNotNullOfOrNull { it.match(text) }?.let { match -> return filled(text, match, language) }
        }
        return plain(text, language)
    }

    /** A label with blanks: the label's words a sentence, each filled-in part title case. */
    private fun filled(text: String, match: MatchResult, language: AppLanguage): String {
        val sentence = plain(text, language, forceLabel = true)
        if (sentence.length != text.length) return sentence
        val out = StringBuilder(sentence)
        for (g in match.groups.drop(1)) {
            val r = g?.range ?: continue
            val name = plain(text.substring(r), language, forceTitle = true)
            if (name.length == r.last - r.first + 1) {
                // A name at the start keeps its capital either way; elsewhere its own words' capitals.
                out.setRange(r.first, r.last + 1, name)
            }
        }
        return out.toString()
    }

    private fun plain(text: String, language: AppLanguage, forceLabel: Boolean = false, forceTitle: Boolean = false): String {
        if (language == AppLanguage.JA || language == AppLanguage.KO || language == AppLanguage.ZH) return text
        // Only a label in capitals: text mostly in small letters is someone's own words (a game's names, a description). A
        // label may carry a few small-letter words ("e.g.", "2x"), which stay as written.
        // (a multiplier's x, "ROCK 2x" / "ICE ½x", is a number's, not a word's).
        val small = text.indices.count { i -> text[i].isLowerCase() && text[i] != 'é' && !(text[i] == 'x' && i > 0 && (text[i - 1].isDigit() || text[i - 1] in "½¼")) }
        val big = text.count { it.isUpperCase() }
        if (big < 2) return text
        if (small * 4 >= big) return paths(text, language)
        val title = forceTitle || !forceLabel && text !in labelsOf(language)
        val out = StringBuilder(text.length)
        var sentenceStart = true
        var i = 0
        var previous: String? = null
        while (i < text.length) {
            val c = text[i]
            if (!isWordChar(c)) {
                out.append(c)
                // A full stop after an abbreviation written small (e.g.) doesn't start a sentence.
                if ((c == '.' && previous?.any { it.isLowerCase() } != true) || c == '!' || c == '?') sentenceStart = true
                i++
                continue
            }
            var j = i
            while (j < text.length && isWordChar(text[j])) j++
            // A word with a dot inside (KEYS.BIN, E.G.) is one word: a dot at its end is punctuation.
            while (j < text.length - 1 && text[j] == '.' && isWordChar(text[j + 1])) {
                j++
                while (j < text.length && isWordChar(text[j])) j++
            }
            val word = text.substring(i, j)
            // A plural's ending in brackets ("GAME(S)", "JEU(X)") is part of its word: "game(s)".
            val ending = i >= 2 && text[i - 1] == '(' && text[i - 2].isLetter() && word.length <= 3 && text.getOrNull(j) == ')'
            out.append(if (ending) word.lowercase() else word(word, sentenceStart, title, previous, language, atEnd = j >= text.length))
            previous = word
            sentenceStart = false
            i = j
        }
        return out.toString()
    }

    /** Where a sentence says where a setting is ("in SETTINGS > SETTINGS FILE."), each step reads as that label does on its own
     * screen ("in Settings > Settings file."); the rest of the sentence is left as written. */
    private fun paths(text: String, language: AppLanguage): String {
        if (" > " !in text) return text
        return PATH.replace(text) { m -> m.value.split(" > ").joinToString(" > ") { plain(it, language, forceLabel = true) } }
    }

    private const val PATH_WORD = """\p{Lu}[\p{Lu}é\d'’/-]*"""
    private const val PATH_STEP = "$PATH_WORD(?: $PATH_WORD)*"
    private val PATH = Regex("$PATH_STEP(?: > $PATH_STEP)+")

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '-' || c == '’'

    private fun word(w: String, first: Boolean, title: Boolean, previous: String?, language: AppLanguage, atEnd: Boolean): String {
        if (w.any { it.isLowerCase() && it != 'é' }) return w
        NAMES[w]?.let { return it }
        if (BugReportCode.isValid(w)) return w   // a bug report's code, copied as it is
        // A name's (and every German) hyphenated word has a capital in each part: "Top-Äther", "Ho-Oh", "3DS-Daten".
        if ('-' in w && (title || language == AppLanguage.DE)) return hyphenated(w, language)
        // POKéDEX'S, POKéMON-LIKE: the name part, then the rest small.
        NAMES.entries.firstOrNull { (k, _) -> w.length > k.length && w.startsWith(k) && !w[k.length].isLetter() }
            ?.let { (k, v) -> return v + w.substring(k.length).lowercase() }
        if (keeps(w, previous, atEnd) || language == AppLanguage.DE && w in GERMAN_KEEP || language == AppLanguage.EN && w == "PAR") return w
        val small = w.lowercase()
        return when {
            first -> capital(small)
            // A name's small words stay small ("Heart and Soul", "Ruins of Alph"), as English titles write them.
            title && language == AppLanguage.EN && small in ENGLISH_SMALL -> small
            (title || language == AppLanguage.DE) && !(language == AppLanguage.DE && small in GERMAN_SMALL) -> capital(small)
            language == AppLanguage.EN && small == "i" -> "I"
            else -> small
        }
    }

    /** [w]'s parts each as a word of their own; a small word between two others stays small. */
    private fun hyphenated(w: String, language: AppLanguage): String {
        val parts = w.split('-')
        return parts.mapIndexed { i, part ->
            val small = part.lowercase()
            val inside = i > 0 && i < parts.lastIndex
            when {
                part.isEmpty() -> part
                language == AppLanguage.DE && (i > 0 && small in GERMAN_SMALL_PARTS || inside && small in GERMAN_SMALL) -> small
                language == AppLanguage.FR && inside && small in FRENCH_SMALL_PARTS -> small
                else -> word(part, first = true, title = true, previous = null, language = language, atEnd = false)
            }
        }.joinToString("-")
    }

    /** A short form or a button kept in capitals. */
    private fun keeps(w: String, previous: String?, atEnd: Boolean): Boolean {
        if (w.any { it.isDigit() }) return true // 3DS, L2, 2X, SHA-1
        if ('.' in w && w.split('.').all { it.length <= 1 }) return true // S.S

        if (w in KEEP) return true
        val letters = w.filter { it.isLetter() }
        if (letters.length == 1) {
            // A button (TURBO B, PRESS X, L / R), not the article A or the pronoun I.
            val ch = letters[0]
            return when (ch) {
                'A' -> previous in BUTTON_WORDS || (atEnd && previous != null && previous !in ARTICLE_BEFORE)
                'I' -> false
                else -> true
            }
        }
        // No vowel: FF, PC, HP, PP, DS, GBC, TM, HM, NDS, LCD, CRT, BR, PT.
        return letters.length in 2..4 && letters.none { it in "AEIOUYÀÁÂÄÈÉÊËÌÍÎÏÒÓÔÖÙÚÛÜ" }
    }

    private val BUTTON_WORDS = setOf("TURBO", "BUTTON", "PRESS", "HOLD", "TAP", "AND", "+", "/")
    private val ARTICLE_BEFORE = setOf("PICK", "ADD", "CREATE", "SEND", "CHOOSE", "MAKE", "USE", "FIND", "START", "RUN", "TAKE", "GIVE")

    private fun capital(s: String) = s.replaceFirstChar { it.uppercaseChar() }
}
