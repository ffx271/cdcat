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
) {
    val artistDisplay: String get() = artists.joinToString(", ").ifBlank { "Unknown artist" }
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
    /** Canonical 13-digit barcode; unique key. */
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
) {
    val release: ReleaseInfo? get() = releases.getOrNull(selectedRelease) ?: releases.firstOrNull()
    val needsFollowUp: Boolean get() = status.isFailure || error != null
}
