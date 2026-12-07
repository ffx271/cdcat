package io.github.ffx271.cdcat.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormTest {

    @Test
    fun normalizeStripsAccentsAndPunctuation() {
        assertEquals("bjork and sigur ros", TextNorm.normalize("Björk & Sigur Rós"))
        assertEquals("dont stop", TextNorm.normalize("Don't Stop!"))
    }

    @Test
    fun coreTitleStripsEditionDecorations() {
        assertEquals("Rumours", TextNorm.coreTitle("Rumours (Super Deluxe)"))
        assertEquals("Abbey Road", TextNorm.coreTitle("Abbey Road - Remastered 2009"))
        assertEquals("Hounds of Love (Live)", TextNorm.coreTitle("Hounds of Love (Live)"))
    }

    @Test
    fun editionMarkers() {
        assertTrue(TextNorm.hasEditionMarker("Rumours (2004 Remaster)"))
        assertFalse(TextNorm.hasEditionMarker("Rumours"))
    }

    @Test
    fun titleSimilarity() {
        assertEquals(1.0, TextNorm.titleSim("Rumours", "Rumours (2004 Remaster)"), 1e-9)
        assertTrue(TextNorm.titleSim("Symphonies Nos. 5 & 7", "Beethoven: Symphonies Nos. 5 & 7") >= 0.85)
        assertTrue(TextNorm.titleSim("Rumours", "Thriller") < 0.1)
    }

    @Test
    fun artistSimilarity() {
        assertEquals(1.0, TextNorm.artistSim("The Beatles", "Beatles"), 1e-9)
        assertTrue(TextNorm.artistSim("Beethoven", "Ludwig van Beethoven") >= 0.85)
        assertEquals(1.0, TextNorm.artistSim("Prince (2)", "Prince"), 1e-9)
        assertTrue(TextNorm.artistSim("Fleetwood Mac", "Michael Jackson") < 0.1)
    }
}
