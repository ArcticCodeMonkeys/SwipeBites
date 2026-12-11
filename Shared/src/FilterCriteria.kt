// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and reviewed by Carter:
// the comments only. See the GenAI section of the README.

package model

import kotlinx.serialization.Serializable

/** Hard filters applied to the single deck shared by every session participant. */
@Serializable
data class FilterCriteria(
    val maxDistanceKm: Float = 50f,
    val minimumRating: Float = 1f,
    val maxPriceLevel: String? = null,
    val vegetarian: Boolean = false,
    val vegan: Boolean = false,
    val halal: Boolean = false,
    val glutenFree: Boolean = false
)
