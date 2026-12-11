// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/** What a member's past sessions say about specific restaurants, for candidate generation and CF. */
data class SwipeHistory(
    /** restaurantId → share of recent swipes on it that were likes; empty below the CF threshold. */
    val items: Map<String, Double> = emptyMap(),
    /** Restaurants this member keeps rejecting (see [HistoryRules.repeatedlyRejected]). */
    val repeatedlyRejected: Set<String> = emptySet(),
    /** Restaurants this member accepted a match at in the last [HistoryRules.RECENT_MATCH_DAYS] days. */
    val recentMatches: Set<String> = emptySet(),
    /**
     * Restaurants on this member's Would Eat list that they haven't swiped on yet. The scorer
     * lifts these (see [RestaurantScorer.WOULD_EAT_BONUS]); ones already swiped speak for
     * themselves through [items].
     */
    val wouldEat: Set<String> = emptySet()
)

/** One past swipe, as read from the `swipes` table. */
data class PastSwipe(val restaurantId: String, val sessionId: String, val liked: Boolean)

object HistoryRules {
    /** A match this recent keeps a restaurant out of the next deck, unless too few are left. */
    const val RECENT_MATCH_DAYS = 14L

    /** Rejected in this many separate sessions (and not liked since) and it's left out. */
    const val REJECTION_SESSIONS = 2

    /**
     * Restaurants rejected in at least [REJECTION_SESSIONS] separate sessions whose latest swipe is
     * still a rejection, so changing your mind and liking it again lifts the rule.
     *
     * @param swipes newest first
     */
    fun repeatedlyRejected(swipes: List<PastSwipe>): Set<String> =
        swipes.groupBy { it.restaurantId }
            .filter { (_, history) ->
                !history.first().liked &&
                    history.filter { !it.liked }.map { it.sessionId }.distinct().size >= REJECTION_SESSIONS
            }
            .keys

    /**
     * Folds the member's Would Eat list into their restaurant-level history:
     *  - an unswiped Would Eat restaurant joins [SwipeHistory.items] as a like, so CF lifts places
     *    like it (only when [items] is non-empty, i.e. the member is past the CF threshold)
     *  - putting a restaurant on the list overrides having rejected it before
     *
     * @param swipedIds restaurants the member has swiped on, liked or not
     */
    fun withWouldEat(history: SwipeHistory, wouldEat: Set<String>, swipedIds: Set<String>): SwipeHistory {
        if (wouldEat.isEmpty()) return history
        val unswiped = wouldEat - swipedIds
        return history.copy(
            items = if (history.items.isEmpty()) history.items
            else unswiped.associateWith { 1.0 } + history.items,
            repeatedlyRejected = history.repeatedlyRejected - wouldEat,
            wouldEat = unswiped
        )
    }
}
