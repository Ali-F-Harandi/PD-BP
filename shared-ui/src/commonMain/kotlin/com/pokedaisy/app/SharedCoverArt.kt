package com.pokedaisy.app

import com.pokedaisy.app.companion.data.EMERALD_LOCALIZED_CODES
import com.pokedaisy.app.companion.data.LockedLru
import com.pokedaisy.app.companion.data.RETAIL_PORT_CODE_TITLES
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.writeAtomically
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import okio.Path

/**
 * Shared SteamGridDB game catalog: maps known ROM hack SHA-1s and retail FireRed/Emerald
 * game codes to SteamGridDB game IDs.
 */
object SharedSteamGridDbGames {
    data class Game(val id: Int, val displayName: String)

    val BY_SHA1: Map<String, Game> = mapOf(
        "b4776b82a4c7915d0fadeaa27e013523f99dfd94" to Game(5274554, "Pokémon Unbound"),
        "0ce2a880aa097f1dce4e1db8ee513d0e82d15859" to Game(5274554, "Pokémon Unbound"),
        "8114e0f81eb3581f699c74a5891c7b75a130269d" to Game(5274554, "Pokémon Unbound"),
        "e7573638cd25aa455b933090775de42338a0dcd7" to Game(5274554, "Pokémon Unbound"),
        "945c6532be1a1bc066b09f37055d8e112c2d685d" to Game(5274554, "Pokémon Unbound"),
        "8f47e43555917e33823d3f69efb1b765f9db0896" to Game(5274554, "Pokémon Unbound"),
        "d5b1e77975fcda831e0e9a7b527906bf3f40ecd0" to Game(5345283, "Pokémon Gaia"),
        "964f951a0fdaf209e4ea1344883ef0d557bb3a80" to Game(5274514, "Pokémon Radical Red"),
        "8745ddbdbfadf6abaf66de4e9055923b62eb4668" to Game(5445119, "Pokémon Odyssey"),
        "79ee6df0869c1773c8c6a5f764afc1f8d833d8bb" to Game(5503721, "Pokémon Heart & Soul"),
        "7dcdc7e280bc4631487e13dd37e6e0cea04adea6" to Game(5505418, "Pokémon Lazarus"),
        "81bd0f4bfa1c04ab2c6faab1bddd10e8a390ea77" to Game(5355865, "Pokémon R.O.W.E."),
        "7600af1fe08444c850c3c1227fd7dfd81336ae8e" to Game(5361485, "Pokémon Emerald Rogue"),
        "95a91a0863ed43dd17d6f4a99f70d592725dd6cc" to Game(5361485, "Pokémon Emerald Rogue"),
        "b9f4d332d30fc88c379f9e037f9eae3b2755ead4" to Game(5462842, "Pokémon Emerald Seaglass"),
    )

    val FIRERED = Game(33987, "Pokémon FireRed")
    val EMERALD = Game(34971, "Pokémon Emerald")

    private val FIRERED_PORT_CODES by lazy {
        RETAIL_PORT_CODE_TITLES.keys.filter { it.startsWith("BPR") }.toSet()
    }

    fun forRom(reader: RomIdentityReader, size: Long): Game? {
        reader.sha1()?.let { BY_SHA1[it] }?.let { return it }
        if (size > 0x1000000L) return null
        return when (reader.gameCode()) {
            "BPRE" -> FIRERED
            "BPEE", in EMERALD_LOCALIZED_CODES -> EMERALD
            in FIRERED_PORT_CODES -> FIRERED
            else -> null
        }
    }

    fun forPath(path: Path): Game? = forRom(RomIdentityReader.forPath(path), path.length)
}

/**
 * Shared SteamGridDB REST client (Ktor + kotlinx.serialization.json) for both Android and iOS.
 * All calls are blocking network I/O — call off the UI thread.
 */
object SharedSteamGridDbClient {
    private const val API = "https://www.steamgriddb.com/api/v2"
    const val PREFERRED_AUTHOR_STEAM64 = "76561198034412095"

    data class Icon(
        val id: Int,
        val url: String,
        val thumb: String,
        val authorSteam64: String?,
        val authorName: String?,
    ) {
        val preferred get() = authorSteam64 == PREFERRED_AUTHOR_STEAM64
    }

    data class GameHit(val id: Int, val name: String)

    private val http by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }

    fun pickDefault(icons: List<Icon>): Icon? = icons.firstOrNull { it.preferred } ?: icons.firstOrNull()

    fun fetchCover(apiKey: String, game: SharedSteamGridDbGames.Game, outPath: Path): Boolean {
        val icon = runCatching { pickDefault(listIcons(apiKey, game.id)) }.getOrNull() ?: return false
        return download(icon.url, outPath)
    }

    fun listIcons(apiKey: String, gameId: Int, maxPages: Int = 6): List<Icon> {
        val all = ArrayList<Icon>()
        for (page in 0 until maxPages) {
            val json = getJson("$API/icons/game/$gameId?page=$page", apiKey)
            if (!json.bool("success")) break
            val data = json["data"] as? JsonArray ?: break
            if (data.isEmpty()) break
            val before = all.size
            for (el in data) {
                val o = el as? JsonObject ?: continue
                val url = o.str("url")?.takeIf { it.isNotBlank() } ?: continue
                val id = o.int("id")
                if (all.any { it.id == id }) continue
                val author = o["author"] as? JsonObject
                all += Icon(
                    id = id,
                    url = url,
                    thumb = o.str("thumb")?.takeIf { it.isNotBlank() } ?: url,
                    authorSteam64 = author?.str("steam64")?.takeIf { it.isNotBlank() },
                    authorName = author?.str("name")?.takeIf { it.isNotBlank() },
                )
            }
            val total = json.int("total", -1)
            if (total in 0..all.size || all.size == before) break
        }
        return all.filter { it.preferred } + all.filterNot { it.preferred }
    }

    fun searchGames(apiKey: String, term: String): List<GameHit> {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return emptyList()
        val q = trimmed.encodeURLPathPart()
        val json = getJson("$API/search/autocomplete/$q", apiKey)
        val data = json["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.int("id")
            if (id == 0) null else GameHit(id, o.str("name").orEmpty())
        }
    }

    fun download(url: String, outPath: Path): Boolean = runCatching {
        val bytes = fetchBytes(url) ?: return@runCatching false
        if (bytes.isEmpty()) return@runCatching false
        outPath.parent?.mkdirs()
        outPath.writeAtomically(bytes)
        true
    }.getOrDefault(false)

    fun fetchBytes(url: String): ByteArray? = runCatching {
        runBlocking {
            val resp = http.get(url)
            if (resp.status.value !in 200..299) null else resp.body<ByteArray>()
        }
    }.getOrNull()

    private fun getJson(url: String, apiKey: String): JsonObject = runBlocking {
        val text = http.get(url) {
            header("Authorization", "Bearer $apiKey")
        }.body<ByteArray>().decodeToString()
        Json.parseToJsonElement(text) as JsonObject
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject.bool(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
}

/**
 * Shared RetroAchievements box-art URL lookup (public gameid lookup + Web API `API_GetGame.php`).
 */
object SharedRaBoxArt {
    private val gameIds = LockedLru<String, Int>(256)
    private val boxArts = LockedLru<Int, String>(256)

    private val http by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }

    fun boxArtUrl(romPath: Path, webApiKey: String, userAgent: String = "PokeDaisy"): String? {
        val hash = RomIdentityReader.forPath(romPath).raHash() ?: return null
        return boxArtUrlForHash(hash, webApiKey, userAgent)
    }

    fun boxArtUrlForHash(md5: String, webApiKey: String, userAgent: String = "PokeDaisy"): String? {
        val gameId = lookupGameId(md5, userAgent)?.takeIf { it > 0 } ?: return null
        boxArts[gameId]?.let { return it }
        val key = webApiKey.trim().encodeURLParameter()
        val path = runCatching {
            runBlocking {
                val text = http.get("https://retroachievements.org/API/API_GetGame.php?i=$gameId&y=$key") {
                    header("User-Agent", userAgent)
                }.body<ByteArray>().decodeToString()
                val obj = Json.parseToJsonElement(text) as? JsonObject ?: return@runBlocking null
                (obj["ImageBoxArt"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            }
        }.getOrNull() ?: return null
        if (!path.startsWith("/Images/") || path.endsWith("/000002.png")) return null
        return "https://media.retroachievements.org$path".also { boxArts[gameId] = it }
    }

    private fun lookupGameId(md5: String, userAgent: String): Int? {
        gameIds[md5]?.let { return it }
        val id = runCatching {
            runBlocking {
                val text = http.post("https://retroachievements.org/dorequest.php") {
                    header("User-Agent", userAgent)
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody("r=gameid&m=${md5.encodeURLParameter()}")
                }.body<ByteArray>().decodeToString()
                val obj = Json.parseToJsonElement(text) as? JsonObject ?: return@runBlocking null
                (obj["GameID"] as? JsonPrimitive)?.intOrNull
            }
        }.getOrNull() ?: return null
        gameIds[md5] = id
        return id
    }
}

/**
 * Shared cover-art fetch logic (RetroAchievements box art -> SteamGridDB icons).
 */
object SharedCoverArtSync {
    enum class Status { FETCHED, REPLACED, KEPT, ALREADY_CACHED, MANUAL_COVER, UNKNOWN_GAME, FETCH_FAILED, NO_API_KEY }
    enum class Source { SCREENSCRAPER, STEAMGRIDDB, RETROACHIEVEMENTS }

    const val STEAMGRIDDB_KEY_PAGE = "https://www.steamgriddb.com/profile/preferences/api"
    const val RA_KEY_PAGE = "https://retroachievements.org/settings?tab=applications"

    fun fetchOne(
        romPath: Path,
        coverPath: Path,
        prefs: Prefs,
        replace: Boolean = false,
    ): Status {
        val fileName = romPath.name
        val hasCover = coverPath.isFile && coverPath.length > 0
        val staleManual = !hasCover && prefs.romCoverManual(fileName)
        val manual = hasCover && prefs.romCoverManual(fileName)
        if (!replace && manual) return Status.MANUAL_COVER
        if (!replace && hasCover) return Status.ALREADY_CACHED

        val apiKey = prefs.steamGridDbApiKey?.takeIf { it.isNotBlank() }
        val raKey = prefs.raWebApiKey?.takeIf { it.isNotBlank() }
        val game by lazy { apiKey?.let { SharedSteamGridDbGames.forPath(romPath) } }

        val source = when {
            raKey != null && fetchRaBoxArt(romPath, coverPath, raKey) -> Source.RETROACHIEVEMENTS
            game?.let { SharedSteamGridDbClient.fetchCover(apiKey!!, it, coverPath) } == true -> Source.STEAMGRIDDB
            else -> null
        }
        if (source != null) {
            if (staleManual) prefs.setRomCoverManual(fileName, false)
            prefs.setRomCoverSource(fileName, source.name)
            return if (hasCover) Status.REPLACED else Status.FETCHED
        }
        return when {
            hasCover -> Status.KEPT
            apiKey == null && raKey == null -> Status.NO_API_KEY
            game == null && raKey == null -> Status.UNKNOWN_GAME
            else -> Status.FETCH_FAILED
        }
    }

    private fun fetchRaBoxArt(romPath: Path, coverPath: Path, raKey: String): Boolean {
        val url = SharedRaBoxArt.boxArtUrl(romPath, raKey) ?: return false
        return SharedSteamGridDbClient.download(url, coverPath)
    }
}
