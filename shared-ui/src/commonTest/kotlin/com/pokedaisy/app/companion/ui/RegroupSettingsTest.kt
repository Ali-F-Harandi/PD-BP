package com.pokedaisy.app.companion.ui

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/** [regroupSettings]: both screens' rows placed in [SETTINGS_GROUPS], none lost, none twice. */
class RegroupSettingsTest {
    private fun row(label: String) = SettingRow(label, null) {}

    private fun groupsOf(rows: List<SettingRow>): List<Pair<String, List<String>>> {
        val out = mutableListOf<Pair<String, MutableList<String>>>()
        for (r in rows) if (r.header) out += r.label to mutableListOf() else out.lastOrNull()?.second?.add(r.label)
        return out
    }

    /** Every row a screen could build, under titles of its own as [regroupSettings] gets them. */
    private fun everything() = SETTINGS_GROUPS.flatMap { (group, labels) ->
        listOf(groupTitle(group)) + labels.filter { it !in SETTINGS_PAGES }.map(::row)
    } + groupTitle("GAMEPLAY") + SETTINGS_PAGES.values.flatten().map(::row)

    /** The groups that hold what they're given: CONTROLS (four rows) and CO-OP's are built whole. */
    private fun sized(rows: List<SettingRow>) = groupsOf(rows).filter { it.first !in setOf("CONTROLS", "CO-OP") }

    @Test
    fun rowsMoveToTheirGroupsInOrder() {
        val rows = listOf(
            row("SOMETHING FIRST"),
            groupTitle("FF / SPEED"), row("SPEED OPTIONS"), row("FF SPEED"), row("REWIND"),
            groupTitle("SCREEN"), row("THEME"), row("FPS / CPU"), row("ASPECT"), row("SOMETHING NEW"), row("VIEW"), row("DARK MODE"),
            groupTitle("COMPANION"), row("TAB BAR"), row("PROGRESS POPUPS"), row("ACHIEVEMENT POPUPS"), row("SPOILERS"), row("TWEAKS"),
            groupTitle("ONLINE"), row("RetroAchievements"),
            groupTitle("APP"), row("HELP"), row("DISCORD"), row("LANGUAGE"),
        )
        val out = regroupSettings(rows)
        assertEquals("SOMETHING FIRST", out.first().label)
        assertEquals(
            listOf(
                "FF / SPEED" to listOf("FF SPEED", "REWIND", "SPEED OPTIONS"),
                "GAME SCREEN" to listOf("ASPECT", "FPS / CPU", "SOMETHING NEW"),
                "LOOK" to listOf("VIEW", "THEME", "DARK MODE"),
                "COMPANION" to listOf("SPOILERS", "TAB BAR", "TWEAKS"),
                "ACHIEVEMENTS" to listOf("RetroAchievements", "ACHIEVEMENT POPUPS", "PROGRESS POPUPS"),
                "APP" to listOf("DISCORD", "LANGUAGE", "HELP"),
            ),
            groupsOf(out),
        )
        assertEquals(rows.count { !it.header }, out.count { !it.header })
    }

    @Test
    fun everyGroupHoldsThreeToSevenRows() {
        val groups = sized(regroupSettings(everything()) {})
        assertEquals(emptyList(), groups.filter { it.second.size !in MIN_GROUP_ROWS..MAX_GROUP_ROWS })
        assertEquals(SETTINGS_GROUPS.map { it.first }.filter { it != "CONTROLS" && it != "CO-OP" }, groups.map { it.first })
    }

    /** The app's own SETTINGS, with no game: what SettingsActivity builds on a phone with nothing optional. */
    @Test
    fun theAppsOwnListHoldsTheLimitsToo() {
        val rows = listOf(
            groupTitle("FF / SPEED"), row("FF SPEED"), row("REWIND"), row("SPEED OPTIONS"),
            groupTitle("SOUND"), row("GAME VOLUME"), row("MUTE GAME"), row("AUDIO EFFECTS"),
            groupTitle("SCREEN"), row("ASPECT"), row("SIDE BARS"), row("AUTO ZOOM"), row("EXPAND MENUS"), row("LOOK AROUND"),
            row("DS CORE"), row("DS RESOLUTION"), row("3DS RESOLUTION"), row("3DS CORE"), row("DS CPU BOOST"), row("DS 60 FPS"), row("BATTLE ZOOM"),
            row("DS TOUCH SCREEN"), row("DS LAYOUT"), row("TOUCH SCREEN BORDER"), row("HUD"), row("HIDE BATTLE MENU"), row("BATTLE BUTTONS"),
            row("DISPLAY OPTIONS"), row("COMPANION VIEW"), row("ROTATION"), row("CUSTOMIZE"), row("VIEW"), row("THEME"), row("DARK MODE"),
            row("FONT TYPE"), row("FONT SIZE"), row("MENU BAR"), row("MENU BAR SIZE"), row("FPS / CPU"), row("SPEED ON SCREEN"),
            groupTitle("LIBRARY"), row("RESUME GAMES"), row("AUTO STATE"), row("GAME NAMES"), row("GAME PATHS"), row("SUPPORTED ONLY"),
            row("COVER ART"), row("FOLDERS"), row("HIDDEN GAMES"), row("CHEATS"),
            groupTitle("ONLINE"), row("RetroAchievements"), row("MAP OPENS ON"), row("MAP ITEMS"), row("GUIDE HINTS"),
            groupTitle("APP"), row("VERSION"), row("BETA UPDATES"), row("SETTINGS FILE"), row("RUN SETUP"), row("TIPS"), row("LICENSES"),
            row("LANGUAGE"), row("DISCORD"), row("SEND A BUG REPORT"), row("DETAILED LOG"), row("HELP"),
        )
        val pages = mutableSetOf<String>()
        val out = regroupSettings(rows) { pages += it }
        val groups = groupsOf(out)
        assertEquals(emptyList(), groups.filter { it.second.size !in MIN_GROUP_ROWS..MAX_GROUP_ROWS })
        // Three rows of its own, which a page would hide behind one; RetroAchievements alone joins them.
        assertEquals(listOf("MAP OPENS ON", "MAP ITEMS", "GUIDE HINTS", "RetroAchievements"), groups.first { it.first == "COMPANION" }.second)
        // Nothing lost: every row is on HOME or on a page HOME opens.
        out.filter { it.opensPage }.forEach { it.onClick() }
        val shown = out.map { it.label } + pages.flatMap { settingsPageRows(rows, it) }.map { it.label }
        assertEquals(emptyList(), rows.filter { !it.header }.map { it.label }.filter { it !in shown })
    }

    @Test
    fun aPageOfOneRowIsThatRow() {
        val rows = listOf(groupTitle("SCREEN"), row("COMPANION VIEW"), row("SWAP SCREENS"), row("ROTATION"))
        assertEquals(listOf("SCREENS" to listOf("COMPANION VIEW", "SWAP SCREENS", "ROTATION")), groupsOf(regroupSettings(rows) {}))
    }

    @Test
    fun pagesLeaveTheListForOneRowThatCountsWhatsOn() {
        fun on(label: String, v: String) = SettingRow(label, v) {}
        val rows = listOf(
            groupTitle("GAMEPLAY"), on("WILD ENCOUNTERS", "ON"), on("INSTANT TEXT", "ON"), on("AUTO-RUN", "OFF"),
            on("LOW HP BEEP", "OFF"), on("FIELD POISON", "ON"),
            groupTitle("COMPANION"), on("TAB BAR", "5"), on("BATTLE HINTS", "ON"),
        )
        var opened: String? = null
        val out = regroupSettings(rows) { opened = it }
        assertEquals(
            listOf("GAMEPLAY" to listOf(QOL_PAGE), "COMPANION" to listOf(BATTLE_PAGE, "TAB BAR")),
            groupsOf(out),
        )
        assertEquals(com.pokedaisy.app.companion.i18n.tr("{0} ON", 2), out.first { it.label == QOL_PAGE }.value)
        out.first { it.label == BATTLE_PAGE }.onClick()
        assertEquals(BATTLE_PAGE, opened)
        // WILD ENCOUNTERS / FIELD POISON on their game's own ON don't count; LOW HP BEEP's OFF does.
        assertEquals(
            listOf("WILD ENCOUNTERS", "INSTANT TEXT", "AUTO-RUN", "LOW HP BEEP", "FIELD POISON"),
            settingsPageRows(rows, QOL_PAGE).map { it.label },
        )
    }

    @Test
    fun wildPinNeverCountsAsAHelperOn() {
        // Its switch only shows or hides the PINs: neither ON nor OFF changes the game.
        fun on(label: String, v: String) = SettingRow(label, v) {}
        assertEquals(false, qolInUse(on("WILD PIN", "ON")))
        assertEquals(false, qolInUse(on("WILD PIN", "OFF")))
        assertEquals(true, qolInUse(on("INSTANT TEXT", "ON")))
        val out = regroupSettings(listOf(groupTitle("GAMEPLAY"), on("WILD PIN", "OFF"), on("AUTO-RUN", "ON"))) {}
        assertEquals(com.pokedaisy.app.companion.i18n.tr("{0} ON", 1), out.first { it.label == QOL_PAGE }.value)
    }

    @Test
    fun aFeaturedGroupKeepsItsTitleRowAndComesFirst() {
        val makeover = featuredGroupTitle("MAKEOVER", "A fresh look")
        val looks = listOf(row("PLAYER LOOK"), row("TEXT LOOK"), row("FOLLOWER"))
        val out = regroupSettings(listOf(groupTitle("SOUND"), row("MUTE GAME"), makeover) + looks)
        assertTrue(out.first() === makeover)
        assertEquals(listOf("MAKEOVER", "PLAYER LOOK", "TEXT LOOK", "FOLLOWER", "SOUND", "MUTE GAME"), out.map { it.label })
        // On its own a look is a GAMEPLAY row.
        val one = regroupSettings(listOf(makeover, looks[0], groupTitle("GAMEPLAY"), row("CHEATS"), row("NUZLOCKE")))
        assertEquals(listOf("GAMEPLAY", "NUZLOCKE", "CHEATS", "PLAYER LOOK"), one.map { it.label })
    }

    @Test
    fun everyListedRowIsInOneGroup() {
        val all = SETTINGS_GROUPS.flatMap { it.second } + SETTINGS_PAGES.values.flatten()
        assertEquals(all.size, all.toSet().size)
    }
}
