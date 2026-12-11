// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and reviewed by Carter:
// UI refinements. See the GenAI section of the README.

package com.example.cs346_project.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SessionLobbyScreen(
    onCreateSessionClick: () -> Unit,
    onJoinSessionClick: (String) -> Unit,
    onInviteClick: () -> Unit
) {
    // State to hold the text typed into the Join Code box
    var joinCode by remember { mutableStateOf("") }

    Column(
        modifier = Modifier 
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Session Lobby",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 48.dp)
        )

        // Join Existing Session Area
        OutlinedTextField(
            value = joinCode,
            onValueChange = { joinCode = it.uppercase() },
            label = { Text("Enter Join Code") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = { onJoinSessionClick(joinCode) },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            enabled = joinCode.isNotBlank()
        ) {
            Text("Join Session", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Invite Area
        OutlinedButton(
            onClick = onInviteClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("Invite Friends +", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(48.dp))
        HorizontalDivider(modifier = Modifier.padding(horizontal = 32.dp))
        Spacer(modifier = Modifier.height(48.dp))

        // Create New Session Area
        Button(
            onClick = onCreateSessionClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary
            )
        ) {
            Text("Create New Session", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}