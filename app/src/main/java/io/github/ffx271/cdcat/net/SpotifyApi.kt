package io.github.ffx271.cdcat.net

import io.github.ffx271.cdcat.data.Settings
import io.github.ffx271.cdcat.data.SpotifyCandidate
import io.github.ffx271.cdcat.logic.LibraryIndex
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The Spotify Web API calls cdcat needs (Development Mode compatible, as of 2026). */
class SpotifyApi(private val auth: SpotifyAuth, private val settings: Settings) {

    private val base = "https://api.spotify.com/v1"
    private val limiter = RateLimiter(150)

    suspend fun displayName(): String? {
        val body = call("GET", "$base/me".toHttpUrl()) ?: return null
        val o = parseJson(body).obj() ?: return null
        return o.str("display_name") ?: o.str("id")
    }

    /** Album search; Spotify now caps results at 10 per page. */
    suspend fun searchAlbums(query: String): List<SpotifyCandidate> {
        val builder = "$base/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "album")
            .addQueryParameter("limit", "10")
        // Explicit country: "from_token" needs the account's country, which Development Mode apps can't read.
        settings.spotifyMarket?.let { builder.addQueryParameter("market", it) }
        val url = builder.build()
        val body = call("GET", url) ?: return emptyList()
        val items = parseJson(body).obj()?.obj("albums")?.arr("items")?.objects().orEmpty()
        return items.mapNotNull { toCandidate(it) }
    }

    /** The album's UPC, used to confirm a barcode search hit. */
    suspend fun albumUpc(id: String): String? {
        val body = call("GET", "$base/albums/$id".toHttpUrl()) ?: return null
        return parseJson(body).obj()?.obj("external_ids")?.str("upc")
    }

    suspend fun libraryContains(uris: List<String>): List<Boolean> {
        if (uris.isEmpty()) return emptyList()
        val url = "$base/me/library/contains".toHttpUrl().newBuilder()
            .addQueryParameter("uris", uris.joinToString(","))
            .build()
        val body = call("GET", url) ?: return uris.map { false }
        val arr = parseJson(body).arr() ?: return uris.map { false }
        return arr.map { it.toString() == "true" }
    }

    suspend fun saveToLibrary(uris: List<String>) {
        if (uris.isEmpty()) return
        val url = "$base/me/library".toHttpUrl().newBuilder()
            .addQueryParameter("uris", uris.joinToString(","))
            .build()
        call("PUT", url)
    }

    /**
     * All saved albums, for spotting other editions. Returns null if Spotify doesn't
     * allow listing saved albums for this app (the exact-album check still works).
     */
    suspend fun savedAlbums(maxAlbums: Int = 10_000): List<LibraryIndex.Entry>? {
        val out = mutableListOf<LibraryIndex.Entry>()
        var next: String? = "$base/me/albums?limit=50&offset=0"
        try {
            while (next != null && out.size < maxAlbums) {
                val body = call("GET", next.toHttpUrl()) ?: break
                val page = parseJson(body).obj() ?: break
                page.arr("items")?.objects()?.forEach { item ->
                    val album = item.obj("album") ?: return@forEach
                    val id = album.str("id") ?: return@forEach
                    out += LibraryIndex.Entry(id, album.str("name").orEmpty(), artistNames(album))
                }
                next = page.str("next")
            }
        } catch (e: ApiException) {
            if (out.isEmpty()) return null
        }
        return out
    }

    private fun toCandidate(a: JsonObject): SpotifyCandidate? {
        val id = a.str("id") ?: return null
        val images = a.arr("images")?.objects().orEmpty()
        // Pick the image closest to 300px wide for the pick screen.
        val image = images.minByOrNull { kotlin.math.abs((it.int("width") ?: 300) - 300) }?.str("url")
        return SpotifyCandidate(
            id = id,
            name = a.str("name").orEmpty(),
            artists = artistNames(a),
            releaseDate = a.str("release_date"),
            totalTracks = a.int("total_tracks"),
            imageUrl = image,
        )
    }

    private fun artistNames(a: JsonObject): List<String> =
        a.arr("artists")?.objects()?.mapNotNull { it.str("name") }.orEmpty()

    /**
     * Authenticated request with refresh-on-401 and Retry-After handling.
     * Returns the body, or null for 404.
     */
    private suspend fun call(method: String, url: HttpUrl): String? {
        var refreshed = false
        var attempt = 0
        while (true) {
            attempt++
            val token = auth.accessToken(forceRefresh = refreshed)
            val builder = Request.Builder().url(url).header("Authorization", "Bearer $token")
            when (method) {
                "PUT" -> builder.put(ByteArray(0).toRequestBody(null))
                else -> builder.get()
            }
            val res = limiter.run { execute(builder.build()) }
            when {
                res.code in 200..299 -> return res.body
                res.code == 404 -> return null
                res.code == 401 && !refreshed -> refreshed = true
                res.code == 429 -> {
                    val wait = res.retryAfterSeconds ?: 5
                    if (wait > 60 || attempt > 4) throw TransientException("Spotify rate limit (retry in ${wait}s)")
                    delay(wait * 1000)
                }
                res.code >= 500 -> {
                    if (attempt > 3) throw TransientException("Spotify server error ${res.code}")
                    delay(2000L * attempt)
                }
                else -> {
                    val msg = errorMessage(res.body)
                    settings.lastSpotifyError = "$method ${url.encodedPath} \u2192 ${res.code}: $msg"
                    // Only ask for a reconnect if the login really lacks a core permission;
                    // otherwise reconnecting can't help, so report the error on the CD instead.
                    if (res.code == 403 && msg.contains("scope", ignoreCase = true) && !settings.hasCoreScopes()) {
                        settings.markNeedsReconnect()
                        throw SpotifyScopeException()
                    }
                    throw ApiException(res.code, "Spotify ${res.code} on ${url.encodedPath}: $msg")
                }
            }
        }
    }

    private fun errorMessage(body: String): String = try {
        parseJson(body).obj()?.obj("error")?.str("message") ?: body.take(200)
    } catch (e: Exception) {
        body.take(200)
    }
}
