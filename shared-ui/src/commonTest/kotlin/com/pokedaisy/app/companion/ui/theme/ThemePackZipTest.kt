package com.pokedaisy.app.companion.ui.theme

import androidx.compose.ui.graphics.Color
import com.pokedaisy.app.companion.ui.MyLookState
import com.pokedaisy.app.companion.ui.myLookThemeTextOf
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemePackZipTest {
    private val sampleJson = """{"name":"MIDNIGHT","color":"#3D6FE0"}""".encodeToByteArray()
    private val fakePng = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0, 0, 0, 13, 'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
    )
    private val fakeJpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0, 16, 'J'.code.toByte(), 'F'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0, 1,
    )

    @Test fun zipAndUnzipRoundTrip() {
        val input = linkedMapOf(
            ThemePack.THEME_FILE to sampleJson,
            "app-background.png" to fakePng,
        )
        val archive = ThemePackZip.zip(input)
        assertTrue(ThemePackZip.isZip(archive))
        val unpacked = ThemePackZip.readBytes(archive)
        assertEquals(input.keys, unpacked.keys)
        assertContentEquals(sampleJson, unpacked[ThemePack.THEME_FILE])
        assertContentEquals(fakePng, unpacked["app-background.png"])
    }

    @Test fun bareJsonReadsWithoutZip() {
        assertFalse(ThemePackZip.isZip(sampleJson))
        val unpacked = ThemePackZip.readBytes(sampleJson)
        assertEquals(setOf(ThemePack.THEME_FILE), unpacked.keys)
        assertContentEquals(sampleJson, unpacked[ThemePack.THEME_FILE])
    }

    @Test fun unzipSkipsMacOsMetadataAndStripsWrapperFolder() {
        val archive = ThemePackZip.zip(linkedMapOf(
            "MyTheme/theme.json" to sampleJson,
            "__MACOSX/MyTheme/._theme.json" to byteArrayOf(1, 2, 3),
            "MyTheme/._app-background.png" to byteArrayOf(4, 5, 6),
        ))
        val unpacked = ThemePackZip.unzip(archive)
        assertEquals(setOf(ThemePack.THEME_FILE), unpacked.keys)
        assertContentEquals(sampleJson, unpacked[ThemePack.THEME_FILE])
    }

    @Test fun unzipRejectsDisallowedName() {
        val archive = ThemePackZip.zip(linkedMapOf(
            ThemePack.THEME_FILE to sampleJson,
            "notes.txt" to "hi".encodeToByteArray(),
        ))
        val err = assertFailsWith<LookImportError> { ThemePackZip.unzip(archive) }
        assertEquals("A theme pack can't hold \"{0}\"", err.en)
        assertEquals("notes.txt", err.arg)
    }

    @Test fun unzipRejectsDuplicateNamesAcrossFolders() {
        val archive = ThemePackZip.zip(linkedMapOf(
            "a/theme.json" to sampleJson,
            "b/theme.json" to sampleJson,
        ))
        val err = assertFailsWith<LookImportError> { ThemePackZip.unzip(archive) }
        assertEquals("That theme pack has \"{0}\" twice", err.en)
        assertEquals("theme.json", err.arg)
    }

    @Test fun prepareNormalizesExtensionFromProcessedBytes() {
        val files = mapOf(
            ThemePack.THEME_FILE to sampleJson,
            "app-background.bmp" to fakePng,
        )
        val prepared = ThemePackZip.prepare(files) { fakeJpeg }
        assertEquals(setOf(ThemePack.THEME_FILE, "app-background.jpg"), prepared.keys)
        assertContentEquals(fakeJpeg, prepared["app-background.jpg"])
    }

    @Test fun myLookStateFormatsErrorsAndThemeTextColor() {
        val state = MyLookState()
        assertEquals("That file is empty", state.reason(LookImportError("That file is empty")))
        assertEquals("That file couldn't be read.", state.reason(IllegalStateException("boom")))
        val darkText = myLookThemeTextOf(Color(0xFF3D6FE0))
        assertTrue(darkText.blue > darkText.red)
    }
}
