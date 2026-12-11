// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/**
 * Stage 3b: reserves about one card in [every] for coverage rather than score.
 *
 * Otherwise the engine only learns about what it already ranks highly. At each slot (cards
 * [every], 2 × [every], …), the best-scoring later card whose cuisines haven't appeared yet in the
 * deck is moved up and marked [ScoredRestaurant.explore], so its swipes are logged as exploration.
 * Restaurants that miss the group's dietary restrictions (negative score) are never picked.
 *
 * Applied after the diversity re-rank, both when the deck is built and after each in-session
 * re-rank, which would otherwise sink explore cards back to their score position.
 */
class Exploration(
    private val every: Int = 8,
    private val depth: Int = 60
) {
    fun apply(deck: List<ScoredRestaurant>): List<ScoredRestaurant> {
        val result = deck.map { if (it.explore) it.copy(explore = false) else it }.toMutableList()
        var slot = every - 1
        while (slot < minOf(depth, result.size)) {
            val seen = result.subList(0, slot).flatMap { it.categories }.toSet()
            // Later cards are already in score order, so the first match is the best-scoring one
            val pick = (slot until result.size).firstOrNull { i ->
                val card = result[i]
                card.score >= 0.0 && card.categories.isNotEmpty() && card.categories.none { it in seen }
            }
            if (pick != null) {
                val card = result.removeAt(pick)
                result.add(slot, card.copy(explore = true))
            }
            slot += every
        }
        return result
    }
}
