// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and Claude Code
// (Anthropic, Claude Opus 5.5) and reviewed by Carter: UI refinements. See the GenAI section of
// the README.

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
import Message
import androidx.compose.ui.text.style.TextAlign
import model.FilterCriteria
import model.RestaurantCard
import viewModel.SwipeViewModel

@Composable
fun SwipeDeckScreen(
    viewModel: SwipeViewModel,
    sessionUsers: List<String> = emptyList(),
    onSwipe: (card: RestaurantCard, isLiked: Boolean) -> Unit,
    onLeaveSession: () -> Unit = {},
    onUsersClick: () -> Unit = {},
    /** Set once the whole group has swiped every card without a match. */
    exhausted: Message.DeckExhausted? = null,
    isAdmin: Boolean = false,
    /** True while the admin's expand or pick request is on its way. */
    isResolvingExhausted: Boolean = false,
    onExpandSearch: (FilterCriteria) -> Unit = {},
    onPickBestMatch: () -> Unit = {}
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

            uiState.isDeckEmpty && exhausted != null -> {
                SearchExhaustedPanel(
                    filters = exhausted.filters,
                    isAdmin = isAdmin,
                    noNewRestaurants = exhausted.noNewRestaurants,
                    canPickBest = exhausted.canPickBest,
                    isWorking = isResolvingExhausted,
                    onExpandSearch = onExpandSearch,
                    onPickBestMatch = onPickBestMatch,
                    modifier = Modifier.fillMaxWidth().padding(top = 112.dp)
                )
            }

            uiState.isDeckEmpty -> {
                Text(
                    text = "You've seen every restaurant.\nWaiting for the others to finish swiping...",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp)
                )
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
                                onSwipe(card, true)
                                viewModel.onSwipe(card.restaurantId, true)
                            },
                            onSwipeLeft = {
                                onSwipe(card, false)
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
