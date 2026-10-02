package com.example.cs346_project.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.cs346_project.viewmodel.SwipeViewModel

@Composable
fun SwipeDeckScreen(viewModel: SwipeViewModel) {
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
                            if (isTopCard) viewModel.onSwipe(card.restaurantId, true)
                        },
                        onSwipeLeft = {
                            if (isTopCard) viewModel.onSwipe(card.restaurantId, false)
                        }
                    )
                }
            }
        }
    }
}