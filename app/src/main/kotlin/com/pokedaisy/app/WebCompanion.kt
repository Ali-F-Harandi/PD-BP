package com.pokedaisy.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import com.pokedaisy.app.companion.WebCompanionControl

/**
 * WEB COMPANION on Android: the companion in a browser on the same Wi-Fi ([WebCompanionServer]), off until it's turned
 * on and off again with the game ([close]). The page has a companion of its own, on a display only this app can see: it
 * shows whatever tab the browser picked, whether or not the companion is open on the handheld. It's drawn only while a
 * page is asking for it.
 */
class WebCompanion(
    private val activity: Activity,
    private val controls: Controls,
    /** The companion for the page, in its display's context. */
    private val content: (Context) -> View,
) {
    /** The game's side, on the UI thread. */
    interface Controls {
        /** libretro's button order ([WebCompanionServer.Host.buttons]). */
        fun buttons(bits: Int)
        fun fastForward(on: Boolean)
        fun quickMenu()
        fun zoom()
        val dsGame: Boolean
        val fastForwarding: Boolean
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("pokedaisy-web-frames").apply { start() }
    private val frames = Handler(worker.looper)
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var screen: DualScreenPresentation? = null
    private var touchDownAt = 0L
    private var touchX = 0f
    private var touchY = 0f
    private var closed = false
    @Volatile private var picture: ByteArray? = null
    @Volatile private var encodedAt = 0L

    private val server = WebCompanionServer(activity.assets.open("web/companion.html").use { it.readBytes() }, object : WebCompanionServer.Host {
        override fun frame() = picture
        override fun touch(x: Float, y: Float, down: Boolean) { main.post { onTouch(x, y, down) } }
        override fun buttons(bits: Int) { main.post { onButtons(bits) } }
        override fun fastForward(on: Boolean) { main.post { controls.fastForward(on) } }
        override fun quickMenu() { main.post { controls.quickMenu() } }
        override fun zoom() { main.post { controls.zoom() } }
        override val dsGame get() = controls.dsGame
        override val fastForwarding get() = controls.fastForwarding
    })

    /** Once a second while on: draws while a page looks, lets go of what a closed one held. */
    private val tick = object : Runnable {
        override fun run() {
            server.expire()
            if (server.watched()) show() else hide()
            main.postDelayed(this, 1000)
        }
    }

    /** Turns it on: [address] says where; [done] hears, on the UI thread, whether there was a local network to listen on. */
    fun open(done: (Boolean) -> Unit) {
        frames.post {
            val at = lanAddress(activity)
            val ok = at != null && runCatching { server.start(at) }
                .onFailure { Log.w("pokedaisy", "web companion: couldn't listen", it) }.isSuccess
            main.post {
                if (closed) return@post
                WebCompanionControl.address = if (ok) "http://${at!!.hostAddress}:${server.port}/${server.code}/" else null
                if (ok) main.post(tick)
                done(ok)
            }
        }
    }

    /** The game left the front ([on]) or came back. */
    fun pause(on: Boolean) {
        server.paused = on
        if (on) hide()
    }

    fun close() {
        if (closed) return
        closed = true
        WebCompanionControl.address = null
        main.removeCallbacks(tick)
        main.removeCallbacks(pressed)
        hide()
        controls.buttons(0)
        server.release()
        frames.post { server.stop(); worker.quitSafely() }
    }

    private fun show() {
        if (display != null || activity.isDestroyed) return
        runCatching {
            val images = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 2)
            images.setOnImageAvailableListener({ encode(it) }, frames)
            reader = images
            // Private and no presentation display: Screens.second never takes it for the handheld's other screen.
            val d = activity.getSystemService(DisplayManager::class.java)
                .createVirtualDisplay(NAME, WIDTH, HEIGHT, DENSITY, images.surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
            display = d
            screen = DualScreenPresentation(activity, d.display, content).also { it.show() }
        }.onFailure { Log.w("pokedaisy", "web companion: no picture", it); hide() }
    }

    private fun hide() {
        screen?.let { runCatching { it.dismiss() }; it.releaseContent() }
        screen = null
        touchDownAt = 0L
        display?.release()
        display = null
        reader?.let { r -> frames.post { r.close() } }
        reader = null
        picture = null
    }

    /** The newest picture as a JPEG, at most [FPS] a second; the last one of a burst is always kept. */
    private fun encode(from: ImageReader) {
        val wait = encodedAt + 1000 / FPS - SystemClock.uptimeMillis()
        if (wait > 0) { frames.removeCallbacksAndMessages(from); frames.postAtTime({ encode(from) }, from, SystemClock.uptimeMillis() + wait); return }
        runCatching {
            val image = from.acquireLatestImage() ?: return
            val bitmap = image.use {
                val plane = it.planes[0]
                Bitmap.createBitmap(plane.rowStride / plane.pixelStride, HEIGHT, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(plane.buffer) }
            }
            encodedAt = SystemClock.uptimeMillis()
            val cut = if (bitmap.width == WIDTH) bitmap else Bitmap.createBitmap(bitmap, 0, 0, WIDTH, HEIGHT)
            picture = ByteArrayOutputStream(128 * 1024).also { cut.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        }
    }

    // A click's press and release can come within one of the game's frames, which reads its buttons once a frame: each
    // press lasts a few.
    private var held = 0
    private var pressing = 0
    private val pressed = Runnable { pressing = 0; controls.buttons(held) }

    private fun onButtons(bits: Int) {
        val new = bits and held.inv()
        held = bits
        if (new != 0) {
            pressing = pressing or new
            main.removeCallbacks(pressed)
            main.postDelayed(pressed, PRESS_MS)
        }
        controls.buttons(held or pressing)
    }

    private fun onTouch(x: Float, y: Float, down: Boolean) {
        when {
            down && touchDownAt == 0L -> { touchDownAt = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, x, y) }
            down -> send(MotionEvent.ACTION_MOVE, x, y)
            touchDownAt == 0L -> return
            else -> {
                // A quick drag has no step between its ends: let go there with none, it was a tap on where it began.
                if (x != touchX || y != touchY) send(MotionEvent.ACTION_MOVE, x, y)
                send(MotionEvent.ACTION_UP, x, y)
                touchDownAt = 0L
            }
        }
        touchX = x
        touchY = y
    }

    private fun send(action: Int, x: Float, y: Float) {
        val view = screen?.window?.decorView ?: return
        val e = MotionEvent.obtain(touchDownAt, SystemClock.uptimeMillis(), action, x * (WIDTH - 1), y * (HEIGHT - 1), 0)
            .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        // Straight to its own view: nothing here can touch the game's screen or another app.
        view.dispatchTouchEvent(e)
        e.recycle()
    }

    companion object {
        const val NAME = "pokedaisy-web"
        private const val WIDTH = 1024
        private const val HEIGHT = 768
        private const val DENSITY = 240
        private const val FPS = 15
        private const val PRESS_MS = 70L

        /** This device on the Wi-Fi or a cable: never its mobile data or a VPN. Not on the UI thread. */
        private fun lanAddress(context: Context): InetAddress? {
            val net = context.getSystemService(ConnectivityManager::class.java) ?: return null
            @Suppress("DEPRECATION")
            return net.allNetworks.filter { n ->
                net.getNetworkCapabilities(n)?.let {
                    (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
                        !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                } == true
            }.flatMap { net.getLinkProperties(it)?.linkAddresses.orEmpty() }.map { it.address }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }
    }
}

/** A page's buttons ([WebCompanionServer.Host.buttons]'s order) as the cores' ([com.pokedaisy.app.companion.data.CoreKey]). */
internal fun webCoreKeys(bits: Int): Int = WEB_KEYS.foldIndexed(0) { i, keys, key -> if (bits and (1 shl i) != 0) keys or key else keys }

private val WEB_KEYS = with(com.pokedaisy.app.companion.data.CoreKey) { listOf(B, Y, SELECT, START, UP, DOWN, LEFT, RIGHT, A, X, L, R) }
