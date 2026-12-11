// AI-generated sections: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6),
// and reviewed by Savit and Carter: the tests for token verification, saving swipes and taste, and
// deck reasons and reordering. The rest was written by the team. See the GenAI section of the
// README.

import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.server.application.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class FakeRestaurantRepository( private val items: List<Restaurant>) : RestaurantRepository {
    override suspend fun loadRestaurants() = items
    override suspend fun loadLocations() = emptyList<Location>()
    override suspend fun insertLocations(items: List<Location>) {}
}

/** Treats a token as the ID of the account it belongs to, except for two special values. */
class FakeAccountVerifier : AccountVerifier {
    override suspend fun verify(accessToken: String?): Verification = when (accessToken) {
        null, "", "rejected" -> Verification.Rejected
        "unavailable" -> Verification.Unavailable
        else -> Verification.Verified(accessToken)
    }
}

/** Keeps what the server saves, and signals each write. */
class RecordingSwipeRepository : SwipeRepository {
    val swipes = mutableListOf<SwipeRecord>()
    val outcomes = mutableListOf<SessionOutcome>()
    val tastes = mutableMapOf<String, UserTaste>()
    val swipeSaved = Channel<Unit>(Channel.UNLIMITED)
    val outcomeSaved = CompletableDeferred<Unit>()
    val tasteSaved = Channel<UserTaste>(Channel.UNLIMITED)

    override suspend fun insertSwipe(swipe: SwipeRecord) {
        synchronized(this) { swipes += swipe }
        swipeSaved.send(Unit)
    }

    override suspend fun insertOutcome(outcome: SessionOutcome) {
        synchronized(this) { outcomes += outcome }
        outcomeSaved.complete(Unit)
    }

    override suspend fun loadRecentSwipes(accountId: String, limit: Int) = emptyList<StoredSwipe>()

    override suspend fun loadAllSwipes() = emptyList<AccountSwipe>()

    override suspend fun loadRecentMatches(accountId: String, sinceIso: String) = emptyList<String>()

    override suspend fun loadTaste(accountId: String): UserTaste? = synchronized(this) { tastes[accountId] }

    override suspend fun saveTaste(taste: UserTaste) {
        synchronized(this) { tastes[taste.account_id] = taste }
        tasteSaved.send(taste)
    }

    override suspend fun loadWouldEat(accountId: String) = emptyList<String>()
}

/**
 * Integration tests for the WebSocket endpoint.
 *
 * These run the real [module] with a [FakeRestaurantRepository] in place of
 * Supabase, and a [SessionManager] the test controls.
 */
class ServerIntegrationTest {

    private val sampleDeck = listOf(
        Restaurant("r1", "Burger Palace", 4.5f, "$$", 43.474, -80.537, listOf("burgers"), listOf("halal")),
        Restaurant("r2", "Sushi House", 4.8f, "$$$", 43.475, -80.535, listOf("japanese"), emptyList(), "https://example.com/sushi.jpg")
    )

    /** Starts the real server module backed by [sessionManager] and a fake restaurant repository. */
    private fun testApp(
        sessionManager: SessionManager,
        swipeRepository: SwipeRepository = NoOpSwipeRepository,
        restaurants: RestaurantRepository = FakeRestaurantRepository(sampleDeck),
        block: suspend ApplicationTestBuilder.() -> Unit
    ) = testApplication {
        application {
            module(restaurants, sessionManager, FakeAccountVerifier(), swipeRepository)
        }
        block()
    }

    /** Helper: receive the next text frame and decode it. */
    private suspend fun ClientWebSocketSession.receiveAnyMessage(): Message {
        val frame = incoming.receive() as Frame.Text
        return Message.decode(frame.readText())
    }

    /**
     * Helper: receive the next message, skipping [Message.DeckReordered]. Reorders are sent after
     * every non-matching swipe and can interleave with other messages, so most tests ignore them.
     */
    private suspend fun ClientWebSocketSession.receiveMessage(): Message {
        while (true) {
            val message = receiveAnyMessage()
            if (message !is Message.DeckReordered) return message
        }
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

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            // Two clients connect
            client.webSocket("/session/${session.id}") {
                val alice = this
                // Client 1 joins
                alice.sendMessage(Message.Join(username = "alice", accessToken = "account-alice"))
                assertTrue(alice.receiveMessage() is Message.JoinAccepted)
                val lobby1 = alice.receiveMessage()
                assertTrue(lobby1 is Message.LobbyUpdate)
                assertEquals(listOf("alice"), lobby1.usernames)

                // Open a second client in a nested scope
                val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
                client2.webSocket("/session/${session.id}") {
                    val bob = this
                    bob.sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
                    assertTrue(bob.receiveMessage() is Message.JoinAccepted)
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

    // ── Admin match decision ────────────────────────────────

    /**
     * Joins alice (admin) and bob, starts the session, has both like r1, and
     * drains every message up to and including MatchFound. Then runs [afterMatch].
     */
    private fun withMatchedPair(
        swipeRepository: SwipeRepository = NoOpSwipeRepository,
        aliceToken: String = "account-alice",
        afterBothLeave: suspend () -> Unit = {},
        afterMatch: suspend (alice: ClientWebSocketSession, bob: ClientWebSocketSession) -> Unit
    ) {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager, swipeRepository) {
            val client1 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client1.webSocket("/session/${session.id}") {
                val alice = this
                alice.sendMessage(Message.Join(username = "alice", accessToken = aliceToken))
                assertTrue(alice.receiveMessage() is Message.JoinAccepted)
                alice.receiveMessage() // lobby

                client2.webSocket("/session/${session.id}") {
                    val bob = this
                    bob.sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
                    assertTrue(bob.receiveMessage() is Message.JoinAccepted)
                    bob.receiveMessage() // lobby
                    alice.receiveMessage() // lobby

                    alice.sendMessage(Message.StartSession)
                    repeat(2) { alice.receiveMessage() } // SessionStarted + DeckDelivery
                    repeat(2) { bob.receiveMessage() }

                    alice.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
                    bob.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
                    assertTrue(alice.receiveMessage() is Message.MatchFound)
                    assertTrue(bob.receiveMessage() is Message.MatchFound)

                    afterMatch(alice, bob)
                }
            }
            afterBothLeave()
        }
    }

    @Test
    fun `admin accepting a match ends the session for everyone`() = withMatchedPair { alice, bob ->
        alice.sendMessage(Message.MatchDecision(accepted = true))

        assertTrue(alice.receiveMessage() is Message.SessionEnded)
        assertTrue(bob.receiveMessage() is Message.SessionEnded)
    }

    @Test
    fun `swipes and the match decision are saved under each member's verified account`() {
        val saved = RecordingSwipeRepository()
        withMatchedPair(saved) { alice, bob ->
            alice.sendMessage(Message.MatchDecision(accepted = true))
            assertTrue(alice.receiveMessage() is Message.SessionEnded)
            assertTrue(bob.receiveMessage() is Message.SessionEnded)
            withTimeout(5_000) {
                repeat(2) { saved.swipeSaved.receive() }
                saved.outcomeSaved.await()
            }
        }

        assertEquals(setOf("account-alice", "account-bob"), saved.swipes.map { it.account_id }.toSet())
        val swipe = saved.swipes.first { it.account_id == "account-alice" }
        assertEquals("r1", swipe.location_id)
        assertTrue(swipe.liked)
        assertEquals(0, swipe.deck_position)
        assertEquals(RecommendationEngine.VERSION, swipe.engine_version)
        assertTrue(swipe.score_breakdown.isNotEmpty())

        val outcome = saved.outcomes.single()
        assertEquals("r1", outcome.matched_location_id)
        assertTrue(outcome.accepted)
        assertEquals(2, outcome.member_count)
        assertEquals(2, outcome.swipes_to_match)
        assertEquals(setOf("account-alice", "account-bob"), outcome.account_ids.toSet())
    }

    @Test
    fun `each member's session swipes are added to their stored taste when they leave`() {
        val saved = RecordingSwipeRepository()
        withMatchedPair(
            saved,
            afterBothLeave = {
                // Each join saves the (empty) rebuilt taste; each leave saves it with the session added
                withTimeout(5_000) {
                    val committed = mutableSetOf<String>()
                    while (committed.size < 2) {
                        val taste = saved.tasteSaved.receive()
                        if (taste.swipe_count > 0) committed += taste.account_id
                    }
                }
            }
        ) { alice, _ ->
            alice.sendMessage(Message.MatchDecision(accepted = true))
        }

        for (account in listOf("account-alice", "account-bob")) {
            val taste = saved.tastes.getValue(account)
            assertEquals(1, taste.swipe_count)
            assertEquals(TasteModel.FORMULA_VERSION, taste.formula_version)
            // Both liked r1, a burger place
            assertEquals(1.0, taste.vector.cuisines.getValue(CuisineCategory.FAST_FOOD).likes)
        }
    }

    @Test
    fun `joining with the same account replaces the previous websocket`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val firstClient = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val secondClient = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            firstClient.webSocket("/session/${session.id}") {
                sendMessage(Message.Join(username = "alice", accessToken = "account-1"))
                assertTrue(receiveMessage() is Message.JoinAccepted)
                assertTrue(receiveMessage() is Message.LobbyUpdate)

                secondClient.webSocket("/session/${session.id}") {
                    sendMessage(Message.Join(username = "alice", accessToken = "account-1"))
                    assertTrue(receiveMessage() is Message.JoinAccepted)
                    assertTrue(receiveMessage() is Message.LobbyUpdate)
                }

                var replacement: Message? = null
                repeat(3) {
                    if (replacement == null) {
                        val next = receiveMessage()
                        if (next == Message.AccountSessionReplaced) replacement = next
                    }
                }
                assertEquals(Message.AccountSessionReplaced, replacement)
                assertTrue(incoming.receiveCatching().isClosed)
            }
        }
    }

    @Test
    fun `creating a session replaces an account's previous websocket`() {
        val manager = SessionManager()
        val existingSession = manager.createSession()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client.webSocket("/session/${existingSession.id}") {
                sendMessage(Message.Join(username = "alice", accessToken = "account-2"))
                assertTrue(receiveMessage() is Message.JoinAccepted)
                assertTrue(receiveMessage() is Message.LobbyUpdate)

                val response = client.post("/session") {
                    header(HttpHeaders.Authorization, "Bearer account-2")
                }
                assertEquals(201, response.status.value)
                assertEquals(Message.AccountSessionReplaced, receiveMessage())
                assertTrue(incoming.receiveCatching().isClosed)
            }
        }
    }

    @Test
    fun `admin rejecting a match continues with each user's remaining deck`() = withMatchedPair { alice, bob ->
        alice.sendMessage(Message.MatchDecision(accepted = false))

        for (player in listOf(alice, bob)) {
            assertTrue(player.receiveMessage() is Message.SessionContinued)
            val deck = player.receiveMessage()
            assertTrue(deck is Message.DeckDelivery)
            // r1 was already swiped, so only r2 remains
            assertEquals(listOf("r2"), deck.restaurants.map { it.id })
        }
    }

    @Test
    fun `non-admin match decision is ignored`() = withMatchedPair { alice, bob ->
        bob.sendMessage(Message.MatchDecision(accepted = true))

        // Nothing should be sent; prove it by having alice reject and seeing that arrive first
        alice.sendMessage(Message.MatchDecision(accepted = false))
        assertTrue(bob.receiveMessage() is Message.SessionContinued)
    }

    /** Joins alice (admin) and bob and starts the session, then runs [block] with both sockets open. */
    private fun withStartedPair(
        manager: SessionManager = SessionManager(),
        restaurants: RestaurantRepository = FakeRestaurantRepository(sampleDeck),
        block: suspend ApplicationTestBuilder.(
            session: Session,
            alice: ClientWebSocketSession,
            bob: ClientWebSocketSession
        ) -> Unit
    ) {
        val session = manager.createSession()
        testApp(manager, restaurants = restaurants) {
            val client1 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client1.webSocket("/session/${session.id}") {
                val alice = this
                alice.sendMessage(Message.Join(username = "alice", accessToken = "account-alice"))
                assertTrue(alice.receiveMessage() is Message.JoinAccepted)
                alice.receiveMessage() // lobby

                val bobSocket = client2.webSocketSession("/session/${session.id}")
                bobSocket.sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
                assertTrue(bobSocket.receiveMessage() is Message.JoinAccepted)
                bobSocket.receiveMessage() // lobby
                alice.receiveMessage() // lobby

                alice.sendMessage(Message.StartSession)
                repeat(2) { alice.receiveMessage() } // SessionStarted + DeckDelivery
                repeat(2) { bobSocket.receiveMessage() }

                block(session, alice, bobSocket)
            }
        }
    }

    /** Receives messages until one of type [T] arrives. */
    private suspend inline fun <reified T : Message> ClientWebSocketSession.awaitMessage(): T =
        withTimeout(5_000) {
            while (true) {
                val message = receiveAnyMessage()
                if (message is T) return@withTimeout message
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    // ── Exhausted search ────────────────────────────────────

    /** Alice likes only r1 and bob likes nothing, so the deck runs out with no match. */
    private suspend fun exhaustDeck(alice: ClientWebSocketSession, bob: ClientWebSocketSession) {
        alice.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
        alice.sendMessage(Message.Swipe(restaurantId = "r2", liked = false))
        bob.sendMessage(Message.Swipe(restaurantId = "r1", liked = false))
        bob.sendMessage(Message.Swipe(restaurantId = "r2", liked = false))
    }

    @Test
    fun `when everyone has swiped every card, each member is shown the group's filters`() =
        withStartedPair { _, alice, bob ->
            exhaustDeck(alice, bob)
            val aliceNotice = alice.awaitMessage<Message.DeckExhausted>()
            val bobNotice = bob.awaitMessage<Message.DeckExhausted>()
            assertEquals(model.FilterCriteria(), aliceNotice.filters)
            assertTrue(aliceNotice.canPickBest)
            assertFalse(aliceNotice.noNewRestaurants)
            assertEquals(aliceNotice, bobNotice)
        }

    @Test
    fun `the admin can have the engine pick the closest match, then the next one`() =
        withStartedPair { _, alice, bob ->
            exhaustDeck(alice, bob)
            alice.awaitMessage<Message.DeckExhausted>()
            bob.awaitMessage<Message.DeckExhausted>()

            bob.sendMessage(Message.PickBestMatch) // not the admin: ignored
            alice.sendMessage(Message.PickBestMatch)
            val pick = alice.awaitMessage<Message.MatchFound>()
            assertEquals("r1", pick.restaurantId) // the only card anyone liked
            assertTrue(pick.pickedByEngine)
            assertEquals("r1", bob.awaitMessage<Message.MatchFound>().restaurantId)

            // Turning it down brings the choice back, with the next-best card still available
            alice.sendMessage(Message.MatchDecision(accepted = false))
            assertTrue(alice.awaitMessage<Message.DeckExhausted>().canPickBest)
            bob.awaitMessage<Message.DeckExhausted>()
            alice.sendMessage(Message.PickBestMatch)
            assertEquals("r2", alice.awaitMessage<Message.MatchFound>().restaurantId)

            alice.sendMessage(Message.MatchDecision(accepted = false))
            assertFalse(alice.awaitMessage<Message.DeckExhausted>().canPickBest)
        }

    @Test
    fun `expanding the search adds restaurants the group hasn't seen`() {
        val catalog = sampleDeck.toMutableList()
        val restaurants = object : RestaurantRepository by FakeRestaurantRepository(emptyList()) {
            override suspend fun loadRestaurants() = catalog.toList()
        }
        withStartedPair(restaurants = restaurants) { session, alice, bob ->
            exhaustDeck(alice, bob)
            alice.awaitMessage<Message.DeckExhausted>()
            bob.awaitMessage<Message.DeckExhausted>()

            catalog += Restaurant("r3", "Taco Spot", 4.2f, "$", 43.476, -80.536, listOf("mexican"))
            // Another location of a chain the group already passed on stays out
            catalog += Restaurant("r4", "Burger Palace - King St.", 4.5f, "$$", 43.48, -80.53, listOf("burgers"))
            val widened = model.FilterCriteria(maxDistanceKm = 25f, minimumRating = 3f)
            bob.sendMessage(Message.ExpandSearch(widened)) // not the admin: ignored
            alice.sendMessage(Message.ExpandSearch(widened))

            alice.awaitMessage<Message.SessionContinued>()
            assertEquals(listOf("r3"), alice.awaitMessage<Message.DeckDelivery>().restaurants.map { it.id })
            bob.awaitMessage<Message.SessionContinued>()
            assertEquals(listOf("r3"), bob.awaitMessage<Message.DeckDelivery>().restaurants.map { it.id })
            assertEquals(widened, session.combinedFilters())

            // The new card can still become a normal match
            alice.sendMessage(Message.Swipe(restaurantId = "r3", liked = true))
            bob.sendMessage(Message.Swipe(restaurantId = "r3", liked = true))
            val match = alice.awaitMessage<Message.MatchFound>()
            assertEquals("r3", match.restaurantId)
            assertFalse(match.pickedByEngine)
        }
    }

    @Test
    fun `expanding when every restaurant has been seen tells the group nothing new turned up`() =
        withStartedPair { _, alice, bob ->
            exhaustDeck(alice, bob)
            alice.awaitMessage<Message.DeckExhausted>()
            bob.awaitMessage<Message.DeckExhausted>()

            alice.sendMessage(Message.ExpandSearch(model.FilterCriteria(maxDistanceKm = 50f)))
            assertTrue(alice.awaitMessage<Message.DeckExhausted>().noNewRestaurants)
            assertTrue(bob.awaitMessage<Message.DeckExhausted>().noNewRestaurants)
        }

    @Test
    fun `a new account can't join once the session has started`() = withStartedPair { session, _, _ ->
        val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        client.webSocket("/session/${session.id}") {
            sendMessage(Message.Join(username = "carol", accessToken = "account-carol"))
            val reply = receiveMessage()
            assertTrue(reply is Message.Error)
            assertEquals("Session already started", reply.reason)
            assertTrue(incoming.receiveCatching().isClosed)
        }
        assertEquals(2, session.users.size)
    }

    @Test
    fun `a member who leaves after the start rejoins with their swipes`() = withStartedPair { session, alice, bob ->
        bob.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
        alice.awaitMessage<Message.DeckReordered>()
        val bobId = synchronized(session) { session.users.values.first { it.name == "bob" }.id }
        bob.close()
        assertEquals(listOf("alice"), alice.awaitMessage<Message.LobbyUpdate>().usernames)

        val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        client.webSocket("/session/${session.id}") {
            val rejoined = this
            rejoined.sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
            assertTrue(rejoined.receiveMessage() is Message.JoinAccepted)
            assertTrue(rejoined.receiveMessage() is Message.LobbyUpdate)
            assertTrue(rejoined.receiveMessage() is Message.SessionStarted)
            val deck = rejoined.receiveMessage()
            assertTrue(deck is Message.DeckDelivery)
            // r1 was already swiped before leaving
            assertEquals(listOf("r2"), deck.restaurants.map { it.id })
            assertEquals(bobId, synchronized(session) { session.users.values.first { it.name == "bob" }.id })

            // Bob's earlier like still counts toward a match
            alice.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
            assertEquals("r1", alice.awaitMessage<Message.MatchFound>().restaurantId)
            assertEquals("r1", rejoined.awaitMessage<Message.MatchFound>().restaurantId)
        }
    }

    @Test
    fun `when someone leaves, a card everyone left has liked becomes the match`() = withStartedPair { _, alice, bob ->
        alice.sendMessage(Message.Swipe(restaurantId = "r2", liked = true))
        bob.awaitMessage<Message.DeckReordered>()
        bob.close() // bob hadn't swiped r2, so he was the only one holding it up

        assertEquals("r2", alice.awaitMessage<Message.MatchFound>().restaurantId)
    }

    @Test
    fun `rejoining during a pending match shows the match`() = withStartedPair { session, alice, bob ->
        alice.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
        bob.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))
        alice.awaitMessage<Message.MatchFound>()
        bob.close()
        alice.awaitMessage<Message.LobbyUpdate>()

        val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        client.webSocket("/session/${session.id}") {
            sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
            assertTrue(receiveMessage() is Message.JoinAccepted)
            assertTrue(receiveMessage() is Message.LobbyUpdate)
            assertTrue(receiveMessage() is Message.SessionStarted)
            assertTrue(receiveMessage() is Message.DeckDelivery)
            assertEquals("r1", (receiveMessage() as Message.MatchFound).restaurantId)
        }
    }

    // ── Sign-in verification ────────────────────────────────

    @Test
    fun `join with a rejected token is told to refresh and is not added`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            client.webSocket("/session/${session.id}") {
                sendMessage(Message.Join(username = "mallory", accessToken = "rejected"))
                assertEquals(Message.AuthRejected, receiveMessage())
                assertTrue(incoming.receiveCatching().isClosed)
            }
            assertTrue(manager.listUsers(session).isEmpty())
        }
    }

    @Test
    fun `join without a token is rejected`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            client.webSocket("/session/${session.id}") {
                sendMessage(Message.Join(username = "alice"))
                assertEquals(Message.AuthRejected, receiveMessage())
                assertTrue(incoming.receiveCatching().isClosed)
            }
        }
    }

    @Test
    fun `join is refused when the token can't be checked`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            client.webSocket("/session/${session.id}") {
                sendMessage(Message.Join(username = "alice", accessToken = "unavailable"))
                assertTrue(receiveMessage() is Message.Error)
                assertTrue(incoming.receiveCatching().isClosed)
            }
            assertTrue(manager.listUsers(session).isEmpty())
        }
    }

    @Test
    fun `creating a session needs a verified token`() {
        testApp(SessionManager()) {
            assertEquals(401, client.post("/session").status.value)
            assertEquals(
                401,
                client.post("/session") { header(HttpHeaders.Authorization, "Bearer rejected") }.status.value
            )
            assertEquals(
                503,
                client.post("/session") { header(HttpHeaders.Authorization, "Bearer unavailable") }.status.value
            )
        }
    }

    @Test
    fun `an account ID in the query string can no longer replace someone's websocket`() {
        val manager = SessionManager()
        val existingSession = manager.createSession()

        testApp(manager) {
            val client = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client.webSocket("/session/${existingSession.id}") {
                sendMessage(Message.Join(username = "alice", accessToken = "account-victim"))
                assertTrue(receiveMessage() is Message.JoinAccepted)
                assertTrue(receiveMessage() is Message.LobbyUpdate)

                // The old way to kick someone: name their account in the query string
                val response = client.post("/session?accountId=account-victim") {
                    header(HttpHeaders.Authorization, "Bearer account-attacker")
                }
                assertEquals(201, response.status.value)

                // Alice is still connected: a swipe-free start still reaches her
                sendMessage(Message.StartSession)
                assertTrue(receiveMessage() is Message.SessionStarted)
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
                val error = receiveMessage()
                assertEquals(Message.Error("Session not found"), error)
                assertTrue(incoming.receiveCatching().isClosed)
            }
        }
    }

    // ── Two clients receive deck ────────────────────────────

    @Test
    fun `two clients in same session both receive deck after start`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val client1 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client1.webSocket("/session/${session.id}") {
                val alice = this
                alice.sendMessage(Message.Join(username = "alice", accessToken = "account-alice"))
                assertTrue(alice.receiveMessage() is Message.JoinAccepted)
                alice.receiveMessage() // lobby update

                client2.webSocket("/session/${session.id}") {
                    val bob = this
                    bob.sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
                    assertTrue(bob.receiveMessage() is Message.JoinAccepted)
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

    // ── Personalization + in-session adaptation ─────────────

    @Test
    fun `profile preferences explain picks and a like moves that restaurant up for others`() {
        val manager = SessionManager()
        val session = manager.createSession()

        testApp(manager) {
            val client1 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val client2 = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }

            client1.webSocket("/session/${session.id}") {
                val alice = this
                alice.sendMessage(Message.Join(username = "alice", accessToken = "account-alice", preferences = listOf("Sushi")))
                assertTrue(alice.receiveMessage() is Message.JoinAccepted)
                alice.receiveMessage() // lobby

                client2.webSocket("/session/${session.id}") {
                    val bob = this
                    bob.sendMessage(Message.Join(username = "bob", accessToken = "account-bob"))
                    assertTrue(bob.receiveMessage() is Message.JoinAccepted)
                    bob.receiveMessage() // lobby
                    alice.receiveMessage() // lobby

                    alice.sendMessage(Message.StartSession)
                    assertTrue(alice.receiveMessage() is Message.SessionStarted)
                    val aliceDeck = alice.receiveMessage()
                    assertTrue(aliceDeck is Message.DeckDelivery)
                    val sushi = aliceDeck.restaurants.single { it.id == "r2" }
                    assertEquals("Because 1 of 2 of you like Japanese", sushi.reason)
                    repeat(2) { bob.receiveMessage() } // SessionStarted + DeckDelivery

                    alice.sendMessage(Message.Swipe(restaurantId = "r1", liked = true))

                    // Alice has only r2 left; bob should now see r1 first since alice liked it
                    val aliceOrder = alice.receiveAnyMessage()
                    assertTrue(aliceOrder is Message.DeckReordered)
                    assertEquals(listOf("r2"), aliceOrder.restaurantIds)
                    val bobOrder = bob.receiveAnyMessage()
                    assertTrue(bobOrder is Message.DeckReordered)
                    assertEquals(listOf("r1", "r2"), bobOrder.restaurantIds)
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
                sendMessage(Message.Join(username = "", accessToken = "account-blank"))
                val error = receiveMessage()
                assertTrue(error is Message.Error)
                assertEquals("Username is required to join the session", error.reason)

                // Connection should close after the error
                val next = incoming.receiveCatching()
                assertTrue(next.isClosed)
            }
        }
    }
}
