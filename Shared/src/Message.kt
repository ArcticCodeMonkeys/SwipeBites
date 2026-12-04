import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import model.FilterCriteria

private val messageJson = Json { ignoreUnknownKeys = true }

/**
 * Typed WebSocket protocol for client <-> server communication.
 *
 * Each subtype maps to a specific protocol event. Messages are serialized
 * as JSON over the WebSocket text frames.
 */
@Serializable
sealed interface Message {

    // ── Client → Server ─────────────────────────────────────

    /** First message a client sends after connecting. */
    @Serializable
    @SerialName("join")
    data class Join(
        val username: String,
        val latitude: Double? = null,
        val longitude: Double? = null,
        /** Supabase access token. The server verifies it and takes the account ID from it. */
        val accessToken: String? = null,
        /** Profile cuisine/dietary picks, used to personalize the session deck. */
        val preferences: List<String> = emptyList()
    ) : Message

    /** The server accepted the join request. */
    @Serializable
    @SerialName("join_accepted")
    data object JoinAccepted : Message

    /**
     * The server refused the join's access token (usually because it expired). The client should
     * refresh its session and join again, and send the user to sign in if that fails too.
     */
    @Serializable
    @SerialName("auth_rejected")
    data object AuthRejected : Message

    /** Updates this user's hard filters for the shared session deck. */
    @Serializable
    @SerialName("update_filters")
    data class UpdateFilters(
        val filters: FilterCriteria
    ) : Message

    /** Client swiped on a restaurant. */
    @Serializable
    @SerialName("swipe")
    data class Swipe(
        val restaurantId: String,
        val liked: Boolean
    ) : Message

    /** The session admin starts the swiping session. */
    @Serializable
    @SerialName("start_session")
    data object StartSession : Message

    /** The session admin accepts or rejects the current group match. */
    @Serializable
    @SerialName("match_decision")
    data class MatchDecision(
        val accepted: Boolean
    ) : Message

    // ── Server → Client ─────────────────────────────────────

    /** Current lobby membership and administrator. */
    @Serializable
    @SerialName("lobby_update")
    data class LobbyUpdate(
        val usernames: List<String>,
        val adminUsername: String
    ) : Message

    /** The lobby has transitioned to the swiping phase. */
    @Serializable
    @SerialName("session_started")
    data object SessionStarted : Message

    /** Delivers the ranked restaurant deck after joining. */
    @Serializable
    @SerialName("deck")
    data class DeckDelivery(
        val restaurants: List<DeckRestaurant>
    ) : Message

    /**
     * New order for the receiver's remaining cards, sent after swipes as the deck adapts to the
     * group. Clients reorder the cards they already have; IDs they don't have are ignored.
     */
    @Serializable
    @SerialName("deck_reordered")
    data class DeckReordered(
        val restaurantIds: List<String>
    ) : Message

    /** All users in the session agreed on a restaurant. */
    @Serializable
    @SerialName("match")
    data class MatchFound(
        val restaurantId: String,
        val restaurantName: String,
        val photoUrl: String? = null,
        val restaurant: DeckRestaurant? = null
    ) : Message

    /** The admin accepted the match and the session is over. */
    @Serializable
    @SerialName("session_ended")
    data object SessionEnded : Message

    /** Another app instance signed in with the same account. */
    @Serializable
    @SerialName("account_session_replaced")
    data object AccountSessionReplaced : Message

    /** The admin rejected the match and everyone should continue swiping. */
    @Serializable
    @SerialName("session_continued")
    data object SessionContinued : Message

    /** Server-side error. */
    @Serializable
    @SerialName("error")
    data class Error(
        val reason: String
    ) : Message

    companion object {
        fun encode(message: Message): String =
            messageJson.encodeToString(message)

        fun decode(text: String): Message =
            messageJson.decodeFromString(text)
    }
}

/** Restaurant data as sent over the wire in a DeckDelivery. */
@Serializable
data class DeckRestaurant(
    val id: String,
    val name: String,
    val priceLevel: String,
    val rating: Float,
    val distanceKm: String,
    val cuisineTags: List<String>,
    val dietaryFlags: List<String> = emptyList(),
    val photoUrl: String? = null,
    val photoUrls: List<String> = emptyList(),
    val menuItems: List<String> = emptyList(),
    val menuUrl: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null,
    /** Why the engine picked this restaurant, e.g. "Because everyone likes Japanese". */
    val reason: String? = null,
    /** Opening hours right now, e.g. "Open until 10 PM" or "Closed now, opens 11 AM". */
    val hoursNote: String? = null
)
