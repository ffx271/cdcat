package io.github.ffx271.cdcat.work

import android.util.Log
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.ItemStore
import io.github.ffx271.cdcat.data.Settings
import io.github.ffx271.cdcat.data.SpotifyCandidate
import io.github.ffx271.cdcat.data.Status
import io.github.ffx271.cdcat.logic.Barcodes
import io.github.ffx271.cdcat.logic.LibraryIndex
import io.github.ffx271.cdcat.logic.Matcher
import io.github.ffx271.cdcat.net.ApiException
import io.github.ffx271.cdcat.net.Discogs
import io.github.ffx271.cdcat.net.MusicBrainz
import io.github.ffx271.cdcat.net.SpotifyApi
import io.github.ffx271.cdcat.net.SpotifyNotConnectedException
import io.github.ffx271.cdcat.net.SpotifyQuotaException
import io.github.ffx271.cdcat.net.SpotifyRateLimitException
import io.github.ffx271.cdcat.net.TransientException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Moves items through the pipeline. Runs in the background (see [ProcessWorker]).
 * Each pass handles every item waiting for a step; returns true if something should be retried later.
 */
class Processor(
    private val store: ItemStore,
    private val settings: Settings,
    private val musicBrainz: MusicBrainz,
    private val discogs: Discogs,
    private val spotify: SpotifyApi,
    /** Schedules another background run after a delay (used when Spotify asks us to wait). */
    private val scheduleResume: (delayMs: Long) -> Unit,
) {
    private val _activity = MutableStateFlow<String?>(null)
    /** Short description of what the background processor is doing right now. */
    val activity: StateFlow<String?> = _activity.asStateFlow()

    private var library: LibraryIndex? = null
    private var libraryLoadedAt = 0L

    suspend fun runAll(): Boolean {
        var retryLater = false
        try {
            // Loop so that items added while we work are picked up in the same run.
            while (true) {
                val items = store.items.value
                val scanned = items.filter { it.status == Status.SCANNED && it.error == null }
                val confirmed = items.filter { it.status == Status.CONFIRMED && it.error == null }
                val picked = items.filter { it.status == Status.PICKED && it.error == null }
                if (scanned.isEmpty() && confirmed.isEmpty() && picked.isEmpty()) break

                var progressed = false
                scanned.forEachIndexed { i, item ->
                    _activity.value = "Identifying CD ${i + 1} of ${scanned.size}"
                    when (guard(item) { lookup(item) }) {
                        Outcome.DONE -> progressed = true
                        Outcome.RETRY -> retryLater = true
                        Outcome.BLOCKED, Outcome.PAUSED -> {}
                    }
                }
                val spotifyWork = confirmed + picked
                if (spotifyWork.isNotEmpty()) {
                    if (!settings.spotifyConnected) {
                        // Wait quietly; the app shows a "connect Spotify" prompt.
                        if (!progressed) break
                        continue
                    }
                    if (settings.spotifyPaused) {
                        // Spotify asked us to stop (quota) or wait (rate limit); see Home screen.
                        if (!progressed) break
                        continue
                    }
                    try {
                        ensureLibrary()
                    } catch (e: TransientException) {
                        retryLater = true
                        break
                    } catch (e: SpotifyNotConnectedException) {
                        break
                    } catch (e: SpotifyQuotaException) {
                        pauseFor(e)
                        break
                    } catch (e: SpotifyRateLimitException) {
                        pauseFor(e)
                        break
                    }
                    for ((i, item) in spotifyWork.withIndex()) {
                        _activity.value = "Matching on Spotify ${i + 1} of ${spotifyWork.size}"
                        val outcome = guard(item) {
                            if (item.status == Status.CONFIRMED) match(item) else saveChosen(item)
                        }
                        when (outcome) {
                            Outcome.DONE -> progressed = true
                            Outcome.RETRY -> retryLater = true
                            Outcome.BLOCKED -> {}
                            Outcome.PAUSED -> break
                        }
                    }
                    if (settings.spotifyPaused) break
                }
                if (!progressed) break
                        continue
                    }
                    try {
                        ensureLibrary()
                    } catch (e: TransientException) {
                        retryLater = true
                        break
                    } catch (e: SpotifyNotConnectedException) {
                        break
                    }
                    spotifyWork.forEachIndexed { i, item ->
                        _activity.value = "Matching on Spotify ${i + 1} of ${spotifyWork.size}"
                        val outcome = guard(item) {
                            if (item.status == Status.CONFIRMED) match(item) else saveChosen(item)
                        }
                        when (outcome) {
                            Outcome.DONE -> progressed = true
                            Outcome.RETRY -> retryLater = true
                            Outcome.BLOCKED -> {}
                        }
                    }
                }
                if (!progressed) break
            }
        } finally {
            _activity.value = null
        }
        return retryLater
    }

    private enum class Outcome { DONE, RETRY, BLOCKED, PAUSED }

    /** Quota used up: stop calling Spotify until the user resumes. No automatic retry. */
    private fun pauseFor(e: SpotifyQuotaException) {
        settings.pauseSpotify(Long.MAX_VALUE, e.message ?: "Spotify quota used up")
    }

    /** Rate limited with a long Retry-After: pause and schedule a run for when it expires. */
    private fun pauseFor(e: SpotifyRateLimitException) {
        val ms = e.retryAfterSeconds * 1000
        settings.pauseSpotify(System.currentTimeMillis() + ms, e.message ?: "Spotify rate limit")
        scheduleResume(ms + 5_000)
    }

    /** Runs one step for one item, turning errors into item state rather than failing the whole run. */
    private suspend fun guard(item: Item, step: suspend () -> Unit): Outcome = try {
        step()
        Outcome.DONE
    } catch (e: CancellationException) {
        throw e
    } catch (e: TransientException) {
        Log.w(TAG, "Transient failure for ${item.barcode}", e)
        Outcome.RETRY
    } catch (e: SpotifyNotConnectedException) {
        Outcome.BLOCKED
    } catch (e: SpotifyQuotaException) {
        pauseFor(e)
        Outcome.PAUSED
    } catch (e: SpotifyRateLimitException) {
        pauseFor(e)
        Outcome.PAUSED
    } catch (e: Exception) {
        Log.e(TAG, "Failure for ${item.barcode}", e)
        store.update(item.barcode) { it.copy(error = e.message ?: e.javaClass.simpleName) }
        Outcome.BLOCKED
    }

    private suspend fun lookup(item: Item) {
        var releases = musicBrainz.lookup(item.barcode)
        var note: String? = null
        if (releases.isEmpty()) {
            val token = settings.discogsToken
            if (token != null) {
                releases = discogs.lookup(item.barcode, token)
            } else {
                note = "Not in MusicBrainz. Add a Discogs token in Settings for a second lookup."
            }
        }
        store.update(item.barcode) {
            if (releases.isEmpty()) {
                it.copy(status = Status.LOOKUP_FAILED, note = note ?: "No release found for this barcode.")
            } else {
                it.copy(status = Status.AWAITING_CONFIRM, releases = releases, selectedRelease = 0, note = null, error = null)
            }
        }
    }

    private suspend fun ensureLibrary() {
        val stale = System.currentTimeMillis() - libraryLoadedAt > 30 * 60 * 1000
        if (library == null || stale) {
            _activity.value = "Reading your Spotify library"
            val albums = spotify.savedAlbums()
            library = albums?.let { LibraryIndex(it) }
            libraryLoadedAt = System.currentTimeMillis()
            if (albums == null) Log.w(TAG, "Listing saved albums is unavailable; only exact duplicates will be skipped")
        }
    }

    private suspend fun match(item: Item) {
        val cd = item.release ?: throw ApiException(0, "No release selected")

        // Skip if any edition of this album is already saved.
        library?.findEdition(cd.title, cd.artists)?.let { saved ->
            store.update(item.barcode) {
                it.copy(status = Status.ALREADY_SAVED, note = "Library already has “${saved.name}”", error = null)
            }
            return
        }

        val found = LinkedHashMap<String, SpotifyCandidate>()

        // 1. Barcode search, confirmed against the album's own UPC.
        for (variant in Barcodes.variants(item.barcode)) {
            if (found.isNotEmpty()) break // the first form already found the album(s)
            for (hit in spotify.searchAlbums("upc:$variant").take(3)) {
                val verified = Barcodes.same(spotify.albumUpc(hit.id), item.barcode)
                found[hit.id] = Matcher.score(cd, hit.copy(upcVerified = verified))
                if (verified) {
                    saveOrSkip(item.barcode, found.getValue(hit.id))
                    return
                }
            }
        }

        // 2. Text searches.
        // Stop as soon as there's a near-certain match, to keep within Spotify's request quota.
        for (q in Matcher.queries(cd)) {
            if (Matcher.decide(cd, found.values.toList()) is Matcher.Decision.Auto) break
            for (hit in spotify.searchAlbums(q)) {
                if (!found.containsKey(hit.id)) found[hit.id] = Matcher.score(cd, hit)
            }
        }

        when (val d = Matcher.decide(cd, found.values.toList())) {
            is Matcher.Decision.Auto -> saveOrSkip(item.barcode, d.candidate)
            is Matcher.Decision.Pick -> store.update(item.barcode) {
                it.copy(status = Status.NEEDS_PICK, candidates = d.candidates, error = null)
            }
            Matcher.Decision.None -> store.update(item.barcode) {
                it.copy(status = Status.NOT_ON_SPOTIFY, candidates = emptyList(), note = "No convincing match on Spotify.", error = null)
            }
        }
    }

    private suspend fun saveChosen(item: Item) {
        val chosen = item.chosen ?: throw ApiException(0, "No Spotify album chosen")
        saveOrSkip(item.barcode, chosen)
    }

    private suspend fun saveOrSkip(barcode: String, album: SpotifyCandidate) {
        val lib = library
        val other = lib?.findEdition(album.name, album.artists)
        val already = lib?.containsId(album.id) == true || other != null ||
            spotify.libraryContains(listOf(album.uri)).firstOrNull() == true
        if (already) {
            store.update(barcode) {
                it.copy(
                    status = Status.ALREADY_SAVED, chosen = album, candidates = emptyList(), error = null,
                    note = "Library already has “${other?.name ?: album.name}”",
                )
            }
            return
        }
        spotify.saveToLibrary(listOf(album.uri))
        lib?.add(LibraryIndex.Entry(album.id, album.name, album.artists))
        store.update(barcode) {
            it.copy(status = Status.SAVED, chosen = album, candidates = emptyList(), note = null, error = null)
        }
    }

    private companion object {
        const val TAG = "cdcat"
    }
}
