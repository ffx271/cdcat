package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import io.github.ffx271.cdcat.R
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
    val withErrors = items.filter { it.error != null }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var toDelete by remember { mutableStateOf<Item?>(null) }

    fun ignore(item: Item) = scope.launch {
        actions.setIgnored(item, true)
        val result = snackbar.showSnackbar("Ignored", actionLabel = "Undo", duration = SnackbarDuration.Short)
        // Photos are deleted only once the undo window has passed.
        if (result == SnackbarResult.ActionPerformed) actions.setIgnored(item, false) else actions.ignoreAndDeletePhotos(item)
    }

    ScreenScaffold(title = "Follow-up (${items.size})", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(Modifier.padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = showIgnored,
                    onClick = { showIgnored = !showIgnored },
                    label = { Text("Show ignored ($ignoredCount)") },
                    leadingIcon = { SymbolIcon(if (showIgnored) R.drawable.ic_visibility else R.drawable.ic_visibility_off, null) },
                )
                if (withErrors.isNotEmpty()) {
                    FilledTonalButton(onClick = { scope.launch { withErrors.forEach { actions.retry(it) } } }) {
                        SymbolIcon(R.drawable.ic_refresh, null)
                        Text("Retry all ${withErrors.size}", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            if (items.isEmpty()) {
                EmptyState(R.drawable.ic_task_alt, "Nothing needs attention", "CDs that couldn't be identified or found on Spotify appear here.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items, key = { it.barcode }) { item ->
                        ItemTile(item, below = {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 64.dp, top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    item.placeholderTitle,
                                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { scope.launch { actions.retry(item) } }) { Text(retryLabel(item)) }
                                if (item.ignored) {
                                    TextButton(onClick = { scope.launch { actions.setIgnored(item, false) } }) { Text("Un-ignore") }
                                } else {
                                    TextButton(onClick = { ignore(item) }) { Text("Ignore") }
                                }
                                IconButton(onClick = { toDelete = item }) { SymbolIcon(R.drawable.ic_delete, "Delete") }
                            }
                        })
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
    var toDelete by remember { mutableStateOf<Item?>(null) }

    ScreenScaffold(title = "All CDs (${items.size})", onBack = onBack) { padding ->
        if (items.isEmpty()) {
            EmptyState(R.drawable.ic_library_music, "No CDs yet", "Scanned CDs appear here.", Modifier.padding(padding))
        } else {
            LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.barcode }) { item ->
                    ItemTile(
                        item,
                        trailing = { IconButton(onClick = { toDelete = item }) { SymbolIcon(R.drawable.ic_delete, "Delete") } },
                        below = item.chosen?.let { c -> { Row(Modifier.padding(start = 64.dp)) { SpotifyLinkButton(c) } } },
                    )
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
        icon = { SymbolIcon(R.drawable.ic_delete, null) },
        title = { Text("Delete this CD?") },
        text = {
            Text(
                "Removes ${item.release?.title ?: item.placeholderTitle.lowercase()} from cdcat" +
                    (if (item.isPhoto) " and deletes its photos." else " so it can be scanned again.") +
                    " Nothing is removed from Spotify.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
