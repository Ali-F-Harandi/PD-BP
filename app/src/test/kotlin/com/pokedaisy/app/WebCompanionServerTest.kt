package com.pokedaisy.app

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Socket

/** WEB COMPANION's port: who gets an answer, and what a request can do ([WebCompanionServer]). */
class WebCompanionServerTest {
    private val did = java.util.Collections.synchronizedList(ArrayList<String>())
    private var picture: ByteArray? = null
    private var clock = 0L
    private val server = WebCompanionServer("<page>".encodeToByteArray(), object : WebCompanionServer.Host {
        override fun frame() = picture
        override fun touch(x: Float, y: Float, down: Boolean) { did += "touch $x $y $down" }
        override fun buttons(bits: Int) { did += "buttons $bits" }
        override fun fastForward(on: Boolean) { did += "ff $on" }
        override fun quickMenu() { did += "menu" }
        override fun zoom() { did += "zoom" }
        override val dsGame = true
        override val fastForwarding = false
    }) { clock }
    private val loopback = InetAddress.getByName("127.0.0.1")

    @After fun stop() = server.stop()

    private fun ask(target: String, method: String = "GET", host: String = "192.168.1.20:8422") =
        server.answer("$method $target HTTP/1.1\r\nHost: $host")

    private fun raw(request: String): String = Socket(loopback, server.port).use { s ->
        s.soTimeout = 5000
        s.getOutputStream().write(request.encodeToByteArray())
        s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
    }

    @Test fun nothingWithoutTheCode() {
        server.start(loopback, 0)
        val code = server.code
        assertEquals(WebCompanionServer.CODE_LENGTH, code.length)
        for (t in listOf("/", "/frame.bmp", "/status", "/${code.dropLast(1)}/", "/${code}x/", "//$code/", "/x/$code/", "/${code.uppercase()}/status", "$code/"))
            assertEquals(t, 404, ask(t).status)
        for (t in listOf("/tap?x=0&y=0&d=1", "/input?b=1", "/action?a=menu", "/wrong123/action?a=ff"))
            assertEquals(t, 404, ask(t, "POST").status)
        assertTrue(did.isEmpty())
        assertFalse(server.watched())
        assertEquals(200, ask("/$code/").status)
        assertEquals("/$code/", ask("/$code").location)
        assertTrue(server.watched())
    }

    @Test fun aNewCodeEachStartAndNoneWhenOff() {
        assertEquals("off", 404, ask("//").status)
        server.start(loopback, 0)
        val before = server.code
        server.start(loopback, 0)
        assertNotEquals(before, server.code)
        assertEquals(404, ask("/$before/").status)
        val port = server.port
        server.stop()
        assertTrue(server.code.isEmpty())
        assertTrue(runCatching { Socket(loopback, port).close() }.isFailure)
    }

    @Test fun onlyByAnAddress() {
        server.start(loopback, 0)
        val path = "/${server.code}/status"
        for (h in listOf("evil.example", "evil.example:8422", "192.168.1.20.evil.example", "1.2.3", "1.2.3.999", "", "[::1]")) assertEquals(h, 400, ask(path, host = h).status)
        for (h in listOf("192.168.1.20:8422", "10.0.0.4", "localhost:8422")) assertEquals(h, 200, ask(path, host = h).status)
        assertEquals(400, server.answer("GET $path HTTP/1.1").status)
        assertEquals("two hosts", 400, server.answer("GET $path HTTP/1.1\r\nHost: 10.0.0.4\r\nHost: evil.example").status)
    }

    @Test fun onlyALocalDevice() {
        fun of(s: String) = WebCompanionServer.local(InetAddress.getByName(s))
        assertTrue(of("192.168.1.5") && of("10.1.2.3") && of("172.16.0.9") && of("127.0.0.1"))
        assertFalse(of("8.8.8.8") || of("172.32.0.1") || of("100.64.0.1"))
    }

    /** A link, a prefetch or a picture on another page is a GET: it can't press anything. */
    @Test fun onlyAPostDrives() {
        server.start(loopback, 0)
        val c = server.code
        for (t in listOf("tap?x=0&y=0&d=1", "input?b=1", "action?a=menu")) assertEquals(t, 405, ask("/$c/$t").status)
        for (t in listOf("", "frame.bmp", "status", "other")) assertEquals(t, 405, ask("/$c/$t", "POST").status)
        assertEquals(405, ask("/$c/", "PUT").status)
        assertEquals(404, ask("/$c/../files").status)
        assertTrue(did.isEmpty())
    }

    @Test fun whatThePageCanDo() {
        server.start(loopback, 0)
        val c = server.code
        fun post(t: String) = assertEquals(204, ask("/$c/$t", "POST").status)
        post("tap?x=0.25&y=0.5&d=1"); post("tap?x=9&y=nan&d=1"); post("tap?d=0"); post("tap?d=0")
        post("input?b=256"); post("input?b=256"); post("input?b=-1"); post("input?b=65536"); post("input?b=x")
        post("action?a=menu"); post("action?a=zoom"); post("action?a=save"); post("action?a=ff&on=1")
        assertEquals(listOf("touch 0.25 0.5 true", "touch 1.0 0.5 true", "touch 1.0 0.5 false", "buttons 256", "buttons 0", "menu", "zoom", "ff true"), did.toList())
        assertEquals(503, ask("/$c/frame.bmp").status)
        picture = byteArrayOf(1, 2, 3)
        assertArrayEquals(picture, ask("/$c/frame.bmp").body)
        assertEquals("ds 1\nff 0\n", ask("/$c/status").body.decodeToString())
    }

    /** The page's button numbers (its data-bit) are the buttons they say. */
    @Test fun theButtonsAreTheGames() {
        val page = java.io.File("src/main/assets/web/companion.html").readText()
        val names = Regex("""data-bit="(\d+)" aria-label="(\w+)"""").findAll(page).associate { it.groupValues[2].uppercase() to it.groupValues[1].toInt() }
        val keys = with(com.pokedaisy.app.companion.data.CoreKey) {
            mapOf("A" to A, "B" to B, "X" to X, "Y" to Y, "L" to L, "R" to R, "UP" to UP, "DOWN" to DOWN, "LEFT" to LEFT, "RIGHT" to RIGHT, "START" to START, "SELECT" to SELECT)
        }
        assertEquals(keys, names.mapValues { webCoreKeys(1 shl it.value) })
        assertEquals(0xFFF, webCoreKeys(0xFFF))
    }

    @Test fun aClosedTabLetsGo() {
        server.start(loopback, 0)
        val c = server.code
        ask("/$c/tap?x=0&y=0&d=1", "POST"); ask("/$c/input?b=16", "POST"); ask("/$c/action?a=ff&on=1", "POST")
        did.clear()
        clock += 4000; server.expire()
        assertTrue(did.isEmpty())
        clock += 2000; server.expire()
        assertEquals(listOf("touch 0.0 0.0 false", "buttons 0"), did.toList())
        assertFalse(server.watched())
        clock += 5000; server.expire()
        assertEquals("ff false", did.last())
        ask("/$c/input?b=16", "POST"); did.clear()
        server.stop()
        assertEquals(listOf("buttons 0"), did.toList())
    }

    @Test fun aGameInTheBackgroundTakesNothing() {
        server.start(loopback, 0)
        val c = server.code
        ask("/$c/input?b=16", "POST")
        server.paused = true
        assertEquals("buttons 0", did.last())
        did.clear()
        assertEquals(503, ask("/$c/input?b=16", "POST").status)
        assertEquals(503, ask("/$c/tap?x=0&y=0&d=1", "POST").status)
        assertEquals("still says nothing without the code", 404, ask("/wrong123/status").status)
        assertTrue(did.isEmpty())
        server.paused = false
        assertEquals(204, ask("/$c/input?b=16", "POST").status)
    }

    @Test fun overTheWire() {
        server.start(loopback, 0)
        val page = raw("GET /${server.code}/ HTTP/1.1\r\nHost: 127.0.0.1:${server.port}\r\n\r\n")
        assertTrue(page, page.startsWith("HTTP/1.1 200 OK\r\n") && page.endsWith("\r\n\r\n<page>"))
        assertTrue("Referrer-Policy: no-referrer" in page && "X-Frame-Options: DENY" in page && "Access-Control" !in page)
        // Too long to be the page's: the connection just ends (a reset, with part of it unread).
        assertEquals("", runCatching { raw("GET /" + "a".repeat(9000)) }.getOrDefault(""))
        assertTrue(raw("nonsense\r\n\r\n").startsWith("HTTP/1.1 400"))
    }
}
