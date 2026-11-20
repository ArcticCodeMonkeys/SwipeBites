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
    val menuItems: List<String> = emptyList(),
    val menuUrl: String? = null,
    val address: String? = null,
    /** Null when the hours are missing or unparseable; such places are never filtered as closed. */
    val hours: OpeningHours? = null
)
