import kotlinx.serialization.Serializable
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from

/** Writes swipes and match outcomes. Schema: ~Scripts/migrations/001_swipe_logging.sql. */
interface SwipeRepository {
    suspend fun insertSwipe(swipe: SwipeRecord)
    suspend fun insertOutcome(outcome: SessionOutcome)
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

/** Needs a client built with the service-role key: the tables have no RLS policies. */
class SupabaseSwipeRepository(private val supabase: SupabaseClient) : SwipeRepository {
    override suspend fun insertSwipe(swipe: SwipeRecord) {
        supabase.from("swipes").insert(swipe)
    }

    override suspend fun insertOutcome(outcome: SessionOutcome) {
        supabase.from("session_outcomes").insert(outcome)
    }
}

/** Used in tests, and when the server has no service-role key. */
object NoOpSwipeRepository : SwipeRepository {
    override suspend fun insertSwipe(swipe: SwipeRecord) {}
    override suspend fun insertOutcome(outcome: SessionOutcome) {}
}
