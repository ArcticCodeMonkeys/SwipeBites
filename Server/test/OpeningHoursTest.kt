// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import java.time.LocalDateTime
import kotlin.test.*

class OpeningHoursTest {

    /** Google's spacing: a narrow no-break space before AM/PM and thin spaces around the dash. */
    private fun g(text: String) = text.replace(" AM", " AM").replace(" PM", " PM").replace(" – ", " – ")

    private fun week(vararg days: Pair<String, String>): OpeningHours {
        val byDay = days.toMap()
        val lines = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
            .map { "$it: ${g(byDay[it] ?: "Closed")}" }
        return assertNotNull(OpeningHours.parse(lines))
    }

    // 2026-11-16 is a Monday
    private fun mon(h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, 16, h, m)
    private fun tue(h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, 17, h, m)
    private fun sun(h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, 22, h, m)

    private fun OpeningHours.isOpen(at: LocalDateTime) = statusAt(at) is OpeningHours.Status.Open

    @Test
    fun `a plain range`() {
        val hours = week("Monday" to "11:30 AM – 10:00 PM")

        assertFalse(hours.isOpen(mon(11, 29)))
        assertTrue(hours.isOpen(mon(11, 30)))
        assertTrue(hours.isOpen(mon(21, 59)))
        assertFalse(hours.isOpen(mon(22, 0)))
        assertEquals("Open until 10 PM", hours.noteAt(mon(12), 30))
    }

    @Test
    fun `one AM or PM shared by both times`() {
        val hours = week("Monday" to "5:00 – 10:00 PM")

        assertFalse(hours.isOpen(mon(5)))
        assertTrue(hours.isOpen(mon(17)))
    }

    @Test
    fun `a range past midnight counts on the next morning`() {
        val hours = week("Monday" to "5:00 PM – 2:00 AM")

        assertTrue(hours.isOpen(tue(1, 30)))
        assertFalse(hours.isOpen(tue(2)))
        assertEquals("Open late, until 2 AM", hours.noteAt(mon(23), 30))
    }

    @Test
    fun `Sunday night runs into Monday morning`() {
        val hours = week("Sunday" to "6:00 PM – 3:00 AM")

        assertTrue(hours.isOpen(mon(1)))
        assertTrue(hours.isOpen(sun(23)))
    }

    @Test
    fun `open until midnight isn't called late`() {
        val hours = week("Monday" to "11:00 AM – 12:00 AM")

        assertTrue(hours.isOpen(mon(23, 59)))
        assertEquals("Open until 12 AM", hours.noteAt(mon(20), 30))
    }

    @Test
    fun `two ranges with a break between`() {
        val hours = week("Monday" to "7:00 – 10:00 AM, 11:30 AM – 10:00 PM")

        assertTrue(hours.isOpen(mon(8)))
        assertFalse(hours.isOpen(mon(11)))
        assertEquals("Closed now, opens 11:30 AM", hours.noteAt(mon(11), 30))
    }

    @Test
    fun `open 24 hours every day is always open`() {
        val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        val hours = week(*days.map { it to "Open 24 hours" }.toTypedArray())

        assertEquals(OpeningHours.Status.Open(null, null), hours.statusAt(mon(3)))
        assertEquals("Open 24 hours", hours.noteAt(mon(3), 30))
    }

    @Test
    fun `closing soon and closed until another day`() {
        val hours = week("Monday" to "11:00 AM – 10:00 PM", "Wednesday" to "11:00 AM – 10:00 PM")

        assertEquals("Closes soon, at 10 PM", hours.noteAt(mon(21, 45), 30))
        assertEquals("Closed now, opens Wed 11 AM", hours.noteAt(tue(12), 30))
    }

    @Test
    fun `hours in an unknown form aren't used`() {
        assertNull(OpeningHours.parse(listOf("Monday: by appointment")))
        assertNull(OpeningHours.parse(emptyList()))
        assertNull(OpeningHours.parse(null))
    }

    // ── Candidate generation ────────────────────────────────

    private fun place(id: String, hours: OpeningHours?) = Restaurant(id, id, 4.0f, "$$", 43.4735, -80.5365, emptyList(), hours = hours)

    @Test
    fun `closed and closing places are left out when there are enough open ones`() {
        val evening = week("Monday" to "5:00 – 11:00 PM")
        val lunch = week("Monday" to "11:00 AM – 3:00 PM")
        val closingSoon = week("Monday" to "11:00 AM – 7:10 PM")
        val restaurants = listOf(place("evening", evening), place("lunch", lunch), place("closing", closingSoon), place("unknown", null))

        val result = CandidateGenerator(minCandidates = 2).generate(restaurants, DeckRequest(43.4735, -80.5365, at = mon(19)))

        assertEquals(setOf("evening", "unknown"), result.candidates.map { it.restaurant.id }.toSet())
    }

    @Test
    fun `closing-soon places come back before closed ones`() {
        val evening = week("Monday" to "5:00 – 11:00 PM")
        val lunch = week("Monday" to "11:00 AM – 3:00 PM")
        val closingSoon = week("Monday" to "11:00 AM – 7:10 PM")
        val restaurants = listOf(place("evening", evening), place("lunch", lunch), place("closing", closingSoon))

        val result = CandidateGenerator(minCandidates = 2).generate(restaurants, DeckRequest(43.4735, -80.5365, at = mon(19)))

        assertEquals(setOf("evening", "closing"), result.candidates.map { it.restaurant.id }.toSet())
        assertEquals("included places closing within 30 minutes", result.relaxation)
    }
}
