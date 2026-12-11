// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter.
// See the GenAI section of the README.

package ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import model.FilterCriteria

/**
 * Shown when the whole group has swiped every card without a match. Everyone sees the group's
 * filters; the admin can widen them for more restaurants or have the engine pick the closest match.
 */
@Composable
fun SearchExhaustedPanel(
    filters: FilterCriteria,
    isAdmin: Boolean,
    noNewRestaurants: Boolean,
    canPickBest: Boolean,
    isWorking: Boolean,
    onExpandSearch: (FilterCriteria) -> Unit,
    onPickBestMatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isEditingFilters by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "You've run out of restaurants",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Nothing got everyone's yes. These are the group's filters:",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                describeFilters(filters).forEach { line ->
                    Text(text = line, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        if (noNewRestaurants) {
            Text(
                text = "Those filters didn't turn up any restaurants the group hasn't seen. Try loosening them further.",
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        when {
            isWorking -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
            isAdmin -> {
                Button(
                    onClick = { isEditingFilters = true },
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text("Adjust filters and keep searching", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onPickBestMatch,
                    enabled = canPickBest,
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text(if (canPickBest) "Pick the best match for us" else "No picks left")
                }
            }
            else -> Text(
                text = "Waiting for the host to adjust the filters or pick a match...",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
    }

    if (isEditingFilters) {
        Dialog(onDismissRequest = { isEditingFilters = false }) {
            FilterPanelScreen(
                initialFilters = filters,
                onApply = {
                    isEditingFilters = false
                    onExpandSearch(it)
                },
                onCloseClick = { isEditingFilters = false }
            )
        }
    }
}

/** One line per filter, in the words the filter panel uses. */
fun describeFilters(filters: FilterCriteria): List<String> {
    val dietary = listOfNotNull(
        "Vegetarian".takeIf { filters.vegetarian },
        "Vegan".takeIf { filters.vegan },
        "Halal".takeIf { filters.halal },
        "Gluten free".takeIf { filters.glutenFree }
    )
    return listOf(
        "Within ${filters.maxDistanceKm.toInt()} km",
        if (filters.minimumRating > 1f) "Rated ${formatRating(filters.minimumRating)}★ or higher" else "Any rating",
        filters.maxPriceLevel?.let { "Up to $it" } ?: "Any price",
        if (dietary.isEmpty()) "No dietary restrictions" else dietary.joinToString()
    )
}

private fun formatRating(rating: Float): String =
    if (rating % 1f == 0f) rating.toInt().toString() else rating.toString()
