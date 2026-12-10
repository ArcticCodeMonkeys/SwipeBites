import io.github.jan.supabase.postgrest.exception.PostgrestRestException

// Pure helpers for profiles and queries. They live apart from SupabaseClient.kt because calling
// anything in that file first builds the `supabase` client, which tests can't always do.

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
        // PostgREST also reads * as %, and there's no escape for it
        .replace("*", "")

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
