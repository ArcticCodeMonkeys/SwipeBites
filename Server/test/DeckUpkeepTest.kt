// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** Exploration slots, rescoring for late joiners, and the catalog cache. */
class DeckUpkeepTest {

    private val uwLat = 43.4735
    private val uwLng = -80.5365

    private fun scored(id: String, score: Double, vararg categories: CuisineCategory) = ScoredRestaurant(
        Restaurant(id, id, 4.0f, "$$", uwLat, uwLng, emptyList()), 0.5, categories.toSet(), score, emptyMap()
    )

    // ── Exploration ─────────────────────────────────────────

    @Test
    fun `every eighth card is a cuisine the deck hasn't shown yet`() {
        // Seven cafés first, then more cafés, with one Japanese place far down
        val deck = (1..12).map { scored("cafe$it", 1.0 - it * 0.01, CuisineCategory.CAFE) } +
            scored("sushi", 0.1, CuisineCategory.JAPANESE)

        val explored = Exploration(every = 8).apply(deck)

        assertEquals("sushi", explored[7].restaurant.id)
        assertTrue(explored[7].explore)
        assertEquals(1, explored.count { it.explore })
        assertEquals(deck.map { it.restaurant.id }.toSet(), explored.map { it.restaurant.id }.toSet())
    }

    @Test
    fun `nothing moves when every later cuisine has already been shown`() {
        val deck = (1..10).map { scored("cafe$it", 1.0 - it * 0.01, CuisineCategory.CAFE) }

        val explored = Exploration(every = 8).apply(deck)

        assertEquals(deck.map { it.restaurant.id }, explored.map { it.restaurant.id })
        assertTrue(explored.none { it.explore })
    }

    @Test
    fun `restaurants missing the group's dietary restrictions are never explored`() {
        val deck = (1..8).map { scored("cafe$it", 1.0 - it * 0.01, CuisineCategory.CAFE) } +
            scored("not-vegan", -0.5, CuisineCategory.JAPANESE)

        assertTrue(Exploration(every = 8).apply(deck).none { it.explore })
    }

    @Test
    fun `re-applying moves the tag rather than adding more`() {
        val deck = (1..12).map { scored("cafe$it", 1.0 - it * 0.01, CuisineCategory.CAFE) } +
            scored("sushi", 0.1, CuisineCategory.JAPANESE)
        val exploration = Exploration(every = 8)

        val twice = exploration.apply(exploration.apply(deck))

        assertEquals(1, twice.count { it.explore })
    }

    // ── Late joiners ────────────────────────────────────────

    @Test
    fun `rescoring for a late joiner keeps the deck's restaurants and counts the new member`() {
        val engine = RecommendationEngine()
        val restaurants = listOf(
            Restaurant("pizza", "Pizza", 4.6f, "$$", uwLat, uwLng, listOf("Pizza")),
            Restaurant("sushi", "Sushi", 4.0f, "$$", uwLat, uwLng, listOf("Sushi"))
        )
        val request = DeckRequest(uwLat, uwLng)
        val deck = engine.recommend(restaurants, request)
        assertEquals("pizza", deck.first().restaurant.id)

        val sushiFan = MemberProfile.fromPreferences("late", listOf("Sushi"))
        val rescored = engine.rescore(deck, request.copy(members = listOf(sushiFan)))

        assertEquals("sushi", rescored.first().restaurant.id)
        assertEquals(deck.map { it.restaurant.id }.toSet(), rescored.map { it.restaurant.id }.toSet())
    }

    // ── Catalog cache ───────────────────────────────────────

    @Test
    fun `the catalog is loaded once until it expires or locations are inserted`() = runBlocking {
        var loads = 0
        var now = 0L
        val source = object : RestaurantRepository {
            override suspend fun loadRestaurants(): List<Restaurant> { loads++; return emptyList() }
            override suspend fun loadLocations() = emptyList<Location>()
            override suspend fun insertLocations(items: List<Location>) {}
        }
        val cache = CachedRestaurantRepository(source, ttlMs = 1_000, clock = { now })

        cache.loadRestaurants()
        cache.loadRestaurants()
        assertEquals(1, loads)

        now = 1_000
        cache.loadRestaurants()
        assertEquals(2, loads, "expired")

        cache.insertLocations(emptyList())
        cache.loadRestaurants()
        assertEquals(3, loads, "cleared by an insert")
    }
}
