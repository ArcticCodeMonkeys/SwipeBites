// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and reviewed by Carter:
// the comments only. See the GenAI section of the README.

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
