import io.ktor.server.websocket.*

class Session(
    val id: String
) {
    val users = mutableMapOf<String, User>()
    val connections = mutableSetOf<DefaultWebSocketServerSession>()
    var adminUserId: String? = null
    var started: Boolean = false

    // Generated deck for this session (set when first user joins)
    var deck: List<Restaurant> = emptyList()

    // Swipe results: restaurantId -> (userId -> liked)
    val swipes = mutableMapOf<String, MutableMap<String, Boolean>>()
    private val matchedRestaurants = mutableSetOf<String>()

    fun recordSwipe(userId: String, restaurantId: String, liked: Boolean): Boolean {
        synchronized(this) {
            swipes.getOrPut(restaurantId) { mutableMapOf() }[userId] = liked

            if (restaurantId in matchedRestaurants || users.isEmpty()) {
                return false
            }

            val restaurantSwipes = swipes[restaurantId].orEmpty()
            val isMatch = users.keys.all { userId ->
                restaurantSwipes[userId] == true
            }
            if (isMatch) {
                matchedRestaurants += restaurantId
            }
            return isMatch
        }
    }

    fun removeUser(userId: String) {
        synchronized(this) {
            users.remove(userId)
            swipes.values.forEach { it.remove(userId) }
        }
    }
}