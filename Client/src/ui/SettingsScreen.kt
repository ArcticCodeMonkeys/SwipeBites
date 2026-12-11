// AI-generated sections: written with Claude Code (Anthropic) and reviewed by Savit: the
// appearance (light, dark, match system) setting. The rest was written by the team. See the GenAI
// section of the README.

package com.example.cs346_project.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cs346_project.ui.theme.ThemeMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ui.ChangePasswordDialog
import viewModel.PasswordUiState

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onBackClick: () -> Unit,
    onNavigateToLogout: () -> Unit,
    passwordState: PasswordUiState = PasswordUiState(),
    onOpenPasswordForm: () -> Unit = {},
    onChangePassword: (currentPassword: String, newPassword: String, confirmation: String) -> Unit = { _, _, _ -> }
) {
    var isChangingPassword by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Settings",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onBackClick) {
                Text("Back")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

        Text(
            text = "Appearance",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Column(modifier = Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .selectable(
                            selected = mode == themeMode,
                            onClick = { onThemeModeChange(mode) },
                            role = Role.RadioButton
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The row handles the click, so the button itself doesn't need to
                    RadioButton(selected = mode == themeMode, onClick = null)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(mode.label, fontSize = 16.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(24.dp))

        // Account Section
        Text(
            text = "Account",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(12.dp))

        when (passwordState.hasPassword) {
            true -> {
                OutlinedButton(
                    onClick = {
                        onOpenPasswordForm()
                        isChangingPassword = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text("Change Password", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            false -> {
                Text(
                    text = "You sign in with Google, so there's no SwipeBites password to change. " +
                        "Your password is managed in your Google account.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            null -> Unit // Still checking, or the check failed
        }

        OutlinedButton(
            onClick = onNavigateToLogout,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) {
            Text("Log Out", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }

    if (isChangingPassword) {
        ChangePasswordDialog(
            state = passwordState,
            onSubmit = onChangePassword,
            onDismiss = { isChangingPassword = false }
        )
    }
}
