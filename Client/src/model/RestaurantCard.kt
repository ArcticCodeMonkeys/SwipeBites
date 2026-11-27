package model

import MenuItem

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
    /** Popular dishes, most popular first. Empty for restaurants without a scraped menu. */
    val menuItems: List<MenuItem> = emptyList(),
    /** Why the recommendation engine picked this restaurant, if it gave a reason. */
    val reason: String? = null
) {
    val hasMenu: Boolean get() = menuItems.isNotEmpty() || !menuUrl.isNullOrBlank()
}
