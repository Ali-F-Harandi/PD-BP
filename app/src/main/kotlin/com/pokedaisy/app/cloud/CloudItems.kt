package com.pokedaisy.app.cloud

import android.util.Log
import com.pokedaisy.app.companion.data.DecompIconSource
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeItemNames
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The running game's item icons for the website (cloud.pokedaisy.com: the BAG, the GUIDE's items): one sheet in the
 * sprite sheets' shape ([SpriteSheet]: 32 cells a row, 32 px each, item n in cell n, its 24 px icon in the cell's middle),
 * built from the player's own ROM while the game runs (only then does [DecompIconSource] read it), once a session. It goes
 * up as a sprite sheet (the server's `art` kind: one copy, readable only by accounts that sent it) and
 * users/{uid}/gameItems/{gameKey} names it. GBA games with an item icon table; never fails a sync.
 */
object CloudItems {
    private const val TAG = "pokedaisy/cloud"
    private const val WAIT_MS = 5_000L

    class Built(val png: ByteArray, val sha256: String, val count: Int)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pokedaisy-cloud-items").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val busy = AtomicBoolean(false)
    @Volatile private var lastLook = 0L
    @Volatile private var built: Built? = null
    @Volatile private var tried = false
    @Volatile private var generation = 0
    private val sentSheets = ConcurrentHashMap.newKeySet<String>()
    private val sentGame = ConcurrentHashMap<String, String>()

    fun reset() { generation++; built = null; tried = false; lastLook = 0L }

    fun current(): Built? = built

    /** Emulator thread, each sample: once the game is read, the sheet is drawn on the items' own thread (once). */
    fun observe(snap: SnapshotView) {
        if (tried || !snap.connected || snap.game == null) return
        val now = System.currentTimeMillis()
        if (now - lastLook < WAIT_MS) return
        lastLook = now
        if (!busy.compareAndSet(false, true)) return
        val gen = generation
        worker.execute {
            try {
                if (!DecompIconSource.tables.itemPresent) return@execute
                val ids = activeItemNames.keys.filter { it in 1 until SpriteSheet.COLS * SpriteSheet.MAX_ROWS }
                if (ids.isEmpty()) return@execute
                tried = true
                val next = build(ids.max() + 1, ids.toSet()) { DecompIconSource.getItem(it) }
                if (gen == generation) built = next
            } catch (x: Throwable) {
                Log.w(TAG, "item sheet: ${x.javaClass.simpleName} ${x.message}")
            } finally {
                busy.set(false)
            }
        }
    }

    /** Cells 0 until [count], each of [ids] from [icon] in its cell's middle; null when too few icons came out. */
    fun build(count: Int, ids: Set<Int>, icon: (Int) -> RomArt.Image?): Built? {
        val cell = SpriteSheet.CELL
        val cols = SpriteSheet.COLS
        val rows = (count + cols - 1) / cols
        val img = RomArt.Image(cols * cell, rows * cell)
        var drawn = 0
        for (i in ids) {
            if (i !in 0 until count) continue
            val ic = runCatching { icon(i) }.getOrNull() ?: continue
            if (ic.width > cell || ic.height > cell) continue
            val x0 = (i % cols) * cell + (cell - ic.width) / 2
            val y0 = (i / cols) * cell + (cell - ic.height) / 2
            for (y in 0 until ic.height) System.arraycopy(ic.argb, y * ic.width, img.argb, (y0 + y) * img.width + x0, ic.width)
            drawn++
        }
        if (drawn < 10) return null
        val png = img.png()
        return Built(png, SpriteSheet.sha256(png), count)
    }

    /** Sync thread ([Cloud.afterPlay]): [b] for [gameKey], each part only when it changed. Throws on a refusal. */
    fun send(api: CloudApi, gameKey: String, b: Built) {
        if (sentGame[gameKey] == b.sha256) return
        if (b.sha256 !in sentSheets && !api.hasArt(b.sha256)) api.uploadArt(b.sha256, b.png)
        sentSheets += b.sha256
        api.setGameItems(gameKey, b.sha256, b.count)
        sentGame[gameKey] = b.sha256
    }
}
