// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import java.time.LocalDateTime

/** What the engine knows about one session member's tastes. */
data class MemberProfile(
    val userId: String,
    /** Cuisines picked on the profile. */
    val cuisines: Set<CuisineCategory> = emptySet(),
    val dietaryNeeds: Set<String> = emptySet(),
    /** Verified Supabase account, for loading this member's swipe history. */
    val accountId: String? = null,
    /** Past swipes, already decayed to now. */
    val history: TasteHistory = TasteHistory(),
    /** Restaurant-level history: CF like shares, repeated rejections, recent matches. */
    val swipeHistory: SwipeHistory = SwipeHistory()
) {
    val items: Map<String, Double> get() = swipeHistory.items

    /** Profile picks blended with what past swipes taught us. */
    val taste: TasteVector = TasteVector(cuisines, history)

    val hasTaste: Boolean get() = !taste.isEmpty

    companion object {
        /** Builds a profile from the raw preference strings stored on a Supabase profile. */
        fun fromPreferences(
            userId: String,
            preferences: Collection<String>,
            accountId: String? = null,
            history: TasteHistory = TasteHistory(),
            swipeHistory: SwipeHistory = SwipeHistory()
        ) = MemberProfile(
            userId = userId,
            cuisines = CuisineTaxonomy.categoriesFor(preferences),
            dietaryNeeds = CuisineTaxonomy.dietaryFlagsFor(preferences),
            accountId = accountId,
            history = history,
            swipeHistory = swipeHistory
        )
    }
}

/** Everything needed to build one session's deck. */
data class DeckRequest(
    val originLat: Double,
    val originLng: Double,
    /** Required dietary flags (e.g. {"halal", "vegetarian"}). Never relaxed. */
    val dietaryRestrictions: Set<String> = emptySet(),
    /** Price ceiling ("$" … "$$$$"). Soft, but costly: relaxed by at most one tier. Null = no ceiling. */
    val maxPriceLevel: String? = null,
    /** Soft limit: widened if too few restaurants survive. */
    val maxDistanceKm: Double = Double.POSITIVE_INFINITY,
    /** Soft limit: dropped if too few restaurants survive. */
    val minimumRating: Float = 0f,
    val members: List<MemberProfile> = emptyList(),
    /** Local time in Kitchener-Waterloo the deck is for; places closed then are left out. Null skips that. */
    val at: LocalDateTime? = null,
    /** Collaborative-filtering table at the time the deck is built. */
    val similarity: ItemSimilarity = ItemSimilarity.EMPTY
)

/** A restaurant plus how the engine scored it, kept so the deck can be re-ranked and explained. */
data class ScoredRestaurant(
    val restaurant: Restaurant,
    val distanceKm: Double,
    val categories: Set<CuisineCategory>,
    /**
     * Group score in [0, 1] before diversity re-ranking or in-session adaptation. Negative for
     * restaurants that miss the group's dietary restrictions (see [RestaurantScorer]).
     */
    val score: Double,
    /** Group-average value of each feature, for logging and debugging. */
    val breakdown: Map<String, Double>,
    /** Short human-readable reason this restaurant was recommended, if there is a good one. */
    val reason: String? = null,
    /** Placed in an exploration slot for coverage rather than score (see [Exploration]). */
    val explore: Boolean = false
)
