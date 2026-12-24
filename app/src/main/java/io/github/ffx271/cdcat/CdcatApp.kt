package io.github.ffx271.cdcat

import android.app.Application
import io.github.ffx271.cdcat.data.ItemStore
import io.github.ffx271.cdcat.data.PhotoStore
import io.github.ffx271.cdcat.work.PhotoReader
import io.github.ffx271.cdcat.data.Settings
import io.github.ffx271.cdcat.net.Discogs
import io.github.ffx271.cdcat.net.MusicBrainz
import io.github.ffx271.cdcat.net.SpotifyApi
import io.github.ffx271.cdcat.net.SpotifyAuth
import io.github.ffx271.cdcat.work.ProcessWorker
import io.github.ffx271.cdcat.work.Processor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Holds the app's singletons. Small enough that a DI framework isn't worth it. */
class CdcatApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var store: ItemStore
        private set
    lateinit var settings: Settings
        private set
    lateinit var spotifyAuth: SpotifyAuth
        private set
    lateinit var spotify: SpotifyApi
        private set
    lateinit var processor: Processor
        private set
    lateinit var photos: PhotoStore
        private set

    override fun onCreate() {
        super.onCreate()
        store = ItemStore(File(filesDir, "items.json"))
        photos = PhotoStore(filesDir)
        // Drop photo files left behind by an interrupted capture.
        photos.cleanUp(store.items.value.flatMap { it.photos }.toSet())
        settings = Settings(this)
        spotifyAuth = SpotifyAuth(settings, appScope)
        spotify = SpotifyApi(spotifyAuth, settings)
        processor = Processor(store, settings, MusicBrainz(), Discogs(), spotify, photos, PhotoReader(this)) { delayMs ->
            ProcessWorker.enqueueDelayed(this, delayMs)
        }
    }

    fun processNow() = ProcessWorker.enqueue(this)

    /** User chose to resume after Spotify paused processing (quota or rate limit). */
    fun resumeSpotify() {
        settings.resumeSpotify()
        processNow()
    }

    /** After (re)connecting Spotify: clear Spotify errors so those CDs are processed again. */
    fun onSpotifyConnected() {
        appScope.launch {
            store.items.value
                .filter { it.error?.startsWith("Spotify") == true }
                .forEach { item -> store.update(item.barcode) { it.copy(error = null) } }
            processNow()
        }
    }
}
