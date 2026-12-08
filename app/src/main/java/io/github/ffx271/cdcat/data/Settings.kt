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

/** The permissions cdcat cannot work without; the others are requested but optional. */
val SPOTIFY_CORE_SCOPES: List<String> = listOf("user-library-read", "user-library-modify")

data class SettingsSnapshot(
    val spotifyClientId: String?,
    val discogsToken: String?,
    /** Logged in with all required permissions. */
    val spotifyConnected: Boolean,
    /** Logged in, but the login is missing permissions; the user must reconnect. */
    val spotifyNeedsReconnect: Boolean,
    val spotifyUser: String?,
    /** Two-letter country used to filter Spotify search results to albums playable there. */
    val spotifyMarket: String?,
    /** Permissions Spotify actually granted at the last login (for diagnostics). */
    val spotifyGrantedScopes: String?,
    /** Last error Spotify returned, with the request that caused it (for diagnostics). */
    val lastSpotifyError: String?,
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

    /**
     * Two-letter country code for Spotify searches. Development Mode apps can't read the account's
     * country (so `market=from_token` fails with "Insufficient client scope"); we send it explicitly.
     * Defaults to the phone's region.
     */
    var spotifyMarket: String?
        get() = marketPref()
        set(v) = edit { putString(KEY_MARKET, v?.trim()?.uppercase()) }

    private fun marketPref(): String? {
        val stored = prefs.getString(KEY_MARKET, null)
        if (stored != null) return stored.takeIf { it.length == 2 }
        return java.util.Locale.getDefault().country.uppercase().takeIf { it.length == 2 }
    }

    var spotifyUser: String?
        get() = prefs.getString(KEY_USER, null)
        set(v) = edit { putString(KEY_USER, v) }

    /** [grantedScope] is the space-separated "scope" from Spotify's token response, if present. */
    fun saveTokens(access: String, refresh: String?, expiresInSeconds: Long, grantedScope: String?) = edit {
        putString(KEY_ACCESS, access)
        if (refresh != null) putString(KEY_REFRESH, refresh)
        if (grantedScope != null) putString(KEY_SCOPE, grantedScope)
        if (refresh != null) remove(KEY_RECONNECT) // a fresh login
        putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000)
    }

    /** Called when Spotify says the token lacks a core permission: asks the user to reconnect. */
    fun markNeedsReconnect() = edit { putBoolean(KEY_RECONNECT, true) }

    /** True if the last login's granted permissions include every core one (unknown counts as yes). */
    fun hasCoreScopes(): Boolean {
        val granted = prefs.getString(KEY_SCOPE, null)?.split(' ')?.toSet() ?: return true
        return granted.containsAll(SPOTIFY_CORE_SCOPES)
    }

    var lastSpotifyError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)
        set(v) = edit { putString(KEY_LAST_ERROR, v) }

    fun clearTokens() = edit {
        remove(KEY_ACCESS)
        remove(KEY_REFRESH)
        remove(KEY_EXPIRES)
        remove(KEY_USER)
        remove(KEY_SCOPE)
        remove(KEY_RECONNECT)
    }

    private fun needsReconnect(): Boolean {
        if (prefs.getString(KEY_REFRESH, null) == null) return false
        return prefs.getBoolean(KEY_RECONNECT, false) || !hasCoreScopes()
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
            spotifyMarket = marketPref(),
            spotifyGrantedScopes = prefs.getString(KEY_SCOPE, null),
            lastSpotifyError = prefs.getString(KEY_LAST_ERROR, null),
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
        const val KEY_MARKET = "spotify_market"
        const val KEY_RECONNECT = "spotify_needs_reconnect"
        const val KEY_LAST_ERROR = "spotify_last_error"
    }
}
