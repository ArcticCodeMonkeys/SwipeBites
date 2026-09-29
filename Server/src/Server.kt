import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.websocket.*

fun Application.module() {
    install(WebSockets)

    val sessionManager = SessionManager()
    val testSession = sessionManager.createSession()

    println("Test session created: ${testSession.id}")


    routing {
        webSocket("/session/{id}") {
            val sessionId =
                call.parameters["id"]
                    ?: return@webSocket

            val session =
                sessionManager.getSession(sessionId)
                    ?: return@webSocket

            session.connections.add(this)
            var userId: String? = null
            var username: String? = null

            try {
                for (frame in incoming) {
                    when (frame) {
                        is Frame.Text -> {
                            val message = frame.readText()
                            if (userId == null) {
                                val joinedUsername = message.trim()
                                if (joinedUsername.isEmpty()) {
                                    send("Username is required to join the session")
                                    return@webSocket
                                }

                                username = joinedUsername
                                userId = sessionManager.addUser(session, joinedUsername)
                                println(
                                    "User $userId ($joinedUsername) joined session $sessionId. " +
                                        "Users: ${sessionManager.listUsers(session)}"
                                )
                            } else {
                                println("Received from $userId in session $sessionId: $message")
                            }
                        } else -> {}
                    }
                }
            } finally {
                userId?.let {
                    sessionManager.removeUser(session, it)
                    println("User $userId ($joinedUsername) disconnected from session $sessionId. " +
                            "Users: ${sessionManager.listUsers(session)}"
                    )
                }
                session.connections.remove(this)
            }
        }
    }
}

fun main() {
    embeddedServer(
        Netty,
        port = 8080,
        module = Application::module
    ).start(wait = true)
}