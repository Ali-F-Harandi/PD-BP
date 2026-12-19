package com.pokedaisy.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.pokedaisy.app.SteamGridDbClient.GameHit
import com.pokedaisy.app.SteamGridDbClient.Icon
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.SharedCoverPicker
import com.pokedaisy.app.companion.ui.SharedCoverSource
import java.io.File

/** Where the cover picker's games, icons and thumbnails come from - SteamGridDB and
 * RetroAchievements, or canned data in the ui-preview harness. All blocking; called
 * off the UI thread. */
interface CoverSource {
    /** False = no SteamGridDB key: [gameFor] / [search] / [icons] have nothing. */
    val steamGridDb: Boolean
    /** The SteamGridDB game this ROM is known to be, if any ([SteamGridDbGames.forRom]). */
    fun gameFor(rom: File): GameHit?
    fun search(term: String): List<GameHit>
    fun icons(gameId: Int): List<Icon>
    fun thumbBytes(url: String): ByteArray?
    /** The game's RetroAchievements box art, if there's a Web API key and RA has one. */
    fun raBoxArt(rom: File): Icon?
    /** The game's ScreenScraper box art, if its media has been fetched ([GameMedia]) - the first tile. */
    fun screenScraperBoxArt(rom: File): Icon? = null
}

class LibraryCoverSource(private val apiKey: String?, private val raKey: String?, private val mediaRoot: File? = null) : CoverSource {
    override val steamGridDb get() = apiKey != null
    override fun gameFor(rom: File) = apiKey?.let { SteamGridDbGames.forRom(rom)?.let { GameHit(it.id, it.displayName) } }
    override fun search(term: String) = apiKey?.let { SteamGridDbClient.searchGames(it, term) }.orEmpty()
    override fun icons(gameId: Int) = apiKey?.let { SteamGridDbClient.listIcons(it, gameId) }.orEmpty()
    override fun thumbBytes(url: String) =
        if (url.startsWith("/")) runCatching { File(url).readBytes() }.getOrNull() else SteamGridDbClient.fetchBytes(url)
    override fun raBoxArt(rom: File) = raKey?.let { CoverArtSync.raBoxArtUrl(rom, it) }?.let { raBoxArtIcon(it) }
    override fun screenScraperBoxArt(rom: File) =
        mediaRoot?.let { GameMedia.existing(it, rom, GameMedia.Kind.BOX) }?.let { screenScraperIcon(it) }
}

/** ScreenScraper's box art as a picker tile: a file already on the device (its path is the url). */
fun screenScraperIcon(file: File) = Icon(id = -2, url = file.absolutePath, thumb = file.absolutePath, authorSteam64 = null, authorName = "ScreenScraper")

/** RA box art as a picker tile, credited to RetroAchievements. */
fun raBoxArtIcon(url: String) = Icon(id = -1, url = url, thumb = url, authorSteam64 = null, authorName = "RetroAchievements")

private fun GameHit.toShared() = SharedSteamGridDbClient.GameHit(id, name)
private fun Icon.toShared() = SharedSteamGridDbClient.Icon(id, url, thumb, authorSteam64, authorName)
private fun SharedSteamGridDbClient.Icon.toAndroid() = Icon(id, url, thumb, authorSteam64, authorName)

private class CoverSourceAdapter(private val delegate: CoverSource) : SharedCoverSource<File> {
    override val steamGridDb get() = delegate.steamGridDb
    override fun gameFor(rom: File) = delegate.gameFor(rom)?.toShared()
    override fun search(term: String) = delegate.search(term).map { it.toShared() }
    override fun icons(gameId: Int) = delegate.icons(gameId).map { it.toShared() }
    override fun thumbBytes(url: String) = delegate.thumbBytes(url)
    override fun raBoxArt(rom: File) = delegate.raBoxArt(rom)?.toShared()
    override fun screenScraperBoxArt(rom: File) = delegate.screenScraperBoxArt(rom)?.toShared()
}

/**
 * REPLACE COVER: delegates to shared [SharedCoverPicker].
 */
@Composable
fun CoverPicker(
    rom: File,
    displayName: String,
    source: CoverSource?,
    saving: Boolean,
    error: String?,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onPick: (Icon) -> Unit,
    onDismiss: () -> Unit,
) {
    val adapted = remember(source) { source?.let(::CoverSourceAdapter) }
    SharedCoverPicker(
        rom = rom,
        displayName = displayName,
        source = adapted,
        saving = saving,
        error = error,
        m = m,
        small = small,
        onPick = { onPick(it.toAndroid()) },
        onDismiss = onDismiss,
    )
}
