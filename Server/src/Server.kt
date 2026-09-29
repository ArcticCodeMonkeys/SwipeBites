import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.websocket.*

fun Application.module() {
    install(WebSockets)

    val sessionManager = SessionManager()
    // TODO: Remove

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

            try {
                for (frame in incoming) {
                    when (frame) {
                        is Frame.Text -> {
                            val message = frame.readText()
                            println("Recieved from session $sessionId: $message")
                        } else -> {}
                    }
                }
            } finally {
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