package com.pokedaisy.app.companion.data

import com.pokedaisy.app.GameTitleCatalog
import com.pokedaisy.app.companion.data.save.Gen3SaveReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What works where in the app ([Support] over SupportGen.kt; support.test.js checks the letters against the website's answers). */
class SupportTest {
    @Test fun everyGameHasAnAnswerForEveryFeature() {
        for (g in SUPPORT_GAMES) assertEquals(SUPPORT_FEATURES.size, g.has.length, g.name)
    }

    /** A title the table doesn't know leaves INFO without its section: a new game's name goes in support/games/, or in support.js' TITLE_OF. */
    @Test fun everyKnownRomIsAGameOfTheTable() {
        val ports = NDS_PORTS.map { it.sha1 }.toSet()   // an official cart's title is in its own language: by its code
        val missing = GameTitleCatalog.BY_SHA1.filter { (sha1, title) ->
            BlockedGames.forSha1(sha1) == null && !GameTitleCatalog.isRetail(sha1) && sha1 !in ports && Support.game(title) == null
        }.values.toSet()
        assertEquals(emptySet(), missing)
    }

    @Test fun blockedGamesHaveNoAnswers() {
        for ((sha1, title) in GameTitleCatalog.BY_SHA1) if (BlockedGames.forSha1(sha1) != null) assertNull(Support.game(title), title)
    }

    /** The save tools read the hacks [Gen3SaveReader] knows, no others: platforms.toml's editor-hacks. */
    @Test fun saveToolsReadTheEditorsGames() {
        val hacks = GameTitleCatalog.BY_SHA1.filterKeys { !GameTitleCatalog.isRetail(it) && BlockedGames.forSha1(it) == null }
            .entries.groupBy({ Support.game(it.value) }) { it.key }
        for (id in listOf("save-editor", "trade-saves", "missing", "collection")) {
            val i = SUPPORT_FEATURES.indexOfFirst { it.id == id }
            for ((game, shas) in hacks) {
                if (game == null || game.system != 1) continue
                // Emerald with two fixes opens as Emerald, not by its hash.
                val read = game.name.startsWith("Emerald, ") || shas.any { it in Gen3SaveReader.hackSha1s }
                assertEquals(read, game.has[i] in "yp", "$id, ${game.name}")
            }
        }
    }

    @Test fun featuresStandWhereTheyDo() {
        val android = assertNotNull(Support.whatWorks("Pokémon FireRed", null, SupportDevice.ANDROID))
        assertTrue("PARTY" in android.works)
        assertTrue("MISSIONS" in android.notInGame)
        // The computers' alone: Steam, and Discord's own program, are there.
        assertEquals(listOf("ADD TO STEAM", "DISCORD STATUS"), android.notHere)
        val ios = assertNotNull(Support.whatWorks("Pokémon FireRed", null, SupportDevice.IOS))
        assertTrue("TWO SCREENS" in ios.notHere)
        assertEquals(android.total, ios.total)
        // A German cart by its code, since its title is its own.
        assertNotNull(Support.whatWorks("Pokémon Feuerrote Edition", "BPRD", SupportDevice.ANDROID))
        assertNotNull(Support.whatWorks("Pokémon Mystery Dungeon: Explorers of Darkness", null, SupportDevice.ANDROID))
        assertNull(Support.whatWorks("Pokémon Nobody Made", null, SupportDevice.ANDROID))
    }

    @Test fun whyNot() {
        fun why(label: String, kind: GameKind, title: String?, device: SupportDevice = SupportDevice.ANDROID) = Support.whyNot(label, kind, title, device)
        assertEquals("Nothing for it to do in this game", why("SHINY ODDS", GameKind.RED, "Pokémon Red"))
        assertEquals("Not in this game yet", why("WILD PIN", GameKind.UNBOUND, "Pokémon Unbound"))
        assertEquals("Not in 3DS games", why("INSTANT TEXT", GameKind.POKEMON_X, "Pokémon X"))
        assertEquals("Not on this device yet", why("QUICK HATCH", GameKind.PLATINUM, "Pokémon Platinum", SupportDevice.IOS))
        assertNull(why("NO SUCH ROW", GameKind.RED, null))
        // On the title screen FLY STYLE is N/A in games that have it: no reason until the save is read.
        assertNull(Support.whyNot("FLY STYLE", GameKind.EMERALD, "Pokémon Emerald", SupportDevice.ANDROID, starting = true))
        assertEquals("Not in this game yet", Support.whyNot("WILD PIN", GameKind.UNBOUND, "Pokémon Unbound", SupportDevice.ANDROID, starting = true))
        assertEquals("Not in this game yet", why("NUZLOCKE", GameKind.EMERALD_ROGUE, "Pokémon Emerald Rogue"))
    }
}
