package com.pokedaisy.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import android.opengl.GLES20
import android.opengl.GLUtils
import com.pokedaisy.app.companion.TextBoxes
import com.pokedaisy.app.companion.TextPair
import com.pokedaisy.app.companion.data.ScreenTextRun
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * GAME FONT: every other text on the picture ([ScreenTextRun]s, taken out of it before it was uploaded) in the player's font,
 * at the screen's own resolution. Each stretch is drawn once, as how much of every pixel is letter and how much shadow, into one
 * texture; its colours come with the quad, so a screen fading in or a menu's cursor moving on draws nothing again. GL thread only.
 */
internal class ScreenTextLayer {
    /** A stretch in the texture: [w] x [h] at [u], [v], its ink's left end [left] in, its letters' feet [feet] down. */
    private class Slot(val u: Int, val v: Int, val w: Int, val h: Int, val left: Int, val feet: Int, val ink: Int)
    private data class Key(val text: String, val capital: Int, val small: Int, val w: Int, val room: Int)

    private var program = 0
    private var aPos = 0
    private var aUv = 0
    private var aInk = 0
    private var aShade = 0
    private var uTex = 0
    private var tex = 0
    private val slots = HashMap<Key, Slot>()
    private var shelfX = 0
    private var shelfY = 0
    private var shelfH = 0
    private var font: Typeface? = null
    /** The texture's first corner is all letter: TEXT COLORS' boxes are drawn from it. */
    private var solid = false
    private val fades = TextBoxes()
    /** What the texture was drawn for, in its pixels a game pixel, and the last draw's. */
    private var rx = 0f
    private var ry = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var vertices: ByteBuffer = ByteBuffer.allocateDirect(0)

    /** A new GL context: nothing of the old one is left. */
    fun reset() {
        program = 0
        tex = 0
        clear()
    }

    private fun clear() {
        slots.clear()
        // The first corner is [solid]'s.
        shelfX = SOLID
        shelfY = 0
        shelfH = SOLID
        solid = false
    }

    /** Draws [runs], in [pair]'s colours or the game's, over a picture whose frame starts at ([originX], [originY]) with [sx] x [sy] view pixels to one of the game's. */
    fun draw(runs: List<ScreenTextRun>, typeface: Typeface, pair: TextPair?, shadows: Boolean, originX: Float, originY: Float, sx: Float, sy: Float, viewW: Int, viewH: Int) {
        if (runs.isEmpty() || sx <= 0f || sy <= 0f) return
        if (program == 0 && !build()) return
        // While ZOOM moves, the letters drawn already, scaled; drawn again for the size it stops at.
        val still = sx == lastX && sy == lastY
        lastX = sx
        lastY = sy
        val down = min(1f, MAX_SCALE / max(sx, sy))
        if (font !== typeface || rx == 0f || (still && (rx != sx * down || ry != sy * down))) {
            font = typeface
            rx = sx * down
            ry = sy * down
            clear()
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        // Full: from the start with this picture's alone.
        val placed = place(runs, typeface) ?: run { clear(); place(runs, typeface) } ?: return
        val strengths = if (pair == null) null else fades.strengths(runs)
        val boxes = if (strengths == null || pair?.box == null) emptyList() else TextBoxes.of(runs, strengths)
        if (boxes.isNotEmpty() && !solid) {
            val bmp = Bitmap.createBitmap(SOLID, SOLID, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp)
            bmp.recycle()
            solid = true
        }
        val quads = boxes.size + runs.size
        if (vertices.capacity() < quads * 6 * VERTEX) vertices = ByteBuffer.allocateDirect(quads * 6 * VERTEX).order(ByteOrder.nativeOrder())
        vertices.clear()
        val kx = sx / rx
        val ky = sy / ry
        fun vertex(x: Float, y: Float, u: Int, v: Int, ink: Int, shadow: Int) {
            vertices.putFloat(x / viewW * 2 - 1).putFloat(1 - y / viewH * 2)
            vertices.putFloat(u / SIZE.toFloat()).putFloat(v / SIZE.toFloat())
            color(ink)
            color(shadow)
        }
        for (b in boxes) {
            val c = see(pair!!.box!!, b.strength)
            val x0 = (originX + b.x * sx).roundToInt().toFloat()
            val x1 = (originX + b.right * sx).roundToInt().toFloat()
            val y0 = (originY + b.y * sy).roundToInt().toFloat()
            val y1 = (originY + b.bottom * sy).roundToInt().toFloat()
            val m = SOLID / 2
            vertex(x0, y0, m, m, c, 0); vertex(x1, y0, m, m, c, 0); vertex(x0, y1, m, m, c, 0)
            vertex(x1, y0, m, m, c, 0); vertex(x1, y1, m, m, c, 0); vertex(x0, y1, m, m, c, 0)
        }
        for ((i, run) in runs.withIndex()) {
            val s = placed[i]
            val ink = if (pair == null) run.ink else see(pair.letters, strengths!![i])
            val shadow = if (!shadows) 0 else if (pair == null) run.shadow else if (pair.box != null) 0 else see(pair.shadow, strengths!![i])
            // On whole pixels, so letters drawn at this size stay as sharp as they were drawn.
            val left = if (run.number) originX + (run.x + run.w) * sx - (s.left + s.ink) * kx else originX + run.x * sx - s.left * kx
            val x0 = left.roundToInt().toFloat()
            val y0 = (originY + (run.y + run.feet) * sy - s.feet * ky).roundToInt().toFloat()
            val x1 = x0 + s.w * kx
            val y1 = y0 + s.h * ky
            fun corner(x: Float, y: Float, u: Int, v: Int) = vertex(x, y, u, v, ink, shadow)
            corner(x0, y0, s.u, s.v); corner(x1, y0, s.u + s.w, s.v); corner(x0, y1, s.u, s.v + s.h)
            corner(x1, y0, s.u + s.w, s.v); corner(x1, y1, s.u + s.w, s.v + s.h); corner(x0, y1, s.u, s.v + s.h)
        }
        GLES20.glUseProgram(program)
        GLES20.glUniform1i(uTex, 0)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        fun attribute(at: Int, n: Int, type: Int, normalized: Boolean, offset: Int) {
            vertices.position(offset)
            GLES20.glEnableVertexAttribArray(at)
            GLES20.glVertexAttribPointer(at, n, type, normalized, VERTEX, vertices)
        }
        vertices.limit(quads * 6 * VERTEX)
        attribute(aPos, 2, GLES20.GL_FLOAT, false, 0)
        attribute(aUv, 2, GLES20.GL_FLOAT, false, 8)
        attribute(aInk, 4, GLES20.GL_UNSIGNED_BYTE, true, 16)
        attribute(aShade, 4, GLES20.GL_UNSIGNED_BYTE, true, 20)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, quads * 6)
        for (at in intArrayOf(aPos, aUv, aInk, aShade)) GLES20.glDisableVertexAttribArray(at)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    /** [argb] with [strength] of it there. */
    private fun see(argb: Int, strength: Float) = argb and 0xFFFFFF or ((strength * 255).roundToInt().coerceIn(0, 255) shl 24)

    private fun color(argb: Int) {
        vertices.put((argb shr 16).toByte()).put((argb shr 8).toByte()).put(argb.toByte()).put((argb ushr 24).toByte())
    }

    /** Where each of [runs] is in the texture, drawn there if it wasn't; null when they don't all fit. */
    private fun place(runs: List<ScreenTextRun>, typeface: Typeface): List<Slot>? = runs.map { run ->
        val key = Key(run.text, run.capital, run.small, run.w, if (run.number) 0 else min(run.right - run.x - run.w, SPARE))
        slots[key] ?: (raster(key, typeface) ?: return null).also { slots[key] = it }
    }

    private fun raster(key: Key, typeface: Typeface): Slot? {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        paint.typeface = typeface
        DialogueText.size(paint, key.capital, key.small, rx, ry)
        val bounds = Rect()
        fun measure() = paint.getTextBounds(key.text, 0, key.text.length, bounds)
        measure()
        // As wide as the game's, or a little over it where there's room: narrower first, then smaller.
        val room = (key.w + key.room) * rx
        var narrow = 1f
        for (pass in 1..4) {
            val over = bounds.width() / room
            if (over <= 1f) break
            val squeeze = min(over * 1.002f, narrow / NARROWEST).coerceAtLeast(1f)
            narrow /= squeeze
            paint.textScaleX /= squeeze
            paint.textSize /= max(1f, over * 1.002f / squeeze)
            measure()
        }
        val left = PAD - bounds.left
        val feet = PAD - bounds.top
        val w = min(PAD + bounds.width() + ceil(rx).toInt() + PAD, SIZE)
        val h = min(PAD + bounds.height() + ceil(ry).toInt() + PAD, SIZE)
        if (shelfX + w > SIZE) { shelfY += shelfH; shelfX = 0; shelfH = 0 }
        if (shelfY + h > SIZE) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        fun put(dx: Float, dy: Float) = canvas.drawText(key.text, left + dx, feet + dy, paint)
        // The shadow in green, as DialogueText sweeps it; the letters in red over it.
        paint.color = Color.GREEN
        DialogueText.shadow(rx, ry, ::put)
        paint.color = Color.RED
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        put(0f, 0f)
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, shelfX, shelfY, bmp)
        bmp.recycle()
        return Slot(shelfX, shelfY, w, h, PAD, feet, bounds.width()).also {
            shelfX += w
            shelfH = max(shelfH, h)
        }
    }

    private fun build(): Boolean {
        fun shader(type: Int, source: String) = GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, source)
            GLES20.glCompileShader(it)
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, VERT))
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, FRAG))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            android.util.Log.e("pokedaisy", "GAME FONT's shader: " + GLES20.glGetProgramInfoLog(p))
            return false
        }
        program = p
        aPos = GLES20.glGetAttribLocation(p, "aPos")
        aUv = GLES20.glGetAttribLocation(p, "aUv")
        aInk = GLES20.glGetAttribLocation(p, "aInk")
        aShade = GLES20.glGetAttribLocation(p, "aShade")
        uTex = GLES20.glGetUniformLocation(p, "uTex")
        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        tex = id[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        for (wrap in listOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, wrap, GLES20.GL_CLAMP_TO_EDGE)
        for (f in listOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, f, GLES20.GL_LINEAR)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, SIZE, SIZE, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        return true
    }

    private companion object {
        const val SIZE = 2048
        /** The whole width of the game's picture fits the texture. */
        const val MAX_SCALE = 8f
        const val VERTEX = 24
        const val PAD = 2
        const val SOLID = 8
        /** Past the game's own width, in its pixels, where nothing stands. */
        const val SPARE = 2
        /** How narrow before smaller: a list's lines look better all of one height than of one width. */
        const val NARROWEST = 0.76f
        const val VERT = "attribute vec2 aPos; attribute vec2 aUv; attribute vec4 aInk; attribute vec4 aShade;" +
            "varying vec2 vUv; varying vec4 vInk; varying vec4 vShade;" +
            "void main() { gl_Position = vec4(aPos, 0.0, 1.0); vUv = aUv; vInk = aInk; vShade = aShade; }"
        const val FRAG = "precision mediump float; uniform sampler2D uTex; varying highp vec2 vUv; varying vec4 vInk; varying vec4 vShade;" +
            "void main() { vec4 t = texture2D(uTex, vUv); float r = t.r * vInk.a; float s = t.g * vShade.a * (1.0 - t.r);" +
            "gl_FragColor = vec4(vInk.rgb * r + vShade.rgb * s, r + s); }"
    }
}
