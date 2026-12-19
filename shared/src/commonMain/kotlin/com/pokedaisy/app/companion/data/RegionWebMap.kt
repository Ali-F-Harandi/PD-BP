package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.Gen3WebSheet
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * A game's region map for the website (CLOUD SYNC, cloud.pokedaisy.com's MAP tab): the MAP tab's own pictures, rebuilt
 * from the player's ROM ([RomArt], [RomRegionMap]: the art cache's `regionmap/<name>.png`), one under the other in one
 * PNG, and every place on them with its tiles ([RegionMapModel.tilesOf]) and, where the game has one, its own point
 * ([RegionMapModel.points]). JSON with the PNG inside (base64), so one checked upload carries it all; the website's
 * `src/lib/cloud/map.js` reads it (keep the two in step: [VERSION]).
 *
 * Game data only, the same for every save of the ROM: where the player stands is [Where], sent beside the sheet's name.
 * The cloud keeps one copy per sheet, readable only by accounts that sent it (the cloud repo's functions/art.js).
 */
object RegionWebMap {
    /** Bumped when the sheet changes shape: devices send theirs again. */
    const val VERSION = 1
    /** The picture's size caps (functions/art.js' MAP_MAX_SIDE). */
    const val MAX_SIDE = 2048
    /** Places at most. */
    private const val MAX_PLACES = 1024
    /** Space between two maps in the picture. */
    private const val GAP = 8

    class Sheet(val json: String, val png: ByteArray)

    /** Where the save stands on the map: the picture ([region]), the tile, the section. */
    data class Where(val region: Int, val tile: Pair<Int, Int>?, val section: Int) {
        fun toMap(): Map<String, Any?> = mapOf("region" to region, "tile" to tile?.let { listOf(it.first, it.second) }, "section" to section)
    }

    /**
     * [model]'s maps as a sheet, each picture from [image] (by its art name), or null when a picture isn't there yet (a
     * scan still running) or it all doesn't fit.
     */
    @OptIn(ExperimentalEncodingApi::class)
    fun build(model: RegionMapModel, image: (String) -> RomArt.Image?): Sheet? {
        if (model.images.isEmpty()) return null
        val pics = model.images.map { image(it) ?: return null }
        val w = pics.maxOf { it.width }
        val h = pics.sumOf { it.height } + GAP * (pics.size - 1)
        if (w > MAX_SIDE || h > MAX_SIDE) return null
        val out = RomArt.Image(w, h)
        val tops = ArrayList<Int>()
        var y = 0
        for (p in pics) {
            tops += y
            for (row in 0 until p.height) p.argb.copyInto(out.argb, (y + row) * w, row * p.width, (row + 1) * p.width)
            y += p.height + GAP
        }
        val png = out.png()
        val o = Gen3WebSheet.Json()
        o.obj {
            field("v", VERSION)
            field("tile", model.tile); field("ox", model.originX); field("oy", model.originY)
            key("regions"); arr { pics.forEachIndexed { i, p -> arr { value(tops[i]); value(p.width); value(p.height) } } }
            key("places"); arr {
                for ((id, s) in model.sections.entries.sortedBy { it.key }.take(MAX_PLACES)) {
                    if (s.region !in pics.indices) continue
                    val tiles = model.tilesOf(id)
                    val point = model.points[id]
                    if (tiles.isEmpty() && point == null) continue
                    obj {
                        field("id", id); field("name", s.name.take(60)); field("r", s.region)
                        key("t"); arr { tiles.take(32).forEach { t -> arr { value(t.x); value(t.y); value(t.w); value(t.h) } } }
                        point?.let { key("p"); arr { value(it.first); value(it.second) } }
                    }
                }
            }
            field("png", Base64.encode(png))
        }
        return Sheet(o.toString(), png)
    }

    /** Where [snap]'s player is on [model] (the MAP tab's own rule), or null off every map. */
    fun where(model: RegionMapModel, snap: SnapshotView): Where? {
        val region = model.sections[snap.regionMapSectionId]?.region?.takeIf { it in model.images.indices } ?: return null
        val tile = snap.regionMapTile
            ?: PlayerMapTile.of(model, snap.regionMapSectionId, snap.x, snap.y, snap.mapWidth, snap.mapHeight, snap.mapType)
        return Where(region, tile, snap.regionMapSectionId)
    }
}
