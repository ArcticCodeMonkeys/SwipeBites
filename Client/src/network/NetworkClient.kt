import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.websocket.*
import io.ktor.http.parameters

open class SessionJoinException(message: String) : Exception(message)

class SessionStartedException(
    message: String = "Session already started"
) : SessionJoinException(message)

class NetworkClient(
    private val serverUrl: String
) {
    private val client = HttpClient(CIO) {
        install(WebSockets)
    }

    private var session: DefaultClientWebSocketSession? = null

    suspend fun connect(
        sessionId: String,
        username: String,
        latitude: Double? = null,
        longitude: Double? = null,
        accountId: String? = null,
        preferences: List<String> = emptyList()
    ) {
        val url = "$serverUrl/session/$sessionId"

        println("Connecting to $url")

        session = client.webSocketSession(url)
        sendMessage(
            Message.Join(
                username = username,
                latitude = latitude,
                longitude = longitude,
                accountId = accountId,
                preferences = preferences
            )
        )

        when (val response = receiveMessage()) {
            Message.JoinAccepted -> Unit
            is Message.Error -> {
                val reason = response.reason
                if (reason.contains("session already started", ignoreCase = true)) {
                    throw SessionStartedException(reason)
                }
                throw SessionJoinException(reason)
            }
            else -> error("Unexpected response while joining session: ${response?.let { it::class.simpleName }}")
        }

        println("Connected!")
    }

    suspend fun createSession(accountId: String? = null): String =
        client.post("$serverUrlForHttp/session") {
            accountId?.takeIf { it.isNotBlank() }?.let { id ->
                url { parameters.append("accountId", id) }
            }
        }.let { response ->
            if (response.status.value !in 200..299) {
                error("Session creation failed (${response.status.value}): ${response.bodyAsText()}")
            }
            response.bodyAsText().trim().also { sessionId ->
                check(sessionId.isNotBlank()) { "Server returned an empty session ID" }
            }
        }

    private val serverUrlForHttp: String
        get() = when {
            serverUrl.startsWith("wss://") -> "https://${serverUrl.removePrefix("wss://")}"
            serverUrl.startsWith("ws://") -> "http://${serverUrl.removePrefix("ws://")}"
            else -> serverUrl
        }

    suspend fun sendMessage(message: Message) {
        val currentSession =
            session ?: error("Not connected to a session")

        println("Client sending ${message::class.simpleName}")
        currentSession.send(Message.encode(message))
    }

    suspend fun receiveMessage(): Message? {
        val currentSession =
            session ?: error("Not connected to a session")

        while (true) {
            when (val frame = currentSession.incoming.receive()) {
                is Frame.Text -> {
                    return try {
                        Message.decode(frame.readText()).also {
                            println("Client received ${it::class.simpleName}")
                        }
                    } catch (e: Exception) {
                        error("Failed to decode server message: ${e.message}")
                    }
                }
                is Frame.Close -> {
                    error("Server closed the connection: ${frame.readReason()}")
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
