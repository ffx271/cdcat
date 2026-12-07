package io.github.ffx271.cdcat.logic

import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.data.SpotifyCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatcherTest {

    private val rumoursCd = ReleaseInfo(
        source = "musicbrainz", id = "x", title = "Rumours",
        artists = listOf("Fleetwood Mac"), year = 1977, trackCount = 11,
    )

    private fun cand(id: String, name: String, artist: String, tracks: Int, date: String = "1977-02-04", upc: Boolean = false) =
        SpotifyCandidate(id = id, name = name, artists = listOf(artist), releaseDate = date, totalTracks = tracks, upcVerified = upc)

    private fun scoreAll(vararg c: SpotifyCandidate) = c.map { Matcher.score(rumoursCd, it) }

    @Test
    fun exactMatchClearlyAheadIsAutoAccepted() {
        val d = Matcher.decide(
            rumoursCd,
            scoreAll(
                cand("orig", "Rumours", "Fleetwood Mac", 11),
                cand("deluxe", "Rumours (Super Deluxe)", "Fleetwood Mac", 50, "2013-01-28"),
            ),
        )
        assertTrue(d is Matcher.Decision.Auto)
        assertEquals("orig", (d as Matcher.Decision.Auto).candidate.id)
    }

    @Test
    fun duplicateLookalikesGoToPickList() {
        val d = Matcher.decide(
            rumoursCd,
            scoreAll(
                cand("a", "Rumours", "Fleetwood Mac", 11),
                cand("b", "Rumours", "Fleetwood Mac", 11),
            ),
        )
        assertTrue(d is Matcher.Decision.Pick)
        assertEquals(2, (d as Matcher.Decision.Pick).candidates.size)
    }

    @Test
    fun originalEditionRanksAboveRemaster() {
        val d = Matcher.decide(
            rumoursCd,
            scoreAll(
                cand("remaster", "Rumours (2004 Remaster)", "Fleetwood Mac", 11, "2004-03-22"),
                cand("orig", "Rumours", "Fleetwood Mac", 11),
            ),
        )
        val first = when (d) {
            is Matcher.Decision.Auto -> d.candidate
            is Matcher.Decision.Pick -> d.candidates.first()
            Matcher.Decision.None -> null
        }
        assertEquals("orig", first?.id)
    }

    @Test
    fun verifiedUpcIsAlwaysAutoAccepted() {
        val d = Matcher.decide(rumoursCd, scoreAll(cand("v", "Something Else", "Other", 3, upc = true)))
        assertTrue(d is Matcher.Decision.Auto)
    }

    @Test
    fun unrelatedResultsMeanNotOnSpotify() {
        val d = Matcher.decide(rumoursCd, scoreAll(cand("t", "Thriller", "Michael Jackson", 9, "1982-11-30")))
        assertEquals(Matcher.Decision.None, d)
    }

    @Test
    fun fuzzyMatchIsNotAutoAccepted() {
        val cd = rumoursCd.copy(title = "Symphonies Nos. 5 & 7", artists = listOf("Ludwig van Beethoven", "Carlos Kleiber"), trackCount = 8)
        val c = Matcher.score(cd, cand("k", "Beethoven: Symphonies Nos. 5 & 7", "Carlos Kleiber", 8))
        val d = Matcher.decide(cd, listOf(c))
        assertTrue(d is Matcher.Decision.Pick)
    }

    @Test
    fun queriesIncludeTitleAndArtist() {
        val q = Matcher.queries(rumoursCd)
        assertTrue(q.contains("Rumours Fleetwood Mac"))
        assertTrue(q.contains("Rumours"))
    }

    @Test
    fun libraryIndexFindsOtherEditions() {
        val idx = LibraryIndex(listOf(LibraryIndex.Entry("r", "Rumours (2004 Remaster)", listOf("Fleetwood Mac"))))
        assertNotNull(idx.findEdition("Rumours", listOf("Fleetwood Mac")))
        assertNull(idx.findEdition("Rumours", listOf("Someone Else")))
        assertNull(idx.findEdition("Tusk", listOf("Fleetwood Mac")))
    }
}
