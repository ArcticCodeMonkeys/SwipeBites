// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// See the GenAI section of the README.

import kotlin.test.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import model.toRestaurantCard
import viewModel.WouldEatBackend
import viewModel.WouldEatViewModel

/** Records calls; [failWith] makes the next call throw, and [gate] holds `add` until completed. */
private class FakeWouldEatBackend : WouldEatBackend {
    val saved = mutableListOf<LocationRow>()
    val catalog = mutableListOf<LocationRow>()
    val calls = mutableListOf<String>()
    var failWith: Exception? = null
    var gate: CompletableDeferred<Unit>? = null

    private fun record(call: String) {
        calls += call
        failWith?.let { failWith = null; throw it }
    }

    override suspend fun load(myId: String): List<LocationRow> {
        record("load $myId")
        return saved.toList()
    }

    override suspend fun search(query: String): List<LocationRow> {
        record("search $query")
        return catalog.filter { it.name.contains(query, ignoreCase = true) }
    }

    override suspend fun add(myId: String, locationIds: Collection<String>) {
        record("add ${locationIds.joinToString()}")
        gate?.await()
    }

    override suspend fun remove(myId: String, locationIds: Collection<String>) {
        record("remove ${locationIds.joinToString()}")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WouldEatViewModelTest {

    private val backend = FakeWouldEatBackend()
    private val viewModel = WouldEatViewModel(backend).apply { signIn("me") }

    private fun row(id: String, name: String = "Restaurant $id") = LocationRow(id = id, name = name)
    private fun card(id: String) = row(id).toRestaurantCard()
    private fun savedIds() = viewModel.uiState.value.saved.map { it.restaurantId }

    @Test
    fun `refresh loads the saved list`() = runTest {
        backend.saved += listOf(row("a"), row("b"))
        viewModel.refresh()
        assertEquals(listOf("a", "b"), savedIds())
    }

    @Test
    fun `nothing is loaded before sign-in`() = runTest {
        val signedOut = WouldEatViewModel(backend)
        signedOut.refresh()
        signedOut.add(card("a"))
        assertEquals(emptyList(), backend.calls)
    }

    @Test
    fun `signing in as someone else clears the previous list`() = runTest {
        backend.saved += row("a")
        viewModel.refresh()
        viewModel.signIn("someone else")
        assertEquals(emptyList(), savedIds())
    }

    @Test
    fun `a short search clears results without calling the backend`() = runTest {
        backend.catalog += row("a", "Kinton Ramen")
        viewModel.search("Kinton")
        viewModel.search(" K ")
        assertEquals(listOf("search Kinton"), backend.calls)
        assertEquals(emptyList(), viewModel.uiState.value.searchResults)
        assertEquals("", viewModel.uiState.value.searchedQuery)
    }

    @Test
    fun `search trims the query and remembers it`() = runTest {
        backend.catalog += listOf(row("a", "Kinton Ramen"), row("b", "Lazeez"))
        viewModel.search("  ramen ")
        assertEquals(listOf("a"), viewModel.uiState.value.searchResults.map { it.restaurantId })
        assertEquals("ramen", viewModel.uiState.value.searchedQuery)
    }

    @Test
    fun `add puts the restaurant first only once`() = runTest {
        backend.saved += row("a")
        viewModel.refresh()
        viewModel.add(card("b"))
        viewModel.add(card("b"))
        assertEquals(listOf("b", "a"), savedIds())
    }

    @Test
    fun `remove takes the restaurant off the list`() = runTest {
        backend.saved += listOf(row("a"), row("b"))
        viewModel.refresh()
        viewModel.remove(card("a"))
        assertEquals(listOf("b"), savedIds())
        assertContains(backend.calls, "remove a")
    }

    @Test
    fun `a second press while an add is in flight is ignored`() = runTest {
        backend.gate = CompletableDeferred()
        launch { viewModel.add(card("a")) }
        runCurrent()
        assertEquals(setOf("a"), viewModel.uiState.value.busyIds)

        viewModel.add(card("a"))
        assertEquals(1, backend.calls.count { it == "add a" })

        backend.gate!!.complete(Unit)
        runCurrent()
        assertEquals(emptySet(), viewModel.uiState.value.busyIds)
        assertEquals(listOf("a"), savedIds())
    }

    @Test
    fun `a failed add shows a status and frees the button`() = runTest {
        backend.failWith = RuntimeException("network down")
        viewModel.add(card("a"))
        assertEquals(emptyList(), savedIds())
        assertEquals(emptySet(), viewModel.uiState.value.busyIds)
        assertEquals("Something went wrong. Please try again.", viewModel.uiState.value.status)
    }

    @Test
    fun `a right swipe adds the restaurant without its session details`() = runTest {
        val swiped = card("a").copy(distanceString = "1.2 km away", reason = "Because you like Thai")
        viewModel.addFromSwipe(swiped)
        val saved = viewModel.uiState.value.saved.single()
        assertEquals("", saved.distanceString)
        assertNull(saved.reason)
    }

    @Test
    fun `a right swipe on a saved restaurant doesn't call the backend`() = runTest {
        backend.saved += row("a")
        viewModel.refresh()
        viewModel.addFromSwipe(card("a"))
        assertFalse(backend.calls.any { it.startsWith("add") })
    }

    @Test
    fun `a failed swipe add stays quiet`() = runTest {
        backend.failWith = RuntimeException("network down")
        viewModel.addFromSwipe(card("a"))
        assertEquals(emptyList(), savedIds())
        assertEquals("", viewModel.uiState.value.status)
    }
}
