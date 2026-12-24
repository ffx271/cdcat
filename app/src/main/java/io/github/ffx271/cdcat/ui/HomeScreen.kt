package io.github.ffx271.cdcat.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.BuildConfig
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.data.Status

@Composable
fun HomeScreen(app: CdcatApp, navigate: (Screen) -> Unit) {
    val items by app.store.items.collectAsState()
    val settings by app.settings.state.collectAsState()
    val activity by app.processor.activity.collectAsState()
    var showingAbout by rememberSaveable { mutableStateOf(false) }

    fun count(vararg s: Status) = items.count { it.status in s }
    val toReview = count(Status.AWAITING_CONFIRM)
    val toPick = count(Status.NEEDS_PICK)
    val followUp = items.count { it.needsFollowUp && !it.ignored }
    val inProgress = items.count { it.error == null && it.status in setOf(Status.SCANNED, Status.CONFIRMED, Status.PICKED) }
    val waitingForSpotify = items.count { it.status == Status.CONFIRMED || it.status == Status.PICKED }
    val paused = settings.spotifyPausedUntil > System.currentTimeMillis()

    Scaffold(
        floatingActionButton = {
            // Two ways to add music: scan a barcode (CDs, newer records) or photograph the sleeve.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtendedFloatingActionButton(
                    onClick = { navigate(Screen.SCAN) },
                    // Material hides the button's text from screen readers, so the icon carries the label.
                    icon = { SymbolIcon(R.drawable.ic_barcode_scanner, "Scan barcode") },
                    text = { Text("Barcode") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
                ExtendedFloatingActionButton(
                    onClick = { navigate(Screen.PHOTO) },
                    icon = { SymbolIcon(R.drawable.ic_album, "Photograph a record") },
                    text = { Text("Photo") },
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                )
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Your music",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    IconButton(onClick = { app.processNow() }) { SymbolIcon(R.drawable.ic_refresh, "Process now") }
                    HomeMenu(onSettings = { navigate(Screen.SETTINGS) }, onAbout = { showingAbout = true })
                }
            }

            if (activity != null || inProgress > 0) {
                item {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            activity ?: "$inProgress items waiting to be processed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            if (!settings.spotifyConnected) {
                item {
                    Banner(
                        icon = R.drawable.ic_error,
                        title = when {
                            settings.spotifyNeedsReconnect -> "Spotify needs you to sign in again"
                            waitingForSpotify > 0 -> "$waitingForSpotify CDs are waiting for Spotify"
                            else -> "Spotify isn't connected"
                        },
                        body = "You can scan and confirm CDs now; they'll be added once Spotify is connected.",
                        action = "Open Settings",
                        onAction = { navigate(Screen.SETTINGS) },
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (paused) {
                item {
                    val until = if (settings.spotifyPausedUntil != Long.MAX_VALUE) {
                        val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                            .format(java.util.Date(settings.spotifyPausedUntil))
                        " Resumes automatically after $time."
                    } else {
                        ""
                    }
                    Banner(
                        icon = R.drawable.ic_pause_circle,
                        title = "Spotify processing is paused",
                        body = (settings.spotifyPauseReason ?: "Spotify asked cdcat to wait.") + until,
                        action = "Try again now",
                        onAction = { app.resumeSpotify() },
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }

            item {
                NavTile("Confirm identified music", "Check each CD or record was recognised correctly", toReview, needsYou = true) {
                    navigate(Screen.REVIEW)
                }
            }
            item {
                NavTile("Choose Spotify matches", "Pick the right album when unsure", toPick, needsYou = true) {
                    navigate(Screen.PICK)
                }
            }
            item {
                NavTile("Follow-up list", "Not identified or not on Spotify", followUp, needsYou = false) {
                    navigate(Screen.FOLLOW_UP)
                }
            }
            item {
                NavTile(
                    "All music",
                    "${count(Status.SAVED)} added \u00b7 ${count(Status.ALREADY_SAVED)} already in library",
                    items.size,
                    needsYou = false,
                ) { navigate(Screen.ALL) }
            }
        }
    }

    if (showingAbout) AboutDialog { showingAbout = false }
}

/** Front page menu. Add new options here as further DropdownMenuItems. */
@Composable
private fun HomeMenu(onSettings: () -> Unit, onAbout: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { SymbolIcon(R.drawable.ic_menu, "Menu") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { SymbolIcon(R.drawable.ic_settings, null) },
                onClick = {
                    open = false
                    onSettings()
                },
            )
            DropdownMenuItem(
                text = { Text("About") },
                leadingIcon = { SymbolIcon(R.drawable.ic_info, null) },
                onClick = {
                    open = false
                    onAbout()
                },
            )
        }
    }
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("cdcat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AboutRow("Version", "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
                AboutRow("Built", BuildConfig.BUILD_DATE)
                Text(
                    "Scan CDs and add them to your Spotify library. Free software under the GPL-3.0.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** A tile leading with a count circle: gold when something needs the user. */
@Composable
private fun NavTile(title: String, subtitle: String, count: Int, needsYou: Boolean, onClick: () -> Unit) {
    Tile(onClick = onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            CountCircle(count, needsYou)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Rounded message tile with one action. */
@Composable
private fun Banner(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    container: Color,
    content: Color,
) {
    Tile(color = container) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SymbolIcon(icon, null, tint = content)
                Text(title, style = MaterialTheme.typography.titleMedium, color = content, modifier = Modifier.padding(start = 12.dp))
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = content)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onAction) { Text(action) }
            }
        }
    }
}
