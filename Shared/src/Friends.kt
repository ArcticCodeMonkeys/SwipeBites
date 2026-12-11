// AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
// The requirements and plan are in ~Documentation/genai/friends/.

import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.PostgrestFilterBuilder
import kotlinx.serialization.Serializable

/** Someone else's public profile, as shown in friend lists, requests and search results. */
data class FriendProfile(
    val id: String,
    val username: String,
    val avatarUrl: String? = null
)

/** What a friend's profile page shows beyond [FriendProfile]. */
data class FriendDetails(
    val location: String? = null,
    val preferences: List<String> = emptyList(),
    val dietaryRestrictions: List<String> = emptyList()
)

/** An invite from a friend to join their session. */
data class SessionInvite(
    val id: Long,
    val sessionId: String,
    val from: FriendProfile
)

/** Everything the friends screens show for the signed-in user, loaded together. */
data class FriendsSnapshot(
    val friends: List<FriendProfile> = emptyList(),
    /** Requests other people sent you, waiting for your answer. */
    val incoming: List<FriendProfile> = emptyList(),
    /** Requests you sent that haven't been answered. */
    val outgoing: List<FriendProfile> = emptyList(),
    val invites: List<SessionInvite> = emptyList()
)

enum class FriendRequestOutcome {
    Sent,
    /** They had already sent you a request, so sending one back accepted theirs. */
    Accepted,
    AlreadyFriends,
    AlreadySent
}

const val MIN_FRIEND_SEARCH_LENGTH = 3
private const val FRIEND_SEARCH_LIMIT = 20
private const val SESSION_INVITE_LIMIT = 20
private const val UNIQUE_VIOLATION = "23505"

@Serializable
private data class FriendshipRow(
    val requester_id: String,
    val addressee_id: String,
    val status: String = "pending"
)

@Serializable
private data class ProfileRow(
    val id: String,
    val username: String? = null,
    val avatar_url: String? = null
)

// Named columns, so a friend's profile never sends their email to the client
private const val FRIEND_DETAILS_COLUMNS = "location,preferences,dietary_restrictions"

@Serializable
private data class FriendDetailsRow(
    val location: String? = null,
    val preferences: List<String>? = null,
    val dietary_restrictions: List<String>? = null
)

@Serializable
private data class SessionInviteRow(
    val id: Long,
    val session_id: String,
    val from_id: String
)

@Serializable
private data class NewSessionInviteRow(
    val session_id: String,
    val from_id: String,
    val to_id: String
)

suspend fun loadFriendsSnapshot(myId: String): FriendsSnapshot {
    val friendships = supabase.from("friendships").select {
        filter {
            or {
                eq("requester_id", myId)
                eq("addressee_id", myId)
            }
        }
    }.decodeList<FriendshipRow>()
    val invites = supabase.from("session_invites").select {
        filter { eq("to_id", myId) }
        order("created_at", Order.DESCENDING)
        limit(SESSION_INVITE_LIMIT.toLong())
    }.decodeList<SessionInviteRow>()

    val otherIds = friendships.map { it.otherThan(myId) } + invites.map { it.from_id }
    val profiles = loadProfiles(otherIds.distinct())

    fun profilesWhere(predicate: (FriendshipRow) -> Boolean) = friendships
        .filter(predicate)
        .mapNotNull { profiles[it.otherThan(myId)] }
        .sortedBy { it.username.lowercase() }

    return FriendsSnapshot(
        friends = profilesWhere { it.status == "accepted" },
        incoming = profilesWhere { it.status == "pending" && it.addressee_id == myId },
        outgoing = profilesWhere { it.status == "pending" && it.requester_id == myId },
        invites = invites.mapNotNull { invite ->
            profiles[invite.from_id]?.let { SessionInvite(invite.id, invite.session_id, it) }
        }
    )
}

/** Profiles whose username contains [query], ignoring case. Empty until the query is long enough. */
suspend fun searchProfiles(myId: String, query: String): List<FriendProfile> {
    val trimmed = query.trim()
    if (trimmed.length < MIN_FRIEND_SEARCH_LENGTH) return emptyList()
    return supabase.from("profiles").select {
        filter {
            ilike("username", "%${escapeLikePattern(trimmed)}%")
            neq("id", myId)
        }
        order("username", Order.ASCENDING)
        limit(FRIEND_SEARCH_LIMIT.toLong())
    }.decodeList<ProfileRow>().mapNotNull { it.toFriendProfile() }
}

/** The profile details of [friendId], or null if they have no profile. */
suspend fun loadFriendDetails(friendId: String): FriendDetails? =
    supabase.from("profiles").select(Columns.raw(FRIEND_DETAILS_COLUMNS)) {
        filter { eq("id", friendId) }
    }.decodeList<FriendDetailsRow>().firstOrNull()?.let {
        FriendDetails(
            location = it.location?.takeIf(String::isNotBlank),
            preferences = it.preferences.orEmpty(),
            dietaryRestrictions = it.dietary_restrictions.orEmpty()
        )
    }

suspend fun sendFriendRequest(myId: String, targetId: String): FriendRequestOutcome {
    require(targetId != myId) { "You cannot add yourself as a friend" }
    val existing = supabase.from("friendships").select {
        filter { betweenPair(myId, targetId) }
    }.decodeList<FriendshipRow>().firstOrNull()

    return when {
        existing == null -> try {
            supabase.from("friendships").insert(FriendshipRow(myId, targetId))
            FriendRequestOutcome.Sent
        } catch (e: PostgrestRestException) {
            // They sent theirs between our read and this insert, and the pair index refused ours
            if (e.code != UNIQUE_VIOLATION) throw e
            acceptFriendRequest(myId, targetId)
            FriendRequestOutcome.Accepted
        }
        existing.status == "accepted" -> FriendRequestOutcome.AlreadyFriends
        existing.requester_id == targetId -> {
            acceptFriendRequest(myId, targetId)
            FriendRequestOutcome.Accepted
        }
        else -> FriendRequestOutcome.AlreadySent
    }
}

suspend fun acceptFriendRequest(myId: String, requesterId: String) {
    supabase.from("friendships").update({ set("status", "accepted") }) {
        filter {
            eq("requester_id", requesterId)
            eq("addressee_id", myId)
        }
    }
}

/** Removes whatever is between you and [otherId]: declines, cancels a request, or unfriends. */
suspend fun removeFriendship(myId: String, otherId: String) {
    supabase.from("friendships").delete {
        filter { betweenPair(myId, otherId) }
    }
}

/** Invites friends to [sessionId]. Inviting someone twice to the same session is a no-op. */
suspend fun inviteToSession(myId: String, sessionId: String, friendIds: List<String>) {
    if (friendIds.isEmpty()) return
    supabase.from("session_invites").upsert(
        friendIds.distinct().map { NewSessionInviteRow(sessionId, myId, it) }
    ) {
        onConflict = "session_id,to_id"
        ignoreDuplicates = true
    }
}

suspend fun deleteSessionInvite(inviteId: Long) {
    supabase.from("session_invites").delete {
        filter { eq("id", inviteId) }
    }
}

private suspend fun loadProfiles(ids: List<String>): Map<String, FriendProfile> {
    if (ids.isEmpty()) return emptyMap()
    return supabase.from("profiles").select {
        filter { isIn("id", ids) }
    }.decodeList<ProfileRow>()
        .mapNotNull { it.toFriendProfile() }
        .associateBy { it.id }
}

/** The row between [a] and [b], whichever of them sent the request. */
private fun PostgrestFilterBuilder.betweenPair(a: String, b: String) {
    or {
        and {
            eq("requester_id", a)
            eq("addressee_id", b)
        }
        and {
            eq("requester_id", b)
            eq("addressee_id", a)
        }
    }
}

private fun FriendshipRow.otherThan(myId: String): String =
    if (requester_id == myId) addressee_id else requester_id

// Profiles without a username can't be searched for or shown by name, so they're left out
private fun ProfileRow.toFriendProfile(): FriendProfile? =
    username?.takeIf { it.isNotBlank() }?.let { FriendProfile(id, it, avatar_url) }
