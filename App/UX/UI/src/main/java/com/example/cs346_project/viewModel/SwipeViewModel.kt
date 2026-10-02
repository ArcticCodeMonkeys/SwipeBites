package com.example.cs346_project.viewmodel

import androidx.lifecycle.ViewModel
import com.example.cs346_project.model.RestaurantCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SwipeUiState(
    val deck: List<RestaurantCard> = emptyList(),
    val isLoading: Boolean = false,
    val isDeckEmpty: Boolean = true
)

class SwipeViewModel : ViewModel() {
    fun onSwipe(restaurantId: String, isLiked: Boolean) {
        _uiState.update { currentState ->
            // Remove the top card from the deck
            val updatedDeck = currentState.deck.drop(1)

            currentState.copy(
                deck = updatedDeck,
                isDeckEmpty = updatedDeck.isEmpty()
            )
        }
    }

    // Replace the empty MutableStateFlow with this dummy data initialization
    // This will be replaced once the backend + database is ready to go
    private val _uiState = MutableStateFlow(
        SwipeUiState(
            isLoading = false,
            isDeckEmpty = false,
            deck = listOf(
                RestaurantCard(
                    restaurantId = "123",
                    name = "Kinkaku Izakaya",
                    imageUrls = listOf("https://images.unsplash.com/photo-1579871494447-9811cf80d66c?q=80&w=1000"),
                    priceTier = "$$",
                    rating = 4.8f,
                    distanceString = "2.1 km away",
                    displayTags = listOf("Sushi", "Japanese")
                ),
                RestaurantCard(
                    restaurantId = "456",
                    name = "Su&Shi",
                    imageUrls = listOf("https://images.unsplash.com/photo-1579871494447-9811cf80d66c?q=80&w=1000"),
                    priceTier = "$$",
                    rating = 4.4f,
                    distanceString = "3.2 km away",
                    displayTags = listOf("Sushi", "Japanese")
                )
            )
        )
    )

    val uiState = _uiState.asStateFlow()
}