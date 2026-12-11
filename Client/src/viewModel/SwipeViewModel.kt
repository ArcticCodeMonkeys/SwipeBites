// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

package viewModel

import DeckRestaurant
import parseMenuItem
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
                photoUrls = r.photoUrls,
                menuPhotoUrls = r.menuPhotoUrls,
                priceTier = r.priceLevel,
                rating = r.rating,
                distanceString = "${r.distanceKm} km away",
                displayTags = r.cuisineTags,
                dietaryFlags = (r.dietaryFlags + r.cuisineTags).distinct(),
                menuUrl = r.menuUrl,
                menuItems = r.menuItems.map(::parseMenuItem),
                reason = r.reason,
                hoursNote = r.hoursNote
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

    /**
     * Applies a new order from the server to the cards already in the deck. The top card stays
     * put so it can't change under the user mid-swipe, and cards the server didn't list are kept
     * at the end rather than dropped.
     */
    fun reorderDeck(restaurantIds: List<String>) {
        _uiState.update { currentState ->
            if (currentState.deck.size < 2) return@update currentState
            val top = currentState.deck.first()
            val rest = currentState.deck.drop(1)
            val restById = rest.associateBy { it.restaurantId }
            val ordered = restaurantIds.distinct().mapNotNull { restById[it] }
            val orderedIds = ordered.map { it.restaurantId }.toSet()
            val unlisted = rest.filter { it.restaurantId !in orderedIds }
            currentState.copy(deck = listOf(top) + ordered + unlisted)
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
