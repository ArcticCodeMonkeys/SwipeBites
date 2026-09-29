import io.ktor.server.websocket.*

class Session(
    val id: String
) {
    val users = mutableMapOf<String, User>()
    val connections = mutableSetOf<DefaultWebSocketServerSession>()
}