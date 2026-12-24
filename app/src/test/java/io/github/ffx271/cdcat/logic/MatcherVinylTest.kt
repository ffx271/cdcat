package io.github.ffx271.cdcat.logic

import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.data.SpotifyCandidate
import org.junit.Assert.assertTrue
import org.junit.Test

class MatcherVinylTest {
    private val lp = ReleaseInfo(source = "Discogs", id = "1", title = "Midnight On Maple Street",
        artists = listOf("The Harbor Lights Orchestra"), year = 1966, trackCount = 12, format = "Vinyl, LP")

    private fun cand(id: String, name: String, tracks: Int, date: String = "1966") =
        SpotifyCandidate(id = id, name = name, artists = listOf("The Harbor Lights Orchestra"), releaseDate = date, totalTracks = tracks)

    @Test
    fun reissueWithBonusTracksStillAutoMatchesForVinyl() {
        val c = Matcher.score(lp, cand("a", "Midnight On Maple Street", 14), vinyl = true)
        assertTrue(Matcher.decide(lp, listOf(c), vinyl = true) is Matcher.Decision.Auto)
        // The same album as a CD would need an exact track count.
        val cdScore = Matcher.score(lp, cand("a", "Midnight On Maple Street", 14))
        assertTrue(Matcher.decide(lp, listOf(cdScore)) is Matcher.Decision.Pick)
    }

    @Test
    fun originalPreferredOverRemasterForVinyl() {
        val orig = Matcher.score(lp, cand("o", "Midnight On Maple Street", 12), vinyl = true)
        val rem = Matcher.score(lp, cand("r", "Midnight On Maple Street (2015 Remaster)", 12, "2015"), vinyl = true)
        assertTrue(orig.score > rem.score)
    }
}
