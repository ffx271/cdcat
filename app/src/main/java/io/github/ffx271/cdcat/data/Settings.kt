package io.github.ffx271.cdcat.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Spotify permissions cdcat asks for: only what it needs to check and save albums
 * (`GET /me/albums`, `GET /me/library/contains`, `PUT /me/library` for album URIs).
 */
val SPOTIFY_SCOPES: List<String> = listOf("user-library-read", "user-library-modify")

/** The permissions cdcat cannot work without. */
val SPOTIFY_CORE_SCOPES: List<String> = SPOTIFY_SCOPES

data class SettingsSnapshot(
    val spotifyClientId: String?,
    val discogsToken: String?,
    /** Logged in with all required permissions. */
    val spotifyConnected: Boolean,
    /** Logged in, but the login is missing permissions or no longer valid; the user must reconnect. */
    val spotifyNeedsReconnect: Boolean,
    /** Two-letter country, a fallback for Spotify search results. */
    val spotifyMarket: String?,
    /** Permissions Spotify actually granted at the last login (for diagnostics). */
    val spotifyGrantedScopes: String?,
    /** Last error Spotify returned, with the request that caused it (for diagnostics). */
    val lastSpotifyError: String?,
    /** Spotify calls are paused until this time (epoch ms); Long.MAX_VALUE = until the user resumes. */
    val spotifyPausedUntil: Long,
    val spotifyPauseReason: String?,
    /** Play a short beep when a barcode is read. */
    val beepOnScan: Boolean,
)

/**
 * App settings and Spotify tokens, kept in private SharedPreferences on the phone.
 * Tokens are encrypted with a Keystore key ([TokenCipher]) and the file is excluded from backups.
 */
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

    val accessToken: String? get() = secret(KEY_ACCESS)
    val refreshToken: String? get() = secret(KEY_REFRESH)
    val expiresAt: Long get() = prefs.getLong(KEY_EXPIRES, 0L)

    /** Ready to call Spotify: logged in with every required permission. */
    val spotifyConnected: Boolean get() = refreshToken != null && !needsReconnect()

    /** Two-letter country code sent with searches; defaults to the phone's region. */
    var spotifyMarket: String?
        get() = marketPref()
        set(v) = edit { putString(KEY_MARKET, v?.trim()?.uppercase()) }

    private fun marketPref(): String? {
        val stored = prefs.getString(KEY_MARKET, null)
        if (stored != null) return stored.takeIf { it.length == 2 }
        return java.util.Locale.getDefault().country.uppercase().takeIf { it.length == 2 }
    }

    /** [grantedScope] is the space-separated "scope" from Spotify's token response, if present. */
    fun saveTokens(access: String, refresh: String?, expiresInSeconds: Long, grantedScope: String?) = edit {
        putString(KEY_ACCESS, TokenCipher.encrypt(access))
        if (refresh != null) putString(KEY_REFRESH, TokenCipher.encrypt(refresh))
        if (grantedScope != null) putString(KEY_SCOPE, grantedScope)
        if (refresh != null) remove(KEY_RECONNECT) // a fresh login
        putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000)
    }

    /** Asks the user to reconnect (missing permission, or sign-in no longer valid). */
    fun markNeedsReconnect() = edit { putBoolean(KEY_RECONNECT, true) }

    /** True if the last login's granted permissions include every core one (unknown counts as yes). */
    fun hasCoreScopes(): Boolean {
        val granted = prefs.getString(KEY_SCOPE, null)?.split(' ')?.toSet() ?: return true
        return granted.containsAll(SPOTIFY_CORE_SCOPES)
    }

    var beepOnScan: Boolean
        get() = prefs.getBoolean(KEY_BEEP, true)
        set(v) = edit { putBoolean(KEY_BEEP, v) }

    var lastSpotifyError: String?
        get() = prefs.getString(KEY_LAST_ERROR, null)
        set(v) = edit { putString(KEY_LAST_ERROR, v) }

    /** Pause all Spotify calls until [untilMs] (Long.MAX_VALUE: until the user resumes). */
    fun pauseSpotify(untilMs: Long, reason: String) = edit {
        putLong(KEY_PAUSED_UNTIL, untilMs)
        putString(KEY_PAUSE_REASON, reason)
    }

    fun resumeSpotify() = edit {
        remove(KEY_PAUSED_UNTIL)
        remove(KEY_PAUSE_REASON)
    }

    val spotifyPaused: Boolean get() = System.currentTimeMillis() < prefs.getLong(KEY_PAUSED_UNTIL, 0L)

    fun clearTokens() = edit {
        remove(KEY_ACCESS)
        remove(KEY_REFRESH)
        remove(KEY_EXPIRES)
        remove(KEY_SCOPE)
        remove(KEY_RECONNECT)
        remove(KEY_USER_LEGACY)
    }

    /** Decrypts a stored token; re-encrypts values written by older, unencrypted versions. */
    private fun secret(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        val plain = TokenCipher.decrypt(stored) ?: return null
        if (!stored.startsWith("v1:")) prefs.edit().putString(key, TokenCipher.encrypt(plain)).apply()
        return plain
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
            spotifyMarket = marketPref(),
            spotifyGrantedScopes = prefs.getString(KEY_SCOPE, null),
            lastSpotifyError = prefs.getString(KEY_LAST_ERROR, null),
            spotifyPausedUntil = prefs.getLong(KEY_PAUSED_UNTIL, 0L),
            spotifyPauseReason = prefs.getString(KEY_PAUSE_REASON, null),
            beepOnScan = prefs.getBoolean(KEY_BEEP, true),
        )
    }

    private companion object {
        const val KEY_CLIENT_ID = "spotify_client_id"
        const val KEY_DISCOGS = "discogs_token"
        const val KEY_ACCESS = "spotify_access"
        const val KEY_REFRESH = "spotify_refresh"
        const val KEY_EXPIRES = "spotify_expires"
        const val KEY_USER_LEGACY = "spotify_user"
        const val KEY_SCOPE = "spotify_scope"
        const val KEY_MARKET = "spotify_market"
        const val KEY_RECONNECT = "spotify_needs_reconnect"
        const val KEY_LAST_ERROR = "spotify_last_error"
        const val KEY_PAUSED_UNTIL = "spotify_paused_until"
        const val KEY_PAUSE_REASON = "spotify_pause_reason"
        const val KEY_BEEP = "beep_on_scan"
    }
}
