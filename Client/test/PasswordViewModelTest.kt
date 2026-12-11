import kotlin.test.*
import kotlinx.coroutines.test.runTest
import viewModel.PasswordBackend
import viewModel.PasswordViewModel
import viewModel.passwordChangeError

private class FakePasswordBackend(var hasPassword: Boolean = true) : PasswordBackend {
    val changes = mutableListOf<Pair<String, String>>()
    var failWith: Exception? = null

    override suspend fun hasPassword(): Boolean {
        failWith?.let { failWith = null; throw it }
        return hasPassword
    }

    override suspend fun change(currentPassword: String, newPassword: String) {
        failWith?.let { failWith = null; throw it }
        changes += currentPassword to newPassword
    }
}

class PasswordViewModelTest {

    @Test
    fun `whether the account has a password is unknown until checked`() = runTest {
        val viewModel = PasswordViewModel(FakePasswordBackend(hasPassword = false))
        assertNull(viewModel.uiState.value.hasPassword)
        viewModel.refresh()
        assertEquals(false, viewModel.uiState.value.hasPassword)
    }

    @Test
    fun `a failed check leaves it unknown`() = runTest {
        val backend = FakePasswordBackend().apply { failWith = RuntimeException("offline") }
        val viewModel = PasswordViewModel(backend)
        viewModel.refresh()
        assertNull(viewModel.uiState.value.hasPassword)
    }

    @Test
    fun `a valid change is sent and reported`() = runTest {
        val backend = FakePasswordBackend()
        val viewModel = PasswordViewModel(backend)
        viewModel.change("old-pass", "new-pass", "new-pass")
        assertEquals(listOf("old-pass" to "new-pass"), backend.changes)
        assertTrue(viewModel.uiState.value.changed)
        assertNull(viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isSaving)
    }

    @Test
    fun `an invalid form is never sent`() = runTest {
        val backend = FakePasswordBackend()
        val viewModel = PasswordViewModel(backend)
        viewModel.change("old-pass", "new-pass", "other-pass")
        assertTrue(backend.changes.isEmpty())
        assertEquals("The new passwords don't match.", viewModel.uiState.value.error)
    }

    @Test
    fun `a wrong current password is shown as such`() = runTest {
        val backend = FakePasswordBackend().apply { failWith = IncorrectPasswordException() }
        val viewModel = PasswordViewModel(backend)
        viewModel.change("wrong", "new-pass", "new-pass")
        assertEquals("Your current password is incorrect.", viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.changed)
    }

    @Test
    fun `other server errors get a readable message`() = runTest {
        val backend = FakePasswordBackend().apply {
            failWith = RuntimeException("same_password: New password should be different from the old password.")
        }
        val viewModel = PasswordViewModel(backend)
        viewModel.change("old-pass", "new-pass", "new-pass")
        assertEquals("Your new password must be different from your current one.", viewModel.uiState.value.error)
    }

    @Test
    fun `reopening the form clears the last result`() = runTest {
        val viewModel = PasswordViewModel(FakePasswordBackend())
        viewModel.change("old-pass", "new-pass", "new-pass")
        viewModel.resetForm()
        assertFalse(viewModel.uiState.value.changed)
    }

    @Test
    fun `form checks`() {
        assertEquals("Enter your current password.", passwordChangeError("", "new-pass", "new-pass"))
        assertEquals(
            "Your new password must be at least 6 characters.",
            passwordChangeError("old-pass", "short", "short")
        )
        assertEquals(
            "Your new password must be different from your current one.",
            passwordChangeError("same-pass", "same-pass", "same-pass")
        )
        assertNull(passwordChangeError("old-pass", "new-pass", "new-pass"))
    }
}
