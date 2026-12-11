// AI-generated sections: co-authored with GitHub Copilot (ChatGPT Luna 6) and reviewed by Carter:
// UI refinements. See the GenAI section of the README.

package ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.Card
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import model.FilterCriteria

@Composable
fun LobbyScreen(
    sessionId: String,
    usernames: List<String>,
    isAdmin: Boolean,
    isStarting: Boolean,
    filters: FilterCriteria,
    onFiltersApplied: (FilterCriteria) -> Unit,
    onStart: () -> Unit,
    onInviteFriendsClick: () -> Unit,
    onLeaveSession: () -> Unit
) {
    var showFilters by remember { mutableStateOf(false) }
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
            modifier = Modifier.padding(bottom = 16.dp)
        )

        Text(
            text = "Share this session code, or invite friends below",
            style = MaterialTheme.typography.bodyLarge
        )

        Spacer(modifier = Modifier.height(12.dp))

        SelectionContainer {
            Text(
                text = sessionId,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
        OutlinedButton(onClick = onInviteFriendsClick, modifier = Modifier.fillMaxWidth()) {
            Text("Invite Friends")
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = { showFilters = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Filters")
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Waiting for everyone to join",
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(usernames) { username ->
                    Text(
                        text = username,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        HorizontalDivider(modifier = Modifier.padding(horizontal = 32.dp))
        Spacer(modifier = Modifier.height(32.dp))

        if (isAdmin) {
            Button(
                onClick = onStart,
                enabled = !isStarting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary
                )
            ) {
                if (isStarting) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp),
                        strokeWidth = 2.dp
                    )
                }
                Text(
                    if (isStarting) "Starting Session..." else "Start Session",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            OutlinedButton(
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Text("Waiting for host to start", fontSize = 18.sp)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onLeaveSession,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("Leave Session", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }

    if (showFilters) {
        Dialog(onDismissRequest = { showFilters = false }) {
            FilterPanelScreen(
                initialFilters = filters,
                onApply = {
                    onFiltersApplied(it)
                    showFilters = false
                },
                onCloseClick = { showFilters = false }
            )
        }
    }
}
