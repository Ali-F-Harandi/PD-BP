package com.pokedaisy.app.companion.data

/**
 * A game's own look for the website's view of a save (cloud.pokedaisy.com's OVERVIEW and games list): the TRAINER CARD
 * front and back as the CARD tab draws them ([TrainerCardArt], [Gen2TrainerCard], [Gen1TrainerCard], from the player's
 * own ROM), each of the game's badges on its own (GBA cards) and the player's map head, packed into one picture with
 * where each part is ([Look.parts], `[x, y, w, h]` each, the badges eight of them in a row).
 *
 * The card carries the save's name, money and play time, so the picture is the account's own (only an account that sent
 * those very bytes reads it, functions/art.js' rule) and is made again when the card changes.
 */
object CardWebLook {
    /** Bumped when the picture is laid out differently. */
    const val VERSION = 1
    /** Space between parts, in pixels. */
    private const val GAP = 4
    /** A badge's square ([TrainerCardArt]: 2 x 2 tiles). */
    const val BADGE = 16
    /** The picture's size cap a side (functions/art.js' LOOK_MAX_SIDE). */
    const val MAX_SIDE = 1024

    /** [badgeStrip]: the game's badges alone, for friends (no name, no money: the same bytes for every player of the
     *  game, so a friend sees it only through their own copy): a sprite sheet's row, 1024 x 32, badge i in the middle of
     *  32 px cell i. Null for a card without badges of its own. */
    class Look(val image: RomArt.Image, val parts: Map<String, List<Int>>, val badges: Int, val stars: Int, val badgeStrip: RomArt.Image? = null)

    /** The badge strip's cells: a sprite sheet's (32 a row, 32 px). */
    const val STRIP_CELL = 32
    const val STRIP_COLS = 32

    /**
     * [card] drawn with [art] (null when they don't go together), with [head] (16 x 16 or so, the map's) after the badges.
     * Pure: the caller loads the art and the head.
     */
    fun build(card: TrainerCardInfo, art: CardArt, head: RomArt.Image? = null): Look? {
        if (art.style != card.style) return null
        val front: RomArt.Image
        var back: RomArt.Image? = null
        var badgeCells: List<RomArt.Image?> = emptyList()
        when (art) {
            is TrainerCardArt.Art -> {
                fun side(b: Boolean, c: TrainerCardInfo = card) = TrainerCardArt.render(art, c, b, colon = true, backdrop = false)
                val f = side(false)
                val bounds = TrainerCardArt.cardBounds(f)
                front = crop(f, bounds)
                back = side(true).let { crop(it, TrainerCardArt.cardBounds(it)) }
                // Each badge alone: the front with all eight against none, only the pixels that differ kept.
                val all = side(false, card.copy(badges = 0xFF))
                val none = side(false, card.copy(badges = 0))
                badgeCells = (0 until 8).map { i -> badgeOf(all, none, i) }
                if (badgeCells.all { it == null }) badgeCells = emptyList()
            }
            is Gen2TrainerCard.Art -> {
                front = Gen2TrainerCard.render(art, card, badgesPage = false)
                back = Gen2TrainerCard.render(art, card, badgesPage = true)
            }
            is Gen1TrainerCard.Art -> front = Gen1TrainerCard.render(art, card)
            else -> return null
        }
        val row1 = front.height.coerceAtLeast(back?.height ?: 0)
        val badgesW = if (badgeCells.isEmpty()) 0 else 8 * (BADGE + 2) - 2
        val row2 = if (badgeCells.isEmpty() && head == null) 0 else maxOf(if (badgeCells.isEmpty()) 0 else BADGE, head?.height ?: 0)
        val w = maxOf(front.width + (back?.let { GAP + it.width } ?: 0), badgesW + (head?.let { (if (badgesW > 0) GAP else 0) + it.width } ?: 0))
        val h = row1 + (if (row2 > 0) GAP + row2 else 0)
        if (w > MAX_SIDE || h > MAX_SIDE) return null
        val out = RomArt.Image(w, h)
        val parts = LinkedHashMap<String, List<Int>>()
        parts["front"] = paste(out, front, 0, 0)
        back?.let { parts["back"] = paste(out, it, front.width + GAP, 0) }
        val y2 = row1 + GAP
        if (badgeCells.isNotEmpty()) {
            val rects = ArrayList<Int>(32)
            badgeCells.forEachIndexed { i, b ->
                val x = i * (BADGE + 2)
                if (b != null) paste(out, b, x, y2)
                rects += listOf(x, y2, if (b == null) 0 else BADGE, if (b == null) 0 else BADGE)
            }
            parts["badges"] = rects
        }
        head?.let { parts["head"] = paste(out, it, if (badgesW > 0) badgesW + GAP else 0, y2) }
        val strip = if (badgeCells.isEmpty()) null else RomArt.Image(STRIP_COLS * STRIP_CELL, STRIP_CELL).also { s ->
            badgeCells.forEachIndexed { i, b -> if (b != null) paste(s, b, i * STRIP_CELL + (STRIP_CELL - BADGE) / 2, (STRIP_CELL - BADGE) / 2) }
        }
        return Look(out, parts, card.badges and 0xFF, card.stars, strip)
    }

    /** Badge [i]'s 16 x 16 ([TrainerCardArt]: tile (4 + 3i, badgeY)), the pixels [all] has and [none] hasn't; null when none differ. */
    private fun badgeOf(all: RomArt.Image, none: RomArt.Image, i: Int): RomArt.Image? {
        // The badge row: the first row of tiles where the two differ.
        val x0 = (4 + 3 * i) * 8
        var y0 = -1
        loop@ for (y in 0 until all.height) for (x in x0 until x0 + BADGE) {
            if (all.argb[y * all.width + x] != none.argb[y * all.width + x]) { y0 = y / 8 * 8; break@loop }
        }
        if (y0 < 0 || y0 + BADGE > all.height) return null
        val b = RomArt.Image(BADGE, BADGE)
        var any = false
        for (y in 0 until BADGE) for (x in 0 until BADGE) {
            val k = (y0 + y) * all.width + x0 + x
            if (all.argb[k] != none.argb[k]) { b.argb[y * BADGE + x] = all.argb[k]; any = true }
        }
        return if (any) b else null
    }

    private fun crop(img: RomArt.Image, r: IntArray): RomArt.Image {
        val (l, t, right, bottom) = r.toList()
        val out = RomArt.Image(right - l, bottom - t)
        for (y in 0 until out.height) img.argb.copyInto(out.argb, y * out.width, (t + y) * img.width + l, (t + y) * img.width + right)
        return out
    }

    private fun paste(out: RomArt.Image, img: RomArt.Image, x: Int, y: Int): List<Int> {
        for (row in 0 until img.height) img.argb.copyInto(out.argb, (y + row) * out.width + x, row * img.width, (row + 1) * img.width)
        return listOf(x, y, img.width, img.height)
    }
}
