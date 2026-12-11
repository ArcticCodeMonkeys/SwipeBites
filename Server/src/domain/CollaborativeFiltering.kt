// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlin.math.abs
import kotlin.math.sqrt

/** One account's swipes on one restaurant: the share of them that were likes. */
data class UserItem(val accountId: String, val restaurantId: String, val likeShare: Double)

/**
 * Item-item collaborative filtering: restaurants are similar when the same people liked (or
 * rejected) both. Built from every stored swipe by [build]; used as the `cf` scoring feature.
 */
class ItemSimilarity(
    /** restaurantId → its most similar restaurants, best first. */
    private val neighbours: Map<String, List<Pair<String, Double>>>
) {
    companion object {
        val EMPTY = ItemSimilarity(emptyMap())

        /** A member needs this many swipes before CF scores restaurants for them. */
        const val MIN_MEMBER_SWIPES = 30

        /** Users who swiped both restaurants before a pair's similarity counts. */
        const val MIN_CO_RATERS = 3

        /**
         * Added to the similarity's denominator, so weak evidence gives a weak similarity: a pair seen
         * by a few users, or only by people who like everything, can't reach 1.0. For a typical
         * user (r ≈ ±0.5) it shrinks like n / (n + 4).
         */
        const val SHRINKAGE = 1.0

        const val NEIGHBOURS = 20

        /** A user's swipes considered when building, most recent first, to bound the pair count. */
        const val MAX_ITEMS_PER_USER = 200

        /**
         * Adjusted cosine similarity between every pair of restaurants.
         *
         * Each user's swipe on a restaurant becomes r = likeShare − p, where p is that user's
         * smoothed like rate (as in [TasteModel.likeRate]). That centering is what weights down
         * people who like everything: their likes are expected, so r is close to 0. Then
         *
         *     sim(i, j) = Σ r_ui · r_uj / ( √(Σ r_ui² · Σ r_uj²) + [SHRINKAGE] )
         *
         * over the users who swiped both (at least [MIN_CO_RATERS]). Plain cosine would ignore
         * how big the r values are, so a pair seen only by people who like everything would still
         * score 1.0; the added constant keeps their small r values small. Only positive
         * similarities are kept as neighbours.
         *
         * @param items per account, most recent first
         */
        fun build(items: List<UserItem>): ItemSimilarity {
            val dot = mutableMapOf<Pair<String, String>, PairSums>()
            items.groupBy { it.accountId }.values.forEach { userItems ->
                val recent = userItems.take(MAX_ITEMS_PER_USER)
                val p = smoothedLikeRate(recent)
                val centered = recent.map { it.restaurantId to it.likeShare - p }
                for (a in centered.indices) for (b in a + 1 until centered.size) {
                    val (i, ri) = centered[a]
                    val (j, rj) = centered[b]
                    // Store each pair once, in a fixed order
                    val (key, rFirst, rSecond) = if (i < j) Triple(i to j, ri, rj) else Triple(j to i, rj, ri)
                    dot.getOrPut(key) { PairSums() }.add(rFirst, rSecond)
                }
            }

            val similarities = mutableMapOf<String, MutableList<Pair<String, Double>>>()
            dot.forEach { (pair, sums) ->
                val sim = sums.similarity() ?: return@forEach
                if (sim <= 0.0) return@forEach
                similarities.getOrPut(pair.first) { mutableListOf() } += pair.second to sim
                similarities.getOrPut(pair.second) { mutableListOf() } += pair.first to sim
            }
            return ItemSimilarity(
                similarities.mapValues { (_, list) -> list.sortedByDescending { it.second }.take(NEIGHBOURS) }
            )
        }

        private fun smoothedLikeRate(items: List<UserItem>): Double =
            (items.sumOf { it.likeShare } + 2.0) / (items.size + 4.0)
    }

    val isEmpty: Boolean get() = neighbours.isEmpty()

    fun neighboursOf(restaurantId: String): List<Pair<String, Double>> = neighbours[restaurantId].orEmpty()

    /**
     * How much a member should like [restaurantId], in [-1, 1], from their swipes on its
     * neighbours: the similarity-weighted average of their centered swipes, doubled to the same
     * scale as [TasteVector] values. Null when they haven't swiped any of its neighbours.
     *
     * @param memberItems restaurantId → share of the member's swipes on it that were likes
     * @param likeRate the member's smoothed like rate
     */
    fun predict(restaurantId: String, memberItems: Map<String, Double>, likeRate: Double): Double? {
        var weighted = 0.0
        var totalSimilarity = 0.0
        neighboursOf(restaurantId).forEach { (neighbour, sim) ->
            val likeShare = memberItems[neighbour] ?: return@forEach
            weighted += sim * (likeShare - likeRate)
            totalSimilarity += abs(sim)
        }
        if (totalSimilarity == 0.0) return null
        return (TasteModel.LEARNED_SCALE * weighted / totalSimilarity).coerceIn(-1.0, 1.0)
    }

    private class PairSums {
        var dot = 0.0
        var firstSquares = 0.0
        var secondSquares = 0.0
        var users = 0

        fun add(rFirst: Double, rSecond: Double) {
            dot += rFirst * rSecond
            firstSquares += rFirst * rFirst
            secondSquares += rSecond * rSecond
            users++
        }

        fun similarity(): Double? {
            if (users < MIN_CO_RATERS) return null
            return dot / (sqrt(firstSquares * secondSquares) + SHRINKAGE)
        }
    }
}
