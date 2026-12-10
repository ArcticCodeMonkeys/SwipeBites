// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/friends/.

package viewModel

import FriendProfile
import FriendRequestOutcome
import FriendsSnapshot
import MIN_FRIEND_SEARCH_LENGTH
import SessionInvite
import acceptFriendRequest
import deleteSessionInvite
import inviteToSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import loadFriendsSnapshot
import removeFriendship
import searchProfiles
import sendFriendRequest

/** How a search result relates to the signed-in user, which decides the button shown next to it. */
enum class FriendState { None, Friends, RequestSent, RequestReceived }

data class FriendSearchResult(
    val profile: FriendProfile,
    val state: FriendState
)

data class FriendsUiState(
    val snapshot: FriendsSnapshot = FriendsSnapshot(),
    val searchResults: List<FriendSearchResult> = emptyList(),
    /** The last query searched for, so the screen can tell "no matches" from "not searched yet". */
    val searchedQuery: String = "",
    /** People with a request, accept or removal in flight, so their buttons can't be pressed twice. */
    val busyIds: Set<String> = emptySet(),
    val status: String = ""
) {
    /** Friend requests and session invites waiting for an answer, for the badge on the profile. */
    val inboxCount: Int get() = snapshot.incoming.size + snapshot.invites.size
}

/** The Supabase calls [FriendsViewModel] makes, so tests can pass a fake. */
interface FriendsBackend {
    suspend fun loadSnapshot(myId: String): FriendsSnapshot
    suspend fun search(myId: String, query: String): List<FriendProfile>
    suspend fun sendRequest(myId: String, targetId: String): FriendRequestOutcome
    suspend fun accept(myId: String, requesterId: String)
    suspend fun remove(myId: String, otherId: String)
    suspend fun invite(myId: String, sessionId: String, friendIds: List<String>)
    suspend fun deleteInvite(inviteId: Long)
}

object SupabaseFriendsBackend : FriendsBackend {
    override suspend fun loadSnapshot(myId: String) = loadFriendsSnapshot(myId)
    override suspend fun search(myId: String, query: String) = searchProfiles(myId, query)
    override suspend fun sendRequest(myId: String, targetId: String) = sendFriendRequest(myId, targetId)
    override suspend fun accept(myId: String, requesterId: String) = acceptFriendRequest(myId, requesterId)
    override suspend fun remove(myId: String, otherId: String) = removeFriendship(myId, otherId)
    override suspend fun invite(myId: String, sessionId: String, friendIds: List<String>) =
        inviteToSession(myId, sessionId, friendIds)
    override suspend fun deleteInvite(inviteId: Long) = deleteSessionInvite(inviteId)
}

class FriendsViewModel(private val backend: FriendsBackend = SupabaseFriendsBackend) {

    private val _uiState = MutableStateFlow(FriendsUiState())
    val uiState = _uiState.asStateFlow()

    private var myId: String? = null
    // Raw search matches; their states are recomputed whenever the snapshot changes
    private var searchMatches: List<FriendProfile> = emptyList()

    fun signIn(accountId: String) {
        if (myId == accountId) return
        myId = accountId
        searchMatches = emptyList()
        _uiState.value = FriendsUiState()
    }

    fun signOut() {
        myId = null
        searchMatches = emptyList()
        _uiState.value = FriendsUiState()
    }

    fun showStatus(message: String) {
        _uiState.update { it.copy(status = message) }
    }

    fun clearStatus() = showStatus("")

    suspend fun refresh() {
        val id = myId ?: return
        runReporting("Unable to load friends") {
            setSnapshot(backend.loadSnapshot(id))
        }
    }

    /** Searches usernames. A query shorter than [MIN_FRIEND_SEARCH_LENGTH] clears the results. */
    suspend fun search(query: String) {
        val id = myId ?: return
        val trimmed = query.trim()
        if (trimmed.length < MIN_FRIEND_SEARCH_LENGTH) {
            searchMatches = emptyList()
            _uiState.update { it.copy(searchResults = emptyList(), searchedQuery = "") }
            return
        }
        runReporting("Unable to search") {
            searchMatches = backend.search(id, trimmed)
            _uiState.update {
                it.copy(searchResults = resultsFor(it.snapshot), searchedQuery = trimmed)
            }
        }
    }

    suspend fun sendRequest(target: FriendProfile) = whileBusy(target.id) { id ->
        val outcome = backend.sendRequest(id, target.id)
        setSnapshot(backend.loadSnapshot(id))
        _uiState.update {
            it.copy(
                status = when (outcome) {
                    FriendRequestOutcome.Sent -> "Friend request sent to ${target.username}"
                    FriendRequestOutcome.Accepted -> "You and ${target.username} are now friends"
                    FriendRequestOutcome.AlreadyFriends -> "You're already friends with ${target.username}"
                    FriendRequestOutcome.AlreadySent -> "You already sent ${target.username} a request"
                }
            )
        }
    }

    suspend fun accept(requester: FriendProfile) = whileBusy(requester.id) { id ->
        backend.accept(id, requester.id)
        setSnapshot(backend.loadSnapshot(id))
    }

    /** Declines their request, cancels yours, or unfriends them, whichever applies. */
    suspend fun remove(other: FriendProfile) = whileBusy(other.id) { id ->
        backend.remove(id, other.id)
        setSnapshot(backend.loadSnapshot(id))
    }

    /** Returns whether the invites were sent. */
    suspend fun invite(sessionId: String, friends: List<FriendProfile>): Boolean {
        val id = myId ?: return false
        return runReporting("Unable to send invites") {
            backend.invite(id, sessionId, friends.map { it.id })
            true
        } ?: false
    }

    suspend fun dismissInvite(invite: SessionInvite) {
        runReporting("Unable to dismiss the invite") {
            backend.deleteInvite(invite.id)
            _uiState.update {
                it.copy(snapshot = it.snapshot.copy(invites = it.snapshot.invites - invite))
            }
        }
    }

    private fun setSnapshot(snapshot: FriendsSnapshot) {
        _uiState.update { it.copy(snapshot = snapshot, searchResults = resultsFor(snapshot)) }
    }

    private fun resultsFor(snapshot: FriendsSnapshot): List<FriendSearchResult> {
        val friendIds = snapshot.friends.mapTo(mutableSetOf()) { it.id }
        val sentIds = snapshot.outgoing.mapTo(mutableSetOf()) { it.id }
        val receivedIds = snapshot.incoming.mapTo(mutableSetOf()) { it.id }
        return searchMatches.map { profile ->
            FriendSearchResult(
                profile = profile,
                state = when (profile.id) {
                    in friendIds -> FriendState.Friends
                    in sentIds -> FriendState.RequestSent
                    in receivedIds -> FriendState.RequestReceived
                    else -> FriendState.None
                }
            )
        }
    }

    private suspend fun whileBusy(otherId: String, action: suspend (myId: String) -> Unit) {
        val id = myId ?: return
        if (otherId in _uiState.value.busyIds) return
        _uiState.update { it.copy(busyIds = it.busyIds + otherId, status = "") }
        try {
            runReporting("Something went wrong") { action(id) }
        } finally {
            _uiState.update { it.copy(busyIds = it.busyIds - otherId) }
        }
    }

    /** Runs [block], showing its error in the status line instead of throwing. Null if it failed. */
    private suspend fun <T> runReporting(fallback: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        println("$fallback: ${e.message}")
        // Our own require() messages are written for users; Supabase's errors are not
        val message = (e as? IllegalArgumentException)?.message ?: fallback
        _uiState.update { it.copy(status = message) }
        null
    }
}
