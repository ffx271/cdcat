@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ffx271.cdcat.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.logic.Barcodes

@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = actions,
            )
        },
        content = content,
    )
}

/**
 * Cover art that falls back to a second URL (e.g. the release-group cover) and then a placeholder.
 * Spotify artwork ([spotifyArtwork]) is shown uncropped with 4dp corners, per Spotify's design guidelines.
 */
@Composable
fun CoverImage(url: String?, fallbackUrl: String?, size: Dp, modifier: Modifier = Modifier, spotifyArtwork: Boolean = false) {
    var current by remember(url, fallbackUrl) { mutableStateOf(url ?: fallbackUrl) }
    var failed by remember(url, fallbackUrl) { mutableStateOf(current == null) }
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text("No cover", style = MaterialTheme.typography.labelSmall)
        } else {
            AsyncImage(
                model = current,
                contentDescription = "Cover",
                contentScale = if (spotifyArtwork) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    if (current != fallbackUrl && fallbackUrl != null) current = fallbackUrl else failed = true
                },
            )
        }
    }
}

/** Two-line description of an identified release. */
@Composable
fun ReleaseDetails(r: ReleaseInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(r.artistDisplay, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val line1 = listOfNotNull(r.year?.toString(), r.country, r.format).joinToString(" · ")
        if (line1.isNotBlank()) Text(line1, style = MaterialTheme.typography.bodySmall)
        val line2 = listOfNotNull(r.label, r.catalogNumber).joinToString(" · ")
        if (line2.isNotBlank()) Text(line2, style = MaterialTheme.typography.bodySmall)
        val tracks = listOfNotNull(
            r.trackCount?.let { "$it tracks" },
            r.discCount?.takeIf { it > 1 }?.let { "$it discs" },
            "via ${r.source}",
        ).joinToString(" · ")
        Text(tracks, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Compact row for lists: cover, title/artist (or barcode), status and any note/error. */
@Composable
fun ItemRow(item: Item, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val r = item.release
    Row(modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverImage(
            url = r?.coverUrl,
            fallbackUrl = r?.altCoverUrl,
            size = 56.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                r?.title ?: "Barcode ${Barcodes.display(item.barcode)}",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (r != null) {
                Text(r.artistDisplay, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                item.status.label + if (item.ignored) " (ignored)" else "",
                style = MaterialTheme.typography.labelMedium,
                color = if (item.needsFollowUp) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            val extra = item.error ?: item.note
            if (extra != null) {
                Text(extra, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
fun openInBrowser(): (String) -> Unit {
    val context = LocalContext.current
    return { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
