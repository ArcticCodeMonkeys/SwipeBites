// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/**
 * Builds a session's restaurant deck in three stages:
 *
 * 1. [CandidateGenerator] — hard filters (dietary, price), plus distance and rating limits that
 *    are relaxed step by step if too few restaurants survive
 * 2. [RestaurantScorer]   — per-member scores (quality, distance, price, cuisine taste, dietary fit)
 *    combined into a group score that penalizes disagreement
 * 3. [DiversityReranker]  — spreads cuisines out so the deck doesn't open with five cafés,
 *    then [Exploration] reserves about one card in eight for a cuisine the deck hasn't shown yet
 *
 * While a session runs, [adaptToSwipes] re-ranks the deck from the group's swipes so far.
 */
class RecommendationEngine(
    private val candidateGenerator: CandidateGenerator = CandidateGenerator(),
    private val scorer: RestaurantScorer = RestaurantScorer(),
    private val reranker: DiversityReranker = DiversityReranker(),
    private val exploration: Exploration = Exploration(),
    private val adaptation: SessionAdaptation = SessionAdaptation(exploration = exploration)
) {
    companion object {
        /** Logged with every swipe. Bump it when ranking changes, so swipes can be compared by version. */
        const val VERSION = 4
    }

    /** Full pipeline, returning scores and reasons alongside each restaurant, best first. */
    fun recommend(allRestaurants: List<Restaurant>, request: DeckRequest): List<ScoredRestaurant> {
        val (candidates, relaxation) = candidateGenerator.generate(allRestaurants, request)
        if (relaxation != null) {
            println("Recommendation: only a few restaurants matched the filters; $relaxation (${candidates.size} candidates)")
        }
        val scored = scorer.score(candidates, request.members, request.similarity)
        return exploration.apply(reranker.rerank(scored))
    }

    /**
     * Scores an existing deck's restaurants again for [request]'s members (e.g. after someone
     * joined late), keeping the deck's restaurants rather than generating new candidates.
     */
    fun rescore(deck: List<ScoredRestaurant>, request: DeckRequest): List<ScoredRestaurant> {
        val required = request.dietaryRestrictions.map { it.trim().lowercase() }.toSet()
        val candidates = deck.map { scored ->
            val flags = scored.restaurant.dietaryFlags.map { it.trim().lowercase() }.toSet()
            CandidateGenerator.Candidate(scored.restaurant, scored.distanceKm, missingDietary = required - flags)
        }
        val rescored = scorer.score(candidates, request.members, request.similarity)
        return exploration.apply(reranker.rerank(rescored))
    }

    /** Re-ranks a live deck from the swipes recorded so far. See [SessionAdaptation]. */
    fun adaptToSwipes(
        deck: List<ScoredRestaurant>,
        swipes: Map<String, Map<String, Boolean>>,
        memberIds: Set<String>
    ): List<ScoredRestaurant> = adaptation.reorder(deck, swipes, memberIds)

    /**
     * Filters and ranks restaurants for a session with no member profiles.
     *
     * @param allRestaurants full restaurant catalog
     * @param userLat session/user latitude
     * @param userLng session/user longitude
     * @param dietaryRestrictions set of required dietary flags (e.g. {"halal", "vegetarian"}).
     *        A restaurant must have ALL of these flags to pass. Empty set = no filtering.
     * @param maxPriceLevel maximum price tier the group is willing to pay ("$", "$$", "$$$", "$$$$").
     *        Null = no price ceiling.
     * @param maxDistanceKm maximum distance from the session origin (relaxed if too few match).
     * @param minimumRating minimum restaurant rating (relaxed if too few match).
     * @return sorted list, best recommendation first
     */
    fun generateDeck(
        allRestaurants: List<Restaurant>,
        userLat: Double,
        userLng: Double,
        dietaryRestrictions: Set<String> = emptySet(),
        maxPriceLevel: String? = null,
        maxDistanceKm: Double = Double.POSITIVE_INFINITY,
        minimumRating: Float = 0f
    ): List<Restaurant> = recommend(
        allRestaurants,
        DeckRequest(
            originLat = userLat,
            originLng = userLng,
            dietaryRestrictions = dietaryRestrictions,
            maxPriceLevel = maxPriceLevel,
            maxDistanceKm = maxDistanceKm,
            minimumRating = minimumRating
        )
    ).map { it.restaurant }
}
