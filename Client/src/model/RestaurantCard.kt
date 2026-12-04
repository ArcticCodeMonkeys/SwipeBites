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
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Popular dishes, most popular first. Empty for restaurants without a scraped menu. */
    val menuItems: List<MenuItem> = emptyList(),
    /** Why the recommendation engine picked this restaurant, if it gave a reason. */
    val reason: String? = null,
    /** Opening hours right now, e.g. "Open until 10 PM". */
    val hoursNote: String? = null,
    /** More photos of the restaurant, tried in order when [photoUrl] doesn't load. */
    val photoUrls: List<String> = emptyList()
) {
    val hasMenu: Boolean get() = menuItems.isNotEmpty() || !menuUrl.isNullOrBlank()

    /** Every photo to try, main photo first. */
    val photoCandidates: List<String> get() = (listOfNotNull(photoUrl) + photoUrls).distinct()
}

/**
 * A Google Maps directions link to the restaurant, from the user's current location.
 * Null if the server didn't send coordinates.
 */
fun googleMapsDirectionsUrl(card: RestaurantCard): String? {
    val lat = card.latitude ?: return null
    val lng = card.longitude ?: return null
    return "https://www.google.com/maps/dir/?api=1&destination=$lat,$lng"
}
