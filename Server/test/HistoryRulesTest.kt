// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlin.test.*

class HistoryRulesTest {

    private val uwLat = 43.4735
    private val uwLng = -80.5365

    /** Restaurant [km] north of campus. */
    private fun at(id: String, km: Double) =
        Restaurant(id, id, 4.0f, "$$", uwLat + km / 111.0, uwLng, emptyList())

    private fun member(rejected: Set<String> = emptySet(), matched: Set<String> = emptySet()) =
        MemberProfile("u", swipeHistory = SwipeHistory(repeatedlyRejected = rejected, recentMatches = matched))

    private fun ids(generator: CandidateGenerator, restaurants: List<Restaurant>, vararg members: MemberProfile, maxKm: Double = 5.0) =
        generator.generate(restaurants, DeckRequest(uwLat, uwLng, maxDistanceKm = maxKm, members = members.toList()))
            .let { result -> result.candidates.map { it.restaurant.id }.toSet() to result.relaxation }

    // ── Which restaurants count as repeatedly rejected ──────

    @Test
    fun `rejected in two separate sessions counts, once or twice in the same session doesn't`() {
        val swipes = listOf(
            PastSwipe("twice", "s2", liked = false),
            PastSwipe("twice", "s1", liked = false),
            PastSwipe("same-session", "s1", liked = false),
            PastSwipe("same-session", "s1", liked = false),
            PastSwipe("once", "s1", liked = false)
        )

        assertEquals(setOf("twice"), HistoryRules.repeatedlyRejected(swipes))
    }

    @Test
    fun `liking a place again lifts the rule`() {
        // Newest first: rejected twice, then liked most recently
        val swipes = listOf(
            PastSwipe("changed-mind", "s3", liked = true),
            PastSwipe("changed-mind", "s2", liked = false),
            PastSwipe("changed-mind", "s1", liked = false)
        )

        assertEquals(emptySet(), HistoryRules.repeatedlyRejected(swipes))
    }

    // ── Candidate generation ────────────────────────────────

    @Test
    fun `places someone keeps rejecting or matched on recently are left out when there are enough others`() {
        val generator = CandidateGenerator(minCandidates = 2)
        val restaurants = listOf(at("rejected", 1.0), at("matched", 1.0), at("a", 1.0), at("b", 1.0))

        val (ids, relaxation) = ids(generator, restaurants, member(rejected = setOf("rejected")), member(matched = setOf("matched")))

        assertEquals(setOf("a", "b"), ids)
        assertNull(relaxation)
    }

    @Test
    fun `they come back before a more expensive relaxation`() {
        // Only "fresh" is in range; widening distance all the way (cost 6) is pricier than
        // bringing back the recent match (3)
        val generator = CandidateGenerator(minCandidates = 2)
        val restaurants = listOf(at("fresh", 1.0), at("matched", 1.0), at("far", 50.0))

        val (ids, relaxation) = ids(generator, restaurants, member(matched = setOf("matched")), maxKm = 2.0)

        assertEquals(setOf("fresh", "matched"), ids)
        assertEquals("included places you matched on recently", relaxation)
    }

    @Test
    fun `a recent match comes back before a place someone keeps rejecting`() {
        val generator = CandidateGenerator(minCandidates = 2)
        val restaurants = listOf(at("fresh", 1.0), at("matched", 1.0), at("rejected", 1.0))

        val (ids, _) = ids(generator, restaurants, member(rejected = setOf("rejected"), matched = setOf("matched")))

        assertEquals(setOf("fresh", "matched"), ids)
    }
}
