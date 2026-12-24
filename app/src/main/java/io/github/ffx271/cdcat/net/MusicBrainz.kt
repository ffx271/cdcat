package io.github.ffx271.cdcat.net

import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.logic.Barcodes
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** Barcode lookups against MusicBrainz (free, no key; max ~1 request/second). */
class MusicBrainz {

    private val limiter = RateLimiter(1100)

    suspend fun lookup(canonicalBarcode: String): List<ReleaseInfo> {
        val variants = Barcodes.variants(canonicalBarcode)
        val query = variants.joinToString(" OR ") { "barcode:$it" }
        val url = "https://musicbrainz.org/ws/2/release".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("fmt", "json")
            .addQueryParameter("limit", "10")
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        val res = limiter.run { execute(request) }
        when {
            res.code == 503 || res.code == 429 -> throw TransientException("MusicBrainz busy (${res.code})")
            res.code >= 500 -> throw TransientException("MusicBrainz error ${res.code}")
            res.code != 200 -> throw ApiException(res.code, "MusicBrainz returned ${res.code}")
        }
        val releases = parseJson(res.body).obj()?.arr("releases")?.objects().orEmpty()
        return releases
            .filter { Barcodes.same(it.str("barcode"), canonicalBarcode) }
            .map { toRelease(it) }
            .distinctBy { listOf(it.title, it.artistDisplay, it.trackCount, it.year, it.catalogNumber) }
            .take(5)
    }

    /** Free-form release search (Lucene syntax), e.g. `catno:"CL 1355"`. */
    suspend fun search(query: String, limit: Int = 5): List<ReleaseInfo> {
        val url = "https://musicbrainz.org/ws/2/release".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("fmt", "json")
            .addQueryParameter("limit", limit.toString())
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        val res = limiter.run { execute(request) }
        when {
            res.code == 503 || res.code == 429 -> throw TransientException("MusicBrainz busy (${res.code})")
            res.code >= 500 -> throw TransientException("MusicBrainz error ${res.code}")
            res.code == 400 -> return emptyList() // query syntax MusicBrainz didn't like; just no results
            res.code != 200 -> throw ApiException(res.code, "MusicBrainz returned ${res.code}")
        }
        return parseJson(res.body).obj()?.arr("releases")?.objects().orEmpty().map { toRelease(it) }
    }

    /** Removes Lucene special characters so OCR text can go in a query safely. */
    fun escape(text: String): String = text.replace(Regex("[+\\-!(){}\\[\\]^\"~*?:\\\\/&|]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun toRelease(r: JsonObject): ReleaseInfo {
        val id = r.str("id").orEmpty()
        val artists = r.arr("artist-credit")?.objects()?.mapNotNull { credit ->
            credit.str("name") ?: credit.obj("artist")?.str("name")
        }.orEmpty()
        val labelInfo = r.arr("label-info")?.objects()?.firstOrNull()
        val media = r.arr("media")?.objects().orEmpty()
        val mediaTracks = media.mapNotNull { it.int("track-count") }
        val trackCount = if (mediaTracks.isNotEmpty()) mediaTracks.sum() else r.int("track-count")
        val releaseGroupId = r.obj("release-group")?.str("id")
        return ReleaseInfo(
            source = "MusicBrainz",
            id = id,
            title = r.str("title").orEmpty(),
            artists = artists,
            year = r.str("date")?.take(4)?.toIntOrNull(),
            country = r.str("country"),
            label = labelInfo?.obj("label")?.str("name"),
            catalogNumber = labelInfo?.str("catalog-number"),
            format = media.mapNotNull { it.str("format") }.distinct().joinToString(" + ").ifBlank { null },
            trackCount = trackCount,
            discCount = media.size.takeIf { it > 0 },
            coverUrl = "https://coverartarchive.org/release/$id/front-250",
            altCoverUrl = releaseGroupId?.let { "https://coverartarchive.org/release-group/$it/front-250" },
            masterId = releaseGroupId?.let { "mb-group:$it" },
        )
    }
}
