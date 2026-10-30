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
}
