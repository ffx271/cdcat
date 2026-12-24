package io.github.ffx271.cdcat.net

import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.logic.Barcodes
import io.github.ffx271.cdcat.logic.TextNorm
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** Fallback barcode lookup against Discogs; needs a personal access token. */
class Discogs {

    private val limiter = RateLimiter(1100)

    suspend fun lookup(canonicalBarcode: String, token: String): List<ReleaseInfo> {
        val results = mutableListOf<JsonObject>()
        for (variant in Barcodes.variants(canonicalBarcode)) {
            val url = "https://api.discogs.com/database/search".toHttpUrl().newBuilder()
                .addQueryParameter("barcode", variant)
                .addQueryParameter("type", "release")
                .addQueryParameter("per_page", "5")
                .build()
            val body = get(url.toString(), token) ?: continue
            results += parseJson(body).obj()?.arr("results")?.objects().orEmpty()
            if (results.isNotEmpty()) break
        }
        val releases = results.distinctBy { it.str("id") }.take(3).map { toRelease(it) }
        // Search results lack track counts; fetch them for the top result only.
        return releases.mapIndexed { i, r -> if (i == 0) r.copy(trackCount = trackCount(r.id, token)) else r }
    }

    /**
     * General release search, e.g. `catno` + `format=Vinyl`, or free text `q`. Returns up to [limit] releases
     * (without track counts; see [trackCount]).
     */
    suspend fun search(params: Map<String, String>, token: String, limit: Int = 5): List<ReleaseInfo> {
        val builder = "https://api.discogs.com/database/search".toHttpUrl().newBuilder()
            .addQueryParameter("type", "release")
            .addQueryParameter("per_page", limit.toString())
        params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        val body = get(builder.build().toString(), token) ?: return emptyList()
        return parseJson(body).obj()?.arr("results")?.objects().orEmpty()
            .distinctBy { it.str("id") }
            .map { toRelease(it) }
    }

    suspend fun trackCount(id: String, token: String): Int? {
        val body = get("https://api.discogs.com/releases/$id", token) ?: return null
        val tracks = parseJson(body).obj()?.arr("tracklist")?.objects() ?: return null
        return tracks.count { (it.str("type_") ?: "track") == "track" }.takeIf { it > 0 }
    }

    private suspend fun get(url: String, token: String): String? {
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Discogs token=$token")
            .build()
        val res = limiter.run { execute(request) }
        return when {
            res.code == 200 -> res.body
            res.code == 404 -> null
            res.code == 401 || res.code == 403 -> throw ApiException(res.code, "Discogs rejected the token; check it in Settings")
            res.code == 429 || res.code >= 500 -> throw TransientException("Discogs busy (${res.code})")
            else -> throw ApiException(res.code, "Discogs returned ${res.code}")
        }
    }

    private fun toRelease(r: JsonObject): ReleaseInfo {
        // Discogs titles look like "Artist - Title".
        val full = r.str("title").orEmpty()
        val artist = full.substringBefore(" - ", "").trim()
        val title = if (full.contains(" - ")) full.substringAfter(" - ").trim() else full
        val labels = r.arr("label")?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
        val formats = r.arr("format")?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
        return ReleaseInfo(
            source = "Discogs",
            id = r.str("id").orEmpty(),
            title = title,
            artists = if (artist.isBlank()) emptyList() else listOf(TextNorm.cleanArtist(artist)),
            year = r.str("year")?.toIntOrNull(),
            country = r.str("country"),
            label = labels.firstOrNull(),
            catalogNumber = r.str("catno")?.takeIf { it.isNotBlank() && it != "none" },
            format = formats.take(3).joinToString(", ").ifBlank { null },
            coverUrl = r.str("cover_image")?.takeIf { it.isNotBlank() && !it.endsWith("spacer.gif") },
            altCoverUrl = r.str("thumb")?.takeIf { it.isNotBlank() },
            masterId = r.str("master_id")?.takeIf { it.isNotBlank() && it != "0" }?.let { "discogs-master:$it" },
        )
    }
}
