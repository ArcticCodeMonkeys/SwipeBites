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
    val address: String? = null
)
