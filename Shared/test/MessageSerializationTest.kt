import kotlin.test.*

class MessageSerializationTest {

    private fun <T : Message> roundTrip(original: T): Message {
        val json = Message.encode(original)
        return Message.decode(json)
    }

    // ── Round-trip for all 8 message types ──────────────────

    @Test
    fun `Join round-trips correctly`() {
        val original = Message.Join(username = "alice", accessToken = "token-1")
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `Swipe round-trips correctly`() {
        val original = Message.Swipe(restaurantId = "r1", liked = true)
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `Swipe with liked=false round-trips correctly`() {
        val original = Message.Swipe(restaurantId = "r2", liked = false)
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `StartSession round-trips correctly`() {
        val original = Message.StartSession
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `DeckDelivery round-trips correctly`() {
        val original = Message.DeckDelivery(
            restaurants = listOf(
                DeckRestaurant(
                    id = "r1",
                    name = "Burger Palace",
                    priceLevel = "$$",
                    rating = 4.5f,
                    distanceKm = "1.2",
                    cuisineTags = listOf("burgers", "american"),
                    photoUrl = "https://example.com/photo.jpg"
                ),
                DeckRestaurant(
                    id = "r2",
                    name = "Sushi House",
                    priceLevel = "$$$",
                    rating = 4.8f,
                    distanceKm = "0.5",
                    cuisineTags = listOf("japanese", "sushi"),
                    photoUrl = null
                )
            )
        )
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `LobbyUpdate round-trips correctly`() {
        val original = Message.LobbyUpdate(
            usernames = listOf("alice", "bob"),
            adminUsername = "alice"
        )
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `SessionStarted round-trips correctly`() {
        val original = Message.SessionStarted
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `MatchFound round-trips correctly`() {
        val original = Message.MatchFound(
            restaurantId = "r1",
            restaurantName = "Burger Palace",
            photoUrl = "https://example.com/match.jpg"
        )
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `MatchFound with null photoUrl round-trips correctly`() {
        val original = Message.MatchFound(
            restaurantId = "r1",
            restaurantName = "Burger Palace",
            photoUrl = null
        )
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    @Test
    fun `Error round-trips correctly`() {
        val original = Message.Error(reason = "Something went wrong")
        val decoded = roundTrip(original)
        assertEquals(original, decoded)
    }

    // ── Malformed JSON ──────────────────────────────────────

    @Test
    fun `malformed JSON throws exception`() {
        assertFailsWith<Exception> {
            Message.decode("{not valid json")
        }
    }

    @Test
    fun `unknown type field throws exception`() {
        assertFailsWith<Exception> {
            Message.decode("""{"type":"nonexistent","data":"foo"}""")
        }
    }

    // ── DeckRestaurant field preservation ────────────────────

    @Test
    fun `DeckRestaurant fields including nullable photoUrl are preserved`() {
        val restaurant = DeckRestaurant(
            id = "r1",
            name = "Test Place",
            priceLevel = "$$$$",
            rating = 3.2f,
            distanceKm = "12.5",
            cuisineTags = listOf("italian", "pizza"),
            photoUrl = "https://example.com/photo.jpg",
            photoUrls = listOf("https://example.com/photo.jpg", "https://example.com/dish.jpg"),
            menuPhotoUrls = listOf("https://example.com/menu1.webp")
        )
        val message = Message.DeckDelivery(restaurants = listOf(restaurant))
        val decoded = roundTrip(message) as Message.DeckDelivery

        val decodedRestaurant = decoded.restaurants.single()
        assertEquals("r1", decodedRestaurant.id)
        assertEquals("Test Place", decodedRestaurant.name)
        assertEquals("$$$$", decodedRestaurant.priceLevel)
        assertEquals(3.2f, decodedRestaurant.rating)
        assertEquals("12.5", decodedRestaurant.distanceKm)
        assertEquals(listOf("italian", "pizza"), decodedRestaurant.cuisineTags)
        assertEquals("https://example.com/photo.jpg", decodedRestaurant.photoUrl)
        assertEquals(listOf("https://example.com/photo.jpg", "https://example.com/dish.jpg"), decodedRestaurant.photoUrls)
        assertEquals(listOf("https://example.com/menu1.webp"), decodedRestaurant.menuPhotoUrls)
    }
}
