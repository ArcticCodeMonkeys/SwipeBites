package ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import model.FilterCriteria

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterPanelScreen(
    initialFilters: FilterCriteria,
    onApply: (FilterCriteria) -> Unit,
    onCloseClick: () -> Unit
) {
    // State variables to track the current slider and toggle values
    var distance by remember(initialFilters) { mutableFloatStateOf(initialFilters.maxDistanceKm) }
    var rating by remember(initialFilters) { mutableFloatStateOf(initialFilters.minimumRating) }
    var priceLevel by remember(initialFilters) { mutableStateOf(initialFilters.maxPriceLevel) }
    var vegetarian by remember(initialFilters) { mutableStateOf(initialFilters.vegetarian) }
    var vegan by remember(initialFilters) { mutableStateOf(initialFilters.vegan) }
    var halal by remember(initialFilters) { mutableStateOf(initialFilters.halal) }
    var glutenFree by remember(initialFilters) { mutableStateOf(initialFilters.glutenFree) }

    // Orange and the background only: Material would draw selected chips and the
    // slider's unfilled track in the theme's green
    val scheme = MaterialTheme.colorScheme
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = scheme.background,
        selectedContainerColor = scheme.primary,
        selectedLabelColor = scheme.onPrimary,
        selectedLeadingIconColor = scheme.onPrimary
    )
    val sliderColors = SliderDefaults.colors(
        thumbColor = scheme.primary,
        activeTrackColor = scheme.primary,
        activeTickColor = scheme.onPrimary,
        inactiveTrackColor = scheme.surfaceVariant,
        inactiveTickColor = scheme.primary
    )

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Filters", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onCloseClick) {
                    Text("Close")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            Text("Distance: ${distance.toInt()} km", fontWeight = FontWeight.Medium)
            Slider(
                value = distance,
                onValueChange = { distance = it },
                colors = sliderColors,
                valueRange = 1f..50f
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text("Minimum Rating: ${rating.toString()} Stars", fontWeight = FontWeight.Medium)
            Slider(
                value = rating,
                onValueChange = { rating = it },
                colors = sliderColors,
                valueRange = 1f..5f,
                steps = 7 // Allows half-star increments
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text("Maximum Price", fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = priceLevel == null,
                    onClick = { priceLevel = null },
                    colors = chipColors,
                    label = { Text("Any") }
                )
                listOf("$", "$$", "$$$").forEach { level ->
                    FilterChip(
                        selected = priceLevel == level,
                        onClick = { priceLevel = level },
                        colors = chipColors,
                    label = { Text(level) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text("Dietary Restrictions", fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = vegetarian,
                    onClick = { vegetarian = !vegetarian },
                    colors = chipColors,
                    label = { Text("Vegetarian") }
                )
                FilterChip(
                    selected = vegan,
                    onClick = { vegan = !vegan },
                    colors = chipColors,
                    label = { Text("Vegan") }
                )
                FilterChip(
                    selected = halal,
                    onClick = { halal = !halal },
                    colors = chipColors,
                    label = { Text("Halal") }
                )
                FilterChip(
                    selected = glutenFree,
                    onClick = { glutenFree = !glutenFree },
                    colors = chipColors,
                    label = { Text("Gluten Free") }
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = {
                    onApply(
                        FilterCriteria(
                            maxDistanceKm = distance,
                            minimumRating = rating,
                            maxPriceLevel = priceLevel,
                            vegetarian = vegetarian,
                            vegan = vegan,
                            halal = halal,
                            glutenFree = glutenFree
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Apply Filters", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
