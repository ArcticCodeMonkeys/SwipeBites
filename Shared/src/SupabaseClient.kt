import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

data class Profile(
    val id: String,
    val username: String? = null,
    val avatar_url: String? = null
)

val supabase = createSupabaseClient(
    supabaseUrl = Secrets.supabaseUrl,
    supabaseKey = Secrets.supabasePublishableKey
) {
    install(Auth)
    install(Postgrest)
}

suspend fun signInWithGoogle() {
    supabase.auth.signInWith(Google)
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
            ?.content
    )
}
