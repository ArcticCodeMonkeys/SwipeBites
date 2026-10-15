import io.ktor.server.websocket.*

class Session(
    val id: String
) {
    val users = mutableMapOf<String, User>()
    val connections = mutableSetOf<DefaultWebSocketServerSession>()

    // Generated deck for this session (set when first user joins)
    var deck: List<Restaurant> = emptyList()

    // Swipe results: restaurantId -> (userId -> liked)
    val swipes = mutableMapOf<String, MutableMap<String, Boolean>>()

    fun recordSwipe(userId: String, restaurantId: String, liked: Boolean) {
        synchronized(this) {
            swipes.getOrPut(restaurantId) { mutableMapOf() }[userId] = liked
        }
    }
}