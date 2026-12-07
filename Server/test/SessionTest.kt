import kotlin.test.*

class SessionTest {

    private fun sessionWithUsers(vararg usernames: String): Pair<Session, List<String>> {
        val session = Session("test-session")
        val userIds = usernames.map { name ->
            val id = "user-$name"
            session.users[id] = User(id, name)
            id
        }
        return session to userIds
    }

    // ── recordSwipe match detection ─────────────────────────

    @Test
    fun `two users both liking triggers match`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, bob) = userIds

        session.recordSwipe(alice, "r1", true)
        val isMatch = session.recordSwipe(bob, "r1", true)

        assertTrue(isMatch)
    }

    @Test
    fun `partial likes do not trigger match`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, bob) = userIds

        session.recordSwipe(alice, "r1", true)
        val isMatch = session.recordSwipe(bob, "r1", false)

        assertFalse(isMatch)
    }

    @Test
    fun `one user liking without other user swiping is not a match`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, _) = userIds

        val isMatch = session.recordSwipe(alice, "r1", true)
        assertFalse(isMatch)
    }

    // ── Duplicate match prevention ──────────────────────────

    @Test
    fun `second swipe on already-matched restaurant returns false`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, bob) = userIds

        session.recordSwipe(alice, "r1", true)
        assertTrue(session.recordSwipe(bob, "r1", true)) // first match

        // Another swipe on the same restaurant shouldn't report a new match
        assertFalse(session.recordSwipe(alice, "r1", true))
    }

    // ── removeUser clears swipe data ────────────────────────

    @Test
    fun `removeUser clears that user's swipe data`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, bob) = userIds

        session.recordSwipe(alice, "r1", true)
        session.recordSwipe(bob, "r1", false)

        session.removeUser(bob)

        // Now only alice is in the session and she liked r1 — but it was already
        // swiped, so we need a new restaurant to verify behavior.
        // With only alice in the session, her like alone should be a match
        assertTrue(session.recordSwipe(alice, "r2", true))
    }

    @Test
    fun `removeUser removes from users map`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (_, bob) = userIds

        session.removeUser(bob)
        assertNull(session.users[bob])
        assertEquals(1, session.users.size)
    }

    // ── Empty users ─────────────────────────────────────────

    @Test
    fun `swipe with no users in session returns false`() {
        val session = Session("empty")
        val isMatch = session.recordSwipe("ghost", "r1", true)
        assertFalse(isMatch)
    }

    @Test
    fun `remaining deck excludes each user's swiped restaurants`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, bob) = userIds
        session.deck = listOf(
            Restaurant("r1", "One", 4.0f, "$", 43.0, -80.0, emptyList(), emptyList()),
            Restaurant("r2", "Two", 4.0f, "$", 43.0, -80.0, emptyList(), emptyList()),
            Restaurant("r3", "Three", 4.0f, "$", 43.0, -80.0, emptyList(), emptyList())
        )

        session.recordSwipe(alice, "r1", true)
        session.recordSwipe(alice, "r2", false)
        session.recordSwipe(bob, "r1", true)

        assertEquals(listOf("r3"), session.remainingDeck(alice).map { it.id })
        assertEquals(listOf("r2", "r3"), session.remainingDeck(bob).map { it.id })
    }

    @Test
    fun `rejecting a match preserves viewed progress`() {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        val (alice, bob) = userIds
        session.deck = listOf(
            Restaurant("r1", "One", 4.0f, "$", 43.0, -80.0, emptyList(), emptyList()),
            Restaurant("r2", "Two", 4.0f, "$", 43.0, -80.0, emptyList(), emptyList())
        )

        session.recordSwipe(alice, "r1", true)
        assertTrue(session.recordSwipe(bob, "r1", true))
        session.rejectMatch("r1")

        assertEquals(listOf("r2"), session.remainingDeck(alice).map { it.id })
        assertEquals(listOf("r2"), session.remainingDeck(bob).map { it.id })
    }

    // ── Leaving and rejoining after the start ───────────────

    private fun startedSession(vararg accounts: String): Pair<Session, List<String>> {
        val session = Session("test-session")
        val ids = accounts.map { account ->
            val id = "user-$account"
            session.users[id] = User(id, account, accountId = account)
            id
        }
        session.replaceDeck(listOf("r1", "r2").map { ScoredRestaurant(Restaurant(it, it, 4f, "$", 0.0, 0.0, emptyList()), 0.0, emptySet(), 1.0, emptyMap()) })
        session.state = ScreenState.SwipeDeck
        session.started = true
        return session to ids
    }

    @Test
    fun `a member removed in the lobby is gone for good`() {
        val (session, ids) = sessionWithUsers("alice", "bob")
        session.users[ids[1]] = User(ids[1], "bob", accountId = "bob")
        session.removeUser(ids[1])
        assertNull(session.restoreMember("bob"))
    }

    @Test
    fun `a member who leaves after the start is restored with their swipes`() {
        val (session, ids) = startedSession("alice", "bob")
        val (_, bob) = ids
        session.recordSwipe(bob, "r1", true)

        session.removeUser(bob)
        assertFalse(bob in session.users)
        assertEquals(null, session.swipes["r1"]?.get(bob))

        assertEquals(bob, session.restoreMember("bob"))
        assertEquals(true, session.swipes["r1"]?.get(bob))
        assertNull(session.restoreMember("bob"))
    }

    @Test
    fun `leaving completes a match the others all liked`() {
        val (session, ids) = startedSession("alice", "bob", "carol")
        val (alice, bob, carol) = ids
        session.recordSwipe(alice, "r2", true)
        session.recordSwipe(bob, "r2", true)
        assertNull(session.claimMatchAmongMembers())

        session.removeUser(carol)
        assertEquals("r2", session.claimMatchAmongMembers())
        assertEquals(ScreenState.MatchFound, session.state)
        assertNull(session.claimMatchAmongMembers())
    }

    @Test
    fun `a rejected match is not claimed again`() {
        val (session, ids) = startedSession("alice", "bob")
        val (alice, bob) = ids
        session.recordSwipe(alice, "r1", true)
        assertTrue(session.recordSwipe(bob, "r1", true))
        session.rejectMatch("r1")

        assertNull(session.claimMatchAmongMembers())
    }

    // ── Exhausted search ────────────────────────────────────

    private fun place(id: String) = Restaurant(id, "Place $id", 4f, "$$", 43.47, -80.54, listOf("cafe"))

    private fun swipingSession(vararg ids: String): Pair<Session, List<String>> {
        val (session, userIds) = sessionWithUsers("alice", "bob")
        session.deck = ids.map(::place)
        session.started = true
        session.state = ScreenState.SwipeDeck
        return session to userIds
    }

    @Test
    fun `the search runs out only once every member has swiped every card`() {
        val (session, userIds) = swipingSession("r1", "r2")
        val (alice, bob) = userIds

        session.recordSwipe(alice, "r1", false)
        session.recordSwipe(alice, "r2", false)
        session.recordSwipe(bob, "r1", false)
        assertFalse(session.isExhausted())

        session.recordSwipe(bob, "r2", false)
        assertTrue(session.isExhausted())
    }

    @Test
    fun `the best match is the card with the most likes, then the highest ranked`() {
        val (session, userIds) = swipingSession("r1", "r2", "r3")
        val (alice, bob) = userIds
        session.recordSwipe(alice, "r1", false); session.recordSwipe(bob, "r1", false)
        session.recordSwipe(alice, "r2", false); session.recordSwipe(bob, "r2", true)
        session.recordSwipe(alice, "r3", true); session.recordSwipe(bob, "r3", false)

        // r2 and r3 each have one like; r2 is higher in the deck
        assertEquals("r2", session.claimBestMatch())
        assertTrue(session.lastMatchPicked)
        assertEquals(ScreenState.MatchFound, session.state)

        session.rejectMatch("r2")
        session.state = ScreenState.SwipeDeck
        assertEquals("r3", session.claimBestMatch())

        session.rejectMatch("r3")
        session.state = ScreenState.SwipeDeck
        assertEquals("r1", session.claimBestMatch())

        session.rejectMatch("r1")
        session.state = ScreenState.SwipeDeck
        assertNull(session.bestRemainingMatch())
        assertNull(session.claimBestMatch())
    }

    @Test
    fun `the engine can't pick while someone still has cards to swipe`() {
        val (session, userIds) = swipingSession("r1", "r2")
        session.recordSwipe(userIds[0], "r1", true)
        assertNull(session.claimBestMatch())
        assertEquals(ScreenState.SwipeDeck, session.state)
    }

    @Test
    fun `the group is told the search ran out once, and again after a turned-down pick`() {
        val (session, userIds) = swipingSession("r1")
        userIds.forEach { session.recordSwipe(it, "r1", false) }

        assertTrue(session.claimExhaustionNotice())
        assertFalse(session.claimExhaustionNotice())
        assertTrue(session.claimExhaustionNotice(again = true))

        session.claimBestMatch()
        session.rejectMatch("r1")
        session.state = ScreenState.SwipeDeck
        assertTrue(session.claimExhaustionNotice())
    }

    @Test
    fun `group filters set by the admin replace the members' own`() {
        val (session, userIds) = sessionWithUsers("alice")
        session.userFilters[userIds[0]] = model.FilterCriteria(maxDistanceKm = 2f)
        assertEquals(2f, session.combinedFilters().maxDistanceKm)

        session.groupFilters = model.FilterCriteria(maxDistanceKm = 10f)
        assertEquals(10f, session.combinedFilters().maxDistanceKm)
    }
}
