package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.SpotifyCandidate
import io.github.ffx271.cdcat.data.Status
import kotlinx.coroutines.launch

/** For CDs without a near-certain match: compare the CD with Spotify's covers and pick one. */
@Composable
fun PickScreen(app: CdcatApp, actions: Actions, onBack: () -> Unit) {
    val all by app.store.items.collectAsState()
    val items = all.filter { it.status == Status.NEEDS_PICK }.sortedBy { it.scannedAt }
    val scope = rememberCoroutineScope()
    val open = openInBrowser()

    ScreenScaffold(title = "Choose matches (${items.size})", onBack = onBack) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Nothing to choose right now.", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.barcode }) { item ->
                    PickCard(
                        item = item,
                        onPick = { c -> scope.launch { actions.pick(item, c) } },
                        onNone = { scope.launch { actions.noneOfThese(item) } },
                        onOpen = { c -> open(c.webUrl) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PickCard(
    item: Item,
    onPick: (SpotifyCandidate) -> Unit,
    onNone: () -> Unit,
    onOpen: (SpotifyCandidate) -> Unit,
) {
    val r = item.release ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Your CD", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CoverImage(r.coverUrl, r.altCoverUrl, size = 96.dp)
                Column(Modifier.weight(1f)) { ReleaseDetails(r) }
            }
            HorizontalDivider()
            Text("Tap the matching Spotify album", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            item.candidates.forEach { c ->
                OutlinedCard(Modifier.fillMaxWidth().clickable { onPick(c) }) {
                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CoverImage(c.imageUrl, null, size = 96.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(c.artists.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(c.year?.toString(), c.totalTracks?.let { "$it tracks" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "Match ${(c.score * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { onOpen(c) }, contentPadding = PaddingValues(0.dp)) { Text("Open in Spotify") }
                        }
                    }
                }
            }
            OutlinedButton(onClick = onNone, modifier = Modifier.fillMaxWidth()) { Text("None of these") }
        }
    }
}
