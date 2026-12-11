// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter.
// See the GenAI section of the README.

package viewModel

import IncorrectPasswordException
import changePassword
import currentAccountHasPassword
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Supabase's minimum, also checked at sign-up. */
const val MIN_PASSWORD_LENGTH = 6

data class PasswordUiState(
    /** Whether the account signs in with a password; null until known. Google-only accounts have none. */
    val hasPassword: Boolean? = null,
    val isSaving: Boolean = false,
    val error: String? = null,
    /** True after a successful change, until the form is opened again. */
    val changed: Boolean = false
)

/** The Supabase calls [PasswordViewModel] makes, so tests can pass a fake. */
interface PasswordBackend {
    suspend fun hasPassword(): Boolean
    suspend fun change(currentPassword: String, newPassword: String)
}

object SupabasePasswordBackend : PasswordBackend {
    override suspend fun hasPassword() = currentAccountHasPassword()
    override suspend fun change(currentPassword: String, newPassword: String) =
        changePassword(currentPassword, newPassword)
}

/** Changing the signed-in user's password, for accounts that have one. */
class PasswordViewModel(private val backend: PasswordBackend = SupabasePasswordBackend) {

    private val _uiState = MutableStateFlow(PasswordUiState())
    val uiState = _uiState.asStateFlow()

    /** Finds out whether the signed-in account has a password. A failure leaves it unknown. */
    suspend fun refresh() {
        val hasPassword = try {
            backend.hasPassword()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("Unable to check the account's sign-in methods: ${e.message}")
            null
        }
        _uiState.update { it.copy(hasPassword = hasPassword) }
    }

    fun signOut() {
        _uiState.value = PasswordUiState()
    }

    /** Clears the last error or success, for a freshly opened form. */
    fun resetForm() {
        _uiState.update { it.copy(isSaving = false, error = null, changed = false) }
    }

    suspend fun change(currentPassword: String, newPassword: String, confirmation: String) {
        if (_uiState.value.isSaving) return
        passwordChangeError(currentPassword, newPassword, confirmation)?.let { error ->
            _uiState.update { it.copy(error = error, changed = false) }
            return
        }
        _uiState.update { it.copy(isSaving = true, error = null, changed = false) }
        val error = try {
            backend.change(currentPassword, newPassword)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: IncorrectPasswordException) {
            e.message
        } catch (e: Exception) {
            println("Unable to change password: ${e.message}")
            passwordServerError(e)
        }
        _uiState.update { it.copy(isSaving = false, error = error, changed = error == null) }
    }
}

/** What's wrong with the form before anything is sent, or null if nothing. */
fun passwordChangeError(currentPassword: String, newPassword: String, confirmation: String): String? =
    when {
        currentPassword.isEmpty() -> "Enter your current password."
        newPassword.length < MIN_PASSWORD_LENGTH -> "Your new password must be at least $MIN_PASSWORD_LENGTH characters."
        newPassword != confirmation -> "The new passwords don't match."
        newPassword == currentPassword -> "Your new password must be different from your current one."
        else -> null
    }

private fun passwordServerError(error: Exception): String {
    val message = error.message.orEmpty().lowercase()
    return when {
        "same_password" in message || "different from the old" in message ->
            "Your new password must be different from your current one."
        "weak" in message -> "That password is too weak. Try a longer one."
        "reauthentication" in message || "recent login" in message ->
            "For your security, sign out and back in, then try again."
        else -> "Couldn't change your password. Please try again."
    }
}
