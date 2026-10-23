import io.ktor.client.plugins.websocket.*
import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.ktor.server.websocket.*
import io.ktor.server.websocket.WebSockets
import io.ktor.websocket.*
import kotlin.test.*

/**
 * Integration tests for the WebSocket endpoint.
 *
 * These bypass Supabase by manually configuring a SessionManager with
 * pre-populated sessions/decks, then mounting only the WebSocket route
 * under test.
 */
class ServerIntegrationTest {

    private val sampleDeck = listOf(
        Restaurant("r1", "Burger Palace", 4.5f, "$$", 43.474, -80.537, listOf("burgers"), listOf("halal")),
        Restaurant("r2", "Sushi House", 4.8f, "$$$", 43.475, -80.535, listOf("japanese"), emptyList(), "https://example.com/sushi.jpg")
    )

    /**
     * Sets up a test application with WebSockets and a single `/session/{id}` route
     * that uses the provided [SessionManager] (no Supabase).
     */
    private fun testApp(
        sessionManager: SessionManager,
        block: suspend ApplicationTestBuilder.() -> Unit
    ) = testApplication {
        install(WebSockets)
        routing {
            webSocket("/session/{id}") {
                val sessionId = call.parameters["id"] ?: return@webSocket
                val session = sessionManager.getSession(sessionId) ?: return@webSocket

                synchronized(session) { session.connections.add(this) }
                var userId: String? = null

                try {
                    for (frame in incoming) {
                        if (frame !is Frame.Text) continue
                        val message = try { Message.decode(frame.readText()) } catch (_: Exception) { continue }

                        when (message) {
                            is Message.Join -> {
                                if (userId != null) continue
                                if (message.username.isBlank()) {
                                    send(Message.encode(Message.Error(reason = "Username is required to join the session")))
                                    return@webSocket
                                }
                                userId = sessionManager.addUser(session, message.username)
                                // Send lobby update
                                val lobby = synchronized(session) {
                                    Message.LobbyUpdate(
                                        usernames = session.users.values.map { it.name },
                                        adminUsername = session.adminUserId?.let { session.users[it]?.name }.orEmpty()
                                    )
                                }
                                val connections = synchronized(session) { session.connections.toList() }
                                connections.forEach { conn ->
                                    try { conn.send(Message.encode(lobby)) } catch (_: Exception) {}
                                }
                                // If session already started, send deck
                                if (session.started && session.deck.isNotEmpty()) {
                                    send(Message.encode(Message.SessionStarted))
                                    send(Message.encode(buildTestDeckDelivery(session.deck)))
                                }
                            }
                            is Message.StartSession -> {
                                val uid = userId ?: continue
                                if (uid != session.adminUserId || session.started) continue
                                session.started = true
                                val connections = synchronized(session) { session.connections.toList() }
                                connections.forEach { conn ->
                                    try {
                                        conn.send(Message.encode(Message.SessionStarted))
                                        conn.send(Message.encode(buildTestDeckDelivery(session.deck)))
                                    } catch (_: Exception) {}
                                }
                            }
                            is Message.Swipe -> {
                                val uid = userId ?: continue
                                val isMatch = session.recordSwipe(uid, message.restaurantId, message.liked)
                                if (isMatch) {
                                    val restaurant = session.deck.firstOrNull { it.id == message.restaurantId }
                                    val match = Message.MatchFound(
                                        restaurantId = message.restaurantId,
                                        restaurantName = restaurant?.name ?: message.restaurantId,
                                        photoUrl = restaurant?.photoUrl
                                    )
                                    val connections = synchronized(session) { session.connections.toList() }
                                    connections.forEach { conn ->
                                        try { conn.send(Message.encode(match)) } catch (_: Exception) {}
                                    }
                                }
                            }
                            else -> {}
                        }
                    }
                } finally {
                    userId?.let { sessionManager.removeUser(session, it) }
                    synchronized(session) { session.connections.remove(this) }
                }
            }
        }
        block()
    }

    private fun buildTestDeckDelivery(deck: List<Restaurant>): Message.DeckDelivery {
        return Message.DeckDelivery(
            restaurants = deck.map { r ->
                DeckRestaurant(
                    id = r.id,
                    name = r.name,
                    priceLevel = r.priceLevel,
                    rating = r.rating,
                    distanceKm = "1.0",
                    cuisineTags = r.cuisineTags,
                    photoUrl = r.photoUrl
                )
            }
        )
    }

    /** Helper: receive the next text frame and decode it. */
    private suspend fun ClientWebSocketSession.receiveMessage(): Message {
        val frame = incoming.receive() as Frame.Text
        return Message.decode(frame.readText())
    }

    /** Helper: send a typed message. */
    private suspend fun ClientWebSocketSession.sendMessage(message: Message) {
        send(Message.encode(message))
    }

    // ── Full lifecycle test ─────────────────────────────────

    @Test
    fun `full lifecycle - join, start, swipe, match`() {
        val manager = SessionManager()
        val session = manager.createSession()
        session.deck = sampleDeck

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            // Two clients connect
            client.webSocket("/session/${session.id}") {
                val alice = this
                // Client 1 joins
                alice.sendMessage(Message.Join(username = "alice"))
                val lobby1 = alice.receiveMessage()
                assertTrue(lobby1 is Message.LobbyUpdate)
                assertEquals(listOf("alice"), lobby1.usernames)

                // Open a second client in a nested scope
                val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
                client2.webSocket("/session/${session.id}") {
                    val bob = this
                    bob.sendMessage(Message.Join(username = "bob"))
                    // Bob receives lobby update
                    val bobLobby = bob.receiveMessage()
                    assertTrue(bobLobby is Message.LobbyUpdate)

                    // Alice also receives the updated lobby
                    val aliceLobby2 = alice.receiveMessage()
                    assertTrue(aliceLobby2 is Message.LobbyUpdate)

                    // Alice (admin) starts the session
                    alice.sendMessage(Message.StartSession)

                    // Both receive SessionStarted + DeckDelivery
                    val aliceStarted = alice.receiveMessage()
                    assertTrue(aliceStarted is Message.SessionStarted)
                    val aliceDeck = alice.receiveMessage()
                    assertTrue(aliceDeck is Message.DeckDelivery)
                    assertEquals(2, aliceDeck.restaurants.size)

                    val bobStarted = bob.receiveMessage()
                    assertTrue(bobStarted is Message.SessionStarted)
                    val bobDeck = bob.receiveMessage()
                    assertTrue(bobDeck is Message.DeckDelivery)

                    // Both swipe right on r1
                    alice.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
                    bob.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))

                    // Both should receive MatchFound
                    val aliceMatch = alice.receiveMessage()
                    assertTrue(aliceMatch is Message.MatchFound)
                    assertEquals("r1", aliceMatch.restaurantId)
                    assertEquals("Burger Palace", aliceMatch.restaurantName)

                    val bobMatch = bob.receiveMessage()
                    assertTrue(bobMatch is Message.MatchFound)
                    assertEquals("r1", bobMatch.restaurantId)
                }
            }
        }
    }

    // ── Invalid session ID ──────────────────────────────────

    @Test
    fun `invalid session ID closes connection immediately`() {
        val manager = SessionManager()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            client.webSocket("/session/NONEXIST") {
                // The server returns immediately for an unknown session, so the
                // WebSocket should close without receiving any frames
                val frame = incoming.receiveCatching()
                assertTrue(frame.isClosed)
            }
        }
    }

    // ── Two clients receive deck ────────────────────────────

    @Test
    fun `two clients in same session both receive deck after start`() {
        val manager = SessionManager()
        val session = manager.createSession()
        session.deck = sampleDeck

        testApp(manager) {
            val client1 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client1.webSocket("/session/${session.id}") {
                val alice = this
                alice.sendMessage(Message.Join(username = "alice"))
                alice.receiveMessage() // lobby update

                client2.webSocket("/session/${session.id}") {
                    val bob = this
                    bob.sendMessage(Message.Join(username = "bob"))
                    bob.receiveMessage() // bob's lobby update
                    alice.receiveMessage() // alice's updated lobby

                    // Admin starts session
                    alice.sendMessage(Message.StartSession)

                    // Alice gets SessionStarted + DeckDelivery
                    val aliceStarted = alice.receiveMessage()
                    assertTrue(aliceStarted is Message.SessionStarted)
                    val aliceDeck = alice.receiveMessage()
                    assertTrue(aliceDeck is Message.DeckDelivery)

                    // Bob gets SessionStarted + DeckDelivery
                    val bobStarted = bob.receiveMessage()
                    assertTrue(bobStarted is Message.SessionStarted)
                    val bobDeck = bob.receiveMessage()
                    assertTrue(bobDeck is Message.DeckDelivery)
                    assertEquals(2, bobDeck.restaurants.size)
                }
            }
        }
    }

    // ── Error on blank username ─────────────────────────────

    @Test
    fun `blank username sends error and closes connection`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            client.webSocket("/session/${session.id}") {
                sendMessage(Message.Join(username = ""))
                val error = receiveMessage()
                assertTrue(error is Message.Error)
                assertEquals("Username is required to join the session", (error as Message.Error).reason)

                // Connection should close after the error
                val next = incoming.receiveCatching()
                assertTrue(next.isClosed)
            }
        }
    }
}
