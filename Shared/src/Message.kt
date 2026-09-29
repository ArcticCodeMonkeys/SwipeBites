sealed interface Message {
    data class JoinSession (
        val userId: String,
        val userName: String,
    ) : Message

    data class LeaveSession (
        val userId: String
    ) : Message

    data class Send (
        val userId: String,
        val content: String
    ) : Message
}