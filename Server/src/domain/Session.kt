// AI-generated sections: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6),
// and reviewed by Savit and Carter: the deck state for the recommendation pipeline and the taste
// and swipe histories. The rest was written by the team. See the GenAI section of the README.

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
    // Each member's stored taste as served at their first join; this session's swipes are added to it
    val servedTastes = mutableMapOf<String, UserTaste>()
    // Members who left after the start, by account ID, so they can rejoin where they left off
    private val departed = mutableMapOf<String, DepartedMember>()
    var adminUserId: String? = null
    var state: ScreenState = ScreenState.Lobby
    var started: Boolean = false
    var ended: Boolean = false

    /**
     * Once the admin starts, only accounts already in the session can (re)join. A new member would
     * have swiped none of the deck, and every card the group agreed on would wait on them.
     */
    val closedToNewMembers: Boolean
        get() = synchronized(this) { state != ScreenState.Lobby }

    // Generated deck for this session (set when the admin starts it), in current swipe order
    var deck: List<Restaurant> = emptyList()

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

    /**
     * Filters the admin set for the whole group when widening an exhausted search. Once set, they
     * replace the members' own filters.
     */
    var groupFilters: FilterCriteria? = null

    /** True while the admin's search expansion is loading, so a second request doesn't add the same cards. */
    var expandingSearch: Boolean = false

    fun combinedFilters(): FilterCriteria =
        synchronized(this) { groupFilters ?: combineFilters(userFilters.values) }

    /** Adds [cards] to the end of the deck, keeping the scores of the cards already there. */
    fun extendDeck(cards: List<ScoredRestaurant>) {
        synchronized(this) {
            if (ended) return
            replaceDeck(scoredDeck + cards)
            exhaustionAnnounced = false
        }
    }

    // Swipe results: restaurantId -> (userId -> liked)
    val swipes = mutableMapOf<String, MutableMap<String, Boolean>>()
    private val matchedRestaurants = mutableSetOf<String>()
    // Matches the admin turned down; they're never offered again
    private val rejectedMatches = mutableSetOf<String>()
    var lastMatchedRestaurantId: String? = null
    // Whether the pending match was picked by the engine after the deck ran out
    var lastMatchPicked: Boolean = false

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
                lastMatchPicked = false
            }
            return isMatch
        }
    }

    fun rejectMatch(restaurantId: String) {
        synchronized(this) {
            matchedRestaurants.remove(restaurantId)
            rejectedMatches += restaurantId
            lastMatchedRestaurantId = null
            lastMatchPicked = false
            exhaustionAnnounced = false
        }
    }

    /**
     * Finds a restaurant every current member has liked that hasn't matched yet, and marks it as
     * the pending match. Someone leaving can complete a match: the others may all have liked a card
     * the leaver hadn't swiped or had rejected.
     */
    fun claimMatchAmongMembers(): String? {
        synchronized(this) {
            if (!started || ended || state != ScreenState.SwipeDeck || users.isEmpty()) return null
            val restaurantId = deck.firstOrNull { restaurant ->
                restaurant.id !in matchedRestaurants &&
                    restaurant.id !in rejectedMatches &&
                    users.keys.all { swipes[restaurant.id]?.get(it) == true }
            }?.id ?: return null
            matchedRestaurants += restaurantId
            lastMatchedRestaurantId = restaurantId
            lastMatchPicked = false
            state = ScreenState.MatchFound
            return restaurantId
        }
    }

    /**
     * True when the group is swiping, every current member has swiped every card, and nothing is
     * waiting as a match: the search has run out.
     */
    fun isExhausted(): Boolean =
        synchronized(this) {
            started && !ended && state == ScreenState.SwipeDeck && users.isNotEmpty() && deck.isNotEmpty() &&
                users.keys.all { userId -> deck.all { swipes[it.id]?.containsKey(userId) == true } }
        }

    // Set once the group has been told the search ran out, so two last swipes don't both announce it
    private var exhaustionAnnounced = false

    /**
     * True if the search has run out and the group should be told: the first call after it runs
     * out, or any call with [again] (to report the outcome of a request about it).
     */
    fun claimExhaustionNotice(again: Boolean = false): Boolean =
        synchronized(this) {
            if (!isExhausted() || (exhaustionAnnounced && !again)) return false
            exhaustionAnnounced = true
            true
        }

    /**
     * The card the group came closest to agreeing on: the most likes from current members, then
     * the best place in the deck (which the engine keeps in order of its adapted scores). Cards
     * already offered as a match are left out. Null when there are none left.
     */
    fun bestRemainingMatch(): String? =
        synchronized(this) {
            deck.withIndex()
                .filter { (_, restaurant) -> restaurant.id !in matchedRestaurants && restaurant.id !in rejectedMatches }
                .maxWithOrNull(
                    compareBy<IndexedValue<Restaurant>> { (_, restaurant) ->
                        users.keys.count { swipes[restaurant.id]?.get(it) == true }
                    }.thenByDescending { it.index }
                )
                ?.value?.id
        }

    /** Offers [bestRemainingMatch] as the pending match once the search has run out. Returns its ID. */
    fun claimBestMatch(): String? {
        synchronized(this) {
            if (!isExhausted()) return null
            val restaurantId = bestRemainingMatch() ?: return null
            matchedRestaurants += restaurantId
            lastMatchedRestaurantId = restaurantId
            lastMatchPicked = true
            state = ScreenState.MatchFound
            return restaurantId
        }
    }

    fun isUserIdTaken(userId: String): Boolean =
        synchronized(this) { userId in users || departed.values.any { it.user.id == userId } }

    /** The member ID of a connected member signed in as [accountId], if there is one. */
    fun memberIdFor(accountId: String): String? =
        synchronized(this) { users.values.firstOrNull { it.accountId == accountId }?.id }

    /**
     * Removes a member. After the start, a member with an account is set aside instead, with their
     * swipes, so [restoreMember] can bring them back. While they're away they don't count toward
     * matches, so the rest of the group can keep going.
     */
    fun removeUser(userId: String) {
        synchronized(this) {
            val user = users.remove(userId) ?: return
            val filters = userFilters.remove(userId)
            val tasteHistory = tasteHistories.remove(userId)
            val swipeHistory = swipeHistories.remove(userId)
            val servedTaste = servedTastes.remove(userId)
            val ownSwipes = swipes.mapNotNull { (restaurantId, votes) ->
                votes.remove(userId)?.let { restaurantId to it }
            }.toMap()
            val accountId = user.accountId
            if (closedToNewMembers && !ended && accountId != null) {
                departed[accountId] = DepartedMember(user, filters, tasteHistory, swipeHistory, servedTaste, ownSwipes)
            }
            if (adminUserId == userId) {
                adminUserId = users.keys.firstOrNull()
            }
        }
    }

    /** Brings back a member who left after the start, with their swipes. Returns their member ID. */
    fun restoreMember(accountId: String): String? {
        synchronized(this) {
            val member = departed.remove(accountId) ?: return null
            val userId = member.user.id
            users[userId] = member.user
            // They may have cards left; once they finish, the group is told again
            exhaustionAnnounced = false
            member.filters?.let { userFilters[userId] = it }
            member.tasteHistory?.let { tasteHistories[userId] = it }
            member.swipeHistory?.let { swipeHistories[userId] = it }
            member.servedTaste?.let { servedTastes[userId] = it }
            member.swipes.forEach { (restaurantId, liked) ->
                swipes.getOrPut(restaurantId) { mutableMapOf() }[userId] = liked
            }
            if (adminUserId == null) {
                adminUserId = userId
            }
            return userId
        }
    }

    fun hasDeparted(accountId: String): Boolean =
        synchronized(this) { accountId in departed }
}

/** What a member who left after the start brings back when they rejoin. */
private class DepartedMember(
    val user: User,
    val filters: FilterCriteria?,
    val tasteHistory: TasteHistory?,
    val swipeHistory: SwipeHistory?,
    val servedTaste: UserTaste?,
    val swipes: Map<String, Boolean>
)
