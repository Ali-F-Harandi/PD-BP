package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The MISSIONS tab over the quest menu Lazarus and Super Mariomon carry (Missions.kt's LAYOUT_QUEST_MENU): the records from
 * each ROM, the states from SaveBlock2's bits. Lazarus's late save (`lazarus_srm`) has 41 quests unlocked; the game's own
 * QuestMenu_GetSetQuestState, called headless on that save for every quest, gave the same states (docs/plans/missions-tab.md).
 * Needs the ROMs (skips without them).
 */
class QuestMenuMissionsTest {
    private fun rom(name: String): RomFileReader? = RomFileReader.load(RETAIL_ROM_DIR + name)

    private fun text(r: RomFileReader, p: Long) = Gen3Text.decode(r.readCoreMemory(p, 200)).replace('’', '\'')

    @Test fun lazarusLateSave() {
        val r = rom("Pokemon Lazarus (v2.0).gba")
        assumeTrue("Lazarus ROM not found", r != null)
        PokedexSource.reader = r!!
        activeGame = GameKind.LAZARUS
        val cfg = NATIVE_LAZARUS
        val t = cfg.missions!!
        val recs = MissionLogs.records(r, t)
        assertEquals(68, recs.size)
        assertEquals("Find Pokédex", text(r, recs[0].name))
        assertEquals("Bronze Fields", text(r, recs[0].place))
        val ram = r.withRam(FixtureMemoryReader.load("lazarus_srm"))
        val log = MissionLogs.read(ram, t, readMissionSave(ram, cfg, t)!!) { it }!!
        assertEquals(null, log.story)
        assertEquals(41, log.missions.size)
        assertEquals(16, log.missions.count { it.state == MissionState.DONE })
        assertEquals(25, log.missions.count { it.state == MissionState.ACTIVE })
        val byName = log.missions.associateBy { text(r, recs[it.index].name) }
        assertEquals(MissionState.DONE, byName.getValue("Gym 1").state)
        assertEquals(MissionState.ACTIVE, byName.getValue("Gym 6").state)
        assertEquals(MissionState.ACTIVE, byName.getValue("Snom Infestation").state)
        // A done quest reads its text once done.
        assertEquals(recs[0].doneText, byName.getValue("Find Pokédex").text)
        // The early save: only the first quest, under way.
        val early = r.withRam(FixtureMemoryReader.load("lazarus"))
        val first = MissionLogs.read(early, t, readMissionSave(early, cfg, t)!!) { it }!!
        assertEquals(listOf("Find Pokédex" to MissionState.ACTIVE), first.missions.map { text(r, recs[it.index].name) to it.state })
        assertEquals("Return to Bronze Fields\\nto recieve your reward!".replace("\\n", " "),
            RomMissionText.reward(t, "Bronze Fields"))
    }

    @Test fun superMariomonEveryBuild() {
        for ((file, cfg) in listOf(
            "Super Mariomon (v1.5.2 Anniversary).gba" to NATIVE_MARIOMON_V1_5_2,
            "Super Mariomon (v1.5.1 Anniversary).gba" to NATIVE_MARIOMON_V1_5_1,
            "Super Mariomon (v1.4.2).gba" to NATIVE_MARIOMON_V1_4_2,
            "Super Mariomon (v1.3).gba" to NATIVE_MARIOMON_V1_3,
            "Super Mariomon (v1.2.2).gba" to NATIVE_MARIOMON_V1_2_2,
            "Super Mariomon (v1.2.1).gba" to NATIVE_MARIOMON_V1_2_1,
        )) {
            val r = rom(file) ?: continue
            PokedexSource.reader = r
            val t = cfg.missions!!
            val recs = MissionLogs.records(r, t)
            assertEquals(file, 30, recs.size)
            assertEquals(file, "TOADETTE's Battle School", text(r, recs[0].name))
            // TOADETTE's Challenge Battles: seven sub-quests, each with its own id and name.
            assertEquals(file, 7, MissionLogs.items(r, t, 1).size)
            assertEquals(file, (0..6).toList(), MissionLogs.items(r, t, 1).map { it.key })
        }
    }

    /** Odyssey's QUESTS (LAYOUT_FLAG_QUESTS) on the user's save, as the game showed it headless (odyssey_quests' README). */
    @Test fun odysseySideQuests() {
        val r = rom("Pokemon Odyssey (v4.1.1).gba")
        assumeTrue("Odyssey ROM not found", r != null)
        PokedexSource.reader = r!!
        activeGame = GameKind.ODYSSEY
        val cfg = NATIVE_ODYSSEY
        val t = cfg.missions!!
        val recs = MissionLogs.records(r, t)
        assertEquals(38, recs.size)
        assertEquals("Shop LV.3", text(r, recs[6].name))
        // Shop LV.3 is unlocked by LV.2's done flag.
        assertEquals(recs[5].doneFlag, recs[6].unlockFlag)
        val ram = r.withRam(FixtureMemoryReader.load("odyssey_quests"))
        val log = MissionLogs.read(ram, t, readMissionSave(ram, cfg, t)!!) { it }!!
        assertEquals(
            listOf("Talk to me!" to MissionState.DONE, "Shop LV.2" to MissionState.ACTIVE,
                "I Want a Shroomish!" to MissionState.ACTIVE, "Holy Cow!" to MissionState.ACTIVE),
            log.missions.map { text(r, recs[it.index].name) to it.state },
        )
    }

    /** Rhythm's Quest Menu (LAYOUT_FLAG_QUESTS, three lists) on its save, as the game's own menu showed it headless: Main
     * lists Crimescene, Daily Pokemart Lottery and A Mysterious Man, Raid ten Team up! (twelve in v1.7.1, whose menu says
     * 0/12, from 86 records), all under way. Every build. */
    @Test fun rhythmQuestMenu() {
        for ((game, cfg, counts) in listOf(
            Triple("Pokemon Rhythm (v1.7.1).gba" to "rhythm_v1_7_1", NATIVE_RHYTHM_V1_7_1, 86 to 12),
            Triple("Pokemon Rhythm (v1.6.0).gba" to "rhythm_v1_6_0", NATIVE_RHYTHM_V1_6_0, 82 to 10),
            Triple("Pokemon Rhythm (v1.4.0).gba" to "rhythm", NATIVE_RHYTHM, 82 to 10),
        )) {
            val (file, fixture) = game
            val (records, raids) = counts
            val r = rom(file) ?: continue
            PokedexSource.reader = r
            activeGame = GameKind.RHYTHM
            val t = cfg.missions!!
            val recs = MissionLogs.records(r, t)
            assertEquals(file, records, recs.size)
            assertEquals(file, listOf("Main Quests", "Daily Quests", "Raid Quests"), t.categoryNames.map { text(r, it) })
            val ram = r.withRam(FixtureMemoryReader.load(fixture))
            val log = MissionLogs.read(ram, t, readMissionSave(ram, cfg, t)!!) { it }!!
            val byList = log.missions.groupBy { it.category }.mapValues { (_, ms) -> ms.map { text(r, recs[it.index].name) } }
            assertEquals(file, listOf("Crimescene"), byList[0])
            assertEquals(file, listOf("Pokemart Lottery", "A Mysterious Man"), byList[1])
            assertEquals(file, List(raids) { "Team up!" }, byList[2])
            assertEquals(file, setOf(MissionState.ACTIVE), log.missions.map { it.state }.toSet())
        }
    }
}
