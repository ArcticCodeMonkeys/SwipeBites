// AI-generated: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6), and
// reviewed by Savit and Carter.
// The requirements and plan are in ~Documentation/genai/server-refactor/.

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException

/** What checking a client's Supabase access token found. */
sealed interface Verification {
    data class Verified(val accountId: String) : Verification

    /** Missing, expired, revoked or forged. The client should refresh its token and try again. */
    data object Rejected : Verification

    /** Supabase couldn't be reached or failed, so the token couldn't be checked either way. */
    data object Unavailable : Verification
}

/** Turns a client's access token into the account it belongs to. Never trust an account ID the client sends. */
interface AccountVerifier {
    suspend fun verify(accessToken: String?): Verification
}

/** Asks Supabase Auth about each token: one network call per join, and it notices revoked tokens. */
class SupabaseAccountVerifier(private val supabase: SupabaseClient) : AccountVerifier {
    override suspend fun verify(accessToken: String?): Verification {
        val token = accessToken?.trim()?.takeIf { it.isNotEmpty() } ?: return Verification.Rejected
        return try {
            Verification.Verified(supabase.auth.retrieveUser(token).id)
        } catch (e: RestException) {
            // 4xx means Supabase looked at the token and refused it; 5xx means Supabase itself failed
            if (e.statusCode in 400..499) Verification.Rejected else Verification.Unavailable
        } catch (e: Exception) {
            println("Unable to verify access token: ${e.message}")
            Verification.Unavailable
        }
    }
}

/** Reads the token from an `Authorization: Bearer <token>` header. */
fun bearerToken(authorizationHeader: String?): String? =
    authorizationHeader
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substring("Bearer ".length)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
