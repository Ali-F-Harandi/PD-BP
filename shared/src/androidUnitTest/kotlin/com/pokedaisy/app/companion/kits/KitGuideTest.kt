package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.FixtureMemoryReader
import com.pokedaisy.app.companion.data.GUIDE_EMERALD
import com.pokedaisy.app.companion.data.GUIDE_TABLES_EMERALD
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.GuideId
import com.pokedaisy.app.companion.data.Have
import com.pokedaisy.app.companion.data.LevelCap
import com.pokedaisy.app.companion.data.NATIVE_EMERALD_RETAIL
import com.pokedaisy.app.companion.data.SaveProgress
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.gameGuide
import com.pokedaisy.app.companion.data.guideId
import com.pokedaisy.app.companion.data.ownGuide
import com.pokedaisy.app.companion.data.readSaveProgress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A kit's own GUIDE (since 1.7.2): its boss list ([KitGuide]) and the pages of its guide.txt ([KitGuideText]). */
class KitGuideTest {
    @After fun tearDown() { ownGuide = null }

    private fun text(rest: String, base: String = "emerald_retail") = """
        |format = 1
        |[kit]
        |id = 'test.guide'
        |name = 'Test'
        |author = 'Test'
        |version = 1
        |[game]
        |title = 'Test'
        |engine = 'emerald'
        |crc32 = '00000001'
        |[config]
        |base = '$base'
        |$rest
    """.trimMargin()

    private fun kit(rest: String, guide: String? = null, base: String = "emerald_retail"): GameKit =
        KitPackage.read(buildMap {
            put(KitPackage.KIT, text(rest, base).encodeToByteArray())
            guide?.let { put(KitPackage.GUIDE, it.encodeToByteArray()) }
        }, "1.7.2", emptyList())

    private fun refused(why: String, rest: String = "", guide: String? = null, base: String = "emerald_retail") =
        try { kit(rest, guide, base); fail("taken: $why") } catch (e: KitError) { assertTrue("$why: ${e.message}", e.message.orEmpty().contains(why)) }

    private fun progress(vararg flags: Int, vars: Map<Int, Int> = emptyMap()) = SaveProgress(
        ByteArray(0x200).also { b -> for (f in flags) b[f / 8] = (b[f / 8].toInt() or (1 shl f % 8)).toByte() },
        ByteArray(0x200).also { b -> for ((v, n) in vars) { b[(v - 0x4000) * 2] = n.toByte(); b[(v - 0x4000) * 2 + 1] = (n shr 8).toByte() } },
    )

    private val bosses = """
        [guide.boss.first]
        title = 'THE BAKER'
        where = 'CRUMBTON GYM'
        flag = 0x867
        trainer = 265

        [guide.boss.twins]
        title = 'THE TWINS'
        where = 'SALT ROAD'
        doneVar = 0x4050
        doneAt = 3
        teams = { NORMAL = 266, HARD_MODE = 267 }

        [guide.boss.rival]
        title = 'RIVAL'
        where = 'Pokemon League'
        flag = 0x501
        trainerVar = 0x4023
        trainers = [520, 523, 526]
        level = 40
    """.trimIndent()

    @Test
    fun theBossesInTheirOrder() {
        val list = kit(bosses).guide!!.bosses
        assertEquals(listOf("THE BAKER", "THE TWINS", "RIVAL"), list.map { it.title })
        val none = progress()
        assertEquals(listOf(null to 265), list[0].teams(none))
        assertTrue(list[0].isDone(progress(0x867)))
        assertFalse(list[0].isDone(none))
        assertEquals(listOf("NORMAL" to 266, "HARD MODE" to 267), list[1].teams(none))
        assertFalse(list[1].isDone(progress(vars = mapOf(0x4050 to 2))))
        assertTrue(list[1].isDone(progress(vars = mapOf(0x4050 to 3))))
        assertEquals(listOf(526), list[2].trainers(progress(vars = mapOf(0x4023 to 2))))
        assertEquals(listOf(526), list[2].trainers(progress(vars = mapOf(0x4023 to 9))))   // past the list: its last
        assertEquals("POKéMON LEAGUE", list[2].where)
        assertEquals(40, list[2].level)
    }

    @Test
    fun aBossListThatDoesntAddUpIsRefused() {
        fun boss(s: String) = "[guide.boss.x]\ntitle = 'X'\nwhere = 'Y'\n$s"
        refused("is done by a flag", boss("trainer = 5"))
        refused("is done by a flag", boss("trainer = 5\nflag = 1\ndoneVar = 0x4001\ndoneAt = 1"))
        refused("go together", boss("trainer = 5\ndoneVar = 0x4001"))
        refused("needs its trainer", boss("flag = 1"))
        refused("has one of", boss("flag = 1\ntrainer = 5\nteams = { A = 1 }"))
        refused("isn't something a boss has", boss("flag = 1\ntrainer = 5\nname = 'Z'"))
        refused("title", "[guide.boss.x]\nwhere = 'Y'\nflag = 1\ntrainer = 5")
        refused("Two bosses are called", boss("flag = 1\ntrainer = 5") + "\n" + boss("flag = 2\ntrainer = 6").replace("boss.x", "boss.y"))
        refused("guideTables", boss("flag = 1\ntrainer = 5"), base = "emerald")
        refused("A kit has no [guide.page]", "[guide.page]\ntitle = 'X'")
        refused("keep", "[guide]\nkeep = 1")
    }

    private val pages = """
        // A note to myself.
        # Where is
        ## KEY ITEMS
        Everything you can't miss.
        ### The bike
        hint: Ask in the third town.
        areas: ROUTE 3, OAKVALE
        has: item 259
        The shop's owner gives it away
        once you've found the parcel.

        He's on the second floor.
        ### A plain line
        ## MACHINES
        ### Nothing yet
        hint: Look up.
        On the roof.
        # POKéMON CHANGES
        ## TYPES
        ### What's new
        has: caught 25
        Hint: this is only text.
    """.trimIndent()

    @Test
    fun thePagesOfATextFile() {
        val g = kit("", pages).guide!!
        assertEquals(listOf("WHERE IS", "POKéMON CHANGES"), g.pages.map { it.title })
        val keys = g.pages[0].sections[0]
        assertEquals("Everything you can't miss.", keys.note)
        val bike = keys.entries[0]
        assertEquals("Ask in the third town.", bike.hint)
        assertEquals(listOf("ROUTE 3", "OAKVALE"), bike.areas)
        assertEquals(Have.Item(259), bike.have)
        assertEquals("The shop's owner gives it away once you've found the parcel.\nHe's on the second floor.", bike.answer)
        assertEquals(0, keys.entries[1].steps)
        assertEquals("Hint: this is only text.", g.pages[1].sections[0].entries[0].answer)
        assertEquals(Have.Caught(25), g.pages[1].sections[0].entries[0].have)

        refused("guide.txt line 1", guide = "Just text")
        refused("a page the GUIDE makes itself", guide = "# Next boss\n## A")
        refused("goes on a page", guide = "## A")
        refused("goes under a section", guide = "# A\n### B")
        refused("already", guide = "# A\n## B\n## B")
        refused("is empty", guide = "# A")
        refused("a hint but no answer", guide = "# A\n## B\n### C\nhint: D")
        refused("has: is item", guide = "# A\n## B\n### C\nhas: the bike")
        refused("hidden character", guide = "# A\n## B‮")
        refused("longer than", guide = "# A\n## B\n### C\n" + "word ".repeat(401) + "\n" + "word ".repeat(10))
    }

    /** In place of the base game's guide, or ([OwnGuide.keep]) on top of it. */
    @Test
    fun inPlaceOfTheBaseGamesGuideOrOnTop() {
        val t = GUIDE_TABLES_EMERALD
        ownGuide = kit(bosses, pages).guide
        assertEquals(GuideId.KIT, guideId(GameKind.EMERALD, t))
        gameGuide(guideId(GameKind.EMERALD, t))!!.let { g ->
            assertEquals(listOf("WHERE IS", "POKéMON CHANGES"), g.pages.map { it.title })
            assertEquals(3, g.bosses.size)
            assertFalse(g.verified)
        }
        ownGuide = kit("[guide]\nkeep = true", pages).guide
        assertEquals(GuideId.EMERALD, guideId(GameKind.EMERALD, t))
        gameGuide(GuideId.EMERALD)!!.let { g ->
            assertEquals(GUIDE_EMERALD.pages.map { it.title } + "POKéMON CHANGES", g.pages.map { it.title })
            assertEquals("The bike", g.pages.first { it.title == "WHERE IS" }.sections[0].entries[0].title)
            assertEquals(GUIDE_EMERALD.bosses.size, g.bosses.size)
        }
        // A kit without a guide changes nothing.
        assertNull(kit("").guide)
        ownGuide = null
        assertEquals(GuideId.EMERALD, guideId(GameKind.EMERALD, t))
    }

    /** LEVEL CAP goes by the kit's bosses: its `level` where it gives one, and none left is no cap. */
    @Test
    fun levelCapFollowsTheKitsBosses() {
        ownGuide = kit("""
            [guide.boss.a]
            title = 'A'
            where = 'TOWN'
            flag = 0x501
            level = 14
            [guide.boss.b]
            title = 'B'
            where = 'TOWN'
            flag = 0x502
            level = 21
        """.trimIndent()).guide
        fun cap(p: SaveProgress) = LevelCap.next(SnapshotView(connected = true, game = GameKind.EMERALD, guideTables = GUIDE_TABLES_EMERALD, progress = p))
        assertEquals(LevelCap.Cap(14, "A"), cap(progress()))
        assertEquals(LevelCap.Cap(21, "B"), cap(progress(0x501)))
        assertNull(cap(progress(0x501, 0x502)))
        // And on a real save: the flags are the base game's, at the kit's [config.guideTables].
        val save = readSaveProgress(FixtureMemoryReader.load("emerald_vanilla"), NATIVE_EMERALD_RETAIL, GUIDE_TABLES_EMERALD)!!
        ownGuide = kit("[guide.boss.gym6]\ntitle = 'SIX'\nwhere = 'TOWN'\nflag = 0x86C\ntrainer = 270\n[guide.boss.gym7]\ntitle = 'SEVEN'\nwhere = 'TOWN'\nflag = 0x86D\nlevel = 42").guide
        assertEquals(LevelCap.Cap(42, "SEVEN"), cap(save))
    }

    @Test
    fun aBuildsOwnBosses() {
        val k = kit(bosses + "\n[build.v2]\nversion = '2'\ncrc32 = '00000002'\n[build.v2.guide.boss.only]\ntitle = 'NEW'\nwhere = 'HERE'\nflag = 5\ntrainer = 9\n" +
            "[build.v3]\nversion = '3'\ncrc32 = '00000003'", pages)
        val (one, v2, v3) = k.matchable()
        assertEquals(3, one.guide!!.bosses.size)
        assertEquals(listOf("NEW"), v2.guide!!.bosses.map { it.title })
        assertEquals(3, v3.guide!!.bosses.size)
        assertEquals(2, v2.guide!!.pages.size)
    }
}
