package com.pokedaisy.app

import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * WEB COMPANION's server: the companion in a browser on the local network, by linux/web.c's rules (the page is that file's,
 * scripts/gen_web_page.py):
 * - every path starts with a code made anew at each start; anything else is a 404 that says nothing;
 * - the request names the server by an IPv4 address or localhost (a name could be another site's, DNS rebinding);
 * - what drives the game is a POST, nothing else is.
 * And one more: it listens on the local network's address alone and answers only a local device, so a phone's mobile
 * data never reaches it. All a request can do is what [Host] has: a picture, a tap on the companion, the game's
 * buttons and the three keys beside them. Nothing it sends is written anywhere.
 */
class WebCompanionServer(private val page: ByteArray, private val host: Host, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** Called on the server's own threads. */
    interface Host {
        /** The companion's picture (JPEG), null before the first. */
        fun frame(): ByteArray?
        /** A finger on the companion, 0..1 across and down; [down] false = let go. */
        fun touch(x: Float, y: Float, down: Boolean)
        /** The buttons held, in libretro's order: B, Y, SELECT, START, UP, DOWN, LEFT, RIGHT, A, X, L, R. */
        fun buttons(bits: Int)
        fun fastForward(on: Boolean)
        fun quickMenu()
        fun zoom()
        val dsGame: Boolean
        val fastForwarding: Boolean
    }

    private var listener: ServerSocket? = null
    private var pool: ThreadPoolExecutor? = null
    /** The code in the address, "" while off. */
    @Volatile var code = ""
        private set
    /** The game isn't in front (another app, the screen off): the page waits and nothing it sends does anything. */
    @Volatile var paused = false
        set(on) { field = on; if (on) release() }
    @Volatile private var seenAt = Long.MIN_VALUE / 2

    // What the page holds, to let go of when it goes away ([expire]).
    private val lock = Any()
    private var touching = false
    private var x = 0.5f
    private var y = 0.5f
    private var touchedAt = 0L
    private var held = 0
    private var heldAt = 0L
    private var fast = false

    val port: Int get() = listener?.localPort ?: 0

    /** A page asked for something a moment ago: the companion is worth drawing. */
    fun watched(): Boolean = code.isNotEmpty() && now() - seenAt < WATCHED_MS

    /** Listens on [address], on [port] (any free one if it's taken). Not on the UI thread. Throws when it can't. */
    @Synchronized
    fun start(address: InetAddress, port: Int = PORT) {
        stop()
        val socket = runCatching { open(address, port) }.getOrElse { open(address, 0) }
        code = newCode()
        listener = socket
        // A few at once and a short queue: a browser asks for one picture at a time.
        val workers = ThreadPoolExecutor(4, 4, 5, TimeUnit.SECONDS, ArrayBlockingQueue(16)).apply { allowCoreThreadTimeOut(true) }
        pool = workers
        Thread({
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                runCatching { workers.execute { client.use { runCatching { serve(it) } } } }.onFailure { runCatching { client.close() } }
            }
        }, "pokedaisy-web").apply { isDaemon = true }.start()
    }

    private fun open(address: InetAddress, port: Int) = ServerSocket().apply {
        reuseAddress = true
        runCatching { bind(InetSocketAddress(address, port), 16) }.onFailure { close(); throw it }
    }

    @Synchronized
    fun stop() {
        code = ""
        runCatching { listener?.close() }
        listener = null
        pool?.shutdownNow()
        pool = null
        release()
    }

    /** Lets go of everything the page holds. */
    fun release() {
        synchronized(lock) {
            if (touching) { touching = false; host.touch(x, y, false) }
            if (held != 0) { held = 0; host.buttons(0) }
            if (fast) { fast = false; host.fastForward(false) }
        }
    }

    /** A closed tab doesn't leave a button held or the game running fast: called every second or so. */
    fun expire() {
        val t = now()
        synchronized(lock) {
            if (touching && t - touchedAt > HELD_MS) { touching = false; host.touch(x, y, false) }
            if (held != 0 && t - heldAt > HELD_MS) { held = 0; host.buttons(0) }
            if (fast && t - seenAt > FAST_MS) { fast = false; host.fastForward(false) }
        }
    }

    private fun serve(client: Socket) {
        if (!local(client.inetAddress)) return
        // A browser that opens the port and says nothing doesn't keep a thread.
        client.soTimeout = 2000
        val out = client.getOutputStream()
        val a = answer(head(client.getInputStream()) ?: return)
        val headers = StringBuilder("HTTP/1.1 ${a.status} ${REASONS[a.status]}\r\nContent-Type: ${a.type}\r\nContent-Length: ${a.body.size}\r\n")
        a.location?.let { headers.append("Location: $it\r\n") }
        // The address holds the code: no other site is told it, and no other site may frame the page.
        headers.append("Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n")
        out.write(headers.toString().encodeToByteArray())
        out.write(a.body)
        out.flush()
    }

    /** The request's lines up to the empty one, null past [HEAD_MAX] or cut short. A body is never read: nothing here takes one. */
    private fun head(input: InputStream): String? {
        val buffer = ByteArray(HEAD_MAX)
        val until = now() + 4000
        var n = 0
        while (n < HEAD_MAX && now() < until) {
            val got = input.read(buffer, n, HEAD_MAX - n)
            if (got <= 0) return null
            n += got
            val text = String(buffer, 0, n, Charsets.ISO_8859_1)
            val end = text.indexOf("\r\n\r\n")
            if (end >= 0) return text.substring(0, end)
        }
        return null
    }

    internal class Answer(val status: Int, val type: String = "text/plain; charset=utf-8", val body: ByteArray = ByteArray(0), val location: String? = null)

    internal fun answer(request: String): Answer {
        fun text(status: Int, s: String) = Answer(status, body = s.encodeToByteArray())
        val lines = request.split("\r\n")
        val first = lines[0].split(' ')
        if (first.size != 3) return text(400, "Bad request\n")
        val (method, target) = first
        val names = lines.drop(1).filter { it.startsWith("Host:", ignoreCase = true) }
        if (names.size != 1 || !namesAnAddress(names[0].substring(5).trim())) return text(400, "Open the address PokeDaisy shows\n")
        if (method != "GET" && method != "POST") return text(405, "GET or POST only\n")
        val path = target.substringBefore('?')
        val mine = code
        val given = path.removePrefix("/").substringBefore('/')
        if (mine.isEmpty() || !path.startsWith("/") || !MessageDigest.isEqual(given.encodeToByteArray(), mine.encodeToByteArray())) return text(404, "Not found\n")
        val rest = path.substring(1 + mine.length)
        // Without its last slash the page's relative paths would miss the code.
        if (rest.isEmpty()) return Answer(301, location = "/$mine/")
        if ((method == "POST") != (rest in DRIVES)) return text(405, "Wrong method\n")
        if (paused) return text(503, "The game is in the background\n")
        seenAt = now()
        val query = target.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        when (rest) {
            "/", "/index.html" -> return Answer(200, "text/html; charset=utf-8", page)
            // The page's name for it; a browser goes by the type.
            "/frame.bmp" -> return host.frame()?.let { Answer(200, "image/jpeg", it) } ?: text(503, "No frame yet\n")
            "/status" -> return text(200, "ds ${if (host.dsGame) 1 else 0}\nff ${if (host.fastForwarding) 1 else 0}\n")
            "/tap" -> synchronized(lock) {
                x = part(query["x"], x)
                y = part(query["y"], y)
                val down = query["d"]?.let { it == "1" } ?: touching
                if (down || touching) host.touch(x, y, down)
                touching = down
                touchedAt = now()
            }
            "/input" -> synchronized(lock) {
                val bits = (query["b"]?.toIntOrNull() ?: 0).coerceAtLeast(0) and BUTTONS
                heldAt = now()
                if (bits != held) { held = bits; host.buttons(bits) }
            }
            "/action" -> when (query["a"]) {
                "ff" -> synchronized(lock) { fast = query["on"]?.let { it == "1" } ?: !fast; host.fastForward(fast) }
                "menu" -> host.quickMenu()
                "zoom" -> host.zoom()
            }
            else -> return text(404, "Not found\n")
        }
        return Answer(204)
    }

    private fun part(s: String?, before: Float): Float = s?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: before

    companion object {
        const val PORT = 8422
        const val CODE_LENGTH = 8
        private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
        private const val HEAD_MAX = 8192
        private const val BUTTONS = 0xFFF
        private const val HELD_MS = 5000L
        private const val FAST_MS = 10_000L
        private const val WATCHED_MS = 5000L
        private val DRIVES = setOf("/tap", "/input", "/action")
        private val REASONS = mapOf(200 to "OK", 204 to "No Content", 301 to "Moved Permanently", 400 to "Bad Request",
            404 to "Not Found", 405 to "Method Not Allowed", 503 to "Service Unavailable")

        private fun newCode(): String = SecureRandom().let { r -> String(CharArray(CODE_LENGTH) { ALPHABET[r.nextInt(ALPHABET.length)] }) }

        /** A device on the same network (or this one): never one on the internet. */
        internal fun local(a: InetAddress): Boolean = a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress

        internal fun namesAnAddress(host: String): Boolean {
            val name = host.substringBefore(':')
            if (name.equals("localhost", ignoreCase = true)) return true
            val parts = name.split('.')
            return parts.size == 4 && parts.all { p -> p.length in 1..3 && p.all { it in '0'..'9' } && p.toInt() <= 255 }
        }
    }
}
