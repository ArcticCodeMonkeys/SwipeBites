import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.*

/** The server rejected the sign-in token even after a refresh, so the user has to sign in again. */
class SignInRequiredException : Exception("Please sign in again")

/** Thrown for one rejected token; [withFreshTokenOnRejection] retries it once with a refreshed one. */
private class TokenRejectedException : Exception("Access token rejected")

class NetworkClient(
    private val serverUrl: String,
    /** Returns the current Supabase access token, refreshing the session first when asked. */
    private val accessToken: suspend (refresh: Boolean) -> String?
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
        preferences: List<String> = emptyList()
    ) = withFreshTokenOnRejection { token ->
        val url = "$serverUrl/session/$sessionId"

        println("Connecting to $url")

        session = client.webSocketSession(url)
        sendMessage(
            Message.Join(
                username = username,
                latitude = latitude,
                longitude = longitude,
                accessToken = token,
                preferences = preferences
            )
        )

        when (val response = receiveMessage()) {
            Message.JoinAccepted -> Unit
            Message.AuthRejected -> {
                disconnect()
                throw TokenRejectedException()
            }
            is Message.Error -> error(response.reason)
            else -> error("Unexpected response while joining session: ${response?.let { it::class.simpleName }}")
        }

        println("Connected!")
    }

    suspend fun createSession(): String = withFreshTokenOnRejection { token ->
        val response = client.post("$serverUrlForHttp/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        if (response.status == HttpStatusCode.Unauthorized) throw TokenRejectedException()
        if (response.status.value !in 200..299) {
            error("Session creation failed (${response.status.value}): ${response.bodyAsText()}")
        }
        response.bodyAsText().trim().also { sessionId ->
            check(sessionId.isNotBlank()) { "Server returned an empty session ID" }
        }
    }

    /**
     * Runs [request] with the current token. If the server rejects it (usually because it expired),
     * refreshes the session and tries once more before giving up with [SignInRequiredException].
     */
    private suspend fun <T> withFreshTokenOnRejection(request: suspend (token: String) -> T): T {
        val token = accessToken(false) ?: throw SignInRequiredException()
        return try {
            request(token)
        } catch (_: TokenRejectedException) {
            val refreshed = accessToken(true) ?: throw SignInRequiredException()
            try {
                request(refreshed)
            } catch (_: TokenRejectedException) {
                throw SignInRequiredException()
            }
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
