package model

data class RestaurantCard(
    val restaurantId: String,
    val name: String,
    val photoUrl: String?,
    val priceTier: String,
    val rating: Float,
    val distanceString: String,
    val displayTags: List<String>,
    val dietaryFlags: List<String> = emptyList(),
    val menuUrl: String? = null,
    /** Why the recommendation engine picked this restaurant, if it gave a reason. */
    val reason: String? = null
)
