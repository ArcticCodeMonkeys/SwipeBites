const val IDLEN = 8

class User(
    val id: String,
    val name: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Cuisine and dietary picks from the user's profile, used to personalize the deck. */
    val preferences: List<String> = emptyList(),
    /** Verified Supabase account ID. */
    val accountId: String? = null
)
