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

private val lenientJson = Json { ignoreUnknownKeys = true }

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
    val dietary_flags: List<String>? = null
)

private fun Location.toRestaurantOrNull(): Restaurant? {
    val restaurantId = id ?: return null
    val restaurantLatitude = latitude ?: return null
    val restaurantLongitude = longitude ?: return null
    if (name.isBlank()) return null
    if (!restaurantLatitude.isFinite() || !restaurantLongitude.isFinite()) return null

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
        menuItems = menu_items.orEmpty(),
        menuUrl = menu_url,
        address = address
    )
}

/** Send a typed Message as JSON over the WebSocket. */
private suspend fun DefaultWebSocketServerSession.sendMessage(message: Message) {
    send(Message.encode(message))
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

    routing {

        post("/session") {
            val session = sessionManager.createSession()
            call.respondText(session.id, ContentType.Text.Plain, HttpStatusCode.Created)
        }

        get("/locations") {
            try {
                val locations = supabase.from("locations").select().decodeList<Location>()
                call.respondText(
                    lenientJson.encodeToString(locations),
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

        get("/seed") {
            try {
                val candidateFiles = listOf(
                    File("~Scripts/kw_restaurants.json"),
                    File("../~Scripts/kw_restaurants.json")
                )
                val jsonFile = candidateFiles.firstOrNull { it.isFile }
                    ?: return@get call.respondText("Error: ~Scripts/kw_restaurants.json not found")

                val items = lenientJson.decodeFromString<List<Location>>(jsonFile.readText())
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
            if (synchronized(session) { session.ended }) {
                return@webSocket
            }

            synchronized(session) {
                session.connections.add(this)
            }
            val connection = this
            var userId: String? = null
            var username: String? = null

            try {
                for (frame in incoming) {
                    when (frame) {
                        is Frame.Text -> {
                            val message = try {
                                Message.decode(frame.readText())
                            } catch (e: Exception) {
                                println("Malformed message from session $sessionId: ${e.message}")
                                continue
                            }

                            when (message) {
                                is Message.Join -> {
                                    if (userId != null) continue // already joined
                                    if (synchronized(session) { session.ended }) {
                                        sendMessage(Message.Error(reason = "This session has ended"))
                                        return@webSocket
                                    }

                                    if (message.username.isBlank()) {
                                        println("Server error: username is required to join session $sessionId")
                                        return@webSocket
                                    }

                                    username = message.username
                                    val joinedUserId = sessionManager.addUser(
                                        session = session,
                                        username = message.username,
                                        latitude = message.latitude,
                                        longitude = message.longitude
                                    )
                                    userId = joinedUserId
                                    synchronized(session) {
                                        session.userConnections[connection] = joinedUserId
                                    }
                                    println(
                                        "User $userId (${message.username}) joined session $sessionId. " +
                                            "Users: ${sessionManager.listUsers(session)}"
                                    )

                                    broadcastLobby(session)
                                    if (session.started && session.deck.isNotEmpty()) {
                                        sendMessage(Message.SessionStarted)
                                        sendMessage(
                                            buildDeckDelivery(
                                                session.remainingDeck(joinedUserId),
                                                sessionLatitude(session),
                                                sessionLongitude(session)
                                            )
                                        )
                                    }
                                }

                                is Message.UpdateFilters -> {
                                    val uid = userId ?: continue
                                    if (session.started) {
                                        sendMessage(Message.Error(reason = "Filters cannot be changed after the session starts"))
                                        continue
                                    }
                                    synchronized(session) {
                                        session.userFilters[uid] = message.filters
                                    }
                                }

                                is Message.StartSession -> {
                                    val uid = userId ?: continue
                                    if (uid != session.adminUserId) {
                                        println("Server error: non-admin attempted to start session $sessionId")
                                        continue
                                    }
                                    if (session.started) continue

                                    val restaurants = try {
                                        supabase.from("locations")
                                            .select()
                                            .decodeList<Location>()
                                            .mapNotNull { it.toRestaurantOrNull() }
                                    } catch (e: Exception) {
                                        println("Server error loading restaurants for $sessionId: ${e.message}")
                                        emptyList()
                                    }
                                    if (restaurants.isEmpty()) {
                                        println("Server error: no valid restaurants available for $sessionId")
                                        try {
                                            sendMessage(Message.Error(reason = "No restaurants are available for this session"))
                                        } catch (_: Exception) {
                                            // The connection may already be closing.
                                        }
                                        continue
                                    }

                                    val latitude = sessionLatitude(session)
                                    val longitude = sessionLongitude(session)
                                    val filters = session.combinedFilters()
                                    val dietaryRestrictions = buildSet {
                                        if (filters.vegan) add("vegan")
                                        if (filters.halal) add("halal")
                                    }
                                    val deck = try {
                                        recommendationEngine.generateDeck(
                                            allRestaurants = restaurants,
                                            userLat = latitude,
                                            userLng = longitude,
                                            dietaryRestrictions = dietaryRestrictions,
                                            maxPriceLevel = filters.maxPriceLevel,
                                            maxDistanceKm = filters.maxDistanceKm.toDouble(),
                                            minimumRating = filters.minimumRating
                                        )
                                    } catch (e: Exception) {
                                        println("Server error generating deck for $sessionId: ${e.message}")
                                        try {
                                            sendMessage(Message.Error(reason = "Unable to start session"))
                                        } catch (_: Exception) {
                                            // The connection may already be closing.
                                        }
                                        continue
                                    }
                                    if (deck.isEmpty()) {
                                        println("Server error: recommendation deck is empty for $sessionId")
                                        try {
                                            sendMessage(Message.Error(reason = "No restaurants are available for this session"))
                                        } catch (_: Exception) {
                                            // The connection may already be closing.
                                        }
                                        continue
                                    }
                                    session.deck = deck
                                    session.started = true
                                    val connections = synchronized(session) { session.connections.toList() }
                                    connections.forEach { connection ->
                                        val connectedUserId = synchronized(session) {
                                            session.userConnections[connection]
                                        }
                                        if (connectedUserId != null) {
                                            try {
                                                val deckDelivery = buildDeckDelivery(
                                                    session.remainingDeck(connectedUserId),
                                                    latitude,
                                                    longitude
                                                )
                                                connection.sendMessage(Message.SessionStarted)
                                                connection.sendMessage(deckDelivery)
                                            } catch (e: Exception) {
                                                println(
                                                    "Unable to notify participant of session start " +
                                                        "in session $sessionId: ${e.message}"
                                                )
                                                e.printStackTrace()
                                            }
                                        }
                                    }
                                }

                                is Message.MatchDecision -> {
                                    val uid = userId ?: continue
                                    if (uid != session.adminUserId) {
                                        println("Server error: non-admin attempted match decision in $sessionId")
                                        continue
                                    }

                                    val connections = synchronized(session) {
                                        if (session.ended) {
                                            emptyList()
                                        } else {
                                        if (message.accepted) {
                                            session.ended = true
                                        }
                                        session.connections.toList()
                                        }
                                    }
                                    if (session.ended && !message.accepted) continue
                                    if (message.accepted) {
                                        println("Session $sessionId accepted by admin; ending session")
                                        connections.forEach { connection ->
                                            try {
                                                connection.sendMessage(Message.SessionEnded)
                                                connection.close(
                                                    CloseReason(
                                                        CloseReason.Codes.NORMAL,
                                                        "Session ended"
                                                    )
                                                )
                                            } catch (e: Exception) {
                                                println("Server error notifying session end: ${e.message}")
                                            }
                                        }
                                        sessionManager.terminateSession(session)
                                    } else {
                                        println("Session $sessionId match rejected by admin; continuing")
                                        val restaurantId = session.deck.firstOrNull {
                                            it.id == session.lastMatchedRestaurantId
                                        }?.id
                                        if (restaurantId != null) {
                                            session.rejectMatch(restaurantId)
                                        }
                                        val latitude = sessionLatitude(session)
                                        val longitude = sessionLongitude(session)
                                        connections.forEach { connection ->
                                            try {
                                                val connectedUserId = synchronized(session) {
                                                    session.userConnections[connection]
                                                } ?: return@forEach
                                                connection.sendMessage(Message.SessionContinued)
                                                connection.sendMessage(
                                                    buildDeckDelivery(
                                                        session.remainingDeck(connectedUserId),
                                                        latitude,
                                                        longitude
                                                    )
                                                )
                                            } catch (e: Exception) {
                                                println("Server error notifying session continuation: ${e.message}")
                                            }
                                        }
                                    }
                                }

                                is Message.Swipe -> {
                                    val uid = userId ?: continue // must join first
                                    val isMatch =
                                        session.recordSwipe(uid, message.restaurantId, message.liked)
                                    println(
                                        "Swipe recorded: user=$uid restaurant=${message.restaurantId} " +
                                            "liked=${message.liked}"
                                    )

                                    if (isMatch) {
                                        synchronized(session) {
                                            session.lastMatchedRestaurantId = message.restaurantId
                                        }
                                        val restaurant = session.deck.firstOrNull {
                                            it.id == message.restaurantId
                                        }
                                        val match = Message.MatchFound(
                                            restaurantId = message.restaurantId,
                                            restaurantName = restaurant?.name ?: message.restaurantId,
                                            photoUrl = restaurant?.photoUrl
                                        )
                                        val connections = synchronized(session) {
                                            session.connections.toList()
                                        }
                                        connections.forEach { connection ->
                                            try {
                                                connection.sendMessage(match)
                                            } catch (e: Exception) {
                                                println(
                                                    "Unable to notify a participant of match " +
                                                        "in session $sessionId: ${e.message}"
                                                )
                                            }
                                        }
                                    }
                                }

                                // Server doesn't expect to receive these from clients
                                is Message.DeckDelivery,
                                is Message.UpdateFilters,
                                is Message.MatchFound,
                                is Message.SessionEnded,
                                is Message.SessionContinued,
                                is Message.Error,
                                is Message.LobbyUpdate,
                                is Message.SessionStarted -> {
                                    println("Unexpected server-bound message type from $userId in session $sessionId")
                                }
                            }
                        } else -> {}
                    }
                }
            } finally {
                synchronized(session) {
                    session.connections.remove(connection)
                    session.userConnections.remove(connection)
                }
                userId?.let {
                    val terminated = sessionManager.removeUser(session, it)
                    println("User $userId ($username) disconnected from session $sessionId. " +
                            "Users: ${sessionManager.listUsers(session)}"
                    )
                    if (terminated) {
                        println("Session $sessionId terminated because its last user disconnected")
                    }
                }
                if (sessionManager.getSession(sessionId) != null) {
                    broadcastLobby(session)
                }
            }
        }
    }
}

private suspend fun broadcastLobby(session: Session) {
    val lobbyMessage = synchronized(session) {
        Message.LobbyUpdate(
            usernames = session.users.values.map { it.name },
            adminUsername = session.adminUserId?.let { session.users[it]?.name }.orEmpty()
        )
    }
    val connections = synchronized(session) { session.connections.toList() }
    connections.forEach { connection ->
        try {
            connection.sendMessage(lobbyMessage)
        } catch (e: Exception) {
            println("Unable to update lobby for session ${session.id}: ${e.message}")
        }
    }
}

private fun buildDeckDelivery(deck: List<Restaurant>, userLat: Double, userLng: Double): Message.DeckDelivery {
    val restaurants = deck.map { r ->
        val distKm = haversineKm(userLat, userLng, r.latitude, r.longitude)
        DeckRestaurant(
            id = r.id,
            name = r.name,
            priceLevel = r.priceLevel,
            rating = r.rating,
            distanceKm = "%.1f".format(distKm),
            cuisineTags = r.cuisineTags,
            dietaryFlags = r.dietaryFlags,
            photoUrl = r.photoUrl,
            photoUrls = r.photoUrls,
            menuItems = r.menuItems,
            menuUrl = r.menuUrl
        )
    }
    return Message.DeckDelivery(restaurants = restaurants)
}

private fun sessionLatitude(session: Session): Double =
    synchronized(session) {
        session.users.values.mapNotNull { it.latitude }.average()
    }.takeUnless { it.isNaN() } ?: 43.4735

private fun sessionLongitude(session: Session): Double =
    synchronized(session) {
        session.users.values.mapNotNull { it.longitude }.average()
    }.takeUnless { it.isNaN() } ?: -80.5365

private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    val c = 2 * asin(sqrt(a))
    return 6371.0 * c
}

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull()
    embeddedServer(
        CIO,
        port = port?: 8080,
        module = Application::module
    ).start(wait = true)
}
