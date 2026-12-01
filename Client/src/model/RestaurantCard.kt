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
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Why the recommendation engine picked this restaurant, if it gave a reason. */
    val reason: String? = null
)

/**
 * A Google Maps directions link to the restaurant, from the user's current location.
 * Null if the server didn't send coordinates.
 */
fun googleMapsDirectionsUrl(card: RestaurantCard): String? {
    val lat = card.latitude ?: return null
    val lng = card.longitude ?: return null
    return "https://www.google.com/maps/dir/?api=1&destination=$lat,$lng"
}
