package io.github.ffx271.cdcat.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.data.Item

/**
 * A deck of full-height cards, one CD each, swipeable in both directions, with position dots.
 * When a CD is dealt with it leaves [items], and the next one slides into its place.
 */
@Composable
fun CardDeck(
    items: List<Item>,
    contentPadding: PaddingValues,
    card: @Composable (item: Item, index: Int, count: Int, pager: PagerState) -> Unit,
) {
    val pager = rememberPagerState { items.size }
    // Keep the position valid when the last card is dealt with.
    LaunchedEffect(items.size) {
        if (items.isNotEmpty() && pager.currentPage > items.lastIndex) pager.scrollToPage(items.lastIndex)
    }
    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "CD ${minOf(pager.currentPage, items.lastIndex) + 1} of ${items.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            PageDots(minOf(pager.currentPage, items.lastIndex), items.size)
        }
        HorizontalPager(
            state = pager,
            key = { i -> items.getOrNull(i)?.barcode ?: i },
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 8.dp,
        ) { page ->
            items.getOrNull(page)?.let { card(it, page, items.size, pager) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Footer hint on a card. */
@Composable
fun SwipeHint(index: Int, count: Int, color: androidx.compose.ui.graphics.Color) {
    if (count <= 1) return
    Text(
        if (index < count - 1) "Swipe for the next CD" else "Swipe back for earlier CDs",
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}
