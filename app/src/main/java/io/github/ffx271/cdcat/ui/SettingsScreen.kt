package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.net.SpotifyAuth

@Composable
fun SettingsScreen(app: CdcatApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by app.settings.state.collectAsState()
    val loginStatus by app.spotifyAuth.loginStatus.collectAsState()
    var clientId by remember { mutableStateOf(state.spotifyClientId.orEmpty()) }
    var discogs by remember { mutableStateOf(state.discogsToken.orEmpty()) }
    val open = openInBrowser()

    ScreenScaffold(title = "Settings", onBack = onBack) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsPanel("Scanning") {
            ListItem(
                headlineContent = { Text("Beep when a barcode is read") },
                supportingContent = { Text("Uses the media volume. You'll also feel a short vibration.") },
                leadingContent = { SymbolIcon(R.drawable.ic_volume_up, null) },
                trailingContent = {
                    Switch(checked = state.beepOnScan, onCheckedChange = { app.settings.beepOnScan = it })
                },
                modifier = Modifier.clickable { app.settings.beepOnScan = !state.beepOnScan },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            }

            SettingsPanel("Spotify") {
            Text(
                "Create an app at developer.spotify.com (Web API), add this exact Redirect URI, " +
                    "then paste the app's Client ID below.",
                style = MaterialTheme.typography.bodyMedium,
            )
            SelectionContainer {
                Text(SpotifyAuth.REDIRECT_URI, style = MaterialTheme.typography.titleSmall)
            }
            OutlinedButton(onClick = { open("https://developer.spotify.com/dashboard") }) { Text("Open Spotify dashboard") }
            OutlinedTextField(
                value = clientId,
                onValueChange = { clientId = it.trim() },
                label = { Text("Spotify Client ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    enabled = clientId.isNotBlank(),
                    onClick = {
                        app.settings.spotifyClientId = clientId
                        app.spotifyAuth.startLogin(context) { app.onSpotifyConnected() }
                    },
                ) { Text(if (state.spotifyConnected || state.spotifyNeedsReconnect) "Reconnect" else "Connect Spotify") }
                if (state.spotifyConnected || state.spotifyNeedsReconnect) {
                    OutlinedButton(onClick = { app.spotifyAuth.disconnect() }) { Text("Disconnect") }
                }
            }
            Text(
                when {
                    state.spotifyConnected -> "Connected"
                    state.spotifyNeedsReconnect -> "Spotify needs you to sign in again. Tap Reconnect."
                    else -> "Not connected"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.spotifyConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            loginStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

            var market by remember { mutableStateOf(state.spotifyMarket.orEmpty()) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = market,
                    onValueChange = { market = it.filter { c -> c.isLetter() }.take(2).uppercase() },
                    label = { Text("Spotify country") },
                    supportingText = { Text("2 letters, e.g. US or GB: the country of your Spotify account") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    enabled = market.length == 2 && market != state.spotifyMarket,
                    onClick = { app.settings.spotifyMarket = market },
                ) { Text("Save") }
            }

            Text("Spotify diagnostics", style = MaterialTheme.typography.labelLarge)
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Permissions granted: " + (state.spotifyGrantedScopes?.ifBlank { null } ?: "(not reported)"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Last Spotify error: " + (state.lastSpotifyError ?: "none"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (state.lastSpotifyError != null) {
                OutlinedButton(onClick = { app.settings.lastSpotifyError = null }) { Text("Clear last error") }
            }

            }

            SettingsPanel("Discogs (optional)") {
            Text(
                "Used when MusicBrainz doesn't know a barcode. Generate a personal access token under " +
                    "Discogs → Settings → Developers.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { open("https://www.discogs.com/settings/developers") }) { Text("Open Discogs settings") }
            OutlinedTextField(
                value = discogs,
                onValueChange = { discogs = it.trim() },
                label = { Text("Discogs token") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { app.settings.discogsToken = discogs.ifBlank { null } }) { Text("Save token") }
            if (state.discogsToken != null) Text("Discogs token saved.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** A titled section on a pale green rounded panel, matching the app's tiles. */
@Composable
private fun SettingsPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}
