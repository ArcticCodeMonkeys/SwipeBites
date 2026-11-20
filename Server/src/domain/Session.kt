import io.ktor.server.websocket.*
import model.FilterCriteria

class Session(
    val id: String
) {
    val users = mutableMapOf<String, User>()
    val connections = mutableSetOf<DefaultWebSocketServerSession>()
    val userConnections = mutableMapOf<DefaultWebSocketServerSession, String>()
    val userFilters = mutableMapOf<String, FilterCriteria>()
    // Each member's taste history as loaded when they joined; frozen for this session's deck
    val tasteHistories = mutableMapOf<String, TasteHistory>()
    // Each member's restaurant-level history (CF, repeated rejections, recent matches)
    val swipeHistories = mutableMapOf<String, SwipeHistory>()
    var adminUserId: String? = null
    var state: ScreenState = ScreenState.Lobby
    var started: Boolean = false
    var ended: Boolean = false

    // Generated deck for this session (set when the admin starts it), in current swipe order
    var deck: List<Restaurant> = emptyList()

    // The request the deck was built from, so it can be rescored when someone joins late
    var deckRequest: DeckRequest? = null

    // The same deck with the engine's scores, so it can be re-ranked as swipes come in
    var scoredDeck: List<ScoredRestaurant> = emptyList()
        private set

    fun replaceDeck(scored: List<ScoredRestaurant>) {
        synchronized(this) {
            scoredDeck = scored
            deck = scored.map { it.restaurant }
        }
    }

    /**
     * Re-orders the deck with [reorder], given the swipes so far and the current members.
     * Does nothing for a deck set without scores or once the session has ended.
     */
    fun reorderDeck(
        reorder: (List<ScoredRestaurant>, Map<String, Map<String, Boolean>>, Set<String>) -> List<ScoredRestaurant>
    ) {
        synchronized(this) {
            if (scoredDeck.isEmpty() || ended) return
            scoredDeck = reorder(scoredDeck, swipes, users.keys.toSet())
            deck = scoredDeck.map { it.restaurant }
        }
    }

    fun combinedFilters(): FilterCriteria =
        synchronized(this) { combineFilters(userFilters.values) }

    // Swipe results: restaurantId -> (userId -> liked)
    val swipes = mutableMapOf<String, MutableMap<String, Boolean>>()
    private val matchedRestaurants = mutableSetOf<String>()
    var lastMatchedRestaurantId: String? = null

    // Every swipe recorded in the session. Unlike [swipes], this doesn't drop when a member leaves.
    var totalSwipes: Int = 0
        private set

    fun swipeCountFor(userId: String): Int =
        synchronized(this) { swipes.values.count { userId in it } }

    /** This member's swipes so far, as (restaurant categories, liked). */
    fun swipesWithCategories(userId: String): List<Pair<Set<CuisineCategory>, Boolean>> =
        synchronized(this) {
            val categoriesById = scoredDeck.associate { it.restaurant.id to it.categories }
            swipes.mapNotNull { (restaurantId, votes) ->
                val liked = votes[userId] ?: return@mapNotNull null
                categoriesById[restaurantId]?.let { it to liked }
            }
        }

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
            totalSwipes++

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
            tasteHistories.remove(userId)
            swipeHistories.remove(userId)
            swipes.values.forEach { it.remove(userId) }
            if (adminUserId == userId) {
                adminUserId = users.keys.firstOrNull()
            }
        }
    }
}