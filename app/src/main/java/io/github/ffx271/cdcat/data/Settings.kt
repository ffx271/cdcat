package io.github.ffx271.cdcat.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsSnapshot(
    val spotifyClientId: String?,
    val discogsToken: String?,
    val spotifyConnected: Boolean,
    val spotifyUser: String?,
)

/** App settings and Spotify tokens, kept in private SharedPreferences on the phone. */
class Settings(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("cdcat", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(snapshot())
    val state: StateFlow<SettingsSnapshot> = _state.asStateFlow()

    var spotifyClientId: String?
        get() = prefs.getString(KEY_CLIENT_ID, null)?.takeIf { it.isNotBlank() }
        set(v) = edit { putString(KEY_CLIENT_ID, v?.trim()) }

    var discogsToken: String?
        get() = prefs.getString(KEY_DISCOGS, null)?.takeIf { it.isNotBlank() }
        set(v) = edit { putString(KEY_DISCOGS, v?.trim()) }

    val accessToken: String? get() = prefs.getString(KEY_ACCESS, null)
    val refreshToken: String? get() = prefs.getString(KEY_REFRESH, null)
    val expiresAt: Long get() = prefs.getLong(KEY_EXPIRES, 0L)
    val spotifyConnected: Boolean get() = refreshToken != null

    var spotifyUser: String?
        get() = prefs.getString(KEY_USER, null)
        set(v) = edit { putString(KEY_USER, v) }

    fun saveTokens(access: String, refresh: String?, expiresInSeconds: Long) = edit {
        putString(KEY_ACCESS, access)
        if (refresh != null) putString(KEY_REFRESH, refresh)
        putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000)
    }

    fun clearTokens() = edit {
        remove(KEY_ACCESS)
        remove(KEY_REFRESH)
        remove(KEY_EXPIRES)
        remove(KEY_USER)
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _state.value = snapshot()
    }

    private fun snapshot() = SettingsSnapshot(
        spotifyClientId = prefs.getString(KEY_CLIENT_ID, null)?.takeIf { it.isNotBlank() },
        discogsToken = prefs.getString(KEY_DISCOGS, null)?.takeIf { it.isNotBlank() },
        spotifyConnected = prefs.getString(KEY_REFRESH, null) != null,
        spotifyUser = prefs.getString(KEY_USER, null),
    )

    private companion object {
        const val KEY_CLIENT_ID = "spotify_client_id"
        const val KEY_DISCOGS = "discogs_token"
        const val KEY_ACCESS = "spotify_access"
        const val KEY_REFRESH = "spotify_refresh"
        const val KEY_EXPIRES = "spotify_expires"
        const val KEY_USER = "spotify_user"
    }
}
