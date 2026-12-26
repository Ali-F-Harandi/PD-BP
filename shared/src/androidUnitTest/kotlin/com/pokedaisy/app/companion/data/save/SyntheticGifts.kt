package com.pokedaisy.app.companion.data.save

/** Made-up Wonder Cards (never a real event's) and DS saves that can take one: the tests' and ui-preview's. */
object SyntheticGifts {
    /** A Gen 4 card: [kind]'s [body] from +4, its [title], [number], the [games] it's for (a bit per GAME_VERSION, 0: all). */
    fun card4(
        kind: Int, body: ByteArray, title: String, number: Int, games: Long = 0, once: Boolean = false, hasCard: Boolean = true,
        givesGift: Boolean = true, passedOn: Int = 0,
    ): ByteArray {
        val b = ByteArray(0x358)
        SyntheticSave.le16(b, 0, kind)
        body.copyInto(b, 4)
        for (i in 0 until 36) SyntheticSave.le16(b, 0x104 + i * 2, 0xFFFF)
        com.pokedaisy.app.companion.data.Gen4Text.encode(title)!!.forEachIndexed { i, c -> SyntheticSave.le16(b, 0x104 + i * 2, c) }
        SyntheticSave.le32(b, 0x14C, games)
        SyntheticSave.le16(b, 0x150, number)
        b[0x152] = ((if (once) 1 else 0) or (if (hasCard) 4 else 0) or (if (givesGift) 8 else 0)).toByte()
        for (i in 0 until 250) SyntheticSave.le16(b, 0x154 + i * 2, 0xFFFF)
        b[0x348] = passedOn.toByte()
        return b
    }

    fun word(v: Int) = ByteArray(4).also { SyntheticSave.le32(it, 0, v.toLong()) }
    fun itemCard4(item: Int, title: String, number: Int, games: Long = 0, once: Boolean = false) = card4(3, word(item), title, number, games, once)
    /** The Pokémon keeps the trainer on it when [ownTrainer]; the game writes the player's otherwise. */
    fun monCard4(mon: ByteArray, title: String, number: Int, ownTrainer: Boolean = false, egg: Boolean = false) =
        card4(if (egg) 2 else 1, word(if (ownTrainer) 1 else 0) + mon, title, number)
    /** The first 0x104 bytes: the gift without its card. */
    fun bare(card: ByteArray) = card.copyOf(0x104)

    private fun card5(kind: Int, title: String, number: Int): ByteArray {
        val b = ByteArray(0xCC)
        title.forEachIndexed { i, c -> SyntheticSave.le16(b, 0x60 + i * 2, c.code) }
        SyntheticSave.le16(b, 0x60 + title.length * 2, 0xFFFF)
        SyntheticSave.le16(b, 0xB0, number)
        b[0xB3] = kind.toByte()
        return b
    }
    fun itemCard5(item: Int, title: String, number: Int) = card5(2, title, number).also { SyntheticSave.le16(it, 0, item) }
    fun monCard5(species: Int, move: Int, title: String, number: Int, form: Int = 0, egg: Boolean = false) = card5(1, title, number).also {
        SyntheticSave.le16(it, 0x12, move)
        SyntheticSave.le16(it, 0x1A, species)
        it[0x1C] = form.toByte()
        it[0x5B] = 5
        if (egg) it[0x5C] = 1
        it[0x34] = 0xFF.toByte(); it[0x35] = 2
        for (i in 0 until 11) SyntheticSave.le16(it, 0x1E + i * 2, 0xFFFF)
    }

    /** [save] with an empty Mystery Gift block as the game starts it (its CRC), and the Pokédex when [dex]. */
    fun ready4(save: ByteArray, dex: Boolean = true): ByteArray {
        val f = (Gen4SaveFile.parse(save) as Gen4SaveFile.Parsed.Ok).save
        val g = f.general.copyOf()
        val l = f.layout
        if (l.giftsCrc > 0) SyntheticSave.le16(g, l.gifts + l.giftsCrc, SyntheticGen4.crc(g, l.gifts, l.giftsCrc))
        // Pokedex.pokedexObtained, as numbers of its own: seen in each game's menu (the POKéDEX line and MYSTERY GIFT).
        g[when (l) { Gen4Layout.HGSS -> 0x12B8 + 0x336; Gen4Layout.PLATINUM -> 0x1328 + 0x31A; else -> 0x12DC + 0x138 }] = if (dex) 1 else 0
        return f.withBlocks(g, f.pc)
    }

    /** [save] (a made-up Black) with its card block's CRCs written, as the game leaves an empty one with [seed]. */
    fun ready5(save: ByteArray, seed: Long = 0x1234_5678L): ByteArray {
        val out = save.copyOf()
        val at = Gen5Layout.GIFTS
        SyntheticSave.le32(out, at + 0xA90, seed)
        SyntheticGen4.crypt(ByteArray(0xA90), seed).copyInto(out, at)
        val c = SyntheticGen4.crc(out, at, Gen5Layout.GIFTS_LEN)
        val l = Gen5Layout.BW
        SyntheticSave.le16(out, at + Gen5Layout.GIFTS_LEN + 2, c)
        SyntheticSave.le16(out, l.checksums + 2 * 34, c)
        SyntheticSave.le16(out, l.checksumsCrc, SyntheticGen4.crc(out, l.checksums, l.checksumsLen))
        out.copyInto(out, l.size, 0, l.size)
        return out
    }
}
