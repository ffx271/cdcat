package io.github.ffx271.cdcat.logic

/** One line of text recognised in a photo. [height] is the text height in pixels; [photo] 0 = front, 1 = back. */
data class OcrLine(val text: String, val height: Int, val photo: Int)

/** What could be read from a record's photos that helps identify it. */
data class Clues(
    /** Likely catalogue numbers, best first, as printed (e.g. "CL 1355"). */
    val catalogNumbers: List<String>,
    /** Record labels recognised from a known list (e.g. "Columbia"). */
    val labels: List<String>,
    /** Prominent lines from the front cover, largest first: usually the artist and title. */
    val titleLines: List<String>,
    /** Every normalised word that was read, for scoring candidates. */
    val tokens: Set<String>,
) {
    val isEmpty: Boolean get() = catalogNumbers.isEmpty() && titleLines.isEmpty()

    /** Free-text searches to try, most specific first. */
    fun queries(): List<String> {
        val out = LinkedHashSet<String>()
        if (titleLines.size >= 2) out += "${titleLines[0]} ${titleLines[1]}"
        titleLines.firstOrNull()?.let { out += it }
        if (titleLines.size >= 3) out += "${titleLines[0]} ${titleLines[2]}"
        return out.toList()
    }

    /** Short human-readable summary of what was read, for the follow-up list. */
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (catalogNumbers.isNotEmpty()) parts += "catalogue no. " + catalogNumbers.take(2).joinToString(" / ")
        if (labels.isNotEmpty()) parts += labels.take(2).joinToString(", ")
        if (titleLines.isNotEmpty()) parts += "\u201c" + titleLines.take(2).joinToString(" \u2013 ") + "\u201d"
        return if (parts.isEmpty()) "No readable text found." else "Read: " + parts.joinToString("; ")
    }
}

/** Turns OCR output from a sleeve's front and back into [Clues]. */
object TextClues {

    // Prefix letters, optional separator, digits, optional short suffix: CL 1355, LPM-1254, BST 84003, SD 1361, ST-2047.
    private val catnoPattern = Regex("\\b([A-Z]{1,6})[ .\\-]?(\\d{2,6})(?:[ \\-]?([A-Z]{1,2}))?\\b")

    /** Prefixes that look like catalogue numbers but aren't (sides, speeds, opus numbers, addresses...). */
    private val notCatnoPrefixes = setOf(
        "SIDE", "LP", "RPM", "NO", "NR", "NOS", "VOL", "OP", "OPUS", "BWV", "K", "KV", "HOB", "D", "RV", "WOO",
        "TRACK", "PART", "ACT", "SCENE", "BAND", "CUT", "PHONE", "TEL", "ZIP", "BOX", "ROOM", "SUITE", "FORM",
        "AGE", "PAGE", "PP", "P", "C", "CA", "AD", "BC", "AM", "PM", "MIN", "SEC", "HZ", "KHZ", "DB", "N", "S", "E", "W",
        "AVE", "ST", "RD", "NY", "CA", "USA", "INC", "CO", "LTD", "MCMLX", "MCMLXX",
    )

    /** Real prefixes that collide with words above when standing alone; keep them when the number is long. */
    private val shortButValid = setOf("ST", "S", "D", "P", "C")

    private val noisePhrases = listOf(
        "STEREO", "MONO", "MONAURAL", "HIGH FIDELITY", "HI-FI", "HI FI", "LONG PLAYING", "MICROGROOVE", "33 1/3", "33\u2153",
        "RPM", "LIVING STEREO", "360 SOUND", "GUARANTEED HIGH FIDELITY", "FULL DIMENSIONAL", "STEREOPHONIC", "QUADRAPHONIC",
        "ALL RIGHTS RESERVED", "MANUFACTURED BY", "PRINTED IN", "MADE IN", "SIDE ONE", "SIDE TWO", "SIDE 1", "SIDE 2",
        "UNAUTHORIZED", "WARNING", "COPYRIGHT", "DISTRIBUTED BY",
    )

    /** Record labels common on US-issued LPs. Matched as whole words, case-insensitively. */
    val knownLabels: List<String> = listOf(
        "Columbia", "Columbia Masterworks", "Masterworks", "Odyssey", "Harmony", "Epic", "CBS",
        "RCA Victor", "RCA Red Seal", "Red Seal", "RCA Camden", "Camden", "RCA",
        "Capitol", "Angel", "Seraphim", "EMI", "Decca", "London", "Coral", "Brunswick", "Vocalion", "MCA",
        "Mercury", "Mercury Living Presence", "Philips", "Fontana", "Smash", "Limelight", "Wing",
        "Deutsche Grammophon", "Archiv", "Polydor", "Verve", "MGM",
        "Atlantic", "Atco", "Stax", "Volt", "Elektra", "Nonesuch", "Asylum", "Reprise", "Warner Bros", "Warner Brothers",
        "Motown", "Tamla", "Gordy", "Soul",
        "Blue Note", "Impulse", "Prestige", "Riverside", "Contemporary", "Pacific Jazz", "World Pacific", "Fantasy",
        "Milestone", "Pablo", "Savoy", "Argo", "Cadet", "Chess", "Checker", "Bethlehem", "Roost", "Roulette",
        "Vanguard", "Vox", "Turnabout", "Westminster", "Everest", "Command", "Audio Fidelity", "Monitor", "Folkways",
        "Dot", "Liberty", "Imperial", "United Artists", "ABC", "ABC Paramount", "Kapp", "Cameo", "Parkway",
        "Vee Jay", "Vee-Jay", "Scepter", "Wand", "Jubilee", "King", "Federal", "Specialty", "Sun", "Bell", "Buddah",
        "A&M", "Arista", "Philadelphia International", "Casablanca", "Ode", "Dunhill", "Sire", "Chrysalis",
        "Jay Jay", "Polkaland", "Dana", "Bel-Aire", "Stas", "Chicago Polkas",
    )
    private val labelPatterns = knownLabels.distinct().map { it to Regex("\\b" + Regex.escape(it) + "\\b", RegexOption.IGNORE_CASE) }

    fun extract(lines: List<OcrLine>): Clues {
        val clean = lines.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
        val allText = clean.joinToString("\n") { it.text }

        // Catalogue numbers: count occurrences; the back cover (and spine) is where they're printed most reliably.
        val catScores = LinkedHashMap<String, Pair<String, Double>>()
        for (line in clean) {
            for (m in catnoPattern.findAll(line.text.uppercase())) {
                val prefix = m.groupValues[1]
                val digits = m.groupValues[2]
                if (!looksLikeCatno(prefix, digits)) continue
                val printed = buildString {
                    append(prefix).append(' ').append(digits)
                    if (m.groupValues[3].isNotEmpty()) append(' ').append(m.groupValues[3])
                }
                val key = normalizeCatno(prefix + digits)
                val weight = (if (line.photo == 1) 1.5 else 1.0) + (if (prefix.length >= 2) 0.5 else 0.0)
                val prev = catScores[key]
                catScores[key] = (prev?.first ?: printed) to ((prev?.second ?: 0.0) + weight)
            }
        }
        val catalogNumbers = catScores.values.sortedByDescending { it.second }.map { it.first }.take(4)

        val labels = labelPatterns.filter { (_, re) -> re.containsMatchIn(allText) }.map { it.first }
            // Prefer the most specific name ("RCA Victor" over "RCA").
            .let { found -> found.filter { l -> found.none { o -> o != l && o.contains(l, ignoreCase = true) } } }

        val labelWords = knownLabels.map { it.uppercase() }.toSet()
        val titleLines = clean
            .filter { it.photo == 0 }
            .sortedByDescending { it.height }
            .map { it.text.replace(Regex("\\s+"), " ") }
            .filter { isTitleCandidate(it, labelWords, catnoPattern) }
            .distinctBy { TextNorm.normalize(it) }
            .take(4)

        val tokens = clean.flatMap { TextNorm.tokens(it.text) }.toSet()
        return Clues(catalogNumbers, labels, titleLines, tokens)
    }

    private fun looksLikeCatno(prefix: String, digits: String): Boolean {
        if (prefix in notCatnoPrefixes && !(prefix in shortButValid && digits.length >= 4)) return false
        // Years ("1965") with a one-letter prefix are copyright/phonogram dates, not catalogue numbers.
        if (digits.length == 4 && (digits.startsWith("19") || digits.startsWith("20")) && prefix.length <= 1) return false
        if (prefix.length == 1 && digits.length < 3) return false
        return true
    }

    private fun isTitleCandidate(text: String, labelWords: Set<String>, catno: Regex): Boolean {
        val letters = text.count { it.isLetter() }
        if (letters < 2 || text.length > 60) return false
        val upper = text.uppercase()
        if (upper in labelWords) return false
        if (noisePhrases.any { upper == it || (upper.length <= it.length + 4 && upper.contains(it)) }) return false
        // A line that's only a catalogue number isn't a title.
        val stripped = catno.replace(upper, "").trim()
        if (stripped.count { it.isLetter() } < 2) return false
        return true
    }

    /** "CL-1355", "cl 1355" and "CL1355" all compare equal. */
    fun normalizeCatno(s: String): String = s.uppercase().filter { it.isLetterOrDigit() }
}
