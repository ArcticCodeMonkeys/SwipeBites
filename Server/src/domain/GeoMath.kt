import kotlin.math.*

private const val EARTH_RADIUS_KM = 6371.0

/**
 * Haversine formula: great-circle distance between two lat/lng points in km.
 */
fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    val c = 2 * asin(sqrt(a))
    return EARTH_RADIUS_KM * c
}

/**
 * Maps price level strings to an ordinal rank (Free = 0 … $$$$ = 4).
 * Returns null for values we don't recognize so callers can pick their own default.
 */
fun priceRankOrNull(level: String?): Int? = when (level?.trim()) {
    "Free", "PRICE_LEVEL_FREE" -> 0
    "$", "PRICE_LEVEL_INEXPENSIVE" -> 1
    "$$", "PRICE_LEVEL_MODERATE" -> 2
    "$$$", "PRICE_LEVEL_EXPENSIVE" -> 3
    "$$$$", "PRICE_LEVEL_VERY_EXPENSIVE" -> 4
    else -> null
}

/** Price rank used for filtering and scoring. Unknown values default to rank 2 (moderate). */
fun priceRank(level: String?): Int = priceRankOrNull(level) ?: 2
