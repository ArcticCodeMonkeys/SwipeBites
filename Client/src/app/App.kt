import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import model.RestaurantCard
import ui.MatchFoundScreen
import ui.SwipeDeckScreen
import viewModel.SwipeViewModel

private enum class ScreenState {
    Login,
    JoinSession,
    SwipeDeck,
    MatchFound
}

@Composable
fun App() {
    var sessionId by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Disconnected") }
    var screenState by remember { mutableStateOf(ScreenState.Login) }
    var profile by remember { mutableStateOf<Profile?>(null) }
    var matchedRestaurant by remember { mutableStateOf<RestaurantCard?>(null) }

    val scope = rememberCoroutineScope()
    val client = remember { NetworkClient("ws://localhost:8080") }
    val swipeViewModel = remember { SwipeViewModel() }
    val currentProfile = profile

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.White
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                when (screenState) {
                    ScreenState.Login -> AuthScreen(
                        status = status,
                        onGoogleSignIn = {
                            scope.launch {
                                try {
                                    status = "Opening Google sign-in..."
                                    signInWithGoogle()
                                    profile = loadCurrentProfile()
                                    status = ""
                                    screenState = ScreenState.JoinSession
                                } catch (e: Exception) {
                                    status = "Google sign-in failed: ${e.message}"
                                }
                            }
                        }
                    )

                    ScreenState.JoinSession -> currentProfile?.let { signedInProfile ->
                        JoinScreen(
                            sessionId = sessionId,
                            profile = signedInProfile,
                            status = status,
                            onSessionIdChange = { sessionId = it },
                            onJoin = {
                                scope.launch {
                                    val username = signedInProfile.username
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
                                        status = "Connected!"
                                        screenState = ScreenState.SwipeDeck

                                        scope.launch {
                                            try {
                                                while (screenState == ScreenState.SwipeDeck) {
                                                    when (val message = client.receiveMessage() ?: continue) {
                                                        is Message.DeckDelivery -> swipeViewModel.loadDeck(message.restaurants)
                                                        is Message.Error -> {
                                                            status = message.reason
                                                            client.disconnect()
                                                            screenState = ScreenState.JoinSession
                                                        }

                                                        is Message.MatchFound -> {
                                                            matchedRestaurant = RestaurantCard(
                                                                restaurantId = message.restaurantId,
                                                                name = message.restaurantName,
                                                                imageUrls = emptyList(),
                                                                priceTier = "",
                                                                rating = 0f,
                                                                distanceString = "",
                                                                displayTags = emptyList()
                                                            )
                                                            screenState = ScreenState.MatchFound
                                                        }

                                                        is Message.Join,
                                                        is Message.Swipe -> Unit
                                                    }
                                                }
                                            } catch (e: Exception) {
                                                status = "Connection lost: ${e.message}"
                                                screenState = ScreenState.JoinSession
                                            }
                                        }
                                    } catch (e: Exception) {
                                        status = "Connection failed: ${e.message}"
                                    }
                                }
                            }
                        )
                    } ?: run {
                        screenState = ScreenState.Login
                    }

                    ScreenState.SwipeDeck -> SwipeDeckScreen(
                        viewModel = swipeViewModel,
                        onSwipe = { restaurantId, isLiked ->
                            scope.launch {
                                try {
                                    client.sendMessage(
                                        Message.Swipe(
                                            restaurantId = restaurantId,
                                            liked = isLiked
                                        )
                                    )
                                } catch (e: Exception) {
                                    status = "Send failed: ${e.message}"
                                    leaveSession(client) {
                                        screenState = ScreenState.JoinSession
                                    }
                                }
                            }
                        },
                        onLeaveSession = {
                            scope.launch {
                                leaveSession(client) {
                                    screenState = ScreenState.JoinSession
                                }
                            }
                        }
                    )

                    ScreenState.MatchFound -> matchedRestaurant?.let { restaurant ->
                        MatchFoundScreen(
                            restaurant = restaurant,
                            onDirectionsClick = {},
                            onMenuClick = {},
                            onLeaveSession = {
                                scope.launch {
                                    leaveSession(client) {
                                        matchedRestaurant = null
                                        screenState = ScreenState.JoinSession
                                    }
                                }
                            }
                        )
                    } ?: run {
                        screenState = ScreenState.SwipeDeck
                    }
                }
            }
        }
    }
}

private suspend fun leaveSession(
    client: NetworkClient,
    onComplete: () -> Unit
) {
    try {
        client.disconnect()
    } finally {
        onComplete()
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
