data class Restaurant(
    val id: String,
    val name: String,
    val rating: Float,
    val priceTier: String,
    val distanceKm: Float,
    val cuisineTags: List<String>,
    val dietaryFlags: List<String> = emptyList()
)
