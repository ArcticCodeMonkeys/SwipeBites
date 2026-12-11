// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import CuisineCategory.CAFE
import CuisineCategory.JAPANESE
import CuisineCategory.PIZZA_ITALIAN
import kotlin.test.*

class TasteModelTest {

    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_000 * day

    /** [likes] likes and [dislikes] dislikes on single-cuisine restaurants of [category]. */
    private fun TasteHistory.swiped(category: CuisineCategory, likes: Int = 0, dislikes: Int = 0): TasteHistory {
        var history = this
        repeat(likes) { history = TasteModel.add(history, setOf(category), liked = true) }
        repeat(dislikes) { history = TasteModel.add(history, setOf(category), liked = false) }
        return history
    }

    // ── Cold start: profile picks ───────────────────────────

    @Test
    fun `with no swipes, picked cuisines score high and the rest neutral`() {
        val taste = TasteVector(picks = setOf(JAPANESE), history = TasteHistory())

        assertEquals(TasteModel.PICKED, taste.value(JAPANESE))
        assertEquals(0.0, taste.value(CAFE))
    }

    @Test
    fun `with profile picks only, a restaurant's affinity matches the old cosine similarity`() {
        val taste = TasteVector(picks = setOf(JAPANESE), history = TasteHistory())

        assertEquals(1.0, taste.affinity(setOf(JAPANESE)), 1e-9)
        assertEquals(1 / kotlin.math.sqrt(2.0), taste.affinity(setOf(JAPANESE, CAFE)), 1e-9)
        assertEquals(0.0, taste.affinity(setOf(CAFE)), 1e-9)
    }

    @Test
    fun `no picks and no swipes means no taste at all`() {
        val taste = TasteVector(picks = emptySet(), history = TasteHistory())

        assertTrue(taste.isEmpty)
        assertEquals(0.0, taste.value(JAPANESE))
    }

    @Test
    fun `swipes move a cuisine away from its profile pick as they add up`() {
        val picks = setOf(JAPANESE)
        // Likes elsewhere keep the overall like rate at 50%, so the Japanese dislikes stand out
        val oneDislike = TasteHistory().swiped(CAFE, likes = 1).swiped(JAPANESE, dislikes = 1)
        val tenDislikes = TasteHistory().swiped(CAFE, likes = 10).swiped(JAPANESE, dislikes = 10)

        val afterOne = TasteVector(picks, oneDislike).value(JAPANESE)
        val afterTen = TasteVector(picks, tenDislikes).value(JAPANESE)

        assertTrue(afterOne in 0.0..<TasteModel.PICKED, "one dislike cancels the pick but doesn't flip it: $afterOne")
        assertTrue(afterTen < 0.0, "ten dislikes outweigh the pick: $afterTen")
    }

    // ── Negative weights ────────────────────────────────────

    @Test
    fun `disliked cuisines go negative and liked ones positive`() {
        val history = TasteHistory().swiped(CAFE, likes = 4).swiped(JAPANESE, dislikes = 4)
        val taste = TasteVector(picks = emptySet(), history = history)

        assertTrue(taste.value(CAFE) > 0.0)
        assertTrue(taste.value(JAPANESE) < 0.0)
    }

    // ── People who like everything ──────────────────────────

    @Test
    fun `likes from someone who likes almost everything carry little signal`() {
        // Both like all 10 Japanese places. One also likes 28 of 30 others, the other none.
        val likesEverything = TasteHistory().swiped(JAPANESE, likes = 10).swiped(CAFE, likes = 28, dislikes = 2)
        val selective = TasteHistory().swiped(JAPANESE, likes = 10).swiped(CAFE, dislikes = 30)

        val weak = TasteVector(emptySet(), likesEverything).value(JAPANESE)
        val strong = TasteVector(emptySet(), selective).value(JAPANESE)

        assertTrue(weak < 0.2, "liking everything says little: $weak")
        assertTrue(strong > 0.5, "a selective like says a lot: $strong")
    }

    // ── Bookkeeping ─────────────────────────────────────────

    @Test
    fun `a restaurant with several cuisines splits the swipe between them`() {
        val history = TasteModel.add(TasteHistory(), setOf(JAPANESE, CAFE), liked = true)

        assertEquals(CuisineCounts(likes = 0.5, swipes = 0.5), history.cuisines[JAPANESE])
        assertEquals(CuisineCounts(likes = 0.5, swipes = 0.5), history.cuisines[CAFE])
        assertEquals(1.0, history.swipes)
    }

    @Test
    fun `a swipe one half-life old counts half`() {
        val halfLife = (TasteModel.HALF_LIFE_DAYS * day).toLong()
        val history = TasteModel.build(listOf(Triple(setOf(JAPANESE), true, now - halfLife)), now)

        assertEquals(0.5, history.swipes, 1e-9)
        assertEquals(0.5, history.cuisines.getValue(JAPANESE).likes, 1e-9)
    }

    @Test
    fun `decaying keeps the like rate but lowers confidence`() {
        val history = TasteHistory(asOfEpochMs = now).swiped(JAPANESE, likes = 6).swiped(CAFE, dislikes = 6)
        val aged = TasteModel.decayedTo(history, now + (TasteModel.HALF_LIFE_DAYS * day).toLong())

        assertEquals(6.0, aged.swipes, 1e-9)
        assertEquals(
            history.likes / history.swipes,
            aged.likes / aged.swipes,
            1e-9
        )
        // Fewer effective swipes means the learned value is shrunk further toward 0
        assertTrue(TasteVector(emptySet(), aged).value(JAPANESE) < TasteVector(emptySet(), history).value(JAPANESE))
    }

    @Test
    fun `a cuisine is only shown as a confident like after enough swipes`() {
        val four = TasteHistory().swiped(JAPANESE, likes = 4).swiped(CAFE, dislikes = 5)
        val five = TasteHistory().swiped(JAPANESE, likes = 5).swiped(CAFE, dislikes = 5)

        assertEquals(emptyList(), TasteVector(emptySet(), four).confidentLikes())
        assertEquals(listOf(JAPANESE), TasteVector(emptySet(), five).confidentLikes())
    }

    // ── In the pipeline ─────────────────────────────────────

    @Test
    fun `history can override a profile pick when ranking`() {
        val restaurants = listOf(
            Restaurant("sushi", "Sushi", 4.5f, "$$", 43.4723, -80.5449, listOf("Sushi")),
            Restaurant("pizza", "Pizza", 4.5f, "$$", 43.4723, -80.5449, listOf("Pizza"))
        )
        val history = TasteHistory().swiped(JAPANESE, dislikes = 10).swiped(PIZZA_ITALIAN, likes = 10)
        val member = MemberProfile.fromPreferences("u1", listOf("Sushi"), history = history)

        val deck = RecommendationEngine().recommend(
            restaurants,
            DeckRequest(originLat = 43.4723, originLng = -80.5449, members = listOf(member))
        )

        assertEquals("pizza", deck.first().restaurant.id)
        assertEquals("Because you like Italian", deck.first().reason)
    }
}
