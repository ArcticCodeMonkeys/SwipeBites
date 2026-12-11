// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// See the GenAI section of the README.

import kotlin.test.*
import viewModel.SwipeViewModel

class SwipeViewModelTest {

    private fun restaurant(id: String, vararg cuisines: String) = DeckRestaurant(
        id = id,
        name = "Restaurant $id",
        priceLevel = "$$",
        rating = 4.5f,
        distanceKm = "1.2",
        cuisineTags = cuisines.toList()
    )

    private fun SwipeViewModel.ids() = uiState.value.deck.map { it.restaurantId }

    private fun deckOf(vararg ids: String) = SwipeViewModel().apply { loadDeck(ids.map { restaurant(it) }) }

    @Test
    fun `starts loading with an empty deck`() {
        val state = SwipeViewModel().uiState.value
        assertTrue(state.isLoading)
        assertTrue(state.isDeckEmpty)
    }

    @Test
    fun `loadDeck builds cards in the server's order`() {
        val viewModel = deckOf("a", "b", "c")
        assertEquals(listOf("a", "b", "c"), viewModel.ids())
        assertFalse(viewModel.uiState.value.isLoading)
        assertFalse(viewModel.uiState.value.isDeckEmpty)
    }

    @Test
    fun `loadDeck maps the restaurant onto the card`() {
        val viewModel = SwipeViewModel()
        viewModel.loadDeck(
            listOf(
                restaurant("a", "vegan", "thai").copy(
                    dietaryFlags = listOf("halal", "vegan"),
                    photoUrl = "main.jpg",
                    photoUrls = listOf("alt.jpg"),
                    menuPhotoUrls = listOf("menu.jpg"),
                    menuItems = listOf("Pad Thai ($15.99)"),
                    reason = "Because everyone likes Thai"
                )
            )
        )
        val card = viewModel.uiState.value.deck.single()
        assertEquals("1.2 km away", card.distanceString)
        assertEquals(listOf("vegan", "thai"), card.displayTags)
        // Cuisine tags like "vegan" count as dietary flags, without duplicates
        assertEquals(listOf("halal", "vegan", "thai"), card.dietaryFlags)
        assertEquals(listOf("main.jpg", "alt.jpg"), card.photoCandidates)
        assertEquals(listOf("menu.jpg", "alt.jpg"), card.featuredMenuPhotos)
        assertEquals(MenuItem("Pad Thai", price = "$15.99"), card.menuItems.single())
        assertEquals("Because everyone likes Thai", card.reason)
    }

    @Test
    fun `an empty delivery means an empty deck`() {
        val viewModel = deckOf()
        assertTrue(viewModel.uiState.value.isDeckEmpty)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `swiping removes the top card`() {
        val viewModel = deckOf("a", "b")
        viewModel.onSwipe("a", isLiked = true)
        assertEquals(listOf("b"), viewModel.ids())
        assertFalse(viewModel.uiState.value.isDeckEmpty)
    }

    @Test
    fun `swiping the last card empties the deck`() {
        val viewModel = deckOf("a")
        viewModel.onSwipe("a", isLiked = false)
        assertTrue(viewModel.uiState.value.isDeckEmpty)
    }

    @Test
    fun `reorder keeps the top card in place`() {
        val viewModel = deckOf("a", "b", "c", "d")
        viewModel.reorderDeck(listOf("d", "a", "c", "b"))
        assertEquals(listOf("a", "d", "c", "b"), viewModel.ids())
    }

    @Test
    fun `reorder keeps cards the server didn't list at the end`() {
        val viewModel = deckOf("a", "b", "c", "d")
        viewModel.reorderDeck(listOf("d"))
        assertEquals(listOf("a", "d", "b", "c"), viewModel.ids())
    }

    @Test
    fun `reorder ignores unknown and repeated IDs`() {
        val viewModel = deckOf("a", "b", "c")
        viewModel.reorderDeck(listOf("c", "zzz", "c", "b"))
        assertEquals(listOf("a", "c", "b"), viewModel.ids())
    }

    @Test
    fun `reorder leaves a deck of one card alone`() {
        val viewModel = deckOf("a")
        viewModel.reorderDeck(listOf("x", "a"))
        assertEquals(listOf("a"), viewModel.ids())
    }
}
