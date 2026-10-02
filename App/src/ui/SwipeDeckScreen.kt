package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import viewModel.SwipeViewModel

@Composable
fun SwipeDeckScreen(
    viewModel: SwipeViewModel,
    onSwipe: (restaurantId: String, isLiked: Boolean) -> Unit
) {
    // This automatically recomposes the UI whenever the deck state changes
    val uiState by viewModel.uiState.collectAsState()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        when {
            uiState.isLoading -> {
                CircularProgressIndicator()
            }
            uiState.isDeckEmpty -> {
                Text(text = "No more restaurants in your area!")
            }
            // 👇 Here is where the else block goes! 👇
            else -> {
                uiState.deck.asReversed().forEachIndexed { reversedIndex, card ->
                    val actualIndex = uiState.deck.lastIndex - reversedIndex
                    val isTopCard = actualIndex == 0

                    RestaurantCardView(
                        card = card,
                        modifier = Modifier,
                        onSwipeRight = {
                            if (isTopCard) {
                                onSwipe(card.restaurantId, true)
                                viewModel.onSwipe(card.restaurantId, true)
                            }
                        },
                        onSwipeLeft = {
                            if (isTopCard) {
                                onSwipe(card.restaurantId, false)
                                viewModel.onSwipe(card.restaurantId, false)
                            }
                        }
                    )
                }
            }
        }
    }
}