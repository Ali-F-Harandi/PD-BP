package com.pokedaisy.app.diag

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BugReportTest {
    private val android = LogRedactor.android(
        filesDir = "/data/user/0/com.pokedaisy.app/files",
        externalFilesDir = "/storage/emulated/0/Android/data/com.pokedaisy.app/files",
    )

    @Test fun redactsFoldersButKeepsFileNames() {
        assertEquals(
            "playing ~/ROMs/nds/Pokemon - HeartGold Version (USA).nds",
            android.line("playing /storage/emulated/0/ROMs/nds/Pokemon - HeartGold Version (USA).nds"),
        )
        assertEquals("save SD/RetroArch/saves/x.srm", android.line("save /storage/1A2B-3C4D/RetroArch/saves/x.srm"))
        assertEquals("state ~app/files/states/a.ss", android.line("state /data/user/0/com.pokedaisy.app/files/states/a.ss"))
        assertEquals("state ~app/files/states/a.ss", android.line("state /data/data/com.pokedaisy.app/files/states/a.ss"))
        assertEquals("art ~app-ext/files/media/x.png", android.line("art /storage/emulated/0/Android/data/com.pokedaisy.app/files/media/x.png"))
        assertEquals("~/x", android.line("/sdcard/x"))
    }

    @Test fun hidesEmailsAndSecrets() {
        assertEquals("signed in as <email>", android.line("signed in as someone.else+x@gmail.com"))
        assertEquals("ra token=<hidden> ok", android.line("ra token=abc123XYZ ok"))
        assertEquals("Authorization: Bearer <hidden>", android.line("Authorization: Bearer eyJhbGciOi.x.y"))
        assertEquals("\"password\":\"<hidden>\"", android.line("\"password\":\"hunter2\""))
        // Ordinary words that happen to contain one stay as they are.
        assertEquals("tokens left: 3", android.line("tokens left: 3"))
    }

    @Test fun codes() {
        assertTrue(BugReportCode.isValid("PD-7KQ3MX"))
        assertFalse(BugReportCode.isValid("PD-7KQ3M0"))   // 0 isn't in the alphabet
        assertFalse(BugReportCode.isValid("PD-7KQ3M"))
        assertEquals("PD-7KQ3MX", BugReportCode.normalize(" pd 7kq3mx "))
        assertEquals("PD-7KQ3MX", BugReportCode.normalize("7KQ-3MX"))
        assertNull(BugReportCode.normalize("PD-OOOOOO"))
        assertEquals(32, BugReportCode.ALPHABET.length)
    }

    @Test fun metaHeaderIsSmallUrlSafeJson() {
        val meta = BugReportMeta(
            "1.7.0", 170, "android", "AYN Thor", "Android 13", "Pokemon \"HeartGold\"\n", BugKind.PICTURE, "melonds",
        )
        val h = meta.header()
        assertFalse(h.contains('+') || h.contains('/') || h.contains('='))
        val json = Base64.UrlSafe.decode(h + "=".repeat((4 - h.length % 4) % 4)).decodeToString()
        assertEquals(meta.json(), json)
        assertTrue(json.contains("\"kind\":\"picture\""))
        assertTrue(json.contains("\"game\":\"Pokemon \\\"HeartGold\\\"\""), json)   // the newline is dropped
        assertTrue(json.length < 2048)
    }

    @Test fun reportTextAndJson() {
        val c = BugReportContent(
            app = "1.7.0", build = 170, platform = "android", createdAt = "2026-11-29 12:00", kind = BugKind.PICTURE,
            note = "White screen in HeartGold",
            device = listOf("model" to "AYN Thor", "refresh" to "120 Hz"),
            game = listOf("name" to "HeartGold"),
            settings = listOf("ds_resolution" to "2"),
            logs = listOf("logs/2026-11-29_11-50-00/app.log"),
            extras = listOf("Watchdog" to "12:00:01 !! picture stuck"),
        )
        val t = c.text()
        assertTrue(t.startsWith("PokeDaisy bug report"))
        assertTrue(t.contains("== The player's words\nWhite screen in HeartGold"))
        assertTrue(t.contains("model    AYN Thor"), t)
        assertTrue(t.contains("== Watchdog\n12:00:01 !! picture stuck"))
        val j = c.json()
        assertTrue(j.contains("\"device\":{\"model\":\"AYN Thor\",\"refresh\":\"120 Hz\"}"), j)
        assertTrue(j.contains("\"logs\":[\"logs/2026-11-29_11-50-00/app.log\"]"))
        assertEquals(BugKind.SOUND, BugKind.of("sound"))
        assertEquals(BugKind.OTHER, BugKind.of("nope"))
    }
}
