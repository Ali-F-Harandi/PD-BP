package com.pokedaisy.app.companion.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.activeGame
import okio.Path.Companion.toOkioPath
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The companion in Omega Ruby / Alpha Sapphire's and Sun / Moon's skins (CompanionSkins.POKEMON_ORAS / POKEMON_SM, the
 * party screen in each version's colour, XyTint), at the Thor bottom screen's size. A look, not a gate:
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*N3dsGamesCompanionScreenshotTest'
 */
class N3dsGamesCompanionScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1240, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    @Before fun hosts() = installTestHosts(paparazzi.context)


    @Before fun inGame() {
        OptionColors.inGame = true
    }

    @After fun reset() {
        activeGame = GameKind.FIRERED
        OptionColors.inGame = false
        XyMapNow.spot = null
        XyMapNow.places = emptyList()
        XyDexNow.rows = emptyList()
        XyDexNow.detail = null
        XyGuideNow.ready = false
        XyGuideNow.wild = emptyList()
        com.pokedaisy.app.companion.data.RomArt.dirOverride = null
    }

    /** The MAP tab: the cart's own Town Map when the player's cart is in the ROM folder (rebuilt into build/, never
     * committed), else its sea-blue stand-in; the player on [zone]'s place. */
    private fun map(game: GameKind, cartName: String, layout: com.pokedaisy.app.n3ds.N3dsLayout, zone: Int) {
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/$cartName")
        val spec = com.pokedaisy.app.n3ds.Gen6TownMap.specFor(layout)!!
        var place = "ROUTE"
        var spot = XyMapSpot("missing.png", null, spec.width, spec.height, spec.width * 0.6f, spec.height * 0.6f, 12f, 8f)
        if (cart.isFile) {
            val art = java.io.File("build/rom-art-paparazzi-n3ds").also { com.pokedaisy.app.companion.data.RomArt.dirOverride = it.toOkioPath() }
            com.pokedaisy.app.n3ds.Gen6TownMap.extractTo(cart, art, layout)
            val spots = com.pokedaisy.app.n3ds.Gen6TownMap.spots(cart, layout)
            val text = com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout)
            XyMapNow.places = com.pokedaisy.app.n3ds.N3dsCompanionData.places(spots, com.pokedaisy.app.n3ds.Gen6Zones.load(cart, layout), text)
            place = com.pokedaisy.app.n3ds.Gen6Zones.placeName(com.pokedaisy.app.n3ds.Gen6Zones.load(cart, layout), text, zone)
            spots[zone]?.let { spot = XyMapSpot(spec.map, spec.pinAsset, spec.width, spec.height, it.x, it.y, it.w, it.h) }
            println("N3DS MAP ${game.name}: ${XyMapNow.places.size} places, e.g. ${XyMapNow.places.take(6).map { it.name }}")
        }
        XyMapNow.spot = spot
        tab(game, "MAP", place)
    }

    /** The BOXES tab on a player's own save (opt-in: POKEDAISY_XY_SAVE names a `main`, never committed) with the X
     * cart's names, types and icons (rebuilt into build/). */
    @Test fun xBoxes() {
        val save = System.getenv("POKEDAISY_XY_SAVE")?.let { java.io.File(it) }
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        org.junit.Assume.assumeTrue(save != null && save.isFile && cart.isFile)
        val layout = com.pokedaisy.app.n3ds.N3dsLayout.XY
        val art = java.io.File("build/rom-art-paparazzi-n3ds").also { com.pokedaisy.app.companion.data.RomArt.dirOverride = it.toOkioPath() }
        com.pokedaisy.app.n3ds.Gen6Icons.extractTo(cart, art, layout)
        val file = save!!.readBytes()
        val r = com.pokedaisy.app.n3ds.Gen6Reader
        val block = file.copyOfRange(0x4400, 0x4400 + 0x440) + file.copyOfRange(0x22600, 0x22600 + r.BOX_COUNT * r.BOX_SLOTS * r.STORED_SIZE)
        val info = com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout)
        val boxes = com.pokedaisy.app.n3ds.N3dsCompanionData.boxes(
            r.readBoxes(block, info)!!, com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout), com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout),
            com.pokedaisy.app.n3ds.Gen6Personal.load(cart, layout), layout, info,
        )
        paparazzi.snapshot {
            activeGame = GameKind.POKEMON_X
            CompanionScreen(SampleCompanion.snapshot.copy(game = GameKind.POKEMON_X, pcBoxes = boxes), SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "BOXES")
        }
    }

    /** HOME with the trainer as the 3DS session reads them (the save's blocks in memory): play time, badges, the
     * Pokédex's counts, money on the bar. Sun has no badges. */
    private fun home(game: GameKind, badges: Int?) {
        val was = com.pokedaisy.app.companion.FlaggedFeatures.homeTab
        com.pokedaisy.app.companion.FlaggedFeatures.homeTab = true   // else HOME isn't a tab and this drew PARTY
        try { paparazzi.snapshot { Home(game, badges) } } finally { com.pokedaisy.app.companion.FlaggedFeatures.homeTab = was }
    }

    @androidx.compose.runtime.Composable
    private fun Home(game: GameKind, badges: Int?) {
        activeGame = game
        XyMapNow.spot = XyMapSpot("missing.png", null, 320, 210, 212f, 145f, 15f, 8f)
        val trainer = com.pokedaisy.app.companion.data.TrainerGlance("Mattia", 58557, 651, 50, badges, 412, 698)
        CompanionScreen(
            SampleCompanion.snapshot.copy(game = game, trainerCard = null, pokedex = null, money = 9_999_999L, trainer = trainer),
            SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "HOME",
        )
    }

    /** The CARD tab in our own windows (no card of the game's is drawn): X's eight badges, Sun's none. */
    private fun card(game: GameKind, badges: Int?) = paparazzi.snapshot {
        activeGame = game
        val trainer = com.pokedaisy.app.companion.data.TrainerGlance("Mattia", 58557, 651, 50, badges, 412, 698)
        CompanionScreen(
            SampleCompanion.snapshot.copy(game = game, trainerCard = null, pokedex = null, money = 9_999_999L, trainer = trainer),
            SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "CARD",
        )
    }

    @Test fun xCard() = card(GameKind.POKEMON_X, 0x3F)
    @Test fun sunCard() = card(GameKind.POKEMON_SUN, null)

    @Test fun xHome() = home(GameKind.POKEMON_X, 0x3F)
    @Test fun sunHome() = home(GameKind.POKEMON_SUN, null)

    /** The DEX tab from the X cart (names, types, icons, an entry's page), a few species marked seen / caught. */
    private fun dex(open: Int?, guideZone: Int? = null, hide: Boolean = false, section: DexSection = DexSection.INFO) {
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        org.junit.Assume.assumeTrue(cart.isFile)
        val layout = com.pokedaisy.app.n3ds.N3dsLayout.XY
        val art = java.io.File("build/rom-art-paparazzi-n3ds").also { com.pokedaisy.app.companion.data.RomArt.dirOverride = it.toOkioPath() }
        com.pokedaisy.app.n3ds.Gen6Icons.extractTo(cart, art, layout)
        val text = com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout)
        val zones = com.pokedaisy.app.n3ds.Gen6Zones.load(cart, layout)
        val seen = BooleanArray(722) { it in 1..9 && it != 3 && it != 6 || it == 25 || it == 133 || it in 650..658 }
        val caught = BooleanArray(722) { it in setOf(1, 4, 5, 7, 25, 133, 650, 651, 656) }
        val trainer = com.pokedaisy.app.n3ds.Gen6Reader.Trainer("A", 1, false, 0, 0, 0, 0, caught.count { it }, seen.count { it }, caught, seen)
        XyDexNow.rows = com.pokedaisy.app.n3ds.N3dsCompanionData.dexRows(trainer, text, com.pokedaisy.app.n3ds.Gen6Personal.load(cart, layout), layout, com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout))
        val detail = { species: Int ->
            com.pokedaisy.app.n3ds.N3dsCompanionData.dexDetail(
                species, text, com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout), com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout),
                com.pokedaisy.app.n3ds.Gen6Dex.levelUp(cart, layout), com.pokedaisy.app.n3ds.Gen6Dex.evolutions(cart, layout),
                com.pokedaisy.app.n3ds.Gen6Wild.load(cart, layout), { com.pokedaisy.app.n3ds.Gen6Zones.placeName(zones, text, it) }, false,
                machines = com.pokedaisy.app.n3ds.Gen6Code.load(cart, layout, text!!.items.size, com.pokedaisy.app.n3ds.Gen6Icons.itemIconCount(cart, layout))?.machines,
            )
        }
        XyDexNow.detail = detail
        // The icons decoded before the shot: Paparazzi draws one frame, before the screen's own loads finish.
        XyDexNow.rows.forEach { r -> r.iconAsset?.let { GameArt.get(it) } }
        open?.let { XyDexNow.load(it) }
        if (guideZone != null) {
            XyGuideNow.wild = com.pokedaisy.app.n3ds.N3dsCompanionData.wild(com.pokedaisy.app.n3ds.Gen6Wild.load(cart, layout)!![guideZone], text, layout)
            XyGuideNow.ready = true
            SampleCompanion.snapshot.party.forEach { XyDexNow.load(it.species) }
            XyGuideNow.bosses = com.pokedaisy.app.n3ds.Gen6Trainers.bosses(cart, com.pokedaisy.app.n3ds.Gen6Trainers.XY)?.let { com.pokedaisy.app.n3ds.N3dsCompanionData.bosses(listOf(6), it, text, com.pokedaisy.app.n3ds.Gen6Personal.load(cart, layout), com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout), layout) }.orEmpty()
        }
        // SPOILERS on HIDE: what the Pokédex hasn't seen reads ???.
        com.pokedaisy.app.companion.FlaggedFeatures.spoilerFree = hide
        if (hide) com.pokedaisy.app.companion.Spoilers.set(true)
        try { dexShot(open, guideZone, zones, text, section) } finally {
            if (hide) com.pokedaisy.app.companion.Spoilers.set(false)
            com.pokedaisy.app.companion.FlaggedFeatures.spoilerFree = false
        }
    }

    /** SPOILERS on HIDE: the entries not seen are their numbers, and one's page is shut until SHOW IT. */
    @Test fun xDexHiding() = dex(null, hide = true)
    @Test fun xDexShutPage() = dex(11, hide = true)

    private fun dexShot(open: Int?, guideZone: Int?, zones: IntArray?, text: com.pokedaisy.app.n3ds.Gen6Text?, section: DexSection) {
        paparazzi.snapshot {
            activeGame = GameKind.POKEMON_X
            if (guideZone != null) CompanionScreen(
                SampleCompanion.snapshot.copy(game = GameKind.POKEMON_X, pokedex = null, guideTables = null).let { it.copy(location = it.location.copy(mapSecName = com.pokedaisy.app.n3ds.Gen6Zones.placeName(zones, text, guideZone))) },
                SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "GUIDE",
            )
            else if (open == null) CompanionScreen(SampleCompanion.snapshot.copy(game = GameKind.POKEMON_X, pokedex = null), SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "DEX")
            else XyBackdropped { XyDexTab(remember { XyDexUiState().also { it.open = open; it.section = section } }) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun XyBackdropped(content: @androidx.compose.runtime.Composable () -> Unit) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) { XyBackdrop(); content() }
    }

    /** The summary's CENTER ([com.pokedaisy.app.n3ds.N3dsParty]): its list, and the buttons a 3DS game's summary gets with it. */
    @Test fun xCenter() = center(true)
    @Test fun xCenterButton() = center(false)

    private fun center(open: Boolean) = paparazzi.snapshot {
        activeGame = GameKind.POKEMON_X
        val party = SampleCompanion.snapshot.party.mapIndexed { i, m -> m.copy(personality = i + 1L) }
        XyBackdropped {
            MonDetailScreen(party, 0, {}, {}, initialCenterMenu = open, itemUse = object : com.pokedaisy.app.companion.ItemUse {
                override fun canUse(itemId: Int) = false
                override fun use(itemId: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) {}
                override fun center() = com.pokedaisy.app.companion.CenterSupport(heal = true, nickname = true, forget = true, relearn = true)
                override val centerButtonBadge get() = "NEW"
                override fun canReorderParty() = true
                override fun canReorderMoves() = true
                override fun relearnable(mon: com.pokedaisy.app.companion.data.MonView) = listOf(33)
            })
        }
    }

    /** The summary's LEARN page: the next level-up moves from the X cart, beside the moves it knows. */
    @Test fun xLearn() {
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        org.junit.Assume.assumeTrue(cart.isFile)
        val layout = com.pokedaisy.app.n3ds.N3dsLayout.XY
        val text = com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout)
        val zones = com.pokedaisy.app.n3ds.Gen6Zones.load(cart, layout)
        XyDexNow.detail = { species: Int ->
            com.pokedaisy.app.n3ds.N3dsCompanionData.dexDetail(
                species, text, com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout), com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout),
                com.pokedaisy.app.n3ds.Gen6Dex.levelUp(cart, layout), com.pokedaisy.app.n3ds.Gen6Dex.evolutions(cart, layout),
                com.pokedaisy.app.n3ds.Gen6Wild.load(cart, layout), { com.pokedaisy.app.n3ds.Gen6Zones.placeName(zones, text, it) }, false,
                machines = com.pokedaisy.app.n3ds.Gen6Code.load(cart, layout, text!!.items.size, com.pokedaisy.app.n3ds.Gen6Icons.itemIconCount(cart, layout))?.machines,
            )
        }
        XyDexNow.load(1)
        XyDexNow.bagItems = setOf(com.pokedaisy.app.n3ds.Gen6Code.machineItem(5), com.pokedaisy.app.n3ds.Gen6Code.machineItem(21), com.pokedaisy.app.n3ds.Gen6Code.machineItem(34))
        val mon = SampleCompanion.snapshot.party.first().copy(
            species = 1, name = "Bulbasaur", level = 7, types = listOf("GRASS", "POISON"),
            moves = listOf(
                com.pokedaisy.app.companion.data.MoveView(name = "Tackle", type = "NORMAL", pp = 35, power = 50, id = 33),
                com.pokedaisy.app.companion.data.MoveView(name = "Growl", type = "NORMAL", pp = 40, power = 0, id = 45),
            ),
        )
        // The move advice's verdicts: the cart's moves and Gen 6's types, as the session sets them.
        com.pokedaisy.app.companion.data.ownMoveFacts = com.pokedaisy.app.n3ds.N3dsCompanionData.moveFacts(com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout)!!, text)
        com.pokedaisy.app.companion.data.OwnTypeChart.names = com.pokedaisy.app.n3ds.Gen6Types.names
        com.pokedaisy.app.companion.data.OwnTypeChart.chart = com.pokedaisy.app.n3ds.Gen6Types.pairs
        try {
            paparazzi.snapshot {
                activeGame = GameKind.POKEMON_X
                XyBackdropped { MonDetailScreen(listOf(mon), 0, {}, {}, initialLearnPick = 0) }
            }
        } finally {
            com.pokedaisy.app.companion.data.ownMoveFacts = null
            com.pokedaisy.app.companion.data.OwnTypeChart.names = emptyMap()
            com.pokedaisy.app.companion.data.OwnTypeChart.chart = emptyMap()
        }
    }

    /** The bag with the cart's own item pictures, each found through the table in the game's code. */
    @Test fun xBagIcons() = bagIcons(17)
    /** A TM open: who in the party can use it. */
    @Test fun xBagTm() = bagIcons(333)
    /** USE and GIVE as the cart's own item records allow them ([com.pokedaisy.app.n3ds.N3dsBag]), NEW on both. */
    @Test fun xBagUse() = bagIcons(17, uses = true)
    /** GIVE's pick. */
    @Test fun xBagGive() = bagIcons(17, uses = true, pick = true)

    private fun bagIcons(open: Int, uses: Boolean = false, pick: Boolean = false) {
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        org.junit.Assume.assumeTrue(cart.isFile)
        val layout = com.pokedaisy.app.n3ds.N3dsLayout.XY
        val art = java.io.File("build/rom-art-paparazzi-n3ds").also { com.pokedaisy.app.companion.data.RomArt.dirOverride = it.toOkioPath() }
        com.pokedaisy.app.n3ds.Gen6Icons.extractItemsTo(cart, art, layout)
        val text = com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout)!!
        val icons = com.pokedaisy.app.n3ds.Gen6Code.load(cart, layout, text.items.size, com.pokedaisy.app.n3ds.Gen6Icons.itemIconCount(cart, layout))!!.itemIcons!!
        val ids = listOf(4, 17, 26, 79, 50, 149, 328 + 5, 420)
        val zones = com.pokedaisy.app.n3ds.Gen6Zones.load(cart, layout)
        val code = com.pokedaisy.app.n3ds.Gen6Code.load(cart, layout, text.items.size, com.pokedaisy.app.n3ds.Gen6Icons.itemIconCount(cart, layout))!!
        XyDexNow.detail = { species: Int ->
            com.pokedaisy.app.n3ds.N3dsCompanionData.dexDetail(
                species, text, com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout), com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout),
                com.pokedaisy.app.n3ds.Gen6Dex.levelUp(cart, layout), com.pokedaisy.app.n3ds.Gen6Dex.evolutions(cart, layout),
                com.pokedaisy.app.n3ds.Gen6Wild.load(cart, layout), { com.pokedaisy.app.n3ds.Gen6Zones.placeName(zones, text, it) }, false, machines = code.machines,
            )
        }
        XyDexNow.machineItems = code.machines.indices.map { com.pokedaisy.app.n3ds.Gen6Code.machineItem(it) }.toSet()
        val party = SampleCompanion.snapshot.party.take(3).mapIndexed { i, m -> m.copy(species = listOf(1, 4, 7)[i]) }
        val items = ids.mapIndexed { i, id ->
            com.pokedaisy.app.companion.data.ItemView(itemId = id, name = text.items[id], quantity = i + 1, iconAsset = layout.itemIconAsset(icons[id]), pocket = SampleCompanion.snapshot.items.first().pocket, description = text.itemDescription(id))
        }
        val data = com.pokedaisy.app.n3ds.Gen6Items.load(cart, layout)
        val use = if (!uses) null else object : com.pokedaisy.app.companion.ItemUse {
            override fun canUse(itemId: Int) = com.pokedaisy.app.n3ds.N3dsBag.canUse(data, itemId) || itemId == 79
            override fun canGive(itemId: Int) = com.pokedaisy.app.n3ds.N3dsBag.canHold(data, itemId)
            override fun use(itemId: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) {}
            override fun useBadge(itemId: Int) = "NEW"
            override fun giveBadge(itemId: Int) = "NEW"
        }
        val targets = party.mapIndexed { i, m ->
            com.pokedaisy.app.companion.data.PartyTarget(i, m.personality, if (i == 1) 149 else 0, if (i == 2) com.pokedaisy.app.companion.data.SlotVerdict.HOLDS_IT else com.pokedaisy.app.companion.data.SlotVerdict.OK)
        }
        paparazzi.snapshot {
            activeGame = GameKind.POKEMON_X
            if (pick) XyBackdropped { ItemPartyPicker(ItemPick(items[1], true, targets), party, rememberGbaTextMetrics(), itemName = items[1].name, picksMove = false, onCancel = {}, onPick = { _, _ -> }) }
            else XyBackdropped { ItemsScreen(items, androidx.compose.ui.Modifier.fillMaxSize(), initialItemId = open, itemUse = use, itemExtra = { item, _, _ -> XyTmLearnersRow(party, item, rememberGbaTextMetrics()) }) }
        }
    }

    /** A move's page on X: category, accuracy and PP from the cart's move records, and the game's own description. */
    @Test fun xMovePage() {
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        org.junit.Assume.assumeTrue(cart.isFile)
        val layout = com.pokedaisy.app.n3ds.N3dsLayout.XY
        val text = com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout)!!
        com.pokedaisy.app.companion.data.OwnTypeChart.chart = com.pokedaisy.app.n3ds.Gen6Types.pairs
        com.pokedaisy.app.companion.data.OwnTypeChart.names = com.pokedaisy.app.n3ds.Gen6Types.names
        com.pokedaisy.app.companion.data.ownMoveFacts = com.pokedaisy.app.n3ds.N3dsCompanionData.moveFacts(com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout)!!, text)
        val mon = SampleCompanion.snapshot.party.first().copy(
            species = 25, name = "Pikachu", level = 30, types = listOf("ELECTRIC"),
            moves = listOf("Thunderbolt" to "ELECTRIC", "Quick Attack" to "NORMAL", "Thunder Wave" to "ELECTRIC", "Swift" to "NORMAL").map { (n, t) ->
                val id = text.moves.indexOf(n)
                com.pokedaisy.app.companion.data.MoveView(name = n, type = t, pp = 15, power = com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout)!![id].power, id = id)
            },
        )
        try {
            paparazzi.snapshot {
                activeGame = GameKind.POKEMON_X
                XyBackdropped { MonDetailScreen(listOf(mon), 0, {}, {}, initialMove = 0) }
            }
        } finally {
            com.pokedaisy.app.companion.data.ownMoveFacts = null
            com.pokedaisy.app.companion.data.OwnTypeChart.names = emptyMap()
            com.pokedaisy.app.companion.data.OwnTypeChart.chart = emptyMap()
        }
    }

    /** The summary's STATS page for a Pokémon of a player's own X / Y save (opt-in: POKEDAISY_XY_SAVE names a `main`,
     * never committed): its nature, IVs, EVs and stats as the box reader decodes them. */
    @Test fun xStats() {
        val save = System.getenv("POKEDAISY_XY_SAVE")?.let { java.io.File(it) }
        val cart = java.io.File(java.io.File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        org.junit.Assume.assumeTrue(save != null && save.isFile && cart.isFile)
        val file = save!!.readBytes()
        val reader = com.pokedaisy.app.n3ds.Gen6Reader
        val block = file.copyOfRange(0x4400, 0x4400 + 0x440) + file.copyOfRange(0x22600, 0x22600 + reader.BOX_COUNT * reader.BOX_SLOTS * reader.STORED_SIZE)
        val layout = com.pokedaisy.app.n3ds.N3dsLayout.XY
        val info = com.pokedaisy.app.n3ds.Gen6Personal.info(cart, layout)!!
        val text = com.pokedaisy.app.n3ds.Gen6Text.load(cart, 2, layout)!!
        val view = com.pokedaisy.app.n3ds.N3dsCompanionData.boxes(reader.readBoxes(block, info)!!, text, com.pokedaisy.app.n3ds.Gen6Moves.load(cart, layout), com.pokedaisy.app.n3ds.Gen6Personal.load(cart, layout), layout, info)
        val mon = view.boxes.flatMap { it.mons.filterNotNull() }.first { !it.isEgg && it.stats != null && it.level > 30 }
        paparazzi.snapshot {
            activeGame = GameKind.POKEMON_X
            XyBackdropped { MonDetailScreen(listOf(mon), 0, {}, {}, initialShowStats = true) }
        }
    }

    @Test fun xDex() = dex(null)
    @Test fun xDexEntry() = dex(25)
    @Test fun xDexEntryEvolve() = dex(4, section = DexSection.EVOLVE)
    @Test fun xDexEntryMoves() = dex(25, section = DexSection.MOVES)
    /** GUIDE > HERE on Route 2 (zone 259). */
    @Test fun xGuide() = dex(null, guideZone = 259)
    @Test fun xGuideSpoilers() = dex(null, guideZone = 259, hide = true)
    @Test fun xDexEntrySpoilers() = dex(133, hide = true)

    @Test fun xMap() = map(GameKind.POKEMON_X, "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", com.pokedaisy.app.n3ds.N3dsLayout.XY, 259)
    @Test fun omegaRubyMap() = map(GameKind.POKEMON_OMEGA_RUBY, "Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", com.pokedaisy.app.n3ds.N3dsLayout.ORAS, 265)

    private fun tab(game: GameKind, name: String, place: String? = null) = paparazzi.snapshot {
        activeGame = game
        val sample = SampleCompanion.snapshot.copy(game = game)
        CompanionScreen(if (place == null) sample else sample.copy(location = sample.location.copy(mapSecName = place)), SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = name)
    }

    /** A 3DS battle as the session publishes it (one battler a side, the game waiting at its menu): the BATTLE tab. */
    @Test fun xBattle() = paparazzi.snapshot {
        activeGame = GameKind.POKEMON_X
        val sample = SampleCompanion.snapshot.copy(game = GameKind.POKEMON_X)
        CompanionScreen(
            sample.copy(
                inBattle = true, battlePlayer = listOf(sample.party[0]), battleOpponent = listOf(sample.party[1]), playerBattlers = listOf(0),
                battleInputState = com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT,
            ),
            SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "BATTLE",
        )
    }

    @Test fun omegaRubyParty() = tab(GameKind.POKEMON_OMEGA_RUBY, "PARTY")
    @Test fun omegaRubyBag() = tab(GameKind.POKEMON_OMEGA_RUBY, "ITEMS")
    @Test fun alphaSapphireParty() = tab(GameKind.POKEMON_ALPHA_SAPPHIRE, "PARTY")
    @Test fun alphaSapphireSettings() = tab(GameKind.POKEMON_ALPHA_SAPPHIRE, "SETTINGS")
    @Test fun sunParty() = tab(GameKind.POKEMON_SUN, "PARTY")
    @Test fun sunBag() = tab(GameKind.POKEMON_SUN, "ITEMS")
    @Test fun moonParty() = tab(GameKind.POKEMON_MOON, "PARTY")
    @Test fun moonSettings() = tab(GameKind.POKEMON_MOON, "SETTINGS")
    @Test fun ultraSunParty() = tab(GameKind.POKEMON_ULTRA_SUN, "PARTY")
    @Test fun ultraSunBag() = tab(GameKind.POKEMON_ULTRA_SUN, "ITEMS")
    @Test fun ultraMoonParty() = tab(GameKind.POKEMON_ULTRA_MOON, "PARTY")
    @Test fun ultraMoonHome() = home(GameKind.POKEMON_ULTRA_MOON, null)
}
