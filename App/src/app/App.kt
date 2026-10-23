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
    var status by remember { mutableStateOf("Disconnected") }
    var connected by remember { mutableStateOf(false) }
    var showAuthScreen by remember { mutableStateOf(true) }
    var profile by remember { mutableStateOf<Profile?>(null) }

    val scope = rememberCoroutineScope()
    val client = remember { NetworkClient("ws://localhost:8080") }
    val swipeViewModel = remember { SwipeViewModel() }
    val currentProfile = profile

    MaterialTheme {
        if (connected) {
            SwipeDeckScreen(
                viewModel = swipeViewModel,
                onSwipe = { restaurantId, isLiked ->
                    scope.launch {
                        try {
                            client.sendMessage(Message.Swipe(
                                restaurantId = restaurantId,
                                liked = isLiked
                            ))
                        } catch (e: Exception) {
                            connected = false
                            status = "Send failed: ${e.message}"
                        }
                    }
                }
            )
        } else if (showAuthScreen || currentProfile == null) {
            AuthScreen(
                status = status,
                onGoogleSignIn = {
                    scope.launch {
                        try {
                            status = "Opening Google sign-in..."
                            signInWithGoogle()
                            profile = loadCurrentProfile()
                            showAuthScreen = false
                            status = "Signed in as ${profile?.username ?: profile?.id}"
                        } catch (e: Exception) {
                            status = "Google sign-in failed: ${e.message}"
                        }
                    }
                }
            )
        } else {
            JoinScreen(
                sessionId = sessionId,
                profile = currentProfile,
                status = status,
                onSessionIdChange = { sessionId = it },
                onJoin = {
                    scope.launch {
                        val username = profile?.username
                        if (sessionId.isBlank()) {
                            status = "Session ID is required"
                            return@launch
                        }
                        if (username.isNullOrBlank()) {
                            status = "Your profile does not have a username"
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
                                        when (val msg = client.receiveMessage() ?: continue) {
                                            is Message.DeckDelivery -> swipeViewModel.loadDeck(msg.restaurants)
                                            is Message.Error -> {
                                                connected = false
                                                status = msg.reason
                                            }
                                            is Message.MatchFound -> {
                                                // TODO: navigate to MatchFoundScreen
                                            }
                                            // Client doesn't expect to receive these
                                            is Message.Join,
                                            is Message.Swipe -> {}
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
    profile: Profile,
    status: String,
    onSessionIdChange: (String) -> Unit,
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
            text = "Signed in as ${profile.username ?: profile.id}",
            modifier = Modifier.padding(16.dp)
        )

        Text(
            text = status,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        TextField(
            value = sessionId,
            onValueChange = onSessionIdChange,
            label = { Text("Session ID") }
        )

        Button(
            onClick = onJoin,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text("Join session")
        }
    }
}

@Composable
private fun AuthScreen(
    status: String,
    onGoogleSignIn: () -> Unit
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

        Button(onClick = onGoogleSignIn) {
            Text("Continue with Google")
        }
    }
}
