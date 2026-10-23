package ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable

@Composable
fun LobbyScreen(
    sessionId: String,
    usernames: List<String>,
    isAdmin: Boolean,
    onStart: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SelectionContainer {
            Text(
                text = sessionId,
                style = MaterialTheme.typography.headlineLarge
            )
        }
        Text("Waiting for everyone to join", style = MaterialTheme.typography.titleMedium)
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(usernames) { username -> Text(username, modifier = Modifier.padding(8.dp)) }
        }
        if (isAdmin) {
            Button(onClick = onStart) { Text("Start session") }
        }
    }
}
