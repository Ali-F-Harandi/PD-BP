package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.data.deleteRecursively
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.writeText
import com.pokedaisy.app.diag.BugKind
import com.pokedaisy.app.diag.BugReportOutcome
import com.pokedaisy.app.diag.BugReportSendResult
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.openZip
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IosBugReportHostTest {
    private fun tempRoot() =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ios-bug-test-${Random.nextInt(100000, 999999)}"

    @Test fun previewAndSendLifecycle() {
        val root = tempRoot()
        val filesDir = root / "files"
        val cachesDir = root / "caches"
        try {
            val session = filesDir / "logs" / "2026-11-29_12-00-00"
            session.mkdirs()
            (session / "app.log").writeText("loaded $filesDir/roms/Emerald.gba token=secret123\n")

            var uploadedZip: okio.Path? = null
            var nextResult: BugReportSendResult = BugReportSendResult.Done("PD-7KQ3MX")
            val host = IosBugReportHost(
                filesDir = filesDir,
                cachesDir = cachesDir,
                captureScreens = {
                    val rgba = ByteArray(4 * 4 * 4) { 0xFF.toByte() }
                    listOfNotNull(IosBugReportHost.encodeRgbaPng(rgba, 4, 4)?.let { "game" to it })
                },
                upload = { zip, _ ->
                    uploadedZip = zip
                    nextResult
                },
                nowMillis = { 1_700_000_000_000L },
                onMain = { it() },
                onBackground = { it() },
            )

            assertTrue(host.canType)
            assertTrue(host.canShare)
            assertTrue(host.canScreenshot)

            var previewText = ""
            host.preview(BugKind.PICTURE, "Contact me at player@example.com") { previewText = it }
            assertTrue(previewText.contains("<email>"), previewText)
            assertTrue(previewText.contains("platform") || previewText.contains("ios"), previewText)

            var outcome: BugReportOutcome? = null
            host.send(BugKind.PICTURE, "Frozen frame", screenshots = true) { outcome = it }
            assertEquals(BugReportOutcome.Sent("PD-7KQ3MX"), outcome)
            assertEquals(1, host.history().size)
            assertEquals("PD-7KQ3MX", host.history().first().code)
            assertEquals(0, host.queued())

            // Verify the built ZIP contains redacted logs and the captured PNG screenshot.
            val zip = assertNotNull(uploadedZip)
            val zfs = FileSystem.SYSTEM.openZip(zip)
            assertTrue(zfs.exists("/report.txt".toPath()))
            assertTrue(zfs.exists("/report.json".toPath()))
            assertTrue(zfs.exists("/screenshots/game.png".toPath()))
            val logBody = zfs.read("/logs/2026-11-29_12-00-00/app.log".toPath()) { readUtf8() }
            assertTrue(logBody.contains("~app/files/roms/Emerald.gba"), logBody)
            assertTrue(logBody.contains("token=<hidden>"), logBody)

            // Offline -> queued.
            nextResult = BugReportSendResult.Queued("offline")
            host.send(BugKind.SOUND, "Audio crackle", screenshots = false) { outcome = it }
            assertEquals(BugReportOutcome.Queued, outcome)
            assertEquals(1, host.queued())

            // Refused -> user-facing refusal message.
            nextResult = BugReportSendResult.Refused("rate_limited")
            host.send(BugKind.OTHER, "Rate limit test", screenshots = false) { outcome = it }
            val failed = assertIs<BugReportOutcome.Failed>(outcome)
            assertTrue(failed.why.isNotBlank())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun encodeRgbaPngProducesValidPngSignature() {
        val rgba = ByteArray(2 * 2 * 4) { 0x7F.toByte() }
        val png = assertNotNull(IosBugReportHost.encodeRgbaPng(rgba, 2, 2))
        assertTrue(png.size > 8)
        assertEquals(0x89.toByte(), png[0])
        assertEquals('P'.code.toByte(), png[1])
        assertEquals('N'.code.toByte(), png[2])
        assertEquals('G'.code.toByte(), png[3])
    }

    @Test fun deviceRowsIncludeModelAndOs() {
        val rows = IosDiagnostics.deviceRows().toMap()
        assertTrue(rows["model"].orEmpty().isNotBlank())
        assertTrue(rows["os"].orEmpty().isNotBlank())
        assertTrue(rows["memory"].orEmpty().endsWith("GB"))
    }
}
