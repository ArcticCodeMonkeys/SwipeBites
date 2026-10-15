import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ui.SwipeDeckScreen
import viewModel.SwipeViewModel

@Composable
fun App() {
    var sessionId by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Disconnected") }
    var connected by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val client = remember { NetworkClient("ws://localhost:8080") }
    val swipeViewModel = remember { SwipeViewModel() }

    MaterialTheme {
        if (connected) {
            SwipeDeckScreen(
                viewModel = swipeViewModel,
                onSwipe = { restaurantId, isLiked ->
                    scope.launch {
                        try {
                            val direction = if (isLiked) "RIGHT" else "LEFT"
                            client.send("SWIPE|$restaurantId|$direction")
                        } catch (e: Exception) {
                            connected = false
                            status = "Send failed: ${e.message}"
                        }
                    }
                }
            )
        } else {
            JoinScreen(
                sessionId = sessionId,
                username = username,
                status = status,
                onSessionIdChange = { sessionId = it },
                onUsernameChange = { username = it },
                onJoin = {
                    scope.launch {
                        if (sessionId.isBlank() || username.isBlank()) {
                            status = "Session ID and username are required"
                            return@launch
                        }

                        try {
                            status = "Connecting..."
                            client.connect(sessionId.trim(), username.trim())
                            connected = true
                            status = "Connected!"

                            // Listen for server messages in background
                            scope.launch {
                                try {
                                    while (connected) {
                                        val msg = client.receive() ?: continue
                                        when {
                                            msg.startsWith("DECK|") -> swipeViewModel.loadDeck(msg)
                                            msg.startsWith("MATCH|") -> {
                                                // TODO: handle match notification
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    connected = false
                                    status = "Connection lost: ${e.message}"
                                }
                            }
                        } catch (e: Exception) {
                            status = "Connection failed: ${e.message}"
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun JoinScreen(
    sessionId: String,
    username: String,
    status: String,
    onSessionIdChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onJoin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "SwipeBites",
            style = MaterialTheme.typography.headlineLarge
        )

        Text(
            text = status,
            modifier = Modifier.padding(16.dp)
        )

        TextField(
            value = sessionId,
            onValueChange = onSessionIdChange,
            label = { Text("Session ID") }
        )

        TextField(
            value = username,
            onValueChange = onUsernameChange,
            label = { Text("Username") },
            modifier = Modifier.padding(top = 12.dp)
        )

        Button(
            onClick = onJoin,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text("Join session")
        }
    }
}
