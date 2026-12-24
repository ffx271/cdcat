package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.SpotifyCandidate
import io.github.ffx271.cdcat.data.Status
import kotlinx.coroutines.launch

/**
 * For CDs without a near-certain match: one swipeable card per CD, comparing it with Spotify's albums.
 * A light card keeps Spotify's artwork and (black) logo on the plain background its guidelines expect.
 */
@Composable
fun PickScreen(app: CdcatApp, actions: Actions, onBack: () -> Unit) {
    val all by app.store.items.collectAsState()
    val items = all.filter { it.status == Status.NEEDS_PICK }.sortedBy { it.scannedAt }
    val scope = rememberCoroutineScope()

    ScreenScaffold(title = "Choose matches", onBack = onBack, closeIcon = true) { padding ->
        if (items.isEmpty()) {
            EmptyState(
                icon = R.drawable.ic_task_alt,
                title = "Nothing to choose",
                body = "CDs with an uncertain Spotify match will appear here.",
                modifier = Modifier.padding(padding),
            )
        } else {
            CardDeck(items, padding) { item, index, count, _ ->
                PickCard(
                    item = item,
                    index = index,
                    count = count,
                    onPick = { c -> scope.launch { actions.pick(item, c) } },
                    onNone = { scope.launch { actions.noneOfThese(item) } },
                )
            }
        }
    }
}

@Composable
private fun PickCard(item: Item, index: Int, count: Int, onPick: (SpotifyCandidate) -> Unit, onNone: () -> Unit) {
    val r = item.release ?: return
    val c = MaterialTheme.colorScheme
    FullCard(c.surfaceContainerLowest, c.onSurface) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (item.isPhoto) "Your record" else "Your CD", style = MaterialTheme.typography.labelLarge, color = c.primary)
            if (item.isPhoto) YourPhotos(item.photos, size = 88.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CoverImage(r.coverUrl, r.altCoverUrl, size = 88.dp)
                Column(Modifier.weight(1f)) {
                    Text(r.artistDisplay, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                    Text(r.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(
                        listOfNotNull(r.year?.toString(), r.trackCount?.let { "$it tracks" }, r.label).joinToString(" \u00b7 "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            Text(
                "Tap the matching album",
                style = MaterialTheme.typography.labelLarge,
                color = c.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
            SpotifyAttribution()
            item.candidates.forEach { cand ->
                Tile(onClick = { onPick(cand) }) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        // Spotify artwork: uncropped, small corners, nothing on top of it.
                        CoverImage(cand.imageUrl, null, size = 88.dp, spotifyArtwork = true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // Spotify metadata is shown in full, unaltered.
                            Text(cand.name, style = MaterialTheme.typography.titleMedium)
                            Text(cand.artists.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                listOfNotNull(cand.year?.toString(), cand.totalTracks?.let { "$it tracks" })
                                    .joinToString(" \u00b7 ") + " \u00b7 match ${(cand.score * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                            )
                            SpotifyLinkButton(cand)
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            TextButton(onClick = onNone, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("None of these", style = MaterialTheme.typography.titleMedium)
            }
            SwipeHint(index, count, c.onSurfaceVariant)
        }
    }
}
