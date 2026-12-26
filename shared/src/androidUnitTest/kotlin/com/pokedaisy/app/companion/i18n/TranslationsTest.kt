package com.pokedaisy.app.companion.i18n

import androidx.compose.ui.text.intl.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The tables cover every tr / tk literal in the app (scripts/check_translations.py, on the JVM). */
class TranslationsTest {
    // Possessive runs ([^"\\]++ ... *+): a plain (?:a|b)* recurses once per character in Java's
    // regex engine, and the generated tables' long literals overflowed the test worker's stack.
    private val call = Regex("""\bt[rk]\(\s*"((?:[^"\\]++|\\.)*+)"""")
    // A row's grey line and a pick-list's note are written plain: SettingRows and OptionSelector draw them through tr().
    private val drawn = Regex("""\b(?:subtitle|note)\s*=\s*(?:if \([^\n]*?\)\s*)?"((?:[^"\\\n]++|\\.)*+)"(?:\s*else\s*"((?:[^"\\\n]++|\\.)*+)")?""")
    // String literals first, so a "*/*" inside one isn't taken for a comment.
    private val token = Regex(""""(?:[^"\\\n]++|\\.)*+"|/\*.*?\*/|//[^\n]*""", RegexOption.DOT_MATCHES_ALL)
    private val placeholder = Regex("""\{\d+\}""")

    @After fun reset() = L10n.apply("EN", null)

    @Test
    fun `every tr and tk literal has every language`() {
        val sources = listOf(File("src/main/kotlin"), File("../shared/src/commonMain/kotlin"), File("../shared-ui/src/commonMain/kotlin"))
        assertTrue("run from the app module", sources.all { it.isDirectory })
        val problems = mutableListOf<String>()
        sources.asSequence().flatMap { it.walkTopDown() }.filter { it.extension == "kt" && !(it.parentFile.name == "i18n" && it.name.startsWith("Tr")) }.forEach { f ->
            val text = token.replace(f.readText()) { m -> if (m.value.startsWith('"')) m.value else "\n".repeat(m.value.count { it == '\n' }) }
            call.findAll(text).forEach { m ->
                // The literal as written in source -> the string at runtime (the map's key).
                val key = m.groupValues[1].replace("\\\"", "\"").replace("\\$", "$").replace("\\\\", "\\")
                if (key !in translations) problems += "${f.name}: no translation for \"$key\""
            }
            drawn.findAll(text).flatMap { it.groupValues.drop(1) }.filter { it.any(Char::isLetter) && '$' !in it }.forEach { literal ->
                val key = literal.replace("\\\"", "\"")
                if (key !in translations) problems += "${f.name}: no translation for the line \"$key\""
            }
        }
        // One copy per key: a second table's would silently win the merge.
        val tables = allTranslationTables()
        tables.flatMap { it.keys }.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
            .forEach { problems += "\"$it\" is in more than one table" }
        translations.forEach { (key, t) ->
            val want = placeholder.findAll(key).map { it.value }.sorted().toList()
            AppLanguage.entries.drop(1).forEach { lang ->
                // Chinese is optional (the English shows where an entry has none); one that's there must be right.
                if (lang == AppLanguage.ZH && t.zh == null) return@forEach
                val s = t.of(lang).orEmpty()
                if (s.isBlank()) problems += "\"$key\": empty ${lang.code}"
                else if (placeholder.findAll(s).map { it.value }.sorted().toList() != want) problems += "\"$key\": ${lang.code} placeholders"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `auto follows the ROM, then the device`() {
        L10n.apply(LANGUAGE_AUTO, "BPRF", Locale("de"))
        assertEquals(AppLanguage.FR, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "AXVJ", Locale("de"))
        assertEquals(AppLanguage.JA, L10n.language)
        // Library: no ROM.
        L10n.apply(LANGUAGE_AUTO, null, Locale("de"))
        assertEquals(AppLanguage.DE, L10n.language)
        // Portuguese by region (GitHub #61): Brazil's, else Portugal's. No ROM is in Portuguese, so an English
        // game shows the device's Portuguese too; a game in another language keeps its own.
        L10n.apply(LANGUAGE_AUTO, null, Locale("pt-BR"))
        assertEquals(AppLanguage.BR, L10n.language)
        L10n.apply(LANGUAGE_AUTO, null, Locale("pt-PT"))
        assertEquals(AppLanguage.PT, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRE", Locale("pt-BR"))
        assertEquals(AppLanguage.BR, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRF", Locale("pt-PT"))
        assertEquals(AppLanguage.FR, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRE", Locale("de"))
        assertEquals(AppLanguage.EN, L10n.language)
        // Korean: the device's, a Korean DS cart's (IPKK: HeartGold), and a language the app lacks is English.
        L10n.apply(LANGUAGE_AUTO, null, Locale("ko-KR"))
        assertEquals(AppLanguage.KO, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "IPKK", Locale("de"))
        assertEquals(AppLanguage.KO, L10n.language)
        L10n.apply(LANGUAGE_AUTO, null, Locale("nl-NL"))
        assertEquals(AppLanguage.EN, L10n.language)
        // Chinese: the device's, over an English game too (its players play English carts and their translations), a
        // cart in another language keeps its own, and a Chinese cart's code (ending in C) picks it.
        L10n.apply(LANGUAGE_AUTO, null, Locale("zh-CN"))
        assertEquals(AppLanguage.ZH, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRE", Locale("zh-CN"))
        assertEquals(AppLanguage.ZH, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRF", Locale("zh-CN"))
        assertEquals(AppLanguage.FR, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRC", Locale("de"))
        assertEquals(AppLanguage.ZH, L10n.language)
        L10n.apply(LANGUAGE_AUTO, "BPRE", Locale("de"))
        assertEquals(AppLanguage.EN, L10n.language)
        // An override wins over the ROM.
        L10n.apply("IT", "BPRE")
        assertEquals(AppLanguage.IT, L10n.language)
        assertEquals("ANNULLA", tr("CANCEL"))
        assertEquals("not a key", tr("not a key"))
        // A context after "|" picks its own translation and never shows in English.
        assertEquals("AVANTI", tr("NEXT|continue"))
        L10n.apply("EN", null)
        assertEquals("NEXT", tr("NEXT|continue"))
    }

    @Test
    fun `chinese falls back to english where an entry has none`() {
        L10n.apply("ZH", null)
        assertEquals("取消", tr("CANCEL"))
        val missing = translations.entries.first { it.value.zh == null }.key
        assertEquals(missing.substringBefore('|'), tr(missing))
    }

    @Test
    fun placeholders() {
        L10n.apply("EN", null, Locale("en"))  // AUTO follows the device; pin it so a German Mac passes too
        assertEquals("AUTO (ENGLISH)", L10n.settingLabel(LANGUAGE_AUTO))
        assertEquals("3 + 4", tr("{0} + {1}", 3, 4))
    }
}
