import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.websocket.*
import io.ktor.websocket.*

class NetworkClient(
    private val serverUrl: String
) {
    private val client = HttpClient(CIO) {
        install(WebSockets)
    }

    private var session: DefaultClientWebSocketSession? = null

    suspend fun connect(sessionId: String, username: String) {
        val url = "$serverUrl/session/$sessionId"

        println("Connecting to $url")

        session = client.webSocketSession(url)
        send(username)

        println("Connected!")
    }

    suspend fun send(message: String) {
        val currentSession =
            session ?: error("Not connected to a session")

        currentSession.send(message)
    }

    suspend fun receive(): String? {
        val currentSession =
            session ?: error("Not connected to a session")

        while (true) {
            when (val frame = currentSession.incoming.receive()) {
                is Frame.Text -> {
                    return frame.readText()
                }

                else -> {}
            }
        }
    }

    suspend fun disconnect() {
        session?.close()
        session = null
    }
}