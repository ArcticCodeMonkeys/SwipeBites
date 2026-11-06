package viewModel

import DeckRestaurant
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
     * Populate the deck from a typed DeckDelivery message.
     */
    fun loadDeck(restaurants: List<DeckRestaurant>) {
        val cards = restaurants.map { r ->
            RestaurantCard(
                restaurantId = r.id,
                name = r.name,
                photoUrl = r.photoUrl,
                priceTier = r.priceLevel,
                rating = r.rating,
                distanceString = "${r.distanceKm} km away",
                displayTags = r.cuisineTags,
                dietaryFlags = (r.dietaryFlags + r.cuisineTags).distinct()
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
