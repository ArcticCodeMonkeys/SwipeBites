import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.*

/** Send a typed Message as JSON over the WebSocket. */
suspend fun DefaultWebSocketServerSession.sendMessage(message: Message) {
    send(Message.encode(message))
}

class SessionSocket(
    private val connection: DefaultWebSocketServerSession,
    private val session: Session,
    private val sessionManager: SessionManager,
    private val recommendationEngine: RecommendationEngine,
    private val restaurantRepository: RestaurantRepository
) {
    private var userId: String? = null
    private var username: String? = null
    private var accountId: String? = null

    suspend fun onJoin(message: Message.Join) {
        if (userId != null) return // already joined
        if (message.username.isBlank()) {
            println("Server error: username is required to join session ${session.id}")
            connection.sendMessage(Message.Error("Username is required to join the session"))
            connection.close()
            return
        }
        if (session.state != ScreenState.Lobby) {
            println("User ${message.username} could not join, session already started")
            connection.sendMessage(Message.Error("Session already started"))
            connection.close()
            return
        }

        val joinedUserId = synchronized(session) {
            if (session.state != ScreenState.Lobby) {
                null
            } else {
                sessionManager.addUser(
                    session = session,
                    username = message.username,
                    latitude = message.latitude,
                    longitude = message.longitude,
                    preferences = message.preferences
                )
            }
        }

        if (joinedUserId == null) {
            println("User (${message.username}) failed to join, session is no longer in the lobby")
            val sessionStarted = synchronized(session) { session.started }
            connection.sendMessage(
                Message.Error(if (sessionStarted) "Session already started" else "This session is no longer accepting joins")
            )
            connection.close()
            return
        }

        username = message.username
        accountId = message.accountId?.trim()?.takeIf { it.isNotEmpty() }
        accountId?.let { id ->
            sessionManager.replaceActiveAccountConnection(id, connection)?.let { previous ->
                try {
                    previous.sendMessage(Message.AccountSessionReplaced)
                    previous.close(
                        CloseReason(
                            CloseReason.Codes.NORMAL,
                            "Signed in from another app instance"
                        )
                    )
                } catch (e: Exception) {
                    println("Unable to close previous connection for account $id: ${e.message}")
                }
            }
        }
        userId = joinedUserId
        synchronized(session) {
            session.userConnections[connection] = joinedUserId
        }
        connection.sendMessage(Message.JoinAccepted)
        println(
            "User $userId (${message.username}) joined session ${session.id}. " +
                "Users: ${sessionManager.listUsers(session)}"
        )

        broadcastLobby()
        if (session.started && session.deck.isNotEmpty()) {
            connection.sendMessage(Message.SessionStarted)
            connection.sendMessage(deckFor(joinedUserId))
        }
    }

    suspend fun onStart() {
        val uid = userId ?: return
        synchronized(session) {
            if (uid != session.adminUserId) {
                println("Server error: non-admin attempted to start session ${session.id}")
                return
            }
            if (session.state != ScreenState.Lobby) return
            session.state = ScreenState.SwipeDeck
        }

        val restaurants = try {
            restaurantRepository.loadRestaurants()
        } catch (e: Exception) {
            println("Server error loading restaurants for ${session.id}: ${e.message}")
            synchronized(session) { session.state = ScreenState.Lobby }
            emptyList()
        }
        if (restaurants.isEmpty()) {
            println("Server error: no valid restaurants available for ${session.id}")
            synchronized(session) { session.state = ScreenState.Lobby }
            trySend(connection) { connection.sendMessage(Message.Error("No restaurants are available for this session")) }
            return
        }

        val deck = try {
            val filters = session.combinedFilters()
            val dietaryRestrictions = buildSet {
                if (filters.vegetarian) add("vegetarian")
                if (filters.vegan) add("vegan")
                if (filters.halal) add("halal")
                if (filters.glutenFree) add("gluten-free")
            }
            val members = synchronized(session) {
                session.users.values.map { MemberProfile.fromPreferences(it.id, it.preferences) }
            }
            recommendationEngine.recommend(
                restaurants,
                DeckRequest(
                    originLat = sessionLatitude(),
                    originLng = sessionLongitude(),
                    dietaryRestrictions = dietaryRestrictions,
                    maxPriceLevel = filters.maxPriceLevel,
                    maxDistanceKm = filters.maxDistanceKm.toDouble(),
                    minimumRating = filters.minimumRating,
                    members = members
                )
            )
        } catch (e: Exception) {
            println("Server error generating deck for ${session.id}: ${e.message}")
            synchronized(session) { session.state = ScreenState.Lobby }
            trySend(connection) { connection.sendMessage(Message.Error("Unable to start session")) }
            return
        }
        if (deck.isEmpty()) {
            println("Server error: recommendation deck is empty for ${session.id}")
            synchronized(session) { session.state = ScreenState.Lobby }
            trySend(connection) { connection.sendMessage(Message.Error("No restaurants are available for this session")) }
            return
        }
        synchronized(session) {
            session.replaceDeck(deck)
            session.started = true
        }
        logDeck(deck)
        sendDeckToEveryone(Message.SessionStarted)
    }

    suspend fun onUpdateFilters(message: Message.UpdateFilters) {
        val uid = userId ?: return
        if (session.started) {
            connection.sendMessage(Message.Error("Filters cannot be changed after the session starts"))
            return
        }
        synchronized(session) {
            session.userFilters[uid] = message.filters
        }
    }

    suspend fun onSwipe(message: Message.Swipe) {
        val uid = userId ?: return // must join first
        val isMatch = session.recordSwipe(uid, message.restaurantId, message.liked)
        println("Swipe recorded: user=$uid restaurant=${message.restaurantId} liked=${message.liked}")

        if (isMatch) {
            synchronized(session) {
                session.lastMatchedRestaurantId = message.restaurantId
                session.state = ScreenState.MatchFound
            }
            val restaurant = session.deck.firstOrNull {
                it.id == message.restaurantId
            }
            val match = Message.MatchFound(
                restaurantId = message.restaurantId,
                restaurantName = restaurant?.name ?: message.restaurantId,
                photoUrl = restaurant?.photoUrl,
                restaurant = restaurant?.let {
                    buildDeckDelivery(listOf(it), sessionLatitude(), sessionLongitude())
                        .restaurants
                        .firstOrNull()
                }
            )
            broadcast(match)
        } else {
            session.reorderDeck(recommendationEngine::adaptToSwipes)
            sendReorderToEveryone()
        }
    }

    suspend fun onMatchDecision(message: Message.MatchDecision) {
        val uid = userId ?: return
        if (uid != session.adminUserId) {
            println("Server error: non-admin attempted match decision in ${session.id}")
            return
        }

        val alreadyEnded = synchronized(session) {
            val wasEnded = session.ended
            if (!wasEnded && message.accepted) {
                session.ended = true
                session.state = ScreenState.Ended
            }
            wasEnded
        }
        if (alreadyEnded) return

        if (message.accepted) {
            println("Session ${session.id} accepted by admin; ending session")
            broadcast(Message.SessionEnded)
            sessionManager.terminateSession(session)
        } else {
            println("Session ${session.id} match rejected by admin; continuing")
            val restaurantId = session.deck.firstOrNull {
                it.id == session.lastMatchedRestaurantId
            }?.id
            if (restaurantId != null) {
                session.rejectMatch(restaurantId)
            }
            synchronized(session) {
                session.state = ScreenState.SwipeDeck
            }
            sendDeckToEveryone(Message.SessionContinued)
        }
    }

    fun onUnexpected(message: Message) {
        println("Unexpected server-bound message ${message::class.simpleName} from $userId in session ${session.id}")
    }

    suspend fun onDisconnect() {
        accountId?.let { sessionManager.removeActiveAccountConnection(it, connection) }
        synchronized(session) {
            session.connections.remove(connection)
            session.userConnections.remove(connection)
        }
        userId?.let {
            val terminated = sessionManager.removeUser(session, it)
            println(
                "User $userId ($username) disconnected from session ${session.id}. " +
                    "Users: ${sessionManager.listUsers(session)}"
            )
            if (terminated) {
                println("Session ${session.id} terminated because its last user disconnected")
            }
        }
        if (sessionManager.getSession(session.id) != null) {
            broadcastLobby()
        }
    }

    private suspend fun broadcastLobby() {
        val lobbyMessage = synchronized(session) {
            Message.LobbyUpdate(
                usernames = session.users.values.map { it.name },
                adminUsername = session.adminUserId?.let { session.users[it]?.name }.orEmpty()
            )
        }
        broadcast(lobbyMessage)
    }

    /** Sends [message] to every open socket in the session, including ones that haven't joined yet. */
    private suspend fun broadcast(message: Message) {
        val connections = synchronized(session) { session.connections.toList() }
        connections.forEach { participant ->
            trySend(participant) { participant.sendMessage(message) }
        }
    }

    /** Sends [header] followed by each joined user's own remaining deck. */
    private suspend fun sendDeckToEveryone(header: Message) {
        val participants = synchronized(session) { session.userConnections.toList() }
        participants.forEach { (participant, participantUserId) ->
            trySend(participant) {
                participant.sendMessage(header)
                participant.sendMessage(deckFor(participantUserId))
            }
        }
    }

    /** Sends each joined user the new order of their remaining cards. */
    private suspend fun sendReorderToEveryone() {
        val participants = synchronized(session) { session.userConnections.toList() }
        participants.forEach { (participant, participantUserId) ->
            val order = Message.DeckReordered(session.remainingDeck(participantUserId).map { it.id })
            trySend(participant) { participant.sendMessage(order) }
        }
    }

    private suspend fun closeEveryone(reason: CloseReason) {
        val connections = synchronized(session) { session.connections.toList() }
        connections.forEach { participant ->
            trySend(participant) { participant.close(reason) }
        }
    }

    /** Runs [send]; a failure on one socket is logged so it can't stop delivery to the others. */
    private suspend fun trySend(participant: DefaultWebSocketServerSession, send: suspend () -> Unit) {
        try {
            send()
        } catch (e: Exception) {
            val who = synchronized(session) { session.userConnections[participant] } ?: "unjoined socket"
            println("Unable to send to $who in session ${session.id}: ${e.message}")
        }
    }

    private fun deckFor(userId: String): Message.DeckDelivery =
        buildDeckDelivery(session.remainingDeck(userId), sessionLatitude(), sessionLongitude())

    private fun buildDeckDelivery(deck: List<Restaurant>, userLat: Double, userLng: Double): Message.DeckDelivery {
        val reasons = synchronized(session) {
            session.scoredDeck.associate { it.restaurant.id to it.reason }
        }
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
                menuUrl = r.menuUrl,
                reason = reasons[r.id]
            )
        }
        return Message.DeckDelivery(restaurants = restaurants)
    }

    private fun sessionLatitude(): Double =
        synchronized(session) {
            session.users.values.mapNotNull { it.latitude }.average()
        }.takeUnless { it.isNaN() } ?: 43.4735

    private fun sessionLongitude(): Double =
        synchronized(session) {
            session.users.values.mapNotNull { it.longitude }.average()
        }.takeUnless { it.isNaN() } ?: -80.5365

    /** Prints the top of a new deck with each score's breakdown, to explain the ranking. */
    private fun logDeck(deck: List<ScoredRestaurant>) {
        println("Deck for session ${session.id}: ${deck.size} restaurants. Top picks:")
        deck.take(10).forEachIndexed { index, scored ->
            val features = scored.breakdown.entries.joinToString { (name, value) -> "$name=${"%.2f".format(value)}" }
            println(
                "  ${index + 1}. ${scored.restaurant.name} score=${"%.3f".format(scored.score)} " +
                    "($features) ${scored.reason.orEmpty()}"
            )
        }
    }
}
