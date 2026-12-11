// AI-generated: co-authored with Claude Code (Anthropic, Claude Opus 5.5) and reviewed by Carter.
// See the GenAI section of the README.

package ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import viewModel.PasswordUiState

/** Current password, then the new one twice. Closes itself only through [onDismiss]. */
@Composable
fun ChangePasswordDialog(
    state: PasswordUiState,
    onSubmit: (currentPassword: String, newPassword: String, confirmation: String) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation()

    @Composable
    fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            enabled = !state.isSaving,
            visualTransformation = transformation,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
    }

    AlertDialog(
        onDismissRequest = { if (!state.isSaving) onDismiss() },
        title = { Text("Change password") },
        text = {
            if (state.changed) {
                Text("Your password has been changed.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PasswordField(current, "Current password") { current = it }
                    PasswordField(new, "New password") { new = it }
                    PasswordField(confirmation, "Confirm new password") { confirmation = it }
                    TextButton(onClick = { visible = !visible }) {
                        Text(if (visible) "Hide passwords" else "Show passwords")
                    }
                    state.error?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            when {
                state.changed -> TextButton(onClick = onDismiss) { Text("Done") }
                state.isSaving -> CircularProgressIndicator(modifier = Modifier.size(24.dp).padding(2.dp))
                else -> TextButton(onClick = { onSubmit(current, new, confirmation) }) { Text("Change password") }
            }
        },
        dismissButton = {
            if (!state.changed) {
                TextButton(onClick = onDismiss, enabled = !state.isSaving) { Text("Cancel") }
            }
        }
    )
}
