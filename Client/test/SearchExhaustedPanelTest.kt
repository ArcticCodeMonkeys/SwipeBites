import kotlin.test.*
import model.FilterCriteria
import ui.describeFilters

class SearchExhaustedPanelTest {

    @Test
    fun `default filters read as no limits beyond the distance`() {
        assertEquals(
            listOf("Within 50 km", "Any rating", "Any price", "No dietary restrictions"),
            describeFilters(FilterCriteria())
        )
    }

    @Test
    fun `set filters are spelled out`() {
        val filters = FilterCriteria(
            maxDistanceKm = 7.6f,
            minimumRating = 3.5f,
            maxPriceLevel = "$$",
            vegan = true,
            glutenFree = true
        )
        assertEquals(
            listOf("Within 7 km", "Rated 3.5★ or higher", "Up to $$", "Vegan, Gluten free"),
            describeFilters(filters)
        )
    }

    @Test
    fun `a whole-star rating has no decimal`() {
        assertEquals("Rated 4★ or higher", describeFilters(FilterCriteria(minimumRating = 4f))[1])
    }
}
