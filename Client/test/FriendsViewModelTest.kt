// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/friends/.

import kotlin.test.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import viewModel.FriendState
import viewModel.FriendsBackend
import viewModel.FriendsViewModel

/**
 * Keeps friendships in memory, updating them the way the database would. [failWith] makes the
 * next call throw, and [gate] holds `sendRequest` until completed.
 */
private class FakeFriendsBackend : FriendsBackend {
    var snapshot = FriendsSnapshot()
    val people = mutableListOf<FriendProfile>()
    val calls = mutableListOf<String>()
    var failWith: Exception? = null
    var gate: CompletableDeferred<Unit>? = null
    var outcome = FriendRequestOutcome.Sent

    private fun record(call: String) {
        calls += call
        failWith?.let { failWith = null; throw it }
    }

    private fun person(id: String) = people.first { it.id == id }

    override suspend fun loadSnapshot(myId: String): FriendsSnapshot {
        record("load")
        return snapshot
    }

    override suspend fun search(myId: String, query: String): List<FriendProfile> {
        record("search $query")
        return people.filter { it.username.contains(query, ignoreCase = true) }
    }

    override suspend fun sendRequest(myId: String, targetId: String): FriendRequestOutcome {
        record("send $targetId")
        gate?.await()
        if (outcome == FriendRequestOutcome.Sent) snapshot = snapshot.copy(outgoing = snapshot.outgoing + person(targetId))
        return outcome
    }

    override suspend fun accept(myId: String, requesterId: String) {
        record("accept $requesterId")
        val requester = person(requesterId)
        snapshot = snapshot.copy(incoming = snapshot.incoming - requester, friends = snapshot.friends + requester)
    }

    override suspend fun remove(myId: String, otherId: String) {
        record("remove $otherId")
        val other = person(otherId)
        snapshot = snapshot.copy(
            friends = snapshot.friends - other,
            incoming = snapshot.incoming - other,
            outgoing = snapshot.outgoing - other
        )
    }

    override suspend fun invite(myId: String, sessionId: String, friendIds: List<String>) {
        record("invite $sessionId ${friendIds.joinToString()}")
    }

    override suspend fun deleteInvite(inviteId: Long) {
        record("delete invite $inviteId")
    }

    val details = mutableMapOf<String, FriendDetails>()
    val wouldEat = mutableMapOf<String, List<LocationRow>>()
    /** Holds `loadDetails` for that friend until completed. */
    val detailGates = mutableMapOf<String, CompletableDeferred<Unit>>()

    override suspend fun loadDetails(friendId: String): FriendDetails? {
        record("details $friendId")
        detailGates[friendId]?.await()
        return details[friendId]
    }

    override suspend fun loadWouldEat(friendId: String): List<LocationRow> {
        record("would eat $friendId")
        return wouldEat[friendId].orEmpty()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsViewModelTest {

    private val alice = FriendProfile("alice", "alice_uw")
    private val bob = FriendProfile("bob", "bob_uw")
    private val carol = FriendProfile("carol", "carol_uw")
    private val dave = FriendProfile("dave", "dave_uw")

    private val backend = FakeFriendsBackend().apply { people += listOf(alice, bob, carol, dave) }
    private val viewModel = FriendsViewModel(backend).apply { signIn("me") }

    private fun state() = viewModel.uiState.value
    private fun searchStates() = state().searchResults.associate { it.profile.id to it.state }

    @Test
    fun `a short search clears results without calling the backend`() = runTest {
        viewModel.search("ali")
        viewModel.search(" al ")
        assertEquals(listOf("search ali"), backend.calls)
        assertEquals(emptyList(), state().searchResults)
        assertEquals("", state().searchedQuery)
    }

    @Test
    fun `search results show how each person relates to you`() = runTest {
        backend.snapshot = FriendsSnapshot(friends = listOf(alice), outgoing = listOf(bob), incoming = listOf(carol))
        viewModel.refresh()
        viewModel.search("_uw")
        assertEquals(
            mapOf(
                "alice" to FriendState.Friends,
                "bob" to FriendState.RequestSent,
                "carol" to FriendState.RequestReceived,
                "dave" to FriendState.None
            ),
            searchStates()
        )
    }

    @Test
    fun `search states follow the friends list as it changes`() = runTest {
        backend.snapshot = FriendsSnapshot(incoming = listOf(carol))
        viewModel.refresh()
        viewModel.search("carol")
        assertEquals(FriendState.RequestReceived, searchStates()["carol"])

        viewModel.accept(carol)
        assertEquals(FriendState.Friends, searchStates()["carol"])

        viewModel.remove(carol)
        assertEquals(FriendState.None, searchStates()["carol"])
    }

    @Test
    fun `sending a request updates the result and says so`() = runTest {
        viewModel.search("dave")
        viewModel.sendRequest(dave)
        assertEquals(FriendState.RequestSent, searchStates()["dave"])
        assertEquals("Friend request sent to dave_uw", state().status)
    }

    @Test
    fun `each request outcome has its own message`() = runTest {
        backend.outcome = FriendRequestOutcome.AlreadyFriends
        viewModel.sendRequest(bob)
        assertEquals("You're already friends with bob_uw", state().status)

        backend.outcome = FriendRequestOutcome.Accepted
        viewModel.sendRequest(bob)
        assertEquals("You and bob_uw are now friends", state().status)
    }

    @Test
    fun `a second press while a request is in flight is ignored`() = runTest {
        backend.gate = CompletableDeferred()
        launch { viewModel.sendRequest(dave) }
        runCurrent()
        assertEquals(setOf("dave"), state().busyIds)

        viewModel.sendRequest(dave)
        assertEquals(1, backend.calls.count { it == "send dave" })

        backend.gate!!.complete(Unit)
        runCurrent()
        assertEquals(emptySet(), state().busyIds)
    }

    @Test
    fun `our own validation messages are shown as they are`() = runTest {
        backend.failWith = IllegalArgumentException("You can't add yourself")
        viewModel.sendRequest(dave)
        assertEquals("You can't add yourself", state().status)
        assertEquals(emptySet(), state().busyIds)
    }

    @Test
    fun `other errors show a general message`() = runTest {
        backend.failWith = RuntimeException("PGRST301: JWT expired")
        viewModel.sendRequest(dave)
        assertEquals("Something went wrong", state().status)
    }

    @Test
    fun `invite reports whether it was sent`() = runTest {
        assertTrue(viewModel.invite("session-1", listOf(alice, bob)))
        assertContains(backend.calls, "invite session-1 alice, bob")

        backend.failWith = RuntimeException("network down")
        assertFalse(viewModel.invite("session-1", listOf(alice)))
        assertEquals("Unable to send invites", state().status)
    }

    @Test
    fun `nothing is sent before sign-in`() = runTest {
        val signedOut = FriendsViewModel(backend)
        assertFalse(signedOut.invite("session-1", listOf(alice)))
        signedOut.sendRequest(dave)
        signedOut.search("dave")
        assertEquals(emptyList(), backend.calls)
    }

    @Test
    fun `dismissing an invite removes it from the inbox`() = runTest {
        val invite = SessionInvite(7, "session-1", alice)
        backend.snapshot = FriendsSnapshot(incoming = listOf(carol), invites = listOf(invite))
        viewModel.refresh()
        assertEquals(2, state().inboxCount)

        viewModel.dismissInvite(invite)
        assertEquals(1, state().inboxCount)
        assertContains(backend.calls, "delete invite 7")
    }

    @Test
    fun `signing out clears everything`() = runTest {
        backend.snapshot = FriendsSnapshot(friends = listOf(alice))
        viewModel.refresh()
        viewModel.search("alice")
        viewModel.signOut()
        assertEquals(FriendsSnapshot(), state().snapshot)
        assertEquals(emptyList(), state().searchResults)
    }

    @Test
    fun `opening a profile loads their details and Would Eat list`() = runTest {
        backend.details["alice"] = FriendDetails("Waterloo", listOf("Thai"), listOf("Vegan"))
        backend.wouldEat["alice"] = listOf(LocationRow("loc-1", "Lancaster Smokehouse"))
        viewModel.openProfile(alice)

        val view = assertNotNull(state().viewing)
        assertEquals(alice, view.friend)
        assertFalse(view.isLoading)
        assertEquals("Waterloo", view.details?.location)
        assertEquals(listOf("Lancaster Smokehouse"), view.wouldEat.map { it.name })
        assertNull(view.error)
    }

    @Test
    fun `a failed load shows an error instead of an empty profile`() = runTest {
        backend.failWith = IllegalStateException("network down")
        viewModel.openProfile(alice)
        val view = assertNotNull(state().viewing)
        assertFalse(view.isLoading)
        assertNotNull(view.error)
    }

    @Test
    fun `a slow profile can't replace the one opened after it`() = runTest {
        backend.detailGates["alice"] = CompletableDeferred()
        backend.details["alice"] = FriendDetails("Waterloo")
        backend.details["bob"] = FriendDetails("Kitchener")
        launch { viewModel.openProfile(alice) }
        runCurrent()
        assertEquals(true, state().viewing?.isLoading)

        viewModel.openProfile(bob)
        backend.detailGates["alice"]!!.complete(Unit)
        runCurrent()
        assertEquals(bob, state().viewing?.friend)
        assertEquals("Kitchener", state().viewing?.details?.location)
    }

    @Test
    fun `closing a profile while it loads keeps it closed`() = runTest {
        backend.detailGates["alice"] = CompletableDeferred()
        launch { viewModel.openProfile(alice) }
        runCurrent()
        viewModel.closeProfile()
        backend.detailGates["alice"]!!.complete(Unit)
        runCurrent()
        assertNull(state().viewing)
    }
}
