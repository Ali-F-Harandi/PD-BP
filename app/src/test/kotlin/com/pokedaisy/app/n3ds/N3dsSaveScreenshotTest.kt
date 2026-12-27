package com.pokedaisy.app.n3ds

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen6SaveEditor
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.PocketKind
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultDesk
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.ui.FormIconLoader
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.PcBoxesScreen
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.TradeScreen
import com.pokedaisy.app.companion.ui.TradeState
import com.pokedaisy.app.companion.ui.VaultGame
import com.pokedaisy.app.companion.ui.VaultScreen
import com.pokedaisy.app.companion.ui.VaultState
import com.pokedaisy.app.companion.ui.imageBitmap
import com.pokedaisy.app.companion.ui.installTestHosts
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.vaultIcons
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The save tools on 3DS games' saves, drawn from real saves and carts (nothing here without them; the pictures aren't committed). */
class N3dsSaveScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1920, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )
    private val downloads = File(System.getProperty("user.home"), "Downloads")

    private fun open(cart: String, title: Long, save: String): Pair<Gen6SaveEditor, MonIconLoader> {
        val rom = File(File(RETAIL_ROM_DIR).parentFile, "3ds/$cart")
        val file = File(downloads, save)
        assumeTrue("no $save and its cart here", rom.isFile && file.isFile)
        val bytes = if (file.extension == "zip") ZipFile(file).use { z -> z.getInputStream(z.getEntry("main")).readBytes() } else file.readBytes()
        val icons = Gen6MonIcons.open(rom, N3dsLayout.forTitle(title))!!
        return N3dsSaveTables.open(rom, title, bytes) as Gen6SaveEditor to FormIconLoader { species, egg, form, female -> icons.get(species, egg, form, female)?.imageBitmap() }
    }
    private fun x() = open("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsCart.POKEMON_X_USA, "main")
    private fun or() = open("Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsCart.POKEMON_OR_USA, "3ds-saves/main (1)")
    private fun moon() = open("Pokemon Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_MOON_USA, "3ds-saves/main Deadshot626.zip")

    private fun shot(name: String, save: Pair<Gen6SaveEditor, MonIconLoader>, set: PcBoxesState.() -> Unit) = paparazzi.snapshot {
        PcBoxesScreen(remember { PcBoxesState(save.first).apply(set) }, name, rememberGbaTextMetrics(), onBack = {}, onSave = {}, icons = save.second)
    }

    @Test fun boxes() = shot("Pokémon X", x()) { selected = MonRef.Party(0) }
    @Test fun info() = shot("Pokémon X", x()) { selected = MonRef.Party(0); detail = MonRef.Party(0) }
    @Test fun stats() = shot("Pokémon X", x()) { selected = MonRef.Party(0); detail = MonRef.Party(0); detailTab = PcBoxesState.DetailTab.STATS }
    @Test fun bag() = shot("Pokémon X", x()) { page = PcBoxesState.Page.BAG; pocket = PocketKind.TMHM }
    @Test fun trainer() = shot("Pokémon X", x()) { page = PcBoxesState.Page.TRAINER }
    /** A signed save: an edit is refused, and the page says why. */
    @Test fun moonRefuses() = shot("Pokémon Moon", moon()) { selected = MonRef.Party(0); edit { setLevel(MonRef.Party(0), 100) } }

    /** A still picture is taken before the screens' icons load, so here they are on their own: X's party, then Moon's. */
    @Test
    fun icons() {
        val forms = moon().second as FormIconLoader
        // The parties, then three species as their first form and their second (regional forms, a letter).
        val rows = listOf(x(), moon()).map { (save, icons) -> save.data.partyMons.map { icons.load(it.mon) } } +
            listOf(listOf(26, 105, 201).flatMap { s -> listOf(0, 1).map { forms.icon(s, false, it, false) } },
                (0..6).map { (or().second as FormIconLoader).icon(25, false, it, true) })   // the contest costumes
        paparazzi.snapshot {
            Column(Modifier.background(Color.White)) {
                rows.forEach { row -> Row { row.forEach { icon -> icon?.let { Image(it, null, Modifier.size(100.dp, 100.dp), filterQuality = FilterQuality.None) } } } }
            }
        }
    }

    @Test
    fun trade() {
        val (a, iconsA) = x()
        val (b, iconsB) = or()
        paparazzi.snapshot {
            val s = remember { TradeState(TradeSide("Pokémon X", a, ""), TradeSide("Pokémon Omega Ruby", b, "")).apply { selA = MonRef.Party(1); selB = MonRef.Party(0) } }
            TradeScreen(s, rememberGbaTextMetrics(), onBack = {}, onSave = {}, iconsA = iconsA, iconsB = iconsB)
        }
    }

    /** X's first box in the Vault, Omega Ruby beside it with one of them picked. */
    @Test
    fun vault() {
        val (a, iconsA) = x()
        val (b, iconsB) = or()
        val day = kotlinx.datetime.LocalDate(2026, 12, 24)
        val first = VaultDesk(VaultBook().encode())
        val from = first.open("x", VaultSide.of(a, "Pokémon X", "%016x".format(N3dsCart.POKEMON_X_USA)))
        first.deposit(from, from.save.pc.take(30).map { MonRef.Pc(it.first) }, BoxSlot(0, 0), day)
        val beside = VaultSide.of(b, "Pokémon Omega Ruby", "%016x".format(N3dsCart.POKEMON_OR_USA))
        val s = VaultState(VaultDesk(first.book.encode())).apply {
            today = { day }
            games = listOf(VaultGame("x", "Pokémon X"), VaultGame("or", "Pokémon Omega Ruby"))
            show("or", beside)
            goTo(book.all.first().first)
        }
        paparazzi.snapshot {
            VaultScreen(s, rememberGbaTextMetrics(), onBack = {}, onSave = {}, onGame = {}, gameIcons = iconsB, icons = vaultIcons(listOf(from to iconsA, beside to iconsB)), onFolder = {})
        }
    }
}
