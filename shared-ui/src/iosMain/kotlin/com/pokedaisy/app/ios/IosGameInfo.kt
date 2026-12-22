package com.pokedaisy.app.ios

import com.pokedaisy.app.GameInfo
import com.pokedaisy.app.GameInfoDetails
import com.pokedaisy.app.GameTitleCatalog
import com.pokedaisy.app.companion.data.BlockedGames
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.RomSupportClassifier
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.Support
import com.pokedaisy.app.companion.data.SupportDevice
import com.pokedaisy.app.companion.data.romCrc32
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.game.RomPicker
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM

/** Read the imported cartridge and its saves without opening a core. Called off the UI thread. */
internal fun readIosGameInfo(path: String, title: String, recent: Int): GameInfo {
    val rom = path.toPath()
    val save = RomPicker.savePathFor(path).toPath()
    val reader = RomIdentityReader.forPath(rom)
    val metadata = FileSystem.SYSTEM.metadataOrNull(rom)
    val nds = reader.isNds()
    val gameBoy = !nds && reader.isGameBoy()
    val headerTitle = when {
        nds -> reader.ndsHeaderTitle()?.takeIf { it.isNotBlank() }
        gameBoy -> reader.gameBoyTitle()
        else -> reader.headerTitle()?.takeIf { it.isNotBlank() }
    }
    val code = when {
        nds -> reader.ndsGameCode()?.takeIf { it.all { c -> c in '0'..'9' || c in 'A'..'Z' } }
        gameBoy -> null
        else -> reader.gameCode()?.takeIf { it.all { c -> c in '0'..'9' || c in 'A'..'Z' } }
    }
    val revision = when {
        nds -> reader.ndsRevision()
        gameBoy -> reader.gameBoyRevision()
        else -> reader.revision()
    }
    val sha1 = reader.sha1()
    val crc = runCatching { romCrc32(rom).toString(16).padStart(8, '0') }.getOrNull()
    val blocked = BlockedGames.forSha1(sha1) ?: BlockedGames.forCrc(crc)
    // A game kit naming this exact ROM reads it, also a game the app supports by itself (docs/manual/game-kits.md); else an
    // official kit that fits one it doesn't (the catalog, matched here by its hashes: nothing is sent).
    val kit = runCatching { IosGameKits.forRom(rom, crc) }.getOrNull()
    val status = if (kit == null && blocked == null && !gameBoy) RomSupportClassifier.classify(rom) else null
    val official = if (status == RomSupportClassifier.Status.UNSUPPORTED) runCatching { IosGameKits.officialFor(sha1, crc) }.getOrNull() else null
    val states = runCatching { RomPicker.statesDir.toPath() / StateFiles.romKey(rom) }.getOrNull()
    val game = sha1?.let { GameTitleCatalog.BY_SHA1[it] } ?: GameInfoDetails.baseGame(code) ?: headerTitle
    val backups = iosSaveBackups(save)
    val date = FoundationDates::shortDateTime

    // Only a game the app reads by itself: a kit or an unknown ROM has no answers of its own.
    val works = if (kit == null && blocked == null && (status == RomSupportClassifier.Status.FULL || gameBoy))
        Support.whatWorks(sha1?.let { GameTitleCatalog.BY_SHA1[it] }, code, SupportDevice.IOS) else null

    val gameRows = buildList {
        add(tr("NAME") to title)
        add(tr("GAME") to (game ?: tr("Unknown")))
        when {
            kit != null && kit.official -> tr("With an official game kit: {0}", kit.info.name)
            kit != null -> tr("With a game kit: {0} by {1}", kit.info.name, kit.info.author)
            blocked != null -> tr("Removed at its developer's request")
            official != null -> tr("With its official game kit (GET THE KIT): {0} {1}", official.first.title, official.second.version)
            else -> null
        }?.let { add(tr("SECOND SCREEN") to it) }
        works?.let { add(tr("FEATURES") to GameInfoDetails.worksLine(it)) }
        if (recent > 0) add(tr("LAST PLAYED") to tr("#{0} in recent games", recent))
    }
    return GameInfo(
        title = title,
        sections = listOf(
            GameInfo.Section(tr("GAME"), gameRows),
            GameInfoDetails.rom(
                rom.name, "PokeDaisy/roms", tr("Imported"), metadata?.size?.let(GameInfoDetails::sizeLabel),
                metadata?.lastModifiedAtMillis?.let(date), headerTitle, code,
                revision, crc, sha1,
            ),
            GameInfoDetails.save(save, backups, date, showChip = !gameBoy && !nds),
            GameInfoDetails.states(states, date),
        ),
        blocked = blocked.takeIf { kit == null },
        officialKit = official?.first?.id,
        works = works,
    )
}
