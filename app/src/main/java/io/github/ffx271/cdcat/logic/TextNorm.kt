package io.github.ffx271.cdcat.logic

import java.text.Normalizer

/** Text normalisation and fuzzy comparison for album titles and artist names. */
object TextNorm {

    private val diacritics = Regex("\\p{Mn}+")
    private val nonAlnum = Regex("[^a-z0-9]+")
    private val discogsSuffix = Regex("\\s*\\(\\d+\\)$|\\*$")

    private val editionWords = Regex(
        "\\b(remaster(ed)?|remix(ed)?|deluxe|expanded|anniversary|edition|reissue|bonus|" +
            "special|collector'?s|mono|stereo|version|legacy|bicentennial)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val bracketed = Regex("\\s*[(\\[][^)\\]]*[)\\]]")
    private val dashSuffix = Regex("\\s+[-\u2013\u2014]\\s+([^-\u2013\u2014]+)$")

    private val stopWords = setOf(
        "the", "a", "an", "and", "of", "in", "no", "nos", "op", "vol", "volume", "cd", "disc",
    )

    fun normalize(s: String): String {
        val decomposed = Normalizer.normalize(s, Normalizer.Form.NFD)
        return diacritics.replace(decomposed, "")
            .lowercase()
            .replace("&", " and ")
            .replace("'", "")
            .replace("\u2019", "")
            .let { nonAlnum.replace(it, " ") }
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    fun cleanArtist(s: String): String = discogsSuffix.replace(s.trim(), "").trim()

    fun hasEditionMarker(title: String): Boolean = editionWords.containsMatchIn(title)

    /**
     * Strips edition decorations: "Rumours (Super Deluxe)" -> "Rumours",
     * "Abbey Road - Remastered 2009" -> "Abbey Road". Brackets without edition words are kept.
     */
    fun coreTitle(title: String): String {
        var t = title
        t = bracketed.replace(t) { m -> if (editionWords.containsMatchIn(m.value)) "" else m.value }
        val dash = dashSuffix.find(t)
        if (dash != null && editionWords.containsMatchIn(dash.groupValues[1])) {
            t = t.substring(0, dash.range.first)
        }
        return t.trim().ifBlank { title.trim() }
    }

    fun tokens(s: String): Set<String> {
        val all = normalize(s).split(' ').filter { it.isNotBlank() }
        val meaningful = all.filter { it !in stopWords }
        return (if (meaningful.isNotEmpty()) meaningful else all).toSet()
    }

    /** Similarity of two token sets in [0,1]: the better of Dice overlap and (discounted) containment. */
    private fun tokenSim(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.intersect(b).size.toDouble()
        val dice = 2 * inter / (a.size + b.size)
        val containment = inter / minOf(a.size, b.size)
        return maxOf(dice, 0.9 * containment)
    }

    fun titleSim(a: String, b: String): Double {
        val ca = coreTitle(a)
        val cb = coreTitle(b)
        if (normalize(ca) == normalize(cb)) return 1.0
        return tokenSim(tokens(ca), tokens(cb))
    }

    fun artistSim(a: String, b: String): Double {
        val na = normalize(cleanArtist(a)).removePrefix("the ")
        val nb = normalize(cleanArtist(b)).removePrefix("the ")
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        return tokenSim(tokens(na), tokens(nb))
    }

    /** Best match between any artist on one side and any on the other. */
    fun artistSim(a: List<String>, b: List<String>): Double {
        var best = 0.0
        for (x in a) for (y in b) best = maxOf(best, artistSim(x, y))
        return best
    }
}
