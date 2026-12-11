// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Rebuilds the collaborative-filtering table from every stored swipe, on server start and then
 * every [interval]. Sessions read [current] when they start.
 */
class SimilarityJob(
    private val swipeRepository: SwipeRepository,
    private val interval: Duration = 6.hours
) {
    @Volatile
    var current: ItemSimilarity = ItemSimilarity.EMPTY
        private set

    suspend fun runForever() {
        while (true) {
            refresh()
            delay(interval)
        }
    }

    suspend fun refresh() {
        try {
            val swipes = swipeRepository.loadAllSwipes()
            val items = swipes
                .groupBy { it.account_id to it.location_id }
                .map { (key, rows) -> UserItem(key.first, key.second, rows.count { it.liked }.toDouble() / rows.size) }
            current = ItemSimilarity.build(items)
            println("Rebuilt collaborative filtering from ${swipes.size} swipes")
        } catch (e: Exception) {
            println("Unable to rebuild collaborative filtering: ${e.message}")
        }
    }
}
