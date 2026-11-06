import kotlin.math.*

class RecommendationEngine {

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0

        // Scoring weights (must sum to 1.0)
        private const val WEIGHT_RATING = 0.50f
        private const val WEIGHT_DISTANCE = 0.30f
        private const val WEIGHT_PRICE = 0.20f
    }

    /**
     * Filters and ranks restaurants for a session.
     *
     * 1. Hard-filter: remove restaurants that don't satisfy ALL dietary restrictions
     * 2. Hard-filter: remove restaurants outside the max price tier (if set)
     * 3. Hard-filter by minimum rating and maximum distance
     * 4. Compute distance from the session's origin using Haversine
     * 5. Score each survivor using a weighted blend of normalized rating, inverse distance, and price match
     * 6. Return sorted descending (highest score first)
     *
     * @param allRestaurants full restaurant catalog
     * @param userLat session/user latitude
     * @param userLng session/user longitude
     * @param dietaryRestrictions set of required dietary flags (e.g. {"halal", "vegetarian"}).
     *        A restaurant must have ALL of these flags to pass. Empty set = no filtering.
     * @param maxPriceLevel maximum price tier the group is willing to pay ("$", "$$", "$$$", "$$$$").
     *        Null = no price ceiling.
     * @param maxDistanceKm maximum distance from the session origin.
     * @param minimumRating minimum restaurant rating.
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
    ): List<Restaurant> {
        val maxPriceRank = maxPriceLevel?.let { priceLevelToRank(it) }

        // Step 1: Hard-filter by dietary restrictions and price ceiling
        val filtered = allRestaurants.filter { restaurant ->
            val restaurantDietaryFlags = restaurant.dietaryFlags.map { it.trim().lowercase() }.toSet()
            val passesDiet = dietaryRestrictions.isEmpty() ||
                dietaryRestrictions.all { it.lowercase() in restaurantDietaryFlags }
            val passesPrice = maxPriceRank == null ||
                priceLevelToRank(restaurant.priceLevel) <= maxPriceRank
            passesDiet && passesPrice &&
                restaurant.rating >= minimumRating &&
                haversineKm(userLat, userLng, restaurant.latitude, restaurant.longitude) <= maxDistanceKm
        }

        if (filtered.isEmpty()) return emptyList()

        // Step 2: Compute distances via Haversine
        val withDistance = filtered.map { restaurant ->
            restaurant to haversineKm(userLat, userLng, restaurant.latitude, restaurant.longitude)
        }

        // Step 3: Compute normalization bounds
        val ratings = withDistance.map { it.first.rating }
        val distances = withDistance.map { it.second }
        val priceRanks = withDistance.map { priceLevelToRank(it.first.priceLevel).toFloat() }

        val minRating = ratings.min()
        val maxRating = ratings.max()
        val minDistance = distances.min()
        val maxDistance = distances.max()
        val minPrice = priceRanks.min()
        val maxPrice = priceRanks.max()

        // Step 4: Score and sort
        return withDistance
            .map { (restaurant, distKm) ->
                restaurant to score(
                    restaurant.rating, distKm.toFloat(), priceLevelToRank(restaurant.priceLevel).toFloat(),
                    minRating, maxRating,
                    minDistance.toFloat(), maxDistance.toFloat(),
                    minPrice, maxPrice
                )
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /**
     * Score = WEIGHT_RATING * normalizedRating
     *       + WEIGHT_DISTANCE * inverseNormalizedDistance
     *       + WEIGHT_PRICE * inverseNormalizedPrice
     *
     * All components are in [0, 1]. If all values are equal, normalized to 0.5.
     * Lower price and lower distance are better (inverted).
     */
    private fun score(
        rating: Float, distKm: Float, priceRank: Float,
        minRating: Float, maxRating: Float,
        minDist: Float, maxDist: Float,
        minPrice: Float, maxPrice: Float
    ): Float {
        val normalizedRating = normalize(rating, minRating, maxRating)
        val inverseDistance = 1f - normalize(distKm, minDist, maxDist)
        val inversePrice = 1f - normalize(priceRank, minPrice, maxPrice)

        return WEIGHT_RATING * normalizedRating +
               WEIGHT_DISTANCE * inverseDistance +
               WEIGHT_PRICE * inversePrice
    }

    private fun normalize(value: Float, min: Float, max: Float): Float {
        val range = max - min
        return if (range == 0f) 0.5f else (value - min) / range
    }

    /**
     * Maps price level strings to an ordinal rank for scoring.
     * Unknown values default to rank 2 (moderate).
     */
    private fun priceLevelToRank(level: String): Int = when (level) {
        "Free", "PRICE_LEVEL_FREE" -> 0
        "$", "PRICE_LEVEL_INEXPENSIVE" -> 1
        "$$", "PRICE_LEVEL_MODERATE" -> 2
        "$$$", "PRICE_LEVEL_EXPENSIVE" -> 3
        "$$$$", "PRICE_LEVEL_VERY_EXPENSIVE" -> 4
        else -> 2
    }

    /**
     * Haversine formula: computes great-circle distance between two lat/lng points in km.
     */
    private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        val c = 2 * asin(sqrt(a))
        return EARTH_RADIUS_KM * c
    }
}
