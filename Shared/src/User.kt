const val IDLEN = 8

class User(
    val id: String,
    val name: String,
    val latitude: Double? = null,
    val longitude: Double? = null
)
