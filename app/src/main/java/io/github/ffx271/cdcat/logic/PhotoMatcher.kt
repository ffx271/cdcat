package io.github.ffx271.cdcat.logic

import io.github.ffx271.cdcat.data.ReleaseInfo

/** Ranks releases found by searching against what was read from a record's photos. */
object PhotoMatcher {

    const val MIN_SCORE = 0.15
    const val MAX_CANDIDATES = 5

    /**
     * 0..1. A matching catalogue number is the strongest evidence; then the label,
     * then how many of the release's title and artist words appear on the sleeve.
     */
    fun score(release: ReleaseInfo, clues: Clues): Double {
        var s = 0.0
        val cat = release.catalogNumber?.let { TextClues.normalizeCatno(it) }.orEmpty()
        if (cat.length >= 3 && clues.catalogNumbers.any { catMatches(TextClues.normalizeCatno(it), cat) }) s += 0.5

        val label = release.label?.let { TextNorm.normalize(it) }.orEmpty()
        if (label.isNotEmpty() && (clues.labels.any { TextNorm.normalize(it) == label || label.startsWith(TextNorm.normalize(it)) } ||
                TextNorm.tokens(label).let { it.isNotEmpty() && clues.tokens.containsAll(it) })
        ) {
            s += 0.15
        }

        s += 0.2 * coverage(TextNorm.tokens(TextNorm.coreTitle(release.title)), clues.tokens)
        s += 0.15 * release.artists.maxOfOrNull { coverage(TextNorm.tokens(TextNorm.cleanArtist(it)), clues.tokens) }.let { it ?: 0.0 }

        val format = release.format.orEmpty()
        when {
            format.contains("vinyl", ignoreCase = true) || format.contains("LP") || format.contains("Box Set", ignoreCase = true) -> s += 0.05
            format.contains("CD", ignoreCase = false) || format.contains("Cassette", ignoreCase = true) -> s -= 0.1
        }
        return s.coerceIn(0.0, 1.0)
    }

    /** Best candidates first, without near-duplicates, scored and filtered. */
    fun rank(releases: List<ReleaseInfo>, clues: Clues): List<ReleaseInfo> =
        releases
            .map { it.copy(photoScore = score(it, clues)) }
            .filter { (it.photoScore ?: 0.0) >= MIN_SCORE }
            .sortedByDescending { it.photoScore }
            .distinctBy { listOf(TextNorm.normalize(it.title), TextNorm.normalize(it.artistDisplay), it.catalogNumber?.let(TextClues::normalizeCatno), it.year) }
            .take(MAX_CANDIDATES)

    /** Exact, or one contains the other (OCR often drops or adds a suffix letter). */
    private fun catMatches(read: String, release: String): Boolean =
        read == release || (read.length >= 5 && release.length >= 5 && (read.contains(release) || release.contains(read)))

    private fun coverage(words: Set<String>, seen: Set<String>): Double =
        if (words.isEmpty()) 0.0 else words.count { it in seen }.toDouble() / words.size
}
