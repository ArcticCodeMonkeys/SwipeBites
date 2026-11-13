import kotlin.test.*

class RecommendationEngineTest {

    // These tests check the filters themselves, so turn relaxation off (see RecommendationPipelineTest)
    private val engine = RecommendationEngine(CandidateGenerator(minCandidates = 0))

    // ── Helper ──────────────────────────────────────────────

    private fun restaurant(
        id: String = "r1",
        name: String = "Test",
        rating: Float = 4.0f,
        priceLevel: String = "$$",
        latitude: Double = 43.4735,
        longitude: Double = -80.5365,
        cuisineTags: List<String> = emptyList(),
        dietaryFlags: List<String> = emptyList(),
        photoUrl: String? = null
    ) = Restaurant(id, name, rating, priceLevel, latitude, longitude, cuisineTags, dietaryFlags, photoUrl)

    // UW campus coordinates (default user location in generateDeck)
    private val uwLat = 43.4735
    private val uwLng = -80.5365

    // ── Dietary hard-filter ─────────────────────────────────

    @Test
    fun `no dietary restrictions keeps all restaurants`() {
        val restaurants = listOf(restaurant(id = "a"), restaurant(id = "b"))
        val result = engine.generateDeck(restaurants, uwLat, uwLng, dietaryRestrictions = emptySet())
        assertEquals(2, result.size)
    }

    @Test
    fun `single dietary restriction filters out non-matching`() {
        val restaurants = listOf(
            restaurant(id = "a", dietaryFlags = listOf("halal")),
            restaurant(id = "b", dietaryFlags = listOf("vegetarian")),
            restaurant(id = "c", dietaryFlags = listOf("halal", "vegetarian"))
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng, dietaryRestrictions = setOf("halal"))
        val ids = result.map { it.id }.toSet()
        assertTrue("a" in ids)
        assertTrue("c" in ids)
        assertFalse("b" in ids)
    }

    @Test
    fun `multiple dietary restrictions require ALL flags present`() {
        val restaurants = listOf(
            restaurant(id = "a", dietaryFlags = listOf("halal")),
            restaurant(id = "b", dietaryFlags = listOf("halal", "vegetarian")),
            restaurant(id = "c", dietaryFlags = listOf("halal", "vegetarian", "gluten-free"))
        )
        val result = engine.generateDeck(
            restaurants, uwLat, uwLng,
            dietaryRestrictions = setOf("halal", "vegetarian")
        )
        val ids = result.map { it.id }.toSet()
        assertFalse("a" in ids)
        assertTrue("b" in ids)
        assertTrue("c" in ids)
    }

    @Test
    fun `impossible dietary combo returns empty`() {
        val restaurants = listOf(
            restaurant(id = "a", dietaryFlags = listOf("halal")),
            restaurant(id = "b", dietaryFlags = listOf("vegetarian"))
        )
        val result = engine.generateDeck(
            restaurants, uwLat, uwLng,
            dietaryRestrictions = setOf("halal", "vegetarian")
        )
        assertTrue(result.isEmpty())
    }

    // ── Price ceiling filter ────────────────────────────────

    @Test
    fun `price ceiling filters out expensive restaurants`() {
        val restaurants = listOf(
            restaurant(id = "cheap", priceLevel = "$"),
            restaurant(id = "moderate", priceLevel = "$$"),
            restaurant(id = "expensive", priceLevel = "$$$"),
            restaurant(id = "very_expensive", priceLevel = "$$$$")
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng, maxPriceLevel = "$$")
        val ids = result.map { it.id }.toSet()
        assertTrue("cheap" in ids)
        assertTrue("moderate" in ids)
        assertFalse("expensive" in ids)
        assertFalse("very_expensive" in ids)
    }

    @Test
    fun `null price ceiling keeps all price levels`() {
        val restaurants = listOf(
            restaurant(id = "cheap", priceLevel = "$"),
            restaurant(id = "very_expensive", priceLevel = "$$$$")
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng, maxPriceLevel = null)
        assertEquals(2, result.size)
    }

    // ── Scoring order ───────────────────────────────────────

    @Test
    fun `higher rating restaurant scores higher when other factors equal`() {
        val restaurants = listOf(
            restaurant(id = "low", rating = 3.0f, priceLevel = "$$"),
            restaurant(id = "high", rating = 5.0f, priceLevel = "$$")
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng)
        assertEquals("high", result.first().id)
    }

    @Test
    fun `closer restaurant scores higher when other factors equal`() {
        // Both same rating and price, but different distances from UW campus
        val restaurants = listOf(
            restaurant(id = "far", rating = 4.0f, priceLevel = "$$", latitude = 44.0, longitude = -80.5),
            restaurant(id = "near", rating = 4.0f, priceLevel = "$$", latitude = 43.474, longitude = -80.537)
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng)
        assertEquals("near", result.first().id)
    }

    @Test
    fun `cheaper restaurant scores higher when other factors equal`() {
        val restaurants = listOf(
            restaurant(id = "expensive", rating = 4.0f, priceLevel = "$$$$", latitude = 43.474, longitude = -80.537),
            restaurant(id = "cheap", rating = 4.0f, priceLevel = "$", latitude = 43.474, longitude = -80.537)
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng)
        assertEquals("cheap", result.first().id)
    }

    // ── Haversine accuracy ──────────────────────────────────

    @Test
    fun `haversine distance is accurate for known coordinates`() {
        // UW campus to Toronto CN Tower (~95 km)
        val torontoLat = 43.6426
        val torontoLng = -79.3871
        val restaurants = listOf(
            restaurant(id = "toronto", latitude = torontoLat, longitude = torontoLng)
        )
        // We can't call haversineKm directly (private), but we can verify the deck
        // still includes the restaurant — it's more of a smoke test that distance
        // calculation doesn't crash or produce NaN
        val result = engine.generateDeck(restaurants, uwLat, uwLng)
        assertEquals(1, result.size)
        assertEquals("toronto", result[0].id)
    }

    // ── Normalization with equal values ─────────────────────

    @Test
    fun `single restaurant returns that restaurant`() {
        val restaurants = listOf(restaurant(id = "only"))
        val result = engine.generateDeck(restaurants, uwLat, uwLng)
        assertEquals(1, result.size)
        assertEquals("only", result[0].id)
    }

    @Test
    fun `all identical restaurants are all returned`() {
        // When all values are equal, normalize returns 0.5 for all — order is stable
        val restaurants = (1..5).map { restaurant(id = "r$it") }
        val result = engine.generateDeck(restaurants, uwLat, uwLng)
        assertEquals(5, result.size)
    }

    // ── Empty input ─────────────────────────────────────────

    @Test
    fun `empty restaurant list returns empty`() {
        val result = engine.generateDeck(emptyList(), uwLat, uwLng)
        assertTrue(result.isEmpty())
    }

    // ── priceLevelToRank coverage (via filtering behavior) ──

    @Test
    fun `PRICE_LEVEL format strings are recognized`() {
        val restaurants = listOf(
            restaurant(id = "free", priceLevel = "PRICE_LEVEL_FREE"),
            restaurant(id = "inexpensive", priceLevel = "PRICE_LEVEL_INEXPENSIVE"),
            restaurant(id = "moderate", priceLevel = "PRICE_LEVEL_MODERATE"),
            restaurant(id = "expensive", priceLevel = "PRICE_LEVEL_EXPENSIVE"),
            restaurant(id = "very_expensive", priceLevel = "PRICE_LEVEL_VERY_EXPENSIVE")
        )
        // maxPriceLevel = "$$" (rank 2) should keep Free(0), Inexpensive(1), Moderate(2)
        val result = engine.generateDeck(restaurants, uwLat, uwLng, maxPriceLevel = "$$")
        val ids = result.map { it.id }.toSet()
        assertTrue("free" in ids)
        assertTrue("inexpensive" in ids)
        assertTrue("moderate" in ids)
        assertFalse("expensive" in ids)
        assertFalse("very_expensive" in ids)
    }

    @Test
    fun `unknown price level defaults to moderate rank`() {
        // Unknown price level defaults to rank 2 (moderate), so maxPriceLevel = "$" (rank 1) should filter it out
        val restaurants = listOf(
            restaurant(id = "unknown", priceLevel = "???"),
            restaurant(id = "cheap", priceLevel = "$")
        )
        val result = engine.generateDeck(restaurants, uwLat, uwLng, maxPriceLevel = "$")
        val ids = result.map { it.id }.toSet()
        assertTrue("cheap" in ids)
        assertFalse("unknown" in ids)
    }
}
