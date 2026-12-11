// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlin.test.*

class CollaborativeFilteringTest {

    /** [users] accounts that each liked [liked] and rejected [rejected]. */
    private fun crowd(prefix: String, users: Int, liked: List<String>, rejected: List<String> = emptyList()) =
        (1..users).flatMap { u ->
            liked.map { UserItem("$prefix$u", it, 1.0) } + rejected.map { UserItem("$prefix$u", it, 0.0) }
        }

    @Test
    fun `restaurants liked by the same people become neighbours`() {
        val similarity = ItemSimilarity.build(crowd("u", 5, liked = listOf("a", "b"), rejected = listOf("c", "d")))

        val neighbours = similarity.neighboursOf("a").map { it.first }
        assertEquals("b", neighbours.first())
        assertFalse("c" in neighbours, "a and c split the crowd, so they aren't similar")
    }

    @Test
    fun `a pair seen by too few users isn't counted`() {
        val similarity = ItemSimilarity.build(
            crowd("u", ItemSimilarity.MIN_CO_RATERS - 1, liked = listOf("a", "b"), rejected = listOf("c"))
        )

        assertTrue(similarity.isEmpty)
    }

    @Test
    fun `people who like everything count for less than selective people`() {
        // Selective users like a and b only; people who like everything like a and d, plus lots more
        val selective = crowd("s", 4, liked = listOf("a", "b"), rejected = listOf("x1", "x2", "x3", "x4"))
        val everything = crowd("e", 4, liked = listOf("a", "d", "x1", "x2", "x3", "x4"))
        val similarity = ItemSimilarity.build(selective + everything)

        val sims = similarity.neighboursOf("a").toMap()
        assertTrue((sims["b"] ?: 0.0) > (sims["d"] ?: 0.0), "a~b ${sims["b"]} should beat a~d ${sims["d"]}")
    }

    @Test
    fun `predict follows the member's swipes on neighbours`() {
        val similarity = ItemSimilarity.build(crowd("u", 5, liked = listOf("a", "b"), rejected = listOf("c", "d")))

        val likedB = similarity.predict("a", mapOf("b" to 1.0, "c" to 0.0), likeRate = 0.5)
        val rejectedB = similarity.predict("a", mapOf("b" to 0.0, "c" to 1.0), likeRate = 0.5)

        assertNotNull(likedB)
        assertNotNull(rejectedB)
        assertTrue(likedB > 0.0)
        assertTrue(rejectedB < 0.0)
        assertNull(similarity.predict("a", mapOf("zzz" to 1.0), likeRate = 0.5), "no overlap with a's neighbours")
    }

    @Test
    fun `the scorer adds cf only for members with history`() {
        val restaurants = listOf(
            Restaurant("a", "A", 4.0f, "$$", 43.4723, -80.5449, listOf("Cafe")),
            Restaurant("other", "Other", 4.0f, "$$", 43.4723, -80.5449, listOf("Cafe"))
        )
        val similarity = ItemSimilarity.build(crowd("u", 5, liked = listOf("a", "b"), rejected = listOf("c")))
        val engine = RecommendationEngine()
        fun deck(member: MemberProfile) = engine.recommend(
            restaurants,
            DeckRequest(originLat = 43.4723, originLng = -80.5449, members = listOf(member), similarity = similarity)
        )

        val veteran = deck(MemberProfile("u1", swipeHistory = SwipeHistory(items = mapOf("b" to 1.0))))
        val newcomer = deck(MemberProfile("u2"))

        assertEquals("a", veteran.first().restaurant.id, "liking a's neighbour lifts a above an identical place")
        assertTrue("cf" in veteran.first { it.restaurant.id == "a" }.breakdown)
        assertTrue(newcomer.none { "cf" in it.breakdown })
    }

    @Test
    fun `per-restaurant history for cf is only kept past the swipe threshold`() = kotlinx.coroutines.runBlocking {
        val swipes = object : SwipeRepository by NoOpSwipeRepository {
            override suspend fun loadRecentSwipes(accountId: String, limit: Int) =
                listOf(StoredSwipe("a", true, "2026-11-19T00:00:00Z"), StoredSwipe("a", false, "2026-11-18T00:00:00Z"))
        }
        val store = TasteStore(swipes, FakeRestaurantRepository(emptyList()))
        fun taste(count: Int) = UserTaste("acct", TasteHistory(), count, TasteModel.FORMULA_VERSION, "2026-11-19T00:00:00Z")

        assertEquals(emptyMap(), store.loadHistory(taste(ItemSimilarity.MIN_MEMBER_SWIPES - 1)).items)
        assertEquals(mapOf("a" to 0.5), store.loadHistory(taste(ItemSimilarity.MIN_MEMBER_SWIPES)).items)
    }
}
