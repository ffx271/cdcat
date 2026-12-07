package io.github.ffx271.cdcat.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Spotify permissions cdcat asks for. The 2026 library endpoints (`/me/library`, `/me/library/contains`)
 * list several scopes each; requesting the full set avoids "Insufficient client scope" errors.
 */
val SPOTIFY_SCOPES: List<String> = listOf(
    "user-library-read",
    "user-library-modify",
    "user-follow-read",
    "user-follow-modify",
    "playlist-read-private",
    "playlist-modify-public",
)

data class SettingsSnapshot(
    val spotifyClientId: String?,
    val discogsToken: String?,
    /** Logged in with all required permissions. */
    val spotifyConnected: Boolean,
    /** Logged in, but the login is missing permissions; the user must reconnect. */
    val spotifyNeedsReconnect: Boolean,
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

    /** Ready to call Spotify: logged in with every required permission. */
    val spotifyConnected: Boolean get() = refreshToken != null && !needsReconnect()

    var spotifyUser: String?
        get() = prefs.getString(KEY_USER, null)
        set(v) = edit { putString(KEY_USER, v) }

    /** [grantedScope] is the space-separated "scope" from Spotify's token response, if present. */
    fun saveTokens(access: String, refresh: String?, expiresInSeconds: Long, grantedScope: String?) = edit {
        putString(KEY_ACCESS, access)
        if (refresh != null) putString(KEY_REFRESH, refresh)
        if (grantedScope != null) putString(KEY_SCOPE, grantedScope)
        putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000)
    }

    /** Called when Spotify says the token lacks a permission: forces a reconnect. */
    fun markScopeInsufficient() = edit { remove(KEY_SCOPE) }

    fun clearTokens() = edit {
        remove(KEY_ACCESS)
        remove(KEY_REFRESH)
        remove(KEY_EXPIRES)
        remove(KEY_USER)
        remove(KEY_SCOPE)
    }

    private fun needsReconnect(): Boolean {
        if (prefs.getString(KEY_REFRESH, null) == null) return false
        val granted = prefs.getString(KEY_SCOPE, null)?.split(' ')?.toSet() ?: return true
        return !granted.containsAll(SPOTIFY_SCOPES)
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _state.value = snapshot()
    }

    private fun snapshot(): SettingsSnapshot {
        val loggedIn = prefs.getString(KEY_REFRESH, null) != null
        val reconnect = needsReconnect()
        return SettingsSnapshot(
            spotifyClientId = prefs.getString(KEY_CLIENT_ID, null)?.takeIf { it.isNotBlank() },
            discogsToken = prefs.getString(KEY_DISCOGS, null)?.takeIf { it.isNotBlank() },
            spotifyConnected = loggedIn && !reconnect,
            spotifyNeedsReconnect = reconnect,
            spotifyUser = prefs.getString(KEY_USER, null),
        )
    }

    private companion object {
        const val KEY_CLIENT_ID = "spotify_client_id"
        const val KEY_DISCOGS = "discogs_token"
        const val KEY_ACCESS = "spotify_access"
        const val KEY_REFRESH = "spotify_refresh"
        const val KEY_EXPIRES = "spotify_expires"
        const val KEY_USER = "spotify_user"
        const val KEY_SCOPE = "spotify_scope"
    }
}
