class SessionManager {
    private val sessions = mutableMapOf<String, Session>()

    @Synchronized
    fun createSession(): Session {
        var id: String
        do {
            id = generateId()
        } while (sessions.containsKey(id))

        val session = Session(id)
        sessions[session.id] = session

        return session
    }

    fun generateId() : String {
        val allowedChars = ('A'..'Z') + ('0'..'9')
        return (1..8)
            .map { allowedChars.random() }
            .joinToString("")
    }

    @Synchronized
    fun getSession(sessionId: String): Session? {
        return sessions[sessionId]
    }

    @Synchronized
    fun terminateSession(session: Session): Boolean =
        sessions.remove(session.id, session)

    fun addUser(
        session: Session,
        username: String,
        latitude: Double? = null,
        longitude: Double? = null
    ): String {
        synchronized(session) {
            var userId: String
            do {
                userId = generateId()
            } while (session.users.containsKey(userId))

            session.users[userId] = User(userId, username, latitude, longitude)
            if (session.adminUserId == null) {
                session.adminUserId = userId
            }
            return userId
        }
    }

    @Synchronized
    fun removeUser(session: Session, userId: String): Boolean {
        synchronized(session) {
            session.removeUser(userId)
            if (session.users.isEmpty() && sessions[session.id] === session) {
                sessions.remove(session.id)
                return true
            }
            return false
        }
    }

    fun listUsers(session: Session): List<String> {
        synchronized(session) {
            return session.users.values.map { it.name }
        }

        fun adminUsername(session: Session): String? {
            synchronized(session) {
                return session.adminUserId?.let { session.users[it]?.name }
            }
        }
    }
}