import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.auth.Auth
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.server.engine.*
import io.ktor.server.cio.*
import io.ktor.server.response.respondText
import io.ktor.websocket.*
import java.io.File

// Data class matching the Locations schema
@Serializable
data class Location(
    val id: String? = null, // Nullable because Supabase generates the UUID
    val name: String,
    val photo_url: String?,
    val address: String?,
    val latitude: Double?,
    val longitude: Double?,
    val price_level: String? = null,
    val rating: Float? = null,
    val hours_of_operation: List<String>? = null,
    val cuisine_tags: List<String>?,
    val dietary_flags: List<String>?
)

private fun getEnv(vararg keys: String): String {
    for (key in keys) {
        val envValue = System.getenv(key)
        if (!envValue.isNullOrBlank()) {
            return envValue
        }
    }

    var dir: File? = File(System.getProperty("user.dir")).canonicalFile
    while (dir != null) {
        val envFile = File(dir, ".env")
        if (envFile.isFile) {
            val lines = envFile.readLines()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#") || '=' !in trimmed) continue
                val fileKey = trimmed.substringBefore('=').trim()
                val fileValue = trimmed.substringAfter('=').trim().trim('"', '\'')
                if (fileKey in keys && fileValue.isNotBlank()) {
                    return fileValue
                }
            }
        }
        dir = dir.parentFile
    }

    error("Missing environment variable: none of [${keys.joinToString()}] were found in system environment or .env")
}
import kotlin.math.*

fun Application.module() {
    install(WebSockets)

    val supabaseUrl = getEnv("supabase-url", "SUPABASE_URL")
    val supabaseKey = getEnv("supabase-service-role-key", "SUPABASE_SERVICE_ROLE_KEY", "supabase-key", "SUPABASE_KEY")

    val supabase = createSupabaseClient(
        supabaseUrl = supabaseUrl,
        supabaseKey = supabaseKey
    ) {
        install(Postgrest)
        install(Auth)
    }

    val sessionManager = SessionManager()
    val recommendationEngine = RecommendationEngine()
    val testSession = sessionManager.createSession()

    println("Test session created: ${testSession.id}")

    routing {

        // Fetch from the 'locations' table
        get("/locations") {
            val locations = supabase.from("locations").select().decodeList<Location>()
            call.respondText(locations.toString())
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
                call.respondText("Error seeding database: ${e.message}")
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
                                    session.deck = recommendationEngine.generateDeck(
                                        RestaurantData.allRestaurants(),
                                        userLat, userLng
                                    )
                                }
                                send(encodeDeck(session.deck, userLat, userLng))

                            } else {
                                // Parse structured messages
                                val parts = message.split("|")
                                if (parts.size == 3 && parts[0] == "SWIPE") {
                                    val restaurantId = parts[1]
                                    val liked = parts[2] == "RIGHT"
                                    session.recordSwipe(userId!!, restaurantId, liked)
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
