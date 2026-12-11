// AI-generated sections: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6),
// and reviewed by Savit and Carter: CachedRestaurantRepository (catalog caching). The rest was
// written by the team. See the GenAI section of the README.

import kotlinx.serialization.Serializable
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface RestaurantRepository {
    suspend fun loadRestaurants(): List<Restaurant>
    suspend fun loadLocations(): List<Location>
    suspend fun insertLocations(items: List<Location>)
}

@Serializable
data class Location(
    val id: String? = null,
    val name: String = "",
    val photo_url: String? = null,
    val photo_urls: List<String>? = null,
    val menu_items: List<String>? = null,
    val menu_url: String? = null,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val price_level: String? = null,
    val rating: Float? = null,
    val hours_of_operation: List<String>? = null,
    val cuisine_tags: List<String>? = null,
    val dietary_flags: List<String>? = null,
    val menu_photo_urls: List<String>? = null
)

fun Location.hasValidHoursOfOperation(): Boolean =
    !hours_of_operation.isNullOrEmpty() && hours_of_operation.any { it.isNotBlank() }

private fun Location.toRestaurantOrNull(): Restaurant? {
    val restaurantId = id ?: return null
    val restaurantLatitude = latitude ?: return null
    val restaurantLongitude = longitude ?: return null
    if (name.isBlank()) return null
    if (!restaurantLatitude.isFinite() || !restaurantLongitude.isFinite()) return null
    if (!hasValidHoursOfOperation()) return null

    return Restaurant(
        id = restaurantId,
        name = name,
        rating = rating?.takeIf { it.isFinite() } ?: 0f,
        priceLevel = price_level ?: "$$",
        latitude = restaurantLatitude,
        longitude = restaurantLongitude,
        cuisineTags = cuisine_tags.orEmpty(),
        dietaryFlags = (dietary_flags.orEmpty() + cuisine_tags.orEmpty()).distinct(),
        photoUrl = photo_url,
        photoUrls = photo_urls.orEmpty(),
        menuPhotoUrls = menu_photo_urls.orEmpty(),
        menuItems = menu_items.orEmpty(),
        menuUrl = menu_url,
        address = address,
        hours = OpeningHours.parse(hours_of_operation)
    )
}

class SupabaseRestaurantRepository (private val supabase: SupabaseClient): RestaurantRepository {
    override suspend fun loadRestaurants() : List<Restaurant> {
        return loadLocations().mapNotNull { it.toRestaurantOrNull() }
    }

    override suspend fun loadLocations(): List<Location> {
        return supabase.from("locations").select().decodeList<Location>()
    }

    override suspend fun insertLocations(items: List<Location>) {
        val validItems = items.filter { it.hasValidHoursOfOperation() }
        if (validItems.isNotEmpty()) {
            supabase.from("locations").insert(validItems)
        }
    }
}
/**
 * Keeps the catalog in memory for [ttlMs], so starting a session doesn't reload every restaurant.
 * Inserting locations clears it.
 */
class CachedRestaurantRepository(
    private val source: RestaurantRepository,
    private val ttlMs: Long = 10 * 60 * 1000L,
    private val clock: () -> Long = System::currentTimeMillis
) : RestaurantRepository {
    private val lock = Mutex()
    private var cached: List<Restaurant>? = null
    private var loadedAt = 0L

    override suspend fun loadRestaurants(): List<Restaurant> = lock.withLock {
        cached?.takeIf { clock() - loadedAt < ttlMs }
            ?: source.loadRestaurants().also {
                cached = it
                loadedAt = clock()
            }
    }

    override suspend fun loadLocations(): List<Location> = source.loadLocations()

    override suspend fun insertLocations(items: List<Location>) {
        source.insertLocations(items)
        lock.withLock { cached = null }
    }
}
