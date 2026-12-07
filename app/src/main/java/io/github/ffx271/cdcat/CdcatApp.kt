package io.github.ffx271.cdcat

import android.app.Application
import io.github.ffx271.cdcat.data.ItemStore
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

    override fun onCreate() {
        super.onCreate()
        store = ItemStore(File(filesDir, "items.json"))
        settings = Settings(this)
        spotifyAuth = SpotifyAuth(settings, appScope)
        spotify = SpotifyApi(spotifyAuth)
        processor = Processor(store, settings, MusicBrainz(), Discogs(), spotify)
    }

    fun processNow() = ProcessWorker.enqueue(this)
}
