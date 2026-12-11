// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/rec-engine/.

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * One account's swipe totals, weighted by age: everything its taste is computed from.
 *
 * A restaurant with m cuisines gives each of them 1/m of the swipe. Totals are as of
 * [asOfEpochMs]; [TasteModel.decayedTo] ages them to a later time. Stored as `user_taste.vector`.
 */
@Serializable
data class TasteHistory(
    val likes: Double = 0.0,
    val swipes: Double = 0.0,
    val cuisines: Map<CuisineCategory, CuisineCounts> = emptyMap(),
    val asOfEpochMs: Long = 0L
) {
    val isEmpty: Boolean get() = swipes == 0.0
}

@Serializable
data class CuisineCounts(val likes: Double = 0.0, val swipes: Double = 0.0)

/**
 * The taste update rule, used at two speeds: slowly for the stored vector, which also starts
 * from the member's profile picks, and quickly within a session (see [SessionAdaptation]).
 *
 * For cuisine c, with n_c weighted swipes on it, likes_c of them likes, and an overall like
 * rate p:
 *
 *     v_c = ( P_c · K  +  2 · (likes_c − p · n_c) ) / (n_c + K),  clamped to [-1, 1]
 *
 *  - P_c is the profile prior: [PICKED] for a picked cuisine, 0 (neutral) for the rest.
 *  - likes_c / n_c − p is how much more the member likes c than they like restaurants in general
 *    (doubled by [LEARNED_SCALE]).
 *    Measuring against their own like rate is what discounts someone who likes everything (their
 *    likes are expected, so they carry almost no signal), and makes dislikes negative.
 *  - K is how many swipes on a cuisine it takes for learned taste to count as much as the prior,
 *    so the vector moves away from the profile picks cuisine by cuisine as evidence arrives.
 *
 * Every v_c is in [-1, 1]. Constants were chosen with an offline simulation of returning groups.
 */
object TasteModel {
    /** Stored with each vector. Bump it when this rule changes, so stored vectors are rebuilt. */
    const val FORMULA_VERSION = 1

    /** A swipe counts half as much after this long. */
    const val HALF_LIFE_DAYS = 90.0

    /**
     * K for the stored vector: after 1 swipe on a cuisine, learned taste and the profile pick
     * already count equally. Tuned in the offline simulation (K = 3 and 5 were slower).
     */
    const val STORED_CONFIDENCE = 1.0

    /** K within a session, where there's no profile prior. The simulation was flat from 0.5 to 2. */
    const val SESSION_CONFIDENCE = 1.0

    const val PICKED = 1.0

    /**
     * The learned term is doubled so a typical member (p ≈ 0.5) spans [-1, 1], the same scale as
     * [PICKED]. Without it, likes that confirm a pick would still pull its value down. Someone who
     * likes everything stays near 0 either way, because 1 − p is small.
     */
    const val LEARNED_SCALE = 2.0

    /** Swipes on a cuisine before we tell the member what we've learned about it. */
    const val CONFIDENT_SWIPES = 5.0

    /** Imagined likes and dislikes added to the like rate, so a handful of swipes stays near 50%. */
    private const val PRIOR_LIKES = 2.0
    private const val PRIOR_DISLIKES = 2.0

    private const val DAY_MS = 24 * 60 * 60 * 1000.0

    /** Smoothed overall like rate. */
    fun likeRate(history: TasteHistory): Double =
        (history.likes + PRIOR_LIKES) / (history.swipes + PRIOR_LIKES + PRIOR_DISLIKES)

    /** Adds one swipe on a restaurant with [categories], counted at [weight]. */
    fun add(history: TasteHistory, categories: Set<CuisineCategory>, liked: Boolean, weight: Double = 1.0): TasteHistory {
        val like = if (liked) weight else 0.0
        val share = if (categories.isEmpty()) 0.0 else 1.0 / categories.size
        val cuisines = history.cuisines.toMutableMap()
        categories.forEach { category ->
            val counts = cuisines[category] ?: CuisineCounts()
            cuisines[category] = CuisineCounts(counts.likes + like * share, counts.swipes + weight * share)
        }
        return history.copy(likes = history.likes + like, swipes = history.swipes + weight, cuisines = cuisines)
    }

    /** Ages every total from [TasteHistory.asOfEpochMs] to [nowMs]. */
    fun decayedTo(history: TasteHistory, nowMs: Long): TasteHistory {
        if (history.isEmpty) return history.copy(asOfEpochMs = nowMs)
        val factor = decay(nowMs - history.asOfEpochMs)
        return TasteHistory(
            likes = history.likes * factor,
            swipes = history.swipes * factor,
            cuisines = history.cuisines.mapValues { (_, c) -> CuisineCounts(c.likes * factor, c.swipes * factor) },
            asOfEpochMs = nowMs
        )
    }

    /** Builds a history from scratch from raw swipes: (categories, liked, epoch ms). */
    fun build(swipes: List<Triple<Set<CuisineCategory>, Boolean, Long>>, nowMs: Long): TasteHistory =
        swipes.fold(TasteHistory(asOfEpochMs = nowMs)) { history, (categories, liked, atMs) ->
            add(history, categories, liked, weight = decay(nowMs - atMs))
        }

    private fun decay(ageMs: Long): Double = 0.5.pow(ageMs.coerceAtLeast(0) / (HALF_LIFE_DAYS * DAY_MS))
}

/** A member's taste per cuisine, from their profile picks and [history]. See [TasteModel]. */
class TasteVector(
    private val picks: Set<CuisineCategory>,
    private val history: TasteHistory,
    private val confidence: Double = TasteModel.STORED_CONFIDENCE
) {
    /** Nothing to go on: no profile picks and no swipes. */
    val isEmpty: Boolean = picks.isEmpty() && history.isEmpty

    private val likeRate = TasteModel.likeRate(history)

    /** v_c in [-1, 1]: positive means the member likes [category] more than most restaurants. */
    fun value(category: CuisineCategory): Double {
        val prior = if (category in picks) TasteModel.PICKED else 0.0
        val counts = history.cuisines[category] ?: CuisineCounts()
        val denominator = counts.swipes + confidence
        val learned = TasteModel.LEARNED_SCALE * (counts.likes - likeRate * counts.swipes)
        return ((prior * confidence + learned) / denominator).coerceIn(-1.0, 1.0)
    }

    /**
     * How much the member should like a restaurant with [categories]: Σ v_c / √m over its m
     * cuisines, clamped to [-1, 1]; 0 for one with none.
     *
     * That's the dot product with the restaurant's unit-length cuisine vector. With profile picks
     * only, it equals the old cosine similarity. Unlike cosine, it doesn't divide out the member's
     * vector length, which would make the weak, flat vector of someone who likes everything score
     * as strongly as anyone's. Dividing by √m rather than m keeps a place that serves your
     * favourite alongside another cuisine from being halved.
     */
    fun affinity(categories: Set<CuisineCategory>): Double =
        if (categories.isEmpty()) 0.0
        else (categories.sumOf(::value) / sqrt(categories.size.toDouble())).coerceIn(-1.0, 1.0)

    /**
     * Whether to say the member likes [category] (in a card's reason). Learned values level off
     * near 1 − p, about 0.5 for someone who likes half of what they see, so the bar sits below that.
     */
    fun likes(category: CuisineCategory): Boolean = value(category) >= LIKES_THRESHOLD

    private companion object {
        const val LIKES_THRESHOLD = 0.25
    }

    /** Cuisines with enough swipes to show the member as "cuisines we think you like", best first. */
    fun confidentLikes(): List<CuisineCategory> =
        history.cuisines
            .filter { (category, counts) -> counts.swipes >= TasteModel.CONFIDENT_SWIPES && value(category) > 0.0 }
            .keys
            .sortedByDescending(::value)
}
