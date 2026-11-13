/**
 * Re-ranks a live session's deck as swipes come in. Always starts from the original scores,
 * so repeated calls don't compound.
 *
 *  - Restaurants someone already liked move up ([partialMatchBoost] × share of members who liked
 *    it): everyone else has to see them before they can become a match.
 *  - Restaurants anyone rejected sink to the bottom: a match needs every member to like it.
 *  - Cuisines the group has been liking get a boost and ones it's been rejecting a penalty
 *    ([affinityWeight] × the group's net like rate for the restaurant's cuisines).
 */
class SessionAdaptation(
    private val partialMatchBoost: Double = 0.4,
    private val affinityWeight: Double = 0.25,
    private val reranker: DiversityReranker = DiversityReranker()
) {
    /**
     * @param swipes restaurantId -> (userId -> liked), as recorded by the session
     * @param memberIds users currently in the session
     */
    fun reorder(
        deck: List<ScoredRestaurant>,
        swipes: Map<String, Map<String, Boolean>>,
        memberIds: Set<String>
    ): List<ScoredRestaurant> {
        if (deck.isEmpty() || memberIds.isEmpty()) return deck
        val affinity = cuisineAffinity(deck, swipes, memberIds)

        val (alive, rejected) = deck.partition { scored ->
            swipes[scored.restaurant.id].orEmpty().none { (userId, liked) -> userId in memberIds && !liked }
        }

        val adjusted = alive.associate { scored ->
            val votes = swipes[scored.restaurant.id].orEmpty().filterKeys { it in memberIds }
            val likeShare = votes.count { it.value }.toDouble() / memberIds.size
            val cuisineAffinity = scored.categories.map { affinity[it] ?: 0.0 }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
            scored.restaurant.id to scored.score + partialMatchBoost * likeShare + affinityWeight * cuisineAffinity
        }

        val rerankedAlive = reranker.rerank(alive) { adjusted.getValue(it.restaurant.id) }
        return rerankedAlive + rejected.sortedByDescending { it.score }
    }

    /** Net like rate in [-1, 1] per cuisine category, across every member's swipes so far. */
    private fun cuisineAffinity(
        deck: List<ScoredRestaurant>,
        swipes: Map<String, Map<String, Boolean>>,
        memberIds: Set<String>
    ): Map<CuisineCategory, Double> {
        val categoriesById = deck.associate { it.restaurant.id to it.categories }
        val net = mutableMapOf<CuisineCategory, Int>()
        val total = mutableMapOf<CuisineCategory, Int>()
        swipes.forEach { (restaurantId, votes) ->
            val categories = categoriesById[restaurantId] ?: return@forEach
            votes.filterKeys { it in memberIds }.values.forEach { liked ->
                categories.forEach { category ->
                    net[category] = (net[category] ?: 0) + if (liked) 1 else -1
                    total[category] = (total[category] ?: 0) + 1
                }
            }
        }
        return net.mapValues { (category, value) -> value.toDouble() / total.getValue(category) }
    }
}
