package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.Status
import io.github.ffx271.cdcat.logic.Barcodes
import kotlinx.coroutines.launch

/** Confirm (or reject) what each barcode was identified as: one swipeable card per CD. */
@Composable
fun ReviewScreen(app: CdcatApp, actions: Actions, onBack: () -> Unit) {
    val all by app.store.items.collectAsState()
    val items = all.filter { it.status == Status.AWAITING_CONFIRM }.sortedBy { it.scannedAt }
    val stillLookingUp = all.count { it.status == Status.SCANNED }
    val scope = rememberCoroutineScope()

    ScreenScaffold(title = "Confirm CDs", onBack = onBack, closeIcon = true) { padding ->
        if (items.isEmpty()) {
            EmptyState(
                icon = if (stillLookingUp > 0) R.drawable.ic_sync else R.drawable.ic_task_alt,
                title = if (stillLookingUp > 0) "Still identifying $stillLookingUp CDs" else "All caught up",
                body = if (stillLookingUp > 0) "They'll appear here when ready." else "Nothing needs confirming.",
                modifier = Modifier.padding(padding),
            )
        } else {
            CardDeck(items, padding) { item, index, count, _ ->
                ReviewCard(
                    item = item,
                    index = index,
                    count = count,
                    onConfirm = { scope.launch { actions.confirm(item) } },
                    onReject = { scope.launch { actions.reject(item) } },
                    onShowRelease = { i -> scope.launch { actions.showRelease(item, i) } },
                )
            }
        }
    }
}

@Composable
private fun ReviewCard(
    item: Item,
    index: Int,
    count: Int,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
    onShowRelease: (Int) -> Unit,
) {
    val r = item.release ?: return
    val c = MaterialTheme.colorScheme
    val soft = c.onPrimaryContainer.copy(alpha = 0.85f)
    FullCard(c.primaryContainer, c.onPrimaryContainer) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (item.isPhoto) {
                Text("Your photos", style = MaterialTheme.typography.labelLarge, color = soft)
                YourPhotos(item.photos, size = 120.dp)
                Text("Is this your record?", style = MaterialTheme.typography.labelLarge, color = soft)
                CoverImage(r.coverUrl, r.altCoverUrl, size = 160.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
                r.photoScore?.let {
                    Text(
                        "Agrees with your photos: ${(it * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = soft,
                    )
                }
            } else {
                Text("Is this your CD?", style = MaterialTheme.typography.labelLarge, color = soft)
                CoverImage(r.coverUrl, r.altCoverUrl, size = 200.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(r.artistDisplay, style = MaterialTheme.typography.titleMedium, color = soft)
                Text(r.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                val details = listOfNotNull(
                    r.year?.toString(), r.country, r.format, r.trackCount?.let { "$it tracks" },
                ).joinToString(" \u00b7 ")
                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodyLarge, color = soft)
                val label = listOfNotNull(r.label, r.catalogNumber).joinToString(" \u00b7 ")
                if (label.isNotBlank()) Text(label, style = MaterialTheme.typography.bodyMedium, color = soft)
                Text(
                    (if (item.isPhoto) "From your photos" else "Barcode ${Barcodes.display(item.barcode)}") + " \u00b7 via ${r.source}",
                    style = MaterialTheme.typography.labelSmall,
                    color = soft,
                )
            }
            if (item.releases.size > 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val onGreen = ButtonDefaults.textButtonColors(contentColor = c.onPrimaryContainer)
                    TextButton(enabled = item.selectedRelease > 0, colors = onGreen, onClick = { onShowRelease(item.selectedRelease - 1) }) {
                        Text("\u2039 Previous")
                    }
                    Text(
                        "Match ${item.selectedRelease + 1} of ${item.releases.size}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = soft,
                    )
                    TextButton(
                        enabled = item.selectedRelease < item.releases.size - 1,
                        colors = onGreen,
                        onClick = { onShowRelease(item.selectedRelease + 1) },
                    ) { Text("Next \u203a") }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GoldButton("Confirm", onConfirm, Modifier.fillMaxWidth())
            TextButton(
                onClick = onReject,
                colors = ButtonDefaults.textButtonColors(contentColor = c.onPrimaryContainer),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Not this", style = MaterialTheme.typography.titleMedium) }
            SwipeHint(index, count, soft)
        }
    }
}
