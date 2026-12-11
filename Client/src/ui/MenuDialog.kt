// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and reviewed by Carter:
// UI refinements. See the GenAI section of the README.

package ui

import MenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.example.cs346_project.ui.theme.SwipeBitesColors
import kotlinx.coroutines.launch
import model.RestaurantCard

private val FEATURED_CARD_WIDTH = 164.dp
private val FEATURED_CARD_SPACING = 10.dp

/** The restaurant's featured menu photos and popular dishes with prices, opened by tapping its card. */
@Composable
fun MenuDialog(card: RestaurantCard, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val menuUrl = card.menuUrl?.takeIf { it.isNotBlank() }
    var failedPhotoUrls by remember(card.restaurantId) { mutableStateOf(emptySet<String>()) }
    val featuredPhotos = card.featuredMenuPhotos.filterNot { it in failedPhotoUrls }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(card.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                if (featuredPhotos.isEmpty() && card.menuItems.isEmpty()) {
                    Text(
                        "No menu preview for this restaurant yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    // weight(fill = false) lets a long menu scroll while the buttons stay on screen
                    LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                        if (featuredPhotos.isNotEmpty()) {
                            item(key = "featured-menu-items") {
                                FeaturedMenuItemsSection(
                                    restaurantName = card.name,
                                    photoUrls = featuredPhotos,
                                    onPhotoError = { failed -> failedPhotoUrls = failedPhotoUrls + failed },
                                    modifier = Modifier.padding(
                                        bottom = if (card.menuItems.isNotEmpty()) 16.dp else 0.dp
                                    )
                                )
                            }
                        }

                        if (card.menuItems.isNotEmpty()) {
                            item(key = "popular-dishes-header") {
                                Text(
                                    "Popular dishes",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            items(card.menuItems) { item ->
                                MenuItemRow(item)
                                HorizontalDivider()
                            }
                            item(key = "prices-disclaimer") {
                                Text(
                                    "Prices are from online ordering and may differ in store.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        }
                    }
                }

                if (menuUrl != null) {
                    Button(onClick = { uriHandler.openUri(menuUrl) }, modifier = Modifier.fillMaxWidth()) {
                        Text("See full menu")
                    }
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Close") }
            }
        }
    }
}

@Composable
private fun FeaturedMenuItemsSection(
    restaurantName: String,
    photoUrls: List<String>,
    onPhotoError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { (FEATURED_CARD_WIDTH + FEATURED_CARD_SPACING).toPx() }
    val showArrows = listState.canScrollBackward || listState.canScrollForward

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Featured menu items",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (showArrows) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { coroutineScope.launch { listState.animateScrollBy(-scrollStepPx) } },
                        enabled = listState.canScrollBackward,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Scroll featured items left",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { coroutineScope.launch { listState.animateScrollBy(scrollStepPx) } },
                        enabled = listState.canScrollForward,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Scroll featured items right",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                // Desktop LazyRow doesn't drag-scroll with a mouse by default; leave touch native.
                .pointerInput(listState) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.type != PointerType.Mouse) return@awaitEachGesture
                        var lastX = down.position.x
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val deltaX = change.position.x - lastX
                            lastX = change.position.x
                            if (deltaX != 0f) {
                                change.consume()
                                coroutineScope.launch { listState.scrollBy(-deltaX) }
                            }
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(FEATURED_CARD_SPACING)
        ) {
            items(photoUrls, key = { it }) { url ->
                FeaturedMenuPhotoCard(
                    url = url,
                    contentDescription = "Featured menu item at $restaurantName",
                    onError = { onPhotoError(url) },
                    modifier = if (photoUrls.size == 1) {
                        Modifier.fillParentMaxWidth().height(160.dp)
                    } else {
                        Modifier.size(width = FEATURED_CARD_WIDTH, height = 128.dp)
                    }
                )
            }
        }
    }
}

@Composable
private fun FeaturedMenuPhotoCard(
    url: String,
    contentDescription: String,
    onError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SwipeBitesColors.extra.photoPlaceholder)
        ) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { onError() }
            )
        }
    }
}

@Composable
private fun MenuItemRow(item: MenuItem) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            item.calories?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item.price?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        }
    }
}
