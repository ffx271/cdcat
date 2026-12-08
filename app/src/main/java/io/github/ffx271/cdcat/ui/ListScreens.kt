package io.github.ffx271.cdcat.ui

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.CdcatApp
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.Status
import io.github.ffx271.cdcat.logic.Barcodes
import kotlinx.coroutines.launch

/** CDs that couldn't be identified or found on Spotify, to deal with later (or ignore). */
@Composable
fun FollowUpScreen(app: CdcatApp, actions: Actions, onBack: () -> Unit) {
    val all by app.store.items.collectAsState()
    var showIgnored by rememberSaveable { mutableStateOf(false) }
    val items = all.filter { it.needsFollowUp && (showIgnored || !it.ignored) }.sortedByDescending { it.updatedAt }
    val ignoredCount = all.count { it.needsFollowUp && it.ignored }
    val scope = rememberCoroutineScope()
    var toDelete by remember { mutableStateOf<Item?>(null) }

    ScreenScaffold(title = "Follow-up (${items.size})", onBack = onBack) { padding ->
        Column(Modifier.padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show ignored ($ignoredCount)", modifier = Modifier.weight(1f))
                Switch(checked = showIgnored, onCheckedChange = { showIgnored = it })
            }
            val withErrors = items.filter { it.error != null }
            if (withErrors.isNotEmpty()) {
                OutlinedButton(
                    onClick = { scope.launch { withErrors.forEach { actions.retry(it) } } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) { Text("Retry all ${withErrors.size} with errors") }
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("Nothing needs attention.", style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    items(items, key = { it.barcode }) { item ->
                        Column {
                            ItemRow(item)
                            Text(
                                "Barcode ${Barcodes.display(item.barcode)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { scope.launch { actions.setIgnored(item, !item.ignored) } }) {
                                    Text(if (item.ignored) "Un-ignore" else "Ignore")
                                }
                                TextButton(onClick = { scope.launch { actions.retry(item) } }) {
                                    Text(retryLabel(item))
                                }
                                TextButton(onClick = { toDelete = item }) { Text("Delete") }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    toDelete?.let { item -> ConfirmDelete(item, onDismiss = { toDelete = null }) { scope.launch { actions.delete(item) }; toDelete = null } }
}

private fun retryLabel(item: Item): String = when {
    item.error != null -> "Retry"
    item.status == Status.REJECTED -> "Review again"
    else -> "Try again"
}

/** Everything scanned, newest first. */
@Composable
fun AllItemsScreen(app: CdcatApp, actions: Actions, onBack: () -> Unit) {
    val all by app.store.items.collectAsState()
    val items = all.sortedByDescending { it.updatedAt }
    val scope = rememberCoroutineScope()
    val open = openInBrowser()
    var toDelete by remember { mutableStateOf<Item?>(null) }

    ScreenScaffold(title = "All CDs (${items.size})", onBack = onBack) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(items, key = { it.barcode }) { item ->
                Column {
                    ItemRow(item)
                    Row {
                        item.chosen?.let { c -> TextButton(onClick = { open(c.webUrl) }) { Text("Open in Spotify") } }
                        TextButton(onClick = { toDelete = item }) { Text("Delete") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    toDelete?.let { item -> ConfirmDelete(item, onDismiss = { toDelete = null }) { scope.launch { actions.delete(item) }; toDelete = null } }
}

@Composable
private fun ConfirmDelete(item: Item, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete this CD?") },
        text = {
            Text(
                "Removes ${item.release?.title ?: "barcode " + Barcodes.display(item.barcode)} from cdcat so it can be scanned " +
                    "again. Nothing is removed from Spotify.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
