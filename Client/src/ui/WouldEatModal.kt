// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter,
// including UI refinements. See the GenAI section of the README.

package com.example.cs346_project.ui

import MIN_RESTAURANT_SEARCH_LENGTH
import com.example.cs346_project.ui.theme.SwipeBitesColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import model.RestaurantCard
import viewModel.WouldEatUiState

private const val SEARCH_DEBOUNCE_MS = 300L

/** Search restaurants to add to your Would Eat list, and remove ones already on it. */
@Composable
fun WouldEatModal(
    state: WouldEatUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: suspend (String) -> Unit,
    onAdd: (RestaurantCard) -> Unit,
    onRemove: (RestaurantCard) -> Unit,
    /** Opens the restaurant's card. */
    onOpen: (RestaurantCard) -> Unit,
    onClose: () -> Unit
) {
    // Restarts on every keystroke, cancelling the previous wait or search, so only the query the
    // user paused on is searched and an older response can't land after a newer one
    LaunchedEffect(query) {
        if (query.trim().length >= MIN_RESTAURANT_SEARCH_LENGTH) delay(SEARCH_DEBOUNCE_MS)
        onSearch(query)
    }

    val trimmedQuery = query.trim()
    val savedIds = state.savedIds

    ModalSurface {
        Text("Edit Would Eat list", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search restaurants") }
        )
        if (state.status.isNotBlank()) Text(state.status, style = MaterialTheme.typography.bodyMedium)

        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when {
                trimmedQuery.isEmpty() -> Unit
                trimmedQuery.length < MIN_RESTAURANT_SEARCH_LENGTH -> item {
                    HintText("Type at least $MIN_RESTAURANT_SEARCH_LENGTH letters to search")
                }
                state.searchResults.isEmpty() && state.searchedQuery == trimmedQuery -> item {
                    HintText("No restaurants match \"$trimmedQuery\"")
                }
                else -> items(state.searchResults, key = { "search-${it.restaurantId}" }) { card ->
                    RestaurantRow(card, onClick = { onOpen(card) }) {
                        if (card.restaurantId in savedIds) {
                            HintText("Saved")
                        } else {
                            Button(onClick = { onAdd(card) }, enabled = card.restaurantId !in state.busyIds) {
                                Text("Add")
                            }
                        }
                    }
                }
            }

            item {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider()
                    Text(
                        "Your list (${state.saved.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                    )
                }
            }
            if (state.saved.isEmpty()) {
                item { HintText("Search for a restaurant above to add it") }
            }
            items(state.saved, key = { "saved-${it.restaurantId}" }) { card ->
                RestaurantRow(card, onClick = { onOpen(card) }) {
                    TextButton(onClick = { onRemove(card) }, enabled = card.restaurantId !in state.busyIds) {
                        Text("Remove")
                    }
                }
            }
        }

        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}

/** A restaurant's photo, name and details, with [actions] on the right. Tapping the rest calls [onClick]. */
@Composable
private fun RestaurantRow(
    card: RestaurantCard,
    onClick: () -> Unit,
    actions: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SwipeBitesColors.extra.photoPlaceholder)
            ) {
                if (card.photoUrl != null) {
                    AsyncImage(
                        model = card.photoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(card.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val details = listOfNotNull(
                    card.priceTier.takeIf { it.isNotBlank() },
                    card.rating.takeIf { it > 0f }?.let { "★ ${kotlin.math.round(it * 10f) / 10f}" },
                    card.displayTags.firstOrNull()
                ).joinToString(" • ")
                if (details.isNotEmpty()) {
                    Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        actions()
    }
}
