package io.github.ffx271.cdcat.work

import android.util.Log
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.PhotoStore
import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.logic.Clues
import io.github.ffx271.cdcat.logic.PhotoMatcher
import io.github.ffx271.cdcat.logic.TextClues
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
    private val photos: PhotoStore,
    private val reader: PhotoReader,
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
                for ((i, item) in scanned.withIndex()) {
                    _activity.value = "Identifying CD ${i + 1} of ${scanned.size}"
                    when (guard(item) { lookup(item) }) {
                        Outcome.DONE -> progressed = true
                        Outcome.RETRY -> retryLater = true
                        Outcome.BLOCKED, Outcome.PAUSED -> {}
                    }
                }

                val spotifyWork = confirmed + picked
                // Spotify work waits while Spotify is disconnected (Home shows a prompt) or paused
                // because Spotify asked us to stop (quota) or wait (rate limit).
                val spotifyReady = spotifyWork.isNotEmpty() && settings.spotifyConnected && !settings.spotifyPaused
                if (spotifyReady && loadLibrary()) {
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
                } else if (spotifyReady) {
                    // Couldn't read the library: a temporary problem unless Spotify paused us.
                    if (!settings.spotifyPaused && settings.spotifyConnected) retryLater = true
                }
                if (!progressed) break
            }
        } finally {
            _activity.value = null
        }
        return retryLater
    }

    /** Loads the saved-albums index; false if Spotify work should stop for this pass. */
    private suspend fun loadLibrary(): Boolean = try {
        ensureLibrary()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: TransientException) {
        false
    } catch (e: SpotifyNotConnectedException) {
        false
    } catch (e: SpotifyQuotaException) {
        pauseFor(e)
        false
    } catch (e: SpotifyRateLimitException) {
        pauseFor(e)
        false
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
        if (item.isPhoto) return lookupPhoto(item)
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

    /** Barcode lookup (MusicBrainz, then Discogs if a token is set). */
    private suspend fun barcodeLookup(code: String): List<ReleaseInfo> {
        val mb = musicBrainz.lookup(code)
        if (mb.isNotEmpty()) return mb
        val token = settings.discogsToken ?: return emptyList()
        return discogs.lookup(code, token)
    }

    /**
     * A photographed record: use a barcode if one is visible, otherwise read the text (on the phone)
     * and search Discogs and MusicBrainz by catalogue number, label, artist and title.
     */
    private suspend fun lookupPhoto(item: Item) {
        val read = reader.read(item.photos)
        val clues = TextClues.extract(read.lines)

        var releases = emptyList<ReleaseInfo>()
        if (read.barcode != null) releases = barcodeLookup(read.barcode)
        if (releases.isEmpty() && !clues.isEmpty) releases = searchByClues(clues)

        store.update(item.barcode) {
            val base = it.copy(detectedBarcode = read.barcode, readText = clues.summary())
            if (releases.isEmpty()) {
                base.copy(
                    status = Status.LOOKUP_FAILED,
                    note = "Couldn't identify this record from the photos. " + clues.summary() +
                        if (settings.discogsToken == null) " Adding a Discogs token in Settings helps a lot with vinyl." else "",
                )
            } else {
                base.copy(status = Status.AWAITING_CONFIRM, releases = releases, selectedRelease = 0, note = null, error = null)
            }
        }
    }

    /** Discogs first (best coverage of vintage US vinyl), then MusicBrainz; ranked against the clues. */
    private suspend fun searchByClues(clues: Clues): List<ReleaseInfo> {
        val found = LinkedHashMap<String, ReleaseInfo>()
        fun addAll(list: List<ReleaseInfo>) = list.forEach { found.putIfAbsent(it.source + ":" + it.id, it) }
        fun haveStrongMatch() = PhotoMatcher.rank(found.values.toList(), clues).firstOrNull()?.let { (it.photoScore ?: 0.0) >= 0.75 } == true

        val token = settings.discogsToken
        if (token != null) {
            for (cat in clues.catalogNumbers.take(3)) {
                var hits = discogs.search(mapOf("catno" to cat, "format" to "Vinyl"), token)
                // Catalogue numbers are stored with spaces or hyphens; try the other form if needed.
                if (hits.isEmpty() && cat.contains(' ')) hits = discogs.search(mapOf("catno" to cat.replaceFirst(' ', '-'), "format" to "Vinyl"), token)
                addAll(hits)
                if (haveStrongMatch()) break
            }
            if (!haveStrongMatch()) {
                for (q in clues.queries().take(2)) {
                    addAll(discogs.search(mapOf("q" to q, "format" to "Vinyl"), token))
                    if (haveStrongMatch()) break
                }
            }
        }
        if (!haveStrongMatch()) {
            for (cat in clues.catalogNumbers.take(2)) {
                addAll(musicBrainz.search("catno:\"${musicBrainz.escape(cat)}\""))
                if (haveStrongMatch()) break
            }
        }
        if (!haveStrongMatch() && clues.titleLines.size >= 2) {
            val a = musicBrainz.escape(clues.titleLines[0])
            val b = musicBrainz.escape(clues.titleLines[1])
            if (a.isNotBlank() && b.isNotBlank()) {
                addAll(musicBrainz.search("(release:($a) AND artist:($b)) OR (release:($b) AND artist:($a))"))
            }
        }

        val ranked = PhotoMatcher.rank(found.values.toList(), clues)
        // Track count helps Spotify matching; Discogs search results don't include it, so fetch it for the top one.
        val top = ranked.firstOrNull()
        if (top != null && top.source == "Discogs" && top.trackCount == null && token != null) {
            val tracks = discogs.trackCount(top.id, token)
            return listOf(top.copy(trackCount = tracks)) + ranked.drop(1)
        }
        return ranked
    }

    /** Photos are only kept until the record is handled. */
    private suspend fun dropPhotos(barcode: String) {
        val item = store.get(barcode) ?: return
        if (item.photos.isEmpty()) return
        photos.delete(item.photos)
        store.update(barcode) { it.copy(photos = emptyList()) }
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
            dropPhotos(item.barcode)
            return
        }

        val found = LinkedHashMap<String, SpotifyCandidate>()

        // 1. Barcode search, confirmed against the album's own UPC.
        for (variant in item.upc?.let { Barcodes.variants(it) }.orEmpty()) {
            if (found.isNotEmpty()) break // the first form already found the album(s)
            for (hit in spotify.searchAlbums("upc:$variant").take(3)) {
                val verified = Barcodes.same(spotify.albumUpc(hit.id), item.barcode)
                found[hit.id] = Matcher.score(cd, hit.copy(upcVerified = verified), item.isVinyl)
                if (verified) {
                    saveOrSkip(item.barcode, found.getValue(hit.id))
                    return
                }
            }
        }

        // 2. Text searches.
        // Stop as soon as there's a near-certain match, to keep within Spotify's request quota.
        for (q in Matcher.queries(cd)) {
            if (Matcher.decide(cd, found.values.toList(), item.isVinyl) is Matcher.Decision.Auto) break
            for (hit in spotify.searchAlbums(q)) {
                if (!found.containsKey(hit.id)) found[hit.id] = Matcher.score(cd, hit, item.isVinyl)
            }
        }

        when (val d = Matcher.decide(cd, found.values.toList(), item.isVinyl)) {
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
            dropPhotos(barcode)
            return
        }
        spotify.saveToLibrary(listOf(album.uri))
        lib?.add(LibraryIndex.Entry(album.id, album.name, album.artists))
        store.update(barcode) {
            it.copy(status = Status.SAVED, chosen = album, candidates = emptyList(), note = null, error = null)
        }
        dropPhotos(barcode)
    }

    private companion object {
        const val TAG = "cdcat"
    }
}
