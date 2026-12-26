package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import java.io.File
import kotlinx.datetime.LocalDate
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The vault's rules ([Vault]): in from a save, out into the same one, another of its generation or a newer one, on made-up
 * saves and, where they're on this machine, through the player's own FireRed, HeartGold and Black saves (read, never written).
 * VAULT_OUT=<folder>: each edited save written there, to boot in mgba_dump / nds_dump.
 */
class VaultTest {
    init { SaveEditorHacks.enabled = true }

    private val today = LocalDate(2026, 12, 20)
    private val box1 = MonRef.Pc(BoxSlot(0, 0))

    private fun fireRed(progress: Boolean = true) = VaultSide(
        CloudTradeSave.Gen3(Gen3SaveEditor(if (progress) SyntheticSave.demoTrade().first else SyntheticSave.demoFireRed()), "FIRERED", true), "BPRE",
    )
    private fun emerald() = VaultSide(CloudTradeSave.Gen3(Gen3SaveEditor(SyntheticSave.demoTrade().second), "EMERALD", true), "BPEE")
    private fun heartGold(national: Boolean = true) = VaultSide(
        CloudTradeSave.Gen4(Gen4SaveEditor((Gen4SaveFile.parse(SyntheticGen4.save(national)) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame()), "HEARTGOLD"), "IPKE",
    )
    private fun platinum() = VaultSide(
        CloudTradeSave.Gen4(Gen4SaveEditor((Gen4SaveFile.parse(SyntheticGen4.savePlatinum()) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame(Gen4Layout.PLATINUM)), "PLATINUM"), "CPUE",
    )
    private fun black(national: Boolean = true, language: Int = 2) = VaultSide(
        CloudTradeSave.Gen5(Gen5SaveEditor((Gen5SaveFile.parse(SyntheticGen5.save(national)) as Gen5SaveFile.Parsed.Ok).save, SyntheticGen5.demoGame(language)), "BLACK"), "IRBO",
    )
    private val cart4 = SyntheticGen4.demoGame()

    private fun refused(why: String, block: () -> Unit) {
        try { block() } catch (e: SaveEditRefused) { println("$why: ${e.message}"); return }
        fail("allowed: $why")
    }

    /** The slot of the first PC Pokémon of [species]. */
    private fun VaultSide.slotOf(species: Int): MonRef = MonRef.Pc(save.pc.first { it.second.species == species }.first)

    /** COLLECTION asks for the Vault's side of every save it lists, a Game Boy one's too: that closed the app once. */
    @Test
    fun everySaveItTakesHasASide() {
        for (cart in listOf(GbCart.RED, GbCart.CRYSTAL)) {
            val editor = GbTestSave.editor(GbTestSave.game(cart))
            assertTrue(VaultSide.takes(editor))
            assertEquals("GB", VaultSide.of(editor, "GB", "").title)
        }
        for (side in listOf(fireRed(), heartGold(), black())) assertTrue(VaultSide.takes(side.editor))
    }

    /** The desktop hosts' Vault (3ds/core/pd_vault.c) and this one write the same file: theirs reads here and comes out byte for byte. */
    @Test
    fun theDesktopsFileIsOurs() {
        // The second has Game Boy and 3DS Pokémon too: the file's version 2.
        for ((name, version) in listOf("sample" to 1, "sample2" to 2)) {
            val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "3ds/test/vault/$name.vault") }.first { it.isFile }
            val bytes = file.readBytes()
            val book = (VaultBook.parse(bytes) as VaultBook.Parsed.Ok).book
            assertTrue(book.size > 0)
            assertTrue(book.out.isNotEmpty())
            assertArrayEquals(name, bytes, book.encode())
            assertTrue(name, String(bytes, 0, 40).startsWith("pokedaisy-vault\t$version\t"))
        }
    }

    @Test
    fun inAndBackHomeIsTheSameSave() {
        for (side in listOf(fireRed(), emerald(), heartGold(), platinum(), black())) {
            val was = side.editor.build()
            val at = MonRef.Pc(side.save.pc.first { it.second.heldItem == 0 }.first)
            val mon = Vault.deposit(side, at)
            assertNull(side.editor.monAt(at)?.takeIf { !it.isEmpty })
            Vault.withdraw(mon, side, at.at, null, today)
            // Gone and back: the boxes, the bag and the Pokédex are what they were, byte for byte.
            assertArrayEquals(side.label, was, side.editor.build())
        }
    }

    @Test
    fun aHeldItemGoesToTheBag() {
        val fr = fireRed()
        val ed = fr.editor as Gen3SaveEditor
        fun count(item: Int) = ed.data.pocket(BagPocket.ITEMS).filter { it.item == item }.sumOf { it.quantity }
        val before = count(200)
        // CHARIZARD leads the party with LEFTOVERS (200).
        val mon = Vault.deposit(fr, MonRef.Party(0))
        assertEquals(0, Gen3BoxMon.read(mon.record, 0).heldItem)
        assertEquals(6, Gen3BoxMon.read(mon.record, 0).species)
        assertEquals(before + 1, count(200))
        assertEquals(5, ed.data.partyCount)

        val hg = heartGold()
        val hgEd = hg.editor as Gen4SaveEditor
        hgEd.putIncoming(MonRef.Pc(BoxSlot(2, 0)), SyntheticGen4.mon(0x777, 158, 900, item = 17))
        val potions = hgEd.pocket(PocketKind.MEDICINE)!!.stacks.first { it.item == 17 }.quantity
        Vault.deposit(hg, MonRef.Pc(BoxSlot(2, 0)))
        assertEquals(potions + 1, hgEd.pocket(PocketKind.MEDICINE)!!.stacks.first { it.item == 17 }.quantity)
    }

    @Test
    fun aFullBagOrTheLastPokemonChangesNothing() {
        val fr = fireRed()
        val ed = fr.editor as Gen3SaveEditor
        // Every ITEMS place taken, none of them LEFTOVERS.
        val slots = ed.file.format.pocket(BagPocket.ITEMS).slots
        ed.data.pocket(BagPocket.ITEMS).indexOfFirst { it.item == 200 }.let { if (it >= 0) ed.setQuantity(BagPocket.ITEMS, it, 0) }
        for (item in ed.addable(PocketKind.ITEMS).filter { it != 200 }) {
            val now = ed.data.pocket(BagPocket.ITEMS)
            if (now.size == slots) break
            if (now.none { it.item == item }) ed.addItem(BagPocket.ITEMS, item, 1)
        }
        assertEquals(slots, ed.data.pocket(BagPocket.ITEMS).size)
        val was = ed.build()
        refused("a full bag") { Vault.deposit(fr, MonRef.Party(0)) }
        assertArrayEquals(was, ed.build())
        // All but one of the party gone: the last stays.
        for (i in 5 downTo 1) Vault.deposit(fr, MonRef.Party(i))
        assertEquals(1, ed.data.partyCount)
        assertNotNull(Vault.depositBlocker(fr, MonRef.Party(0)))
    }

    @Test
    fun withinAGenerationTheTradeRulesHold() {
        val fr = fireRed()
        val em = emerald()
        // KADABRA would evolve in a trade: storage leaves it as it is, its record untouched, Emerald's Pokédex told.
        val kadabra = em.slotOf(64)
        val mon = Vault.deposit(em, kadabra)
        assertNull(Vault.withdrawBlocker(mon, fr, null, today))
        val at = Vault.withdraw(mon, fr, null, null, today)
        val frEd = fr.editor as Gen3SaveEditor
        assertArrayEquals(mon.record, frEd.record(at))
        assertTrue(frEd.caught(64))
        // A MEW that isn't an event's, and one already there.
        refused("no event's MEW") { Vault.withdraw(Vault.deposit(em, em.slotOf(151)), fr, null, null, today) }
        refused("a second one") { Vault.withdraw(mon, fr, null, null, today) }
        // Before the National Dex FireRed takes no Hoenn Pokémon (and doesn't link with Emerald at all).
        refused("no Sevii Islands") { Vault.withdraw(Vault.deposit(em, em.slotOf(277)), fireRed(progress = false), null, null, today) }
    }

    @Test
    fun upTheGenerationsAndNeverDown() {
        val fr = fireRed()
        val mon = Vault.deposit(fr, fr.slotOf(1))
        val was = Gen3BoxMon.read(mon.record, 0)
        val hg = heartGold()
        val hgEd = hg.editor as Gen4SaveEditor
        val at4 = Vault.withdraw(mon, hg, null, null, today)
        val in4 = hgEd.data.mon(at4)
        assertEquals(1, in4.species); assertEquals(was.personality, in4.personality); assertEquals(was.otId, in4.otId)
        assertEquals(was.exp, in4.exp); assertEquals(was.ivs.toList(), in4.ivs.toList()); assertEquals("BULBASAUR", in4.nickname)
        assertTrue(hgEd.caughtInDex(1))
        // On from HeartGold, through the vault again, into Black.
        val again = Vault.deposit(hg, MonRef.Pc(at4))
        assertEquals(4, again.generation)
        refused("back to FireRed") { Vault.withdraw(again, fr, null, cart4, today) }
        val bl = black()
        val at5 = Vault.withdraw(again, bl, null, cart4, today)
        val in5 = (bl.editor as Gen5SaveEditor).data.mon(at5)
        assertEquals(1, in5.species); assertEquals(was.personality, in5.personality); assertEquals(PokeTransfer.MET_LOCATION, in5.metLocation)
        assertEquals(was.personality % 25, in5.nature.toLong())
        // Straight from a GBA game to Black: both steps, the same Pokémon as the long way.
        val second = fireRed().let { Vault.deposit(it, it.slotOf(1)) }
        val bl2 = black()
        refused("no Gen 4 game to go through") { Vault.withdraw(second, bl2, null, null, today) }
        val direct = Vault.withdraw(second, bl2, null, cart4, today)
        assertArrayEquals(in5.encode(), (bl2.editor as Gen5SaveEditor).data.mon(direct).encode())
    }

    @Test
    fun theNewerGamesRulesHold() {
        val fr = fireRed()
        val mon = Vault.deposit(fr, fr.slotOf(1))
        refused("HeartGold without its National Pokedex") { Vault.withdraw(mon, heartGold(national = false), null, null, today) }
        refused("Black without its National Pokedex") { Vault.withdraw(mon, black(national = false), null, cart4, today) }
        refused("a French Black") { Vault.withdraw(mon, black(language = 3), null, cart4, today) }
        val egg = Vault.deposit(fr, MonRef.Pc(BoxSlot(0, 23)))
        refused("an egg to HeartGold") { Vault.withdraw(egg, heartGold(), null, null, today) }
        assertNull(Vault.withdrawBlocker(egg, emerald(), null, today))
        // A hack's own: the same hack only.
        val hack = VaultMon(mon.record, mon.source.copy(home = "x", facts = mon.from.copy(family = "E:unbound")), mon.card)
        refused("a hack's Pokemon to HeartGold") { Vault.withdraw(hack, heartGold(), null, null, today) }
        refused("a hack's Pokemon to Emerald") { Vault.withdraw(hack, emerald(), null, null, today) }
        // Said by the games' names, never the family they're kept under.
        val named = VaultMon(mon.record, hack.source.copy(title = "A Hack"), mon.card)
        for (to in listOf(emerald(), heartGold())) {
            val why = Vault.withdrawBlocker(named, to, null, today)!!
            assertTrue(why, why.contains("A Hack") && why.contains(to.label) && !why.contains("E:"))
        }
    }

    @Test
    fun aGamesOwnLinkIsNamedByItsTitleToo() {
        // FireRed before its Sevii Islands can't link with Emerald: the one that says so is FireRed, not "FRLG".
        val fr = fireRed()
        val mon = Vault.deposit(fr, fr.slotOf(1))
        val early = VaultMon(mon.record, mon.source.copy(home = "x", title = "My FireRed", facts = mon.from.copy(linkRs = false)), mon.card)
        val why = Vault.withdrawBlocker(early, emerald(), null, today)!!
        assertTrue(why, why.startsWith("My FireRed"))
    }

    @Test
    fun itOpensOnABoxWithSomethingIn() {
        val book = VaultBook()
        assertEquals(0, book.openingBox(0)); assertEquals(4, book.openingBox(4))
        val fr = fireRed()
        book.put(Vault.deposit(fr, fr.slotOf(1)), today, BoxSlot(18, 0))
        assertEquals("not the empty first box", 18, book.openingBox(0))
        book.put(Vault.deposit(fr, MonRef.Pc(fr.save.pc.first { Vault.depositBlocker(fr, MonRef.Pc(it.first)) == null }.first)), today, BoxSlot(2, 0))
        assertEquals("the last one shown", 18, book.openingBox(18))
        assertEquals("a box that's gone", 2, book.openingBox(99))
    }

    @Test
    fun aFormItsItemGaveGoesWithTheItem() {
        val hg = heartGold()
        val ed = hg.editor as Gen4SaveEditor
        // A GIRATINA in its Origin Forme (form 1) holding something, as the orb gives it.
        val (n, _) = Gen4BoxMon.decode(SyntheticGen4.mon(0x4242, 487, 1_250_000, item = 17), 0)!!
        n[32 + 0x18] = ((n[32 + 0x18].toInt() and 7) or (1 shl 3)).toByte()
        ed.putIncoming(MonRef.Pc(BoxSlot(3, 0)), Gen4BoxMon.build(0x4242, n))
        val mon = Vault.deposit(hg, MonRef.Pc(BoxSlot(3, 0)))
        val m = Gen4BoxMon.read(mon.record, 0, ed.game)
        assertFalse(m.isBadEgg)
        assertEquals(0, m.form)
        assertEquals(0, m.heldItem)
    }

    @Test
    fun aHacksSaveMadeFromARetailOneIsNotItsHome() {
        // Recharged Emerald's converted saves keep Emerald's trainer and game code.
        val em = emerald()
        val mon = Vault.deposit(em, em.slotOf(64))
        assertEquals(em.home, mon.source.home)
        assertTrue(mon.source.home.contains("/E/"))
        val other = VaultMon(mon.record, mon.source.copy(home = mon.source.home.replace("/E/", "/E:recharged/"), facts = mon.from.copy(family = "E:recharged")), mon.card)
        refused("a hack's Pokemon into the retail save its own was made from") { Vault.withdraw(other, em, null, null, today) }
    }

    /** A hack's next version may move its species to other numbers: another save of it wouldn't get the same Pokémon. */
    @Test
    fun anotherVersionOfAHackKeepsItsNumbers() {
        val format = Gen3SaveFormat.EMERALD
        fun save(rules: Gen3Rules): VaultSide {
            val file = (Gen3SaveFile.parse(emerald().editor.build(), format, rules) as Gen3SaveFile.Parsed.Ok).save
            return VaultSide(CloudTradeSave.Gen3(Gen3SaveEditor(file), "A HACK", true), "BPEE")
        }
        class V1 : Gen3Rules by Gen3Rules.RETAIL { override val family = "E:hack" }
        class V2 : Gen3Rules by Gen3Rules.RETAIL {
            override val family = "E:hack"
            override fun nationalDex(species: Int) = Gen3Rules.RETAIL.nationalDex(species)?.plus(1)
        }
        // An egg-free species both know; the sender's another playthrough, so neither save is its home.
        val from = save(V1())
        val at = from.save.pc.first { Vault.depositBlocker(from, MonRef.Pc(it.first)) == null && !it.second.isEgg }.first
        val mon = Vault.deposit(from, MonRef.Pc(at)).let { VaultMon(it.record, it.source.copy(home = "another playthrough"), it.card) }
        fun without(side: VaultSide) = side.also { Vault.deposit(it, MonRef.Pc(at)) }
        assertNull(Vault.withdrawBlocker(mon, without(save(V1())), null, today))
        val why = Vault.withdrawBlocker(mon, without(save(V2())), null, today)
        assertTrue("$why", why != null && why.contains("numbers its"))
        // Its own save takes it whatever the version: everyone else in there moved the same way.
        val own = without(save(V2()))
        assertNull(Vault.withdrawBlocker(VaultMon(mon.record, mon.source.copy(home = own.home), mon.card), own, null, today))
    }

    /** The likely way to lose one: taken out into a save, and that save's older backup put back. */
    @Test
    fun goneBackInTimeItCanBePutBack() {
        val em = emerald(); val fr = fireRed()
        val before = fr.editor.snapshot()
        val book = VaultBook()
        val at = book.put(Vault.deposit(em, em.slotOf(64)), today)
        val card = book.mon(at)!!.card
        assertEquals("KADABRA", card.speciesName.uppercase()); assertEquals(64, card.national)
        Vault.withdraw(book.mon(at)!!, fr, null, null, today)
        book.takeOut(at, fr.source, today)
        val saved = (VaultBook.parse(book.encode()) as VaultBook.Parsed.Ok).book
        assertEquals(0, saved.size)
        val out = saved.out.single()
        assertEquals(fr.home, out.toHome)
        assertTrue(Vault.isIn(out.card, fr))
        fr.editor.restore(before)
        assertFalse(Vault.isIn(out.card, fr))
        val again = saved.putBack(out, today)
        assertArrayEquals(Vault.deposit(emerald(), emerald().slotOf(64)).record, saved.mon(again)!!.record)
        assertNull(Vault.withdrawBlocker(saved.mon(again)!!, fr, null, today))
        // Moved up a generation it's still the same one.
        val bulba = Vault.deposit(fr, fr.slotOf(1)); val hg = heartGold()
        Vault.withdraw(bulba, hg, null, null, today)
        assertTrue(Vault.isIn(bulba.card, hg))
        assertFalse(Vault.isIn(bulba.card, black()))
    }

    // ---- The player's own saves (copies in memory; nothing of theirs is written) ----

    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")

    private fun real3(name: String, format: Gen3SaveFormat, label: String, code: String): VaultSide? {
        val f = File(saves, name).takeIf { it.isFile } ?: return null
        val save = (Gen3SaveFile.parse(f.readBytes(), format) as? Gen3SaveFile.Parsed.Ok)?.save ?: return null
        return VaultSide(CloudTradeSave.Gen3(Gen3SaveEditor(save), label, true), code)
    }
    private fun real4(sav: File?, rom: String, label: String, code: String): VaultSide? {
        val cart = File(nds, rom)
        if (sav?.isFile != true || !cart.isFile) return null
        val save = (Gen4SaveFile.parse(sav.readBytes()) as? Gen4SaveFile.Parsed.Ok)?.save ?: return null
        return VaultSide(CloudTradeSave.Gen4(Gen4SaveEditor(save, NdsArt.readSaveTables(cart.toOkioPath())!!), label), code)
    }
    private fun real5(sav: File, rom: String, label: String, code: String): VaultSide? {
        val cart = File(nds, rom)
        if (!sav.isFile || !cart.isFile) return null
        val save = (Gen5SaveFile.parse(sav.readBytes()) as? Gen5SaveFile.Parsed.Ok)?.save ?: return null
        return VaultSide(CloudTradeSave.Gen5(Gen5SaveEditor(save, NdsArt.readGen5SaveTables(cart.toOkioPath())!!), label), code)
    }

    private fun realSides(): List<VaultSide> {
        val hg = nds.walkTopDown().firstOrNull { it.name == "Pokemon - HeartGold Version (USA).sav" }
        val ss = nds.walkTopDown().firstOrNull { it.name == "Pokemon - SoulSilver Version (USA).sav" }
        return listOfNotNull(
            real3("Pokemon - FireRed Version (USA, Europe) (Rev 1).srm", Gen3SaveFormat.FIRERED_LEAFGREEN, "FIRERED", "BPRE"),
            real3("Pokemon - LeafGreen Version (USA, Europe) (Rev 1).sav", Gen3SaveFormat.FIRERED_LEAFGREEN, "LEAFGREEN", "BPGE"),
            real3("Pokemon - Emerald Version (USA, Europe).srm", Gen3SaveFormat.EMERALD, "EMERALD", "BPEE"),
            real3("Pokemon - Ruby Version (USA, Europe) (Living Dex).sav", Gen3SaveFormat.RUBY_SAPPHIRE, "RUBY LIVING DEX", "AXVE"),
            real4(hg, "Pokemon - HeartGold Version (USA).nds", "HEARTGOLD", "IPKE"),
            real4(ss, "Pokemon - SoulSilver Version (USA).nds", "SOULSILVER", "IPGE"),
            real4(File(saves, "Pokemon - Platinum Version (USA) (Rev 1).sav"), "Pokemon - Platinum Version (USA) (Rev 1).nds", "PLATINUM", "CPUE"),
            real5(File(saves, "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).sav"), "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds", "BLACK", "IRBO"),
            real5(File(nds, "Pokemon Black 2 Version.sav"), "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds", "BLACK 2", "IREO"),
        )
    }

    /** Every Pokémon in every real save's PC goes in and comes home leaving the save as it was; then each one's way to every other save. */
    @Test
    fun everyRealPokemonAndWhereItCanGo() {
        val sides = realSides()
        assumeTrue(sides.isNotEmpty())
        val cart = sides.firstNotNullOfOrNull { (it.editor as? Gen4SaveEditor)?.game }
        for (from in sides) {
            val keep = from.editor.snapshot()
            val was = from.editor.build()
            val national = when (val e = from.editor) { is Gen3SaveEditor -> e.nationalDex; is Gen4SaveEditor -> e.nationalDex; is Gen5SaveEditor -> e.data.nationalDex; else -> false }
            println("${from.label}: ${from.editor.data.trainerName}, ${from.save.pc.size} in the PC, ${from.editor.data.partyCount} in the party, National Dex $national")
            val reach = LinkedHashMap<String, Int>(); val why = LinkedHashMap<String, Int>()
            for ((at, mon) in from.save.pc) {
                if (Vault.depositBlocker(from, MonRef.Pc(at)) != null) { why.merge("IN: " + Vault.depositBlocker(from, MonRef.Pc(at)), 1, Int::plus); continue }
                val stored = try { Vault.deposit(from, MonRef.Pc(at)) } catch (e: SaveEditRefused) { why.merge("IN: ${e.message}", 1, Int::plus); continue }
                // Through the file and back it's the same Pokémon.
                val book = VaultBook().also { it.put(stored, today, BoxSlot(0, 0)) }
                (VaultBook.parse(book.encode()) as VaultBook.Parsed.Ok).book.mon(BoxSlot(0, 0))!!.let {
                    assertArrayEquals(stored.record, it.record); assertEquals(stored.card, it.card); assertEquals(stored.source, it.source)
                }
                for (to in sides) if (to !== from) {
                    val no = Vault.withdrawBlocker(stored, to, cart, today)
                    if (no == null) reach.merge(to.label, 1, Int::plus) else why.merge("${to.label}: $no", 1, Int::plus)
                }
                Vault.withdraw(stored, from, at, null, today)
                if (mon.heldItem == 0) assertArrayEquals("${from.label} $at", was, from.editor.build())
                from.editor.restore(keep)
            }
            println("  can go to: $reach")
            why.forEach { (k, v) -> println("  $v x $k") }
        }
    }

    /** One Pokémon the whole way: the player's GBA save, the vault, HeartGold, the vault, Black. */
    @Test
    fun theRealChain() {
        val sides = realSides()
        val gba = sides.filter { it.editor is Gen3SaveEditor }
        val hg = sides.firstOrNull { it.label == "HEARTGOLD" }; val bl = sides.firstOrNull { it.label == "BLACK" }
        assumeTrue(gba.isNotEmpty() && hg != null && bl != null)
        val cart = (hg!!.editor as Gen4SaveEditor).game
        val out = System.getenv("VAULT_OUT")?.let(::File)?.also { it.mkdirs() }
        for (from in gba) {
            val at = from.save.pc.firstOrNull { (slot, _) ->
                val keep = from.editor.snapshot()
                try { Vault.withdrawBlocker(Vault.deposit(from, MonRef.Pc(slot)), hg, cart, today) == null } catch (_: SaveEditRefused) { false } finally { from.editor.restore(keep) }
            }?.first
            if (at == null) { println("${from.label}: nothing that can go to HeartGold"); continue }
            val mon = Vault.deposit(from, MonRef.Pc(at))
            val was = Gen3BoxMon.read(mon.record, 0)
            val at4 = Vault.withdraw(mon, hg, null, null, today)
            val m4 = (hg.editor as Gen4SaveEditor).data.mon(at4)
            assertFalse(m4.isBadEgg)
            val keepHg = hg.editor.snapshot()
            val again = Vault.deposit(hg, MonRef.Pc(at4))
            val at5 = Vault.withdraw(again, bl!!, null, cart, today)
            // Left in HeartGold too, only for the booted copy.
            hg.editor.restore(keepHg)
            val m5 = (bl.editor as Gen5SaveEditor).data.mon(at5)
            assertFalse(m5.isBadEgg)
            assertEquals(was.personality, m5.personality); assertEquals(was.otId, m5.otId); assertEquals(was.exp, m5.exp)
            assertEquals(was.ivs.toList(), m5.ivs.toList()); assertEquals(was.evs.toList(), m5.evs.toList())
            assertEquals(was.nature, m5.nature); assertEquals(was.isShiny, m5.isShiny); assertEquals(was.otName, m5.otName)
            println("${from.label} box ${at.box + 1} slot ${at.slot + 1}: ${was.nickname} Lv${was.level} -> HEARTGOLD box ${at4.box + 1} slot ${at4.slot + 1} -> BLACK box ${at5.box + 1} slot ${at5.slot + 1} (${m5.nickname}, OT ${m5.otName}, nature ${m5.nature})")
            out?.let { File(it, from.label.lowercase().replace(' ', '-') + ".sav").writeBytes(from.editor.build()) }
        }
        out?.let { File(it, "heartgold.sav").writeBytes(hg.editor.build()); File(it, "black.sav").writeBytes(bl!!.editor.build()) }
        // Every edited file still reads as its game reads it.
        assertNull(Gen4SaveData(cart, (Gen4SaveFile.parse(hg.editor.build()) as Gen4SaveFile.Parsed.Ok).save.let { it.general }, (Gen4SaveFile.parse(hg.editor.build()) as Gen4SaveFile.Parsed.Ok).save.pc).mismatch())
        assertTrue(Gen5SaveFile.parse(bl!!.editor.build()) is Gen5SaveFile.Parsed.Ok)
    }

    /** VAULT_READBACK=<folder>: the saves VAULT_OUT wrote, after each game saved over them, hold the same PC. */
    @Test
    fun theGamesKeepWhatWeWrote() {
        val ours = System.getenv("VAULT_OUT")?.let(::File); val theirs = System.getenv("VAULT_READBACK")?.let(::File)
        assumeTrue(ours?.isDirectory == true && theirs?.isDirectory == true)
        val g4 = NdsArt.readSaveTables(File(nds, "Pokemon - HeartGold Version (USA).nds").toOkioPath())!!
        val g5 = NdsArt.readGen5SaveTables(File(nds, "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds").toOkioPath())!!
        fun pc(f: File): List<Pair<BoxSlot, List<Byte>>> = when (f.name) {
            "firered.sav" -> CloudTradeSave.Gen3(Gen3SaveEditor((Gen3SaveFile.parse(f.readBytes(), Gen3SaveFormat.FIRERED_LEAFGREEN) as Gen3SaveFile.Parsed.Ok).save), "F", true)
            "heartgold.sav" -> CloudTradeSave.Gen4(Gen4SaveEditor((Gen4SaveFile.parse(f.readBytes()) as Gen4SaveFile.Parsed.Ok).save, g4), "H")
            else -> CloudTradeSave.Gen5(Gen5SaveEditor((Gen5SaveFile.parse(f.readBytes()) as Gen5SaveFile.Parsed.Ok).save, g5), "B")
        }.let { save -> save.pc.map { (at, _) -> at to save.record(at).toList() } }
        for (f in theirs!!.listFiles()!!.sorted()) {
            val mine = File(ours, f.name)
            assertFalse("${f.name}: the game never saved", mine.readBytes().contentEquals(f.readBytes()))
            assertEquals(f.name, pc(mine), pc(f))
            println("${f.name}: ${pc(f).size} in the PC, all as we wrote them")
        }
    }
}
