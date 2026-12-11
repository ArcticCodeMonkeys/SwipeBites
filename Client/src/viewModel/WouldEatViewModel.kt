// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter,
// including addFromSwipe, whileBusy and runReporting. See the GenAI section of the README.

package viewModel

import LocationRow
import MIN_RESTAURANT_SEARCH_LENGTH
import addToWouldEat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import loadWouldEat
import model.RestaurantCard
import model.toRestaurantCard
import removeFromWouldEat
import searchRestaurants

data class WouldEatUiState(
    /** The user's list, most recently added first. */
    val saved: List<RestaurantCard> = emptyList(),
    val searchResults: List<RestaurantCard> = emptyList(),
    /** The last query searched for, so the screen can tell "no matches" from "not searched yet". */
    val searchedQuery: String = "",
    /** Restaurants with an add or remove in flight, so their buttons can't be pressed twice. */
    val busyIds: Set<String> = emptySet(),
    val status: String = ""
) {
    val savedIds: Set<String> get() = saved.mapTo(mutableSetOf()) { it.restaurantId }
}

/** The Supabase calls [WouldEatViewModel] makes, so tests can pass a fake. */
interface WouldEatBackend {
    suspend fun load(myId: String): List<LocationRow>
    suspend fun search(query: String): List<LocationRow>
    suspend fun add(myId: String, locationIds: Collection<String>)
    suspend fun remove(myId: String, locationIds: Collection<String>)
}

object SupabaseWouldEatBackend : WouldEatBackend {
    override suspend fun load(myId: String) = loadWouldEat(myId)
    override suspend fun search(query: String) = searchRestaurants(query)
    override suspend fun add(myId: String, locationIds: Collection<String>) = addToWouldEat(myId, locationIds)
    override suspend fun remove(myId: String, locationIds: Collection<String>) = removeFromWouldEat(myId, locationIds)
}

/** The signed-in user's Would Eat list, and searching restaurants to add to it. */
class WouldEatViewModel(private val backend: WouldEatBackend = SupabaseWouldEatBackend) {

    private val _uiState = MutableStateFlow(WouldEatUiState())
    val uiState = _uiState.asStateFlow()

    private var myId: String? = null

    fun signIn(accountId: String) {
        if (myId == accountId) return
        myId = accountId
        _uiState.value = WouldEatUiState()
    }

    fun signOut() {
        myId = null
        _uiState.value = WouldEatUiState()
    }

    fun clearStatus() {
        _uiState.update { it.copy(status = "") }
    }

    suspend fun refresh() {
        val id = myId ?: return
        runReporting("Unable to load your Would Eat list") {
            val saved = backend.load(id).map { it.toRestaurantCard() }
            _uiState.update { it.copy(saved = saved) }
        }
    }

    /** Searches restaurant names. A query shorter than [MIN_RESTAURANT_SEARCH_LENGTH] clears the results. */
    suspend fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < MIN_RESTAURANT_SEARCH_LENGTH) {
            _uiState.update { it.copy(searchResults = emptyList(), searchedQuery = "") }
            return
        }
        runReporting("Unable to search restaurants") {
            val results = backend.search(trimmed).map { it.toRestaurantCard() }
            _uiState.update { it.copy(searchResults = results, searchedQuery = trimmed) }
        }
    }

    suspend fun add(card: RestaurantCard) = whileBusy(card.restaurantId) { id ->
        backend.add(id, listOf(card.restaurantId))
        _uiState.update { state ->
            if (card.restaurantId in state.savedIds) state else state.copy(saved = listOf(card) + state.saved)
        }
    }

    suspend fun remove(card: RestaurantCard) = whileBusy(card.restaurantId) { id ->
        backend.remove(id, listOf(card.restaurantId))
        _uiState.update { state ->
            state.copy(saved = state.saved.filterNot { it.restaurantId == card.restaurantId })
        }
    }

    /**
     * A right swipe adds the restaurant to the list. Left swipes never remove anything; only the
     * user does, from the editor or a restaurant's card. A failure is logged, not shown, since
     * the user is busy swiping.
     */
    suspend fun addFromSwipe(card: RestaurantCard) {
        val id = myId ?: return
        if (card.restaurantId in _uiState.value.savedIds) return
        try {
            backend.add(id, listOf(card.restaurantId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("Unable to add ${card.name} to the Would Eat list: ${e.message}")
            return
        }
        // Out of a session, the card has no distance or reason to show
        val saved = card.copy(distanceString = "", reason = null)
        _uiState.update { state ->
            if (card.restaurantId in state.savedIds) state else state.copy(saved = listOf(saved) + state.saved)
        }
    }

    private suspend fun whileBusy(restaurantId: String, action: suspend (myId: String) -> Unit) {
        val id = myId ?: return
        if (restaurantId in _uiState.value.busyIds) return
        _uiState.update { it.copy(busyIds = it.busyIds + restaurantId, status = "") }
        try {
            runReporting("Something went wrong. Please try again.") { action(id) }
        } finally {
            _uiState.update { it.copy(busyIds = it.busyIds - restaurantId) }
        }
    }

    /** Runs [block], showing [fallback] in the status line instead of throwing. Null if it failed. */
    private suspend fun <T> runReporting(fallback: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        println("$fallback: ${e.message}")
        _uiState.update { it.copy(status = fallback) }
        null
    }
}
