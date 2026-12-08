package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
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

    ScreenScaffold(
        title = "cdcat",
        onBack = null,
        actions = {
            IconButton(onClick = { app.processNow() }) { Icon(Icons.Filled.Refresh, contentDescription = "Process now") }
            IconButton(onClick = { navigate(Screen.SETTINGS) }) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!settings.spotifyConnected) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            when {
                                settings.spotifyNeedsReconnect -> "Spotify needs you to sign in again."
                                waitingForSpotify > 0 -> "$waitingForSpotify CDs are waiting for Spotify."
                                else -> "Spotify isn't connected yet."
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text("You can scan and confirm CDs now; they'll be added once Spotify is connected.")
                        OutlinedButton(onClick = { navigate(Screen.SETTINGS) }) { Text("Open Settings") }
                    }
                }
            }

            if (settings.spotifyPausedUntil > System.currentTimeMillis()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Spotify processing is paused", style = MaterialTheme.typography.titleSmall)
                        Text(settings.spotifyPauseReason ?: "Spotify asked cdcat to wait.")
                        if (settings.spotifyPausedUntil != Long.MAX_VALUE) {
                            val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                                .format(java.util.Date(settings.spotifyPausedUntil))
                            Text("Resumes automatically after $time.", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { app.resumeSpotify() }) { Text("Try again now") }
                    }
                }
            }

            Button(
                onClick = { navigate(Screen.SCAN) },
                modifier = Modifier.fillMaxWidth().height(72.dp),
            ) {
                Text("Scan CDs", style = MaterialTheme.typography.titleLarge)
            }

            HomeEntry("Confirm identified CDs", toReview, highlight = toReview > 0) { navigate(Screen.REVIEW) }
            HomeEntry("Choose Spotify matches", toPick, highlight = toPick > 0) { navigate(Screen.PICK) }
            HomeEntry("Follow-up list", followUp, highlight = false) { navigate(Screen.FOLLOW_UP) }
            HomeEntry("All CDs", items.size, highlight = false) { navigate(Screen.ALL) }

            val summary = buildString {
                append("${count(Status.SAVED)} added · ${count(Status.ALREADY_SAVED)} already in library")
                if (inProgress > 0) append(" · $inProgress in progress")
            }
            Text(summary, style = MaterialTheme.typography.bodyMedium)
            activity?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun HomeEntry(label: String, count: Int, highlight: Boolean, onClick: () -> Unit) {
    val text = "$label ($count)"
    if (highlight) {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(text) }
    } else {
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(text) }
    }
}
