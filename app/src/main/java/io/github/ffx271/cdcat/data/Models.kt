package io.github.ffx271.cdcat.data

import kotlinx.serialization.Serializable

/**
 * Lifecycle of one scanned CD:
 * SCANNED -> AWAITING_CONFIRM -> CONFIRMED -> (NEEDS_PICK -> PICKED ->) SAVED
 * with exits LOOKUP_FAILED, REJECTED, NOT_ON_SPOTIFY and ALREADY_SAVED.
 */
@Serializable
enum class Status {
    SCANNED,
    LOOKUP_FAILED,
    AWAITING_CONFIRM,
    REJECTED,
    CONFIRMED,
    NEEDS_PICK,
    PICKED,
    SAVED,
    ALREADY_SAVED,
    NOT_ON_SPOTIFY;

    val label: String
        get() = when (this) {
            SCANNED -> "Looking up"
            LOOKUP_FAILED -> "Barcode not found"
            AWAITING_CONFIRM -> "Needs your confirmation"
            REJECTED -> "Rejected identification"
            CONFIRMED -> "Searching Spotify"
            NEEDS_PICK -> "Choose Spotify match"
            PICKED -> "Saving to Spotify"
            SAVED -> "Added to library"
            ALREADY_SAVED -> "Already in library"
            NOT_ON_SPOTIFY -> "Not found on Spotify"
        }

    /** Statuses that end up on the follow-up list. */
    val isFailure: Boolean get() = this == LOOKUP_FAILED || this == REJECTED || this == NOT_ON_SPOTIFY
}

/** How an item was added. */
@Serializable
enum class Source { BARCODE, PHOTO }

/** A physical release identified from the barcode (MusicBrainz or Discogs). */
@Serializable
data class ReleaseInfo(
    val source: String,
    val id: String,
    val title: String,
    val artists: List<String>,
    val year: Int? = null,
    val country: String? = null,
    val label: String? = null,
    val catalogNumber: String? = null,
    val format: String? = null,
    val trackCount: Int? = null,
    val discCount: Int? = null,
    val coverUrl: String? = null,
    val altCoverUrl: String? = null,
    /** Discogs master or MusicBrainz release-group: the same album across pressings. */
    val masterId: String? = null,
    /** How well this candidate agreed with what was read from the photos (0..1); photo items only. */
    val photoScore: Double? = null,
) {
    val artistDisplay: String get() = artists.joinToString(", ").ifBlank { "Unknown artist" }
    val isVinyl: Boolean get() = format?.contains("vinyl", ignoreCase = true) == true ||
        format?.contains("LP", ignoreCase = false) == true
}

/** A Spotify album considered as a match for a CD. */
@Serializable
data class SpotifyCandidate(
    val id: String,
    val name: String,
    val artists: List<String>,
    val releaseDate: String? = null,
    val totalTracks: Int? = null,
    val imageUrl: String? = null,
    val score: Double = 0.0,
    val upcVerified: Boolean = false,
) {
    val uri: String get() = "spotify:album:$id"
    val webUrl: String get() = "https://open.spotify.com/album/$id"
    val year: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

@Serializable
data class Item(
    /**
     * Unique key. For barcode items, the canonical 13-digit barcode (so re-scans are spotted);
     * for photographed records, a generated id starting with "photo-".
     */
    val barcode: String,
    val scannedAt: Long,
    val status: Status = Status.SCANNED,
    val releases: List<ReleaseInfo> = emptyList(),
    val selectedRelease: Int = 0,
    val candidates: List<SpotifyCandidate> = emptyList(),
    val chosen: SpotifyCandidate? = null,
    /** Dismissed from the follow-up list by the user. */
    val ignored: Boolean = false,
    /** Informational note (e.g. which album was already in the library). */
    val note: String? = null,
    /** Last processing error; the item stays in its current status and can be retried. */
    val error: String? = null,
    val updatedAt: Long = scannedAt,
    val source: Source = Source.BARCODE,
    /** Photo files (front, then back) for photographed records; deleted once the record is handled. */
    val photos: List<String> = emptyList(),
    /** A barcode found in one of the photos, if any. */
    val detectedBarcode: String? = null,
    /** Short summary of what was read from the photos, shown when nothing was found. */
    val readText: String? = null,
) {
    val isPhoto: Boolean get() = source == Source.PHOTO

    /** The barcode to use for lookups and Spotify UPC searches, if there is one. */
    val upc: String? get() = if (isPhoto) detectedBarcode else barcode

    /** Vinyl (or anything photographed) gets vinyl-aware Spotify matching. */
    val isVinyl: Boolean get() = isPhoto || release?.isVinyl == true

    /** How to refer to the item before it's identified. */
    val placeholderTitle: String
        get() = if (isPhoto) "Photographed record" else "Barcode ${io.github.ffx271.cdcat.logic.Barcodes.display(barcode)}"

    val release: ReleaseInfo? get() = releases.getOrNull(selectedRelease) ?: releases.firstOrNull()
    val needsFollowUp: Boolean get() = status.isFailure || error != null
}
