import kotlinx.serialization.Serializable
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order

/** Swipe history and the taste vectors derived from it. Schema: ~Scripts/migrations/001_swipe_logging.sql. */
interface SwipeRepository {
    suspend fun insertSwipe(swipe: SwipeRecord)
    suspend fun insertOutcome(outcome: SessionOutcome)

    /** The account's most recent swipes, newest first. */
    suspend fun loadRecentSwipes(accountId: String, limit: Int): List<StoredSwipe>
    suspend fun loadTaste(accountId: String): UserTaste?
    suspend fun saveTaste(taste: UserTaste)
}

@Serializable
data class SwipeRecord(
    val account_id: String,
    val location_id: String,
    val session_id: String,
    val liked: Boolean,
    val deck_position: Int,
    val served_score: Double,
    val score_breakdown: Map<String, Double>,
    val engine_version: Int,
    val explore: Boolean = false
)

@Serializable
data class SessionOutcome(
    val session_id: String,
    val matched_location_id: String,
    val accepted: Boolean,
    val member_count: Int,
    val swipes_to_match: Int
)

@Serializable
data class StoredSwipe(
    val location_id: String,
    val liked: Boolean,
    val created_at: String
)

@Serializable
data class UserTaste(
    val account_id: String,
    val vector: TasteHistory,
    /** Raw swipes the vector was built from (not decayed). */
    val swipe_count: Int,
    val formula_version: Int,
    val updated_at: String
)

/** Needs a client built with the service-role key: the tables have no RLS policies. */
class SupabaseSwipeRepository(private val supabase: SupabaseClient) : SwipeRepository {
    override suspend fun insertSwipe(swipe: SwipeRecord) {
        supabase.from("swipes").insert(swipe)
    }

    override suspend fun insertOutcome(outcome: SessionOutcome) {
        supabase.from("session_outcomes").insert(outcome)
    }

    override suspend fun loadRecentSwipes(accountId: String, limit: Int): List<StoredSwipe> =
        supabase.from("swipes").select(Columns.list("location_id", "liked", "created_at")) {
            filter { eq("account_id", accountId) }
            order("created_at", Order.DESCENDING)
            limit(limit.toLong())
        }.decodeList<StoredSwipe>()

    override suspend fun loadTaste(accountId: String): UserTaste? =
        supabase.from("user_taste").select {
            filter { eq("account_id", accountId) }
        }.decodeList<UserTaste>().firstOrNull()

    override suspend fun saveTaste(taste: UserTaste) {
        supabase.from("user_taste").upsert(taste)
    }
}

/** Used in tests, and when the server has no service-role key. */
object NoOpSwipeRepository : SwipeRepository {
    override suspend fun insertSwipe(swipe: SwipeRecord) {}
    override suspend fun insertOutcome(outcome: SessionOutcome) {}
    override suspend fun loadRecentSwipes(accountId: String, limit: Int) = emptyList<StoredSwipe>()
    override suspend fun loadTaste(accountId: String): UserTaste? = null
    override suspend fun saveTaste(taste: UserTaste) {}
}
