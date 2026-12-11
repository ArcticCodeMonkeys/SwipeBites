// AI-generated sections: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by
// Carter: the Google Maps directions link. See the GenAI section of the README.

package model

import LocationRow
import MenuItem
import parseMenuItem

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
    val photoUrls: List<String> = emptyList(),
    /** Menu photos scraped for the restaurant, shown in the menu view. */
    val menuPhotoUrls: List<String> = emptyList()
) {
    val hasMenu: Boolean
        get() = menuItems.isNotEmpty() || featuredMenuPhotos.isNotEmpty() || !menuUrl.isNullOrBlank()

    /** Every photo to try, main photo first. */
    val photoCandidates: List<String> get() = (listOfNotNull(photoUrl) + photoUrls).distinct()

    /** Menu and gallery photos shown as featured items in the menu view, excluding the main card photo. */
    val featuredMenuPhotos: List<String>
        get() {
            val main = photoUrl?.trim()
            return (menuPhotoUrls + photoUrls)
                .asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != main }
                .distinct()
                .toList()
        }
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

/** A card for a restaurant read straight from `locations`, outside a session (so no distance or reason). */
fun LocationRow.toRestaurantCard(): RestaurantCard = RestaurantCard(
    restaurantId = id,
    name = name,
    photoUrl = photo_url,
    priceTier = price_level.orEmpty(),
    rating = rating?.takeIf { it.isFinite() } ?: 0f,
    distanceString = "",
    displayTags = cuisine_tags.orEmpty(),
    // Same merge as the server's deck, which counts cuisine tags like "vegan" as dietary flags
    dietaryFlags = (dietary_flags.orEmpty() + cuisine_tags.orEmpty()).distinct(),
    menuUrl = menu_url,
    latitude = latitude,
    longitude = longitude,
    menuItems = menu_items.orEmpty().map(::parseMenuItem),
    photoUrls = photo_urls.orEmpty(),
    menuPhotoUrls = menu_photo_urls.orEmpty()
)
