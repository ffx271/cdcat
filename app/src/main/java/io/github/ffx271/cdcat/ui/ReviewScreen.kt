package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.Status
import io.github.ffx271.cdcat.logic.Barcodes
import kotlinx.coroutines.launch

/** Confirm (or reject) what each barcode was identified as. */
@Composable
fun ReviewScreen(app: CdcatApp, actions: Actions, onBack: () -> Unit) {
    val all by app.store.items.collectAsState()
    val items = all.filter { it.status == Status.AWAITING_CONFIRM }.sortedBy { it.scannedAt }
    val stillLookingUp = all.count { it.status == Status.SCANNED }
    val scope = rememberCoroutineScope()

    ScreenScaffold(title = "Confirm CDs (${items.size})", onBack = onBack) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (stillLookingUp > 0) "Still identifying $stillLookingUp CDs… they'll appear here." else "Nothing to confirm.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                Modifier.padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.barcode }) { item ->
                    ReviewCard(
                        item = item,
                        onConfirm = { scope.launch { actions.confirm(item) } },
                        onReject = { scope.launch { actions.reject(item) } },
                        onShowRelease = { i -> scope.launch { actions.showRelease(item, i) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(item: Item, onConfirm: () -> Unit, onReject: () -> Unit, onShowRelease: (Int) -> Unit) {
    val r = item.release ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CoverImage(r.coverUrl, r.altCoverUrl, size = 120.dp)
                Column(Modifier.weight(1f)) {
                    ReleaseDetails(r)
                    Text(
                        "Barcode ${Barcodes.display(item.barcode)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (item.releases.size > 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = item.selectedRelease > 0, onClick = { onShowRelease(item.selectedRelease - 1) }) { Text("‹ Prev") }
                    Text(
                        "Match ${item.selectedRelease + 1} of ${item.releases.size}",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        enabled = item.selectedRelease < item.releases.size - 1,
                        onClick = { onShowRelease(item.selectedRelease + 1) },
                    ) { Text("Next ›") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f)) { Text("Not this") }
                Button(onClick = onConfirm, modifier = Modifier.weight(1f)) { Text("Confirm") }
            }
        }
    }
}
