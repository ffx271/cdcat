package io.github.ffx271.cdcat.logic

import io.github.ffx271.cdcat.data.ReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses invented sleeve text (no real albums) shaped like typical 1950s–70s US LPs. */
class TextCluesTest {

    private val front = listOf(
        OcrLine("THE HARBOR LIGHTS ORCHESTRA", 60, 0),
        OcrLine("Midnight on Maple Street", 90, 0),
        OcrLine("STEREO", 40, 0),
        OcrLine("COLUMBIA", 30, 0),
        OcrLine("CS 9123", 20, 0),
    )
    private val back = listOf(
        OcrLine("CS 9123", 25, 1),
        OcrLine("Side One", 18, 1),
        OcrLine("1. Lantern Waltz (3:12)", 12, 1),
        OcrLine("Printed in U.S.A. \u00a9 1966 Columbia Records", 10, 1),
        OcrLine("Op. 64 No. 2", 12, 1),
        OcrLine("For information write Box 1234", 10, 1),
    )

    @Test
    fun catalogueNumberFoundAndYearsIgnored() {
        val c = TextClues.extract(front + back)
        assertEquals("CS 9123", c.catalogNumbers.first())
        assertTrue(c.catalogNumbers.none { it.contains("1966") })
        assertTrue(c.catalogNumbers.none { it.startsWith("OP") || it.startsWith("NO") || it.startsWith("BOX") })
    }

    @Test
    fun labelsRecognised() {
        val c = TextClues.extract(front + back)
        assertTrue("Columbia" in c.labels)
    }

    @Test
    fun titleLinesAreTheBigFrontText() {
        val c = TextClues.extract(front + back)
        assertEquals("Midnight on Maple Street", c.titleLines[0])
        assertEquals("THE HARBOR LIGHTS ORCHESTRA", c.titleLines[1])
        assertFalse(c.titleLines.contains("STEREO"))
        assertFalse(c.titleLines.contains("COLUMBIA"))
        assertFalse(c.titleLines.contains("CS 9123"))
        assertEquals("Midnight on Maple Street THE HARBOR LIGHTS ORCHESTRA", c.queries().first())
    }

    @Test
    fun separatorsDontMatter() {
        assertEquals(TextClues.normalizeCatno("LPM-1254"), TextClues.normalizeCatno("lpm 1254"))
        val c = TextClues.extract(listOf(OcrLine("ST-2047", 20, 1)))
        assertEquals("ST 2047", c.catalogNumbers.first())
    }

    @Test
    fun emptyWhenNothingReadable() {
        val c = TextClues.extract(listOf(OcrLine("~~", 10, 0)))
        assertTrue(c.isEmpty)
        assertEquals("No readable text found.", c.summary())
    }

    @Test
    fun matchingCatalogueNumberRanksFirst() {
        val clues = TextClues.extract(front + back)
        val right = ReleaseInfo(
            source = "Discogs", id = "1", title = "Midnight On Maple Street", artists = listOf("The Harbor Lights Orchestra"),
            label = "Columbia", catalogNumber = "CS 9123", format = "Vinyl, LP, Album",
        )
        val sameTitleCd = right.copy(id = "2", catalogNumber = "CK 40001", format = "CD, Album, Reissue")
        val unrelated = ReleaseInfo(source = "Discogs", id = "3", title = "Desert Songs", artists = listOf("Someone Else"), format = "Vinyl")
        val ranked = PhotoMatcher.rank(listOf(unrelated, sameTitleCd, right), clues)
        assertEquals("1", ranked.first().id)
        assertTrue((ranked.first().photoScore ?: 0.0) > 0.8)
        assertTrue(ranked.none { it.id == "3" })
    }
}
