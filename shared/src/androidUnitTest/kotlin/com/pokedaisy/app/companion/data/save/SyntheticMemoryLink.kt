package com.pokedaisy.app.companion.data.save

/** A made-up Black save with a story behind it, and a Black 2 one to link it to ([SaveMemoryLink]). */
object SyntheticMemoryLink {
    val TITLES = List(SaveMemoryLink.COUNT) { "MEMORY ${it + 1}" }
    val game: Gen5GameData get() = SyntheticGen5.demoGame(layout = Gen5Layout.B2W2, memories = TITLES)

    /** Black 2's: [keys] in its Key System, [propCase] once the player has it. */
    fun black2(propCase: Boolean = false): Gen5SaveEditor {
        val b = SyntheticGen5.save(l = Gen5Layout.B2W2)
        for (i in 0 until 0x38) b[0x25828 + i] = (i * 5 + 1).toByte()
        if (propCase) b[0x1F700 + 0x2A0] = 1
        return Gen5SaveEditor((Gen5SaveFile.parse(b) as Gen5SaveFile.Parsed.Ok).save, game)
    }

    /** [badges] and the ending ([won]); [props] first props of the Musical, 0 = never been. */
    fun black(name: String = "Hilbert", won: Boolean = true, badges: Int = 0xFF, props: Int = 12, damaged: Boolean = false): Gen5SaveFile {
        val b = SyntheticGen5.save()
        val l = Gen5Layout.BW
        SyntheticSave.le32(b, Gen5Layout.TRAINER + 0x14, 0x1234_5678L)
        for (i in 0 until 8) SyntheticSave.le16(b, Gen5Layout.TRAINER + 4 + i * 2, name.getOrNull(i)?.code ?: 0xFFFF)
        b[Gen5Layout.TRAINER + 0x1F] = 21
        fun flag(i: Int) { val o = 0x20100 + 0x27C + i / 8; b[o] = (b[o].toInt() or (1 shl (i % 8))).toByte() }
        if (won) flag(2400)
        // Two of the five met.
        flag(682); flag(684)
        SyntheticSave.le16(b, 0x20100 + 0x30 * 2, 3)
        b[l.money + 4] = badges.toByte()
        for (i in 0 until props) { val o = 0x1F700 + 0x258 + i / 8; b[o] = (b[o].toInt() or (1 shl (i % 8))).toByte() }
        if (props > 0) { SyntheticSave.le16(b, 0x1F700 + 0x252, 1); SyntheticSave.le16(b, 0x1F700 + 0x256, 7) }
        if (won) for (i in 0 until 0x168) b[0x23B00 + i] = (i * 3 + name.length).toByte()
        for ((off, len, i) in listOf(Triple(0x19400, 0x68, 27), Triple(0x1F700, 0x2A4, 42), Triple(0x20100, 0x3EC, 45), Triple(l.money, 0xEC, 52), Triple(0x23B00, 0x16C, 66))) {
            val crc = Gen4SaveFile.crc16(b, off, len)
            SyntheticSave.le16(b, off + len + 2, crc); SyntheticSave.le16(b, l.checksums + i * 2, crc)
        }
        if (damaged) b[0x20100] = 1
        SyntheticSave.le16(b, l.checksumsCrc, Gen4SaveFile.crc16(b, l.checksums, l.checksumsLen))
        return (Gen5SaveFile.parse(b) as Gen5SaveFile.Parsed.Ok).save
    }
}
