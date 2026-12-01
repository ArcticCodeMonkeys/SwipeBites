import kotlin.test.*

class MenuItemTest {

    @Test
    fun `splits the price off the name`() {
        assertEquals(MenuItem("Channa Masala", price = "$19.99"), parseMenuItem("Channa Masala ($19.99)"))
    }

    @Test
    fun `item without a price keeps its whole name`() {
        assertEquals(MenuItem("General Tso Chicken"), parseMenuItem("General Tso Chicken"))
    }

    @Test
    fun `keeps parentheses that are part of the name`() {
        assertEquals(
            MenuItem("Gulab Jamun (2 Pcs)", price = "$6.25"),
            parseMenuItem("Gulab Jamun (2 Pcs) ($6.25)")
        )
    }

    @Test
    fun `reads bracketed calorie ranges`() {
        assertEquals(
            MenuItem("10 Chicken McNuggets", price = "$13.19", calories = "490–630 Cal"),
            parseMenuItem("10 Chicken McNuggets [490-630 Cals] ($13.19)")
        )
    }

    @Test
    fun `drops a zero decimal from calories`() {
        assertEquals("530 Cal", parseMenuItem("Quarter Pounder With Cheese [530.0 Cals] ($11.29)").calories)
    }

    @Test
    fun `reads inline calories`() {
        assertEquals(
            MenuItem("Angus Burger Combo", price = "$16.39", calories = "710–1110 Cal"),
            parseMenuItem("Angus Burger Combo 710-1110 cals ($16.39)")
        )
    }

    @Test
    fun `reads parenthesised calories`() {
        assertEquals(MenuItem("Iced Coffee", calories = "290–380 Cal"), parseMenuItem("Iced Coffee (Cals: 290-380)"))
    }

    @Test
    fun `reads calories written before the number`() {
        assertEquals(
            MenuItem("POUTINE", price = "$9.49", calories = "840 Cal"),
            parseMenuItem("POUTINE - CALS 840 ($9.49)")
        )
    }

    @Test
    fun `words containing cal are not calories`() {
        assertEquals(MenuItem("Tropical Tornado", price = "$9.90"), parseMenuItem("Tropical Tornado ($9.90)"))
        assertNull(parseMenuItem("2 Calzones ($18.00)").calories)
        assertNull(parseMenuItem("Single California Classic ($11.99)").calories)
    }

    @Test
    fun `falls back to the raw string when nothing is left for the name`() {
        assertEquals("($5.00)", parseMenuItem("($5.00)").name)
    }
}
