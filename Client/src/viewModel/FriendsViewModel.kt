// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/friends/.

package viewModel

import FriendDetails
import FriendProfile
import FriendRequestOutcome
import FriendsSnapshot
import LocationRow
import MIN_FRIEND_SEARCH_LENGTH
import SessionInvite
import acceptFriendRequest
import deleteSessionInvite
import inviteToSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import loadFriendDetails
import loadFriendsSnapshot
// Aliased: inside SupabaseFriendsBackend the bare name would call its own loadWouldEat
import loadWouldEat as loadWouldEatRows
import model.RestaurantCard
import model.toRestaurantCard
import removeFriendship
import searchProfiles
import sendFriendRequest

/** How a search result relates to the signed-in user, which decides the button shown next to it. */
enum class FriendState { None, Friends, RequestSent, RequestReceived }

data class FriendSearchResult(
    val profile: FriendProfile,
    val state: FriendState
)

/** The friend profile that's open. Their name and avatar show while the rest loads. */
data class FriendProfileView(
    val friend: FriendProfile,
    val details: FriendDetails? = null,
    /** Their Would Eat list, most recently added first. */
    val wouldEat: List<RestaurantCard> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

data class FriendsUiState(
    val snapshot: FriendsSnapshot = FriendsSnapshot(),
    val searchResults: List<FriendSearchResult> = emptyList(),
    /** The last query searched for, so the screen can tell "no matches" from "not searched yet". */
    val searchedQuery: String = "",
    /** People with a request, accept or removal in flight, so their buttons can't be pressed twice. */
    val busyIds: Set<String> = emptySet(),
    val status: String = "",
    val viewing: FriendProfileView? = null
) {
    /** Friend requests and session invites waiting for an answer, for the badge on the profile. */
    val inboxCount: Int get() = snapshot.incoming.size + snapshot.invites.size
}

data class AppNotification(
    val id: Long,
    val title: String,
    val message: String,
    val invite: SessionInvite
)

/** The Supabase calls [FriendsViewModel] makes, so tests can pass a fake. */
interface FriendsBackend {
    suspend fun loadSnapshot(myId: String): FriendsSnapshot
    suspend fun search(myId: String, query: String): List<FriendProfile>
    suspend fun sendRequest(myId: String, targetId: String): FriendRequestOutcome
    suspend fun accept(myId: String, requesterId: String)
    suspend fun remove(myId: String, otherId: String)
    suspend fun invite(myId: String, sessionId: String, friendIds: List<String>)
    suspend fun deleteInvite(inviteId: Long)
    suspend fun loadDetails(friendId: String): FriendDetails?
    suspend fun loadWouldEat(friendId: String): List<LocationRow>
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
    override suspend fun loadDetails(friendId: String) = loadFriendDetails(friendId)
    override suspend fun loadWouldEat(friendId: String) = loadWouldEatRows(friendId)
}

class FriendsViewModel(private val backend: FriendsBackend = SupabaseFriendsBackend) {

    private val _uiState = MutableStateFlow(FriendsUiState())
    val uiState = _uiState.asStateFlow()

    private val _activeBanner = MutableStateFlow<AppNotification?>(null)
    val activeBanner: StateFlow<AppNotification?> = _activeBanner.asStateFlow()

    private var myId: String? = null
    // Raw search matches; their states are recomputed whenever the snapshot changes
    private var searchMatches: List<FriendProfile> = emptyList()
    // Bumped whenever a profile opens or closes, so a slow load can't fill in a different one
    private var viewGeneration = 0

    var notificationsEnabled: Boolean = true

    fun dismissBanner() {
        _activeBanner.value = null
    }

    fun signIn(accountId: String) {
        if (myId == accountId) return
        myId = accountId
        searchMatches = emptyList()
        viewGeneration++
        _uiState.value = FriendsUiState()
    }

    fun signOut() {
        myId = null
        searchMatches = emptyList()
        viewGeneration++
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

    /** Opens [friend]'s profile and loads their details and Would Eat list together. */
    suspend fun openProfile(friend: FriendProfile) {
        if (myId == null) return
        val generation = ++viewGeneration
        _uiState.update { it.copy(viewing = FriendProfileView(friend)) }
        val loaded = try {
            coroutineScope {
                val details = async { backend.loadDetails(friend.id) }
                val wouldEat = async { backend.loadWouldEat(friend.id).map { it.toRestaurantCard() } }
                FriendProfileView(friend, details.await(), wouldEat.await(), isLoading = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("Unable to load ${friend.username}'s profile: ${e.message}")
            FriendProfileView(friend, isLoading = false, error = "Unable to load ${friend.username}'s profile")
        }
        if (generation == viewGeneration) _uiState.update { it.copy(viewing = loaded) }
    }

    fun closeProfile() {
        viewGeneration++
        _uiState.update { it.copy(viewing = null) }
    }

    private fun setSnapshot(snapshot: FriendsSnapshot) {
        val previousInviteIds = _uiState.value.snapshot.invites.mapTo(mutableSetOf()) { it.id }
        val newestInvite = snapshot.invites.firstOrNull { it.id !in previousInviteIds }

        if (newestInvite != null && notificationsEnabled) {
            _activeBanner.value = BannerNotification(
                id = newestInvite.id,
                title = "Session Invite",
                message = "You were invited to join a SwipeBites session. Tap to view.",
                invite = newestInvite
            )
        }
        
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
