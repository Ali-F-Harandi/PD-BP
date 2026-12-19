@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.WideCamera
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Metal.MTLSharedEventProtocol
import platform.Metal.MTLTextureProtocol
import platform.posix.memcpy

/**
 * Lock-minimized frame handoff from the dedicated emulator thread to the Metal presentation thread.
 *
 * CPU frames rotate across three slots (write / ready / present) so neither [memcpy] on the
 * emulator thread nor [MTLTextureProtocol.replaceRegion] on the render thread holds [lock].
 * External GPU textures (future ANGLE IOSurface 2x-8x DS frames) swap a texture handle under the
 * same short mutex with independent logical vs. texel dimensions and zero CPU copy.
 */
class IosFrameBuffer {
    /** Immutable copy of the latest staged top/EXPAND RGBA8888 CPU frame (for [DsShotBackdrop]). */
    class CpuFrameSnapshot(val pixels: ByteArray, val width: Int, val height: Int)

    private class Slot {
        var pixels = ByteArray(0)
        var logicalW = 0
        var logicalH = 0
        var texelW = 0
        var texelH = 0
        var window: WideCamera.Window? = null
        var externalTexture: MTLTextureProtocol? = null
        var externalWaitEvent: MTLSharedEventProtocol? = null
        var externalWaitValue: ULong = 0uL
        var externalRelease: (() -> Unit)? = null

        fun ensureCapacity(bytes: Int) {
            if (pixels.size < bytes) pixels = ByteArray(bytes)
        }

        fun takeRelease(): (() -> Unit)? {
            val r = externalRelease
            externalRelease = null
            return r
        }

        fun resetMetadata(): (() -> Unit)? {
            logicalW = 0
            logicalH = 0
            texelW = 0
            texelH = 0
            window = null
            externalTexture = null
            externalWaitEvent = null
            externalWaitValue = 0uL
            return takeRelease()
        }
    }

    private val lock = SynchronizedObject()
    private var writeSlot = Slot()
    private var readySlot = Slot()
    private var presentSlot = Slot()
    private var dirty = false
    private var hasReadyCpu = false
    private var hasPresentCpu = false
    private var generation = 0L
    private var fallbackWritePixels = ByteArray(0)
    private var fallbackReadyPixels = ByteArray(0)
    private var fallbackCpuW = 0
    private var fallbackCpuH = 0

    /** Emu thread: copies [texelW] x [texelH] RGBA pixels into the private write slot, then swaps into ready. */
    fun publishCpuFrame(
        src: COpaquePointer,
        logicalW: Int,
        logicalH: Int,
        texelW: Int = logicalW,
        texelH: Int = logicalH,
        window: WideCamera.Window? = null,
    ): Boolean {
        if (logicalW <= 0 || logicalH <= 0 || texelW <= 0 || texelH <= 0) return false
        val byteCount = texelW.toLong() * texelH.toLong() * 4L
        if (byteCount <= 0L || byteCount > Int.MAX_VALUE) return false
        val bytes = byteCount.toInt()
        val dst = writeSlot
        dst.ensureCapacity(bytes)
        dst.pixels.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, bytes.toULong())
        }
        return commitCpuSlot(dst, logicalW, logicalH, texelW, texelH, window)
    }

    /** Copies [texelW] x [texelH] RGBA pixels from a Kotlin [ByteArray] (primarily for deterministic tests). */
    fun publishCpuBytes(
        src: ByteArray,
        logicalW: Int,
        logicalH: Int,
        texelW: Int = logicalW,
        texelH: Int = logicalH,
        window: WideCamera.Window? = null,
    ): Boolean {
        if (logicalW <= 0 || logicalH <= 0 || texelW <= 0 || texelH <= 0) return false
        val byteCount = texelW.toLong() * texelH.toLong() * 4L
        if (byteCount <= 0L || byteCount > Int.MAX_VALUE || src.size < byteCount) return false
        val bytes = byteCount.toInt()
        val dst = writeSlot
        dst.ensureCapacity(bytes)
        src.copyInto(dst.pixels, destinationOffset = 0, startIndex = 0, endIndex = bytes)
        return commitCpuSlot(dst, logicalW, logicalH, texelW, texelH, window)
    }

    /** Emu thread: copies [texelW] x [texelH] packed RGBA8888 words (e.g. `PkApiCore.ndsWideDraw` output) into the write slot. */
    fun publishCpuInts(
        src: IntArray,
        logicalW: Int,
        logicalH: Int,
        texelW: Int = logicalW,
        texelH: Int = logicalH,
        window: WideCamera.Window? = null,
    ): Boolean {
        if (logicalW <= 0 || logicalH <= 0 || texelW <= 0 || texelH <= 0) return false
        val wordCount = texelW.toLong() * texelH.toLong()
        val byteCount = wordCount * 4L
        if (wordCount <= 0L || byteCount > Int.MAX_VALUE || src.size.toLong() < wordCount) return false
        val bytes = byteCount.toInt()
        val dst = writeSlot
        dst.ensureCapacity(bytes)
        src.usePinned { srcPinned ->
            dst.pixels.usePinned { dstPinned ->
                memcpy(dstPinned.addressOf(0), srcPinned.addressOf(0), bytes.toULong())
            }
        }
        return commitCpuSlot(dst, logicalW, logicalH, texelW, texelH, window)
    }

    private fun commitCpuSlot(
        dst: Slot,
        logicalW: Int,
        logicalH: Int,
        texelW: Int,
        texelH: Int,
        window: WideCamera.Window?,
    ): Boolean {
        dst.logicalW = logicalW
        dst.logicalH = logicalH
        dst.texelW = texelW
        dst.texelH = texelH
        dst.window = window
        dst.externalTexture = null
        dst.externalWaitEvent = null
        dst.externalWaitValue = 0uL
        val staleWriteRelease = dst.takeRelease()
        val staleReadyRelease = synchronized(lock) {
            val prev = readySlot
            val dropped = prev.takeRelease()
            readySlot = dst
            writeSlot = prev
            dirty = true
            hasReadyCpu = true
            generation++
            dropped
        }
        staleWriteRelease?.invoke()
        staleReadyRelease?.invoke()
        return true
    }

    /** Emu thread: publishes a GPU-produced texture (e.g. ANGLE IOSurface) with zero CPU copy. */
    fun publishExternalTexture(
        texture: MTLTextureProtocol,
        logicalW: Int,
        logicalH: Int,
        texelW: Int = texture.width.toInt(),
        texelH: Int = texture.height.toInt(),
        window: WideCamera.Window? = null,
        waitEvent: MTLSharedEventProtocol? = null,
        waitValue: ULong = 0uL,
        onRelease: (() -> Unit)? = null,
    ): Boolean {
        if (logicalW <= 0 || logicalH <= 0 || texelW <= 0 || texelH <= 0) return false
        if (texelW > texture.width.toInt() || texelH > texture.height.toInt()) return false
        val dst = writeSlot
        val staleWriteRelease = dst.takeRelease()
        dst.logicalW = logicalW
        dst.logicalH = logicalH
        dst.texelW = texelW
        dst.texelH = texelH
        dst.window = window
        dst.externalTexture = texture
        dst.externalWaitEvent = if (waitEvent != null && waitValue != 0uL) waitEvent else null
        dst.externalWaitValue = if (waitEvent != null && waitValue != 0uL) waitValue else 0uL
        dst.externalRelease = onRelease
        val staleReadyRelease = synchronized(lock) {
            val prev = readySlot
            val dropped = prev.takeRelease()
            readySlot = dst
            writeSlot = prev
            dirty = true
            hasReadyCpu = false
            generation++
            dropped
        }
        staleWriteRelease?.invoke()
        staleReadyRelease?.invoke()
        return true
    }

    /**
     * Emu thread: records a 1x CPU RGBA8888 copy alongside an external GPU texture (for [DsShotBackdrop],
     * the frozen picture behind menus and bug reports), every frame so a snapshot is never older than the
     * newest staged frame; the [memcpy] goes into a back buffer outside [lock], only the swap is locked.
     */
    fun recordCpuSnapshot(src: COpaquePointer, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val byteCount = width.toLong() * height.toLong() * 4L
        if (byteCount <= 0L || byteCount > Int.MAX_VALUE) return
        val bytes = byteCount.toInt()
        if (fallbackWritePixels.size < bytes) fallbackWritePixels = ByteArray(bytes)
        fallbackWritePixels.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, bytes.toULong())
        }
        synchronized(lock) {
            val prev = fallbackReadyPixels
            fallbackReadyPixels = fallbackWritePixels
            fallbackWritePixels = prev
            fallbackCpuW = width
            fallbackCpuH = height
        }
    }

    /**
     * Thread-safe copy of the most recently staged (or presented) CPU RGBA8888 frame.
     * Used by iOS [IosDsShots] for `DsShotBackdrop` without requiring Android's `PixelCopy`.
     */
    fun snapshotLatestCpuFrame(): CpuFrameSnapshot? {
        return synchronized(lock) {
            val slot = when {
                dirty && hasReadyCpu && readySlot.externalTexture == null -> readySlot
                hasPresentCpu && presentSlot.externalTexture == null -> presentSlot
                hasReadyCpu && readySlot.externalTexture == null -> readySlot
                else -> null
            }
            if (slot != null) {
                val w = slot.texelW
                val h = slot.texelH
                val byteCount = w.toLong() * h.toLong() * 4L
                if (w > 0 && h > 0 && byteCount > 0L && byteCount <= slot.pixels.size.toLong()) {
                    return@synchronized CpuFrameSnapshot(slot.pixels.copyOf(byteCount.toInt()), w, h)
                }
            }
            val fw = fallbackCpuW
            val fh = fallbackCpuH
            val fBytes = fw.toLong() * fh.toLong() * 4L
            if (fw > 0 && fh > 0 && fBytes > 0L && fBytes <= fallbackReadyPixels.size.toLong()) {
                return@synchronized CpuFrameSnapshot(fallbackReadyPixels.copyOf(fBytes.toInt()), fw, fh)
            }
            null
        }
    }

    /**
     * Presentation thread: consumes the newest staged frame (if any) and uploads or binds it into [renderer]
     * without holding [lock]. Returns true when a new frame was applied.
     */
    fun presentInto(renderer: GameRenderer): Boolean = consume { slot ->
        val external = slot.externalTexture
        if (external != null) {
            val release = slot.takeRelease()
            val ok = renderer.setExternalTexture(
                external, slot.logicalW, slot.logicalH, slot.texelW, slot.texelH, slot.window,
                waitEvent = slot.externalWaitEvent, waitValue = slot.externalWaitValue, onRelease = release,
            )
            if (!ok) release?.invoke()
            ok
        } else {
            val bytes = slot.texelW * slot.texelH * 4
            if (bytes <= 0 || slot.pixels.size < bytes) false
            else slot.pixels.usePinned { pinned ->
                renderer.uploadFrame(
                    pinned.addressOf(0), slot.logicalW, slot.logicalH, slot.texelW, slot.texelH, slot.window,
                )
            }
        }
    }

    /** Internal presentation hook so tests can verify CPU staging & metadata handoff even without a Metal device. */
    internal fun consumeCpu(
        onFrame: (pixels: ByteArray, logicalW: Int, logicalH: Int, texelW: Int, texelH: Int, window: WideCamera.Window?) -> Boolean,
    ): Boolean = consume { slot ->
        if (slot.externalTexture != null) false
        else onFrame(slot.pixels, slot.logicalW, slot.logicalH, slot.texelW, slot.texelH, slot.window)
    }

    private inline fun consume(block: (Slot) -> Boolean): Boolean {
        val slot = synchronized(lock) {
            if (!dirty) return false
            val next = readySlot
            val nextHasCpu = hasReadyCpu
            readySlot = presentSlot
            hasReadyCpu = hasPresentCpu
            presentSlot = next
            hasPresentCpu = nextHasCpu
            dirty = false
            next
        }
        return block(slot)
    }

    /** Drops any unpresented frame and CPU snapshot (emu thread before teardown, or after the emu thread has joined). */
    fun clearReady() {
        val (r1, r2) = synchronized(lock) {
            dirty = false
            hasReadyCpu = false
            fallbackCpuW = 0
            fallbackCpuH = 0
            fallbackReadyPixels = ByteArray(0)
            fallbackWritePixels = ByteArray(0)
            readySlot.resetMetadata() to writeSlot.resetMetadata()
        }
        r1?.invoke()
        r2?.invoke()
    }

    /** Releases the presentation slot's external texture reference (presentation thread on close). */
    fun clearPresented() {
        val r = synchronized(lock) {
            hasPresentCpu = false
            presentSlot.resetMetadata()
        }
        r?.invoke()
    }

    val publishedFrames: Long get() = synchronized(lock) { generation }
    val hasPendingFrame: Boolean get() = synchronized(lock) { dirty }
}
