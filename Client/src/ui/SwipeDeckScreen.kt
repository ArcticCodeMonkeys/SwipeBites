package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import model.RestaurantCard
import viewModel.SwipeViewModel

@Composable
fun SwipeDeckScreen(
    viewModel: SwipeViewModel,
    sessionUsers: List<String> = emptyList(),
    onSwipe: (restaurantId: String, restaurantName: String, isLiked: Boolean) -> Unit,
    onLeaveSession: () -> Unit = {},
    onUsersClick: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    var menuCard by remember { mutableStateOf<RestaurantCard?>(null) }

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

            else -> {
                // Only render top 3 cards for the stack visual
                val visibleCards = uiState.deck.take(3).asReversed()

                visibleCards.forEachIndexed { reversedIndex, card ->
                    val isTopCard = reversedIndex == visibleCards.lastIndex

                    key(card.restaurantId) {
                        RestaurantCardView(
                            card = card,
                            isSwipeable = isTopCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.75f)
                                .padding(16.dp),
                            onSwipeRight = {
                                onSwipe(card.restaurantId, card.name, true)
                                viewModel.onSwipe(card.restaurantId, true)
                            },
                            onSwipeLeft = {
                                onSwipe(card.restaurantId, card.name, false)
                                viewModel.onSwipe(card.restaurantId, false)
                            },
                            onClick = if (isTopCard && card.hasMenu) {
                                { menuCard = card }
                            } else null
                        )
                    }
                }
            }
        }

        Button(
            onClick = onUsersClick,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
        ) {
            Text("Users: ${sessionUsers.size}")
        }

        Button(
            onClick = onLeaveSession,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 72.dp, end = 16.dp)
        ) {
            Text("Leave session")
        }
    }

    menuCard?.let { card -> MenuDialog(card, onDismiss = { menuCard = null }) }
}
