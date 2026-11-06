import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import config.configuredServerEndpoint
import location.LocationProvider
import model.RestaurantCard
import ui.MatchFoundScreen
import ui.LobbyScreen
import ui.SwipeDeckScreen
import viewModel.SwipeViewModel
import model.FilterCriteria

private enum class ScreenState {
    Login,
    JoinSession,
    Lobby,
    SwipeDeck,
    MatchFound
}

private const val MAX_CONNECTION_ATTEMPTS = 3
private const val CONNECTION_TIMEOUT_MS = 15_000L
private const val START_ATTEMPT_TIMEOUT_MS = 5_000L

@Composable
fun App() {
    var sessionId by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var screenState by remember { mutableStateOf(ScreenState.Login) }
    var profile by remember { mutableStateOf<Profile?>(null) }
    var matchedRestaurant by remember { mutableStateOf<RestaurantCard?>(null) }
    var lobbyUsers by remember { mutableStateOf<List<String>>(emptyList()) }
    var adminUsername by remember { mutableStateOf("") }
    var isConnecting by remember { mutableStateOf(false) }
    var isStarting by remember { mutableStateOf(false) }
    var sessionFilters by remember { mutableStateOf(FilterCriteria()) }
    val startJob = remember { mutableStateOf<Job?>(null) }

    val scope = rememberCoroutineScope()
    val client = remember {
        NetworkClient(configuredServerEndpoint(Secrets.serverUrl))
    }
    val locationProvider = remember { LocationProvider() }
    val swipeViewModel = remember { SwipeViewModel() }
    val currentProfile = profile

    fun enterConnectedSession() {
        isConnecting = false
        isStarting = false
        startJob.value?.cancel()
        startJob.value = null
        status = ""
        screenState = ScreenState.Lobby
        startMessageReceiver(
            client, scope,
            onLobby = { users, admin -> lobbyUsers = users; adminUsername = admin },
            onStarted = {},
            onDeck = {
                isStarting = false
                startJob.value?.cancel()
                startJob.value = null
                swipeViewModel.loadDeck(it)
                screenState = ScreenState.SwipeDeck
            },
            onMatch = { matchedRestaurant = it; screenState = ScreenState.MatchFound },
            onContinued = { matchedRestaurant = null; screenState = ScreenState.SwipeDeck },
            onEnded = {
                matchedRestaurant = null
                sessionFilters = FilterCriteria()
                screenState = ScreenState.JoinSession
                scope.launch { client.disconnect() }
            },
            onError = {
                isStarting = false
                startJob.value = null
                sessionFilters = FilterCriteria()
                status = it
                screenState = ScreenState.JoinSession
            }
        )
    }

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
                        onGoogleSignIn = {
                            scope.launch {
                                try {
                                    signInWithGoogle()
                                    profile = loadCurrentProfile()
                                    status = ""
                                    screenState = ScreenState.JoinSession
                                } catch (e: Exception) {
                                    // Sign-in failed; user can retry
                                }
                            }
                        }
                    )

                    ScreenState.JoinSession -> currentProfile?.let { signedInProfile ->
                        JoinScreen(
                            sessionId = sessionId,
                            profile = signedInProfile,
                            status = status,
                            isConnecting = isConnecting,
                            onSessionIdChange = { sessionId = it },
                            onCreate = {
                                connectToSession(
                                    create = true,
                                    sessionId = sessionId,
                                    profile = signedInProfile,
                                    client = client,
                                    locationProvider = locationProvider,
                                    scope = scope,
                                    onAttempt = { attempt ->
                                        isConnecting = true
                                        status = "Starting server (attempt $attempt of $MAX_CONNECTION_ATTEMPTS)..."
                                    },
                                    onSuccess = { connectedSessionId ->
                                        sessionId = connectedSessionId
                                        enterConnectedSession()
                                    },
                                    onFailure = {
                                        isConnecting = false
                                        status = "Unable to start a session. Please try again."
                                    }
                                )
                            },
                            onJoin = {
                                if (sessionId.isBlank()) {
                                    status = "Enter a session ID first."
                                } else {
                                    connectToSession(
                                        create = false,
                                        sessionId = sessionId,
                                        profile = signedInProfile,
                                        client = client,
                                        locationProvider = locationProvider,
                                        scope = scope,
                                        onAttempt = { attempt ->
                                            isConnecting = true
                                            status = "Connecting (attempt $attempt of $MAX_CONNECTION_ATTEMPTS)..."
                                        },
                                        onSuccess = { connectedSessionId ->
                                            sessionId = connectedSessionId
                                            enterConnectedSession()
                                        },
                                        onFailure = {
                                            isConnecting = false
                                            status = "Unable to join the session. Please try again."
                                        }
                                    )
                                }
                            }
                        )
                    } ?: run {
                        screenState = ScreenState.Login
                    }

                    ScreenState.Lobby -> currentProfile?.let { signedInProfile ->
                        LobbyScreen(
                            sessionId = sessionId,
                            usernames = lobbyUsers,
                            isAdmin = signedInProfile.username == adminUsername,
                            isStarting = isStarting,
                            filters = sessionFilters,
                            onFiltersApplied = { filters ->
                                sessionFilters = filters
                                scope.launch {
                                    try {
                                        client.sendMessage(Message.UpdateFilters(filters))
                                    } catch (e: Exception) {
                                        status = "Unable to update filters: ${e.message ?: "connection closed"}"
                                    }
                                }
                            },
                            onStart = {
                                if (!isStarting) {
                                    startJob.value = startSessionWithRetry(
                                        client = client,
                                        scope = scope,
                                        onAttempt = { attempt ->
                                            isStarting = true
                                            status = "Starting session (attempt $attempt of $MAX_CONNECTION_ATTEMPTS)..."
                                        },
                                        onFailure = {
                                            isStarting = false
                                            startJob.value = null
                                            status = "The session could not be started. Please try again."
                                        }
                                    )
                                }
                            },
                            onLeaveSession = {
                                scope.launch {
                                    leaveSession(client)
                                    status = ""
                                    sessionFilters = FilterCriteria()
                                    screenState = ScreenState.JoinSession
                                }
                            }
                        )
                    } ?: run { screenState = ScreenState.Login }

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
                                } catch (_: Exception) {
                                    leaveSession(client)
                                    sessionFilters = FilterCriteria()
                                    screenState = ScreenState.JoinSession
                                }
                            }
                        },
                        onLeaveSession = {
                            scope.launch {
                                leaveSession(client)
                                status = ""
                                sessionFilters = FilterCriteria()
                                screenState = ScreenState.JoinSession
                            }
                        }
                    )

                    ScreenState.MatchFound -> matchedRestaurant?.let { restaurant ->
                        MatchFoundScreen(
                            restaurant = restaurant,
                            isAdmin = currentProfile?.username == adminUsername,
                            onAccept = {
                                scope.launch {
                                    client.sendMessage(Message.MatchDecision(accepted = true))
                                }
                            },
                            onDeny = {
                                scope.launch {
                                    client.sendMessage(Message.MatchDecision(accepted = false))
                                }
                            },
                            onDirectionsClick = {},
                            onMenuClick = {},
                            onLeaveSession = {
                                scope.launch {
                                    leaveSession(client)
                                    matchedRestaurant = null
                                    screenState = ScreenState.JoinSession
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

private suspend fun leaveSession(client: NetworkClient) {
    client.disconnect()
}

private fun connectToSession(
    create: Boolean,
    sessionId: String,
    profile: Profile,
    client: NetworkClient,
    locationProvider: LocationProvider,
    scope: kotlinx.coroutines.CoroutineScope,
    onAttempt: (Int) -> Unit,
    onSuccess: (String) -> Unit,
    onFailure: () -> Unit
) {
    scope.launch {
        val username = profile.username
        if (username.isNullOrBlank()) {
            println("Client error: profile does not have a username")
            onFailure()
            return@launch
        }

        val location = try {
            locationProvider.requestCurrentLocation()
        } catch (_: Exception) {
            null
        }

        repeat(MAX_CONNECTION_ATTEMPTS) { attemptIndex ->
            val attempt = attemptIndex + 1
            onAttempt(attempt)
            try {
                client.disconnect()
                val connectedSessionId = withTimeout(CONNECTION_TIMEOUT_MS) {
                    val targetSessionId = if (create) client.createSession() else sessionId.trim()
                    client.connect(
                        sessionId = targetSessionId,
                        username = username.trim(),
                        latitude = location?.latitude,
                        longitude = location?.longitude
                    )
                    targetSessionId
                }
                onSuccess(connectedSessionId)
                return@launch
            } catch (e: Exception) {
                println("Client connection attempt $attempt failed: ${e.message}")
                client.disconnect()
                if (attempt < MAX_CONNECTION_ATTEMPTS) {
                    delay(attempt * 1_000L)
                }
            }
        }
        onFailure()
    }
}

private fun startSessionWithRetry(
    client: NetworkClient,
    scope: kotlinx.coroutines.CoroutineScope,
    onAttempt: (Int) -> Unit,
    onFailure: () -> Unit
): Job = scope.launch {
    repeat(MAX_CONNECTION_ATTEMPTS) { attemptIndex ->
        val attempt = attemptIndex + 1
        onAttempt(attempt)
        try {
            withTimeout(START_ATTEMPT_TIMEOUT_MS) {
                client.sendMessage(Message.StartSession)
            }
            delay(START_ATTEMPT_TIMEOUT_MS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("Client start-session attempt $attempt failed: ${e.message}")
            client.disconnect()
            onFailure()
            return@launch
        }
    }
    onFailure()
}

private fun startMessageReceiver(
    client: NetworkClient,
    scope: kotlinx.coroutines.CoroutineScope,
    onLobby: (List<String>, String) -> Unit,
    onStarted: () -> Unit,
    onDeck: (List<DeckRestaurant>) -> Unit,
    onMatch: (RestaurantCard) -> Unit,
    onContinued: () -> Unit,
    onEnded: () -> Unit,
    onError: (String) -> Unit
) {
    scope.launch {
        try {
            while (true) {
                when (val message = client.receiveMessage() ?: continue) {
                    is Message.LobbyUpdate -> onLobby(message.usernames, message.adminUsername)
                    is Message.SessionStarted -> onStarted()
                    is Message.DeckDelivery -> onDeck(message.restaurants)
                    is Message.SessionContinued -> onContinued()
                    is Message.SessionEnded -> onEnded()
                    is Message.Error -> {
                        println("Server error: ${message.reason}")
                        client.disconnect()
                        onError(message.reason)
                        return@launch
                    }
                    is Message.MatchFound -> onMatch(
                        message.restaurant?.let { restaurant ->
                            RestaurantCard(
                                restaurantId = restaurant.id,
                                name = restaurant.name,
                                photoUrl = restaurant.photoUrl,
                                priceTier = restaurant.priceLevel,
                                rating = restaurant.rating,
                                distanceString = "${restaurant.distanceKm} km away",
                                displayTags = restaurant.cuisineTags,
                                dietaryFlags = restaurant.dietaryFlags
                            )
                        } ?: RestaurantCard(
                            restaurantId = message.restaurantId,
                            name = message.restaurantName,
                            photoUrl = message.photoUrl,
                            priceTier = "",
                            rating = 0f,
                            distanceString = "",
                            displayTags = emptyList()
                        )
                    )
                    is Message.Join,
                    is Message.UpdateFilters,
                    is Message.Swipe,
                    is Message.StartSession,
                    is Message.MatchDecision -> Unit
                }
            }
        } catch (_: ClosedReceiveChannelException) {
            println("Client message receiver closed")
        } catch (e: Exception) {
            println("Client message receiver failed: ${e.message}")
            onError("Connection closed: ${e.message ?: "unknown error"}")
        }
    }
}

@Composable
private fun JoinScreen(
    sessionId: String,
    profile: Profile,
    status: String,
    isConnecting: Boolean,
    onSessionIdChange: (String) -> Unit,
    onCreate: () -> Unit,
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

        TextField(
            value = sessionId,
            onValueChange = onSessionIdChange,
            label = { Text("Session ID") },
            enabled = !isConnecting
        )

        if (status.isNotBlank()) {
            Text(
                text = status,
                modifier = Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        Button(
            onClick = onJoin,
            modifier = Modifier.padding(top = 16.dp),
            enabled = !isConnecting
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 8.dp),
                    strokeWidth = 2.dp
                )
            }
            Text("Join session")
        }

        Button(
            onClick = onCreate,
            modifier = Modifier.padding(top = 8.dp),
            enabled = !isConnecting
        ) {
            Text("Create session")
        }
    }
}

@Composable
private fun AuthScreen(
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

        Button(
            onClick = onGoogleSignIn,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text("Continue with Google")
        }
    }
}
