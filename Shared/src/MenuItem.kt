/**
 * One dish from a restaurant's menu. The scrapers in `~Scripts/` store each dish in
 * `locations.menu_items` as a single string, like "Big Mac [550 Cals] ($8.49)"; [parseMenuItem]
 * splits that back into parts the UI can lay out.
 */
data class MenuItem(
    val name: String,
    /** As scraped, e.g. "$8.49". */
    val price: String? = null,
    /** e.g. "550 Cal" or "490–630 Cal", when the menu lists it. */
    val calories: String? = null
)

private const val NUMBER = """\d[\d,]*(?:\.\d+)?"""
private const val RANGE = """($NUMBER)(?:\s*-\s*($NUMBER))?"""

// A price is always the last thing in the string, in parentheses
private val PRICE = Regex("""\s*\((\$\s?$NUMBER)\)\s*$""")

// Chain menus write calories four ways: "[490-630 Cals]", "(Cals: 290-380)", "- CALS 530" and
// "410 cals"
private val CALORIES = listOf(
    Regex("""\s*\[\s*$RANGE\s*cals?\s*]""", RegexOption.IGNORE_CASE),
    Regex("""\s*\(\s*cals?:?\s*$RANGE\s*\)""", RegexOption.IGNORE_CASE),
    Regex("""\s*\bcals?\b:?\s*$RANGE""", RegexOption.IGNORE_CASE),
    Regex("""\s*\b$RANGE\s*cals?\b""", RegexOption.IGNORE_CASE)
)

fun parseMenuItem(raw: String): MenuItem {
    var rest = raw.trim()

    val price = PRICE.find(rest)?.let { match ->
        rest = rest.removeRange(match.range)
        match.groupValues[1].replace(" ", "")
    }

    val calories = CALORIES.firstNotNullOfOrNull { it.find(rest) }?.let { match ->
        rest = rest.removeRange(match.range)
        val low = match.groupValues[1].withoutZeroDecimal()
        val high = match.groupValues[2].takeIf { it.isNotEmpty() }?.withoutZeroDecimal()
        if (high == null) "$low Cal" else "$low–$high Cal"
    }

    val name = rest.replace(Regex("""\s+"""), " ").trim(' ', '-', '–', '•', '|', ':', ',')
    // Never show an empty row; fall back to the string as scraped
    return MenuItem(name = name.ifEmpty { raw.trim() }, price = price, calories = calories)
}

// "530.0" -> "530"
private fun String.withoutZeroDecimal(): String = removeSuffix(".0")
