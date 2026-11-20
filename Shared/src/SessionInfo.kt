data class SessionInfo (
    val id: String,
    val users: List<User>,
    val state: ScreenState
)

enum class ScreenState {
    Lobby,
    SwipeDeck,
    MatchFound,
    Ended
}
