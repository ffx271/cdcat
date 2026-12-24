package io.github.ffx271.cdcat.logic

import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.data.SpotifyCandidate
import kotlin.math.abs

/** Scores Spotify albums against an identified CD and decides whether a match is near-certain. */
object Matcher {

    const val MIN_CANDIDATE_SCORE = 0.40
    const val AUTO_SCORE = 0.90
    const val AUTO_MARGIN = 0.08
    const val MAX_PICK_CANDIDATES = 3

    sealed interface Decision {
        data class Auto(val candidate: SpotifyCandidate) : Decision
        data class Pick(val candidates: List<SpotifyCandidate>) : Decision
        data object None : Decision
    }

    data class Breakdown(val title: Double, val artist: Double, val tracks: Double, val year: Double, val total: Double)

    /**
     * [vinyl]: records are matched to the album rather than a specific digital edition, and track counts
     * are less reliable (CD-era reissues add bonus tracks), so they weigh less and need not be exact.
     */
    fun breakdown(cd: ReleaseInfo, c: SpotifyCandidate, vinyl: Boolean = false): Breakdown {
        val t = TextNorm.titleSim(cd.title, c.name)
        val a = if (cd.artists.isEmpty() || c.artists.isEmpty()) 0.5 else TextNorm.artistSim(cd.artists, c.artists)
        val tr = trackScore(cd.trackCount, c.totalTracks)
        val y = yearScore(cd.year, c.year)
        var total = if (vinyl) 0.55 * t + 0.30 * a + 0.10 * tr + 0.05 * y else 0.45 * t + 0.30 * a + 0.20 * tr + 0.05 * y
        // Prefer the edition closest to the CD: penalise remaster/deluxe labels on one side only.
        if (TextNorm.hasEditionMarker(cd.title) != TextNorm.hasEditionMarker(c.name)) total -= 0.06
        return Breakdown(t, a, tr, y, total.coerceIn(0.0, 1.0))
    }

    fun score(cd: ReleaseInfo, c: SpotifyCandidate, vinyl: Boolean = false): SpotifyCandidate =
        if (c.upcVerified) c.copy(score = 1.0) else c.copy(score = breakdown(cd, c, vinyl).total)

    fun trackScore(cdTracks: Int?, spTracks: Int?): Double {
        if (cdTracks == null || spTracks == null || cdTracks <= 0) return 0.5
        return when (abs(cdTracks - spTracks)) {
            0 -> 1.0
            1 -> 0.7
            2 -> 0.4
            else -> 0.0
        }
    }

    fun yearScore(cdYear: Int?, spYear: Int?): Double {
        if (cdYear == null || spYear == null) return 0.5
        return when (abs(cdYear - spYear)) {
            0 -> 1.0
            1 -> 0.7
            else -> 0.3
        }
    }

    /**
     * Auto-accept only when near-certain: verified UPC, or an exact-looking title/artist/track match
     * that is clearly ahead of the next candidate. Everything else is for the user to pick.
     */
    fun decide(cd: ReleaseInfo, scored: List<SpotifyCandidate>, vinyl: Boolean = false): Decision {
        val sorted = scored.distinctBy { it.id }.sortedByDescending { it.score }
        sorted.firstOrNull { it.upcVerified }?.let { return Decision.Auto(it) }
        val best = sorted.firstOrNull() ?: return Decision.None
        val second = sorted.getOrNull(1)
        val b = breakdown(cd, best, vinyl)
        val clearlyAhead = second == null || best.score - second.score >= AUTO_MARGIN
        val tracksOk = if (vinyl) {
            cd.trackCount == null || best.totalTracks == null || kotlin.math.abs(cd.trackCount - best.totalTracks) <= 2
        } else {
            cd.trackCount != null && cd.trackCount == best.totalTracks
        }
        if (best.score >= AUTO_SCORE && b.title >= 0.95 && b.artist >= 0.9 && tracksOk && clearlyAhead) {
            return Decision.Auto(best)
        }
        val plausible = sorted.filter { it.score >= MIN_CANDIDATE_SCORE }.take(MAX_PICK_CANDIDATES)
        return if (plausible.isEmpty()) Decision.None else Decision.Pick(plausible)
    }

    /** Spotify text searches to run for a CD, most specific first. */
    fun queries(cd: ReleaseInfo): List<String> {
        val title = searchable(TextNorm.coreTitle(cd.title), 8)
        val artists = cd.artists.map { searchable(TextNorm.cleanArtist(it), 5) }
            .filter { it.isNotBlank() && !it.equals("various artists", ignoreCase = true) }
        val out = LinkedHashSet<String>()
        val first = artists.firstOrNull()
        if (first != null) {
            out += "album:\"$title\" artist:\"$first\""
            out += "$title $first"
        }
        out += title
        // Classical CDs often list composer first and performers after; try those too.
        artists.drop(1).take(2).forEach { out += "$title $it" }
        // Long classical titles ("Symphony No. 5 in C minor, Op. 67 / ...") do better shortened.
        val short = searchable(title.substringBefore(":").substringBefore("/"), 5)
        if (short.isNotBlank() && short != title && first != null) out += "$short $first"
        return out.filter { it.isNotBlank() }
    }

    private fun searchable(s: String, maxWords: Int): String =
        s.replace("\"", " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(maxWords)
            .joinToString(" ")
}
