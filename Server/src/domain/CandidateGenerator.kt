/**
 * Stage 1: narrows the full catalog down to restaurants the group could actually go to.
 *
 * Dietary restrictions and the price ceiling are hard constraints and are never relaxed.
 * Distance and minimum rating are soft: if fewer than [minCandidates] restaurants survive,
 * they are loosened step by step so a strict filter combination doesn't produce an empty deck.
 */
class CandidateGenerator(private val minCandidates: Int = 20) {

    data class Candidate(val restaurant: Restaurant, val distanceKm: Double)

    data class Result(
        val candidates: List<Candidate>,
        /** Description of how the soft filters were loosened, or null if they weren't. */
        val relaxation: String?
    )

    private data class Step(val maxDistanceKm: Double, val minimumRating: Float, val label: String?)

    fun generate(allRestaurants: List<Restaurant>, request: DeckRequest): Result {
        val maxPriceRank = request.maxPriceLevel?.let(::priceRank)
        val required = request.dietaryRestrictions.map { it.trim().lowercase() }.toSet()

        val hardFiltered = allRestaurants
            .filter { restaurant ->
                val flags = restaurant.dietaryFlags.map { it.trim().lowercase() }.toSet()
                val passesDiet = required.all { it in flags }
                val passesPrice = maxPriceRank == null || priceRank(restaurant.priceLevel) <= maxPriceRank
                passesDiet && passesPrice
            }
            .map { restaurant ->
                Candidate(
                    restaurant,
                    haversineKm(request.originLat, request.originLng, restaurant.latitude, restaurant.longitude)
                )
            }

        val steps = relaxationSteps(request)
        val strictCount = survivorsFor(hardFiltered, steps.first()).size
        var survivors = emptyList<Candidate>()
        for (step in steps) {
            survivors = survivorsFor(hardFiltered, step)
            if (survivors.size >= minCandidates) break
        }
        // If relaxing didn't add anything (small catalog), report the deck as unrelaxed.
        val label = steps.firstOrNull { survivorsFor(hardFiltered, it).size == survivors.size }
            ?.label
            ?.takeIf { survivors.size > strictCount }
        return Result(survivors, label)
    }

    private fun survivorsFor(candidates: List<Candidate>, step: Step): List<Candidate> =
        candidates.filter {
            it.distanceKm <= step.maxDistanceKm && it.restaurant.rating >= step.minimumRating
        }

    private fun relaxationSteps(request: DeckRequest): List<Step> {
        val distance = request.maxDistanceKm
        val rating = request.minimumRating
        return listOf(
            Step(distance, rating, null),
            Step(distance * 1.5, rating, "widened distance to ${"%.1f".format(distance * 1.5)} km"),
            Step(distance * 2.5, rating, "widened distance to ${"%.1f".format(distance * 2.5)} km"),
            Step(distance * 2.5, 0f, "widened distance to ${"%.1f".format(distance * 2.5)} km and dropped rating floor"),
            Step(Double.POSITIVE_INFINITY, 0f, "dropped distance and rating limits")
        )
    }
}
