// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/**
 * Re-ranks a live session's deck as swipes come in. Always starts from the original scores,
 * so repeated calls don't compound.
 *
 *  - Restaurants someone already liked move up ([partialMatchBoost] × share of members who liked
 *    it): everyone else has to see them before they can become a match.
 *  - Restaurants anyone rejected sink to the bottom: a match needs every member to like it.
 *  - Cuisines the group has been liking get a boost and ones it's been rejecting a penalty
 *    ([affinityWeight] × the members' average in-session affinity for the restaurant's cuisines).
 *    That affinity is [TasteModel]'s rule at session speed: no profile prior, since the base
 *    scores already include it, and [sessionConfidence] so a few swipes count.
 */
class SessionAdaptation(
    private val partialMatchBoost: Double = 0.6,
    private val affinityWeight: Double = 0.25,
    private val sessionConfidence: Double = TasteModel.SESSION_CONFIDENCE,
    private val reranker: DiversityReranker = DiversityReranker(),
    private val exploration: Exploration = Exploration()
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
        val sessionTastes = sessionTastes(deck, swipes, memberIds)

        val (alive, rejected) = deck.partition { scored ->
            swipes[scored.restaurant.id].orEmpty().none { (userId, liked) -> userId in memberIds && !liked }
        }

        val adjusted = alive.associate { scored ->
            val votes = swipes[scored.restaurant.id].orEmpty().filterKeys { it in memberIds }
            val likeShare = votes.count { it.value }.toDouble() / memberIds.size
            val cuisineAffinity = sessionTastes.map { it.affinity(scored.categories) }.average()
            scored.restaurant.id to scored.score + partialMatchBoost * likeShare + affinityWeight * cuisineAffinity
        }

        val rerankedAlive = exploration.apply(reranker.rerank(alive) { adjusted.getValue(it.restaurant.id) })
        return rerankedAlive + rejected.sortedByDescending { it.score }.map { it.copy(explore = false) }
    }

    /** Each current member's taste from this session's swipes alone. */
    private fun sessionTastes(
        deck: List<ScoredRestaurant>,
        swipes: Map<String, Map<String, Boolean>>,
        memberIds: Set<String>
    ): List<TasteVector> {
        val categoriesById = deck.associate { it.restaurant.id to it.categories }
        return memberIds.map { memberId ->
            val history = swipes.entries.fold(TasteHistory()) { history, (restaurantId, votes) ->
                val liked = votes[memberId]
                val categories = categoriesById[restaurantId]
                if (liked == null || categories == null) history else TasteModel.add(history, categories, liked)
            }
            TasteVector(picks = emptySet(), history = history, confidence = sessionConfidence)
        }
    }
}
