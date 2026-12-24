package io.github.ffx271.cdcat.ui

import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.SpotifyCandidate
import io.github.ffx271.cdcat.data.Status

/** User actions on items. Each change that creates background work kicks the processor. */
class Actions(private val app: CdcatApp) {
    private val store get() = app.store

    suspend fun confirm(item: Item) {
        store.update(item.barcode) { it.copy(status = Status.CONFIRMED, error = null, note = null) }
        app.processNow()
    }

    suspend fun reject(item: Item) {
        store.update(item.barcode) { it.copy(status = Status.REJECTED, note = "You said this identification was wrong.") }
    }

    suspend fun showRelease(item: Item, index: Int) {
        store.update(item.barcode) { it.copy(selectedRelease = index.coerceIn(0, (it.releases.size - 1).coerceAtLeast(0))) }
    }

    suspend fun pick(item: Item, candidate: SpotifyCandidate) {
        store.update(item.barcode) { it.copy(status = Status.PICKED, chosen = candidate, error = null) }
        app.processNow()
    }

    suspend fun noneOfThese(item: Item) {
        store.update(item.barcode) {
            it.copy(status = Status.NOT_ON_SPOTIFY, note = "None of the Spotify suggestions matched.")
        }
    }

    suspend fun setIgnored(item: Item, ignored: Boolean) {
        store.update(item.barcode) { it.copy(ignored = ignored) }
    }

    /** Photos are only needed until a record is handled; ignoring a record counts as handled. */
    suspend fun ignoreAndDeletePhotos(item: Item) {
        app.photos.delete(item.photos)
        store.update(item.barcode) { it.copy(ignored = true, photos = emptyList()) }
    }

    suspend fun retry(item: Item) {
        store.update(item.barcode) {
            val status = when (it.status) {
                Status.LOOKUP_FAILED -> Status.SCANNED
                Status.NOT_ON_SPOTIFY -> Status.CONFIRMED
                Status.REJECTED -> if (it.releases.isNotEmpty()) Status.AWAITING_CONFIRM else Status.SCANNED
                else -> it.status
            }
            it.copy(status = status, error = null, ignored = false, candidates = if (status == Status.CONFIRMED) emptyList() else it.candidates)
        }
        app.processNow()
    }

    suspend fun delete(item: Item) {
        app.photos.delete(item.photos)
        store.delete(item.barcode)
    }
}
