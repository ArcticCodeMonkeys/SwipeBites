// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import java.time.Instant
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/**
 * Loads a member's stored taste when they join, and commits what they swiped when they leave.
 *
 * `user_taste` is a cache: when it's missing or was built by an older [TasteModel.FORMULA_VERSION],
 * it's rebuilt from the raw `swipes`.
 */
class TasteStore(
    private val swipeRepository: SwipeRepository,
    private val restaurantRepository: RestaurantRepository,
    private val clock: () -> Long = System::currentTimeMillis
) {
    companion object {
        /** Swipes read when rebuilding; with a 90-day half-life, older ones barely count anyway. */
        const val REBUILD_SWIPES = 500
    }

    /** The account's taste as served for this session, decayed to now. */
    suspend fun load(accountId: String): UserTaste {
        val now = clock()
        val stored = swipeRepository.loadTaste(accountId)
        if (stored != null && stored.formula_version == TasteModel.FORMULA_VERSION) {
            return stored.copy(vector = TasteModel.decayedTo(stored.vector, now))
        }
        return rebuild(accountId, now).also { swipeRepository.saveTaste(it) }
    }

    /**
     * Adds this session's swipes, as (categories, liked), to the taste served at join and saves it.
     * Starts from the served taste rather than re-reading `swipes`, whose last inserts may still be
     * in flight.
     */
    suspend fun commit(served: UserTaste, sessionSwipes: List<Pair<Set<CuisineCategory>, Boolean>>) {
        if (sessionSwipes.isEmpty()) return
        val now = clock()
        val vector = sessionSwipes.fold(TasteModel.decayedTo(served.vector, now)) { history, (categories, liked) ->
            TasteModel.add(history, categories, liked)
        }
        swipeRepository.saveTaste(
            served.copy(
                vector = vector,
                swipe_count = served.swipe_count + sessionSwipes.size,
                updated_at = Instant.ofEpochMilli(now).toString()
            )
        )
    }

    /**
     * The account's restaurant-level history: recent matches, places it keeps rejecting, its Would
     * Eat list, and (past [ItemSimilarity.MIN_MEMBER_SWIPES]) per-restaurant like shares for the
     * `cf` feature.
     */
    suspend fun loadHistory(taste: UserTaste): SwipeHistory {
        val since = Instant.ofEpochMilli(clock()).minus(HistoryRules.RECENT_MATCH_DAYS, ChronoUnit.DAYS)
        // Separate from the swipes below, so a failure here (e.g. before migration 002) loses only this rule
        val recentMatches = try {
            swipeRepository.loadRecentMatches(taste.account_id, since.toString()).toSet()
        } catch (e: Exception) {
            println("Unable to load recent matches for ${taste.account_id}: ${e.message}")
            emptySet()
        }
        // Likewise: a failure (e.g. before migration 005) loses only the Would Eat boost
        val wouldEat = try {
            swipeRepository.loadWouldEat(taste.account_id).toSet()
        } catch (e: Exception) {
            println("Unable to load the Would Eat list for ${taste.account_id}: ${e.message}")
            emptySet()
        }
        if (taste.swipe_count == 0) {
            return HistoryRules.withWouldEat(SwipeHistory(recentMatches = recentMatches), wouldEat, emptySet())
        }

        val swipes = swipeRepository.loadRecentSwipes(taste.account_id, REBUILD_SWIPES)
        val items = if (taste.swipe_count < ItemSimilarity.MIN_MEMBER_SWIPES) {
            emptyMap()
        } else {
            swipes.groupBy { it.location_id }
                .mapValues { (_, rows) -> rows.count { it.liked }.toDouble() / rows.size }
        }
        val history = SwipeHistory(
            items = items,
            repeatedlyRejected = HistoryRules.repeatedlyRejected(
                swipes.map { PastSwipe(it.location_id, it.session_id, it.liked) }
            ),
            recentMatches = recentMatches
        )
        return HistoryRules.withWouldEat(history, wouldEat, swipes.mapTo(mutableSetOf()) { it.location_id })
    }

    private suspend fun rebuild(accountId: String, now: Long): UserTaste {
        val swipes = swipeRepository.loadRecentSwipes(accountId, REBUILD_SWIPES)
        val categoriesById = if (swipes.isEmpty()) {
            emptyMap()
        } else {
            restaurantRepository.loadRestaurants().associate { it.id to CuisineTaxonomy.categoriesFor(it.cuisineTags) }
        }
        val vector = TasteModel.build(
            swipes.map { swipe ->
                Triple(
                    categoriesById[swipe.location_id].orEmpty(),
                    swipe.liked,
                    OffsetDateTime.parse(swipe.created_at).toInstant().toEpochMilli()
                )
            },
            now
        )
        return UserTaste(
            account_id = accountId,
            vector = vector,
            swipe_count = swipes.size,
            formula_version = TasteModel.FORMULA_VERSION,
            updated_at = Instant.ofEpochMilli(now).toString()
        )
    }
}
