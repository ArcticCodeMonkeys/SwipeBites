import java.time.Instant
import java.time.OffsetDateTime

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
     * restaurantId → share of the account's recent swipes on it that were likes, for the `cf`
     * feature. Empty below [ItemSimilarity.MIN_MEMBER_SWIPES], so newer members skip the query.
     */
    suspend fun loadItems(taste: UserTaste): Map<String, Double> {
        if (taste.swipe_count < ItemSimilarity.MIN_MEMBER_SWIPES) return emptyMap()
        return swipeRepository.loadRecentSwipes(taste.account_id, REBUILD_SWIPES)
            .groupBy { it.location_id }
            .mapValues { (_, swipes) -> swipes.count { it.liked }.toDouble() / swipes.size }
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
