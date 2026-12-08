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

/** Spotify's request quota for the developer account is used up. Don't retry automatically. */
class SpotifyQuotaException : Exception(
    "Spotify's request quota for this app is used up. Processing is paused; try again later from the Home screen.",
)

/** Spotify asked us to wait longer than is sensible to block for. */
class SpotifyRateLimitException(val retryAfterSeconds: Long) :
    Exception("Spotify asked cdcat to slow down; it will resume automatically in about ${(retryAfterSeconds + 59) / 60} min.")

/**
 * The Spotify Web API calls cdcat makes. Only endpoints in Spotify's published OpenAPI spec are used:
 * - `GET /search` (albums; limit max 10)
 * - `GET /albums/{id}` (for `external_ids.upc`)
 * - `GET /me/library/contains` and `PUT /me/library` (max 40 URIs, query parameter)
 * - `GET /me/albums` (saved albums, `user-library-read`)
 */
class SpotifyApi(private val auth: SpotifyAuth, private val settings: Settings) {

    private val base = "https://api.spotify.com/v1"
    private val limiter = RateLimiter(150)

    /** Album search. Returns an empty list if Spotify has nothing. */
    suspend fun searchAlbums(query: String): List<SpotifyCandidate> {
        val builder = "$base/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "album")
            .addQueryParameter("limit", "10")
        // With a user token Spotify uses the account's country anyway; this is a fallback.
        // ("from_token" needs the account country, which Development Mode apps can't read.)
        settings.spotifyMarket?.let { builder.addQueryParameter("market", it) }
        val body = call("GET", builder.build(), notFoundOk = true) ?: return emptyList()
        val items = parseJson(body).obj()?.obj("albums")?.arr("items")?.objects().orEmpty()
        return items.mapNotNull { toCandidate(it) }
    }

    /** The album's UPC, used to confirm a barcode search hit; null if the album has gone. */
    suspend fun albumUpc(id: String): String? {
        val body = call("GET", "$base/albums/$id".toHttpUrl(), notFoundOk = true) ?: return null
        return parseJson(body).obj()?.obj("external_ids")?.str("upc")
    }

    suspend fun libraryContains(uris: List<String>): List<Boolean> {
        if (uris.isEmpty()) return emptyList()
        require(uris.size <= MAX_LIBRARY_URIS)
        val url = "$base/me/library/contains".toHttpUrl().newBuilder()
            .addQueryParameter("uris", uris.joinToString(","))
            .build()
        val body = call("GET", url) ?: throw ApiException(0, "Empty response from Spotify library check")
        val arr = parseJson(body).arr() ?: throw ApiException(0, "Unexpected response from Spotify library check")
        return arr.map { it.toString() == "true" }
    }

    suspend fun saveToLibrary(uris: List<String>) {
        if (uris.isEmpty()) return
        require(uris.size <= MAX_LIBRARY_URIS)
        val url = "$base/me/library".toHttpUrl().newBuilder()
            .addQueryParameter("uris", uris.joinToString(","))
            .build()
        call("PUT", url)
    }

    /**
     * All saved albums, for spotting other editions. Returns null if Spotify won't list them
     * for this app (the exact-album check still works).
     */
    suspend fun savedAlbums(maxAlbums: Int = 10_000): List<LibraryIndex.Entry>? {
        val out = mutableListOf<LibraryIndex.Entry>()
        var next: String? = "$base/me/albums?limit=50&offset=0"
        try {
            while (next != null && out.size < maxAlbums) {
                val body = call("GET", next.toHttpUrl(), notFoundOk = true) ?: break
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
     * Authenticated request. Handles every documented status:
     * 2xx ok; 401 refresh once, then ask to reconnect; 403 explain likely causes; 404 null or error;
     * 429 QUOTA_EXCEEDED stop, otherwise honour Retry-After (short waits inline, long ones pause);
     * 5xx back off a few times, then retry later; anything else is reported with Spotify's message.
     */
    private suspend fun call(method: String, url: HttpUrl, notFoundOk: Boolean = false): String? {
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
            if (res.code in 200..299) return res.body

            val err = parseError(res.body)
            val where = "$method ${url.encodedPath}"
            when {
                res.code == 401 && !refreshed -> {
                    refreshed = true
                    continue
                }
                res.code == 404 && notFoundOk -> return null
                res.code == 429 && err.reason == "QUOTA_EXCEEDED" -> {
                    record(where, res.code, "quota exceeded")
                    throw SpotifyQuotaException()
                }
                res.code == 429 -> {
                    val wait = res.retryAfterSeconds ?: (5L * attempt)
                    if (wait <= 30 && attempt <= 3) {
                        delay(wait * 1000)
                        continue
                    }
                    record(where, res.code, "rate limited, retry after ${wait}s")
                    throw SpotifyRateLimitException(maxOf(wait, 60))
                }
                res.code >= 500 -> {
                    if (attempt <= 3) {
                        delay(2000L * attempt)
                        continue
                    }
                    record(where, res.code, err.message)
                    throw TransientException("Spotify is having problems (${res.code}); will retry later.")
                }
            }

            record(where, res.code, err.message)
            when (res.code) {
                401 -> {
                    settings.markNeedsReconnect()
                    throw SpotifyNotConnectedException("Spotify sign-in is no longer valid. Reconnect in Settings.")
                }
                403 -> {
                    if (err.message.contains("scope", ignoreCase = true) && !settings.hasCoreScopes()) {
                        settings.markNeedsReconnect()
                        throw SpotifyScopeException()
                    }
                    throw ApiException(403, forbiddenMessage(err.message))
                }
                400 -> throw ApiException(400, "Spotify rejected the request: ${err.message}")
                404 -> throw ApiException(404, "Spotify couldn't find that item (it may have been removed).")
                else -> throw ApiException(res.code, "Spotify error ${res.code}: ${err.message}")
            }
        }
    }

    private fun record(where: String, code: Int, message: String) {
        settings.lastSpotifyError = "$where → $code: $message"
    }

    private data class SpotifyError(val message: String, val reason: String?)

    private fun parseError(body: String): SpotifyError = try {
        val e = parseJson(body).obj()?.obj("error")
        SpotifyError(e?.str("message") ?: body.take(200), e?.str("reason"))
    } catch (e: Exception) {
        SpotifyError(body.take(200), null)
    }

    companion object {
        const val MAX_LIBRARY_URIS = 40

        fun forbiddenMessage(spotifyMessage: String) =
            "Spotify refused the request (403: $spotifyMessage). Likely causes: your Spotify account isn't the app owner " +
                "or on the app's User Management list; the app owner's Spotify Premium has lapsed; or a permission is missing " +
                "(reconnect in Settings)."
    }
}
