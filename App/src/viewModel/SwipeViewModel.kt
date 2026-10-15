package viewModel

import model.RestaurantCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SwipeUiState(
    val deck: List<RestaurantCard> = emptyList(),
    val isLoading: Boolean = false,
    val isDeckEmpty: Boolean = true
)

class SwipeViewModel {

    private val _uiState = MutableStateFlow(
        SwipeUiState(isLoading = true, isDeckEmpty = true, deck = emptyList())
    )
    val uiState = _uiState.asStateFlow()

    /**
     * Parse a DECK message from the server and populate the deck.
     * Format: "DECK|id,name,priceTier,rating,distanceKm,tag1+tag2;..."
     */
    fun loadDeck(deckMessage: String) {
        if (!deckMessage.startsWith("DECK|")) return

        val payload = deckMessage.removePrefix("DECK|")
        val cards = payload.split(";").mapNotNull { entry ->
            val fields = entry.split(",")
            if (fields.size < 6) return@mapNotNull null
            RestaurantCard(
                restaurantId = fields[0],
                name = fields[1],
                imageUrls = emptyList(),
                priceTier = fields[2],
                rating = fields[3].toFloatOrNull() ?: 0f,
                distanceString = "${fields[4]} km away",
                displayTags = fields[5].split("+")
            )
        }

        _uiState.update {
            SwipeUiState(
                deck = cards,
                isLoading = false,
                isDeckEmpty = cards.isEmpty()
            )
        }
    }

    fun onSwipe(restaurantId: String, isLiked: Boolean) {
        _uiState.update { currentState ->
            val updatedDeck = currentState.deck.drop(1)
            currentState.copy(
                deck = updatedDeck,
                isDeckEmpty = updatedDeck.isEmpty()
            )
        }
    }
}
