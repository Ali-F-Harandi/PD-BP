package com.pokedaisy.app

import com.pokedaisy.app.companion.data.RomSupportRequestUrl
import java.io.File

/**
 * ASK FOR SUPPORT: Android wrapper delegating URL assembly to shared [RomSupportRequestUrl]
 * while preserving archive-aware ROM name/size extraction.
 */
object RomSupportRequest {
    /** The form's address for [rom] (an archive: the ROM inside). Reads the whole ROM for its SHA-1, so off the UI thread. */
    fun url(rom: File, sha1: String? = RomIdentity.sha1(rom)): String = RomSupportRequestUrl.build(
        name = RomArchive.baseName(rom),
        gameCode = RomIdentity.gameCode(rom),
        revision = RomIdentity.revision(rom),
        isGameBoy = RomIdentity.isGameBoy(rom),
        size = runCatching { RomArchive.romSize(rom) }.getOrNull() ?: rom.length(),
        sha1 = sha1,
    )
}
