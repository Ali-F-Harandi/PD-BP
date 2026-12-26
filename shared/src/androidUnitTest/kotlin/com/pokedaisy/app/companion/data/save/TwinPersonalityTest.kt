package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A Ninjask and the Shedinja left behind as it evolved share a personality and a trainer: the save editor and the cloud
 * trades keep them apart.
 */
class TwinPersonalityTest {
    private val ninjaskAt = BoxSlot(5, 0)
    private val shedinjaAt = BoxSlot(5, 1)

    /** Two records with [base]'s personality: Ninjask at level 40, Shedinja at 20. */
    private fun records(base: SaveMon, ninjask: Int, shedinja: Int): Pair<ByteArray, ByteArray> {
        fun of(species: Int, level: Int): ByteArray {
            val exp = base.game.expForLevel(species, level)
            return when (base) {
                is Gen3BoxMon -> base.withChanges(species = species, exp = exp)
                is Gen4BoxMon -> base.withChanges(species = species, exp = exp)
                is Gen5BoxMon -> base.withChanges(species = species, exp = exp)
                else -> error("$base")
            }
        }
        return of(ninjask, 40) to of(shedinja, 20)
    }

    private fun gen3(): CloudTradeSave.Gen3 {
        fun open(bytes: ByteArray) = Gen3CloudTrade.open(bytes)!!
        val (sb2, sb1, storage) = SyntheticSave.blocks(Gen3SaveFormat.EMERALD)
        val e = open(SyntheticSave.file(Gen3SaveFormat.EMERALD, SyntheticSave.Slot(7, 2, sb2, sb1, storage), null))
        val (n, s) = records(e.data.mon(BoxSlot(0, 0)), 302, 303)
        e.takeOut(MonRef.Pc(BoxSlot(0, 0)))
        e.putIncoming(MonRef.Pc(ninjaskAt), n)
        e.putIncoming(MonRef.Pc(shedinjaAt), s)
        return CloudTradeSave.Gen3(open(e.build()), "EMERALD", true)
    }

    private fun gen4(): CloudTradeSave.Gen4 {
        fun open(bytes: ByteArray) = Gen4SaveEditor((Gen4SaveFile.parse(bytes) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame())
        val e = open(SyntheticGen4.save())
        val (n, s) = records(e.monAt(MonRef.Pc(BoxSlot(0, 0)))!!, 291, 292)
        e.takeOut(MonRef.Pc(BoxSlot(0, 0)))
        e.putIncoming(MonRef.Pc(ninjaskAt), n)
        e.putIncoming(MonRef.Pc(shedinjaAt), s)
        return CloudTradeSave.Gen4(open(e.build()), "HEARTGOLD")
    }

    private fun gen5(): CloudTradeSave.Gen5 {
        fun open(bytes: ByteArray) = Gen5SaveEditor((Gen5SaveFile.parse(bytes) as Gen5SaveFile.Parsed.Ok).save, SyntheticGen5.demoGame())
        val e = open(SyntheticGen5.save())
        val (n, s) = records(e.monAt(MonRef.Pc(BoxSlot(0, 0)))!!, 291, 292)
        e.takeOut(MonRef.Pc(BoxSlot(0, 0)))
        e.putIncoming(MonRef.Pc(ninjaskAt), n)
        e.putIncoming(MonRef.Pc(shedinjaAt), s)
        return CloudTradeSave.Gen5(open(e.build()), "BLACK")
    }

    private fun refused(block: () -> Unit) {
        try { block() } catch (_: IllegalArgumentException) { return } catch (_: SaveEditRefused) { return }
        fail("allowed")
    }

    @Test
    fun eachKeepsTheLevelItHadItself() {
        for (save in listOf(gen3(), gen4(), gen5())) {
            val e = save.editor
            assertEquals(save.label, 40, e.levelAsRead(MonRef.Pc(ninjaskAt)))
            assertEquals(save.label, 20, e.levelAsRead(MonRef.Pc(shedinjaAt)))
            e.setLevel(MonRef.Pc(shedinjaAt), 25)
            e.setLevel(MonRef.Pc(shedinjaAt), 20)
            refused { e.setLevel(MonRef.Pc(shedinjaAt), 19) }
            refused { e.setLevel(MonRef.Pc(ninjaskAt), 39) }
        }
    }

    /** TAKE IT BACK with the other still in the PC: it was read as back already, and the trade closed without it. */
    @Test
    fun theOneOfferedComesBackBesideItsTwin() {
        for (save in listOf(gen3(), gen4(), gen5())) for (at in listOf(shedinjaAt, ninjaskAt)) {
            val record = save.record(at)
            val species = save.pc.first { it.first == at }.second.species
            assertTrue(save.label, save.holds(record))
            save.takeOut(at)
            assertFalse("${save.label}: its twin isn't it", save.holds(record))
            val back = save.receive(record, null)
            assertEquals(save.label, species, save.pc.first { it.first == back }.second.species)
            assertTrue(save.label, save.holds(record))
            try { save.receive(record, null); fail("the same Pokémon twice") } catch (_: TradeRefused) {}
            // Back where it was, for the other one's turn.
            save.takeOut(back)
            save.editor.let { e ->
                when (e) {
                    is Gen3SaveEditor -> e.putIncoming(MonRef.Pc(at), record)
                    is Gen4SaveEditor -> e.putIncoming(MonRef.Pc(at), record)
                    is Gen5SaveEditor -> e.putIncoming(MonRef.Pc(at), record)
                    else -> error("$e")
                }
            }
        }
    }
}
