data class Restaurant(
    val id: String,
    val name: String,
    val rating: Float,
    val priceLevel: String,
    val latitude: Double,
    val longitude: Double,
    val cuisineTags: List<String>,
    val dietaryFlags: List<String> = emptyList(),
    val photoUrl: String? = null,
    val photoUrls: List<String> = emptyList(),
    val menuPhotoUrls: List<String> = emptyList(),
    val menuItems: List<String> = emptyList(),
    val menuUrl: String? = null,
    val address: String? = null,
    /** Null when the hours are missing or unparseable; such places are never filtered as closed. */
    val hours: OpeningHours? = null
)

/**
 * Locations of one chain share this key: the name lowercased, without a branch suffix
 * ("City Cafe Bakery - Ottawa St." → "citycafebakery") or punctuation. A deck shows one location
 * per key, so 27 Tim Hortons don't crowd everything else out.
 */
val Restaurant.chainKey: String
    get() = name.substringBefore(" - ").lowercase().filter { it.isLetterOrDigit() }
