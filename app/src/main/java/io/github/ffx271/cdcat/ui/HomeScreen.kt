package io.github.ffx271.cdcat.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.data.Status

@Composable
fun HomeScreen(app: CdcatApp, navigate: (Screen) -> Unit) {
    val items by app.store.items.collectAsState()
    val settings by app.settings.state.collectAsState()
    val activity by app.processor.activity.collectAsState()

    fun count(vararg s: Status) = items.count { it.status in s }
    val toReview = count(Status.AWAITING_CONFIRM)
    val toPick = count(Status.NEEDS_PICK)
    val followUp = items.count { it.needsFollowUp && !it.ignored }
    val inProgress = items.count { it.error == null && it.status in setOf(Status.SCANNED, Status.CONFIRMED, Status.PICKED) }
    val waitingForSpotify = items.count { it.status == Status.CONFIRMED || it.status == Status.PICKED }
    val paused = settings.spotifyPausedUntil > System.currentTimeMillis()

    ScreenScaffold(
        title = "cdcat",
        onBack = null,
        large = true,
        actions = {
            IconButton(onClick = { app.processNow() }) { SymbolIcon(R.drawable.ic_refresh, "Process now") }
            IconButton(onClick = { navigate(Screen.SETTINGS) }) { SymbolIcon(R.drawable.ic_settings, "Settings") }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { navigate(Screen.SCAN) },
                icon = { SymbolIcon(R.drawable.ic_barcode_scanner, null) },
                text = { Text("Scan CDs") },
            )
        },
    ) { padding ->
        // Bottom padding leaves room for the floating action button.
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 96.dp)) {
            if (activity != null || inProgress > 0) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            activity ?: "$inProgress CDs waiting to be processed",
                            style = MaterialTheme.typography.bodySmall,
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

            item { SectionHeader("Needs you") }
            item {
                NavItem(R.drawable.ic_fact_check, "Confirm identified CDs", "Check each CD was recognised correctly", toReview, true) {
                    navigate(Screen.REVIEW)
                }
            }
            item {
                NavItem(R.drawable.ic_touch_app, "Choose Spotify matches", "Pick the right album when unsure", toPick, true) {
                    navigate(Screen.PICK)
                }
            }
            item {
                NavItem(R.drawable.ic_error, "Follow-up list", "Not identified or not on Spotify", followUp, false) {
                    navigate(Screen.FOLLOW_UP)
                }
            }

            item { SectionHeader("Collection") }
            item {
                NavItem(
                    R.drawable.ic_library_music,
                    "All CDs",
                    "${count(Status.SAVED)} added · ${count(Status.ALREADY_SAVED)} already in library",
                    items.size,
                    false,
                ) { navigate(Screen.ALL) }
            }
        }
    }
}

/** Material list item used for navigation, with a badge when something needs attention. */
@Composable
private fun NavItem(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    count: Int,
    highlight: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { SymbolIcon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            if (highlight && count > 0) {
                Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Text("$count")
                }
            } else {
                Text("$count", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

/** Prominent message with one action, following the Material banner pattern. */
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
    Card(
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SymbolIcon(icon, null, tint = content)
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp))
            }
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onAction) { Text(action) }
            }
        }
    }
}
