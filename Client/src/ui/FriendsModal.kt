// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/friends/.

package com.example.cs346_project.ui

import FriendProfile
import MIN_FRIEND_SEARCH_LENGTH
import SessionInvite
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import viewModel.FriendState
import viewModel.FriendsUiState

private const val SEARCH_DEBOUNCE_MS = 300L

/** Search for people to add, see requests you've sent, and manage your friends. */
@Composable
fun FriendsModal(
    state: FriendsUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: suspend (String) -> Unit,
    onAdd: (FriendProfile) -> Unit,
    onAccept: (FriendProfile) -> Unit,
    onRemove: (FriendProfile) -> Unit,
    onView: (FriendProfile) -> Unit,
    onClose: () -> Unit
) {
    // Restarts whenever the query changes, which cancels the previous run: its wait, or a search
    // still in flight. So only the query the user paused on is searched, and an older response can
    // never land after a newer one. Too-short queries clear the results straight away.
    LaunchedEffect(query) {
        if (query.trim().length >= MIN_FRIEND_SEARCH_LENGTH) delay(SEARCH_DEBOUNCE_MS)
        onSearch(query)
    }

    // Removing a friend takes a second tap, so a stray click can't unfriend anyone
    var confirmingRemovalId by remember { mutableStateOf<String?>(null) }
    val trimmedQuery = query.trim()
    val snapshot = state.snapshot

    ModalSurface {
        Text("Friends", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search usernames") }
        )
        if (state.status.isNotBlank()) Text(state.status, style = MaterialTheme.typography.bodyMedium)

        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when {
                trimmedQuery.isEmpty() -> Unit
                trimmedQuery.length < MIN_FRIEND_SEARCH_LENGTH -> item {
                    HintText("Type at least $MIN_FRIEND_SEARCH_LENGTH letters to search")
                }
                state.searchResults.isEmpty() && state.searchedQuery == trimmedQuery -> item {
                    HintText("No one matches \"$trimmedQuery\"")
                }
                else -> items(state.searchResults, key = { "search-${it.profile.id}" }) { result ->
                    val busy = result.profile.id in state.busyIds
                    FriendRow(result.profile) {
                        when (result.state) {
                            FriendState.None -> Button(onClick = { onAdd(result.profile) }, enabled = !busy) {
                                Text("Add")
                            }
                            FriendState.RequestReceived -> Button(
                                onClick = { onAccept(result.profile) },
                                enabled = !busy
                            ) { Text("Accept") }
                            FriendState.RequestSent -> HintText("Requested")
                            FriendState.Friends -> HintText("Friends")
                        }
                    }
                }
            }

            section("Requests sent", snapshot.outgoing) { profile ->
                FriendRow(profile) {
                    TextButton(onClick = { onRemove(profile) }, enabled = profile.id !in state.busyIds) {
                        Text("Cancel")
                    }
                }
            }

            // Only friends get View: their Would Eat list is hidden from everyone else
            section("Your friends (${snapshot.friends.size})", snapshot.friends, showWhenEmpty = true) { profile ->
                FriendRow(profile) {
                    TextButton(onClick = { onView(profile) }) { Text("View") }
                    val confirming = confirmingRemovalId == profile.id
                    TextButton(
                        onClick = {
                            if (confirming) {
                                confirmingRemovalId = null
                                onRemove(profile)
                            } else {
                                confirmingRemovalId = profile.id
                            }
                        },
                        enabled = profile.id !in state.busyIds
                    ) {
                        Text(if (confirming) "Confirm" else "Remove")
                    }
                }
            }
            if (snapshot.friends.isEmpty()) item { HintText("Search for someone above to add them") }
        }

        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
    }
}

/** Friend requests and session invites waiting for an answer. */
@Composable
fun FriendInboxModal(
    state: FriendsUiState,
    /** The invite being joined right now, if any. */
    joiningInviteId: Long?,
    onAccept: (FriendProfile) -> Unit,
    onDecline: (FriendProfile) -> Unit,
    onJoin: (SessionInvite) -> Unit,
    onDismissInvite: (SessionInvite) -> Unit,
    onClose: () -> Unit
) {
    val snapshot = state.snapshot
    ModalSurface {
        Text("Inbox", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (state.status.isNotBlank()) Text(state.status, style = MaterialTheme.typography.bodyMedium)

        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (snapshot.invites.isEmpty() && snapshot.incoming.isEmpty()) {
                item { HintText("Nothing waiting for you") }
            }

            section("Session invites", snapshot.invites) { invite ->
                FriendRow(invite.from, subtitle = "Session ${invite.sessionId}") {
                    if (joiningInviteId == invite.id) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        TextButton(onClick = { onDismissInvite(invite) }, enabled = joiningInviteId == null) {
                            Text("Dismiss")
                        }
                        Button(onClick = { onJoin(invite) }, enabled = joiningInviteId == null) {
                            Text("Join")
                        }
                    }
                }
            }

            section("Friend requests", snapshot.incoming) { profile ->
                val busy = profile.id in state.busyIds
                FriendRow(profile) {
                    TextButton(onClick = { onDecline(profile) }, enabled = !busy) { Text("Decline") }
                    Button(onClick = { onAccept(profile) }, enabled = !busy) { Text("Accept") }
                }
            }
        }

        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
    }
}

/** Pick friends to invite to the session you're in. */
@Composable
fun InviteFriendsModal(
    friends: List<FriendProfile>,
    /** Usernames already in the session, who don't need an invite. */
    sessionUsernames: List<String>,
    isSending: Boolean,
    status: String,
    onSend: (List<FriendProfile>) -> Unit,
    onClose: () -> Unit
) {
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    val inSession = sessionUsernames.toSet()

    ModalSurface {
        Text("Invite friends", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)

        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (friends.isEmpty()) {
                item { HintText("Add friends from your profile to invite them here") }
            }
            items(friends, key = { it.id }) { friend ->
                val alreadyHere = friend.username in inSession
                val selected = friend.id in selectedIds
                fun toggle() {
                    selectedIds = if (selected) selectedIds - friend.id else selectedIds + friend.id
                }
                FriendRow(
                    friend,
                    subtitle = if (alreadyHere) "In this session" else null,
                    modifier = if (alreadyHere) Modifier else Modifier.clickable { toggle() }
                ) {
                    Checkbox(
                        checked = selected || alreadyHere,
                        onCheckedChange = { toggle() },
                        enabled = !alreadyHere && !isSending
                    )
                }
            }
        }

        Button(
            onClick = { onSend(friends.filter { it.id in selectedIds }) },
            enabled = selectedIds.isNotEmpty() && !isSending,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isSending) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Text(if (selectedIds.isEmpty()) "Invite" else "Invite (${selectedIds.size})")
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
    }
}

@Composable
fun SessionUsersModal(
    usernames: List<String>,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .heightIn(max = 600.dp),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("In this session")
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(usernames) { username ->
                    Text(username, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
    }
}

@Composable
internal fun ModalSurface(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .heightIn(max = 640.dp),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

/** A titled group of rows, left out entirely when empty unless [showWhenEmpty]. */
private fun <T> LazyListScope.section(
    title: String,
    rows: List<T>,
    showWhenEmpty: Boolean = false,
    row: @Composable (T) -> Unit
) {
    if (rows.isEmpty() && !showWhenEmpty) return
    item {
        Column(modifier = Modifier.padding(top = 12.dp)) {
            HorizontalDivider()
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
            )
        }
    }
    items(rows) { row(it) }
}

@Composable
private fun FriendRow(
    profile: FriendProfile,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Avatar(profile, size = 36.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(profile.username, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
private fun Avatar(profile: FriendProfile, size: Dp) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (profile.avatarUrl != null) {
            AsyncImage(
                model = profile.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(profile.username.take(1).uppercase(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
