package com.pokedaisy.app.companion.data.save

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** [PD-BP] The GB save editor: the fixtures a game would leave, the edits and the checksums around them. */
class GbSaveTest {

    // ---- fixtures ----

    private fun gbBytes(game: GbGame): ByteArray {
        val f = GbFormat(game)
        val b = ByteArray(0x8000)
        if (f.isGen1) {
            GbText.encode(b, f.trainerName, f.nameLength, "RED")
            b[f.trainerId] = 0x30.toByte(); b[f.trainerId + 1] = 0x39.toByte()
            writeList(b, f.party, f, party = true, mons = listOf(gbBody(game, 1, 50), gbBody(game, 6, 70)))
            writeList(b, f.boxOffset(0), f, party = false, mons = listOf(gbBody(game, 150, 70)))
            b[f.currentBoxIndex] = 3 // box 4, whose own copy is empty
            var sum = 0
            for (i in f.trainerName until f.checksum) sum = (sum + (b[i].toInt() and 0xFF)) and 0xFF
            b[f.checksum] = (sum.inv() and 0xFF).toByte()
        } else {
            GbText.encode(b, f.gTrainerName, f.nameLength, "GOLD")
            b[f.gTrainerId] = 0x12.toByte(); b[f.gTrainerId + 1] = 0x34.toByte()
            writeList(b, f.gParty, f, party = true, mons = listOf(gbBody(game, 152, 20), gbBody(game, 6, 70)))
            writeList(b, f.boxOffset(0), f, party = false, mons = listOf(gbBody(game, 249, 60)))
            b[f.gCurrentBoxIndex] = 0
            GbText.encode(b, f.gBoxNames, f.gBoxNameLength, "MAIN")
            checksum2(b, f)
        }
        return b
    }

    private fun checksum2(b: ByteArray, f: GbFormat) {
        var sum = 0
        for (i in f.gTrainerId..f.gChecksumEnd) sum += b[i].toInt() and 0xFF
        val lo = (sum and 0xFF).toByte(); val hi = ((sum shr 8) and 0xFF).toByte()
        b[f.gChecksum] = lo; b[f.gChecksum + 1] = hi
        b[f.gChecksum2] = lo; b[f.gChecksum2 + 1] = hi
    }

    /** One list, its count, markers, mons, OT names and nicknames, exactly as a game keeps it. */
    private fun writeList(b: ByteArray, at: Int, f: GbFormat, party: Boolean, mons: List<ByteArray>) {
        val capacity = if (party) f.partySlots else f.slots
        val bodySize = if (party) f.partyBodySize else f.bodySize
        val speciesAt = at + 1
        val bodiesAt = at + 1 + capacity + 1
        b[at] = mons.size.toByte()
        for (i in 0 until capacity) b[speciesAt + i] = if (i < mons.size) markerFor(mons[i], f) else 0xFF.toByte()
        b[speciesAt + capacity] = 0xFF.toByte()
        mons.forEachIndexed { i, mon ->
            System.arraycopy(mon, 0, b, bodiesAt + i * bodySize, mon.size)
            GbText.encode(b, bodiesAt + capacity * bodySize + i * f.nameLength, f.nameLength, "RED")
            GbText.encode(b, bodiesAt + capacity * bodySize + capacity * f.nameLength + i * f.nameLength, f.nameLength, "BULBA")
        }
    }

    /** The marker is the body's own species byte: Gen 1's internal id, Gen 2's own number. */
    private fun markerFor(body: ByteArray, f: GbFormat): Byte = body[0]

    /** A mon's body: the species, level, moves and the numbers, as the game writes them. */
    private fun gbBody(game: GbGame, species: Int, level: Int): ByteArray {
        val f = GbFormat(game)
        val size = if (game.isGen1) 33 else 32
        val b = ByteArray(size)
        if (f.isGen1) {
            b[0] = GbData.dexToInternal1[species].toByte()
            b[3] = level.toByte()
            b[8] = 33; b[9] = 45                       // Tackle, Growl
            b[0x0C] = 0x30; b[0x0D] = 0x39             // TID 12345
            val exp = GbGameData(f).expForLevel(species, level).toInt()
            b[0x0E] = ((exp shr 16) and 0xFF).toByte(); b[0x0F] = ((exp shr 8) and 0xFF).toByte(); b[0x10] = (exp and 0xFF).toByte()
            b[0x1B] = 0x7A; b[0x1C] = 0x7A             // DVs: 7 across
            b[0x1D] = 35; b[0x1E] = 40                 // PP
        } else {
            b[0] = species.toByte()
            b[1] = 0x01                                 // a Master Ball held
            b[2] = 33; b[3] = 45
            b[0x06] = 0x12; b[0x07] = 0x34
            val exp = GbGameData(f).expForLevel(species, level).toInt()
            b[0x08] = ((exp shr 16) and 0xFF).toByte(); b[0x09] = ((exp shr 8) and 0xFF).toByte(); b[0x0A] = (exp and 0xFF).toByte()
            b[0x15] = 0x7A; b[0x16] = 0x7A
            b[0x17] = 35; b[0x18] = 40
            b[0x1B] = 70                                 // friendship
            b[0x1F] = level.toByte()
        }
        return b
    }

    // ---- the games' own files ----

    @Test fun gen1PartyAndBoxesRead() {
        val file = GbSaveFile(GbGame.RED_BLUE, gbBytes(GbGame.RED_BLUE))
        assertEquals("RED", file.trainerName)
        assertEquals(12345, file.trainerId)
        assertEquals(2, file.party.count)
        assertEquals(1, file.party.mon(0)!!.species)      // Bulbasaur
        assertEquals(50, file.party.mon(0)!!.level)
        assertEquals(6, file.party.mon(1)!!.species)      // Charizard
        assertEquals(150, file.boxes[0].mon(0)!!.species) // Mewtwo in box 1
    }

    @Test fun gen2PartyAndBoxesRead() {
        for (game in listOf(GbGame.GOLD_SILVER, GbGame.CRYSTAL)) {
            val file = GbSaveFile(game, gbBytes(game))
            assertEquals("GOLD", file.trainerName)
            assertEquals(0x1234, file.trainerId)
            assertEquals(2, file.party.count)
            assertEquals(152, file.party.mon(0)!!.species)  // Chikorita
            assertEquals(1, file.party.mon(0)!!.heldItem)
            assertEquals(249, file.boxes[0].mon(0)!!.species)
            assertEquals("MAIN", (GbSaveEditor(file).data as MonSave).boxName(0))
        }
    }

    @Test fun aCorruptSaveRefusesToOpen() {
        val bytes = gbBytes(GbGame.RED_BLUE)
        bytes[0x2598] = 0x80.toByte() // the name's first byte: the checksum no longer holds
        assertFailsWith<IllegalArgumentException> { GbSaveFile(GbGame.RED_BLUE, bytes) }
    }

    @Test fun aWrongChecksumRefusesToOpen() {
        val bytes = gbBytes(GbGame.CRYSTAL)
        bytes[0x2009] = (bytes[0x2009].toInt() xor 1).toByte()
        assertFailsWith<IllegalArgumentException> { GbSaveFile(GbGame.CRYSTAL, bytes) }
    }

    // ---- the edits and the write-back ----

    @Test fun gen1EditsBuildAWholeSave() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.RED_BLUE, gbBytes(GbGame.RED_BLUE)))
        val at = MonRef.Party(0)
        editor.setLevel(at, 100)
        assertEquals(100, editor.levelAsRead(at))
        assertEquals(1059860L, editor.monAt(at)!!.exp) // Bulbasaur's medium-slow curve at 100
        editor.setMoves(at, listOf(15, 0, 0, 0))       // Cut, then nothing
        editor.setIvs(at, IntArray(6) { 15 })           // every DV at 15
        editor.setNickname(at, "SEED")
        val rebuilt = GbSaveFile(GbGame.RED_BLUE, editor.build())
        val mon = rebuilt.party.mon(0)!!
        assertEquals(100, mon.level)
        assertEquals(15, mon.ivs[1])
        assertEquals("SEED", mon.nickname)
        assertEquals(15, mon.moves[0])
        assertTrue(editor.changed)
    }

    @Test fun gen2EditsBuildAWholeSave() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.CRYSTAL, gbBytes(GbGame.CRYSTAL)))
        val at = MonRef.Party(0)
        editor.setHeldItem(at, 4)                        // a Great Ball
        editor.setFriendship(at, 255)
        editor.setHeldItem(MonRef.Pc(BoxSlot(0, 0)), 4)
        editor.renameBox(1, "LEGENDS")
        val out = editor.build()
        val rebuilt = GbSaveFile(GbGame.CRYSTAL, out)
        assertEquals(4, rebuilt.party.mon(0)!!.heldItem)
        assertEquals(255, rebuilt.party.mon(0)!!.friendship)
        assertEquals("LEGENDS", (GbSaveEditor(rebuilt).data as MonSave).boxName(1))
    }

    @Test fun gen2KeepsItsMirrorAndBothChecksums() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.CRYSTAL, gbBytes(GbGame.CRYSTAL)))
        editor.setLevel(MonRef.Party(0), 55)
        val out = editor.build()
        val f = GbFormat(GbGame.CRYSTAL)
        for (i in 0 until 0xB7A) assertEquals(out[0x2009 + i], out[0x1209 + i], "mirror byte $i")
        var sum = 0
        for (i in f.gTrainerId..f.gChecksumEnd) sum += out[i].toInt() and 0xFF
        assertEquals(sum and 0xFFFF, (out[f.gChecksum].toInt() and 0xFF) or ((out[f.gChecksum + 1].toInt() and 0xFF) shl 8))
        assertEquals(out[f.gChecksum], out[f.gChecksum2])
    }

    @Test fun aMonMovesBetweenThePartyAndABox() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.RED_BLUE, gbBytes(GbGame.RED_BLUE)))
        editor.move(MonRef.Party(0), MonRef.Pc(BoxSlot(1, 0)))
        val out = GbSaveFile(GbGame.RED_BLUE, editor.build())
        assertEquals(1, out.party.count)                  // Charizard alone
        assertEquals(6, out.party.mon(0)!!.species)
        assertEquals(1, out.boxes[1].mon(0)!!.species)    // Bulbasaur in box 2
        assertEquals(50, out.boxes[1].mon(0)!!.level)
    }

    @Test fun aMonMovesBetweenTwoBoxes() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.RED_BLUE, gbBytes(GbGame.RED_BLUE)))
        editor.move(MonRef.Pc(BoxSlot(0, 0)), MonRef.Pc(BoxSlot(4, 19)))
        val out = GbSaveFile(GbGame.RED_BLUE, editor.build())
        assertEquals(null, out.boxes[0].mon(0))
        // A game list keeps no gap: the mon stays visible in the box's first slot.
        assertEquals(150, out.boxes[4].mon(0)!!.species)
        assertEquals(1, out.boxes[4].count)
    }

    @Test fun releasingEmptiesTheSlot() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.RED_BLUE, gbBytes(GbGame.RED_BLUE)))
        editor.release(BoxSlot(0, 0))
        val out = GbSaveFile(GbGame.RED_BLUE, editor.build())
        assertEquals(null, out.boxes[0].mon(0))
        assertEquals(0, out.boxes[0].count)
    }

    @Test fun theOpenBoxsOwnCopyFollowsIt() {
        val bytes = gbBytes(GbGame.RED_BLUE)
        bytes[0x284C] = 0                                // box 1 is open
        val f0 = GbFormat(GbGame.RED_BLUE)
        System.arraycopy(bytes, f0.boxOffset(0), bytes, f0.currentBox, f0.boxBlockSize)  // and its own copy holds it
        var sum0 = 0
        for (i in f0.trainerName until f0.checksum) sum0 = (sum0 + (bytes[i].toInt() and 0xFF)) and 0xFF
        bytes[f0.checksum] = (sum0.inv() and 0xFF).toByte()
        val file = GbSaveFile(GbGame.RED_BLUE, bytes)
        val editor = GbSaveEditor(file)
        editor.setNickname(MonRef.Pc(BoxSlot(0, 0)), "MEWTWO")
        val out = editor.build()
        // The open box's copy at 0x30C0 holds the box, and so does its bank slot.
        val nick = GbText.decode(out, 0x30C0 + 1 + 21 + 20 * 33 + 20 * 11, 11)
        assertEquals("MEWTWO", nick)
    }

    @Test fun sortingABoxOrdersByLevel() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.GOLD_SILVER, gbBytes(GbGame.GOLD_SILVER)))
        editor.move(MonRef.Party(0), MonRef.Pc(BoxSlot(0, 5)))  // Chikorita L20 next to Lugia L60
        editor.sortBox(0, BoxSort.LEVEL) { it.level.toString() }
        val out = GbSaveFile(GbGame.GOLD_SILVER, editor.build())
        assertEquals(152, out.boxes[0].mon(0)!!.species)        // the level 20 one first
        assertEquals(249, out.boxes[0].mon(1)!!.species)
    }

    @Test fun statsRecalculateForTheParty() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.GOLD_SILVER, gbBytes(GbGame.GOLD_SILVER)))
        val at = MonRef.Party(1)                                  // Charizard L70
        val before = editor.monAt(at)!!.exp
        editor.setLevel(at, 100)
        val out = GbSaveFile(GbGame.GOLD_SILVER, editor.build())
        val mon = out.party.mon(1)!!
        assertEquals(100, mon.level)
        assertTrue(mon.exp > before)
        // Charizard at level 100, HP DV 10: ((78+10)*2 + 0)*100/100 + 100 + 10
        assertEquals(286, (GbSaveEditor(out).data as MonSave).partyMons[1].stats[0])
    }

    @Test fun shinyAndGenderReroll() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.CRYSTAL, gbBytes(GbGame.CRYSTAL)))
        val at = MonRef.Party(0)
        editor.reroll(at, shiny = true)
        assertTrue(editor.monAt(at)!!.isShiny)
        assertEquals(Gen3Gender.MALE, editor.monAt(at)!!.gender) // Chikorita's 1-in-8: Atk DV 10 reads male
        editor.reroll(at, shiny = false)
        assertEquals(false, editor.monAt(at)!!.isShiny)
        val out = GbSaveFile(GbGame.CRYSTAL, editor.build())
        assertEquals(false, out.party.mon(0)!!.isShiny)
    }

    @Test fun aSnapshotUndoesEverything() {
        val editor = GbSaveEditor(GbSaveFile(GbGame.RED_BLUE, gbBytes(GbGame.RED_BLUE)))
        val before = editor.monAt(MonRef.Party(0))!!.level
        val snap = editor.snapshot()
        editor.setLevel(MonRef.Party(0), 100)
        editor.restore(snap)
        assertEquals(before, editor.monAt(MonRef.Party(0))!!.level)
    }

    @Test fun theTablesThemselves() {
        assertEquals("BULBASAUR", GbData.speciesName1[1])
        assertEquals("MEW", GbData.speciesName1[151])
        assertEquals("CHIKORITA", GbData.speciesName2[152])
        assertEquals("CELEBI", GbData.speciesName2[251])
        assertEquals("POUND", GbData.moveName1[1])
        assertEquals("STRUGGLE", GbData.moveName1[165])
        assertEquals(35, GbData.movePp1[1])
        assertEquals("MASTER BALL", GbData.itemName2[1])
        assertTrue(4 in GbData.holdable2)                          // a Great Ball
        val g = GbGameData(GbFormat(GbGame.RED_BLUE))
        assertEquals(112, GbData.internalToDex1[1])               // Rhydon
        assertEquals(45, g.baseStats(1)[0])
        assertEquals(1059860L, g.expForLevel(1, 100))                // Bulbasaur's medium-slow curve
        assertEquals(1250000, GbGameData(GbFormat(GbGame.CRYSTAL)).expForLevel(150, 100)) // Mewtwo's slow one
    }
}
