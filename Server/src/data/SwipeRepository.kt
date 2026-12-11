// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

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

    /** Restaurants where a match including this account was accepted on or after [sinceIso]. */
    suspend fun loadRecentMatches(accountId: String, sinceIso: String): List<String>

    /** Every stored swipe, newest first, for building [ItemSimilarity]. */
    suspend fun loadAllSwipes(): List<AccountSwipe>
    suspend fun loadTaste(accountId: String): UserTaste?
    suspend fun saveTaste(taste: UserTaste)

    /** Restaurants on the account's Would Eat list. Schema: ~Scripts/migrations/005_would_eat.sql. */
    suspend fun loadWouldEat(accountId: String): List<String>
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
    val swipes_to_match: Int,
    val account_ids: List<String> = emptyList()
)

@Serializable
data class StoredSwipe(
    val location_id: String,
    val liked: Boolean,
    val created_at: String,
    val session_id: String = ""
)

@Serializable
private data class MatchedLocation(val matched_location_id: String)

@Serializable
private data class WouldEatLocation(val location_id: String)

@Serializable
data class AccountSwipe(
    val account_id: String,
    val location_id: String,
    val liked: Boolean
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

private const val PAGE_SIZE = 1000

/** Needs a client built with the service-role key: the tables have no RLS policies. */
class SupabaseSwipeRepository(private val supabase: SupabaseClient) : SwipeRepository {
    override suspend fun insertSwipe(swipe: SwipeRecord) {
        supabase.from("swipes").insert(swipe)
    }

    override suspend fun insertOutcome(outcome: SessionOutcome) {
        supabase.from("session_outcomes").insert(outcome)
    }

    override suspend fun loadRecentSwipes(accountId: String, limit: Int): List<StoredSwipe> =
        supabase.from("swipes").select(Columns.list("location_id", "liked", "created_at", "session_id")) {
            filter { eq("account_id", accountId) }
            order("created_at", Order.DESCENDING)
            limit(limit.toLong())
        }.decodeList<StoredSwipe>()

    override suspend fun loadRecentMatches(accountId: String, sinceIso: String): List<String> =
        supabase.from("session_outcomes").select(Columns.list("matched_location_id")) {
            filter {
                eq("accepted", true)
                gte("ended_at", sinceIso)
                contains("account_ids", listOf(accountId))
            }
        }.decodeList<MatchedLocation>().map { it.matched_location_id }

    override suspend fun loadAllSwipes(): List<AccountSwipe> {
        val all = mutableListOf<AccountSwipe>()
        while (true) {
            // PostgREST returns at most 1000 rows per request, so read in pages
            val page = supabase.from("swipes").select(Columns.list("account_id", "location_id", "liked")) {
                order("id", Order.DESCENDING)
                range(all.size.toLong(), all.size + PAGE_SIZE - 1L)
            }.decodeList<AccountSwipe>()
            all += page
            if (page.size < PAGE_SIZE) return all
        }
    }

    override suspend fun loadTaste(accountId: String): UserTaste? =
        supabase.from("user_taste").select {
            filter { eq("account_id", accountId) }
        }.decodeList<UserTaste>().firstOrNull()

    override suspend fun saveTaste(taste: UserTaste) {
        supabase.from("user_taste").upsert(taste)
    }

    override suspend fun loadWouldEat(accountId: String): List<String> =
        supabase.from("would_eat").select(Columns.list("location_id")) {
            filter { eq("account_id", accountId) }
        }.decodeList<WouldEatLocation>().map { it.location_id }
}

/** Used in tests, and when the server has no service-role key. */
object NoOpSwipeRepository : SwipeRepository {
    override suspend fun insertSwipe(swipe: SwipeRecord) {}
    override suspend fun insertOutcome(outcome: SessionOutcome) {}
    override suspend fun loadRecentSwipes(accountId: String, limit: Int) = emptyList<StoredSwipe>()
    override suspend fun loadAllSwipes() = emptyList<AccountSwipe>()
    override suspend fun loadRecentMatches(accountId: String, sinceIso: String) = emptyList<String>()
    override suspend fun loadTaste(accountId: String): UserTaste? = null
    override suspend fun saveTaste(taste: UserTaste) {}
    override suspend fun loadWouldEat(accountId: String) = emptyList<String>()
}
