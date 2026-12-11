// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Stage 2: scores each candidate for every session member, then combines those into one group score.
 *
 * Each member's score is a weighted average of features in [0, 1], except taste, which is in
 * [-1, 1] so a cuisine the member keeps rejecting pulls the score down rather than just to neutral:
 *  - quality  — rating, mapped so 2.5★ → 0 and 5★ → 1 (missing ratings use the candidate average)
 *  - distance — exp(-km / [distanceScaleKm]), so nearby places win but far ones never hit zero
 *  - price    — cheaper is slightly better
 *  - taste    — the member's [TasteVector] affinity for the restaurant's cuisines (profile picks
 *               blended with past swipes)
 *  - dietary  — share of the member's profile dietary needs the restaurant meets
 *  - cf       — collaborative filtering, in [-1, 1]: how the member swiped restaurants that the
 *               same people liked alongside this one (see [ItemSimilarity.predict])
 *
 * Taste only counts for members with profile picks or swipe history, dietary only for members
 * with dietary needs on their profile, and cf only for members with enough swipes on the
 * restaurant's neighbours; otherwise their weight is dropped and the remaining weights
 * are renormalized.
 *
 * Group score = mean(member scores) − [disagreementPenalty] × stddev(member scores), so a place
 * everyone likes beats one that half the group loves and the other half doesn't.
 *
 * A restaurant on members' Would Eat lists that they haven't swiped on yet then gains
 * [WOULD_EAT_BONUS] × sqrt(share of members). It's added to the group score rather than to each
 * member's, where the disagreement penalty would cancel most of one member's wish.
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
        const val WEIGHT_CF = 0.20
        const val DIETARY_VIOLATION_PENALTY = 1.0
        const val WOULD_EAT_BONUS = 0.08

        private const val RATING_FLOOR = 2.5
        private const val RATING_CEILING = 5.0
    }

    fun score(
        candidates: List<CandidateGenerator.Candidate>,
        members: List<MemberProfile>,
        similarity: ItemSimilarity = ItemSimilarity.EMPTY
    ): List<ScoredRestaurant> {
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

            val tastes = scoringMembers.map { member ->
                if (member.hasTaste) member.taste.affinity(categories) else null
            }
            val cfs = scoringMembers.map { member ->
                if (member.items.isEmpty()) null
                else similarity.predict(restaurant.id, member.items, TasteModel.likeRate(member.history))
            }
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
                    WEIGHT_DIETARY to dietaryFits[i],
                    WEIGHT_CF to cfs[i]
                )
            }
            val mean = memberScores.average()
            val spread = stdDev(memberScores, mean)
            val wishers = scoringMembers.count { restaurant.id in it.swipeHistory.wouldEat }
            val wouldEat = WOULD_EAT_BONUS * sqrt(wishers.toDouble() / scoringMembers.size)
            val violation = if (missingDietary.isEmpty()) 0.0 else DIETARY_VIOLATION_PENALTY
            // Applied after clamping so non-compliant places land in [-1, 0) but keep their relative order
            val groupScore = (mean - disagreementPenalty * spread + wouldEat).coerceIn(0.0, 1.0) - violation

            val tasteValues = tastes.filterNotNull()
            val dietaryValues = dietaryFits.filterNotNull()
            val cfValues = cfs.filterNotNull()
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
                    if (cfValues.isNotEmpty()) put("cf", cfValues.average())
                    if (wishers > 0) put("wouldEat", wouldEat)
                    put("disagreement", spread)
                    if (missingDietary.isNotEmpty()) put("dietaryViolation", violation)
                },
                reason = if (missingDietary.isNotEmpty()) {
                    "⚠ Not marked ${missingDietary.sorted().joinToString(" or ")}"
                } else if (wishers > 0) {
                    wouldEatReason(wishers, scoringMembers.size)
                } else {
                    reasonFor(categories, scoringMembers, dietaryValues, quality, distanceKm)
                }
            )
        }
    }

    private fun wouldEatReason(wishers: Int, members: Int): String = when {
        members == 1 -> "On your Would Eat list"
        wishers == members -> "On everyone's Would Eat list"
        wishers == 1 -> "On someone's Would Eat list"
        else -> "On $wishers of your Would Eat lists"
    }

    private fun reasonFor(
        categories: Set<CuisineCategory>,
        members: List<MemberProfile>,
        dietaryFits: List<Double>,
        quality: Double,
        distanceKm: Double
    ): String? {
        val matching = categories.filter { category -> members.any { it.taste.likes(category) } }
        if (matching.isNotEmpty()) {
            val fans = members.count { member -> matching.any { member.taste.likes(it) } }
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

    private fun stdDev(values: List<Double>, mean: Double): Double =
        sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
}
