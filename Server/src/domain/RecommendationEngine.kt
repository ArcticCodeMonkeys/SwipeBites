class RecommendationEngine {

    /**
     * Filters and ranks restaurants for a session.
     *
     * 1. Hard-filter: remove restaurants that don't satisfy ALL dietary restrictions
     * 2. Score each survivor using a weighted blend of normalized rating and inverse distance
     * 3. Return sorted descending (highest score first)
     *
     * @param allRestaurants full restaurant catalog
     * @param dietaryRestrictions set of required dietary flags (e.g. {"halal", "vegetarian"}).
     *        A restaurant must have ALL of these flags to pass. Empty set = no filtering.
     * @return sorted list, best recommendation first
     */
    fun generateDeck(
        allRestaurants: List<Restaurant>,
        dietaryRestrictions: Set<String> = emptySet()
    ): List<Restaurant> {
        // Step 1: Hard-filter by dietary restrictions
        val filtered = if (dietaryRestrictions.isEmpty()) {
            allRestaurants
        } else {
            allRestaurants.filter { restaurant ->
                dietaryRestrictions.all { restriction ->
                    restriction in restaurant.dietaryFlags
                }
            }
        }

        if (filtered.isEmpty()) return emptyList()

        // Step 2: Compute min/max for normalization
        val maxRating = filtered.maxOf { it.rating }
        val minRating = filtered.minOf { it.rating }
        val maxDistance = filtered.maxOf { it.distanceKm }
        val minDistance = filtered.minOf { it.distanceKm }

        // Step 3: Score and sort
        return filtered
            .map { it to score(it, minRating, maxRating, minDistance, maxDistance) }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /**
     * Score = 0.6 * normalizedRating + 0.4 * inverseNormalizedDistance
     * Both components are in [0, 1]. If all values are equal, normalized to 0.5.
     */
    private fun score(
        restaurant: Restaurant,
        minRating: Float, maxRating: Float,
        minDistance: Float, maxDistance: Float
    ): Float {
        val ratingRange = maxRating - minRating
        val normalizedRating = if (ratingRange == 0f) 0.5f
            else (restaurant.rating - minRating) / ratingRange

        val distRange = maxDistance - minDistance
        val inverseDistance = if (distRange == 0f) 0.5f
            else 1f - (restaurant.distanceKm - minDistance) / distRange

        return 0.6f * normalizedRating + 0.4f * inverseDistance
    }
}
