import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.server.engine.*
import io.ktor.server.cio.*
import io.ktor.websocket.*
import kotlin.math.*

fun Application.module() {
    install(WebSockets)

    val sessionManager = SessionManager()
    val recommendationEngine = RecommendationEngine()
    val testSession = sessionManager.createSession()

    println("Test session created: ${testSession.id}")

    routing {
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
