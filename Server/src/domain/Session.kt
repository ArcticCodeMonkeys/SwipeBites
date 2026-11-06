import io.ktor.server.websocket.*
import model.FilterCriteria

class Session(
    val id: String
) {
    val users = mutableMapOf<String, User>()
    val connections = mutableSetOf<DefaultWebSocketServerSession>()
    val userConnections = mutableMapOf<DefaultWebSocketServerSession, String>()
    val userFilters = mutableMapOf<String, FilterCriteria>()
    var adminUserId: String? = null
    var started: Boolean = false
    var ended: Boolean = false

    // Generated deck for this session (set when first user joins)
    var deck: List<Restaurant> = emptyList()

    fun combinedFilters(): FilterCriteria =
        synchronized(this) { combineFilters(userFilters.values) }

    // Swipe results: restaurantId -> (userId -> liked)
    val swipes = mutableMapOf<String, MutableMap<String, Boolean>>()
    private val matchedRestaurants = mutableSetOf<String>()
    var lastMatchedRestaurantId: String? = null

    fun remainingDeck(userId: String): List<Restaurant> {
        synchronized(this) {
            return deck.filter { restaurant ->
                swipes[restaurant.id]?.containsKey(userId) != true
            }
        }
    }

    fun recordSwipe(userId: String, restaurantId: String, liked: Boolean): Boolean {
        synchronized(this) {
            if (ended) return false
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

    fun rejectMatch(restaurantId: String) {
        synchronized(this) {
            matchedRestaurants.remove(restaurantId)
            lastMatchedRestaurantId = null
        }
    }

    fun removeUser(userId: String) {
        synchronized(this) {
            users.remove(userId)
            userFilters.remove(userId)
            swipes.values.forEach { it.remove(userId) }
            if (adminUserId == userId) {
                adminUserId = users.keys.firstOrNull()
            }
        }
    }
}