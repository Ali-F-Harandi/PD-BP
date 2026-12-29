package com.pokedaisy.app.diag

import com.pokedaisy.app.companion.data.deleteRecursively
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.readText
import com.pokedaisy.app.companion.data.writeBytes
import com.pokedaisy.app.companion.data.writeText
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.openZip
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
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

    @Test fun redactsIosContainerAndSimulatorPaths() {
        val ios = LogRedactor.ios(
            homeDir = "/var/mobile/Containers/Data/Application/11111111-2222-3333-4444-555555555555",
            filesDir = "/var/mobile/Containers/Data/Application/11111111-2222-3333-4444-555555555555/Library/Application Support/PokeDaisy",
            bundleDir = "/private/var/mobile/Containers/Bundle/Application/AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE/PokeDaisy.app",
        )
        assertEquals(
            "rom ~app/files/roms/Pokemon - Emerald Version (USA).gba",
            ios.line("rom /var/mobile/Containers/Data/Application/11111111-2222-3333-4444-555555555555/Library/Application Support/PokeDaisy/roms/Pokemon - Emerald Version (USA).gba"),
        )
        assertEquals(
            "save ~app/Documents/save.sav",
            ios.line("save /private/var/mobile/Containers/Data/Application/11111111-2222-3333-4444-555555555555/Documents/save.sav"),
        )
        assertEquals(
            "font ~bundle/fonts/PixelOperator.ttf",
            ios.line("font /var/mobile/Containers/Bundle/Application/AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE/PokeDaisy.app/fonts/PixelOperator.ttf"),
        )
        assertEquals(
            "sim ~/Library/Developer/CoreSimulator/foo.nds",
            ios.line("sim /Users/alice/Library/Developer/CoreSimulator/foo.nds"),
        )
    }

    @Test fun redactedContentAssembly() {
        val c = BugReportContent.redacted(
            redactor = android,
            app = "1.7.0",
            build = 170,
            platform = "android",
            createdAt = "2026-11-29 12:00 +0000",
            kind = BugKind.CRASH,
            note = "Crashed for user@example.com at /sdcard/ROMs/Emerald.gba",
            device = listOf("path" to "/data/user/0/com.pokedaisy.app/files/x"),
            game = listOf("name" to "Emerald"),
            settings = listOf("key" to "token=abcd1234"),
            logs = listOf("logs/s1/app.log"),
            extras = listOf("Watchdog" to "email a@b.com"),
        )
        assertEquals("Crashed for <email> at ~/ROMs/Emerald.gba", c.note)
        assertEquals("~app/files/x", c.device.single().second)
        assertEquals("token=<hidden>", c.settings.single().second)
        assertEquals("email <email>", c.extras.single().second)
    }

    @Test fun uploadResponseParsing() {
        assertEquals(
            BugReportSendResult.Done("PD-7KQ3MX"),
            BugReportUpload.parseResponse(200, """{"code":"pd-7kq3mx"}"""),
        )
        assertIs<BugReportSendResult.Refused>(BugReportUpload.parseResponse(200, """{"code":"bad"}"""))
        assertEquals(BugReportSendResult.Refused("rate_limited"), BugReportUpload.parseResponse(429, ""))
        assertIs<BugReportSendResult.Queued>(BugReportUpload.parseResponse(404, "not found"))
        assertIs<BugReportSendResult.Queued>(BugReportUpload.parseResponse(405, ""))
        assertEquals(
            BugReportSendResult.Refused("too_large"),
            BugReportUpload.parseResponse(413, """{"error":"too_large"}"""),
        )
        assertIs<BugReportSendResult.Queued>(BugReportUpload.parseResponse(503, "busy"))
    }

    @Test fun historyTsvParsingAndCapping() {
        var lines = emptyList<String>()
        for (i in 1..25) {
            val code = "PD-7KQ3M" + BugReportCode.ALPHABET[i % BugReportCode.ALPHABET.length]
            val tsv = BugReportHistory.formatAppend(lines, BugReportPast(code, i.toLong(), BugKind.SOUND, "Game\t$i"))
            lines = tsv.trimEnd('\n').split('\n')
        }
        assertEquals(BugReportHistory.MAX_ENTRIES, lines.size)
        val parsed = BugReportHistory.parse(lines)
        assertEquals(BugReportHistory.MAX_ENTRIES, parsed.size)
        // Newest first, tabs stripped from game name.
        assertEquals(25L, parsed.first().at)
        assertEquals("Game 25", parsed.first().game)
        assertEquals(6L, parsed.last().at)
    }

    @Test fun settingsFilterAndClip() {
        val longVal = "x".repeat(200)
        val rows = BugReportSettings.rows(
            mapOf(
                "z_setting" to longVal,
                "a_setting" to 42,
                "play_millis" to 99999,
                "ra_token" to "secret",
            ),
            exportable = { it != "ra_token" },
        )
        assertEquals(listOf("a_setting", "z_setting"), rows.map { it.first })
        assertEquals("42", rows[0].second)
        assertTrue(rows[1].second.endsWith("... (200 chars)"))
    }

    @Test fun theLogSkipsTheCountsKeptAsAGameRuns() {
        for (key in listOf("hunts_1f1c08fb", "tip_field_ms", "spoiler_seen_1f1c08fb", "shiny_hunt_1f1c08fb", "play_millis"))
            assertFalse(BugReportSettings.logsChange(key), key)
        for (key in listOf("ds_layout", "app_theme", "game.1f1c08fb.ds_layout", "spoilers_1f1c08fb"))
            assertTrue(BugReportSettings.logsChange(key), key)
    }

    @Test fun queueEnqueuePruneAndFlush() {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-bug-queue-${Random.nextInt(100000, 999999)}"
        try {
            val qDir = root / "queue"
            val hist = root / "sent.tsv"
            val sample = root / "sample.zip"
            root.mkdirs()
            sample.writeBytes(byteArrayOf(1, 2, 3, 4))
            val meta = BugReportMeta("1.7.0", 170, "ios", "iPad", "iOS 18", "Emerald", BugKind.PICTURE, "GBA")

            for (i in 1..7) {
                BugReportQueue.enqueue(qDir, sample, "2026-11-29_12-00-0$i", meta)
            }
            assertEquals(BugReportQueue.MAX_QUEUED, BugReportQueue.count(qDir))

            val sentCodes = mutableListOf<String>()
            var calls = 0
            BugReportQueue.flush(
                queueDir = qDir,
                historyFile = hist,
                nowMillis = { 1000L },
                upload = { _, _ ->
                    calls++
                    when (calls) {
                        1 -> BugReportSendResult.Done("PD-7KQ3MX")
                        2 -> BugReportSendResult.Refused("too_large")
                        else -> BugReportSendResult.Queued("offline")
                    }
                },
                onSent = { sentCodes += it },
            )
            assertEquals(listOf("PD-7KQ3MX"), sentCodes)
            assertEquals(1, BugReportHistory.read(hist).size)
            assertEquals(3, BugReportQueue.count(qDir))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun zipBuildRoundTripsThroughOkioOpenZip() {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-bug-zip-${Random.nextInt(100000, 999999)}"
        try {
            val s1 = root / "logs" / "2026-11-29_12-00-00"
            s1.mkdirs()
            (s1 / "app.log").writeText("line 1 /sdcard/ROMs/Emerald.gba token=abc\n")
            (s1 / "app.log.1").writeText("older line user@example.com\n")

            val pngStub = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3)
            val (zipPath, _) = BugReportZip.build(
                outDir = root / "out",
                stamp = "2026-11-29_12-01-00",
                sessions = listOf(s1),
                redactor = android,
                screenshots = listOf("top" to pngStub),
            ) { logs ->
                BugReportContent.redacted(
                    redactor = android,
                    app = "1.7.0",
                    build = 170,
                    platform = "android",
                    createdAt = "2026-11-29 12:01 +0000",
                    kind = BugKind.PICTURE,
                    note = "Screen issue",
                    device = listOf("model" to "Test"),
                    game = listOf("name" to "Emerald"),
                    settings = emptyList(),
                    logs = logs,
                )
            }

            val zfs = FileSystem.SYSTEM.openZip(zipPath)
            val reportTxt = zfs.read("/report.txt".toPath()) { readUtf8() }
            assertTrue(reportTxt.contains("Screen issue"))
            val reportJson = zfs.read("/report.json".toPath()) { readUtf8() }
            assertTrue(reportJson.contains("\"kind\":\"picture\""))
            val log0 = zfs.read("/logs/2026-11-29_12-00-00/app.log".toPath()) { readUtf8() }
            assertEquals("line 1 ~/ROMs/Emerald.gba token=<hidden>\n", log0)
            val log1 = zfs.read("/logs/2026-11-29_12-00-00/app.log.1".toPath()) { readUtf8() }
            assertEquals("older line <email>\n", log1)
            val shot = zfs.read("/screenshots/top.png".toPath()) { readByteArray() }
            assertTrue(shot.contentEquals(pngStub))
        } finally {
            root.deleteRecursively()
        }
    }

    /** A device that keeps only errors (the Retroid Pocket Duo): the app's own lines are in diag.log, which goes first. */
    @Test fun diagLogGoesFirstAndIsRedacted() {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-bug-diag-${Random.nextInt(100000, 999999)}"
        try {
            val s1 = root / "2026-12-08_11-08-50"
            s1.mkdirs()
            (s1 / "app.log").writeText("E MediaCodec: Media Quality Service not found.\n")
            (s1 / "app.log.1").writeText("older\n")
            (s1 / BugReportLogs.DIAG_LOG).writeText("I pokedaisy/diag: game: file=/storage/7BDF-9845/ROMs/gba/FireRed.gba\n")
            val s0 = root / "2026-12-07_21-35-20"
            s0.mkdirs()
            (s0 / "app.log").writeText("E only errors\n")

            assertEquals(
                listOf("logs/2026-12-08_11-08-50/diag.log", "logs/2026-12-08_11-08-50/app.log",
                    "logs/2026-12-08_11-08-50/app.log.1", "logs/2026-12-07_21-35-20/app.log"),
                BugReportLogs.names(listOf(s1, s0)),
            )
            val zip = root / "r.zip"
            BugReportZip.write(zip, BugReportContent.redacted(
                redactor = android, app = "1.7.1", build = 33, platform = "android", createdAt = "2026-12-08 17:57 +0800",
                kind = BugKind.CRASH, note = "", device = emptyList(), game = emptyList(), settings = emptyList(), logs = emptyList(),
            ), BugReportLogs.select(listOf(s1)), android)
            val diag = FileSystem.SYSTEM.openZip(zip).read("/logs/2026-12-08_11-08-50/diag.log".toPath()) { readUtf8() }
            assertEquals("I pokedaisy/diag: game: file=SD/ROMs/gba/FireRed.gba\n", diag)
        } finally {
            root.deleteRecursively()
        }
    }

    /** A closed session's lost lines: after the last whole one its file has, from its cut one on. */
    @Test
    fun missingTailGoesOnWhereTheFileStops() {
        fun l(s: Int, t: String) = "12-27 17:40:%02d.100   829  1167 I pokedaisy: $t".replace("%02d", s.toString().padStart(2, '0'))
        val all = listOf("--------- beginning of main") + (1..9).map { l(it, "line $it") }
        val lost = (6..9).map { l(it, "line $it") }
        // cut in half, cut on a line's end, and cut inside the stamp
        assertEquals(lost, BugReportLogs.missingTail(all.subList(1, 6) + l(6, "li"), all))
        assertEquals(lost, BugReportLogs.missingTail(all.subList(1, 6), all))
        assertEquals(lost, BugReportLogs.missingTail(all.subList(1, 6) + "12-27 17:", all))
        // nothing lost, no file at all, and the system's copy starting later than the file ends
        assertEquals(emptyList(), BugReportLogs.missingTail(all.drop(1), all))
        assertEquals(all.drop(1), BugReportLogs.missingTail(emptyList(), all))
        assertEquals(all.drop(8), BugReportLogs.missingTail(all.subList(1, 4), all.drop(8)))
        // another process's older lines under the same id aren't its end
        assertEquals(emptyList(), BugReportLogs.missingTail(listOf(l(30, "x")), all))
        assertEquals(listOf(l(9, "line 9")), BugReportLogs.missingTail(emptyList(), all, max = l(9, "line 9").length + 1))
    }
}
