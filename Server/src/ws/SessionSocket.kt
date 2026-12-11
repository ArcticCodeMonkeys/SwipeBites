// AI-generated sections: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6),
// and reviewed by Savit and Carter: token verification on join, saving swipes and match decisions,
// loading and committing taste, history rules, exploration and the recommendation pipeline calls.
// The rest was written by the team. See the GenAI section of the README.

import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import model.FilterCriteria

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

    /**
     * The member this connection speaks for. Null before joining, and after another connection for
     * the same account has taken the member over.
     */
    private fun memberId(): String? = synchronized(session) { session.userConnections[connection] }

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

        // A returning member keeps the taste and history they joined with; only newcomers load theirs
        val returning = synchronized(session) {
            session.memberIdFor(verifiedAccountId) != null || session.hasDeparted(verifiedAccountId)
        }
        if (!returning && session.closedToNewMembers) {
            rejectAlreadyStarted(message.username)
            return
        }
        val servedTaste = if (returning && session.closedToNewMembers) null else loadTaste(verifiedAccountId)
        val swipeHistory = servedTaste?.let { loadHistory(it) } ?: SwipeHistory()

        username = message.username
        accountId = verifiedAccountId

        val join = synchronized(session) {
            when {
                session.ended -> JoinResult.Ended
                else -> {
                    val takenOver = session.memberIdFor(verifiedAccountId)?.also { existing ->
                        // Another connection still speaks for this account; this one takes over
                        session.userConnections.entries.removeIf { it.value == existing }
                    }
                    val restored = if (takenOver == null) session.restoreMember(verifiedAccountId) else null
                    val memberId = takenOver
                        ?: restored
                        ?: if (session.closedToNewMembers) {
                            null
                        } else {
                            sessionManager.addUser(
                                session = session,
                                username = message.username,
                                latitude = message.latitude,
                                longitude = message.longitude,
                                preferences = message.preferences,
                                accountId = verifiedAccountId
                            ).also { newId ->
                                servedTaste?.let {
                                    session.tasteHistories[newId] = it.vector
                                    session.servedTastes[newId] = it
                                }
                                session.swipeHistories[newId] = swipeHistory
                            }
                        }
                    if (memberId == null) {
                        JoinResult.AlreadyStarted
                    } else {
                        session.userConnections[connection] = memberId
                        JoinResult.Joined(memberId, rejoined = takenOver != null || restored != null)
                    }
                }
            }
        }
        val joined = when (join) {
            JoinResult.Ended -> {
                println("User (${message.username}) could not join ended session ${session.id}")
                connection.sendMessage(Message.Error("This session has ended"))
                connection.close()
                return
            }
            JoinResult.AlreadyStarted -> {
                rejectAlreadyStarted(message.username)
                return
            }
            is JoinResult.Joined -> join
        }
        userId = joined.memberId
        connection.sendMessage(Message.JoinAccepted)
        // Only now close this account's other connection. Its onDisconnect runs concurrently: had it
        // run before the takeover above, it would have removed the member (ending a session they were
        // alone in), and before JoinAccepted, its lobby broadcast would have reached us first.
        sessionManager.replaceActiveAccountConnection(verifiedAccountId, connection)?.let { previous ->
            try {
                previous.sendMessage(Message.AccountSessionReplaced)
                previous.close(
                    CloseReason(
                        CloseReason.Codes.NORMAL,
                        "Signed in from another app instance"
                    )
                )
            } catch (e: Exception) {
                println("Unable to close previous connection for account $verifiedAccountId: ${e.message}")
            }
        }
        println(
            "User ${joined.memberId} (${message.username}) ${if (joined.rejoined) "rejoined" else "joined"} " +
                "session ${session.id}. Users: ${sessionManager.listUsers(session)}"
        )

        broadcastLobby()
        catchUp(joined.memberId)
    }

    private sealed interface JoinResult {
        data object Ended : JoinResult
        data object AlreadyStarted : JoinResult
        data class Joined(val memberId: String, val rejoined: Boolean) : JoinResult
    }

    private suspend fun rejectAlreadyStarted(name: String) {
        println("User ($name) could not join session ${session.id}: it has already started")
        // The client recognises this text (SessionStartedException)
        connection.sendMessage(Message.Error("Session already started"))
        connection.close()
    }

    /** Puts a (re)joining member where the group is: their remaining deck, and any pending match. */
    private suspend fun catchUp(memberId: String) {
        val pendingMatch = synchronized(session) {
            if (!session.started || session.deck.isEmpty()) return
            session.lastMatchedRestaurantId.takeIf { session.state == ScreenState.MatchFound }
        }
        connection.sendMessage(Message.SessionStarted)
        connection.sendMessage(deckFor(memberId))
        if (pendingMatch != null) {
            connection.sendMessage(matchMessage(pendingMatch))
        } else {
            exhaustedMessage()?.let { connection.sendMessage(it) }
        }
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
        val uid = memberId() ?: return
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
            recommendationEngine.recommend(restaurants, deckRequest(session.combinedFilters()))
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

    private fun deckRequest(filters: FilterCriteria): DeckRequest {
        val dietaryRestrictions = buildSet {
            if (filters.vegetarian) add("vegetarian")
            if (filters.vegan) add("vegan")
            if (filters.halal) add("halal")
            if (filters.glutenFree) add("gluten-free")
        }
        return DeckRequest(
            originLat = sessionLatitude(),
            originLng = sessionLongitude(),
            dietaryRestrictions = dietaryRestrictions,
            maxPriceLevel = filters.maxPriceLevel,
            maxDistanceKm = filters.maxDistanceKm.toDouble(),
            minimumRating = filters.minimumRating,
            members = currentMembers(),
            at = LocalDateTime.now(SERVICE_AREA_ZONE),
            similarity = similarity()
        )
    }

    suspend fun onUpdateFilters(message: Message.UpdateFilters) {
        val uid = memberId() ?: return
        if (session.started) {
            connection.sendMessage(Message.Error("Filters cannot be changed after the session starts"))
            return
        }
        synchronized(session) {
            session.userFilters[uid] = message.filters
        }
    }

    suspend fun onSwipe(message: Message.Swipe) {
        val uid = memberId() ?: return // must join first
        val deckPosition = session.swipeCountFor(uid)
        val isMatch = session.recordSwipe(uid, message.restaurantId, message.liked)
        println("Swipe recorded: user=$uid restaurant=${message.restaurantId} liked=${message.liked}")
        saveSwipe(message.restaurantId, message.liked, deckPosition)

        if (isMatch) {
            synchronized(session) {
                session.lastMatchedRestaurantId = message.restaurantId
                session.state = ScreenState.MatchFound
            }
            broadcast(matchMessage(message.restaurantId))
        } else {
            session.reorderDeck(recommendationEngine::adaptToSwipes)
            sendReorderToEveryone()
            broadcastIfExhausted()
        }
    }

    suspend fun onMatchDecision(message: Message.MatchDecision) {
        val uid = memberId() ?: return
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
            // Someone may have left while the match was up, completing another one
            val nextMatch = session.claimMatchAmongMembers()
            if (nextMatch != null) broadcast(matchMessage(nextMatch)) else broadcastIfExhausted()
        }
    }

    /**
     * The admin widens a search that ran out: [Message.ExpandSearch.filters] become the group's
     * filters, and restaurants the group hasn't seen (no location of any chain already in the deck)
     * are added to it. If there are none, the admin is told and the search stays exhausted.
     */
    suspend fun onExpandSearch(message: Message.ExpandSearch) {
        val uid = memberId() ?: return
        val allowed = synchronized(session) {
            when {
                uid != session.adminUserId -> {
                    println("Server error: non-admin attempted to expand the search in ${session.id}")
                    false
                }
                !session.started || session.ended || session.state != ScreenState.SwipeDeck -> false
                session.expandingSearch -> false
                else -> {
                    session.expandingSearch = true
                    session.groupFilters = message.filters
                    true
                }
            }
        }
        if (!allowed) return

        val added = try {
            val seenChains = synchronized(session) { session.deck.map { it.chainKey }.toSet() }
            val unseen = restaurantRepository.loadRestaurants().filter { it.chainKey !in seenChains }
            if (unseen.isEmpty()) emptyList() else recommendationEngine.recommend(unseen, deckRequest(message.filters))
        } catch (e: Exception) {
            println("Server error expanding the search for ${session.id}: ${e.message}")
            null
        } finally {
            synchronized(session) { session.expandingSearch = false }
        }

        if (added.isNullOrEmpty()) {
            if (added != null) println("Session ${session.id}: no new restaurants for the expanded search")
            // Told again even after an error, so the admin isn't left waiting on the expansion
            broadcastIfExhausted(noNewRestaurants = added != null, again = true)
            return
        }
        session.extendDeck(added)
        session.reorderDeck(recommendationEngine::adaptToSwipes)
        println("Session ${session.id}: search expanded by ${added.size} restaurants")
        logDeck(added)
        sendDeckToEveryone(Message.SessionContinued)
    }

    /** The admin has the engine offer the group's best remaining card as the match. */
    suspend fun onPickBestMatch() {
        val uid = memberId() ?: return
        if (uid != session.adminUserId) {
            println("Server error: non-admin attempted to pick a match in ${session.id}")
            return
        }
        val restaurantId = session.claimBestMatch() ?: return
        println("Session ${session.id}: engine picked $restaurantId after the deck ran out")
        broadcast(matchMessage(restaurantId))
    }

    /**
     * Tells everyone the search has run out, with the filters the admin can adjust: once when it
     * runs out, and [again] after an expansion that didn't add anything.
     */
    private suspend fun broadcastIfExhausted(noNewRestaurants: Boolean = false, again: Boolean = false) {
        val message = synchronized(session) {
            if (session.claimExhaustionNotice(again)) exhaustedMessage(noNewRestaurants) else null
        }
        message?.let { broadcast(it) }
    }

    private fun exhaustedMessage(noNewRestaurants: Boolean = false): Message.DeckExhausted? =
        synchronized(session) {
            if (!session.isExhausted()) return null
            Message.DeckExhausted(
                filters = session.combinedFilters(),
                noNewRestaurants = noNewRestaurants,
                canPickBest = session.bestRemainingMatch() != null
            )
        }

    private fun matchMessage(restaurantId: String): Message.MatchFound {
        val restaurant = session.deck.firstOrNull { it.id == restaurantId }
        return Message.MatchFound(
            restaurantId = restaurantId,
            restaurantName = restaurant?.name ?: restaurantId,
            photoUrl = restaurant?.photoUrl,
            restaurant = restaurant?.let {
                buildDeckDelivery(listOf(it), sessionLatitude(), sessionLongitude())
                    .restaurants
                    .firstOrNull()
            },
            pickedByEngine = synchronized(session) {
                session.lastMatchPicked && session.lastMatchedRestaurantId == restaurantId
            }
        )
    }

    fun onUnexpected(message: Message) {
        println("Unexpected server-bound message ${message::class.simpleName} from $userId in session ${session.id}")
    }

    suspend fun onDisconnect() {
        accountId?.let { sessionManager.removeActiveAccountConnection(it, connection) }
        // Null when this connection never joined, or another connection took its member over
        val leavingMember = synchronized(session) {
            session.connections.remove(connection)
            session.userConnections.remove(connection)
        }
        if (leavingMember != null) {
            saveTaste(leavingMember) // before removeUser, which takes this member's swipes out
            val terminated = sessionManager.removeUser(session, leavingMember)
            println(
                "User $leavingMember ($username) disconnected from session ${session.id}. " +
                    "Users: ${sessionManager.listUsers(session)}"
            )
            if (terminated) {
                println("Session ${session.id} terminated because its last user disconnected")
            } else {
                // The others may all have liked a card this member was holding up
                val restaurantId = session.claimMatchAmongMembers()
                if (restaurantId != null) {
                    println("Session ${session.id} matched on $restaurantId after $leavingMember left")
                    broadcast(matchMessage(restaurantId))
                } else {
                    // ...or this member was the last one still swiping
                    broadcastIfExhausted()
                }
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

    /**
     * Saves the taste served at the member's first join plus all their swipes in this session. A
     * member who leaves and rejoins is saved again from the same starting taste, so the later save
     * replaces the earlier one instead of counting the first swipes twice.
     */
    private fun saveTaste(memberId: String) {
        val served = synchronized(session) { session.servedTastes[memberId] } ?: return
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
        val now = LocalDateTime.now(SERVICE_AREA_ZONE)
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
                menuPhotoUrls = r.menuPhotoUrls,
                menuItems = r.menuItems,
                menuUrl = r.menuUrl,
                latitude = r.latitude,
                longitude = r.longitude,
                address = r.address,
                reason = reasons[r.id],
                hoursNote = r.hours?.noteAt(now, CandidateGenerator.CLOSING_SOON_MINUTES)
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
