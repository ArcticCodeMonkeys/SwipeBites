// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/**
 * Stage 3: re-orders a scored deck so the same cuisine doesn't appear several cards in a row.
 *
 * Greedy maximal marginal relevance over a sliding window: each next card maximizes
 *   relevance × score − (1 − relevance) × (max similarity to the last [window] picked cards)
 * where similarity is the Jaccard overlap of cuisine categories. Only recent cards count, so a
 * cuisine can come back once a few other cards have been shown.
 *
 * Only the first [depth] cards are diversified (the rest follow in score order): this runs after
 * every swipe, and nobody gets that far into the deck before the next re-rank.
 */
class DiversityReranker(
    private val relevance: Double = 0.85,
    private val window: Int = 2,
    private val depth: Int = 60
) {
    fun rerank(
        deck: List<ScoredRestaurant>,
        scoreOf: (ScoredRestaurant) -> Double = { it.score }
    ): List<ScoredRestaurant> {
        val remaining = deck.sortedByDescending(scoreOf).toMutableList()
        val picked = ArrayList<ScoredRestaurant>(deck.size)

        while (remaining.isNotEmpty() && picked.size < depth) {
            val recent = picked.takeLast(window)
            // maxBy keeps the first of equal candidates, so ties stay in score order
            val next = remaining.maxBy { candidate ->
                val redundancy = recent.maxOfOrNull { jaccard(candidate.categories, it.categories) } ?: 0.0
                relevance * scoreOf(candidate) - (1 - relevance) * redundancy
            }
            remaining.remove(next)
            picked += next
        }
        return picked + remaining
    }

    private fun jaccard(a: Set<CuisineCategory>, b: Set<CuisineCategory>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.count { it in b }
        return intersection.toDouble() / (a.size + b.size - intersection)
    }
}
