// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter.
// See the GenAI section of the README.

import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** How a member's Would Eat list feeds into their history and the deck's scores. */
class WouldEatTest {

    private val uwLat = 43.4735
    private val uwLng = -80.5365

    /** Identical restaurants, so only the Would Eat list can tell them apart. */
    private fun twin(id: String) = Restaurant(id, id, 4.0f, "$$", uwLat, uwLng, listOf("burgers"))

    private fun member(id: String, wouldEat: Set<String> = emptySet()) =
        MemberProfile(id, swipeHistory = SwipeHistory(wouldEat = wouldEat))

    private fun deck(vararg members: MemberProfile) =
        RecommendationEngine().recommend(
            listOf(twin("a"), twin("b"), twin("c")),
            DeckRequest(uwLat, uwLng, members = members.toList())
        )

    // ── Merging the list into history ──────

    @Test
    fun `only restaurants not swiped on yet get the boost`() {
        val merged = HistoryRules.withWouldEat(SwipeHistory(), setOf("new", "swiped"), swipedIds = setOf("swiped"))

        assertEquals(setOf("new"), merged.wouldEat)
    }

    @Test
    fun `unswiped Would Eat places count as likes for cf, without overriding real swipes`() {
        val history = SwipeHistory(items = mapOf("swiped" to 0.0, "other" to 0.5))

        val merged = HistoryRules.withWouldEat(history, setOf("new", "swiped"), swipedIds = setOf("swiped", "other"))

        assertEquals(mapOf("new" to 1.0, "swiped" to 0.0, "other" to 0.5), merged.items)
    }

    @Test
    fun `below the cf threshold the list doesn't switch cf on`() {
        val merged = HistoryRules.withWouldEat(SwipeHistory(), setOf("new"), swipedIds = emptySet())

        assertEquals(emptyMap(), merged.items)
    }

    @Test
    fun `adding a place to the list lifts the repeated-rejection rule`() {
        val history = SwipeHistory(repeatedlyRejected = setOf("rejected", "still-rejected"))

        val merged = HistoryRules.withWouldEat(history, setOf("rejected"), swipedIds = setOf("rejected"))

        assertEquals(setOf("still-rejected"), merged.repeatedlyRejected)
    }

    @Test
    fun `the store loads the list for members with no swipes too`() = runBlocking {
        val swipes = object : SwipeRepository by NoOpSwipeRepository {
            override suspend fun loadWouldEat(accountId: String) = listOf("a")
        }
        val store = TasteStore(swipes, FakeRestaurantRepository(emptyList()))
        val taste = UserTaste("acct", TasteHistory(), 0, TasteModel.FORMULA_VERSION, "2026-11-19T00:00:00Z")

        assertEquals(setOf("a"), store.loadHistory(taste).wouldEat)
    }

    @Test
    fun `a failed Would Eat load leaves the rest of the history`() = runBlocking {
        val swipes = object : SwipeRepository by NoOpSwipeRepository {
            override suspend fun loadWouldEat(accountId: String): List<String> = error("no table")
            override suspend fun loadRecentMatches(accountId: String, sinceIso: String) = listOf("m")
        }
        val store = TasteStore(swipes, FakeRestaurantRepository(emptyList()))
        val taste = UserTaste("acct", TasteHistory(), 0, TasteModel.FORMULA_VERSION, "2026-11-19T00:00:00Z")

        val history = store.loadHistory(taste)
        assertEquals(setOf("m"), history.recentMatches)
        assertEquals(emptySet(), history.wouldEat)
    }

    // ── Scoring ──────

    @Test
    fun `a Would Eat place outranks an identical one and says why`() {
        val ranked = deck(member("u", wouldEat = setOf("b")))

        assertEquals("b", ranked.first().restaurant.id)
        assertEquals("On your Would Eat list", ranked.first().reason)
        assertTrue("wouldEat" in ranked.first().breakdown)
        assertTrue(ranked.drop(1).none { "wouldEat" in it.breakdown })
    }

    @Test
    fun `one member's wish still lifts a place in a group`() {
        val ranked = deck(member("u1", wouldEat = setOf("c")), member("u2"), member("u3"), member("u4"))

        assertEquals("c", ranked.first().restaurant.id)
        assertEquals("On someone's Would Eat list", ranked.first().reason)
    }

    @Test
    fun `a place more of the group wants wins`() {
        val ranked = deck(
            member("u1", wouldEat = setOf("a", "b")),
            member("u2", wouldEat = setOf("b")),
            member("u3")
        )

        assertEquals(listOf("b", "a", "c"), ranked.map { it.restaurant.id })
        assertEquals("On 2 of your Would Eat lists", ranked.first().reason)
        assertTrue(ranked[0].score > ranked[1].score && ranked[1].score > ranked[2].score)
    }
}
