class SessionManager {
    private val sessions = mutableMapOf<String, Session>()

    fun createSession(): Session {
        // TODO: Make sure this cant be a duplicate id
        val id = generateId()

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

    fun getSession(sessionId: String): Session? {
        return sessions[sessionId]
    }
}