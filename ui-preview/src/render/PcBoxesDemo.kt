package render

import com.pokedaisy.app.companion.ui.LinkSource
import com.pokedaisy.app.companion.ui.imageBitmapOf
import com.pokedaisy.app.companion.ui.openSet
import com.pokedaisy.app.companion.data.save.Gen3SaveEditor
import com.pokedaisy.app.companion.data.save.SyntheticSave
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.MonSpriteLoader
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.TradeState

/** PC BOXES' shots: the save tests' made-up FireRed save. */
fun pcBoxesDemo(): PcBoxesState = PcBoxesState(Gen3SaveEditor(SyntheticSave.demoFireRed()))

/** JOURNEY's shots: that save with the League won and a legendary that got away. */
fun pcBoxesJourneyDemo(): PcBoxesState = PcBoxesState(Gen3SaveEditor(SyntheticSave.demoJourney()))

/** The DS editor's shots: a made-up HeartGold save (SyntheticGen4), names from the app's tables. */
fun pcBoxesDsDemo(): PcBoxesState = PcBoxesState(
    com.pokedaisy.app.companion.data.save.Gen4SaveEditor(
        (com.pokedaisy.app.companion.data.save.Gen4SaveFile.parse(com.pokedaisy.app.companion.data.save.SyntheticGifts.ready4(com.pokedaisy.app.companion.data.save.SyntheticGen4.save()))
            as com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Ok).save,
        com.pokedaisy.app.companion.data.save.SyntheticGen4.demoGame(),
    ),
)

/** The Black editor's shots: the made-up Black save (SyntheticGen5), names from the app's tables. */
fun pcBoxesBlackDemo(): PcBoxesState = PcBoxesState(
    com.pokedaisy.app.companion.data.save.Gen5SaveEditor(
        (com.pokedaisy.app.companion.data.save.Gen5SaveFile.parse(com.pokedaisy.app.companion.data.save.SyntheticGen5.save())
            as com.pokedaisy.app.companion.data.save.Gen5SaveFile.Parsed.Ok).save,
        com.pokedaisy.app.companion.data.save.SyntheticGen5.demoGame(),
    ),
)

/** A made-up Black 2 save on JOURNEY; [linked]: with a made-up Black save's memories in it already. */
fun pcBoxesBlack2Demo(linked: Boolean): PcBoxesState = PcBoxesState(
    com.pokedaisy.app.companion.data.save.SyntheticMemoryLink.black2().also {
        val first = com.pokedaisy.app.companion.data.save.SyntheticMemoryLink.black(badges = 0x31, won = false)
        if (linked) it.link(com.pokedaisy.app.companion.data.save.SaveMemoryLink.Source.of(first))
    },
).apply { page = PcBoxesState.Page.JOURNEY }

/** LINK A SAVE's games: a made-up Black save. */
fun linkSourcesDemo(): List<LinkSource> = listOf("Pokémon Black", "Pokémon White").map { n ->
    LinkSource(n) { com.pokedaisy.app.companion.data.save.SyntheticMemoryLink.black("Hilda") }
}

/** PASTE A SET's question over the first party Pokémon's MORE: parts that go in and parts the game turns down. */
fun PcBoxesState.pastedSet() {
    val at = com.pokedaisy.app.companion.data.save.MonRef.Party(0)
    selected = at; detail = at; detailTab = PcBoxesState.DetailTab.MORE
    val name = com.pokedaisy.app.companion.data.save.SetText.write(editor.monAt(at)!!).lineSequence().first().substringBefore(" @").substringBefore(" (M").substringBefore(" (F")
    openSet(at, "$name @ Leftovers\nLevel: 100\nEVs: 252 HP / 252 Def / 4 SpD\nCalm Nature\nIVs: 0 Atk\n- Earthquake\n- Spore")
}

/** Two made-up Wonder Cards (SyntheticGifts) in the made-up HeartGold save; [long]: three, with titles as long as a card holds. */
fun PcBoxesState.withCards(long: Boolean = false) {
    val g = com.pokedaisy.app.companion.data.save.SyntheticGifts
    val album = (editor as com.pokedaisy.app.companion.data.save.GiftCardEditor).gifts!!
    val titles = if (long) listOf("A present from all of us at the shop", "The long winter party of the year", "Thank you for coming to see us") else listOf("A small present", "Winter party")
    titles.forEachIndexed { i, t -> album.add(album.read(g.itemCard4(if (i == 1) 234 else 17, t, 60 + i))) }
}

/** The Game Boy editor's shots: a made-up Crystal or Yellow save (GbTestSave, no cart), names from the app's tables. */
fun gbDemoEditor(cart: com.pokedaisy.app.companion.data.save.GbCart): com.pokedaisy.app.companion.data.save.GbSaveEditor {
    val t = com.pokedaisy.app.companion.data.save.GbTestSave
    val game = t.game(cart)
    val ed = t.editor(game)
    fun party(m: com.pokedaisy.app.companion.data.save.GbBoxMon) =
        ed.putIncoming(com.pokedaisy.app.companion.data.save.MonRef.Party(ed.data.partyCount), m)
    fun box(b: Int, m: com.pokedaisy.app.companion.data.save.GbBoxMon) =
        ed.putIncoming(com.pokedaisy.app.companion.data.save.MonRef.Pc(com.pokedaisy.app.companion.data.save.BoxSlot(b, ed.data.boxCountOf(b))), m)
    val gen2 = game.gen == 2
    party(t.mon(game, if (gen2) 157 else 6, 42, moves = intArrayOf(33, 45, 34), nick = "EMBER"))
    party(t.mon(game, if (gen2) 130 else 131, 31, dvs = if (gen2) 0xEA to 0xAA else 0x98 to 0x76, moves = intArrayOf(33, 45)))
    party(t.mon(game, 64, 22, moves = intArrayOf(33)))
    if (gen2) party(t.mon(game, 175, 5, egg = true))
    listOf(16, 19, 74, 41, 54, 92, 133, 143, 63, 129, 39, 95).forEachIndexed { i, s -> box(0, t.mon(game, s, 8 + i * 3, dvs = (0x35 + i * 11 and 0xFF) to (0xA2 + i * 7 and 0xFF))) }
    listOf(1, 4, 7).forEach { box(1, t.mon(game, it, 5)) }
    ed.setMoney(48_120)
    com.pokedaisy.app.companion.data.save.PocketKind.ITEMS.let { k -> ed.addable(k).take(6).forEachIndexed { i, item -> ed.addItem(k, item, 1 + i * 4) } }
    ed.registerOwned()
    return com.pokedaisy.app.companion.data.save.GbSaveEditor(
        (com.pokedaisy.app.companion.data.save.GbSaveFile.parse(ed.build(), game.layout) as com.pokedaisy.app.companion.data.save.GbSaveFile.Parsed.Ok).save, game,
    )
}

/** MISSING on the made-up Black save: the made-up HeartGold save's PC (six more in box 1) through Poké Transfer. */
fun missingBlackDemo(state: PcBoxesState): com.pokedaisy.app.companion.ui.MissingView {
    val t = transferDemo()
    val target = TradeSide("Pokémon Black", state.editor, "IRBO")
    val sides = listOf(TradeSide("Pokémon HeartGold", t.gen4, "IPKE"))
    return com.pokedaisy.app.companion.ui.MissingView(com.pokedaisy.app.companion.data.save.MissingDex.find(target, sides), sides)
}

/**
 * Stand-ins for the icons the app reads from the player's ROM (no game art here): a 32x64 sheet whose first frame is
 * a dot in a colour of its own per species, outlined, so the cards' layout shows as it will with real icons.
 */
val demoIcons = MonIconLoader { species, _ ->
    val px = IntArray(32 * 64)
    val hue = (species * 47) % 360
    val fill = hsv(hue, 0.55f, 0.95f)
    val ink = hsv(hue, 0.7f, 0.45f)
    for (y in 0 until 32) for (x in 0 until 32) {
        val d = (x - 15.5f) * (x - 15.5f) + (y - 17.5f) * (y - 17.5f)
        when {
            d < 9.5f * 9.5f -> px[y * 32 + x] = fill
            d < 11f * 11f -> px[y * 32 + x] = ink
        }
    }
    imageBitmapOf(px, 32, 64)
}

/** A stand-in for the front pictures the app reads from the player's ROM (no game art here). */
val demoSprites = MonSpriteLoader { species ->
    val px = IntArray(64 * 64)
    val hue = (species * 47) % 360
    val fill = hsv(hue, 0.55f, 0.95f)
    val ink = hsv(hue, 0.7f, 0.45f)
    for (y in 0 until 64) for (x in 0 until 64) {
        val d = (x - 31.5f) * (x - 31.5f) + (y - 31.5f) * (y - 31.5f)
        when {
            d < 20f * 20f -> px[y * 64 + x] = fill
            d < 23f * 23f -> px[y * 64 + x] = ink
        }
    }
    imageBitmapOf(px, 64, 64)
}

private fun hsv(h: Int, s: Float, v: Float): Int {
    val c = v * s
    val x = c * (1 - kotlin.math.abs((h / 60f) % 2 - 1))
    val (r, g, b) = when (h / 60) {
        0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
    }
    val m = v - c
    fun ch(f: Float) = ((f + m) * 255).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

/** TRADE's shots: the save tests' made-up FireRed and Emerald saves. */
fun tradeDemo(): TradeState {
    val (fr, emerald) = SyntheticSave.demoTrade()
    return TradeState(TradeSide("Pokémon FireRed", Gen3SaveEditor(fr), "BPRE"), TradeSide("Pokémon Emerald", Gen3SaveEditor(emerald), "BPEE"))
}

/** [gbDemoEditor]'s save, far enough in to trade. */
fun gbDemoSide(cart: com.pokedaisy.app.companion.data.save.GbCart): TradeSide {
    val ed = gbDemoEditor(cart)
    val d = ed.file.data
    val l = ed.game.layout
    val flag = if (ed.game.gen == 1) 0x25 else 0x1F
    d[l.events + flag / 8] = (d[l.events + flag / 8].toInt() or (1 shl (flag % 8))).toByte()
    val file = (com.pokedaisy.app.companion.data.save.GbSaveFile.parse(ed.file.withData(d), l) as com.pokedaisy.app.companion.data.save.GbSaveFile.Parsed.Ok).save
    return TradeSide("Pokémon " + cart.name.lowercase().replaceFirstChar { it.uppercase() }, com.pokedaisy.app.companion.data.save.GbSaveEditor(file, ed.game), cart.code)
}

/** TRADE between two made-up Game Boy saves (Yellow and Crystal: the Time Capsule), both far enough in to trade. */
fun gbTradeDemo(a: com.pokedaisy.app.companion.data.save.GbCart, b: com.pokedaisy.app.companion.data.save.GbCart): TradeState {
    return TradeState(gbDemoSide(a), gbDemoSide(b))
}

/** PAL PARK's shots: the made-up FireRed save's PC beside the made-up HeartGold one (with its National Pokédex). */
fun palParkDemo(): com.pokedaisy.app.companion.ui.PalParkState {
    val hg = com.pokedaisy.app.companion.data.save.Gen4SaveEditor(
        (com.pokedaisy.app.companion.data.save.Gen4SaveFile.parse(com.pokedaisy.app.companion.data.save.SyntheticGen4.save(national = true))
            as com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Ok).save,
        com.pokedaisy.app.companion.data.save.SyntheticGen4.demoGame(),
    )
    return com.pokedaisy.app.companion.ui.PalParkState(
        TradeSide("Pokémon FireRed", Gen3SaveEditor(SyntheticSave.demoFireRed()), "BPRE"), TradeSide("Pokémon HeartGold", hg, "IPKE"),
    )
}

/** POKé TRANSFER's shots: the made-up HeartGold save (six more in box 1) beside the made-up Black one. */
fun transferDemo(): com.pokedaisy.app.companion.ui.PokeTransferState {
    val sv = com.pokedaisy.app.companion.data.save.SyntheticGen4
    val hg = com.pokedaisy.app.companion.data.save.Gen4SaveEditor(
        (com.pokedaisy.app.companion.data.save.Gen4SaveFile.parse(sv.save(national = true)) as com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Ok).save,
        sv.demoGame(),
    )
    listOf(152, 155, 158, 25, 133, 143).forEachIndexed { i, sp ->
        hg.putIncoming(com.pokedaisy.app.companion.data.save.MonRef.Pc(com.pokedaisy.app.companion.data.save.BoxSlot(0, 2 + i)), sv.mon(0x3000L + i * 131, sp, 2000))
    }
    // A fresh editor over that file, so UNDO ALL and "not saved yet" start from it.
    val hgFile = (com.pokedaisy.app.companion.data.save.Gen4SaveFile.parse(hg.build()) as com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Ok).save
    val g5 = com.pokedaisy.app.companion.data.save.SyntheticGen5
    val black = com.pokedaisy.app.companion.data.save.Gen5SaveEditor(
        (com.pokedaisy.app.companion.data.save.Gen5SaveFile.parse(g5.save()) as com.pokedaisy.app.companion.data.save.Gen5SaveFile.Parsed.Ok).save, g5.demoGame(),
    )
    return com.pokedaisy.app.companion.ui.PokeTransferState(
        "Pokémon HeartGold", com.pokedaisy.app.companion.data.save.Gen4SaveEditor(hgFile, sv.demoGame()), "Pokémon Black", black,
    ).apply { today = { kotlinx.datetime.LocalDate(2026, 11, 16) } }
}

/** COLLECTION's shots: the made-up FireRed, Emerald and HeartGold saves read together. */
fun collectionDemo(): com.pokedaisy.app.companion.ui.CollectionState {
    val (fr, emerald) = SyntheticSave.demoTrade()
    val p = palParkDemo()
    return com.pokedaisy.app.companion.ui.CollectionState().apply {
        load(listOf(
            TradeSide("Pokémon FireRed", Gen3SaveEditor(fr), "BPRE"), TradeSide("Pokémon Emerald", Gen3SaveEditor(emerald), "BPEE"), p.ds,
        ))
    }
}

/** MISSING's shots: the made-up FireRed save's Pokédex (with its National one) against the made-up Emerald save. */
fun missingDemo(state: PcBoxesState): com.pokedaisy.app.companion.ui.MissingView {
    val (_, emerald) = SyntheticSave.demoTrade()
    val target = TradeSide("Pokémon FireRed", state.editor, "BPRE")
    val sides = listOf(TradeSide("Pokémon Emerald", Gen3SaveEditor(emerald), "BPEE"))
    return com.pokedaisy.app.companion.ui.MissingView(com.pokedaisy.app.companion.data.save.MissingDex.find(target, sides), sides)
}

/** The MISSING shots' FireRed: [SyntheticSave.demoTrade]'s, with its National Pokédex and Sevii Islands. */
fun missingTargetDemo(): PcBoxesState = PcBoxesState(Gen3SaveEditor(SyntheticSave.demoTrade().first))

/** THE VAULT's shots: the made-up FireRed save's Pokémon in the first two boxes, the made-up games beside it. */
fun vaultDemo(empty: Boolean = false, game: String? = "em", gameBoy: Boolean = game == "cr" || game == "ye"): com.pokedaisy.app.companion.ui.VaultState {
    val (fr, emerald) = SyntheticSave.demoTrade()
    val day = kotlinx.datetime.LocalDate(2026, 12, 20)
    fun side(key: String) = when (key) {
        "fr" -> com.pokedaisy.app.companion.data.save.VaultSide.of(Gen3SaveEditor(fr), "Pokémon FireRed", "BPRE")
        "em" -> com.pokedaisy.app.companion.data.save.VaultSide.of(Gen3SaveEditor(emerald), "Pokémon Emerald", "BPEE")
        "cr", "ye" -> gbDemoSide(if (key == "cr") com.pokedaisy.app.companion.data.save.GbCart.CRYSTAL else com.pokedaisy.app.companion.data.save.GbCart.YELLOW)
            .let { com.pokedaisy.app.companion.data.save.VaultSide.of(it.editor, it.label, "") }
        else -> com.pokedaisy.app.companion.data.save.VaultSide.of(palParkDemo().ds.editor, "Pokémon HeartGold", "IPKE")
    }
    val first = com.pokedaisy.app.companion.data.save.VaultDesk(com.pokedaisy.app.companion.data.save.VaultBook().encode())
    if (!empty) {
        val top = com.pokedaisy.app.companion.data.save.BoxSlot(0, 0)
        val a = first.open("fr", side("fr"))
        first.deposit(a, a.save.pc.map { com.pokedaisy.app.companion.data.save.MonRef.Pc(it.first) }, top, day)
        val b = first.open("hg", side("hg"))
        first.deposit(b, b.save.pc.map { com.pokedaisy.app.companion.data.save.MonRef.Pc(it.first) }, top, day)
        if (gameBoy) for (key in listOf("cr", "ye")) {
            val g = first.open(key, side(key))
            first.deposit(g, g.save.pc.map { com.pokedaisy.app.companion.data.save.MonRef.Pc(it.first) }, top, day)
        }
        first.setBox(1, "FOR LATER", 10)
        first.arrange(first.book.all.takeLast(1).map { it.first }, com.pokedaisy.app.companion.data.save.BoxSlot(1, 8))
    }
    val desk = com.pokedaisy.app.companion.data.save.VaultDesk(first.book.encode())
    return com.pokedaisy.app.companion.ui.VaultState(desk).apply {
        today = { day }
        games = listOf("fr" to "Pokémon FireRed", "em" to "Pokémon Emerald", "hg" to "Pokémon HeartGold", "cr" to "Pokémon Crystal", "ye" to "Pokémon Yellow")
            .filter { gameBoy || it.first != "cr" && it.first != "ye" }.map { com.pokedaisy.app.companion.ui.VaultGame(it.first, it.second) }
        saves = games!!.associate { it.key to side(it.key) }
        game?.let { show(it, side(it)) }
    }
}

/** COLLECTION with the made-up Vault in it. */
fun collectionVaultDemo(): com.pokedaisy.app.companion.ui.CollectionState = collectionDemo().apply { load(sides!!, book = vaultDemo().book) }

/** The missing ones' shapes in the shots. */
val demoShadows = com.pokedaisy.app.companion.ui.DexIcons { demoIcons.load(it, false) }

/** The Vault's sprites in the shots: [demoIcons]' dots, a colour per National number. */
val demoVaultIcons = com.pokedaisy.app.companion.ui.VaultIcons { mon -> demoIcons.load(mon.card.national, mon.card.egg) }
