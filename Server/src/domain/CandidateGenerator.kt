// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/**
 * Stage 1: narrows the full catalog down to restaurants the group could actually go to.
 *
 * Distance, minimum rating, the price ceiling, opening hours and two rules from members' history
 * (a place any of them matched on recently, or one a member keeps rejecting) are soft. Each has a few relaxation levels with
 * a cost (how far that level strays from what the group asked for). If fewer than [minCandidates]
 * restaurants pass, every combination of levels is tried and the cheapest one that reaches
 * [minCandidates] wins. With 6 soft filters that's at most 384 combinations, so trying them all is
 * cheap and, unlike relaxing one filter at a time, never loosens more than it has to.
 *
 * Dietary restrictions are relaxed only as a last resort: when fewer than [dietaryFloor]
 * restaurants meet them even with every soft filter fully relaxed. Then every compliant
 * restaurant is kept, and the deck is topped up with the closest-to-compliant others, each
 * marked with the flags it's missing so the scorer can sink and label them.
 *
 * Only the nearest passing location of each chain is kept ([Restaurant.chainKey]), and the
 * history rules match by chain, so passing on one Subway leaves out the others too.
 */
class CandidateGenerator(
    private val minCandidates: Int = 20,
    private val dietaryFloor: Int = 5
) {
    companion object {
        /** A place closing sooner than this is treated as nearly closed: too late to get there and eat. */
        const val CLOSING_SOON_MINUTES = 30L
    }

    data class Candidate(
        val restaurant: Restaurant,
        val distanceKm: Double,
        /** Required dietary flags this restaurant doesn't have (only non-empty when dietary was relaxed). */
        val missingDietary: Set<String> = emptySet()
    )

    data class Result(
        val candidates: List<Candidate>,
        /** Description of what was loosened, or null if the group's filters were used as set. */
        val relaxation: String?
    )

    /** One level of one soft filter. [label] describes the change, null for "as set". */
    private data class Level(val cost: Int, val label: String?, val passes: (Candidate) -> Boolean)

    private data class Choice(val levels: List<Level>, val survivors: List<Candidate>) {
        val cost = levels.sumOf { it.cost }
        val description = levels.mapNotNull { it.label }.joinToString().ifEmpty { null }
    }

    fun generate(allRestaurants: List<Restaurant>, request: DeckRequest): Result {
        val required = request.dietaryRestrictions.map { it.trim().lowercase() }.toSet()
        val all = allRestaurants.map { restaurant ->
            val flags = restaurant.dietaryFlags.map { it.trim().lowercase() }.toSet()
            Candidate(
                restaurant,
                haversineKm(request.originLat, request.originLng, restaurant.latitude, restaurant.longitude),
                missingDietary = required - flags
            )
        }
        val (compliant, nonCompliant) = all.partition { it.missingDietary.isEmpty() }
        val filters = softFilters(request, allRestaurants)

        // Most compliant restaurants we can get with every soft filter at its loosest
        val mostCompliant = cheapestChoice(compliant, filters, Int.MAX_VALUE)
        val needsDietaryRelaxation =
            required.isNotEmpty() && mostCompliant.survivors.size < minOf(dietaryFloor, minCandidates)
        if (!needsDietaryRelaxation) {
            val choice = cheapestChoice(compliant, filters, minCandidates)
            return Result(choice.survivors, choice.description)
        }

        // Last resort: keep every compliant restaurant, then fill up with the ones missing the fewest flags.
        val kept = mostCompliant.survivors
        val missing = minCandidates - kept.size
        val topUp = cheapestChoice(nonCompliant, filters, missing)
        val fill = topUp.survivors
            .sortedWith(compareBy({ it.missingDietary.size }, { it.distanceKm }))
            .take(missing)
        val description = listOfNotNull(
            "only ${kept.size} restaurants meet ${required.sorted().joinToString(" + ")}",
            "added ${fill.size} that don't",
            topUp.description
        ).joinToString("; ")
        return Result((kept + fill).distinctBy { it.restaurant.chainKey }, description)
    }

    /**
     * Tries every combination of soft-filter levels. Returns the cheapest one with at least
     * [target] survivors, or, if none gets there, the one with the most survivors.
     */
    private fun cheapestChoice(candidates: List<Candidate>, filters: List<List<Level>>, target: Int): Choice {
        val choices = combinations(filters).map { levels ->
            Choice(levels, candidates.filter { candidate -> levels.all { it.passes(candidate) } })
        }
        return choices
            .map { it.copy(survivors = nearestPerChain(it.survivors)) }
            .filter { it.survivors.size >= target }
            .minWithOrNull(compareBy<Choice>({ it.cost }, { -it.survivors.size }))
            ?: choices.maxWith(compareBy<Choice>({ it.survivors.size }, { -it.cost }))
    }

    private fun nearestPerChain(candidates: List<Candidate>): List<Candidate> =
        candidates.sortedBy { it.distanceKm }.distinctBy { it.restaurant.chainKey }

    private fun combinations(filters: List<List<Level>>): List<List<Level>> =
        filters.fold(listOf(emptyList())) { partial, levels ->
            partial.flatMap { prefix -> levels.map { prefix + it } }
        }

    /**
     * Relaxation levels and their costs. The costs are a product call: small changes are cheap,
     * removing a limit entirely is expensive, and going over budget costs the most.
     */
    private fun softFilters(request: DeckRequest, allRestaurants: List<Restaurant>): List<List<Level>> {
        val distance = request.maxDistanceKm
        val distanceLevels = listOf(
            Level(0, null) { it.distanceKm <= distance },
            Level(1, "widened distance to ${"%.1f".format(distance * 1.5)} km") { it.distanceKm <= distance * 1.5 },
            Level(3, "widened distance to ${"%.1f".format(distance * 2.5)} km") { it.distanceKm <= distance * 2.5 },
            Level(6, "removed the distance limit") { true }
        )

        val rating = request.minimumRating
        val ratingLevels = listOf(
            Level(0, null) { it.restaurant.rating >= rating },
            Level(1, "lowered rating floor to ${"%.1f".format(rating - 0.5f)}★") { it.restaurant.rating >= rating - 0.5f },
            Level(3, "lowered rating floor to ${"%.1f".format(rating - 1f)}★") { it.restaurant.rating >= rating - 1f },
            Level(6, "removed the rating floor") { true }
        )

        val maxPriceRank = request.maxPriceLevel?.let(::priceRank)
        val priceLevels = if (maxPriceRank == null) {
            listOf(Level(0, null) { true })
        } else {
            listOf(
                Level(0, null) { priceRank(it.restaurant.priceLevel) <= maxPriceRank },
                Level(8, "allowed one price tier above ${request.maxPriceLevel}") {
                    priceRank(it.restaurant.priceLevel) <= maxPriceRank + 1
                }
            )
        }
        // A place someone keeps rejecting is unlikely to match (a match needs everyone), so leaving
        // it out costs a little more than leaving out somewhere the group went recently
        val chainOf = allRestaurants.associate { it.id to it.chainKey }
        val recentMatches = request.members.flatMap { it.swipeHistory.recentMatches }.mapNotNull(chainOf::get).toSet()
        val rejected = request.members.flatMap { it.swipeHistory.repeatedlyRejected }.mapNotNull(chainOf::get).toSet()
        val recentMatchLevels = optionalRule(recentMatches, cost = 3, "included places you matched on recently")
        val rejectedLevels = optionalRule(rejected, cost = 4, "included places someone keeps passing on")

        return listOf(distanceLevels, ratingLevels, priceLevels, openLevels(request), recentMatchLevels, rejectedLevels)
    }

    /**
     * Open with time to spare (free), closing within [CLOSING_SOON_MINUTES] (4), or closed (10, the
     * dearest relaxation: a closed place is no use tonight). Unknown hours always pass.
     */
    private fun openLevels(request: DeckRequest): List<Level> {
        val at = request.at ?: return listOf(Level(0, null) { true })
        fun status(candidate: Candidate) = candidate.restaurant.hours?.statusAt(at)
        return listOf(
            Level(0, null) { candidate ->
                when (val s = status(candidate)) {
                    null -> true
                    is OpeningHours.Status.Open -> (s.minutesLeft ?: Long.MAX_VALUE) > CLOSING_SOON_MINUTES
                    is OpeningHours.Status.Closed -> false
                }
            },
            Level(4, "included places closing within ${CLOSING_SOON_MINUTES} minutes") { status(it) !is OpeningHours.Status.Closed },
            Level(10, "included places that are closed now") { true }
        )
    }

    /** Leaves out every location of [chains]; bringing them back costs [cost]. A single free level when empty. */
    private fun optionalRule(chains: Set<String>, cost: Int, label: String): List<Level> =
        if (chains.isEmpty()) {
            listOf(Level(0, null) { true })
        } else {
            listOf(
                Level(0, null) { it.restaurant.chainKey !in chains },
                Level(cost, label) { true }
            )
        }
}
