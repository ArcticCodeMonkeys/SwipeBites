import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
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
        this.email = email
        this.password = password
    }
}

suspend fun signUpWithEmail(email: String, password: String) {
    try {
        supabase.auth.signUpWith(Email) {
            this.email = email
            this.password = password
        }
    } catch (e: Exception) {
        val message = e.message.orEmpty()
        if (
            message.contains("already", ignoreCase = true) ||
            message.contains("registered", ignoreCase = true) ||
            message.contains("exists", ignoreCase = true)
        ) {
            throw IllegalStateException("An account with this email already exists.")
        }
        throw e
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

    val profiles = supabase
        .from("profiles")
        .select {
            filter {
                eq("id", user.id)
            }
        }
        .decodeList<JsonObject>()

    val profile = profiles.firstOrNull()?.toProfile()
        ?: Profile(
            id = user.id,
            username = user.email?.substringBefore("@"),
            avatar_url = null
        ).also { newProfile ->
            supabase
                .from("profiles")
                .insert(
                    buildJsonObject {
                        put("id", JsonPrimitive(newProfile.id))
                        put(
                            "username",
                            newProfile.username?.let(::JsonPrimitive) ?: JsonNull
                        )
                        put("avatar_url", JsonNull)
                    }
                )
        }

    return profile
}

suspend fun updateProfile(profile: Profile) {
    println(
        "Profile update: id=${profile.id}, username=${profile.username}, " +
            "preferences=${profile.preferences?.size ?: 0}, " +
            "dietaryRestrictions=${profile.dietary_restrictions?.size ?: 0}, " +
            "avatarUrl=${profile.avatar_url}"
    )
    try {
        supabase
            .from("profiles")
            .update(
                buildJsonObject {
                    put("username", profile.username?.let(::JsonPrimitive) ?: JsonNull)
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
        .select {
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
    val targetUsername = username.trim()
    require(targetUsername.isNotBlank()) { "Enter a username" }
    val target = supabase.from("profiles").select {
        filter { eq("username", targetUsername) }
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
        supabase.from("profiles").select {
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

private fun JsonObject.toProfile(): Profile {
    return Profile(
        id = this["id"]?.jsonPrimitive?.content
            ?: error("Profile response is missing id"),
        username = this["username"]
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
