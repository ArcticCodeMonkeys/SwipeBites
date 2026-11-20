import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Send a typed Message as JSON over the WebSocket. */
suspend fun DefaultWebSocketServerSession.sendMessage(message: Message) {
    send(Message.encode(message))
}

private const val TASTE_LOAD_TIMEOUT_MS = 3_000L

class SessionSocket(
    private val connection: DefaultWebSocketServerSession,
    private val session: Session,
    private val sessionManager: SessionManager,
    private val recommendationEngine: RecommendationEngine,
    private val restaurantRepository: RestaurantRepository,
    private val swipeRepository: SwipeRepository,
    private val accountVerifier: AccountVerifier,
    private val tasteStore: TasteStore,
    /** The current collaborative-filtering table (rebuilt in the background). */
    private val similarity: () -> ItemSimilarity,
    /** Outlives this connection, so a write started just before a disconnect still finishes. */
    private val backgroundScope: CoroutineScope
) {
    private var userId: String? = null
    private var username: String? = null
    private var accountId: String? = null
    // Taste loaded at join; this session's swipes are added to it and saved when the member leaves
    private var servedTaste: UserTaste? = null

    suspend fun onJoin(message: Message.Join) {
        if (userId != null) return // already joined
        if (message.username.isBlank()) {
            println("Server error: username is required to join session ${session.id}")
            connection.sendMessage(Message.Error("Username is required to join the session"))
            connection.close()
            return
        }
        val verifiedAccountId = when (val verification = accountVerifier.verify(message.accessToken)) {
            is Verification.Verified -> verification.accountId
            Verification.Rejected -> {
                println("Rejected join to session ${session.id}: access token missing or invalid")
                connection.sendMessage(Message.AuthRejected)
                connection.close()
                return
            }
            Verification.Unavailable -> {
                // Only signed-in users may use the app, so an unchecked token doesn't get in either
                connection.sendMessage(Message.Error("Couldn't verify your sign-in. Try again in a moment."))
                connection.close()
                return
            }
        }

        username = message.username
        accountId = verifiedAccountId
        servedTaste = loadTaste(verifiedAccountId)
        val swipeHistory = servedTaste?.let { loadHistory(it) } ?: SwipeHistory()
        verifiedAccountId.let { id ->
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
        val joinedUserId = synchronized(session) {
            if (session.ended) {
                null
            } else {
                sessionManager.addUser(
                    session = session,
                    username = message.username,
                    latitude = message.latitude,
                    longitude = message.longitude,
                    preferences = message.preferences,
                    accountId = verifiedAccountId
                )
            }
        }
        if (joinedUserId == null) {
            println("User (${message.username}) could not join ended session ${session.id}")
            connection.sendMessage(Message.Error("This session has ended"))
            connection.close()
            return
        }
        userId = joinedUserId
        synchronized(session) {
            session.userConnections[connection] = joinedUserId
            servedTaste?.let { session.tasteHistories[joinedUserId] = it.vector }
            session.swipeHistories[joinedUserId] = swipeHistory
        }
        connection.sendMessage(Message.JoinAccepted)
        println(
            "User $userId (${message.username}) joined session ${session.id}. " +
                "Users: ${sessionManager.listUsers(session)}"
        )

        broadcastLobby()
        if (session.started && session.deck.isNotEmpty()) {
            rescoreForNewMember()
            connection.sendMessage(Message.SessionStarted)
            connection.sendMessage(deckFor(joinedUserId))
        }
    }

    /**
     * Someone joined after the deck was built: rescore its restaurants for everyone now here, then
     * re-apply the swipes so far, so the new member's taste counts too. Everyone else gets the new
     * order of their remaining cards.
     */
    private suspend fun rescoreForNewMember() {
        val request = synchronized(session) { session.deckRequest } ?: return
        try {
            val rescored = recommendationEngine.rescore(
                session.scoredDeck,
                request.copy(members = currentMembers(), similarity = similarity())
            )
            session.replaceDeck(rescored)
            session.reorderDeck(recommendationEngine::adaptToSwipes)
        } catch (e: Exception) {
            println("Unable to rescore session ${session.id} for a new member: ${e.message}")
            return
        }
        sendReorderToEveryone()
    }

    private fun currentMembers(): List<MemberProfile> = synchronized(session) {
        session.users.values.map { user ->
            MemberProfile.fromPreferences(
                user.id,
                user.preferences,
                user.accountId,
                session.tasteHistories[user.id] ?: TasteHistory(),
                session.swipeHistories[user.id] ?: SwipeHistory()
            )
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
            val request = DeckRequest(
                originLat = sessionLatitude(),
                originLng = sessionLongitude(),
                dietaryRestrictions = dietaryRestrictions,
                maxPriceLevel = filters.maxPriceLevel,
                maxDistanceKm = filters.maxDistanceKm.toDouble(),
                minimumRating = filters.minimumRating,
                members = currentMembers(),
                similarity = similarity()
            )
            synchronized(session) { session.deckRequest = request }
            recommendationEngine.recommend(restaurants, request)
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
        val deckPosition = session.swipeCountFor(uid)
        val isMatch = session.recordSwipe(uid, message.restaurantId, message.liked)
        println("Swipe recorded: user=$uid restaurant=${message.restaurantId} liked=${message.liked}")
        saveSwipe(message.restaurantId, message.liked, deckPosition)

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

        val outcome = synchronized(session) {
            session.lastMatchedRestaurantId?.let { restaurantId ->
                SessionOutcome(
                    session_id = session.id,
                    matched_location_id = restaurantId,
                    accepted = message.accepted,
                    member_count = session.users.size,
                    swipes_to_match = session.totalSwipes,
                    account_ids = session.users.values.mapNotNull { it.accountId }
                )
            }
        }
        outcome?.let { inBackground("save match decision") { swipeRepository.insertOutcome(it) } }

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
            saveTaste(it) // before removeUser, which drops this member's swipes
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

    /**
     * Saves a swipe in the background so the swipe doesn't wait on the database. It's saved now
     * rather than at session end because [Session.removeUser] drops a leaving member's swipes.
     */
    private fun saveSwipe(restaurantId: String, liked: Boolean, deckPosition: Int) {
        val account = accountId ?: return
        val served = synchronized(session) {
            if (session.ended) null else session.scoredDeck.firstOrNull { it.restaurant.id == restaurantId }
        } ?: return
        val record = SwipeRecord(
            account_id = account,
            location_id = restaurantId,
            session_id = session.id,
            liked = liked,
            deck_position = deckPosition,
            served_score = served.score,
            score_breakdown = served.breakdown,
            engine_version = RecommendationEngine.VERSION,
            explore = served.explore
        )
        inBackground("save swipe") { swipeRepository.insertSwipe(record) }
    }

    /**
     * Loads the member's stored taste. A slow or failed load shouldn't block the join, so it falls
     * back to profile picks only, and nothing is committed for this session.
     */
    private suspend fun loadTaste(account: String): UserTaste? =
        try {
            withTimeoutOrNull(TASTE_LOAD_TIMEOUT_MS) { tasteStore.load(account) }
                .also { if (it == null) println("Timed out loading taste for $account; using profile picks only") }
        } catch (e: Exception) {
            println("Unable to load taste for $account: ${e.message}")
            null
        }

    /** Restaurant-level history; like [loadTaste], a failure just leaves those rules off. */
    private suspend fun loadHistory(taste: UserTaste): SwipeHistory =
        try {
            withTimeoutOrNull(TASTE_LOAD_TIMEOUT_MS) { tasteStore.loadHistory(taste) } ?: SwipeHistory()
        } catch (e: Exception) {
            println("Unable to load swipe history for ${taste.account_id}: ${e.message}")
            SwipeHistory()
        }

    private fun saveTaste(memberId: String) {
        val served = servedTaste ?: return
        val swipes = session.swipesWithCategories(memberId)
        inBackground("save taste") { tasteStore.commit(served, swipes) }
    }

    /** Runs [write] on [backgroundScope]; a failed write is logged and otherwise ignored. */
    private fun inBackground(what: String, write: suspend () -> Unit) {
        backgroundScope.launch {
            try {
                write()
            } catch (e: Exception) {
                println("Unable to $what for session ${session.id}: ${e.message}")
            }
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

    private fun sessionLatitude(): Double = sessionOrigin().first

    private fun sessionLongitude(): Double = sessionOrigin().second

    private fun sessionOrigin(): Pair<Double, Double> = sessionOrigin(
        synchronized(session) {
            session.users.values.mapNotNull { user ->
                user.latitude?.let { lat -> user.longitude?.let { lng -> lat to lng } }
            }
        }
    )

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
