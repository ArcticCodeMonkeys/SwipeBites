// AI-generated sections: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by
// Carter: switching to the ip-api.com location API, which Claude suggested. See the GenAI section
// of the README.

package location

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class UserLocation(
    val latitude: Double,
    val longitude: Double
)

@Serializable
private data class IpLocationResponse(
    val status: String? = null,
    val lat: Double? = null,
    val lon: Double? = null
)

/**
 * Approximates the user's location from their IP address using ip-api.com
 * (free, no key, 45 requests/minute per IP). The free tier is HTTP only.
 */
class LocationProvider {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun requestCurrentLocation(): UserLocation? {
        val client = HttpClient(CIO)
        return try {
            val response = json.decodeFromString<IpLocationResponse>(
                client.get("http://ip-api.com/json/?fields=status,lat,lon").bodyAsText()
            )
            if (response.status == "success" && response.lat != null && response.lon != null) {
                UserLocation(response.lat, response.lon)
            } else {
                null
            }
        } finally {
            client.close()
        }
    }
}
