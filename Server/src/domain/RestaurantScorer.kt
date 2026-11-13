import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Stage 2: scores each candidate for every session member, then combines those into one group score.
 *
 * Each member's score is a weighted average of features in [0, 1]:
 *  - quality  — rating, mapped so 2.5★ → 0 and 5★ → 1 (missing ratings use the candidate average)
 *  - distance — exp(-km / [distanceScaleKm]), so nearby places win but far ones never hit zero
 *  - price    — cheaper is slightly better
 *  - taste    — cosine similarity between the member's cuisine picks and the restaurant's cuisines
 *  - dietary  — share of the member's profile dietary needs the restaurant meets
 *
 * Taste and dietary only count for members who filled those in on their profile; otherwise
 * their weight is dropped and the remaining weights are renormalized.
 *
 * Group score = mean(member scores) − [disagreementPenalty] × stddev(member scores), so a place
 * everyone likes beats one that half the group loves and the other half doesn't.
 *
 * Restaurants that miss the group's dietary restrictions (only present when candidate generation
 * had to relax them) lose [DIETARY_VIOLATION_PENALTY], so they sit below every compliant one, and
 * their reason becomes a warning naming the missing flags.
 */
class RestaurantScorer(
    private val distanceScaleKm: Double = 3.0,
    private val disagreementPenalty: Double = 0.5
) {
    companion object {
        const val WEIGHT_QUALITY = 0.35
        const val WEIGHT_DISTANCE = 0.20
        const val WEIGHT_PRICE = 0.05
        const val WEIGHT_TASTE = 0.30
        const val WEIGHT_DIETARY = 0.10
        const val DIETARY_VIOLATION_PENALTY = 1.0

        private const val RATING_FLOOR = 2.5
        private const val RATING_CEILING = 5.0
    }

    fun score(candidates: List<CandidateGenerator.Candidate>, members: List<MemberProfile>): List<ScoredRestaurant> {
        if (candidates.isEmpty()) return emptyList()

        // With no member info, score for a single anonymous member using only shared features.
        val scoringMembers = members.ifEmpty { listOf(MemberProfile(userId = "anonymous")) }
        val averageRating = candidates.map { it.restaurant.rating }.filter { it > 0f }
            .takeIf { it.isNotEmpty() }?.average() ?: 4.0

        return candidates.map { (restaurant, distanceKm, missingDietary) ->
            val categories = CuisineTaxonomy.categoriesFor(restaurant.cuisineTags)
            val flags = restaurant.dietaryFlags.map { it.trim().lowercase() }.toSet()

            val rating = restaurant.rating.toDouble().takeIf { it > 0.0 } ?: averageRating
            val quality = ((rating - RATING_FLOOR) / (RATING_CEILING - RATING_FLOOR)).coerceIn(0.0, 1.0)
            val distance = exp(-distanceKm / distanceScaleKm)
            val price = (1.0 - (priceRank(restaurant.priceLevel) - 1) / 3.0).coerceIn(0.0, 1.0)

            val tastes = scoringMembers.map { if (it.hasTaste) cosine(it.cuisines, categories) else null }
            val dietaryFits = scoringMembers.map { member ->
                member.dietaryNeeds.takeIf { it.isNotEmpty() }
                    ?.let { needs -> needs.count { it in flags }.toDouble() / needs.size }
            }

            val memberScores = scoringMembers.indices.map { i ->
                weightedAverage(
                    WEIGHT_QUALITY to quality,
                    WEIGHT_DISTANCE to distance,
                    WEIGHT_PRICE to price,
                    WEIGHT_TASTE to tastes[i],
                    WEIGHT_DIETARY to dietaryFits[i]
                )
            }
            val mean = memberScores.average()
            val spread = stdDev(memberScores, mean)
            val violation = if (missingDietary.isEmpty()) 0.0 else DIETARY_VIOLATION_PENALTY
            // Applied after clamping so non-compliant places land in [-1, 0) but keep their relative order
            val groupScore = (mean - disagreementPenalty * spread).coerceIn(0.0, 1.0) - violation

            val tasteValues = tastes.filterNotNull()
            val dietaryValues = dietaryFits.filterNotNull()
            ScoredRestaurant(
                restaurant = restaurant,
                distanceKm = distanceKm,
                categories = categories,
                score = groupScore,
                breakdown = buildMap {
                    put("quality", quality)
                    put("distance", distance)
                    put("price", price)
                    if (tasteValues.isNotEmpty()) put("taste", tasteValues.average())
                    if (dietaryValues.isNotEmpty()) put("dietary", dietaryValues.average())
                    put("disagreement", spread)
                    if (missingDietary.isNotEmpty()) put("dietaryViolation", violation)
                },
                reason = if (missingDietary.isNotEmpty()) {
                    "⚠ Not marked ${missingDietary.sorted().joinToString(" or ")}"
                } else {
                    reasonFor(categories, scoringMembers, dietaryValues, quality, distanceKm)
                }
            )
        }
    }

    private fun reasonFor(
        categories: Set<CuisineCategory>,
        members: List<MemberProfile>,
        dietaryFits: List<Double>,
        quality: Double,
        distanceKm: Double
    ): String? {
        val liked = members.flatMap { it.cuisines }.toSet()
        val matching = categories.filter { it in liked }
        if (matching.isNotEmpty()) {
            val fans = members.count { member -> matching.any { it in member.cuisines } }
            val who = when {
                members.size == 1 -> "you like"
                fans == members.size -> "everyone likes"
                else -> "$fans of ${members.size} of you like"
            }
            return "Because $who ${matching.joinToString(" & ") { it.displayName }}"
        }
        if (dietaryFits.isNotEmpty() && dietaryFits.all { it == 1.0 }) return "Fits your dietary needs"
        if (quality >= 0.8) return "Highly rated"
        if (distanceKm <= 1.0) return "Close by"
        return null
    }

    /** Weighted average over the features that are present (non-null). */
    private fun weightedAverage(vararg features: Pair<Double, Double?>): Double {
        val present = features.filter { it.second != null }
        val totalWeight = present.sumOf { it.first }
        return present.sumOf { (weight, value) -> weight * value!! } / totalWeight
    }

    /** Cosine similarity between two multi-hot category sets. */
    private fun cosine(a: Set<CuisineCategory>, b: Set<CuisineCategory>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return a.count { it in b } / sqrt(a.size.toDouble() * b.size)
    }

    private fun stdDev(values: List<Double>, mean: Double): Double =
        sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
}
