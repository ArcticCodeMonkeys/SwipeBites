// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// See the GenAI section of the README.

import kotlin.test.*
import model.RestaurantCard
import model.googleMapsDirectionsUrl
import model.toRestaurantCard

class RestaurantCardTest {

    private fun card(photoUrl: String? = null, photoUrls: List<String> = emptyList()) = RestaurantCard(
        restaurantId = "a",
        name = "Restaurant",
        photoUrl = photoUrl,
        priceTier = "$$",
        rating = 4f,
        distanceString = "",
        displayTags = emptyList(),
        photoUrls = photoUrls
    )

    @Test
    fun `photo candidates put the main photo first`() {
        assertEquals(listOf("main", "alt1", "alt2"), card("main", listOf("alt1", "alt2")).photoCandidates)
    }

    @Test
    fun `photo candidates skip a repeat of the main photo`() {
        assertEquals(listOf("main", "alt"), card("main", listOf("main", "alt")).photoCandidates)
    }

    @Test
    fun `photo candidates use the alternates when there's no main photo`() {
        assertEquals(listOf("alt"), card(null, listOf("alt")).photoCandidates)
        assertEquals(emptyList(), card().photoCandidates)
    }

    @Test
    fun `a card has a menu with dishes or a menu link`() {
        assertFalse(card().hasMenu)
        assertFalse(card().copy(menuUrl = " ").hasMenu)
        assertTrue(card().copy(menuUrl = "https://example.com/menu").hasMenu)
        assertTrue(card().copy(menuItems = listOf(MenuItem("Pho"))).hasMenu)
    }

    @Test
    fun `directions need both coordinates`() {
        assertNull(googleMapsDirectionsUrl(card()))
        assertNull(googleMapsDirectionsUrl(card().copy(latitude = 43.47)))
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=43.47,-80.54",
            googleMapsDirectionsUrl(card().copy(latitude = 43.47, longitude = -80.54))
        )
    }

    @Test
    fun `a location row becomes a card without distance or reason`() {
        val card = LocationRow(
            id = "a",
            name = "Pho Dau Bo",
            photo_url = "photo.jpg",
            price_level = "$",
            rating = 4.4f,
            cuisine_tags = listOf("vietnamese", "vegetarian"),
            dietary_flags = listOf("vegetarian", "halal"),
            menu_items = listOf("Pho ($14.00)"),
            latitude = 43.47,
            longitude = -80.54
        ).toRestaurantCard()

        assertEquals("a", card.restaurantId)
        assertEquals("$", card.priceTier)
        assertEquals("", card.distanceString)
        assertNull(card.reason)
        // Same merge as the server's deck
        assertEquals(listOf("vegetarian", "halal", "vietnamese"), card.dietaryFlags)
        assertEquals(MenuItem("Pho", price = "$14.00"), card.menuItems.single())
        assertNotNull(googleMapsDirectionsUrl(card))
    }

    @Test
    fun `a location row with missing values still makes a card`() {
        val card = LocationRow(id = "a", rating = Float.NaN).toRestaurantCard()
        assertEquals(0f, card.rating)
        assertEquals("", card.priceTier)
        assertEquals(emptyList(), card.displayTags)
        assertEquals(emptyList(), card.menuItems)
    }
}
