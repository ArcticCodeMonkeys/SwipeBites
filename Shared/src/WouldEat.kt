// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter.
// See the GenAI section of the README.

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable

/**
 * The "Would Eat" list: restaurants a user wants to try. Stored as one `would_eat` row per
 * restaurant, which the user reads and writes directly (RLS: ~Scripts/migrations/005_would_eat.sql).
 * The server reads it on join and lifts these restaurants in the deck.
 */

const val MIN_RESTAURANT_SEARCH_LENGTH = 2
private const val RESTAURANT_SEARCH_LIMIT = 25

/** A `locations` row, with just the columns a restaurant card needs. */
@Serializable
data class LocationRow(
    val id: String,
    val name: String = "",
    val photo_url: String? = null,
    val photo_urls: List<String>? = null,
    val price_level: String? = null,
    val rating: Float? = null,
    val cuisine_tags: List<String>? = null,
    val dietary_flags: List<String>? = null,
    val menu_items: List<String>? = null,
    val menu_url: String? = null,
    val menu_photo_urls: List<String>? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null
)

private const val LOCATION_COLUMNS =
    "id,name,photo_url,photo_urls,price_level,rating,cuisine_tags,dietary_flags,menu_items,menu_url,menu_photo_urls,latitude,longitude,address"

@Serializable
private data class WouldEatRow(
    val account_id: String,
    val location_id: String
)

/** A `would_eat` row with its restaurant embedded through the location_id foreign key. */
@Serializable
private data class WouldEatWithLocation(
    val locations: LocationRow? = null
)

/**
 * A Would Eat list, most recently added first: the user's own, or a friend's
 * (RLS: ~Scripts/migrations/006_friend_would_eat.sql). Anyone else's reads as empty.
 */
suspend fun loadWouldEat(accountId: String): List<LocationRow> =
    supabase.from("would_eat").select(Columns.raw("created_at,locations($LOCATION_COLUMNS)")) {
        filter { eq("account_id", accountId) }
        order("created_at", Order.DESCENDING)
    }.decodeList<WouldEatWithLocation>().mapNotNull { it.locations }

/** Restaurants whose name contains [query], ignoring case. Empty until the query is long enough. */
suspend fun searchRestaurants(query: String): List<LocationRow> {
    val trimmed = query.trim()
    if (trimmed.length < MIN_RESTAURANT_SEARCH_LENGTH) return emptyList()
    return supabase.from("locations").select(Columns.raw(LOCATION_COLUMNS)) {
        filter { ilike("name", "%${escapeLikePattern(trimmed)}%") }
        order("name", Order.ASCENDING)
        limit(RESTAURANT_SEARCH_LIMIT.toLong())
    }.decodeList<LocationRow>()
}

/** Adds restaurants to the list. Ones already on it are left alone. */
suspend fun addToWouldEat(myId: String, locationIds: Collection<String>) {
    if (locationIds.isEmpty()) return
    // ON CONFLICT DO NOTHING, which only needs the insert policy (users can't update rows)
    supabase.from("would_eat").upsert(locationIds.distinct().map { WouldEatRow(myId, it) }) {
        ignoreDuplicates = true
    }
}

suspend fun removeFromWouldEat(myId: String, locationIds: Collection<String>) {
    if (locationIds.isEmpty()) return
    supabase.from("would_eat").delete {
        filter {
            eq("account_id", myId)
            isIn("location_id", locationIds.distinct())
        }
    }
}
