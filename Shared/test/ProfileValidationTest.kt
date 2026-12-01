import kotlin.test.*

class ProfileValidationTest {

    @Test
    fun `normalizeUsername trims whitespace and rejects blanks`() {
        assertEquals("josh", normalizeUsername("  josh  "))
        assertNull(normalizeUsername("   "))
        assertNull(normalizeUsername(""))
        assertNull(normalizeUsername(null))
    }

    @Test
    fun `normalizeEmail trims and lowercases`() {
        assertEquals("josh@uwaterloo.ca", normalizeEmail("  Josh@UWaterloo.CA "))
        assertNull(normalizeEmail("   "))
        assertNull(normalizeEmail(null))
    }

    @Test
    fun `defaultUsernameCandidates includes email prefix and uuid fallbacks`() {
        val candidates = defaultUsernameCandidates(
            email = "alex@uwaterloo.ca",
            userId = "12345678-abcd-ef01-2345-6789abcdef01"
        )
        assertEquals(
            listOf(
                "alex",
                "alex_1234",
                "alex_12345678",
                "user_12345678abcdef0123456789abcdef01"
            ),
            candidates
        )
    }

    @Test
    fun `defaultUsernameCandidates falls back to uuid when email is missing`() {
        val candidates = defaultUsernameCandidates(
            email = null,
            userId = "abcdef12-3456-7890-abcd-ef1234567890"
        )
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.isNotBlank() })
        assertEquals("user_abcdef12", candidates.first())
    }

    @Test
    fun `escapeLikePattern escapes SQL wildcard characters`() {
        assertEquals("""a\%b\_c\\d""", escapeLikePattern("""a%b_c\d"""))
    }

    @Test
    fun `isUniqueViolation matches postgres 23505 errors and column hints`() {
        val usernameErr = IllegalStateException(
            """duplicate key value violates unique constraint "profiles_username_lower_uidx" (code 23505)"""
        )
        val emailErr = IllegalStateException(
            """ERROR: duplicate key value violates unique constraint "profiles_email_unique""""
        )
        val networkErr = IllegalStateException("Connection timed out")

        assertTrue(isUniqueViolation(usernameErr))
        assertTrue(isUniqueViolation(usernameErr, "username"))
        assertFalse(isUniqueViolation(usernameErr, "email"))
        assertTrue(isUsernameUniqueViolation(usernameErr))
        assertFalse(isEmailUniqueViolation(usernameErr))

        assertTrue(isUniqueViolation(emailErr, "email"))
        assertFalse(isUniqueViolation(emailErr, "username"))
        assertTrue(isEmailUniqueViolation(emailErr))
        assertFalse(isUsernameUniqueViolation(emailErr))

        assertFalse(isUniqueViolation(networkErr))
    }

    @Test
    fun `username containing the word email is not misclassified as email conflict`() {
        val err = IllegalStateException(
            """duplicate key value violates unique constraint "profiles_username_unique" Detail: Key (username)=(myemail) already exists."""
        )
        assertTrue(isUsernameUniqueViolation(err))
        assertFalse(isEmailUniqueViolation(err))
    }
}
