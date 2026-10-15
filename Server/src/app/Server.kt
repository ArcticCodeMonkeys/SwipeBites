import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.server.engine.*
import io.ktor.server.cio.*
import io.ktor.websocket.*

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
                                if (session.deck.isEmpty()) {
                                    session.deck = recommendationEngine.generateDeck(
                                        RestaurantData.allRestaurants()
                                    )
                                }
                                send(encodeDeck(session.deck))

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

private fun encodeDeck(deck: List<Restaurant>): String {
    val restaurants = deck.joinToString(";") { r ->
        "${r.id},${r.name},${r.priceTier},${r.rating},${r.distanceKm},${r.cuisineTags.joinToString("+")}"
    }
    return "DECK|$restaurants"
}

fun main() {
    embeddedServer(
        CIO,
        port = 8080,
        module = Application::module
    ).start(wait = true)
}
