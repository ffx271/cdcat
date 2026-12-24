@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.ffx271.cdcat.ui

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.ffx271.cdcat.R
import io.github.ffx271.cdcat.data.Item
import io.github.ffx271.cdcat.data.ReleaseInfo
import io.github.ffx271.cdcat.data.Status
import io.github.ffx271.cdcat.logic.Barcodes

/**
 * Standard Material 3 screen frame: top app bar (large and collapsing on top-level screens),
 * optional floating action button and snackbar host.
 */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    large: Boolean = false,
    /** Show a close (✕) button instead of a back arrow: for task screens such as scanning. */
    closeIcon: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = if (large) {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    } else {
        TopAppBarDefaults.pinnedScrollBehavior()
    }
    val navigationIcon: @Composable () -> Unit = {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                if (closeIcon) {
                    SymbolIcon(R.drawable.ic_close, "Back to home")
                } else {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (large) {
                LargeTopAppBar(
                    title = { Text(title) },
                    navigationIcon = navigationIcon,
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            } else {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = navigationIcon,
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        snackbarHost = { if (snackbarHostState != null) SnackbarHost(snackbarHostState) },
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/** A Material Symbols icon from res/drawable. */
@Composable
fun SymbolIcon(@DrawableRes id: Int, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    if (tint == Color.Unspecified) {
        Icon(painterResource(id), contentDescription, modifier)
    } else {
        Icon(painterResource(id), contentDescription, modifier, tint = tint)
    }
}

/** Centered empty state: icon, headline and supporting text. */
@Composable
fun EmptyState(@DrawableRes icon: Int, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SymbolIcon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Section header used above groups of list items. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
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
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            SymbolIcon(
                R.drawable.ic_album,
                contentDescription = "No cover",
                modifier = Modifier.size(size / 2),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

/** Description of an identified release, using Material type roles. */
@Composable
fun ReleaseDetails(r: ReleaseInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(r.title, style = MaterialTheme.typography.titleMedium)
        Text(r.artistDisplay, style = MaterialTheme.typography.bodyMedium)
        val line1 = listOfNotNull(r.year?.toString(), r.country, r.format).joinToString(" · ")
        if (line1.isNotBlank()) {
            Text(line1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val line2 = listOfNotNull(r.label, r.catalogNumber).joinToString(" · ")
        if (line2.isNotBlank()) {
            Text(line2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val tracks = listOfNotNull(
            r.trackCount?.let { "$it tracks" },
            r.discCount?.takeIf { it > 1 }?.let { "$it discs" },
            "via ${r.source}",
        ).joinToString(" · ")
        Text(tracks, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Icon and colour for an item's status. */
@Composable
fun statusIcon(item: Item): Pair<Int, Color> {
    val c = MaterialTheme.colorScheme
    return when {
        item.error != null -> R.drawable.ic_error to c.error
        item.status == Status.SAVED -> R.drawable.ic_check_circle to c.primary
        item.status == Status.ALREADY_SAVED -> R.drawable.ic_task_alt to c.primary
        item.status.isFailure -> R.drawable.ic_error to c.error
        item.status == Status.AWAITING_CONFIRM -> R.drawable.ic_fact_check to c.tertiary
        item.status == Status.NEEDS_PICK -> R.drawable.ic_touch_app to c.tertiary
        else -> R.drawable.ic_sync to c.onSurfaceVariant
    }
}

/** A pale green rounded tile, as used for every list in the app. */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = color, modifier = modifier.fillMaxWidth().heightIn(min = 80.dp)) { content() }
    } else {
        Surface(shape = shape, color = color, modifier = modifier.fillMaxWidth().heightIn(min = 80.dp)) { content() }
    }
}

/** Round badge with a number: gold when something needs the user, green otherwise. */
@Composable
fun CountCircle(count: Int, needsYou: Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (needsYou && count > 0) c.tertiary else c.primary,
        contentColor = if (needsYou && count > 0) c.onTertiary else c.onPrimary,
        modifier = modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(if (count > 999) "999+" else "$count", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** A full-height card with large rounded corners; the content scrolls if it doesn't fit. */
@Composable
fun FullCard(
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(shape = RoundedCornerShape(28.dp), color = color, contentColor = contentColor, modifier = modifier.fillMaxSize()) {
        BoxWithConstraints {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                content = content,
            )
        }
    }
}

/** Position dots for swipeable cards; the current one is a wider pill. */
@Composable
fun PageDots(page: Int, count: Int, modifier: Modifier = Modifier) {
    if (count <= 1) return
    // With many cards, show a window of dots around the current one.
    val maxDots = 9
    val start = (page - maxDots / 2).coerceIn(0, (count - maxDots).coerceAtLeast(0))
    val end = minOf(count, start + maxDots)
    Row(
        modifier.clearAndSetSemantics { contentDescription = "Card ${page + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (i in start until end) {
            val on = i == page
            Box(
                Modifier
                    .height(8.dp)
                    .width(if (on) 24.dp else 8.dp)
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
    }
}

/** Primary action in gold on a green card, 56dp tall. */
@Composable
fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null) {
    val c = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = c.tertiary, contentColor = c.onTertiary),
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        if (icon != null) {
            SymbolIcon(icon, null, Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** A CD as a rounded tile: cover, artist, title, and status with any note or error. */
@Composable
fun ItemTile(item: Item, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, below: (@Composable () -> Unit)? = null) {
    val r = item.release
    val (icon, color) = statusIcon(item)
    Tile(modifier) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverImage(url = r?.coverUrl, fallbackUrl = r?.altCoverUrl, size = 56.dp)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    if (r != null) {
                        Text(
                            r.artistDisplay,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        r?.title ?: item.placeholderTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        SymbolIcon(icon, null, Modifier.size(16.dp), tint = color)
                        Text(
                            item.status.label + if (item.ignored) " \u00b7 ignored" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = color,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    (item.error ?: item.note)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (trailing != null) trailing()
            }
            if (below != null) below()
        }
    }
}

/** The user's own photos of a record (front, back), for comparing with candidates. */
@Composable
fun YourPhotos(paths: List<String>, size: Dp, modifier: Modifier = Modifier) {
    if (paths.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        paths.forEachIndexed { i, p ->
            AsyncImage(
                model = java.io.File(p),
                contentDescription = if (i == 0) "Your photo of the front" else "Your photo of the back",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
fun openInBrowser(): (String) -> Unit {
    val context = LocalContext.current
    return { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
