import model.FilterCriteria

fun combineFilters(filters: Collection<FilterCriteria>): FilterCriteria {
    if (filters.isEmpty()) return FilterCriteria()

    return FilterCriteria(
        maxDistanceKm = filters.minOf { it.maxDistanceKm },
        minimumRating = filters.maxOf { it.minimumRating },
        maxPriceLevel = filters.mapNotNull { it.maxPriceLevel }
            .minByOrNull { priceLevelRank(it) },
        vegetarian = filters.any { it.vegetarian },
        vegan = filters.any { it.vegan },
        halal = filters.any { it.halal },
        glutenFree = filters.any { it.glutenFree }
    )
}

private fun priceLevelRank(level: String): Int = when (level) {
    "$" -> 1
    "$$" -> 2
    "$$$" -> 3
    else -> Int.MAX_VALUE
}
