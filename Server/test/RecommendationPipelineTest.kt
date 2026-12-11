// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlin.test.*

class RecommendationPipelineTest {

    private val engine = RecommendationEngine()

    // UW campus
    private val uwLat = 43.4735
    private val uwLng = -80.5365

    private fun restaurant(
        id: String,
        rating: Float = 4.0f,
        priceLevel: String = "$$",
        latitude: Double = 43.474,
        longitude: Double = -80.537,
        cuisineTags: List<String> = emptyList(),
        dietaryFlags: List<String> = emptyList()
    ) = Restaurant(id, id, rating, priceLevel, latitude, longitude, cuisineTags, dietaryFlags)

    /** ~0.1 km per step north of campus, so restaurant n is about n/10 km away. */
    private fun nearby(n: Int, vararg tags: String) =
        restaurant(id = "r$n", latitude = uwLat + n * 0.0009, longitude = uwLng, cuisineTags = tags.toList())

    private fun request(
        members: List<MemberProfile> = emptyList(),
        maxDistanceKm: Double = Double.POSITIVE_INFINITY,
        minimumRating: Float = 0f,
        dietaryRestrictions: Set<String> = emptySet(),
        maxPriceLevel: String? = null
    ) = DeckRequest(uwLat, uwLng, dietaryRestrictions, maxPriceLevel, maxDistanceKm, minimumRating, members)

    // ── Taxonomy ────────────────────────────────────────────

    @Test
    fun `restaurant tags and profile picks map onto shared categories`() {
        assertEquals(setOf(CuisineCategory.JAPANESE), CuisineTaxonomy.categoriesFor(listOf("Ramen", "Sushi")))
        assertEquals(setOf(CuisineCategory.CAFE), CuisineTaxonomy.categoriesFor(listOf("Cafes", "Budget")))
        assertEquals(setOf(CuisineCategory.KOREAN), CuisineTaxonomy.categoriesFor(listOf("Korean BBQ")))
        assertEquals(setOf("gluten-free", "halal"), CuisineTaxonomy.dietaryFlagsFor(listOf("Gluten Free", "Halal", "Sushi")))
    }

    @Test
    fun `profile screen tag options map onto categories`() {
        assertEquals(
            setOf(CuisineCategory.MEXICAN, CuisineCategory.MIDDLE_EASTERN, CuisineCategory.BAR_PUB),
            CuisineTaxonomy.categoriesFor(listOf("Burrito", "Lebanese", "Gastropub", "Nail Salon"))
        )
    }

    // ── Session origin ──────────────────────────────────────

    @Test
    fun `session origin ignores members outside Kitchener-Waterloo`() {
        val waterloo = 43.4643 to -80.5204
        val toronto = 43.6532 to -79.3832
        val vancouver = 49.2827 to -123.1207

        assertEquals(waterloo, sessionOrigin(listOf(waterloo, toronto)))
        assertEquals(SERVICE_AREA_LAT to SERVICE_AREA_LNG, sessionOrigin(listOf(toronto, vancouver)))
        assertEquals(SERVICE_AREA_LAT to SERVICE_AREA_LNG, sessionOrigin(emptyList()))
    }

    // ── Candidate generation ────────────────────────────────

    @Test
    fun `distance is widened when too few restaurants are in range`() {
        val generator = CandidateGenerator(minCandidates = 3)
        val restaurants = listOf(nearby(5), nearby(15), nearby(22), nearby(200))

        val result = generator.generate(restaurants, request(maxDistanceKm = 1.0))

        // 1 km has only r5; 1.5 km adds r15; 2.5 km adds r22, which reaches 3
        assertEquals(listOf("r5", "r15", "r22"), result.candidates.map { it.restaurant.id })
        assertNotNull(result.relaxation)
    }

    @Test
    fun `no relaxation when enough restaurants match`() {
        val generator = CandidateGenerator(minCandidates = 2)
        val result = generator.generate(listOf(nearby(1), nearby(2), nearby(300)), request(maxDistanceKm = 1.0))

        assertEquals(listOf("r1", "r2"), result.candidates.map { it.restaurant.id })
        assertNull(result.relaxation)
    }

    /** Restaurant [km] north of campus. */
    private fun at(id: String, km: Double, rating: Float = 4.0f, priceLevel: String = "$$", vararg flags: String) =
        restaurant(id, rating, priceLevel, latitude = uwLat + km / 111.0, longitude = uwLng, dietaryFlags = flags.toList())

    private fun ids(result: CandidateGenerator.Result) = result.candidates.map { it.restaurant.id }.toSet()

    @Test
    fun `only the nearest location of a chain is kept`() {
        val restaurants = listOf(
            Restaurant("tims-far", "Tim Hortons", 4.0f, "$", uwLat + 2.0 / 111.0, uwLng, listOf("Coffee")),
            Restaurant("tims-near", "Tim Hortons", 4.0f, "$", uwLat + 0.3 / 111.0, uwLng, listOf("Coffee")),
            Restaurant("bakery-a", "City Cafe Bakery - Ottawa St.", 4.5f, "$", uwLat + 1.0 / 111.0, uwLng, listOf("Bakery")),
            Restaurant("bakery-b", "City Cafe Bakery - King St.", 4.5f, "$", uwLat + 0.5 / 111.0, uwLng, listOf("Bakery")),
            at("other", 1.0)
        )

        val result = CandidateGenerator(minCandidates = 3).generate(restaurants, request())

        assertEquals(setOf("tims-near", "bakery-b", "other"), ids(result))
    }

    @Test
    fun `passing on one location of a chain leaves out its other locations`() {
        val restaurants = listOf(
            Restaurant("subway-1", "Subway", 4.0f, "$", uwLat + 0.3 / 111.0, uwLng, emptyList()),
            Restaurant("subway-2", "Subway", 4.0f, "$", uwLat + 0.6 / 111.0, uwLng, emptyList()),
            at("a", 1.0), at("b", 1.0)
        )
        val member = MemberProfile(
            userId = "u1",
            swipeHistory = SwipeHistory(repeatedlyRejected = setOf("subway-2"))
        )

        val result = CandidateGenerator(minCandidates = 2).generate(restaurants, request(members = listOf(member)))

        assertEquals(setOf("a", "b"), ids(result))
    }

    @Test
    fun `picks the cheapest relaxation rather than relaxing distance first`() {
        val generator = CandidateGenerator(minCandidates = 3)
        val restaurants = listOf(
            at("a", 0.5, 4.6f), at("b", 0.5, 4.2f), at("c", 0.5, 4.1f),
            at("d", 2.0, 4.8f), at("e", 2.0, 4.9f)
        )

        val result = generator.generate(restaurants, request(maxDistanceKm = 1.0, minimumRating = 4.5f))

        // Lowering the floor by 0.5★ (cost 1) beats widening to 2.5 km (cost 3)
        assertEquals(setOf("a", "b", "c"), ids(result))
        assertEquals("lowered rating floor to 4.0★", result.relaxation)
    }

    @Test
    fun `combines two small relaxations instead of one big one`() {
        val generator = CandidateGenerator(minCandidates = 3)
        val restaurants = listOf(at("a", 0.5, 4.6f), at("b", 1.3, 4.6f), at("c", 0.5, 4.2f), at("d", 5.0, 3.0f))

        val result = generator.generate(restaurants, request(maxDistanceKm = 1.0, minimumRating = 4.5f))

        assertEquals(setOf("a", "b", "c"), ids(result))
        assertEquals("widened distance to 1.5 km, lowered rating floor to 4.0★", result.relaxation)
    }

    @Test
    fun `price is relaxed only when cheaper options can't reach the target`() {
        val generator = CandidateGenerator(minCandidates = 2)
        val nearby = generator.generate(
            listOf(at("a", 0.5, priceLevel = "$"), at("b", 0.5, priceLevel = "$$"), at("c", 1.3, priceLevel = "$")),
            request(maxDistanceKm = 1.0, maxPriceLevel = "$")
        )
        assertEquals(setOf("a", "c"), ids(nearby))

        val overBudget = generator.generate(
            listOf(at("a", 0.5, priceLevel = "$"), at("b", 0.5, priceLevel = "$$"), at("c", 0.5, priceLevel = "$$$")),
            request(maxPriceLevel = "$")
        )
        // One tier up at most, never two
        assertEquals(setOf("a", "b"), ids(overBudget))
    }

    @Test
    fun `dietary restrictions are kept when enough restaurants meet them`() {
        val generator = CandidateGenerator(minCandidates = 10, dietaryFloor = 5)
        val vegan = (1..6).map { at("vegan$it", 0.5, flags = arrayOf("vegan")) }
        val other = (1..10).map { at("other$it", 0.5) }

        val result = generator.generate(vegan + other, request(dietaryRestrictions = setOf("vegan")))

        assertEquals(vegan.map { it.id }.toSet(), ids(result))
        assertTrue(result.candidates.all { it.missingDietary.isEmpty() })
    }

    @Test
    fun `dietary restrictions are relaxed only as a last resort and every compliant place is kept`() {
        val generator = CandidateGenerator(minCandidates = 4, dietaryFloor = 5)
        val restaurants = listOf(
            at("vegan-near", 0.5, flags = arrayOf("vegan")),
            at("vegan-far", 30.0, flags = arrayOf("vegan")),
            at("other1", 0.3), at("other2", 0.6), at("other3", 0.9), at("other4", 2.0)
        )

        val result = generator.generate(restaurants, request(maxDistanceKm = 1.0, dietaryRestrictions = setOf("vegan")))

        assertEquals(setOf("vegan-near", "vegan-far", "other1", "other2"), ids(result))
        assertEquals(setOf("vegan"), result.candidates.single { it.restaurant.id == "other1" }.missingDietary)
        assertTrue(result.relaxation!!.startsWith("only 2 restaurants meet vegan"))
    }

    @Test
    fun `restaurants missing dietary flags rank last and carry a warning`() {
        val engine = RecommendationEngine(CandidateGenerator(minCandidates = 3, dietaryFloor = 5))
        val restaurants = listOf(
            restaurant("halal", rating = 3.0f, dietaryFlags = listOf("halal")),
            restaurant("great", rating = 5.0f),
            restaurant("good", rating = 4.5f)
        )

        val deck = engine.recommend(restaurants, request(dietaryRestrictions = setOf("halal")))

        assertEquals(listOf("halal", "great", "good"), deck.map { it.restaurant.id })
        assertEquals("⚠ Not marked halal", deck[1].reason)
        assertTrue(deck[1].score < 0.0 && deck[0].score >= 0.0)
    }

    @Test
    fun `rating floor is dropped as a last resort`() {
        val generator = CandidateGenerator(minCandidates = 2)
        val restaurants = listOf(restaurant("good", rating = 4.5f), restaurant("meh", rating = 3.0f))

        val result = generator.generate(restaurants, request(minimumRating = 4.0f))

        assertEquals(setOf("good", "meh"), result.candidates.map { it.restaurant.id }.toSet())
    }

    // ── Scoring ─────────────────────────────────────────────

    @Test
    fun `a member's cuisine picks rank matching restaurants first`() {
        val restaurants = listOf(
            restaurant("pizza", rating = 4.5f, cuisineTags = listOf("Pizza")),
            restaurant("sushi", rating = 4.2f, cuisineTags = listOf("Sushi", "Japanese"))
        )
        val member = MemberProfile.fromPreferences("u1", listOf("Sushi"))

        val deck = engine.recommend(restaurants, request(members = listOf(member)))

        assertEquals("sushi", deck.first().restaurant.id)
        assertEquals("Because you like Japanese", deck.first().reason)
    }

    @Test
    fun `group prefers a restaurant everyone likes over one only one member likes`() {
        val restaurants = listOf(
            restaurant("cafe", cuisineTags = listOf("Cafe")),
            restaurant("sushi-cafe", cuisineTags = listOf("Sushi", "Cafe")),
            restaurant("sushi", cuisineTags = listOf("Sushi"))
        )
        val members = listOf(
            MemberProfile.fromPreferences("a", listOf("Sushi")),
            MemberProfile.fromPreferences("b", listOf("Cafes"))
        )

        val deck = engine.recommend(restaurants, request(members = members))

        assertEquals("sushi-cafe", deck.first().restaurant.id)
        assertEquals("Because everyone likes Japanese & Cafe", deck.first().reason)
    }

    @Test
    fun `profile dietary needs boost restaurants that meet them`() {
        val restaurants = listOf(
            restaurant("plain"),
            restaurant("vegan", dietaryFlags = listOf("vegan"))
        )
        val member = MemberProfile.fromPreferences("u1", listOf("Vegan"))

        val deck = engine.recommend(restaurants, request(members = listOf(member)))

        assertEquals(listOf("vegan", "plain"), deck.map { it.restaurant.id })
    }

    @Test
    fun `missing rating is treated as average rather than worst`() {
        val restaurants = listOf(
            restaurant("unrated", rating = 0f),
            restaurant("weak", rating = 3.0f),
            restaurant("strong", rating = 5.0f)
        )

        val deck = engine.recommend(restaurants, request()).map { it.restaurant.id }

        assertEquals(listOf("strong", "unrated", "weak"), deck)
    }

    @Test
    fun `scores stay within 0 to 1 and include a breakdown`() {
        val deck = engine.recommend(
            listOf(nearby(1, "Pizza"), nearby(50, "Cafe")),
            request(members = listOf(MemberProfile.fromPreferences("u1", listOf("Cafes", "Vegan"))))
        )

        deck.forEach { scored ->
            assertTrue(scored.score in 0.0..1.0)
            assertTrue(setOf("quality", "distance", "price", "taste", "dietary").all { it in scored.breakdown })
        }
    }

    // ── Diversity ───────────────────────────────────────────

    @Test
    fun `reranker avoids back-to-back cuisines when scores are close`() {
        val restaurants = listOf(
            nearby(1, "Cafe"), nearby(2, "Cafe"), nearby(3, "Cafe"),
            nearby(4, "Pizza")
        )

        val deck = engine.recommend(restaurants, request()).map { it.restaurant.id }

        assertEquals("r1", deck[0])
        assertEquals("r4", deck[1])
    }

    // ── In-session adaptation ───────────────────────────────

    private val members = setOf("a", "b")

    private fun startingDeck() = engine.recommend(
        listOf(
            nearby(1, "Cafe"),
            nearby(2, "Pizza"),
            nearby(3, "Sushi"),
            nearby(4, "Pizza"),
            nearby(5, "Indian")
        ),
        request()
    )

    @Test
    fun `restaurant liked by one member moves to the front for the others`() {
        val deck = startingDeck()
        val reordered = engine.adaptToSwipes(deck, mapOf("r5" to mapOf("a" to true)), members)

        assertEquals("r5", reordered.first().restaurant.id)
    }

    @Test
    fun `restaurant anyone rejected sinks to the bottom`() {
        val deck = startingDeck()
        val reordered = engine.adaptToSwipes(deck, mapOf("r1" to mapOf("a" to false)), members)

        assertEquals("r1", reordered.last().restaurant.id)
    }

    @Test
    fun `liking a cuisine boosts other restaurants of that cuisine`() {
        val deck = startingDeck()
        val before = deck.indexOfFirst { it.restaurant.id == "r4" }

        val reordered = engine.adaptToSwipes(deck, mapOf("r2" to mapOf("a" to true, "b" to true)), members)
        val after = reordered.indexOfFirst { it.restaurant.id == "r4" }

        assertTrue(after < before, "r4 moved from $before to $after")
    }

    @Test
    fun `swipes from users who left are ignored`() {
        val deck = startingDeck()
        val reordered = engine.adaptToSwipes(deck, mapOf("r1" to mapOf("gone" to false)), members)

        assertEquals(deck.map { it.restaurant.id }, reordered.map { it.restaurant.id })
    }

    @Test
    fun `adapting is recomputed from base scores so repeated calls are stable`() {
        val deck = startingDeck()
        val swipes = mapOf("r3" to mapOf("a" to true))

        val once = engine.adaptToSwipes(deck, swipes, members)
        val twice = engine.adaptToSwipes(once, swipes, members)

        assertEquals(once.map { it.restaurant.id }, twice.map { it.restaurant.id })
    }
}
