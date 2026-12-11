// AI-generated sections: written with Claude Code (Anthropic) and GitHub Copilot (ChatGPT Luna 6),
// and reviewed by Savit and Carter: the friends, inbox and invite wiring, refreshing the access
// token, the appearance setting, bug fixes, and integrating and editing UI components. The rest
// was written by the team. See the GenAI section of the README.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import config.configuredServerEndpoint
import location.LocationProvider
import model.RestaurantCard
import model.googleMapsDirectionsUrl
import com.example.cs346_project.ui.ProfileScreen
import com.example.cs346_project.ui.EditProfileScreen
import com.example.cs346_project.ui.UserProfile
import com.example.cs346_project.ui.theme.Ink
import com.example.cs346_project.ui.theme.SwipeBitesTheme
import com.example.cs346_project.ui.theme.ThemeMode
import config.loadThemeModeName
import config.saveThemeModeName
import avatar.pickAvatarImage
import avatar.AvatarImage
import ui.MatchFoundScreen
import ui.RestaurantCardOverlay
import ui.LobbyScreen
import ui.SwipeDeckScreen
import com.example.cs346_project.ui.FriendInboxModal
import com.example.cs346_project.ui.FriendProfileModal
import com.example.cs346_project.ui.FriendsModal
import com.example.cs346_project.ui.initialsOf
import com.example.cs346_project.ui.InviteFriendsModal
import com.example.cs346_project.ui.SessionUsersModal
import com.example.cs346_project.ui.JoinScreen
import com.example.cs346_project.ui.LoginScreen
import com.example.cs346_project.ui.LogoutScreen
import com.example.cs346_project.ui.SettingsScreen
import com.example.cs346_project.ui.WouldEatModal
import com.example.cs346_project.ui.InAppNotificationBanner
import viewModel.FriendsViewModel
import viewModel.PasswordViewModel
import viewModel.SwipeViewModel
import viewModel.WouldEatViewModel
import model.FilterCriteria

private enum class ScreenState {
    Login,
    JoinSession,
    Profile,
    Settings,
    Logout,
    Lobby,
    SwipeDeck,
    MatchFound
}

private data class SwitcherDestination(
    val screen: ScreenState,
    val icon: ImageVector,
    val description: String
)

private val JoinSessionIcon = ImageVector.Builder(
    name = "JoinSession",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Ink)) {
        moveTo(12f, 3f)
        lineTo(2f, 12f)
        lineTo(5f, 12f)
        lineTo(5f, 21f)
        lineTo(10f, 21f)
        lineTo(10f, 15f)
        lineTo(14f, 15f)
        lineTo(14f, 21f)
        lineTo(19f, 21f)
        lineTo(19f, 12f)
        lineTo(22f, 12f)
        close()
    }
}.build()

private val ProfileIcon = ImageVector.Builder(
    name = "Profile",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Ink)) {
        moveTo(12f, 12f)
        curveTo(14.21f, 12f, 16f, 10.21f, 16f, 8f)
        curveTo(16f, 5.79f, 14.21f, 4f, 12f, 4f)
        curveTo(9.79f, 4f, 8f, 5.79f, 8f, 8f)
        curveTo(8f, 10.21f, 9.79f, 12f, 12f, 12f)
        close()
        moveTo(12f, 14f)
        curveTo(9.33f, 14f, 4f, 15.34f, 4f, 18f)
        lineTo(4f, 20f)
        lineTo(20f, 20f)
        lineTo(20f, 18f)
        curveTo(20f, 15.34f, 14.67f, 14f, 12f, 14f)
        close()
    }
}.build()

private val switcherDestinations = listOf(
    SwitcherDestination(ScreenState.JoinSession, JoinSessionIcon, "Join Session"),
    SwitcherDestination(ScreenState.Profile, ProfileIcon, "Profile")
)

private const val MAX_CONNECTION_ATTEMPTS = 3
private const val CONNECTION_TIMEOUT_MS = 15_000L
private const val START_ATTEMPT_TIMEOUT_MS = 5_000L
// How often to check for new friend requests and session invites while signed in
private const val FRIENDS_REFRESH_MS = 15_000L

@Composable
fun App() {
    var sessionId by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var screenState by remember { mutableStateOf(ScreenState.Login) }
    var themeMode by remember { mutableStateOf(ThemeMode.fromName(loadThemeModeName())) }
    var profile by remember { mutableStateOf<Profile?>(null) }
    var userProfile by remember { mutableStateOf<UserProfile?>(null) }
    var isEditingProfile by remember { mutableStateOf(false) }
    var isShowingFriends by remember { mutableStateOf(false) }
    var isShowingSessionUsers by remember { mutableStateOf(false) }
    var isShowingInbox by remember { mutableStateOf(false) }
    var isShowingInviteFriends by remember { mutableStateOf(false) }
    var friendQuery by remember { mutableStateOf("") }
    var isEditingWouldEat by remember { mutableStateOf(false) }
    var wouldEatQuery by remember { mutableStateOf("") }
    // A restaurant card shown over the screen, e.g. from the Would Eat list
    var previewCard by remember { mutableStateOf<RestaurantCard?>(null) }
    var isSendingInvites by remember { mutableStateOf(false) }
    var joiningInviteId by remember { mutableStateOf<Long?>(null) }
    var pendingAvatar by remember { mutableStateOf<AvatarImage?>(null) }
    var matchedRestaurant by remember { mutableStateOf<RestaurantCard?>(null) }
    var matchPickedByEngine by remember { mutableStateOf(false) }
    // Set when the whole group has swiped every card without a match
    var exhaustedSearch by remember { mutableStateOf<Message.DeckExhausted?>(null) }
    // The admin's expand-search or pick-best-match request is on its way
    var isResolvingExhausted by remember { mutableStateOf(false) }
    var lobbyUsers by remember { mutableStateOf<List<String>>(emptyList()) }
    var adminUsername by remember { mutableStateOf("") }
    var isConnecting by remember { mutableStateOf(false) }
    var isStarting by remember { mutableStateOf(false) }
    var sessionTerminated by remember { mutableStateOf(false) }
    var sessionFilters by remember { mutableStateOf(FilterCriteria()) }
    val startJob = remember { mutableStateOf<Job?>(null) }

    val scope = rememberCoroutineScope()
    val client = remember {
        NetworkClient(configuredServerEndpoint(Secrets.serverUrl)) { refresh -> accessToken(refresh) }
    }
    val locationProvider = remember { LocationProvider() }
    val uriHandler = LocalUriHandler.current
    val swipeViewModel = remember { SwipeViewModel() }
    val friendsViewModel = remember { FriendsViewModel() }
    val friendsState by friendsViewModel.uiState.collectAsState()
    val activeBanner by friendsViewModel.activeBanner.collectAsState()
    val wouldEatViewModel = remember { WouldEatViewModel() }
    val wouldEatState by wouldEatViewModel.uiState.collectAsState()
    val passwordViewModel = remember { PasswordViewModel() }
    val passwordState by passwordViewModel.uiState.collectAsState()
    val currentProfile = profile

    // Keyed on the account, so editing the profile doesn't restart it but signing out stops it
    LaunchedEffect(currentProfile?.id) {
        val accountId = currentProfile?.id
        if (accountId == null) {
            friendsViewModel.signOut()
            return@LaunchedEffect
        }
        friendsViewModel.signIn(accountId)
        while (true) {
            friendsViewModel.refresh()
            delay(FRIENDS_REFRESH_MS)
        }
    }

    LaunchedEffect(currentProfile?.id) {
        val accountId = currentProfile?.id
        if (accountId == null) {
            wouldEatViewModel.signOut()
            return@LaunchedEffect
        }
        wouldEatViewModel.signIn(accountId)
        wouldEatViewModel.refresh()
    }

    // No invite banner while the inbox is already open
    LaunchedEffect(isShowingInbox, currentProfile?.id) {
        friendsViewModel.notificationsEnabled = !isShowingInbox && currentProfile != null
    }

    LaunchedEffect(currentProfile?.id) {
        passwordViewModel.signOut()
        if (currentProfile?.id != null) passwordViewModel.refresh()
    }

    /** The server rejected this device's sign-in even after a refresh, so send the user back to sign in. */
    fun requireSignIn() {
        isConnecting = false
        scope.launch {
            try {
                signOut()
            } catch (e: Exception) {
                println("Unable to sign out after the sign-in was rejected: ${e.message}")
            }
            profile = null
            userProfile = null
            sessionId = ""
            screenState = ScreenState.Login
            status = "Your sign-in expired. Please sign in again."
        }
    }

    fun enterConnectedSession() {
        isConnecting = false
        isStarting = false
        sessionTerminated = false
        startJob.value?.cancel()
        startJob.value = null
        status = ""
        exhaustedSearch = null
        isResolvingExhausted = false
        screenState = ScreenState.Lobby
        startMessageReceiver(
            client, scope,
            onLobby = { users, admin -> lobbyUsers = users; adminUsername = admin },
            onStarted = { status = "" },
            onDeck = {
                if (!sessionTerminated) {
                    isStarting = false
                    startJob.value?.cancel()
                    startJob.value = null
                    status = ""
                    exhaustedSearch = null
                    isResolvingExhausted = false
                    swipeViewModel.loadDeck(it)
                    screenState = ScreenState.SwipeDeck
                }
            },
            onDeckReordered = { swipeViewModel.reorderDeck(it) },
            onDeckExhausted = {
                exhaustedSearch = it
                isResolvingExhausted = false
            },
            onMatch = { restaurant, pickedByEngine ->
                if (!sessionTerminated) {
                    exhaustedSearch = null
                    isResolvingExhausted = false
                    matchedRestaurant = restaurant
                    matchPickedByEngine = pickedByEngine
                    screenState = ScreenState.MatchFound
                }
            },
            onContinued = {
                if (!sessionTerminated) {
                    matchedRestaurant = null
                    screenState = ScreenState.SwipeDeck
                }
            },
            onEnded = {
                sessionTerminated = true
                matchedRestaurant = null
                sessionFilters = FilterCriteria()
                status = ""
                screenState = ScreenState.JoinSession
                scope.launch {
                    client.disconnect()
                }
            },
            onAccountSessionReplaced = {
                scope.launch {
                    client.disconnect()
                    try {
                        signOut()
                    } catch (e: Exception) {
                        println("Unable to sign out replaced account session: ${e.message}")
                    }
                    profile = null
                    userProfile = null
                    sessionId = ""
                    screenState = ScreenState.Login
                    status = "This account was signed in from another app instance."
                }
            },
            onError = {
                if (!sessionTerminated) {
                    isStarting = false
                    startJob.value = null
                    sessionFilters = FilterCriteria()
                    status = it
                    screenState = ScreenState.JoinSession
                }
            }
        )
    }

    SwipeBitesTheme(themeMode) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val renderedScreenState = if (sessionTerminated) {
                ScreenState.JoinSession
            } else {
                screenState
            }
            val isBaseScreen = renderedScreenState == ScreenState.JoinSession ||
                renderedScreenState == ScreenState.Profile

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isBaseScreen) {
                            Modifier.pointerInput(renderedScreenState) {
                                var horizontalDrag = 0f
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        horizontalDrag += dragAmount
                                    },
                                    onDragEnd = {
                                        if (kotlin.math.abs(horizontalDrag) >= 100f) {
                                            val currentIndex = switcherDestinations.indexOfFirst {
                                                it.screen == renderedScreenState
                                            }
                                            val direction = if (horizontalDrag < 0f) 1 else -1
                                            val targetIndex = (currentIndex + direction)
                                                .coerceIn(0, switcherDestinations.lastIndex)
                                            if (targetIndex != currentIndex) {
                                                screenState = switcherDestinations[targetIndex].screen
                                            }
                                        }
                                        horizontalDrag = 0f
                                    },
                                    onDragCancel = { horizontalDrag = 0f }
                                )
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = if (sessionTerminated) {
                        ScreenState.JoinSession
                    } else {
                        screenState
                    },
                    transitionSpec = {
                        val initialIndex = switcherDestinations.indexOfFirst { it.screen == initialState }
                        val targetIndex = switcherDestinations.indexOfFirst { it.screen == targetState }
                        if (initialIndex >= 0 && targetIndex >= 0 && initialIndex != targetIndex) {
                            val direction = if (targetIndex > initialIndex) 1 else -1
                            (slideInHorizontally { width -> direction * width } + fadeIn()) togetherWith
                                (slideOutHorizontally { width -> -direction * width } + fadeOut())
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    label = "screen switch"
                ) { animatedScreen ->
                when (animatedScreen) {
                    ScreenState.Login -> LoginScreen(
                        onLoginSuccess = { email, password, isSignUpMode ->
                            scope.launch {
                                try {
                                    if (isSignUpMode) {
                                        signUpWithEmail(email, password)
                                    } else {
                                        signInWithEmail(email, password)
                                    }
                                    profile = loadCurrentProfile()
                                    userProfile = profile?.toUserProfile()
                                    status = ""
                                    screenState = ScreenState.JoinSession
                                } catch (e: Exception) {
                                    // A wrong password is expected, so it doesn't need a stack trace
                                    if ("invalid_credentials" in e.message.orEmpty()) {
                                        println("Sign-in rejected: incorrect email or password")
                                    } else {
                                        println("Auth failed (isSignUpMode=$isSignUpMode): ${e.stackTraceToString()}")
                                    }
                                    status = if (isSignUpMode) {
                                        authErrorMessage(e, isSignUpMode = true)
                                    } else {
                                        authErrorMessage(e, isSignUpMode = false)
                                    }
                                }
                            }
                        },
                        onGoogleSignIn = {
                            scope.launch {
                                try {
                                    signInWithGoogle()
                                    profile = loadCurrentProfile()
                                    userProfile = profile?.toUserProfile()
                                    status = ""
                                    screenState = ScreenState.JoinSession
                                } catch (e: Exception) {
                                    println("Google sign-in failed: ${e.stackTraceToString()}")
                                    status = authErrorMessage(e, isSignUpMode = false)
                                }
                            }
                        },
                        status = status
                    )

                    ScreenState.JoinSession -> currentProfile?.let { signedInProfile ->
                        JoinScreen(
                            sessionId = sessionId,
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
                                    onFailure = { _ ->
                                        isConnecting = false
                                        status = "Unable to start a session. Please try again."
                                    },
                                    onSignInRequired = ::requireSignIn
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
                                        onFailure = { reason ->
                                            isConnecting = false
                                            status = reason
                                        },
                                        onSignInRequired = ::requireSignIn
                                    )
                                }
                            }
                        )
                    } ?: run {
                        screenState = ScreenState.Login
                    }

                    ScreenState.Profile -> currentProfile?.let { signedInProfile ->
                        userProfile?.let { editableProfile ->
                            ProfileScreen(
                                user = editableProfile,
                                wouldEat = wouldEatState.saved,
                                inboxCount = friendsState.inboxCount,
                                onEditWouldEatClick = {
                                    wouldEatQuery = ""
                                    wouldEatViewModel.clearStatus()
                                    isEditingWouldEat = true
                                    scope.launch { wouldEatViewModel.refresh() }
                                },
                                onWouldEatRestaurantClick = { previewCard = it },
                                onEditProfileClick = {
                                    status = ""
                                    pendingAvatar = null
                                    isEditingProfile = true
                                },
                                onSettingsClick = { screenState = ScreenState.Settings },
                                onFriendsClick = {
                                    friendQuery = ""
                                    friendsViewModel.clearStatus()
                                    isShowingFriends = true
                                    scope.launch {
                                        friendsViewModel.search("")
                                        friendsViewModel.refresh()
                                    }
                                },
                                onInboxClick = {
                                    friendsViewModel.clearStatus()
                                    isShowingInbox = true
                                    scope.launch { friendsViewModel.refresh() }
                                }
                            )
                        }
                    } ?: run {
                        screenState = ScreenState.Login
                    }

                    ScreenState.Settings -> SettingsScreen(
                        themeMode = themeMode,
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            saveThemeModeName(mode.name)
                        },
                        onBackClick = { screenState = ScreenState.Profile },
                        onNavigateToLogout = { screenState = ScreenState.Logout },
                        passwordState = passwordState,
                        onOpenPasswordForm = { passwordViewModel.resetForm() },
                        onChangePassword = { current, new, confirmation ->
                            scope.launch { passwordViewModel.change(current, new, confirmation) }
                        }
                    )

                    ScreenState.Logout -> LogoutScreen(
                        userName = currentProfile?.username ?: currentProfile?.id ?: "this account",
                        onConfirmLogout = {
                            scope.launch {
                                status = ""
                                try {
                                    leaveSession(client)
                                } finally {
                                    try {
                                        signOut()
                                    } catch (e: Exception) {
                                        status = "Unable to complete logout: ${e.message ?: "unknown error"}"
                                    }
                                    profile = null
                                    userProfile = null
                                    sessionId = ""
                                    lobbyUsers = emptyList()
                                    adminUsername = ""
                                    sessionFilters = FilterCriteria()
                                    sessionTerminated = false
                                    isConnecting = false
                                    isStarting = false
                                    startJob.value?.cancel()
                                    startJob.value = null
                                    screenState = ScreenState.Login
                                }
                            }
                        },
                        onCancel = { screenState = ScreenState.Settings }
                    )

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
                            onInviteFriendsClick = {
                                friendsViewModel.clearStatus()
                                isShowingInviteFriends = true
                                scope.launch { friendsViewModel.refresh() }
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
                        sessionUsers = lobbyUsers,
                        onSwipe = { card, isLiked ->
                            scope.launch {
                                try {
                                    client.sendMessage(
                                        Message.Swipe(
                                            restaurantId = card.restaurantId,
                                            liked = isLiked
                                        )
                                    )
                                } catch (e: Exception) {
                                    println("Unable to send swipe: ${e.message}")
                                    leaveSession(client)
                                    sessionFilters = FilterCriteria()
                                    screenState = ScreenState.JoinSession
                                    return@launch
                                }
                                if (isLiked) wouldEatViewModel.addFromSwipe(card)
                            }
                        },
                        onLeaveSession = {
                            scope.launch {
                                leaveSession(client)
                                status = ""
                                sessionFilters = FilterCriteria()
                                screenState = ScreenState.JoinSession
                            }
                        },
                        onUsersClick = {
                            isShowingSessionUsers = true
                        },
                        exhausted = exhaustedSearch,
                        isAdmin = currentProfile?.username == adminUsername,
                        isResolvingExhausted = isResolvingExhausted,
                        onExpandSearch = { filters ->
                            isResolvingExhausted = true
                            sessionFilters = filters
                            scope.launch {
                                try {
                                    client.sendMessage(Message.ExpandSearch(filters))
                                } catch (e: Exception) {
                                    isResolvingExhausted = false
                                    status = "Unable to expand the search: ${e.message ?: "connection closed"}"
                                }
                            }
                        },
                        onPickBestMatch = {
                            isResolvingExhausted = true
                            scope.launch {
                                try {
                                    client.sendMessage(Message.PickBestMatch)
                                } catch (e: Exception) {
                                    isResolvingExhausted = false
                                    status = "Unable to pick a match: ${e.message ?: "connection closed"}"
                                }
                            }
                        }
                    )

                    ScreenState.MatchFound -> matchedRestaurant?.let { restaurant ->
                        MatchFoundScreen(
                            restaurant = restaurant,
                            isAdmin = currentProfile?.username == adminUsername,
                            pickedByEngine = matchPickedByEngine,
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
                            onDirectionsClick = {
                                googleMapsDirectionsUrl(restaurant)?.let(uriHandler::openUri)
                            },
                            onLeaveSession = {
                                scope.launch {
                                    leaveSession(client)
                                    matchedRestaurant = null
                                    screenState = ScreenState.Lobby
                                }
                            }
                        )
                    } ?: run {
                        screenState = ScreenState.SwipeDeck
                    }
                }

                if (isShowingFriends) {
                    Dialog(
                        onDismissRequest = { isShowingFriends = false },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        FriendsModal(
                            state = friendsState,
                            query = friendQuery,
                            onQueryChange = { friendQuery = it },
                            onSearch = { query -> friendsViewModel.search(query) },
                            onAdd = { scope.launch { friendsViewModel.sendRequest(it) } },
                            onAccept = { scope.launch { friendsViewModel.accept(it) } },
                            onRemove = { scope.launch { friendsViewModel.remove(it) } },
                            onView = { scope.launch { friendsViewModel.openProfile(it) } },
                            onClose = { isShowingFriends = false }
                        )
                    }
                }
                friendsState.viewing?.let { view ->
                    Dialog(
                        onDismissRequest = friendsViewModel::closeProfile,
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        FriendProfileModal(
                            view = view,
                            onRestaurantClick = { previewCard = it },
                            onClose = friendsViewModel::closeProfile
                        )
                    }
                }
                if (isEditingWouldEat) {
                    Dialog(
                        onDismissRequest = { isEditingWouldEat = false },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        WouldEatModal(
                            state = wouldEatState,
                            query = wouldEatQuery,
                            onQueryChange = { wouldEatQuery = it },
                            onSearch = { query -> wouldEatViewModel.search(query) },
                            onAdd = { scope.launch { wouldEatViewModel.add(it) } },
                            onRemove = { scope.launch { wouldEatViewModel.remove(it) } },
                            onOpen = { previewCard = it },
                            onClose = { isEditingWouldEat = false }
                        )
                    }
                }
                // After the editor and friend profiles, so a card opened from either shows on top
                previewCard?.let { card ->
                    RestaurantCardOverlay(
                        card,
                        onDismiss = { previewCard = null },
                        // Only for restaurants on the list (search results in the editor may not be)
                        onRemove = if (card.restaurantId in wouldEatState.savedIds) {
                            {
                                previewCard = null
                                scope.launch { wouldEatViewModel.remove(card) }
                            }
                        } else null
                    )
                }
                if (isShowingInbox) {
                    Dialog(
                        onDismissRequest = { if (joiningInviteId == null) isShowingInbox = false },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        FriendInboxModal(
                            state = friendsState,
                            joiningInviteId = joiningInviteId,
                            onAccept = { scope.launch { friendsViewModel.accept(it) } },
                            onDecline = { scope.launch { friendsViewModel.remove(it) } },
                            onJoin = { invite ->
                                val signedInProfile = currentProfile ?: return@FriendInboxModal
                                joiningInviteId = invite.id
                                friendsViewModel.clearStatus()
                                connectToSession(
                                    create = false,
                                    sessionId = invite.sessionId,
                                    profile = signedInProfile,
                                    client = client,
                                    locationProvider = locationProvider,
                                    scope = scope,
                                    onAttempt = { isConnecting = true },
                                    onSuccess = { connectedSessionId ->
                                        joiningInviteId = null
                                        isShowingInbox = false
                                        sessionId = connectedSessionId
                                        // The invite is used up; nothing to show if this fails
                                        scope.launch { friendsViewModel.dismissInvite(invite) }
                                        enterConnectedSession()
                                    },
                                    onFailure = { reason ->
                                        isConnecting = false
                                        joiningInviteId = null
                                        // Sessions only live in the server's memory, so an old invite can outlive its session
                                        val sessionGone = reason.contains("not found", ignoreCase = true) ||
                                            reason.contains("ended", ignoreCase = true)
                                        if (sessionGone) {
                                            scope.launch {
                                                friendsViewModel.dismissInvite(invite)
                                                friendsViewModel.showStatus("That session has already ended")
                                            }
                                        } else {
                                            friendsViewModel.showStatus(reason)
                                        }
                                    },
                                    onSignInRequired = {
                                        joiningInviteId = null
                                        isShowingInbox = false
                                        requireSignIn()
                                    }
                                )
                            },
                            onDismissInvite = { scope.launch { friendsViewModel.dismissInvite(it) } },
                            onClose = { isShowingInbox = false }
                        )
                    }
                }
                if (isShowingInviteFriends) {
                    Dialog(
                        onDismissRequest = { isShowingInviteFriends = false },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        InviteFriendsModal(
                            friends = friendsState.snapshot.friends,
                            sessionUsernames = lobbyUsers,
                            isSending = isSendingInvites,
                            status = friendsState.status,
                            onSend = { selected ->
                                scope.launch {
                                    isSendingInvites = true
                                    try {
                                        if (friendsViewModel.invite(sessionId, selected)) {
                                            isShowingInviteFriends = false
                                        }
                                    } finally {
                                        isSendingInvites = false
                                    }
                                }
                            },
                            onClose = { isShowingInviteFriends = false }
                        )
                    }
                }
                if (isShowingSessionUsers) {
                    Dialog(
                        onDismissRequest = { isShowingSessionUsers = false },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        SessionUsersModal(
                            usernames = lobbyUsers,
                            onClose = { isShowingSessionUsers = false }
                        )
                    }
                }
                }

                if (isBaseScreen) {
                    BaseScreenNavigation(
                        selectedScreen = renderedScreenState,
                        onScreenSelected = {
                            sessionTerminated = false
                            screenState = it
                        }
                    )
                }

                InAppNotificationBanner(
                    notification = activeBanner,
                    onBannerClick = {
                        friendsViewModel.dismissBanner()
                        friendsViewModel.clearStatus()
                        isShowingInbox = true
                    },
                    onDismiss = { friendsViewModel.dismissBanner() },
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }

            if (isEditingProfile) {
                userProfile?.let { editableProfile ->
                    Dialog(
                        onDismissRequest = {
                            isEditingProfile = false
                            pendingAvatar = null
                            status = ""
                        },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = true
                        )
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp)
                                .heightIn(max = 720.dp),
                            shape = RoundedCornerShape(24.dp),
                            tonalElevation = 6.dp
                        ) {
                            EditProfileScreen(
                                initialUser = editableProfile,
                                onPickAvatarClick = {
                                    scope.launch {
                                        try {
                                            val selectedAvatar = pickAvatarImage()
                                            pendingAvatar = selectedAvatar?.takeIf { it.bytes.isNotEmpty() }
                                            if (pendingAvatar == null) {
                                                println("Avatar selection cancelled or image format is unsupported")
                                                status = "Could not read that image. Choose a PNG or JPEG file."
                                            } else {
                                                println(
                                                    "Avatar selection complete: " +
                                                        "${pendingAvatar?.bytes?.size} bytes"
                                                )
                                                status = ""
                                            }
                                        } catch (e: Exception) {
                                            println("Avatar selection failed: ${e.stackTraceToString()}")
                                            status = "Unable to choose avatar: ${e.message ?: "unknown error"}"
                                        }

                                    }
                                },
                                onSaveClick = { updatedProfile ->
                                    scope.launch {
                                        val current = profile
                                        if (current == null) {
                                            status = "Unable to update profile: not signed in"
                                            return@launch
                                        }

                                        val trimmedUsername = updatedProfile.name.trim()
                                        if (trimmedUsername.isEmpty()) {
                                            status = "Username cannot be empty."
                                            return@launch
                                        }

                                        try {
                                            println(
                                                "Saving profile: id=${current.id}, " +
                                                    "pendingAvatarBytes=${pendingAvatar?.bytes?.size ?: 0}"
                                            )
                                            val updatedWithoutNewAvatar = current.copy(
                                                username = trimmedUsername,
                                                location = updatedProfile.location,
                                                preferences = updatedProfile.preferences,
                                                dietary_restrictions = updatedProfile.dietaryRestrictions
                                            )
                                            updateProfile(updatedWithoutNewAvatar)

                                            val finalProfile = pendingAvatar?.let { avatarImage ->
                                                val avatarUrl = uploadProfileAvatar(current.id, avatarImage)
                                                updatedWithoutNewAvatar.copy(avatar_url = avatarUrl).also {
                                                    updateProfile(it)
                                                }
                                            } ?: updatedWithoutNewAvatar

                                            profile = finalProfile
                                            userProfile = finalProfile.toUserProfile()
                                            pendingAvatar = null
                                            isEditingProfile = false
                                            status = ""
                                        } catch (e: UsernameAlreadyTakenException) {
                                            status = e.message ?: "That username is already taken. Please choose another."
                                        } catch (e: IllegalArgumentException) {
                                            status = e.message ?: "Invalid profile details."
                                        } catch (e: Exception) {
                                            println("Profile save failed: ${e.stackTraceToString()}")
                                            status = "Unable to update profile: ${e.message ?: "unknown error"}"
                                        }
                                    }
                                },
                                onCancelClick = {
                                    isEditingProfile = false
                                    pendingAvatar = null
                                    status = ""
                                },
                                status = status
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun authErrorMessage(error: Exception, isSignUpMode: Boolean): String {
    if (error is UsernameAlreadyTakenException) {
        return error.message ?: "That username is already taken. Please choose another."
    }
    if (error is EmailAlreadyRegisteredException) {
        return error.message ?: "An account with this email already exists."
    }

    val message = error.message.orEmpty().lowercase()

    return when {
        "invalid login credentials" in message ||
            "invalid_credentials" in message ||
            "wrong password" in message ||
            "invalid password" in message ->
            "The email or password is incorrect."

        "invalid email" in message ||
            "invalid_email" in message ||
            "email address" in message && "invalid" in message ->
            "Please enter a valid email address."

        "weak password" in message ||
            "password" in message && ("weak" in message || "short" in message || "6" in message) ->
            "Password must be at least 6 characters."

        "already" in message ||
            "registered" in message ||
            "user exists" in message ||
            "already_registered" in message ||
            "email_exists" in message ->
            "An account with this email already exists."

        "email not confirmed" in message ||
            "confirm" in message && "email" in message ->
            "Please confirm your email before signing in."

        "network" in message ||
            "timeout" in message ||
            "connection" in message ->
            "Unable to reach the sign-in service. Please try again."

        "signup disabled" in message ||
            "signups not allowed" in message ->
            "Account creation is currently unavailable."

        "rate limit" in message ||
            "too many" in message ||
            "429" in message ->
            "Too many sign-up attempts. Please wait a bit and try again."

        isSignUpMode -> "Unable to create your account. Please try again."
        else -> "Unable to sign in. Please check your details and try again."
    }
}

private fun Profile.toUserProfile(): UserProfile {
    val displayName = username ?: id
    return UserProfile(
        name = displayName,
        initials = initialsOf(displayName),
        location = location ?: "Location not set",
        preferences = preferences.orEmpty(),
        avatarUrl = avatar_url,
        dietaryRestrictions = dietary_restrictions.orEmpty()
    )
}

@Composable
private fun BoxScope.BaseScreenNavigation(
    selectedScreen: ScreenState,
    onScreenSelected: (ScreenState) -> Unit
) {
    val selectedIndex = switcherDestinations.indexOfFirst { it.screen == selectedScreen }
    val indicatorOffset by animateDpAsState(
        targetValue = (selectedIndex.coerceAtLeast(0) * 48).dp,
        label = "switcher selection"
    )

    Surface(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 16.dp),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .size(width = 48.dp, height = 40.dp)
                    .background(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(18.dp)
                    )
            )

            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                switcherDestinations.forEach { destination ->
                    val isSelected = destination.screen == selectedScreen
                    Box(
                        modifier = Modifier
                            .size(48.dp, 40.dp)
                            .clickable(
                                enabled = !isSelected,
                                onClick = { onScreenSelected(destination.screen) }
                            )
                            .semantics { contentDescription = destination.description },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            destination.icon,
                            null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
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
    onFailure: (String) -> Unit,
    onSignInRequired: () -> Unit
) {
    scope.launch {
        val username = profile.username
        if (username.isNullOrBlank()) {
            println("Client error: profile does not have a username")
            onFailure("Your profile needs a username before joining.")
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
                    val targetSessionId = if (create) {
                        client.createSession()
                    } else {
                        sessionId.trim()
                    }
                    client.connect(
                        sessionId = targetSessionId,
                        username = username.trim(),
                        latitude = location?.latitude,
                        longitude = location?.longitude,
                        // The server splits cuisines from dietary needs, so send both lists together
                        preferences = profile.preferences.orEmpty() + profile.dietary_restrictions.orEmpty()
                    )
                    targetSessionId
                }
                onSuccess(connectedSessionId)
                return@launch
            } catch (e: SessionJoinException) {
                println("Client join rejected: ${e.message}")
                client.disconnect()
                onFailure(e.message ?: "Unable to join the session.")
                return@launch
            } catch (_: SignInRequiredException) {
                // Retrying won't help: the token was refused even after a refresh
                client.disconnect()
                onSignInRequired()
                return@launch
            } catch (e: Exception) {
                println("Client connection attempt $attempt failed: ${e.message}")
                client.disconnect()
                if (attempt < MAX_CONNECTION_ATTEMPTS) {
                    delay(attempt * 1_000L)
                }
            }
        }
        onFailure("Unable to join the session. Please try again.")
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
    onDeckReordered: (List<String>) -> Unit,
    onDeckExhausted: (Message.DeckExhausted) -> Unit,
    onMatch: (RestaurantCard, pickedByEngine: Boolean) -> Unit,
    onContinued: () -> Unit,
    onEnded: () -> Unit,
    onAccountSessionReplaced: () -> Unit,
    onError: (String) -> Unit
) {
    scope.launch {
        try {
            while (true) {
                when (val message = client.receiveMessage() ?: continue) {
                    is Message.LobbyUpdate -> onLobby(message.usernames, message.adminUsername)
                    is Message.SessionStarted -> onStarted()
                    is Message.DeckDelivery -> onDeck(message.restaurants)
                    is Message.DeckReordered -> onDeckReordered(message.restaurantIds)
                    is Message.DeckExhausted -> onDeckExhausted(message)
                    is Message.SessionContinued -> onContinued()
                    is Message.SessionEnded -> {
                        onEnded()
                        return@launch
                    }
                    is Message.AccountSessionReplaced -> {
                        onAccountSessionReplaced()
                        return@launch
                    }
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
                                photoUrls = restaurant.photoUrls,
                                menuPhotoUrls = restaurant.menuPhotoUrls,
                                priceTier = restaurant.priceLevel,
                                rating = restaurant.rating,
                                distanceString = "${restaurant.distanceKm} km away",
                                displayTags = restaurant.cuisineTags,
                                dietaryFlags = restaurant.dietaryFlags,
                                menuUrl = restaurant.menuUrl,
                                latitude = restaurant.latitude,
                                longitude = restaurant.longitude,
                                menuItems = restaurant.menuItems.map(::parseMenuItem),
                                reason = restaurant.reason,
                                hoursNote = restaurant.hoursNote
                            )
                        } ?: RestaurantCard(
                            restaurantId = message.restaurantId,
                            name = message.restaurantName,
                            photoUrl = message.photoUrl,
                            priceTier = "",
                            rating = 0f,
                            distanceString = "",
                            displayTags = emptyList()
                        ),
                        message.pickedByEngine
                    )
                    is Message.Join,
                    is Message.JoinAccepted,
                    is Message.AuthRejected,
                    is Message.UpdateFilters,
                    is Message.Swipe,
                    is Message.StartSession,
                    is Message.MatchDecision,
                    is Message.ExpandSearch,
                    is Message.PickBestMatch -> Unit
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
