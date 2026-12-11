// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// See the GenAI section of the README.

import kotlin.test.*
import model.RestaurantCard
import model.googleMapsDirectionsUrl
import model.toRestaurantCard

class RestaurantCardTest {

    private fun card(
        photoUrl: String? = null,
        photoUrls: List<String> = emptyList(),
        menuPhotoUrls: List<String> = emptyList()
    ) = RestaurantCard(
        restaurantId = "a",
        name = "Restaurant",
        photoUrl = photoUrl,
        priceTier = "$$",
        rating = 4f,
        distanceString = "",
        displayTags = emptyList(),
        photoUrls = photoUrls,
        menuPhotoUrls = menuPhotoUrls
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
    fun `featured menu photos combine menu and gallery photos without the main photo or duplicates`() {
        val result = card(
            photoUrl = "main.jpg",
            photoUrls = listOf("main.jpg", "dish1.jpg", "dish2.jpg", " "),
            menuPhotoUrls = listOf("menu1.jpg", "dish1.jpg", "main.jpg")
        ).featuredMenuPhotos

        assertEquals(listOf("menu1.jpg", "dish1.jpg", "dish2.jpg"), result)
    }

    @Test
    fun `a card has a menu with dishes or featured photos or a menu link`() {
        assertFalse(card().hasMenu)
        assertFalse(card().copy(menuUrl = " ").hasMenu)
        assertFalse(card("main.jpg", photoUrls = listOf("main.jpg")).hasMenu)
        assertTrue(card().copy(menuUrl = "https://example.com/menu").hasMenu)
        assertTrue(card().copy(menuItems = listOf(MenuItem("Pho"))).hasMenu)
        assertTrue(card(menuPhotoUrls = listOf("menu1.jpg")).hasMenu)
        assertTrue(card("main.jpg", photoUrls = listOf("main.jpg", "dish1.jpg")).hasMenu)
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
            photo_urls = listOf("photo.jpg", "dish.jpg"),
            price_level = "$",
            rating = 4.4f,
            cuisine_tags = listOf("vietnamese", "vegetarian"),
            dietary_flags = listOf("vegetarian", "halal"),
            menu_items = listOf("Pho ($14.00)"),
            menu_photo_urls = listOf("menu.jpg"),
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
        assertEquals(listOf("photo.jpg", "dish.jpg"), card.photoUrls)
        assertEquals(listOf("menu.jpg"), card.menuPhotoUrls)
        assertEquals(listOf("menu.jpg", "dish.jpg"), card.featuredMenuPhotos)
        assertNotNull(googleMapsDirectionsUrl(card))
    }

    @Test
    fun `a location row with missing values still makes a card`() {
        val card = LocationRow(id = "a", rating = Float.NaN).toRestaurantCard()
        assertEquals(0f, card.rating)
        assertEquals("", card.priceTier)
        assertEquals(emptyList(), card.displayTags)
        assertEquals(emptyList(), card.menuItems)
        assertEquals(emptyList(), card.photoUrls)
        assertEquals(emptyList(), card.menuPhotoUrls)
        assertEquals(emptyList(), card.featuredMenuPhotos)
    }
}
