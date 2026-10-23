import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.response.respondText
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.File
import kotlin.math.*

@Serializable
data class Location(
    val id: String? = null,
    val name: String = "",
    val photo_url: String? = null,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val price_level: String? = null,
    val rating: Float? = null,
    val hours_of_operation: List<String>? = null,
    val cuisine_tags: List<String>? = null,
    val dietary_flags: List<String>? = null
)

private fun Location.toRestaurantOrNull(): Restaurant? {
    val restaurantId = id ?: return null
    val restaurantLatitude = latitude ?: return null
    val restaurantLongitude = longitude ?: return null
    if (name.isBlank()) return null

    return Restaurant(
        id = restaurantId,
        name = name,
        rating = rating ?: 0f,
        priceLevel = price_level ?: "$$",
        latitude = restaurantLatitude,
        longitude = restaurantLongitude,
        cuisineTags = cuisine_tags.orEmpty(),
        dietaryFlags = dietary_flags.orEmpty(),
        photoUrl = photo_url,
        address = address
    )
}

fun Application.module() {
    install(WebSockets)

    val supabase = createSupabaseClient(
        supabaseUrl = Secrets.supabaseUrl,
        supabaseKey = Secrets.supabasePublishableKey
    ) {
        install(Postgrest)
        install(Auth)
    }

    val sessionManager = SessionManager()
    val recommendationEngine = RecommendationEngine()
    val testSession = sessionManager.createSession()

    println("Test session created: ${testSession.id}")

    routing {

        get("/locations") {
            try {
                val locations = supabase.from("locations").select().decodeList<Location>()
                call.respondText(
                    Json.encodeToString(locations),
                    ContentType.Application.Json
                )
            } catch (e: Exception) {
                call.respondText(
                    "Unable to load locations: ${e.message}",
                    ContentType.Text.Plain,
                    HttpStatusCode.InternalServerError
                )
            }
        }

        // Bulk seed from scripts/kw_restaurants.json
        get("/seed") {
            try {
                val candidateFiles = listOf(
                    File("scripts/kw_restaurants.json"),
                    File("../scripts/kw_restaurants.json")
                )
                val jsonFile = candidateFiles.firstOrNull { it.isFile }
                    ?: return@get call.respondText("Error: scripts/kw_restaurants.json not found")

                val items = Json.decodeFromString<List<Location>>(jsonFile.readText())
                supabase.from("locations").insert(items)
                call.respondText("Successfully seeded ${items.size} locations into Supabase!")
            } catch (e: Exception) {
                call.respondText(
                    "Error seeding database: ${e.message}",
                    ContentType.Text.Plain,
                    HttpStatusCode.InternalServerError
                )
            }
        }

        webSocket("/session/{id}") {
            val sessionId =
                call.parameters["id"]
                    ?: return@webSocket

            val session =
                sessionManager.getSession(sessionId)
                    ?: return@webSocket

            session.connections.add(this)
            var userId: String? = null
            var username: String? = null

            try {
                for (frame in incoming) {
                    when (frame) {
                        is Frame.Text -> {
                            val message = frame.readText()
                            if (userId == null) {
                                val joinedUsername = message.trim()
                                if (joinedUsername.isEmpty()) {
                                    send("Username is required to join the session")
                                    return@webSocket
                                }

                                username = joinedUsername
                                userId = sessionManager.addUser(session, joinedUsername)
                                println(
                                    "User $userId ($joinedUsername) joined session $sessionId. " +
                                        "Users: ${sessionManager.listUsers(session)}"
                                )

                                // Generate deck on first join, send to this user
                                // TODO: accept user lat/lng from client; default to UW campus
                                val userLat = 43.4735
                                val userLng = -80.5365
                                if (session.deck.isEmpty()) {
                                    val restaurants = try {
                                        supabase.from("locations")
                                            .select()
                                            .decodeList<Location>()
                                            .mapNotNull { it.toRestaurantOrNull() }
                                    } catch (e: Exception) {
                                        send("ERROR|Unable to load restaurants: ${e.message}")
                                        null
                                    }
                                    if (restaurants.isNullOrEmpty()) {
                                        if (restaurants != null) {
                                            send("ERROR|No valid restaurants are available")
                                        }
                                    } else {
                                        session.deck = recommendationEngine.generateDeck(
                                            restaurants,
                                            userLat, userLng
                                        )
                                        send(encodeDeck(session.deck, userLat, userLng))
                                    }
                                } else {
                                    send(encodeDeck(session.deck, userLat, userLng))
                                }

                            } else {
                                // Parse structured messages
                                val parts = message.split("|")
                                if (parts.size == 3 && parts[0] == "SWIPE") {
                                    val restaurantId = parts[1]
                                    val liked = parts[2] == "RIGHT"
                                    session.recordSwipe(userId, restaurantId, liked)
                                    println("Swipe recorded: user=$userId restaurant=$restaurantId liked=$liked")
                                } else {
                                    println("Received from $userId in session $sessionId: $message")
                                }
                            }
                        } else -> {}
                    }
                }
            } finally {
                userId?.let {
                    sessionManager.removeUser(session, it)
                    println("User $userId ($username) disconnected from session $sessionId. " +
                            "Users: ${sessionManager.listUsers(session)}"
                    )
                }
                session.connections.remove(this)
            }
        }
    }
}

private fun encodeDeck(deck: List<Restaurant>, userLat: Double, userLng: Double): String {
    val restaurants = deck.joinToString(";") { r ->
        val distKm = haversineKm(userLat, userLng, r.latitude, r.longitude)
        val distStr = "%.1f".format(distKm)
        "${r.id},${r.name},${r.priceLevel},${r.rating},${distStr},${r.cuisineTags.joinToString("+")}"
    }
    return "DECK|$restaurants"
}

private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    val c = 2 * asin(sqrt(a))
    return 6371.0 * c
}

fun main() {
    embeddedServer(
        CIO,
        port = 8080,
        module = Application::module
    ).start(wait = true)
}
