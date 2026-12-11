// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

/**
 * Coarse cuisine categories that both restaurant tags and profile preferences map onto.
 *
 * The `locations` table has ~120 free-form tags ("Ramen", "Sushi", "Japanese", ...) while
 * profiles store a handful of picks ("Sushi", "Cafes", ...). Mapping both onto the same
 * small set of categories lets us compare a user's taste with a restaurant directly.
 */
enum class CuisineCategory(val displayName: String, vararg tags: String) {
    CAFE("Cafe", "cafe", "cafes", "coffee", "coffee roastery", "coffee stand", "tea house", "bubble tea"),
    BAKERY_DESSERT(
        "Dessert", "bakery", "pastries", "dessert", "desserts", "confectionery",
        "ice cream", "donuts", "chocolate shop", "cake shop", "bagel shop"
    ),
    FAST_FOOD("Fast Food", "fast food", "burgers", "chicken", "chicken wings", "fried chicken", "quick bite"),
    PIZZA_ITALIAN("Italian", "pizza", "italian", "pasta"),
    EAST_ASIAN("Asian", "asian", "chinese", "noodles", "asian fusion", "chinese noodle"),
    JAPANESE("Japanese", "japanese", "sushi", "ramen"),
    KOREAN("Korean", "korean", "korean bbq"),
    SOUTHEAST_ASIAN("Southeast Asian", "thai", "vietnamese"),
    INDIAN("Indian", "indian", "north indian", "south indian", "pakistani"),
    MIDDLE_EASTERN(
        "Middle Eastern", "middle eastern", "mediterranean", "shawarma", "greek", "turkish",
        "lebanese", "falafel", "kebab shop"
    ),
    MEXICAN("Mexican", "mexican", "tacos", "burrito"),
    BAR_PUB(
        "Bar & Pub", "bar", "bar and grill", "pub", "sports bar", "cocktail bar",
        "lounge bar", "brewery", "wine bar", "gastropub", "irish pub", "brewpub", "beer garden", "hookah bar"
    ),
    BREAKFAST("Breakfast", "breakfast", "brunch"),
    SANDWICH_DELI("Sandwiches", "sandwich shop", "sandwiches", "deli"),
    AMERICAN_GRILL("American", "american", "canadian", "steakhouse", "bbq", "bar and grill"),
    FINE_DINING("Fine Dining", "fine dining", "contemporary", "bistro", "french", "european", "expensive"),
    HEALTHY("Healthy", "healthy", "salad", "smoothies", "juice shop", "acai shop"),
    SEAFOOD("Seafood", "seafood");

    val tags: Set<String> = tags.toSet()
}

object CuisineTaxonomy {
    private val categoriesByTag: Map<String, Set<CuisineCategory>> =
        CuisineCategory.entries
            .flatMap { category -> category.tags.map { tag -> tag to category } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, categories) -> categories.toSet() }

    /** Profile dietary picks → the flag spelling used in the `locations` table. */
    private val dietaryFlagsByPreference = mapOf(
        "halal" to "halal",
        "vegan" to "vegan",
        "vegetarian" to "vegetarian",
        "gluten free" to "gluten-free",
        "gluten-free" to "gluten-free"
    )

    /** Every category any of [tags] belongs to. Unknown tags ("Budget", "Late Night") are ignored. */
    fun categoriesFor(tags: Collection<String>): Set<CuisineCategory> =
        tags.flatMapTo(mutableSetOf()) { categoriesByTag[normalize(it)].orEmpty() }

    /** Dietary flags implied by a profile's preference list (e.g. "Gluten Free" → "gluten-free"). */
    fun dietaryFlagsFor(preferences: Collection<String>): Set<String> =
        preferences.mapNotNullTo(mutableSetOf()) { dietaryFlagsByPreference[normalize(it)] }

    private fun normalize(tag: String): String = tag.trim().lowercase()
}
