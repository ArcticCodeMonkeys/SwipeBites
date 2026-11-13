import kotlin.test.*

class SessionManagerTest {

    private val manager = SessionManager()

    // ── createSession ───────────────────────────────────────

    @Test
    fun `createSession returns unique IDs`() {
        val ids = (1..20).map { manager.createSession().id }.toSet()
        assertEquals(20, ids.size, "All 20 session IDs should be unique")
    }

    @Test
    fun `session ID format is 8 uppercase alphanumeric characters`() {
        val session = manager.createSession()
        assertTrue(session.id.matches(Regex("[A-Z0-9]{8}")))
    }

    // ── getSession ──────────────────────────────────────────

    @Test
    fun `getSession returns session for valid ID`() {
        val session = manager.createSession()
        val retrieved = manager.getSession(session.id)
        assertNotNull(retrieved)
        assertEquals(session.id, retrieved.id)
    }

    @Test
    fun `getSession returns null for invalid ID`() {
        assertNull(manager.getSession("NONEXIST"))
    }

    // ── addUser ─────────────────────────────────────────────

    @Test
    fun `addUser assigns unique user IDs`() {
        val session = manager.createSession()
        val id1 = manager.addUser(session, "alice")
        val id2 = manager.addUser(session, "bob")
        assertNotEquals(id1, id2)
    }

    @Test
    fun `first user becomes admin`() {
        val session = manager.createSession()
        val firstUserId = manager.addUser(session, "alice")
        assertEquals(firstUserId, session.adminUserId)
    }

    @Test
    fun `second user does not change admin`() {
        val session = manager.createSession()
        val firstUserId = manager.addUser(session, "alice")
        manager.addUser(session, "bob")
        assertEquals(firstUserId, session.adminUserId)
    }

    // ── removeUser + listUsers consistency ──────────────────

    @Test
    fun `removeUser then listUsers no longer includes that user`() {
        val session = manager.createSession()
        manager.addUser(session, "alice")
        val bobId = manager.addUser(session, "bob")

        manager.removeUser(session, bobId)
        val usernames = manager.listUsers(session)
        assertTrue("alice" in usernames)
        assertFalse("bob" in usernames)
    }

    @Test
    fun `removing the last user terminates the session`() {
        val session = manager.createSession()
        val userId = manager.addUser(session, "alice")

        assertTrue(manager.removeUser(session, userId))
        assertNull(manager.getSession(session.id))
    }

    @Test
    fun `removing a user does not terminate a session with remaining users`() {
        val session = manager.createSession()
        val aliceId = manager.addUser(session, "alice")
        manager.addUser(session, "bob")

        assertFalse(manager.removeUser(session, aliceId))
        assertSame(session, manager.getSession(session.id))
    }

    @Test
    fun `removing the admin transfers admin to a remaining user`() {
        val session = manager.createSession()
        val aliceId = manager.addUser(session, "alice")
        val bobId = manager.addUser(session, "bob")

        manager.removeUser(session, aliceId)

        assertEquals(bobId, session.adminUserId)
        assertSame(session, manager.getSession(session.id))
    }

    @Test
    fun `listUsers returns all added users`() {
        val session = manager.createSession()
        manager.addUser(session, "alice")
        manager.addUser(session, "bob")
        manager.addUser(session, "charlie")
        val usernames = manager.listUsers(session)
        assertEquals(3, usernames.size)
        assertTrue(usernames.containsAll(listOf("alice", "bob", "charlie")))
    }
}
