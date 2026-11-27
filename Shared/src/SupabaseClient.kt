import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.contentOrNull
import io.ktor.http.ContentType
import avatar.AvatarImage
import kotlin.random.Random

data class Profile(
    val id: String,
    val username: String? = null,
    val email: String? = null,
    val avatar_url: String? = null,
    val created_at: String? = null,
    val weights: Double? = null,
    val swipes: List<String>? = null,
    val recent_swiptes: List<String>? = null,
    val friend_count: Int? = null,
    val friend_list: List<String>? = null,
    val preferences: List<String>? = null,
    val dietary_restrictions: List<String>? = null,
    val location: String? = null
)

class UsernameAlreadyTakenException(
    message: String = "That username is already taken. Please choose another."
) : IllegalStateException(message)

class EmailAlreadyRegisteredException(
    message: String = "An account with this email already exists."
) : IllegalStateException(message)

val supabase = createSupabaseClient(
    supabaseUrl = Secrets.supabaseUrl,
    supabaseKey = Secrets.supabasePublishableKey
) {
    install(Auth)
    install(Postgrest)
    install(Storage)
}

suspend fun signInWithGoogle() {
    supabase.auth.signInWith(Google) {
        // Always show Google's account picker so a second account can sign in on the same device
        queryParams["prompt"] = "select_account"
    }
}

suspend fun signInWithEmail(email: String, password: String) {
    supabase.auth.signInWith(Email) {
        this.email = email.trim()
        this.password = password
    }
}

suspend fun signUpWithEmail(email: String, password: String) {
    val createdUser = try {
        supabase.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    } catch (e: Exception) {
        val message = e.message.orEmpty()
        if (
            message.contains("already", ignoreCase = true) ||
            message.contains("registered", ignoreCase = true) ||
            message.contains("exists", ignoreCase = true)
        ) {
            throw EmailAlreadyRegisteredException()
        }
        throw e
    }

    // When email confirmation is enabled in Supabase, signUpWith succeeds without starting a session.
    // For duplicate emails with confirmation enabled, Supabase returns a user with empty identities.
    if (supabase.auth.currentSessionOrNull() == null) {
        if (createdUser?.identities?.isEmpty() == true) {
            throw EmailAlreadyRegisteredException()
        }
        throw IllegalStateException("Please confirm your email before signing in.")
    }
}

suspend fun signOut() {
    supabase.auth.signOut()
}

/**
 * The signed-in user's access token for the SwipeBites server, or null when signed out.
 * With [refresh], the session is refreshed first, for when the server rejected the current token.
 */
suspend fun accessToken(refresh: Boolean = false): String? {
    if (refresh) {
        try {
            supabase.auth.refreshCurrentSession()
        } catch (e: Exception) {
            println("Unable to refresh the sign-in session: ${e.message}")
            return null
        }
    }
    return supabase.auth.currentAccessTokenOrNull()
}

suspend fun loadCurrentProfile(): Profile {
    val user = supabase.auth.currentUserOrNull()
        ?: error("User is not logged in")

    val existing = fetchProfileById(user.id)
    if (existing != null) return existing

    val normalizedEmail = normalizeEmail(user.email)
    val candidates = defaultUsernameCandidates(normalizedEmail, user.id)
    var lastError: Exception? = null

    for (candidateUsername in candidates) {
        try {
            supabase
                .from("profiles")
                .insert(
                    buildJsonObject {
                        put("id", JsonPrimitive(user.id))
                        put("username", JsonPrimitive(candidateUsername))
                        if (normalizedEmail != null) {
                            put("email", JsonPrimitive(normalizedEmail))
                        }
                        put("avatar_url", JsonNull)
                    }
                )
            return Profile(
                id = user.id,
                username = candidateUsername,
                email = normalizedEmail,
                avatar_url = null
            )
        } catch (e: Exception) {
            when {
                isPrimaryKeyUniqueViolation(e) -> {
                    fetchProfileById(user.id)?.let { return it }
                    throw e
                }
                isUsernameUniqueViolation(e) -> {
                    lastError = e
                    continue
                }
                isEmailUniqueViolation(e) -> {
                    throw EmailAlreadyRegisteredException()
                }
                else -> throw e
            }
        }
    }

    throw lastError ?: UsernameAlreadyTakenException("Unable to assign a unique username for this account.")
}

private suspend fun fetchProfileById(userId: String): Profile? {
    val profiles = supabase
        .from("profiles")
        .select {
            filter {
                eq("id", userId)
            }
        }
        .decodeList<JsonObject>()
    return profiles.firstOrNull()?.toProfile()
}

suspend fun updateProfile(profile: Profile) {
    val trimmedUsername = normalizeUsername(profile.username)
        ?: throw IllegalArgumentException("Username cannot be empty.")

    println(
        "Profile update: id=${profile.id}, username=$trimmedUsername, " +
            "preferences=${profile.preferences?.size ?: 0}, " +
            "dietaryRestrictions=${profile.dietary_restrictions?.size ?: 0}, " +
            "avatarUrl=${profile.avatar_url}"
    )
    try {
        supabase
            .from("profiles")
            .update(
                buildJsonObject {
                    put("username", JsonPrimitive(trimmedUsername))
                    put("avatar_url", profile.avatar_url?.let(::JsonPrimitive) ?: JsonNull)
                    put("location", profile.location?.let(::JsonPrimitive) ?: JsonNull)
                    put("preferences", JsonArray(profile.preferences.orEmpty().map(::JsonPrimitive)))
                    put(
                        "dietary_restrictions",
                        JsonArray(profile.dietary_restrictions.orEmpty().map(::JsonPrimitive))
                    )
                    put("friend_list", JsonArray(profile.friend_list.orEmpty().map(::JsonPrimitive)))
                    put("friend_count", JsonPrimitive(profile.friend_count ?: profile.friend_list.orEmpty().size))
                }
            ) {
                filter {
                    eq("id", profile.id)
                }
            }
    } catch (e: Exception) {
        if (isUsernameUniqueViolation(e)) {
            throw UsernameAlreadyTakenException()
        }
        println("Profile update failed for id=${profile.id}: ${e.stackTraceToString()}")
        throw e
    }
    println("Profile update complete: id=${profile.id}")
}

suspend fun updateProfileSwipes(
    profileId: String,
    sessionSwipes: Map<String, Boolean>
): List<String> {
    val profiles = supabase
        .from("profiles")
        .select(columns = Columns.list("swipes")) {
            filter {
                eq("id", profileId)
            }
        }
        .decodeList<JsonObject>()

    val currentSwipes = profiles.firstOrNull()?.get("swipes").asStringList().orEmpty()
    val updatedSwipes = currentSwipes
        .filterNot { restaurantName ->
            sessionSwipes[restaurantName] == false
        }
        .plus(sessionSwipes.filterValues { it }.keys)
        .distinct()

    supabase
        .from("profiles")
        .update(
            buildJsonObject {
                put("swipes", JsonArray(updatedSwipes.map(::JsonPrimitive)))
            }
        ) {
            filter {
                eq("id", profileId)
            }
        }

    return updatedSwipes
}

suspend fun addFriendByUsername(profile: Profile, username: String): Profile {
    val targetUsername = normalizeUsername(username)
        ?: throw IllegalArgumentException("Enter a username")
    val target = supabase.from("profiles").select(columns = Columns.list("id", "username")) {
        filter { ilike("username", escapeLikePattern(targetUsername)) }
    }.decodeList<JsonObject>().firstOrNull()
        ?: error("No user found with that username")
    val targetId = target["id"]?.jsonPrimitive?.content
        ?: error("The matching profile is missing an ID")
    require(targetId != profile.id) { "You cannot add yourself as a friend" }

    val friends = profile.friend_list.orEmpty()
    if (targetId in friends) return profile
    val updated = profile.copy(friend_list = friends + targetId, friend_count = friends.size + 1)
    supabase.from("profiles").update(buildJsonObject {
        put("friend_list", JsonArray(updated.friend_list.orEmpty().map(::JsonPrimitive)))
        put("friend_count", JsonPrimitive(updated.friend_count ?: updated.friend_list.orEmpty().size))
    }) {
        filter { eq("id", profile.id) }
    }
    return updated
}

suspend fun loadFriendUsernames(friendIds: List<String>): List<String> =
    friendIds.mapNotNull { friendId ->
        supabase.from("profiles").select(columns = Columns.list("username")) {
            filter { eq("id", friendId) }
        }.decodeList<JsonObject>().firstOrNull()?.get("username")
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.content
    }

suspend fun uploadProfileAvatar(profileId: String, image: AvatarImage): String {
    val path = "$profileId.jpg"
    println("Avatar upload started: bucket=avatars, path=$path, bytes=${image.bytes.size}")
    try {
        supabase.storage
            .from("avatars")
            .upload(path, image.bytes) {
                upsert = true
                contentType = ContentType.Image.JPEG
            }
    } catch (e: Exception) {
        println(
            "Avatar upload failed: bucket=avatars, path=$path. " +
                "Check storage.objects RLS policies: ${e.stackTraceToString()}"
        )
        throw e
    }

    val url = supabase.storage.from("avatars").publicUrl(path) +
        "?v=${Random.nextLong().toString().replace("-", "")}"
    println("Avatar upload complete: path=$path, publicUrl=$url")
    return url
}

internal fun normalizeUsername(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() }

internal fun normalizeEmail(raw: String?): String? =
    raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

internal fun defaultUsernameCandidates(email: String?, userId: String): List<String> {
    val compactId = userId.replace("-", "").ifBlank { "user" }
    val base = normalizeUsername(email?.substringBefore("@"))
        ?: "user_${compactId.take(8)}"

    return listOf(
        base,
        "${base}_${compactId.take(4)}",
        "${base}_${compactId.take(8)}",
        "user_$compactId"
    ).distinct()
}

internal fun escapeLikePattern(value: String): String =
    value
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

internal fun isUniqueViolation(error: Throwable, hint: String? = null): Boolean {
    val causes = generateSequence(error) { it.cause }.toList()
    val hasCode23505 = causes.any { (it as? PostgrestRestException)?.code == "23505" }
    val messages = causes
        .flatMap { cause ->
            val pg = cause as? PostgrestRestException
            listOfNotNull(
                cause.message,
                pg?.error,
                pg?.code,
                pg?.hint,
                pg?.details?.toString()
            )
        }
        .joinToString(" ")
        .lowercase()

    val isDuplicate = hasCode23505 ||
        "23505" in messages ||
        "duplicate key" in messages ||
        "unique constraint" in messages ||
        "already exists" in messages

    if (!isDuplicate) return false
    return hint == null || hint.lowercase() in messages
}

internal fun isPrimaryKeyUniqueViolation(error: Throwable): Boolean =
    isUniqueViolation(error, "profiles_pkey") || isUniqueViolation(error, "key (id)")

internal fun isUsernameUniqueViolation(error: Throwable): Boolean =
    isUniqueViolation(error, "profiles_username") ||
        isUniqueViolation(error, "key (username)") ||
        isUniqueViolation(error, "key (lower(username))") ||
        (isUniqueViolation(error, "username") && !isEmailConstraintMentioned(error))

internal fun isEmailUniqueViolation(error: Throwable): Boolean =
    isUniqueViolation(error) && isEmailConstraintMentioned(error)

private fun isEmailConstraintMentioned(error: Throwable): Boolean {
    val text = generateSequence(error) { it.cause }
        .flatMap { listOfNotNull(it.message, (it as? PostgrestRestException)?.error, (it as? PostgrestRestException)?.details?.toString()) }
        .joinToString(" ")
        .lowercase()
    return "profiles_email" in text || "key (email)" in text || "key (lower(email))" in text
}

private fun JsonObject.toProfile(): Profile {
    return Profile(
        id = this["id"]?.jsonPrimitive?.content
            ?: error("Profile response is missing id"),
        username = this["username"]
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.content,
        email = this["email"]
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.content,
        avatar_url = this["avatar_url"]
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.content,
        created_at = this["created_at"]
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.content,
        weights = this["weights"].numberOrNull(),
        swipes = this["swipes"].asStringList(),
        recent_swiptes = this["recent_swiptes"].asStringList(),
        friend_count = this["friend_count"].intOrNull(),
        friend_list = this["friend_list"].asStringList(),
        preferences = this["preferences"].asStringList(),
        dietary_restrictions = this["dietary_restrictions"].asStringList(),
        location = this["location"]
            ?.takeUnless { it is JsonNull }
            ?.jsonPrimitive
            ?.content
    )
}

private fun kotlinx.serialization.json.JsonElement?.asStringList(): List<String>? {
    return (this as? JsonArray)?.mapNotNull {
        (it as? JsonPrimitive)?.contentOrNull
    }
}

private fun kotlinx.serialization.json.JsonElement?.numberOrNull(): Double? {
    return (this as? JsonPrimitive)?.doubleOrNull
}

private fun kotlinx.serialization.json.JsonElement?.intOrNull(): Int? {
    return (this as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
}
