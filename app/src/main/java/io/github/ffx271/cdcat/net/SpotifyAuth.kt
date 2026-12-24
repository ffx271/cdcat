package io.github.ffx271.cdcat.net

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import io.github.ffx271.cdcat.BuildConfig
import io.github.ffx271.cdcat.data.SPOTIFY_SCOPES
import io.github.ffx271.cdcat.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom

open class SpotifyNotConnectedException(message: String = "Spotify is not connected. Connect it in Settings.") : Exception(message)

/** The login is missing a permission Spotify now requires; the user must reconnect. */
class SpotifyScopeException : SpotifyNotConnectedException("Spotify needs extra permissions. Reconnect in Settings.")

/**
 * Spotify login using Authorization Code + PKCE. Spotify rejects many custom-scheme redirect URIs,
 * so the app listens on a loopback address (http://127.0.0.1:PORT/callback) while the login page
 * is open in a browser tab, which Spotify explicitly allows.
 */
class SpotifyAuth(private val settings: Settings, private val scope: CoroutineScope) {

    companion object {
        const val PORT = 43821
        const val REDIRECT_URI = "http://127.0.0.1:$PORT/callback"
        val SCOPES: String = SPOTIFY_SCOPES.joinToString(" ")
        private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    }

    private val _loginStatus = MutableStateFlow<String?>(null)
    val loginStatus: StateFlow<String?> = _loginStatus.asStateFlow()

    private var loginJob: Job? = null
    private val refreshMutex = Mutex()

    fun startLogin(context: Context, onConnected: () -> Unit) {
        val clientId = settings.spotifyClientId
        if (clientId == null) {
            _loginStatus.value = "Enter your Spotify Client ID first."
            return
        }
        val verifier = randomUrlSafe(64)
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val state = randomUrlSafe(16)
        val authUri = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            // Always show the consent screen so newly added permissions are granted.
            .appendQueryParameter("show_dialog", "true")
            .build()

        loginJob?.cancel()
        loginJob = scope.launch(Dispatchers.IO) {
            try {
                ServerSocket(PORT, 5, InetAddress.getByName("127.0.0.1")).use { server ->
                    server.soTimeout = 5 * 60 * 1000
                    _loginStatus.value = "Waiting for Spotify login…"
                    withContext(Dispatchers.Main) {
                        CustomTabsIntent.Builder().build().launchUrl(context, authUri)
                    }
                    val callback = awaitCallback(server, state)
                    try {
                        _loginStatus.value = "Finishing login\u2026"
                        exchangeCode(clientId, callback.code, verifier)
                        val missing = SPOTIFY_SCOPES.filterNot { s -> settings.state.value.spotifyGrantedScopes?.split(' ')?.contains(s) ?: true }
                        val note = if (missing.isEmpty()) "" else " (Spotify didn't grant: ${missing.joinToString(", ")})"
                        respond(callback.socket, 200, page("Spotify is connected$note. You can close this tab."))
                    } catch (e: Exception) {
                        respond(callback.socket, 200, page("Login didn't finish: ${e.message}"))
                        throw e
                    } finally {
                        callback.socket.close()
                    }
                }
                _loginStatus.value = "Connected to Spotify."
                withContext(Dispatchers.Main) { onConnected() }
            } catch (e: SocketTimeoutException) {
                _loginStatus.value = "Login timed out. Try again."
            } catch (e: Exception) {
                _loginStatus.value = "Login failed: ${e.message}"
            }
        }
    }

    fun disconnect() {
        settings.clearTokens()
        _loginStatus.value = null
    }

    /** Returns a valid access token, refreshing it if needed. */
    suspend fun accessToken(forceRefresh: Boolean = false): String = refreshMutex.withLock {
        val refresh = settings.refreshToken ?: throw SpotifyNotConnectedException()
        val current = settings.accessToken
        if (!forceRefresh && current != null && System.currentTimeMillis() < settings.expiresAt - 60_000) {
            return@withLock current
        }
        val clientId = settings.spotifyClientId ?: throw SpotifyNotConnectedException()
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("client_id", clientId)
            .build()
        val res = execute(Request.Builder().url(TOKEN_URL).post(body).build())
        if (res.code == 400 || res.code == 401) {
            // Refresh token revoked or expired: the user must log in again.
            settings.lastSpotifyError = "POST /api/token (refresh) \u2192 ${res.code}: sign-in expired or revoked"
            settings.clearTokens()
            throw SpotifyNotConnectedException("Spotify sign-in expired. Connect again in Settings.")
        }
        if (res.code != 200) throw TransientException("Spotify token refresh failed (${res.code})")
        storeTokens(res.body)
        settings.accessToken ?: throw SpotifyNotConnectedException()
    }

    private suspend fun exchangeCode(clientId: String, code: String, verifier: String) {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", clientId)
            .add("code_verifier", verifier)
            .build()
        val res = execute(Request.Builder().url(TOKEN_URL).post(body).build())
        if (res.code != 200) throw ApiException(res.code, "token exchange returned ${res.code}: ${res.body.take(200)}")
        storeTokens(res.body)
    }

    private fun storeTokens(body: String) {
        val o = parseJson(body).obj() ?: throw ApiException(0, "Bad token response")
        val access = o.str("access_token") ?: throw ApiException(0, "No access token in response")
        settings.saveTokens(
            access = access,
            refresh = o.str("refresh_token"),
            expiresInSeconds = o.str("expires_in")?.toLongOrNull() ?: 3600,
            grantedScope = o.str("scope"),
        )
    }

    private class Callback(val code: String, val socket: Socket)

    /**
     * Accepts connections until the browser hits /callback. Returns the authorization code together with
     * the still-open connection, so the page shown to the user can report whether login really finished.
     */
    private fun awaitCallback(server: ServerSocket, expectedState: String): Callback {
        while (true) {
            val socket = server.accept()
            var keepOpen = false
            try {
                val requestLine = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8)).readLine()
                    ?: continue
                val path = requestLine.split(" ").getOrNull(1) ?: "/"
                if (!path.startsWith("/callback")) {
                    respond(socket, 404, "Not found")
                    continue
                }
                val uri = Uri.parse("http://127.0.0.1$path")
                val error = uri.getQueryParameter("error")
                val code = uri.getQueryParameter("code")
                val state = uri.getQueryParameter("state")
                when {
                    error != null -> {
                        respond(socket, 200, page("Spotify login was cancelled ($error)."))
                        throw ApiException(0, "Spotify returned $error")
                    }
                    state != expectedState || code == null -> {
                        respond(socket, 400, page("Unexpected response from Spotify. Please try again."))
                        throw ApiException(0, "State mismatch")
                    }
                    else -> {
                        keepOpen = true
                        return Callback(code, socket)
                    }
                }
            } finally {
                if (!keepOpen) socket.close()
            }
        }
    }

    private fun page(message: String) = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
        <title>cdcat</title></head>
        <body style="font-family:sans-serif;padding:2em;text-align:center">
        <h2>cdcat</h2><p>$message</p>
        <p><a href="${BuildConfig.RETURN_SCHEME}://open" style="font-size:1.2em">Return to cdcat</a></p>
        </body></html>
    """.trimIndent()

    private fun respond(socket: Socket, status: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val reason = when (status) { 200 -> "OK"; 404 -> "Not Found"; else -> "Bad Request" }
        val header = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(header.toByteArray(Charsets.US_ASCII))
            write(bytes)
            flush()
        }
    }

    private fun randomUrlSafe(bytes: Int): String {
        val b = ByteArray(bytes)
        SecureRandom().nextBytes(b)
        return base64Url(b)
    }

    private fun base64Url(b: ByteArray): String =
        Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
