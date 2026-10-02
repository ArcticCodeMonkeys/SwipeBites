package com.example.cs346_project.model

data class RestaurantCard(
    val restaurantId: String,
    val name: String,
    val imageUrls: List<String>,
    val priceTier: String,
    val rating: Float,
    val distanceString: String,
    val displayTags: List<String>
)
