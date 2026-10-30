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
    val latitude: Double? = null,
    val longitude: Double? = null
)

class LocationProvider {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun requestCurrentLocation(): UserLocation? {
        val client = HttpClient(CIO)
        return try {
            val response = json.decodeFromString<IpLocationResponse>(
                client.get("https://ipapi.co/json/").bodyAsText()
            )
            if (response.latitude != null && response.longitude != null) {
                UserLocation(response.latitude, response.longitude)
            } else {
                null
            }
        } finally {
            client.close()
        }
    }
}
